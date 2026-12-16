package com.example.guard

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

enum class GuardSmsStatus {
    SENT,
    RETRY,
    FAILED,
}

data class GuardSmsResult(
    val status: GuardSmsStatus,
    val parts: Int = 0,
    val subscriptionId: Int? = null,
    val resultCode: Int? = null,
    val reason: String? = null,
) {
    val sent: Boolean get() = status == GuardSmsStatus.SENT
    val retryable: Boolean get() = status == GuardSmsStatus.RETRY
}

object GuardSmsSender {
    private const val TAG = "GuardSmsSender"
    private val nextSendId = AtomicInteger(10_000)

    fun isValidPhone(number: String): Boolean = number.matches(Regex("^\\+?[0-9]{7,15}$"))

    fun maskPhone(number: String): String {
        val digits = number.filter(Char::isDigit)
        if (digits.length < 4) return "****"
        return "*".repeat(digits.length - 4) + digits.takeLast(4)
    }

    fun maskSender(value: String): String {
        val trimmed = value.trim().take(120)
        if (trimmed.isEmpty()) return ""
        return Regex("\\+?\\d[\\d\\s()./-]{5,}\\d").replace(trimmed) { match ->
            maskPhone(match.value)
        }
    }

    fun sameNumber(first: String, second: String): Boolean {
        val left = comparableDigits(first)
        val right = comparableDigits(second)
        return left.isNotBlank() && left == right
    }

    @SuppressLint("MissingPermission")
    fun isOwnNumber(context: Context, phone: String): Boolean {
        if (!isValidPhone(phone)) return false
        val telephony = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val line1 = runCatching { telephony?.line1Number.orEmpty() }.getOrDefault("")
        if (sameNumber(line1, phone)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            val subscriptions =
                context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val numbers = runCatching {
                subscriptions?.activeSubscriptionInfoList.orEmpty().mapNotNull { info ->
                    runCatching { info.number }.getOrNull()
                }
            }.getOrDefault(emptyList())
            if (numbers.any { sameNumber(it.orEmpty(), phone) }) return true
        }
        return false
    }

    suspend fun send(
        context: Context,
        phoneNumber: String,
        message: String,
        timeoutMs: Long = GuardConstants.SMS_SEND_TIMEOUT_MS,
    ): GuardSmsResult {
        if (!isValidPhone(phoneNumber)) {
            return failed("Invalid destination number")
        }
        if (isOwnNumber(context, phoneNumber)) {
            Log.w(TAG, "Refusing to send SMS to this device's own number")
            return failed("Destination is this device's own number")
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "SEND_SMS permission missing")
            return failed("SEND_SMS permission missing")
        }
        if (message.isBlank()) return failed("Message is empty")

        val subscriptionIds = smsSubscriptionIds(context)
        if (subscriptionIds.isEmpty()) {
            return failed("No active SMS subscription")
        }

