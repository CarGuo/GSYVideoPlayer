package com.shuyu.gsyvideoplayer.video;

import android.app.Activity;
import android.app.AlertDialog;
import com.shuyu.gsyvideoplayer.utils.OrientationUtils;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;


import com.shuyu.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.ui.VideoSurface;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.listener.GSYStateUiListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoProgressListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotSaveListener;
import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.view.FrameCapture;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.FileUtils;
import com.shuyu.gsyvideoplayer.utils.NetworkUtils;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;

import java.io.File;

import moe.codeest.enviews.ENDownloadView;
import moe.codeest.enviews.ENPlayView;

/**
 * 标准播放器，继承之后实现一些ui显示效果，如显示／隐藏ui，播放按键等
 * Created by shuyu on 2016/11/11.
 */

public class StandardGSYVideoPlayer extends GSYVideoPlayer {

    //亮度dialog
    protected Dialog mBrightnessDialog;

    //音量dialog
    protected Dialog mVolumeDialog;

    //触摸进度dialog
    protected Dialog mProgressDialog;

    //触摸进度条的progress
    protected ProgressBar mDialogProgressBar;

    //音量进度条的progress
    protected ProgressBar mDialogVolumeProgressBar;

    //亮度文本
    protected TextView mBrightnessDialogTv;

    //触摸移动显示文本
    protected TextView mDialogSeekTime;

    //触摸移动显示全部时间
    protected TextView mDialogTotalTime;

    //触摸移动方向icon
    protected ImageView mDialogIcon;

    protected Drawable mBottomProgressDrawable;

    protected Drawable mBottomShowProgressDrawable;

    protected Drawable mBottomShowProgressThumbDrawable;

    protected Drawable mVolumeProgressDrawable;

    protected Drawable mDialogProgressBarDrawable;

    protected int mDialogProgressHighLightColor = -11;

    protected int mDialogProgressNormalColor = -11;
    private boolean dialogColorsSet;

    /**
     * 1.5.0开始加入，如果需要不同布局区分功能，需要重载
     */
    public StandardGSYVideoPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public StandardGSYVideoPlayer(Context context) {
        super(context);
    }

    public StandardGSYVideoPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void init(Context context) {
        super.init(context);


        //增加自定义ui

        if (mBottomProgressDrawable != null) {
            mBottomProgressBar.setProgressDrawable(mBottomProgressDrawable);
        }

        if (mBottomShowProgressDrawable != null) {
            mProgressBar.setProgressDrawable(mBottomShowProgressDrawable);
        }

        if (mBottomShowProgressThumbDrawable != null) {
            mProgressBar.setThumb(mBottomShowProgressThumbDrawable);
        }

    }

    /**
     * 继承后重写可替换为你需要的布局
     *
     * @return
     */
    @Override
    public int getLayoutId() {
        return R.layout.video_layout_standard;
    }

    @Override protected boolean useStandardSessionControls() { return true; }

    // 17.0.0. Bind state changes to one bar. A custom bar follows the video
    // output and replaces the XML bar until the custom style is cleared.
    private ProgressBar layoutProgress;
    @Override protected void bindControlViews(View root) {
        super.bindControlViews(root);
        layoutProgress = mBottomProgressBar;
        bindBottomProgress();
    }

    private void bindBottomProgress() {
        if (widget == null || !useStandardSessionControls()) return;
        ProgressBar next = widget.compactProgress() == null ? layoutProgress : widget.compactProgress();
        if (next == mBottomProgressBar) return;
        if (mBottomProgressBar != null) {
            if (next != null) next.setVisibility(mBottomProgressBar.getVisibility());
            mBottomProgressBar.setVisibility(GONE);
        }
        mBottomProgressBar = next;
    }

    // 17.0.0. The layout and its gesture policy belong to the View. The widget
    // supplies a video output and reports state without acquiring the shared manager.
    private int inlineOrientation;
    void bindSessionWindow(Activity activity, ViewGroup root, View output) {
        dismissGestureDialogs();
        inlineOrientation = activity.getRequestedOrientation();
        mIfCurrentIsFullscreen = true;
        LayoutInflater.from(activity).inflate(getLayoutId(), root, true);
        bindControlViews(root);
        bindControlListeners();
        mTextureViewContainer.addView(output, 0, new ViewGroup.LayoutParams(-1, -1));
        if (mFullscreenButton != null) mFullscreenButton.setImageResource(getShrinkImageRes());
        if (mBackButton != null) mBackButton.setVisibility(VISIBLE);
        if (mNeedOrientationUtils) {
            mOrientationUtils = new OrientationUtils(activity, this, getOrientationOption());
            mOrientationUtils.setRotateWithSystem(mRotateWithSystem);
            mOrientationUtils.setOnlyRotateLand(isOnlyRotateLand());
            mOrientationUtils.setEnable(isRotateViewAuto());
            if (!isVerticalFullByVideoSize() && (mLockLand || mAutoFullWithSize)
                    && mOrientationUtils.getIsLand() == 0) mOrientationUtils.resolveByClick();
        }
        refreshSessionControls();
    }

    void unbindSessionWindow(Activity activity) {
        dismissGestureDialogs();
        if (mOrientationUtils != null) {
            mOrientationUtils.setEnable(false);
            mOrientationUtils.releaseListener();
            mOrientationUtils = null;
            if (!activity.isDestroyed() && activity.getRequestedOrientation() != inlineOrientation)
                activity.setRequestedOrientation(inlineOrientation);
        }
        mIfCurrentIsFullscreen = mLockCurScreen = false;
        mHadSeekTouch = mTouchingProgressBar = false;
        bindControlViews(this);
        refreshSessionControls();
    }

