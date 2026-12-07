package com.example.guard.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.GuardianApplication
import com.example.MainActivity
import com.example.R
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardEventLogger
import com.example.guard.GuardEmergencyLauncher
import com.example.guard.GuardForegroundStarter
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardRemoteLogger
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardSmsSender
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardVolumeShield

class GuardSirenService : Service() {
    private var foregroundStarted = false
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private var streamVolumeReceiverRegistered = false
    private var volumeObserverRegistered = false
    private var screenOffReceiverRegistered = false
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var lastScreenReassertLogAt = 0L
    private val runtimeStore by lazy { GuardRuntimeStore(this) }
    private var volumeSnapshot: List<GuardVolumeShield.VolumeLevel> = emptyList()
    private var mediaSession: MediaSession? = null
    private var silentMediaTrack: AudioTrack? = null
    private var audioDeviceCallbackRegistered = false

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            routePlayerToSpeaker()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            routePlayerToSpeaker()
        }
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            if (!GuardController.value.sirenActive &&
                !GuardController.value.alarmActive &&
                !GuardController.value.lockdownActive &&
                !runtimeStore.isAlarmActive &&
                !runtimeStore.isLockdownActive
            ) {
                return
            }
            handler.postDelayed({ reassertAlarmAfterScreenOff() }, SCREEN_REASSERT_DELAY_MS)
        }
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            raiseAlarmVolume()
        }
    }

    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (uri == null ||
                uri == Settings.System.getUriFor(ALARM_VOLUME_SETTING) ||
                uri == Settings.System.getUriFor(MUSIC_VOLUME_SETTING)
            ) {
                raiseAlarmVolume()
            }
        }
    }

    private val volumeGuard = object : Runnable {
        override fun run() {
            raiseAlarmVolume()
            handler.postDelayed(this, VOLUME_GUARD_INTERVAL_MS)
        }
    }

    private val autoStopRunnable = Runnable {
        stopEverything()
        GuardRuntimeStore(this).clearAlarm()
        GuardNotificationHelper.cancelAlarmNotification(this)
    }

    override fun onCreate() {
        super.onCreate()
        GuardNotificationHelper.createChannels(this)
        if (!startForegroundNotification()) {
            stopSelf()
            return
        }
        foregroundStarted = true
        captureVolumeLevels()
        acquireWakeLock()
        requestAlarmFocus()
        startPlayback()
        startVolumeKeyInterception()
        registerAudioDeviceGuard()
        startVibration()
        registerVolumeGuard()
        registerScreenOffGuard()
        GuardEventLogger.logAsync(this, GuardEventLogger.Types.SIREN_STARTED, "Siren and vibration started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundStarted) return START_NOT_STICKY
        if (intent?.action == GuardConstants.ACTION_STOP_SIREN) {
            stopEverything()
            return START_NOT_STICKY
        }
        GuardController.setSirenActive(true)
        val sourceName = intent?.getStringExtra(GuardConstants.EXTRA_TRIGGER_SOURCE)
        if (sourceName != null) {
            GuardEventLogger.logAsync(
                this,
                GuardEventLogger.Types.SIREN_STARTED,
                "Siren started for $sourceName",
            )
        }
        handler.removeCallbacks(autoStopRunnable)
        val autoStopMs = intent?.getLongExtra(GuardConstants.EXTRA_AUTO_STOP_MS, 0L) ?: 0L
        if (autoStopMs > 0L) {
            handler.postDelayed(autoStopRunnable, autoStopMs)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startPlayback() {
        try {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            player = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                setVolume(1f, 1f)
                resources.openRawResourceFd(R.raw.guard_siren).use { descriptor ->
                    setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                    isLooping = true
                    prepare()
                }
            }
            routePlayerToSpeaker()
            player?.start()
            GuardRemoteLogger.logInfo(
                this,
                "siren",
                "Siren playback started",
                mapOf("playing" to (player?.isPlaying == true).toString()),
            )
        } catch (e: Exception) {
            player?.release()
            player = null
            GuardRemoteLogger.logError(
                this,
                "siren",
                "Siren playback failed: ${e.javaClass.simpleName}",
                mapOf("detail" to (e.message ?: "")),
            )
        }
        raiseAlarmVolume()
        handler.post(volumeGuard)
    }

    private fun routePlayerToSpeaker() {
        try {
            val am = audioManager
                ?: (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                ?: return
            audioManager = am
            val speaker = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?: return
            player?.setPreferredDevice(speaker)
        } catch (_: Exception) {
        }
    }

    private fun startVolumeKeyInterception() {
        if (mediaSession != null) return
        var session: MediaSession? = null
        try {
            session = MediaSession(this, MEDIA_SESSION_TAG)
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "Guardian siren active")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "Emergency mode")
                    .build(),
            )
            session.setCallback(object : MediaSession.Callback() {})
            session.setPlaybackToRemote(
                object : VolumeProvider(
                    VolumeProvider.VOLUME_CONTROL_ABSOLUTE,
                    INTERCEPTED_MEDIA_VOLUME,
                    INTERCEPTED_MEDIA_VOLUME,
                ) {
                    override fun onSetVolumeTo(volume: Int) {
                        setCurrentVolume(INTERCEPTED_MEDIA_VOLUME)
                        handler.post {
                            GuardVolumeShield.onConsumed(
                                applicationContext,
                                KeyEvent.KEYCODE_VOLUME_MUTE,
                            )
                        }
                    }

                    override fun onAdjustVolume(direction: Int) {
                        val keyCode = when {
                            direction < 0 -> KeyEvent.KEYCODE_VOLUME_DOWN
                            direction > 0 -> KeyEvent.KEYCODE_VOLUME_UP
                            else -> KeyEvent.KEYCODE_VOLUME_MUTE
                        }
                        setCurrentVolume(INTERCEPTED_MEDIA_VOLUME)
                        handler.post {
                            GuardVolumeShield.onConsumed(applicationContext, keyCode)
                        }
                    }
                },
            )
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY_PAUSE)
                    .setState(
                        PlaybackState.STATE_PLAYING,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                        1f,
                        SystemClock.elapsedRealtime(),
                    )
                    .build(),
            )
            session.isActive = true
            mediaSession = session
            startSilentMediaPlayback()
        } catch (_: Exception) {
            try {
                session?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun startSilentMediaPlayback() {
        if (silentMediaTrack != null) return
        var track: AudioTrack? = null
        try {
            val sampleRate = SILENT_TRACK_SAMPLE_RATE
            val channelMask = AudioFormat.CHANNEL_OUT_MONO
            val minBufferBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val bufferBytes = if (minBufferBytes > 0) {
                minBufferBytes.coerceAtLeast(SILENT_TRACK_MIN_BUFFER_BYTES)
            } else {
                SILENT_TRACK_MIN_BUFFER_BYTES * 2
            }
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelMask)
                        .build(),
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            val silence = ShortArray(bufferBytes / 2)
            val written = track.write(silence, 0, silence.size)
            if (written <= 0) {
                track.release()
                return
            }
            track.setLoopPoints(0, written, -1)
            track.play()
            silentMediaTrack = track
        } catch (_: Exception) {
            try {
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun registerAudioDeviceGuard() {
        if (audioDeviceCallbackRegistered) return
        try {
            val am = audioManager
                ?: (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                ?: return
            audioManager = am
            am.registerAudioDeviceCallback(audioDeviceCallback, handler)
            audioDeviceCallbackRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterAudioDeviceGuard() {
        if (!audioDeviceCallbackRegistered) return
        try {
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Exception) {
        }
        audioDeviceCallbackRegistered = false
    }

    private fun stopVolumeKeyInterception() {
        val session = mediaSession
        mediaSession = null
        try {
            session?.isActive = false
        } catch (_: Exception) {
        }
        try {
            session?.release()
        } catch (_: Exception) {
        }
        val track = silentMediaTrack
        silentMediaTrack = null
        try {
            track?.stop()
        } catch (_: Exception) {
        }
        try {
            track?.release()
        } catch (_: Exception) {
        }
    }

    private fun requestAlarmFocus() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioManager = am
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attributes)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { change ->
                        if (change == AudioManager.AUDIOFOCUS_LOSS ||
                            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                        ) {
                            handler.postDelayed({ raiseAlarmVolume() }, 250L)
                        }
                    }
                    .build()
                focusRequest = request
                am.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (_: Exception) {
        }
    }

    private fun abandonAlarmFocus() {
        try {
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {
        }
    }

    private fun captureVolumeLevels() {
        if (volumeSnapshot.isNotEmpty()) return
        volumeSnapshot = GuardVolumeShield.captureVolumeLevels(this)
    }

    private fun restoreVolumeLevels() {
        if (volumeSnapshot.isEmpty()) return
        GuardVolumeShield.restoreVolumeLevels(this, volumeSnapshot)
        volumeSnapshot = emptyList()
    }

    private fun raiseAlarmVolume() {
        GuardVolumeShield.enforceMaximumOutputVolume(this)
    }

    private fun startVibration() {
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = vib
            val pattern = longArrayOf(0L, 800L, 400L, 800L, 400L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(pattern, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun registerVolumeGuard() {
        try {
            val filter = IntentFilter().apply {
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
                addAction("android.media.MASTER_MUTE_CHANGED_ACTION")
            }
            ContextCompat.registerReceiver(this, volumeReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            streamVolumeReceiverRegistered = true
        } catch (_: Exception) {
        }
        try {
            contentResolver.registerContentObserver(
                Settings.System.getUriFor(ALARM_VOLUME_SETTING),
                false,
                volumeObserver,
            )
            contentResolver.registerContentObserver(
                Settings.System.getUriFor(MUSIC_VOLUME_SETTING),
                false,
                volumeObserver,
            )
            volumeObserverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun registerScreenOffGuard() {
        if (screenOffReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            screenOffReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun stopScreenOffGuard() {
        if (screenOffReceiverRegistered) {
            try {
                unregisterReceiver(screenOffReceiver)
            } catch (_: Exception) {
            }
            screenOffReceiverRegistered = false
        }
        try {
            if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
        } catch (_: Exception) {
        }
        screenWakeLock = null
    }

    private fun reassertAlarmAfterScreenOff() {
        if (!GuardController.value.sirenActive &&
            !GuardController.value.alarmActive &&
            !GuardController.value.lockdownActive &&
            !runtimeStore.isAlarmActive &&
            !runtimeStore.isLockdownActive
        ) {
            return
        }
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            @Suppress("DEPRECATION")
            val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE
            if (screenWakeLock?.isHeld == true) screenWakeLock?.release()
            screenWakeLock = pm?.newWakeLock(flags, "Guardian:SirenScreen")?.apply {
                acquire(SCREEN_WAKE_TIMEOUT_MS)
            }
        } catch (_: Exception) {
        }
        GuardEmergencyLauncher.bringToFront(this)
        val now = System.currentTimeMillis()
        if (now - lastScreenReassertLogAt >= SCREEN_REASSERT_LOG_COOLDOWN_MS) {
            lastScreenReassertLogAt = now
            GuardEventLogger.logAsync(
                this,
                GuardEventLogger.Types.HARDWARE_BUTTON_BLOCKED,
                "Power-button screen-off reasserted during alarm",
            )
            GuardRemoteLogger.logInfo(
                this,
                "power",
                "Screen-off during emergency; alarm and screen reasserted",
            )
        }
    }

    private fun stopVolumeGuard() {
        handler.removeCallbacks(volumeGuard)
        if (streamVolumeReceiverRegistered) {
            try {
                unregisterReceiver(volumeReceiver)
            } catch (_: Exception) {
            }
            streamVolumeReceiverRegistered = false
        }
        if (volumeObserverRegistered) {
            try {
                contentResolver.unregisterContentObserver(volumeObserver)
            } catch (_: Exception) {
            }
            volumeObserverRegistered = false
        }
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Guardian:Siren").apply {
                acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun startForegroundNotification(): Boolean {
        val open = PendingIntent.getActivity(
            this,
            8201,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, GuardConstants.CHANNEL_SIREN)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Guardian siren active")
            .setContentText("Open Guardian and enter your PIN to silence")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
        val types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            listOf(0)
        }
        val started = GuardForegroundStarter.start(
            this,
            GuardConstants.NOTIFICATION_ID_SIREN,
            notification,
            types,
        )
        if (!started) {
            GuardEventLogger.logAsync(
                this,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Siren foreground notification failed",
            )
            Log.w(TAG, "Unable to start siren foreground notification")
        }
        return started
    }

    private fun stopEverything() {
        stopVolumeGuard()
        stopScreenOffGuard()
        stopVolumeKeyInterception()
        unregisterAudioDeviceGuard()
        handler.removeCallbacksAndMessages(null)
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null
        restoreVolumeLevels()
        GuardController.setSirenActive(false)
        GuardEventLogger.logAsync(this, GuardEventLogger.Types.SIREN_STOPPED, "Siren stopped")
        sendBroadcast(Intent(GuardConstants.ACTION_ALARM_STOPPED).setPackage(packageName))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        stopVolumeGuard()
        stopScreenOffGuard()
        stopVolumeKeyInterception()
        unregisterAudioDeviceGuard()
        restoreVolumeLevels()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        abandonAlarmFocus()
        GuardController.setSirenActive(false)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "GuardSiren"
        private const val ALARM_VOLUME_SETTING = "volume_alarm"
        private const val MUSIC_VOLUME_SETTING = "volume_music"
        private const val VOLUME_GUARD_INTERVAL_MS = 10L
        private const val SCREEN_REASSERT_DELAY_MS = 0L
        private const val SCREEN_WAKE_TIMEOUT_MS = 10_000L
        private const val SCREEN_REASSERT_LOG_COOLDOWN_MS = 10_000L
        private const val MEDIA_SESSION_TAG = "GuardianSirenVolume"
        private const val INTERCEPTED_MEDIA_VOLUME = 100
        private const val SILENT_TRACK_SAMPLE_RATE = 8_000
        private const val SILENT_TRACK_MIN_BUFFER_BYTES = 8_192
    }
}
