package com.example

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.os.Looper
import android.telephony.SmsManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.view.KeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GuardEventEntity
import com.example.data.local.GuardMediaQueueEntity
import com.example.data.local.GuardMediaQueueStatus
import com.example.data.local.GuardianDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.shouldInvalidateLocationConsentSync
import com.example.data.repository.GuardianRepository
import com.example.data.local.IncidentEntity
import com.example.data.local.IncidentEventEntity
import com.example.data.remote.AuthErrorMessages
import com.example.ui.screens.isValidAuthEmail
import com.example.ui.screens.isValidAuthPhone
import com.example.data.remote.GuardCommandAckReq
import com.example.data.remote.shouldSignOutAfterRefreshFailure
import com.example.guard.AdminInboxSeenStore
import com.example.guard.AdminNotificationDeleteStore
import com.example.guard.GuardCaseFileBuilder
import com.example.guard.GuardCommandAckOutbox
import com.example.guard.GuardConstants
import com.example.guard.GuardContactAlerter
import com.example.guard.GuardController
import com.example.guard.GuardDeviceInfo
import com.example.guard.GuardEmergencyOrchestrator
import com.example.guard.GuardLocationHelper
import com.example.guard.GuardNotificationContext
import com.example.guard.GuardNotificationReplyStore
import com.example.guard.GuardOemCompat
import com.example.guard.GuardPinManager
import com.example.guard.GuardPowerMenuDetector
import com.example.guard.GuardRemoteCommandPolicy
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardSafeZone
import com.example.guard.GuardSettings
import com.example.ui.screens.assistantAnnotatedText
import com.example.ui.screens.cleanAssistantMarkdown
import com.example.guard.GuardSmsQueue
import com.example.guard.GuardSmsSender
import com.example.guard.GuardSmsStatus
import com.example.guard.GuardTelemetryWakeGate
import com.example.guard.GuardTriggerContext
import com.example.guard.GuardTriggerContextStore
import com.example.guard.GuardTriggerSource
import com.example.guard.GuardVolumeShield
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSubscriptionManager
import org.robolectric.shadows.ShadowSmsManager

