package com.shuyu.gsyvideoplayer.subtitle

import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class SubtitleClockTest {
    @Test fun windowTransferReusesAnInFlightReadEvenWhenOriginalHostReleases() {
        val context = RuntimeEnvironment.getApplication()
        val source = Uri.parse("content://player.test/captions.srt")
        val data = "1\n00:00:00,100 --> 00:00:00,900\nshared".toByteArray()
        val closed = CountDownLatch(1)
        val opens = AtomicInteger()
        shadowOf(context.contentResolver).registerInputStreamSupplier(source) {
            opens.incrementAndGet()
            object : ByteArrayInputStream(data) {
                override fun close() {
                    super.close()
                    closed.countDown()
                }
            }
        }
        val inline = GSYSubtitleController(context, GSYSubtitleView(context))
        val view = GSYSubtitleView(context)
        val fullscreen = GSYSubtitleController(context, view)
        try {
            inline.setSource(GSYSubtitleSource.Builder(source.toString()).build())
            // The main looper is paused, so the first read cannot have published yet.
            fullscreen.restore(inline.snapshot())
            inline.release()
            assertTrue(closed.await(5, TimeUnit.SECONDS))
            shadowOf(Looper.getMainLooper()).idle()
            fullscreen.update(500)
            assertEquals("shared", view.text.toString())
            assertEquals(1, opens.get())
        } finally {
            inline.release()
            fullscreen.release()
        }
    }

    @Test fun restoredCueAtDoubleSpeedStartsAndEndsBetweenTwoUiTicks() {
        val context = RuntimeEnvironment.getApplication()
        val view = GSYSubtitleView(context)
        val controller = GSYSubtitleController(context, view)
        val source = GSYSubtitleSource.Builder("/unused.srt").build()
        val provider = GSYSubtitleProvider(listOf(GSYSubtitleCue(400, 700, "brief")))
        val start = SystemClock.uptimeMillis()
        controller.setPlaybackClock({ (SystemClock.uptimeMillis() - start) * 2 }, { 2f }, { true })
        controller.restore(GSYSubtitleController.GSYSubtitleSnapshot(
            listOf(source), source, true, 0, controller.style, "", provider
        ))
        val looper = shadowOf(Looper.getMainLooper())
        looper.idleFor(199, TimeUnit.MILLISECONDS)
        assertEquals("", view.text.toString())
        looper.idleFor(1, TimeUnit.MILLISECONDS)
        assertEquals("brief", view.text.toString())
        looper.idleFor(150, TimeUnit.MILLISECONDS)
        assertEquals("", view.text.toString())
        controller.release()
    }
}
