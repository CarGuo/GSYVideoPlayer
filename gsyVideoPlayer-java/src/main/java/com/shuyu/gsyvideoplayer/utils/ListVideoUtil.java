package com.shuyu.gsyvideoplayer.utils;

import android.content.Context;
import android.graphics.Point;
import android.view.View;
import android.view.ViewGroup;

import com.shuyu.gsyvideoplayer.listener.VideoAllCallBack;
import com.shuyu.gsyvideoplayer.utils.GSYVideoHelper.GSYVideoHelperBuilder;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 17.0.0. The historical list entry point shares row ownership, window transitions and release
 * with GSYVideoHelper. Request headers apply to a single start, including a rejected request.
 * @deprecated Use {@link GSYVideoHelper} to provide a player and a complete request.
 */
@Deprecated
public class ListVideoUtil {
    private final GSYVideoHelper helper;
    private final GSYVideoHelperBuilder options = new GSYVideoHelperBuilder();
    private Map<String, String> nextHeaders;
    protected boolean needShowWifiTip = true;

    public ListVideoUtil(Context context) {
        helper = new GSYVideoHelper(context);
        options.setLockLand(true).setNeedLockFull(true).setCacheWithPlay(true);
        helper.setGsyVideoOptionBuilder(options);
    }

    public void addVideoPlayer(int position, View image, String tag, ViewGroup container, View playButton) {
        helper.addVideoPlayer(position, image, tag, container, playButton);
    }

    public void setPlayPositionAndTag(int position, String tag) {
        helper.setPlayPositionAndTag(position, tag);
    }

    public void startPlay(String url) {
        Map<String, String> headers = nextHeaders;
        nextHeaders = null;
        options.setUrl(url).setNeedShowWifiTip(needShowWifiTip).setMapHeadData(headers);
        try {
            helper.startPlay();
        } finally {
            options.setMapHeadData(null);
        }
    }

    public void resolveFullBtn() { helper.doFullBtnLogic(); }
    public boolean backFromFull() { return helper.backFromFull(); }
    public void releaseVideoPlayer() {
        nextHeaders = null;
        helper.releaseVideoPlayer();
    }
    public void showSmallVideo(Point size, boolean actionBar, boolean statusBar) {
        helper.showSmallVideo(size, actionBar, statusBar);
    }
    public void smallVideoToNormal() { helper.smallVideoToNormal(); }
    public void setFullViewContainer(ViewGroup container) { helper.setFullViewContainer(container); }
    public boolean isFull() { return helper.isFull(); }
    public void setAutoRotation(boolean value) { options.setRotateViewAuto(value); }
    public boolean isAutoRotation() { return options.isRotateViewAuto(); }
    public void setFullLandFrist(boolean value) { options.setLockLand(value); }
    public boolean isFullLandFrist() { return options.isLockLand(); }
    public void setShowFullAnimation(boolean value) { options.setShowFullAnimation(value); }
    public boolean isShowFullAnimation() { return options.isShowFullAnimation(); }
    public boolean isHideStatusBar() { return options.isHideStatusBar(); }
    public void setHideStatusBar(boolean value) { options.setHideStatusBar(value); }
    public boolean isHideActionBar() { return options.isHideActionBar(); }
    public void setHideActionBar(boolean value) { options.setHideActionBar(value); }
    public void setVideoAllCallBack(VideoAllCallBack callback) {
        options.setVideoAllCallBack(callback);
        getGsyVideoPlayer().setVideoAllCallBack(callback);
    }
    public int getPlayPosition() { return helper.getPlayPosition(); }
    public String getPlayTAG() { return helper.getPlayTAG(); }
    public boolean isSmall() { return helper.isSmall(); }
    public boolean isLoop() { return options.isLooping(); }
    public void setLoop(boolean value) { options.setLooping(value); }
    public long getDuration() { return getGsyVideoPlayer().getDuration(); }
    public int getSpeed() { return (int) options.getSpeed(); }
    public void setSpeed(int value) { options.setSpeed(value); }
    public File getCachePath() { return options.getCachePath(); }
    public void setCachePath(File directory) { options.setCachePath(directory); }
    public String getTitle() { return options.getVideoTitle(); }
    public void setTitle(String title) { options.setVideoTitle(title); }
    public Map<String, String> getMapHeadData() { return nextHeaders; }
    public void setMapHeadData(Map<String, String> headers) {
        nextHeaders = headers == null ? null : new HashMap<>(headers);
    }
    public long getCurrentPositionWhenPlaying() { return getGsyVideoPlayer().getCurrentPositionWhenPlaying(); }
    public StandardGSYVideoPlayer getGsyVideoPlayer() { return helper.getGsyVideoPlayer(); }
    public boolean isHideKey() { return options.isHideKey(); }
    public void setHideKey(boolean value) { options.setHideKey(value); }
    public boolean isNeedLockFull() { return options.isNeedLockFull(); }
    public void setNeedLockFull(boolean value) { options.setNeedLockFull(value); }
    public boolean isNeedShowWifiTip() { return needShowWifiTip; }
    public void setNeedShowWifiTip(boolean value) { needShowWifiTip = value; }
}
