package com.shuyu.gsyvideoplayer.video.base;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.listener.GSYStateUiListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoProgressListener;
import com.shuyu.gsyvideoplayer.listener.LockClickListener;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleController;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleSource;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleStyle;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleView;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.Debuger;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;


import static com.shuyu.gsyvideoplayer.utils.CommonUtil.hideNavKey;

/**
 * 播放UI的显示、控制层、手势处理等
 * Created by guoshuyu on 2017/8/2.
 */

public abstract class GSYVideoControlView extends GSYVideoView implements View.OnClickListener, View.OnTouchListener, SeekBar.OnSeekBarChangeListener {


    //手指放下的位置
    protected long mDownPosition;

    //手势调节音量的大小
    protected int mGestureDownVolume;

    //手势偏差值
    protected int mThreshold = 80;

    //手动改变滑动的位置
    protected long mSeekTimePosition;

    //手动滑动的起始偏移位置
    protected int mSeekEndOffset;

    //退出全屏显示的案件图片
    protected int mShrinkImageRes = -1;

    //全屏显示的案件图片
    protected int mEnlargeImageRes = -1;

    //触摸显示后隐藏的时间
    protected int mDismissControlTime = 2500;

    //触摸的X
    protected float mDownX;

    //触摸的Y
    protected float mDownY;

    //移动的Y
    protected float mMoveY;

    //亮度
    protected float mBrightnessData = -1;

    //触摸滑动进度的比例系数
    protected float mSeekRatio = 1;

    //触摸的是否进度条
    protected boolean mTouchingProgressBar = false;

    //是否改变音量
    protected boolean mChangeVolume = false;

    //是否改变播放进度
    protected boolean mChangePosition = false;

    //触摸显示虚拟按键
    protected boolean mShowVKey = false;

    //是否改变亮度
    protected boolean mBrightness = false;

    //是否首次触摸
    protected boolean mFirstTouch = false;

    //是否隐藏虚拟按键
    protected boolean mHideKey = true;

    //是否需要显示流量提示
    protected boolean mNeedShowWifiTip = true;

    //是否支持非全屏滑动触摸有效
    protected boolean mIsTouchWiget = true;

    //是否支持全屏滑动触摸有效
    protected boolean mIsTouchWigetFull = true;

    //是否点击封面播放
    protected boolean mThumbPlay;

    //播放错误时，是否点击触发重试
    protected boolean mSurfaceErrorPlay = true;

    //锁定屏幕点击
    protected boolean mLockCurScreen;

    //是否需要锁定屏幕
    protected boolean mNeedLockFull;

    //lazy的setup
    protected boolean mSetUpLazy = false;

    //seek touch
    protected boolean mHadSeekTouch = false;

    private Object seekBinding;
    private CharSequence startAction;
    private CharSequence fullscreenAction;
    private CharSequence lockAction;

    protected boolean mPostProgress = false;
    protected boolean mPostDismiss = false;
    protected boolean isShowDragProgressTextOnSeekBar = false;

    //播放按键
    protected View mStartButton;

    //封面
    protected View mThumbImageView;

    //loading view
    protected View mLoadingProgressBar;

    //进度条
    protected SeekBar mProgressBar;

    //全屏按键
    protected ImageView mFullscreenButton;

    //返回按键
    protected ImageView mBackButton;

    //锁定图标
    protected ImageView mLockScreen;

    //时间显示
    protected TextView mCurrentTimeTextView, mTotalTimeTextView;

    //title
    protected TextView mTitleTextView;

    //顶部和底部区域
    protected ViewGroup mTopContainer, mBottomContainer;

    //封面父布局
    protected RelativeLayout mThumbImageViewLayout;

    //底部进度条
    protected ProgressBar mBottomProgressBar;

    //点击锁屏的回调
    protected LockClickListener mLockClickListener;

    protected GSYStateUiListener mGsyStateUiListener;

    protected GSYVideoProgressListener mGSYVideoProgressListener;

    protected GSYSubtitleView mSubtitleView;

    protected GSYSubtitleController mSubtitleController;

    public GSYVideoControlView(@NonNull Context context) {
        super(context);
    }

