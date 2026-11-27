package com.example.guard.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.GuardianApplication
import com.example.MainActivity
import com.example.R
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardEventLogger
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardSmsSender
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardVolumeShield

class GuardSirenService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private var streamVolumeReceiverRegistered = false

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            raiseAlarmVolume()
        }
    }

    private val volumeGuard = object : Runnable {
        override fun run() {
            raiseAlarmVolume()
            handler.postDelayed(this, 1_500L)
        }
    }

    private val autoStopRunnable = Runnable {
        stopEverything()
        GuardController.resetAlarm()
        GuardNotificationHelper.cancelAlarmNotification(this)
    }

    override fun onCreate() {
        super.onCreate()
        GuardNotificationHelper.createChannels(this)
        startForegroundNotification()
        acquireWakeLock()
        requestAlarmFocus()
        startPlayback()
        startVibration()
        registerVolumeGuard()
        GuardEventLogger.logAsync(this, GuardEventLogger.Types.SIREN_STARTED, "Siren and vibration started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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
                start()
            }
        } catch (_: Exception) {
            player?.release()
            player = null
        }
        raiseAlarmVolume()
        handler.post(volumeGuard)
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

    private fun raiseAlarmVolume() {
        GuardVolumeShield.raiseAlarmVolume(this)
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

    private fun startForegroundNotification() {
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
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, GuardConstants.NOTIFICATION_ID_SIREN, notification, type)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun stopEverything() {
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
        if (streamVolumeReceiverRegistered) {
            try {
                unregisterReceiver(volumeReceiver)
            } catch (_: Exception) {
            }
        }
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        abandonAlarmFocus()
        GuardController.setSirenActive(false)
        super.onDestroy()
    }
}
