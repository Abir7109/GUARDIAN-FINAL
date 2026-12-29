package com.example.guard

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

object GuardVolumeShield {
    private const val LOG_COOLDOWN_MS = 10_000L
    private const val CHORD_LOG_COOLDOWN_MS = 5_000L
    private const val CHORD_KEY_STALE_MS = 15_000L
    private val lastBlockLogAt = AtomicLong(0L)
    private val lastChordLogAt = AtomicLong(0L)
    @Volatile
    private var lastChordLogged = HardwareChord.NONE
    private val heldChordKeys = mutableMapOf<Int, Long>()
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

    enum class HardwareChord(val id: String) {
        NONE("none"),
        POWER_VOLUME_UP("power_volume_up"),
        POWER_VOLUME_DOWN("power_volume_down"),
        THREE_BUTTON("power_volume_up_volume_down"),
    }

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

    @Synchronized
    fun trackHardwareKey(
        keyCode: Int,
        action: Int,
        nowMillis: Long = SystemClock.uptimeMillis(),
    ): HardwareChord {
        if (!isChordKey(keyCode)) return HardwareChord.NONE
        when (action) {
            KeyEvent.ACTION_DOWN -> {
                if (!heldChordKeys.containsKey(keyCode)) heldChordKeys[keyCode] = nowMillis
            }
            KeyEvent.ACTION_UP -> heldChordKeys.remove(keyCode)
        }
        val iterator = heldChordKeys.entries.iterator()
        while (iterator.hasNext()) {
            if (nowMillis - iterator.next().value > CHORD_KEY_STALE_MS) iterator.remove()
        }
        val hasPower = heldChordKeys.containsKey(KeyEvent.KEYCODE_POWER)
        val hasVolumeUp = heldChordKeys.containsKey(KeyEvent.KEYCODE_VOLUME_UP)
        val hasVolumeDown = heldChordKeys.containsKey(KeyEvent.KEYCODE_VOLUME_DOWN)
        return when {
            hasPower && hasVolumeUp && hasVolumeDown -> HardwareChord.THREE_BUTTON
            hasPower && hasVolumeUp -> HardwareChord.POWER_VOLUME_UP
            hasPower && hasVolumeDown -> HardwareChord.POWER_VOLUME_DOWN
            else -> HardwareChord.NONE
        }
    }

    @Synchronized
    fun resetHardwareChord() {
        heldChordKeys.clear()
    }

    fun isChordKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_POWER ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    fun onChordBlocked(context: Context, chord: HardwareChord) {
        if (chord == HardwareChord.NONE) return
        val now = System.currentTimeMillis()
        val last = lastChordLogAt.get()
        if (chord == lastChordLogged && now - last < CHORD_LOG_COOLDOWN_MS) return
        if (!lastChordLogAt.compareAndSet(last, now)) return
        lastChordLogged = chord

        val appContext = context.applicationContext
        val description = "Power/volume hardware key combo (${chord.id}) blocked while the alarm is active"
        GuardEventLogger.logAsync(
            appContext,
            GuardEventLogger.Types.HARDWARE_BUTTON_BLOCKED,
            description,
        )
        scope.launch {
            GuardTelemetryQueue(appContext).record(
                eventType = "hardware_button_blocked",
                severity = "critical",
                source = "hardware",
                note = description,
                metadata = mapOf(
                    "key" to chord.id,
                    "chord" to chord.id,
                    "three_button_combo" to (chord == HardwareChord.THREE_BUTTON).toString(),
                ),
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
