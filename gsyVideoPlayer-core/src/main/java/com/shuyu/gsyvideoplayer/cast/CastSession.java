package com.shuyu.gsyvideoplayer.cast;

/** 17.0.0. Remote transport. Commands are asynchronous. Query methods return cached values. */
public interface CastSession {

    /** Load and play. This remains the sole required loading method for provider authors. */
    void setMediaItem(CastMediaInfo media);

    /**
     * 17.0.0. A paused handoff must not briefly start audio on a receiver.
     * A provider can opt in to an atomic paused load by overriding this method.
     */
    default void setMediaItem(CastMediaInfo media, boolean playWhenReady) {
        if (!playWhenReady) throw new UnsupportedOperationException("Paused transfer unavailable");
        setMediaItem(media);
    }

    /** 恢复播放（Play, Speed=1）。 */
    void play();

    /** 暂停。 */
    void pause();

    /**
     * 跳转到指定位置。
     *
     * @param positionMs 目标位置，毫秒
     */
    void seekTo(long positionMs);

    /** 停止播放并保留会话。 */
    void stop();

    /**
     * 设置远端音量。
     *
     * @param volume [0f, 1f]
     */
    void setVolume(float volume);

    /** 当前状态（本地缓存，非阻塞）。 */
    CastState getState();

    /** 当前位置，毫秒；未知返回 0。 */
    long getPositionMs();

    /** 媒体时长，毫秒；未知返回 0。 */
    long getDurationMs();

    /** 添加会话监听。 */
    void addListener(SessionListener listener);

    /** 移除会话监听。 */
    void removeListener(SessionListener listener);

    /** 释放会话资源，取消订阅、停止轮询。释放后不可再用。 */
    void release();
}