    private void refreshSessionControls() {
        if (mTitleTextView != null) mTitleTextView.setText(mTitle);
        if (mThumbImageViewLayout != null && mThumbImageView != null)
            mThumbImageViewLayout.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        if (mProgressBar != null) {
            if (mBottomShowProgressDrawable != null) mProgressBar.setProgressDrawable(copyStyle(mBottomShowProgressDrawable));
            if (mBottomShowProgressThumbDrawable != null) mProgressBar.setThumb(copyStyle(mBottomShowProgressThumbDrawable));
        }
        setStateAndUi(widget.getCurrentState());
    }

    private Drawable copyStyle(Drawable drawable) {
        Drawable.ConstantState state = drawable.getConstantState();
        return state == null ? drawable : state.newDrawable(getResources()).mutate();
    }

    void sessionState(int state) {
        setStateAndUi(state);
    }

    void sessionPrepared() {
        mCurrentState = CURRENT_STATE_PREPAREING;
        mHadPrepared = true;
        onPrepared();
    }

    void sessionProgress(int progress, int buffered, long position, long duration) {
        if (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PAUSE
                || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START)
            setProgressAndTime(progress, buffered, position, duration, false);
    }

    boolean confirmSessionNetwork() {
        if (!isShowNetConfirm()) return false;
        showWifiDialog();
        return true;
    }

    @Override public void onClick(View view) {
        if (widget != null && useStandardSessionControls()) {
            if (view == mFullscreenButton) {
                if (!widget.backFromWindowFull()) startWindowFullscreen(getContext(), true, true);
                return;
            }
            if (view == mBackButton) {
                if (widget.isIfCurrentIsFullscreen()) {
                    if (mBackFromFullScreenListener != null) mBackFromFullScreenListener.onClick(view);
                    else widget.backFromWindowFull();
                } else {
                    Activity host = CommonUtil.scanForActivity(getContext());
                    if (host != null) host.onBackPressed();
                }
                return;
            }
            if (view == mThumbImageViewLayout && mThumbPlay && mCurrentState == CURRENT_STATE_NORMAL) {
                widget.startFromHost(true);
                return;
            }
        }
        super.onClick(view);
    }

    @Override protected SessionWidget sessionWidget() {
        if (widget != null) return widget;
        SessionWidget output = super.sessionWidget();
        if (useStandardSessionControls()) output.setStandardHost(this);
        output.setGSYVideoProgressListener(mGSYVideoProgressListener);
        output.setGSYStateUiListener(mGsyStateUiListener);
        if (mBottomShowProgressDrawable != null || mBottomShowProgressThumbDrawable != null) {
            output.setBottomShowProgressBarDrawable(mBottomShowProgressDrawable, mBottomShowProgressThumbDrawable);
        }
        if (mBottomProgressDrawable != null) setBottomProgressBarDrawable(mBottomProgressDrawable);
        if (mThumbImageView != null) output.setThumbImageView(mThumbImageView);
        if (useStandardSessionControls()) refreshSessionControls();
        return output;
    }

    @Override public void setGSYStateUiListener(GSYStateUiListener listener) {
        super.setGSYStateUiListener(listener);
        if (widget != null) widget.setGSYStateUiListener(listener);
    }

    @Override public void setGSYVideoProgressListener(GSYVideoProgressListener listener) {
        super.setGSYVideoProgressListener(listener);
        if (widget != null) widget.setGSYVideoProgressListener(listener);
    }

    @Override public void setThumbImageView(View view) {
        if (widget == null) super.setThumbImageView(view);
        else {
            mThumbImageView = view;
            if (mThumbImageViewLayout != null && useStandardSessionControls())
                mThumbImageViewLayout.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            widget.setThumbImageView(view);
        }
    }

    @Override public void clearThumbImageView() {
        if (widget == null) super.clearThumbImageView();
        else setThumbImageView(null);
    }

    @Override public TextView getTitleTextView() {
        return widget == null || useStandardSessionControls() ? super.getTitleTextView() : widget.getTitleTextView();
    }

    @Override public View getStartButton() {
        return widget == null || useStandardSessionControls() ? super.getStartButton()
            : widget.getPlayerView().findViewById(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_play);
    }

    @Override public ImageView getBackButton() {
        return widget == null || useStandardSessionControls() ? super.getBackButton() : widget.getBackButton();
    }

    @Override public ImageView getFullscreenButton() {
        return widget == null || useStandardSessionControls() ? super.getFullscreenButton() : widget.getFullscreenButton();
    }

    @Override public GSYVideoPlayer getFullWindowPlayer() {
        return widget == null ? super.getFullWindowPlayer() : (widget.isIfCurrentIsFullscreen() ? this : null);
    }

    @Override public GSYBaseVideoPlayer getCurrentPlayer() {
        return widget == null ? super.getCurrentPlayer() : this;
    }

    @Override public boolean setUpLazy(String url, boolean cacheWithPlay, File cachePath,
            java.util.Map<String, String> headers, String title) {
        // 17.0.0. A session widget already defers opening until startPlayLogic.
        return widget == null ? super.setUpLazy(url, cacheWithPlay, cachePath, headers, title)
            : setUp(url, cacheWithPlay, cachePath, headers, title);
    }

