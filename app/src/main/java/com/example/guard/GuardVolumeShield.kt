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
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + GuardCoroutines.logHandler("GuardVolumeShield"),
    )
    private val lockedStreams = intArrayOf(
        AudioManager.STREAM_ALARM,
        AudioManager.STREAM_MUSIC,
    )

    data class VolumeLevel(
        val stream: Int,
        val index: Int,
        val muted: Boolean,
    )

    fun isShieldActive(context: Context): Boolean {
        val state = GuardController.value
        if (state.sirenActive || state.alarmActive || state.lockdownActive) return true
        val store = GuardRuntimeStore(context)
        return store.isAlarmActive || store.isLockdownActive
    }

    fun isPowerGuardActive(context: Context): Boolean =
        GuardController.value.armed || isShieldActive(context)

    fun isVolumeKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE

    fun isHardwareKey(keyCode: Int): Boolean = keyCode != KeyEvent.KEYCODE_UNKNOWN

    fun shouldConsume(context: Context, keyCode: Int): Boolean =
        isHardwareKey(keyCode) && isShieldActive(context)

    fun onConsumed(context: Context, keyCode: Int) {
        if (isVolumeKey(keyCode)) {
            enforceMaximumOutputVolume(context)
        }
        val keyName = keyName(keyCode)
        val now = System.currentTimeMillis()
        val last = lastBlockLogAt.get()
        if (now - last < LOG_COOLDOWN_MS) return
        if (!lastBlockLogAt.compareAndSet(last, now)) return

        val appContext = context.applicationContext
        GuardEventLogger.logAsync(
            appContext,
            GuardEventLogger.Types.HARDWARE_BUTTON_BLOCKED,
            "Hardware button ($keyName) blocked while the alarm is active",
        )
        scope.launch {
            GuardTelemetryQueue(appContext).record(
                eventType = "hardware_button_blocked",
                severity = "warning",
                source = "hardware",
                note = "Hardware button blocked during an active alarm",
                metadata = mapOf("key" to keyName),
            )
            GuardTelemetryWorker.enqueue(appContext)
        }
    }

    private fun keyName(keyCode: Int): String = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_DOWN -> "volume_down"
        KeyEvent.KEYCODE_VOLUME_UP -> "volume_up"
        KeyEvent.KEYCODE_VOLUME_MUTE -> "volume_mute"
        KeyEvent.KEYCODE_POWER -> "power"
        KeyEvent.KEYCODE_HOME -> "home"
        KeyEvent.KEYCODE_BACK -> "back"
        KeyEvent.KEYCODE_MENU -> "menu"
        KeyEvent.KEYCODE_APP_SWITCH -> "app_switch"
        KeyEvent.KEYCODE_CAMERA -> "camera"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "media_play_pause"
        KeyEvent.KEYCODE_MEDIA_NEXT -> "media_next"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "media_previous"
        else -> "key_$keyCode"
    }

    fun captureVolumeLevels(context: Context): List<VolumeLevel> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptyList()
        val levels = mutableListOf<VolumeLevel>()
        for (stream in lockedStreams) {
            try {
                val index = am.getStreamVolume(stream)
                val muted = try {
                    @Suppress("DEPRECATION")
                    am.isStreamMute(stream)
                } catch (_: Exception) {
                    false
                }
                levels += VolumeLevel(stream = stream, index = index, muted = muted)
            } catch (_: Exception) {
            }
        }
        return levels
    }

    fun restoreVolumeLevels(context: Context, levels: List<VolumeLevel>) {
        if (levels.isEmpty()) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        levels.forEach { level ->
            try {
                am.setStreamVolume(level.stream, level.index, 0)
                @Suppress("DEPRECATION")
                if (am.isStreamMute(level.stream) != level.muted) {
                    @Suppress("DEPRECATION")
                    am.setStreamMute(level.stream, level.muted)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun raiseAlarmVolume(context: Context) {
        enforceMaximumOutputVolume(context)
    }

    fun enforceMaximumOutputVolume(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        lockedStreams.forEach { stream ->
            try {
                enforceStreamMax(am, stream)
            } catch (_: Exception) {
            }
        }
    }

    private fun enforceStreamMax(am: AudioManager, stream: Int) {
        val max = am.getStreamMaxVolume(stream)
        if (am.getStreamVolume(stream) < max) {
            am.setStreamVolume(stream, max, 0)
            if (am.getStreamVolume(stream) < max) {
                for (attempt in 0..max) {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, 0)
                    if (am.getStreamVolume(stream) >= max) break
                }
            }
        }
        @Suppress("DEPRECATION")
        if (am.isStreamMute(stream)) {
            @Suppress("DEPRECATION")
            am.setStreamMute(stream, false)
        }
        if (am.getStreamVolume(stream) < max) {
            am.setStreamVolume(stream, max, 0)
        }
    }
}
