package com.example.data

import android.content.Context
import android.net.Uri
import com.example.domain.EvidenceLensExtraction
import com.example.domain.EvidenceLensParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class EvidenceLensProcessor(context: Context) {
    private val appContext = context.applicationContext

    suspend fun recognize(uri: Uri): Result<EvidenceLensExtraction> = withContext(Dispatchers.IO) {
        runCatching {
            val image = InputImage.fromFilePath(appContext, uri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                suspendCancellableCoroutine { continuation ->
                    recognizer.process(image)
                        .addOnSuccessListener { text ->
                            if (continuation.isActive) {
                                continuation.resume(EvidenceLensParser.parse(text.text))
                            }
                        }
                        .addOnFailureListener { error ->
                            if (continuation.isActive) {
                                continuation.resumeWithException(error)
                            }
                        }
                }
            } finally {
                recognizer.close()
            }
        }
    }
}
