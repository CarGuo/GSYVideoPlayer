package com.shuyu.gsyvideoplayer.ijk;

import android.content.Context;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.DecoderPreference;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.NativePlaybackEngine;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;
import com.shuyu.gsyvideoplayer.proxy.ProxyPlaybackSourceResolver;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;

/** 17.0.0. IJK Java and JNI bindings are confined to this optional engine. */
public final class IjkPlaybackEngine extends NativePlaybackEngine {
    private final File caFile;
    private final DecoderPreference decoder;

    public IjkPlaybackEngine(Context context) {
        this(context, new ProxyPlaybackSourceResolver());
    }

    public IjkPlaybackEngine(Context context, PlaybackSourceResolver resolver) {
        this(context, resolver, null);
    }

    private IjkPlaybackEngine(Context context, PlaybackSourceResolver resolver, File caFile) {
        this(context, resolver, caFile, DecoderPreference.DEFAULT);
    }

    private IjkPlaybackEngine(Context context, PlaybackSourceResolver resolver, File caFile,
                              DecoderPreference decoder) {
        super(context, resolver);
        this.caFile = caFile;
        this.decoder = decoder;
    }

    /** 17.0.0. Apply codec options to the instance before opening the source. */
    public static IjkPlaybackEngine withDecoderPreference(Context context, DecoderPreference preference) {
        if (preference == null) throw new IllegalArgumentException("Missing preference");
        return new IjkPlaybackEngine(context, new ProxyPlaybackSourceResolver(), null, preference);
    }

    /**
     * 17.0.0. Opt in to direct IJK HTTPS with a readable, trusted PEM bundle.
     * Bypass the loopback proxy and its cache: they use a different trust policy.
     */
    public static IjkPlaybackEngine withVerifiedHttps(Context context, File pem) {
        if (pem == null) throw new IllegalArgumentException("Missing trusted PEM");
        return new IjkPlaybackEngine(context, (app, item) -> {
            if (item.offlineOnly || !"https".equals(Uri.parse(item.url).getScheme())) {
                throw new IOException("A direct HTTPS source is required");
            }
            if (!pem.isFile() || !pem.canRead()) throw new IOException("Unreadable trusted PEM");
            return new PlaybackSourceResolver.Source(item.url, item.headers, null);
        }, pem);
    }

    @Override protected Driver createDriver() { return new Ijk(caFile, decoder); }

    // The native retry counter restarts on every read. Limit recovery per decoder,
    // including servers that repeatedly respond with successful but empty ranges.
    static final class HttpRecovery implements IjkMediaPlayer.OnNativeInvokeListener {
        private final AtomicBoolean retry = new AtomicBoolean(true);
        HttpRecovery(Map<String, String> headers) {
            for (String key : headers.keySet()) {
                if ("Range".equalsIgnoreCase(key) || "If-Range".equalsIgnoreCase(key)) retry.set(false);
            }
        }

        @Override public boolean onNativeInvoke(int what, Bundle args) {
            if (what != CTRL_WILL_HTTP_OPEN) return true;
            int attempt = args == null ? -1 : args.getInt(ARG_RETRY_COUNTER, -1);
            return attempt == 0 || (attempt == 1 && retry.compareAndSet(true, false));
        }
    }

    private static final class Ijk implements Driver {
        private final IjkMediaPlayer player = new IjkMediaPlayer();
        private final File caFile;
        private Events events;
        private boolean hasOutput, directNetwork;

        Ijk(File caFile, DecoderPreference preference) {
            this.caFile = caFile;
            if (preference != DecoderPreference.DEFAULT) {
                long enabled = preference == DecoderPreference.PREFER_HARDWARE ? 1 : 0;
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", enabled);
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-hevc", enabled);
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-auto-rotate", enabled);
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-handle-resolution-change", enabled);
            }
        }
        private DescriptorSource local;

