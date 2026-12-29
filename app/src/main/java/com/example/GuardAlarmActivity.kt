package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.UserSessionPrefs
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardDeviceAdmin
import com.example.guard.GuardEmergencyLauncher
import com.example.guard.GuardEventLogger
import com.example.guard.GuardFakeShutdown
import com.example.guard.GuardNotificationReplyStore
import com.example.guard.GuardRemoteLogger
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardServiceController
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardVolumeShield
import com.example.ui.screens.GuardAlarmScreen
import com.example.ui.theme.GuardianAITheme
import com.example.ui.viewmodel.GuardViewModel

class GuardAlarmActivity : ComponentActivity() {
    private val viewModel: GuardViewModel by viewModels()
    private val handler = Handler(Looper.getMainLooper())
    private var lockTaskStarted = false
    private var lockTaskAttempted = false
    private var lockTaskOwnerHardened = false
    private var activityVisible = false
    private var alarmStoppedReceiverRegistered = false
    private val previewMode: Boolean by lazy {
        BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_PREVIEW, false)
    }

    private val alarmStoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == GuardConstants.ACTION_LOCKDOWN_RELEASED) {
                logLifecycle("Lockdown release broadcast received")
                finishAlarmUi()
            }
        }
    }

    private val reassertRunnable = object : Runnable {
        override fun run() {
            if (previewMode || isFinishing || activityVisible) return
            if (!runtime().isLockdownActive) return
            if (GuardFakeShutdown.isShowing || !isScreenInteractive()) {
                handler.postDelayed(this, REASSERT_INTERVAL_MS)
                return
            }
            logLifecycle("Alarm activity reasserted")
            GuardEmergencyLauncher.bringToFront(this@GuardAlarmActivity)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_ALARM
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        hideSystemBars()

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            },
        )

        guardAgainstReleaseBroadcast()
        val app = application as? GuardianApplication

        setContent {
            GuardianAITheme {
                val runtimeState by GuardController.state.collectAsStateWithLifecycle()
                LaunchedEffect(runtimeState.lockdownActive) {
                    if (!runtimeState.lockdownActive) {
                        finishAlarmUi()
                    }
                }
                val prefsState = app?.preferencesRepository?.prefsFlow
                    ?.collectAsStateWithLifecycle(initialValue = UserSessionPrefs())
                val language = prefsState?.value?.language ?: "en"
                GuardAlarmScreen(
                    viewModel = viewModel,
                    bn = language == "bn",
                    onStopped = { finishAlarmUi() },
                )
            }
        }
        logLifecycle("Alarm activity created")
    }

    override fun onStart() {
        super.onStart()
        activityVisible = true
        isScreenActive = true
        handler.removeCallbacks(reassertRunnable)
        logLifecycle("Alarm activity started")
    }

    override fun onResume() {
        super.onResume()
        if (!previewMode) {
            if (!runtime().isLockdownActive) {
                finishAlarmUi()
                return
            }
            ensureSirenRunning()
            startLockTaskSafely()
        }
        hideSystemBars()
        logLifecycle("Alarm activity resumed")
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(reassertRunnable)
        logLifecycle("Alarm activity paused")
    }

    override fun onStop() {
        super.onStop()
        activityVisible = false
        isScreenActive = false
        if (!previewMode && !isFinishing && runtime().isLockdownActive) {
            handler.removeCallbacks(reassertRunnable)
            handler.postDelayed(reassertRunnable, REASSERT_INTERVAL_MS)
        }
        logLifecycle("Alarm activity stopped")
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (GuardVolumeShield.shouldConsume(this, event.keyCode)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                GuardVolumeShield.onConsumed(this, event.keyCode)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        logLifecycle("Alarm activity destroyed")
        isScreenActive = false
        handler.removeCallbacksAndMessages(null)
        if (alarmStoppedReceiverRegistered) {
            try {
                unregisterReceiver(alarmStoppedReceiver)
            } catch (_: Exception) {
            }
            alarmStoppedReceiverRegistered = false
        }
        if (lockTaskStarted) {
            try {
                stopLockTask()
            } catch (_: Exception) {
            }
            lockTaskStarted = false
        }
        super.onDestroy()
    }

    private fun guardAgainstReleaseBroadcast() {
        try {
            ContextCompat.registerReceiver(
                this,
                alarmStoppedReceiver,
                IntentFilter(GuardConstants.ACTION_LOCKDOWN_RELEASED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            alarmStoppedReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun finishAlarmUi() {
        if (previewMode || isFinishing || isDestroyed) return
        GuardNotificationReplyStore.clear()
        finish()
    }

    private fun runtime(): GuardRuntimeStore = GuardRuntimeStore(this)

    private fun logLifecycle(event: String) {
        try {
            GuardRemoteLogger.logDebug(
                this,
                "alarm",
                event,
                mapOf(
                    "lockdown" to runtime().isLockdownActive.toString(),
                    "fake_shutdown" to GuardFakeShutdown.isShowing.toString(),
                    "lock_task" to lockTaskStarted.toString(),
                    "lock_task_owner" to lockTaskOwnerHardened.toString(),
                ),
            )
        } catch (_: Exception) {
        }
    }

    private fun ensureSirenRunning() {
        if (GuardController.value.sirenActive) return
        val source = GuardTriggerSource.values()
            .firstOrNull { it.name == runtime().activeSource }
            ?: GuardTriggerSource.MANUAL
        GuardServiceController.startSiren(this, source)
    }

    private fun startLockTaskSafely() {
        if (lockTaskStarted || lockTaskAttempted) return
        lockTaskAttempted = true
        try {
            lockTaskOwnerHardened = GuardDeviceAdmin.prepareLockTaskIfOwner(this)
            startLockTask()
            lockTaskStarted = true
        } catch (e: Exception) {
            GuardEventLogger.logAsync(
                this,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Screen pinning unavailable; alarm reassert remains active (${e.javaClass.simpleName})",
            )
        }
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive != false
    }

    private fun hideSystemBars() {
        try {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val EXTRA_PREVIEW = "preview"
        private const val REASSERT_INTERVAL_MS = 2_500L

        /** True while the emergency alarm / PIN screen is actually on screen. */
        @Volatile
        var isScreenActive: Boolean = false
            private set
    }
}
