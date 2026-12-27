package com.shuyu.gsyvideoplayer.core;

import android.view.Surface;

/**
 * Post-16.0.0. Backend boundary for independently owned players. Calls and events run on
 * the main thread. Implementations must drop late callbacks even when the same item is
 * selected again. The caller owns the Surface. Passing null detaches it.
 */
public interface PlaybackEngine {
    interface Listener {
        default void onReady(PlaybackItem item) {}
        default void onFirstFrame(PlaybackItem item) {}
        default void onBuffering(PlaybackItem item, boolean buffering) {}
        default void onVideoSizeChanged(PlaybackItem item, int width, int height) {}
        default void onEnded(PlaybackItem item) {}
        default void onError(PlaybackItem item, Throwable cause, boolean preload) {}
        default void onPreloaded(PlaybackItem item) {}
    }

    void setListener(Listener listener);
    void setSurface(Surface surface);
    void select(PlaybackItem item, int index, boolean playWhenReady);
    void setPlayWhenReady(boolean playWhenReady);
    void setMuted(boolean muted);
    void setSpeed(float speed);
    void seekTo(long positionMs);
    long getCurrentPosition();
    long getDuration();
    boolean isPlaying();
    void release();
}
