package com.example.guard.service

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.GuardianApplication
import com.example.MainActivity
import com.example.R
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardEventLogger
import com.example.guard.GuardLocationHelper
import com.example.guard.GuardLocationUploader
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardSettings
import com.example.guard.GuardSimMonitor
import com.example.guard.GuardTriggerManager
import com.example.guard.GuardTriggerSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class GuardProtectionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var registered = false
    private var settings = GuardSettings()
    private var lastNotifiedArmed: Boolean? = null
    private lateinit var prefs: com.example.guard.GuardPreferencesRepository

    private val simReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != "android.intent.action.SIM_STATE_CHANGED") return
            if (GuardSimMonitor.detectTamper(context, settings)) {
                trigger(GuardTriggerSource.SIM)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        GuardNotificationHelper.createChannels(this)
        val app = applicationContext as? GuardianApplication
        if (app == null) {
            stopSelf()
            return
        }
        prefs = app.guardPreferencesRepository
        startForegroundNotification(GuardSettings())
        scope.launch {
            val snapshot = prefs.snapshot()
            if (!snapshot.armed) {
                stopSelf()
                return@launch
            }
            settings = snapshot
            startForegroundNotification(snapshot)
            GuardSimMonitor.rememberBaseline(applicationContext)
            prefs.settingsFlow.collect { updated ->
                settings = updated
                if (!updated.armed) {
                    stopSelf()
                } else if (lastNotifiedArmed != updated.armed) {
                    startForegroundNotification(updated)
                }
            }
        }
        registerReceivers()
        scope.launch { routineLocationLoop() }
    }

    private suspend fun routineLocationLoop() {
        delay(5_000L)
        while (true) {
            if (settings.armed &&
                GuardLocationHelper.hasLocationPermission(this) &&
                GuardLocationHelper.isLocationEnabled(this)
            ) {
                GuardLocationUploader.uploadCurrent(this, "routine")
            }
            delay(GuardConstants.ROUTINE_LOCATION_INTERVAL_MS)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerReceivers() {
        if (registered) return
        registered = true
        val simFilter = IntentFilter("android.intent.action.SIM_STATE_CHANGED")
        registerReceiver(simReceiver, simFilter)
    }

    private fun trigger(source: GuardTriggerSource) {
        if (GuardController.value.alarmActive) return
        scope.launch { GuardTriggerManager.triggerFromSensor(this@GuardProtectionService, source) }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!settings.armed || !settings.autoStart) return
        GuardEventLogger.logAsync(this, GuardEventLogger.Types.ARMED, "App task removed while armed; watchdog scheduled")
        val restart = Intent(this, GuardProtectionService::class.java)
        val pending = PendingIntent.getService(
            this,
            8101,
            restart,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        try {
            am?.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 2_000L, pending)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        if (registered) {
            try {
                unregisterReceiver(simReceiver)
            } catch (_: Exception) {
            }
            registered = false
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundNotification(settings: GuardSettings) {
        lastNotifiedArmed = settings.armed
        val open = PendingIntent.getActivity(
            this,
            8102,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, GuardConstants.CHANNEL_PROTECTION)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Guardian protection active")
            .setContentText(
                if (settings.armed) "Armed and watching for SIM or SMS triggers" else "Starting protection",
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
        val type = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                var combined = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                if (GuardLocationHelper.hasLocationPermission(this)) {
                    combined = combined or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                }
                combined
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                GuardLocationHelper.hasLocationPermission(this) ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            else -> 0
        }
        try {
            ServiceCompat.startForeground(this, GuardConstants.NOTIFICATION_ID_PROTECTION, notification, type)
        } catch (_: Exception) {
            stopSelf()
        }
    }
}
