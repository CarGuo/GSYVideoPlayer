package com.shuyu.gsyvideoplayer.video.base;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import android.util.AttributeSet;
import android.view.InflateException;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;

import com.shuyu.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager;
import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewBaseRender;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.PlaybackSnapshot;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.listener.VideoAllCallBack;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.GSYAudioFocusManager;
import com.shuyu.gsyvideoplayer.utils.NetInfoModule;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import static com.shuyu.gsyvideoplayer.utils.CommonUtil.getTextSpeed;

/**
 * 视频回调与状态处理等相关层
 * Created by guoshuyu on 2017/8/2.
 */

public abstract class GSYVideoView extends GSYTextureRenderView implements GSYMediaPlayerListener, GSYAudioFocusManager.GSYAudioFocusListener {

    //正常
    public static final int CURRENT_STATE_NORMAL = 0;
    //准备中
    public static final int CURRENT_STATE_PREPAREING = 1;
    //播放中
    public static final int CURRENT_STATE_PLAYING = 2;
    //开始缓冲
    public static final int CURRENT_STATE_PLAYING_BUFFERING_START = 3;
    //暂停
    public static final int CURRENT_STATE_PAUSE = 5;
    //自动播放结束
    public static final int CURRENT_STATE_AUTO_COMPLETE = 6;
    //错误状态
    public static final int CURRENT_STATE_ERROR = 7;

    //避免切换时频繁setup
    public static final int CHANGE_DELAY_TIME = 2000;

    //当前的播放状态
    protected int mCurrentState = -1;

    //播放的tag，防止错误，因为普通的url也可能重复
    protected int mPlayPosition = -22;

    //屏幕宽度
    protected int mScreenWidth;

    //屏幕高度
    protected int mScreenHeight;

    //缓存进度
    protected int mBufferPoint;

    //备份缓存前的播放状态
    protected int mBackUpPlayingBufferState = -1;

    //从哪个开始播放
    protected long mSeekOnStart = -1;

    //当前的播放位置
    protected long mCurrentPosition;

    //保存切换时的时间，避免频繁契合
    protected long mSaveChangeViewTIme = 0;

    //播放速度
    protected float mSpeed = 1;

    //是否播边边缓冲
    protected boolean mCache = false;

    //当前是否全屏
    protected boolean mIfCurrentIsFullscreen = false;

    //循环
    protected boolean mLooping = false;

    //是否播放过
    protected boolean mHadPlay = false;

    //是否发送了网络改变
    protected boolean mNetChanged = false;

    //是否不变调
    protected boolean mSoundTouch = false;

    //是否需要显示暂停锁定效果
    protected boolean mShowPauseCover = false;

    //是否准备完成前调用了暂停
    protected boolean mPauseBeforePrepared = false;

    //Prepared之后是否自动开始播放
    protected boolean mStartAfterPrepared = true;

    //Prepared
    protected boolean mHadPrepared = false;

    //是否播放器当失去音频焦点
    protected boolean mReleaseWhenLossAudio = true;

    //音频焦点管理器，优化内存泄漏问题
    protected GSYAudioFocusManager mAudioFocusManager;

    //播放的tag，防止错误，因为普通的url也可能重复
    protected String mPlayTag = "";

    //上下文
    protected Context mContext;

    //原来的url
    protected String mOriginUrl;

    //转化后的URL
    protected String mUrl;

    //标题
    protected String mTitle;

    //网络状态
    protected String mNetSate = "NORMAL";

    // 是否需要覆盖拓展类型
    protected String mOverrideExtension;

    //缓存路径，可不设置
    protected File mCachePath;

    //视频回调
    protected VideoAllCallBack mVideoAllCallBack;

    //http request header
    protected Map<String, String> mMapHeadData = new HashMap<>();
    // 16.0.0: 显式配置（含空头）取代预置头。只有普通 setUp 的同址重试能沿用被拒的快照。
    private static final class SourceHeaders {
        final String url;
        final Map<String, String> values;

        SourceHeaders(String url, Map<String, String> values) {
            this.url = url;
            this.values = values;
        }
    }

    private SourceHeaders pendingHeaders;
    private SourceHeaders stagedHeaders;

    protected final void clearStagedHeaders() {
        stagedHeaders = null;
    }

    /** Builder 在变更 UI 前开始一次独立的显式配置。单纯查询 canSetUp 不消费预置头。 */
    public final boolean beginBuilderSetup(String tag, int position) {
        clearStagedHeaders();
        return canSetUp(tag, position);
    }

    //网络监听
    protected NetInfoModule mNetInfoModule;

    // 15.0.0 之后。View 的延迟事件也要随请求失效，全屏/小窗接管同一个绑定。
    protected Object mPlaybackBinding = new Object();
    // 16.0.0: 自然播完只结束本次播放，不撤销等待中的换源。释放、换源和移交才改变源归属。
    protected Object mSourceBinding = new Object();
    private Object completedBinding;
    private Runnable networkRetry;
    private boolean pausedSeek;
    private boolean wantsFocusResume;
    private boolean hostPaused;
    private boolean adPaused;
    private boolean wantsAdResume;
    private boolean wantsHostResume;
    private boolean focusDenied;
    private boolean audioDucked;
    /** 16.0.0: 音频焦点短暂允许降音时是否改为暂停。默认 false（降音不打断播放）。 */
    protected boolean mPauseWhenAudioDucked = false;
    private boolean screenRequested;
    private boolean hostKeepsScreenOn;
    private boolean retryUsed;
    private boolean retryOnResume;

    protected void invalidateBinding() {
        cancelNetworkRetry();
        mPlaybackBinding = new Object();
        wantsFocusResume = wantsHostResume = pausedSeek = retryOnResume = adPaused = wantsAdResume = audioDucked = false;
        mPauseBeforePrepared = false;
        mNetChanged = false;
    }

    protected void cancelNetworkRetry() {
        if (networkRetry != null) {
            removeCallbacks(networkRetry);
            networkRetry = null;
        }
    }

    protected void transferPlaybackTo(GSYVideoView target) {
        target.mPlaybackBinding = mPlaybackBinding;
        target.mSourceBinding = mSourceBinding;
        mSourceBinding = new Object();
        clearStagedHeaders();
        target.muteWhenInline = muteWhenInline;
        target.pausedSeek = pausedSeek;
        target.focusDenied = focusDenied;
        target.audioDucked = audioDucked;
        target.hostPaused = hostPaused;
        target.adPaused = adPaused;
        target.wantsAdResume = wantsAdResume;
        target.wantsFocusResume = wantsFocusResume;
        target.wantsHostResume = wantsHostResume;
        target.retryUsed = retryUsed;
        target.retryOnResume = retryOnResume;
        if (target != this) {
            if (screenRequested) target.acquireScreen();
            else target.releaseScreen();
            releaseScreen();
        }
        target.mSeekOnStart = mSeekOnStart;
        if (mAudioFocusManager != null) {
            target.releaseAudioFocusManager();
            target.mAudioFocusManager = mAudioFocusManager;
            mAudioFocusManager = null;
            target.initAudioFocusManager();
        }
        boolean watching = mNetInfoModule != null;
        releaseNetWorkState();
        if (watching) {
            target.createNetWorkState();
            target.listenerNetWorkState();
        }
        if (networkRetry != null) {
            cancelNetworkRetry();
            target.scheduleRetry(mCurrentPosition);
        }
        mPlaybackBinding = new Object();
    }

    private void markPlaybackRequested(boolean requested) {
        if (isCurrentMediaListener() && getGSYVideoManager() instanceof GSYVideoBaseManager) {
            ((GSYVideoBaseManager) getGSYVideoManager()).setPlaybackRequested(requested);
        }
    }

    private void suppressPlayback(PlaybackSnapshot.Suppression reason, boolean suppressed) {
        if (getGSYVideoManager() instanceof GSYVideoBaseManager && isCurrentMediaListener()) {
            ((GSYVideoBaseManager) getGSYVideoManager()).setPlaybackSuppressed(reason, suppressed);
        }
    }

    private boolean muteWhenInline;

