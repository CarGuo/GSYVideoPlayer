package com.shuyu.gsyvideoplayer;

import android.content.res.Configuration;
import android.view.View;

import androidx.annotation.NonNull;

import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.utils.OrientationOption;
import com.shuyu.gsyvideoplayer.utils.OrientationUtils;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView;

/**
 * 详情AD模式播放页面基础类
 * Created by guoshuyu on 2017/9/14.
 */
public abstract class GSYBaseADActivityDetail<T extends GSYBaseVideoPlayer, R extends GSYADVideoPlayer> extends GSYBaseActivityDetail<T> {

    protected OrientationUtils mADOrientationUtils;
    // 16.0.0: a completion can arrive between onPause and onResume. A new
    // prepare or release cancels the old request, even for the same URI.
    private enum AdStep { START, PLAYING, RETURN, RETURN_FULLSCREEN }
    private AdStep adStep;
    private boolean releasingAd;

    @Override
    public void initVideo() {
        super.initVideo();
        //外部辅助的旋转，帮助全屏
        mADOrientationUtils = new OrientationUtils(this, getGSYADVideoPlayer(), getOrientationOption());
        //初始化不打开外部的旋转
        mADOrientationUtils.setEnable(false);
        if (getGSYADVideoPlayer().getFullscreenButton() != null) {
            getGSYADVideoPlayer().getFullscreenButton().setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    //直接横屏
                    showADFull();
                    clickForFullScreen();
                }
            });
        }
    }

    /**
     * 选择builder模式
     */
    @Override
    public void initVideoBuilderMode() {
        super.initVideoBuilderMode();
        getGSYADVideoOptionBuilder()
                .setVideoAllCallBack(new GSYSampleCallBack() {

                    @Override
                    public void onStartPrepared(String url, Object... objects) {
                        super.onStartPrepared(url, objects);
                        //开始播放了才能旋转和全屏
                        mADOrientationUtils.setEnable(getDetailOrientationRotateAuto());
                    }

                    @Override
                    public void onAutoComplete(String url, Object... objects) {
                        if (adStep != AdStep.PLAYING || releasingAd) return;
                        boolean fullscreen = getGSYADVideoPlayer().getCurrentPlayer().isIfCurrentIsFullscreen();
                        adStep = fullscreen ? AdStep.RETURN_FULLSCREEN : AdStep.RETURN;
                        releaseAd();
                        advanceAd();
                    }

                    @Override
                    public void onPlayError(String url, Object... objects) {
                        if (getGSYADVideoPlayer().getCurrentPlayer().getCurrentState() == GSYVideoView.CURRENT_STATE_ERROR) {
                            onAutoComplete(url, objects);
                        }
                    }

                    @Override
                    public void onQuitFullscreen(String url, Object... objects) {
                        // Closing the ad for a handoff is not a user exit.
                        if (releasingAd) return;
                        //退出全屏逻辑
                        // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
                        // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
                        if (mADOrientationUtils != null) {
                            mADOrientationUtils.backToProtVideo();
                        }
                        if (getGSYVideoPlayer().getCurrentPlayer().isIfCurrentIsFullscreen()) {
                            getGSYVideoPlayer().onBackFullscreen();
                        }
                    }

                })
                .build(getGSYADVideoPlayer());
    }

    /**
     * 正常视频内容的全屏显示
     */
    @Override
    public void showFull() {
        if (orientationUtils.getIsLand() != 1) {
            //直接横屏
            // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
            // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
            orientationUtils.resolveByClick();
        }
        getGSYVideoPlayer().startWindowFullscreen(this, hideActionBarWhenFull(), hideStatusBarWhenFull());
    }

    @Override
    public void onBackPressed() {
        if (mADOrientationUtils != null) {
            mADOrientationUtils.backToProtVideo();
        }
        if (GSYVideoADManager.backFromWindowFull(this)) {
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        getGSYADVideoPlayer().getCurrentPlayer().onHostPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Always pair host callbacks, including when the ad was hidden at pause.
        getGSYADVideoPlayer().getCurrentPlayer().onHostResume();
        advanceAd();
    }

    @Override
    protected void onDestroy() {
        adStep = null;
        super.onDestroy();
        if (getGSYADVideoPlayer() != null) releaseAd();
        if (mADOrientationUtils != null)
            mADOrientationUtils.releaseListener();
    }

    /**
     * orientationUtils 和  detailPlayer.onConfigurationChanged 方法是用于触发屏幕旋转的
     */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        //如果旋转了就全屏
        boolean backUpIsPlay = isPlay;
        if (!isPause && getGSYADVideoPlayer().getVisibility() == View.VISIBLE) {
            if (isADStarted()) {
                isPlay = false;
                getGSYADVideoPlayer().getCurrentPlayer().onConfigurationChanged(this, newConfig, mADOrientationUtils, hideActionBarWhenFull(), hideStatusBarWhenFull());
            }
        }
        super.onConfigurationChanged(newConfig);
        isPlay = backUpIsPlay;
    }


    @Override
    public void onStartPrepared(String url, Object... objects) {
        super.onStartPrepared(url, objects);
        cancelAd();
    }

    @Override
    public void onPrepared(String url, Object... objects) {
        super.onPrepared(url, objects);
        if (isNeedAdOnStart()) {
            startAdPlay();
        }
    }

    @Override
    public void onEnterFullscreen(String url, Object... objects) {
        super.onEnterFullscreen(url, objects);
        //隐藏调全屏对象的返回按键
        GSYVideoPlayer gsyVideoPlayer = (GSYVideoPlayer) objects[1];
        gsyVideoPlayer.getBackButton().setVisibility(View.GONE);
    }

    @Override
    public void clickForFullScreen() {

    }

    @Override
    public void onComplete(String url, Object... objects) {
        cancelAd();
    }

    private void cancelAd() {
        boolean playing = adStep == AdStep.PLAYING;
        adStep = null;
        if (playing && !releasingAd) releaseAd();
    }

    private void releaseAd() {
        releasingAd = true;
        try {
            R ad = getGSYADVideoPlayer();
            ad.getCurrentPlayer().release();
            ad.onVideoReset();
            ad.setVisibility(View.GONE);
        } finally {
            releasingAd = false;
        }
    }

    protected boolean isADStarted() {
        return getGSYADVideoPlayer().getCurrentPlayer().getCurrentState() >= 0 &&
                getGSYADVideoPlayer().getCurrentPlayer().getCurrentState() != GSYVideoView.CURRENT_STATE_NORMAL
                && getGSYADVideoPlayer().getCurrentPlayer().getCurrentState() != GSYVideoView.CURRENT_STATE_AUTO_COMPLETE;
    }

    /**
     * 显示播放广告
     */
    public void startAdPlay() {
        if (adStep != null) return;
        GSYBaseVideoPlayer content = getGSYVideoPlayer().getCurrentPlayer();
        if (content.getGSYVideoManager().listener() != content) return;
        adStep = AdStep.START;
        content.pauseForAd();
        advanceAd();
    }

    private void advanceAd() {
        if (isPause || adStep == null || adStep == AdStep.PLAYING) return;
        GSYBaseVideoPlayer content = getGSYVideoPlayer().getCurrentPlayer();
        if (content.getGSYVideoManager().listener() != content
                || (content.getCurrentState() != GSYVideoView.CURRENT_STATE_PREPAREING
                && content.getCurrentState() != GSYVideoView.CURRENT_STATE_PAUSE)) {
            adStep = null;
            return;
        }
        if (adStep == AdStep.START) {
            adStep = AdStep.PLAYING;
            getGSYADVideoPlayer().setVisibility(View.VISIBLE);
            getGSYADVideoPlayer().startPlayLogic();
            if (adStep == AdStep.PLAYING && content.isIfCurrentIsFullscreen()) showADFull();
        } else {
            boolean enterFull = adStep == AdStep.RETURN_FULLSCREEN && !content.isIfCurrentIsFullscreen();
            adStep = null;
            content.resumeAfterAd();
            if (enterFull && content.getGSYVideoManager().listener() == content) showFull();
        }
    }

    /**
     * 广告视频的全屏显示
     */
    public void showADFull() {
        if (mADOrientationUtils.getIsLand() != 1) {
            // ------- ！！！如果不需要旋转屏幕，可以不调用！！！-------
            // 不需要屏幕旋转，还需要设置 setNeedOrientationUtils(false)
            mADOrientationUtils.resolveByClick();
        }
        getGSYADVideoPlayer().startWindowFullscreen(GSYBaseADActivityDetail.this, hideActionBarWhenFull(), hideStatusBarWhenFull());
    }

    /**
     * 可配置旋转 OrientationUtils
     */
    public OrientationOption getOrientationOption() {
        return null;
    }


    public abstract R getGSYADVideoPlayer();

    /**
     * 配置AD播放器
     */
    public abstract GSYVideoOptionBuilder getGSYADVideoOptionBuilder();

    /**
     * 是否播放开始广告
     * 如果返回 false ，setStartAfterPrepared 需要设置为 ture
     */
    public abstract boolean isNeedAdOnStart();
}
