package com.example.guard.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.GuardianApplication
import com.example.MainActivity
import com.example.R
import com.example.guard.GuardConstants
import com.example.data.local.UserPreferencesRepository
import com.example.guard.GuardContactAlerter
import com.example.guard.GuardCoroutines
import com.example.guard.GuardEventLogger
import com.example.guard.GuardForegroundStarter
import com.example.guard.GuardLocationConsent
import com.example.guard.GuardLocationHelper
import com.example.guard.GuardLocationUploader
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardSmsDispatcher
import com.example.guard.GuardSmsSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class GuardLocationSharingService : Service() {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + GuardCoroutines.logHandler(TAG),
    )
    private var foregroundStarted = false
    private var loopJob: Job? = null
    private var sender: String = ""
    private var skipInitialSms: Boolean = false

    override fun onCreate() {
        super.onCreate()
        GuardNotificationHelper.createChannels(this)
        if (!startForegroundNotification("Preparing location sharing")) {
            stopSelf()
            return
        }
        foregroundStarted = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundStarted) return START_NOT_STICKY
        sender = intent?.getStringExtra(GuardConstants.EXTRA_SENDER) ?: sender
        if (!GuardSmsSender.isValidPhone(sender)) sender = ""
        skipInitialSms =
            intent?.getBooleanExtra(GuardConstants.EXTRA_SKIP_INITIAL_SMS, false) ?: skipInitialSms
        if (loopJob == null) {
            loopJob = scope.launch { shareLoop() }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun shareLoop() {
        try {
            runShareLoop()
        } catch (e: Exception) {
            Log.e(TAG, "Location sharing stopped after an unexpected failure", e)
        } finally {
            stopSelf()
        }
    }

    private suspend fun runShareLoop() {
        val hasSession = UserPreferencesRepository(this).prefsFlow.first().accessToken.isNotBlank()
        if (sender.isBlank() && !hasSession) {
            Log.w(TAG, "No SMS sender and no signed-in session; skipping location sharing")
            stopSelf()
            return
        }
        val start = SystemClock.elapsedRealtime()
        var iteration = 0
        var smsUpdates = 0
        while (scope.isActive) {
            if (!GuardLocationConsent.isGranted(this)) {
                Log.w(TAG, "Location sharing consent is missing; stopping emergency sharing")
                stopSelf()
                return
            }
            val location = GuardLocationHelper.getCurrentLocation(this)
            if (location != null) {
                val uploaded = GuardLocationUploader.upload(this, location, "emergency")
                val smsDue = sender.isNotBlank() &&
                    smsUpdates < MAX_SMS_UPDATES &&
                    (if (iteration == 0) !skipInitialSms else iteration % SMS_EVERY_N_LOOPS == 0)
                val smsSent = if (smsDue) {
                    val message = GuardContactAlerter.buildLocationUpdate(location)
                    GuardSmsDispatcher.send(this, sender, message).also { dispatch ->
                        if (dispatch.accepted) smsUpdates += 1
                    }.accepted
                } else {
                    false
                }
                if (uploaded || smsSent) {
                    GuardEventLogger.log(
                        this,
                        GuardEventLogger.Types.LOCATION_SENT,
                        "Emergency location update shared (${if (uploaded) "backend" else ""}" +
                            "${if (uploaded && smsSent) " + " else ""}" +
                            "${if (smsSent) "SMS" else ""})",
                        location = location,
                    )
                    updateNotification(
                        when {
                            uploaded && smsSent -> "Sharing live location with $sender and Guardian"
                            uploaded -> "Sharing live location with Guardian"
                            else -> "Sharing live location with $sender"
                        },
                    )
                } else {
                    Log.w(TAG, "Unable to share emergency location")
                    updateNotification("Unable to share location")
                }
            } else {
                Log.w(TAG, "Waiting for a location fix")
                updateNotification("Waiting for location fix")
            }
            iteration += 1
            if (SystemClock.elapsedRealtime() - start > MAX_DURATION_MS) {
                break
            }
            delay(GuardConstants.LOCATION_SHARING_INTERVAL_MS)
        }
        stopSelf()
    }

    private fun startForegroundNotification(text: String): Boolean {
        val notification = buildNotification(text)
        val types = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                add(0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            }
        }
        val started = GuardForegroundStarter.start(
            this,
            GuardConstants.NOTIFICATION_ID_LOCATION,
            notification,
            types,
        )
        if (!started) {
            GuardEventLogger.logAsync(
                this,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Location sharing foreground notification failed",
            )
        }
        return started
    }

    private fun updateNotification(text: String) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(GuardConstants.NOTIFICATION_ID_LOCATION, buildNotification(text))
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            8301,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, GuardConstants.CHANNEL_LOCATION)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Guardian live location")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "GuardLocationShare"
        private const val MAX_DURATION_MS = 5 * 60 * 1000L
        private const val SMS_EVERY_N_LOOPS = 4
        private const val MAX_SMS_UPDATES = 5
    }
}
