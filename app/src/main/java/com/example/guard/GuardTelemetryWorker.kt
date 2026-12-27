package com.example.guard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardCommandAckReq
import com.example.data.remote.GuardEventBatchReq
import com.example.data.remote.GuardHeartbeatReq
import com.example.data.remote.GuardianApiService
import com.example.data.sync.IncidentSyncWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

internal class GuardTelemetryWakeGate {
    private var runningCount = 0
    private var rerunRequested = false

    @Synchronized
    fun markRunning() {
        runningCount += 1
    }

    @Synchronized
    fun requestEnqueue(): Boolean {
        if (runningCount > 0) {
            rerunRequested = true
            return false
        }
        return true
    }

    @Synchronized
    fun markFinished(): Boolean {
        if (runningCount > 0) runningCount -= 1
        if (runningCount > 0) return false
        val rerun = rerunRequested
        rerunRequested = false
        return rerun
    }
}

class GuardTelemetryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runMutex.withLock {
        wakeGate.markRunning()
        try {
            runSync()
        } finally {
            if (wakeGate.markFinished()) {
                scheduleOneTime(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
            }
        }
    }

    private suspend fun runSync(): Result {
        val settings = GuardPreferencesRepository(applicationContext).settingsFlow.first()
        if (settings.armed && settings.autoStart && !GuardController.value.protectionRunning) {
            runCatching {
                GuardAutoRestore.restoreIfArmed(applicationContext, "telemetry", settings)
            }
        }
        val prefs = UserPreferencesRepository(applicationContext).prefsFlow.first()
        if (prefs.accessToken.isBlank()) return Result.success()
        val locationConsent = GuardLocationConsent.isGranted(applicationContext)
        val locationConsentSynced = locationConsent &&
            GuardLocationConsent.syncIfNeeded(applicationContext)
        if (!locationConsent) GuardLocationConsent.purgeLocalLocation(applicationContext)

        val queue = GuardTelemetryQueue(applicationContext)
        val fingerprint = queue.deviceFingerprint()
        val api = GuardianApiService.create(applicationContext)
        val bearer = "Bearer ${prefs.accessToken}"
        val permissions = GuardPermissions.snapshot(applicationContext)

        runCatching {
            val pollMinutesChanged = GuardRemoteConfig.refresh(applicationContext, api)
            if (pollMinutesChanged) schedulePeriodic(applicationContext)
        }
        runCatching { GuardUpdateManager.check(applicationContext, api) }
        GuardPushTokenRegistrar.register(applicationContext)
        runCatching { GuardActivityReporter.flush(applicationContext, api, bearer, fingerprint) }

        return try {
            val heartbeat = api.sendGuardHeartbeat(
                bearer,
                GuardHeartbeatReq(
                    deviceFingerprint = fingerprint,
                    label = "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim()
                        .ifBlank { "Android device" },
                    manufacturer = Build.MANUFACTURER,
                    brand = Build.BRAND,
                    model = Build.MODEL,
                    androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    appVersion = BuildConfig.VERSION_NAME,
                    securityPatch = Build.VERSION.SECURITY_PATCH,
                    secureLock = permissions.secureLock,
                    deviceAdmin = permissions.deviceAdmin,
                    accessibilityEnabled = permissions.accessibility,
                    overlayEnabled = permissions.overlay,
                    notificationListener = permissions.notificationListener,
                    armed = settings.armed,
                    lockdownActive = GuardRuntimeStore(applicationContext).isLockdownActive,
                    protectionServiceRunning = GuardController.value.protectionRunning,
                    simState = simState(),
                    batteryPercent = batteryPercent(),
                    networkType = networkType(),
                    locationSharing = settings.armed &&
                        locationConsent &&
                        locationConsentSynced &&
                        GuardLocationHelper.hasLocationPermission(applicationContext),
                ),
            )
            if (heartbeat.code() == 403) {
                runCatching { GuardPushTokenRegistrar.unregister(applicationContext) }
                GuardCommandAckOutbox(applicationContext).clear()
                runCatching {
                    UserPreferencesRepository(applicationContext).signOut()
                    GuardActivityReporter.clear(applicationContext)
                    GuardNotificationHelper.showBlockedNotification(
                        applicationContext,
                        "Your account is blocked by an administrator. Guardian local protection continues on this device.",
                    )
                }
                return Result.success()
            }
            if (!heartbeat.isSuccessful) {
                return if (heartbeat.code() in 400..499) Result.success() else Result.retry()
            }

            val ackOutbox = GuardCommandAckOutbox(applicationContext)
            flushPendingAcks(api, bearer, ackOutbox)

            runCatching {
                val inbox = api.getNotifications(bearer, unreadOnly = false, limit = 200)
                if (inbox.isSuccessful) {
                    val hiddenIds = AdminNotificationDeleteStore(applicationContext).hiddenIds()
                    val notifications = inbox.body()?.notifications.orEmpty()
                        .filter { it.kind.equals("admin", ignoreCase = true) }
                        .filterNot { it.id in hiddenIds }
                    if (GuardRemoteConfig.current(applicationContext).adminMessagesEnabled) {
                        val unread = notifications.filter { !it.isRead }
                        unread.forEach { notification ->
                            GuardNotificationHelper.showAdminNotification(
                                applicationContext,
                                notification.title,
                                notification.body,
                                notification.id,
                                notification.batchId,
                            )
                            runCatching { api.markNotificationRead(bearer, notification.id) }
                        }
                    }
                    GuardNotificationHelper.reconcileAdminNotifications(
                        applicationContext,
                        notifications.map { it.id }.toSet(),
                    )
                }
            }

            if (!GuardLocationConsent.isGranted(applicationContext)) queue.stripLocation()
            val pendingEvents = queue.pending()
            if (pendingEvents.isNotEmpty()) {
                val eventResponse = api.sendGuardEvents(
                    bearer,
                    GuardEventBatchReq(fingerprint, pendingEvents),
                )
                if (eventResponse.isSuccessful) {
                    queue.remove(pendingEvents.map { it.clientEventId }.toSet())
                }
            }

            val commandsResponse = api.getGuardCommands(bearer, fingerprint)
            if (commandsResponse.isSuccessful) {
                val commandLocationConsent = GuardLocationConsent.isGranted(applicationContext)
                val locationAllowed = GuardLocationHelper.hasLocationPermission(applicationContext)
                val locationEnabled = GuardLocationHelper.isLocationEnabled(applicationContext)
                commandsResponse.body()?.commands.orEmpty().forEach { command ->
                    val decision = GuardRemoteCommandPolicy.evaluate(
                        command = command.command,
                        armed = settings.armed,
                        hasLocationConsent = commandLocationConsent,
                        hasLocationPermission = locationAllowed,
                        locationEnabled = locationEnabled,
                    )
                    when (decision.action) {
                        GuardRemoteCommandPolicy.Action.CHECKIN -> {
                            IncidentSyncWorker.enqueue(applicationContext)
                            acknowledge(
                                api,
                                bearer,
                                ackOutbox,
                                command.id,
                                GuardCommandAckReq(
                                    deviceFingerprint = fingerprint,
                                    status = "acknowledged",
                                    result = "check-in requested; local sync enqueued",
                                    error = null,
                                ),
                            )
                        }
                        GuardRemoteCommandPolicy.Action.LOCATION_PING -> {
                            val uploaded = GuardLocationUploader.uploadCurrent(
                                applicationContext,
                                "command",
                            )
                            acknowledge(
                                api,
                                bearer,
                                ackOutbox,
                                command.id,
                                GuardCommandAckReq(
                                    deviceFingerprint = fingerprint,
                                    status = if (uploaded) "acknowledged" else "failed",
                                    result = if (uploaded) "location ping uploaded" else null,
                                    error = if (uploaded) null else "Unable to obtain or upload location",
                                ),
                            )
                        }
                        GuardRemoteCommandPolicy.Action.SYNC_NOW -> {
                            IncidentSyncWorker.enqueue(applicationContext)
                            acknowledge(
                                api,
                                bearer,
                                ackOutbox,
                                command.id,
                                GuardCommandAckReq(
                                    deviceFingerprint = fingerprint,
                                    status = "acknowledged",
                                    result = "remote sync requested; uploads enqueued",
                                    error = null,
                                ),
                            )
                        }
                        GuardRemoteCommandPolicy.Action.ENGAGE_LOCKDOWN -> {
                            val engaged = runCatching {
                                GuardLockdownController.engage(
                                    applicationContext,
                                    GuardTriggerSource.REMOTE,
                                    "admin_command",
                                    null,
                                )
                            }.isSuccess
                            acknowledge(
                                api,
                                bearer,
                                ackOutbox,
                                command.id,
                                GuardCommandAckReq(
                                    deviceFingerprint = fingerprint,
                                    status = if (engaged) "acknowledged" else "failed",
                                    result = if (engaged) "lockdown engaged by administrator" else null,
                                    error = if (engaged) null else "Unable to engage lockdown",
                                ),
                            )
                        }
                        GuardRemoteCommandPolicy.Action.END_LOCKDOWN -> {
                            val released = runCatching {
                                GuardLockdownController.release(
                                    applicationContext,
                                    releasedBy = "administrator",
                                )
                            }.isSuccess
                            acknowledge(
                                api,
                                bearer,
                                ackOutbox,
                                command.id,
                                GuardCommandAckReq(
                                    deviceFingerprint = fingerprint,
                                    status = if (released) "acknowledged" else "failed",
                                    result = if (released) "lockdown released by administrator" else null,
                                    error = if (released) null else "Unable to release lockdown",
                                ),
                            )
                        }
                        GuardRemoteCommandPolicy.Action.STOP_SIREN -> {
                            val stopped = runCatching {
                                GuardServiceController.stopSiren(applicationContext)
                            }.isSuccess
                            acknowledge(
                                api,
                                bearer,
                                ackOutbox,
                                command.id,
                                GuardCommandAckReq(
                                    deviceFingerprint = fingerprint,
                                    status = if (stopped) "acknowledged" else "failed",
                                    result = if (stopped) "siren stopped by administrator" else null,
                                    error = if (stopped) null else "Unable to stop siren",
                                ),
                            )
                        }
                        GuardRemoteCommandPolicy.Action.REJECT -> acknowledge(
                            api,
                            bearer,
                            ackOutbox,
                            command.id,
                            GuardCommandAckReq(
                                deviceFingerprint = fingerprint,
                                status = "rejected",
                                result = null,
                                error = decision.reason ?: "Command rejected",
                            ),
                        )
                    }
                }
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun acknowledge(
        api: GuardianApiService,
        bearer: String,
        outbox: GuardCommandAckOutbox,
        commandId: String,
        body: GuardCommandAckReq,
    ) {
        outbox.add(commandId, body)
        if (!submitAck(api, bearer, outbox, commandId, body)) {
            enqueue(applicationContext)
        }
    }

    private suspend fun flushPendingAcks(
        api: GuardianApiService,
        bearer: String,
        outbox: GuardCommandAckOutbox,
    ) {
        outbox.pending().forEach { pending ->
            submitAck(api, bearer, outbox, pending.commandId, pending.request)
        }
    }

    private suspend fun submitAck(
        api: GuardianApiService,
        bearer: String,
        outbox: GuardCommandAckOutbox,
        commandId: String,
        body: GuardCommandAckReq,
    ): Boolean {
        val settled = runCatching {
            val response = api.acknowledgeGuardCommand(bearer, commandId, body)
            response.isSuccessful || isTerminalAckFailure(response.code())
        }.getOrDefault(false)
        if (settled) outbox.remove(commandId)
        return settled
    }

    private fun isTerminalAckFailure(code: Int): Boolean =
        code in 400..499 && code !in setOf(401, 408, 429)

    private fun simState(): String? {
        return try {
            val tm = applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: return null
            when (tm.simState) {
                TelephonyManager.SIM_STATE_ABSENT -> "absent"
                TelephonyManager.SIM_STATE_READY -> "ready"
                TelephonyManager.SIM_STATE_PIN_REQUIRED -> "pin_required"
                TelephonyManager.SIM_STATE_PUK_REQUIRED -> "puk_required"
                TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "network_locked"
                TelephonyManager.SIM_STATE_UNKNOWN -> "unknown"
                else -> "present"
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun batteryPercent(): Int? {
        return try {
            val bm = applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        } catch (_: Exception) {
            null
        }
    }

    private fun networkType(): String? {
        return try {
            val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return null
            val network = cm.activeNetwork ?: return "offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
                else -> "other"
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val WORK_NAME = "guard_telemetry_sync"
        private const val PERIODIC_WORK_NAME = "guard_telemetry_periodic"
        private val runMutex = Mutex()
        private val wakeGate = GuardTelemetryWakeGate()

        fun enqueue(context: Context) {
            val appContext = context.applicationContext
            if (!wakeGate.requestEnqueue()) return
            scheduleOneTime(appContext, ExistingWorkPolicy.REPLACE)
        }

        private fun scheduleOneTime(context: Context, policy: ExistingWorkPolicy) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = OneTimeWorkRequestBuilder<GuardTelemetryWorker>()
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(WORK_NAME, policy, request)
            }
        }

        fun schedulePeriodic(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val minutes = GuardRemoteConfig.current(context).commandPollMinutes.toLong()
                val request = PeriodicWorkRequestBuilder<GuardTelemetryWorker>(minutes, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }
        }
    }
}
