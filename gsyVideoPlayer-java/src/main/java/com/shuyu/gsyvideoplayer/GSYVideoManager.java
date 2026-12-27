package com.shuyu.gsyvideoplayer;


import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.Window;

import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.SessionWidget;

import java.lang.ref.WeakReference;

/**
 * 视频管理，单例
 * Created by shuyu on 2016/11/11.
 */

public class GSYVideoManager extends GSYVideoBaseManager {

    public static final int SMALL_ID = R.id.small_id;

    public static final int FULLSCREEN_ID = R.id.full_id;

    public static String TAG = "GSYVideoManager";

    @SuppressLint("StaticFieldLeak")
    private static GSYVideoManager videoManager;

    // 16.0.0: 候选只跟随创建它的管理器。显式设置（包括 null）或接管时结束继承。
    private WeakReference<GSYVideoManager> initSource;


    private GSYVideoManager() {
        init();
    }

    /**
     * 单例管理器
     */
    public static synchronized GSYVideoManager instance() {
        if (videoManager == null) {
            videoManager = new GSYVideoManager();
        }
        return videoManager;
    }

    /**
     * 同步创建一个临时管理器
     */
    public static synchronized GSYVideoManager tmpInstance(GSYMediaPlayerListener listener) {
        GSYVideoManager videoManager = instance();
        GSYVideoManager gsyVideoManager = new GSYVideoManager();
        gsyVideoManager.bufferPoint = videoManager.bufferPoint;
        gsyVideoManager.optionModelList = copyOptions(videoManager.optionModelList);
        gsyVideoManager.copyConfigurationFrom(videoManager);
        gsyVideoManager.initSource = new WeakReference<>(videoManager);
        gsyVideoManager.playTag = videoManager.playTag;
        gsyVideoManager.currentVideoWidth = videoManager.currentVideoWidth;
        gsyVideoManager.currentVideoHeight = videoManager.currentVideoHeight;
        gsyVideoManager.context = videoManager.context;
        gsyVideoManager.lastState = videoManager.lastState;
        gsyVideoManager.playPosition = videoManager.playPosition;
        gsyVideoManager.timeOut = videoManager.timeOut;
        gsyVideoManager.needMute = videoManager.needMute;
        gsyVideoManager.needTimeOutOther = videoManager.needTimeOutOther;
        gsyVideoManager.setListener(listener);
        return gsyVideoManager;
    }

    @Override
    public IPlayerInitSuccessListener getPlayerPreparedSuccessListener() {
        synchronized (GSYVideoManager.class) {
            if (initSource == null) return super.getPlayerPreparedSuccessListener();
            GSYVideoManager source = initSource.get();
            return source == null ? null : source.mPlayerInitSuccessListener;
        }
    }

    @Override
    public void setPlayerInitSuccessListener(IPlayerInitSuccessListener listener) {
        synchronized (GSYVideoManager.class) {
            initSource = null;
            super.setPlayerInitSuccessListener(listener);
        }
    }

    @Override
    IPlayerInitSuccessListener initListenerForEngine() {
        synchronized (GSYVideoManager.class) {
            if (initSource == null) return super.initListenerForEngine();
            if (getPlayerPreparedSuccessListener() == null) return null;
        }
        // 候选内核可能异步初始化。不能让它长期持有已撤销的业务回调或原页面。
        WeakReference<GSYVideoManager> owner = new WeakReference<>(this);
        return (player, model) -> {
            GSYVideoManager candidate = owner.get();
            IPlayerInitSuccessListener listener = candidate == null ? null : candidate.getPlayerPreparedSuccessListener();
            if (listener != null) listener.onPlayerInitSuccess(player, model);
        };
    }

    /**
     * 替换管理器
     */
    public static synchronized void changeManager(GSYVideoManager gsyVideoManager) {
        if (gsyVideoManager != null && gsyVideoManager.initSource != null) {
            gsyVideoManager.setPlayerInitSuccessListener(gsyVideoManager.getPlayerPreparedSuccessListener());
        }
        videoManager = gsyVideoManager;
    }

    /**
     * 退出全屏，主要用于返回键
     *
     * @return 返回是否全屏
     */
    @SuppressWarnings("ResourceType")
    public static boolean backFromWindowFull(Context context) {
        View full = fullscreenView(CommonUtil.scanForActivity(context));
        if (full instanceof SessionWidget.FullscreenWindow)
            return ((SessionWidget.FullscreenWindow) full).exit();
        if (!(full instanceof GSYVideoPlayer)) return false;
        GSYMediaPlayerListener target = instance().lastListener();
        if (target != null) target.onBackFullscreen();
        return true;
    }

    /**
     * 页面销毁了记得调用是否所有的video
     */
    public static void releaseAllVideos() {
        instance().releaseCurrentPlayback();
    }


    /**
     * 暂停播放
     */
    public static void onPause() {
        GSYMediaPlayerListener target = instance().listener();
        if (target != null) target.onVideoPause();
    }

    /**
     * 恢复播放
     */
    public static void onResume() {
        GSYMediaPlayerListener target = instance().listener();
        if (target != null) target.onVideoResume();
    }


    /**
     * 恢复暂停状态
     *
     * @param seek 是否产生seek动作,直播设置为false
     */
    public static void onResume(boolean seek) {
        GSYMediaPlayerListener target = instance().listener();
        if (target != null) target.onVideoResume(seek);
    }

    /**
     * 当前是否全屏状态
     *
     * @return 当前是否全屏状态， true代表是。
     */
    @SuppressWarnings("ResourceType")
    public static boolean isFullState(Activity activity) {
        View full = fullscreenView(activity);
        return full instanceof GSYVideoPlayer || full instanceof SessionWidget.FullscreenWindow;
    }

    private static View fullscreenView(Activity activity) {
        // 17.0.0. An application context or a reused host ID must not consume Back.
        View content = activity == null ? null : activity.findViewById(Window.ID_ANDROID_CONTENT);
        return content == null ? null : content.findViewById(FULLSCREEN_ID);
    }

}