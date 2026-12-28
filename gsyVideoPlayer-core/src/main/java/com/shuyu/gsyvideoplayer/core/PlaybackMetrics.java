package com.shuyu.gsyvideoplayer.core;

/**
 * 17.0.0. Optional, per-selection telemetry. Values must be cheap snapshots, never a
 * synchronous network or disk lookup. A speed of zero means no recent transfer
 * measurement. An unavailable buffer percentage is -1. Square pixels are 1:1.
 */
public interface PlaybackMetrics {
    int getBufferedPercentage();
    long getNetSpeed();
    int getVideoSarNum();
    int getVideoSarDen();
    /**
     * 17.0.0. Last playback rate reported by the output for this selection, or NaN
     * when unavailable. Queued audio can still be playing at the previous rate
     * after the controller has accepted a new speed.
     */
    default float getAppliedPlaybackSpeed() { return Float.NaN; }
    /** True only for an established local cache hit, not merely a cache-enabled item. */
    boolean isCacheFile();
}
