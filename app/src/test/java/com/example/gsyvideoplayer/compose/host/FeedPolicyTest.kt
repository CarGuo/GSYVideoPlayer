package com.example.gsyvideoplayer.compose.host

import android.view.Surface
import com.example.gsyvideoplayer.session.hasSelectableAudio
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.core.TrackSelection
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class FeedPolicyTest {
    @Test fun unknownMeteringMustNotGrantSpeculativeTraffic() {
        assertFalse(canPreloadUnmetered(false) { error("no listener") })
        assertFalse(canPreloadUnmetered(false) { false })
        assertFalse(canPreloadUnmetered(true) { null })
        assertFalse(canPreloadUnmetered(true) { throw SecurityException() })
        assertFalse(canPreloadUnmetered(true) { true })
        assertTrue(canPreloadUnmetered(true) { false })
    }

    @Test fun normalizeOnlyTheSchemeBeforeSelectingAnEngine() {
        assertEquals(listOf("https://Host.invalid/Video.MP4?A=b%2Fc+Z", "http://host.invalid/a"),
            parseFeedUrls("HtTPS://Host.invalid/Video.MP4?A=b%2Fc+Z\nHTTP://host.invalid/a"))
        assertEquals(emptyList<String>(), parseFeedUrls("   "))
        assertNull(parseFeedUrls("https://example.invalid/1\nfile:///path"))
        assertNull(parseFeedUrls("https:///bad"))
    }

    @Test fun cacheSettingsMatchTheDraftEngineAndSourceList() {
        val hls = "https://media.invalid/list.m3u8?file=video.mp4"
        val mp4 = "https://media.invalid/Clip.MP4?token=a"
        assertEquals(FeedCache.LOCAL, feedCacheScope(FeedEngine.MEDIA3, emptyList()))
        assertEquals(FeedCache.ALL, feedCacheScope(FeedEngine.MEDIA3, listOf(hls)))
        for (engine in listOf(FeedEngine.SYSTEM, FeedEngine.IJK, FeedEngine.ALI)) {
            assertEquals(FeedCache.ALL, feedCacheScope(engine, listOf(mp4)))
            assertEquals(FeedCache.NONE, feedCacheScope(engine, listOf(hls)))
            assertEquals(FeedCache.PARTIAL, feedCacheScope(engine, listOf(hls, mp4)))
        }
    }

    @Test fun liveModeProtectsEveryBackendEvenWhenCachesAndPreloadingWereEnabled() {
        val address = "https://video.invalid/channel"
        for (engine in FeedEngine.entries) {
            val options = FeedOptions(listOf(address), engine, live = true)
            val live = options.item(0, address)
            assertTrue(live.live)
            assertFalse(live.cache)
            assertFalse(live.looping)
            val vod = options.copy(live = false).item(0, address)
            assertFalse(vod.live)
            assertTrue(vod.cache)
            assertTrue(vod.looping)
            val local = options.copy(urls = emptyList()).item(0, "android.resource://app/1")
            assertFalse(local.live)
            assertFalse(local.cache)
        }
        assertEquals(FeedPreload.LIVE, feedPreloadPolicy(true, 2, true, false, true) { error("unused") })
    }

    @Test fun reportTheActualReasonBeforeProbingTheNetwork() {
        assertEquals(FeedPreload.UNSUPPORTED, feedPreloadPolicy(false, 2, true, false) { error("unused") })
        assertEquals(FeedPreload.SINGLE, feedPreloadPolicy(true, 1, true, false) { error("unused") })
        assertEquals(FeedPreload.OFF, feedPreloadPolicy(true, 2, false, true) { error("unused") })
        assertEquals(FeedPreload.MEMORY, feedPreloadPolicy(true, 2, true, true) { error("unused") })
        assertEquals(FeedPreload.NETWORK, feedPreloadPolicy(true, 2, true, false) { false })
        assertEquals(FeedPreload.ALLOWED, feedPreloadPolicy(true, 2, true, false) { true })
    }

    @Test fun releaseAfterDecoderRejectionDoesNotCrashOrKeepTheFastRate() {
        val engine = DemoEngine()
        val item = PlaybackItem("one", "file:///one")
        val player = PlaybackController(engine)
        try {
            player.setMediaItem(item)
            assertTrue(player.tryFeedSpeed(2f))
            engine.speedSupported = false
            // The worker rejected the command before its callback reached the main thread.
            assertFalse(player.tryFeedSpeed(1f))
            engine.events!!.onSpeedRejected(item, UnsupportedOperationException())
            assertEquals(1f, player.state().speed, 0f)
            assertFalse(player.state().can(PlaybackController.Command.CHANGE_SPEED))
        } finally {
            player.close()
        }
    }

    @Test fun videoOnlyAndUnsupportedTracksDoNotEnableTheAudioDialog() {
        val engine = DemoEngine()
        val player = PlaybackController(engine)
        try {
            player.setMediaItem(PlaybackItem("one", "file:///one"))
            assertTrue(player.state().can(PlaybackController.Command.SELECT_TRACK))
            assertFalse(player.hasSelectableAudio(player.state()))
            engine.audioSupported = true
            assertTrue(player.hasSelectableAudio(player.state()))
        } finally {
            player.close()
        }
    }

    private class DemoEngine : PlaybackEngine, TrackSelection {
        var events: PlaybackEngine.Listener? = null
        var audioSupported = false
        var speedSupported = true
        override fun tracks() = listOf(
            TrackSelection.Track("v", TrackSelection.VIDEO, "", "", true, true),
            TrackSelection.Track("a", TrackSelection.AUDIO, "", "", false, audioSupported)
        )
        override fun select(id: String) = false
        override fun auto(type: Int) = false
        override fun select(item: PlaybackItem, index: Int, playWhenReady: Boolean) { events?.onReady(item) }
        override fun setListener(listener: PlaybackEngine.Listener?) { events = listener }
        override fun supportsSpeed() = speedSupported
        override fun setSpeed(speed: Float) {}
        override fun stop() {}
        override fun setVolume(left: Float, right: Float) {}
        override fun setSurface(surface: Surface?) {}
        override fun setPlayWhenReady(playWhenReady: Boolean) {}
        override fun setMuted(muted: Boolean) {}
        override fun seekTo(positionMs: Long) {}
        override fun getCurrentPosition() = 0L
        override fun getDuration() = 10000L
        override fun isPlaying() = false
        override fun release() {}
    }
}
