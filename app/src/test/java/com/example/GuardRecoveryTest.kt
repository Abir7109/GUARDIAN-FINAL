package com.example

import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.guard.GuardController
import com.example.guard.GuardNotificationListenerService
import com.example.guard.GuardNotificationRecovery
import com.example.guard.GuardUpdateRecovery
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GuardRecoveryTest {

    @After
    fun tearDown() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardUpdateRecovery.cancel(app)
        GuardController.setArmed(false)
        GuardController.setProtectionRunning(false)
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", null)
        val component = ComponentName(app, GuardNotificationListenerService::class.java)
        app.packageManager.setComponentEnabledSetting(
            component,
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP,
        )
    }

    @Test
    fun listenerRecoveryLeavesDisabledListenerAlone() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val component = ComponentName(app, GuardNotificationListenerService::class.java)

        assertFalse(GuardNotificationRecovery.recover(app, "test"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6_000))

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            app.packageManager.getComponentEnabledSetting(component),
        )
    }

    @Test
    fun listenerRecoveryResetsUnboundListenerComponent() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val component = ComponentName(app, GuardNotificationListenerService::class.java)
        Settings.Secure.putString(
            app.contentResolver,
            "enabled_notification_listeners",
            component.flattenToString(),
        )

        assertFalse(GuardNotificationRecovery.recover(app, "test"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(6_000))

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            app.packageManager.getComponentEnabledSetting(component),
        )
    }

    @Test
    fun updateRecoveryCanBePreparedAndCancelled() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardUpdateRecovery.cancel(app)
        assertFalse(GuardUpdateRecovery.isPending(app))

        GuardUpdateRecovery.prepareForUpdate(app, BuildConfig.VERSION_CODE + 1)
        assertTrue(GuardUpdateRecovery.isPending(app))

        GuardUpdateRecovery.cancel(app)
        assertFalse(GuardUpdateRecovery.isPending(app))
    }

    @Test
    fun updateRecoveryStaysPendingWhileUpdateIsNotInstalled() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardUpdateRecovery.prepareForUpdate(app, BuildConfig.VERSION_CODE + 1)

        GuardUpdateRecovery.recover(app, "test")

        assertTrue(GuardUpdateRecovery.isPending(app))
    }

    @Test
    fun updateRecoveryClearsAfterInstallWhenProtectionIsHealthy() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        app.guardPreferencesRepository.setArmed(true)
        app.guardPreferencesRepository.setAutoStart(true)
        GuardController.setProtectionRunning(true)
        GuardUpdateRecovery.prepareForUpdate(app, BuildConfig.VERSION_CODE)

        GuardUpdateRecovery.recover(app, "test")

        assertFalse(GuardUpdateRecovery.isPending(app))
    }

    @Test
    fun updateRecoveryRetriesWhenListenerRemainsUnbound() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val component = ComponentName(app, GuardNotificationListenerService::class.java)
        Settings.Secure.putString(
            app.contentResolver,
            "enabled_notification_listeners",
            component.flattenToString(),
        )
        app.guardPreferencesRepository.setArmed(true)
        app.guardPreferencesRepository.setAutoStart(true)
        GuardController.setProtectionRunning(true)
        GuardUpdateRecovery.prepareForUpdate(app, BuildConfig.VERSION_CODE)

        GuardUpdateRecovery.recover(app, "test")

        assertTrue(GuardUpdateRecovery.isPending(app))
    }
}
