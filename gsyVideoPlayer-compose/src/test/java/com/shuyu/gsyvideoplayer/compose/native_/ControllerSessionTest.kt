package com.shuyu.gsyvideoplayer.compose.native_

import android.view.Surface
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** 17.0.0. Drive the public controller through real PlaybackController state transitions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class ControllerSessionTest {
    private val engines = mutableListOf<Engine>()
    private val player = GSYPlayerController(RuntimeEnvironment.getApplication()) {
        Engine().also { engines += it }
    }
    private val first = "https://a.example.org/first"
    private val second = "https://b.example.org/second"
    private val engine get() = engines.last()

    @After fun close() = player.dispose()

    @Test fun foregroundAndSurfaceGatePlayingAndNeverUndoAnExplicitPause() {
        val texture = android.graphics.SurfaceTexture(0)
        val output = Surface(texture)
        try {
            player.setUp(first, autoPlay = true)
            val owner = player.session
            owner.setForeground(true)
            assertFalse(engine.isPlaying())
            owner.setSurface(output)
            val item = engine.items.single()
            engine.events.onFirstFrame(item)
            assertTrue(engine.isPlaying())
            assertEquals(GSYPlayState.Playing, player.snapshot.value.state)
            assertTrue(player.stateFlow.value.isPlaying)
            engine.position = 1820L
            engine.events.onBuffering(item, true)
            assertEquals(GSYPlayState.Buffering, player.snapshot.value.state)
            engine.events.onBuffering(item, false)
            assertEquals(1820L, player.snapshot.value.currentPosition)
            owner.setSurface(null)
            assertFalse(engine.isPlaying())
            assertEquals(GSYPlayState.Paused, player.snapshot.value.state)
            owner.setSurface(output)
            assertEquals(GSYPlayState.Playing, player.snapshot.value.state)
            player.pause()
            owner.setForeground(false)
            owner.setForeground(true)
            assertFalse(engine.isPlaying())
            assertFalse(player.snapshot.value.isPlaying)
            player.resume()
            assertTrue(engine.isPlaying())
            assertEquals(GSYPlayState.Playing, player.snapshot.value.state)
            assertSame(item, engine.items.single())
            owner.setSurface(null)
        } finally {
            output.release()
            texture.release()
        }
    }

    @Test fun focusDucksByDefaultAndPermanentLossUsesTheLatestPolicy() {
        val audio = RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val owner = player.session
        owner.setForeground(true)
        player.setUp(GSYVideoOptionBuilder().setUrl(first).setReleaseWhenLossAudio(false), autoPlay = true)
        fun focus(change: Int) {
            shadowOf(audio).lastAudioFocusRequest.listener.onAudioFocusChange(change)
            shadowOf(Looper.getMainLooper()).idle()
        }
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertTrue(owner.state().focused)
        assertEquals(.2f, engine.volume, .001f)
        focus(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(1f, engine.volume, .001f)
        focus(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(owner.state().requested)
        assertFalse(engine.closed)
        player.play()
        player.setReleaseWhenLossAudio(true)
        player.seekTo(2_500L)
        player.setSpeed(1.5f)
        focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(owner.state().focused)
        assertFalse(engine.closed)
        focus(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue(owner.isReleased)
        assertTrue(engine.closed)
        assertEquals(1, engines.size)
        assertEquals(GSYPlayState.Idle, player.snapshot.value.state)
        player.togglePlayPause()
        assertEquals(2, engines.size)
        assertEquals(first, engine.items.single().url)
        assertEquals(2_500L, engine.position)
        assertEquals(1.5f, player.session.state().speed, 0f)
        assertTrue(player.session.state().requested)
    }

    @Test fun codedFailureIsIdenticalInEventSnapshotAndCallbackThenClearsOnRetry() = runBlocking {
        val codes = arrayListOf<Pair<Int, Int>>()
        player.setOnError { what, extra -> codes += what to extra }
        player.setUp(first, autoPlay = true)
        val owner = player.session
        val selection = owner.state().selection
        val error = object : java.io.IOException("test decoder"), PlaybackEngine.CodedFailure {
            override fun what() = 200
            override fun extra() = -1007
        }
        val event = async(start = CoroutineStart.UNDISPATCHED) {
            player.events.filterIsInstance<GSYPlayerEvent.Error>().first()
        }
        engine.events.onError(engine.items.last(), error, false)
        val emitted = withTimeout(2_000L) { event.await() }
        assertTrue(emitted.hasBackendCodes)
        assertEquals(GSYPlayerEvent.Error(200, -1007), emitted)
        assertEquals(listOf(200 to -1007), codes)
        assertEquals(GSYPlayState.Error, player.snapshot.value.state)
        assertEquals(200, player.snapshot.value.errorWhat)
        assertEquals(-1007, player.stateFlow.value.errorExtra)
        val snapshot = requireNotNull(player.playbackSnapshot)
        assertEquals(200, snapshot.errorWhat)
        assertEquals(-1007, snapshot.errorExtra)
        player.retry()
        assertSame(owner, player.session)
        assertTrue(owner.state().selection > selection)
        assertTrue(owner.state().requested)
        assertEquals(listOf(first, first), engine.items.map { it.url })
        assertEquals(0, player.snapshot.value.errorWhat)
        assertEquals(0, player.snapshot.value.errorExtra)
        assertNull(owner.state().error)
    }

    @Test fun lazySourceRetainsItsOwnHeaderSnapshotAndOneStartupPosition() {
        val headers = mutableMapOf("X-fixture" to "A")
        player.setHeaders(headers)
        headers["X-fixture"] = "changed"
        player.setSeekOnStart(2100)
        player.setUp(first)
        assertTrue(engine.items.isEmpty())
        player.play()
        assertEquals("A", engine.items.single().headers["X-fixture"])
        assertEquals(2100L, engine.position)
        player.setUp(second, autoPlay = true)
        assertTrue(engine.items.last().headers.isEmpty())
        assertEquals(0L, engine.position)
    }

    @Test fun explicitBuilderDefaultsWinWithoutMutatingTheCaller() {
        player.setLooping(true)
        player.setOverrideExtension("m3u8")
        player.setSeekOnStart(4200)
        val builder = GSYVideoOptionBuilder().setUrl(first).setLooping(false).setSeekOnStart(0)
        player.setUp(builder)
        builder.setUrl(second)
        player.play()
        val item = engine.items.single()
        assertEquals(first, item.url)
        assertFalse(item.looping)
        assertEquals("m3u8", item.overrideExtension)
        assertEquals(0L, engine.position)
        assertNull(builder.toMediaItem().overrideExtension)
    }

    @Test fun bufferingAndManualPauseWinOverResume() {
        player.setUp(first, autoPlay = true)
        engine.events.onBuffering(engine.items.single(), true)
        player.onHostPause()
        player.pause()
        player.onHostResume()
        engine.events.onBuffering(engine.items.single(), false)
        assertFalse(player.session.state().requested)
        player.play()
        assertTrue(player.session.state().requested)
    }

    @Test fun delayedAdmissionAndSourceChangeDoNotLeakAuthenticationOrPlayIntent() {
        player.setHeaders(mapOf("X-fixture" to "private"))
        player.setUp(first)
        player.setUp(second)
        player.onHostPause()
        player.play()
        assertEquals(second, engine.items.single().url)
        assertTrue(engine.items.single().headers.isEmpty())
        assertFalse(player.session.state().requested)
        player.onHostResume()
        assertTrue(player.session.state().requested)
    }

    @Test fun speedAndLockStateImmediatelyReachBothObservers() {
        player.setUp(GSYVideoOptionBuilder().setUrl(first).setSpeed(2f))
        assertEquals(2f, player.snapshot.value.speed, 0f)
        player.setLocked(true)
        player.setSpeed(1.5f)
        assertEquals(1.5f, player.stateFlow.value.speed, 0f)
        assertTrue(player.stateFlow.value.isLocked)
        assertEquals(player.snapshot.value, player.stateFlow.value)
        player.setUp(second)
        assertEquals(1f, player.snapshot.value.speed, 0f)
    }

    @Test fun relativeSeekIsClampedBeforeLongAddition() {
        player.setUp(first, autoPlay = true)
        player.seekTo(7000)
        player.seekRelative(Long.MAX_VALUE)
        assertEquals(30000L, engine.position)
        player.seekRelative(Long.MIN_VALUE)
        assertEquals(0L, engine.position)
    }

    @Test fun releaseRemainsReusableButDisposeIsFinal() {
        player.setUp(first, autoPlay = true)
        val old = engine
        player.release()
        assertTrue(old.closed)
        assertEquals(GSYPlayState.Idle, player.snapshot.value.state)
        player.setUp(second, autoPlay = true)
        assertEquals(2, engines.size)
        assertEquals(second, engine.items.single().url)
        old.events.onEnded(old.items.single())
        assertTrue(player.session.state().requested)
        player.dispose()
        player.setUp(first, autoPlay = true)
        assertEquals(2, engines.size)
        assertTrue(engine.closed)
    }

    @Test fun reentrantStartCallbackCannotReopenRetiredMedia() {
        player.setUserVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onStartPrepared(url: String?, vararg objects: Any?) {
                if (url == first) player.setUp(second, autoPlay = true)
            }
        })
        player.setUp(first, autoPlay = true)
        assertEquals(second, engine.items.single().url)
    }

    @Test fun playFromStartCallbackDoesNotRecursivelySelectTheSameMedia() {
        var starts = 0
        val builder = GSYVideoOptionBuilder().setUrl(first)
        player.setUp(builder)
        player.setUserVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onStartPrepared(url: String?, vararg objects: Any?) {
                starts++
                player.play()
            }
        })
        player.play()
        assertEquals(1, starts)
        assertEquals(first, engine.items.single().url)
        assertTrue(player.session.state().requested)
        assertNull(builder.videoAllCallBack)
    }

    @Test fun pauseFromTheBoundControllerPersistsAcrossHostResumeAndCanBeToggled() {
        player.setUp(first, autoPlay = true)
        player.session.pause()
        player.onHostPause()
        player.onHostResume()
        assertFalse(player.session.state().requested)
        player.togglePlayPause()
        assertTrue(player.session.state().requested)
        assertEquals(1, engine.items.size)
    }

    @Test fun preparedCallbackCanCloseTheSessionWithoutRestoringPlayback() {
        player.setOnPrepared { player.release() }
        player.setUp(first, autoPlay = true)
        assertTrue(engine.closed)
        assertEquals(GSYPlayState.Idle, player.snapshot.value.state)
    }

    @Test fun postSetupLoopingAndOverrideExtensionUpdateAdmittedItem() {
        player.setUp(first, autoPlay = true)
        player.setLooping(true)
        player.setOverrideExtension("m3u8")
        shadowOf(Looper.getMainLooper()).idle()
        val item = player.session.currentItem
        assertNotNull(item)
        assertTrue(item!!.looping)
        assertEquals("m3u8", item.overrideExtension)
    }

    @Test fun terminalEventsAreDeliveredExactlyOnce() {
        var completions = 0
        var errors = 0
        player.setOnComplete { completions++ }
        player.setOnError { _, _ -> errors++ }
        player.setUp(first, autoPlay = true)
        val a = engine.items.last()
        repeat(2) { engine.events.onEnded(a) }
        assertEquals(1, completions)
        player.setUp(second, autoPlay = true)
        engine.events.onError(a, IllegalStateException(), false)
        assertEquals(0, errors)
        repeat(2) { engine.events.onError(engine.items.last(), IllegalStateException(), false) }
        assertEquals(GSYPlayState.Error, player.snapshot.value.state)
        assertEquals(1, errors)
    }

    internal class Engine : PlaybackEngine {
        lateinit var events: PlaybackEngine.Listener
        val items = mutableListOf<PlaybackItem>()
        var position = 0L
        var closed = false
        private var requested = false
        private var output: Surface? = null
        override fun setListener(listener: PlaybackEngine.Listener) { events = listener }
        override fun select(item: PlaybackItem, index: Int, playWhenReady: Boolean) {
            check(!closed)
            requested = playWhenReady
            items += item
            position = 0
            events.onReady(item)
        }
        override fun stop() { requested = false }
        override fun release() { closed = true }
        var volume = 1f
        override fun supportsVolume() = true
        override fun setVolume(left: Float, right: Float) { volume = left }
        override fun setSurface(surface: Surface?) { output = surface }
        override fun setPlayWhenReady(value: Boolean) { requested = value }
        override fun setMuted(muted: Boolean) {}
        override fun setSpeed(speed: Float) {}
        override fun seekTo(positionMs: Long) {
            position = positionMs
            events.onSeekComplete(items.last())
        }
        override fun getCurrentPosition() = position
        override fun getDuration() = 30000L
        override fun isPlaying() = !closed && requested && output?.isValid == true && items.isNotEmpty()
    }
}
