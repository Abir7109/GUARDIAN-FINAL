package com.example.guard

import android.content.Context
import android.location.Location
import android.util.Log
import com.example.GuardianApplication
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.flow.first

object GuardContactAlerter {
    private const val TAG = "GuardContacts"
    const val ALERT_MARKER = "Guardian alert:"

    suspend fun alertConsentingContacts(
        context: Context,
        incidentId: String,
        source: GuardTriggerSource,
        device: GuardDeviceInfo,
        location: Location?,
        excludePhone: String? = null,
    ): Int {
        val app = context.applicationContext as? GuardianApplication ?: return 0
        val safeLocation = location.takeIf { GuardLocationConsent.isGranted(context) }
        val contacts = try {
            app.repository.contactsFlow.first()
        } catch (e: Exception) {
            Log.w(TAG, "Unable to load trusted contacts", e)
            return 0
        }
        var sent = 0
        val alreadySent = mutableSetOf<String>()
        contacts.filter { it.notifySmsConsent }.forEach { contact ->
            val phone = KeystoreCryptoManager.decrypt(contact.phoneEncrypted)
            if (!GuardSmsSender.isValidPhone(phone)) return@forEach
            if (excludePhone != null && GuardSmsSender.sameNumber(phone, excludePhone)) {
                return@forEach
            }
            if (GuardSmsSender.isOwnNumber(context, phone)) {
                return@forEach
            }
            val digits = phone.filter(Char::isDigit).takeLast(10)
            if (!alreadySent.add(digits)) return@forEach
            val message = buildMessage(source, device, safeLocation, incidentId)
            val result = GuardSmsDispatcher.send(context, phone, message, incidentId)
            if (result.accepted) {
                sent += 1
                try {
                    app.repository.logContactShare(
                        incidentId = incidentId,
                        contact = contact,
                        includeLocation = safeLocation != null,
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Contact share was sent but could not be logged", e)
                }
            }
        }
        return sent
    }

    fun buildLocationUpdate(location: Location?): String {
        if (location == null) return "Guardian location update:\nLocation: unavailable"
        return buildString {
            appendLine("Guardian location update:")
            appendLine("Location: ${GuardLocationHelper.formatLocation(location)}")
            GuardLocationHelper.mapLink(location)?.let { append(it) }
        }.trim()
    }

    fun buildMessage(
        source: GuardTriggerSource,
        device: GuardDeviceInfo,
        location: Location?,
        incidentId: String? = null,
    ): String {
        return buildString {
            appendLine("$ALERT_MARKER possible unauthorized use of this device.")
            if (!incidentId.isNullOrBlank()) {
                appendLine("Ref: ${incidentId.takeLast(8)}")
            }
            appendLine("Source: ${source.label}")
            appendLine("Device: ${device.model}")
            appendLine("Battery: ${device.batteryPercent}%${if (device.charging) " (charging)" else ""}")
            appendLine("Network: ${device.network}")
            appendLine("Time: ${device.time}")
            if (location != null) {
                appendLine("Location: ${GuardLocationHelper.formatLocation(location)}")
                GuardLocationHelper.mapLink(location)?.let { append(it) }
            } else {
                append("Location: unavailable")
            }
        }.trim()
    }
}
