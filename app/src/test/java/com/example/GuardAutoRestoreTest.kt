package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.guard.GuardAutoRestore
import com.example.guard.GuardController
import com.example.guard.GuardSettings
import com.example.guard.service.GuardProtectionService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GuardAutoRestoreTest {

    @After
    fun tearDown() {
        GuardController.setArmed(false)
        GuardController.setProtectionRunning(false)
    }

    @Test
    fun armedWithAutoStartStartsProtectionService() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val settings = GuardSettings(armed = true, autoStart = true)

        val started = GuardAutoRestore.restoreIfArmed(app, "test", settings)

        assertTrue(started)
        assertTrue(GuardController.value.armed)
        val intent = shadowOf(app).nextStartedService
        assertEquals(GuardProtectionService::class.java.name, intent?.component?.className)
    }

    @Test
    fun disarmedOrAutoStartDisabledDoesNotStartProtectionService() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()

        assertFalse(
            GuardAutoRestore.restoreIfArmed(
                app,
                "test",
                GuardSettings(armed = false, autoStart = true),
            ),
        )
        assertFalse(
            GuardAutoRestore.restoreIfArmed(
                app,
                "test",
                GuardSettings(armed = true, autoStart = false),
            ),
        )
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun runningProtectionIsNotStartedTwice() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardController.setProtectionRunning(true)

        val restored = GuardAutoRestore.restoreIfArmed(
            app,
            "test",
            GuardSettings(armed = true, autoStart = true),
        )

        assertTrue(restored)
        assertTrue(GuardController.value.armed)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun persistedArmedSettingsAreRestoredFromRepository() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        app.guardPreferencesRepository.setArmed(true)
        app.guardPreferencesRepository.setAutoStart(true)

        val started = GuardAutoRestore.restoreIfArmed(app, "test")

        assertTrue(started)
        val intent = shadowOf(app).nextStartedService
        assertNotNull(intent)
        assertEquals(GuardProtectionService::class.java.name, intent?.component?.className)
    }
}
