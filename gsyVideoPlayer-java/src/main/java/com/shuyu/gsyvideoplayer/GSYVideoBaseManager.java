package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Surface;

import androidx.annotation.Nullable;

import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.CachePreparation;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.cast.CastCapability;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;
import com.shuyu.gsyvideoplayer.player.PlaybackStartGuard;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import tv.danmaku.ijk.media.player.MediaInfo;

/**
 * 基类管理器
 * GSYVideoViewBridge接口说明可以查阅GSYVideoViewBridge类
 * Created by guoshuyu on 2018/1/25.
 */

public abstract class GSYVideoBaseManager implements IMediaPlayer.OnPreparedListener, IMediaPlayer.OnCompletionListener, IMediaPlayer.OnBufferingUpdateListener, IMediaPlayer.OnSeekCompleteListener, IMediaPlayer.OnErrorListener, IMediaPlayer.OnVideoSizeChangedListener, IMediaPlayer.OnInfoListener, ICacheManager.ICacheAvailableListener, GSYVideoViewBridge {

    public static String TAG = "GSYVideoBaseManager";

    protected static final int HANDLER_PREPARE = 0;

    protected static final int HANDLER_SETDISPLAY = 1;

    protected static final int HANDLER_RELEASE = 2;

    protected static final int HANDLER_RELEASE_SURFACE = 3;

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

    /**
     * 是否需要外部超时判断
     */
    protected volatile boolean needTimeOutOther;

    // A request invalidates callbacks immediately, before the media Handler processes it.
    // Volatile publication also covers managers configured with a separate media Looper.
    private volatile int playbackGeneration;

    private volatile int activePlayerGeneration;

    private volatile IMediaPlayer activePlayer;

    // 15.0.0 之后：请求发布、输出交接和事件提交三者有独立的身份。
    private volatile PlaybackSession session;
    private PlaybackSession initializing;
    private volatile Future<?> cachePreparation;
    private static final ThreadPoolExecutor CACHE_IO = new ThreadPoolExecutor(2, 2, 30,
        TimeUnit.SECONDS, new ArrayBlockingQueue<>(32), task -> {
            Thread worker = new Thread(task, "GSY-cache-prepare");
            worker.setDaemon(true);
            return worker;
        });
    static {
        CACHE_IO.allowCoreThreadTimeOut(true);
    }
    private Class<? extends IPlayerManager> requestedPlayer;
    private Class<? extends ICacheManager> requestedCache;
    private volatile EngineValues engineValues = new EngineValues();

    private volatile GSYModel currentModel;

    private volatile Surface currentSurface;
    private Object displayOutput;

    private boolean smartMediaCodecFallbacked;

    private boolean smartMediaCodecFallbacking;

    private boolean smartMediaCodecUsingHardDecode;

    private long smartMediaCodecFallbackResumePosition;


