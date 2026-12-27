package com.shuyu.gsyvideoplayer.core;

import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import java.util.ArrayList;
import java.util.List;

/**
 * Post-16.0.0. Main-thread owner of one video output and its queue. The same controller
 * accepts a one-item queue, a legacy manager adapter or a source-preloading engine.
 * The host owns the Surface and must explicitly enter the foreground. Preloading is
 * opt-in for VOD. Never use an item ID alone to reclaim another account's media.
 */
public final class PlaybackController implements AutoCloseable {
    public interface Observer {
        void onStateChanged(State state);
    }

    /** Contains neither URLs nor request headers. Read position separately on demand. */
    public static final class State {
        public final int index, itemCount, preloadIndex, width, height;
        public final long selection, firstFrameMs;
        public final boolean requested, active, ready, buffering, preloaded, warmSelection, ended, muted;
        public final Throwable error, preloadError;

        private State(PlaybackController c) {
            index = c.index;
            itemCount = c.items.size();
            preloadIndex = c.candidate;
            selection = c.selection;
            firstFrameMs = c.firstFrameMs;
            width = c.width;
            height = c.height;
            requested = c.requested;
            active = c.canPlay();
            ready = c.ready;
            buffering = c.buffering;
            preloaded = c.preloaded;
            warmSelection = c.warmSelection;
            ended = c.ended;
            muted = c.muted;
            error = c.error;
            preloadError = c.preloadError;
        }
    }

    private final PlaybackEngine engine;
    private final List<PlaybackItem> items;
    private Observer observer;
    private Surface surface;
    private int index = -1, direction = 1, candidate = -1;
    private int width, height;
    private long selection, selectedAt, firstFrameMs = -1, preloadMs;
    private boolean requested = true, foreground, focused = true, muted, released;
    private boolean ready, buffering, preloaded, warmSelection, ended, selecting;
    private boolean sequential;
    private Throwable error, preloadError;

    public PlaybackController(PlaybackEngine engine, List<PlaybackItem> items) {
        checkThread();
        if (engine == null || items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Missing engine or playlist");
        }
        this.engine = engine;
        ArrayList<PlaybackItem> queue = new ArrayList<>(items);
        if (queue.contains(null)) throw new IllegalArgumentException("Missing playlist item");
        this.items = queue;
        engine.setListener(events);
    }

