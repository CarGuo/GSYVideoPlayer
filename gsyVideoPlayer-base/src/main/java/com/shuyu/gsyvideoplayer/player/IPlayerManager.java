package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.os.Message;

import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;

import java.util.List;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * 播放器差异管理接口
 * Created by guoshuyu on 2018/1/11.
 */

public interface IPlayerManager {

    /** 17.0.0. Return the mandatory player Looper, or null to let the manager choose. */
    default android.os.Looper requiredLooper() { return null; }

    /**
     * 17.0.0. Optional direct engine factory for callers choosing a standalone session.
     * A manager-backed session uses initVideoPlayer so it can preserve the configured
     * cache, options and initialization callbacks. Pass the returned factory explicitly
     * to a standalone controller when those manager hooks are not needed.
     */
    default com.shuyu.gsyvideoplayer.core.PlaybackEngine.Factory sessionFactory() { return null; }

    IMediaPlayer getMediaPlayer();

    /**
     * 初始化播放内核
     *
     * @param message         播放器所需初始化内容
     * @param optionModelList 配置信息
     * @param cacheManager    缓存管理
     */
    void initVideoPlayer(Context context, Message message, List<VideoOptionModel> optionModelList, ICacheManager cacheManager);

    /**
     * 设置渲染显示
     */
    void showDisplay(Message msg);

    /**
     * 是否静音
     */
    void setNeedMute(boolean needMute);

    /**
     * 设置左右声道目标音量 0.0 - 1.0。内置后端会叠加静音和焦点衰减。
     */
    void setVolume(float left, float right);

    /**
     * 释放渲染
     */
    void releaseSurface();

    /**
     * 释放内核
     */
    void release();

    /**
     * 缓存进度
     */
    int getBufferedPercentage();

    /**
     * 网络速度
     */
    long getNetSpeed();

    /**
     * 播放速度
     */
    void setSpeedPlaying(float speed, boolean soundTouch);

    /**
     * Surface是否支持外部lockCanvas，来自定义暂停时的绘制画面
     * exoplayer目前不支持，因为外部lock后，切换surface会导致异常
     */
    boolean isSurfaceSupportLockCanvas();

    void setSpeed(float speed, boolean soundTouch);

    /** 17.0.0. A controller changing only the rate must not select a different audio engine. */
    default void setPlaybackRate(float speed) { setSpeedPlaying(speed, false); }

    void start();

    void stop();

    void pause();

    int getVideoWidth();

    int getVideoHeight();

    boolean isPlaying();

    /** Post-15.0.0. Backends with separate intent and playback states override this for snapshots. */
    default boolean isActuallyPlaying() {
        return isPlaying();
    }

    void seekTo(long time);

    long getCurrentPosition();

    long getDuration();

    int getVideoSarNum();

    int getVideoSarDen();
}
