package com.shuyu.gsyvideoplayer.compose.native_

import android.content.*
import android.os.Looper
import android.view.ContextThemeWrapper
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class SourceAdmissionTest {
    private val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat)
    private class Host(context: Context) : GSYComposeHostPlayer(context) {
        val started = mutableListOf<String>()
        fun afterWindowExit() {
            getGSYVideoManager().setListener(this)
            mSaveChangeViewTIme = System.currentTimeMillis()
        }
        override fun prepareSource(manager: GSYVideoViewBridge, headers: MutableMap<String,String>?) {
            started.add(listOf(mUrl, mPlayTag, headers?.get("X-Fixture")).joinToString("|"))
        }
        fun finishTransition() { mSaveChangeViewTIme = 0 }
        fun source() = listOf(mUrl, mPlayTag, mMapHeadData["X-Fixture"])
        override fun release() {}
    }
    @After fun tearDown() {
        GSYVideoManager.changeManager(null)
    }
    @Test fun rejectedNewSource() {
        val c = GSYPlayerController()
        val h = Host(context)
        c.attachHost(h)
        c.setHeaders(mapOf("X-Fixture" to "A"))
        c.setUp(GSYVideoOptionBuilder().setStartAfterPrepared(false).setUrl("https://a.invalid").setPlayTag("A"),true)
        shadowOf(Looper.getMainLooper()).idle()
        Assert.assertEquals(listOf("https://a.invalid|A|A"),h.started)
        h.afterWindowExit()
        Assert.assertFalse(h.canSetUp())
        c.setHeaders(mapOf("X-Fixture" to "B"))
        c.setUp(GSYVideoOptionBuilder().setStartAfterPrepared(false).setUrl("https://b.invalid").setPlayTag("B"),true)
        shadowOf(Looper.getMainLooper()).idle()
        Assert.assertEquals(listOf("https://a.invalid|A|A"), h.started)
        Assert.assertEquals(listOf("https://a.invalid", "A", "A"), h.source())
        val next = GSYVideoOptionBuilder().setUrl("https://c.invalid").setStartAfterPrepared(false).setPlayTag("C")
        c.setHeaders(mapOf("X-Fixture" to "C"))
        c.setUp(next, true)
        next.setUrl("https://d.invalid")
        h.finishTransition()
        shadowOf(Looper.getMainLooper()).idleFor(2100, java.util.concurrent.TimeUnit.MILLISECONDS)
        Assert.assertEquals(listOf("https://a.invalid|A|A", "https://c.invalid|C|C"), h.started)
        c.dispose()
    }

    @Test fun javaHeaderAndRejectedSetupCannotChangeRunningSource() {
        val h = Host(context)
        h.setUp("https://a.invalid", false, null, mapOf("X-Fixture" to "A"), "A")
        h.afterWindowExit()
        h.setMapHeadData(mapOf("X-Fixture" to "B"))
        Assert.assertFalse(h.setUp("https://b.invalid", false, "B"))
        Assert.assertEquals("A", h.source()[2])
        h.finishTransition()
        Assert.assertTrue(h.setUp("https://b.invalid", false, "B"))
        Assert.assertEquals("B", h.source()[2])
    }

    @Test fun stagedJavaHeadersCannotCrossRejectedUrlOrLazySetup() {
        val h = Host(context)
        h.setUp("https://a.invalid", false, "A")
        h.afterWindowExit()
        h.setMapHeadData(mapOf("X-Fixture" to "B"))
        Assert.assertFalse(h.setUp("https://b.invalid", false, "B"))
        h.finishTransition()
        Assert.assertTrue(h.setUp("https://c.invalid", false, "C"))
        Assert.assertNull(h.source()[2])
        h.setMapHeadData(mapOf("X-Fixture" to "D"))
        Assert.assertTrue(h.setUpLazy("https://e.invalid", false, null, null, "E"))
        Assert.assertTrue(h.setUp("https://f.invalid", false, "F"))
        Assert.assertNull(h.source()[2])
    }

    @Test fun releaseDropsPendingTransition() {
        val c = GSYPlayerController()
        val h = Host(context)
        c.attachHost(h)
        c.setUp("https://a.invalid")
        h.afterWindowExit()
        c.setUp("https://b.invalid", autoPlay = true)
        c.release()
        h.finishTransition()
        shadowOf(Looper.getMainLooper()).idleFor(2100, java.util.concurrent.TimeUnit.MILLISECONDS)
        Assert.assertTrue(h.started.isEmpty())
        c.dispose()
    }

    @Test fun pausedHoistedControllerDoesNotAutoStartOnReattach() {
        val c = GSYPlayerController()
        val first = Host(context)
        c.attachHost(first)
        c.setUp("https://a.invalid/video.mp4", autoPlay = true)
        shadowOf(Looper.getMainLooper()).idle()
        Assert.assertEquals(1, first.started.size)
        c.pause()
        c.detachHost()
        val second = Host(context)
        c.attachHost(second)
        shadowOf(Looper.getMainLooper()).idle()
        Assert.assertEquals(1, first.started.size)
        Assert.assertTrue(second.started.isEmpty())
        c.dispose()
    }
}
