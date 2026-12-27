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
 * with GSYVideoHelper. Single-start headers take priority over optional same-origin list defaults.
 * @deprecated Use {@link GSYVideoHelper} to provide a player and a complete request.
 */
@Deprecated
public class ListVideoUtil {
    private final GSYVideoHelper helper;
    private final GSYVideoHelperBuilder options = new GSYVideoHelperBuilder();
    private Map<String, String> nextHeaders;
    private boolean nextHeadersSet;
    private java.net.URI listOrigin;
    private Map<String, String> listHeaders;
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
        Map<String, String> headers = nextHeadersSet ? nextHeaders : headersFor(url);
        nextHeaders = null;
        nextHeadersSet = false;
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
        nextHeadersSet = false;
        listHeaders = null;
        listOrigin = null;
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
        nextHeadersSet = true;
    }

    /**
     * 17.0.0. Opt in to repeating list headers for one HTTP(S) origin. Keep v16 one-shot
     * overrides (including explicit null) and never carry credentials to a different origin.
     * Pass null headers to clear the configuration on an account change.
     */
    public void setListHeadersForOrigin(String url, Map<String, String> headers) {
        if (headers == null) {
            listOrigin = null;
            listHeaders = null;
            return;
        }
        java.net.URI origin = origin(url);
        if (origin == null) throw new IllegalArgumentException("Expected an HTTP(S) origin");
        listOrigin = origin;
        listHeaders = new HashMap<>(headers);
    }

    private Map<String, String> headersFor(String url) {
        return listOrigin != null && listOrigin.equals(origin(url)) ? new HashMap<>(listHeaders) : null;
    }

    private static java.net.URI origin(String url) {
        if (url == null) return null;
        try {
            java.net.URI input = new java.net.URI(url);
            String scheme = input.getScheme();
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) return null;
            if (input.getHost() == null || input.getRawUserInfo() != null) return null;
            int port = input.getPort();
            if (port == -1) port = "https".equalsIgnoreCase(scheme) ? 443 : 80;
            if (port < 1 || port > 65535) return null;
            return new java.net.URI(scheme, null, input.getHost(), port, null, null, null);
        } catch (java.net.URISyntaxException malformed) {
            return null;
        }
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
