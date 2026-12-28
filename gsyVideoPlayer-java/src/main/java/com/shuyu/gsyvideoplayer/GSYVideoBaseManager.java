package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.media.MediaPlayer;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import java.util.EnumSet;
import java.util.concurrent.TimeoutException;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;
import android.view.Surface;

import androidx.annotation.Nullable;

import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.cast.CastCapability;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager.WithVolume;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.core.ReleaseCompletion;
import com.shuyu.gsyvideoplayer.core.engine.DecoderUnavailableException;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import java.io.BufferedInputStream;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * 17.0.0. Public View API port. PlaybackController owns playback, output and callback lifetimes.
 * GSYVideoViewBridge接口说明可以查阅GSYVideoViewBridge类
 * Created by guoshuyu on 2018/1/25.
 */

public abstract class GSYVideoBaseManager implements IMediaPlayer.OnPreparedListener, IMediaPlayer.OnCompletionListener, IMediaPlayer.OnBufferingUpdateListener, IMediaPlayer.OnSeekCompleteListener, IMediaPlayer.OnErrorListener, IMediaPlayer.OnVideoSizeChangedListener, IMediaPlayer.OnInfoListener, ICacheManager.ICacheAvailableListener, GSYVideoViewBridge {

    public static String TAG = "GSYVideoBaseManager";

    protected static final int HANDLER_PREPARE = 0;

    protected static final int HANDLER_SETDISPLAY = 1;

    protected static final int HANDLER_RELEASE = 2;

    protected static final int HANDLER_RELEASE_SURFACE = 3;

    /** @deprecated 17.0.0. ManagerPlaybackEngine owns codec retries. Retained for subclasses. */
    @Deprecated
    protected static final int HANDLER_SMART_MEDIA_CODEC_FALLBACK = 4;

    protected static final int BUFFER_TIME_OUT_ERROR = -192;//外部超时错误码

    /** 16.0.0：内核线程已退出或无法处理消息。通过 onError 的 extra 区分播放超时。 */
    public static final int MEDIA_ERROR_LOOPER_UNAVAILABLE = -193;
    private static final int OWNER_TIMEOUT_MS = 8000;

    private static final int MEDIA_ERROR_IJK_PLAYER = -10000;

    protected Context context;

    protected volatile MediaHandler mMediaHandler;
    protected Looper mLooper;

    protected Handler mainThreadHandler;

    protected volatile WeakReference<GSYMediaPlayerListener> listener;

    protected volatile WeakReference<GSYMediaPlayerListener> lastListener;

    protected IPlayerInitSuccessListener mPlayerInitSuccessListener;

    /**
     * 配置ijk option
     */
    protected List<VideoOptionModel> optionModelList;

    /**
     * 播放的tag，防止错位置，因为普通的url也可能重复
     */
    protected String playTag = "";

    /**
     * 播放内核管理
     */
    protected volatile IPlayerManager playerManager;

    /**
     * 缓存管理
     */
    protected volatile ICacheManager cacheManager;

    /**
     * 当前播放的视频宽的高
     */
    protected volatile int currentVideoWidth = 0;

    /**
     * 当前播放的视屏的高
     */
    protected volatile int currentVideoHeight = 0;

    /**
     * 当前视频的最后状态
     */
    protected int lastState;

    /**
     * 播放的tag，防止错位置，因为普通的url也可能重复
     */
    protected int playPosition = -22;

    /**
     * 缓冲比例
     */
    protected volatile int bufferPoint;

    /**
     * 播放超时
     */
    protected int timeOut = 8 * 1000;

    /**
     * 是否需要静音
     */
    protected volatile boolean needMute = false;

    /**
     * 是否因音频焦点 CanDuck 暂时降低音量
     */
    private volatile boolean audioDucked = false;

    private volatile boolean sessionMuted;
    private WithVolume.Target inheritedVolume;

    /**
     * 是否需要外部超时判断
     */
    protected volatile boolean needTimeOutOther;


