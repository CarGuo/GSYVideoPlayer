package com.example.gsyvideoplayer.session.media

import com.example.gsyvideoplayer.session.Engine
import com.shuyu.gsyvideoplayer.core.DecoderPreference
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 17.0.0. File parsing and capability gating are independent of vendor licenses or decoder setup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class, manifest = Config.NONE)
class MediaSupportTest {
    @Test fun networkEntryPreservesSignedQueryAndProtectsLivePlayback() {
        val url = "https://Host.invalid/Clip.MP4?token=X%2Fz+AB==&n=3"
        val source = requireNotNull(MediaSource.online("  " + url.replaceFirst("https", "HTTPS"), false))
        assertEquals(url, source.url)
        assertTrue(source.item(true).cache)
        for (input in listOf("https:///no-host", "file:///clip.mp4", "content://media/movie", "https://example.invalid/a b")) {
            assertNull(MediaSource.online(input, false))
        }
        for (input in listOf(url, "rtsp://media.invalid/live", "https://media.invalid/channel.m3u8")) {
            val live = requireNotNull(MediaSource.online(input, true)).item(cache = true)
            assertTrue(live.live)
            assertFalse(live.cache)
            for (engine in Engine.entries) assertFalse(engine.createStore().supports(live))
        }
        assertTrue(requireNotNull(MediaSource.online("rtmp://media.invalid/live", false)).live)
    }

    @Test fun offerAdaptiveOfflineOnlyToAnEngineThatCanVerifyItsSegments() {
        val hls = PlaybackItem("hls", "https://example.invalid/vod.m3u8")
        val mp4 = PlaybackItem("mp4", "https://example.invalid/movie.mp4")
        for (engine in Engine.entries) {
            val store = engine.createStore()
            assertTrue(store.supports(mp4))
            assertEquals(engine == Engine.MEDIA3, store.supports(hls))
        }
        assertThrows(IllegalStateException::class.java) {
            Engine.SYSTEM.decoderFactory(DecoderPreference.PREFER_SOFTWARE)
        }
    }

    @Test fun webVttAndSubRipRespectStartEndGapsAndBackwardSeek() {
        val vtt = "\uFEFFWEBVTT\n\n00:00:01.000 --> 00:00:02.000\n一\n\n00:00:03.000 --> 00:00:04.000\nTwo\n"
        val srt = "1\n00:00:01,000 --> 00:00:02,000\n一\n\n2\n00:00:03,000 --> 00:00:04,000\nTwo\n"
        for (source in listOf(vtt, srt)) {
            val captions = CaptionTrack.read(source.byteInputStream())
            assertTrue(captions.at(999).isEmpty())
            assertEquals("一", captions.at(1000).single().text.toString())
            assertTrue(captions.at(2000).isEmpty())
            assertTrue(captions.at(2999).isEmpty())
            assertEquals("Two", captions.at(3999).single().text.toString())
            assertTrue(captions.at(4000).isEmpty())
            assertEquals("一", captions.at(1999).single().text.toString())
        }
    }

    @Test fun simultaneousAndNestedCuesSurviveExpiryAndBackwardSeek() {
        val captions = CaptionTrack.read("""WEBVTT

00:00:00.000 --> 00:00:06.000
长句

00:00:00.000 --> 00:00:03.000
English

00:00:01.000 --> 00:00:02.000
短句

""".byteInputStream())
        fun at(ms: Long) = captions.at(ms).map { it.text.toString() }
        assertEquals(listOf("长句", "English"), at(0))
        assertEquals(listOf("长句", "English", "短句"), at(1500))
        assertEquals(listOf("长句"), at(3000))
        assertTrue(at(6000).isEmpty())
        assertEquals(listOf("长句", "English"), at(2000))
    }

    @Test fun badOrOversizedSubtitleDoesNotInstallAnEmptyTrack() {
        for (data in listOf(ByteArray(0), "WEBVTT\n\ninvalid\n".toByteArray(), ByteArray(2 * 1024 * 1024 + 1))) {
            assertThrows(IllegalArgumentException::class.java) { CaptionTrack.read(data.inputStream()) }
        }
    }
}
