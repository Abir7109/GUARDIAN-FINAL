package com.example.guard

import android.content.Context
import com.example.data.remote.AppConfigRes
import com.example.data.remote.GuardianApiService

object GuardRemoteConfig {
    private const val PREFS = "guard_remote_config"
    private const val KEY_POLL = "command_poll_minutes"

    data class Values(
        val commandPollMinutes: Int = 15,
        val forceUpdateMessage: String = "",
        val maintenanceBanner: String = "",
        val adminMessagesEnabled: Boolean = true,
        val photoCaptureDefault: Boolean = true,
    )

    fun current(context: Context): Values {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Values(
            commandPollMinutes = prefs.getInt(KEY_POLL, 15).coerceIn(5, 60),
            forceUpdateMessage = prefs.getString("force_update_message", "").orEmpty(),
            maintenanceBanner = prefs.getString("maintenance_banner", "").orEmpty(),
            adminMessagesEnabled = prefs.getBoolean("admin_messages_enabled", true),
            photoCaptureDefault = prefs.getBoolean("photo_capture_default", true),
        )
    }

    fun save(context: Context, config: AppConfigRes): Boolean {
        val normalizedPoll = config.commandPollMinutes.coerceIn(5, 60)
        val changed = current(context).commandPollMinutes != normalizedPoll
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_POLL, normalizedPoll)
            .putString("force_update_message", config.forceUpdateMessage)
            .putString("maintenance_banner", config.maintenanceBanner)
            .putBoolean("admin_messages_enabled", config.adminMessagesEnabled)
            .putBoolean("photo_capture_default", config.photoCaptureDefault)
            .apply()
        return changed
    }

    suspend fun refresh(
        context: Context,
        api: GuardianApiService = GuardianApiService.create(context),
    ): Boolean {
        val response = runCatching { api.getAppConfig() }.getOrNull()
        if (response == null || !response.isSuccessful) return false
        return response.body()?.let { save(context, it) } ?: false
    }
}