    private Class<? extends IPlayerManager> requestedPlayer;
    private Class<? extends ICacheManager> requestedCache;
    private PlaybackEngine.Factory factory;
    private PlaybackController controller;
    private volatile ManagerPlaybackEngine plugin;
    private PlaybackController.Subscription subscription;
    private GSYModel currentModel;
    private Surface output;
    private boolean ownsSession, ready, userRequested = true;
    private volatile long generation;
    private PlaybackController.State previous;
    private final EnumSet<PlaybackSnapshot.Suppression> suppressed = EnumSet.noneOf(PlaybackSnapshot.Suppression.class);

    public PlaybackController getController() { return controller; }
    public void setEngineFactory(PlaybackEngine.Factory value) { factory = value; }
    public void bindController(PlaybackController session) {
        dispose();
        controller = session;
        ownsSession = false;
        output = null;
        if (session != null) {
            plugin = session.capability(ManagerPlaybackEngine.class);
            observe(session);
        }
    }

    private void observe(PlaybackController target) {
        PlaybackController.Subscription watch = target.addObserver(event -> {
            if (controller != target) return;
            PlaybackController.State last = previous;
            previous = event;
            if (last == null || event.selection != last.selection) {
                ready = false;
                bufferPoint = 0;
            }
            GSYMediaPlayerListener view = listener();
            if (view == null || event.index < 0) return;
            if (event.error != null && (last == null || last.error != event.error)) {
                if (event.error instanceof PlaybackEngine.CodedFailure) {
                    PlaybackEngine.CodedFailure e = (PlaybackEngine.CodedFailure) event.error;
                    view.onError(e.what(), e.extra());
                } else if (event.error instanceof TimeoutException) view.onError(BUFFER_TIME_OUT_ERROR, BUFFER_TIME_OUT_ERROR);
                else if (event.error instanceof DecoderUnavailableException)
                    view.onError(MEDIA_ERROR_LOOPER_UNAVAILABLE, MEDIA_ERROR_LOOPER_UNAVAILABLE);
                else view.onError(-1, 0);
                return;
            }
            if (event.ready && !ready) {
                ready = true;
                view.onPrepared();
            }
            if (controller != target || listener() != view) return;
            if (event.width != currentVideoWidth || event.height != currentVideoHeight) {
                currentVideoWidth = event.width;
                currentVideoHeight = event.height;
                view.onVideoSizeChanged();
            }
            if (last != null && event.selection == last.selection) {
                if (last.seeking && !event.seeking && event.seekError == null) view.onSeekComplete();
                if (last.buffering != event.buffering)
                    view.onInfo(event.buffering ? MediaPlayer.MEDIA_INFO_BUFFERING_START : MediaPlayer.MEDIA_INFO_BUFFERING_END, 0);
                if (last.firstFrameMs < 0 && event.firstFrameMs >= 0)
                    view.onInfo(MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
                if (event.ended && !last.ended) view.onAutoCompletion();
            }
        });
        if (target == controller) subscription = watch; else watch.close();
    }

    private void open(GSYModel model) {
        dispose();
        currentModel = model;
        userRequested = true;
        suppressed.clear();
        model.setMediaCodecOptions(GSYVideoType.isMediaCodec(), GSYVideoType.isSmartMediaCodec());
        PlaybackController target;
        PlaybackEngine engine = null;
        try {
            if (factory != null && model.getVideoBufferedInputStream() == null) {
                engine = factory.create(context);
            } else {
                // 17.0.0. API 15/16 plug-ins are drivers of this controller. Re-creating
                // the configured class here loses instance overrides and cache bindings.
                ManagerPlaybackEngine.Providers providers = providers(model);
                IPlayerManager selected = providers.player();
                ICacheManager cache = providers.cache();
                plugin = new ManagerPlaybackEngine(context, selected, cache, model,
                    copyOptions(optionModelList), initListenerForEngine(),
                    (file, url, progress) -> buffer(model, progress),
                    (what, extra) -> postSourceEvent(model, view -> view.onInfo(what, extra)),
                    mLooper, providers);
                engine = plugin;
                if (inheritedVolume != null) {
                    plugin.restoreVolume(inheritedVolume);
                    inheritedVolume = null;
                }
                playerManager = selected;
                cacheManager = cache;
            }
            target = new PlaybackController(engine);
            // 17.0.0. Audio and delayed output may start without a view. Existing video
            // windows keep pause-on-detach unless the host opts into background audio.
            if (output == null || !output.isValid()) target.setSurfaceRequired(false);
        } catch (RuntimeException | LinkageError creationFailure) {
            if (engine != null) {
                try { engine.release(); }
                catch (RuntimeException | LinkageError cleanup) { creationFailure.addSuppressed(cleanup); }
            }
            dispose();
            GSYMediaPlayerListener view = listener();
            if (view != null) view.onError(-1, 0);
            return;
        }
        controller = target;
        ownsSession = true;
        target.setForeground(this, true);
        target.setPrepareTimeoutMs(needTimeOutOther ? timeOut : 0);
        target.setPlayWhenReady(false);
        target.setMuted(needMute || sessionMuted);
        target.setAudioDucked(audioDucked);
        if (output != null && output.isValid()) target.setSurface(output);
        observe(target);
        String url = TextUtils.isEmpty(model.getUrl()) ? "stream://application" : model.getUrl();
        target.setMediaItem(new PlaybackItem.Builder("content", url).headers(model.getMapHeadData())
            .cache(model.isCache()).cacheDir(model.getCachePath()).looping(model.isLooping())
            .overrideExtension(model.getOverrideExtension()).build());
        if (controller != target) return;
        if (model.getSpeed() != 1 && model.getSpeed() > 0) target.setSpeed(model.getSpeed());
        sync();
    }

    private void sync() {
        if (controller == null || controller.isReleased()) return;
        PlaybackController target = controller;
        target.setForeground(this, !suppressed.contains(PlaybackSnapshot.Suppression.HOST));
        if (controller != target || target.isReleased()) return;
        controller.setAudioFocus(!suppressed.contains(PlaybackSnapshot.Suppression.AUDIO_FOCUS));
        if (controller != target || target.isReleased()) return;
        controller.setPlayWhenReady(userRequested && !suppressed.contains(PlaybackSnapshot.Suppression.PRELOAD)
            && !suppressed.contains(PlaybackSnapshot.Suppression.AD));
    }

    public void setPlaybackSuppressed(PlaybackSnapshot.Suppression reason, boolean blocked) {
        if (blocked) suppressed.add(reason); else suppressed.remove(reason);
        sync();
    }
    public void setPlaybackRequested(boolean value) { userRequested = value; sync(); }
    public void setViewStartPending(boolean value) { setPlaybackRequested(value); }

    private void dispose() {
        generation++;
        if (subscription != null) subscription.close();
        subscription = null;
        PlaybackController old = controller;
        controller = null;
        if (old != null) {
            // 17.0.0. A replacement manager can immediately reuse this window.
            // Disconnect the producer before losing the last controller reference.
            try {
                if (output != null) old.detachSurface(output);
            } finally {
                if (!old.isReleased()) {
                    if (ownsSession) old.close();
                    else old.setForeground(this, false);
                }
            }
        }
        plugin = null;
        playerManager = null;
        cacheManager = null;
        currentModel = null;
        previous = null;
        ready = false;
        currentVideoHeight = currentVideoWidth = bufferPoint = 0;
    }

    static List<VideoOptionModel> copyOptions(List<VideoOptionModel> source) {
        if (source == null) return null;
        List<VideoOptionModel> result = new java.util.ArrayList<>();
        for (VideoOptionModel v : source) {
            if (v == null) continue;
            result.add(v.getValueType() == VideoOptionModel.VALUE_TYPE_STRING
                ? new VideoOptionModel(v.getCategory(), v.getName(), v.getValueString())
                : new VideoOptionModel(v.getCategory(), v.getName(), v.getValueInt()));
        }
        return result;
    }

    public void clearAllDefaultCache(Context context) {
        clearDefaultCache(context, null, null);
    }

    /**
     * 清除缓存
     *
     * @param cacheDir 缓存目录，为空是使用默认目录
     * @param url      指定url缓存，为空时清除所有
     */
    public void clearDefaultCache(Context context, @Nullable File cacheDir, @Nullable String url) {
        ICacheManager cache = getCurCacheManager();
        if (cache == null) cache = getCacheManager();
        if (cache != null) cache.clearCache(context, cacheDir, url);
    }

    protected void init() {
        initMediaHandler();
        mainThreadHandler = new Handler(Looper.getMainLooper());
    }

    protected void initMediaHandler() {
        mMediaHandler = new MediaHandler(mLooper == null ? Looper.getMainLooper() : mLooper);
    }

    /** 一次配置配对。传 null 时继续使用全局默认值，运行中的会话不受影响。 */
    public synchronized void setPlaybackFactories(Class<? extends IPlayerManager> player,
                                                  Class<? extends ICacheManager> cache) {
        requestedPlayer = player;
        requestedCache = cache;
    }

    synchronized void copyConfigurationFrom(GSYVideoBaseManager other) {
        requestedCache = other.requestedCache;
        requestedPlayer = other.requestedPlayer;
        factory = other.factory;
        setLooper(other.mLooper);
    }
    /** 17.0.0. Capture this manager's configured player, cache and owner for one new session.
     * The caller owns the returned engine, including when that session is exposed via bindController.
     */
    public PlaybackEngine createPlaybackEngine(Context app) {
        if (factory != null) return factory.create(app.getApplicationContext());
        ManagerPlaybackEngine.Providers providers = providers(null);
        return new ManagerPlaybackEngine(app, providers.player(), providers.cache(), null,
            copyOptions(optionModelList), initListenerForEngine(), null, null, mLooper, providers);
    }

    // 17.0.0. Old subclasses override parameterless factories. Scope the session's
    // snapshot to these calls, including overrides forwarding to super. Concurrent
    // sessions and later changes to the manager defaults cannot reconfigure a retry.
    private final ThreadLocal<SessionFactories> opening = new ThreadLocal<>();
    private synchronized SessionFactories providers(GSYModel source) { return new SessionFactories(source); }
    private interface Creator<T> { T create(); }

    private final class SessionFactories implements ManagerPlaybackEngine.Providers {
        final long owner = generation;
        final Class<? extends IPlayerManager> selected =
            requestedPlayer == null ? PlayerFactory.getManagerClass() : requestedPlayer;
        final Class<? extends ICacheManager> caching =
            requestedCache == null ? CacheFactory.getManagerClass() : requestedCache;
        final GSYModel source;
        SessionFactories(GSYModel source) { this.source = source; }

        private <T> T create(Creator<T> factory) {
            SessionFactories previous = opening.get();
            opening.set(this);
            try { return factory.create(); }
            finally {
                if (previous == null) opening.remove();
                else opening.set(previous);
            }
        }
        @Override public IPlayerManager player() { return create(GSYVideoBaseManager.this::getPlayManager); }
        @Override public ICacheManager cache() { return create(GSYVideoBaseManager.this::getCacheManager); }
        @Override public void attached(IPlayerManager player, ICacheManager cache) {
            if (source != null && owner == generation) {
                playerManager = player;
                cacheManager = cache;
            }
        }
        @Override public void operationRejected(int what, int extra) {
            if (source != null && owner == generation)
                postSourceEvent(source, view -> view.onError(what, extra));
        }
    }

    public PlaybackSnapshot getPlaybackSnapshot() {
        return controller == null || controller.isReleased() ? null : controller.getPlaybackSnapshot();
    }
    protected IPlayerManager getPlayManager() {
        SessionFactories session = opening.get();
        if (session != null) return PlayerFactory.create(session.selected);
        return requestedPlayer == null ? PlayerFactory.getPlayManager() : PlayerFactory.create(requestedPlayer);
    }
    protected ICacheManager getCacheManager() {
        SessionFactories session = opening.get();
        if (session != null) return CacheFactory.create(session.caching);
        return requestedCache == null ? CacheFactory.getCacheManager() : CacheFactory.create(requestedCache);
    }
    public GSYMediaPlayerListener listener() {
        WeakReference<GSYMediaPlayerListener> ref = listener;
        return ref == null ? null : ref.get();
    }

    @Override
    public GSYMediaPlayerListener lastListener() {
        WeakReference<GSYMediaPlayerListener> ref = lastListener;
        return ref == null ? null : ref.get();
    }

    @Override
    public void setListener(GSYMediaPlayerListener listener) {
        if (listener == null) this.listener = null;
        else this.listener = new WeakReference<>(listener);
    }

    @Override
    public void setLastListener(GSYMediaPlayerListener lastListener) {
        if (lastListener == null) this.lastListener = null;
        else this.lastListener = new WeakReference<>(lastListener);
    }

    public void prepare(String url, Map<String, String> mapHeadData, boolean loop, float speed, boolean cache, File cachePath) {
        prepare(url, mapHeadData, loop, speed, cache, cachePath, null);
    }

    @Override
    public void prepare(final String url, final Map<String, String> mapHeadData, boolean loop, float speed, boolean cache, File cachePath, String overrideExtension) {
        if (TextUtils.isEmpty(url)) return;
        Message msg = new Message();
        msg.what = HANDLER_PREPARE;
        GSYModel fb = new GSYModel(url, mapHeadData, loop, speed, cache, cachePath, overrideExtension);
        msg.obj = fb;
        sendMessage(msg);
    }


    @Override
    public void prepare(final BufferedInputStream videoBufferedInputStream, final Map<String, String> mapHeadData, boolean loop, float speed, boolean cache, File cachePath) {
        prepare(videoBufferedInputStream, mapHeadData, loop, speed, cache, cachePath, null);
    }

    @Override
    public void prepare(final BufferedInputStream videoBufferedInputStream, final Map<String, String> mapHeadData, boolean loop, float speed, boolean cache, File cachePath, String overrideExtension) {
        if (videoBufferedInputStream == null) {
            return;
        }
        Message msg = new Message();
        msg.what = HANDLER_PREPARE;
        msg.obj = new GSYModel(videoBufferedInputStream, mapHeadData, loop, speed, cache, cachePath, overrideExtension);
        sendMessage(msg);
    }


    protected void releaseCurrentPlayback() {
        GSYMediaPlayerListener target = listener();
        PlaybackController old = controller;
        if (target != null) target.onCompletion();
        if (old == controller) releaseMediaPlayer();
    }
    public interface ReleaseCallback { void onReleased(boolean success); }
    public void releaseMediaPlayer() { releaseMediaPlayer(null); }
    public void releaseMediaPlayer(@Nullable ReleaseCallback callback) {
        Runnable release = () -> {
            ReleaseCompletion pending = callback != null && ownsSession && controller != null && !controller.isReleased()
                ? controller.capability(ReleaseCompletion.class) : null;
            boolean[] success = {true};
            if (pending != null) pending.whenReleased(ok -> callback.onReleased(ok && success[0]));
            try { dispose(); }
            catch (RuntimeException | LinkageError failure) {
                if (callback == null) throw failure;
                success[0] = false;
            } finally {
                output = null;
                sessionMuted = audioDucked = false;
                inheritedVolume = null;
                playTag = "";
                playPosition = -22;
            }
            if (pending == null && callback != null) callback.onReleased(success[0]);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) release.run(); else mainThreadHandler.post(release);
    }
    public void setDisplay(Surface surface) { setDisplayOutput(surface, surface); }
    protected final void setDisplayOutput(Surface surface, Object token) {
        if (surface != null && !surface.isValid()) return;
        output = surface;
        if (controller != null && !controller.isReleased()) controller.setSurface(surface);
    }
    public void releaseSurface(Surface surface) {
        if (surface == output) setDisplay(null);
        else if (controller != null && surface != null) controller.detachSurface(surface);
    }
    protected interface Event { void dispatch(GSYMediaPlayerListener target); }
    protected final synchronized void postSourceEvent(GSYModel source, Event event) {
        long owner = generation;
        mainThreadHandler.post(() -> {
            if (generation == owner && currentModel == source && listener() != null) event.dispatch(listener());
        });
    }
    protected boolean usesControllerCallbacks() { return true; }
    private void event(IMediaPlayer player, Event event) {
        IPlayerManager current = getPlayer();
        if (current != null && player == current.getMediaPlayer()) postSourceEvent(currentModel, event);
    }
    public void onPrepared(IMediaPlayer player) { event(player, GSYMediaPlayerListener::onPrepared); }
    public void onCompletion(IMediaPlayer player) { event(player, GSYMediaPlayerListener::onAutoCompletion); }
    public void onBufferingUpdate(IMediaPlayer player, int p) {
        if (p >= 0 && p <= 100) event(player, v -> v.onBufferingUpdate(Math.max(bufferPoint, p)));
    }
    public void onSeekComplete(IMediaPlayer player) { event(player, GSYMediaPlayerListener::onSeekComplete); }
    public boolean onError(IMediaPlayer player, int what, int extra) {
        event(player, v -> v.onError(what, extra)); return true;
    }
    public boolean onInfo(IMediaPlayer player, int what, int extra) {
        event(player, v -> v.onInfo(what, extra)); return true;
    }
    public void onVideoSizeChanged(IMediaPlayer player, int width, int height, int sn, int sd) {
        event(player, v -> { currentVideoWidth = width; currentVideoHeight = height; v.onVideoSizeChanged(); });
    }
    public void onCacheAvailable(File cacheFile, String url, int percentsAvailable) {
        GSYModel model = currentModel;
        if (model != null && url != null && url.equals(model.getUrl())) buffer(model, percentsAvailable);
    }

    private void buffer(GSYModel model, int progress) {
        postSourceEvent(model, view -> {
            bufferPoint = Math.max(0, Math.min(100, progress));
            view.onBufferingUpdate(getBufferedPercentage());
        });
    }

    @Override
    public int getLastState() {
        return lastState;
    }

    @Override
    public void setLastState(int lastState) {
        this.lastState = lastState;
    }

    @Override
    public int getCurrentVideoWidth() {
        return currentVideoWidth;
    }

    @Override
    public int getCurrentVideoHeight() {
        return currentVideoHeight;
    }

    @Override
    public void setCurrentVideoHeight(int currentVideoHeight) {
        this.currentVideoHeight = currentVideoHeight;
    }

    @Override
    public void setCurrentVideoWidth(int currentVideoWidth) {
        this.currentVideoWidth = currentVideoWidth;
    }

    @Override
    public String getPlayTag() {
        return playTag;
    }

    @Override
    public void setPlayTag(String playTag) {
        this.playTag = playTag;
    }

    @Override
    public int getPlayPosition() {
        return playPosition;
    }

    @Override
    public void setPlayPosition(int playPosition) {
        this.playPosition = playPosition;
    }


    @Override
    public boolean isCacheFile() {
        ICacheManager current = getCurCacheManager();
        // 17.0.0. A managed cache can be cleared after the source was opened.
        // Its current state takes precedence over the initial decoder snapshot.
        if (current != null) return current.hadCached();
        PlaybackMetrics stats = metrics();
        return stats != null && stats.isCacheFile();
    }

    /**
     * 这里只是用于点击时判断是否已经缓存
     * 所以每次直接通过一个CacheManager对象判断即可
     */
    @Override
    public boolean cachePreview(Context context, File cacheDir, String url) {
        return cachePreview(context, cacheDir, url, null);
    }

    public boolean cachePreview(Context context, File cacheDir, String url, Map<String, String> headers) {
        ICacheManager cache = getCacheManager();
        return cache != null && cache.cachePreview(context, cacheDir, url, headers);
    }

    /** 16.0.0: 异步预热缓存命中索引，避免主线程 I/O 导致已缓存视频仍弹流量提醒。 */
    public void probeCacheAsync(Context context, File cacheDir, String url, Map<String, String> headers) {
        ICacheManager cache = getCacheManager();
        if (cache != null) cache.probeCacheAsync(context, cacheDir, url, headers);
    }


    private PlaybackMetrics metrics() {
        return controller == null || controller.isReleased() ? null : controller.capability(PlaybackMetrics.class);
    }
    public long getNetSpeed() {
        PlaybackMetrics stats = metrics();
        return stats == null ? 0 : stats.getNetSpeed();
    }
    public void clearCache(Context context, File cacheDir, String url) { clearDefaultCache(context,cacheDir,url); }
    public int getBufferedPercentage() {
        PlaybackMetrics stats = metrics();
        return stats == null ? bufferPoint : Math.max(bufferPoint, stats.getBufferedPercentage());
    }
    public void setSpeed(float speed, boolean soundTouch) { changeSpeed(speed, soundTouch, false); }
    public void setSpeedPlaying(float speed, boolean soundTouch) { changeSpeed(speed, soundTouch, true); }
    private void changeSpeed(float speed, boolean soundTouch, boolean playing) {
        if (controller == null || !GSYModel.isValidSpeed(speed)) return;
        if (plugin != null) {
            plugin.setSpeedMode(soundTouch, playing);
            // 17.0.0. A SoundTouch toggle is meaningful even at the same rate.
            // The controller correctly coalesces equal numeric speeds.
            if (controller.state().speed == speed) {
                if (plugin.supportsSpeed()) plugin.setSpeed(speed);
                return;
            }
        }
        controller.setSpeed(speed);
    }
    public IPlayerManager getPlayer() {
        ManagerPlaybackEngine current = plugin;
        return current == null ? playerManager : current.manager();
    }
    public CastCapability getCastCapability() { return CastCapability.getInstance(); }
    public void start() {
        userRequested = true;
        suppressed.remove(PlaybackSnapshot.Suppression.PRELOAD);
        if (controller != null && !suppressed.contains(PlaybackSnapshot.Suppression.AD)) {
            PlaybackController.State state = controller.state();
            if (state.stopped || state.ended || state.error != null) controller.play();
        }
        sync();
    }
    public void stop() { if (controller != null) controller.stop(); }
    public void pause() { setPlaybackRequested(false); }
    public int getVideoWidth() { return currentVideoWidth; }
    public int getVideoHeight() { return currentVideoHeight; }
    public boolean isPlaying() { return controller != null && controller.isPlaying(); }
    public void seekTo(long position) { if (controller != null) controller.seekTo(position); }
    public long getCurrentPosition() { return controller == null ? 0 : controller.getCurrentPosition(); }
    public long getDuration() { return controller == null ? 0 : controller.getDuration(); }
    public int getVideoSarNum() {
        PlaybackMetrics stats = metrics();
        return stats == null ? 1 : stats.getVideoSarNum();
    }
    public int getVideoSarDen() {
        PlaybackMetrics stats = metrics();
        return stats == null ? 1 : stats.getVideoSarDen();
    }
    public int getRotateInfoFlag() { return IMediaPlayer.MEDIA_INFO_VIDEO_ROTATION_CHANGED; }
    public boolean isSurfaceSupportLockCanvas() { return getPlayer() != null && getPlayer().isSurfaceSupportLockCanvas(); }
    protected interface PlayerCommand { void apply(IPlayerManager player); }
    protected final boolean executePlayerCommand(PlayerCommand command) {
        ManagerPlaybackEngine current = plugin;
        return current != null && current.execute(command::apply);
    }
    protected final IPlayerManager currentPlayerOnOwner() {
        ManagerPlaybackEngine current = plugin;
        return current != null && Looper.myLooper() == current.owner() ? current.manager() : null;
    }
    protected synchronized void sendMessage(Message msg) {
        if (Looper.myLooper() == Looper.getMainLooper()) handle(msg);
        else {
            Message copy = Message.obtain(msg);
            mainThreadHandler.post(() -> handle(copy));
        }
    }
    private void handle(Message message) {
        switch (message.what) {
            case HANDLER_PREPARE: open((GSYModel) message.obj); break;
            case HANDLER_SETDISPLAY: setDisplay((Surface) message.obj); break;
            case HANDLER_RELEASE: releaseMediaPlayer(); break;
            case HANDLER_RELEASE_SURFACE: releaseSurface((Surface) message.obj); break;
            default: throw new IllegalArgumentException("Unknown playback command");
        }
    }
    private class MediaHandler extends Handler {
        MediaHandler(Looper looper) { super(looper); }
        @Override public void handleMessage(Message msg) { sendMessageToOwner(msg); }
    }
    private void sendMessageToOwner(Message msg) { sendMessage(msg); }
    protected void startTimeOutBuffer() { if (controller != null) controller.setPrepareTimeoutMs(timeOut); }
    protected void cancelTimeOutBuffer() { if (controller != null) controller.setPrepareTimeoutMs(0); }
    public void initContext(Context ctx) { context = ctx.getApplicationContext(); }
    public void enableRawPlay(Context ctx) { initContext(ctx); }
    public List<VideoOptionModel> getOptionModelList() { return optionModelList; }
    public void setOptionModelList(List<VideoOptionModel> value) { optionModelList = copyOptions(value); }
    public boolean isNeedMute() { return needMute || sessionMuted; }
    public boolean isMutePreferred() { return needMute; }
    public void setNeedMute(boolean value) { needMute = value; applyGain(); }
    public void setSessionMuted(boolean value) { sessionMuted = value; applyGain(); }
    public void inheritAudioPolicy(GSYVideoBaseManager source) {
        ManagerPlaybackEngine previousEngine = source.plugin;
        inheritedVolume = previousEngine == null ? null : previousEngine.volumeSnapshot();
        ManagerPlaybackEngine next = plugin;
        if (next != null && inheritedVolume != null) {
            // Switch the target before the queued unmute. Never expose the candidate's own levels.
            next.restoreVolume(inheritedVolume);
            inheritedVolume = null;
        }
        needMute = source.needMute;
        sessionMuted = source.sessionMuted;
        audioDucked = source.audioDucked;
        applyGain();
        if (next != null) next.refreshVolume();
    }
    public boolean canDuckAudio() {
        IPlayerManager current = getPlayer();
        return controller != null && !controller.isReleased()
                && controller.state().can(PlaybackController.Command.CHANGE_VOLUME)
                && (!(current instanceof WithVolume) || ((WithVolume) current).canDuck());
    }
    public void setAudioDucked(boolean value) { audioDucked = value; applyGain(); }
    private void applyGain() {
        if (controller == null) return;
        PlaybackController current = controller;
        if (isNeedMute()) current.setMuted(true);
        if (current != controller || current.isReleased()) return;
        // 17.0.0. A 16.x engine may implement mute without variable gain.
        if (current.state().can(PlaybackController.Command.CHANGE_VOLUME)) current.setAudioDucked(audioDucked);
        if (!isNeedMute()) current.setMuted(false);
    }
    public int getTimeOut() { return timeOut; }
    public boolean isNeedTimeOutOther() { return needTimeOutOther; }
    public void setTimeOut(int value, boolean enabled) {
        timeOut = value; needTimeOutOther = enabled;
        if (enabled) startTimeOutBuffer(); else cancelTimeOutBuffer();
    }
    public IPlayerManager getCurPlayerManager() { return getPlayer(); }
    public ICacheManager getCurCacheManager() {
        ManagerPlaybackEngine current = plugin;
        return current == null ? cacheManager : current.cache();
    }
    public IPlayerInitSuccessListener getPlayerPreparedSuccessListener() { return mPlayerInitSuccessListener; }
    public void setPlayerInitSuccessListener(IPlayerInitSuccessListener listener) { mPlayerInitSuccessListener = listener; }
    IPlayerInitSuccessListener initListenerForEngine() { return getPlayerPreparedSuccessListener(); }
    public Looper getLooper() { return mLooper == null ? Looper.getMainLooper() : mLooper; }
    public synchronized void setLooper(Looper looper) { mLooper = looper; initMediaHandler(); }
}
