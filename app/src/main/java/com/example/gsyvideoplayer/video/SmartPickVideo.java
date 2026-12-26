package com.example.gsyvideoplayer.video;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.example.gsyvideoplayer.R;
import com.example.gsyvideoplayer.model.SwitchVideoModel;
import com.example.gsyvideoplayer.view.LoadingDialog;
import com.example.gsyvideoplayer.view.SwitchVideoTypeDialog;
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 无缝切换视频的DEMO
 * 这里是切换清晰度，稍微修改下也可以作为切换下一集等
 */

public class SmartPickVideo extends StandardGSYVideoPlayer {

    private static final int CHANGE_TIMEOUT_MS = 10 * 1000;
    private static final int CHANGE_SEEK_RESYNC_THRESHOLD_MS = 800;
    private static final int MAX_CHANGE_SEEK_SYNC_COUNT = 1;
    private static final int CHANGE_COMMIT_POSITION_TOLERANCE_MS = 1200;
    private static final int CHANGE_SEEK_RETRY_DELAY_MS = 300;
    private static final int MAX_CHANGE_SEEK_RETRY_COUNT = 2;
    private static final int INVALID_SOURCE_POSITION = -1;

    private TextView mSwitchSize;

    private List<SwitchVideoModel> mUrlList = new ArrayList<>();
    private Object mListBinding;
    private Map<String, String> mCandidateHeaders;

    //记住切换数据源类型
    private int mType = 0;
    //数据源
    private int mSourcePosition = 0;
    private int mPreSourcePosition = 0;

    private String mTypeText = "标准";

    private GSYVideoBaseManager mOriginManager;
    private GSYVideoManager mTmpManager;

    //切换过程中最好弹出loading，不给其他任何操作
    private LoadingDialog mLoadingDialog;

    private boolean isChanging;
    // 15.0.0 之后：管理器弱引用监听器。候选准备期间由当前 View 持有，交接后释放。
    private GSYMediaPlayerListener mCandidateListener;
    private Surface mCandidateSurface;
    private int mPendingSourcePosition = INVALID_SOURCE_POSITION;
    private int mChangeSessionId;
    private long mChangeSeekPosition;
    private long mLastKnownChangePosition;
    private int mChangeSeekSyncCount;
    private int mChangeSeekRetryCount;
    private boolean mWasPlayingBeforeChange;
    private boolean mPausedOriginForResync;

