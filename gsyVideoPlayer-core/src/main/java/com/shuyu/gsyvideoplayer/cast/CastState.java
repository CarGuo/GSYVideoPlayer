package com.shuyu.gsyvideoplayer.cast;

/** 17.0.0. Renderer state observed by the current route. STOPPED confirms remote silence. */
public enum CastState {
    IDLE,
    CONNECTING,
    LOADING,
    PLAYING,
    PAUSED,
    BUFFERING,
    STOPPED,
    ERROR
}
