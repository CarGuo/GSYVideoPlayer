package com.shuyu.gsyvideoplayer.ali;

import android.content.Context;
import android.view.Surface;

import com.aliyun.player.AliPlayer;
import com.aliyun.player.AliPlayerFactory;
import com.aliyun.player.IPlayer;
import com.aliyun.player.bean.ErrorCode;
import com.aliyun.player.bean.ErrorInfo;
import com.aliyun.player.bean.InfoCode;
import com.aliyun.player.nativeclass.MediaInfo;
import com.aliyun.player.nativeclass.PlayerConfig;
import com.aliyun.player.nativeclass.TrackInfo;
import com.aliyun.player.source.UrlSource;
import com.shuyu.gsyvideoplayer.core.DecoderPreference;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.NativePlaybackEngine;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;

import java.io.IOException;
import java.util.Map;

/** 17.0.0. One AliPlayer instance per request, without an intermediate IJK player. */
public final class AliPlaybackEngine extends NativePlaybackEngine {
    /** 17.0.0. Configure one decoder on its worker, before data source binding. */
    public interface Configuration {
        void configure(AliPlayer player, UrlSource source);
    }
    private final Configuration configuration;
    private final Context app;
    private final DecoderPreference decoder;

    public AliPlaybackEngine(Context context) {
        this(context, AliSourceResolver.defaults());
    }

    public AliPlaybackEngine(Context context, PlaybackSourceResolver resolver) {
        this(context, resolver, DecoderPreference.DEFAULT);
    }

    private AliPlaybackEngine(Context context, PlaybackSourceResolver resolver, DecoderPreference preference) {
        this(context, resolver, preference, null);
    }

    public static AliPlaybackEngine configured(Context context, Configuration configuration) {
        return new AliPlaybackEngine(context, AliSourceResolver.defaults(), DecoderPreference.DEFAULT, configuration);
    }

    /** 17.0.0. Configured hosts accepting content URIs explicitly opt in to staging. */
    public static AliPlaybackEngine configuredWithPickedFiles(Context context, Configuration configuration) {
        return new AliPlaybackEngine(context, AliSourceResolver.defaults(), DecoderPreference.DEFAULT,
            configuration, true);
    }

    private AliPlaybackEngine(Context context, PlaybackSourceResolver resolver, DecoderPreference preference,
                              Configuration configuration) {
        this(context, resolver, preference, configuration, false);
    }

    /** 17.0.0. Only hosts explicitly accepting a staged copy of a picked file
     * should opt in. Never stage arbitrary provider URLs in the default engine. */
    public static AliPlaybackEngine withPickedFiles(Context context, DecoderPreference preference) {
        if (preference == null) throw new IllegalArgumentException("Missing preference");
        return new AliPlaybackEngine(context, AliSourceResolver.defaults(), preference, null, true);
    }

    private AliPlaybackEngine(Context context, PlaybackSourceResolver resolver, DecoderPreference preference,
                              Configuration configuration, boolean stageContent) {
        super(context, new AliSourceResolver(resolver, stageContent));
        this.configuration = configuration;
        app = context.getApplicationContext();
        decoder = preference;
    }

    /** 17.0.0. Keep the hardware preference scoped to this decoder, including retries. */
    public static AliPlaybackEngine withDecoderPreference(Context context, DecoderPreference preference) {
        if (preference == null) throw new IllegalArgumentException("Missing preference");
        return new AliPlaybackEngine(context, AliSourceResolver.defaults(), preference);
    }

    @Override protected Driver createDriver() { return new Ali(AliPlayerFactory.createAliPlayer(app), decoder); }
    @Override protected boolean supportsAuto(int type) { return type == VIDEO; }

    private volatile Boolean loopOverride;

    public void setLooping(boolean enabled) {
        loopOverride = enabled;
        onCurrentDriver(driver -> ((Ali) driver).player.setLoop(enabled));
    }

    private final class Ali implements Driver {
        private final AliPlayer player;
        private volatile boolean started;
        private Events events;

        private final DecoderPreference decoder;
        Ali(AliPlayer player, DecoderPreference decoder) {
            this.player = player;
            this.decoder = decoder;
        }

