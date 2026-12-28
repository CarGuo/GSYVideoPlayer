package com.shuyu.gsyvideoplayer.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.TimeoutException;
import java.util.EnumSet;
import java.util.Set;
import com.shuyu.gsyvideoplayer.SessionState;
import com.shuyu.gsyvideoplayer.PlaybackSnapshot.Suppression;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import android.os.SystemClock;
import android.view.Surface;

import java.util.ArrayList;
import java.util.List;

/**
 * 17.0.0. Main-thread owner of one video output and its queue. The same controller
 * accepts a one-item queue, a legacy manager adapter or a source-preloading engine.
 * The host owns the Surface and must explicitly enter the foreground. Preloading is
 * opt-in for VOD. Never use an item ID alone to reclaim another account's media.
 */
public final class PlaybackController implements AutoCloseable {
    /** 17.0.0. Host policy is installed once per session and retired in reverse order. */
    public interface Extension {
        Subscription attach(PlaybackController controller);
    }

    public static final class Builder {
        private final Context context;
        private final PlaybackEngine.Factory factory;
        private final List<Extension> policies = new ArrayList<>();

        public Builder(Context context, PlaybackEngine.Factory factory) {
            if (context == null || factory == null) throw new IllegalArgumentException("Missing context or factory");
            this.context = context.getApplicationContext();
            this.factory = factory;
        }

        public Builder withAudioFocus() {
            return addExtension(controller -> new AudioFocusBinding(context, controller)::close);
        }

        public Builder addExtension(Extension policy) {
            if (policy == null) throw new IllegalArgumentException("Missing extension");
            policies.add(policy);
            return this;
        }

        public PlaybackController build() {
            checkThread();
            PlaybackController controller = new PlaybackController(factory.create(context));
            try {
                for (Extension policy : policies) {
                    Subscription lease = policy.attach(controller);
                    if (lease == null) throw new IllegalStateException("Extension returned no cleanup");
                    if (controller.released) {
                        lease.close();
                        throw new IllegalStateException("Extension closed controller");
                    }
                    if (!controller.extensions.contains(lease)) controller.extensions.add(lease);
                }
                return controller;
            } catch (RuntimeException failure) {
                try { controller.close(); }
                catch (RuntimeException disposal) { failure.addSuppressed(disposal); }
                throw failure;
            }
        }
    }

    /** Availability is session and source dependent. Never infer it from the adapter class. */
    public enum Command { PLAY, PAUSE, STOP, SEEK, CHANGE_SPEED, MUTE, SELECT_TRACK, PRELOAD, CHANGE_VOLUME }

    public interface Subscription extends AutoCloseable {
        @Override void close();
    }
    public interface Observer {
        void onStateChanged(State state);
    }

    /** Contains neither URLs nor request headers. Read position separately on demand. */
    public static final class State {
        public final int index, itemCount, preloadIndex, width, height;
        public final long sessionId, selection, firstFrameMs;
        public final boolean audioReady, seekable, seeking, stopped, foreground, focused;
        public final float speed;
        public final Throwable seekError, speedError;
        public final boolean requested, active, ready, buffering, preloaded, warmSelection, ended, muted;
        public final Throwable error, preloadError;

        public final Set<Command> availableCommands;

        public boolean can(Command command) { return availableCommands.contains(command); }

