package com.shuyu.gsyvideoplayer.compose.native_

import android.graphics.Point
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.shuyu.gsyvideoplayer.builder.ControllerOptions
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.compose.common.activeLifecyclePlayer
import com.shuyu.gsyvideoplayer.compose.wrapper.GSYAnyVideoPlayerView
import com.shuyu.gsyvideoplayer.compose.wrapper.GSYVideoPlayerView
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.video.NormalGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** 17.0.0. Exercise the public Compose entry points on an attached Android view tree. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class PublishedHostContractTest {
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(120, TimeUnit.MILLISECONDS)

    private fun withActivity(block: (ComponentActivity) -> Unit) {
        val lifecycle = Robolectric.buildActivity(ComponentActivity::class.java)
        lifecycle.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat)
        val activity = lifecycle.setup().get()
        try {
            block(activity)
        } finally {
            lifecycle.pause().stop().destroy()
        }
    }

    @Test fun oldDefaultsAndExplicitBuilderOverridesKeepDifferentLifetimes() {
        val options = ControllerOptions().apply {
            looping = true
            startAfterPrepared = false
            showPauseCover = false
            releaseWhenLossAudio = false
            seekOnStart = 2300L
            cachePath = File("user-cache")
            headers = mapOf("X-Profile" to "A")
            overrideExtension = "m3u8"
        }
        val first = options.snapshot(GSYVideoOptionBuilder().setUrl("file:///one"))
        assertEquals(2300L, first.seekOnStart)
        assertEquals(mapOf("X-Profile" to "A"), first.toMediaItem().headers)
        assertNull(options.headers)
        assertNull(options.seekOnStart)
        assertEquals(File("user-cache"), options.cachePath)
        assertEquals("m3u8", options.overrideExtension)
        assertEquals(true, options.looping)
        assertEquals(false, options.startAfterPrepared)
        assertEquals(false, options.showPauseCover)
        assertEquals(false, options.releaseWhenLossAudio)
        val second = options.snapshot(GSYVideoOptionBuilder().setUrl("file:///two")
            .setLooping(false).setStartAfterPrepared(true).setShowPauseCover(true)
            .setReleaseWhenLossAudio(true).setOverrideExtension(null).setCachePath(null))
        assertTrue(second.toMediaItem().headers.isEmpty())
        assertEquals(0L, second.seekOnStart)
        assertNull(options.cachePath)
        assertNull(options.overrideExtension)
        assertNull(options.looping)
        assertNull(options.startAfterPrepared)
        assertNull(options.showPauseCover)
        assertNull(options.releaseWhenLossAudio)
    }

    @Test fun smallWindowNotifiesTheOwningControllerOnceAndDoesNotRestartTheSource() = withActivity { activity ->
        val view = GSYComposeHostPlayer(activity)
        activity.setContentView(view)
        val engine = ControllerSessionTest.Engine()
        val controller = GSYPlayerController(activity) { engine }
        val source = "https://media.example.org/primary"
        val callbacks = mutableListOf<GSYPlayerEvent>()
        controller.setUserVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onEnterSmallWidget(url: String?, vararg objects: Any?) {
                assertEquals(source, url)
                assertEquals(listOf("clip", view), objects.toList())
                callbacks += GSYPlayerEvent.EnterSmall
            }
            override fun onQuitSmallWidget(url: String?, vararg objects: Any?) {
                assertEquals(source, url)
                assertEquals(listOf("clip", view), objects.toList())
                callbacks += GSYPlayerEvent.QuitSmall
            }
        })
        try {
            controller.attachHost(view)
            controller.setUp(source, title = "clip", autoPlay = true)
            val owner = controller.session
            runBlocking {
                val events = async(start = CoroutineStart.UNDISPATCHED) { controller.events.take(2).toList() }
                controller.withHost {
                    repeat(2) { _ -> it.showSmallVideo(Point(180, 120), false, false) }
                    repeat(2) { _ -> it.hideSmallVideo() }
                }
                assertEquals(listOf(GSYPlayerEvent.EnterSmall, GSYPlayerEvent.QuitSmall), callbacks)
                assertEquals(callbacks, withTimeout(2_000) { events.await() })
            }
            assertSame(owner, controller.session)
            assertEquals(source, engine.items.single().url)
            controller.detachHost()
            view.showSmallVideo(Point(180, 120), false, false)
            view.hideSmallVideo()
            assertEquals(2, callbacks.size)
        } finally {
            controller.dispose()
        }
    }

    @Test fun hostStateSelectorsAndWindowHandoffKeepTheControllerAndHooks() = withActivity { activity ->
        val parent = object : FrameLayout(activity) {
            var blocked = false
            override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
                blocked = disallowIntercept
                super.requestDisallowInterceptTouchEvent(disallowIntercept)
            }
        }
        activity.setContentView(parent)
        val inline = GSYComposeHostPlayer(activity, null as AttributeSet?)
        val fullscreen = GSYComposeHostPlayer(activity, true)
        parent.addView(inline)
        val player = GSYPlayerController(activity) { ControllerSessionTest.Engine() }
        val press = MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 24f, 34f, 0)
        try {
            player.attachHost(inline)
            player.setUp("file:///one", autoPlay = true)
            assertSame(inline, player.host)
            assertSame(inline, inline.activeLifecyclePlayer())
            assertEquals(View.GONE, inline.fullscreenButton.visibility)
            assertEquals(View.VISIBLE, fullscreen.fullscreenButton.visibility)
            inline.touchSurfaceMoveFullLogic(20f, 5f)
            assertTrue(parent.blocked)
            inline.touchSurfaceMoveFullLogic(5f, 20f)
            assertFalse(parent.blocked)
            inline.touchDoubleUp(press)
            assertFalse(player.session.state().requested)
            inline.touchDoubleUp(press)
            assertTrue(player.session.state().requested)
            player.changeTextureViewShowType()
            assertTrue(inline.playerView.isLayoutRequested)
            fun verify(playing: Boolean, panel: Boolean, change: () -> Unit) {
                change()
                assertEquals(playing, inline.isActivated)
                assertEquals(panel, inline.isSelected)
                assertEquals(playing && inline.isShown, inline.keepScreenOn)
            }
            verify(true, true, inline::changeUiToPreparingShow)
            verify(true, false, inline::changeUiToPrepareingClear)
            verify(true, true, inline::changeUiToPlayingBufferingShow)
            verify(true, false, inline::changeUiToPlayingClear)
            verify(true, true, inline::changeUiToPlayingShow)
            verify(false, true, inline::changeUiToPauseShow)
            verify(false, false, inline::changeUiToPauseClear)
            verify(false, true, inline::changeUiToCompleteShow)
            verify(false, false, inline::changeUiToCompleteClear)
            verify(false, true, inline::changeUiToError)
            verify(false, false, inline::changeUiToNormal)
            val buffers = mutableListOf<Int>()
            var seeks = 0
            inline.setBufferingHook { buffers += it }
            inline.setSeekCompleteHook { seeks++ }
            inline.cloneParams(inline, fullscreen)
            assertSame(player.session, fullscreen.controller)
            fullscreen.onBufferingUpdate(63)
            fullscreen.onSeekComplete()
            assertEquals(listOf(63), buffers)
            assertEquals(63, fullscreen.pushedBufferPoint())
            assertEquals(1, seeks)
            player.enterFullscreen(activity, false, true)
            assertTrue(player.isFullscreen)
            assertFalse(player.hideActionBar)
            assertTrue(player.hideStatusBar)
            assertTrue(player.exitFullscreen(activity))
            assertFalse(player.exitFullscreen(activity))
        } finally {
            press.recycle()
            fullscreen.setController(null)
            player.dispose()
        }
    }

    @Test fun rememberedControllerRendersControlsAndDisposesTheCurrentSession() = withActivity { activity ->
        val surface = ComposeView(activity)
        activity.setContentView(surface)
        lateinit var owner: GSYPlayerController
        val controls = mutableStateOf(true)
        surface.setContent {
            val controller = rememberGSYPlayerController()
            owner = controller
            GSYComposePlayer(controller, Modifier.gsyGestureControl(controller), controls.value)
        }
        settle()
        val first = owner
        val session = first.session
        val host = requireNotNull(first.host)
        assertSame(session, host.controller)
        assertTrue(host.isAttachedToWindow)
        controls.value = false
        settle()
        assertSame(first, owner)
        assertSame(host, owner.host)
        surface.disposeComposition()
        assertNull(owner.host)
        assertTrue(session.isReleased)
    }

    @Test fun wrappersApplyKeysOnceAndReleaseOnlyTheOptedInHost() = withActivity { activity ->
        val view = ComposeView(activity)
        activity.setContentView(view)
        val key = mutableStateOf("first")
        val callbacks = mutableListOf<String>()
        lateinit var standard: StandardGSYVideoPlayer
        lateinit var custom: NormalGSYVideoPlayer
        val first = GSYPlayerController(activity) { ControllerSessionTest.Engine() }
        val second = GSYPlayerController(activity) { ControllerSessionTest.Engine() }
        try {
            view.setContent {
                val value = key.value
                GSYVideoPlayerView(setUpKey = value, setUp = {
                    it.setController(first.session)
                    callbacks += "standard-$value"
                }, onPlayerCreated = { standard = it })
                GSYAnyVideoPlayerView(factory = { NormalGSYVideoPlayer(it) },
                    autoReleaseOnDispose = false, setUpKey = value, setUp = {
                        it.setController(second.session)
                        callbacks += "custom-$value"
                    }, onPlayerCreated = { custom = it })
            }
            settle()
            assertSame(first.session, standard.controller)
            assertSame(second.session, custom.controller)
            key.value = "second"
            settle()
            assertEquals(listOf("standard-first", "custom-first", "standard-second", "custom-second"), callbacks)
            view.disposeComposition()
            assertNull(standard.controller)
            assertSame(second.session, custom.controller)
            assertFalse(first.session.isReleased)
            custom.release()
        } finally {
            first.dispose()
            second.dispose()
        }
    }
}
