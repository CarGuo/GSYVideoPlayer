package com.example.gsyvideoplayer.switchplay;

import android.app.Activity;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import com.example.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

public class SwitchVideo extends StandardGSYVideoPlayer {

    private TextView detailBtn;

    public SwitchVideo(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public SwitchVideo(Context context) {
        super(context);
    }

    public SwitchVideo(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void init(Context context) {
        super.init(context);
        detailBtn = (TextView) findViewById(R.id.detail_btn);
        detailBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isInPlayingState() && isCurrentMediaListener()) {
                    getGSYVideoManager().setLastListener(SwitchVideo.this);
                    SwitchDetailActivity.startTActivity((Activity) getContext(), SwitchVideo.this);
                }
            }
        });
        if (mIfCurrentIsFullscreen) {
            detailBtn.setVisibility(GONE);
        }

    }

    @Override
    public int getLayoutId() {
        return R.layout.switch_video;
    }


    public void setSwitchUrl(String url) {
        mUrl = url;
        mOriginUrl = url;
    }

    public void setSwitchCache(boolean cache) {
        mCache = cache;
    }

    public void setSwitchTitle(String title) {
        mTitle = title;
    }

    // 16.0.0：直接移交已接收的播放会话。禁止用静态 View 或临时播放器保存跨页面状态。
    boolean moveToDetail(SwitchVideo detail) {
        if (!isCurrentMediaListener() || !isInPlayingState()) return false;
        Object active = mPlaybackBinding;
        moveInlinePlaybackTo(detail);
        getGSYVideoManager().setListener(detail);
        getGSYVideoManager().setLastListener(null);
        cancelProgressTimer();
        cancelDismissControlViewTimer();
        releaseSubtitleController();
        releaseRenderViewForTransfer();
        setStateAndUi(CURRENT_STATE_NORMAL);
        if (!detail.isCurrentMediaListener() || detail.mPlaybackBinding != active) return false;
        detail.addTextureView();
        detail.checkoutState();
        return true;
    }
}
