package com.shuyu.gsyvideoplayer.core;

/**
 * Optional VOD capability. There is at most one candidate alongside the current item.
 * A new request replaces the previous one. Null or zero cancels only the candidate.
 */
public interface PreloadingEngine extends PlaybackEngine {
    /** 17.0.0. A 16 backend has a separate cancellation command for its candidate. */
    @Override default void stop() {
        try { PlaybackEngine.super.stop(); }
        finally { preload(null, -1, 0); }
    }

    void preload(PlaybackItem item, int index, long durationMs);
}
