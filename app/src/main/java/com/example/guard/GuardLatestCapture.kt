package com.example.guard

import android.content.Context
import java.io.File

data class LatestCapture(
    val file: File,
    val camera: String,
    val capturedAtMillis: Long,
)

object GuardLatestCapture {
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val PAIR_WINDOW_MS = 10_000L

    fun find(context: Context, nowMillis: Long = System.currentTimeMillis()): LatestCapture? {
        val dir = File(context.filesDir, "guard_captures")
        val candidates = dir.listFiles()?.filter { file ->
            file.isFile &&
                file.length() > 0L &&
                file.length() <= MAX_BYTES &&
                (file.name.endsWith(".jpg", ignoreCase = true) ||
                    file.name.endsWith(".jpeg", ignoreCase = true)) &&
                nowMillis - file.lastModified() <= MAX_AGE_MS
        }.orEmpty()
        if (candidates.isEmpty()) return null
        val newest = candidates.maxOf { it.lastModified() }
        val recent = candidates.filter { newest - it.lastModified() <= PAIR_WINDOW_MS }
        val best = recent.firstOrNull { it.name.contains("_front", ignoreCase = true) }
            ?: recent.maxByOrNull { it.lastModified() }
            ?: return null
        val camera = if (best.name.contains("_front", ignoreCase = true)) "front" else "rear"
        return LatestCapture(
            file = best,
            camera = camera,
            capturedAtMillis = best.lastModified(),
        )
    }
}
