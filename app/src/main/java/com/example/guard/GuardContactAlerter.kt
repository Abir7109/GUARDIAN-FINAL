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
            val message = buildMessage(source, device, location)
            if (GuardSmsSender.send(context, phone, message)) {
                sent += 1
                try {
                    app.repository.logContactShare(
                        incidentId = incidentId,
                        contact = contact,
                        includeLocation = location != null,
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Contact share was sent but could not be logged", e)
                }
            }
        }
        return sent
    }

    fun buildMessage(
        source: GuardTriggerSource,
        device: GuardDeviceInfo,
        location: Location?,
    ): String {
        val map = if (location != null) {
            "https://maps.google.com/?q=${location.latitude},${location.longitude}"
        } else {
            "Location unavailable"
        }
        return buildString {
            appendLine("$ALERT_MARKER possible unauthorized use of this device.")
            appendLine("Source: ${source.label}")
            appendLine("Device: ${device.model}")
            appendLine("Battery: ${device.batteryPercent}%${if (device.charging) " (charging)" else ""}")
            appendLine("Network: ${device.network}")
            appendLine("Time: ${device.time}")
            append(map)
        }.trim()
    }
}
