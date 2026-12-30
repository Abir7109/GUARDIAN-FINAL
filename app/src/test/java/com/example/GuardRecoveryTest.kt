package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.guard.GuardController
import com.example.guard.GuardNotificationListenerService
import com.example.guard.GuardNotificationRecovery
import com.example.guard.GuardUpdateManager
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
        app.getSharedPreferences("guard_update_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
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

    @Test
    fun storedForceUpdateKeepsReleaseNotesForUpdateScreen() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val notes = "Guardian AI 1.6.14 - smarter protection\n\n- SIM-swap defense: alerts immediately"
        app.getSharedPreferences("guard_update_state", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("required", true)
            .putInt("version_code", BuildConfig.VERSION_CODE + 1)
            .putString("version_name", "1.6.14")
            .putString("apk_url", "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.14.apk")
            .putString("sha256", "abc123")
            .putString("message", "Install this update to continue.")
            .putString("release_notes", notes)
            .commit()

        val update = GuardUpdateManager.requiredUpdate(app)

        assertEquals("1.6.14", update?.versionName)
        assertEquals(notes, update?.releaseNotes)
    }
}
