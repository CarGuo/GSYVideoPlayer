package com.shuyu.gsyvideoplayer.compose.native_

import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Surface
import com.shuyu.gsyvideoplayer.builder.ControllerOptions
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import java.io.File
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
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class AdmissionRegressionTest {
    private val engines = mutableListOf<Engine>()
    private val player = GSYPlayerController(RuntimeEnvironment.getApplication()) {
        Engine().also { engines += it }
    }
    private val first = "https://a.example.org/first"
    private val second = "https://b.example.org/second"
    private val engine get() = engines.last()

    @After fun close() = player.dispose()

    private fun host() = GSYComposeHostPlayer(ContextThemeWrapper(
        RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat))

    @Test fun pausedHoistedControllerDoesNotAutoStartOnReattach() {
        val firstHost = host()
        player.attachHost(firstHost)
        player.setUp(first, autoPlay = true)
        val owner = player.session
        assertEquals(first, engine.items.single().url)
        player.pause()
        player.detachHost()
        val nextHost = host()
        player.attachHost(nextHost)
        assertNull(firstHost.controller)
        assertSame(owner, nextHost.controller)
        assertFalse(owner.state().requested)
        assertEquals(first, engine.items.single().url)
        assertEquals(1, engines.size)
    }

    @Test fun replacingAnUnstartedSourceDropsItsSeekAndCredentials() {
        player.setSeekOnStart(1250L)
        player.setHeaders(mapOf("X-Fixture" to "private"))
        player.setUp(first)
        player.setUp(second, autoPlay = true)
        assertEquals(second, engine.items.single().url)
        assertTrue(engine.items.single().headers.isEmpty())
        assertTrue(engine.seeks.isEmpty())
    }

    @Suppress("DEPRECATION")
    @Test fun lazyStartCallbackOverridesStartupPositionOnlyOnce() {
        player.setUserVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onStartPrepared(url: String?, vararg objects: Any?) {
                if (url == first) player.setSeekOnStart(1250L)
            }
        })
        player.setUp(GSYVideoOptionBuilder().setUrl(first).setSetUpLazy(true).setSeekOnStart(900L), true)
        assertEquals(listOf(1250L), engine.seeks)
        player.setUp(second, autoPlay = true)
        assertEquals(listOf(first, second), engine.items.map { it.url })
        assertEquals(listOf(1250L), engine.seeks)
    }

    @Test fun customBuilderRetainsItsFormatAndStartupPosition() {
        val builder = object : GSYVideoOptionBuilder() {
            init {
                mOverrideExtension = "mpd"
                mSeekOnStart = 800L
            }
        }
        player.setOverrideExtension("m3u8")
        player.setSeekOnStart(1250L)
        player.setUp(builder.setUrl(first), autoPlay = true)
        assertEquals("mpd", engine.items.single().overrideExtension)
        assertEquals(listOf(800L), engine.seeks)
    }

    @Test fun explicitPathAndHeadersReplaceDefaultsWithoutLeakingToNextOrigin() {
        val app = RuntimeEnvironment.getApplication()
        val replacement = File(app.cacheDir, "replacement")
        player.setCachePath(File(app.cacheDir, "default"))
        player.setHeaders(mapOf("X-Old" to "1"))
        val headers = hashMapOf("X-New" to "2")
        player.setUp(GSYVideoOptionBuilder().setUrl(first).setCachePath(replacement).setMapHeadData(headers))
        headers.clear()
        player.play()
        assertEquals(replacement, engine.items.single().cacheDir)
        assertEquals(mapOf("X-New" to "2"), engine.items.single().headers)
        player.setUp(second, autoPlay = true)
        assertNull(engine.items.last().cacheDir)
        assertTrue(engine.items.last().headers.isEmpty())
    }

    @Test fun lateOptionsBelongToTheConfiguredRequestAndDoNotLeakAcrossOrigins() {
        val path = File(RuntimeEnvironment.getApplication().cacheDir, "first")
        val headers = mutableMapOf("X-Account" to "one")
        player.setUp(first, cacheWithPlay = true)
        player.setHeaders(headers)
        player.setCachePath(path)
        headers.clear()
        player.play()
        assertEquals(path, engine.items.single().cacheDir)
        assertEquals(mapOf("X-Account" to "one"), engine.items.single().headers)
        player.setUp(second, autoPlay = true)
        assertTrue(engine.items.last().headers.isEmpty())
    }

    @Test fun changingActiveSourceIdentityRestartsOnlyOnceAtThePausedPosition() {
        player.setUp(first, cacheWithPlay = true, autoPlay = true)
        player.pause()
        player.seekTo(3150)
        val path = File(RuntimeEnvironment.getApplication().cacheDir, "second")
        player.setHeaders(mapOf("X-Account" to "two"))
        player.setCachePath(path)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, engine.items.size)
        assertEquals(path, engine.items.last().cacheDir)
        assertEquals(mapOf("X-Account" to "two"), engine.items.last().headers)
        assertEquals(3150L, engine.position)
        assertFalse(player.session.state().requested)
        player.setHeaders(mapOf("X-Account" to "two"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, engine.items.size)
        player.setHeaders(mapOf("X-Account" to "three"))
        player.setUp(second, autoPlay = true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(3, engine.items.size)
        assertTrue(engine.items.last().headers.isEmpty())
    }

    @Test fun repeatedBufferEventsDoNotReviveAPausedHostOrReplayTheSource() {
        player.setUp(first, autoPlay = true)
        val item = engine.items.single()
        engine.events.onBuffering(item, true)
        player.onHostPause()
        engine.events.onBuffering(item, true)
        engine.events.onBuffering(item, false)
        assertFalse(player.session.state().requested)
        assertEquals(GSYPlayState.Paused, player.snapshot.value.state)
        player.onHostResume()
        assertTrue(player.session.state().requested)
        assertSame(item, engine.items.single())
    }

    @Test fun version16SingleArgumentOptionsApplyToCurrentHost() {
        val output = host()
        val options = ControllerOptions().apply {
            looping = true
            startAfterPrepared = false
            overrideExtension = "m3u8"
            showPauseCover = false
            releaseWhenLossAudio = false
        }
        // Exercise the actual JVM descriptor, independent of Kotlin default argument resolution.
        ControllerOptions::class.java.getMethod("applyTo",
            com.shuyu.gsyvideoplayer.video.base.GSYVideoView::class.java).invoke(options, output)
        assertTrue(output.isLooping)
        assertFalse(output.isStartAfterPrepared)
        assertEquals("m3u8", output.overrideExtension)
        assertFalse(output.isShowPauseCover)
        assertFalse(output.isReleaseWhenLossAudio)
    }

    @Test fun explicitBuilderDefaultReplacesAnAttachedHostsConflictingPolicy() {
        val output = host()
        player.attachHost(output)
        player.setShowPauseCover(false)
        player.setReleaseWhenLossAudio(false)
        player.setLooping(true)
        player.setOverrideExtension("m3u8")
        val request = GSYVideoOptionBuilder().setUrl(first)
            .setLooping(false).setOverrideExtension(null).setReleaseWhenLossAudio(true)
        player.setUp(request, autoPlay = true)
        assertFalse(engine.items.single().looping)
        assertNull(engine.items.single().overrideExtension)
        assertTrue(output.isReleaseWhenLossAudio)
        assertFalse(output.isShowPauseCover)
        player.setShowPauseCover(true)
        player.setUp(request.setUrl(second), autoPlay = true)
        assertTrue(output.isShowPauseCover)
        player.setUp(first, autoPlay = true)
        assertFalse(engine.items.last().looping)
        assertNull(engine.items.last().overrideExtension)
        assertTrue(output.isReleaseWhenLossAudio)
    }

    @Test fun preloadedSourceConsumesItsOwnSeekAndPlayingSourceStagesTheNext() {
        val texture = SurfaceTexture(0)
        val surface = Surface(texture)
        val owner = player.session
        try {
            owner.setSurface(surface)
            owner.setForeground(true)
            player.setStartAfterPrepared(false)
            player.setUp(first, autoPlay = true)
            assertTrue(owner.state().ready)
            assertFalse(owner.state().requested)
            player.setSeekOnStart(900L)
            assertTrue(engine.seeks.isEmpty())
            assertTrue(engine.started.isEmpty())
            player.resume()
            assertEquals(listOf(900L), engine.seeks)
            assertEquals(listOf(first), engine.started)
            engine.events.onFirstFrame(engine.items.single())
            assertTrue(owner.state().firstFrameMs >= 0L)
            player.setSeekOnStart(2000L)
            player.setUp(GSYVideoOptionBuilder().setUrl(second).setStartAfterPrepared(true), true)
            player.setUp("file:///three", autoPlay = true)
            assertEquals(listOf(first, second, "file:///three"), engine.started)
            assertEquals(listOf(900L, 2000L), engine.seeks)
        } finally {
            owner.detachSurface(surface)
            surface.release()
            texture.release()
        }
    }

    private class Engine : PlaybackEngine {
        lateinit var events: PlaybackEngine.Listener
        val items = mutableListOf<PlaybackItem>()
        val seeks = mutableListOf<Long>()
        val started = mutableListOf<String>()
        private var playing = false
        var position = 0L
        var closed = false
        override fun setListener(listener: PlaybackEngine.Listener) { events = listener }
        override fun select(item: PlaybackItem, index: Int, playWhenReady: Boolean) {
            check(!closed)
            items += item
            position = 0
            playing = false
            setPlayWhenReady(playWhenReady)
            events.onReady(item)
        }
        override fun stop() { playing = false }
        override fun release() { closed = true }
        override fun setVolume(left: Float, right: Float) {}
        override fun setSurface(surface: Surface?) {}
        override fun setPlayWhenReady(value: Boolean) {
            if (value && !playing) started += items.last().url
            playing = value
        }
        override fun setMuted(muted: Boolean) {}
        override fun setSpeed(speed: Float) {}
        override fun seekTo(positionMs: Long) {
            seeks += positionMs
            position = positionMs
            events.onSeekComplete(items.last())
        }
        override fun getCurrentPosition() = position
        override fun getDuration() = 30000L
        override fun isPlaying() = playing
    }
}
