package com.example

import android.content.Context
import android.location.Location
import android.media.AudioManager
import android.view.KeyEvent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GuardEventEntity
import com.example.data.local.GuardianDatabase
import com.example.data.local.IncidentEntity
import com.example.data.local.IncidentEventEntity
import com.example.guard.GuardCaseFileBuilder
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardOemCompat
import com.example.guard.GuardPinManager
import com.example.guard.GuardPowerMenuDetector
import com.example.guard.GuardRemoteCommandPolicy
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardSafeZone
import com.example.guard.GuardSettings
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardVolumeShield
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GuardCoreTest {

    @Test
    fun pinHashingIsSaltedAndVerifiesOnlyTheCorrectPin() {
        val first = GuardPinManager.createHash("4821")
        val second = GuardPinManager.createHash("4821")

        assertTrue(GuardPinManager.isValidPin("4821"))
        assertFalse(GuardPinManager.isValidPin("482"))
        assertFalse(GuardPinManager.isValidPin("48a1"))

        assertNotEquals(first.salt, second.salt)
        assertNotEquals(first.hash, second.hash)
        assertTrue(GuardPinManager.verify("4821", first.salt, first.hash))
        assertFalse(GuardPinManager.verify("1111", first.salt, first.hash))
        assertFalse(GuardPinManager.verify("4821", second.salt, first.hash))
    }

    @Test
    fun safeZoneOnlySuppressesInsideConfiguredRadius() {
        val settings = GuardSettings(
            safeZoneEnabled = true,
            safeZoneLat = 23.8103,
            safeZoneLng = 90.4125,
            safeZoneRadiusMeters = 250f,
        )
        val inside = Location("test").apply {
            latitude = 23.8110
            longitude = 90.4129
        }
        val outside = Location("test").apply {
            latitude = 23.8300
            longitude = 90.4300
        }

        assertTrue(GuardSafeZone.isInside(settings, inside))
        assertFalse(GuardSafeZone.isInside(settings, outside))
        assertFalse(GuardSafeZone.isInside(settings.copy(safeZoneEnabled = false), inside))
        assertFalse(GuardSafeZone.isInside(settings, null))
    }

    @Test
    fun powerMenuDetectorRecognizesCommonOemMenus() {
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.android.systemui",
                "com.android.systemui.globalactions.GlobalActionsDialog",
                "Power off Restart Emergency",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.android.systemui",
                "com.android.systemui.globalactions.GlobalActionsDialogLite",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.sec.android.app.poweroff",
                "android.app.Dialog",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.miui.securitycenter",
                "com.miui.poweroff.PowerOffActivity",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.oplus.poweroff",
                "",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.vivo.poweroff",
                "",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.transsion.poweroff",
                "",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.huawei.poweroff",
                "",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.motorola.poweroff",
                "",
                "",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.android.systemui",
                "android.app.Dialog",
                "关机 重启 紧急",
            ),
        )
    }

    @Test
    fun powerMenuDetectorIgnoresGuardAndNormalSystemSurfaces() {
        assertFalse(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.aistudio.guardianai.bdrxmk",
                "com.example.GuardAlarmActivity",
                "Possible unauthorized use. Enter your PIN to silence the siren.",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.android.systemui",
                "com.android.systemui.volume.VolumeDialogImpl",
                "Media volume Alarm volume Ring volume",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.android.systemui",
                "com.android.systemui.statusbar.phone.StatusBar",
                "Notifications Quick settings",
            ),
        )
    }

    @Test
    fun broadPowerDetectionCoversGenericSystemWindowsWithoutFalsePositives() {
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.android.systemui",
                "android.widget.FrameLayout",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "com.android.systemui",
                "android.widget.FrameLayout",
                "Power off",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.android.systemui",
                "com.android.systemui.keyguard.KeyguardViewMediator",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.sec.android.app.poweroff",
                "android.app.Dialog",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.android.systemui",
                "com.android.systemui.globalactions.GlobalActionsDialog",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.android.systemui",
                "com.android.systemui.volume.VolumeDialogImpl",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.android.systemui",
                "com.android.systemui.shade.NotificationShadeWindowView",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.android.systemui",
                "com.android.systemui.statusbar.phone.StatusBar",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "com.aistudio.guardianai.bdrxmk",
                "com.example.GuardAlarmActivity",
            ),
        )
    }

    @Test
    fun hardwareShieldTargetsAllHardwareKeys() {
        assertTrue(GuardVolumeShield.isVolumeKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertTrue(GuardVolumeShield.isVolumeKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(GuardVolumeShield.isVolumeKey(KeyEvent.KEYCODE_VOLUME_MUTE))
        assertFalse(GuardVolumeShield.isVolumeKey(KeyEvent.KEYCODE_POWER))
        assertFalse(GuardVolumeShield.isVolumeKey(KeyEvent.KEYCODE_BACK))

        assertTrue(GuardVolumeShield.isHardwareKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertTrue(GuardVolumeShield.isHardwareKey(KeyEvent.KEYCODE_POWER))
        assertTrue(GuardVolumeShield.isHardwareKey(KeyEvent.KEYCODE_BACK))
        assertTrue(GuardVolumeShield.isHardwareKey(KeyEvent.KEYCODE_HOME))
        assertTrue(GuardVolumeShield.isHardwareKey(KeyEvent.KEYCODE_CAMERA))
        assertFalse(GuardVolumeShield.isHardwareKey(KeyEvent.KEYCODE_UNKNOWN))
    }

    @Test
    fun maximumOutputVolumeRestoresAlarmAndMusicStreams() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val alarmMax = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val musicMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val originalAlarm = am.getStreamVolume(AudioManager.STREAM_ALARM)
        val originalMusic = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)

            GuardVolumeShield.enforceMaximumOutputVolume(context)

            assertEquals(alarmMax, am.getStreamVolume(AudioManager.STREAM_ALARM))
            assertEquals(musicMax, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            am.setStreamVolume(AudioManager.STREAM_ALARM, originalAlarm, 0)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, originalMusic, 0)
        }
    }

    @Test
    fun powerGuardActivatesWheneverGuardIsArmed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GuardRuntimeStore(context)
        try {
            store.clearAlarm()
            GuardController.setArmed(false)
            assertFalse(GuardVolumeShield.isPowerGuardActive(context))

            GuardController.setArmed(true)
            assertTrue(GuardVolumeShield.isPowerGuardActive(context))
            assertFalse(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_HOME))
        } finally {
            GuardController.setArmed(false)
            store.clearAlarm()
        }
    }

    @Test
    fun hardwareShieldActivatesWithPersistedLockdown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GuardRuntimeStore(context)
        try {
            store.clearAlarm()
            assertFalse(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_VOLUME_DOWN))
            assertFalse(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_POWER))
            store.startAlarm(GuardTriggerSource.POWER, null)
            assertTrue(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_VOLUME_DOWN))
            assertTrue(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_VOLUME_UP))
            assertTrue(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_POWER))
            assertTrue(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_BACK))
            assertFalse(GuardVolumeShield.shouldConsume(context, KeyEvent.KEYCODE_UNKNOWN))
        } finally {
            store.clearAlarm()
        }
    }

    @Test
    fun guardEventPersistenceWorksWithRoomMigrationSchema() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GuardianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.guardEventDao()
            dao.insert(
                GuardEventEntity(
                    eventType = "guard_armed",
                    note = "Guard armed",
                    actorRole = "owner",
                ),
            )
            assertEquals(1, dao.count())
            assertEquals("guard_armed", dao.observeRecent(10).first().first().eventType)
            dao.clear()
            assertEquals(0, dao.count())
        } finally {
            db.close()
        }
    }

    @Test
    fun notificationTriggerPackagesCoverCommonOemsAndMessengers() {
        val packages = GuardConstants.NOTIFICATION_TRIGGER_PACKAGES
        assertTrue("com.google.android.apps.messaging" in packages)
        assertTrue("com.samsung.android.messaging" in packages)
        assertTrue("com.coloros.mms" in packages)
        assertTrue("com.oneplus.mms" in packages)
        assertTrue("com.vivo.mms" in packages)
        assertTrue("com.huawei.messaging" in packages)
        assertTrue("com.whatsapp" in packages)
        assertTrue("org.thoughtcrime.securesms" in packages)
        assertTrue("com.viber.voip" in packages)
    }

    @Test
    fun remoteCommandPolicyOnlyAllowsLocationPingsWhileArmedWithLocation() {
        assertEquals(
            GuardRemoteCommandPolicy.Action.CHECKIN,
            GuardRemoteCommandPolicy.evaluate(
                "request_checkin",
                armed = false,
                hasLocationPermission = false,
                locationEnabled = false,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = false,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationPermission = false,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationPermission = true,
                locationEnabled = false,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.LOCATION_PING,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "remote_wipe",
                armed = true,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
    }

    @Test
    fun onDeviceCaseFileMasksImeiAndListsMissingInformation() {
        val incident = IncidentEntity(
            category = "suspected_theft",
            status = "active",
            title = "Phone taken near Farmgate",
            description = "Phone was taken while walking near Farmgate Bus Stand.",
            occurredAtMillis = 1_700_000_000_000L,
            deviceBrand = "Samsung",
            deviceModel = "Galaxy A54",
            imeiLast4 = "3809",
            locationLabel = "Farmgate Bus Stand, Dhaka",
            locationConsentGranted = true,
        )
        val draft = GuardCaseFileBuilder.build(
            incident = incident,
            events = listOf(
                IncidentEventEntity(
                    incidentId = incident.id,
                    eventType = "guard_response",
                    note = "Emergency SMS reply sent",
                    eventTimestampMillis = 1_700_000_100_000L,
                ),
            ),
            completedActions = listOf("Blocked the SIM with the operator"),
        )

        assertTrue(draft.text.startsWith("[${GuardCaseFileBuilder.DISCLAIMER}]"))
        assertTrue(draft.text.contains("***********3809"))
        assertFalse(draft.text.contains("356938035643809"))
        assertTrue(draft.text.contains("Blocked the SIM with the operator"))
        assertTrue(draft.text.contains("guard response"))
        assertTrue(draft.missingInformation.isEmpty())

        val sparse = GuardCaseFileBuilder.build(
            incident = incident.copy(
                description = "",
                locationLabel = "",
                imeiLast4 = "",
            ),
            events = emptyList(),
            completedActions = emptyList(),
        )
        assertTrue("incident_narrative" in sparse.missingInformation)
        assertTrue("location" in sparse.missingInformation)
        assertTrue("device_imei" in sparse.missingInformation)
        assertTrue(sparse.text.contains("No timeline events recorded"))
    }

    @Test
    fun oemAutostartMappingsCoverCommonBrands() {
        assertEquals(
            "com.miui.securitycenter",
            GuardOemCompat.autostartIntentsFor("Xiaomi", "Redmi").first().component?.packageName,
        )
        assertEquals(
            "com.coloros.safecenter",
            GuardOemCompat.autostartIntentsFor("realme", "realme").first().component?.packageName,
        )
        assertEquals(
            "com.vivo.permissionmanager",
            GuardOemCompat.autostartIntentsFor("vivo", "iQOO").first().component?.packageName,
        )
        assertEquals(
            "com.huawei.systemmanager",
            GuardOemCompat.autostartIntentsFor("HUAWEI", "HONOR").first().component?.packageName,
        )
        assertEquals(
            "com.oneplus.security",
            GuardOemCompat.autostartIntentsFor("OnePlus", "OnePlus").first().component?.packageName,
        )
        assertEquals(
            "com.asus.mobilemanager",
            GuardOemCompat.autostartIntentsFor("asus", "ASUS").first().component?.packageName,
        )
        assertEquals(
            "com.samsung.android.lool",
            GuardOemCompat.autostartIntentsFor("samsung", "samsung").first().component?.packageName,
        )
        assertEquals(
            "com.hihonor.systemmanager",
            GuardOemCompat.autostartIntentsFor("HONOR", "HONOR").first().component?.packageName,
        )
        assertEquals(
            "com.transsion.phonemaster",
            GuardOemCompat.autostartIntentsFor("Infinix", "Infinix").first().component?.packageName,
        )
        assertEquals(
            "com.transsion.phonemaster",
            GuardOemCompat.autostartIntentsFor("TECNO", "TECNO").first().component?.packageName,
        )
        assertEquals(
            "com.meizu.safe",
            GuardOemCompat.autostartIntentsFor("Meizu", "Meizu").first().component?.packageName,
        )
        assertEquals(
            "com.letv.android.letvsafe",
            GuardOemCompat.autostartIntentsFor("Letv", "Letv").first().component?.packageName,
        )
        assertTrue(GuardOemCompat.autostartIntentsFor("Google", "Pixel").isEmpty())
        assertTrue(GuardOemCompat.autostartIntentsFor("unknown", "unknown").isEmpty())
    }
}
