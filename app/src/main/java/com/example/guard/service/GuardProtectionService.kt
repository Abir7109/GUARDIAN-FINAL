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
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.GuardianApplication
import com.example.MainActivity
import com.example.R
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardCoroutines
import com.example.guard.GuardEventLogger
import com.example.guard.GuardForegroundStarter
import com.example.guard.GuardLocationAlertController
import com.example.guard.GuardLocationHelper
import com.example.guard.GuardLocationUploader
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardPermissions
import com.example.guard.GuardRemoteLogger
import com.example.guard.GuardSettings
import com.example.guard.GuardSimMonitor
import com.example.guard.GuardTelemetryWorker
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
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + GuardCoroutines.logHandler(TAG),
    )
    private var foregroundStarted = false
    private var registered = false
    private var locationReceiverRegistered = false
    @Volatile private var settings = GuardSettings()
    private var lastNotifiedArmed: Boolean? = null
    @Volatile private var lastTriggerReady: Boolean? = null
    @Volatile private var lastPowerShieldReady: Boolean? = null
    private lateinit var prefs: com.example.guard.GuardPreferencesRepository

    private val simReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != "android.intent.action.SIM_STATE_CHANGED") return
            if (GuardSimMonitor.detectTamper(context, settings)) {
                trigger(GuardTriggerSource.SIM)
            }
        }
    }

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            GuardLocationAlertController.evaluate(context, settings.armed)
        }
    }

    override fun onCreate() {
        super.onCreate()
        GuardNotificationHelper.createChannels(this)
        val app = applicationContext as? GuardianApplication
        if (app == null) {
            GuardController.setProtectionRunning(false)
            stopSelf()
            return
        }
        prefs = app.guardPreferencesRepository
        if (!startForegroundNotification(GuardSettings())) return
        GuardTelemetryWorker.enqueue(applicationContext)
        scope.launch {
            try {
                val snapshot = prefs.snapshot()
                if (!snapshot.armed) {
                    stopSelf()
                    return@launch
                }
                settings = snapshot
                startForegroundNotification(snapshot)
                GuardSimMonitor.rememberBaseline(applicationContext)
                GuardLocationAlertController.evaluate(this@GuardProtectionService, snapshot.armed)
                prefs.settingsFlow.collect { updated ->
                    settings = updated
                    GuardLocationAlertController.evaluate(this@GuardProtectionService, updated.armed)
                    if (!updated.armed) {
                        stopSelf()
                    } else if (lastNotifiedArmed != updated.armed) {
                        startForegroundNotification(updated)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Protection settings monitor stopped", e)
            }
        }
        registerReceivers()
        scope.launch { routineLocationLoop() }
        scope.launch { locationAlertLoop() }
        scope.launch { simTamperLoop() }
        scope.launch { triggerAccessLoop() }
        GuardRemoteLogger.logInfo(
            this,
            "service",
            "Protection service created",
            mapOf("foreground" to foregroundStarted.toString()),
        )
    }

    private suspend fun triggerAccessLoop() {
        delay(4_000L)
        while (true) {
            try {
                val permissions = GuardPermissions.snapshot(this)
                if (settings.armed) {
                    if (!permissions.messagingTriggerReady) {
                        if (lastTriggerReady != false) {
                            GuardRemoteLogger.logWarn(
                                this,
                                "trigger",
                                "Guard is armed but cannot read chat notifications",
                                mapOf(
                                    "notification_listener" to permissions.notificationListener.toString(),
                                    "accessibility" to permissions.accessibility.toString(),
                                ),
                            )
                            GuardNotificationHelper.showTriggerWarning(this)
                        }
                    } else {
                        if (lastTriggerReady != true) {
                            GuardRemoteLogger.logInfo(
                                this,
                                "trigger",
                                "Chat trigger access healthy",
                                mapOf(
                                    "notification_listener" to permissions.notificationListener.toString(),
                                    "accessibility" to permissions.accessibility.toString(),
                                ),
                            )
                            GuardNotificationHelper.cancelTriggerWarning(this)
                        }
                    }
                    lastTriggerReady = permissions.messagingTriggerReady
                    if (!permissions.accessibility) {
                        if (lastPowerShieldReady != false) {
                            GuardRemoteLogger.logWarn(
                                this,
                                "power",
                                "Guard is armed but the accessibility power shield is disabled",
                            )
                            GuardNotificationHelper.showPowerShieldWarning(this)
                        }
                    } else if (lastPowerShieldReady != true) {
                        GuardRemoteLogger.logInfo(
                            this,
                            "power",
                            "Power-off shield healthy",
                        )
                        GuardNotificationHelper.cancelPowerShieldWarning(this)
                    }
                    lastPowerShieldReady = permissions.accessibility
                } else {
                    GuardNotificationHelper.cancelTriggerWarning(this)
                    GuardNotificationHelper.cancelPowerShieldWarning(this)
                    lastTriggerReady = null
                    lastPowerShieldReady = null
                }
            } catch (e: Exception) {
                GuardRemoteLogger.logWarn(
                    this,
                    "service",
                    "Trigger access health check failed: ${e.javaClass.simpleName}",
                )
            }
            delay(TRIGGER_ACCESS_INTERVAL_MS)
        }
    }

    private suspend fun routineLocationLoop() {
        delay(5_000L)
        while (true) {
            try {
                if (settings.armed &&
                    GuardLocationHelper.hasLocationPermission(this) &&
                    GuardLocationHelper.isLocationEnabled(this)
                ) {
                    GuardLocationUploader.uploadCurrent(this, "routine")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Routine location update failed", e)
            }
            delay(GuardConstants.ROUTINE_LOCATION_INTERVAL_MS)
        }
    }

    private suspend fun locationAlertLoop() {
        delay(3_000L)
        while (true) {
            try {
                GuardLocationAlertController.evaluate(this, settings.armed)
            } catch (e: Exception) {
                Log.w(TAG, "Location warning evaluation failed", e)
            }
            delay(LOCATION_ALERT_INTERVAL_MS)
        }
    }

    private suspend fun simTamperLoop() {
        delay(SIM_TAMPER_INITIAL_DELAY_MS)
        while (true) {
            try {
                if (settings.armed && GuardSimMonitor.detectTamper(this, settings)) {
                    trigger(GuardTriggerSource.SIM)
                }
            } catch (e: Exception) {
                Log.w(TAG, "SIM tamper check failed", e)
            }
            delay(SIM_TAMPER_INTERVAL_MS)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return if (foregroundStarted) START_STICKY else START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerReceivers() {
        if (!registered) {
            registered = true
            val simFilter = IntentFilter("android.intent.action.SIM_STATE_CHANGED")
            registerReceiver(simReceiver, simFilter)
        }
        if (!locationReceiverRegistered) {
            locationReceiverRegistered = true
            val locationFilter = IntentFilter().apply {
                addAction(LocationManager.MODE_CHANGED_ACTION)
                addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            }
            registerReceiver(locationReceiver, locationFilter)
        }
    }

    private fun trigger(source: GuardTriggerSource) {
        if (GuardController.value.alarmActive) return
        scope.launch {
            try {
                GuardTriggerManager.triggerFromSensor(this@GuardProtectionService, source)
            } catch (e: Exception) {
                Log.e(TAG, "Guard trigger failed for ${source.label}", e)
            }
        }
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
        if (locationReceiverRegistered) {
            try {
                unregisterReceiver(locationReceiver)
            } catch (_: Exception) {
            }
            locationReceiverRegistered = false
        }
        if (!settings.armed || !GuardController.value.armed) {
            GuardLocationAlertController.cancel(this)
            GuardNotificationHelper.cancelTriggerWarning(this)
        }
        GuardRemoteLogger.logWarn(
            this,
            "service",
            "Protection service destroyed",
            mapOf("armed" to settings.armed.toString()),
        )
        scope.cancel()
        GuardController.setProtectionRunning(false)
        super.onDestroy()
    }

    private fun startForegroundNotification(settings: GuardSettings): Boolean {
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
        val started = GuardForegroundStarter.start(
            this,
            GuardConstants.NOTIFICATION_ID_PROTECTION,
            notification,
            foregroundServiceTypes(),
        )
        if (started) {
            foregroundStarted = true
            GuardController.setProtectionRunning(true)
            return true
        }
        GuardEventLogger.logAsync(
            this,
            GuardEventLogger.Types.PERMISSION_MISSING,
            "Protection service could not start foreground notification",
        )
        GuardController.setProtectionRunning(false)
        stopSelf()
        return false
    }

    private fun foregroundServiceTypes(): List<Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return listOf(0)
        val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        val locationAllowed = GuardLocationHelper.hasLocationPermission(this)
        if (!locationAllowed) return listOf(base)
        val combined = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            base or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        return if (combined == base) listOf(base) else listOf(combined, base)
    }

    companion object {
        private const val TAG = "GuardProtection"
        private const val LOCATION_ALERT_INTERVAL_MS = 15_000L
        private const val SIM_TAMPER_INITIAL_DELAY_MS = 8_000L
        private const val SIM_TAMPER_INTERVAL_MS = 10_000L
        private const val TRIGGER_ACCESS_INTERVAL_MS = 30_000L
    }
}