        private State(PlaybackController c) {
            index = c.index;
            itemCount = c.items.size();
            preloadIndex = c.candidate;
            selection = c.selection;
            firstFrameMs = c.firstFrameMs;
            width = c.width;
            height = c.height;
            sessionId = c.index < 0 ? 0 : c.session.id();
            requested = c.session.isRequested();
            audioReady = c.audioReady;
            stopped = c.session.isStopped();
            foreground = c.foreground;
            focused = c.focused;
            seeking = c.session.isSeeking();
            seekable = c.index >= 0 && !c.items.get(c.index).live && c.session.isReady() && c.engine.isSeekable();
            seekError = c.seekError;
            speed = c.speed;
            speedError = c.speedError;
            active = c.canPlay();
            ready = c.session.isReady();
            buffering = c.session.isBuffering();
            preloaded = c.preloaded;
            warmSelection = c.warmSelection;
            ended = index >= 0 && c.session.isEnded();
            muted = c.muted;
            error = c.error;
            preloadError = c.preloadError;
            if (c.released) {
                availableCommands = Collections.emptySet();
                return;
            }
            EnumSet<Command> commands = EnumSet.of(Command.MUTE);
            if (c.engine.supportsVolume()) commands.add(Command.CHANGE_VOLUME);
            if (itemCount > 0) commands.add(Command.PLAY);
            if (index >= 0) commands.add(Command.STOP);
            if (index >= 0 && error == null && !ended) {
                if (requested) commands.add(Command.PAUSE);
                if (speedError == null && c.engine.supportsSpeed()) commands.add(Command.CHANGE_SPEED);
                if (seekable) commands.add(Command.SEEK);
                if (itemCount > 1 && !c.items.get(index).live && c.supportsPreload()) commands.add(Command.PRELOAD);
                TrackSelection selection = ready ? c.capability(TrackSelection.class) : null;
                if (selection != null) {
                    for (TrackSelection.Track track : selection.tracks()) {
                        if (track.supported) { commands.add(Command.SELECT_TRACK); break; }
                    }
                }
            }
            availableCommands = Collections.unmodifiableSet(commands);
        }
    }

    private final PlaybackEngine engine;
    private final List<PlaybackItem> items = new ArrayList<>();
    private final List<Observer> observers = new ArrayList<>();
    private final List<Subscription> extensions = new ArrayList<>();
    private final Map<Class<?>, Object> services = new LinkedHashMap<>();
    private SessionState session = new SessionState();
    private Observer observer;
    private Surface surface;
    // 17.0.0. Dialogs and inline hosts can overlap. Owner identity is independent
    // of the currently displayed Surface and of user play/pause intent.
    private final Set<Object> foregroundOwners = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private boolean surfaceRequired = true, surfacePolicyExplicit;
    private int index = -1, direction = 1, candidate = -1, resumeIndex;
    private int width, height;
    private long selection, selectedAt, firstFrameMs = -1, preloadMs;
    private boolean foreground, focused = true, muted, released, selectionHadOutput;
    private boolean preloaded, warmSelection, selecting, audioReady;
    private boolean sequential, dispatching, pending;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long prepareTimeoutMs;
    private SessionState preparingOwner;
    private Throwable error, preloadError, seekError, speedError;
    private float speed = 1f;
    private float volumeLeft = 1f, volumeRight = 1f;
    private boolean audioDucked;

    /** An empty session is useful when the first source arrives asynchronously. */
    public PlaybackController(PlaybackEngine engine) {
        checkThread();
        if (engine == null) throw new IllegalArgumentException("Missing engine");
        this.engine = engine;
        engine.setListener(events);
    }

    public PlaybackController(PlaybackEngine engine, List<PlaybackItem> items) {
        checkThread();
        if (engine == null) throw new IllegalArgumentException("Missing engine");
        this.items.addAll(validated(items));
        this.engine = engine;
        engine.setListener(events);
    }

    private static List<PlaybackItem> validated(List<PlaybackItem> items) {
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Missing playlist");
        List<PlaybackItem> snapshot = new ArrayList<>(items);
        if (snapshot.contains(null)) throw new IllegalArgumentException("Missing playlist item");
        return snapshot;
    }

    public void setMediaItem(PlaybackItem item) { setItems(Collections.singletonList(item)); }
    public void setItems(List<PlaybackItem> page) { setItems(page, 0); }

    /** Atomically replace the list. Invalid requests leave current playback intact. */
    public void setItems(List<PlaybackItem> page, int initialIndex) {
        checkOpen();
        List<PlaybackItem> snapshot = validated(page);
        if (initialIndex < 0 || initialIndex >= snapshot.size()) throw new IndexOutOfBoundsException();
        cancelCandidate();
        items.clear();
        items.addAll(snapshot);
        index = -1;
        direction = 1;
        select(initialIndex);
    }

    /** Explicit start, including retrying an error or replaying a completed selection. */
    public void play() {
        checkOpen();
        if (!items.isEmpty() && (index < 0 || session.isEnded() || error != null)) {
            session.requestPlay(true);
            select(index < 0 ? resumeIndex : index);
        } else setPlayWhenReady(true);
    }

    public void pause() { setPlayWhenReady(false); }