    private static void checkThread() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("PlaybackController must run on the main thread");
        }
    }

    private void checkOpen() {
        checkThread();
        if (released) throw new IllegalStateException("Released controller");
    }

    public void setObserver(Observer observer) {
        checkOpen();
        this.observer = observer;
        publish();
    }

    public State state() {
        checkOpen();
        return new State(this);
    }

    private void publish() {
        if (!released && !selecting && observer != null) observer.onStateChanged(new State(this));
    }

    private boolean canPlay() {
        return !released && index >= 0 && requested && foreground && focused
            && !ended && error == null && surface != null && surface.isValid();
    }

    /** Add the next page of results without recreating the player or interrupting the current item. */
    public void append(List<PlaybackItem> page) {
        checkOpen();
        if (page == null) throw new IllegalArgumentException("Missing playlist page");
        if (page.isEmpty()) return;
        ArrayList<PlaybackItem> added = new ArrayList<>(page);
        if (added.contains(null)) throw new IllegalArgumentException("Missing playlist item");
        items.addAll(added);
        updateCandidate();
        publish();
    }

    /** One settled selection, not each intermediate scroll position. */
    public void select(int position) {
        checkOpen();
        if (position < 0 || position >= items.size()) {
            throw new IndexOutOfBoundsException("Index " + position + " out of bounds for length " + items.size());
        }
        if (position == index && error == null && !ended) return;
        PlaybackItem item = items.get(position);
        if (index != position) direction = position > index ? 1 : -1;
        boolean matchCandidate = candidate == position && items.get(candidate) == item;
        warmSelection = matchCandidate && preloaded;
        // Select first when promoting: an explicit cancellation here would throw away the source being taken over.
        if (candidate >= 0 && !matchCandidate) cancelCandidate();
        candidate = -1;
        preloaded = false;
        error = preloadError = null;
        ready = ended = buffering = false;
        width = height = 0;
        firstFrameMs = -1;
        selectedAt = SystemClock.elapsedRealtime();
        index = position;
        selection++;
        selecting = true;
        try {
            engine.select(item, position, canPlay());
        } catch (RuntimeException failure) {
            error = failure;
        } finally {
            selecting = false;
        }
        updateCandidate();
        publish();
    }

    public void setSurface(Surface next) {
        checkOpen();
        if (surface == next) return;
        if (next != null && !next.isValid()) throw new IllegalArgumentException("Invalid surface");
        if (index >= 0 && error == null && !ended && next == null) engine.setPlayWhenReady(false);
        surface = next;
        if (released) return;
        engine.setSurface(next);
        if (released || surface != next) return;
        if (index >= 0 && error == null && !ended && next != null) engine.setPlayWhenReady(canPlay());
        // A short output handoff must not evict the next page's prepared source.
        if (next != null) updateCandidate();
        publish();
    }

    public void detachSurface(Surface previous) {
        checkThread();
        if (!released && surface == previous) setSurface(null);
    }

    public void setForeground(boolean value) {
        checkOpen();
        if (foreground == value) return;
        foreground = value;
        reconcile();
    }

    public void setAudioFocus(boolean allowed) {
        checkOpen();
        if (focused == allowed) return;
        focused = allowed;
        reconcile();
    }

    public void setPlayWhenReady(boolean value) {
        checkOpen();
        if (requested == value && !(value && ended)) return;
        requested = value;
        if (value && ended) { select(index); return; }
        reconcile();
    }

    private void reconcile() {
        if (index >= 0 && error == null) engine.setPlayWhenReady(canPlay());
        updateCandidate();
        publish();
    }

    public boolean supportsPreload() { return engine instanceof PreloadingEngine; }

    /** Enable for a VOD queue only. Pass zero on metered networks or memory pressure. */
    public void setPreloadDurationMs(long duration) {
        checkOpen();
        if (duration < 0) throw new IllegalArgumentException("Negative preload duration");
        if (preloadMs == duration) return;
        preloadMs = duration;
        cancelCandidate();
        updateCandidate();
        publish();
    }

    /** Predict the next entry of a circular queue when the host auto-advances at end of playback. */
    public void setSequentialPreload(boolean value) {
        checkOpen();
        if (sequential == value) return;
        sequential = value;
        updateCandidate();
        publish();
    }

    /** The host can change the prediction during a drag without selecting a new video. */
    public void anticipate(int position) {
        checkOpen();
        if (sequential || index < 0 || index == position || position < 0 || position >= items.size()) return;
        int nextDirection = position > index ? 1 : -1;
        if (direction == nextDirection) return;
        direction = nextDirection;
        updateCandidate();
        publish();
    }

    private void cancelCandidate() {
        if (candidate < 0) return;
        candidate = -1;
        preloaded = false;
        preloadError = null;
        ((PreloadingEngine) engine).preload(null, -1, 0);
    }

    private void updateCandidate() {
        if (selecting || released || !supportsPreload()) return;
        if (!canPlay() || !ready || buffering || firstFrameMs < 0 || preloadMs == 0) {
            cancelCandidate();
            return;
        }
        int next = sequential ? (index + 1) % items.size() : index + direction;
        if (next < 0 || next >= items.size()) next = index - direction;
        if (next < 0 || next >= items.size() || items.get(next) == items.get(index)) {
            cancelCandidate();
            return;
        }
        if (candidate == next) return;
        candidate = next;
        preloaded = false;
        preloadError = null;
        try {
            ((PreloadingEngine) engine).preload(items.get(next), next, preloadMs);
        } catch (RuntimeException failure) {
            preloadError = failure;
        }
    }

    public void setMuted(boolean value) {
        checkOpen();
        if (muted == value) return;
        muted = value;
        engine.setMuted(value);
        publish();
    }

    public void setSpeed(float speed) {
        checkOpen();
        if (!(speed > 0) || Float.isInfinite(speed)) throw new IllegalArgumentException("Invalid speed");
        engine.setSpeed(speed);
    }

    public void seekTo(long positionMs) {
        checkOpen();
        if (positionMs < 0) throw new IllegalArgumentException("Negative position");
        if (index < 0 || error != null) return;
        boolean wasEnded = ended;
        ended = false;
        engine.seekTo(positionMs);
        if (wasEnded) reconcile();
    }

    public long getCurrentPosition() { checkOpen(); return engine.getCurrentPosition(); }
    public long getDuration() { checkOpen(); return engine.getDuration(); }
    public boolean isPlaying() { checkOpen(); return canPlay() && engine.isPlaying(); }

    @Override public void close() {
        checkThread();
        if (released) return;
        released = true;
        observer = null;
        surface = null;
        engine.release();
    }

    private final PlaybackEngine.Listener events = new PlaybackEngine.Listener() {
        private boolean current(PlaybackItem item) {
            return !released && index >= 0 && items.get(index) == item && error == null && !ended;
        }

        @Override public void onReady(PlaybackItem item) {
            if (!current(item)) return;
            ready = true;
            buffering = false;
            updateCandidate();
            publish();
        }
        @Override public void onFirstFrame(PlaybackItem item) {
            if (!current(item) || firstFrameMs >= 0) return;
            firstFrameMs = SystemClock.elapsedRealtime() - selectedAt;
            updateCandidate();
            publish();
        }
        @Override public void onBuffering(PlaybackItem item, boolean value) {
            if (!current(item) || buffering == value) return;
            buffering = value;
            updateCandidate();
            publish();
        }
        @Override public void onVideoSizeChanged(PlaybackItem item, int w, int h) {
            if (!current(item) || w <= 0 || h <= 0) return;
            width = w;
            height = h;
            publish();
        }
        @Override public void onPreloaded(PlaybackItem item) {
            if (released || candidate < 0 || items.get(candidate) != item) return;
            preloaded = true;
            preloadError = null;
            publish();
        }
        @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
            if (preload) {
                if (released || candidate < 0 || items.get(candidate) != item) return;
                preloaded = false;
                preloadError = cause;
            } else {
                if (!current(item)) return;
                error = cause;
                ready = buffering = false;
                cancelCandidate();
            }
            publish();
        }
        @Override public void onEnded(PlaybackItem item) {
            if (!current(item)) return;
            ended = true;
            buffering = false;
            engine.setPlayWhenReady(false);
            // Keep the prepared neighbor until auto-advance or a lifecycle cancellation.
            publish();
        }
    };
}