@Implements(SmsManager::class)
class GuardTestSmsManagerShadow : ShadowSmsManager() {
    @Implementation
    protected fun divideMessage(text: String): ArrayList<String> {
        val limit = if (text.all { it.code < 128 }) 153 else 67
        return ArrayList(text.chunked(limit))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [GuardTestSmsManagerShadow::class])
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
    fun hyperOsPowerPluginDialogIsRecognizedOnlyWithPowerText() {
        assertTrue(GuardPowerMenuDetector.isSystemUiLikePackage("miui.systemui.plugin"))
        assertTrue(GuardPowerMenuDetector.isPotentialPowerMenuPackage("miui.systemui.plugin"))
        assertTrue(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "miui.systemui.plugin",
                "android.app.Dialog",
                "Power off\nReboot\nEmergency",
            ),
        )
        assertTrue(
            GuardPowerMenuDetector.looksLikeShadePowerDialog(
                "miui.systemui.plugin",
                "Power off\nRestart\nEmergency",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.isProbablePowerWindow(
                "miui.systemui.plugin",
                "android.app.Dialog",
            ),
        )
        assertFalse(
            GuardPowerMenuDetector.looksLikePowerMenu(
                "miui.systemui.plugin",
                "android.app.Dialog",
                "Choose input method",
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
    fun adminNotificationDeleteStoreHidesPendingAndDeletedIds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AdminNotificationDeleteStore(context)
        store.clear()
        try {
            store.add("message-a")
            assertEquals(setOf("message-a"), store.pendingIds())
            assertTrue(store.hiddenIds().contains("message-a"))

            store.markDeleted("message-a")
            assertTrue(store.pendingIds().isEmpty())
            assertTrue(store.deletedIds().contains("message-a"))
            assertTrue(store.hiddenIds().contains("message-a"))

            store.add("message-b")
            store.remove("message-b")
            assertFalse(store.hiddenIds().contains("message-b"))
        } finally {
            store.clear()
        }
    }

    @Test
    fun adminInboxSeenStoreTracksSeenMessagesAndClears() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AdminInboxSeenStore(context)
        try {
            store.clear()
            assertTrue(store.seenIds().isEmpty())

            store.markSeen(listOf("message-a", "message-b"))
            assertEquals(setOf("message-a", "message-b"), store.seenIds())

            store.markSeen(listOf("message-c"))
            assertEquals(setOf("message-a", "message-b", "message-c"), store.seenIds())
        } finally {
            store.clear()
        }
        assertTrue(store.seenIds().isEmpty())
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
    fun photoCaptureSettingDefaultsOnAndCanBeDisabled() {
        assertTrue(GuardSettings().photoCaptureEnabled)
        assertFalse(GuardSettings(photoCaptureEnabled = false).photoCaptureEnabled)
    }

    @Test
    fun notificationReplyContextIsRetainedPerIncidentUntilExpiry() {
        val context = GuardNotificationContext(
            packageName = "com.whatsapp",
            sender = "Test Sender",
            replyAction = null,
        )
        GuardNotificationReplyStore.rememberForIncident(
            "incident-reply-1",
            context,
            nowMillis = 1_000L,
        )
        assertEquals(
            context,
            GuardNotificationReplyStore.getForIncident("incident-reply-1", nowMillis = 2_000L),
        )
        assertNull(
            GuardNotificationReplyStore.getForIncident(
                "incident-reply-1",
                nowMillis = 1_000L + 60 * 60 * 1000L + 1,
            ),
        )
        GuardNotificationReplyStore.rememberForIncident(
            "incident-reply-2",
            context,
            nowMillis = 5_000L,
        )
        GuardNotificationReplyStore.clearForIncident("incident-reply-2")
        assertNull(
            GuardNotificationReplyStore.getForIncident("incident-reply-2", nowMillis = 6_000L),
        )
    }

    @Test
    fun notificationReplyFallbackIsScopedToNotificationTriggers() {
        val context = GuardNotificationContext(
            packageName = "com.whatsapp",
            sender = "Chat Sender",
            replyAction = null,
        )
        GuardNotificationReplyStore.remember(context)
        try {
            assertEquals(
                context,
                GuardEmergencyOrchestrator.notificationReplyContext(
                    GuardTriggerSource.NOTIFICATION,
                    null,
                ),
            )
            assertNull(
                GuardEmergencyOrchestrator.notificationReplyContext(
                    GuardTriggerSource.SMS,
                    null,
                ),
            )
            assertNull(
                GuardEmergencyOrchestrator.notificationReplyContext(
                    GuardTriggerSource.SMS,
                    context,
                ),
            )
        } finally {
            GuardNotificationReplyStore.clear()
        }
    }

    @Test
    fun triggerContextPersistsSenderPhoneAndScopesGdRequestToTriggerVersion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GuardTriggerContextStore(context)
        val incidentId = "guard-trigger-context-${System.nanoTime()}"
        val savedAt = System.currentTimeMillis()
        try {
            store.save(
                GuardTriggerContext(
                    incidentId = incidentId,
                    channel = "sms",
                    senderMasked = "+8801712345678",
                    senderPhone = "+8801712345678",
                    packageName = "",
                    notificationKey = "",
                    hasReplyAction = false,
                    savedAtMillis = savedAt,
                ),
            )
            val loaded = store.get(incidentId)
            assertNotNull(loaded)
            assertEquals("+8801712345678", loaded!!.senderPhone)
            assertFalse(store.wasGdRequested(incidentId, savedAt))

            store.markGdRequested(incidentId, savedAt)
            assertTrue(store.wasGdRequested(incidentId, savedAt))
            assertFalse(store.wasGdRequested(incidentId, savedAt + 1L))

            val secondSavedAt = savedAt + 2L
            store.save(
                GuardTriggerContext(
                    incidentId = incidentId,
                    channel = "sms",
                    senderMasked = "+8801987654321",
                    senderPhone = "+8801987654321",
                    packageName = "",
                    notificationKey = "",
                    hasReplyAction = false,
                    savedAtMillis = secondSavedAt,
                ),
            )
            val updated = store.get(incidentId)
            assertNotNull(updated)
            assertEquals("+8801987654321", updated!!.senderPhone)
            assertEquals(secondSavedAt, updated.savedAtMillis)
            assertFalse(store.wasGdRequested(incidentId, secondSavedAt))
            assertFalse(store.wasGdRequested(incidentId, savedAt))

            store.markGdRequested(incidentId, secondSavedAt)
            assertTrue(store.wasGdRequested(incidentId, secondSavedAt))
        } finally {
            store.clear(incidentId)
        }
        assertNull(store.get(incidentId))
    }

    @Test
    fun gdGateWaitsForAlertAndPhotoSettlementOfCurrentTrigger() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GuardTriggerContextStore(context)
        val incidentId = "guard-gd-gate-${System.nanoTime()}"
        val savedAt = System.currentTimeMillis()
        try {
            store.save(
                GuardTriggerContext(
                    incidentId = incidentId,
                    channel = "notification",
                    senderMasked = "Chat Sender",
                    senderPhone = "",
                    packageName = "com.whatsapp",
                    notificationKey = "chat-key",
                    hasReplyAction = true,
                    savedAtMillis = savedAt,
                ),
            )
            assertFalse(store.isGdGateOpen(incidentId, savedAt, savedAt + 50L))

            store.markAlertAttempted(incidentId, savedAt)
            assertFalse(store.isGdGateOpen(incidentId, savedAt, savedAt + 100L))

            store.markPhotoLinkSettled(incidentId, savedAt)
            assertTrue(store.isGdGateOpen(incidentId, savedAt, savedAt + 150L))
            assertTrue(store.isGdGateOpen(incidentId, savedAt, savedAt + 30_000L))

            val nextSavedAt = savedAt + 1_000L
            store.save(
                GuardTriggerContext(
                    incidentId = incidentId,
                    channel = "sms",
                    senderMasked = "+8801712345678",
                    senderPhone = "+8801712345678",
                    packageName = "",
                    notificationKey = "",
                    hasReplyAction = false,
                    savedAtMillis = nextSavedAt,
                ),
            )
            assertFalse(store.isGdGateOpen(incidentId, nextSavedAt, nextSavedAt + 100L))
            assertFalse(store.isGdGateOpen(incidentId, savedAt, nextSavedAt + 100L))

            store.markAlertAttempted(incidentId, nextSavedAt)
            assertEquals(nextSavedAt, store.markPhotoLinkSettledForCurrentTrigger(incidentId))
            assertTrue(store.isGdGateOpen(incidentId, nextSavedAt, nextSavedAt + 100L))
            assertFalse(store.isGdGateOpen(incidentId, savedAt, nextSavedAt + 100L))
        } finally {
            store.clear(incidentId)
        }
    }