    /** Retire the current attempt immediately. A later play creates a fresh selection. */
    public void stop() {
        checkOpen();
        if (session.isStopped()) return;
        session.stop();
        if (index >= 0) resumeIndex = index;
        index = -1;
        error = seekError = preloadError = speedError = null;
        warmSelection = audioReady = false;
        width = height = 0;
        firstFrameMs = -1;
        // 17.0.0. Stop owns both slots, including the 16 PreloadingEngine default.
        candidate = -1;
        preloaded = false;
        engine.stop();
        publish();
    }

    public boolean isReleased() { return released; }

    /** Resolve a typed feature without exposing an SDK-specific player to presentation code. */
    public <T> T capability(Class<T> type) {
        checkOpen();
        Object service = services.get(type);
        return service == null ? engine.capability(type) : type.cast(service);
    }

    /** Extensions and their cleanup belong to one controller. Never mutate global factories. */
    public <T> Subscription install(Class<T> type, T service, Subscription cleanup) {
        checkOpen();
        if (type == null || service == null || cleanup == null || !type.isInstance(service)) {
            throw new IllegalArgumentException("Invalid extension");
        }
        if (services.containsKey(type) || engine.capability(type) != null) {
            throw new IllegalStateException("Capability already provided: " + type.getName());
        }
        services.put(type, service);
        Subscription binding = new Subscription() {
            private boolean removed;
            @Override public void close() {
                checkThread();
                if (removed) return;
                removed = true;
                extensions.remove(this);
                services.remove(type);
                try { cleanup.close(); } finally { publish(); }
            }
        };
        extensions.add(binding);
        try { publish(); }
        catch (RuntimeException failure) {
            try { binding.close(); } catch (RuntimeException disposal) { failure.addSuppressed(disposal); }
            throw failure;
        }
        return binding;
    }