        @Override public void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source,
                                      Events events) throws IOException {
            this.events = events;
            player.setAutoPlay(false);
            if (decoder != DecoderPreference.DEFAULT) {
                player.enableHardwareDecoder(decoder == DecoderPreference.PREFER_HARDWARE);
            }
            Boolean loop = loopOverride;
            player.setLoop(loop == null ? item.looping : loop);
            // A local proxy or cache file does not measure WAN throughput.
            if (source.url.equals(item.url) && !source.cacheHit) {
                player.setOnInfoListener(info -> {
                    if (info != null && info.getCode() == InfoCode.CurrentDownloadSpeed) {
                        events.transferRate(info.getExtraValue() / 8L);
                    }
                });
            }
            player.setOnPreparedListener(events::ready);
            player.setOnCompletionListener(events::ended);
            player.setOnRenderingStartListener(events::firstFrame);
            player.setOnVideoSizeChangedListener(events::videoSize);
            player.setOnStateChangedListener(state -> started = state == IPlayer.started);
            player.setOnSeekCompleteListener(events::seekComplete);
            player.setOnErrorListener(error -> {
                ErrorCode code = error == null ? null : error.getCode();
                events.error(new AliPlaybackException(code == null ? -1 : code.getValue()));
            });
            player.setOnLoadingStatusListener(new IPlayer.OnLoadingStatusListener() {
                @Override public void onLoadingBegin() { events.buffering(true); }
                @Override public void onLoadingProgress(int percent, float speed) {}
                @Override public void onLoadingEnd() { events.buffering(false); }
            });
            player.setOnTrackReadyListener(info -> events.tracksChanged());
            player.setOnTrackChangedListener(new IPlayer.OnTrackChangedListener() {
                @Override public void onChangedSuccess(TrackInfo info) { events.tracksChanged(); }
                @Override public void onChangedFail(TrackInfo info, ErrorInfo reason) { events.tracksChanged(); }
            });
            if (!source.headers.isEmpty()) {
                PlayerConfig config = player.getConfig();
                if (config == null) throw new IOException("AliPlayer cannot apply request headers");
                String[] headers = new String[source.headers.size()];
                int i = 0;
                for (Map.Entry<String, String> h : source.headers.entrySet()) {
                    headers[i++] = h.getKey() + ":" + h.getValue();
                }
                config.setCustomHeaders(headers);
                player.setConfig(config);
            }
            UrlSource url = new UrlSource();
            url.setUri(source.url);
            if (configuration != null) configuration.configure(player, url);
            player.setDataSource(url);
            if (events.active()) player.prepare();
        }

        @Override public void surface(Surface value) { player.setSurface(value); }
        @Override public void volume(float left, float right) { player.setVolume((left + right) / 2f); }
        @Override public void speed(float value) { player.setSpeed(value); }
        @Override public void start() { player.start(); }
        @Override public void pause() { player.pause(); }
        @Override public void seek(long ms) { player.seekTo(ms, IPlayer.SeekMode.Accurate); }
        @Override public long position() { return player.getCurrentPosition(); }
        @Override public void sampleMetrics(Events events, long duration) {
            long ms = player.getBufferedPosition();
            events.buffered(duration <= 0 || ms < 0 ? -1 : (int) Math.min(100, ms * 100d / duration));
        }
        @Override public long duration() { return player.getDuration(); }
        @Override public boolean playing() { return started; }

        @Override public void tracks(TrackList result) {
            MediaInfo info = player.getMediaInfo();
            if (info == null || info.getTrackInfos() == null) return;
            boolean audio = false, video = false;
            for (TrackInfo track : info.getTrackInfos()) {
                if (track == null || track.getType() == null) continue;
                int type;
                String language = null;
                switch (track.getType()) {
                    case TYPE_AUDIO: type = AUDIO; audio = true; language = track.getAudioLang(); break;
                    case TYPE_SUBTITLE: type = TEXT; language = track.getSubtitleLang(); break;
                    case TYPE_VIDEO: case TYPE_VOD: type = VIDEO; video = true; break;
                    default: continue;
                }
                TrackInfo current = player.currentTrack(track.getType());
                result.add(track.getIndex(), type, language, track.getDescription(),
                    current != null && current.getIndex() == track.getIndex(), true);
            }
            if (audio && !video) events.audioReady();
        }

        @Override public void selectTrack(int index) { player.selectTrack(index); }
        @Override public void automatic(int type) { player.selectTrack(TrackInfo.AUTO_SELECT_INDEX); }
        @Override public void release() { player.release(); }
    }
}
