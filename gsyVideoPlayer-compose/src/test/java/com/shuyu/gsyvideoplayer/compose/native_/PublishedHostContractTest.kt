package com.shuyu.gsyvideoplayer.compose.native_

import android.graphics.Point
import android.content.pm.ActivityInfo
import android.os.Looper
import android.os.Handler
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import com.shuyu.gsyvideoplayer.builder.ControllerOptions
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.compose.common.activeLifecyclePlayer
import com.shuyu.gsyvideoplayer.compose.wrapper.GSYAnyVideoPlayerView
import com.shuyu.gsyvideoplayer.compose.wrapper.GSYVideoPlayerView
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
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
import org.robolectric.util.ReflectionHelpers

/** 17.0.0. Exercise the public Compose entry points on an attached Android view tree. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class PublishedHostContractTest {
    // 17.0.0. A process-wide AndroidUiDispatcher can retain a Choreographer
    // from a prior Robolectric looper. Drive this Activity's frames explicitly.
    private val clock = BroadcastFrameClock()
    private val scope by lazy { CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher().immediate + clock) }
    private fun bindFrames(view: ComposeView) {
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        view.setParentCompositionContext(recomposer)
    }

    private fun settle() {
        repeat(6) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            clock.sendFrame(android.os.SystemClock.elapsedRealtimeNanos())
        }
    }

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
        bindFrames(surface)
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
        scope.cancel()
        assertNull(owner.host)
        assertTrue(session.isReleased)
    }

    @Test fun wrappersApplyKeysOnceAndReleaseOnlyTheOptedInHost() = withActivity { activity ->
        val view = ComposeView(activity)
        activity.setContentView(view)
        bindFrames(view)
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
            scope.cancel()
            first.dispose()
            second.dispose()
        }
    }

    @Test fun variantHostAbiAndWindowSwitchRetainOneSelectionAndProgress() = withActivity { activity ->
        val engine = ControllerSessionTest.Engine()
        val owner = GSYPlayerController(activity) { engine }
        val first = GSYComposeHostPlayer(activity)
        val full = GSYComposeHostPlayer(activity)
        val type = owner.javaClass
        val suffix = "\$gsyVideoPlayer_compose_release"
        type.getMethod("attachHost$suffix", first.javaClass).invoke(owner, first)
        assertSame(first, type.getMethod("getHost$suffix").invoke(owner))
        owner.setUp("file:///movie", autoPlay = true)
        val controller = owner.session
        first.onBufferingUpdate(61)
        assertEquals(61, owner.snapshot.value.bufferPercent)
        type.getMethod("detachHost$suffix").invoke(owner)
        assertNull(first.controller)
        owner.attachHost(full)
        assertSame(controller, full.controller)
        assertEquals(61, owner.snapshot.value.bufferPercent)
        first.onBufferingUpdate(93)
        assertEquals(61, owner.snapshot.value.bufferPercent)
        assertEquals(1, engine.items.size)
        owner.setUp("file:///new", autoPlay = true)
        assertEquals(0, owner.snapshot.value.bufferPercent)
        type.getMethod("dispose$suffix").invoke(owner)
        assertTrue(controller.isReleased)
        assertNull(full.controller)
    }

    @Test fun originalSurfaceOverloadDisconnectsOnlyTheControllerThatLeftComposition() = withActivity { activity ->
        val view = ComposeView(activity)
        activity.setContentView(view)
        bindFrames(view)
        val first = GSYPlayerController(activity) { ControllerSessionTest.Engine() }
        val second = GSYPlayerController(activity) { ControllerSessionTest.Engine() }
        val selected = mutableStateOf(first)
        view.setContent { GSYPlayerSurface(selected.value, Modifier) }
        try {
            settle()
            val previous = requireNotNull(first.host)
            val session = first.session
            assertSame(session, previous.controller)
            selected.value = second
            settle()
            assertNull(first.host)
            assertNull(previous.controller)
            assertFalse(session.isReleased)
            assertSame(second.session, second.host?.controller)
            selected.value = first
            settle()
            assertNull(second.host)
            assertSame(session, first.host?.controller)
        } finally {
            view.disposeComposition()
            scope.cancel()
            first.dispose()
            second.dispose()
        }
    }

    @Test fun visibleComposeHostCanIgnorePauseAndStillReleaseItsForegroundClaim() {
        val lifecycle = Robolectric.buildActivity(ComponentActivity::class.java)
        lifecycle.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat)
        val activity = lifecycle.setup().get()
        val view = ComposeView(activity)
        activity.setContentView(view)
        bindFrames(view)
        // Robolectric attaches the hierarchy but omits the visible-window event.
        val root = ReflectionHelpers.callInstanceMethod<Any>(view, "getViewRootImpl")
        ReflectionHelpers.callInstanceMethod<Any?>(root, "handleAppVisibility",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        val factory = PlaybackEngine.Factory { ControllerSessionTest.Engine() }
        lateinit var owner: GSYPlayerController
        val follow = mutableStateOf(false)
        view.setContent {
            owner = rememberGSYPlayerController(url = "file:///first", autoPlay = true,
                autoPauseResume = follow.value, factory = factory)
            GSYComposePlayer(owner, Modifier.fillMaxSize(), false)
        }
        try {
            settle()
            val session = owner.session
            session.setSurfaceRequired(false)
            assertTrue(session.state().active)
            lifecycle.pause()
            assertTrue(session.state().active)
            assertTrue(session.state().foreground)
            lifecycle.resume()
            follow.value = true
            settle()
            assertSame(session, owner.session)
            lifecycle.pause()
            assertFalse(session.state().active)
            assertFalse(session.state().foreground)
            lifecycle.resume()
            assertTrue(session.state().active)
            requireNotNull(owner.host).visibility = View.GONE
            assertFalse(session.state().foreground)
        } finally {
            view.disposeComposition()
            scope.cancel()
            lifecycle.pause().stop().destroy()
        }
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test fun fullscreenDialogKeepsGestureCallbacksAndHonorsLock() = withActivity { activity ->
        val view = ComposeView(activity)
        activity.setContentView(view)
        bindFrames(view)
        val engine = ControllerSessionTest.Engine()
        val owner = GSYPlayerController(activity) { engine }
        owner.setUp("file:///movie", autoPlay = true)
        val commits = mutableListOf<GSYGestureUpdate>()
        lateinit var output: View
        view.setContent {
            GSYComposePlayer(owner, Modifier.fillMaxSize().gsyGestureControl(owner,
                onGestureCommit = { commits += it })) {
                output = LocalView.current
            }
        }
        fun button(node: SemanticsNode): SemanticsNode? =
            if (SemanticsActions.OnClick in node.config) node
            else node.children.firstNotNullOfOrNull(::button)
        fun exitControl() = checkNotNull(button((output as ViewRootForTest).semanticsOwner.rootSemanticsNode))
        fun drag() {
            val down = android.os.SystemClock.uptimeMillis()
            fun event(action: Int, delay: Long, x: Float) {
                val touch = MotionEvent.obtain(down, down + delay, action, output.width * x, output.height * .5f, 0)
                try { output.dispatchTouchEvent(touch) } finally { touch.recycle() }
            }
            event(MotionEvent.ACTION_DOWN, 0, .2f)
            event(MotionEvent.ACTION_MOVE, 20, .4f)
            event(MotionEvent.ACTION_MOVE, 40, .7f)
            event(MotionEvent.ACTION_UP, 60, .7f)
            settle()
        }
        try {
            settle()
            val inline = output
            owner.enterFullscreen(activity)
            settle()
            assertNotSame(inline, output)
            assertTrue(output.width > 0 && output.height > 0)
            drag()
            assertEquals(GSYGestureType.Progress, commits.single().type)
            assertTrue(engine.position > 0)
            assertEquals(engine.position, commits.single().seekTimeMs)
            assertFalse(SemanticsProperties.Disabled in exitControl().config)
            owner.setLocked(true)
            settle()
            assertTrue(SemanticsProperties.Disabled in exitControl().config)
            drag()
            assertEquals(1, commits.size)
        } finally {
            view.disposeComposition()
            scope.cancel()
            owner.dispose()
        }
    }

    private fun declareConfigChanges(activity: ComponentActivity, flags: Int) {
        val pm = shadowOf(activity.packageManager)
        pm.addOrUpdateActivity(pm.addActivityIfNotPresent(activity.componentName).apply { configChanges = flags })
    }

    @Test fun fullscreenDoesNotForceRecreationOfAnUnpreparedHost() = withActivity { activity ->
        val original = activity.requestedOrientation
        for (flags in listOf(0, ActivityInfo.CONFIG_ORIENTATION, ActivityInfo.CONFIG_SCREEN_SIZE)) {
            declareConfigChanges(activity, flags)
            val restore = enterPlayerWindow(activity, hideActionBar = false, portrait = false)
            assertEquals(original, activity.requestedOrientation)
            restore()
        }
    }

    @Test fun customControlsFollowTheFullscreenOutputAndRestoreOrientation() = withActivity { activity ->
        declareConfigChanges(activity, ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE)
        val original = activity.requestedOrientation
        val view = ComposeView(activity)
        activity.setContentView(view)
        bindFrames(view)
        val owner = GSYPlayerController(activity) { ControllerSessionTest.Engine() }
        var activePanels = 0
        view.setContent {
            GSYComposePlayer(owner) {
                androidx.compose.runtime.DisposableEffect(Unit) {
                    activePanels++
                    onDispose { activePanels-- }
                }
            }
        }
        try {
            settle()
            assertEquals(1, activePanels)
            val session = owner.session
            val inline = owner.host
            owner.enterFullscreen(activity)
            settle()
            assertEquals(1, activePanels)
            assertNotSame(inline, owner.host)
            assertSame(session, owner.host?.controller)
            assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, activity.requestedOrientation)
            assertTrue(owner.exitFullscreen(activity))
            settle()
            assertEquals(original, activity.requestedOrientation)
            assertEquals(1, activePanels)
            assertSame(session, owner.host?.controller)
        } finally {
            view.disposeComposition()
            scope.cancel()
            owner.dispose()
        }
    }
}