    /**
     * 删除默认所有缓存文件
     */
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
        ICacheManager cache = cacheManager;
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
        PlaybackSession current = other.session;
        requestedPlayer = current == null ? other.requestedPlayer : current.playerClass;
        requestedCache = current == null ? other.requestedCache : current.cacheClass;
        setLooper(other.getLooper());
    }

    /** 同线程直接采样，跨线程返回上次采样并异步刷新。未持有会话时返回 null。 */
    @Nullable
    public PlaybackSnapshot getPlaybackSnapshot() {
        boolean sample;
        synchronized (this) {
            if (session == null) return null;
            sample = !session.preparing && !session.errorPending;
        }
        if (sample) readValues();
        synchronized (this) {
            EngineValues values = engineValues;
            return session == null ? null : new PlaybackSnapshot(session, values.sampledAt,
                values.position, values.duration, values.actualPlaying, values.buffer);
        }
    }

    /** 多个抑制原因可重叠。释放其中一个不能悄悄恢复其余原因仍然禁止的播放。 */
    public synchronized void setPlaybackSuppressed(PlaybackSnapshot.Suppression reason, boolean suppressed) {
        if (session == null) return;
        boolean changed = suppressed ? session.suppressions.add(reason) : session.suppressions.remove(reason);
        if (changed) refreshWatchdog();
    }

    protected IPlayerManager getPlayManager() {
        return initializing == null ? PlayerFactory.getPlayManager() : PlayerFactory.create(initializing.playerClass);
    }

    protected ICacheManager getCacheManager() {
        PlaybackSession current = session;
        return current == null ? CacheFactory.getCacheManager() : CacheFactory.create(current.cacheClass);
    }

    @Override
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

    @Override
    public void setSpeed(float speed, boolean soundTouch) {
        PlaybackSession target = updateSpeed(speed, soundTouch);
        if (target != null) executePlayerCommand(target, p -> p.setSpeed(speed, soundTouch));
    }

    @Override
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
        PlaybackSession current = session;
        GSYMediaPlayerListener target = listener();
        if (target != null) target.onCompletion();
        synchronized (this) {
            // onCompletion 可以同步启动另一个会话。不得释放它，也不重复释放已关闭的实例。
            if (session == current && current != null) releaseMediaPlayer();
        }
    }

    public interface ReleaseCallback {
        void onReleased(boolean success);
    }

    @Override
    public void releaseMediaPlayer() {
        releaseMediaPlayer(null);
    }

    /**
     * 16.0.0：使用自定义 HandlerThread 时，在主线程收到成功回执后再退出所属线程。
     * 失败表示无法确认已释放，禁止从另一个线程重试调用内核。
     */
    public void releaseMediaPlayer(@Nullable ReleaseCallback callback) {
        Message msg = new Message();
        msg.what = HANDLER_RELEASE;
        msg.obj = callback;
        sendMessage(msg);
        playTag = "";
        playPosition = -22;
    }

    private synchronized void completeRelease(Message message, boolean success) {
        if (message == null || !(message.obj instanceof ReleaseCallback)) return;
        ReleaseCallback callback = (ReleaseCallback) message.obj;
        message.obj = null;
        mainThreadHandler.post(() -> callback.onReleased(success));
    }

    @Override
    public void setDisplay(Surface holder) {
        setDisplayOutput(holder, holder);
    }

    /** 自定义内核可传入输出描述。生命周期始终以原 Surface 为准，不持有宿主 View。 */
    protected final void setDisplayOutput(Surface holder, Object displayTarget) {
        final PlaybackSession target;
        final int output;
        synchronized (this) {
            currentSurface = holder;
            displayOutput = displayTarget;
            target = session;
            if (target == null) return;
            output = ++target.output;
        }
        executePlayerCommand(p -> {
            if (session == target && target.output == output && (holder == null || holder.isValid())) {
                Message display = new Message();
                display.obj = displayTarget;
                p.showDisplay(display);
                if (holder == null) p.releaseSurface();
            }
        });
    }

    @Override
    public void releaseSurface(Surface holder) {
        final PlaybackSession target;
        final int output;
        synchronized (this) {
            if (holder == null || currentSurface != holder) return;
            currentSurface = null;
            displayOutput = null;
            target = session;
            if (target == null) return;
            output = ++target.output;
        }
        executePlayerCommand(p -> {
            if (session != target || target.output != output) return;
            p.showDisplay(new Message());
            p.releaseSurface();
        });
    }

    protected interface Event {
        void dispatch(GSYMediaPlayerListener target);
    }

    /** 供字幕等扩展回调复用身份校验和主线程投递，避免内核直接持有 View。 */
    protected final synchronized void postSourceEvent(GSYModel source, Event event) {
        if (source == currentModel && isCurrentPlayer(activePlayer, activePlayerGeneration)) {
            postEvent(activePlayer, activePlayerGeneration, null, event);
        }
    }

    // 先原子提交内部状态，再在锁外通知业务。全屏只迁移 listener，不替换会话。
    private interface EventGuard {
        boolean accepts(PlaybackSession current);
    }

    /** Post-16.0.0. Controllers consume current state. Legacy Views keep their event history
     * across listener changes, including the handoff to a fullscreen window. */
    protected boolean usesControllerCallbacks() {
        return false;
    }

    private static final EventGuard ACTIVE = current -> !current.ended && !current.errorPending;

    private void postEvent(IMediaPlayer player, int generation, Runnable commit, Event event) {
        postEvent(player, generation, null, commit, event);
    }

    private synchronized void postEvent(IMediaPlayer player, int generation, EventGuard guard, Runnable commit, Event event) {
        if (!isCurrentPlayer(player, generation)) return;
        final int attempt = session.attempt;
        final long round = session.playRound;
        mainThreadHandler.post(() -> {
            GSYMediaPlayerListener target;
            synchronized (GSYVideoBaseManager.this) {
                if (!isCurrentPlayer(player, generation) || session.attempt != attempt || session.playRound != round
                    || (guard != null && !guard.accepts(session))) return;
                if (commit != null) commit.run();
                session.eventSeq++;
                target = listener();
            }
            if (target != null && isCurrentPlayer(player, generation)) event.dispatch(target);
        });
    }

    @Override
    public void onPrepared(final IMediaPlayer mp) {
        final int generation = activePlayerGeneration;
        final PlaybackSession prepared;
        final long seek;
        final boolean restart;
        synchronized (this) {
            // 15.0.0 之后：终止错误已在收件时生效。迟到的准备、完成不能抢播或覆盖错误码。
            if (!isCurrentPlayer(mp, generation) || session.errorPending || session.ended) return;
            // 首次起播由 View 在业务 onPrepared 返回并复核意图之后执行，已播放的会话才自动恢复。
            restart = (smartMediaCodecFallbacking || session.startWhenPrepared)
                && isPlaybackRequested() && !session.awaitingViewStart;
            session.startWhenPrepared = false;
            prepared = session;
            if (!prepared.seeking && smartMediaCodecFallbacking && smartMediaCodecFallbackResumePosition > 0) {
                prepared.requestSeek(smartMediaCodecFallbackResumePosition);
            }
            seek = prepared.preparing && prepared.seeking ? prepared.seekId : 0;
            smartMediaCodecFallbacking = false;
            smartMediaCodecFallbackResumePosition = 0;
            session.preparing = false;
            session.buffering = false;
            refreshWatchdog();
        }
        if (restart || seek != 0) {
            executePlayerCommand(prepared, p -> {
                if (!isCurrentPlayer(mp, generation)) return;
                try {
                    if (restart && isPlaybackRequested()) p.start();
                    if (seek != 0) issueSeek(prepared, seek, p);
                } catch (RuntimeException e) {
                    onError(mp, IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
                }
            });
        }
        // A terminal event may already have arrived while onPrepared was waiting on main.
        // A stale start here would increment playRound and eat the queued completion.
        postEvent(mp, generation, usesControllerCallbacks() ? ACTIVE : null,
            null, GSYMediaPlayerListener::onPrepared);
    }

    @Override
    public synchronized void onCompletion(final IMediaPlayer mp) {
        final int generation = activePlayerGeneration;
        if (!isCurrentPlayer(mp, generation) || session.errorPending || session.ended) return;
        // 在收件时结算，防止主线程尚未分发时重复入队。允许 start / seek 后再次到达结尾。
        finishWait(0, 0);
        postEvent(mp, generation, usesControllerCallbacks() ? current -> current.ended : null,
            null, GSYMediaPlayerListener::onAutoCompletion);
    }

    @Override
    public synchronized void onBufferingUpdate(final IMediaPlayer mp, final int percent) {
        final int generation = activePlayerGeneration;
        if (!isCurrentPlayer(mp, generation)) return;
        postEvent(mp, generation, null, target -> target.onBufferingUpdate(Math.max(percent, bufferPoint)));
    }

    @Override
    public synchronized void onSeekComplete(final IMediaPlayer mp) {
        final int generation = activePlayerGeneration;
        if (!isCurrentPlayer(mp, generation)) return;
        if (session.seekId != 0 && session.inFlightSeek == 0) return;
        finishSeek(mp, generation, GSYMediaPlayerListener::onSeekComplete);
    }

    // 16.0.0：内核回调没有请求号，每次只允许一个定位进入内核，其余合并为最新目标。
    // 收件和主线程提交分别检查序号，覆盖回调抵达前以及分发前的两种连续定位。
    private void finishSeek(IMediaPlayer mp, int generation, Event event) {
        PlaybackSession target = session;
        long completed = target.inFlightSeek;
        target.inFlightSeek = 0;
        if (completed != 0 && completed != target.seekId) {
            long latest = target.seekId;
            mMediaHandler.enqueue(() -> {
                if (isCurrentPlayer(mp, generation)) issueSeek(target, latest, playerManager);
            });
            return;
        }
        long request = target.seekId;
        postEvent(mp, generation, current -> current.seekId == request && (completed == 0 || current.seeking), () -> {
            if (completed != 0 && target.seeking) {
                target.seeking = false;
                refreshWatchdog();
            }
        }, event);
    }

    @Override
    public synchronized boolean onError(final IMediaPlayer mp, final int what, final int extra) {
        final int generation = activePlayerGeneration;
        if (!isCurrentPlayer(mp, generation) || session.errorPending) return true;
        if (trySmartMediaCodecFallback(mp, what, extra)) return true;
        // 与 View 对 38/-38 的兼容语义一致。保留业务通知，不中止仍在等待的准备或缓冲；
        // 但若当前正在等待 seek 完成，不可定位错误不会再触发 onSeekComplete，应清理 seeking 避免误报超时。
        if (what == 38 || what == -38) {
            finishSeek(mp, generation, target -> target.onError(what, extra));
            return true;
        }
        // 16.0.0：错误属于会话。内核随后抛出异常或退出时，不能撤销已收到的终止错误。
        notifyTerminalError(generation, what, extra);
        return true;
    }

    private void finishWait(int what, int extra) {
        session.finish(what, extra);
        cancelTimeOutBuffer();
    }

    @Override
    public synchronized boolean onInfo(final IMediaPlayer mp, final int what, final int extra) {
        final int generation = activePlayerGeneration;
        if (!isCurrentPlayer(mp, generation)) return false;
        // Android MediaPlayer may report a live/non-seekable stream without a seek receipt.
        // Consume the outstanding request, but never synthesize a successful seek callback.
        if (what == MediaPlayer.MEDIA_INFO_NOT_SEEKABLE && session.seeking) {
            session.inFlightSeek = 0;
            session.seeking = false;
            refreshWatchdog();
        }
        updateSmartMediaCodecDecodeState(mp);
        EventGuard guard = null;
        if (usesControllerCallbacks()) {
            final int output = session.output;
            // A detached and reattached Surface may even be the very same Java object.
            guard = what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
                ? current -> ACTIVE.accepts(current) && current.output == output
                    && currentSurface != null && currentSurface.isValid()
                : ACTIVE;
        }
        postEvent(mp, generation, guard, () -> {
            if (session.errorPending || session.ended) return;
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START || what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                session.buffering = what == MediaPlayer.MEDIA_INFO_BUFFERING_START;
                refreshWatchdog();
            }
        }, target -> target.onInfo(what, extra));
        return false;
    }

    @Override
    public synchronized void onVideoSizeChanged(final IMediaPlayer mp, int width, int height, int sar_num, int sar_den) {
        final int generation = activePlayerGeneration;
        if (!isCurrentPlayer(mp, generation)) return;
        currentVideoWidth = width;
        currentVideoHeight = height;
        postEvent(mp, generation, usesControllerCallbacks() ? ACTIVE : null,
            null, GSYMediaPlayerListener::onVideoSizeChanged);
    }

    private boolean isCurrentPlayer(IMediaPlayer mp, int generation) {
        return mp != null && mp == activePlayer
            && generation == activePlayerGeneration && generation == playbackGeneration;
    }

    private boolean trySmartMediaCodecFallback(IMediaPlayer mp, int what, int extra) {
        if (!shouldSmartMediaCodecFallback(mp, what, extra)) {
            return false;
        }
        long resumePosition = 0;
        try {
            resumePosition = getCurrentPosition();
        } catch (Exception e) {
            Debuger.printfWarning("smart mediaCodec fallback get position error: " + e);
        }
        smartMediaCodecFallbacked = true;
        smartMediaCodecFallbacking = true;
        smartMediaCodecFallbackResumePosition = Math.max(0, resumePosition);
        // The failed decoder no longer owns events while its replacement is queued.
        activePlayer = null;
        cancelTimeOutBuffer();

        Message msg = new Message();
        msg.what = HANDLER_SMART_MEDIA_CODEC_FALLBACK;
        msg.obj = new SmartMediaCodecFallbackData(currentModel, smartMediaCodecFallbackResumePosition, playbackGeneration);
        sendMessage(msg);
        Debuger.printfWarning("smart mediaCodec fallback to soft decode, what=" + what + ", extra=" + extra + ", position=" + smartMediaCodecFallbackResumePosition);
        return true;
    }

    private boolean shouldSmartMediaCodecFallback(IMediaPlayer mp, int what, int extra) {
        if (currentModel == null || !currentModel.isSmartMediaCodecEnabled() || !currentModel.isMediaCodecEnabled()) {
            return false;
        }
        if (!(playerManager instanceof IjkPlayerManager) || !(mp instanceof IjkMediaPlayer)) {
            return false;
        }
        if (smartMediaCodecFallbacked || smartMediaCodecFallbacking) {
            return false;
        }
        if (currentModel.isMediaCodecDisabled()) {
            return false;
        }
        if (currentModel.getVideoBufferedInputStream() != null) {
            return false;
        }
        if (!isMediaCodecUnsupportedError(what, extra)) return false;
        // #4247：配置早期可能没有 decoder 信息。已知软件解码失败不得再当硬解重试。
        try {
            // native 已回退到软解时，历史上的硬解证据不能再次触发 Java 回退。
            if (((IjkMediaPlayer) mp).getVideoDecoder() == IjkMediaPlayer.FFP_PROPV_DECODER_AVCODEC) {
                return false;
            }
        } catch (RuntimeException | LinkageError unavailable) {
            return session.preparing && smartMediaCodecUsingHardDecode;
        }
        if (smartMediaCodecUsingHardDecode || isMediaCodecDecoder(mp)) {
            session.hardwareDecoderObserved = true;
            return true;
        }
        try {
            MediaInfo info = ((IjkMediaPlayer) mp).getMediaInfo();
            return session.preparing && (info == null || TextUtils.isEmpty(info.mVideoDecoder));
        } catch (RuntimeException unavailable) {
            return session.preparing;
        }
    }

    private boolean isMediaCodecUnsupportedError(int what, int extra) {
        return what == IMediaPlayer.MEDIA_ERROR_UNSUPPORTED ||
            ((what == MEDIA_ERROR_IJK_PLAYER || what == IMediaPlayer.MEDIA_ERROR_UNKNOWN)
                && extra == IMediaPlayer.MEDIA_ERROR_UNSUPPORTED);
    }

    private void updateSmartMediaCodecDecodeState(IMediaPlayer mp) {
        if (currentModel == null || !currentModel.isSmartMediaCodecEnabled() || !(mp instanceof IjkMediaPlayer)) {
            return;
        }
        if (isMediaCodecDecoder(mp)) {
            smartMediaCodecUsingHardDecode = true;
            session.hardwareDecoderObserved = true;
        }
    }

    private boolean isMediaCodecDecoder(IMediaPlayer mp) {
        if (!(mp instanceof IjkMediaPlayer)) {
            return false;
        }
        try {
            IjkMediaPlayer ijkMediaPlayer = (IjkMediaPlayer) mp;
            if (ijkMediaPlayer.getVideoDecoder() == IjkMediaPlayer.FFP_PROPV_DECODER_MEDIACODEC) {
                return true;
            }
            MediaInfo mediaInfo = ijkMediaPlayer.getMediaInfo();
            return mediaInfo != null
                && mediaInfo.mVideoDecoder != null
                && mediaInfo.mVideoDecoder.toLowerCase(Locale.ROOT).contains("mediacodec");
        } catch (RuntimeException | LinkageError e) {
            Debuger.printfWarning("smart mediaCodec decoder check error: " + e.getClass().getSimpleName());
            return smartMediaCodecUsingHardDecode;
        }
    }


    @Override
    public void onCacheAvailable(File cacheFile, String url, int percentsAvailable) {
        GSYModel model = currentModel;
        if (model != null && url != null && url.equals(model.getUrl())) {
            bufferPoint = Math.max(0, Math.min(100, percentsAvailable));
        }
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
        ICacheManager current = cacheManager;
        return current != null && current.hadCached();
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

    @Override
    public long getNetSpeed() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().netSpeed : player.getNetSpeed();
    }

    @Override
    public void clearCache(Context context, File cacheDir, String url) {
        clearDefaultCache(context, cacheDir, url);
    }


    @Override
    public int getBufferedPercentage() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().buffer : player.getBufferedPercentage();
    }

    @Override
    public void setSpeedPlaying(float speed, boolean soundTouch) {
        PlaybackSession target = updateSpeed(speed, soundTouch);
        if (target != null) executePlayerCommand(target, p -> p.setSpeedPlaying(speed, soundTouch));
    }

    @Override
    public IPlayerManager getPlayer() {
        return playerManager;
    }

    /**
     * 内核层投屏能力入口（DLNA/UPnP/…）。
     * <p>返回全局单例 {@link CastCapability}。首次访问不会自动注册任何 provider。
     * DLNA 实现从 13.2.1 起位于可选的 {@code gsyvideoplayer-cast} artifact；app 显式依赖后，
     * 注册 {@code JupnpDlnaProvider} 以便按需 bind/unbind 系统服务。</p>
     */
    public CastCapability getCastCapability() {
        return CastCapability.getInstance();
    }

    @Override
    public void start() {
        final PlaybackSession current;
        synchronized (this) {
            current = session;
            if (current == null || current.errorPending) return;
            current.awaitingViewStart = false;
            current.restartIfEnded();
            setPlaybackRequested(true);
            // A direct start may arrive before cache preparation has even created the backend.
            // Legacy plugins that already accept start during prepare keep their existing behavior.
            if (deferTransport(current)) {
                current.startWhenPrepared = true;
                return;
            }
        }
        executePlayerCommand(current, player -> {
            if (isPlaybackRequested()) player.start();
        });
    }

    private boolean deferTransport(PlaybackSession current) {
        return current.preparing && (activePlayer == null || activePlayerGeneration != current.generation
            || playerManager instanceof PlaybackStartGuard);
    }

    @Override
    public void stop() {
        final PlaybackSession target;
        synchronized (this) {
            target = session;
            if (target == null) return;
            target.seeking = false;
            target.inFlightSeek = 0;
            setPlaybackRequested(false);
            if (deferTransport(target)) return;
        }
        executePlayerCommand(target, player -> {
            if (!target.errorPending) player.stop();
        });
    }

    @Override
    public void pause() {
        final PlaybackSession target;
        synchronized (this) {
            target = session;
            setPlaybackRequested(false);
            if (target == null || deferTransport(target)) return;
        }
        executePlayerCommand(target, player -> {
            if (!target.errorPending && !isPlaybackRequested()) player.pause();
        });
    }

    @Override
    public int getVideoWidth() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().width : player.getVideoWidth();
    }

    @Override
    public int getVideoHeight() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().height : player.getVideoHeight();
    }

    @Override
    public boolean isPlaying() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().playing : player.isPlaying();
    }

    /**
     * 16.0.0：自定义内核每次定位需返回一次完成或失败，拒绝定位时也可抛出 IllegalStateException。
     * 回执没有请求编号，同时发起的定位会合并为最后一个目标。
     */
    @Override
    public void seekTo(long time) {
        final PlaybackSession target;
        final long request;
        synchronized (this) {
            target = session;
            if (target == null || target.errorPending || time < 0) return;
            target.requestSeek(time);
            request = target.seekId;
            if (target.preparing || activePlayer == null) return;
            refreshWatchdog();
            if (target.inFlightSeek != 0) return;
        }
        executePlayerCommand(target, p -> issueSeek(target, request, p));
    }

    private void issueSeek(PlaybackSession target, long request, IPlayerManager player) {
        final long position;
        final IMediaPlayer mp;
        synchronized (this) {
            if (target != session || target.seekId != request || !target.seeking || target.preparing
                || target.errorPending || target.inFlightSeek != 0 || player != playerManager
                || !isCurrentPlayer(activePlayer, target.generation)) return;
            target.inFlightSeek = request;
            position = target.seekTarget;
            mp = activePlayer;
        }
        try {
            if (player.getMediaPlayer() != mp) throw new IllegalStateException("Player no longer available");
            player.seekTo(position);
        } catch (IllegalStateException | IllegalArgumentException invalidOperation) {
            // 与异步 INVALID_OPERATION 使用同一结算路径，不能把缓冲也结束掉。
            synchronized (this) {
                if (session == target && target.inFlightSeek == request) onError(mp, -38, 0);
            }
        }
    }

    @Override
    public long getCurrentPosition() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().position : player.getCurrentPosition();
    }

    @Override
    public long getDuration() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().duration : player.getDuration();
    }

    @Override
    public int getVideoSarNum() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().sarNum : player.getVideoSarNum();
    }

    @Override
    public int getVideoSarDen() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().sarDen : player.getVideoSarDen();
    }

    @Override
    public int getRotateInfoFlag() {
        return IMediaPlayer.MEDIA_INFO_VIDEO_ROTATION_CHANGED;
    }


    @Override
    public boolean isSurfaceSupportLockCanvas() {
        IPlayerManager player = currentPlayerOnOwner();
        return player == null ? readValues().lockCanvas : player.isSurfaceSupportLockCanvas();
    }

    /** View 负责在业务回调后决定第一次起播。内部回退不得抢先起播。 */
    public synchronized void setViewStartPending(boolean playWhenReady) {
        if (session == null) return;
        session.awaitingViewStart = true;
        setPlaybackRequested(playWhenReady);
    }

    /** 预加载、焦点等待和生命周期暂停也需要抑制超时及回退起播。 */
    public synchronized void setPlaybackRequested(boolean requested) {
        if (session == null) return;
        if (!requested) session.startWhenPrepared = false;
        if (session.playRequested == requested) return;
        session.playRequested = requested;
        refreshWatchdog();
    }

    private synchronized boolean mayStart(IMediaPlayer player, int generation) {
        return isCurrentPlayer(player, generation) && !session.ended && isPlaybackRequested();
    }

    private synchronized boolean isPlaybackRequested() {
        return session != null && session.playRequested && session.suppressions.isEmpty() && !session.errorPending;
    }

    // 16.0.0: 非法值不能进入会话或内核。派发和软解重建都使用同一个会话的配置。
    private synchronized PlaybackSession updateSpeed(float speed, boolean soundTouch) {
        if (session == null || !GSYModel.isValidSpeed(speed)) return null;
        session.speed = speed;
        session.soundTouch = soundTouch;
        return session;
    }

    private void refreshWatchdog() {
        if (session != null) session.updateWaitingTime();
        if (session != null && needTimeOutOther && session.waitingFor() != PlaybackSnapshot.Wait.NONE) {
            startTimeOutBuffer();
        } else {
            cancelTimeOutBuffer();
        }
    }

    protected interface PlayerCommand {
        void apply(IPlayerManager player);
    }

    /** 15.0.0 之后：自定义内核命令也须经过当前会话、尝试和 Looper 校验。 */
    protected final boolean executePlayerCommand(PlayerCommand command) {
        return executePlayerCommand(session, command);
    }

    private boolean executePlayerCommand(PlaybackSession target, PlayerCommand command) {
        final MediaHandler owner;
        final int attempt;
        synchronized (this) {
            owner = mMediaHandler;
            if (target == null || target != session || owner == null) return false;
            attempt = target.attempt;
        }
        Runnable task = () -> {
            final IPlayerManager player = playerManager;
            if (player == null || session != target || target.attempt != attempt || activePlayer == null
                || activePlayerGeneration != target.generation) return;
            try {
                command.apply(player);
            } catch (IllegalStateException | IllegalArgumentException rejected) {
                IMediaPlayer current = activePlayer;
                if (session == target && target.attempt == attempt && playerManager == player) {
                    onError(current, IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
                }
            }
        };
        if (owner.isCurrent() && activePlayerGeneration == target.generation) {
            task.run();
            return true;
        } else {
            return owner.enqueue(task);
        }
    }

    /** 带同步返回值的扩展命令只允许在所属线程执行。 */
    @Nullable
    protected final IPlayerManager currentPlayerOnOwner() {
        MediaHandler owner = mMediaHandler;
        return owner != null && owner.isCurrent() && activePlayer != null
            && activePlayerGeneration == playbackGeneration ? playerManager : null;
    }

    // 仅自定义 Looper 下需要跨线程的读缓存，合并一次 UI 刷新内的所有查询。
    private static final class EngineValues {
        long sampledAt = PlaybackSnapshot.UNKNOWN;
        long position, duration, netSpeed;
        int buffer, width, height, sarNum, sarDen;
        boolean playing, actualPlaying, lockCanvas;
        boolean pending;
    }

    private EngineValues readValues() {
        EngineValues last = engineValues;
        if (activePlayer == null || activePlayerGeneration != playbackGeneration) return last;
        synchronized (last) {
            if (last.pending) return last;
            last.pending = true;
        }
        boolean dispatched = executePlayerCommand(p -> {
            boolean committed = false;
            try {
                EngineValues next = new EngineValues();
                next.position = p.getCurrentPosition();
                next.duration = p.getDuration();
                next.buffer = p.getBufferedPercentage();
                next.width = p.getVideoWidth();
                next.height = p.getVideoHeight();
                next.sarNum = p.getVideoSarNum();
                next.sarDen = p.getVideoSarDen();
                next.playing = p.isPlaying();
                next.actualPlaying = p.isActuallyPlaying();
                next.lockCanvas = p.isSurfaceSupportLockCanvas();
                next.netSpeed = p.getNetSpeed();
                next.sampledAt = SystemClock.elapsedRealtime();
                synchronized (GSYVideoBaseManager.this) {
                    if (engineValues == last) {
                        engineValues = next;
                        committed = true;
                    }
                }
            } catch (IllegalStateException preparing) {
                // reset pending below
            } finally {
                if (!committed) {
                    synchronized (last) {
                        last.pending = false;
                    }
                }
            }
        });
        if (!dispatched) {
            synchronized (last) {
                last.pending = false;
            }
        }
        return last;
    }

    protected synchronized void sendMessage(Message message) {
        if (message.what == HANDLER_PREPARE || message.what == HANDLER_RELEASE) {
            message.arg1 = ++playbackGeneration;
            cancelTimeOutBuffer();
            engineValues = new EngineValues();
            bufferPoint = 0;
            audioDucked = false;
            sessionMuted = false;
            if (message.what == HANDLER_PREPARE) {
                session = new PlaybackSession(message.arg1, (GSYModel) message.obj,
                    optionModelList, requestedPlayer, requestedCache);
                Looper selected = mLooper == null ? Looper.getMainLooper() : mLooper;
                if (selected != mMediaHandler.getLooper()) {
                    MediaHandler old = mMediaHandler;
                    MediaHandler next = new MediaHandler(selected);
                    next.waiting = true;
                    mMediaHandler = next;
                    old.transferTo(next);
                }
            } else {
                session = null;
                currentSurface = null;
                displayOutput = null;
                // 16.0.0: 只保留用户偏好，内联播放或候选播放器的临时静音不跨会话。
            }
        }
        final MediaHandler owner = mMediaHandler;
        owner.enqueue(() -> owner.handleMessage(message), message.what == HANDLER_RELEASE ? message : null);
    }

    // 16.0.0：Handler.post 成功只意味着入队。quit() 还可能丢掉已接受的任务。
    // 交接与确认共用 Manager 锁，调用内核和业务回调时均已离开此锁。
    private class MediaHandler extends Handler {
        private final ArrayDeque<Delivery> queue = new ArrayDeque<>();
        private MediaHandler successor;
        private boolean waiting;
        private boolean closed;
        private boolean running;
        private boolean rejected;

        MediaHandler(Looper looper) {
            super(looper);
        }

        boolean isCurrent() {
            synchronized (GSYVideoBaseManager.this) {
                return !waiting && !closed && Looper.myLooper() == getLooper() && getLooper().getThread().isAlive();
            }
        }

        boolean enqueue(Runnable task) {
            return enqueue(task, null);
        }

        boolean enqueue(Runnable task, @Nullable Message release) {
            synchronized (GSYVideoBaseManager.this) {
                if (closed) {
                    completeRelease(release, false);
                    if (this == mMediaHandler) notifyOwnerFailure();
                    return false;
                }
                // 主线程由系统维护，正常路径无需为每次跨线程查询再创建一个投递监视器。
                if (!waiting && getLooper() == Looper.getMainLooper()) {
                    if (post(task)) return true;
                    completeRelease(release, false);
                    retire(false);
                    return false;
                }
                Delivery job = new Delivery(task, release);
                queue.add(job);
                return waiting || submit(job);
            }
        }

        private boolean submit(Delivery job) {
            if (!post(job)) {
                rejected = true;
                if (!running) retire(false);
                return false;
            }
            if (job == queue.peek()) job.watch();
            return true;
        }

        private void transferTo(MediaHandler next) {
            if (closed) {
                next.activate();
                return;
            }
            successor = next;
            enqueue(() -> {
                boolean released = releaseEngines();
                synchronized (GSYVideoBaseManager.this) {
                    if (!released) failPendingRequests();
                    retire(released);
                }
            });
        }

        private void activate() {
            waiting = false;
            for (Delivery job : queue) {
                if (!submit(job)) break;
            }
        }

        private void failPendingRequests() {
            notifyOwnerFailure();
            for (MediaHandler handler = this; handler != null; handler = handler.successor) {
                for (Delivery job : handler.queue) completeRelease(job.release, false);
            }
        }

        private void retire(boolean released) {
            if (closed) return;
            closed = true;
            boolean orphaned = playerManager != null;
            if (!released) {
                Debuger.printfWarning("Media owner unavailable, release not confirmed");
                // 已死亡的 Looper 不能再调用 Media3 等有线程约束的内核。
                // 仅断开所有权，取消预热，禁止其他线程接管旧实例。
                activePlayer = null;
                playerManager = null;
                currentModel = null;
                cancelCachePreparation();
                ICacheManager cache = cacheManager;
                cacheManager = null;
                if (cache != null) {
                    try {
                        CACHE_IO.execute(() -> releaseCache(cache));
                    } catch (java.util.concurrent.RejectedExecutionException full) {
                        mainThreadHandler.post(() -> releaseCache(cache));
                    }
                }
                if (orphaned || successor == null) failPendingRequests();
            }
            for (Delivery job : queue) {
                mainThreadHandler.removeCallbacks(job.check);
                completeRelease(job.release, false);
            }
            queue.clear();
            if (successor != null) {
                successor.activate();
                successor = null;
            }
        }

        private final class Delivery implements Runnable {
            final Runnable task;
            final Message release;
            final Runnable check = this::checkDelivery;
            private boolean timedOut;

            Delivery(Runnable task, Message release) {
                this.task = task;
                this.release = release;
            }

            void watch() {
                if (getLooper() != Looper.getMainLooper()) {
                    mainThreadHandler.postDelayed(check, OWNER_TIMEOUT_MS);
                }
            }

            private void checkDelivery() {
                synchronized (GSYVideoBaseManager.this) {
                    if (queue.peek() != this) return;
                    if (!getLooper().getThread().isAlive()) {
                        retire(false);
                        return;
                    }
                    // 卡住的线程仍可能恢复。保留释放屏障，避免新旧内核同时运行。
                    timedOut = true;
                    failPendingRequests();
                    watch();
                }
            }

            @Override
            public void run() {
                synchronized (GSYVideoBaseManager.this) {
                    if (queue.peek() != this) return;
                    running = true;
                }
                try {
                    task.run();
                } finally {
                    boolean cleanup;
                    synchronized (GSYVideoBaseManager.this) {
                        cleanup = timedOut && !closed;
                        if (!cleanup) finishDelivery();
                    }
                    if (cleanup) {
                        // 只有原线程恢复才可释放超时任务创建的内核。清理完成前保留交接屏障。
                        releaseEngines();
                        synchronized (GSYVideoBaseManager.this) {
                            finishDelivery();
                        }
                    }
                }
            }

            private void finishDelivery() {
                running = false;
                if (closed) return;
                mainThreadHandler.removeCallbacks(check);
                queue.remove();
                if (rejected) retire(false);
                else if (!queue.isEmpty()) queue.peek().watch();
            }
        }

        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case HANDLER_PREPARE:
                    if (msg.arg1 != playbackGeneration) break;
                    PlaybackSession current = session;
                    if (current == null || current.errorPending) {
                        releaseEngines();
                        break;
                    }
                    currentModel = (GSYModel) msg.obj;
                    resetSmartMediaCodecState();
                    initVideo(msg);
                    break;
                case HANDLER_RELEASE:
                    boolean released = releaseEngines();
                    currentModel = null;
                    resetSmartMediaCodecState();
                    completeRelease(msg, released);
                    break;
                case HANDLER_SMART_MEDIA_CODEC_FALLBACK:
                    handleSmartMediaCodecFallback((SmartMediaCodecFallbackData) msg.obj);
                    break;
            }
        }
    }

    private void cancelCachePreparation() {
        Future<?> preparation = cachePreparation;
        if (preparation != null) {
            cachePreparation = null;
            preparation.cancel(true);
            CACHE_IO.purge();
        }
    }

    private boolean releaseEngines() {
        cancelCachePreparation();
        boolean released = true;
        IPlayerManager oldPlayer = playerManager;
        ICacheManager oldCache = cacheManager;
        activePlayer = null;
        playerManager = null;
        cacheManager = null;
        if (oldPlayer != null) {
            try {
                try {
                    if (oldPlayer instanceof BasePlayerManager.WithVolume) {
                        ((BasePlayerManager.WithVolume) oldPlayer).detachVolume();
                    }
                } finally {
                    oldPlayer.release();
                }
            } catch (RuntimeException | LinkageError e) {
                released = false;
                Debuger.printfWarning("Player release failed: " + e.getClass().getSimpleName());
            }
        }
        return releaseCache(oldCache) && released;
    }

    private boolean releaseCache(ICacheManager oldCache) {
        boolean released = true;
        if (oldCache != null) {
            try {
                oldCache.setCacheAvailableListener(null);
            } catch (RuntimeException | LinkageError e) {
                released = false;
                Debuger.printfWarning("Cache listener removal failed: " + e.getClass().getSimpleName());
            }
            try {
                oldCache.release();
            } catch (RuntimeException | LinkageError e) {
                released = false;
                Debuger.printfWarning("Cache release failed: " + e.getClass().getSimpleName());
            }
        }
        return released;
    }

    private void handleSmartMediaCodecFallback(SmartMediaCodecFallbackData fallbackData) {
        if (fallbackData == null || fallbackData.model == null || fallbackData.model != currentModel
            || fallbackData.generation != playbackGeneration) {
            return;
        }
        synchronized (this) {
            if (session == null || session.errorPending || session.generation != fallbackData.generation) return;
            session.retry();
            engineValues = new EngineValues();
            bufferPoint = 0;
            fallbackData.model.setSpeed(session.speed);
            fallbackData.model.setMediaCodecDisabled(true);
            smartMediaCodecFallbackResumePosition = fallbackData.resumePosition;
            cancelTimeOutBuffer();
        }
        Message msg = new Message();
        msg.what = HANDLER_PREPARE;
        msg.obj = fallbackData.model;
        msg.arg1 = fallbackData.generation;
        initVideo(msg);
    }

    private void initVideo(Message msg) {
        final int generation = msg.arg1;
        final PlaybackSession target = session;
        if (target == null || generation != target.generation) return;
        final int attempt = target.attempt;
        currentVideoWidth = currentVideoHeight = 0;
        try {
            if (!releaseEngines()) {
                notifyTerminalError(generation, IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
                return;
            }
            if (target != session || target.errorPending) return;
            cacheManager = getCacheManager();
            if (cacheManager != null) {
                final ICacheManager subscription = cacheManager;
                cacheManager.setCacheAvailableListener((file, url, percent) -> {
                    synchronized (GSYVideoBaseManager.this) {
                        if (target != session || attempt != target.attempt || subscription != cacheManager) return;
                        onCacheAvailable(file, url, percent);
                    }
                });
            }
            final GSYModel model = (GSYModel) msg.obj;
            String url = model.getUrl();
            if (model.isCache() && cacheManager instanceof CachePreparation && url != null
                && (url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8))) {
                final CachePreparation stage = (CachePreparation) cacheManager;
                synchronized (this) {
                    if (target != session || target.errorPending) return;
                    final MediaHandler owner = mMediaHandler;
                    cachePreparation = CACHE_IO.submit(() -> {
                        if (session != target || target.errorPending || Thread.currentThread().isInterrupted()) return;
                        boolean ready;
                        try {
                            stage.prepareCache(context, model);
                            ready = true;
                        } catch (IOException | RuntimeException | LinkageError e) {
                            ready = false;
                        }
                        final boolean prepared = ready;
                        if (session != target || target.errorPending || target.attempt != attempt) return;
                        owner.enqueue(() -> {
                            if (target != session || target.errorPending || attempt != target.attempt || stage != cacheManager) return;
                            cachePreparation = null;
                            if (prepared) createEngine(msg, target);
                            else notifyPrepareError(generation);
                        });
                    });
                    refreshWatchdog();
                }
            } else {
                createEngine(msg, target);
            }
        } catch (RuntimeException | LinkageError e) {
            Debuger.printfWarning("Cache preparation failed: " + e.getClass().getSimpleName());
            notifyPrepareError(generation);
        }
    }

    private void createEngine(Message msg, PlaybackSession target) {
        int generation = target.generation;
        synchronized (this) {
            if (session != target || target.errorPending) return;
            ((GSYModel) msg.obj).setSpeed(target.speed);
            ((GSYModel) msg.obj).setSoundTouch(target.soundTouch);
        }
        try {
            initializing = target;
            playerManager = getPlayManager();
            IMediaPlayer mediaPlayer = LegacyPlayerBinding.initialize(playerManager, context, msg,
                target, cacheManager, initListenerForEngine());
            if (target != session || target.errorPending) return;
            if (mediaPlayer == null) {
                notifyPrepareError(generation);
                return;
            }
            synchronized (this) {
                if (generation != playbackGeneration || target.errorPending) return;
                activePlayerGeneration = generation;
                activePlayer = mediaPlayer;
            }
            LegacyPlayerBinding.bind(playerManager, mediaPlayer, this, target, isNeedMute(), audioDucked,
                () -> mayStart(mediaPlayer, generation));
            Message display = null;
            synchronized (this) {
                if (target != session) return;
                if (currentSurface != null && currentSurface.isValid()) {
                    display = new Message();
                    display.obj = displayOutput;
                }
            }
            if (display != null) playerManager.showDisplay(display);
            if (target != session || target.errorPending) {
                releaseEngines();
                return;
            }
            mediaPlayer.prepareAsync();
            synchronized (this) {
                if (target == session) refreshWatchdog();
            }
        } catch (Exception | LinkageError e) {
            // 15.0.0 之后：可选 ABI 或 JNI 不匹配也要关闭该尝试并只通知一次。
            Debuger.printfWarning("Player preparation failed: " + e.getClass().getSimpleName());
            notifyPrepareError(generation);
        } finally {
            initializing = null;
        }
    }

    private void notifyPrepareError(final int generation) {
        releaseEngines();
        notifyTerminalError(generation, IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
    }

    private void notifyOwnerFailure() {
        notifyTerminalError(playbackGeneration, IMediaPlayer.MEDIA_ERROR_UNKNOWN, MEDIA_ERROR_LOOPER_UNAVAILABLE);
    }

    private void notifyTerminalError(final int generation, int what, int extra) {
        synchronized (this) {
            if (generation != playbackGeneration || session == null || session.errorPending) return;
            bufferPoint = 0;
            session.errorPending = true;
            session.eventSeq++;
            finishWait(what, extra);
            resetSmartMediaCodecState();
        }
        mainThreadHandler.post(() -> {
            GSYMediaPlayerListener target = listener();
            if (generation == playbackGeneration && target != null) {
                target.onError(what, extra);
            }
        });
    }

    private void resetSmartMediaCodecState() {
        smartMediaCodecFallbacked = false;
        smartMediaCodecFallbacking = false;
        smartMediaCodecUsingHardDecode = false;
        smartMediaCodecFallbackResumePosition = 0;
    }

    private static class SmartMediaCodecFallbackData {
        final GSYModel model;
        final long resumePosition;
        final int generation;

        SmartMediaCodecFallbackData(GSYModel model, long resumePosition, int generation) {
            this.model = model;
            this.resumePosition = resumePosition;
            this.generation = generation;
        }
    }


    /** 重复的 BUFFERING_START 保留原有重新计时语义。 */
    protected synchronized void startTimeOutBuffer() {
        cancelTimeOutBuffer();
        if (!needTimeOutOther || !isPlaybackRequested()) return;
        final PlaybackSession expected = session;
        final int attempt = expected.attempt;
        final MediaHandler owner = mMediaHandler;
        // 缓存预热阶段尚无内核，仍属于同一次 prepare 的等待。
        if (activePlayer == null && cachePreparation == null) return;
        mTimeOutRunnable = new Runnable() {
            @Override
            public void run() {
                GSYMediaPlayerListener target;
                synchronized (GSYVideoBaseManager.this) {
                    if (mTimeOutRunnable != this || !needTimeOutOther
                        || session != expected || expected.attempt != attempt || !isPlaybackRequested()) return;
                    mTimeOutRunnable = null;
                    session.errorPending = true;
                    session.eventSeq++;
                    if (activePlayer == null) {
                        owner.enqueue(() -> {
                            if (session == expected && expected.attempt == attempt) releaseEngines();
                        });
                    }
                    finishWait(BUFFER_TIME_OUT_ERROR, BUFFER_TIME_OUT_ERROR);
                    target = listener();
                }
                if (target != null && session == expected && expected.attempt == attempt) {
                    target.onError(BUFFER_TIME_OUT_ERROR, BUFFER_TIME_OUT_ERROR);
                }
            }
        };
        mainThreadHandler.postDelayed(mTimeOutRunnable, timeOut);
    }

    protected synchronized void cancelTimeOutBuffer() {
        if (mTimeOutRunnable != null) {
            mainThreadHandler.removeCallbacks(mTimeOutRunnable);
            mTimeOutRunnable = null;
        }
    }

    private Runnable mTimeOutRunnable;

    public void initContext(Context context) {
        this.context = context.getApplicationContext();
    }

    /**
     * 打开raw播放支持
     *
     * @param context
     */
    public void enableRawPlay(Context context) {
        this.context = context.getApplicationContext();
    }

    public List<VideoOptionModel> getOptionModelList() {
        return optionModelList;
    }

    /**
     * 设置IJK视频的option
     */
    public void setOptionModelList(List<VideoOptionModel> optionModelList) {
        this.optionModelList = optionModelList;
    }

    public boolean isNeedMute() {
        return needMute || sessionMuted;
    }

    public boolean isMutePreferred() { return needMute; }

    /** 用户偏好，跨 prepare 和 release 保留。 */
    public void setNeedMute(boolean needMute) {
        this.needMute = needMute;
        executePlayerCommand(this::applyVolume);
    }

    /** 16.0.0: 只在当前会话内静音。列表、投屏和候选内核在 prepare 之后调用。 */
    public void setSessionMuted(boolean muted) {
        PlaybackSession current;
        synchronized (this) {
            current = session;
            if (current == null) return;
            sessionMuted = muted;
        }
        executePlayerCommand(current, this::applyVolume);
    }

    /** 候选内核接管同一内容时，沿用原会话最新的静音及焦点状态。 */
    public void inheritAudioPolicy(GSYVideoBaseManager origin) {
        PlaybackSession current = session;
        if (current == null || origin == this) return;
        // 16.0.0: 移交不可变的声道值。已退出的旧内核不能再写入候选会话。
        // 分开获取两个管理器的锁，避免交接时锁顺序反转。
        BasePlayerManager.WithVolume.Target volume;
        boolean preference, muted, ducked;
        synchronized (origin) {
            PlaybackSession source = origin.session;
            if (source == null) return;
            preference = origin.needMute;
            muted = origin.sessionMuted;
            ducked = origin.audioDucked;
            volume = source.volume.snapshot();
        }
        synchronized (this) {
            if (current != session) return;
            needMute = preference;
            sessionMuted = muted;
            audioDucked = ducked;
            current.volume = volume;
        }
        executePlayerCommand(current, player -> {
            if (player instanceof BasePlayerManager.WithVolume) {
                ((BasePlayerManager.WithVolume) player).bindVolume(current.volume, isNeedMute(), audioDucked);
            } else {
                applyVolume(player);
            }
        });
    }

    public boolean canDuckAudio() {
        IPlayerManager player = playerManager;
        return player instanceof BasePlayerManager.WithVolume
            && ((BasePlayerManager.WithVolume) player).canDuck();
    }

    public void setAudioDucked(boolean ducked) {
        PlaybackSession current;
        synchronized (this) {
            current = session;
            if (current == null || audioDucked == ducked || (ducked && !canDuckAudio())) return;
            audioDucked = ducked;
        }
        executePlayerCommand(current, this::applyVolume);
    }

    private void applyVolume(IPlayerManager player) {
        if (player instanceof BasePlayerManager.WithVolume) {
            ((BasePlayerManager.WithVolume) player).setAudioPolicy(isNeedMute(), audioDucked);
        } else {
            player.setNeedMute(isNeedMute());
        }
    }

    public int getTimeOut() {
        return timeOut;
    }

    public boolean isNeedTimeOutOther() {
        return needTimeOutOther;
    }

    /**
     * 是否需要在buffer缓冲时，增加外部超时判断
     * <p>
     * 超时后会走onError接口，播放器通过onPlayError回调出
     * <p>
     * 错误码为 ： BUFFER_TIME_OUT_ERROR = -192
     * <p>
     * 由于onError之后执行GSYVideoPlayer的OnError，如果不想触发错误，
     * 可以重载onError，在super之前拦截处理。
     * <p>
     * public void onError(int what, int extra){
     * do you want before super and return;
     * super.onError(what, extra)
     * }
     *
     * @param timeOut          超时时间，毫秒 默认8000
     * @param needTimeOutOther 是否需要延时设置，默认关闭
     */
    public synchronized void setTimeOut(int timeOut, boolean needTimeOutOther) {
        if (this.timeOut == timeOut && this.needTimeOutOther == needTimeOutOther) return;
        this.timeOut = timeOut;
        this.needTimeOutOther = needTimeOutOther;
        refreshWatchdog();
    }

    public IPlayerManager getCurPlayerManager() {
        return playerManager;
    }

    public ICacheManager getCurCacheManager() {
        return cacheManager;
    }

    IPlayerInitSuccessListener initListenerForEngine() {
        return mPlayerInitSuccessListener;
    }

    public IPlayerInitSuccessListener getPlayerPreparedSuccessListener() {
        return mPlayerInitSuccessListener;
    }

    /**
     * 播放器初始化后接口
     */
    public void setPlayerInitSuccessListener(IPlayerInitSuccessListener listener) {
        this.mPlayerInitSuccessListener = listener;
    }


    public Looper getLooper() {
        return mLooper;
    }

    /// 谨慎设置
    public synchronized void setLooper(Looper mLooper) {
        // 15.0.0 之后：在下一次 prepare 边界交接，不能让旧队列释放新实例。
        this.mLooper = mLooper;
        if (playbackGeneration == 0 && mMediaHandler != null) initMediaHandler();
    }
}