        @Override public void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source,
                                      Events events) throws IOException {
            this.events = events;
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            // IJK's TCP speed on a localhost proxy is disk/loopback throughput.
            directNetwork = source.url.equals(item.url) && !source.cacheHit &&
                (source.url.startsWith("http://") || source.url.startsWith("https://")
                || source.url.startsWith("rtsp://") || source.url.startsWith("rtmp://"));
            player.setOnNativeInvokeListener(new HttpRecovery(source.headers));
            if (caFile != null) {
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "tls_verify", 1);
                player.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "ca_file", caFile.getAbsolutePath());
            }
            // A native prepare must never race a pause, focus denial or page switch.
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 0);
            // 17.0.0. IJK's default manual-start path blocks the demux loop until
            // start(), so restoring a paused position never delivers SEEK_COMPLETE.
            // For a bound output, wait at the renderer instead. A standby decoder
            // without an output must not consume the one-shot rendering callback.
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "render-wait-start", hasOutput ? 1 : 0);
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", 1);
            // 17.0.0. Decode from the preceding keyframe to the requested media time.
            player.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "enable-accurate-seek", 1);
            player.setOnBufferingUpdateListener((p, percent) -> events.buffered(percent));
            player.setOnPreparedListener(p -> events.ready());
            player.setOnCompletionListener(p -> events.ended());
            player.setOnSeekCompleteListener(p -> events.seekComplete());
            player.setOnVideoSizeChangedListener((p, w, h, num, den) -> {
                events.aspectRatio(num, den);
                events.videoSize(num > 0 && den > 0 ? Math.round((float) w * num / den) : w, h);
            });
            player.setOnInfoListener((p, what, extra) -> {
                switch (what) {
                    // IJK can notify demux completion before the decoded frame has moved.
                    // Update the paused snapshot, without completing a second queued seek.
                    case IjkMediaPlayer.MEDIA_INFO_MEDIA_ACCURATE_SEEK_COMPLETE:
                    case IjkMediaPlayer.MEDIA_INFO_VIDEO_SEEK_RENDERING_START:
                    case IjkMediaPlayer.MEDIA_INFO_AUDIO_SEEK_RENDERING_START:
                        events.positionChanged();
                        break;
                    case MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START: events.firstFrame(); break;
                    case MediaPlayer.MEDIA_INFO_BUFFERING_START: events.buffering(true); break;
                    case MediaPlayer.MEDIA_INFO_BUFFERING_END: events.buffering(false); break;
                    case MediaPlayer.MEDIA_INFO_NOT_SEEKABLE: events.notSeekable(); break;
                    case MediaPlayer.MEDIA_INFO_METADATA_UPDATE: events.tracksChanged(); break;
                    default: return false;
                }
                return true;
            });
            player.setOnErrorListener((p, what, extra) -> {
                events.error(new IOException("IJK error " + what + " (" + extra + ")"));
                return true;
            });
            player.setLooping(item.looping);
            Uri uri = Uri.parse(source.url);
            if ("content".equals(uri.getScheme()) || "android.resource".equals(uri.getScheme())
                || "assets".equals(uri.getScheme())) {
                local = DescriptorSource.open(app, uri);
                player.setDataSource(local);
            } else {
                player.setDataSource("file".equals(uri.getScheme()) ? uri.getPath() : source.url, source.headers);
            }
            if (events.active()) player.prepareAsync();
        }

        @Override public void surface(Surface value) {
            hasOutput = value != null;
            player.setSurface(value);
        }
        @Override public void volume(float left, float right) { player.setVolume(left, right); }
        @Override public void speed(float value) { player.setSpeed(value); }
        @Override public void start() { player.start(); }
        @Override public void pause() { player.pause(); }
        @Override public void seek(long ms) { player.seekTo(ms); }
        @Override public long position() { return player.getCurrentPosition(); }
        @Override public void sampleMetrics(Events events, long duration) {
            if (directNetwork) events.transferRate(player.getTcpSpeed());
        }
        @Override public long duration() { return player.getDuration(); }
        @Override public boolean playing() { return player.isPlaying(); }

        @Override public void tracks(TrackList result) {
            ITrackInfo[] list = player.getTrackInfo();
            if (list == null) return;
            boolean audio = false, video = false;
            for (int i = 0; i < list.length; i++) {
                ITrackInfo t = list[i];
                if (t == null) continue;
                int nativeType = t.getTrackType();
                int type;
                switch (nativeType) {
                    case ITrackInfo.MEDIA_TRACK_TYPE_AUDIO: type = AUDIO; audio = true; break;
                    case ITrackInfo.MEDIA_TRACK_TYPE_VIDEO: type = VIDEO; video = true; break;
                    case ITrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT:
                    case ITrackInfo.MEDIA_TRACK_TYPE_SUBTITLE: type = TEXT; break;
                    default: continue;
                }
                result.add(i, type, t.getLanguage(), t.getInfoInline(), player.getSelectedTrack(nativeType) == i, true);
            }
            if (audio && !video) events.audioReady();
        }

        @Override public void selectTrack(int index) { player.selectTrack(index); }
        @Override public void release() {
            try {
                if (local != null) local.close();
            } catch (IOException ignored) {
                // Always release JNI resources, even if a provider already disconnected.
            } finally { player.release(); }
        }
    }
}