    @Test
    fun gdGateTimeoutPreventsStuckIntakeWhenCaptureNeverReportsBack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GuardTriggerContextStore(context)
        val incidentId = "guard-gd-gate-timeout-${System.nanoTime()}"
        val savedAt = System.currentTimeMillis()
        try {
            store.save(
                GuardTriggerContext(
                    incidentId = incidentId,
                    channel = "sms",
                    senderMasked = "+8801712345678",
                    senderPhone = "+8801712345678",
                    packageName = "",
                    notificationKey = "",
                    hasReplyAction = false,
                    savedAtMillis = savedAt,
                ),
            )
            store.markAlertAttempted(incidentId, savedAt)

            assertFalse(store.isGdGateOpen(incidentId, savedAt, savedAt + 29_999L))
            assertTrue(store.isGdGateOpen(incidentId, savedAt, savedAt + 30_000L))
        } finally {
            store.clear(incidentId)
        }
    }

    @Test
    fun guardMediaQueueMovesThroughUploadAndLinkStates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GuardianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.guardMediaQueueDao()
            val entity = GuardMediaQueueEntity(
                incidentId = "incident-media-1",
                recipient = "+8801712345678",
                rearPath = "rear.jpg",
                frontPath = "front.jpg",
            )
            dao.insert(entity)

            val pending = dao.getDue(10).single()
            assertEquals(GuardMediaQueueStatus.PENDING, pending.status)
            assertEquals("incident-media-1", pending.incidentId)

            dao.markAttempt(entity.id, "offline")
            dao.markUploaded(entity.id, "https://example.test/api/v1/guard/media/token")
            val uploaded = dao.getDue(10).single()
            assertEquals(GuardMediaQueueStatus.UPLOADED, uploaded.status)
            assertEquals(1, uploaded.attempts)
            assertNotNull(uploaded.viewUrl)

            dao.markLinkSent(entity.id)
            assertTrue(dao.getDue(10).isEmpty())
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
                hasLocationConsent = false,
                hasLocationPermission = false,
                locationEnabled = false,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = false,
                hasLocationConsent = true,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationConsent = true,
                hasLocationPermission = false,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationConsent = true,
                hasLocationPermission = true,
                locationEnabled = false,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationConsent = false,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.LOCATION_PING,
            GuardRemoteCommandPolicy.evaluate(
                "request_location_ping",
                armed = true,
                hasLocationConsent = true,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
        assertEquals(
            GuardRemoteCommandPolicy.Action.REJECT,
            GuardRemoteCommandPolicy.evaluate(
                "remote_wipe",
                armed = true,
                hasLocationConsent = true,
                hasLocationPermission = true,
                locationEnabled = true,
            ).action,
        )
    }

    @Test
    fun remoteCommandPolicyAllowsAdminControlCommandsRegardlessOfArmState() {
        data class Case(val command: String, val action: GuardRemoteCommandPolicy.Action)

        listOf(
            Case("sync_now", GuardRemoteCommandPolicy.Action.SYNC_NOW),
            Case("engage_lockdown", GuardRemoteCommandPolicy.Action.ENGAGE_LOCKDOWN),
            Case("end_lockdown", GuardRemoteCommandPolicy.Action.END_LOCKDOWN),
            Case("stop_siren", GuardRemoteCommandPolicy.Action.STOP_SIREN),
        ).forEach { case ->
            assertEquals(
                case.action,
                GuardRemoteCommandPolicy.evaluate(
                    case.command,
                    armed = false,
                    hasLocationConsent = false,
                    hasLocationPermission = false,
                    locationEnabled = false,
                ).action,
            )
        }
    }

    @Test
    fun telemetryWakeGateDefersRequestsUntilAllRunsFinish() {
        val gate = GuardTelemetryWakeGate()
        assertTrue(gate.requestEnqueue())
        gate.markRunning()
        gate.markRunning()
        assertFalse(gate.requestEnqueue())
        assertFalse(gate.requestEnqueue())
        assertFalse(gate.markFinished())
        assertTrue(gate.markFinished())
        assertFalse(gate.markFinished())
        assertTrue(gate.requestEnqueue())
    }

    @Test
    fun commandAckOutboxPersistsReplacesAndClearsPendingAcks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val outbox = GuardCommandAckOutbox(context)
        outbox.clear()

        outbox.add(
            "command-1",
            GuardCommandAckReq(
                deviceFingerprint = "fingerprint-0001",
                status = "failed",
                result = null,
                error = "Unable to stop siren",
            ),
        )
        outbox.add(
            "command-2",
            GuardCommandAckReq(
                deviceFingerprint = "fingerprint-0001",
                status = "acknowledged",
                result = "lockdown released by administrator",
                error = null,
            ),
        )
        outbox.add(
            "command-1",
            GuardCommandAckReq(
                deviceFingerprint = "fingerprint-0001",
                status = "acknowledged",
                result = "siren stopped by administrator",
                error = null,
            ),
        )

        val pending = outbox.pending().associateBy { it.commandId }
        assertEquals(setOf("command-1", "command-2"), pending.keys)
        assertEquals("acknowledged", pending.getValue("command-1").request.status)
        assertEquals("acknowledged", pending.getValue("command-2").request.status)
        assertNull(pending.getValue("command-2").request.error)

        outbox.remove("command-1")
        assertEquals(listOf("command-2"), outbox.pending().map { it.commandId })

        outbox.clear()
        assertTrue(outbox.pending().isEmpty())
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

    @Test
    fun smsRecipientValidationMatchesSameLineAcrossCountryPrefixes() {
        assertTrue(GuardSmsSender.isValidPhone("+8801712345678"))
        assertTrue(GuardSmsSender.isValidPhone("01712345678"))
        assertFalse(GuardSmsSender.isValidPhone("12345"))
        assertFalse(GuardSmsSender.isValidPhone("+88017abc5678"))

        assertTrue(GuardSmsSender.sameNumber("+8801712345678", "01712345678"))
        assertTrue(GuardSmsSender.sameNumber("01712-345678", "+880 1712 345678"))
        assertFalse(GuardSmsSender.sameNumber("+8801712345678", "01712345679"))
        assertFalse(GuardSmsSender.sameNumber("", "01712345678"))
    }

    @Test
    fun senderMaskingKeepsNamesAndHidesFormattedPhones() {
        assertEquals("Ayesha", GuardSmsSender.maskSender("Ayesha"))
        assertEquals("*********5678", GuardSmsSender.maskSender("+880 1712/345678"))
        assertEquals("Ayesha *********5678", GuardSmsSender.maskSender("Ayesha +880 1712/345678"))
    }

    @Test
    fun emergencySmsIncludesIncidentCoordinatesAndHonestNetworkState() {
        val now = System.currentTimeMillis()
        val location = Location("gps").apply {
            latitude = 23.8103
            longitude = 90.4125
            accuracy = 12f
            time = now - 15_000L
            provider = "gps"
        }
        val device = GuardDeviceInfo(
            model = "Pixel 8",
            batteryPercent = 63,
            charging = false,
            network = "data off; SMS (Grameenphone)",
            time = "09 Dec 2026, 10:00",
        )
        val message = GuardContactAlerter.buildMessage(
            source = GuardTriggerSource.SMS,
            device = device,
            location = location,
            incidentId = "incident-abcdef123456",
        )

        assertTrue(message.startsWith(GuardContactAlerter.ALERT_MARKER))
        assertTrue(message.contains("Ref: ef123456"))
        assertTrue(message.contains("Network: data off; SMS (Grameenphone)"))
        assertTrue(message.contains("Location: 23.81030,90.41250 +/- 12m"))
        assertTrue(message.contains("(gps)"))
        assertTrue(message.contains("https://maps.google.com/?q=23.810300,90.412500"))
        assertTrue(message.all { it.code < 128 })
    }

    @Test
    fun locationUpdateStaysCompactAndShowsUnavailableState() {
        val location = Location("network").apply {
            latitude = -6.2088
            longitude = 106.8456
            accuracy = 25f
            time = System.currentTimeMillis()
            provider = "network"
        }
        val update = GuardContactAlerter.buildLocationUpdate(location)

        assertTrue(update.startsWith("Guardian location update:"))
        assertTrue(update.contains("-6.20880,106.84560 +/- 25m"))
        assertTrue(update.contains("(network)"))
        assertTrue(update.contains("https://maps.google.com/?q=-6.208800,106.845600"))
        assertFalse(update.contains("Ref:"))
        assertTrue(GuardContactAlerter.buildLocationUpdate(null).contains("Location: unavailable"))
    }

    @Test
    fun locationHelperChoosesFreshestValidCachedFixAndShortCircuitsFreshCache() {
        val now = System.currentTimeMillis()
        val stale = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 23.8103
            longitude = 90.4125
            accuracy = 25f
            time = now - 10 * 60 * 1000L
            provider = LocationManager.NETWORK_PROVIDER
        }
        val fresh = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 23.8203
            longitude = 90.4225
            accuracy = 8f
            time = now - 5_000L
            provider = LocationManager.GPS_PROVIDER
        }
        val invalid = Location(LocationManager.PASSIVE_PROVIDER).apply {
            latitude = 0.0
            longitude = 0.0
            time = now
            provider = LocationManager.PASSIVE_PROVIDER
        }

        val best = GuardLocationHelper.bestCachedLocation(listOf(stale, null, invalid, fresh))
        assertNotNull(best)
        assertEquals(LocationManager.GPS_PROVIDER, best!!.provider)
        assertEquals(23.8203, best.latitude, 0.0001)
        assertEquals(90.4225, best.longitude, 0.0001)
        assertTrue(GuardLocationHelper.isFreshCachedLocation(fresh, now))
        assertFalse(GuardLocationHelper.isFreshCachedLocation(stale, now))
        assertFalse(GuardLocationHelper.isFreshCachedLocation(null, now))
    }

    @Test
    fun lastKnownLocationQueriesProvidersAndCurrentLocationUsesFreshCache() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(context)
        shadowApp.grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowManager = shadowOf(manager)
        val now = System.currentTimeMillis()
        val gps = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 23.8103
            longitude = 90.4125
            accuracy = 15f
            time = now - 60_000L
        }
        val network = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 23.8203
            longitude = 90.4225
            accuracy = 10f
            time = now - 1_000L
        }
        shadowManager.setLastKnownLocation(LocationManager.GPS_PROVIDER, gps)
        shadowManager.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, network)
        try {
            val cached = GuardLocationHelper.getLastKnownLocation(context)
            assertNotNull(cached)
            assertEquals(LocationManager.NETWORK_PROVIDER, cached!!.provider)
            assertEquals(23.8203, cached.latitude, 0.0001)

            val current = GuardLocationHelper.getCurrentLocation(context, timeoutMs = 200L)
            assertNotNull(current)
            assertEquals(LocationManager.NETWORK_PROVIDER, current!!.provider)
            assertEquals(network.time, current.time)
        } finally {
            shadowApp.denyPermissions(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
        }
    }

    @Test
    fun smsSenderFailsClearlyWithoutSendPermission() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).denyPermissions(Manifest.permission.SEND_SMS)

        val result = GuardSmsSender.send(
            context = context,
            phoneNumber = "+8801712345678",
            message = "permission check",
            timeoutMs = 50,
        )

        assertEquals(GuardSmsStatus.FAILED, result.status)
        assertEquals("SEND_SMS permission missing", result.reason)
    }

    @Test
    fun smsSenderWaitsForEveryMultipartSegmentAndReturnsSent() = runTest {
        val context = prepareSmsSender()
        val deferred = async {
            GuardSmsSender.send(
                context = context,
                phoneNumber = "+8801712345678",
                message = "A".repeat(400),
                timeoutMs = 5_000,
            )
        }
        runCurrent()

        if (deferred.isCompleted) {
            val early = deferred.await()
            throw AssertionError("Sender finished early: ${early.status} ${early.reason}")
        }
        val params = shadowOf(SmsManager.getDefault()).lastSentMultipartTextMessageParams
        assertNotNull(params)
        assertTrue(params!!.parts.size > 1)
        params.sentIntents.forEach { it.send(Activity.RESULT_OK) }
        shadowOf(Looper.getMainLooper()).idle()
        runCurrent()

        val result = deferred.await()
        assertEquals(GuardSmsStatus.SENT, result.status)
        assertEquals(params.parts.size, result.parts)
    }

    @Test
    fun smsSenderReportsNoServiceAsRetryable() = runTest {
        val context = prepareSmsSender()
        val deferred = async {
            GuardSmsSender.send(
                context = context,
                phoneNumber = "+8801712345678",
                message = "retry test",
                timeoutMs = 5_000,
            )
        }
        runCurrent()

        val params = shadowOf(SmsManager.getDefault()).lastSentMultipartTextMessageParams
        assertNotNull(params)
        params!!.sentIntents.forEach { it.send(SmsManager.RESULT_ERROR_NO_SERVICE) }
        shadowOf(Looper.getMainLooper()).idle()
        runCurrent()

        val result = deferred.await()
        assertEquals(GuardSmsStatus.RETRY, result.status)
        assertEquals("No cellular service", result.reason)
        assertEquals(SmsManager.RESULT_ERROR_NO_SERVICE, result.resultCode)
    }

    private fun prepareSmsSender(): Application {
        val context = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(context).grantPermissions(Manifest.permission.SEND_SMS)
        ShadowSubscriptionManager.setDefaultSmsSubscriptionId(
            SubscriptionManager.INVALID_SUBSCRIPTION_ID,
        )
        val subscriptions = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE)
            as SubscriptionManager
        shadowOf(subscriptions).setActiveSubscriptionInfoList(emptyList<SubscriptionInfo>())
        ShadowSmsManager.reset()
        return context
    }

    @Test
    fun smsQueueDeduplicatesRetriesCapsEntriesAndRemovesSentItems() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val queue = GuardSmsQueue(context)
        try {
            queue.pending().forEach { queue.remove(it.id) }

            assertTrue(queue.enqueue("+8801712345678", "queued alert"))
            assertFalse(queue.enqueue("+8801712345678", "queued alert"))
            assertEquals(1, queue.count())

            val pending = queue.pending().single()
            queue.markRetry(pending.id, "No cellular service")
            val retried = queue.pending().single()
            assertEquals(1, retried.attempts)
            assertEquals("No cellular service", retried.lastReason)

            queue.remove(retried.id)
            assertEquals(0, queue.count())
            assertFalse(queue.enqueue("123", "invalid recipient"))
        } finally {
            queue.pending().forEach { queue.remove(it.id) }
        }
    }

    @Test
    fun smsQueuePurgeLocationDropsOnlyLocationBearingMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val queue = GuardSmsQueue(context)
        try {
            queue.pending().forEach { queue.remove(it.id) }

            assertTrue(
                queue.enqueue(
                    "+8801712345678",
                    "Guardian alert:\nLocation: 23.81030,90.41250 (gps)\n" +
                        "https://maps.google.com/?q=23.810300,90.412500",
                ),
            )
            assertTrue(queue.enqueue("+8801712345678", "Guardian photo link ready"))

            queue.purgeLocation()

            val pending = queue.pending()
            assertEquals(1, pending.size)
            assertEquals("Guardian photo link ready", pending.single().message)
        } finally {
            queue.pending().forEach { queue.remove(it.id) }
        }
    }

    @Test
    fun smsQueueKeepsNewestEntriesWhenCapIsReached() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val queue = GuardSmsQueue(context)
        try {
            queue.pending().forEach { queue.remove(it.id) }
            repeat(GuardConstants.SMS_QUEUE_MAX_ENTRIES + 1) { index ->
                assertTrue(queue.enqueue("+8801712345678", "cap $index"))
            }

            val pending = queue.pending()
            assertEquals(GuardConstants.SMS_QUEUE_MAX_ENTRIES, pending.size)
            assertFalse(pending.any { it.message == "cap 0" })
            assertTrue(pending.any { it.message == "cap ${GuardConstants.SMS_QUEUE_MAX_ENTRIES}" })
        } finally {
            queue.pending().forEach { queue.remove(it.id) }
        }
    }

    @Test
    fun assistantMarkdownIsRenderedAsCleanChatText() {
        val raw =
            "**Step 1:** Call 999.\n\n### What to do\n* Block your SIM via 121\n" +
                "* File an online GD at [gd.police.gov.bd](https://gd.police.gov.bd)\n\n" +
                "Use `121` or *carefully* check __details__."
        val clean = cleanAssistantMarkdown(raw)
        assertFalse(clean.contains("**"))
        assertFalse(clean.contains("`"))
        assertFalse(clean.contains("#"))
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("\n\n\n"))
        assertTrue(clean.contains("Step 1: Call 999."))
        assertTrue(clean.contains("What to do"))
        assertTrue(clean.contains("• Block your SIM via 121"))
        assertTrue(clean.contains("gd.police.gov.bd (https://gd.police.gov.bd)"))
        assertTrue(clean.contains("Use 121 or carefully check details."))
        val styled = assistantAnnotatedText(raw)
        assertEquals(clean, styled.text)
        assertTrue(styled.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
    }

    @Test
    fun authErrorsDistinguishBadCredentialsFromServerOutage() {
        assertEquals(
            "Invalid email or password",
            AuthErrorMessages.loginFailure(401, """{"detail":"Invalid email or password"}"""),
        )
        val outage = AuthErrorMessages.loginFailure(502, "<html>Bad Gateway</html>")
        assertTrue(outage.contains("temporarily unavailable (HTTP 502)"))
        assertTrue(outage.contains("not a wrong-password error"))
        assertTrue(AuthErrorMessages.loginFailure(429, null).contains("Too many login attempts"))
        assertEquals(
            "An account with this email already exists",
            AuthErrorMessages.registrationFailure(409, """{"detail":"An account with this email already exists"}"""),
        )
        val invalid = AuthErrorMessages.registrationFailure(
            422,
            """{"detail":[{"loc":["body","email"],"msg":"value is not a valid email address"}]}""",
        )
        assertTrue(invalid.contains("body.email"))
        assertTrue(invalid.contains("value is not a valid email address"))
        val registrationOutage = AuthErrorMessages.registrationFailure(502, "")
        assertTrue(registrationOutage.contains("temporarily unavailable (HTTP 502)"))
        assertTrue(registrationOutage.contains("not created"))
        val network = AuthErrorMessages.registrationNetworkFailure(java.io.IOException("timeout"))
        assertTrue(network.contains("timeout"))
        assertTrue(network.contains("not created"))
        assertFalse(network.contains("Offline local workspace created"))
    }

    @Test
    fun tokenRefreshOnlySignsOutOnExplicitAuthRejection() {
        assertTrue(shouldSignOutAfterRefreshFailure(401))
        assertTrue(shouldSignOutAfterRefreshFailure(403))
        assertFalse(shouldSignOutAfterRefreshFailure(0))
        assertFalse(shouldSignOutAfterRefreshFailure(429))
        assertFalse(shouldSignOutAfterRefreshFailure(500))
        assertFalse(shouldSignOutAfterRefreshFailure(502))
    }

    @Test
    fun databaseMigrationResetClearsStaleSessionAndBlocksOfflineBypass() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = UserPreferencesRepository(context)
        val db = Room.inMemoryDatabaseBuilder(context, GuardianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = GuardianRepository(context, db, prefsRepo)
        try {
            prefsRepo.setSession("Old User", "offline@local", "", "", offlineOnly = true)
            prefsRepo.updatePrivacy(true, true, true)
            prefsRepo.setLocationConsentOwner("offline@local", synced = true)
            assertTrue(prefsRepo.prefsFlow.first().hasGuardLocationConsent)
            assertTrue(prefsRepo.resetSessionForDatabaseMigration())
            val migrated = prefsRepo.prefsFlow.first()
            assertFalse(migrated.isLoggedIn)
            assertFalse(migrated.offlineModeOnly)
            assertTrue(migrated.dbMigrationReloginRequired)
            assertTrue(migrated.onboardingDone)
            assertEquals("", migrated.accessToken)
            assertFalse(migrated.consentLocation)
            assertFalse(migrated.hasGuardLocationConsent)
            assertEquals("", migrated.consentLocationOwner)
            assertFalse(migrated.consentLocationSynced)

            repo.activateOfflineWorkspace("Old User")
            val stillLocked = prefsRepo.prefsFlow.first()
            assertFalse(stillLocked.isLoggedIn)
            assertTrue(stillLocked.dbMigrationReloginRequired)

            prefsRepo.setSession("New User", "new@example.com", "", "", offlineOnly = false)
            val reauthenticated = prefsRepo.prefsFlow.first()
            assertTrue(reauthenticated.isLoggedIn)
            assertFalse(reauthenticated.dbMigrationReloginRequired)
        } finally {
            prefsRepo.signOut()
            db.close()
        }
    }

    @Test
    fun legacyLocationConsentSyncRepairOnlyTargetsMatchingLoggedInOwner() {
        assertTrue(
            shouldInvalidateLocationConsentSync(
                isLoggedIn = true,
                consentLocation = true,
                consentLocationOwner = "User@Example.com ",
                email = " user@example.com",
                consentLocationSynced = true,
            )
        )
        assertFalse(
            shouldInvalidateLocationConsentSync(
                isLoggedIn = true,
                consentLocation = true,
                consentLocationOwner = "user@example.com",
                email = "user@example.com",
                consentLocationSynced = false,
            )
        )
        assertFalse(
            shouldInvalidateLocationConsentSync(
                isLoggedIn = true,
                consentLocation = true,
                consentLocationOwner = "other@example.com",
                email = "user@example.com",
                consentLocationSynced = true,
            )
        )
        assertFalse(
            shouldInvalidateLocationConsentSync(
                isLoggedIn = false,
                consentLocation = true,
                consentLocationOwner = "user@example.com",
                email = "user@example.com",
                consentLocationSynced = true,
            )
        )
        assertFalse(
            shouldInvalidateLocationConsentSync(
                isLoggedIn = true,
                consentLocation = false,
                consentLocationOwner = "user@example.com",
                email = "user@example.com",
                consentLocationSynced = true,
            )
        )
    }

    @Test
    fun authEmailAndPhoneValidationRejectCommonTypos() {
        assertTrue(isValidAuthEmail("user@example.com"))
        assertTrue(isValidAuthEmail("  first.last+tag@sub.example.co.uk  "))
        assertFalse(isValidAuthEmail(""))
        assertFalse(isValidAuthEmail("user"))
        assertFalse(isValidAuthEmail("user@"))
        assertFalse(isValidAuthEmail("@example.com"))
        assertFalse(isValidAuthEmail("user@example"))
        assertFalse(isValidAuthEmail("user@example.c"))
        assertFalse(isValidAuthEmail("user name@example.com"))
        assertFalse(isValidAuthEmail("user@example..com"))
        assertFalse(isValidAuthEmail("user@-example.com"))
        assertFalse(isValidAuthEmail("a@b@c.com"))
        assertTrue(isValidAuthPhone(""))
        assertTrue(isValidAuthPhone("+880 1712-345678"))
        assertFalse(isValidAuthPhone("12345"))
        assertFalse(isValidAuthPhone("abc123456"))
    }

    @Test
    fun authErrorsAreLocalizedInBangla() {
        assertEquals(
            "ইমেইল বা পাসওয়ার্ড ভুল।",
            AuthErrorMessages.loginFailure(401, """{"detail":"Invalid email or password"}""", "bn"),
        )
        val outage = AuthErrorMessages.loginFailure(502, "", "bn")
        assertTrue(outage.contains("HTTP 502"))
        assertTrue(outage.contains("ভুল পাসওয়ার্ডের সমস্যা নয়"))
        val conflict = AuthErrorMessages.registrationFailure(409, "", "bn")
        assertTrue(conflict.contains("অ্যাকাউন্ট"))
        val network = AuthErrorMessages.loginNetworkFailure(java.io.IOException("timeout"), "bn")
        assertTrue(network.contains("timeout"))
        assertTrue(network.contains("পৌঁছানো যায়নি"))
    }
}