    private final Runnable mChangeTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (isCurrentChangeSession(mChangeSessionId)) {
                cancelChange("切换超时");
            } else if (isChanging) {
                cancelChangeForLifecycle();
            }
        }
    };

    /**
     * 1.5.0开始加入，如果需要不同布局区分功能，需要重载
     */
    public SmartPickVideo(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public SmartPickVideo(Context context) {
        super(context);
    }

    public SmartPickVideo(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void init(Context context) {
        super.init(context);
        initView();
    }

    private void initView() {
        mSwitchSize = (TextView) findViewById(R.id.switchSize);
        //切换视频清晰度
        mSwitchSize.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mHadPlay && !isChanging) {
                    showSwitchDialog();
                }
            }
        });
    }

    /**
     * 设置播放URL
     *
     * @param url           播放url
     * @param cacheWithPlay 是否边播边缓存
     * @param title         title
     * @return
     */
    public boolean setUp(List<SwitchVideoModel> url, boolean cacheWithPlay, String title) {
        return setUp(url, cacheWithPlay, null, title);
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
    public boolean setUp(List<SwitchVideoModel> url, boolean cacheWithPlay, File cachePath, String title) {
        // 16.0.0: publish choices only after the underlying source has been admitted.
        List<SwitchVideoModel> choices = SampleVideo.snapshotSources(url);
        if (choices.isEmpty()) {
            clearStagedHeaders();
            return false;
        }
        int selected = mSourcePosition < choices.size() ? mSourcePosition : 0;
        SwitchVideoModel source = choices.get(selected);
        if (!setUp(source.getUrl(), cacheWithPlay, cachePath, title)) return false;
        mUrlList = choices;
        mListBinding = mSourceBinding;
        mSourcePosition = selected;
        mTypeText = source.getName();
        mSwitchSize.setText(mTypeText);
        mLastKnownChangePosition = 0;
        return true;
    }

    @Override
    public int getLayoutId() {
        return R.layout.sample_video_pick;
    }


    // 16.0.0: clone alongside the source, before callbacks, without a second setUp on exit.
    @Override
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        SmartPickVideo source = (SmartPickVideo) from;
        SmartPickVideo target = (SmartPickVideo) to;
        if (target.mIfCurrentIsFullscreen) {
            target.mListItemRect = source.mListItemRect;
            target.mListItemSize = source.mListItemSize;
        }
        target.mSourcePosition = source.mSourcePosition;
        target.mType = source.mType;
        target.mUrlList = source.mUrlList;
        target.mListBinding = source.mListBinding;
        target.mTypeText = source.mTypeText;
        target.mSwitchSize.setText(source.mTypeText);
        target.mLastKnownChangePosition = source.mLastKnownChangePosition;
    }

    /**
     * 弹出切换清晰度
     */
    private void showSwitchDialog() {
        if (!mHadPlay || !isCurrentMediaListener() || mListBinding != mSourceBinding) return;
        Object binding = mPlaybackBinding;
        SwitchVideoTypeDialog switchVideoTypeDialog = new SwitchVideoTypeDialog(getContext());
        switchVideoTypeDialog.initList(mUrlList, new SwitchVideoTypeDialog.OnListItemClickListener() {
            @Override
            public void onItemClick(int position) {
                if (binding == mPlaybackBinding) resolveStartChange(position);
            }
        });
        switchVideoTypeDialog.show();
    }


    private void applySourcePosition(int position) {
        if (!isValidSourcePosition(position)) {
            return;
        }
        SwitchVideoModel switchVideoModel = mUrlList.get(position);
        mSourcePosition = position;
        mTypeText = switchVideoModel.getName();
        mOriginUrl = switchVideoModel.getUrl();
        mUrl = switchVideoModel.getUrl();
        mSwitchSize.setText(mTypeText);
    }


    private GSYMediaPlayerListener createChangeMediaPlayerListener(final int sessionId) {
        return new GSYMediaPlayerListener() {
            @Override
            public void onPrepared() {
                post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isCurrentChangeSession(sessionId)) {
                            return;
                        }
                        long targetPosition = getLatestOriginChangePosition();
                        if (!isChangeTargetPositionReliable(targetPosition)) {
                            cancelChange("当前位置无法切换");
                            return;
                        }
                        mChangeSeekPosition = targetPosition;
                        mTmpManager.start();
                        mTmpManager.seekTo(mChangeSeekPosition);
                    }
                });
            }

            @Override
            public void onAutoCompletion() {

            }

            @Override
            public void onCompletion() {

            }

            @Override
            public void onBufferingUpdate(int percent) {

            }

            @Override
            public void onSeekComplete() {
                post(new Runnable() {
                    @Override
                    public void run() {
                        if (isCurrentChangeSession(sessionId)) {
                            handleChangeSeekComplete(sessionId);
                        }
                    }
                });
            }

            @Override
            public void onError(int what, int extra) {
                post(new Runnable() {
                    @Override
                    public void run() {
                        if (isCurrentChangeSession(sessionId)) {
                            cancelChange("切换失败");
                        }
                    }
                });
            }

            @Override
            public void onInfo(int what, int extra) {
                if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START
                        && mCandidateSurface != null) {
                    post(() -> confirmCandidateFrame(sessionId));
                }
            }

            @Override
            public void onVideoSizeChanged() {

            }

            @Override
            public void onBackFullscreen() {

            }

            @Override
            public void onVideoPause() {

            }

            @Override
            public void onVideoResume() {

            }

            @Override
            public void onVideoResume(boolean seek) {

            }
        };
    }

    private void resolveStartChange(int position) {
        if (isChanging || !isCurrentMediaListener() || !isValidSourcePosition(position)) {
            return;
        }
        final String name = mUrlList.get(position).getName();
        if (mSourcePosition != position) {
            if ((mCurrentState == GSYVideoPlayer.CURRENT_STATE_PLAYING
                    || mCurrentState == GSYVideoPlayer.CURRENT_STATE_PAUSE)) {
                if (!isSurfaceAvailableForChange()) {
                    Toast.makeText(getContext(), "当前画面不可切换", Toast.LENGTH_LONG).show();
                    return;
                }
                final String url = mUrlList.get(position).getUrl();
                mPreSourcePosition = mSourcePosition;
                mOriginManager = GSYVideoManager.instance();
                updateLastKnownChangePosition(getCurrentPositionWhenPlaying());
                mPendingSourcePosition = position;
                mWasPlayingBeforeChange = mCurrentState == GSYVideoPlayer.CURRENT_STATE_PLAYING;
                mChangeSeekPosition = getLatestOriginChangePosition();
                if (!isChangeTargetPositionReliable(mChangeSeekPosition)) {
                    clearPendingChange();
                    Toast.makeText(getContext(), "当前位置无法切换", Toast.LENGTH_LONG).show();
                    return;
                }
                showLoading();
                cancelProgressTimer();
                hideAllWidget();
                if (mTitle != null && mTitleTextView != null) {
                    mTitleTextView.setText(mTitle);
                }
                mChangeSeekSyncCount = 0;
                mChangeSeekRetryCount = 0;
                isChanging = true;
                final int sessionId = ++mChangeSessionId;
                mSwitchSize.setText(name);
                //创建临时管理器执行加载播放
                try {
                    mCandidateListener = createChangeMediaPlayerListener(sessionId);
                    mTmpManager = GSYVideoManager.tmpInstance(mCandidateListener);
                    mTmpManager.initContext(getContext().getApplicationContext());
                    // 16.0.0: the active URL's credentials never apply to another rendition.
                    mCandidateHeaders = headersForSource(url);
                    mTmpManager.prepare(url, mCandidateHeaders, mLooping, mSpeed, mCache, mCachePath, null);
                    mTmpManager.setSessionMuted(true);
                    postDelayed(mChangeTimeoutRunnable, CHANGE_TIMEOUT_MS);
                    changeUiToPlayingBufferingShow();
                } catch (Exception e) {
                    Debuger.printfError("change video prepare error " + e.getMessage());
                    cancelChange("切换失败");
                }
            }
        } else {
            Toast.makeText(getContext(), "已经是 " + name, Toast.LENGTH_LONG).show();
        }
    }

    Map<String, String> headersForSource(String url) {
        return copyHeaders(url != null && url.equals(mOriginUrl) ? mMapHeadData : null);
    }

    @Override
    protected void invalidateBinding() {
        if (isChanging) releaseTmpManager();
        super.invalidateBinding();
    }

    private boolean isCurrentChangeSession(int sessionId) {
        return isChanging && mTmpManager != null && sessionId == mChangeSessionId
                && mListBinding == mSourceBinding && mOriginManager == GSYVideoManager.instance()
                && mOriginManager.listener() == this;
    }

    private boolean resyncChangePositionIfNeeded() {
        if (!isChanging || mTmpManager == null || !mWasPlayingBeforeChange
                || mChangeSeekSyncCount >= MAX_CHANGE_SEEK_SYNC_COUNT) {
            return false;
        }
        long latestPosition = getLatestOriginChangePosition();
        if (latestPosition - mChangeSeekPosition <= CHANGE_SEEK_RESYNC_THRESHOLD_MS) {
            return false;
        }
        mChangeSeekPosition = latestPosition;
        mChangeSeekSyncCount++;
        if (mOriginManager != null) {
            mOriginManager.pause();
        }
        mPausedOriginForResync = true;
        mTmpManager.seekTo(mChangeSeekPosition);
        return true;
    }

    private void handleChangeSeekComplete(int sessionId) {
        if (!isCurrentChangeSession(sessionId)) {
            return;
        }
        if (resyncChangePositionIfNeeded()) {
            return;
        }
        if (isTmpSeekPositionAcceptable()) {
            if (!isViewActiveForChange() || mOriginManager != GSYVideoManager.instance()
                    || mOriginManager.listener() != this) {
                cancelChangeForLifecycle();
                return;
            }
            if (mCandidateSurface != null) return;
            // Keep the original session until the muted candidate actually updates this output.
            mCandidateSurface = mSurface;
            if (mWasPlayingBeforeChange && !mPausedOriginForResync) {
                mOriginManager.pause();
                mPausedOriginForResync = true;
            }
            mOriginManager.setDisplay(null);
            mTmpManager.setDisplay(mCandidateSurface);
            // 16.0.0: GSYSurfaceView 没有 onSurfaceUpdated 回调，且 IJK/System/Ali 在 setDisplay 后
            // 不再重发 MEDIA_INFO_VIDEO_RENDERING_START，这里为 SurfaceView 增加短轮询确认。
            if (mTextureView != null && mTextureView.getShowView() instanceof com.shuyu.gsyvideoplayer.render.view.GSYSurfaceView) {
                startSurfaceViewConfirmPoll(sessionId, getTmpCurrentPosition(), System.currentTimeMillis());
            }
            return;
        }
        if (mChangeSeekRetryCount < MAX_CHANGE_SEEK_RETRY_COUNT) {
            retryTmpSeek(sessionId);
        } else {
            Debuger.printfError("change video cancel, target seek is not accurate. target="
                    + mChangeSeekPosition + ", tmp=" + getTmpCurrentPosition());
            cancelChange("目标视频不支持精准切换");
        }
    }

    private void retryTmpSeek(final int sessionId) {
        mChangeSeekRetryCount++;
        mChangeSeekPosition = getLatestOriginChangePosition();
        if (!isChangeTargetPositionReliable(mChangeSeekPosition)) {
            cancelChange("当前位置无法切换");
            return;
        }
        Debuger.printfError("change video seek retry " + mChangeSeekRetryCount
                + ", target=" + mChangeSeekPosition + ", tmp=" + getTmpCurrentPosition());
        postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isCurrentChangeSession(sessionId)) {
                    mTmpManager.seekTo(mChangeSeekPosition);
                }
            }
        }, CHANGE_SEEK_RETRY_DELAY_MS);
    }

    private boolean isTmpSeekPositionAcceptable() {
        long tmpPosition = getTmpCurrentPosition();
        if (mChangeSeekPosition <= CHANGE_COMMIT_POSITION_TOLERANCE_MS) {
            return tmpPosition <= CHANGE_COMMIT_POSITION_TOLERANCE_MS;
        }
        return Math.abs(tmpPosition - mChangeSeekPosition) <= CHANGE_COMMIT_POSITION_TOLERANCE_MS;
    }

    private long getTmpCurrentPosition() {
        try {
            if (mTmpManager != null) {
                return mTmpManager.getCurrentPosition();
            }
        } catch (Exception e) {
            Debuger.printfError("get tmp position error " + e.getMessage());
        }
        return 0;
    }

    @Override
    public void onSurfaceUpdated(Surface surface) {
        super.onSurfaceUpdated(surface);
        if (surface != null && surface == mCandidateSurface) {
            confirmCandidateFrame(mChangeSessionId);
        }
    }

    private Runnable mSurfaceConfirmPoll;

    private void startSurfaceViewConfirmPoll(final int sessionId, final long basePosition, final long startedAt) {
        cancelSurfaceViewConfirmPoll();
        mSurfaceConfirmPoll = new Runnable() {
            @Override
            public void run() {
                if (!isCurrentChangeSession(sessionId) || mCandidateSurface == null) {
                    mSurfaceConfirmPoll = null;
                    return;
                }
                long elapsed = System.currentTimeMillis() - startedAt;
                boolean playing = mTmpManager != null && mTmpManager.isPlaying();
                long pos = getTmpCurrentPosition();
                if (!mWasPlayingBeforeChange || pos > basePosition || (playing && elapsed >= 120L)) {
                    mSurfaceConfirmPoll = null;
                    confirmCandidateFrame(sessionId);
                    return;
                }
                postDelayed(this, 40L);
            }
        };
        postDelayed(mSurfaceConfirmPoll, 40L);
    }

    private void cancelSurfaceViewConfirmPoll() {
        if (mSurfaceConfirmPoll != null) {
            removeCallbacks(mSurfaceConfirmPoll);
            mSurfaceConfirmPoll = null;
        }
    }

    private void confirmCandidateFrame(int sessionId) {
        cancelSurfaceViewConfirmPoll();
        if (!isCurrentChangeSession(sessionId) || mCandidateSurface == null) return;
        if (mCandidateSurface != mSurface || mOriginManager != GSYVideoManager.instance()
                || mOriginManager.listener() != this || !isViewActiveForChange()) {
            cancelChangeForLifecycle();
            return;
        }
        commitChange();
    }

    private void restoreCandidateOutput() {
        if (mCandidateSurface == null) return;
        if (mTmpManager != null) mTmpManager.setDisplay(null);
        if (mOriginManager == GSYVideoManager.instance() && mOriginManager.listener() == this
                && mSurface == mCandidateSurface && isSurfaceAvailableForChange()) {
            mOriginManager.setDisplay(mSurface);
        }
        mCandidateSurface = null;
    }

    private void commitChange() {
        if (!isChanging || mTmpManager == null || !isValidSourcePosition(mPendingSourcePosition)) {
            return;
        }
        if (!isViewActiveForChange()) {
            cancelChangeForLifecycle();
            return;
        }
        removeCallbacks(mChangeTimeoutRunnable);
        GSYVideoBaseManager manager = mOriginManager != null ? mOriginManager : GSYVideoManager.instance();
        GSYVideoManager tmpManager = mTmpManager;
        Map<String, String> previousHeaders = mMapHeadData;
        try {
            tmpManager.setLastListener(manager.lastListener());
            tmpManager.setListener(manager.listener());
            if (!mWasPlayingBeforeChange) tmpManager.pause();
            tmpManager.inheritAudioPolicy(manager);

            mTmpManager = null;
            GSYVideoManager.changeManager(tmpManager);
            applySourcePosition(mPendingSourcePosition);
            mMapHeadData = mCandidateHeaders;
            clearStagedHeaders();
            sourceAccepted();
            mListBinding = mSourceBinding;
            resolveChangedResult();
            manager.releaseMediaPlayer();
        } catch (Exception e) {
            Debuger.printfError("commit video change error " + e.getMessage());
            GSYVideoManager.changeManager((GSYVideoManager) manager);
            mMapHeadData = previousHeaders;
            mTmpManager = tmpManager;
            cancelChange("切换失败");
        }
    }

    private void resolveChangedResult() {
        isChanging = false;
        clearPendingChange();
        if (mWasPlayingBeforeChange) {
            setStateAndUi(CURRENT_STATE_PLAYING);
            changeUiToPlayingClear();
        } else {
            setStateAndUi(CURRENT_STATE_PAUSE);
        }
        hideLoading();
    }

    private void releaseTmpManager() {
        removeCallbacks(mChangeTimeoutRunnable);
        restoreCandidateOutput();
        if (mTmpManager != null) {
            mTmpManager.releaseMediaPlayer();
            mTmpManager = null;
        }
        if (isChanging) {
            applySourcePosition(mPreSourcePosition);
            isChanging = false;
            clearPendingChange();
            hideLoading();
        }
    }

    private void cancelChange(String message) {
        cancelChange(message, true, true);
    }

    private void cancelChangeForLifecycle() {
        cancelChange(null, false, false);
    }

    private void cancelChange(String message, boolean resumeOrigin, boolean updateUi) {
        removeCallbacks(mChangeTimeoutRunnable);
        restoreCandidateOutput();
        if (mTmpManager != null) {
            mTmpManager.releaseMediaPlayer();
            mTmpManager = null;
        }
        applySourcePosition(mPreSourcePosition);
        if (resumeOrigin) {
            resumeOriginIfNeeded();
        }
        isChanging = false;
        clearPendingChange();
        if (updateUi) {
            if (mWasPlayingBeforeChange) {
                setStateAndUi(CURRENT_STATE_PLAYING);
                changeUiToPlayingClear();
            } else {
                setStateAndUi(CURRENT_STATE_PAUSE);
            }
        }
        hideLoading();
        if (message != null) {
            Toast.makeText(mContext, message, Toast.LENGTH_LONG).show();
        }
    }

    private void clearPendingChange() {
        cancelSurfaceViewConfirmPoll();
        mCandidateListener = null;
        mCandidateHeaders = null;
        mCandidateSurface = null;
        mPendingSourcePosition = INVALID_SOURCE_POSITION;
        mOriginManager = null;
        mChangeSeekPosition = 0;
        mChangeSeekSyncCount = 0;
        mChangeSeekRetryCount = 0;
        mPausedOriginForResync = false;
    }

    private boolean isValidSourcePosition(int position) {
        return mListBinding == mSourceBinding && position >= 0 && position < mUrlList.size();
    }

    private long getLatestOriginChangePosition() {
        long currentPosition = 0;
        try {
            if (mOriginManager != null) {
                currentPosition = mOriginManager.getCurrentPosition();
            }
        } catch (Exception e) {
            Debuger.printfError("get origin position error " + e.getMessage());
        }
        if (currentPosition <= 0) {
            currentPosition = getCurrentPositionWhenPlaying();
        }
        if (currentPosition <= 0) {
            currentPosition = mLastKnownChangePosition;
        }
        if (currentPosition <= 0) {
            return mChangeSeekPosition;
        }
        updateLastKnownChangePosition(currentPosition);
        return Math.max(mChangeSeekPosition, currentPosition);
    }

    private boolean isChangeTargetPositionReliable(long position) {
        return position > 0;
    }

    private void updateLastKnownChangePosition(long position) {
        if (position > 0) {
            mLastKnownChangePosition = position;
        }
    }

    private boolean isSurfaceAvailableForChange() {
        return mSurface != null && mSurface.isValid();
    }

    private boolean isViewActiveForChange() {
        return getWindowToken() != null && isSurfaceAvailableForChange();
    }

    private void resumeOriginIfNeeded() {
        if (mPausedOriginForResync && mWasPlayingBeforeChange && isSurfaceAvailableForChange()
                && mOriginManager != null) {
            mOriginManager.start();
        }
    }

    private void showLoading() {
        hideLoading();
        mLoadingDialog = new LoadingDialog(mContext);
        mLoadingDialog.show();
    }

    private void hideLoading() {
        if (mLoadingDialog != null) {
            mLoadingDialog.dismiss();
            mLoadingDialog = null;
        }
    }

    @Override
    protected void setProgressAndTime(long progress, long secProgress, long currentTime, long totalTime, boolean forceChange) {
        updateLastKnownChangePosition(currentTime);
        super.setProgressAndTime(progress, secProgress, currentTime, totalTime, forceChange);
    }

    @Override
    public void onVideoPause() {
        if (isChanging) {
            cancelChangeForLifecycle();
        }
        super.onVideoPause();
    }

    @Override
    public boolean onSurfaceDestroyed(Surface surface) {
        if (isChanging) {
            cancelChangeForLifecycle();
        }
        return super.onSurfaceDestroyed(surface);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (isChanging) {
            cancelChangeForLifecycle();
        } else {
            releaseTmpManager();
        }
        super.onDetachedFromWindow();
    }
}
