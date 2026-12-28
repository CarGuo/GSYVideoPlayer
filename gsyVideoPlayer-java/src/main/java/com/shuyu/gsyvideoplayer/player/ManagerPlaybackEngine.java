package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.cache.CachePreparation;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.VideoDecoderInfo;
import com.shuyu.gsyvideoplayer.core.engine.NativePlaybackEngine;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import tv.danmaku.ijk.media.player.MediaInfo;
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
    @Override public void whenOutputDetached(Surface previous, Runnable onDetached) {
        transport.whenOutputDetached(previous, onDetached);
    }
    @Override public void select(PlaybackItem item, int index, boolean play) {
        transport.choose(item, index, play, false);
    }
    @Override public void selectStandby(PlaybackItem item, int index) {
        transport.choose(item, index, false, true);
    }
    @Override public void setPlayWhenReady(boolean value) {
        transport.setPlayWhenReady(value);
        transport.requested = value;
    }
    @Override public void setMuted(boolean value) { transport.setMuted(value); }
    @Override public void setSpeed(float value) { transport.setSpeed(value); }
    @Override public boolean supportsSpeed() { return transport.supportsSpeed(); }
    @Override public void seekTo(long ms) {
        transport.seekTo(ms);
        transport.seekTarget = ms;
    }
    @Override public long getCurrentPosition() { return transport.getCurrentPosition(); }
    @Override public long getDuration() { return transport.getDuration(); }
    @Override public boolean isPlaying() { return transport.isPlaying(); }
    @Override public boolean isSeekable() { return transport.isSeekable(); }
    @Override public void stop() { transport.stop(); transport.cancelPending(); }
    @Override public boolean supportsVolume() { return true; }
    @Override public void setVolume(float left, float right) { transport.setVolume(left,right); }
    @Override public void release() { transport.release(); transport.cancelPending(); }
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

    /** 17.0.0. Keep the original manager's overridable factories for every retry and row. */
    public interface Providers {
        IPlayerManager player();
        ICacheManager cache();
        default void attached(IPlayerManager player, ICacheManager cache) {}
        default void operationRejected(int what, int extra) {}
    }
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
        this(context, new Providers() {
            final Class<? extends IPlayerManager> selected = player == null ? PlayerFactory.getManagerClass() : player;
            final Class<? extends ICacheManager> caching = cache == null ? CacheFactory.getManagerClass() : cache;
            @Override public IPlayerManager player() { return PlayerFactory.create(selected); }
            @Override public ICacheManager cache() { return CacheFactory.create(caching); }
        });
    }
    private ManagerPlaybackEngine(Context context, Providers providers) {
        this(context, providers.player(), providers.cache(), null, null, null, null, null, null, providers);
    }
    public ManagerPlaybackEngine(Context context, IPlayerManager player, ICacheManager cache,
            GSYModel source, List<VideoOptionModel> options, IPlayerInitSuccessListener onInit,
            ICacheManager.ICacheAvailableListener onCache, Info info, android.os.Looper owner) {
        this(context, player, cache, source, options, onInit, onCache, info, owner, new Providers() {
            @Override public IPlayerManager player() { return player; }
            @Override public ICacheManager cache() { return cache; }
        });
    }
    public ManagerPlaybackEngine(Context context, IPlayerManager player, ICacheManager cache,
            GSYModel source, List<VideoOptionModel> options, IPlayerInitSuccessListener onInit,
            ICacheManager.ICacheAvailableListener onCache, Info info, Looper owner, Providers providers) {
        transport = new Transport(context, player, cache, source, options, onInit, onCache, info, owner, providers);
    }

    private static final class Transport extends NativePlaybackEngine implements VideoDecoderInfo {
        @Override public String getVideoDecoderName() { return selectedVideoDecoder(); }

        private final Providers providers;
        private Request first, pending;
        private PlaybackItem initialItem;
        private final Handler main = new Handler(Looper.getMainLooper());
        private boolean requested;
        private int selectedIndex;
        private volatile long seekTarget = -1;
        private GSYModel softwareRetry;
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
                ICacheManager.ICacheAvailableListener onCache, Info info, Looper owner, Providers providers) {
            this(context, new Request(player, cache, source), options, onInit, onCache, info, owner, providers);
        }
        private Transport(Context context, Request first, List<VideoOptionModel> options,
                IPlayerInitSuccessListener onInit, ICacheManager.ICacheAvailableListener onCache,
                Info info, Looper owner, Providers providers) {
            super(context, first, ownerFor(first.player, owner));
            this.providers = providers;
            this.first = first;
            initial = first.model;
            this.options = options;
            this.onInit = onInit;
            this.onCache = onCache;
            this.info = info;
        }

        private static android.os.Looper ownerFor(IPlayerManager player, android.os.Looper owner) {
            if (player == null) throw new IllegalArgumentException("Missing player manager");
            android.os.Looper required = player.requiredLooper();
            if (required != null) return required;
            if (owner != null) return owner;
            // Preserve v15/16 main-thread callbacks for custom plug-ins. The two built-in
            // native managers can safely use their own decoder thread.
            return player.getClass() == IjkPlayerManager.class || player.getClass() == SystemPlayerManager.class
                ? null : Looper.getMainLooper();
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
        void choose(PlaybackItem item, int index, boolean play, boolean standby) {
            selectedIndex = index;
            requested = play;
            seekTarget = -1;
            if (standby) selectStandby(item, index);
            else select(item, index, play);
        }
        @Override protected PlaybackSourceResolver resolverFor(PlaybackItem item) {
            // 17.0.0. Snapshot factory choices and codec flags on the caller's Looper.
            cancelPending();
            if (first != null) initialItem = item;
            IPlayerManager player = first != null ? first.player : providers.player();
            ICacheManager cache = first != null ? first.cache : providers.cache();
            first = null;
            if (player == null) throw new IllegalStateException("No player implementation");
            // A different item can have the same URL and different account headers.
            GSYModel model = softwareRetry != null ? softwareRetry : item == initialItem ? initial : null;
            softwareRetry = null;
            if (model == null || (model.getVideoBufferedInputStream() == null && !item.url.equals(model.getUrl()))) {
                model = new GSYModel(item.url, item.headers, item.looping, 1f, item.cache && !item.live,
                    item.cacheDir, item.overrideExtension);
                model.setMediaCodecOptions(GSYVideoType.isMediaCodec(), GSYVideoType.isSmartMediaCodec());
            }
            providers.attached(player, cache);
            pending = new Request(player, cache, model);
            return pending;
        }

        void cancelPending() {
            Request old = pending;
            pending = null;
            if (old != null && old.cache instanceof CachePreparation && !old.transferred) old.close();
        }

        // Each attempt owns its own preparation and lease. A cancelled resolver may finish
        // after the next selection has started. It can only close its own cache.
        private static final class Request implements PlaybackSourceResolver {
            final IPlayerManager player;
            final ICacheManager cache;
            final GSYModel model;
            private final AtomicBoolean closed = new AtomicBoolean();
            private volatile boolean transferred;
            Request(IPlayerManager player, ICacheManager cache, GSYModel model) {
                this.player = player;
                this.cache = cache;
                this.model = model;
            }
            void close() {
                if (cache == null || !closed.compareAndSet(false, true)) return;
                try { cache.release(); }
                catch (RuntimeException | LinkageError error) {
                    android.util.Log.w("GSY", "Cache release failed: " + error.getClass().getSimpleName());
                }
            }
            @Override public Source resolve(Context app, PlaybackItem item) throws IOException {
                try {
                    if (closed.get()) throw new InterruptedIOException("Cancelled cache preparation");
                    String url = model.getUrl();
                    if (model.isCache() && cache instanceof CachePreparation && url != null
                            && (url.regionMatches(true, 0, "http://", 0, 7)
                                || url.regionMatches(true, 0, "https://", 0, 8))) {
                        ((CachePreparation) cache).prepareCache(app, model);
                    }
                    if (closed.get()) throw new InterruptedIOException("Cancelled cache preparation");
                    // 17.0.0. The lease, not a different manager's active URL,
                    // establishes the cache identity for this selection.
                    Source source = new Source(item.url, item.headers, this::close,
                        model.isCache() && cache != null && cache.hadCached());
                    transferred = true;
                    return source;
                } finally {
                    if (!transferred) close();
                }
            }
        }

        @Override protected Driver createDriver(PlaybackSourceResolver resolver) {
            return new Plugin((Request) resolver);
        }

        private final class Plugin implements Driver {
            final IPlayerManager player;
            final ICacheManager cache;
            final GSYModel model;
            private int cachePercent = -1, playerPercent = -1;
            Plugin(Request request) {
                player = request.player;
                cache = request.cache;
                model = request.model;
            }
            private synchronized void progress(Events events, boolean cached, int percent,
                    java.io.File file, String url, boolean notify) {
                if (!events.active() || percent < 0 || percent > 100) return;
                if (cached) cachePercent = percent;
                else playerPercent = percent;
                int effective = Math.max(cachePercent, playerPercent);
                events.buffered(effective);
                if (notify && onCache != null) onCache.onCacheAvailable(file, url, effective);
            }
            private IMediaPlayer raw;
            private volatile boolean playing;
            private Surface target;
            // 17.0.0. SystemMediaPlayer defers output changes during prepare.
            // Give it the most recent live window once it can bind synchronously.
            @Override public boolean bindBeforePrepare() { return !(player instanceof SystemPlayerManager); }
            @Override public void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source,
                                          Events events) throws IOException {
                Message message = Message.obtain();
                message.obj = model;
                active = this;
                if (player instanceof BasePlayerManager) {
                    ((BasePlayerManager) player).setPlayerInitSuccessListener(onInit);
                }
                if (cache != null) cache.setCacheAvailableListener((file, url, p) -> {
                    progress(events, true, p, file, url, true);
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
                // Some providers report a hit only after doCacheLogic attaches
                // the prepared lease to this player.
                if (!source.cacheHit && model.isCache() && cache != null && cache.hadCached())
                    events.cacheHit(true);
                raw = player.getMediaPlayer();
                if (raw == null) throw new IOException("Missing player instance");
                if (player instanceof PlaybackStartGuard) {
                    ((PlaybackStartGuard) player).bindStartPermission(() -> events.active() && playing);
                }
                raw.setOnPreparedListener(mp -> {
                    events.ready();
                    if (model.isMediaCodecDisabled()) events.buffering(false);
                    events.videoSize(mp.getVideoWidth(), mp.getVideoHeight());
                });
                raw.setOnCompletionListener(mp -> events.ended());
                raw.setOnVideoSizeChangedListener((mp,w,h,sn,sd) -> {
                    events.aspectRatio(sn, sd);
                    events.videoSize(w, h);
                });
                raw.setOnSeekCompleteListener(mp -> {
                    if (events.active() && issuedSeek == seekTarget) seekTarget = -1;
                    events.seekComplete();
                });
                raw.setOnBufferingUpdateListener((mp, percent) -> {
                    progress(events, false, percent, null, source.url, true);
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
                    if (!events.active()) return true;
                    PlayerFailure failure = new PlayerFailure(what, extra);
                    if (what == 38 || what == -38) {
                        // 17.0.0. Rejected operation, including a seek with no completion.
                        seekTarget = -1;
                        events.seekRejected(failure);
                        providers.operationRejected(what, extra);
                    } else if (unsupportedHardwareCodec(what, extra)) {
                        retryInSoftware(item, events);
                    } else events.error(failure);
                    return true;
                });
                if (target != null) surface(target);
                if (events.active()) raw.prepareAsync();
            }
            // 17.0.0. Native fallback sometimes reports UNSUPPORTED while MediaCodec is
            // still selected. Retry once, only with positive hardware evidence. A failure
            // from software, an unrelated transport error or a one-shot stream is terminal.
            private boolean unsupportedHardwareCodec(int what, int extra) {
                if (!(player instanceof IjkPlayerManager) || !(raw instanceof IjkMediaPlayer)
                        || !model.isMediaCodecEnabled() || !model.isSmartMediaCodecEnabled()
                        || model.isMediaCodecDisabled() || model.getVideoBufferedInputStream() != null) return false;
                if (what != IMediaPlayer.MEDIA_ERROR_UNSUPPORTED
                        && !((what == -10000 || what == IMediaPlayer.MEDIA_ERROR_UNKNOWN)
                            && extra == IMediaPlayer.MEDIA_ERROR_UNSUPPORTED)) return false;
                IjkMediaPlayer ijk = (IjkMediaPlayer) raw;
                try {
                    int decoder = ijk.getVideoDecoder();
                    if (decoder == IjkMediaPlayer.FFP_PROPV_DECODER_AVCODEC) return false;
                    if (decoder == IjkMediaPlayer.FFP_PROPV_DECODER_MEDIACODEC) return true;
                    MediaInfo info = ijk.getMediaInfo();
                    return info != null && info.mVideoDecoder != null
                        && info.mVideoDecoder.toLowerCase(java.util.Locale.ROOT).contains("mediacodec");
                } catch (RuntimeException | LinkageError unavailable) { return false; }
            }

            private void retryInSoftware(PlaybackItem item, Events events) {
                events.buffering(true);
                main.post(() -> {
                    // Stop, replacement and a duplicate callback all retire the old attempt.
                    if (!events.active() || active != this) return;
                    long pendingPosition = seekTarget;
                    long resume = pendingPosition >= 0 ? pendingPosition : getCurrentPosition();
                    GSYModel retry = new GSYModel(item.url, item.headers, item.looping, model.getSpeed(),
                        model.isCache(), item.cacheDir, item.overrideExtension);
                    retry.setMediaCodecOptions(model.isMediaCodecEnabled(), model.isSmartMediaCodecEnabled());
                    retry.setMediaCodecDisabled(true);
                    retry.setSoundTouch(model.getSoundTouch());
                    notifyDecoderRetry(item);
                    if (!events.active() || active != this) return;
                    softwareRetry = retry;
                    try {
                        choose(item, selectedIndex, requested, events.standby() && !requested);
                        // A pending seek to zero still needs its completion callback.
                        if (!item.live && (pendingPosition >= 0 || resume > 0)) seekTo(resume);
                    } finally { softwareRetry = null; }
                });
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
            private long issuedSeek = -1;
            @Override public void seek(long ms) { issuedSeek = ms; player.seekTo(ms); }
            @Override public long position() { return player.getCurrentPosition(); }
            @Override public long duration() { return player.getDuration(); }
            @Override public boolean playing() { return player.isActuallyPlaying(); }
            private int decoderType = Integer.MIN_VALUE;
            @Override public void sampleMetrics(Events events, long duration) {
                // Platform and IJK callbacks are authoritative when polling returns -1.
                progress(events, false, player.getBufferedPercentage(), null, null, false);
                events.transferRate(player.getNetSpeed());
                events.aspectRatio(player.getVideoSarNum(), player.getVideoSarDen());
                // 17.0.0. Read actual decoder selection on its owner thread.
                // An IJK software fallback can occur after preparation.
                if (player instanceof VideoDecoderInfo) {
                    events.videoDecoder(((VideoDecoderInfo) player).getVideoDecoderName());
                } else if (raw instanceof IjkMediaPlayer) {
                    IjkMediaPlayer ijk = (IjkMediaPlayer) raw;
                    int type = ijk.getVideoDecoder();
                    if (type == decoderType) return;
                    MediaInfo info = ijk.getMediaInfo();
                    String module = info == null || info.mVideoDecoder == null ? "" : info.mVideoDecoder.trim();
                    String impl = info == null || info.mVideoDecoderImpl == null ? "" : info.mVideoDecoderImpl.trim();
                    events.videoDecoder(module.isEmpty() || impl.isEmpty() ? module : module + "/" + impl);
                    decoderType = type;
                }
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
                    if (player instanceof BasePlayerManager.WithVolume) {
                        ((BasePlayerManager.WithVolume) player).detachVolume();
                    }
                } finally {
                    // NativePlaybackEngine closes the source lease after this returns.
                    player.release();
                }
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
