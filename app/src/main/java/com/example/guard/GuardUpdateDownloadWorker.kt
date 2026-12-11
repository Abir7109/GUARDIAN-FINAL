package com.example.guard

import android.content.Context
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.remote.AppReleaseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class GuardUpdateDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val apkUrl = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val versionCode = inputData.getInt(KEY_VERSION_CODE, 0)
        val versionName = inputData.getString(KEY_VERSION_NAME) ?: "update"
        val expectedSha = inputData.getString(KEY_SHA256).orEmpty()
        if (versionCode <= 0) return@withContext Result.failure()

        val directory = File(applicationContext.cacheDir, "updates").apply { mkdirs() }
        val target = File(directory, "guardian-$versionCode.apk")
        if (target.isFile && target.length() > 0) {
            notifyReady(target, versionName)
            return@withContext Result.success()
        }

        val partial = File(directory, "guardian-$versionCode.apk.part")
        val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
        try {
            client.newCall(Request.Builder().url(apkUrl).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext Result.retry()
                val body = response.body ?: return@withContext Result.retry()
                partial.outputStream().use { output ->
                    body.byteStream().copyTo(output)
                }
            }
            if (expectedSha.isNotBlank() && !sha256(partial).equals(expectedSha, ignoreCase = true)) {
                partial.delete()
                GuardRemoteLogger.logWarn(
                    applicationContext,
                    "update",
                    "Downloaded update failed SHA-256 verification",
                )
                return@withContext Result.failure()
            }
            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }
            notifyReady(target, versionName)
            Result.success()
        } catch (_: IOException) {
            partial.delete()
            Result.retry()
        } catch (_: Exception) {
            partial.delete()
            Result.failure()
        }
    }

    private fun notifyReady(file: File, versionName: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                applicationContext,
                "${applicationContext.packageName}.fileprovider",
                file,
            )
            GuardNotificationHelper.showUpdateReady(applicationContext, versionName, uri)
        }.onFailure {
            GuardRemoteLogger.logWarn(
                applicationContext,
                "update",
                "Unable to post update-ready notification: ${it.javaClass.simpleName}",
            )
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val WORK_NAME = "guard_update_download"
        private const val KEY_URL = "apk_url"
        private const val KEY_VERSION_CODE = "version_code"
        private const val KEY_VERSION_NAME = "version_name"
        private const val KEY_SHA256 = "sha256"

        fun enqueue(context: Context, release: AppReleaseDto, force: Boolean) {
            runCatching {
                val data = Data.Builder()
                    .putString(KEY_URL, release.apkUrl)
                    .putInt(KEY_VERSION_CODE, release.versionCode)
                    .putString(KEY_VERSION_NAME, release.versionName)
                    .putString(KEY_SHA256, release.sha256)
                    .build()
                val request = OneTimeWorkRequestBuilder<GuardUpdateDownloadWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build(),
                    )
                    .setInputData(data)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    WORK_NAME,
                    ExistingWorkPolicy.KEEP,
                    request,
                )
                GuardRemoteLogger.logInfo(
                    context,
                    "update",
                    "Update download scheduled",
                    mapOf(
                        "version_code" to release.versionCode.toString(),
                        "version_name" to release.versionName,
                        "force" to force.toString(),
                    ),
                )
            }
        }
    }
}
