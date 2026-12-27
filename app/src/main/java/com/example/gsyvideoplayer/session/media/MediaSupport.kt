package com.example.gsyvideoplayer.session.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.subrip.SubripParser
import androidx.media3.extractor.text.webvtt.WebvttParser
import com.example.gsyvideoplayer.R
import com.example.gsyvideoplayer.session.Engine
import com.shuyu.gsyvideoplayer.ali.AliPlaybackEngine
import com.shuyu.gsyvideoplayer.core.DecoderPreference
import com.shuyu.gsyvideoplayer.core.OfflineMediaStore
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine
import com.shuyu.gsyvideoplayer.media3.Media3Engine
import com.shuyu.gsyvideoplayer.media3.Media3OfflineStore
import com.shuyu.gsyvideoplayer.proxy.ProxyOfflineStore
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** 17.0.0. Only the composition root knows which backend supplies a feature. */
internal fun Engine.createStore(): OfflineMediaStore =
    if (this == Engine.MEDIA3) Media3OfflineStore() else ProxyOfflineStore()

internal fun Engine.decoderFactory(preference: DecoderPreference): PlaybackEngine.Factory {
    if (preference == DecoderPreference.DEFAULT && this != Engine.ALI) return factory
    return when (this) {
        Engine.MEDIA3 -> PlaybackEngine.Factory { Media3Engine.withDecoderPreference(it, preference) }
        Engine.IJK -> PlaybackEngine.Factory { IjkPlaybackEngine.withDecoderPreference(it, preference) }
        Engine.ALI -> PlaybackEngine.Factory { AliPlaybackEngine.withPickedFiles(it, preference) }
        Engine.SYSTEM -> error("Platform MediaPlayer controls decoder selection")
    }
}

internal data class MediaSource(val url: String, val title: Int, val live: Boolean = false) {
    fun item(cache: Boolean, offline: Boolean = false): PlaybackItem =
        PlaybackItem.Builder("demo", url).live(live).cache(cache && !live)
            .offlineOnly(offline).build()

    companion object {
        fun online(value: String, live: Boolean): MediaSource? {
            val raw = value.trim()
            if (raw.any { it.isWhitespace() || it.isISOControl() }) return null
            val uri = Uri.parse(raw).normalizeScheme()
            if (uri.host.isNullOrBlank() || uri.scheme !in listOf("http", "https", "rtsp", "rtmp")) return null
            return MediaSource(uri.toString(), R.string.media_url, live || uri.scheme == "rtmp")
        }
    }
}

/**
 * Local UTF-8 SRT or WebVTT. These parsing utilities work with any playback
 * clock. Rendered cues never depend on an ExoPlayer instance or its listeners.
 */
internal class CaptionTrack private constructor(private val cues: List<Window>) {
    private data class Window(val start: Long, val end: Long, val text: List<Cue>)

    fun at(positionMs: Long): List<Cue> {
        val us = positionMs * 1000L
        val index = cues.binarySearchBy(us) { it.start }.let { if (it >= 0) it else -it - 2 }
        val window = cues.getOrNull(index) ?: return emptyList()
        return if (us < window.end) window.text else emptyList()
    }

    companion object {
        fun read(input: InputStream): CaptionTrack {
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                require(out.size() + n <= 2 * 1024 * 1024) { "Caption file too large" }
                out.write(chunk, 0, n)
            }
            val bytes = out.toByteArray()
            val header = String(bytes, 0, minOf(10, bytes.size), Charsets.UTF_8).removePrefix("\uFEFF")
            val parser: SubtitleParser = if (header.startsWith("WEBVTT")) WebvttParser() else SubripParser()
            val windows = mutableListOf<Window>()
            parser.parse(bytes, SubtitleParser.OutputOptions.allCues()) { part ->
                if (part.startTimeUs != C.TIME_UNSET && part.cues.isNotEmpty()) {
                    val end = if (part.endTimeUs == C.TIME_UNSET) Long.MAX_VALUE else part.endTimeUs
                    if (end > part.startTimeUs) windows.add(Window(part.startTimeUs, end, part.cues))
                }
            }
            require(windows.isNotEmpty()) { "Missing subtitle cues" }
            return CaptionTrack(windows.sortedBy { it.start })
        }
    }
}