    public GSYVideoControlView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public GSYVideoControlView(@NonNull Context context, @Nullable AttributeSet attrs, @AttrRes int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public GSYVideoControlView(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    protected void init(Context context) {
        super.init(context);

        bindControlViews(this);
        if (isInEditMode()) return;
        initSubtitleView(context);
        bindControlListeners();
    }

    // 17.0.0. Window transitions replace views only. Retain the controller,
    // callbacks, original inline listeners and subclass state on the host.
    protected void bindControlViews(View root) {
        mTextureViewContainer = root.findViewById(R.id.surface_container);
        mStartButton = root.findViewById(R.id.start);
        mTitleTextView = (TextView) root.findViewById(R.id.title);
        mBackButton = (ImageView) root.findViewById(R.id.back);
        mFullscreenButton = (ImageView) root.findViewById(R.id.fullscreen);
        mProgressBar = (SeekBar) root.findViewById(R.id.progress);
        mCurrentTimeTextView = (TextView) root.findViewById(R.id.current);
        mTotalTimeTextView = (TextView) root.findViewById(R.id.total);
        mBottomContainer = (ViewGroup) root.findViewById(R.id.layout_bottom);
        mTopContainer = (ViewGroup) root.findViewById(R.id.layout_top);
        mBottomProgressBar = (ProgressBar) root.findViewById(R.id.bottom_progressbar);
        mThumbImageViewLayout = (RelativeLayout) root.findViewById(R.id.thumb);
        mLockScreen = (ImageView) root.findViewById(R.id.lock_screen);

        mLoadingProgressBar = root.findViewById(R.id.loading);
    }

    protected void bindControlListeners() {
        if (mStartButton != null) {
            mStartButton.setOnClickListener(this);
        }

        if (mFullscreenButton != null) {
            mFullscreenButton.setOnClickListener(this);
            mFullscreenButton.setOnTouchListener(this);
        }

        if (mProgressBar != null) {
            mProgressBar.setOnSeekBarChangeListener(this);
        }

        if (mBottomContainer != null) {
            mBottomContainer.setOnClickListener(this);
        }

        if (mTextureViewContainer != null) {
            mTextureViewContainer.setOnClickListener(this);
            mTextureViewContainer.setOnTouchListener(this);
        }

        if (mProgressBar != null) {
            mProgressBar.setOnTouchListener(this);
        }

        if (mThumbImageViewLayout != null) {
            mThumbImageViewLayout.setVisibility(GONE);
            mThumbImageViewLayout.setOnClickListener(this);
        }
        if (mThumbImageView != null && !mIfCurrentIsFullscreen && mThumbImageViewLayout != null) {
            mThumbImageViewLayout.removeAllViews();
            resolveThumbImage(mThumbImageView);
        }

        if (mBackButton != null)
            mBackButton.setOnClickListener(this);

        if (mLockScreen != null) {
            mLockScreen.setVisibility(GONE);
            mLockScreen.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mCurrentState == CURRENT_STATE_AUTO_COMPLETE ||
                        mCurrentState == CURRENT_STATE_ERROR) {
                        return;
                    }
                    lockTouchLogic();
                    if (mLockClickListener != null) {
                        mLockClickListener.onClick(v, mLockCurScreen);
                    }
                }
            });
        }

        if (getActivityContext() != null) {
            mSeekEndOffset = CommonUtil.dip2px(getActivityContext(), 50);
        }
        updateControlDescriptions();
    }

    // 16.0.0: update the action, not the icon name. Keep labels supplied by custom hosts.
    private CharSequence updateAction(View view, CharSequence previous, int initial, int next) {
        if (view == null) return null;
        CharSequence current = view.getContentDescription();
        if (!TextUtils.isEmpty(current) && !TextUtils.equals(current, previous)
            && !TextUtils.equals(current, getResources().getText(initial))) return previous;
        CharSequence action = getResources().getText(next);
        if (!TextUtils.equals(current, action)) view.setContentDescription(action);
        return action;
    }

    protected final void updateControlDescriptions() {
        int action = R.string.gsy_player_play;
        if (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START) {
            action = R.string.gsy_player_pause;
        } else if (mCurrentState == CURRENT_STATE_AUTO_COMPLETE) {
            action = R.string.gsy_player_replay;
        } else if (mCurrentState == CURRENT_STATE_ERROR) {
            action = R.string.gsy_player_retry;
        }
        startAction = updateAction(mStartButton, startAction, R.string.gsy_player_play, action);
        fullscreenAction = updateAction(mFullscreenButton, fullscreenAction, R.string.gsy_player_fullscreen,
            mIfCurrentIsFullscreen ? R.string.gsy_player_exit_fullscreen : R.string.gsy_player_fullscreen);
        lockAction = updateAction(mLockScreen, lockAction, R.string.gsy_player_lock,
            mLockCurScreen ? R.string.gsy_player_unlock : R.string.gsy_player_lock);
    }

    @Override
    public void setIfCurrentIsFullscreen(boolean ifCurrentIsFullscreen) {
        super.setIfCurrentIsFullscreen(ifCurrentIsFullscreen);
        updateControlDescriptions();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ dismiss onDetachedFromWindow");
        cancelProgressTimer();
        cancelDismissControlViewTimer();
        releaseSubtitleLoader();

        cancelNetworkRetry();
        // 临时 detach 不能撤销仍在播放的会话的焦点。
        if (!isCurrentMediaListener()) releaseAudioFocusManager();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mAudioFocusManager == null) initAudioFocusManager();
        resumeReleasedSubtitleLoader();
        if (mCurrentState == CURRENT_STATE_PLAYING && isCurrentMediaListener()) startProgressTimer();
    }

    @Override
    public void release() {
        cancelProgressTimer();
        cancelDismissControlViewTimer();
        releaseSubtitleController();
        super.release();
    }

    protected void releaseSubtitleController() {
        if (mSubtitleController != null) {
            mSubtitleController.release();
            mSubtitleController = null;
        }
    }

    protected void releaseSubtitleLoader() {
        if (mSubtitleController != null) {
            mSubtitleController.clear();
            mSubtitleController.releaseLoader();
        }
    }

    protected void resumeReleasedSubtitleLoader() {
        if (mSubtitleController != null) {
            mSubtitleController.resumeReleasedLoader();
        }
    }

    @Override
    public void onAutoCompletion() {
        super.onAutoCompletion();
        clearSubtitleOnStop();
        if (mLockCurScreen) {
            lockTouchLogic();
            mLockScreen.setVisibility(GONE);
        }
    }

    @Override
    public void onError(int what, int extra) {
        super.onError(what, extra);
        clearSubtitleOnStop();
        if (mLockCurScreen) {
            lockTouchLogic();
            mLockScreen.setVisibility(GONE);
        }
    }

    /**
     * 设置播放显示状态
     *
     * @param state
     */
    @Override
    protected void setStateAndUi(int state) {
        mCurrentState = state;
        if (widget != null) {
            // SessionWidget owns the decoder and progress clock. Reuse the View
            // state machine without releasing the process manager's listener.
            mHadPrepared = state == CURRENT_STATE_PLAYING || state == CURRENT_STATE_PAUSE
                || state == CURRENT_STATE_PLAYING_BUFFERING_START;
            mHadPlay = mHadPrepared;
            if (state == CURRENT_STATE_PREPAREING || state == CURRENT_STATE_NORMAL) {
                mBufferPoint = 0;
                resetProgressAndTime();
            }
            if (state == CURRENT_STATE_ERROR) cancelDismissControlViewTimer();
            resolveUIState(state);
            updateControlDescriptions();
            return;
        }
        if ((state == CURRENT_STATE_NORMAL && isCurrentMediaListener())
            || state == CURRENT_STATE_AUTO_COMPLETE || state == CURRENT_STATE_ERROR) {
            mHadPrepared = false;
        }

        switch (mCurrentState) {
            case CURRENT_STATE_NORMAL:
                if (isCurrentMediaListener()) {
                    Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ dismiss CURRENT_STATE_NORMAL");
                    cancelProgressTimer();
                    clearSubtitleOnStop();
                    releaseRenderViewForTransfer();
                    getGSYVideoManager().releaseMediaPlayer();
                    releasePauseCover();
                    mBufferPoint = 0;
                    mSaveChangeViewTIme = 0;
                    stopPlaybackResources();
                }
                releaseNetWorkState();
                break;
            case CURRENT_STATE_PREPAREING:
                resetProgressAndTime();
                break;
            case CURRENT_STATE_PLAYING:
                if (isCurrentMediaListener()) {
                    Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ CURRENT_STATE_PLAYING");
                    startProgressTimer();
                }
                break;
            case CURRENT_STATE_PAUSE:
                Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ CURRENT_STATE_PAUSE");
                startProgressTimer();
                break;
            case CURRENT_STATE_ERROR:
                cancelProgressTimer();
                cancelDismissControlViewTimer();
                stopPlaybackResources();
                releaseRenderView();
                clearSubtitleOnStop();
                if (isCurrentMediaListener()) {
                    getGSYVideoManager().releaseMediaPlayer();
                }
                break;
            case CURRENT_STATE_AUTO_COMPLETE:
                Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ dismiss CURRENT_STATE_AUTO_COMPLETE");
                cancelProgressTimer();
                clearSubtitleOnStop();
                if (mProgressBar != null) {
                    mProgressBar.setProgress(100);
                }
                if (mCurrentTimeTextView != null && mTotalTimeTextView != null) {
                    mCurrentTimeTextView.setText(mTotalTimeTextView.getText());
                }
                if (mBottomProgressBar != null) {
                    mBottomProgressBar.setProgress(100);
                }
                break;
        }
        resolveUIState(state);
        updateControlDescriptions();
        if (mSubtitleController != null) mSubtitleController.refreshPlaybackClock();
        if (mGsyStateUiListener != null) {
            mGsyStateUiListener.onStateChanged(state);
        }
    }

    protected void clearSubtitleOnStop() {
        if (mSubtitleController != null) {
            mSubtitleController.clearEmbeddedText();
            mSubtitleController.clear();
        }
    }

    @Override
    public void seekTo(long position) {
        super.seekTo(position);
        if (position >= 0 && ownsControlOutput()) refreshSubtitleAfterSeek(position);
    }

    @Override
    public void setSpeed(float speed, boolean soundTouch, boolean workRightNow) {
        super.setSpeed(speed, soundTouch, workRightNow);
        if (mSubtitleController != null) mSubtitleController.refreshPlaybackClock();
    }

    protected void refreshSubtitleAfterSeek(long positionMs) {
        if (mSubtitleController != null) {
            mSubtitleController.clearEmbeddedText();
            mSubtitleController.update(positionMs);
        }
    }


    @Override
    protected void setSmallVideoTextureView(View.OnTouchListener onTouchListener) {
        super.setSmallVideoTextureView(onTouchListener);
        //小窗口播放停止了也可以移动
        if (mThumbImageViewLayout != null) {
            mThumbImageViewLayout.setOnTouchListener(onTouchListener);
        }
    }

    @Override
    public void onClick(View v) {
        int i = v.getId();
        if (mHideKey && mIfCurrentIsFullscreen) {
            hideNavKey(mContext);
        }
        if (i == R.id.start) {
            clickStartIcon();
        } else if (i == R.id.surface_container && mCurrentState == CURRENT_STATE_ERROR) {
            if (!mSurfaceErrorPlay) {
                onClickUiToggle(null);
                return;
            }
            clickStartIcon();
        } else if (i == R.id.thumb) {
            if (!mThumbPlay) {
                return;
            }
            if (TextUtils.isEmpty(mUrl)) {
                Debuger.printfError("********" + getResources().getString(R.string.no_url));
                //Toast.makeText(getActivityContext(), getResources().getString(R.string.no_url), Toast.LENGTH_SHORT).show();
                return;
            }
            if (mCurrentState == CURRENT_STATE_NORMAL) {
                if (isShowNetConfirm()) {
                    showWifiDialog();
                    return;
                }
                startPlayLogic();
            } else if (mCurrentState == CURRENT_STATE_AUTO_COMPLETE) {
                onClickUiToggle(null);
            }
        } else if (i == R.id.surface_container) {
            if (mVideoAllCallBack != null && ownsControlOutput()) {
                if (mIfCurrentIsFullscreen) {
                    Debuger.printfLog("onClickBlankFullscreen");
                    mVideoAllCallBack.onClickBlankFullscreen(mOriginUrl, mTitle, GSYVideoControlView.this);
                } else {
                    Debuger.printfLog("onClickBlank");
                    mVideoAllCallBack.onClickBlank(mOriginUrl, mTitle, GSYVideoControlView.this);
                }
            }
            startDismissControlViewTimer();
        }
    }

    /**
     * 双击
     */
    protected GestureDetector gestureDetector = new GestureDetector(getContext().getApplicationContext(), new GestureDetector.SimpleOnGestureListener() {
        @Override
        public boolean onDoubleTap(MotionEvent e) {
            touchDoubleUp(e);
            return super.onDoubleTap(e);
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            if (!mChangePosition && !mChangeVolume && !mBrightness) {
                onClickUiToggle(e);
            }
            return super.onSingleTapConfirmed(e);
        }

        @Override
        public void onLongPress(MotionEvent e) {
            super.onLongPress(e);
            touchLongPress(e);
        }
    });

    /**
     * 亮度、进度、音频
     */
    @Override
    public boolean onTouch(View v, MotionEvent event) {

        int id = v.getId();
        float x = event.getX();
        float y = event.getY();

        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            // 16.0.0: Android also calls onStopTrackingTouch on cancel. Never seek on cancellation.
            if (id == R.id.progress) {
                mHadSeekTouch = false;
                seekBinding = null;
            } else if (id == R.id.surface_container) {
                mTouchingProgressBar = false;
                dismissProgressDialog();
                dismissVolumeDialog();
                dismissBrightnessDialog();
                gestureDetector.onTouchEvent(event);
                startDismissControlViewTimer();
                startProgressTimer();
                return false;
            }
        }
        if (mIfCurrentIsFullscreen && mLockCurScreen && mNeedLockFull) {
            onClickUiToggle(event);
            startDismissControlViewTimer();
            return true;
        }

        if (id == R.id.fullscreen) {
            return false;
        }

        if (id == R.id.surface_container) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:

                    touchSurfaceDown(x, y);

                    break;
                case MotionEvent.ACTION_MOVE:
                    float deltaX = x - mDownX;
                    float deltaY = y - mDownY;
                    float absDeltaX = Math.abs(deltaX);
                    float absDeltaY = Math.abs(deltaY);

                    if ((mIfCurrentIsFullscreen && mIsTouchWigetFull)
                        || (mIsTouchWiget && !mIfCurrentIsFullscreen)) {
                        if (!mChangePosition && !mChangeVolume && !mBrightness) {
                            touchSurfaceMoveFullLogic(absDeltaX, absDeltaY);
                        }
                    }
                    touchSurfaceMove(deltaX, deltaY, y);

                    break;
                case MotionEvent.ACTION_UP:

                    startDismissControlViewTimer();

                    touchSurfaceUp();


                    Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ surface_container ACTION_UP");

                    startProgressTimer();

                    //不要和隐藏虚拟按键后，滑出虚拟按键冲突
                    if (mHideKey && mShowVKey) {
                        return true;
                    }
                    break;
            }
            gestureDetector.onTouchEvent(event);
        } else if (id == R.id.progress) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    cancelDismissControlViewTimer();
                case MotionEvent.ACTION_MOVE:
                    cancelProgressTimer();
                    ViewParent vpdown = getParent();
                    while (vpdown != null) {
                        vpdown.requestDisallowInterceptTouchEvent(true);
                        vpdown = vpdown.getParent();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    startDismissControlViewTimer();
                    startProgressTimer();
                    ViewParent vpup = getParent();
                    while (vpup != null) {
                        vpup.requestDisallowInterceptTouchEvent(false);
                        vpup = vpup.getParent();
                    }
                    mBrightnessData = -1f;
                    break;
            }
        }

        return false;
    }


    /**
     * 设置播放URL
     *
     * @param url           播放url
     * @param cacheWithPlay 是否边播边缓存
     * @param title         title
     * @return
     */
    @Override
    public boolean setUp(String url, boolean cacheWithPlay, String title) {
        return setUp(url, cacheWithPlay, (File) null, title);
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
    @Override
    public boolean setUp(String url, boolean cacheWithPlay, File cachePath, String title) {
        if (super.setUp(url, cacheWithPlay, cachePath, title)) {
            mSetUpLazy = false;
            if (title != null && mTitleTextView != null) {
                mTitleTextView.setText(title);
            }
            if (mIfCurrentIsFullscreen) {
                if (mFullscreenButton != null)
                    mFullscreenButton.setImageResource(getShrinkImageRes());
            } else {
                if (mFullscreenButton != null)
                    mFullscreenButton.setImageResource(getEnlargeImageRes());
            }
            return true;
        }
        return false;
    }

    @Override
    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        showDragProgressTextOnSeekBar(fromUser, progress);
        // 16.0.0: keyboard and accessibility changes have no touch start/stop pair.
        if (fromUser && !mHadSeekTouch && seekBar == mProgressBar) {
            commitSeekBar(progress);
        }
    }

    @Override
    public void onStartTrackingTouch(SeekBar seekBar) {
        seekBinding = mPlaybackBinding;
        mHadSeekTouch = true;
    }

    /***
     * 拖动进度条
     */
    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {
        boolean committed = mHadSeekTouch && seekBinding == mPlaybackBinding;
        mHadSeekTouch = false;
        seekBinding = null;
        if (committed) commitSeekBar(seekBar.getProgress());
    }

    protected final boolean ownsControlOutput() {
        if (widget == null) return isCurrentMediaListener();
        return widget.getController() != null && !widget.getController().isReleased();
    }

    private void commitSeekBar(int progress) {
        if ((mIfCurrentIsFullscreen && mLockCurScreen && mNeedLockFull)
            || !ownsControlOutput()) return;
        Object binding = mPlaybackBinding;
        if (mVideoAllCallBack != null) {
            if (isIfCurrentIsFullscreen()) {
                Debuger.printfLog("onClickSeekbarFullscreen");
                mVideoAllCallBack.onClickSeekbarFullscreen(mOriginUrl, mTitle, this);
            } else {
                Debuger.printfLog("onClickSeekbar");
                mVideoAllCallBack.onClickSeekbar(mOriginUrl, mTitle, this);
            }
        }
        // The host callback may have transferred the player to a different view.
        if (binding == mPlaybackBinding && mHadPlay && ownsControlOutput()) {
            try {
                long duration = getDuration();
                if (duration <= 0) return;
                long time = progress * duration / 100;
                mCurrentPosition = time;
                seekTo(time);
            } catch (Exception e) {
                Debuger.printfWarning(e.toString());
            }
        }
    }

    @Override
    public void onPrepared() {
        if (widget != null) return;
        setTextAndProgress(0, true);
        super.onPrepared();
        if (mCurrentState != CURRENT_STATE_PREPAREING) return;
        startProgressTimer();

        Debuger.printfLog(GSYVideoControlView.this.hashCode() + "------------------------------ surface_container onPrepared");
    }


    @Override
    public void onBufferingUpdate(final int percent) {
        final Object binding = mPlaybackBinding;
        post(new Runnable() {
            @Override
            public void run() {
                if (binding != mPlaybackBinding || !isCurrentMediaListener()) return;
                if (mCurrentState != CURRENT_STATE_NORMAL && mCurrentState != CURRENT_STATE_PREPAREING) {
                    if (percent != 0) {
                        setTextAndProgress(percent);
                        mBufferPoint = percent;
                        Debuger.printfLog("Net speed: " + getNetSpeedText() + " percent " + percent);
                    }
                    if (mProgressBar == null) {
                        return;
                    }
                    //循环清除进度
                    if (mLooping && mHadPlay && percent == 0 && mProgressBar.getProgress() >= (mProgressBar.getMax() - 1)) {
                        loopSetProgressAndTime();
                    }
                }
            }
        });
    }

    /**
     * 增对列表优化，在播放前的时候才进行setup
     */
    @Override
    protected void prepareVideo() {
        if (mSetUpLazy && !super.setUp(mOriginUrl, mCache, mCachePath, mMapHeadData, mTitle)) return;
        super.prepareVideo();
    }

    protected void touchSurfaceDown(float x, float y) {
        mTouchingProgressBar = true;
        mDownX = x;
        mDownY = y;
        mMoveY = 0;
        mChangeVolume = false;
        mChangePosition = false;
        mShowVKey = false;
        mBrightness = false;
        mFirstTouch = true;
    }

    protected void showDragProgressTextOnSeekBar(boolean fromUser, int progress) {
        if (fromUser && isShowDragProgressTextOnSeekBar) {
            long duration = getDuration();
            if (mCurrentTimeTextView != null)
                mCurrentTimeTextView.setText(CommonUtil.stringForTime(progress * duration / 100));
        }
    }

    protected void touchSurfaceMove(float deltaX, float deltaY, float y) {
        int curWidth = 0;
        int curHeight = 0;
        if (getActivityContext() != null) {
            curWidth = CommonUtil.getCurrentScreenLand((Activity) getActivityContext()) ? mScreenHeight : mScreenWidth;
            curHeight = CommonUtil.getCurrentScreenLand((Activity) getActivityContext()) ? mScreenWidth : mScreenHeight;
        }
        if (mChangePosition) {
            long totalTimeDuration = getDuration();
            mSeekTimePosition = (int) (mDownPosition + (deltaX * totalTimeDuration / curWidth) / mSeekRatio);
            if (mSeekTimePosition < 0) {
                mSeekTimePosition = 0;
            }
            if (mSeekTimePosition > totalTimeDuration)
                mSeekTimePosition = totalTimeDuration;
            String seekTime = CommonUtil.stringForTime(mSeekTimePosition);
            String totalTime = CommonUtil.stringForTime(totalTimeDuration);
            showProgressDialog(deltaX, seekTime, mSeekTimePosition, totalTime, totalTimeDuration);
        } else if (mChangeVolume) {
            deltaY = -deltaY;
            AudioManager audioManager = getAudioManager();
            if (audioManager != null) {
                int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int deltaV = (int) (max * deltaY * 3 / curHeight);
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, mGestureDownVolume + deltaV, 0);
                int volumePercent = (int) (mGestureDownVolume * 100 / max + deltaY * 3 * 100 / curHeight);

                showVolumeDialog(-deltaY, volumePercent);
            }
        } else if (mBrightness) {
            if (Math.abs(deltaY) > mThreshold) {
                float percent = (-deltaY / curHeight);
                onBrightnessSlide(percent);
                mDownY = y;
            }
        }
    }

    protected void touchSurfaceMoveFullLogic(float absDeltaX, float absDeltaY) {
        int curWidth = 0;
        if (getActivityContext() != null) {
            curWidth = CommonUtil.getCurrentScreenLand((Activity) getActivityContext()) ? mScreenHeight : mScreenWidth;
        }
        if (absDeltaX > mThreshold || absDeltaY > mThreshold) {
            cancelProgressTimer();
            if (absDeltaX >= mThreshold) {
                //防止全屏虚拟按键
                int screenWidth = CommonUtil.getScreenWidth(getContext());
                if (Math.abs(screenWidth - mDownX) > mSeekEndOffset) {
                    mChangePosition = true;
                    mDownPosition = getCurrentPositionWhenPlaying();
                } else {
                    mShowVKey = true;
                }
            } else {
                int screenHeight = CommonUtil.getScreenHeight(getContext());
                boolean noEnd = Math.abs(screenHeight - mDownY) > mSeekEndOffset;
                if (mFirstTouch) {
                    mBrightness = (mDownX < curWidth * 0.5f) && noEnd;
                    mFirstTouch = false;
                }
                if (!mBrightness) {
                    mChangeVolume = noEnd;
                    AudioManager audioManager = getAudioManager();
                    if (audioManager != null) {
                        mGestureDownVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    }
                }
                mShowVKey = !noEnd;
            }
        }
    }


    protected void touchSurfaceUp() {
        if (mChangePosition) {
            long duration = getDuration();
            long progress = mSeekTimePosition * 100 / (duration == 0 ? 1 : duration);
            if (mBottomProgressBar != null)
                mBottomProgressBar.setProgress((int) progress);
        }

        mTouchingProgressBar = false;
        dismissProgressDialog();
        dismissVolumeDialog();
        dismissBrightnessDialog();
        if (mChangePosition && (widget != null || getGSYVideoManager() != null) && (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PAUSE)) {
            try {
//                如果是 m3u8 可能会需要这个
//                if(mSeekTimePosition == 0) {
//                    mSeekTimePosition = 1;
//                }
                seekTo(mSeekTimePosition);
            } catch (Exception e) {
                e.printStackTrace();
            }
            long duration = getDuration();
            long progress = mSeekTimePosition * 100 / (duration == 0 ? 1 : duration);
            if (mProgressBar != null) {
                mProgressBar.setProgress((int) progress);
            }
            if (mVideoAllCallBack != null && ownsControlOutput()) {
                Debuger.printfLog("onTouchScreenSeekPosition");
                mVideoAllCallBack.onTouchScreenSeekPosition(mOriginUrl, mTitle, this);
            }
        } else if (mBrightness) {
            if (mVideoAllCallBack != null && ownsControlOutput()) {
                Debuger.printfLog("onTouchScreenSeekLight");
                mVideoAllCallBack.onTouchScreenSeekLight(mOriginUrl, mTitle, this);
            }
        } else if (mChangeVolume) {
            if (mVideoAllCallBack != null && ownsControlOutput()) {
                Debuger.printfLog("onTouchScreenSeekVolume");
                mVideoAllCallBack.onTouchScreenSeekVolume(mOriginUrl, mTitle, this);
            }
        }
    }

    /**
     * 双击暂停/播放
     * 如果不需要，重载为空方法即可
     */
    protected void touchDoubleUp(MotionEvent e) {
        if (!mHadPlay) {
            return;
        }
        clickStartIcon();
    }

    /**
     * 长按
     */
    protected void touchLongPress(MotionEvent e) {
    }

    /**
     * 处理控制显示
     *
     * @param state
     */
    protected void resolveUIState(int state) {
        switch (state) {
            case CURRENT_STATE_NORMAL:
                changeUiToNormal();
                cancelDismissControlViewTimer();
                break;
            case CURRENT_STATE_PREPAREING:
                changeUiToPreparingShow();
                startDismissControlViewTimer();
                break;
            case CURRENT_STATE_PLAYING:
                changeUiToPlayingShow();
                startDismissControlViewTimer();
                break;
            case CURRENT_STATE_PAUSE:
                changeUiToPauseShow();
                cancelDismissControlViewTimer();
                break;
            case CURRENT_STATE_ERROR:
                changeUiToError();
                break;
            case CURRENT_STATE_AUTO_COMPLETE:
                changeUiToCompleteShow();
                cancelDismissControlViewTimer();
                break;
            case CURRENT_STATE_PLAYING_BUFFERING_START:
                changeUiToPlayingBufferingShow();
                break;
        }
    }


    /**
     * 播放按键点击
     */
    protected void clickStartIcon() {
        if (widget != null && ownsControlOutput()) {
            if (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START
                    || mCurrentState == CURRENT_STATE_PREPAREING) onVideoPause();
            else if (mCurrentState == CURRENT_STATE_ERROR || mCurrentState == CURRENT_STATE_AUTO_COMPLETE)
                startButtonLogic();
            else onVideoResume(false);
            return;
        }
        if (TextUtils.isEmpty(mUrl)) {
            Debuger.printfError("********" + getResources().getString(R.string.no_url));
            //Toast.makeText(getActivityContext(), getResources().getString(R.string.no_url), Toast.LENGTH_SHORT).show();
            return;
        }
        if (mCurrentState == CURRENT_STATE_NORMAL || mCurrentState == CURRENT_STATE_ERROR) {
            if (isShowNetConfirm()) {
                showWifiDialog();
                return;
            }
            startButtonLogic();
        } else if (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START) {
            try {
                onVideoPause();
            } catch (Exception e) {
                e.printStackTrace();
            }
            //setStateAndUi(CURRENT_STATE_PAUSE);
            if (mVideoAllCallBack != null && ownsControlOutput()) {
                if (mIfCurrentIsFullscreen) {
                    Debuger.printfLog("onClickStopFullscreen");
                    mVideoAllCallBack.onClickStopFullscreen(mOriginUrl, mTitle, this);
                } else {
                    Debuger.printfLog("onClickStop");
                    mVideoAllCallBack.onClickStop(mOriginUrl, mTitle, this);
                }
            }
        } else if (mCurrentState == CURRENT_STATE_PAUSE) {
            Object binding = mPlaybackBinding;
            if (mVideoAllCallBack != null && ownsControlOutput()) {
                if (mIfCurrentIsFullscreen) {
                    Debuger.printfLog("onClickResumeFullscreen");
                    mVideoAllCallBack.onClickResumeFullscreen(mOriginUrl, mTitle, this);
                } else {
                    Debuger.printfLog("onClickResume");
                    mVideoAllCallBack.onClickResume(mOriginUrl, mTitle, this);
                }
            }

            if (binding == mPlaybackBinding && isCurrentMediaListener()) onVideoResume(false);
        } else if (mCurrentState == CURRENT_STATE_AUTO_COMPLETE) {
            startButtonLogic();
        }
    }

    /**
     * 处理锁屏屏幕触摸逻辑
     */
    protected void lockTouchLogic() {
        if (mLockCurScreen) {
            mLockScreen.setImageResource(R.drawable.unlock);
            mLockCurScreen = false;
        } else {
            mLockScreen.setImageResource(R.drawable.lock);
            mLockCurScreen = true;
            hideAllWidget();
        }
        updateControlDescriptions();
    }

    protected void startProgressTimer() {
        if (widget != null) return;
        cancelProgressTimer();
        mPostProgress = true;
        postDelayed(progressTask, 300);
    }

    protected void cancelProgressTimer() {
        mPostProgress = false;
        removeCallbacks(progressTask);
    }

    protected void setTextAndProgress(int secProgress) {
        setTextAndProgress(secProgress, false);
    }

    protected void setTextAndProgress(int secProgress, boolean forceChange) {
        long position = getCurrentPositionWhenPlaying();
        long duration = getDuration();
        long progress = position * 100 / (duration == 0 ? 1 : duration);
        setProgressAndTime(progress, secProgress, position, duration, forceChange);
    }

    protected void setProgressAndTime(long progress, long secProgress, long currentTime, long totalTime, boolean forceChange) {
        if (widget == null && getGSYVideoManager().getBufferedPercentage() > 0) {
            secProgress = getGSYVideoManager().getBufferedPercentage();
        }
        if (secProgress > 94) secProgress = 100;
        if (secProgress != 0) {
            mBufferPoint = (int) secProgress;
        }

        if (widget == null && mGSYVideoProgressListener != null && mCurrentState == CURRENT_STATE_PLAYING) {
            mGSYVideoProgressListener.onProgress(progress, secProgress, currentTime, totalTime);
        }

        if (mSubtitleController != null) {
            mSubtitleController.update(currentTime);
        }

        if (mProgressBar == null || mTotalTimeTextView == null || mCurrentTimeTextView == null) {
            return;
        }
        if (mHadSeekTouch) {
            return;
        }
        if (!mTouchingProgressBar) {
            if (progress >= 0 || forceChange) mProgressBar.setProgress((int) progress);
        }
        setSecondaryProgress(secProgress);
        mTotalTimeTextView.setText(CommonUtil.stringForTime(totalTime));
        if (currentTime > 0)
            mCurrentTimeTextView.setText(CommonUtil.stringForTime(currentTime));

        if (mBottomProgressBar != null) {
            if (progress >= 0 || forceChange) mBottomProgressBar.setProgress((int) progress);
            setSecondaryProgress(secProgress);
        }
    }

    protected void setSecondaryProgress(long secProgress) {
        if (mProgressBar != null) {
            if (secProgress != 0 && (widget != null || !getGSYVideoManager().isCacheFile())) {
                mProgressBar.setSecondaryProgress((int) secProgress);
            }
        }
        if (mBottomProgressBar != null) {
            if (secProgress != 0 && (widget != null || !getGSYVideoManager().isCacheFile())) {
                mBottomProgressBar.setSecondaryProgress((int) secProgress);
            }
        }
    }


    protected void resetProgressAndTime() {
        if (mProgressBar == null || mTotalTimeTextView == null || mCurrentTimeTextView == null) {
            return;
        }
        if (mSubtitleController != null) {
            mSubtitleController.clear();
        }
        mProgressBar.setProgress(0);
        mProgressBar.setSecondaryProgress(0);
        mCurrentTimeTextView.setText(CommonUtil.stringForTime(0));
        mTotalTimeTextView.setText(CommonUtil.stringForTime(0));

        if (mBottomProgressBar != null) {
            mBottomProgressBar.setProgress(0);
            mBottomProgressBar.setSecondaryProgress(0);
        }
    }


    protected void loopSetProgressAndTime() {
        if (mProgressBar == null || mTotalTimeTextView == null || mCurrentTimeTextView == null) {
            return;
        }
        if (mSubtitleController != null) {
            mSubtitleController.clear();
        }
        mProgressBar.setProgress(0);
        mProgressBar.setSecondaryProgress(0);
        mCurrentTimeTextView.setText(CommonUtil.stringForTime(0));
        if (mBottomProgressBar != null)
            mBottomProgressBar.setProgress(0);
    }


    protected void startDismissControlViewTimer() {
        cancelDismissControlViewTimer();
        mPostDismiss = true;
        postDelayed(dismissControlTask, mDismissControlTime);
    }

    protected void cancelDismissControlViewTimer() {
        mPostDismiss = false;
        removeCallbacks(dismissControlTask);
    }


    protected void resolveThumbImage(View thumb) {
        if (mThumbImageViewLayout != null) {
            mThumbImageViewLayout.removeAllViews();
            mThumbImageViewLayout.addView(thumb);
            ViewGroup.LayoutParams layoutParams = thumb.getLayoutParams();
            layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
            layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            thumb.setLayoutParams(layoutParams);
        }
    }


    protected void setViewShowState(View view, int visibility) {
        if (view != null) {
            view.setVisibility(visibility);
        }
    }

    protected void initSubtitleView(Context context) {
        if (mSubtitleView != null && mSubtitleController != null) {
            return;
        }
        if (mSubtitleView == null) {
            mSubtitleView = new GSYSubtitleView(context);
            int horizontalMargin = CommonUtil.dip2px(context, 16);
            int bottomMargin = CommonUtil.dip2px(context, GSYSubtitleStyle.defaultStyle().getBottomMarginDp());
            FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            layoutParams.gravity = Gravity.BOTTOM;
            layoutParams.setMargins(horizontalMargin, 0, horizontalMargin, bottomMargin);
            addView(mSubtitleView, layoutParams);
        }
        mSubtitleController = new GSYSubtitleController(context, mSubtitleView);
        mSubtitleController.setPlaybackClock(this::getCurrentPositionWhenPlaying, this::getSpeed,
            () -> mCurrentState == CURRENT_STATE_PLAYING && isCurrentMediaListener());
    }

    public void setSubtitleSources(List<GSYSubtitleSource> sources) {
        ensureSubtitleController();
        mSubtitleController.setSources(sources);
    }

    public void setSubtitleSource(GSYSubtitleSource source) {
        ensureSubtitleController();
        mSubtitleController.setSource(source);
    }

    public boolean selectSubtitle(String id) {
        ensureSubtitleController();
        return mSubtitleController.selectSubtitle(id);
    }

    public void setSubtitleEnabled(boolean enabled) {
        ensureSubtitleController();
        mSubtitleController.setEnabled(enabled);
    }

    public boolean isSubtitleEnabled() {
        ensureSubtitleController();
        return mSubtitleController.isEnabled();
    }

    public void setSubtitleOffsetMs(long offsetMs) {
        ensureSubtitleController();
        mSubtitleController.setOffsetMs(offsetMs);
    }

    public long getSubtitleOffsetMs() {
        ensureSubtitleController();
        return mSubtitleController.getOffsetMs();
    }

    public void setSubtitleStyle(GSYSubtitleStyle style) {
        ensureSubtitleController();
        mSubtitleController.setStyle(style);
    }

    public List<GSYSubtitleSource> getSubtitleSources() {
        ensureSubtitleController();
        return mSubtitleController.getSources();
    }

    public boolean hasExternalSubtitle() {
        return mSubtitleController != null && mSubtitleController.hasExternalSubtitle();
    }

    public void setSubtitleTextFromPlayer(String text) {
        ensureSubtitleController();
        mSubtitleController.setEmbeddedText(text);
    }

    public void clearSubtitleTextFromPlayer() {
        if (mSubtitleController != null) {
            mSubtitleController.clearEmbeddedText();
        }
    }

    protected GSYSubtitleController.GSYSubtitleSnapshot getSubtitleSnapshot() {
        ensureSubtitleController();
        return mSubtitleController.snapshot();
    }

    protected void restoreSubtitleSnapshot(GSYSubtitleController.GSYSubtitleSnapshot snapshot) {
        ensureSubtitleController();
        mSubtitleController.restore(snapshot);
    }

    protected void ensureSubtitleController() {
        if (mSubtitleController == null) {
            initSubtitleView(getContext());
        }
    }

    /**
     * 滑动改变亮度
     *
     * @param percent
     */
    protected void onBrightnessSlide(float percent) {
        mBrightnessData = ((Activity) (mContext)).getWindow().getAttributes().screenBrightness;
        if (mBrightnessData <= 0.00f) {
            mBrightnessData = 0.50f;
        } else if (mBrightnessData < 0.01f) {
            mBrightnessData = 0.01f;
        }
        WindowManager.LayoutParams lpa = ((Activity) (mContext)).getWindow().getAttributes();
        lpa.screenBrightness = mBrightnessData + percent;
        if (lpa.screenBrightness > 1.0f) {
            lpa.screenBrightness = 1.0f;
        } else if (lpa.screenBrightness < 0.01f) {
            lpa.screenBrightness = 0.01f;
        }
        showBrightnessDialog(lpa.screenBrightness);
        ((Activity) (mContext)).getWindow().setAttributes(lpa);
    }


    private boolean isSegmentedSource() {
        String path = android.net.Uri.parse(mOriginUrl).getLastPathSegment();
        String extension = TextUtils.isEmpty(mOverrideExtension) ? path : mOverrideExtension;
        String suffix = extension == null ? "" : extension.toLowerCase(java.util.Locale.ROOT);
        return suffix.equals("m3u8") || suffix.endsWith(".m3u8") || suffix.equals("mpd")
            || suffix.endsWith(".mpd") || suffix.equals("ism") || suffix.endsWith(".ism")
            || suffix.equals("isml") || suffix.endsWith(".isml") || suffix.equals("manifest");
    }

    protected boolean isShowNetConfirm() {
        if (!mNeedShowWifiTip || TextUtils.isEmpty(mOriginUrl) || mOriginUrl.startsWith("/")
            || mOriginUrl.startsWith("file:") || mOriginUrl.startsWith("content:")
            || mOriginUrl.startsWith("assets:") || mOriginUrl.startsWith("android.resource:")) return false;
        if (CommonUtil.isWifiConnected(getContext())) return false;
        // 16.0.0: 忽略当前请求不会读取的旧缓存，清单命中也不证明全部分片可用。
        if (!mCache || isSegmentedSource()) return true;
        if (widget != null && widget.getController() != null) {
            com.shuyu.gsyvideoplayer.core.PlaybackMetrics stats = widget.metrics();
            return stats == null || !stats.isCacheFile();
        }
        GSYVideoViewBridge manager = getGSYVideoManager();
        if (manager instanceof GSYVideoBaseManager) {
            return !((GSYVideoBaseManager) manager).cachePreview(
                mContext.getApplicationContext(), mCachePath, mOriginUrl, copyHeaders(mMapHeadData));
        }
        return !manager.cachePreview(mContext.getApplicationContext(), mCachePath, mOriginUrl);
    }

    Runnable progressTask = new Runnable() {
        @Override
        public void run() {
            if (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PAUSE) {
                setTextAndProgress(0);
            }
            if (mPostProgress) {
                postDelayed(this, 1000);
            }
        }
    };

    Runnable dismissControlTask = new Runnable() {
        @Override
        public void run() {
            if (mCurrentState != CURRENT_STATE_NORMAL
                && mCurrentState != CURRENT_STATE_ERROR
                && mCurrentState != CURRENT_STATE_AUTO_COMPLETE) {
                hideAllWidget();
                setViewShowState(mLockScreen, GONE);
                if (mHideKey && mIfCurrentIsFullscreen && mShowVKey) {
                    hideNavKey(mContext);
                }
                if (mPostDismiss) {
                    postDelayed(this, mDismissControlTime);
                }
            }
        }
    };

    /************************* 继承之后可自定义ui与显示隐藏 *************************/

    protected abstract void showWifiDialog();

    protected abstract void showProgressDialog(float deltaX,
                                               String seekTime, long seekTimePosition,
                                               String totalTime, long totalTimeDuration);

    protected abstract void dismissProgressDialog();

    protected abstract void showVolumeDialog(float deltaY, int volumePercent);

    protected abstract void dismissVolumeDialog();

    protected abstract void showBrightnessDialog(float percent);

    protected abstract void dismissBrightnessDialog();

    /**
     * @param e MotionEvent 存在 null 的情况，外部使用需要判空
     *          null 时说明不是手动触发而是自动触发的
     */
    protected abstract void onClickUiToggle(MotionEvent e);

    protected abstract void hideAllWidget();

    protected abstract void changeUiToNormal();

    protected abstract void changeUiToPreparingShow();

    protected abstract void changeUiToPlayingShow();

    protected abstract void changeUiToPauseShow();

    protected abstract void changeUiToError();

    protected abstract void changeUiToCompleteShow();

    protected abstract void changeUiToPlayingBufferingShow();


    /************************* 开放接口 *************************/


    /**
     * 在点击播放的时候才进行真正setup
     */
    public boolean setUpLazy(String url, boolean cacheWithPlay, File cachePath, Map<String, String> mapHeadData, String title) {
        clearStagedHeaders();
        if (!canSetUp()) return false;
        invalidateBinding();
        Object committed = mPlaybackBinding;
        resetRenderConfig();
        mOriginUrl = url;
        mCache = cacheWithPlay;
        mCachePath = cachePath;
        mSetUpLazy = true;
        mTitle = title;
        mMapHeadData = copyHeaders(mapHeadData);
        mUrl = "waiting";
        if (mCurrentState != CURRENT_STATE_NORMAL && isCurrentMediaListener()) {
            setStateAndUi(CURRENT_STATE_NORMAL);
        } else {
            mCurrentState = CURRENT_STATE_NORMAL;
        }
        if (committed != mPlaybackBinding) return false;
        sourceAccepted();
        return true;
    }

    /**
     * 初始化为正常状态
     */
    public void initUIState() {
        setStateAndUi(CURRENT_STATE_NORMAL);
    }

    /**
     * 封面布局
     */
    public RelativeLayout getThumbImageViewLayout() {
        return mThumbImageViewLayout;
    }

    /***
     * 设置封面
     */
    public void setThumbImageView(View view) {
        // 17.0.0. A recycled row may clear the old cover through either public API.
        if (view == null) {
            clearThumbImageView();
            return;
        }
        if (mThumbImageViewLayout != null) {
            mThumbImageView = view;
            resolveThumbImage(view);
        }
    }

    /***
     * 清除封面
     */
    public void clearThumbImageView() {
        mThumbImageView = null;
        if (mThumbImageViewLayout != null) {
            mThumbImageViewLayout.removeAllViews();
        }
    }

    public View getThumbImageView() {
        return mThumbImageView;
    }


    /**
     * title
     */
    public TextView getTitleTextView() {
        return mTitleTextView;
    }


    /**
     * 获取播放按键
     */
    public View getStartButton() {
        return mStartButton;
    }

    /**
     * 获取全屏按键
     */
    public ImageView getFullscreenButton() {
        return mFullscreenButton;
    }

    /**
     * 获取返回按键
     */
    public ImageView getBackButton() {
        return mBackButton;
    }


    public int getEnlargeImageRes() {
        if (mEnlargeImageRes == -1) {
            return R.drawable.video_enlarge;
        }
        return mEnlargeImageRes;
    }

    /**
     * 设置右下角 显示切换到全屏 的按键资源
     * 必须在setUp之前设置
     * 不设置使用默认
     */
    public void setEnlargeImageRes(int mEnlargeImageRes) {
        this.mEnlargeImageRes = mEnlargeImageRes;
    }

    public int getShrinkImageRes() {
        if (mShrinkImageRes == -1) {
            return R.drawable.video_shrink;
        }
        return mShrinkImageRes;
    }

    /**
     * 设置右下角 显示退出全屏 的按键资源
     * 必须在setUp之前设置
     * 不设置使用默认
     */
    public void setShrinkImageRes(int mShrinkImageRes) {
        this.mShrinkImageRes = mShrinkImageRes;
    }

    /**
     * 是否可以全屏滑动界面改变进度，声音等
     * 默认 true
     */
    public void setIsTouchWigetFull(boolean isTouchWigetFull) {
        this.mIsTouchWigetFull = isTouchWigetFull;
    }

    /**
     * 是否点击封面可以播放
     */
    public void setThumbPlay(boolean thumbPlay) {
        this.mThumbPlay = thumbPlay;
    }

    public boolean isSurfaceErrorPlay() {
        return mSurfaceErrorPlay;
    }

    /**
     * 播放错误时，是否点击触发重试
     */
    public void setSurfaceErrorPlay(boolean surfaceErrorPlay) {
        this.mSurfaceErrorPlay = surfaceErrorPlay;
    }

    public boolean isHideKey() {
        return mHideKey;
    }

    /**
     * 全屏隐藏虚拟按键，默认打开
     */
    public void setHideKey(boolean hideKey) {
        this.mHideKey = hideKey;
    }

    public boolean isNeedShowWifiTip() {
        return mNeedShowWifiTip;
    }


    public boolean isTouchWiget() {
        return mIsTouchWiget;
    }

    /**
     * 是否可以滑动界面改变进度，声音等
     * 默认true
     */
    public void setIsTouchWiget(boolean isTouchWiget) {
        this.mIsTouchWiget = isTouchWiget;
    }

    public boolean isTouchWigetFull() {
        return mIsTouchWigetFull;
    }

    /**
     * 是否需要显示流量提示,默认true
     */
    public void setNeedShowWifiTip(boolean needShowWifiTip) {
        this.mNeedShowWifiTip = needShowWifiTip;
    }

    /**
     * 调整触摸滑动快进的比例
     *
     * @param seekRatio 滑动快进的比例，默认1。数值越大，滑动的产生的seek越小
     */
    public void setSeekRatio(float seekRatio) {
        if (seekRatio < 0) {
            return;
        }
        this.mSeekRatio = seekRatio;
    }

    public float getSeekRatio() {
        return mSeekRatio;
    }


    public boolean isNeedLockFull() {
        return mNeedLockFull;
    }

    /**
     * 是否需要全屏锁定屏幕功能
     * 如果单独使用请设置setIfCurrentIsFullscreen为true
     */
    public void setNeedLockFull(boolean needLoadFull) {
        this.mNeedLockFull = needLoadFull;
    }

    /**
     * 锁屏点击
     */
    public void setLockClickListener(LockClickListener lockClickListener) {
        this.mLockClickListener = lockClickListener;
    }

    /**
     * 设置触摸显示控制ui的消失时间
     *
     * @param dismissControlTime 毫秒，默认2500
     */
    public void setDismissControlTime(int dismissControlTime) {
        this.mDismissControlTime = dismissControlTime;
    }

    public int getDismissControlTime() {
        return mDismissControlTime;
    }

    /**
     * 进度回调
     */
    public void setGSYVideoProgressListener(GSYVideoProgressListener videoProgressListener) {
        this.mGSYVideoProgressListener = videoProgressListener;
    }

    public boolean isShowDragProgressTextOnSeekBar() {
        return isShowDragProgressTextOnSeekBar;
    }

    /**
     * 拖动进度条时，是否在 seekbar 开始部位显示拖动进度
     * 默认 false
     */
    public void setShowDragProgressTextOnSeekBar(boolean showDragProgressTextOnSeekBar) {
        isShowDragProgressTextOnSeekBar = showDragProgressTextOnSeekBar;
    }

    /***
     * 状态监听
     */
    public GSYStateUiListener getGSYStateUiListener() {
        return mGsyStateUiListener;
    }

    public void setGSYStateUiListener(GSYStateUiListener gsyStateUiListener) {
        this.mGsyStateUiListener = gsyStateUiListener;
    }
}
