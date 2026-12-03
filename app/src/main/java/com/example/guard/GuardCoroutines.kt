package com.example.guard

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler

object GuardCoroutines {
    fun logHandler(tag: String): CoroutineExceptionHandler =
        CoroutineExceptionHandler { _, error ->
            Log.e(tag, "Uncaught guard coroutine failure", error)
        }
}
