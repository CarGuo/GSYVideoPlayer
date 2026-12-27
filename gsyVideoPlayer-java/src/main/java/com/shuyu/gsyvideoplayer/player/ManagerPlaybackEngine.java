package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.media.MediaPlayer;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.model.GSYModel;

/**
 * Post-16.0.0. Adapts any existing IPlayerManager, including third-party implementations,
 * to the core queue controller. Owns its manager, never mutates the global factory or
 * steals another screen's listener. The manager rejects callbacks from retired attempts.
 */
public final class ManagerPlaybackEngine implements PlaybackEngine {
    private static final class Owner extends GSYVideoBaseManager {
        Owner(Context context, Class<? extends IPlayerManager> player, Class<? extends ICacheManager> cache) {
            init();
            initContext(context);
            setPlaybackFactories(player, cache);
            setOptionModelList(java.util.Collections.singletonList(
                new com.shuyu.gsyvideoplayer.model.VideoOptionModel(
                    tv.danmaku.ijk.media.player.IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 0)));
        }

        @Override protected boolean usesControllerCallbacks() { return true; }
    }

    private final Owner owner;
    private Listener listener;
    private PlaybackItem current;
    private Surface output;
    private boolean released;
    private boolean ready;
    private boolean requested;
    private float speed = 1f;

    public ManagerPlaybackEngine(Context context, Class<? extends IPlayerManager> player,
                                 Class<? extends ICacheManager> cache) {
        owner = new Owner(context, player, cache);
        owner.setListener(callbacks);
    }

    @Override public void setListener(Listener value) {
        if (!released) listener = value;
    }

    @Override public void setSurface(Surface surface) {
        if (released || output == surface) return;
        output = surface;
        if (current != null) owner.setDisplay(surface);
    }

    @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
        if (released) return;
        if (item == null) throw new IllegalArgumentException("Missing playback item");
        // The controller owns this output across attempts. The manager clears its own
        // reference on terminal release, so a retry must provide it again before prepare.
        if (current == null && output != null && output.isValid()) owner.setDisplay(output);
        current = item;
        requested = playWhenReady;
        ready = false;
        owner.prepare(item.url, item.headers, item.looping, speed, item.cache, item.cacheDir, item.overrideExtension);
        if (speed != 1f) owner.setSpeed(speed, true);
        owner.setViewStartPending(requested);
    }

    @Override public void setPlayWhenReady(boolean value) {
        if (released) return;
        requested = value;
        if (current == null) return;
        if (!ready) owner.setViewStartPending(value);
        else if (value) owner.start();
        else owner.pause();
    }

    @Override public void setMuted(boolean muted) {
        if (!released) owner.setNeedMute(muted);
    }

    @Override public void setSpeed(float value) {
        if (released || !GSYModel.isValidSpeed(value)) return;
        speed = value;
        if (current != null) owner.setSpeedPlaying(value, true);
    }

    @Override public void seekTo(long positionMs) {
        if (!released) owner.seekTo(positionMs);
    }

    @Override public long getCurrentPosition() { return ready ? owner.getCurrentPosition() : 0; }
    @Override public long getDuration() { return ready ? owner.getDuration() : 0; }
    @Override public boolean isPlaying() { return ready && owner.isPlaying(); }

    @Override public void release() {
        if (released) return;
        released = true;
        current = null;
        output = null;
        ready = false;
        listener = null;
        owner.setListener(null);
        owner.releaseMediaPlayer();
    }

    // Keep a strong reference. The compatibility manager holds a weak listener.
    private final GSYMediaPlayerListener callbacks = new GSYMediaPlayerListener() {
        @Override public void onPrepared() {
            if (released || current == null || ready) return;
            ready = true;
            if (requested) owner.start();
            else if (owner.isPlaying()) owner.pause();
            if (listener != null) listener.onReady(current);
        }

        @Override public void onAutoCompletion() {
            if (listener != null) listener.onEnded(current);
        }

        @Override public void onError(int what, int extra) {
            if (what == 38 || what == -38) return; // Legacy non-terminal seek rejection.
            if (released || current == null) return;
            PlaybackItem failed = current;
            current = null;
            ready = false;
            requested = false;
            // Post-16.0.0. Retire the failed attempt before a listener can synchronously
            // retry. Waiting for a future selection would pin its decoder and cache.
            owner.releaseMediaPlayer();
            if (listener != null) listener.onError(failed,
                new IllegalStateException("Playback error " + what + " (" + extra + ")"), false);
        }

        @Override public void onInfo(int what, int extra) {
            if (listener == null) return;
            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) listener.onFirstFrame(current);
            else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) listener.onBuffering(current, true);
            else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) listener.onBuffering(current, false);
        }

        @Override public void onVideoSizeChanged() {
            if (listener != null) listener.onVideoSizeChanged(current,
                owner.getCurrentVideoWidth(), owner.getCurrentVideoHeight());
        }

        @Override public void onCompletion() {}
        @Override public void onBufferingUpdate(int percent) {}
        @Override public void onSeekComplete() {}
        @Override public void onBackFullscreen() {}
        @Override public void onVideoPause() {}
        @Override public void onVideoResume() {}
        @Override public void onVideoResume(boolean seek) {}
    };
}
