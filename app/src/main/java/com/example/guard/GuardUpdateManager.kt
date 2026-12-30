package com.example.guard

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.data.remote.AppReleaseDto
import com.example.data.remote.AppVersionRes
import com.example.data.remote.GuardianApiService
import java.io.File

object GuardUpdateManager {
    private const val PREFS = "guard_update_state"
    private const val KEY_REQUIRED = "required"
    private const val KEY_VERSION_CODE = "version_code"
    private const val KEY_VERSION_NAME = "version_name"
    private const val KEY_APK_URL = "apk_url"
    private const val KEY_SHA256 = "sha256"
    private const val KEY_MESSAGE = "message"
    private const val KEY_RELEASE_NOTES = "release_notes"

    data class AvailableUpdate(
        val required: Boolean,
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String?,
        val message: String,
        val releaseNotes: String = "",
    )

    fun requiredUpdate(context: Context): AvailableUpdate? {
        val update = storedUpdate(context) ?: return null
        return update.takeIf { it.required && it.versionCode > BuildConfig.VERSION_CODE }
    }

    fun storedUpdate(context: Context): AvailableUpdate? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val versionCode = prefs.getInt(KEY_VERSION_CODE, 0)
        val apkUrl = prefs.getString(KEY_APK_URL, null).orEmpty()
        if (versionCode <= 0 || apkUrl.isBlank()) return null
        return AvailableUpdate(
            required = prefs.getBoolean(KEY_REQUIRED, false),
            versionCode = versionCode,
            versionName = prefs.getString(KEY_VERSION_NAME, "").orEmpty(),
            apkUrl = apkUrl,
            sha256 = prefs.getString(KEY_SHA256, null),
            message = prefs.getString(KEY_MESSAGE, "").orEmpty(),
            releaseNotes = prefs.getString(KEY_RELEASE_NOTES, "").orEmpty(),
        )
    }

    suspend fun check(
        context: Context,
        api: GuardianApiService = GuardianApiService.create(context),
    ): AppVersionRes? {
        val response = runCatching {
            api.getAppVersion(versionCode = BuildConfig.VERSION_CODE)
        }.getOrNull() ?: return null
        if (!response.isSuccessful) return null
        val body = response.body() ?: return null
        val latest = body.latest
        if (!body.updateAvailable || latest == null || latest.versionCode <= BuildConfig.VERSION_CODE) {
            clear(context)
            return body
        }
        store(context, update = latest, force = body.forceUpdate, message = body.message)
        val downloaded = apkFile(context, latest.versionCode)
        if (!downloaded.isFile || downloaded.length() <= 0) {
            GuardUpdateDownloadWorker.enqueue(context, latest, body.forceUpdate)
        }
        return body
    }

    fun startDownload(context: Context) {
        val update = storedUpdate(context) ?: return
        GuardUpdateDownloadWorker.enqueue(
            context = context,
            release = AppReleaseDto(
                versionCode = update.versionCode,
                versionName = update.versionName,
                apkUrl = update.apkUrl,
                sha256 = update.sha256,
            ),
            force = update.required,
        )
    }

    fun apkFile(context: Context, versionCode: Int): File {
        return File(File(context.cacheDir, "updates"), "guardian-$versionCode.apk")
    }

    fun installOrDownload(context: Context) {
        val update = storedUpdate(context) ?: return
        val file = apkFile(context, update.versionCode)
        if (file.isFile && file.length() > 0) {
            runCatching { context.startActivity(installIntent(context, file)) }
                .onSuccess {
                    GuardUpdateRecovery.prepareForUpdate(context, update.versionCode)
                }
                .onFailure {
                    GuardRemoteLogger.logWarn(
                        context,
                        "update",
                        "Unable to open installer: ${it.javaClass.simpleName}",
                    )
                }
        } else {
            startDownload(context)
        }
    }

    fun installIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun store(context: Context, update: AppReleaseDto, force: Boolean, message: String?) {
        val resolvedMessage = message?.takeIf { it.isNotBlank() }
            ?: GuardRemoteConfig.current(context).forceUpdateMessage
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_REQUIRED, force)
            .putInt(KEY_VERSION_CODE, update.versionCode)
            .putString(KEY_VERSION_NAME, update.versionName)
            .putString(KEY_APK_URL, update.apkUrl)
            .putString(KEY_SHA256, update.sha256)
            .putString(KEY_MESSAGE, resolvedMessage)
            .putString(KEY_RELEASE_NOTES, update.releaseNotes)
            .apply()
    }

    private fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
