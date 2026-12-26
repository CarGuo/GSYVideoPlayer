package com.example.gsyvideoplayer.exo;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.os.Message;
import android.os.Build;
import android.view.SurfaceView;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;

import tv.danmaku.ijk.media.player.IMediaPlayer;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


/**
 * Created by guoshuyu on 2018/5/16.
 * 自定义管理器，连接自定义exo view 和 exo player，实现无缝切换效果
 */
public class GSYExoVideoManager extends GSYVideoBaseManager {
    public static final int SMALL_ID = com.shuyu.gsyvideoplayer.R.id.small_id;

    public static final int FULLSCREEN_ID = com.shuyu.gsyvideoplayer.R.id.full_id;

    public static String TAG = "GSYExoVideoManager";

    @SuppressLint("StaticFieldLeak")
    private static GSYExoVideoManager videoManager;


    private GSYExoVideoManager() {
        init();
    }

    /**
     * 单例管理器
     */
    public static synchronized GSYExoVideoManager instance() {
        if (videoManager == null) {
            videoManager = new GSYExoVideoManager();
        }
        return videoManager;
    }

    @Override
    protected IPlayerManager getPlayManager() {
        return new GSYExoPlayerManager();
    }

    public void prepare(List<String> urls, Map<String, String> mapHeadData, int index,  boolean loop, float speed, boolean cache, File cachePath, String overrideExtension) {
        if (urls == null || index < 0 || index >= urls.size()) return;
        Message msg = new Message();
        msg.what = HANDLER_PREPARE;
        msg.obj = new GSYExoModel(new ArrayList<>(urls), mapHeadData, index, loop, speed, cache, cachePath, overrideExtension);
        sendMessage(msg);
    }


    @Override
    public boolean onInfo(IMediaPlayer mp, int what, int extra) {
        if (what != GSYExo2MediaPlayer.POSITION_DISCONTINUITY) return super.onInfo(mp, what, extra);
        executePlayerCommand(player -> {
            if (player.getMediaPlayer() == mp) {
                int index = ((GSYExo2MediaPlayer) mp).getCurrentWindowIndex();
                super.onInfo(mp, what, index);
            }
        });
        return false;
    }

    /**
     * 上一集
     */
    public void previous() {
        executePlayerCommand(p -> ((GSYExoPlayerManager) p).previous());
    }

    public void setDisplayNew(Object holder) {
        if (holder instanceof SurfaceView) {
            // 15.0.0 之后：只在 UI 线程读取 View，在播放器线程绑定可独立持有的输出。
            SurfaceView view = (SurfaceView) holder;
            Surface surface = view.getHolder().getSurface();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setDisplayOutput(surface, new GSYExoPlayerManager.Output(view));
            } else {
                setDisplay(surface);
            }
        } else {
            setDisplay((Surface) holder);
        }
    }

    /**
     * 下一集
     */
    public void next() {
        executePlayerCommand(p -> ((GSYExoPlayerManager) p).next());
    }

    public List<GSYExo2MediaPlayer.VideoTrackInfo> getVideoTrackInfoList() {
        GSYExoPlayerManager player = (GSYExoPlayerManager) currentPlayerOnOwner();
        List<GSYExo2MediaPlayer.VideoTrackInfo> tracks = player == null ? null : player.getVideoTrackInfoList();
        return tracks == null ? new ArrayList<>() : tracks;
    }

    public boolean clearVideoTrackOverride() {
        GSYExoPlayerManager player = (GSYExoPlayerManager) currentPlayerOnOwner();
        return player != null && player.clearVideoTrackOverride();
    }

    public boolean setVideoTrackOverride(int groupIndex, int trackIndex) {
        GSYExoPlayerManager player = (GSYExoPlayerManager) currentPlayerOnOwner();
        return player != null && player.setVideoTrackOverride(groupIndex, trackIndex);
    }

    /**
     * 退出全屏，主要用于返回键
     *
     * @return 返回是否全屏
     */
    @SuppressWarnings("ResourceType")
    public static boolean backFromWindowFull(Context context) {
        boolean backFrom = false;
        ViewGroup vp = (ViewGroup) (CommonUtil.scanForActivity(context)).findViewById(Window.ID_ANDROID_CONTENT);
        View oldF = vp.findViewById(FULLSCREEN_ID);
        if (oldF != null) {
            backFrom = true;
            GSYMediaPlayerListener target = instance().lastListener();
            if (target != null) target.onBackFullscreen();
        }
        return backFrom;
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
        ViewGroup vp = (ViewGroup) (CommonUtil.scanForActivity(activity)).findViewById(Window.ID_ANDROID_CONTENT);
        final View full = vp.findViewById(FULLSCREEN_ID);
        GSYVideoPlayer gsyVideoPlayer = null;
        if (full != null) {
            gsyVideoPlayer = (GSYVideoPlayer) full;
        }
        return gsyVideoPlayer != null;
    }
}
