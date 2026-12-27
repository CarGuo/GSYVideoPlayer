package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.NativePlaybackEngine;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;

import java.io.IOException;
import java.util.List;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;

/**
 * 17.0.0. A plug-in supplying the public IPlayerManager contract is a driver,
 * never a second scheduler. NativePlaybackEngine owns preparation, attempts,
 * queueing, pause/seek arbitration, thread confinement and asynchronous release.
 */
public final class ManagerPlaybackEngine implements com.shuyu.gsyvideoplayer.core.PlaybackEngine {
    private final Transport transport;

    @Override public void setListener(Listener listener) { transport.setListener(listener); }
    @Override public void setSurface(Surface value) { transport.setSurface(value); }
    @Override public void select(PlaybackItem item, int index, boolean play) { transport.select(item, index, play); }
    @Override public void setPlayWhenReady(boolean value) { transport.setPlayWhenReady(value); }
    @Override public void setMuted(boolean value) { transport.setMuted(value); }
    @Override public void setSpeed(float value) { transport.setSpeed(value); }
    @Override public boolean supportsSpeed() { return transport.supportsSpeed(); }
    @Override public void seekTo(long ms) { transport.seekTo(ms); }
    @Override public long getCurrentPosition() { return transport.getCurrentPosition(); }
    @Override public long getDuration() { return transport.getDuration(); }
    @Override public boolean isPlaying() { return transport.isPlaying(); }
    @Override public boolean isSeekable() { return transport.isSeekable(); }
    @Override public void stop() { transport.stop(); }
    @Override public boolean supportsVolume() { return true; }
    @Override public void setVolume(float left, float right) { transport.setVolume(left,right); }
    @Override public void release() { transport.release(); }
    @Override public <T> T capability(Class<T> type) {
        return type.isInstance(this) ? type.cast(this) : transport.capability(type);
    }
    public IPlayerManager manager() { return transport.manager(); }
    public ICacheManager cache() { return transport.cache(); }
    public BasePlayerManager.WithVolume.Target volumeSnapshot() { return transport.levels.snapshot(); }

    public void restoreVolume(BasePlayerManager.WithVolume.Target target) {
        transport.levels.copyFrom(target);
    }
    public void refreshVolume() { transport.refreshVolume(); }
    public interface Command { void run(IPlayerManager player); }
    public interface Info { void onInfo(int what, int extra); }
    public boolean execute(Command command) { return transport.execute(command); }
    public android.os.Looper owner() { return transport.owner(); }
    public void setSpeedMode(boolean soundTouch, boolean playing) {
        transport.speedMode = new SpeedMode(soundTouch, playing);
    }
    /** A new selection without an explicit audio mode inherits only its own source options. */
    public void clearSpeedMode() { transport.speedMode = null; }

    private static final class SpeedMode {
        final boolean soundTouch, playing;
        SpeedMode(boolean soundTouch, boolean playing) {
            this.soundTouch = soundTouch;
            this.playing = playing;
        }
    }
    public ManagerPlaybackEngine(Context context, Class<? extends IPlayerManager> player,
                                 Class<? extends ICacheManager> cache) {
        this(context, player == null ? PlayerFactory.getPlayManager() : PlayerFactory.create(player),
            cache == null ? CacheFactory.getCacheManager() : CacheFactory.create(cache),
            null, null, null, null, null, null);
    }
    public ManagerPlaybackEngine(Context context, IPlayerManager player, ICacheManager cache,
            GSYModel source, List<VideoOptionModel> options, IPlayerInitSuccessListener onInit,
            ICacheManager.ICacheAvailableListener onCache, Info info, android.os.Looper owner) {
        transport = new Transport(context, player, cache, source, options, onInit, onCache, info, owner);
    }

    private static final class Transport extends NativePlaybackEngine {
        private final Class<? extends IPlayerManager> type;
        private final Class<? extends ICacheManager> cacheType;
        private IPlayerManager firstPlayer;
        private ICacheManager firstCache;
        private final GSYModel initial;
        private final List<VideoOptionModel> options;
        private final IPlayerInitSuccessListener onInit;
        private final ICacheManager.ICacheAvailableListener onCache;
        private final Info info;
        private volatile SpeedMode speedMode;
        private volatile Plugin active;
        private final BasePlayerManager.WithVolume.Target levels = new BasePlayerManager.WithVolume.Target();
        Transport(Context context, IPlayerManager player, ICacheManager cache, GSYModel source,
                List<VideoOptionModel> options, IPlayerInitSuccessListener onInit,
                ICacheManager.ICacheAvailableListener onCache, Info info, android.os.Looper owner) {
            super(context, (app, item) -> new PlaybackSourceResolver.Source(item.url, item.headers, null), ownerFor(player, owner));
            type = player.getClass();
            cacheType = cache == null ? null : cache.getClass();
            firstPlayer = player;
            firstCache = cache;
            initial = source;
            this.options = options;
            this.onInit = onInit;
            this.onCache = onCache;
            this.info = info;
        }

