package com.shuyu.gsyvideoplayer.render.view

import android.graphics.Bitmap
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class FrameCaptureTest {
    @Test fun busyTimeoutAndLatePixelCopyCannotStealTheNextRequest() {
        val capture = FrameCapture()
        val results = mutableListOf<String>()
        val first = capture.begin { assertNull(it); results.add("first") }!!
        assertNull(capture.begin { assertNull(it); results.add("busy") })
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.SECONDS)
        assertEquals(listOf("busy", "first"), results)
        val second = capture.begin { assertNull(it); results.add("second") }!!
        val late = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        first.getBitmap(late)
        assertTrue(late.isRecycled)
        assertTrue(second.isActive)
        capture.cancel()
        second.getBitmap(null)
        shadowOf(Looper.getMainLooper()).idleFor(4, TimeUnit.SECONDS)
        assertEquals(listOf("busy", "first", "second"), results)
    }
}