    /**
     * 开始播放
     */
    @Override
    public void startPlayLogic() {
        if (widget != null) {
            if (widget.getController() == null) {
                // setEngineFactory may be chosen after setUp. A same-URL setUp has
                // already retired the old session and frozen its own header map.
                if (widget.getUrl() == null && !widget.setUp(mSetUpLazy ? mOriginUrl : mUrl,
                        mCache, mCachePath, mMapHeadData, mTitle)) return;
                widget.setLooping(mLooping);
                widget.setSpeed(mSpeed);
                widget.setSeekOnStart(mSeekOnStart);
                mSeekOnStart = 0;
                widget.setStartAfterPrepared(mStartAfterPrepared);
                widget.setOverrideExtension(mOverrideExtension);
                widget.setPlayPosition(mPlayPosition);
                widget.setPlayTag(mPlayTag);
            }
            widget.startPlayLogic();
            return;
        }
        Object binding = mPlaybackBinding;
        GSYMediaPlayerListener owner = getGSYVideoManager().listener();
        if (mVideoAllCallBack != null) {
            Debuger.printfLog("onClickStartThumb");
            mVideoAllCallBack.onClickStartThumb(mOriginUrl, mTitle, StandardGSYVideoPlayer.this);
        }
        if (!canContinueStart(binding, owner)) return;
        prepareVideo();
        if (isCurrentMediaListener()) startDismissControlViewTimer();
    }

