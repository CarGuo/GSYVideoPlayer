package com.shuyu.gsyvideoplayer.ui.compose

import android.os.Looper
import android.os.Handler
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.view.Surface
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.ui.VideoOutput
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

/** 17.0.0. Exercise both real Compose outputs and caller-owned session cleanup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class PlayerTest {
    private open class Engine : PlaybackEngine {
        private lateinit var events: PlaybackEngine.Listener
        override fun setListener(listener: PlaybackEngine.Listener) { events = listener }
        override fun select(item: PlaybackItem, index: Int, playWhenReady: Boolean) = events.onReady(item)
        override fun setSurface(surface: Surface?) {}
        override fun setPlayWhenReady(value: Boolean) {}
        override fun setMuted(muted: Boolean) {}
        override fun setSpeed(speed: Float) {}
        override fun seekTo(positionMs: Long) {}
        override fun getCurrentPosition() = 0L
        override fun getDuration() = 10_000L
        override fun isPlaying() = false
        override fun release() {}
    }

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

    @Test fun nativeSurfaceKeepsScreenOnAndDisposesClaim() = runOutput(null)

    @Test fun videoSurfaceKeepsScreenOnAndDisposesClaim() = runOutput(VideoOutput.DIRECT)

    private fun runOutput(output: VideoOutput?) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val view = ComposeView(activity.get())
        activity.get().setContentView(view)
        bindFrames(view)
        val owner = PlaybackController(Engine())
        val generation = mutableStateOf(0)
        lateinit var parent: View
        lateinit var latest: PlaybackController.State
        try {
            owner.setSurfaceRequired(false) // Robolectric has no hardware producer.
            owner.setMediaItem(PlaybackItem("item", "file:///first.mp4"))
            owner.play()
            view.setContent {
                parent = LocalView.current
                key(generation.value) {
                    latest = rememberPlaybackState(owner).value
                    if (output == null) PlayerSurface(owner, Modifier.fillMaxSize())
                    else Player(owner, Modifier.fillMaxSize(), videoOutput = output)
                }
            }
            settle()
            assertTrue("requested=${latest.requested}, foreground=${latest.foreground}, controller=${owner.state().active}", latest.active)
            assertTrue(parent.keepScreenOn)
            owner.pause()
            settle()
            assertFalse(parent.keepScreenOn)
            owner.play()
            settle()
            assertTrue(parent.keepScreenOn)
            owner.close()
            assertFalse(parent.keepScreenOn)
            generation.value++ // Repeat initial composition against an already closed controller.
            settle()
            assertEquals(-1, latest.index)
            assertFalse(latest.active)
            assertFalse(parent.keepScreenOn)
        } finally {
            view.disposeComposition()
            scope.cancel()
            owner.close()
            activity.pause().stop().destroy()
        }
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @Test fun rejectedProgressActionOnAPausedPlayerReturnsToTheActualPosition() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val view = ComposeView(activity.get())
        activity.get().setContentView(view)
        bindFrames(view)
        val rejection = UnsupportedOperationException("seek rejected")
        val owner = PlaybackController(object : Engine() {
            override fun getCurrentPosition() = 2_000L
            override fun seekTo(positionMs: Long) { throw rejection }
        })
        lateinit var root: ViewRootForTest
        fun slider(node: SemanticsNode): SemanticsNode? =
            if (SemanticsActions.SetProgress in node.config) node
            else node.children.firstNotNullOfOrNull(::slider)
        fun progress() = checkNotNull(slider(root.semanticsOwner.rootSemanticsNode))
        try {
            owner.pause()
            owner.setMediaItem(PlaybackItem("item", "file:///paused.mp4"))
            view.setContent {
                root = LocalView.current as ViewRootForTest
                Player(owner, Modifier.fillMaxSize())
            }
            settle()
            for (value in listOf(.8f, .6f)) {
                val action = checkNotNull(progress().config[SemanticsActions.SetProgress].action)
                assertTrue(action(value))
                settle()
                assertSame(rejection, owner.state().seekError)
                assertEquals(.2f, progress().config[SemanticsProperties.ProgressBarRangeInfo].current, .001f)
            }
        } finally {
            view.disposeComposition()
            scope.cancel()
            owner.close()
            activity.pause().stop().destroy()
        }
    }

    @Test fun autoPauseResumeFalseKeepsForegroundWhileStartedUntilStopped() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val view = ComposeView(activity.get())
        activity.get().setContentView(view)
        bindFrames(view)
        val owner = PlaybackController(Engine())
        try {
            owner.setSurfaceRequired(false)
            owner.setMediaItem(PlaybackItem("item", "file:///first.mp4"))
            owner.play()
            view.setContent {
                Player(owner, Modifier.fillMaxSize(), autoPauseResume = false)
            }
            settle()
            assertTrue(owner.state().foreground)
            activity.pause()
            settle()
            assertTrue(owner.state().foreground)
            activity.stop()
            settle()
            assertFalse(owner.state().foreground)
            activity.start()
            settle()
            assertTrue(owner.state().foreground)
        } finally {
            view.disposeComposition()
            scope.cancel()
            owner.close()
            activity.destroy()
        }
    }

    @Test fun overlappingOwnersReleaseOnlyTheirOwnClaimAndRestoreAnAppFlag() {
        val view = View(RuntimeEnvironment.getApplication())
        val first = PlaybackController(Engine())
        val second = PlaybackController(Engine())
        val a = keepAwake(view, first)
        val b = keepAwake(view, second)
        first.close()
        a.close()
        assertTrue(view.keepScreenOn)
        b.close()
        assertFalse(view.keepScreenOn)
        view.keepScreenOn = true
        keepAwake(view, second).close()
        second.close()
        assertTrue(view.keepScreenOn)
    }
}
