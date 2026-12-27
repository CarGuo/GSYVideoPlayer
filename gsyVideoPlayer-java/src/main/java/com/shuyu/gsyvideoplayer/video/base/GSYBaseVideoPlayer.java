package com.shuyu.gsyvideoplayer.video.base;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Point;
import android.os.Handler;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.transition.TransitionManager;

import com.shuyu.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager;
import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.view.GSYTextureView;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.OrientationOption;
import com.shuyu.gsyvideoplayer.utils.OrientationUtils;
import com.shuyu.gsyvideoplayer.view.SmallVideoTouch;
import com.shuyu.gsyvideoplayer.video.SessionWidget;

import java.lang.reflect.Constructor;

import static com.shuyu.gsyvideoplayer.utils.CommonUtil.getActionBarHeight;
import static com.shuyu.gsyvideoplayer.utils.CommonUtil.getStatusBarHeight;
import static com.shuyu.gsyvideoplayer.utils.CommonUtil.hideNavKey;
import static com.shuyu.gsyvideoplayer.utils.CommonUtil.hideSupportActionBar;
import static com.shuyu.gsyvideoplayer.utils.CommonUtil.showNavKey;
import static com.shuyu.gsyvideoplayer.utils.CommonUtil.showSupportActionBar;

/**
 * 处理全屏和小屏幕逻辑
 * Created by shuyu on 2016/11/17.
 */

public abstract class GSYBaseVideoPlayer extends GSYVideoControlView {

    // 16.0.0: 动画标志不是窗口所有权。原播放页和全屏克隆体共同持有一次入场记录。
    private FullscreenWindow fullscreenWindow;

    private final class FullscreenWindow {
        final Context context;
        final int visibility;
        final boolean restoreNav, restoreAction, restoreStatus;
        GSYBaseVideoPlayer clone;
        boolean exiting;

        FullscreenWindow(Context context, boolean actionBar, boolean statusBar) {
            this.context = context;
            Window window = CommonUtil.getActivityNestWrapper(context).getWindow();
            visibility = window.getDecorView().getSystemUiVisibility();
            restoreNav = mHideKey;
            androidx.appcompat.app.AppCompatActivity activity = CommonUtil.getAppCompActivity(context);
            androidx.appcompat.app.ActionBar bar = actionBar && activity != null ? activity.getSupportActionBar() : null;
            restoreAction = bar != null && bar.isShowing();
            restoreStatus = statusBar && (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN) == 0;
        }

        void finish() {
            if (fullscreenWindow != this) return;
            fullscreenWindow = null;
            if (clone != null) {
                clone.fullscreenWindow = null;
                clone.mIfCurrentIsFullscreen = false;
            }
            releaseOrientation();
            mFullAnimEnd = true;
            mIfCurrentIsFullscreen = false;
            if (restoreNav) showNavKey(context, visibility);
            showSupportActionBar(context, restoreAction, restoreStatus);
            if (getFullscreenButton() != null) getFullscreenButton().setImageResource(getEnlargeImageRes());
            if (clone != null && mVideoAllCallBack != null) {
                mVideoAllCallBack.onQuitFullscreen(mOriginUrl, mTitle, GSYBaseVideoPlayer.this);
            }
        }
    }

    //保存系统状态ui
    protected int mSystemUiVisibility;

    //当前item框的屏幕位置
    protected int[] mListItemRect;

    //当前item的大小
    protected int[] mListItemSize;

    //是否需要在利用window实现全屏幕的时候隐藏actionbar
    protected boolean mActionBar = false;

    //是否需要在利用window实现全屏幕的时候隐藏statusbar
    protected boolean mStatusBar = false;

    //是否使用全屏动画效果
    protected boolean mShowFullAnimation = true;

    //是否自动旋转
    protected boolean mRotateViewAuto = true;

    //旋转使能后是否跟随系统设置
    protected boolean mRotateWithSystem = true;

    //当前全屏是否锁定全屏
    protected boolean mLockLand = false;

    //是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏，注意，这时候默认旋转无效
    //这个标志为和 mLockLand 冲突，需要和 OrientationUtils  使用
    protected boolean mAutoFullWithSize = false;

    //是否需要初始化内部 OrientationUtils
    protected boolean mNeedOrientationUtils = true;

    //是否需要竖屏全屏的时候判断状态栏
    protected boolean isNeedAutoAdaptation = false;

    //全屏动画是否结束了
    protected boolean mFullAnimEnd = true;

    //小窗口关闭按键
    protected View mSmallClose;

    //旋转工具类
    protected OrientationUtils mOrientationUtils;

    private boolean mIsOnlyRotateLand = false;
    //全屏返回监听，如果设置了，默认返回无效
    protected View.OnClickListener mBackFromFullScreenListener;
    protected Handler mInnerHandler = new Handler();

    public GSYBaseVideoPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public GSYBaseVideoPlayer(Context context) {
        super(context);
    }