        var retryResult: GuardSmsResult? = null
        var failedResult: GuardSmsResult? = null
        for (subscriptionId in subscriptionIds) {
            val smsManager = smsManagerFor(subscriptionId) ?: continue
            val divided: ArrayList<String> = runCatching {
                smsManager.divideMessage(message)
            }.getOrElse { error ->
                Log.w(TAG, "Unable to divide SMS message", error)
                arrayListOf()
            }
            val parts: ArrayList<String> =
                if (divided.isEmpty()) fallbackDivideMessage(message) else divided
            if (parts.isEmpty()) {
                failedResult = failed("Unable to build SMS message")
                continue
            }
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "Sending SMS to ...${phoneNumber.takeLast(4)} parts=${parts.size} sub=$subscriptionId",
                )
            }
            val result = sendOnManager(context, smsManager, phoneNumber, parts, subscriptionId, timeoutMs)
            if (result.sent) return result
            if (result.retryable) {
                retryResult = result
            } else {
                failedResult = result
            }
        }
        return retryResult ?: failedResult ?: failed("No SMS subscription available")
    }

    private suspend fun sendOnManager(
        context: Context,
        smsManager: SmsManager,
        phoneNumber: String,
        parts: ArrayList<String>,
        subscriptionId: Int?,
        timeoutMs: Long,
    ): GuardSmsResult {
        val sendIds = ArrayList<Int>(parts.size)
        val sentIntents = ArrayList<PendingIntent>(parts.size)
        val waiters = ArrayList<CompletableDeferred<Int>>(parts.size)
        try {
            parts.forEach {
                val sendId = nextSendId.incrementAndGet()
                sendIds.add(sendId)
                sentIntents.add(sentPendingIntent(context, sendId))
                waiters.add(GuardSmsSentRegistry.register(sendId))
            }
            smsManager.sendMultipartTextMessage(phoneNumber, null, parts, sentIntents, null)
        } catch (e: Exception) {
            sendIds.forEach(GuardSmsSentRegistry::cancel)
            Log.w(TAG, "Unable to enqueue SMS", e)
            return retry("Unable to enqueue SMS: ${e.javaClass.simpleName}", subscriptionId)
        }

        val results = withTimeoutOrNull(timeoutMs) { waiters.awaitAll() }
        if (results == null) {
            sendIds.forEach(GuardSmsSentRegistry::cancel)
            return retry("Timed out waiting for SMS sent result", subscriptionId)
        }
        val failureCode = results.firstOrNull { it != Activity.RESULT_OK }
        if (failureCode == null) {
            return GuardSmsResult(
                status = GuardSmsStatus.SENT,
                parts = parts.size,
                subscriptionId = subscriptionId,
            )
        }
        val reason = when (failureCode) {
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Radio off"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Carrier rejected empty SMS"
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Carrier rejected SMS"
            else -> "SMS failed with result $failureCode"
        }
        val retryable = failureCode == SmsManager.RESULT_ERROR_RADIO_OFF ||
            failureCode == SmsManager.RESULT_ERROR_NO_SERVICE ||
            failureCode == SmsManager.RESULT_ERROR_GENERIC_FAILURE
        return GuardSmsResult(
            status = if (retryable) GuardSmsStatus.RETRY else GuardSmsStatus.FAILED,
            parts = parts.size,
            subscriptionId = subscriptionId,
            resultCode = failureCode,
            reason = reason,
        )
    }

    private fun sentPendingIntent(context: Context, sendId: Int): PendingIntent {
        val intent = Intent(context, GuardSmsSentReceiver::class.java)
            .setAction(GuardConstants.ACTION_SMS_SENT)
            .putExtra(GuardConstants.EXTRA_SMS_SEND_ID, sendId)
        return PendingIntent.getBroadcast(
            context,
            sendId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @SuppressLint("MissingPermission")
    private fun smsSubscriptionIds(context: Context): List<Int> {
        val manager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return listOf(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        val defaultId = runCatching {
            SubscriptionManager.getDefaultSmsSubscriptionId()
        }.getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        val activeIds = runCatching {
            manager.activeSubscriptionInfoList.orEmpty().map { it.subscriptionId }
        }.getOrDefault(emptyList())
        return (listOf(defaultId) + activeIds)
            .filter { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }
            .distinct()
            .ifEmpty { listOf(SubscriptionManager.INVALID_SUBSCRIPTION_ID) }
    }

    private fun smsManagerFor(subscriptionId: Int): SmsManager? {
        return try {
            if (subscriptionId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to create SmsManager for subscription $subscriptionId", e)
            null
        }
    }

    private fun fallbackDivideMessage(message: String): ArrayList<String> {
        val limit = if (message.all { it.code < 128 }) 153 else 67
        return ArrayList(message.chunked(limit).filter { it.isNotEmpty() })
    }

    private fun retry(reason: String, subscriptionId: Int?): GuardSmsResult = GuardSmsResult(
        status = GuardSmsStatus.RETRY,
        subscriptionId = subscriptionId,
        reason = reason,
    )

    private fun failed(reason: String): GuardSmsResult = GuardSmsResult(
        status = GuardSmsStatus.FAILED,
        reason = reason,
    )

    private fun comparableDigits(number: String): String {
        val digits = number.filter(Char::isDigit)
        return if (digits.length > 10) digits.takeLast(10) else digits
    }
}
