package com.shuyu.gsyvideoplayer.core;

/**
 * Optional VOD capability. There is at most one candidate alongside the current item.
 * A new request replaces the previous one. Null or zero cancels only the candidate.
 */
public interface PreloadingEngine extends PlaybackEngine {
    void preload(PlaybackItem item, int index, long durationMs);
}
