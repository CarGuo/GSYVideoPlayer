package com.shuyu.gsyvideoplayer.cast;

/** 17.0.0. Renderer callbacks on the main thread, scoped to one CastSession. */
public interface SessionListener {

    /**
     * 会话状态发生变化。
     *
     * @param state 新的 {@link CastState}
     */
    void onStateChanged(CastState state);

    /**
     * 位置或时长刷新。
     *
     * @param positionMs 当前播放位置，毫秒；未知给 0
     * @param durationMs 媒体总时长，毫秒；未知给 0
     */
    void onPositionChanged(long positionMs, long durationMs);

    /**
     * 会话内错误（Action 执行失败、订阅断连等）。
     *
     * @param error 错误对象
     */
    void onError(Throwable error);
}
