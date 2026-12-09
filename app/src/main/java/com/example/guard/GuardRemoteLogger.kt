package com.example.guard

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, anonymous-friendly diagnostics pipeline.
 *
 * Every entry is appended to a bounded local NDJSON queue and uploaded in
 * batches to the Guardian backend. A human-readable mirror stays on-device so
 * a tester can share it even if the network is unavailable.
 */
object GuardRemoteLogger {
    /**
     * Master switch for on-device diagnostics capture, file mirroring, and
     * upload. Disabled while tester log collection is not needed; local files
     * and prefs are purged on startup when disabled.
     */
    internal const val ENABLED = false

    const val LEVEL_DEBUG = "debug"
    const val LEVEL_INFO = "info"
    const val LEVEL_WARN = "warn"
    const val LEVEL_ERROR = "error"

    private const val TAG = "GuardDiagnostics"
    private const val PREFS = "guard_diagnostics"
    private const val KEY_SESSION_ID = "session_id"
    private const val KEY_TESTER = "tester_name"
    private const val KEY_LAST_UPLOAD_AT = "last_upload_at"
    private const val KEY_LAST_UPLOAD_STATUS = "last_upload_status"
    private const val KEY_LAST_FILE_PRUNE_DAY = "last_file_prune_day"

    private const val MAX_PENDING = 600
    private const val MAX_MEMORY = 300
    internal const val BATCH_LIMIT = 120
    private const val MAX_MESSAGE = 4000
    private const val MAX_PREVIEW = 200
    private const val MAX_METADATA_VALUE = 800
    private const val MAX_QUEUE_BYTES = 1_500_000L
    private const val MAX_DISPLAY_FILE_BYTES = 1_500_000L
    private const val KEEP_LOG_FILES_DAYS = 3L
    private const val UPLOAD_THROTTLE_MS = 10_000L

    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "guard-diagnostics").apply { isDaemon = true }
    }
    private val uploadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val memory = ArrayDeque<String>()
    private val memoryLock = Any()
    private val pendingLock = Any()
    private val lastScheduleAt = AtomicLong(0L)
    private val installed = AtomicBoolean(false)
    private val random = SecureRandom()

    @Volatile
    private var testerName: String? = null

    fun install(context: Context) {
        val appContext = context.applicationContext
        if (!ENABLED) {
            purge(appContext)
            return
        }
        if (!installed.compareAndSet(false, true)) return
        testerName = prefs(appContext).getString(KEY_TESTER, null).orEmpty()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val entry = buildEntry(
                    LEVEL_ERROR,
                    "crash",
                    "Uncaught ${throwable.javaClass.simpleName} on ${thread.name}: ${throwable.message}",
                    mapOf("stack" to throwable.stackTraceToString().take(6000)),
                )
                appendToQueue(appContext, entry)
                flushBlocking(appContext)
            } catch (_: Throwable) {
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
        logInfo(
            appContext,
            "app",
            "Diagnostics logger started",
            mapOf(
                "app_version" to BuildConfig.VERSION_NAME,
                "device" to deviceLabel(),
                "android" to "API ${Build.VERSION.SDK_INT}",
                "session_id" to currentSessionId(appContext),
            ),
        )
        io.execute { pruneFiles(appContext) }
    }

    fun setTesterName(context: Context, name: String) {
        val cleaned = name.trim().take(60)
        if (testerName == cleaned) return
        testerName = cleaned
        prefs(context.applicationContext).edit().putString(KEY_TESTER, cleaned).apply()
    }

    fun currentTesterName(context: Context): String =
        testerName ?: prefs(context.applicationContext).getString(KEY_TESTER, null).orEmpty()

    fun logDebug(
        context: Context?,
        tag: String,
        message: String,
        metadata: Map<String, String> = emptyMap(),
        upload: Boolean = true,
    ) = log(context, LEVEL_DEBUG, tag, message, metadata, upload)

    fun logInfo(
        context: Context?,
        tag: String,
        message: String,
        metadata: Map<String, String> = emptyMap(),
        upload: Boolean = true,
    ) = log(context, LEVEL_INFO, tag, message, metadata, upload)

    fun logWarn(
        context: Context?,
        tag: String,
        message: String,
        metadata: Map<String, String> = emptyMap(),
        upload: Boolean = true,
    ) = log(context, LEVEL_WARN, tag, message, metadata, upload)

    fun logError(
        context: Context?,
        tag: String,
        message: String,
        metadata: Map<String, String> = emptyMap(),
        upload: Boolean = true,
    ) = log(context, LEVEL_ERROR, tag, message, metadata, upload)

    fun log(
        context: Context?,
        level: String,
        tag: String,
        message: String,
        metadata: Map<String, String> = emptyMap(),
        upload: Boolean = true,
    ) {
        if (!ENABLED) return
        val appContext = context?.applicationContext ?: return
        val entry = buildEntry(level, tag, message, metadata)
        val now = System.currentTimeMillis()
        val display = "${displayTime(now)} [$level] ${tag.take(60)}: ${message.take(500)}"
        synchronized(memoryLock) {
            memory.addLast(display)
            while (memory.size > MAX_MEMORY) memory.removeFirst()
        }
        if (level == LEVEL_ERROR || level == LEVEL_WARN) {
            Log.println(
                if (level == LEVEL_ERROR) Log.ERROR else Log.WARN,
                "Guard/${tag.take(24)}",
                message,
            )
        }
        io.execute {
            try {
                appendToQueue(appContext, entry)
                if (upload) scheduleUpload(appContext)
                appendDisplayFile(appContext, entry)
            } catch (_: Throwable) {
            }
        }
    }

    internal fun awaitPendingWrites() {
        runCatching { io.submit {}.get(2, TimeUnit.SECONDS) }
    }

    fun scheduleUpload(context: Context) {
        if (!ENABLED) return
        val appContext = context.applicationContext
        if (pendingCount(appContext) == 0) return
        val now = System.currentTimeMillis()
        val last = lastScheduleAt.get()
        if (last != 0L && now - last < UPLOAD_THROTTLE_MS) return
        if (!lastScheduleAt.compareAndSet(last, now)) return
        GuardDeviceLogWorker.enqueue(appContext)
        uploadScope.launch {
            runCatching { GuardLogUploader.flush(appContext, maxBatches = 1) }
        }
    }

    fun recentLines(limit: Int = 120): List<String> {
        if (!ENABLED) return emptyList()
        return synchronized(memoryLock) {
            memory.takeLast(limit)
        }
    }

    fun lastUploadSummary(context: Context): String {
        if (!ENABLED) return "Diagnostics disabled"
        val store = prefs(context.applicationContext)
        val at = store.getLong(KEY_LAST_UPLOAD_AT, 0L)
        val status = store.getString(KEY_LAST_UPLOAD_STATUS, null).orEmpty()
        if (at <= 0L) return "Not uploaded yet"
        return "${displayTime(at)} · ${status.ifBlank { "Unknown" }}"
    }

    internal fun pendingCount(context: Context): Int {
        if (!ENABLED) return 0
        synchronized(pendingLock) {
            val file = queueFile(context)
            if (!file.exists()) return 0
            return runCatching { file.useLines { lines -> lines.count() } }.getOrDefault(0)
        }
    }

    internal data class PendingBatch(
        val entries: List<JSONObject>,
        val testerName: String,
        val sessionId: String,
    )

    internal fun pendingBatch(context: Context): PendingBatch {
        if (!ENABLED) return PendingBatch(emptyList(), "", "")
        val appContext = context.applicationContext
        val entries = synchronized(pendingLock) {
            val file = queueFile(appContext)
            if (!file.exists()) {
                emptyList()
            } else {
                runCatching {
                    file.useLines { lines ->
                        lines.take(BATCH_LIMIT).mapNotNull { line ->
                            runCatching { JSONObject(line) }.getOrNull()
                        }.toList()
                    }
                }.getOrDefault(emptyList())
            }
        }
        return PendingBatch(
            entries = entries,
            testerName = currentTesterName(appContext),
            sessionId = currentSessionId(appContext),
        )
    }

    internal fun removePending(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        synchronized(pendingLock) {
            val file = queueFile(context)
            if (!file.exists()) return
            val remaining = mutableListOf<String>()
            runCatching {
                file.forEachLine { line ->
                    val id = runCatching { JSONObject(line).optString("client_log_id") }
                        .getOrDefault("")
                    if (id !in ids) remaining.add(line)
                }
            }
            val content = if (remaining.isEmpty()) "" else remaining.joinToString("\n") + "\n"
            writeAtomically(file, content)
        }
    }

    internal fun markUploadResult(context: Context, success: Boolean, detail: String) {
        prefs(context.applicationContext).edit()
            .putLong(KEY_LAST_UPLOAD_AT, System.currentTimeMillis())
            .putString(
                KEY_LAST_UPLOAD_STATUS,
                if (success) detail.take(80) else "Failed: ${detail.take(80)}",
            )
            .apply()
    }

    internal fun currentSessionId(context: Context): String {
        val store = prefs(context.applicationContext)
        val existing = store.getString(KEY_SESSION_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = buildString {
            append("sess-")
            append(System.currentTimeMillis() / 1000L)
            append('-')
            append(random.nextInt(0x10000).toString(16).padStart(4, '0'))
        }
        store.edit().putString(KEY_SESSION_ID, created).apply()
        return created
    }

    fun preview(value: String): String = value
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_PREVIEW)

    private fun buildEntry(
        level: String,
        tag: String,
        message: String,
        metadata: Map<String, String>,
    ): JSONObject {
        val now = System.currentTimeMillis()
        val entry = JSONObject()
            .put("client_log_id", UUID.randomUUID().toString())
            .put("level", level)
            .put("tag", tag.take(80))
            .put("message", message.take(MAX_MESSAGE))
            .put("occurred_at", isoTime(now))
        if (metadata.isNotEmpty()) {
            val meta = JSONObject()
            metadata.entries.take(25).forEach { (key, value) ->
                meta.put(key.take(80), value.take(MAX_METADATA_VALUE))
            }
            entry.put("metadata", meta)
        }
        return entry
    }

    private fun appendToQueue(context: Context, entry: JSONObject) {
        synchronized(pendingLock) {
            val file = queueFile(context)
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > MAX_QUEUE_BYTES) {
                trimLines(file, MAX_PENDING)
            }
            file.appendText(entry.toString() + "\n", Charsets.UTF_8)
        }
    }

    private fun appendDisplayFile(context: Context, entry: JSONObject) {
        val file = displayFile(context)
        file.parentFile?.mkdirs()
        if (file.exists() && file.length() > MAX_DISPLAY_FILE_BYTES) {
            trimLines(file, MAX_PENDING * 2)
        }
        val metadata = entry.optJSONObject("metadata")?.toString().orEmpty()
        val line = "${entry.optString("occurred_at")} [${entry.optString("level")}] " +
            "${entry.optString("tag")}: ${entry.optString("message")} $metadata\n"
        file.appendText(line, Charsets.UTF_8)
    }

    private fun trimLines(file: File, keep: Int) {
        val lines = runCatching { file.readLines(Charsets.UTF_8).takeLast(keep) }
            .getOrDefault(emptyList())
        writeAtomically(file, lines.joinToString("\n").let { if (it.isEmpty()) "" else "$it\n" })
    }

    private fun writeAtomically(target: File, content: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content, Charsets.UTF_8)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    private fun pruneFiles(context: Context) {
        val store = prefs(context)
        val today = System.currentTimeMillis() / 86_400_000L
        if (store.getLong(KEY_LAST_FILE_PRUNE_DAY, -1L) == today) return
        store.edit().putLong(KEY_LAST_FILE_PRUNE_DAY, today).apply()
        val cutoff = System.currentTimeMillis() - KEEP_LOG_FILES_DAYS * 86_400_000L
        runCatching {
            directory(context).listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }
    }

    private fun flushBlocking(context: Context) {
        runCatching {
            runBlocking {
                withTimeoutOrNull(5000L) {
                    GuardLogUploader.flush(context, maxBatches = 2)
                }
            }
        }
    }

    private fun purge(context: Context) {
        runCatching { directory(context).deleteRecursively() }
        runCatching { prefs(context).edit().clear().apply() }
    }

    private fun queueFile(context: Context): File =
        File(directory(context), "pending.ndjson")

    private fun displayFile(context: Context): File =
        File(directory(context), "device-diagnostics.log")

    private fun directory(context: Context): File =
        File(context.filesDir, "guard_diagnostics")

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun deviceLabel(): String =
        "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim().ifBlank { "Android device" }

    private fun isoTime(timestamp: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return format.format(Date(timestamp))
    }

    private fun displayTime(timestamp: Long): String {
        val format = SimpleDateFormat("dd MMM HH:mm:ss", Locale.US)
        return format.format(Date(timestamp))
    }
}
