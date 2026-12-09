package com.example.guard

import android.content.Context
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/**
 * Best-effort rear + front capture used only during a Guard emergency while the
 * protection service already holds a camera foreground-service type.
 */
object GuardPhotoCapture {
    private const val TAG = "GuardPhotoCapture"
    private const val TARGET_WIDTH = 1280
    private const val TARGET_HEIGHT = 720
    private const val JPEG_QUALITY = 80
    private const val CAPTURE_TIMEOUT_MS = 10_000L
    private val mutex = Mutex()

    data class Result(val rear: File?, val front: File?)

    suspend fun capture(context: Context): Result = mutex.withLock {
        val dir = File(context.filesDir, "guard_captures").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val provider = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) { awaitProvider(context) }
            ?: return Result(null, null)
        val owner = CaptureLifecycleOwner()
        try {
            withContext(Dispatchers.Main.immediate) { owner.start() }
            val rear = captureCamera(
                context = context,
                provider = provider,
                owner = owner,
                selector = CameraSelector.DEFAULT_BACK_CAMERA,
                target = File(dir, "guard_${stamp}_rear.jpg"),
            )
            val front = captureCamera(
                context = context,
                provider = provider,
                owner = owner,
                selector = CameraSelector.DEFAULT_FRONT_CAMERA,
                target = File(dir, "guard_${stamp}_front.jpg"),
            )
            return Result(rear, front)
        } catch (error: Exception) {
            Log.w(TAG, "Intruder capture failed", error)
            return Result(null, null)
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching { provider.unbindAll() }
                runCatching { owner.destroy() }
            }
        }
    }

    private suspend fun captureCamera(
        context: Context,
        provider: ProcessCameraProvider,
        owner: LifecycleOwner,
        selector: CameraSelector,
        target: File,
    ): File? = withContext(Dispatchers.Main.immediate) {
        val available = runCatching { provider.hasCamera(selector) }.getOrDefault(false)
        if (!available) return@withContext null

        val imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(JPEG_QUALITY)
            .setResolutionSelector(resolutionSelector())
            .build()

        val saved = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
            try {
                provider.bindToLifecycle(owner, selector, imageCapture)
                suspendCancellableCoroutine { continuation ->
                    imageCapture.takePicture(
                        ImageCapture.OutputFileOptions.Builder(target).build(),
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                if (continuation.isActive) continuation.resume(true)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                Log.w(TAG, "Camera capture failed: ${exception.imageCaptureError}", exception)
                                if (continuation.isActive) continuation.resume(false)
                            }
                        },
                    )
                }
            } finally {
                runCatching { provider.unbindAll() }
            }
        } ?: false

        if (saved && target.length() > 0L) {
            target
        } else {
            runCatching { target.delete() }
            null
        }
    }

    private suspend fun awaitProvider(context: Context): ProcessCameraProvider? =
        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                try {
                    val future = ProcessCameraProvider.getInstance(context)
                    future.addListener(
                        {
                            val provider = runCatching { future.get() }.getOrNull()
                            if (continuation.isActive) continuation.resume(provider)
                        },
                        ContextCompat.getMainExecutor(context),
                    )
                } catch (error: Exception) {
                    Log.w(TAG, "Camera provider unavailable", error)
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }

    private fun resolutionSelector(): ResolutionSelector =
        ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(TARGET_WIDTH, TARGET_HEIGHT),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                ),
            )
            .build()

    private class CaptureLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)

        override val lifecycle: Lifecycle
            get() = registry

        fun start() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }

        fun destroy() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
    }
}
