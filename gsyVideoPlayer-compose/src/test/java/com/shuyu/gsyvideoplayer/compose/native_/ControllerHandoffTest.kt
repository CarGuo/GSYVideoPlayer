package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.View
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

/** 16.0.0: test actual callback ownership and render replacement without a decoder or network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class ControllerHandoffTest {
    private val controller = GSYPlayerController()
    private val context = ContextThemeWrapper(
        RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat,
    )
    private val main get() = shadowOf(Looper.getMainLooper())
    private val a = "file:///a.mp4"
    private val b = "file:///b.mp4"

    class Host : GSYComposeHostPlayer {
        constructor(context: Context) : super(context)
        constructor(context: Context, fullscreen: Boolean?) : super(context, fullscreen)

        val prepared = mutableListOf<String>()
        val resumes = mutableListOf<Boolean>()
        override fun onVideoResume(seek: Boolean) {
            resumes += seek
            super.onVideoResume(seek)
        }
        override fun prepareSource(manager: GSYVideoViewBridge, headers: MutableMap<String, String>?) {
            prepared += mUrl
        }
        fun leavingWindow() { mSaveChangeViewTIme = System.currentTimeMillis() }
        override fun createNetWorkState() {}
        override fun listenerNetWorkState() {}
    }

    @After fun cleanup() {
        controller.dispose()
        main.idle()
        GSYVideoManager.changeManager(null)
    }

    private fun play(host: Host) {
        controller.attachHost(host)
        controller.setUp(a, autoPlay = true)
        main.idle()
        host.onPrepared()
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING, host.currentState)
        assertNotNull(host.renderProxy)
    }

    @Test fun directReleaseOrReplacementInvalidatesAStartAlreadyDeferredInBackground() {
        for (release in listOf(true, false)) {
            val first = Host(context)
            controller.attachHost(first)
            controller.setUp(a, autoPlay = true)
            controller.onHostPause()
            main.idle()
            controller.withHost { if (release) it.release() else it.setUp(b, false, "B") }
            controller.onHostResume()
            main.idle()
            assertTrue(first.prepared.isEmpty())
            val next = Host(context)
            controller.attachHost(next)
            main.idle()
            assertTrue(next.prepared.isEmpty())
        }
    }

    @Test fun pendingSourceSurvivesNaturalCompletionForAutoAndManualPlay() {
        for (autoStart in listOf(true, false)) {
            val host = Host(context)
            play(host)
            host.leavingWindow()
            controller.setUp(b, autoPlay = autoStart)
            assertFalse(host.canSetUp())
            host.onAutoCompletion()
            main.idleFor(2100, TimeUnit.MILLISECONDS)
            if (!autoStart) {
                assertEquals(listOf(a), host.prepared)
                controller.play()
            }
            assertEquals(listOf(a, b), host.prepared)
        }
    }

    @Test fun directReleaseDuringCooldownCancelsPendingSourceEvenAcrossAttach() {
        val first = Host(context)
        play(first)
        first.leavingWindow()
        controller.setUp(b, autoPlay = true)
        controller.withHost { it.release() }
        val next = Host(context)
        controller.attachHost(next)
        main.idleFor(2100, TimeUnit.MILLISECONDS)
        assertEquals(listOf(a), first.prepared)
        assertTrue(next.prepared.isEmpty())
    }

    @Test fun movingPlaybackTransfersOnlyTheOutputAndHonorsBothTypesOfPause() {
        val first = Host(context)
        play(first)
        val binding = first.playbackBinding()
        val next = Host(context)
        controller.attachHost(next)
        main.idle()
        assertSame(next, GSYVideoManager.instance().listener())
        assertSame(binding, next.playbackBinding())
        assertNull(first.renderProxy)
        assertNotNull(next.renderProxy)
        assertTrue(next.prepared.isEmpty())
        controller.pause()
        controller.detachHost()
        val paused = Host(context)
        controller.attachHost(paused)
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, paused.currentState)
        controller.resume()
        controller.detachHost()
        val resumed = Host(context)
        controller.attachHost(resumed)
        main.idle()
        assertSame(resumed, GSYVideoManager.instance().listener())
        assertSame(binding, resumed.playbackBinding())
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING, resumed.currentState)
        assertEquals(listOf(false), resumed.resumes)
        assertTrue(paused.prepared.isEmpty() && resumed.prepared.isEmpty())
        assertEquals(listOf(a), first.prepared)
    }

    @Test fun newSelectionWhileDetachedSupersedesThePreviousSession() {
        val old = Host(context)
        play(old)
        controller.detachHost()
        controller.setUp(b, autoPlay = true)
        val next = Host(context)
        controller.attachHost(next)
        main.idle()
        assertEquals(listOf(a), old.prepared)
        assertEquals(listOf(b), next.prepared)
        assertSame(next, GSYVideoManager.instance().listener())
    }

    @Test fun deferredStartFollowsItsBindingAcrossSurfaceMoveExactlyOnce() {
        val first = Host(context)
        controller.attachHost(first)
        controller.onHostPause()
        controller.setUp(b, autoPlay = true)
        val next = Host(context)
        controller.attachHost(next)
        main.idle()
        assertTrue(first.prepared.isEmpty() && next.prepared.isEmpty())
        controller.onHostResume()
        controller.onHostResume()
        main.idle()
        assertEquals(listOf(b), next.prepared)
        assertTrue(first.prepared.isEmpty())
    }

    @Test fun inlineReplacementDuringFullscreenEntryRetiresWindowAndKeepsSession() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat)
        val first = Host(activity)
        activity.setContentView(first)
        play(first)
        val binding = first.playbackBinding()
        first.setNeedOrientationUtils(false)
        first.setRotateViewAuto(false)
        first.setShowFullAnimation(true)
        controller.enterFullscreen(activity, false, false)
        assertNotNull(activity.findViewById<View>(GSYVideoManager.FULLSCREEN_ID))
        val next = Host(activity)
        controller.attachHost(next)
        main.idleFor(650, TimeUnit.MILLISECONDS)
        assertNull(activity.findViewById<View>(GSYVideoManager.FULLSCREEN_ID))
        assertNull(GSYVideoManager.instance().lastListener())
        assertSame(next, GSYVideoManager.instance().listener())
        assertSame(binding, next.playbackBinding())
        assertNotNull(next.renderProxy)
        assertTrue(next.prepared.isEmpty())
    }
}
