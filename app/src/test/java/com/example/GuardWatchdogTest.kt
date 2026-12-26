package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardLockdownController
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardWatchdog
import com.example.guard.service.GuardProtectionService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GuardWatchdogTest {

    @After
    fun tearDown() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        app.guardPreferencesRepository.setArmed(false)
        app.guardPreferencesRepository.setAutoStart(false)
        GuardWatchdog.cancel(app)
        GuardController.setArmed(false)
        GuardController.setProtectionRunning(false)
        GuardRuntimeStore(app).clearAlarm()
        shadowOf(app).clearStartedServices()
        Unit
    }

    @Test
    fun watchdogRestoresProtectionWhenArmedButNotRunning() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        app.guardPreferencesRepository.setAutoStart(true)
        app.guardPreferencesRepository.setArmed(true)
        GuardController.setProtectionRunning(false)

        val restored = GuardWatchdog.tick(app, "test")

        assertTrue(restored)
        assertTrue(GuardController.value.armed)
        val intent = shadowOf(app).nextStartedService
        assertEquals(GuardProtectionService::class.java.name, intent?.component?.className)
    }

    @Test
    fun watchdogDoesNothingWhenProtectionIsAlreadyRunning() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardController.setProtectionRunning(true)
        app.guardPreferencesRepository.setAutoStart(true)
        app.guardPreferencesRepository.setArmed(true)

        shadowOf(app).clearStartedServices()
        assertFalse(GuardWatchdog.tick(app, "test"))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun watchdogDoesNothingWhenAutoStartIsDisabled() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardController.setProtectionRunning(false)
        app.guardPreferencesRepository.setAutoStart(false)
        app.guardPreferencesRepository.setArmed(true)

        shadowOf(app).clearStartedServices()
        assertFalse(GuardWatchdog.tick(app, "test"))
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun releaseClearsLockdownStateAndBroadcastsLockdownReleased() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val runtime = GuardRuntimeStore(app)
        runtime.startAlarm(GuardTriggerSource.MANUAL, null)
        assertTrue(runtime.isLockdownActive)
        assertTrue(GuardController.value.lockdownActive)

        GuardLockdownController.release(app, "admin")

        assertFalse(runtime.isLockdownActive)
        assertFalse(GuardController.value.lockdownActive)
        assertFalse(GuardController.value.alarmActive)
        assertTrue(
            shadowOf(app).broadcastIntents.any {
                it.action == GuardConstants.ACTION_LOCKDOWN_RELEASED
            },
        )
    }
}
