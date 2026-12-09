package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

class GuardSmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sendId = intent.getIntExtra(GuardConstants.EXTRA_SMS_SEND_ID, 0)
        if (sendId == 0) return
        GuardSmsSentRegistry.complete(sendId, resultCode)
    }
}

internal object GuardSmsSentRegistry {
    private val waiters = ConcurrentHashMap<Int, CompletableDeferred<Int>>()

    fun register(sendId: Int): CompletableDeferred<Int> {
        val deferred = CompletableDeferred<Int>()
        waiters[sendId] = deferred
        return deferred
    }

    fun complete(sendId: Int, resultCode: Int) {
        waiters.remove(sendId)?.complete(resultCode)
    }

    fun cancel(sendId: Int) {
        waiters.remove(sendId)?.cancel()
    }
}
