package com.shuyu.gsyvideoplayer.core;

import android.view.Surface;

/**
 * 17.0.0. Backend boundary for independently owned players. Calls and events run on
 * the main thread. Implementations must drop late callbacks even when the same item is
 * selected again. The caller owns the Surface. Passing null detaches it.
 */
public interface PlaybackEngine {
    long DEFAULT_SEEK_TIMEOUT_MS = 15_000L;

    interface Factory {
        PlaybackEngine create(android.content.Context application);
    }

    /** 17.0.0. Preserve a backend's error pair in snapshots as well as listener events. */
    interface CodedFailure {
        int what();
        int extra();
    }

    /** 17.0.0. Native callbacks may lack a request ID. Retire an unanswered request
     * before a subsequent seek can be mistaken for its acknowledgement. */
    interface SeekRecovery {
        void onSeekTimeout();
    }

    /** 17.0.0. A borrowed window cannot defer destruction like a managed texture. */
    interface OutputFence {
        void awaitOutputDetached(Surface previous);
    }

    interface Listener {
        default void onDecoderRetry(PlaybackItem item) {}
        default boolean handlesSeekTimeout() { return false; }
        default void onSpeedRejected(PlaybackItem item, Throwable reason) {}
        default void onSeekRejected(PlaybackItem item, Throwable reason) {}
        default void onSeekComplete(PlaybackItem item) {}
        /** A confirmed audio-only source can play without video output. */
        default void onAudioReady(PlaybackItem item) {}
        default void onTracksChanged(PlaybackItem item) {}
        default void onReady(PlaybackItem item) {}
        default void onFirstFrame(PlaybackItem item) {}
        default void onBuffering(PlaybackItem item, boolean buffering) {}
        default void onVideoSizeChanged(PlaybackItem item, int width, int height) {}
        default void onEnded(PlaybackItem item) {}
        default void onError(PlaybackItem item, Throwable cause, boolean preload) {}
        default void onPreloaded(PlaybackItem item) {}
    }

    /** Optional, session-scoped behavior. Unsupported capabilities return null. */
    default <T> T capability(Class<T> type) {
        return type.isInstance(this) ? type.cast(this) : null;
    }

    /**
     * 17.0.0. Stop output without releasing this reusable engine. A 16.0.0 implementation
     * can revoke play but cannot discard its decoder until select or release. Override to
     * cancel native work immediately. The controller retires its selection before this call.
     */
    default void stop() { setPlayWhenReady(false); }

    /** 17.0.0. Muting alone does not imply adjustable gain. */
    default boolean supportsVolume() { return false; }

    default void setVolume(float left, float right) {
        throw new UnsupportedOperationException("Volume unavailable");
    }
    void setListener(Listener listener);
    void setSurface(Surface surface);

    /** 17.0.0. Called after detaching this output. Asynchronous decoders acknowledge on main
     * once the previous producer has unbound. Synchronous implementations need no fence. */
    default void whenOutputDetached(Surface previous, Runnable onDetached) { onDetached.run(); }

    /** A feed can prepare one silent decoder before the selected page owns a surface. */
    default void selectStandby(PlaybackItem item, int index) { select(item, index, false); }

    void select(PlaybackItem item, int index, boolean playWhenReady);
    void setPlayWhenReady(boolean playWhenReady);
    void setMuted(boolean muted);
    default boolean supportsSpeed() { return true; }
    void setSpeed(float speed);
    default boolean isSeekable() { return getDuration() > 0; }
    void seekTo(long positionMs);
    long getCurrentPosition();
    /**
     * Position in the current stream period. On a sliding live window it can differ
     * from the seek coordinate. A new period or discontinuity may reset this value.
     */
    default long getStreamPositionMs() { return getCurrentPosition(); }
    long getDuration();
    boolean isPlaying();
    void release();
}
