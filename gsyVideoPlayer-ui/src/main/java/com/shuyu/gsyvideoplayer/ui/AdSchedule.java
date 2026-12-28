package com.shuyu.gsyvideoplayer.ui;

import android.os.Handler;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import java.util.ArrayList;
import java.util.List;

/**
 * 17.0.0. Client-side ad breaks on one caller-owned VOD session. No secondary
 * audio owner, wall-clock countdown or URL comparison. A host replacing the source
 * cancels the schedule. Closing the controller also cancels all scheduled work.
 * The UI is responsible for disabling unrestricted scrubbing while an ad plays.
 */
public final class AdSchedule implements AutoCloseable {
    public static final class Ad {
        public final PlaybackItem media;
        /** Content position, optional media cutoff (zero plays to end), skip threshold (-1 disables). */
        public final long atMs, durationMs, skipAfterMs;

        public Ad(PlaybackItem media, long atMs, long durationMs, long skipAfterMs) {
            if (media == null || media.live || media.looping || atMs < 0 || durationMs < 0
                    || skipAfterMs < -1 || (durationMs > 0 && skipAfterMs > durationMs)) {
                throw new IllegalArgumentException("Invalid ad");
            }
            this.media = media;
            this.atMs = atMs;
            this.durationMs = durationMs;
            this.skipAfterMs = skipAfterMs;
        }
    }

    public interface Listener {
        void onChange(AdSchedule schedule);
        /** An ad failure does not replace the content error or block content playback. */
        void onAdFailure(int adIndex, Throwable cause);
    }

    private final PlaybackController controller;
    private final PlaybackItem content;
    private final List<Ad> ads;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::update;
    private final PlaybackController.Subscription lease, observer;
    private boolean closed, inAd, switching;
    private boolean retryable, replayable, restoreContent;
    private long selection = -1;
    private long contentMs, adMs;
    private int next;

    public AdSchedule(PlaybackController controller, PlaybackItem content, List<Ad> playlist, Listener listener) {
        if (content == null || content.live || content.looping || listener == null) {
            throw new IllegalArgumentException("Missing listener or non-VOD content");
        }
        this.controller = controller;
        this.content = content;
        this.listener = listener;
        ads = new ArrayList<>(playlist);
        long previous = -1;
        for (Ad ad : ads) {
            if (ad == null || ad.atMs <= previous) throw new IllegalArgumentException("Unordered ad breaks");
            previous = ad.atMs;
        }
        lease = controller.install(AdSchedule.class, this, this::dispose);
        observer = controller.addObserver(state -> {
            // Do not replace media from a synchronous decoder callback. Re-read the
            // current selection after this controller has completed event dispatch.
            if (!switching && selection >= 0) {
                if (!inAd) observeContent(state);
                main.removeCallbacks(poll);
                main.post(poll);
            }
        });
    }

    // 17.0.0. A retry/replay selects the same item again. Capture the terminal
    // event before a synchronous play() can replace it, then restore on the next
    // main-loop turn. A different item (even with the same URL) cancels the plan.
    private void observeContent(PlaybackController.State state) {
        if (state.stopped || controller.getCurrentItem() != content) {
            retryable = replayable = false;
            return;
        }
        if (state.selection == selection + 1 && (retryable || replayable)) {
            selection = state.selection;
            restoreContent = retryable && contentMs > 0;
            if (replayable) {
                next = 0;
                contentMs = 0;
            }
        }
        if (state.selection != selection) return;
        // 17.0.0. A new attempt starts with seekId zero. An explicit seek wins
        // even if the engine completed it synchronously before our queued poll.
        if (restoreContent && controller.getPlaybackSnapshot().seekId != 0) restoreContent = false;
        retryable = state.error != null;
        replayable = state.ended;
        if (retryable && !restoreContent) {
            long last = controller.getCurrentPosition();
            if (last > 0) contentMs = last;
        }
    }