    /** 16.0.0: 列表播放只在进入全屏后申请有声播放。不会写入用户偏好。 */
    public void setMuteWhenInline(boolean enabled) {
        muteWhenInline = enabled;
        if (widget != null) widget.setMuteWhenInline(enabled);
    }

    protected final void updateWindowAudio() {
        if (!muteWhenInline || !isCurrentMediaListener()
            || !(getGSYVideoManager() instanceof GSYVideoBaseManager)) return;
        GSYVideoBaseManager manager = (GSYVideoBaseManager) getGSYVideoManager();
        if (!mIfCurrentIsFullscreen) {
            manager.setSessionMuted(true);
            if (mAudioFocusManager != null) mAudioFocusManager.abandonAudioFocus();
            // 16.0.0: 静音列表无需等待新的焦点事件，和真正恢复焦点共用同一恢复判定。
            clearFocusInterruption();
        } else {
            if (!hostPaused && mCurrentState != CURRENT_STATE_PAUSE
                && !requestPlaybackFocus(manager.isMutePreferred())) pauseForAudioFocus();
            if (isCurrentMediaListener()) manager.setSessionMuted(false);
        }
    }

    private boolean requestPlaybackFocus() {
        return requestPlaybackFocus(getGSYVideoManager() instanceof GSYVideoBaseManager
            && ((GSYVideoBaseManager) getGSYVideoManager()).isNeedMute());
    }

    private boolean requestPlaybackFocus(boolean muted) {
        if (mAudioFocusManager == null) initAudioFocusManager();
        focusDenied = !muted && (mAudioFocusManager == null || !mAudioFocusManager.requestAudioFocus());
        if (!focusDenied) {
            wantsFocusResume = false;
            resetAudioDucking();
        }
        suppressPlayback(PlaybackSnapshot.Suppression.AUDIO_FOCUS, focusDenied);
        return !focusDenied;
    }

    private void resetAudioDucking() {
        if (!audioDucked) return;
        audioDucked = false;
        if (isCurrentMediaListener() && getGSYVideoManager() instanceof GSYVideoBaseManager) {
            ((GSYVideoBaseManager) getGSYVideoManager()).setAudioDucked(false);
        }
    }

    public boolean isPauseWhenAudioDucked() {
        return mPauseWhenAudioDucked;
    }

    public void setPauseWhenAudioDucked(boolean pauseWhenAudioDucked) {
        this.mPauseWhenAudioDucked = pauseWhenAudioDucked;
        if (widget != null) widget.setPauseWhenAudioDucked(pauseWhenAudioDucked);
    }

    // 16.0.0: let Android combine requests from visible views. A Window flag cannot be
    // transferred between Activities or cleared safely while a sibling still needs it.
    private void acquireScreen() {
        if (screenRequested) return;
        hostKeepsScreenOn = getKeepScreenOn();
        screenRequested = true;
        super.setKeepScreenOn(true);
    }

    @Override
    public void setKeepScreenOn(boolean keepScreenOn) {
        // The host can change its own request even during playback.
        hostKeepsScreenOn = keepScreenOn;
        super.setKeepScreenOn(screenRequested || keepScreenOn);
    }

    private void releaseScreen() {
        if (!screenRequested) return;
        screenRequested = false;
        super.setKeepScreenOn(hostKeepsScreenOn);
    }

    protected void stopPlaybackResources() {
        cancelNetworkRetry();
        releaseNetWorkState();
        if (mAudioFocusManager != null) mAudioFocusManager.abandonAudioFocus();
        releaseScreen();
    }

