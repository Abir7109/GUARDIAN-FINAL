package com.example

import android.Manifest
import android.content.Intent
import android.os.BatteryManager
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardDeviceAdmin
import com.example.guard.GuardEventLogger
import com.example.guard.GuardFakeShutdown
import com.example.guard.GuardFakeShutdownActivity
import com.example.guard.GuardLockdownController
import com.example.guard.GuardPowerMenuDetector
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardTelemetryQueue
import com.example.guard.GuardTriggerRouting
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardUsbMonitor
import com.example.guard.GuardVolumeShield
import com.example.guard.service.GuardLocationSharingService
import com.example.guard.service.GuardSirenService
import kotlinx.coroutines.flow.first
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
class GuardPowerShieldTest {

    @After
    fun tearDown() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        GuardFakeShutdown.markHidden()
        GuardController.setArmed(false)
        GuardController.setProtectionRunning(false)
        GuardRuntimeStore(app).clearAlarm()
        shadowOf(app).clearStartedServices()
        app.database.guardEventDao().clear()
        val queue = GuardTelemetryQueue(app)
        queue.remove(queue.pending().map { it.clientEventId }.toSet())
        Unit
    }

    @Test
    fun smsOriginRoutingAllowsOnlyActualSmsConversations() {
        assertTrue(GuardTriggerRouting.isSmsOrigin(GuardTriggerSource.SMS, null))
        assertTrue(GuardTriggerRouting.isSmsOrigin("sms", "com.whatsapp"))
        assertTrue(
            GuardTriggerRouting.isSmsOrigin(
                GuardTriggerSource.NOTIFICATION,
                "com.google.android.apps.messaging",
            ),
        )
        assertTrue(
            GuardTriggerRouting.isSmsOrigin(
                "notification",
                "com.samsung.android.messaging",
            ),
        )

        assertFalse(
            GuardTriggerRouting.isSmsOrigin(
                GuardTriggerSource.NOTIFICATION,
                "com.whatsapp",
            ),
        )
        assertFalse(
            GuardTriggerRouting.isSmsOrigin(
                GuardTriggerSource.NOTIFICATION,
                "org.telegram.messenger",
            ),
        )
        assertFalse(GuardTriggerRouting.isSmsOrigin("notification", null))
        assertFalse(GuardTriggerRouting.isSmsOrigin("notification", "com.whatsapp"))
        assertFalse(GuardTriggerRouting.isSmsOrigin(GuardTriggerSource.POCKET, null))
        assertFalse(GuardTriggerRouting.isSmsOrigin(GuardTriggerSource.MANUAL, null))
    }

    @Test
    fun shadePowerDialogRequiresSystemUiAndMultiplePowerMarkers() {
        assertTrue(
            GuardPowerMenuDetector.looksLikeShadePowerDialog(
                "com.android.systemui",
                "Power off\nRestart\nEmergency",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikeShadePowerDialog(
                "com.android.systemui",
                "关机 重启 紧急",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.looksLikeShadePowerDialog(
                "com.android.systemui",
                "Power off",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.looksLikeShadePowerDialog(
                "com.whatsapp",
                "Power off Restart Emergency",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.looksLikeShadePowerDialog(
                "com.android.systemui",
                "Notifications Quick settings",
            ),
        )
    }

    @Test
    fun usbMonitorIgnoresChargersBlocksPreventedAttemptsAndDetectsData() {
        val charger = Intent().apply {
            putExtra("connected", true)
            putExtra("configured", false)
        }
        val chargerAc = GuardUsbMonitor.parseState(
            charger,
            deviceCount = 0,
            batteryPlugged = BatteryManager.BATTERY_PLUGGED_AC,
        )
        assertTrue(chargerAc.plugged)
        assertFalse(chargerAc.dataCapable)
        assertEquals(
            GuardUsbMonitor.Action.IGNORE,
            GuardUsbMonitor.classify(chargerAc, signalingBlocked = false),
        )
        assertEquals(
            GuardUsbMonitor.Action.IGNORE,
            GuardUsbMonitor.classify(chargerAc, signalingBlocked = true),
        )

        val chargerUsb = GuardUsbMonitor.parseState(
            charger,
            deviceCount = 0,
            batteryPlugged = BatteryManager.BATTERY_PLUGGED_USB,
        )
        assertEquals(
            GuardUsbMonitor.Action.IGNORE,
            GuardUsbMonitor.classify(chargerUsb, signalingBlocked = false),
        )
        assertEquals(
            GuardUsbMonitor.Action.BLOCKED,
            GuardUsbMonitor.classify(chargerUsb, signalingBlocked = true),
        )

        val data = Intent().apply {
            putExtra("connected", true)
            putExtra("configured", true)
            putExtra("mtp", true)
        }
        val dataState = GuardUsbMonitor.parseState(
            data,
            deviceCount = 0,
            batteryPlugged = BatteryManager.BATTERY_PLUGGED_USB,
        )
        assertTrue(dataState.dataCapable)
        assertEquals(listOf("mtp"), dataState.functions)
        assertEquals(
            GuardUsbMonitor.Action.CONNECTED,
            GuardUsbMonitor.classify(dataState, signalingBlocked = false),
        )
        assertEquals(
            GuardUsbMonitor.Action.CONNECTED,
            GuardUsbMonitor.classify(dataState, signalingBlocked = true),
        )

        val host = GuardUsbMonitor.parseState(
            Intent().apply { putExtra("host_connected", true) },
        )
        assertTrue(host.dataCapable)
        assertEquals(
            GuardUsbMonitor.Action.CONNECTED,
            GuardUsbMonitor.classify(host, signalingBlocked = false),
        )
    }

    @Test
    fun fakeShutdownShowsDuringActiveLockdownWithoutAlarmActivityOnScreen() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val runtime = GuardRuntimeStore(app)
        runtime.clearAlarm()
        GuardFakeShutdown.markHidden()
        try {
            runtime.startAlarm(GuardTriggerSource.MANUAL, null)

            assertTrue(GuardFakeShutdown.show(app))
            assertTrue(GuardFakeShutdown.isShowing)
            assertEquals(
                GuardFakeShutdownActivity::class.java.name,
                shadowOf(app).nextStartedActivity?.component?.className,
            )
        } finally {
            GuardFakeShutdown.markHidden()
            runtime.clearAlarm()
        }
    }

    @Test
    fun fakeShutdownDoesNotShowWhenOnlyArmed() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val runtime = GuardRuntimeStore(app)
        runtime.clearAlarm()
        GuardController.setArmed(true)
        GuardFakeShutdown.markHidden()
        try {
            assertFalse(GuardFakeShutdown.show(app))
            assertFalse(GuardFakeShutdown.isShowing)
            assertNull(shadowOf(app).nextStartedActivity)
        } finally {
            GuardController.setArmed(false)
        }
    }

    @Test
    fun hardwareChordTrackerDetectsCombosAndEscalatesToThreeButtons() {
        GuardVolumeShield.resetHardwareChord()
        try {
            assertEquals(
                GuardVolumeShield.HardwareChord.NONE,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_POWER, KeyEvent.ACTION_DOWN, 1_000L),
            )
            assertEquals(
                GuardVolumeShield.HardwareChord.POWER_VOLUME_UP,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, 1_010L),
            )
            assertEquals(
                GuardVolumeShield.HardwareChord.THREE_BUTTON,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, 1_020L),
            )
            assertEquals(
                GuardVolumeShield.HardwareChord.POWER_VOLUME_UP,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP, 1_100L),
            )
            assertEquals(
                GuardVolumeShield.HardwareChord.NONE,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_UP, 1_110L),
            )
            assertEquals(
                GuardVolumeShield.HardwareChord.NONE,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_POWER, KeyEvent.ACTION_UP, 1_120L),
            )
        } finally {
            GuardVolumeShield.resetHardwareChord()
        }
    }

    @Test
    fun hardwareChordTrackerDropsStaleHeldKeys() {
        GuardVolumeShield.resetHardwareChord()
        try {
            GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_POWER, KeyEvent.ACTION_DOWN, 1_000L)
            assertEquals(
                GuardVolumeShield.HardwareChord.NONE,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, 20_000L),
            )
            assertEquals(
                GuardVolumeShield.HardwareChord.NONE,
                GuardVolumeShield.trackHardwareKey(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, 20_010L),
            )
        } finally {
            GuardVolumeShield.resetHardwareChord()
        }
    }

    @Test
    fun deviceOwnerLockTaskHardeningIsGatedOnOwnerState() {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        assertFalse(GuardDeviceAdmin.isDeviceOwner(app))
        assertFalse(GuardDeviceAdmin.prepareLockTaskIfOwner(app))
    }

    @Test
    fun shutdownBroadcastMarkerIsReportedAsShutdownBypassAfterBoot() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val runtime = GuardRuntimeStore(app)
        val queue = GuardTelemetryQueue(app)
        queue.remove(queue.pending().map { it.clientEventId }.toSet())
        app.database.guardEventDao().clear()
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        shadowOf(app).clearStartedServices()
        runtime.clearAlarm()
        runtime.startAlarm(GuardTriggerSource.POWER, "+8801712345678")
        runtime.setActiveIncident("incident-shutdown-1")
        runtime.markShutdownObserved(Intent.ACTION_SHUTDOWN)
        assertEquals(Intent.ACTION_SHUTDOWN, runtime.shutdownObservedAction)

        GuardLockdownController.restoreAfterBoot(
            app,
            GuardTriggerSource.POWER,
            "+8801712345678",
            powerShieldBypassed = true,
        )

        val bypass = queue.pending().lastOrNull { it.eventType == "power_shield_bypassed" }
        assertNotNull(bypass)
        assertEquals("shutdown_broadcast", bypass?.metadata?.get("bypass"))
        assertEquals(Intent.ACTION_SHUTDOWN, bypass?.metadata?.get("shutdown_action"))
        assertNull(runtime.shutdownObservedAction)
    }

    @Test
    fun restoreAfterBootRestoresLockdownAndQueuesBypassAlert() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<GuardianApplication>()
        val runtime = GuardRuntimeStore(app)
        val queue = GuardTelemetryQueue(app)
        queue.remove(queue.pending().map { it.clientEventId }.toSet())
        app.database.guardEventDao().clear()
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        shadowOf(app).clearStartedServices()
        runtime.clearAlarm()
        runtime.startAlarm(GuardTriggerSource.POWER, "+8801712345678")
        runtime.setActiveIncident("incident-boot-1")
        GuardController.setAlarmActive(false)
        GuardController.setLockdownActive(false)
        GuardController.setSirenActive(false)

        GuardLockdownController.restoreAfterBoot(
            app,
            GuardTriggerSource.POWER,
            "+8801712345678",
            powerShieldBypassed = true,
        )

        assertTrue(runtime.isAlarmActive)
        assertTrue(runtime.isLockdownActive)
        assertTrue(GuardController.value.alarmActive)
        assertTrue(GuardController.value.lockdownActive)
        assertTrue(GuardController.value.sirenActive)

        val sirenIntent = shadowOf(app).nextStartedService
        val locationIntent = shadowOf(app).nextStartedService
        assertEquals(GuardSirenService::class.java.name, sirenIntent?.component?.className)
        assertEquals(GuardLocationSharingService::class.java.name, locationIntent?.component?.className)
        assertEquals("", locationIntent?.getStringExtra(GuardConstants.EXTRA_SENDER))
        assertTrue(
            locationIntent?.getBooleanExtra(GuardConstants.EXTRA_SKIP_INITIAL_SMS, false) == true,
        )
        assertEquals(
            GuardAlarmActivity::class.java.name,
            shadowOf(app).nextStartedActivity?.component?.className,
        )

        val bypass = queue.pending().lastOrNull { it.eventType == "power_shield_bypassed" }
        assertNotNull(bypass)
        assertEquals("critical", bypass?.severity)
        assertEquals("power", bypass?.source)
        assertEquals("incident-boot-1", bypass?.incidentId)
        assertEquals("true", bypass?.metadata?.get("restored"))

        val localEvents = app.database.guardEventDao().observeRecent(20).first()
        assertTrue(localEvents.any { it.eventType == GuardEventLogger.Types.BOOT_RESTART })
        assertTrue(localEvents.any { it.eventType == GuardEventLogger.Types.POWER_SHIELD_BYPASSED })
    }
}
