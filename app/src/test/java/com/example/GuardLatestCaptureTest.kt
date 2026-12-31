package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.guard.GuardLatestCapture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GuardLatestCaptureTest {
    private lateinit var context: Context
    private lateinit var dir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dir = File(context.filesDir, "guard_captures").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun writeCapture(name: String, bytes: ByteArray, mtime: Long): File {
        val file = File(dir, name)
        file.writeBytes(bytes)
        file.setLastModified(mtime)
        return file
    }

    @Test
    fun prefersFrontCameraFromSameCapturePair() {
        val now = System.currentTimeMillis()
        writeCapture("guard_1000_rear.jpg", ByteArray(32) { 1 }, now - 50)
        writeCapture("guard_1000_front.jpg", ByteArray(32) { 2 }, now - 40)
        val result = GuardLatestCapture.find(context, now)
        assertNotNull(result)
        assertEquals("front", result!!.camera)
        assertEquals("guard_1000_front.jpg", result.file.name)
    }

    @Test
    fun prefersNewerRearCaptureOverStaleFront() {
        val now = System.currentTimeMillis()
        writeCapture("guard_old_front.jpg", ByteArray(32) { 1 }, now - 60_000)
        writeCapture("guard_new_rear.jpg", ByteArray(32) { 2 }, now - 5_000)
        val result = GuardLatestCapture.find(context, now)
        assertNotNull(result)
        assertEquals("rear", result!!.camera)
        assertEquals("guard_new_rear.jpg", result.file.name)
        assertEquals(now - 5_000, result.capturedAtMillis)
    }

    @Test
    fun ignoresExpiredOversizedAndNonImageFiles() {
        val now = System.currentTimeMillis()
        val day = 24 * 60 * 60 * 1000L
        writeCapture("guard_stale_front.jpg", ByteArray(32), now - day - 1_000)
        writeCapture("guard_big_front.jpg", ByteArray(2 * 1024 * 1024 + 1), now - 1_000)
        writeCapture("notes.txt", ByteArray(32), now - 500)
        assertNull(GuardLatestCapture.find(context, now))
    }

    @Test
    fun returnsNullWhenNoCapturesExist() {
        assertNull(GuardLatestCapture.find(context, System.currentTimeMillis()))
    }
}