    /**
     * 显示wifi确定框，如需要自定义继承重写即可
     */
    @Override
    protected void showWifiDialog() {
        if (!NetworkUtils.isAvailable(mContext)) {
            //Toast.makeText(mContext, getResources().getString(R.string.no_net), Toast.LENGTH_LONG).show();
            startPlayLogic();
            return;
        }
        Object binding = mPlaybackBinding;
        GSYMediaPlayerListener owner = getGSYVideoManager().listener();
        AlertDialog.Builder builder = new AlertDialog.Builder(getActivityContext());
        builder.setMessage(getResources().getString(R.string.tips_not_wifi));
        builder.setPositiveButton(getResources().getString(R.string.tips_not_wifi_confirm), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
                if (canContinueStart(binding, owner)) startPlayLogic();
            }
        });
        builder.setNegativeButton(getResources().getString(R.string.tips_not_wifi_cancel), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
            }
        });
        builder.create().show();
    }

    // 17.0.0. Session fullscreen rebinds the controls but leaves this View
    // in its original row. Both gesture dialogs and captures need the whole window.
    private ViewGroup presentation() {
        return widget != null && widget.isDetachedOutput() ? widget.detachedPresentation() : this;
    }

    private void placeGestureDialog(Window window) {
        View root = presentation();
        int[] location = new int[2];
        root.getLocationOnScreen(location);
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.width = root.getWidth();
        params.height = root.getHeight();
        params.x = location[0];
        params.y = location[1];
        window.setAttributes(params);
    }

    /**
     * 触摸显示滑动进度dialog，如需要自定义继承重写即可，记得重写dismissProgressDialog
     */
    @Override
    @SuppressWarnings("ResourceType")
    protected void showProgressDialog(float deltaX, String seekTime, long seekTimePosition, String totalTime, long totalTimeDuration) {
        if (mProgressDialog == null) {
            View localView = LayoutInflater.from(getActivityContext()).inflate(getProgressDialogLayoutId(), null);
            if (localView.findViewById(getProgressDialogProgressId()) instanceof ProgressBar) {
                mDialogProgressBar = ((ProgressBar) localView.findViewById(getProgressDialogProgressId()));
                if (mDialogProgressBarDrawable != null) {
                    mDialogProgressBar.setProgressDrawable(mDialogProgressBarDrawable);
                }
            }
            if (localView.findViewById(getProgressDialogCurrentDurationTextId()) instanceof TextView) {
                mDialogSeekTime = ((TextView) localView.findViewById(getProgressDialogCurrentDurationTextId()));
            }
            if (localView.findViewById(getProgressDialogAllDurationTextId()) instanceof TextView) {
                mDialogTotalTime = ((TextView) localView.findViewById(getProgressDialogAllDurationTextId()));
            }
            if (localView.findViewById(getProgressDialogImageId()) instanceof ImageView) {
                mDialogIcon = ((ImageView) localView.findViewById(getProgressDialogImageId()));
            }
            mProgressDialog = new Dialog(getActivityContext(), R.style.video_style_dialog_progress);
            mProgressDialog.setContentView(localView);
            mProgressDialog.getWindow().addFlags(Window.FEATURE_ACTION_BAR);
            mProgressDialog.getWindow().addFlags(32);
            mProgressDialog.getWindow().addFlags(16);
            if ((dialogColorsSet || mDialogProgressNormalColor != -11) && mDialogTotalTime != null) {
                mDialogTotalTime.setTextColor(mDialogProgressNormalColor);
            }
            if ((dialogColorsSet || mDialogProgressHighLightColor != -11) && mDialogSeekTime != null) {
                mDialogSeekTime.setTextColor(mDialogProgressHighLightColor);
            }
            placeGestureDialog(mProgressDialog.getWindow());
        }
        if (!mProgressDialog.isShowing()) {
            mProgressDialog.show();
        }
        if (mDialogSeekTime != null) {
            mDialogSeekTime.setText(seekTime);
        }
        if (mDialogTotalTime != null) {
            mDialogTotalTime.setText(getResources().getString(R.string.gsy_player_total_time, totalTime));
        }
        if (totalTimeDuration > 0)
            if (mDialogProgressBar != null) {
                mDialogProgressBar.setProgress((int)(seekTimePosition * 100 / totalTimeDuration));
            }
        if (mDialogIcon != null) {
            mDialogIcon.setBackgroundResource(deltaX > 0
                ? R.drawable.video_forward_icon : R.drawable.video_backward_icon);
            mDialogIcon.setContentDescription(getResources().getText(deltaX > 0
                ? R.string.gsy_player_forward : R.string.gsy_player_backward));
        }

    }

    @Override
    protected void dismissProgressDialog() {
        if (mProgressDialog != null) {
            mProgressDialog.dismiss();
            mProgressDialog = null;
        }
    }

    /**
     * 触摸音量dialog，如需要自定义继承重写即可，记得重写dismissVolumeDialog
     */
    @Override
    protected void showVolumeDialog(float deltaY, int volumePercent) {
        if (mVolumeDialog == null) {
            View localView = LayoutInflater.from(getActivityContext()).inflate(getVolumeLayoutId(), null);
            if (localView.findViewById(getVolumeProgressId()) instanceof ProgressBar) {
                mDialogVolumeProgressBar = ((ProgressBar) localView.findViewById(getVolumeProgressId()));
                if (mVolumeProgressDrawable != null && mDialogVolumeProgressBar != null) {
                    mDialogVolumeProgressBar.setProgressDrawable(mVolumeProgressDrawable);
                }
            }
            mVolumeDialog = new Dialog(getActivityContext(), R.style.video_style_dialog_progress);
            mVolumeDialog.setContentView(localView);
            mVolumeDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            mVolumeDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            mVolumeDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            placeGestureDialog(mVolumeDialog.getWindow());
        }
        if (!mVolumeDialog.isShowing()) {
            mVolumeDialog.show();
        }
        if (mDialogVolumeProgressBar != null) {
            mDialogVolumeProgressBar.setProgress(volumePercent);
        }
    }

    @Override
    protected void dismissVolumeDialog() {
        if (mVolumeDialog != null) {
            mVolumeDialog.dismiss();
            mVolumeDialog = null;
        }
    }


    /**
     * 触摸亮度dialog，如需要自定义继承重写即可，记得重写dismissBrightnessDialog
     */
    @Override
    protected void showBrightnessDialog(float percent) {
        if (mBrightnessDialog == null) {
            View localView = LayoutInflater.from(getActivityContext()).inflate(getBrightnessLayoutId(), null);
            if (localView.findViewById(getBrightnessTextId()) instanceof TextView) {
                mBrightnessDialogTv = (TextView) localView.findViewById(getBrightnessTextId());
            }
            mBrightnessDialog = new Dialog(getActivityContext(), R.style.video_style_dialog_progress);
            mBrightnessDialog.setContentView(localView);
            mBrightnessDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            mBrightnessDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            mBrightnessDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            mBrightnessDialog.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
            placeGestureDialog(mBrightnessDialog.getWindow());
        }
        if (!mBrightnessDialog.isShowing()) {
            mBrightnessDialog.show();
        }
        if (mBrightnessDialogTv != null)
            mBrightnessDialogTv.setText(getResources().getString(
                R.string.gsy_player_brightness_percent, (int) (percent * 100)));
    }


    @Override
    protected void dismissBrightnessDialog() {
        if (mBrightnessDialog != null) {
            mBrightnessDialog.dismiss();
            mBrightnessDialog = null;
        }
    }

    @Override
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        StandardGSYVideoPlayer sf = (StandardGSYVideoPlayer) from;
        StandardGSYVideoPlayer st = (StandardGSYVideoPlayer) to;
        if (st.mProgressBar != null && sf.mProgressBar != null) {
            st.mProgressBar.setProgress(sf.mProgressBar.getProgress());
            st.mProgressBar.setSecondaryProgress(sf.mProgressBar.getSecondaryProgress());
        }
        if (st.mTotalTimeTextView != null && sf.mTotalTimeTextView != null) {
            st.mTotalTimeTextView.setText(sf.mTotalTimeTextView.getText());
        }
        if (st.mCurrentTimeTextView != null && sf.mCurrentTimeTextView != null) {
            st.mCurrentTimeTextView.setText(sf.mCurrentTimeTextView.getText());
        }
    }

    /**
     * 将自定义的效果也设置到全屏
     *
     * @param context
     * @param actionBar 是否有actionBar，有的话需要隐藏
     * @param statusBar 是否有状态bar，有的话需要隐藏
     * @return
     */
    @Override
    public GSYBaseVideoPlayer startWindowFullscreen(Context context, boolean actionBar, boolean statusBar) {
        if (widget != null) {
            widget.startWindowFullscreen(context, actionBar, statusBar);
            return this;
        }
        GSYBaseVideoPlayer gsyBaseVideoPlayer = super.startWindowFullscreen(context, actionBar, statusBar);
        if (gsyBaseVideoPlayer != null) {
            StandardGSYVideoPlayer gsyVideoPlayer = (StandardGSYVideoPlayer) gsyBaseVideoPlayer;
            gsyVideoPlayer.setLockClickListener(mLockClickListener);
            gsyVideoPlayer.setNeedLockFull(isNeedLockFull());
            initFullUI(gsyVideoPlayer);
            //比如你自定义了返回案件，但是因为返回按键底层已经设置了返回事件，所以你需要在这里重新增加的逻辑
        }
        return gsyBaseVideoPlayer;
    }

    /********************************各类UI的状态显示*********************************************/

    /**
     * 点击触摸显示和隐藏逻辑
     */
    @Override
    protected void onClickUiToggle(MotionEvent e) {
        if (mIfCurrentIsFullscreen && mLockCurScreen && mNeedLockFull) {
            setViewShowState(mLockScreen, VISIBLE);
            return;
        }

        if (mIfCurrentIsFullscreen && !mSurfaceErrorPlay && mCurrentState == CURRENT_STATE_ERROR) {
            if (mBottomContainer != null) {
                if (mBottomContainer.getVisibility() == View.VISIBLE) {
                    changeUiToPlayingClear();
                } else {
                    changeUiToPlayingShow();
                }
            }
        } else if (mCurrentState == CURRENT_STATE_PREPAREING) {
            if (mBottomContainer != null) {
                if (mBottomContainer.getVisibility() == View.VISIBLE) {
                    changeUiToPrepareingClear();
                } else {
                    changeUiToPreparingShow();
                }
            }
        } else if (mCurrentState == CURRENT_STATE_PLAYING) {
            if (mBottomContainer != null) {
                if (mBottomContainer.getVisibility() == View.VISIBLE) {
                    changeUiToPlayingClear();
                } else {
                    changeUiToPlayingShow();
                }
            }
        } else if (mCurrentState == CURRENT_STATE_PAUSE) {
            if (mBottomContainer != null) {
                if (mBottomContainer.getVisibility() == View.VISIBLE) {
                    changeUiToPauseClear();
                } else {
                    changeUiToPauseShow();
                }
            }
        } else if (mCurrentState == CURRENT_STATE_AUTO_COMPLETE) {
            if (mBottomContainer != null) {
                if (mBottomContainer.getVisibility() == View.VISIBLE) {
                    changeUiToCompleteClear();
                } else {
                    changeUiToCompleteShow();
                }
            }
        } else if (mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START) {
            if (mBottomContainer != null) {
                if (mBottomContainer.getVisibility() == View.VISIBLE) {
                    changeUiToPlayingBufferingClear();
                } else {
                    changeUiToPlayingBufferingShow();
                }
            }
        }
    }

    @Override
    protected void hideAllWidget() {
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mTopContainer, INVISIBLE);
        setViewShowState(mBottomProgressBar, VISIBLE);
        setViewShowState(mStartButton, INVISIBLE);
    }


    @Override
    protected void changeUiToNormal() {
        Debuger.printfLog("changeUiToNormal");

        setViewShowState(mTopContainer, VISIBLE);
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mStartButton, VISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, VISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, (mIfCurrentIsFullscreen && mNeedLockFull) ? VISIBLE : GONE);

        updateStartImage();
        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
    }

    @Override
    protected void changeUiToPreparingShow() {
        Debuger.printfLog("changeUiToPreparingShow");

        setViewShowState(mTopContainer, VISIBLE);
        setViewShowState(mBottomContainer, VISIBLE);
        setViewShowState(mStartButton, INVISIBLE);
        setViewShowState(mLoadingProgressBar, VISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ENDownloadView enDownloadView = (ENDownloadView) mLoadingProgressBar;
            if (enDownloadView.getCurrentState() == ENDownloadView.STATE_PRE) {
                ((ENDownloadView) mLoadingProgressBar).start();
            }
        }
    }

    @Override
    protected void changeUiToPlayingShow() {
        Debuger.printfLog("changeUiToPlayingShow");

        if (mLockCurScreen && mNeedLockFull) {
            setViewShowState(mLockScreen, VISIBLE);
            return;
        }

        setViewShowState(mTopContainer, VISIBLE);
        setViewShowState(mBottomContainer, VISIBLE);
        setViewShowState(mStartButton, VISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, (mIfCurrentIsFullscreen && mNeedLockFull) ? VISIBLE : GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
        updateStartImage();
    }

    @Override
    protected void changeUiToPauseShow() {
        Debuger.printfLog("changeUiToPauseShow");
        if (mLockCurScreen && mNeedLockFull) {
            setViewShowState(mLockScreen, VISIBLE);
            return;
        }
        setViewShowState(mTopContainer, VISIBLE);
        setViewShowState(mBottomContainer, VISIBLE);
        setViewShowState(mStartButton, VISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, (mIfCurrentIsFullscreen && mNeedLockFull) ? VISIBLE : GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
        updateStartImage();
        updatePauseCover();
    }

    @Override
    protected void changeUiToPlayingBufferingShow() {
        Debuger.printfLog("changeUiToPlayingBufferingShow");

        setViewShowState(mTopContainer, VISIBLE);
        setViewShowState(mBottomContainer, VISIBLE);
        setViewShowState(mStartButton, INVISIBLE);
        setViewShowState(mLoadingProgressBar, VISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ENDownloadView enDownloadView = (ENDownloadView) mLoadingProgressBar;
            if (enDownloadView.getCurrentState() == ENDownloadView.STATE_PRE) {
                ((ENDownloadView) mLoadingProgressBar).start();
            }
        }
    }

    @Override
    protected void changeUiToCompleteShow() {
        Debuger.printfLog("changeUiToCompleteShow");

        setViewShowState(mTopContainer, VISIBLE);
        setViewShowState(mBottomContainer, VISIBLE);
        setViewShowState(mStartButton, VISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, VISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, (mIfCurrentIsFullscreen && mNeedLockFull) ? VISIBLE : GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
        updateStartImage();
    }

    @Override
    protected void changeUiToError() {
        Debuger.printfLog("changeUiToError");

        setViewShowState(mTopContainer, INVISIBLE);
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mStartButton, VISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, (mIfCurrentIsFullscreen && mNeedLockFull) ? VISIBLE : GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
        updateStartImage();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        dismissGestureDialogs();
    }

    private void dismissGestureDialogs() {
        dismissProgressDialog();
        dismissVolumeDialog();
        dismissBrightnessDialog();
    }

    /**
     * 触摸进度dialog的layoutId
     * 继承后重写可返回自定义
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogLayoutId() {
        return R.layout.video_progress_dialog;
    }

    /**
     * 触摸进度dialog的进度条id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogProgressId() {
        return R.id.duration_progressbar;
    }

    /**
     * 触摸进度dialog的当前时间文本
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogCurrentDurationTextId() {
        return R.id.tv_current;
    }

    /**
     * 触摸进度dialog全部时间文本
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogAllDurationTextId() {
        return R.id.tv_duration;
    }

    /**
     * 触摸进度dialog的图片id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogImageId() {
        return R.id.duration_image_tip;
    }

    /**
     * 音量dialog的layoutId
     * 继承后重写可返回自定义
     * 有自定义的实现逻辑可重载showVolumeDialog方法
     */
    protected int getVolumeLayoutId() {
        return R.layout.video_volume_dialog;
    }

    /**
     * 音量dialog的百分比进度条 id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showVolumeDialog方法
     */
    protected int getVolumeProgressId() {
        return R.id.volume_progressbar;
    }


    /**
     * 亮度dialog的layoutId
     * 继承后重写可返回自定义
     * 有自定义的实现逻辑可重载showBrightnessDialog方法
     */
    protected int getBrightnessLayoutId() {
        return R.layout.video_brightness;
    }

    /**
     * 亮度dialog的百分比text id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showBrightnessDialog方法
     */
    protected int getBrightnessTextId() {
        return R.id.app_video_brightness;
    }

    protected void changeUiToPrepareingClear() {
        Debuger.printfLog("changeUiToPrepareingClear");

        setViewShowState(mTopContainer, INVISIBLE);
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mStartButton, INVISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
    }

    protected void changeUiToPlayingClear() {
        Debuger.printfLog("changeUiToPlayingClear");
        changeUiToClear();
        setViewShowState(mBottomProgressBar, VISIBLE);
    }

    protected void changeUiToPauseClear() {
        Debuger.printfLog("changeUiToPauseClear");
        changeUiToClear();
        setViewShowState(mBottomProgressBar, VISIBLE);
        updatePauseCover();
    }

    protected void changeUiToPlayingBufferingClear() {
        Debuger.printfLog("changeUiToPlayingBufferingClear");

        setViewShowState(mTopContainer, INVISIBLE);
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mStartButton, INVISIBLE);
        setViewShowState(mLoadingProgressBar, VISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, VISIBLE);
        setViewShowState(mLockScreen, GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ENDownloadView enDownloadView = (ENDownloadView) mLoadingProgressBar;
            if (enDownloadView.getCurrentState() == ENDownloadView.STATE_PRE) {
                ((ENDownloadView) mLoadingProgressBar).start();
            }
        }
        updateStartImage();
    }

    protected void changeUiToClear() {
        Debuger.printfLog("changeUiToClear");

        setViewShowState(mTopContainer, INVISIBLE);
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mStartButton, INVISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, INVISIBLE);
        setViewShowState(mBottomProgressBar, INVISIBLE);
        setViewShowState(mLockScreen, GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
    }

    protected void changeUiToCompleteClear() {
        Debuger.printfLog("changeUiToCompleteClear");

        setViewShowState(mTopContainer, INVISIBLE);
        setViewShowState(mBottomContainer, INVISIBLE);
        setViewShowState(mStartButton, VISIBLE);
        setViewShowState(mLoadingProgressBar, INVISIBLE);
        setViewShowState(mThumbImageViewLayout, VISIBLE);
        setViewShowState(mBottomProgressBar, VISIBLE);
        setViewShowState(mLockScreen, (mIfCurrentIsFullscreen && mNeedLockFull) ? VISIBLE : GONE);

        if (mLoadingProgressBar instanceof ENDownloadView) {
            ((ENDownloadView) mLoadingProgressBar).reset();
        }
        updateStartImage();
    }

    /**
     * 定义开始按键显示
     */
    protected void updateStartImage() {
        if (mStartButton instanceof ENPlayView) {
            ENPlayView enPlayView = (ENPlayView) mStartButton;
            enPlayView.setDuration(500);
            if (mCurrentState == CURRENT_STATE_PLAYING) {
                enPlayView.play();
            } else if (mCurrentState == CURRENT_STATE_ERROR) {
                enPlayView.pause();
            } else {
                enPlayView.pause();
            }
        } else if (mStartButton instanceof ImageView) {
            ImageView imageView = (ImageView) mStartButton;
            if (mCurrentState == CURRENT_STATE_PLAYING) {
                imageView.setImageResource(R.drawable.video_click_pause_selector);
            } else if (mCurrentState == CURRENT_STATE_ERROR) {
                imageView.setImageResource(R.drawable.video_click_error_selector);
            } else {
                imageView.setImageResource(R.drawable.video_click_play_selector);
            }
        }
    }

    /**
     * 全屏的UI逻辑
     */
    private void initFullUI(StandardGSYVideoPlayer standardGSYVideoPlayer) {

        if (mBottomProgressDrawable != null) {
            standardGSYVideoPlayer.setBottomProgressBarDrawable(mBottomProgressDrawable);
        }

        if (mBottomShowProgressDrawable != null || mBottomShowProgressThumbDrawable != null) {
            standardGSYVideoPlayer.setBottomShowProgressBarDrawable(mBottomShowProgressDrawable,
                mBottomShowProgressThumbDrawable);
        }

        if (mVolumeProgressDrawable != null) {
            standardGSYVideoPlayer.setDialogVolumeProgressBar(mVolumeProgressDrawable);
        }

        if (mDialogProgressBarDrawable != null) {
            standardGSYVideoPlayer.setDialogProgressBar(mDialogProgressBarDrawable);
        }

        if (dialogColorsSet || (mDialogProgressHighLightColor != -11 && mDialogProgressNormalColor != -11)) {
            standardGSYVideoPlayer.setDialogProgressColor(mDialogProgressHighLightColor, mDialogProgressNormalColor);
        }
    }

    /**
     * 底部进度条-弹出的
     */
    public void setBottomShowProgressBarDrawable(Drawable drawable, Drawable thumb) {
        if (drawable != null) {
            mBottomShowProgressDrawable = drawable;
            if (widget == null && mProgressBar != null) mProgressBar.setProgressDrawable(drawable);
        }
        if (thumb != null) {
            mBottomShowProgressThumbDrawable = thumb;
            if (widget == null && mProgressBar != null) mProgressBar.setThumb(thumb);
        }
        // 17.0.0. Drawable only keeps one callback. The active output owns invalidation.
        if (widget != null) {
            widget.setBottomShowProgressBarDrawable(drawable, thumb);
            if (useStandardSessionControls() && mProgressBar != null) {
                if (drawable != null) mProgressBar.setProgressDrawable(copyStyle(drawable));
                if (thumb != null) mProgressBar.setThumb(copyStyle(thumb));
            }
        }
    }

    /**
     * 底部进度条-非弹出
     */
    public void setBottomProgressBarDrawable(Drawable drawable) {
        mBottomProgressDrawable = drawable;
        if (widget != null) {
            widget.setBottomProgressBarDrawable(drawable);
            bindBottomProgress();
        }
        else if (mBottomProgressBar != null) mBottomProgressBar.setProgressDrawable(drawable);
    }

    /**
     * 声音进度条
     */
    public void setDialogVolumeProgressBar(Drawable drawable) {
        mVolumeProgressDrawable = drawable;
    }


    /**
     * 中间进度条
     */
    public void setDialogProgressBar(Drawable drawable) {
        mDialogProgressBarDrawable = drawable;
    }

    /**
     * 中间进度条字体颜色
     */
    public void setDialogProgressColor(int highLightColor, int normalColor) {
        dialogColorsSet = true;
        mDialogProgressHighLightColor = highLightColor;
        mDialogProgressNormalColor = normalColor;
    }


    /************************************* 关于截图的 ****************************************/

    private final FrameCapture outputCapture = new FrameCapture();

    private static View outputChild(View view) {
        if (view instanceof SurfaceView || view instanceof TextureView) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = outputChild(group.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }

    // 17.0.0. Look only beneath the active VideoSurface. A thumbnail or ad overlay
    // may contain a separate decoder whose pixels must never satisfy this request.
    private VideoSurface outputContainer() {
        ViewGroup target = widget != null ? widget.getPlayerView() : mTextureViewContainer;
        if (target != null) for (int i = 0; i < target.getChildCount(); i++) {
            View view = target.getChildAt(i);
            if (view instanceof VideoSurface) return (VideoSurface) view;
        }
        return null;
    }

    private void captureOutput(VideoSurface target, boolean high, GSYVideoShotListener listener) {
        if (listener == null) return;
        PlaybackController owner = getController();
        View output = outputChild(target);
        if (owner == null || owner.isReleased() || owner.state().index < 0 || output == null || !output.isAttachedToWindow()) {
            listener.getBitmap(null);
            return;
        }
        long selection = owner.state().selection;
        long outputId = owner.getPlaybackSnapshot().outputId;
        outputCapture.read(output, high, bitmap -> {
            if (owner.isReleased() || owner != getController() || owner.state().index < 0 || owner.state().selection != selection
                    || owner.getPlaybackSnapshot().outputId != outputId || target != outputContainer()
                    || output != outputChild(target) || !output.isAttachedToWindow()) {
                if (bitmap != null) bitmap.recycle();
                listener.getBitmap(null);
            } else listener.getBitmap(bitmap);
        });
    }

    /**
     * 获取截图
     */
    public void taskShotPic(GSYVideoShotListener gsyVideoShotListener) {
        this.taskShotPic(gsyVideoShotListener, false);
    }

    /**
     * 获取截图
     *
     * @param high 是否需要高清的
     */
    public void taskShotPic(GSYVideoShotListener gsyVideoShotListener, boolean high) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> taskShotPic(gsyVideoShotListener, high));
            return;
        }
        StandardGSYVideoPlayer player = getCurrentStandardPlayer();
        VideoSurface target = player.outputContainer();
        if (target != null) {
            player.captureOutput(target, high, gsyVideoShotListener);
            return;
        }
        GSYRenderView render = player.getRenderProxy();
        if (render != null) {
            render.taskShotPic(gsyVideoShotListener, high);
        } else if (gsyVideoShotListener != null) {
            gsyVideoShotListener.getBitmap(null);
        }
    }

    /**
     * 保存截图
     */
    public void saveFrame(final File file, GSYVideoShotSaveListener gsyVideoShotSaveListener) {
        saveFrame(file, false, gsyVideoShotSaveListener);
    }

    /**
     * 保存截图
     *
     * @param high 是否需要高清的
     */
    public void saveFrame(final File file, final boolean high, final GSYVideoShotSaveListener gsyVideoShotSaveListener) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> saveFrame(file, high, gsyVideoShotSaveListener));
            return;
        }
        StandardGSYVideoPlayer player = getCurrentStandardPlayer();
        VideoSurface target = player.outputContainer();
        if (target != null) {
            player.captureOutput(target, high, bitmap -> FileUtils.saveFrameAsync(bitmap, file, gsyVideoShotSaveListener));
            return;
        }
        GSYRenderView render = player.getRenderProxy();
        if (render != null) {
            render.saveFrame(file, high, gsyVideoShotSaveListener);
        } else if (gsyVideoShotSaveListener != null) {
            gsyVideoShotSaveListener.result(false, file);
        }
    }

    /**
     * 获取完整播放器截图，包含视频帧和播放器 UI。
     */
    public void taskShotPicWithView(GSYVideoShotListener gsyVideoShotListener) {
        taskShotPicWithView(gsyVideoShotListener, false);
    }

    /**
     * 获取完整播放器截图，包含视频帧和播放器 UI。
     *
     * @param high 是否需要高清的
     */
    public void taskShotPicWithView(final GSYVideoShotListener gsyVideoShotListener, final boolean high) {
        if (gsyVideoShotListener == null) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    taskShotPicWithView(gsyVideoShotListener, high);
                }
            });
            return;
        }

        final StandardGSYVideoPlayer currentPlayer = getCurrentStandardPlayer();
        final ViewGroup visible = currentPlayer.presentation();
        if (visible.getWidth() <= 0 || visible.getHeight() <= 0) {
            gsyVideoShotListener.getBitmap(null);
            return;
        }

        final Bitmap.Config bitmapConfig = high ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        final VideoSurface target = currentPlayer.outputContainer();
        final GSYRenderView renderProxy = target == null ? currentPlayer.getRenderProxy() : null;
        final View renderView = target != null ? outputChild(target) : renderProxy != null ? renderProxy.getShowView() : null;
        final int width = visible.getWidth(), height = visible.getHeight();
        if (renderView == null || !FrameCapture.fitsBudget(width, height, high ? 8 : 4)) {
            gsyVideoShotListener.getBitmap(null);
            return;
        }
        currentPlayer.taskShotPic(bitmap -> {
            Bitmap result = null;
            try {
                if (bitmap != null && (target != null || currentPlayer.getRenderProxy() == renderProxy)
                        && currentPlayer.presentation() == visible
                        && visible.getWidth() == width && visible.getHeight() == height) {
                    result = Bitmap.createBitmap(width, height, bitmapConfig);
                    Canvas canvas = new Canvas(result);
                    canvas.drawBitmap(bitmap, null, resolveRenderRect(visible, renderView), null);
                    drawOverlayChildren(canvas, visible, renderView,
                        target != null ? target : currentPlayer.mTextureViewContainer);
                }
            } catch (RuntimeException failed) {
                if (result != null) result.recycle();
                result = null;
            } finally {
                if (bitmap != null) bitmap.recycle();
            }
            gsyVideoShotListener.getBitmap(result);
        }, high);
    }

    /**
     * 保存完整播放器截图，包含视频帧和播放器 UI。
     */
    public void saveFrameWithView(final File file, GSYVideoShotSaveListener gsyVideoShotSaveListener) {
        saveFrameWithView(file, false, gsyVideoShotSaveListener);
    }

    /**
     * 保存完整播放器截图，包含视频帧和播放器 UI。
     *
     * @param high 是否需要高清的
     */
    public void saveFrameWithView(final File file, final boolean high, final GSYVideoShotSaveListener gsyVideoShotSaveListener) {
        taskShotPicWithView(new GSYVideoShotListener() {
            @Override
            public void getBitmap(Bitmap bitmap) {
                FileUtils.saveFrameAsync(bitmap, file, gsyVideoShotSaveListener);
            }
        }, high);
    }

    private StandardGSYVideoPlayer getCurrentStandardPlayer() {
        GSYBaseVideoPlayer currentPlayer = getCurrentPlayer();
        if (currentPlayer instanceof StandardGSYVideoPlayer) {
            return (StandardGSYVideoPlayer) currentPlayer;
        }
        return this;
    }

    private Rect resolveRenderRect(View player, View renderView) {
        if (renderView == null || renderView.getWidth() <= 0 || renderView.getHeight() <= 0) {
            return new Rect(0, 0, player.getWidth(), player.getHeight());
        }
        int[] playerLocation = new int[2];
        int[] renderLocation = new int[2];
        player.getLocationInWindow(playerLocation);
        renderView.getLocationInWindow(renderLocation);
        int left = renderLocation[0] - playerLocation[0];
        int top = renderLocation[1] - playerLocation[1];
        return new Rect(left, top, left + renderView.getWidth(), top + renderView.getHeight());
    }

    private void drawOverlayChildren(Canvas canvas, ViewGroup parent, View renderView, View renderContainer) {
        int childCount = parent.getChildCount();
        for (int i = 0; i < childCount; i++) {
            drawOverlayView(canvas, parent.getChildAt(i), renderView, renderContainer);
        }
    }

    private void drawOverlayView(Canvas canvas, View view, View renderView, View renderContainer) {
        if (view == null || view.getVisibility() != VISIBLE || view.getAlpha() <= 0f
            || view == renderView || view == renderContainer) {
            return;
        }

        int width = view.getWidth();
        int height = view.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        int saveCount = canvas.save();
        canvas.translate(view.getLeft(), view.getTop());
        if (view.getRotation() != 0 || view.getScaleX() != 1f || view.getScaleY() != 1f) {
            canvas.translate(view.getPivotX(), view.getPivotY());
            canvas.rotate(view.getRotation());
            canvas.scale(view.getScaleX(), view.getScaleY());
            canvas.translate(-view.getPivotX(), -view.getPivotY());
        }
        canvas.clipRect(0, 0, width, height);

        int alphaSaveCount = -1;
        if (view.getAlpha() < 1f) {
            alphaSaveCount = canvas.saveLayerAlpha(0, 0, width, height, (int) (view.getAlpha() * 255));
        }

        if (view instanceof ViewGroup && (isAncestorOf(view, renderContainer) || isAncestorOf(view, renderView))) {
            drawOverlayChildren(canvas, (ViewGroup) view, renderView, renderContainer);
        } else {
            view.draw(canvas);
        }

        if (alphaSaveCount > 0) {
            canvas.restoreToCount(alphaSaveCount);
        }
        canvas.restoreToCount(saveCount);
    }

    private boolean isAncestorOf(View parent, View child) {
        if (parent == null || child == null) {
            return false;
        }
        ViewParent viewParent = child.getParent();
        while (viewParent instanceof View) {
            if (viewParent == parent) {
                return true;
            }
            viewParent = viewParent.getParent();
        }
        return false;
    }

    /**
     * 重新开启进度查询以及控制view消失的定时任务
     * 用于解决GSYVideoHelper中通过removeview方式做全屏切换导致的定时任务停止的问题
     * GSYVideoControlView   onDetachedFromWindow（）
     */
    public void restartTimerTask() {
        startProgressTimer();
        startDismissControlViewTimer();
    }
}
