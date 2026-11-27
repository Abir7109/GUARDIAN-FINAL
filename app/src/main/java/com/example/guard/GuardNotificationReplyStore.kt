package com.example.guard

import java.util.concurrent.atomic.AtomicReference

data class GuardNotificationContext(
    val packageName: String,
    val sender: String,
    val replyAction: GuardReplyAction?,
)

object GuardNotificationReplyStore {
    private val current = AtomicReference<GuardNotificationContext?>(null)

    fun remember(context: GuardNotificationContext) {
        current.set(context)
    }

    fun get(): GuardNotificationContext? = current.get()

    fun clear() {
        current.set(null)
    }
}
