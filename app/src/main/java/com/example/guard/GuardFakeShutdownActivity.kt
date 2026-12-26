package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R

class GuardFakeShutdownActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var alarmStoppedReceiverRegistered = false
    private val finishRunnable = Runnable { finishFakeShutdown() }
    private val alarmStoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == GuardConstants.ACTION_LOCKDOWN_RELEASED) {
                finishFakeShutdown()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GuardFakeShutdown.markShowing()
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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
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
        setContentView(createContentView())
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            },
        )
        handler.postDelayed(finishRunnable, FAKE_SHUTDOWN_DURATION_MS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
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
        if (alarmStoppedReceiverRegistered) {
            try {
                unregisterReceiver(alarmStoppedReceiver)
            } catch (_: Exception) {
            }
            alarmStoppedReceiverRegistered = false
        }
        GuardFakeShutdown.markHidden()
        super.onDestroy()
    }

    private fun finishFakeShutdown() {
        if (isFinishing) return
        val runtime = GuardRuntimeStore(this)
        if (runtime.isLockdownActive || GuardController.value.lockdownActive) {
            GuardEmergencyLauncher.bringToFront(this)
        }
        finish()
    }

    private fun createContentView(): View {
        val density = resources.displayMetrics.density
        val padding = (40 * density).toInt()
        val spinnerSize = (36 * density).toInt()
        val gap = (28 * density).toInt()
        val title = TextView(this).apply {
            text = getString(R.string.guard_fake_shutdown_title)
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
        }
        val detail = TextView(this).apply {
            text = getString(R.string.guard_fake_shutdown_detail)
            setTextColor(Color.parseColor("#A8A8A8"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        val spinner = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(padding, padding, padding, padding)
            addView(
                spinner,
                LinearLayout.LayoutParams(spinnerSize, spinnerSize).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                },
            )
            addView(
                title,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = gap
                    gravity = Gravity.CENTER_HORIZONTAL
                },
            )
            addView(
                detail,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = (10 * density).toInt()
                    gravity = Gravity.CENTER_HORIZONTAL
                },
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
        private const val FAKE_SHUTDOWN_DURATION_MS = 3_200L
    }
}
