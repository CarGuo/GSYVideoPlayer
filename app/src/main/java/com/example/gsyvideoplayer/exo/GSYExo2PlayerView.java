package com.example.gsyvideoplayer.exo;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import com.shuyu.gsyvideoplayer.model.GSYVideoModel;
import com.shuyu.gsyvideoplayer.utils.NetworkUtils;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.example.gsyvideoplayer.exo.GSYExo2MediaPlayer.POSITION_DISCONTINUITY;


/**
 * Created by guoshuyu on 2018/5/16.
 * 自定义View支持exo的list数据，实现无缝切换效果
 * 这是一种思路，通过自定义后GSYExo2MediaPlayer内部，通过ConcatenatingMediaSource实现列表播放
 * 诸如此类，还可以实现AdsMediaSource等
 */

public class GSYExo2PlayerView extends StandardGSYVideoPlayer {

    protected List<GSYVideoModel> mUriList = new ArrayList<>();
    protected boolean mExoCache = false;

    /**
     * 1.5.0开始加入，如果需要不同布局区分功能，需要重载
     */
    public GSYExo2PlayerView(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public GSYExo2PlayerView(Context context) {
        super(context);
    }

    public GSYExo2PlayerView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }


    /**
     * 设置播放URL
     *
     * @param url      播放url
     * @param position 需要播放的位置
     * @return
     */
    public boolean setUp(List<GSYVideoModel> url, int position) {
        return setUp(url, position, null, new HashMap<String, String>());
    }

    /**
     * 设置播放URL
     *
     * @param url       播放url
     * @param position  需要播放的位置
     * @param cachePath 缓存路径，如果是M3U8或者HLS，请设置为false
     * @return
     */
    public boolean setUp(List<GSYVideoModel> url, int position, File cachePath) {
        return setUp(url, position, cachePath, new HashMap<String, String>());
    }

    /**
     * 设置播放URL
     *
     * @param url         播放url
     * @param position    需要播放的位置
     * @param cachePath   缓存路径，如果是M3U8或者HLS，请设置为false
     * @param mapHeadData http header
     * @return
     */
    public boolean setUp(List<GSYVideoModel> url, int position, File cachePath, Map<String, String> mapHeadData) {
        return setUp(url, position, cachePath, mapHeadData, true);
    }

    /**
     * 设置播放URL
     *
     * @param url         播放url
     * @param position    需要播放的位置
     * @param cachePath   缓存路径，如果是M3U8或者HLS，请设置为false
     * @param mapHeadData http header
     * @param changeState 切换的时候释放surface
     * @return
     */
    protected boolean setUp(List<GSYVideoModel> url, int position, File cachePath, Map<String, String> mapHeadData, boolean changeState) {
        clearStagedHeaders();
        if (url == null || position < 0 || position >= url.size() || !canSetUp()) return false;
        List<GSYVideoModel> playlist = new ArrayList<>(url.size());
        for (GSYVideoModel item : url) {
            if (item == null || TextUtils.isEmpty(item.getUrl())) return false;
            playlist.add(new GSYVideoModel(item.getUrl(), item.getTitle()));
        }
        GSYVideoModel video = playlist.get(position);
        if (!setUpWithHeaders(video.getUrl(), false, cachePath, mapHeadData, video.getTitle(), changeState)) return false;
        mUriList = playlist;
        mPlayPosition = position;
        if (mTitleTextView != null) mTitleTextView.setText(video.getTitle());
        return true;
    }

