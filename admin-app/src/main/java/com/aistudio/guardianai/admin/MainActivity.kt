package com.aistudio.guardianai.admin

import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.aistudio.guardianai.admin.ui.AdminAppViewModel
import com.aistudio.guardianai.admin.ui.AdminRoot
import com.aistudio.guardianai.admin.ui.theme.GuardianAdminTheme

class MainActivity : FragmentActivity() {
    private lateinit var viewModel: AdminAppViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        viewModel = ViewModelProvider(
            this,
            AdminViewModelFactory(application),
        )[AdminAppViewModel::class.java]
        handleIntent(intent)
        setContent {
            GuardianAdminTheme {
                AdminRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForegrounded()
    }

    override fun onStop() {
        super.onStop()
        if (::viewModel.isInitialized) {
            viewModel.onBackgrounded()
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false) != true) return
        val alertId = intent.getStringExtra(EXTRA_ALERT_ID)
        intent.removeExtra(EXTRA_FROM_NOTIFICATION)
        viewModel.onNotificationOpened(alertId)
    }

    companion object {
        const val EXTRA_FROM_NOTIFICATION = "com.aistudio.guardianai.admin.FROM_NOTIFICATION"
        const val EXTRA_ALERT_ID = "com.aistudio.guardianai.admin.ALERT_ID"
    }
}

class AdminViewModelFactory(
    private val application: Application,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AdminAppViewModel::class.java)) {
            return AdminAppViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
