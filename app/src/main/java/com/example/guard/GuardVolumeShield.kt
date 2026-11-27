package com.example.guard

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

object GuardVolumeShield {
    private const val LOG_COOLDOWN_MS = 10_000L
    private val lastBlockLogAt = AtomicLong(0L)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isShieldActive(context: Context): Boolean {
        val state = GuardController.value
        if (state.sirenActive || state.alarmActive || state.lockdownActive) return true
        val store = GuardRuntimeStore(context)
        return store.isAlarmActive || store.isLockdownActive
    }

    fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE

    fun shouldConsume(context: Context, keyCode: Int): Boolean =
        isVolumeKey(keyCode) && isShieldActive(context)

    fun onConsumed(context: Context, keyCode: Int) {
        raiseAlarmVolume(context)
        val now = System.currentTimeMillis()
        val last = lastBlockLogAt.get()
        if (now - last < LOG_COOLDOWN_MS) return
        if (!lastBlockLogAt.compareAndSet(last, now)) return

        val appContext = context.applicationContext
        val keyName = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> "volume_down"
            KeyEvent.KEYCODE_VOLUME_UP -> "volume_up"
            else -> "volume_mute"
        }
        GuardEventLogger.logAsync(
            appContext,
            GuardEventLogger.Types.VOLUME_BLOCKED,
            "Volume key ($keyName) blocked while the alarm is active",
        )
        scope.launch {
            GuardTelemetryQueue(appContext).record(
                eventType = "volume_key_blocked",
                severity = "warning",
                source = "volume",
                note = "Hardware volume key blocked during an active alarm",
                metadata = mapOf("key" to keyName),
            )
            GuardTelemetryWorker.enqueue(appContext)
        }
    }

    fun raiseAlarmVolume(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (am.getStreamVolume(AudioManager.STREAM_ALARM) < max) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            }
            @Suppress("DEPRECATION")
            if (am.isStreamMute(AudioManager.STREAM_ALARM)) {
                @Suppress("DEPRECATION")
                am.setStreamMute(AudioManager.STREAM_ALARM, false)
            }
        } catch (_: Exception) {
        }
    }
}