    public Subscription addObserver(Observer value) {
        checkOpen();
        if (value == null) throw new IllegalArgumentException("Missing observer");
        Observer entry = value::onStateChanged;
        observers.add(entry);
        try { entry.onStateChanged(state()); }
        catch (RuntimeException failure) { observers.remove(entry); throw failure; }
        return () -> { checkThread(); observers.remove(entry); };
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

    /** 17.0.0. A view may recompose after its owner has already closed this controller. */
    public State stateOrReleased() {
        checkThread();
        return new State(this);
    }

    /** Called once on main. Ordinary observers may query live capabilities, so
     * release notification is separate from updates to a running controller. */
    public Subscription onRelease(Runnable callback) {
        checkThread();
        if (callback == null) throw new IllegalArgumentException("Missing release callback");
        if (released) {
            callback.run();
            return () -> {};
        }
        Subscription binding = new Subscription() {
            private boolean removed;
            @Override public void close() {
                checkThread();
                if (removed) return;
                removed = true;
                extensions.remove(this);
                if (released) callback.run();
            }
        };
        extensions.add(binding);
        return binding;
    }

    public State state() {
        checkOpen();
        return new State(this);
    }

    /**
     * 17.0.0. Bound foreground preparation even for a host that creates its first
     * Surface in onPrepared. Pause, focus loss and detaching an existing output
     * suspend the deadline. A seek has its own deadline, including while paused.
     * Zero disables the preparation deadline and restores the default seek budget.
     */
    public void setPrepareTimeoutMs(long durationMs) {
        checkOpen();
        if (durationMs < 0) throw new IllegalArgumentException("Negative preparation timeout");
        if (prepareTimeoutMs == durationMs) return;
        clearPrepareDeadline();
        prepareTimeoutMs = durationMs;
        updatePrepareDeadline();
        clearSeekDeadline();
        updateSeekDeadline();
    }

    private final Runnable expirePreparation = this::expirePreparation;

    private boolean waitingForPreparation() {
        if (!canRequestPlayback()) return false;
        if (!requiresOutput()) return !session.isReady() || session.isBuffering();
        if (session.isReady()) return session.isBuffering() && hasOutput();
        return !selectionHadOutput || hasOutput();
    }

    private void expirePreparation() {
        SessionState owner = preparingOwner;
        preparingOwner = null;
        if (owner == null || session != owner || !waitingForPreparation()) return;
        abortAttempt(new TimeoutException("Playback preparation timed out"));
        publish();
    }

    // 17.0.0. A custom backend can reject select() before it has retired the
    // previous decoder. Stop both slots and fence callbacks before notifying UI.
    private void abortAttempt(Throwable failure) {
        error = failure;
        session.fail();
        candidate = -1;
        preloaded = false;
        preloadError = null;
        try { engine.stop(); }
        catch (RuntimeException stopFailure) {
            if (stopFailure != failure) failure.addSuppressed(stopFailure);
        }
    }

    private void clearPrepareDeadline() {
        if (preparingOwner == null) return;
        preparingOwner = null;
        main.removeCallbacks(expirePreparation);
    }

    private void updatePrepareDeadline() {
        if (prepareTimeoutMs == 0) return;
        if (!waitingForPreparation()) {
            clearPrepareDeadline();
        } else if (preparingOwner != session) {
            clearPrepareDeadline();
            preparingOwner = session;
            main.postDelayed(expirePreparation, prepareTimeoutMs);
        }
    }

    // 17.0.0. Paused seeks must settle too. Keep this deadline separate from
    // preparation so buffering callbacks cannot renew it or terminate playback.
    private SessionState seekingOwner;
    private final Runnable expireSeek = this::expireSeek;

    private void expireSeek() {
        SessionState owner = seekingOwner;
        seekingOwner = null;
        if (!released && owner != null && session == owner && session.isSeeking()) {
            PlaybackEngine.SeekRecovery recovery = engine.capability(PlaybackEngine.SeekRecovery.class);
            if (recovery != null) recovery.onSeekTimeout();
            if (released || session != owner || !owner.isSeeking()) return;
            session.completeSeek();
            seekError = new TimeoutException("Playback seek timed out");
            publish();
        }
    }

    private void clearSeekDeadline() {
        if (seekingOwner != null) main.removeCallbacks(expireSeek);
        seekingOwner = null;
    }

    private void updateSeekDeadline() {
        if (!session.isSeeking() || !session.isReady()) {
            clearSeekDeadline();
        } else if (seekingOwner != session) {
            clearSeekDeadline();
            seekingOwner = session;
            main.postDelayed(expireSeek, prepareTimeoutMs > 0 ? prepareTimeoutMs : PlaybackEngine.DEFAULT_SEEK_TIMEOUT_MS);
        }
    }

    private void publish() {
        session.onChange();
        if (released || selecting) return;
        updatePrepareDeadline();
        updateSeekDeadline();
        if (observer == null && observers.isEmpty()) return;
        pending = true;
        if (dispatching) return;
        dispatching = true;
        try {
            // A synchronous observer may pause, replace the source or close the player.
            // Never deliver the retired snapshot to the remaining observers.
            while (pending && !released) {
                pending = false;
                State snapshot = new State(this);
                List<Observer> current = new ArrayList<>(observers);
                if (observer != null) observer.onStateChanged(snapshot);
                for (Observer entry : current) {
                    if (pending || released) break;
                    if (observers.contains(entry)) entry.onStateChanged(snapshot);
                }
            }
        } finally {
            dispatching = false;
        }
    }

    private boolean canRequestPlayback() {
        return !released && index >= 0 && session.allowed() && error == null && foreground && focused;
    }

    private boolean hasOutput() { return surface != null && surface.isValid(); }
    private boolean requiresOutput() { return surfaceRequired && (surfacePolicyExplicit || !audioReady); }
    private boolean canPlay() { return canRequestPlayback() && (!requiresOutput() || hasOutput()); }

    /** 17.0.0. By default only confirmed audio-only items bypass the output gate.
     * An explicit policy overrides detection, never foreground, focus or pause. */
    public void setSurfaceRequired(boolean required) {
        checkOpen();
        if (surfacePolicyExplicit && surfaceRequired == required) return;
        surfacePolicyExplicit = true;
        surfaceRequired = required;
        reconcile();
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
        if (position == index && error == null && !session.isEnded()) return;
        PlaybackItem item = items.get(position);
        if (index != position) direction = position > index ? 1 : -1;
        boolean matchCandidate = candidate == position;
        warmSelection = matchCandidate && preloaded;
        // Select first when promoting: an explicit cancellation here would throw away the source being taken over.
        if (candidate >= 0 && !matchCandidate) cancelCandidate();
        candidate = -1;
        preloaded = false;
        boolean request = session.isRequested();
        // 17.0.0. A retry advances the attempt, only a replay advances the round.
        if (position != index) session = new SessionState();
        else session = session.isEnded() ? session.replay() : session.retry();
        session.requestPlay(request);
        selectionHadOutput = hasOutput();
        if (selectionHadOutput) session.onOutputAttached();
        session.suppress(Suppression.HOST, !foreground);
        session.suppress(Suppression.AUDIO_FOCUS, !focused);
        error = preloadError = seekError = speedError = null;
        audioReady = false;
        width = height = 0;
        firstFrameMs = -1;
        selectedAt = SystemClock.elapsedRealtime();
        index = position;
        selection++;
        selecting = true;
        try {
            engine.select(item, position, canPlay());
        } catch (RuntimeException failure) {
            abortAttempt(failure);
        } finally {
            selecting = false;
        }
        updateCandidate();
        publish();
    }

    /**
     * 17.0.0. A rendering host can confirm presentation from its actual buffer
     * callback, e.g. TextureView.onSurfaceTextureUpdated. Some decoders issue
     * their only rendering event before a late output is attached. Pass the
     * selection that owns the frame, never a timer, position or prepare event.
     * A retired surface or previous selection must not start the next preload.
     */
    public void reportPresentedFrame(long frameSelection, Surface output) {
        checkThread();
        if (released || frameSelection != selection || firstFrameMs >= 0 || index < 0
                || surface != output || !hasOutput() || !session.isReady() || !canPlay()) return;
        events.onFirstFrame(items.get(index));
    }

    public void setSurface(Surface next) {
        checkOpen();
        if (next == null) detachSurface(surface);
        else changeSurface(next);
    }

    private void changeSurface(Surface next) {
        if (surface == next) return;
        if (next != null && !next.isValid()) throw new IllegalArgumentException("Invalid surface");
        surface = next;
        if (next != null) {
            selectionHadOutput = true;
            session.onOutputAttached();
        }
        if (requiresOutput() && index >= 0 && error == null && !session.isEnded() && next == null) engine.setPlayWhenReady(false);
        if (released || surface != next) return;
        engine.setSurface(next);
        if (released || surface != next) return;
        if (index >= 0 && error == null && !session.isEnded() && next != null) engine.setPlayWhenReady(canPlay());
        // A short output handoff must not evict the next page's prepared source.
        if (next != null) updateCandidate();
        publish();
    }

    /** 17.0.0. A SurfaceView or AndroidExternalSurface cannot keep its window alive
     * after this call. Fence even if a successor or release has already taken over. */
    public void detachSurface(Surface previous) {
        checkThread();
        if (!released && surface == previous) changeSurface(null);
        if (previous == null) return;
        PlaybackEngine.OutputFence fence = engine.capability(PlaybackEngine.OutputFence.class);
        if (fence != null) fence.awaitOutputDetached(previous);
    }

    /** The Surface is owned by the host. Recycle it only when the decoder acknowledges detachment. */
    public void detachSurface(Surface previous, Runnable onDetached) {
        if (onDetached == null) throw new IllegalArgumentException("Missing output acknowledgement");
        checkThread();
        if (!released && surface == previous) changeSurface(null);
        engine.whenOutputDetached(previous, onDetached);
    }

    public void setForeground(boolean value) {
        setForeground(this, value);
    }

    /** A late detach from the old window cannot pause the new one. */
    public void setForeground(Object owner, boolean value) {
        checkOpen();
        if (owner == null) throw new IllegalArgumentException("Missing host");
        if (value) foregroundOwners.add(owner);
        else foregroundOwners.remove(owner);
        boolean visible = !foregroundOwners.isEmpty();
        if (foreground == visible) return;
        foreground = visible;
        session.suppress(Suppression.HOST, !visible);
        reconcile();
    }

    public void setAudioFocus(boolean allowed) {
        checkOpen();
        if (focused == allowed) return;
        focused = allowed;
        session.suppress(Suppression.AUDIO_FOCUS, !allowed);
        // 17.0.0. AudioFocusBinding abandons focus on natural end, before a feed
        // observer can select the next clip. The ended decoder is already paused.
        // Preserve its prepared neighbor until promotion or explicit cancellation.
        if (session.isEnded()) {
            publish();
            return;
        }
        reconcile();
    }

    /**
     * 17.0.0. Record intent without starting a new attempt. A host may synchronize
     * this flag after a synchronous failure, focus change or output handoff.
     * Only an explicit play() or selection should retry or replay.
     */
    public void setPlayWhenReady(boolean value) {
        checkOpen();
        if (!session.requestPlay(value)) return;
        reconcile();
    }

    private void reconcile() {
        if (index >= 0 && error == null && !session.isEnded()) engine.setPlayWhenReady(canPlay());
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
        if (!canPlay() || !session.isReady() || session.isBuffering()
            || firstFrameMs < 0 && !audioReady || preloadMs == 0 || items.get(index).live) {
            cancelCandidate();
            return;
        }
        int next = sequential ? (index + 1) % items.size() : index + direction;
        if (next < 0 || next >= items.size()) next = index - direction;
        if (next < 0 || next >= items.size() || items.get(next).live || items.get(next) == items.get(index)) {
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
        // Revoke play before unmuting. A pending or denied focus request must never leak audio.
        if (!value && services.containsKey(AudioFocusBinding.class)) {
            focused = false;
            session.suppress(Suppression.AUDIO_FOCUS, true);
            if (index >= 0 && error == null) engine.setPlayWhenReady(false);
            if (released) return;
        }
        muted = value;
        engine.setMuted(value);
        publish();
    }

    public void setVolume(float left, float right) {
        checkOpen();
        if (!(left >= 0f && left <= 1f && right >= 0f && right <= 1f)) {
            throw new IllegalArgumentException("Volume must be between 0 and 1");
        }
        if (!engine.supportsVolume()) throw new UnsupportedOperationException("Volume unavailable");
        float gain = audioDucked ? .2f : 1f;
        engine.setVolume(left * gain, right * gain);
        volumeLeft = left;
        volumeRight = right;
    }

    // 17.0.0. Focus is a temporary gain, separate from mute and the user's stereo
    // levels. A volume change made during a notification survives focus recovery.
    public void setAudioDucked(boolean value) {
        checkOpen();
        if (audioDucked == value) return;
        if (!engine.supportsVolume()) throw new UnsupportedOperationException("Volume unavailable");
        float gain = value ? .2f : 1f;
        engine.setVolume(volumeLeft * gain, volumeRight * gain);
        audioDucked = value;
    }

    public void setSpeed(float speed) {
        checkOpen();
        if (!(speed > 0) || Float.isInfinite(speed)) throw new IllegalArgumentException("Invalid speed");
        if (this.speed == speed) return;
        if (speedError != null || !engine.supportsSpeed()) throw new UnsupportedOperationException("Speed unavailable");
        float previous = this.speed;
        this.speed = speed;
        try { engine.setSpeed(speed); }
        catch (RuntimeException failure) { this.speed = previous; throw failure; }
        publish();
    }

    public void seekTo(long positionMs) {
        checkOpen();
        if (positionMs < 0) throw new IllegalArgumentException("Negative position");
        if (index < 0 || error != null) return;
        // Before preparation, VOD restores are queued by the engine until the
        // real timeline is known. Live items never accept an absolute VOD seek.
        if (items.get(index).live || (session.isReady() && !engine.isSeekable())) {
            seekError = new UnsupportedOperationException("Source does not support seeking");
            publish();
            return;
        }
        boolean wasEnded = session.isEnded();
        // If completion outran the first prepared callback, that callback was intentionally
        // retired. A seek alone can never re-arm the old attempt.
        if (wasEnded && !session.isReady()) {
            long next = selection + 1;
            select(index);
            if (released || selection != next || error != null) return;
        }
        clearSeekDeadline();
        session.requestSeek(positionMs);
        seekError = null;
        SessionState request = session;
        try { engine.seekTo(positionMs); }
        catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException denied) {
            if (session == request) {
                session.completeSeek();
                seekError = denied;
            }
        }
        if (request != session || released) return;
        if (wasEnded) reconcile(); else publish();
    }

    /** The current immutable request. Never include its URL or headers in diagnostics. */
    public PlaybackItem getCurrentItem() { checkOpen(); return index < 0 ? null : items.get(index); }

    public com.shuyu.gsyvideoplayer.PlaybackSnapshot getPlaybackSnapshot() {
        checkOpen();
        if (index < 0) return null;
        observeDecoder();
        PlaybackMetrics metrics = capability(PlaybackMetrics.class);
        return session.sample(getCurrentPosition(), getDuration(), isPlaying(), speed,
            metrics == null ? -1 : metrics.getBufferedPercentage());
    }

    private void observeDecoder() {
        VideoDecoderInfo decoder = capability(VideoDecoderInfo.class);
        if (decoder != null && decoder.isHardwareVideoDecoder()) session.observedHardwareDecoder();
    }

    public long getCurrentPosition() { checkOpen(); return index < 0 ? 0 : engine.getCurrentPosition(); }
    /** See PlaybackEngine.getStreamPositionMs(). Do not pass this value to seekTo. */
    public long getStreamPositionMs() { checkOpen(); return index < 0 ? 0 : engine.getStreamPositionMs(); }
    public long getDuration() { checkOpen(); return index < 0 ? 0 : engine.getDuration(); }
    public boolean isPlaying() { checkOpen(); return canPlay() && engine.isPlaying(); }

    @Override public void close() {
        checkThread();
        if (released) return;
        released = true;
        clearPrepareDeadline();
        clearSeekDeadline();
        session.stop();
        observer = null;
        observers.clear();
        surface = null;
        foregroundOwners.clear();
        items.clear();
        index = candidate = -1;
        foreground = audioReady = preloaded = warmSelection = false;
        width = height = 0;
        firstFrameMs = -1;
        error = seekError = preloadError = speedError = null;
        RuntimeException failure = null;
        try {
            while (!extensions.isEmpty()) {
                try { extensions.remove(extensions.size() - 1).close(); }
                catch (RuntimeException e) {
                    if (failure == null) failure = e; else failure.addSuppressed(e);
                }
            }
        } finally { engine.release(); }
        if (failure != null) throw failure;
    }

    private final PlaybackEngine.Listener events = new PlaybackEngine.Listener() {
        @Override public boolean handlesSeekTimeout() { return true; }

        @Override public void onDecoderRetry(PlaybackItem item) {
            if (!current(item)) return;
            session.retryDecoder();
            updateCandidate();
            publish();
        }
        private boolean current(PlaybackItem item) {
            return !released && index >= 0 && items.get(index) == item && error == null && !session.isEnded();
        }

        @Override public void onReady(PlaybackItem item) {
            if (!current(item)) return;
            session.prepared();
            observeDecoder();
            updateCandidate();
            publish();
        }
        @Override public void onAudioReady(PlaybackItem item) {
            if (!current(item) || audioReady) return;
            audioReady = true;
            reconcile();
        }

        @Override public void onSpeedRejected(PlaybackItem item, Throwable reason) {
            if (!current(item)) return;
            speed = 1f;
            speedError = reason;
            publish();
        }

        @Override public void onSeekComplete(PlaybackItem item) {
            if (!current(item)) return;
            if (!session.isSeeking() && !(seekError instanceof TimeoutException)) return;
            session.completeSeek();
            seekError = null;
            publish();
        }

        @Override public void onSeekRejected(PlaybackItem item, Throwable cause) {
            if (!current(item)) return;
            session.completeSeek();
            seekError = cause;
            publish();
        }

        @Override public void onTracksChanged(PlaybackItem item) {
            if (current(item)) publish();
        }

        @Override public void onFirstFrame(PlaybackItem item) {
            if (!current(item) || firstFrameMs >= 0) return;
            observeDecoder();
            firstFrameMs = SystemClock.elapsedRealtime() - selectedAt;
            updateCandidate();
            publish();
        }
        @Override public void onBuffering(PlaybackItem item, boolean value) {
            if (!current(item)) return;
            // 17.0.0. Restart the deadline on a new stall event, even if the player
            // did not send an intervening end. Preserve cumulative waiting time.
            if (value && session.isReady()) clearPrepareDeadline();
            if (session.isBuffering() == value) { updatePrepareDeadline(); return; }
            session.buffer(value);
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
                if (cause instanceof PlaybackEngine.CodedFailure) {
                    PlaybackEngine.CodedFailure details = (PlaybackEngine.CodedFailure) cause;
                    session.fail(details.what(), details.extra());
                } else session.fail();
                cancelCandidate();
            }
            publish();
        }
        @Override public void onEnded(PlaybackItem item) {
            if (!current(item)) return;
            session.end();
            engine.setPlayWhenReady(false);
            // Keep the prepared neighbor until auto-advance or a lifecycle cancellation.
            publish();
        }
    };
}