    public GSYBaseVideoPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public GSYBaseVideoPlayer(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void init(Context context) {
        super.init(context);
        mSmallClose = findViewById(R.id.small_close);
    }


    @Override
    public void onBackFullscreen() {
        if (widget != null) { widget.backFromWindowFull(); return; }
        clearFullscreenLayout();
    }

    // 17.0.0. The public subtitle APIs and session output follow the same clock
    // even while the inline layout is hidden or a different window owns playback.
    @Override protected SessionWidget sessionWidget() {
        boolean first = widget == null;
        SessionWidget value = super.sessionWidget();
        if (first) {
            value.setSubtitleOverlay(mSubtitleController, mSubtitleView);
            value.setBackListener(mBackFromFullScreenListener);
            value.setThumbPlay(mThumbPlay);
        }
        return value;
    }

    @Override public void setThumbPlay(boolean enabled) {
        super.setThumbPlay(enabled);
        if (widget != null) widget.setThumbPlay(enabled);
    }

    @Override protected void initSubtitleView(Context context) {
        super.initSubtitleView(context);
        if (widget != null) widget.setSubtitleOverlay(mSubtitleController, mSubtitleView);
    }

    @Override protected void releaseSubtitleController() {
        if (widget != null) widget.setSubtitleOverlay(null, null);
        super.releaseSubtitleController();
    }

    /**
     * 小窗口
     **/
    @Override
    protected void setSmallVideoTextureView() {
        if (mProgressBar != null) {
            mProgressBar.setOnTouchListener(null);
            mProgressBar.setVisibility(INVISIBLE);
        }
        if (mFullscreenButton != null) {
            mFullscreenButton.setOnTouchListener(null);
            mFullscreenButton.setVisibility(INVISIBLE);
        }
        if (mCurrentTimeTextView != null) {
            mCurrentTimeTextView.setVisibility(INVISIBLE);
        }
        if (mTextureViewContainer != null) {
            mTextureViewContainer.setOnClickListener(null);
        }
        if (mSmallClose != null) {
            mSmallClose.setVisibility(VISIBLE);
            mSmallClose.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    hideSmallVideo();
                    releaseVideos();
                }
            });
        }
    }

    /**
     * 处理锁屏屏幕触摸逻辑
     */
    @Override
    protected void lockTouchLogic() {
        super.lockTouchLogic();
        if (!mLockCurScreen) {
            if (mOrientationUtils != null)
                mOrientationUtils.setEnable(isRotateViewAuto());
        } else {
            if (mOrientationUtils != null)
                mOrientationUtils.setEnable(false);
        }
    }

    @Override
    public void onPrepared() {
        super.onPrepared();
        //确保开启竖屏检测的时候正常全屏
        checkAutoFullSizeWhenFull();
    }

    @Override
    public void onInfo(int what, int extra) {
        super.onInfo(what, extra);
        if (what == getGSYVideoManager().getRotateInfoFlag()) {
            checkAutoFullSizeWhenFull();
        }
    }


    protected ViewGroup getViewGroup() {
        return (ViewGroup) (CommonUtil.scanForActivity(getContext())).findViewById(Window.ID_ANDROID_CONTENT);
    }

    /**
     * 移除没用的
     */
    private void removeVideo(ViewGroup vp, int id) {
        View old = vp.findViewById(id);
        if (old != null) {
            if (old instanceof GSYBaseVideoPlayer) ((GSYBaseVideoPlayer) old).releaseRenderView();
            if (old.getParent() != null) {
                ViewGroup viewGroup = (ViewGroup) old.getParent();
                vp.removeView(viewGroup);
            }
        }
    }

    /**
     * 保存大小和状态
     */
    private void saveLocationStatus(Context context, boolean statusBar, boolean actionBar) {
        getLocationOnScreen(mListItemRect);
        if (context instanceof Activity) {
            int statusBarH = getStatusBarHeight(context);
            int actionBerH = getActionBarHeight(CommonUtil.getActivityNestWrapper(context));
            boolean isTranslucent = ((WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS & CommonUtil.getActivityNestWrapper(context).getWindow().getAttributes().flags)
                == WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
            Debuger.printfLog("*************isTranslucent*************** " + isTranslucent);
            if (statusBar && !isTranslucent) {
                mListItemRect[1] = mListItemRect[1] - statusBarH;
            }
            if (actionBar) {
                mListItemRect[1] = mListItemRect[1] - actionBerH;
            }
        }
        mListItemSize[0] = getWidth();
        mListItemSize[1] = getHeight();
    }

    // 16.0.0: keep the system player's buffer queue across window changes.
    // A real detach, another backend or a custom renderer keeps its own lifecycle.
    private static boolean transferWindowOutput(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        View output = from.mTextureView == null ? null : from.mTextureView.getShowView();
        if (output != null && output.getClass() == GSYTextureView.class
                && from.isCurrentMediaListener() && shouldRestoreRenderView(from.mCurrentState)
                && from.getGSYVideoManager().getPlayer() instanceof SystemPlayerManager
                && output.isAttachedToWindow() && output.getParent() == from.mTextureViewContainer
                && from.mTextureViewContainer.getLayoutTransition() == null && to.mTextureView == null
                && (to.mTextureViewContainer instanceof FrameLayout
                    || to.mTextureViewContainer instanceof android.widget.RelativeLayout)
                && ((GSYTextureView) output).retainForWindowMove(from.mSurface)) {
            GSYTextureView texture = (GSYTextureView) output;
            from.mTextureViewContainer.removeView(texture);
            to.mTextureView = from.mTextureView;
            from.transferBoundTextureTo(to);
            from.mTextureView = null;
            texture.setIGSYSurfaceListener(to);
            texture.setVideoParamsListener(to);
            texture.setRotation(to.mRotate);
            to.mTextureViewContainer.removeAllViews();
            GSYRenderView.addToParent(to.mTextureViewContainer, texture);
            return true;
        }
        from.releaseRenderViewForTransfer();
        from.mTextureViewContainer.removeAllViews();
        return false;
    }

    /**
     * 克隆切换参数
     *
     * @param from
     * @param to
     */
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        copyParams(from, to, false);
    }

    /** 16.0.0: A new inline output inherits the admitted source without a second setup/cache probe. */
    protected final void moveInlinePlaybackTo(GSYBaseVideoPlayer next) {
        copyParams(this, next, true);
        next.mBufferPoint = mBufferPoint;
        next.mLockLand = mLockLand;
        next.mShowFullAnimation = mShowFullAnimation;
        next.mIsOnlyRotateLand = mIsOnlyRotateLand;
        next.mIsTouchWiget = mIsTouchWiget;
        next.mThumbPlay = mThumbPlay;
        next.isShowDragProgressTextOnSeekBar = isShowDragProgressTextOnSeekBar;
        next.mNeedLockFull = mNeedLockFull;
        next.mLockClickListener = mLockClickListener;
        next.mGsyStateUiListener = mGsyStateUiListener;
        next.mSaveChangeViewTIme = mSaveChangeViewTIme;
        transferPlaybackTo(next);
    }

    private static void copyParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to, boolean movingInline) {
        to.mHadPlay = from.mHadPlay;
        to.mPlayTag = from.mPlayTag;
        to.mPlayPosition = from.mPlayPosition;
        to.mEffectFilter = from.mEffectFilter;
        to.mCurrentPosition = from.mCurrentPosition;
        to.mFullPauseBitmap = from.mFullPauseBitmap;
        if (from != to) from.mFullPauseBitmap = null;
        to.mNeedShowWifiTip = from.mNeedShowWifiTip;
        to.mShrinkImageRes = from.mShrinkImageRes;
        to.mEnlargeImageRes = from.mEnlargeImageRes;
        to.mRotate = from.mRotate;
        to.mShowPauseCover = from.mShowPauseCover;
        to.mDismissControlTime = from.mDismissControlTime;
        to.mSeekRatio = from.mSeekRatio;
        to.mNetSate = from.mNetSate;
        to.mRotateViewAuto = from.mRotateViewAuto;
        to.mRotateWithSystem = from.mRotateWithSystem;
        to.mBackUpPlayingBufferState = from.mBackUpPlayingBufferState;
        to.mRenderer = from.mRenderer;
        to.mMode = from.mMode;
        to.mBackFromFullScreenListener = from.mBackFromFullScreenListener;
        to.mGSYVideoProgressListener = from.mGSYVideoProgressListener;
        to.mHadPrepared = from.mHadPrepared;
        to.mSurfaceErrorPlay = from.mSurfaceErrorPlay;
        to.mStartAfterPrepared = from.mStartAfterPrepared;
        to.mReleaseWhenLossAudio = from.mReleaseWhenLossAudio;
        to.mPauseWhenAudioDucked = from.mPauseWhenAudioDucked;
        to.mHideKey = from.mHideKey;
        to.mVideoAllCallBack = from.mVideoAllCallBack;
        to.mRotateViewAuto = from.mRotateViewAuto;
        to.mActionBar = from.mActionBar;
        to.mStatusBar = from.mStatusBar;
        to.mAutoFullWithSize = from.mAutoFullWithSize;
        to.mOverrideExtension = from.mOverrideExtension;
        to.mNeedOrientationUtils = from.mNeedOrientationUtils;
        if (movingInline) {
            to.clearStagedHeaders();
            to.mOriginUrl = from.mOriginUrl;
            to.mUrl = from.mUrl;
            to.mCache = from.mCache;
            to.mCachePath = from.mCachePath;
            to.mMapHeadData = copyHeaders(from.mMapHeadData);
            to.mTitle = from.mTitle;
            to.mSetUpLazy = from.mSetUpLazy;
            to.sourceAccepted();
        } else if (from.mSetUpLazy) {
            to.setUpLazy(from.mOriginUrl, from.mCache, from.mCachePath, from.mMapHeadData, from.mTitle);
            to.mUrl = from.mUrl;
        } else {
            to.setUp(from.mOriginUrl, from.mCache, from.mCachePath, from.mMapHeadData, from.mTitle);
        }
        to.inheritRenderConfig(from);
        to.mPauseBeforePrepared = from.mPauseBeforePrepared;
        to.mNetChanged = from.mNetChanged;
        to.setLooping(from.isLooping());
        to.setIsTouchWigetFull(from.mIsTouchWigetFull);
        to.setSpeed(from.getSpeed(), from.mSoundTouch, false);
        to.restoreSubtitleSnapshot(from.getSubtitleSnapshot());
        to.setStateAndUi(from.mCurrentState);
    }

    /**
     * 全屏的暂停的时候返回页面不黑色
     */
    private void pauseFullCoverLogic() {
        if (mCurrentState == GSYVideoPlayer.CURRENT_STATE_PAUSE && mTextureView != null
            && (mFullPauseBitmap == null || mFullPauseBitmap.isRecycled()) && mShowPauseCover) {
            try {
                initCover();
            } catch (Exception e) {
                e.printStackTrace();
                mFullPauseBitmap = null;
            }
        }
    }

    /**
     * 全屏的暂停返回的时候返回页面不黑色
     */
    private void pauseFullBackCoverLogic(GSYBaseVideoPlayer gsyVideoPlayer) {
        // 暂停图留在当前输出直到 cloneParams 一次性交接，避免转场期间两个宿主同时回收。
        if (gsyVideoPlayer.mCurrentState == CURRENT_STATE_PAUSE && gsyVideoPlayer.mTextureView != null) {
            gsyVideoPlayer.updatePauseCover();
        }
    }

    /**
     * 全屏
     */
    protected void resolveFullVideoShow(Context context, final GSYBaseVideoPlayer gsyVideoPlayer, final FrameLayout frameLayout) {
        LayoutParams lp = (LayoutParams) gsyVideoPlayer.getLayoutParams();
        lp.setMargins(0, 0, 0, 0);
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.gravity = Gravity.CENTER;
        gsyVideoPlayer.setLayoutParams(lp);
        gsyVideoPlayer.setIfCurrentIsFullscreen(true);
        if (mNeedOrientationUtils) {
            mOrientationUtils = new OrientationUtils((Activity) context, gsyVideoPlayer, getOrientationOption());
            mOrientationUtils.setEnable(isRotateViewAuto());
            mOrientationUtils.setRotateWithSystem(mRotateWithSystem);
            mOrientationUtils.setOnlyRotateLand(mIsOnlyRotateLand);
            gsyVideoPlayer.mOrientationUtils = mOrientationUtils;
        }

        final boolean isVertical = isVerticalFullByVideoSize();
        final boolean isLockLand = isLockLandByAutoFullSize();

        if (isShowFullAnimation()) {
            mInnerHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (gsyVideoPlayer.getParent() != frameLayout || frameLayout.getParent() == null) return;
                    //autoFull模式下，非横屏视频视频不横屏，并且不自动旋转
                    if (!isVertical && isLockLand && mOrientationUtils != null && mOrientationUtils.getIsLand() != 1) {
                        // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
                        // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
                        mOrientationUtils.resolveByClick();
                    }
                    gsyVideoPlayer.setVisibility(VISIBLE);
                    frameLayout.setVisibility(VISIBLE);
                }
            }, 300);
        } else {
            if (!isVertical && isLockLand && mOrientationUtils != null) {
                // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
                // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
                mOrientationUtils.resolveByClick();
            }
            gsyVideoPlayer.setVisibility(VISIBLE);
            frameLayout.setVisibility(VISIBLE);
        }


        FullscreenWindow entering = fullscreenWindow;
        mIfCurrentIsFullscreen = true;
        if (mVideoAllCallBack != null) {
            Debuger.printfError("onEnterFullscreen");
            mVideoAllCallBack.onEnterFullscreen(mOriginUrl, mTitle, gsyVideoPlayer);
        }
        if (entering != fullscreenWindow) return;

        checkoutState();

        checkAutoFullWithSizeAndAdaptation(gsyVideoPlayer);
    }

    /**
     * 恢复
     */
    protected void resolveNormalVideoShow(View oldF, ViewGroup vp, GSYVideoPlayer gsyVideoPlayer) {

        boolean movedOutput = false;
        FullscreenWindow window = fullscreenWindow;
        if (window == null || (gsyVideoPlayer != null && window.clone != gsyVideoPlayer)) return;
        if (gsyVideoPlayer == null && getGSYVideoManager().lastListener() != this) {
            window.finish();
            return;
        }
        if (gsyVideoPlayer != null) {
            if (getGSYVideoManager().listener() != gsyVideoPlayer || getGSYVideoManager().lastListener() != this) {
                if (oldF != null && oldF.getParent() instanceof ViewGroup) {
                    gsyVideoPlayer.releaseRenderView();
                    vp.removeView((ViewGroup) oldF.getParent());
                }
                window.finish();
                return;
            }
            cloneParams(gsyVideoPlayer, this);
            gsyVideoPlayer.transferPlaybackTo(this);
            movedOutput = transferWindowOutput(gsyVideoPlayer, this);
        }
        if (oldF != null && oldF.getParent() != null) {
            ViewGroup viewGroup = (ViewGroup) oldF.getParent();
            vp.removeView(viewGroup);
        }
        getGSYVideoManager().setListener(getGSYVideoManager().lastListener());
        getGSYVideoManager().setLastListener(null);
        updateWindowAudio();
        setStateAndUi(mCurrentState);
        if (!movedOutput && shouldRestoreRenderView(mCurrentState)) {
            addTextureView();
        }
        mSaveChangeViewTIme = System.currentTimeMillis();
        window.finish();
    }


    /**
     * 退出window层播放全屏效果
     */
    @SuppressWarnings("ResourceType")
    protected void clearFullscreenLayout() {
        final FullscreenWindow window = fullscreenWindow;
        if (window == null || window.exiting || !mFullAnimEnd) return;
        window.exiting = true;
        mIfCurrentIsFullscreen = false;
        int delay = 0;
        // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
        // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
        if (mOrientationUtils != null) {
            delay = mOrientationUtils.backToProtVideo();
            mOrientationUtils.setEnable(false);
            if (mOrientationUtils != null) {
                mOrientationUtils.releaseListener();
                mOrientationUtils = null;
            }
        }

        if (!mShowFullAnimation) {
            delay = 0;
        }

        final ViewGroup vp = getViewGroup();
        final View oldF = vp.findViewById(getFullId());
        if (oldF != null) {
            //此处fix bug#265，推出全屏的时候，虚拟按键问题
            GSYVideoPlayer gsyVideoPlayer = (GSYVideoPlayer) oldF;
            gsyVideoPlayer.mIfCurrentIsFullscreen = false;
        }

        mInnerHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (fullscreenWindow != window) return;
                if (oldF == vp.findViewById(getFullId())) backToNormal();
                else window.finish();
            }
        }, delay);

    }

    /**
     * 回到正常效果
     */
    @SuppressWarnings("ResourceType")
    protected void backToNormal() {

        final ViewGroup vp = getViewGroup();

        final View oldF = vp.findViewById(getFullId());
        final FullscreenWindow window = fullscreenWindow;
        if (window == null) return;
        final GSYVideoPlayer gsyVideoPlayer;
        if (oldF != null) {
            gsyVideoPlayer = (GSYVideoPlayer) oldF;
            //如果暂停了
            pauseFullBackCoverLogic(gsyVideoPlayer);
            if (mShowFullAnimation) {
                TransitionManager.beginDelayedTransition(vp);

                LayoutParams lp = (LayoutParams) gsyVideoPlayer.getLayoutParams();
                lp.setMargins(mListItemRect[0], mListItemRect[1], 0, 0);
                lp.width = mListItemSize[0];
                lp.height = mListItemSize[1];
                //注意配置回来，不然动画效果会不对
                lp.gravity = Gravity.NO_GRAVITY;
                gsyVideoPlayer.setLayoutParams(lp);

                mInnerHandler.postDelayed(() -> {
                    if (fullscreenWindow != window) {
                        return;
                    }
                    if (oldF == vp.findViewById(getFullId())) {
                        resolveNormalVideoShow(oldF, vp, gsyVideoPlayer);
                    } else {
                        window.finish();
                    }
                }, 400);
            } else {
                resolveNormalVideoShow(oldF, vp, gsyVideoPlayer);
            }

        } else {
            resolveNormalVideoShow(null, vp, null);
        }
    }

    // 15.0.0 之后：克隆后只刷新当前输出。旧窗口的状态不能覆盖已收到的缓冲事件。
    protected Runnable mCheckoutTask = () -> {
        GSYVideoPlayer full = getFullWindowPlayer();
        if (full != null && full.isCurrentMediaListener() && full.mSubtitleController != null) {
            full.mSubtitleController.refreshPlaybackClock();
        }
    };

    /**
     * 检查状态
     */
    protected void checkoutState() {
        mInnerHandler.removeCallbacks(mCheckoutTask);
        mInnerHandler.post(mCheckoutTask);
    }

    /**
     * 是否竖屏模式的竖屏
     */
    protected boolean isVerticalVideo() {
        boolean isVertical = false;
        int videoHeight = getCurrentVideoHeight();
        int videoWidth = getCurrentVideoWidth();
        Debuger.printfLog("GSYVideoBase isVerticalVideo  videoHeight " + videoHeight + " videoWidth " + videoWidth);
        Debuger.printfLog("GSYVideoBase isVerticalVideo  mRotate " + mRotate);
        if (videoHeight > 0 && videoWidth > 0) {
            if (mRotate == 90 || mRotate == 270) {
                isVertical = videoWidth > videoHeight;
            } else {
                isVertical = videoHeight > videoWidth;
            }
        }
        return isVertical;
    }

    /**
     * 是否根据autoFullSize调整lockLand
     */
    protected boolean isLockLandByAutoFullSize() {
        boolean isLockLand = mLockLand;
        if (isAutoFullWithSize()) {
            isLockLand = isVerticalVideo();
        }
        return isLockLand;
    }

    /**
     * 确保开启竖屏检测的时候正常全屏
     */
    protected void checkAutoFullSizeWhenFull() {
        if (mIfCurrentIsFullscreen) {
            //确保开启竖屏检测的时候正常全屏
            boolean isV = isVerticalFullByVideoSize();
            Debuger.printfLog("GSYVideoBase onPrepared isVerticalFullByVideoSize " + isV);
            if (isV) {
                // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
                // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
                if (mOrientationUtils != null) {
                    mOrientationUtils.backToProtVideo();
                    //处理在未开始播放的时候点击全屏
                    checkAutoFullWithSizeAndAdaptation(this);
                }
            }
        }
    }

    protected abstract int getFullId();

    protected abstract int getSmallId();


    /************************* 开放接口 *************************/

    /**
     * 是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏，注意，这时候默认旋转无效
     */
    public boolean isVerticalFullByVideoSize() {
        return isVerticalVideo() && isAutoFullWithSize();
    }

    /**
     * 旋转处理
     *
     * @param activity         页面
     * @param newConfig        配置
     * @param orientationUtils 旋转工具类
     */
    public void onConfigurationChanged(Activity activity, Configuration newConfig, OrientationUtils orientationUtils) {
        onConfigurationChanged(activity, newConfig, orientationUtils, true, true);

    }

    /**
     * 旋转处理
     *
     * @param activity         页面
     * @param newConfig        配置
     * @param orientationUtils 旋转工具类
     * @param hideActionBar    是否隐藏actionbar
     * @param hideStatusBar    是否隐藏statusbar
     */
    public void onConfigurationChanged(Activity activity, Configuration newConfig, OrientationUtils orientationUtils, boolean hideActionBar, boolean hideStatusBar) {
        super.onConfigurationChanged(newConfig);
        //如果旋转了就全屏
        if (newConfig.orientation == ActivityInfo.SCREEN_ORIENTATION_USER) {
            if (!isIfCurrentIsFullscreen()) {
                startWindowFullscreen(activity, hideActionBar, hideStatusBar);
            }
        } else {
            //新版本isIfCurrentIsFullscreen的标志位内部提前设置了，所以不会和手动点击冲突
            if (isIfCurrentIsFullscreen() && !isVerticalFullByVideoSize()) {
                backFromFull(activity);
            }
            if (orientationUtils != null) {
                orientationUtils.setEnable(isRotateWithSystem());
            }
        }

    }

    /**
     * 可配置旋转 OrientationUtils
     */
    public OrientationOption getOrientationOption() {
        return null;
    }

    /**
     * 利用window层播放全屏效果
     *
     * @param context
     * @param actionBar 是否有actionBar，有的话需要隐藏
     * @param statusBar 是否有状态bar，有的话需要隐藏
     */
    @SuppressWarnings("ResourceType, unchecked")
    public GSYBaseVideoPlayer startWindowFullscreen(final Context context, final boolean actionBar, final boolean statusBar) {


        final ViewGroup vp = getViewGroup();
        View previous = vp.findViewById(getFullId());
        if (previous instanceof SessionWidget.FullscreenWindow) {
            ((SessionWidget.FullscreenWindow) previous).exit();
            if (vp.findViewById(getFullId()) != null) return null;
        }
        if (previous instanceof GSYBaseVideoPlayer) {
            GSYBaseVideoPlayer old = (GSYBaseVideoPlayer) previous;
            if (fullscreenWindow != null && old == fullscreenWindow.clone) return old;
            old.release();
            if (vp.findViewById(getFullId()) != null) return null;
        }
        final FullscreenWindow window = new FullscreenWindow(context, actionBar, statusBar);
        fullscreenWindow = window;
        mSystemUiVisibility = window.visibility;

        hideSupportActionBar(context, actionBar, statusBar);

        if (mHideKey) {
            hideNavKey(context);
        }

        this.mActionBar = actionBar;

        this.mStatusBar = statusBar;

        mListItemRect = new int[2];

        mListItemSize = new int[2];

        //处理暂停的逻辑
        pauseFullCoverLogic();

        saveLocationStatus(context, statusBar, actionBar);

        //切换时关闭非全屏定时器
        cancelProgressTimer();

        boolean hadNewConstructor = true;

        try {
            GSYBaseVideoPlayer.this.getClass().getConstructor(Context.class, Boolean.class);
        } catch (Exception e) {
            hadNewConstructor = false;
        }

        try {
            //通过被重载的不同构造器来选择
            Constructor<GSYBaseVideoPlayer> constructor;
            final GSYBaseVideoPlayer gsyVideoPlayer;
            if (!hadNewConstructor) {
                constructor = (Constructor<GSYBaseVideoPlayer>) GSYBaseVideoPlayer.this.getClass().getConstructor(Context.class);
                gsyVideoPlayer = constructor.newInstance(mContext);
            } else {
                constructor = (Constructor<GSYBaseVideoPlayer>) GSYBaseVideoPlayer.this.getClass().getConstructor(Context.class, Boolean.class);
                gsyVideoPlayer = constructor.newInstance(mContext, true);
            }

            window.clone = gsyVideoPlayer;
            gsyVideoPlayer.fullscreenWindow = window;
            gsyVideoPlayer.setId(getFullId());
            gsyVideoPlayer.setIfCurrentIsFullscreen(true);
            gsyVideoPlayer.setVideoAllCallBack(mVideoAllCallBack);

            cloneParams(this, gsyVideoPlayer);
            boolean movedOutput = transferWindowOutput(this, gsyVideoPlayer);

            if (gsyVideoPlayer.getFullscreenButton() != null) {
                gsyVideoPlayer.getFullscreenButton().setImageResource(getShrinkImageRes());
                gsyVideoPlayer.getFullscreenButton().setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (mBackFromFullScreenListener == null) {
                            clearFullscreenLayout();
                        } else {
                            mBackFromFullScreenListener.onClick(v);
                        }
                    }
                });
            }

            if (gsyVideoPlayer.getBackButton() != null) {
                gsyVideoPlayer.getBackButton().setVisibility(VISIBLE);
                gsyVideoPlayer.getBackButton().setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (mBackFromFullScreenListener == null) {
                            clearFullscreenLayout();
                        } else {
                            mBackFromFullScreenListener.onClick(v);
                        }
                    }
                });
            }

            final LayoutParams lpParent = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            final FrameLayout frameLayout = new FrameLayout(context);
            frameLayout.setBackgroundColor(Color.BLACK);

            // 无动画分支会同步进入业务回调，它也必须看到已经接管的全屏宿主。
            transferPlaybackTo(gsyVideoPlayer);
            getGSYVideoManager().setLastListener(this);
            getGSYVideoManager().setListener(gsyVideoPlayer);
            gsyVideoPlayer.updateWindowAudio();
            if (mShowFullAnimation) {
                mFullAnimEnd = false;
                LayoutParams lp = new LayoutParams(getWidth(), getHeight());
                lp.setMargins(mListItemRect[0], mListItemRect[1], 0, 0);
                frameLayout.addView(gsyVideoPlayer, lp);
                vp.addView(frameLayout, lpParent);
                mInnerHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (fullscreenWindow != window) return;
                        if (frameLayout.getParent() != vp || getGSYVideoManager().listener() != gsyVideoPlayer) {
                            gsyVideoPlayer.release();
                            return;
                        }
                        TransitionManager.beginDelayedTransition(vp);
                        resolveFullVideoShow(context, gsyVideoPlayer, frameLayout);
                        mFullAnimEnd = true;
                    }
                }, 300);
            } else {
                LayoutParams lp = new LayoutParams(getWidth(), getHeight());
                frameLayout.addView(gsyVideoPlayer, lp);
                vp.addView(frameLayout, lpParent);
                gsyVideoPlayer.setVisibility(INVISIBLE);
                frameLayout.setVisibility(INVISIBLE);
                resolveFullVideoShow(context, gsyVideoPlayer, frameLayout);
            }

            if (!gsyVideoPlayer.isCurrentMediaListener()) return gsyVideoPlayer;
            if (!movedOutput) gsyVideoPlayer.addTextureView();
            gsyVideoPlayer.startProgressTimer();

            checkoutState();
            return gsyVideoPlayer;
        } catch (Exception e) {
            if (window.clone != null) window.clone.release();
            else window.finish();
            e.printStackTrace();
        }
        return null;
    }


    /**
     * 显示小窗口
     */
    @SuppressWarnings("ResourceType, unchecked")
    public GSYBaseVideoPlayer showSmallVideo(Point size, final boolean actionBar, final boolean statusBar) {
        if (widget != null) {
            widget.showSmallVideo(size, actionBar, statusBar);
            return this;
        }

        final ViewGroup vp = getViewGroup();

        removeVideo(vp, getSmallId());

        try {
            Constructor<GSYBaseVideoPlayer> constructor = (Constructor<GSYBaseVideoPlayer>) GSYBaseVideoPlayer.this.getClass().getConstructor(Context.class);
            GSYBaseVideoPlayer gsyVideoPlayer = constructor.newInstance(getActivityContext());
            gsyVideoPlayer.setId(getSmallId());

            LayoutParams lpParent = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            FrameLayout frameLayout = new FrameLayout(mContext);

            LayoutParams lp = new LayoutParams(size.x, size.y);
            int marginLeft = CommonUtil.getScreenWidth(mContext) - size.x;
            int marginTop = CommonUtil.getScreenHeight(mContext) - size.y;

            if (actionBar) {
                marginTop = marginTop - getActionBarHeight((Activity) mContext);
            }

            if (statusBar) {
                marginTop = marginTop - getStatusBarHeight(mContext);
            }

            lp.setMargins(marginLeft, marginTop, 0, 0);
            frameLayout.addView(gsyVideoPlayer, lp);

            vp.addView(frameLayout, lpParent);

            cloneParams(this, gsyVideoPlayer);
            boolean movedOutput = transferWindowOutput(this, gsyVideoPlayer);

            gsyVideoPlayer.setIsTouchWiget(false);//小窗口不能点击
            cancelProgressTimer();
            transferPlaybackTo(gsyVideoPlayer);
            getGSYVideoManager().setLastListener(this);
            getGSYVideoManager().setListener(gsyVideoPlayer);
            if (!movedOutput) gsyVideoPlayer.addTextureView();
            gsyVideoPlayer.startProgressTimer();
            if (gsyVideoPlayer.mSubtitleController != null) gsyVideoPlayer.mSubtitleController.refreshPlaybackClock();
            //隐藏掉所有的弹出状态哟
            gsyVideoPlayer.onClickUiToggle(null);
            gsyVideoPlayer.setVideoAllCallBack(mVideoAllCallBack);
            gsyVideoPlayer.setSmallVideoTextureView(new SmallVideoTouch(gsyVideoPlayer, marginLeft, marginTop));

            if (mVideoAllCallBack != null) {
                Debuger.printfError("onEnterSmallWidget");
                mVideoAllCallBack.onEnterSmallWidget(mOriginUrl, mTitle, gsyVideoPlayer);
            }

            return gsyVideoPlayer;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * 隐藏小窗口
     */
    @SuppressWarnings("ResourceType")
    public void hideSmallVideo() {
        if (widget != null) { widget.hideSmallVideo(); return; }
        final ViewGroup vp = getViewGroup();
        GSYVideoPlayer gsyVideoPlayer = (GSYVideoPlayer) vp.findViewById(getSmallId());
        if (gsyVideoPlayer == null || getGSYVideoManager().listener() != gsyVideoPlayer) return;
        if (gsyVideoPlayer == this && getGSYVideoManager().lastListener() instanceof GSYBaseVideoPlayer) {
            ((GSYBaseVideoPlayer) getGSYVideoManager().lastListener()).hideSmallVideo();
            return;
        }
        if (getGSYVideoManager().lastListener() != this) return;
        cloneParams(gsyVideoPlayer, this);
        gsyVideoPlayer.transferPlaybackTo(this);
        boolean movedOutput = transferWindowOutput(gsyVideoPlayer, this);
        removeVideo(vp, getSmallId());
        getGSYVideoManager().setListener(getGSYVideoManager().lastListener());
        getGSYVideoManager().setLastListener(null);
        setStateAndUi(mCurrentState);
        if (!movedOutput && shouldRestoreRenderView(mCurrentState)) {
            addTextureView();
        }
        mSaveChangeViewTIme = System.currentTimeMillis();
        if (mVideoAllCallBack != null) {
            Debuger.printfLog("onQuitSmallWidget");
            mVideoAllCallBack.onQuitSmallWidget(mOriginUrl, mTitle, this);
        }
    }

    private static boolean shouldRestoreRenderView(int state) {
        return state == CURRENT_STATE_PREPAREING
            || state == CURRENT_STATE_PLAYING
            || state == CURRENT_STATE_PAUSE
            || state == CURRENT_STATE_PLAYING_BUFFERING_START;
    }

    @Override
    public void release() {
        if (widget != null) { super.release(); return; }
        FullscreenWindow window = fullscreenWindow;
        if (window != null && window.clone != null && window.clone != this) {
            super.release();
            if (fullscreenWindow == window) window.clone.release();
            return;
        }
        if (getGSYVideoManager() != null
            && getGSYVideoManager().lastListener() == this
            && getGSYVideoManager().listener() instanceof GSYBaseVideoPlayer
            && getGSYVideoManager().listener() != this) {
            GSYBaseVideoPlayer activeClone = (GSYBaseVideoPlayer) getGSYVideoManager().listener();
            releaseOrientation();
            activeClone.release();
            if (getGSYVideoManager().lastListener() == this) {
                getGSYVideoManager().setLastListener(null);
            }
        }
        if (getId() == getFullId() || getId() == getSmallId()) {
            releaseOrientation();
            removeFromContentParent();
        }
        if (window != null) {
            if (getGSYVideoManager().listener() == this) getGSYVideoManager().setLastListener(null);
            window.finish();
        }
        super.release();
    }

    private void releaseOrientation() {
        if (mOrientationUtils != null) {
            mOrientationUtils.setEnable(false);
            mOrientationUtils.releaseListener();
            mOrientationUtils = null;
        }
    }

    private void removeFromContentParent() {
        if (!(getParent() instanceof ViewGroup)) return;
        ViewGroup wrapper = (ViewGroup) getParent();
        Activity activity = CommonUtil.scanForActivity(getContext());
        if (activity != null) {
            ViewGroup content = activity.findViewById(Window.ID_ANDROID_CONTENT);
            if (content != null && wrapper.getParent() == content) {
                content.removeView(wrapper);
                return;
            }
        }
        if (wrapper.getParent() instanceof ViewGroup) {
            ((ViewGroup) wrapper.getParent()).removeView(wrapper);
        }
    }

    public boolean isShowFullAnimation() {
        return mShowFullAnimation;
    }

    /**
     * 全屏动画
     *
     * @param showFullAnimation 是否使用全屏动画效果
     */
    public void setShowFullAnimation(boolean showFullAnimation) {
        this.mShowFullAnimation = showFullAnimation;
    }

    public boolean isRotateViewAuto() {
        if (mAutoFullWithSize) {
            return false;
        }
        return mRotateViewAuto;
    }

    /**
     * 是否开启自动旋转
     */
    public void setRotateViewAuto(boolean rotateViewAuto) {
        this.mRotateViewAuto = rotateViewAuto;
        if (mOrientationUtils != null) {
            mOrientationUtils.setEnable(rotateViewAuto);
        }
    }

    public boolean isLockLand() {
        return mLockLand;
    }

    /**
     * 一全屏就锁屏横屏，默认false竖屏，可配合setRotateViewAuto使用
     */
    public void setLockLand(boolean lockLand) {
        this.mLockLand = lockLand;
    }


    public boolean isRotateWithSystem() {
        return mRotateWithSystem;
    }

    /**
     * 是否更新系统旋转，false的话，系统禁止旋转也会跟着旋转
     *
     * @param rotateWithSystem 默认true
     */
    public void setRotateWithSystem(boolean rotateWithSystem) {
        this.mRotateWithSystem = rotateWithSystem;
        if (mOrientationUtils != null) {
            mOrientationUtils.setRotateWithSystem(rotateWithSystem);
        }
    }

    /**
     * 获取全屏播放器对象
     *
     * @return GSYVideoPlayer 如果没有则返回空。
     */
    @SuppressWarnings("ResourceType")
    public GSYVideoPlayer getFullWindowPlayer() {
        Activity activity = CommonUtil.scanForActivity(getContext());
        if (activity == null) {
            return null;
        }
        ViewGroup vp = (ViewGroup) activity.findViewById(Window.ID_ANDROID_CONTENT);

        final View full = vp.findViewById(getFullId());
        GSYVideoPlayer gsyVideoPlayer = null;
        if (full instanceof GSYVideoPlayer) {
            gsyVideoPlayer = (GSYVideoPlayer) full;
        }
        return gsyVideoPlayer;
    }

    /**
     * 获取小窗口播放器对象
     *
     * @return GSYVideoPlayer 如果没有则返回空。
     */
    @SuppressWarnings("ResourceType")
    public GSYVideoPlayer getSmallWindowPlayer() {
        if (widget != null) return widget.isSmallWindow() && this instanceof GSYVideoPlayer ? (GSYVideoPlayer) this : null;
        Activity activity = CommonUtil.scanForActivity(getContext());
        if (activity == null) {
            return null;
        }
        ViewGroup vp = (ViewGroup) (CommonUtil.scanForActivity(getContext())).findViewById(Window.ID_ANDROID_CONTENT);
        final View small = vp.findViewById(getSmallId());
        GSYVideoPlayer gsyVideoPlayer = null;
        if (small != null) {
            gsyVideoPlayer = (GSYVideoPlayer) small;
        }
        return gsyVideoPlayer;
    }

    /**
     * 获取当前长在播放的播放控件
     */
    public GSYBaseVideoPlayer getCurrentPlayer() {
        if (getFullWindowPlayer() != null) {
            return getFullWindowPlayer();
        }
        if (getSmallWindowPlayer() != null) {
            return getSmallWindowPlayer();
        }
        return this;
    }

    /**
     * 全屏返回监听，如果设置了，默认返回动作无效
     * 包含返回键和全屏返回按键，前提是这两个按键存在
     */
    public void setBackFromFullScreenListener(OnClickListener backFromFullScreenListener) {
        this.mBackFromFullScreenListener = backFromFullScreenListener;
        if (widget != null) widget.setBackListener(backFromFullScreenListener);
    }

    public void setFullHideActionBar(boolean actionBar) {
        this.mActionBar = actionBar;
    }

    public void setFullHideStatusBar(boolean statusBar) {
        this.mStatusBar = statusBar;
    }

    public boolean isFullHideActionBar() {
        return mActionBar;
    }

    public boolean isFullHideStatusBar() {
        return mStatusBar;
    }

    public int getSaveBeforeFullSystemUiVisibility() {
        return mSystemUiVisibility;
    }

    public void setSaveBeforeFullSystemUiVisibility(int systemUiVisibility) {
        this.mSystemUiVisibility = systemUiVisibility;
    }

    public boolean isAutoFullWithSize() {
        return mAutoFullWithSize;
    }

    /**
     * 是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏，注意，这时候默认旋转无效
     *
     * @param autoFullWithSize 默认false
     */
    public void setAutoFullWithSize(boolean autoFullWithSize) {
        this.mAutoFullWithSize = autoFullWithSize;
    }


    public boolean isNeedAutoAdaptation() {
        return isNeedAutoAdaptation;
    }

    /**
     * 是否需要旋转的 OrientationUtils
     *
     * @param need 默认 true
     */
    public void setNeedOrientationUtils(boolean need) {
        this.mNeedOrientationUtils = need;
    }


    public boolean isNeedOrientationUtils() {
        return mNeedOrientationUtils;
    }

    /**
     * 是否需要适配在竖屏横屏时，由于刘海屏或者打孔屏占据空间，导致标题显示被遮盖的问题
     *
     * @param needAutoAdaptation 默认false
     */
    public void setNeedAutoAdaptation(boolean needAutoAdaptation) {
        isNeedAutoAdaptation = needAutoAdaptation;
    }

    public boolean isOnlyRotateLand() {
        return mIsOnlyRotateLand;
    }

    /**
     * 旋转时仅处理横屏
     */
    public void setOnlyRotateLand(boolean onlyRotateLand) {
        this.mIsOnlyRotateLand = onlyRotateLand;
        if (mOrientationUtils != null) {
            mOrientationUtils.setOnlyRotateLand(mIsOnlyRotateLand);
        }
    }

    /**
     * 检测是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏；
     * 并且适配在竖屏横屏时，由于刘海屏或者打孔屏占据空间，导致标题显示被遮盖的问题
     *
     * @param gsyVideoPlayer 将要显示的播放器对象
     */
    protected void checkAutoFullWithSizeAndAdaptation(final GSYBaseVideoPlayer gsyVideoPlayer) {
        if (gsyVideoPlayer != null) {
            //判断是否自动选择；判断是否是竖直的视频；判断是否隐藏状态栏
            if (isNeedAutoAdaptation &&
                isAutoFullWithSize() && isVerticalVideo() && isFullHideStatusBar()) {
                mInnerHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (gsyVideoPlayer.isCurrentMediaListener()) gsyVideoPlayer.autoAdaptation();
                    }
                }, 100);
            }
        }
    }

    /**
     * 自动适配在竖屏全屏时，
     * 由于刘海屏或者打孔屏占据空间带来的影响(某些机型在全屏时会自动将布局下移（或者添加padding），
     * 例如三星S10、小米8；但是也有一些机型在全屏时不会处理，此时，就为了兼容这部分机型)
     */
    protected void autoAdaptation() {
        Context context = getContext();
        if (isVerticalVideo()) {
            int[] location = new int[2];
            getLocationOnScreen(location);
            /*同时判断系统是否有自动将布局从statusbar下方开始显示，根据在屏幕中的位置判断*/
            //如果系统没有将布局下移，那么此时处理
            if (location[1] == 0) {
                setPadding(0, CommonUtil.getStatusBarHeight(context), 0, 0);
                Debuger.printfLog("竖屏，系统未将布局下移");
            } else {
                Debuger.printfLog("竖屏，系统将布局下移；y:" + location[1]);
            }
        }
    }

    private boolean appliesSystemBarInsets;

    public void setAdaptToEdgeToEdge(boolean enabled) {
        if (enabled) {
            adaptToEdgeToEdge();
        } else {
            // 17.0.0. Padding must stay cleared after rotation and the next insets dispatch.
            if (appliesSystemBarInsets) ViewCompat.setOnApplyWindowInsetsListener(this, null);
            resetPadding();
        }
        appliesSystemBarInsets = enabled;
    }

    private void adaptToEdgeToEdge() {
        ViewCompat.setOnApplyWindowInsetsListener(this, new androidx.core.view.OnApplyWindowInsetsListener() {
            @NonNull
            @Override
            public WindowInsetsCompat onApplyWindowInsets(@NonNull View v, @NonNull WindowInsetsCompat insets) {
                androidx.core.graphics.Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            }
        });
    }

    private void resetPadding() {
        setPadding(0, 0, 0, 0);
    }
}