    public GSYVideoView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public GSYVideoView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public GSYVideoView(@NonNull Context context, @Nullable AttributeSet attrs, @AttrRes int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    public GSYVideoView(Context context, Boolean fullFlag) {
        super(context);
        mIfCurrentIsFullscreen = fullFlag;
        init(context);
    }

    @Override
    protected void showPauseCover() {
        if (mCurrentState == CURRENT_STATE_PAUSE && mFullPauseBitmap != null
            && !mFullPauseBitmap.isRecycled() && mShowPauseCover
            && mSurface != null && mSurface.isValid()) {
            if (getGSYVideoManager().isSurfaceSupportLockCanvas()) {
                try {
                    RectF rectF = new RectF(0, 0, mTextureView.getWidth(), mTextureView.getHeight());
                    Canvas canvas;

                    canvas = mSurface.lockCanvas(new Rect(0, 0, mTextureView.getWidth(), mTextureView.getHeight()));

                    if (canvas != null) {
                        try {
                            canvas.drawBitmap(mFullPauseBitmap, null, rectF, null);
                        } finally {
                            mSurface.unlockCanvasAndPost(canvas);
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

    }

    @Override
    protected void releasePauseCover() {
        try {
            if (mCurrentState != CURRENT_STATE_PAUSE && mFullPauseBitmap != null
                && !mFullPauseBitmap.isRecycled() && mShowPauseCover) {
                mFullPauseBitmap.recycle();
                mFullPauseBitmap = null;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public int getCurrentVideoWidth() {
        if (widget != null) return widget.getController() == null || widget.getController().isReleased()
            ? 0 : widget.getController().state().width;
        if (getGSYVideoManager() != null) {
            return getGSYVideoManager().getVideoWidth();
        }
        return 0;
    }

    @Override
    public int getCurrentVideoHeight() {
        if (widget != null) return widget.getController() == null || widget.getController().isReleased()
            ? 0 : widget.getController().state().height;
        if (getGSYVideoManager() != null) {
            return getGSYVideoManager().getVideoHeight();
        }
        return 0;
    }

    @Override
    public int getVideoSarNum() {
        if (widget != null) {
            PlaybackMetrics metrics = widget.metrics();
            return metrics == null ? 0 : metrics.getVideoSarNum();
        }
        if (getGSYVideoManager() != null) {
            return getGSYVideoManager().getVideoSarNum();
        }
        return 0;
    }

    @Override
    public int getVideoSarDen() {
        if (widget != null) {
            PlaybackMetrics metrics = widget.metrics();
            return metrics == null ? 0 : metrics.getVideoSarDen();
        }
        if (getGSYVideoManager() != null) {
            return getGSYVideoManager().getVideoSarDen();
        }
        return 0;
    }

    protected void updatePauseCover() {
        if ((mFullPauseBitmap == null || mFullPauseBitmap.isRecycled()) && mShowPauseCover) {
            try {
                initCover();
            } catch (Exception e) {
                e.printStackTrace();
                mFullPauseBitmap = null;
            }
        }
    }

    protected Context getActivityContext() {
        return CommonUtil.getActivityContext(getContext());
    }

    protected void init(Context context) {

        if (getActivityContext() != null) {
            this.mContext = getActivityContext();
        } else {
            this.mContext = context;
        }

        initInflate(mContext);

        mTextureViewContainer = (ViewGroup) findViewById(R.id.surface_container);
        if (isInEditMode())
            return;
        mScreenWidth = mContext.getResources().getDisplayMetrics().widthPixels;
        mScreenHeight = mContext.getResources().getDisplayMetrics().heightPixels;

        // 初始化音频焦点管理器
        initAudioFocusManager();

    }

    protected void initInflate(Context context) {
        try {
            View.inflate(context, getLayoutId(), this);
        } catch (InflateException e) {
            if (e.toString().contains("GSYImageCover")) {
                Debuger.printfError("********************\n" +
                    "*****   注意   *****" +
                    "********************\n" +
                    "*该版本需要清除布局文件中的GSYImageCover\n" +
                    "****  Attention  ***\n" +
                    "*Please remove GSYImageCover from Layout in this Version\n" +
                    "********************\n");
                e.printStackTrace();
                throw new InflateException("该版本需要清除布局文件中的GSYImageCover，please remove GSYImageCover from your layout");
            } else {
                e.printStackTrace();
            }
        }
    }

    /**
     * 初始化音频焦点管理器
     */
    protected void initAudioFocusManager() {
        try {
            if (mAudioFocusManager == null) {
                mAudioFocusManager = new GSYAudioFocusManager();
            }
            mAudioFocusManager.initialize(mContext, this);
        } catch (Exception e) {
            Debuger.printfError("Failed to initialize AudioFocusManager: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * 开始播放逻辑
     */
    protected void startButtonLogic() {
        Object binding = mPlaybackBinding;
        GSYMediaPlayerListener owner = getGSYVideoManager().listener();
        if (mVideoAllCallBack != null && (mCurrentState == CURRENT_STATE_NORMAL
            || mCurrentState == CURRENT_STATE_AUTO_COMPLETE)) {
            Debuger.printfLog("onClickStartIcon");
            mVideoAllCallBack.onClickStartIcon(mOriginUrl, mTitle, this);
        } else if (mVideoAllCallBack != null) {
            Debuger.printfLog("onClickStartError");
            mVideoAllCallBack.onClickStartError(mOriginUrl, mTitle, this);
        }
        if (canContinueStart(binding, owner)) {
            if (widget != null) startPlayLogic();
            else prepareVideo();
        }
    }

    // 16.0.0: 点击回调允许释放、切源和跨 View 起播。返回时只继续原始请求。
    protected final boolean canContinueStart(Object binding, GSYMediaPlayerListener owner) {
        if (binding != mPlaybackBinding) return false;
        if (widget != null) return true;
        GSYMediaPlayerListener current = getGSYVideoManager().listener();
        return current == owner || (owner != this && current == null);
    }

    /**
     * 开始状态视频播放
     */
    protected void prepareVideo() {
        startPrepare();
    }

    protected void startPrepare() {
        GSYVideoViewBridge manager = getGSYVideoManager();
        Object entering = mPlaybackBinding;
        GSYMediaPlayerListener previous = manager.listener();
        if (previous != null) {
            if (previous == this) releaseRenderViewForTransfer();
            previous.onCompletion();
            // 16.0.0: 同一 View 的正常收尾会更换绑定，但收尾回调内的 release/setUp 必须取消重播。
            if (entering != mPlaybackBinding && (previous != this || completedBinding != mPlaybackBinding)) return;
            if (manager.listener() != null && manager.listener() != previous) return;
        }
        invalidateBinding();
        Object binding = mPlaybackBinding;
        if (mVideoAllCallBack != null) {
            mVideoAllCallBack.onStartPrepared(mOriginUrl, mTitle, this);
        }
        if (binding != mPlaybackBinding || (manager.listener() != null && manager.listener() != previous)) return;
        manager.setListener(this);
        manager.setPlayTag(mPlayTag);
        manager.setPlayPosition(mPlayPosition);
        focusDenied = false;
        // 上一会话的临时静音不能跳过本次申请。
        boolean inline = muteWhenInline && !mIfCurrentIsFullscreen && manager instanceof GSYVideoBaseManager;
        if (mStartAfterPrepared && !hostPaused) {
            requestPlaybackFocus(inline || (manager instanceof GSYVideoBaseManager
                && ((GSYVideoBaseManager) manager).isMutePreferred()));
        }
        clearStagedHeaders();
        acquireScreen();
        mBackUpPlayingBufferState = -1;
        // 17.0.0. An extension may prepare, fail or replace its source synchronously.
        // Establish the phase first so a synchronous event is not dropped or overwritten.
        setStateAndUi(CURRENT_STATE_PREPAREING);
        if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
        prepareSource(manager, copyHeaders(mMapHeadData));
        if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
        if (manager instanceof GSYVideoBaseManager) {
            if (inline) ((GSYVideoBaseManager) manager).setSessionMuted(true);
            if (mSoundTouch) manager.setSpeed(mSpeed, true);
            ((GSYVideoBaseManager) manager).setViewStartPending(mStartAfterPrepared && !focusDenied
                && !hostPaused && !adPaused && !mPauseBeforePrepared && mCurrentState != CURRENT_STATE_PAUSE);
            suppressPlayback(PlaybackSnapshot.Suppression.PRELOAD, !mStartAfterPrepared);
            suppressPlayback(PlaybackSnapshot.Suppression.HOST, hostPaused);
            suppressPlayback(PlaybackSnapshot.Suppression.AUDIO_FOCUS, focusDenied);
        }
    }

    /** 15.0.0 之后：自定义列表和字幕只替换数据源提交，共用请求校验、焦点与回收。 */
    protected void prepareSource(GSYVideoViewBridge manager, Map<String, String> headers) {
        manager.prepare(mUrl, headers, mLooping, mSpeed, mCache, mCachePath, mOverrideExtension);
    }

    @Override
    public void onAudioFocusGain() {
        if (!isCurrentMediaListener()) return;
        clearFocusInterruption();
    }

    private void clearFocusInterruption() {
        focusDenied = false;
        resetAudioDucking();
        suppressPlayback(PlaybackSnapshot.Suppression.AUDIO_FOCUS, false);
        if (!wantsFocusResume) return;
        wantsFocusResume = false;
        if (!hostPaused && !adPaused) onVideoResume(false);
    }

    @Override
    public void onAudioFocusLoss() {
        final Object binding = mPlaybackBinding;
        new Handler(Looper.getMainLooper()).post(() -> {
            // 16.0.0 / #4211、#4228：全屏移交不应吞掉失焦，换源后则不能影响新播放。
            Object current = getGSYVideoManager().listener();
            if (!(current instanceof GSYVideoView)) return;
            GSYVideoView owner = (GSYVideoView) current;
            if (binding != owner.mPlaybackBinding || !owner.isCurrentMediaListener()) return;
            owner.suppressPlayback(PlaybackSnapshot.Suppression.AUDIO_FOCUS, true);
            if (owner.mReleaseWhenLossAudio) owner.releaseVideos();
            else owner.onVideoPause();
        });
    }

    @Override
    public void onAudioFocusLossTransient() {
        if (!isCurrentMediaListener() || !canResumeAfterInterruption()) return;
        suppressPlayback(PlaybackSnapshot.Suppression.AUDIO_FOCUS, true);
        pauseForAudioFocus();
    }

    private void pauseForAudioFocus() {
        // 16.0.0: 全屏首次申请被拒和播放中失焦都只暂停原本可续播的会话。
        Object binding = mPlaybackBinding;
        boolean resume = canResumeAfterInterruption();
        onVideoPause();
        if (binding == mPlaybackBinding && isCurrentMediaListener()) wantsFocusResume = resume;
    }

    private boolean canResumeAfterInterruption() {
        return mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START
            || (mCurrentState == CURRENT_STATE_PREPAREING && mStartAfterPrepared && !mPauseBeforePrepared);
    }

    /** 将焦点交给独立的广告播放器，避免广告结束时仍在等临时焦点恢复。 */
    public void pauseForAd() {
        if (widget != null) { widget.setAdPaused(true); return; }
        if (!isCurrentMediaListener() || adPaused) return;
        // 16.0.0: a pre-roll owns the first start even for a preloaded stream. A
        // mid-roll may resume only the playback it actually interrupted.
        Object binding = mPlaybackBinding;
        boolean resume = canResumeAfterInterruption() || wantsHostResume || wantsFocusResume
            || (mCurrentState == CURRENT_STATE_PREPAREING && !mPauseBeforePrepared);
        adPaused = true;
        suppressPlayback(PlaybackSnapshot.Suppression.AD, true);
        onVideoPause();
        if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
        wantsAdResume = resume;
        if (mAudioFocusManager != null) mAudioFocusManager.abandonAudioFocus();
    }

    public void resumeAfterAd() {
        if (widget != null) { widget.setAdPaused(false); return; }
        if (!adPaused || !isCurrentMediaListener()) return;
        adPaused = false;
        suppressPlayback(PlaybackSnapshot.Suppression.AD, false);
        if (!wantsAdResume) return;
        wantsAdResume = false;
        if (hostPaused) wantsHostResume = true;
        else onVideoResume(false);
    }

    /** 仅解除由宿主生命周期施加的暂停，保留用户和广告的选择。 */
    public void onHostPause() {
        if (widget != null) {
            hostPaused = true;
            widget.setHostPaused(true);
            return;
        }
        if (hostPaused) return;
        hostPaused = true;
        if (!isCurrentMediaListener()) return;
        suppressPlayback(PlaybackSnapshot.Suppression.HOST, true);
        boolean resume = canResumeAfterInterruption();
        if (resume) onVideoPause();
        wantsHostResume = resume || wantsFocusResume;
    }

    public void onHostResume() {
        if (widget != null) {
            hostPaused = false;
            widget.setHostPaused(false);
            return;
        }
        resumeAfterHostPause(true);
    }

    /** 16.0.0: Moving an inline output keeps the decoder position, including on live streams. */
    protected final void resumeAfterHostPause(boolean seek) {
        hostPaused = false;
        suppressPlayback(PlaybackSnapshot.Suppression.HOST, false);
        if (isCurrentMediaListener() && wantsHostResume && !wantsFocusResume) {
            if (seek) onVideoResume();
            else onVideoResume(false);
        }
        wantsHostResume = false;
    }

    /**
     * 暂时失去AudioFocus，但是可以继续播放，不过要在降低音量
     */
    @Override
    public void onAudioFocusLossTransientCanDuck() {
        // 16.0.0: 默认短暂降音继续播放，避免短信/提示音打断视频；若需要暂停可调用 setPauseWhenAudioDucked(true)。
        if (mPauseWhenAudioDucked || !(getGSYVideoManager() instanceof GSYVideoBaseManager)
            || !((GSYVideoBaseManager) getGSYVideoManager()).canDuckAudio()) {
            onAudioFocusLossTransient();
            return;
        }
        if (!isCurrentMediaListener()) return;
        audioDucked = true;
        if (getGSYVideoManager() instanceof GSYVideoBaseManager) {
            ((GSYVideoBaseManager) getGSYVideoManager()).setAudioDucked(true);
        }
    }


    /**
     * 设置播放URL
     *
     * @param url           播放url
     * @param cacheWithPlay 是否边播边缓存
     * @param title         title
     * @return
     */
    public boolean setUp(String url, boolean cacheWithPlay, String title) {
        return setUp(url, cacheWithPlay, ((File) null), title);
    }


    /**
     * 设置播放URL
     *
     * @param url           播放url
     * @param cacheWithPlay 是否边播边缓存
     * @param cachePath     缓存路径，如果是M3U8或者HLS，请设置为false
     * @param mapHeadData   头部信息
     * @param title         title
     * @return
     */
    public boolean setUp(String url, boolean cacheWithPlay, File cachePath, Map<String, String> mapHeadData, String title) {
        return setUpWithHeaders(url, cacheWithPlay, cachePath, mapHeadData, title, true);
    }

    /** 16.0.0: 列表、单源在 UI 回调及缓存预查前一次性提交请求，保留四参数子类的分派。 */
    protected final boolean setUpWithHeaders(String url, boolean cacheWithPlay, File cachePath,
            Map<String, String> headers, String title, boolean changeState) {
        clearStagedHeaders();
        SourceHeaders previous = pendingHeaders;
        pendingHeaders = new SourceHeaders(url, copyHeaders(headers));
        try {
            return changeState ? setUp(url, cacheWithPlay, cachePath, title)
                : setUp(url, cacheWithPlay, cachePath, title, false);
        } finally {
            pendingHeaders = previous;
        }
    }

    protected static Map<String, String> copyHeaders(Map<String, String> source) {
        Map<String, String> copy = new HashMap<>();
        if (source == null) return copy;
        for (Map.Entry<String, String> entry : source.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        return copy;
    }

    /**
     * 设置播放URL
     *
     * @param url           播放url
     * @param cacheWithPlay 是否边播边缓存
     * @param cachePath     缓存路径，如果是M3U8或者HLS，请设置为false
     * @param title         title
     * @return
     */
    public boolean setUp(String url, boolean cacheWithPlay, File cachePath, String title) {
        return setUp(url, cacheWithPlay, cachePath, title, true);
    }

    /**
     * 设置播放URL
     *
     * @param url           播放url
     * @param cacheWithPlay 是否边播边缓存
     * @param cachePath     缓存路径，如果是M3U8或者HLS，请设置为false
     * @param title         title
     * @param changeState   是否修改状态
     * @return
     */
    protected boolean setUp(String url, boolean cacheWithPlay, File cachePath, String title, boolean changeState) {
        if (widget != null && (url == null || url.trim().isEmpty())) return false;
        SourceHeaders explicit = pendingHeaders;
        pendingHeaders = null;
        SourceHeaders staged = stagedHeaders;
        clearStagedHeaders();
        boolean stagedForUrl = staged != null && explicit == null && !TextUtils.isEmpty(url)
            && (staged.url == null || TextUtils.equals(staged.url, url));
        Object original = mPlaybackBinding;
        if (!canSetUp()) {
            if (stagedForUrl && stagedHeaders == null && original == mPlaybackBinding) {
                stagedHeaders = new SourceHeaders(url, staged.values);
            }
            return false;
        }
        if (original != mPlaybackBinding) return false;
        invalidateBinding();
        resetRenderConfig();
        retryUsed = false;
        if (explicit != null && TextUtils.equals(explicit.url, url)) {
            mMapHeadData = explicit.values;
        } else {
            // 相同地址也可能已切换账号。新请求没有头就从空快照开始，重播沿用已提交的请求。
            mMapHeadData = stagedForUrl ? staged.values : new HashMap<>();
        }
        mCache = cacheWithPlay;
        mCachePath = cachePath;
        mOriginUrl = url;
        mCurrentState = CURRENT_STATE_NORMAL;
        this.mUrl = url;
        this.mTitle = title;
        Object committed = mPlaybackBinding;
        if (widget != null) {
            // 17.0.0. Every accepted request owns a fresh header snapshot, including same-URL changes.
            wantsHostResume = false;
            if (!widget.setUp(url, cacheWithPlay, cachePath, mMapHeadData, title)) return false;
            if (changeState && useStandardSessionControls()) setStateAndUi(CURRENT_STATE_NORMAL);
        } else if (changeState) setStateAndUi(CURRENT_STATE_NORMAL);
        if (committed != mPlaybackBinding) return false;
        sourceAccepted();
        // 17.0.0. The first cellular tap precedes session creation. Warm the
        // same header-scoped cache index for both standard presentation paths.
        if (cacheWithPlay && !TextUtils.isEmpty(url) && getGSYVideoManager() instanceof GSYVideoBaseManager
            && (url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8))) {
            ((GSYVideoBaseManager) getGSYVideoManager()).probeCacheAsync(
                mContext.getApplicationContext(), cachePath, url, copyHeaders(mMapHeadData));
        }
        return true;
    }


    /**
     * 重置
     */
    public void onVideoReset() {
        if (widget != null) { release(); return; }
        mSourceBinding = new Object();
        clearStagedHeaders();
        invalidateBinding();
        setStateAndUi(CURRENT_STATE_NORMAL);
    }

    /**
     * 暂停状态
     */
    @Override
    public void onVideoPause() {
        if (widget != null) {
            wantsHostResume = false;
            widget.onVideoPause();
            return;
        }
        if (getGSYVideoManager().listener() != null && !isCurrentMediaListener()) return;
        wantsFocusResume = wantsHostResume = wantsAdResume = false;
        if (networkRetry != null) {
            cancelNetworkRetry();
            retryOnResume = true;
            setStateAndUi(CURRENT_STATE_PAUSE);
            return;
        }
        markPlaybackRequested(false);
        if (mCurrentState == CURRENT_STATE_PREPAREING) {
            mPauseBeforePrepared = true;
        }
        try {
            GSYVideoViewBridge manager = getGSYVideoManager();
            // 14.1.0 / #4268: Buffering is resumable even when the backend
            // temporarily reports isPlaying=false; pause its playback intent too.
            if (manager != null && (mCurrentState == CURRENT_STATE_PLAYING
                || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START
                || manager.isPlaying())) {
                if (mCurrentState != CURRENT_STATE_PAUSE) {
                    pausedSeek = false;
                    mCurrentPosition = manager.getCurrentPosition();
                }
                manager.pause();
                setStateAndUi(CURRENT_STATE_PAUSE);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 恢复暂停状态
     */
    @Override
    public void onVideoResume() {
        if (widget != null) {
            widget.onVideoResume();
            return;
        }
        onVideoResume(true);
    }

    /**
     * 恢复暂停状态
     *
     * @param seek 是否产生seek动作
     */
    @Override
    public void onVideoResume(boolean seek) {
        if (widget != null) {
            widget.onVideoResume(seek);
            return;
        }
        if (!isCurrentMediaListener() || hostPaused || adPaused) return;
        mPauseBeforePrepared = false;
        if (retryOnResume) {
            retryOnResume = false;
            setSeekOnStart(mCurrentPosition);
            startPlayLogic();
            return;
        }
        if (mCurrentState == CURRENT_STATE_PREPAREING) {
            markPlaybackRequested(mStartAfterPrepared && !focusDenied);
            return;
        }
        if (mCurrentState == CURRENT_STATE_PAUSE) {
            try {
                if (mCurrentPosition >= 0 && getGSYVideoManager() != null) {
                    if (!requestPlaybackFocus()) return;
                    if (!mHadPlay && mHadPrepared) {
                        startAfterPrepared();
                        return;
                    }
                    if (seek && !pausedSeek) getGSYVideoManager().seekTo(mCurrentPosition);
                    pausedSeek = false;
                    getGSYVideoManager().start();
                    setStateAndUi(CURRENT_STATE_PLAYING);
                    mCurrentPosition = 0;
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * 处理因切换网络而导致的问题
     */
    protected void netWorkErrorLogic() {
        mCurrentPosition = getCurrentPositionWhenPlaying();
        retryUsed = true;
        getGSYVideoManager().releaseMediaPlayer();
        scheduleRetry(mCurrentPosition);
    }

    private void scheduleRetry(long position) {
        final Object binding = mPlaybackBinding;
        cancelNetworkRetry();
        networkRetry = new Runnable() {
            @Override
            public void run() {
                if (networkRetry != this || binding != mPlaybackBinding || !isCurrentMediaListener()) return;
                networkRetry = null;
                if (hostPaused || mPauseBeforePrepared || mCurrentState == CURRENT_STATE_PAUSE) return;
                setSeekOnStart(position);
                startPlayLogic();
            }
        };
        postDelayed(networkRetry, 500);
    }

    // 16.0.0: 已提交的源与播放状态分开计数，窗口返回后被拒绝的请求不能触发起播。
    private long sourceRevision;

    protected final void sourceAccepted() {
        mSourceBinding = new Object();
        sourceRevision++;
    }

    public final long getSourceRevision() {
        return sourceRevision;
    }

    public final long getSetupDelayMs() {
        long elapsed = System.currentTimeMillis() - mSaveChangeViewTIme;
        return elapsed >= 0 && elapsed < CHANGE_DELAY_TIME && isCurrentMediaListener()
            ? CHANGE_DELAY_TIME - elapsed : 0;
    }

    public boolean canSetUp() {
        return getSetupDelayMs() == 0;
    }

    /** 多实例重写 canSetUp 时需要候选标记。试探期间不持久修改当前列表项。 */
    public final boolean canSetUp(String tag, int position) {
        String oldTag = mPlayTag;
        int oldPosition = mPlayPosition;
        Object binding = mPlaybackBinding;
        try {
            mPlayTag = tag;
            mPlayPosition = position;
            return canSetUp() && binding == mPlaybackBinding;
        } finally {
            if (binding == mPlaybackBinding) {
                mPlayTag = oldTag;
                mPlayPosition = oldPosition;
            }
        }
    }

    /**
     * 保留旧错误处理扩展点。默认不删除缓存文件。
     */
    protected void deleteCacheFileWhenError() {
        // 15.0.0 之后：播放错误不足以证明文件损坏。仅显式 clearCurrentCache 删除缓存。
        mUrl = mOriginUrl;
    }

    @Override
    public void onPrepared() {
        if (widget != null) return; // The controller owns start intent and callbacks.

        if (mCurrentState != CURRENT_STATE_PREPAREING) return;

        Object binding = mPlaybackBinding;
        boolean previouslyPaused = mPauseBeforePrepared;
        mHadPrepared = true;

        if (mVideoAllCallBack != null && isCurrentMediaListener()) {
            Debuger.printfLog("onPrepared");
            mVideoAllCallBack.onPrepared(mOriginUrl, mTitle, this);
        }

        // 允许业务在回调内释放、切源或把同一会话交给全屏副本。
        GSYVideoView owner = playbackOwner(binding);
        if (owner == null || owner.mCurrentState != CURRENT_STATE_PREPAREING) return;
        if (!owner.mStartAfterPrepared || owner.focusDenied || owner.hostPaused || owner.adPaused || owner.wantsFocusResume
            || (!previouslyPaused && owner.mPauseBeforePrepared)) {
            boolean resumeAfterHost = owner.wantsHostResume;
            boolean resumeAfterAd = owner.wantsAdResume;
            boolean resumeAfterFocus = owner.wantsFocusResume;
            owner.mPauseBeforePrepared = false;
            owner.setStateAndUi(CURRENT_STATE_PAUSE);
            if (owner.mPlaybackBinding != binding || !owner.isCurrentMediaListener()) return;
            owner.onVideoPause();
            owner.wantsHostResume = resumeAfterHost;
            owner.wantsAdResume = resumeAfterAd;
            owner.wantsFocusResume = resumeAfterFocus;
            return;
        }
        owner.startAfterPrepared();
    }

    @Override
    public void onAutoCompletion() {
        if (widget != null) return; // Let playlist overrides consume the transition before retiring the UI.
        invalidateBinding();
        Object binding = mPlaybackBinding;
        setStateAndUi(CURRENT_STATE_AUTO_COMPLETE);
        if (binding != mPlaybackBinding) return;

        mSaveChangeViewTIme = 0;
        mCurrentPosition = 0;

        releaseRenderView();
        if (mTextureViewContainer.getChildCount() > 0) {
            mTextureViewContainer.removeAllViews();
        }

        if (!mIfCurrentIsFullscreen && isCurrentMediaListener())
            getGSYVideoManager().setLastListener(null);

        stopPlaybackResources();
        mHadPlay = false;

        if (mVideoAllCallBack != null && isCurrentMediaListener()) {
            Debuger.printfLog("onAutoComplete");
            mVideoAllCallBack.onAutoComplete(mOriginUrl, mTitle, this);
        }
    }

    @Override
    public void onCompletion() {
        invalidateBinding();
        completedBinding = mPlaybackBinding;
        Object binding = mPlaybackBinding;
        releaseRenderView();
        setStateAndUi(CURRENT_STATE_NORMAL);
        if (binding != mPlaybackBinding) return;

        mSaveChangeViewTIme = 0;
        mCurrentPosition = 0;

        if (mTextureViewContainer.getChildCount() > 0) {
            mTextureViewContainer.removeAllViews();
        }

        if (isCurrentMediaListener()) {
            getGSYVideoManager().setCurrentVideoHeight(0);
            getGSYVideoManager().setCurrentVideoWidth(0);
            if (!mIfCurrentIsFullscreen) {
                getGSYVideoManager().setListener(null);
                getGSYVideoManager().setLastListener(null);
            }
        }

        stopPlaybackResources();
        mHadPlay = false;

        if (mVideoAllCallBack != null) {
            Debuger.printfLog("onComplete");
            mVideoAllCallBack.onComplete(mOriginUrl, mTitle, this);
        }
    }

    @Override
    public void onSeekComplete() {
        Debuger.printfLog("onSeekComplete");
    }

    @Override
    public void onError(int what, int extra) {

        if (mNetChanged && !retryUsed && isCurrentMediaListener()
            && !mPauseBeforePrepared && !hostPaused && mCurrentState != CURRENT_STATE_PAUSE) {
            mNetChanged = false;
            netWorkErrorLogic();
            if (mVideoAllCallBack != null) {
                mVideoAllCallBack.onPlayError(mOriginUrl, mTitle, this, what, extra);
            }
            return;
        }

        if (what != 38 && what != -38) {
            invalidateBinding();
            Object binding = mPlaybackBinding;
            setStateAndUi(CURRENT_STATE_ERROR);
            // 业务 onStateChanged 可能已同步绑定下一条视频。
            if (binding != mPlaybackBinding) return;
            deleteCacheFileWhenError();
            if (mVideoAllCallBack != null) {
                mVideoAllCallBack.onPlayError(mOriginUrl, mTitle, this, what, extra);
            }
        }
    }

    @Override
    public void onInfo(int what, int extra) {
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
            // 14.1.0 / #4268: Buffer events only wrap PLAYING. Repeated or late
            // notifications must not replace a newer pause/resume decision.
            if (mHadPlay && mCurrentState == CURRENT_STATE_PLAYING) {
                mBackUpPlayingBufferState = mCurrentState;
                setStateAndUi(CURRENT_STATE_PLAYING_BUFFERING_START);
            }

        } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
            if (mBackUpPlayingBufferState != -1) {
                if (mHadPlay && mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START)
                    setStateAndUi(mBackUpPlayingBufferState);

                mBackUpPlayingBufferState = -1;
            }
        } else if (what == getGSYVideoManager().getRotateInfoFlag()) {
            mRotate = extra;
            Debuger.printfLog("Video Rotate Info " + extra);
            if (mTextureView != null)
                mTextureView.setRotation(mRotate);
        }
    }

    @Override
    public void onVideoSizeChanged() {
        int mVideoWidth = getGSYVideoManager().getCurrentVideoWidth();
        int mVideoHeight = getGSYVideoManager().getCurrentVideoHeight();
        if (mVideoWidth != 0 && mVideoHeight != 0 && mTextureView != null) {
            mTextureView.requestLayout();
        }
    }

    @Override
    protected void setDisplay(Surface surface) {
        if (isCurrentMediaListener()) getGSYVideoManager().setDisplay(surface);
    }

    @Override
    protected void detachSurface(Surface surface) {
        if (getGSYVideoManager() instanceof GSYVideoBaseManager) {
            // 管理器按原 Surface 身份原子判断，失效宿主不能清空新输出。
            releaseSurface(surface);
        } else if (isCurrentMediaListener()) {
            super.detachSurface(surface);
        }
    }

    @Override
    protected void releaseSurface(Surface surface) {
        getGSYVideoManager().releaseSurface(surface);
    }

    /**
     * 清除当前缓存
     */
    public void clearCurrentCache() {
        if (getGSYVideoManager().isCacheFile() && mCache) {
            //是否为缓存文件
            Debuger.printfError("Clear current media cache");
            mUrl = mOriginUrl;
            getGSYVideoManager().clearCache(mContext, mCachePath, mOriginUrl);
        } else if (mUrl != null && mUrl.contains("127.0.0.1")) {
            getGSYVideoManager().clearCache(getContext(), mCachePath, mOriginUrl);
        }

    }

    /**
     * 获取当前播放进度
     */
    public long getCurrentPositionWhenPlaying() {
        if (widget != null) return widget.getCurrentPositionWhenPlaying();
        long position = 0;
        if (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PAUSE
            || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START) {
            try {
                position = getGSYVideoManager().getCurrentPosition();
            } catch (Exception e) {
                e.printStackTrace();
                return position;
            }
        }
        if (position == 0 && mCurrentPosition > 0) {
            return mCurrentPosition;
        }
        return position;
    }

    /**
     * 获取当前总时长
     */
    public long getDuration() {
        if (widget != null) return widget.getDuration();
        long duration = 0;
        try {
            duration = getGSYVideoManager().getDuration();
        } catch (Exception e) {
            e.printStackTrace();
            return duration;
        }
        return duration;
    }

    /**
     * 释放吧
     */
    public void release() {
        if (widget != null) {
            clearStagedHeaders();
            wantsHostResume = false;
            mSourceBinding = new Object();
            invalidateBinding();
            widget.release();
            return;
        }
        mSourceBinding = new Object();
        clearStagedHeaders();
        invalidateBinding();
        mSaveChangeViewTIme = 0;
        boolean current = isCurrentMediaListener();
        stopPlaybackResources();
        releaseRenderView();
        releaseAudioFocusManager();
        // 业务 onComplete 可同步复用同一 View，释放动作必须已完成。
        if (current && isCurrentMediaListener()) releaseVideos();
    }

    /**
     * prepared成功之后会开始播放
     */
    public void startAfterPrepared() {
        if (widget != null) {
            if (widget.getController() == null) startPlayLogic();
            else onVideoResume();
            return;
        }

        if (!mHadPrepared) {
            prepareVideo();
            return;
        }
        if (!isCurrentMediaListener() || hostPaused || adPaused) return;
        suppressPlayback(PlaybackSnapshot.Suppression.PRELOAD, false);
        if (!requestPlaybackFocus()) {
            markPlaybackRequested(false);
            setStateAndUi(CURRENT_STATE_PAUSE);
            return;
        }

        Object binding = mPlaybackBinding;
        // 16.0.0: starting MediaPlayer audio-only then adding video can cause an
        // implicit seek and ongoing late frames. No wait for audio-only or hidden hosts.
        GSYVideoView owner;
        boolean createdOutput = false;
        try {
            if (Build.VERSION.SDK_INT >= 26 && usesTextureOutput()
                    && mTextureViewContainer != null && mTextureViewContainer.isShown()
                    && mTextureViewContainer.isHardwareAccelerated()
                    && getGSYVideoManager().getPlayer() instanceof SystemPlayerManager) {
                addTextureView();
                createdOutput = true;
                if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
                bindInitialVideoTexture();
                if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
            }
            if (getGSYVideoManager() != null) {
                getGSYVideoManager().start();
            }

            // A PLAYING callback can synchronously transfer the very same
            // session, release it, or reuse this view for another source.
            owner = playbackOwner(binding);
            if (owner == null) return;
            owner.setStateAndUi(CURRENT_STATE_PLAYING);
            owner = playbackOwner(binding);
            if (owner == null) return;
            if (owner.mSeekOnStart > 0) {
                long position = owner.mSeekOnStart;
                owner.mSeekOnStart = 0;
                owner.getGSYVideoManager().seekTo(position);
                owner = playbackOwner(binding);
                if (owner == null) return;
            }
        } catch (Exception e) {
            GSYVideoView current = playbackOwner(binding);
            if (current != null) current.onError(1, 1);
            return;
        }

        if (owner == this ? !createdOutput : owner.mTextureView == null) {
            owner.addTextureView();
            owner = playbackOwner(binding);
            if (owner == null) return;
        }
        owner.finishPreparedStart(binding);
    }

    private GSYVideoView playbackOwner(Object binding) {
        GSYMediaPlayerListener listener = getGSYVideoManager().listener();
        if (!(listener instanceof GSYVideoView)) return null;
        GSYVideoView owner = (GSYVideoView) listener;
        return owner.mPlaybackBinding == binding && owner.isCurrentMediaListener() ? owner : null;
    }

    private void finishPreparedStart(Object binding) {
        createNetWorkState();

        listenerNetWorkState();

        mHadPlay = true;

        if (mTextureView != null) {
            mTextureView.onResume();
        }

        if (mPauseBeforePrepared) {
            boolean resumeAfterFocus = wantsFocusResume;
            boolean resumeAfterHost = wantsHostResume;
            boolean resumeAfterAd = wantsAdResume;
            mPauseBeforePrepared = false;
            onVideoPause();
            if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
            wantsFocusResume = resumeAfterFocus;
            wantsHostResume = resumeAfterHost;
            wantsAdResume = resumeAfterAd;
        }
    }

    protected boolean isCurrentMediaListener() {
        return getGSYVideoManager().listener() == this;
    }

    /**
     * 创建网络监听
     */
    protected void createNetWorkState() {
        if (mNetInfoModule == null) {
            mNetInfoModule = new NetInfoModule(mContext.getApplicationContext(), new NetInfoModule.NetChangeListener() {
                @Override
                public void changed(String state) {
                    if (!mNetSate.equals(state)) {
                        Debuger.printfError("******* change network state ******* " + state);
                        mNetChanged = true;
                    }
                    mNetSate = state;
                }
            });
            mNetSate = mNetInfoModule.getCurrentConnectionType();
        }
    }

    /**
     * 监听网络状态
     */
    protected void listenerNetWorkState() {
        if (mNetInfoModule != null) {
            mNetInfoModule.onHostResume();
        }
    }

    /**
     * 取消网络监听
     */
    protected void unListenerNetWorkState() {
        if (mNetInfoModule != null) {
            mNetInfoModule.onHostPause();
        }
    }

    /**
     * 释放网络监听
     */
    protected void releaseNetWorkState() {
        if (mNetInfoModule != null) {
            // 17.0.0: detach the view listener as well as the registered broadcast receiver.
            mNetInfoModule.onHostDestroy();
            mNetInfoModule = null;
        }
    }

    /************************* 需要继承处理部分 *************************/

    /**
     * 退出全屏
     *
     * @return 是否在全屏界面
     */
    protected abstract boolean backFromFull(Context context);

    /**
     * 释放播放器
     */
    protected abstract void releaseVideos();

    /**
     * 设置播放显示状态
     *
     * @param state
     */
    protected abstract void setStateAndUi(int state);

    /**
     * 获取管理器桥接的实现
     */
    public abstract GSYVideoViewBridge getGSYVideoManager();

    /**
     * 当前UI
     */
    public abstract int getLayoutId();

    /**
     * 开始播放
     */
    public abstract void startPlayLogic();


    /************************* 公开接口 *************************/

    /**
     * 获取当前播放状态
     */
    public int getCurrentState() {
        if (widget != null) return widget.getCurrentState();
        return mCurrentState;
    }

    /**
     * 根据状态判断是否播放中
     */
    public boolean isInPlayingState() {
        if (widget != null) return widget.isInPlayingState();
        return (mCurrentState >= 0 && mCurrentState != CURRENT_STATE_NORMAL
            && mCurrentState != CURRENT_STATE_AUTO_COMPLETE && mCurrentState != CURRENT_STATE_ERROR);
    }

    /**
     * 播放tag防止错误，因为普通的url也可能重复
     */
    public String getPlayTag() {
        return mPlayTag;
    }

    /**
     * 播放tag防止错误，因为普通的url也可能重复
     *
     * @param playTag 保证不重复就好
     */
    public void setPlayTag(String playTag) {
        this.mPlayTag = playTag;
        if (widget != null) widget.setPlayTag(playTag);
    }


    public int getPlayPosition() {
        return mPlayPosition;
    }

    /**
     * 设置播放位置防止错位
     */
    public void setPlayPosition(int playPosition) {
        this.mPlayPosition = playPosition;
        if (widget != null) widget.setPlayPosition(playPosition);
    }

    /**
     * 网络速度
     * 注意，这里如果是开启了缓存，因为读取本地代理，缓存成功后还是存在速度的
     * 再打开已经缓存的本地文件，网络速度才会回0.因为是播放本地文件了
     */
    public long getNetSpeed() {
        if (widget != null) {
            PlaybackMetrics metrics = widget.metrics();
            return metrics == null ? 0 : metrics.getNetSpeed();
        }
        return getGSYVideoManager().getNetSpeed();
    }

    /**
     * 网络速度
     * 注意，这里如果是开启了缓存，因为读取本地代理，缓存成功后还是存在速度的
     * 再打开已经缓存的本地文件，网络速度才会回0.因为是播放本地文件了
     */
    public String getNetSpeedText() {
        long speed = getNetSpeed();
        return getTextSpeed(speed);
    }

    public long getSeekOnStart() {
        return mSeekOnStart;
    }

    /**
     * 从哪里开始播放
     * 目前有时候前几秒有跳动问题，毫秒
     * 需要在startPlayLogic之前，即播放开始之前
     */
    public void setSeekOnStart(long seekOnStart) {
        this.mSeekOnStart = seekOnStart;
        if (widget != null) widget.setSeekOnStart(seekOnStart);
    }

    /**
     * 缓冲进度/缓存进度
     */
    public int getBuffterPoint() {
        PlaybackMetrics metrics = widget == null ? null : widget.metrics();
        int polled = metrics == null ? -1 : metrics.getBufferedPercentage();
        return polled >= 0 ? polled : mBufferPoint;
    }

    /**
     * 是否全屏
     */
    public boolean isIfCurrentIsFullscreen() {
        if (widget != null) return widget.isIfCurrentIsFullscreen();
        return mIfCurrentIsFullscreen;
    }

    public void setIfCurrentIsFullscreen(boolean ifCurrentIsFullscreen) {
        this.mIfCurrentIsFullscreen = ifCurrentIsFullscreen;
    }

    public boolean isLooping() {
        return mLooping;
    }

    /**
     * 设置循环
     */
    public void setLooping(boolean looping) {
        this.mLooping = looping;
        if (widget != null) widget.setLooping(looping);
    }


    /**
     * 设置播放过程中的回调
     *
     * @param mVideoAllCallBack
     */
    public void setVideoAllCallBack(VideoAllCallBack mVideoAllCallBack) {
        this.mVideoAllCallBack = mVideoAllCallBack;
        if (widget != null) widget.setVideoAllCallBack(mVideoAllCallBack);
    }

    public float getSpeed() {
        if (widget != null) return widget.getSpeed();
        return mSpeed;
    }

    /**
     * 播放速度
     */
    public void setSpeed(float speed) {
        setSpeed(speed, false, true);
    }

    /**
     * 播放速度
     *
     * @param speed      速度
     * @param soundTouch 是否对6.0下开启变速不变调
     */
    public void setSpeed(float speed, boolean soundTouch) {
        setSpeed(speed, soundTouch, true);
    }

    /**
     * 播放速度
     *
     * @param speed        速度
     * @param soundTouch   是否对6.0下开启变速不变调
     * @param workRightNow 是否立刻生效
     */
    public void setSpeed(float speed, boolean soundTouch, boolean workRightNow) {
        if (!GSYModel.isValidSpeed(speed)) return;
        this.mSpeed = speed;
        this.mSoundTouch = soundTouch;
        if (widget != null) {
            if (workRightNow || widget.getController() == null) widget.setSpeed(speed);
            return;
        }
        if (workRightNow && isCurrentMediaListener()) {
            getGSYVideoManager().setSpeed(speed, soundTouch);
        }
    }

    /**
     * 播放中生效的播放数据
     *
     * @param speed
     * @param soundTouch
     */
    public void setSpeedPlaying(float speed, boolean soundTouch) {
        if (!GSYModel.isValidSpeed(speed)) return;
        // 16.0.0: 更新配置一次，只下发播放期命令，避免 IJK / Media3 / Ali 重复变速。
        setSpeed(speed, soundTouch, false);
        if (widget != null) { widget.setSpeed(speed); return; }
        if (isCurrentMediaListener()) getGSYVideoManager().setSpeedPlaying(speed, soundTouch);
    }

    public boolean isShowPauseCover() {
        return mShowPauseCover;
    }

    /**
     * 是否需要加载显示暂停的cover图片
     * 打开状态下，暂停退到后台，再回到前台不会显示黑屏，但可以对某些机型有概率出现OOM
     * 关闭情况下，暂停退到后台，再回到前台显示黑屏
     * 目前某些特定情况可能会出现切换视频时黑屏：
     * https://github.com/CarGuo/GSYVideoPlayer/issues/1757#issuecomment-751981100
     *
     * @param showPauseCover 默认true
     */
    public void setShowPauseCover(boolean showPauseCover) {
        this.mShowPauseCover = showPauseCover;
    }

    /**
     * seekto what you want
     */
    public void seekTo(long position) {
        if (widget != null) { widget.seekTo(position); return; }
        try {
            if (isCurrentMediaListener() && position >= 0) {
                getGSYVideoManager().seekTo(position);
                if (mCurrentState == CURRENT_STATE_PAUSE) {
                    pausedSeek = true;
                    mCurrentPosition = position;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public boolean isStartAfterPrepared() {
        return mStartAfterPrepared;
    }

    /**
     * 准备成功之后立即播放
     *
     * @param startAfterPrepared 默认true，false的时候需要在prepared后调用startAfterPrepared()
     */
    public void setStartAfterPrepared(boolean startAfterPrepared) {
        this.mStartAfterPrepared = startAfterPrepared;
        if (widget != null) widget.setStartAfterPrepared(startAfterPrepared);
    }

    public boolean isReleaseWhenLossAudio() {
        return mReleaseWhenLossAudio;
    }

    /**
     * 长时间失去音频焦点，暂停播放器
     *
     * @param releaseWhenLossAudio 默认true，false的时候只会暂停
     */
    public void setReleaseWhenLossAudio(boolean releaseWhenLossAudio) {
        this.mReleaseWhenLossAudio = releaseWhenLossAudio;
    }

    public Map<String, String> getMapHeadData() {
        return mMapHeadData;
    }

    /**
     * 为下一次普通 setUp 预置请求头。已提交的源和它的缓存身份保持一致。
     *
     * @param headData
     */
    public void setMapHeadData(Map<String, String> headData) {
        // 16.0.0: 正在播放时，下一次 setUp 被拒绝不能改掉现有请求的身份。
        stagedHeaders = new SourceHeaders(null, copyHeaders(headData));
    }

    public String getOverrideExtension() {
        return mOverrideExtension;
    }

    /**
     * 是否需要覆盖拓展类型，目前只针对exoPlayer内核模式有效
     *
     * @param overrideExtension 比如传入 m3u8,mp4,avi 等类型
     */
    public void setOverrideExtension(String overrideExtension) {
        this.mOverrideExtension = overrideExtension;
        if (widget != null) widget.setOverrideExtension(overrideExtension);
    }

    /**
     * 获取音频管理器，用于音量控制等操作
     * @return AudioManager实例，可能为null
     */
    protected AudioManager getAudioManager() {
        return mAudioFocusManager != null ? mAudioFocusManager.getAudioManager() : null;
    }

    /**
     * 释放音频焦点管理器资源，防止内存泄漏
     */
    protected void releaseAudioFocusManager() {
        if (mAudioFocusManager != null) {
            mAudioFocusManager.release();
            mAudioFocusManager = null;
        }
    }

    // 17.0.0. A session provided by a host (including Compose) has its own output
    // lifetime. It does not participate in the single-active-listener View policy.
    protected com.shuyu.gsyvideoplayer.video.SessionWidget widget;
    public com.shuyu.gsyvideoplayer.core.PlaybackController getController() {
        if (widget != null) return widget.getController();
        GSYVideoViewBridge owner = getGSYVideoManager();
        return owner instanceof GSYVideoBaseManager && owner.listener() == this
            ? ((GSYVideoBaseManager) owner).getController() : null;
    }
    /** Compose owns its chrome. A standard View keeps its layout and gesture listeners. */
    protected boolean useStandardSessionControls() { return false; }

    protected com.shuyu.gsyvideoplayer.video.SessionWidget sessionWidget() {
        if (widget == null) {
            if (isCurrentMediaListener()) release();
            widget = new com.shuyu.gsyvideoplayer.video.SessionWidget(getContext());
            widget.setCallbackOwner(this);
            widget.setVideoAllCallBack(mVideoAllCallBack);
            widget.setHostPaused(hostPaused);
            widget.setPauseWhenAudioDucked(mPauseWhenAudioDucked);
            widget.setMuteWhenInline(muteWhenInline);
            if (requestedOutput != null) widget.setVideoOutput(requestedOutput);
            else applySessionRenderOptions();
            if (useStandardSessionControls() && mTextureViewContainer != null) {
                mTextureViewContainer.addView(widget, 0, new ViewGroup.LayoutParams(-1, -1));
            } else {
                for (int i = 0; i < getChildCount(); i++) getChildAt(i).setVisibility(GONE);
                addView(widget, new android.widget.FrameLayout.LayoutParams(-1, -1));
            }
        }
        return widget;
    }
    public void setController(com.shuyu.gsyvideoplayer.core.PlaybackController external) {
        if (external == null && widget == null) return;
        if (external != null && external.isReleased()) throw new IllegalArgumentException("Released session");
        if (external != null && widget == null && getController() == external) return;
        if (widget != null && widget.getController() == external) return;
        wantsHostResume = false;
        invalidateBinding();
        sessionWidget().setController(external);
    }
    public void setEngineFactory(com.shuyu.gsyvideoplayer.core.PlaybackEngine.Factory factory) {
        if (factory == null) throw new IllegalArgumentException("Missing engine factory");
        sessionWidget().setEngineFactory(factory);
    }
    private com.shuyu.gsyvideoplayer.ui.VideoOutput requestedOutput;
    private com.shuyu.gsyvideoplayer.ui.VideoSurface sessionSurface;

    @Override public GSYRenderView getRenderProxy() {
        return widget == null ? super.getRenderProxy() : widget.getRenderProxy();
    }

    private void applySessionRenderOptions() {
        if (widget != null && requestedOutput == null)
            widget.setRenderOptions(this, mRotate, mEffectFilter, mMatrixGL, mRenderer, mMode);
    }

    @Override public void setEffectFilter(GSYVideoGLView.ShaderInterface filter) {
        super.setEffectFilter(filter);
        applySessionRenderOptions();
    }

    @Override public void setCustomGLRenderer(GSYVideoGLViewBaseRender renderer) {
        super.setCustomGLRenderer(renderer);
        applySessionRenderOptions();
    }

    @Override public void setMatrixGL(float[] matrix) {
        super.setMatrixGL(matrix == null ? null : matrix.clone());
        applySessionRenderOptions();
    }

    @Override public void setGLRenderMode(int mode) {
        super.setGLRenderMode(mode);
        applySessionRenderOptions();
    }

    /** 17.0.0. Changing output does not select a backend or replace the host controls. */
    public void setVideoOutput(com.shuyu.gsyvideoplayer.ui.VideoOutput output) {
        if (output == null) throw new IllegalArgumentException("Missing output");
        requestedOutput = output;
        if (widget != null) widget.setVideoOutput(output);
        else if (sessionSurface != null) sessionSurface.setVideoOutput(output);
        else if (getController() != null && mTextureViewContainer != null) addTextureView();
    }

    @Override protected void inheritRenderConfig(GSYTextureRenderView source) {
        super.inheritRenderConfig(source);
        if (source instanceof GSYVideoView) requestedOutput = ((GSYVideoView) source).requestedOutput;
    }

    @Override protected void addTextureView() {
        if (widget != null) return;
        com.shuyu.gsyvideoplayer.core.PlaybackController active =
            requestedOutput == null ? null : getController();
        if (active == null || mTextureViewContainer == null) {
            super.addTextureView();
            return;
        }
        releaseRenderViewForTransfer();
        sessionSurface = new com.shuyu.gsyvideoplayer.ui.VideoSurface(getContext(), requestedOutput);
        mTextureViewContainer.removeAllViews();
        mTextureViewContainer.addView(sessionSurface, new android.widget.FrameLayout.LayoutParams(-1, -1));
        sessionSurface.setController(active);
    }

    private void detachSessionOutput() {
        if (sessionSurface == null) return;
        com.shuyu.gsyvideoplayer.ui.VideoSurface previous = sessionSurface;
        sessionSurface = null;
        previous.setController(null);
        if (previous.getParent() instanceof ViewGroup) ((ViewGroup) previous.getParent()).removeView(previous);
    }
    @Override protected void releaseRenderView() {
        detachSessionOutput();
        super.releaseRenderView();
    }
    @Override protected void releaseRenderViewForTransfer() {
        detachSessionOutput();
        super.releaseRenderViewForTransfer();
    }

    /** The optional session UI, or null for a normal/custom layout. Reading never switches modes. */
    public com.shuyu.gsyvideoplayer.ui.PlayerView getPlayerView() {
        return widget == null ? null : widget.getPlayerView();
    }
    public boolean backFromWindowFull() {
        return widget != null && widget.backFromWindowFull();
    }
    public void setNeedMute(boolean value) {
        if (widget != null) widget.setNeedMute(value);
        else if (getGSYVideoManager() instanceof GSYVideoBaseManager)
            ((GSYVideoBaseManager) getGSYVideoManager()).setNeedMute(value);
    }
}
