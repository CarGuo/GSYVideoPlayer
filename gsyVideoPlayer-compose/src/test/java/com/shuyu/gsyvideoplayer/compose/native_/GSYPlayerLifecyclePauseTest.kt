package com.shuyu.gsyvideoplayer.compose.native_

import android.content.Context
import android.media.MediaPlayer
import android.os.Looper
import android.view.ContextThemeWrapper
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import tv.danmaku.ijk.media.exo2.ExoSourceManager
import java.io.File
import java.util.concurrent.TimeUnit

/** 14.1.0 / #4268: Buffer notifications must preserve lifecycle pause/resume intent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class GSYPlayerLifecyclePauseTest {

    private lateinit var backend: RecordingManager
    private lateinit var player: TestHost

    @Before
    fun setUp() {
        backend = RecordingManager()
        val context = ContextThemeWrapper(
            RuntimeEnvironment.getApplication(),
            androidx.appcompat.R.style.Theme_AppCompat,
        )
        player = TestHost(context)
        backend.setListener(player)
        // Exercise the same global lifecycle entry points used by Compose and Wrapper.
        GSYVideoManager.instance().setListener(player)
    }

    @After
    fun tearDown() {
        player.release()
        shadowOf(Looper.getMainLooper()).idle()
        GSYVideoManager.changeManager(null)
    }

    @Test
    fun lifecyclePauseSurvivesRepeatedBufferingAndLateBufferEnd() {
        player.enterPlaying()
        backend.isBackendPlaying = true
        bufferStart()
        bufferStart()
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING_BUFFERING_START, player.currentState)

        GSYVideoManager.onPause()
        assertEquals(1, backend.pauseCalls)
        assertFalse(backend.isBackendPlaying)

        bufferEnd()
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, player.currentState)

        GSYVideoManager.onResume()
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING, player.currentState)
        assertEquals(1, backend.startCalls)
        assertEquals(listOf(2_300L), backend.seekTargets)
        assertTrue(backend.isBackendPlaying)
    }

    @Test
    fun lifecycleResumeBeforeBufferEndKeepsPlayingIntent() {
        player.enterPlaying()
        backend.isBackendPlaying = true
        bufferStart()
        GSYVideoManager.onPause()
        // Exo can report another buffering start when pause changes playWhenReady.
        bufferStart()
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, player.currentState)

        GSYVideoManager.onResume(false)
        bufferEnd()

        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING, player.currentState)
        assertEquals(1, backend.startCalls)
        assertTrue(backend.seekTargets.isEmpty())
        assertTrue(backend.isBackendPlaying)
    }

    @Test
    fun bufferingCanBePausedWhenBackendIsNotCurrentlyPlaying() {
        player.enterPlaying()
        bufferStart()
        backend.isBackendPlaying = false

        GSYVideoManager.onPause()
        bufferEnd()

        assertEquals(1, backend.pauseCalls)
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, player.currentState)

        GSYVideoManager.onResume()
        assertEquals(1, backend.startCalls)
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING, player.currentState)
    }

    @Test
    fun pauseDuringPreparationIsAppliedAfterPreparedAndCanResume() {
        player.enterPreparing()

        GSYVideoManager.onPause()
        assertEquals(GSYVideoView.CURRENT_STATE_PREPAREING, player.currentState)
        assertEquals(0, backend.pauseCalls)
        assertEquals(0, backend.startCalls)

        player.onPrepared()
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, player.currentState)
        assertEquals(1, backend.startCalls)
        assertEquals(1, backend.pauseCalls)
        assertFalse(backend.isBackendPlaying)

        GSYVideoManager.onResume()
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING, player.currentState)
        assertEquals(2, backend.startCalls)
    }

    @Test
    fun preparedWithoutAutoStartStillPausesAnAlreadyPlayingBackend() {
        player.setStartAfterPrepared(false)
        player.enterPreparing()
        backend.isBackendPlaying = true

        // onPrepared first sets PAUSE, then calls onVideoPause to stop the backend.
        player.onPrepared()

        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, player.currentState)
        assertEquals(1, backend.pauseCalls)
        assertEquals(0, backend.startCalls)
        assertFalse(backend.isBackendPlaying)
    }

    // 16.0.0: observe actual prepare/seek calls, including options staged before the View exists.
    @Test
    fun prepareOptionsAndRelativeSeeksReachOnlyTheAttachedPlayer() {
        val controller = GSYPlayerController()
        val url = "file:///stream"
        backend.durationMs = 5_000L
        try {
            controller.setLooping(true)
            controller.setOverrideExtension("m3u8")
            controller.setSeekOnStart(1_250L)
            controller.setUp(url, autoPlay = true)
            controller.attachHost(player)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf(Source(url, true, false, null, "m3u8")), backend.sources)
            assertTrue(backend.seekTargets.isEmpty())

            player.onPrepared()
            assertEquals(listOf(1_250L), backend.seekTargets)
            // The backend now reports 2,300 ms. Seek relative to that sample, not the startup seek.
            controller.seekRelative(700L)
            controller.seekRelative(-3_000L)
            controller.seekRelative(4_000L)
            controller.seekRelative(Long.MIN_VALUE)
            controller.seekRelative(Long.MAX_VALUE)
            controller.detachHost()
            controller.seekRelative(500L)
            assertEquals(listOf(1_250L, 3_000L, 0L, 5_000L, 0L, 5_000L), backend.seekTargets)
        } finally {
            controller.dispose()
        }
    }

    @Test
    fun cachePathIsFrozenWhenSetupWaitsForWindowExit() {
        val controller = GSYPlayerController()
        val main = shadowOf(Looper.getMainLooper())
        val first = Source("file:///first", false, true, File("first"), null)
        val next = Source("file:///next", true, true, File("next"), "mpd")
        try {
            controller.attachHost(player)
            controller.setCachePath(first.path)
            controller.setUp(first.url, cacheWithPlay = true, autoPlay = true)
            main.idle()
            player.onPrepared()
            controller.setCachePath(next.path)
            player.leavingWindow(true)
            assertFalse(player.canSetUp())
            controller.setUp(GSYVideoOptionBuilder().setUrl(next.url).setCacheWithPlay(true)
                .setLooping(true).setOverrideExtension("mpd").setSeekOnStart(800L), autoPlay = true)
            controller.setCachePath(null)
            main.idle()
            assertEquals(listOf(first), backend.sources)
            assertEquals(first, player.currentSource())
            assertTrue(backend.seekTargets.isEmpty())

            player.leavingWindow(false)
            main.idleFor(2_100, TimeUnit.MILLISECONDS)
            assertEquals(listOf(first, next), backend.sources)
            player.onPrepared()
            assertEquals(listOf(800L), backend.seekTargets)
            controller.setUp("file:///last", cacheWithPlay = true, autoPlay = true)
            main.idle()
            assertEquals(Source("file:///last", false, true, null, null), backend.sources.last())
        } finally {
            controller.dispose()
        }
    }

    @Test
    fun seekOnStartIsOneShotAndExplicitBuilderOverridesDirectSetters() {
        val controller = GSYPlayerController()
        val main = shadowOf(Looper.getMainLooper())
        try {
            controller.attachHost(player)
            controller.setSeekOnStart(1_250L)
            controller.setUp("file:///v1", autoPlay = true)
            main.idle()
            player.onPrepared()
            assertEquals(listOf(1_250L), backend.seekTargets)

            controller.setUp("file:///v2", autoPlay = true)
            main.idle()
            player.onPrepared()
            assertEquals(listOf(1_250L), backend.seekTargets)

            controller.setLooping(true)
            controller.setOverrideExtension("m3u8")
            controller.setUp(
                GSYVideoOptionBuilder()
                    .setUrl("file:///v3")
                    .setLooping(false)
                    .setOverrideExtension("mpd")
                    .setSeekOnStart(800L),
                autoPlay = true,
            )
            main.idle()
            assertEquals(Source("file:///v3", false, false, null, "mpd"), backend.sources.last())
            player.onPrepared()
            assertEquals(listOf(1_250L, 800L), backend.seekTargets)
        } finally {
            controller.dispose()
        }
    }

    // 16.0.0: A URL-only Builder must preserve controller options regardless of Surface timing.
    @Test
    fun extensionlessHlsUsesControllerOverride() = checkExtensionlessSource("m3u8", HlsMediaSource::class.java)

    @Test
    fun extensionlessDashUsesControllerOverride() = checkExtensionlessSource("mpd", DashMediaSource::class.java)

    private fun checkExtensionlessSource(
        extension: String,
        expected: Class<*>,
    ) = withController(attach = false) { controller ->
        controller.setOverrideExtension(extension)
        controller.setUp(GSYVideoOptionBuilder().setUrl("https://media.invalid/play?id=1"), autoPlay = true)
        controller.attachHost(player)
        shadowOf(Looper.getMainLooper()).idle()
        val item = backend.sources.single()
        val manager = ExoSourceManager.newInstance(player.context, null)
        try {
            val source = manager.getMediaSource(item.url, false, item.cache, item.loop, item.path, item.extension)
            assertEquals(expected, source.javaClass)
        } finally {
            manager.release()
        }
    }

    @Test
    fun urlOnlyBuilderPreservesPreload() = withController { controller ->
        controller.setStartAfterPrepared(false)
        controller.setUp(GSYVideoOptionBuilder().setUrl("file:///preload"), autoPlay = true)
        completePreparation()
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, player.currentState)
        assertEquals(0, backend.startCalls)
    }

    @Test
    fun urlOnlyBuilderPreservesSeekBeforeAttach() = withController(attach = false) { controller ->
        controller.setSeekOnStart(1_250L)
        controller.setUp(GSYVideoOptionBuilder().setUrl("file:///one"), autoPlay = true)
        controller.attachHost(player)
        completePreparation()
        assertEquals(listOf(1_250L), backend.seekTargets)
    }

    @Test
    fun urlOnlyBuilderPreservesSeekAfterAttach() = withController { controller ->
        controller.setSeekOnStart(1_250L)
        controller.setUp(GSYVideoOptionBuilder().setUrl("file:///one"), autoPlay = true)
        completePreparation()
        assertEquals(listOf(1_250L), backend.seekTargets)
    }

    @Test
    fun explicitZeroInBuilderClearsStartupSeek() = withController { controller ->
        controller.setSeekOnStart(1_250L)
        controller.setUp(GSYVideoOptionBuilder().setUrl("file:///one").setSeekOnStart(0L), autoPlay = true)
        completePreparation()
        assertEquals(1, backend.startCalls)
        assertTrue(backend.seekTargets.isEmpty())
    }

    // 16.0.0: A startup seek belongs to one source, even when preparation is interrupted.
    @Test
    fun seekSetAfterSetupIsConsumedOnlyByThatSource() = withController { controller ->
        controller.setUp("file:///one", autoPlay = true)
        controller.setSeekOnStart(1_250L)
        completePreparation()
        assertEquals(listOf(1_250L), backend.seekTargets)
        controller.setUp("file:///two", autoPlay = true)
        completePreparation()
        assertEquals(listOf("file:///one", "file:///two"), backend.sources.map { it.url })
        assertEquals(listOf(1_250L), backend.seekTargets)
    }

    @Test
    fun replacingUnstartedSourceDiscardsItsSeek() = withController { controller ->
        controller.setSeekOnStart(1_250L)
        controller.setUp("file:///one", autoPlay = false)
        controller.setUp("file:///two", autoPlay = true)
        completePreparation()
        assertEquals("file:///two", backend.sources.single().url)
        assertTrue(backend.seekTargets.isEmpty())
    }

    @Test
    fun replacingQueuedSourceDiscardsSeekSetDuringWindowExit() = withController { controller ->
        val main = shadowOf(Looper.getMainLooper())
        controller.setUp("file:///current", autoPlay = true)
        completePreparation()
        player.leavingWindow(true)
        assertFalse(player.canSetUp())
        controller.setUp("file:///queued", autoPlay = true)
        controller.setSeekOnStart(1_250L)
        controller.setUp("file:///replacement", autoPlay = true)
        player.leavingWindow(false)
        main.idleFor(2_100, TimeUnit.MILLISECONDS)
        completePreparation()
        assertEquals(listOf("file:///current", "file:///replacement"), backend.sources.map { it.url })
        assertTrue(backend.seekTargets.isEmpty())
    }

    @Test
    fun explicitDefaultsOverrideOnlyTheirOwnOptionsAndLeaveBuilderReusable() = withController { controller ->
        val builder = GSYVideoOptionBuilder().setUrl("file:///one")
            .setLooping(false).setOverrideExtension(null).setReleaseWhenLossAudio(true)
        controller.setLooping(true)
        controller.setOverrideExtension("m3u8")
        controller.setReleaseWhenLossAudio(false)
        controller.setShowPauseCover(false)
        controller.setUp(builder)
        assertEquals(Source("file:///one", false, false, null, null), player.currentSource())
        assertTrue(player.isReleaseWhenLossAudio)
        assertFalse(player.isShowPauseCover)

        controller.setShowPauseCover(true)
        controller.setUp(builder.setUrl("file:///two"))
        assertTrue(player.isShowPauseCover)
        controller.setUp("file:///three")
        assertEquals(Source("file:///three", false, false, null, null), player.currentSource())
        assertTrue(player.isReleaseWhenLossAudio)
    }

    @Test
    fun preloadedSourceConsumesItsOwnSeekAndPlayingSourceStagesTheNext() = withController { controller ->
        controller.setStartAfterPrepared(false)
        controller.setUp("file:///one", autoPlay = true)
        completePreparation()
        controller.setSeekOnStart(900L)
        assertTrue(backend.seekTargets.isEmpty())
        controller.resume()
        assertEquals(listOf(900L), backend.seekTargets)

        controller.setSeekOnStart(2_000L)
        controller.setUp(GSYVideoOptionBuilder().setUrl("file:///two").setStartAfterPrepared(true), true)
        completePreparation()
        controller.setUp("file:///three", autoPlay = true)
        completePreparation()
        assertEquals(3, backend.startCalls)
        assertEquals(listOf(900L, 2_000L), backend.seekTargets)
    }

    @Test
    fun javaBuilderLeavesDirectSeekAloneUnlessExplicitlyCleared() {
        player.setSeekOnStart(1_250L)
        GSYVideoOptionBuilder().setUrl("file:///one").build(player)
        assertEquals(1_250L, player.seekOnStart)
        GSYVideoOptionBuilder().setUrl("file:///two").setSeekOnStart(0L).build(player)
        assertEquals(0L, player.seekOnStart)
    }

    @Test
    @Suppress("DEPRECATION")
    fun lazySetupHonorsSeekFromStartCallbackOnlyOnce() = withController { controller ->
        controller.setUserVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onStartPrepared(url: String?, vararg objects: Any?) {
                if (url == "file:///one") controller.setSeekOnStart(1_250L)
            }
        })
        controller.setUp(GSYVideoOptionBuilder().setUrl("file:///one").setSetUpLazy(true), true)
        completePreparation()
        assertEquals(listOf(1_250L), backend.seekTargets)
        controller.setUp("file:///two", autoPlay = true)
        completePreparation()
        assertEquals(listOf(1_250L), backend.seekTargets)
    }

    @Test
    fun seekChangedDuringAdmissionReplacesEarlierPosition() = withController { controller ->
        var first = true
        val builder = GSYVideoOptionBuilder().setUrl("file:///one").setSeekOnStart(900L)
            .setGSYStateUiListener { state ->
                if (first && state == GSYVideoView.CURRENT_STATE_NORMAL) {
                    first = false
                    controller.setSeekOnStart(1_250L)
                }
            }
        controller.setUp(builder, autoPlay = true)
        completePreparation()
        assertEquals(listOf(1_250L), backend.seekTargets)
    }

    @Test
    fun customBuilderRetainsItsOwnFormatAndStartingPosition() = withController { controller ->
        val builder = object : GSYVideoOptionBuilder() {
            init {
                mOverrideExtension = "mpd"
                mSeekOnStart = 800L
            }
        }
        controller.setOverrideExtension("m3u8")
        controller.setSeekOnStart(1_250L)
        controller.setUp(builder.setUrl("https://media.invalid/play"), autoPlay = true)
        completePreparation()
        assertEquals("mpd", backend.sources.single().extension)
        assertEquals(listOf(800L), backend.seekTargets)
    }

    @Test
    fun explicitCachePathAndHeadersOverrideControllerDefaults() = withController { controller ->
        val dirA = File(player.context.cacheDir, "dirA")
        val dirB = File(player.context.cacheDir, "dirB")
        controller.setCachePath(dirA)
        controller.setHeaders(mapOf("X-Old" to "1"))
        val builder = GSYVideoOptionBuilder()
            .setUrl("file:///one")
            .setCachePath(dirB)
            .setMapHeadData(mapOf("X-New" to "2"))
        controller.setUp(builder, autoPlay = true)
        completePreparation()
        assertEquals(dirB, backend.sources.single().path)
        assertEquals(mapOf("X-New" to "2"), backend.lastHeaders)

        // Explicit builder value clears controller default so subsequent setup does not inherit dirA or dirB.
        controller.setUp("file:///two", autoPlay = true)
        completePreparation()
        assertNull(backend.sources.last().path)
    }

    @Test
    fun directSettersDuringWindowExitDoNotMutateOutgoingActiveView() = withController { controller ->
        val main = shadowOf(Looper.getMainLooper())
        controller.setUp("file:///current", autoPlay = true)
        completePreparation()
        player.leavingWindow(true)
        assertFalse(player.canSetUp())
        controller.setUp("file:///queued", autoPlay = true)
        controller.setLooping(true)
        controller.setOverrideExtension("m3u8")
        assertFalse(player.currentSource().loop)
        assertNull(player.currentSource().extension)

        player.leavingWindow(false)
        main.idleFor(2_100, TimeUnit.MILLISECONDS)
        completePreparation()
        assertEquals(Source("file:///queued", true, false, null, "m3u8"), player.currentSource())
    }

    private fun withController(attach: Boolean = true, block: (GSYPlayerController) -> Unit) {
        val controller = GSYPlayerController()
        try {
            if (attach) controller.attachHost(player)
            block(controller)
        } finally {
            controller.dispose()
        }
    }

    private fun completePreparation() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(GSYVideoView.CURRENT_STATE_PREPAREING, player.currentState)
        player.onPrepared()
    }

    private fun bufferStart() {
        player.onInfo(MediaPlayer.MEDIA_INFO_BUFFERING_START, 0)
    }

    private fun bufferEnd() {
        player.onInfo(MediaPlayer.MEDIA_INFO_BUFFERING_END, 0)
    }

    private inner class TestHost(context: Context) : GSYComposeHostPlayer(context) {
        override fun getGSYVideoManager(): GSYVideoViewBridge = backend

        fun leavingWindow(active: Boolean) {
            mSaveChangeViewTIme = if (active) System.currentTimeMillis() else 0L
        }

        fun currentSource() = Source(mUrl, mLooping, mCache, mCachePath, mOverrideExtension)

        fun enterPlaying() {
            mHadPlay = true
            mHadPrepared = true
            setStateAndUi(GSYVideoView.CURRENT_STATE_PLAYING)
        }

        fun enterPreparing() {
            mHadPlay = false
            mHadPrepared = false
            setStateAndUi(GSYVideoView.CURRENT_STATE_PREPAREING)
        }

        // Rendering and connectivity are independent of the playback state transitions.
        override fun addTextureView() {}
        override fun createNetWorkState() {}
        override fun listenerNetWorkState() {}
    }

    private data class Source(val url: String, val loop: Boolean, val cache: Boolean, val path: File?, val extension: String?)

    private class RecordingManager : GSYVideoBaseManager() {
        var isBackendPlaying = false
        var pauseCalls = 0
        var startCalls = 0
        val seekTargets = mutableListOf<Long>()
        val sources = mutableListOf<Source>()
        var lastHeaders: Map<String, String>? = null
        var durationMs = 0L

        init {
            init()
        }

        override fun isPlaying(): Boolean = isBackendPlaying

        override fun getCurrentPosition(): Long = 2_300L

        override fun getDuration() = durationMs

        override fun prepare(url: String, headers: MutableMap<String, String>?, loop: Boolean,
                             speed: Float, cache: Boolean, path: File?, extension: String?) {
            lastHeaders = headers?.toMap()
            sources += Source(url, loop, cache, path, extension)
        }

        override fun pause() {
            pauseCalls++
            isBackendPlaying = false
        }

        override fun start() {
            startCalls++
            isBackendPlaying = true
        }

        override fun seekTo(time: Long) {
            seekTargets += time
        }
    }
}