    @Override
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        GSYExo2PlayerView sf = (GSYExo2PlayerView) from;
        GSYExo2PlayerView st = (GSYExo2PlayerView) to;
        st.mPlayPosition = sf.mPlayPosition;
        st.mUriList = sf.mUriList;
        st.mExoCache = sf.mExoCache;
        st.mTitle = sf.mTitle;
    }

    @Override
    public GSYBaseVideoPlayer startWindowFullscreen(Context context, boolean actionBar, boolean statusBar) {
        GSYBaseVideoPlayer gsyBaseVideoPlayer = super.startWindowFullscreen(context, actionBar, statusBar);
        if (gsyBaseVideoPlayer != null && mPlayPosition >= 0 && mPlayPosition < mUriList.size()) {
            GSYExo2PlayerView GSYExo2PlayerView = (GSYExo2PlayerView) gsyBaseVideoPlayer;
            GSYVideoModel gsyVideoModel = mUriList.get(mPlayPosition);
            if (!TextUtils.isEmpty(gsyVideoModel.getTitle())) {
                GSYExo2PlayerView.mTitleTextView.setText(gsyVideoModel.getTitle());
            }
        }
        return gsyBaseVideoPlayer;
    }

    @Override
    protected void resolveNormalVideoShow(View oldF, ViewGroup vp, GSYVideoPlayer gsyVideoPlayer) {
        if (gsyVideoPlayer != null && mPlayPosition >= 0 && mPlayPosition < mUriList.size()) {
            GSYVideoModel gsyVideoModel = mUriList.get(mPlayPosition);
            if (!TextUtils.isEmpty(gsyVideoModel.getTitle())) {
                mTitleTextView.setText(gsyVideoModel.getTitle());
            }
        }
        super.resolveNormalVideoShow(oldF, vp, gsyVideoPlayer);
    }


    @Override
    protected void prepareSource(GSYVideoViewBridge manager, Map<String, String> headers) {
        List<String> urls = new ArrayList<>(mUriList.size());
        for (GSYVideoModel video : mUriList) urls.add(video.getUrl());
        ((GSYExoVideoManager) manager).prepare(urls, headers, mPlayPosition, mLooping,
            mSpeed, mExoCache, mCachePath, mOverrideExtension);
    }

    /**
     * 显示wifi确定框，如需要自定义继承重写即可
     */
    @Override
    protected void showWifiDialog() {
        if (!NetworkUtils.isAvailable(mContext)) {
            startPlayLogic();
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getActivityContext());
        builder.setMessage(getResources().getString(com.shuyu.gsyvideoplayer.R.string.tips_not_wifi));
        builder.setPositiveButton(getResources().getString(com.shuyu.gsyvideoplayer.R.string.tips_not_wifi_confirm), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
                startPlayLogic();
            }
        });
        builder.setNegativeButton(getResources().getString(com.shuyu.gsyvideoplayer.R.string.tips_not_wifi_cancel), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                dialog.dismiss();
            }
        });
        builder.create().show();
    }

    public void setExoCache(boolean exoCache) {
        this.mExoCache = exoCache;
    }

    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {
        if (isCurrentMediaListener() && mHadPlay && !isInPlayingState()) {
            setStateAndUi(CURRENT_STATE_PLAYING);
            addTextureView();
        }
        super.onStopTrackingTouch(seekBar);
    }

    /**********以下重载GSYVideoPlayer的GSYVideoViewBridge相关实现***********/

    @Override
    public GSYVideoViewBridge getGSYVideoManager() {
        GSYExoVideoManager.instance().initContext(getContext().getApplicationContext());
        return GSYExoVideoManager.instance();
    }

    @Override
    protected boolean backFromFull(Context context) {
        return GSYExoVideoManager.backFromWindowFull(context);
    }

    @Override
    protected void releaseVideos() {
        GSYExoVideoManager.releaseAllVideos();
    }

    @Override
    protected int getFullId() {
        return GSYExoVideoManager.FULLSCREEN_ID;
    }

    @Override
    protected int getSmallId() {
        return GSYExoVideoManager.SMALL_ID;
    }

    @Override
    public void onInfo(int what, int extra) {
        if (what == POSITION_DISCONTINUITY) {
            if (extra < 0 || extra >= mUriList.size() || !isCurrentMediaListener()) return;
            mPlayPosition = extra;
            GSYVideoModel gsyVideoModel = mUriList.get(extra);
            mTitle = gsyVideoModel.getTitle();
            mOriginUrl = mUrl = gsyVideoModel.getUrl();
            if (!TextUtils.isEmpty(gsyVideoModel.getTitle())) {
                mTitleTextView.setText(gsyVideoModel.getTitle());
            }
        } else {
            super.onInfo(what, extra);
        }
    }


    public void nextUI() {
        resetProgressAndTime();
    }


    @Override
    public void onSurfaceSizeChanged(Surface surface, int width, int height) {
        super.onSurfaceSizeChanged(surface, width, height);
        if (!isCurrentMediaListener()) return;
        if (surface != null && width > 0 && height > 0
                && mTextureView != null && mTextureView.getShowView() instanceof SurfaceView) {
            ((GSYExoVideoManager) getGSYVideoManager()).setDisplayNew((SurfaceView) mTextureView.getShowView());
        }
    }

    @Override
    protected void setDisplay(Surface surface) {
        if (!isCurrentMediaListener()) return;
        if (surface != null && mTextureView != null && mTextureView.getShowView() instanceof SurfaceView) {
            SurfaceView surfaceView = ((SurfaceView) mTextureView.getShowView());
            ((GSYExoVideoManager) getGSYVideoManager()).setDisplayNew(surfaceView);
        } else if (surface != null) {
            getGSYVideoManager().setDisplay(surface);
        } else {
            ((GSYExoVideoManager) getGSYVideoManager()).setDisplayNew(null);
        }
    }
}
