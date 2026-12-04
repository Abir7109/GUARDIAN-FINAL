package com.example

import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.UserSessionPrefs
import com.example.guard.GuardController
import com.example.guard.GuardEmergencyLauncher
import com.example.guard.GuardEventLogger
import com.example.guard.GuardFakeShutdown
import com.example.guard.GuardNotificationReplyStore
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
    private val previewMode: Boolean by lazy {
        BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_PREVIEW, false)
    }

    private val reassertRunnable = object : Runnable {
        override fun run() {
            if (!previewMode) {
                if (!runtime().isLockdownActive) {
                    if (!isFinishing) finish()
                    return
                }
                if (GuardFakeShutdown.isShowing) {
                    handler.postDelayed(this, REASSERT_INTERVAL_MS)
                    return
                }
                if (!hasWindowFocus()) {
                    GuardEmergencyLauncher.bringToFront(this@GuardAlarmActivity)
                }
                startLockTaskSafely()
            }
            handler.postDelayed(this, REASSERT_INTERVAL_MS)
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

        val app = application as? GuardianApplication

        setContent {
            GuardianAITheme {
                val prefsState = app?.preferencesRepository?.prefsFlow
                    ?.collectAsStateWithLifecycle(initialValue = UserSessionPrefs())
                val language = prefsState?.value?.language ?: "en"
                GuardAlarmScreen(
                    viewModel = viewModel,
                    bn = language == "bn",
                    onStopped = {
                        GuardNotificationReplyStore.clear()
                        finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!previewMode) {
            if (!runtime().isLockdownActive) {
                finish()
                return
            }
            ensureSirenRunning()
            startLockTaskSafely()
        }
        hideSystemBars()
        handler.removeCallbacks(reassertRunnable)
        handler.postDelayed(reassertRunnable, REASSERT_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        if (!previewMode && runtime().isLockdownActive && !isFinishing) {
            handler.removeCallbacks(reassertRunnable)
            handler.postDelayed(reassertRunnable, REASSERT_INTERVAL_MS)
        }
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
        handler.removeCallbacksAndMessages(null)
        if (lockTaskStarted) {
            try {
                stopLockTask()
            } catch (_: Exception) {
            }
            lockTaskStarted = false
        }
        super.onDestroy()
    }

    private fun runtime(): GuardRuntimeStore = GuardRuntimeStore(this)

    private fun ensureSirenRunning() {
        if (GuardController.value.sirenActive) return
        val source = GuardTriggerSource.values()
            .firstOrNull { it.name == runtime().activeSource }
            ?: GuardTriggerSource.MANUAL
        GuardServiceController.startSiren(this, source)
    }

    private fun startLockTaskSafely() {
        if (lockTaskStarted) return
        try {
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
    }
}