    public boolean isPlayingAd() { return inAd && current(); }
    public int getNextAdIndex() { return next; }
    public long getContentPositionMs() {
        return !inAd && !restoreContent && current() && controller.state().ready && !controller.state().seeking
                ? Math.max(0, controller.getCurrentPosition()) : contentMs;
    }
    /** -1 when not in a break. Used together with getNextAdIndex for restoration. */
    public long getAdPositionMs() { return isPlayingAd() ? adMs : -1; }
    public boolean canSkip() {
        if (!isPlayingAd()) return false;
        long threshold = ads.get(next).skipAfterMs;
        return threshold >= 0 && adMs >= threshold;
    }

    public boolean skip() {
        if (!canSkip()) return false;
        resumeContent();
        return true;
    }

    public void start() { start(0, 0, -1); }

    /** Restore saved playhead and consumed breaks after host recreation. */
    public void start(long contentPositionMs, int nextAdIndex, long adPositionMs) {
        if (closed) throw new IllegalStateException("Schedule closed");
        if (contentPositionMs < 0 || nextAdIndex < 0 || nextAdIndex > ads.size()
                || adPositionMs < -1 || (adPositionMs >= 0 && nextAdIndex == ads.size())) {
            throw new IllegalArgumentException("Invalid playback checkpoint");
        }
        contentMs = contentPositionMs;
        next = nextAdIndex;
        if (adPositionMs >= 0 || (next < ads.size() && ads.get(next).atMs == 0)) {
            show(true, Math.max(0, adPositionMs));
        } else show(false, contentMs);
    }

    private boolean current() {
        if (closed || controller.isReleased() || selection < 0) return false;
        PlaybackController.State state = controller.state();
        return state.selection == selection && !state.stopped;
    }

    private void show(boolean advertising, long positionMs) {
        main.removeCallbacks(poll);
        inAd = advertising;
        retryable = replayable = restoreContent = false;
        adMs = advertising ? positionMs : 0;
        selection = controller.state().selection + 1;
        switching = true;
        try {
            controller.setMediaItem(advertising ? ads.get(next).media : content);
            if (current() && positionMs > 0) controller.seekTo(positionMs);
        } finally {
            switching = false;
        }
        if (!current()) {
            close();
            return;
        }
        if (!inAd) observeContent(controller.state());
        main.post(poll);
        listener.onChange(this);
    }

    private void resumeContent() {
        next++;
        show(false, contentMs);
    }

    private void update() {
        if (!current()) {
            close();
            return;
        }
        PlaybackController.State state = controller.state();
        if (inAd && (state.error != null || state.ended)) {
            if (state.error != null) listener.onAdFailure(next, state.error);
            if (current()) resumeContent();
            return;
        }
        if (state.error != null || state.ended || state.seeking) return;
        if (restoreContent) {
            restoreContent = false;
            controller.seekTo(contentMs);
            return;
        }
        if (!inAd && next < ads.size() && ads.get(next).atMs == 0) {
            show(true, 0);
            return;
        }
        if (!state.ready) return;
        long position = Math.max(0, controller.getCurrentPosition());
        if (inAd) {
            adMs = position;
            long limit = ads.get(next).durationMs;
            if (limit > 0 && adMs >= limit) {
                resumeContent();
                return;
            }
            listener.onChange(this);
        } else {
            contentMs = position;
            if (state.active && state.seekable && next < ads.size() && contentMs >= ads.get(next).atMs) {
                // 17.0.0. Coalesce crossed midrolls at the latest due break.
                // Resuming at the landing position must not reload earlier ads.
                while (next + 1 < ads.size() && ads.get(next + 1).atMs <= contentMs) next++;
                show(true, 0);
                return;
            }
        }
        if (current() && state.active && !state.buffering) {
            main.removeCallbacks(poll);
            // Retain a retry checkpoint even after the final break.
            main.postDelayed(poll, inAd || next < ads.size() ? 100 : 500);
        }
    }

    @Override public void close() {
        if (!closed) lease.close();
    }

    private void dispose() {
        closed = true;
        main.removeCallbacks(poll);
        if (observer != null) observer.close();
    }
}