        private static android.os.Looper ownerFor(IPlayerManager player, android.os.Looper owner) {
            if (player == null) throw new IllegalArgumentException("Missing player manager");
            android.os.Looper required = player.requiredLooper();
            return required == null ? owner : required;
        }
        android.os.Looper owner() { return decoderLooper(); }
        void refreshVolume() {
            onCurrentDriver(driver -> {
                if (((Plugin) driver).player instanceof BasePlayerManager.WithVolume) applyOutputGain(driver);
            });
        }
        boolean execute(Command command) {
            Plugin expected = active;
            return expected != null && onCurrentDriver(driver -> {
                if (driver == expected && active == expected) command.run(expected.player);
            });
        }
        public IPlayerManager manager() { Plugin p = active; return p == null ? null : p.player; }
        public ICacheManager cache() { Plugin p = active; return p == null ? null : p.cache; }
        @Override protected Driver createDriver() { return new Plugin(); }

        private final class Plugin implements Driver {
            final IPlayerManager player;
            final ICacheManager cache;
            Plugin() {
                // 17.0.0. Preserve configured subclasses, constructor state and per-session cache identity.
                player = firstPlayer == null ? PlayerFactory.create(type) : firstPlayer;
                cache = firstPlayer != null ? firstCache : cacheType == null ? null : CacheFactory.create(cacheType);
                firstPlayer = null;
                firstCache = null;
            }
            private IMediaPlayer raw;
            private volatile boolean playing;
            private Surface target;
            @Override public void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source,
                                          Events events) throws IOException {
                GSYModel model = initial == null ? new GSYModel(source.url, source.headers, item.looping,
                    1f, item.cache, item.cacheDir, item.overrideExtension) : initial;
                Message message = Message.obtain();
                message.obj = model;
                if (player == null) throw new IOException("No player implementation");
                active = this;
                if (player instanceof BasePlayerManager) {
                    ((BasePlayerManager) player).setPlayerInitSuccessListener(onInit);
                }
                if (cache != null) cache.setCacheAvailableListener((file, url, p) -> {
                    if (events.active() && onCache != null) onCache.onCacheAvailable(file, url, p);
                });
                // 17.0.0. Bind before the app receives a player. A muted initialization
                // callback must never emit audio, even while the source is being opened.
                if (player instanceof BasePlayerManager.WithVolume) {
                    BasePlayerManager.WithVolume mixer = (BasePlayerManager.WithVolume) player;
                    applyOutputGain(this);
                    mixer.bindVolume(levels, false, false);
                }
                // 17.0.0. Capture an explicit mode before opening the audio output.
                // No request means preserve the model, caller options and backend default.
                SpeedMode initialMode = speedMode;
                if (initialMode != null) model.setSoundTouch(initialMode.soundTouch);
                player.initVideoPlayer(app, message, options, cache);
                raw = player.getMediaPlayer();
                if (raw == null) throw new IOException("Missing player instance");
                if (player instanceof PlaybackStartGuard) {
                    ((PlaybackStartGuard) player).bindStartPermission(() -> events.active() && playing);
                }
                raw.setOnPreparedListener(mp -> {
                    events.ready();
                    events.videoSize(mp.getVideoWidth(), mp.getVideoHeight());
                });
                raw.setOnCompletionListener(mp -> events.ended());
                raw.setOnVideoSizeChangedListener((mp,w,h,sn,sd) -> {
                    events.aspectRatio(sn, sd);
                    events.videoSize(w, h);
                });
                raw.setOnSeekCompleteListener(mp -> events.seekComplete());
                raw.setOnBufferingUpdateListener((mp, percent) -> {
                    events.buffered(percent);
                    if (events.active() && onCache != null) onCache.onCacheAvailable(null, source.url, percent);
                });
                raw.setOnInfoListener((mp,what,extra) -> {
                    // 17.0.0. Settle a pending seek even when the device will never
                    // acknowledge it. Preserve the host's original info notification.
                    if (what == android.media.MediaPlayer.MEDIA_INFO_NOT_SEEKABLE) events.notSeekable();
                    if (what == IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) events.firstFrame();
                    else if (what == IMediaPlayer.MEDIA_INFO_BUFFERING_START) events.buffering(true);
                    else if (what == IMediaPlayer.MEDIA_INFO_BUFFERING_END) events.buffering(false);
                    else if (events.active() && info != null) info.onInfo(what, extra);
                    else return false;
                    return true;
                });
                raw.setOnErrorListener((mp,what,extra) -> {
                    events.error(new PlayerFailure(what, extra));
                    return true;
                });
                if (target != null) surface(target);
                if (events.active()) raw.prepareAsync();
            }
            @Override public void surface(Surface target) {
                this.target = target;
                if (raw == null) return;
                Message message = Message.obtain();
                message.obj = target;
                player.showDisplay(message);
            }
            @Override public void outputGain(boolean muted, float left, float right) {
                if (player instanceof BasePlayerManager.WithVolume) {
                    ((BasePlayerManager.WithVolume) player).setOutputGain(muted, left, right);
                } else {
                    Driver.super.outputGain(muted, left, right);
                }
            }
            @Override public void volume(float left, float right) { player.setVolume(left, right); }
            private float appliedRate = 1f;
            @Override public void speed(float rate) {
                SpeedMode mode = speedMode;
                if (mode == null) {
                    // Automatic 1x at ready is not a user request. A late engine switch
                    // can strand the initial PCM below AudioTrack's start threshold.
                    if (rate != appliedRate) player.setPlaybackRate(rate);
                } else if (mode.playing) player.setSpeedPlaying(rate, mode.soundTouch);
                else player.setSpeed(rate, mode.soundTouch);
                appliedRate = rate;
            }
            @Override public void start() { playing = true; player.start(); }
            @Override public void pause() { playing = false; player.pause(); }
            @Override public void seek(long ms) { player.seekTo(ms); }
            @Override public long position() { return player.getCurrentPosition(); }
            @Override public long duration() { return player.getDuration(); }
            @Override public boolean playing() { return player.isActuallyPlaying(); }
            @Override public void sampleMetrics(Events events, long duration) {
                events.buffered(player.getBufferedPercentage());
                events.transferRate(player.getNetSpeed());
                events.aspectRatio(player.getVideoSarNum(), player.getVideoSarDen());
            }
            @Override public void tracks(TrackList result) {
                if (!(raw instanceof tv.danmaku.ijk.media.player.IjkMediaPlayer)) return;
                tv.danmaku.ijk.media.player.IjkMediaPlayer ijk = (tv.danmaku.ijk.media.player.IjkMediaPlayer) raw;
                ITrackInfo[] tracks = ijk.getTrackInfo();
                if (tracks == null) return;
                for (int i = 0; i < tracks.length; i++) {
                    int t = tracks[i].getTrackType();
                    if (t == ITrackInfo.MEDIA_TRACK_TYPE_AUDIO || t == ITrackInfo.MEDIA_TRACK_TYPE_VIDEO) {
                        result.add(i, t == ITrackInfo.MEDIA_TRACK_TYPE_AUDIO ? AUDIO : VIDEO,
                            tracks[i].getLanguage(), tracks[i].getInfoInline(), ijk.getSelectedTrack(t) == i, true);
                    }
                }
            }
            @Override public void selectTrack(int index) {
                ((tv.danmaku.ijk.media.player.IjkMediaPlayer) raw).selectTrack(index);
            }
            @Override public void release() {
                if (active == this) active = null;
                try {
                    try {
                        if (player instanceof BasePlayerManager.WithVolume) {
                            ((BasePlayerManager.WithVolume) player).detachVolume();
                        }
                    } finally {
                        if (player != null) player.release();
                    }
                }
                finally { if (cache != null) cache.release(); }
            }
        }
    }
    public static final class PlayerFailure extends IOException implements CodedFailure {
        @Override public int what() { return what; }
        @Override public int extra() { return extra; }
        public final int what, extra;
        PlayerFailure(int what, int extra) {
            super("Player error " + what + "/" + extra);
            this.what = what;
            this.extra = extra;
        }
    }
}
