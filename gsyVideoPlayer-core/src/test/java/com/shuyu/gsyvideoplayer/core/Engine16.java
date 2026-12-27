package com.shuyu.gsyvideoplayer.core;

import android.view.Surface;

/** 17.0.0. Intentionally compilable with only the post-16.0.0 contracts at 7e513aa5 and android.jar. */
class Engine16 implements PlaybackEngine {
    Listener events;
    Surface surface;
    PlaybackItem current;
    boolean playing, muted;
    int selections, releases;
    long position;
    float speed = 1;

    @Override public void setListener(Listener value) { events = value; }
    @Override public void setSurface(Surface value) { surface = value; }
    @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
        current = item;
        selections++;
        position = 0;
        playing = playWhenReady;
    }
    @Override public void setPlayWhenReady(boolean value) { playing = value; }
    @Override public void setMuted(boolean value) { muted = value; }
    @Override public void setSpeed(float value) { speed = value; }
    @Override public void seekTo(long ms) { position = ms; }
    @Override public long getCurrentPosition() { return position; }
    @Override public long getDuration() { return 30000L; }
    @Override public boolean isPlaying() { return playing; }
    @Override public void release() { releases++; playing = false; surface = null; }

    static final class Preloader extends Engine16 implements PreloadingEngine {
        PlaybackItem candidate;
        int cancellations;
        @Override public void preload(PlaybackItem item, int index, long durationMs) {
            candidate = item;
            if (item == null && index == -1 && durationMs == 0) cancellations++;
        }
    }

    static final class ReadyListener implements Listener {
        PlaybackItem prepared;
        @Override public void onReady(PlaybackItem item) { prepared = item; }
    }
}
