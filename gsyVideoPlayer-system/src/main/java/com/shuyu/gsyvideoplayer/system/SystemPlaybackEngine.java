package com.shuyu.gsyvideoplayer.system;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.DecoderFailure;
import com.shuyu.gsyvideoplayer.core.engine.NativePlaybackEngine;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;
import com.shuyu.gsyvideoplayer.proxy.ProxyPlaybackSourceResolver;

import java.io.IOException;

/** 17.0.0. Direct platform backend. Audio focus and surface ownership stay with the caller. */
public final class SystemPlaybackEngine extends NativePlaybackEngine {
    public SystemPlaybackEngine(Context context) {
        this(context, new ProxyPlaybackSourceResolver());
    }

    public SystemPlaybackEngine(Context context, PlaybackSourceResolver resolver) {
        super(context, resolver);
    }

    @Override protected Driver createDriver() { return new Platform(); }

    private static final class Platform implements Driver {
        private final MediaPlayer player = new MediaPlayer();
        private boolean ready, started;
        private float requestedSpeed = 1, appliedSpeed = 1;
        private Events events;

        @Override public void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source,
                                      Events events) throws IOException {
            this.events = events;
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            player.setOnBufferingUpdateListener((p, percent) -> events.buffered(percent));
            player.setOnPreparedListener(p -> {
                ready = true;
                events.ready();
                events.videoSize(p.getVideoWidth(), p.getVideoHeight());
            });
            player.setOnCompletionListener(p -> {
                started = false;
                events.ended();
            });
            player.setOnSeekCompleteListener(p -> {
                preservePause();
                events.seekComplete();
            });
            player.setOnVideoSizeChangedListener((p, width, height) -> events.videoSize(width, height));
            player.setOnInfoListener((p, what, extra) -> {
                switch (what) {
                    case MediaPlayer.MEDIA_INFO_BUFFERING_START: events.buffering(true); break;
                    case MediaPlayer.MEDIA_INFO_BUFFERING_END: events.buffering(false); break;
                    case MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START: events.firstFrame(); break;
                    case MediaPlayer.MEDIA_INFO_NOT_SEEKABLE: events.notSeekable(); break;
                    case MediaPlayer.MEDIA_INFO_METADATA_UPDATE: events.tracksChanged(); break;
                    default: return false;
                }
                return true;
            });
            player.setOnErrorListener((p, what, extra) -> {
                // 17.0.0. A rejected operation is not a terminal decoder error.
                IOException failure = new DecoderFailure("MediaPlayer", what, extra, null);
                if (what == 38 || what == -38) events.seekRejected(failure);
                else events.error(failure);
                return true;
            });
            player.setDataSource(app, Uri.parse(source.url), source.headers);
            player.setLooping(item.looping);
            if (events.active()) player.prepareAsync();
        }

        // 17.0.0. Prepare without a borrowed window so destruction cannot
        // require an undefined setSurface call in the Preparing state.
        @Override public boolean bindBeforePrepare() { return false; }

        @Override public boolean anchorVideoHandoff() {
            return Build.VERSION.SDK_INT >= 26 && player.getVideoWidth() > 0;
        }

        @Override public void surface(Surface value) {
            player.setSurface(value);
            preservePause();
        }

        private void preservePause() {
            // 17.0.0. Surface handoff or seek must never override the playback intent.
            if (ready && !started && player.isPlaying()) player.pause();
        }

        @Override public void volume(float left, float right) { player.setVolume(left, right); }

        @Override public void speed(float value) {
            requestedSpeed = value;
            // Nonzero PlaybackParams can resume an idle or paused player.
            if (started && appliedSpeed != value) {
                try {
                    player.setPlaybackParams(new PlaybackParams().setSpeed(value));
                    appliedSpeed = value;
                } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException rejected) {
                    requestedSpeed = 1f;
                    if (appliedSpeed != 1f) {
                        player.setPlaybackParams(new PlaybackParams().setSpeed(1f));
                        appliedSpeed = 1f;
                    }
                    events.speedRejected(rejected);
                }
            }
        }

        @Override public void start() {
            player.start();
            started = true;
            speed(requestedSpeed);
        }

        @Override public void pause() {
            if (started) player.pause();
            started = false;
        }

        @Override public void seek(long ms) {
            // 17.0.0. A paused scrub into a long GOP must not jump to its first keyframe.
            if (Build.VERSION.SDK_INT >= 26) player.seekTo(ms, MediaPlayer.SEEK_CLOSEST);
            else if (ms <= Integer.MAX_VALUE) player.seekTo((int) ms);
            else throw new IllegalArgumentException("Position exceeds the platform range");
        }

        @Override public long position() { return player.getCurrentPosition(); }
        @Override public long duration() { return player.getDuration(); }
        @Override public boolean playing() { return player.isPlaying(); }

        @Override public void tracks(TrackList result) {
            MediaPlayer.TrackInfo[] list = player.getTrackInfo();
            if (list == null) return;
            boolean audio = false, video = false;
            for (int i = 0; i < list.length; i++) {
                MediaPlayer.TrackInfo t = list[i];
                if (t == null) continue;
                int nativeType = t.getTrackType();
                int type;
                switch (nativeType) {
                    case MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO: type = AUDIO; audio = true; break;
                    case MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO: type = VIDEO; video = true; break;
                    case MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT:
                    case MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE: type = TEXT; break;
                    default: continue;
                }
                result.add(i, type, t.getLanguage(), null, player.getSelectedTrack(nativeType) == i, type != VIDEO);
            }
            if (audio && !video) events.audioReady();
        }

        @Override public void selectTrack(int index) { player.selectTrack(index); }
        @Override public void release() { player.release(); }
    }
}
