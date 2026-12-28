package com.shuyu.gsyvideoplayer.core.engine;

import android.content.Context;
import com.shuyu.gsyvideoplayer.core.ReleaseCompletion;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import com.shuyu.gsyvideoplayer.core.TrackSelection;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 17.0.0. Thread and resource boundary for asynchronous Android decoders.
 * The controller owns policy. Only the current attempt may forward events, and only
 * its decoder thread touches the native player. Getters read nonblocking snapshots.
 */
public abstract class NativePlaybackEngine implements PlaybackEngine, TrackSelection, PlaybackMetrics,
        ReleaseCompletion, PlaybackEngine.SeekRecovery, PlaybackEngine.OutputFence {
    private static final ExecutorService SOURCES = Executors.newFixedThreadPool(3,
        work -> new Thread(work, "GSY source resolver"));
    private static final AtomicLong IDS = new AtomicLong();
    // 17.0.0. Match Media3's upper bound for a blocked vendor window detach.
    private static final long OUTPUT_DETACH_TIMEOUT_MS = 2_000L;
    private final Context app;
    private final PlaybackSourceResolver resolver;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread;
    private final Handler decoder;
    private volatile Attempt current;
    private volatile Output output = new Output(null);
    private final Object bindingLock = new Object();
    private Attempt producer;
    private Surface attaching;
    private volatile float speed = 1;
    private volatile Gain gain = new Gain(false, 1, 1);
    private Listener listener;
    private volatile boolean externalSeekDeadline;
    private boolean released;
    private volatile boolean disposalFailed;
    private boolean drained;
    private final java.util.List<ReleaseCompletion.Callback> completion = new java.util.ArrayList<>();

    @Override public final void whenReleased(ReleaseCompletion.Callback callback) {
        checkMain();
        if (drained) callback.onReleased(!disposalFailed);
        else completion.add(callback);
    }

    private void drained() {
        drained = true;
        for (ReleaseCompletion.Callback callback : completion) callback.onReleased(!disposalFailed);
        completion.clear();
    }

    protected final Looper decoderLooper() { return decoder.getLooper(); }
    protected final void notifyDecoderRetry(PlaybackItem item) {
        checkMain();
        if (!released && listener != null) listener.onDecoderRetry(item);
    }
    protected final boolean onCurrentDriver(DriverUpdate action) {
        Attempt attempt = current;
        return attempt != null && decoder.post(() -> attempt.run(() -> {
            if (attempt.driver != null) action.apply(attempt.driver);
        }));
    }

    protected NativePlaybackEngine(Context context, PlaybackSourceResolver resolver) {
        this(context, resolver, null);
    }

    /** 17.0.0. Respect a plug-in's required Looper. The caller owns an injected Looper. */
    protected NativePlaybackEngine(Context context, PlaybackSourceResolver resolver, Looper owner) {
        if (resolver == null) throw new IllegalArgumentException("Missing source resolver");
        this.resolver = resolver;
        app = context.getApplicationContext();
        thread = owner == null ? new HandlerThread("GSY " + getClass().getSimpleName()) : null;
        if (thread != null) thread.start();
        decoder = new Handler(thread != null ? thread.getLooper() : owner);
    }

    // 17.0.0. Capture per-request dependencies on main. The resolver and driver
    // always share one attempt, even when a slow resolver finishes after a retry.
    protected PlaybackSourceResolver resolverFor(PlaybackItem item) { return resolver; }
    protected Driver createDriver(PlaybackSourceResolver owner) { return createDriver(); }
    protected Driver createDriver() { throw new UnsupportedOperationException("No driver"); }

    /** Apply a decoder setting only to the selected attempt, never to a later retry. */
    protected interface DriverUpdate { void apply(Driver driver); }
    protected final String selectedVideoDecoder() {
        Attempt active = current;
        return active == null ? "" : active.videoDecoder;
    }

    @Override public final int getBufferedPercentage() {
        Attempt a = current;
        return a != null ? a.buffered : -1;
    }
    @Override public final float getAppliedPlaybackSpeed() {
        Attempt a = current;
        return a == null ? Float.NaN : a.appliedSpeed;
    }
    @Override public final long getNetSpeed() {
        Attempt a = current;
        return a != null && SystemClock.elapsedRealtime() - a.transferMs < 2000 ? a.bytesPerSecond : 0L;
    }
    @Override public final int getVideoSarNum() {
        Attempt a = current;
        return a != null ? a.sarNum : 1;
    }
    @Override public final int getVideoSarDen() {
        Attempt a = current;
        return a != null ? a.sarDen : 1;
    }
    @Override public final boolean isCacheFile() {
        Attempt a = current;
        return a != null && a.cacheHit;
    }

    /** One driver instance per selection, including a retry of the same PlaybackItem. */
    protected interface Driver {
        void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source, Events events)
            throws IOException;
        void surface(Surface surface);
        /** Platform MediaPlayer cannot safely change its output during prepareAsync. */
        default boolean bindBeforePrepare() { return true; }
        /** Some platform decoders restart at the previous sync frame after replacing a surface. */
        default boolean bindWhilePreparing() { return false; }
        default boolean anchorVideoHandoff() { return false; }
        void volume(float left, float right);
        // 17.0.0. Drivers with a user-controlled mixer must retain the mute bit separately.
        default void outputGain(boolean muted, float left, float right) {
            volume(muted ? 0 : left, muted ? 0 : right);
        }
        void speed(float speed);
        void start();
        void pause();
        void seek(long ms);
        long position();
        long duration();
        /** Called on the decoder Looper for backends without telemetry callbacks. */
        default void sampleMetrics(Events events, long duration) {}
        boolean playing();
        void tracks(TrackList result);
        void selectTrack(int index);
        default void automatic(int type) { throw new UnsupportedOperationException(); }
        void release();
    }

    protected interface Events {
        /** Recheck before starting asynchronous I/O after a potentially blocking native call. */
        boolean active();
        void ready();
        void ended();
        void firstFrame();
        default void videoDecoder(String name) {}
        default void cacheHit(boolean value) {}
        void audioReady();
        void buffering(boolean value);
        void buffered(int percent);
        default void appliedSpeed(float value) {}
        void transferRate(long bytesPerSecond);
        void aspectRatio(int num, int den);
        void videoSize(int width, int height);
        void seekComplete();
        default void seekRejected(Throwable reason) {}
        default boolean standby() { return false; }
        void positionChanged();
        void speedRejected(Throwable reason);
        void notSeekable();
        void tracksChanged();
        void error(Throwable error);
    }

    /** Native track indexes have meaning only within their original decoder. */
    protected static final class TrackList {
        private final String prefix;
        private final List<Track> tracks = new ArrayList<>();
        private final List<Integer> indexes = new ArrayList<>();
        private TrackList(long id) { prefix = id + "/"; }
        public void add(int index, int type, String language, String label, boolean selected, boolean supported) {
            String lang = language == null ? "" : language;
            tracks.add(new Track(prefix + type + "/" + index, type,
                label == null || label.isEmpty() ? lang : label, lang, selected, supported));
            indexes.add(index);
        }
    }

    private static final class Output {
        final Surface surface;
        Output(Surface surface) { this.surface = surface; }
    }

    private static final class Gain {
        final boolean muted;
        final float left, right;
        Gain(boolean muted, float left, float right) {
            this.muted = muted;
            this.left = left;
            this.right = right;
        }
    }

    private static void checkMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Playback commands must run on the main thread");
        }
    }

    @Override public final void setListener(Listener value) {
        checkMain();
        if (released) return;
        listener = value;
        externalSeekDeadline = value != null && value.handlesSeekTimeout();
    }

    @Override public final void select(PlaybackItem item, int index, boolean playWhenReady) {
        select(item, index, playWhenReady, false);
    }

    @Override public final void selectStandby(PlaybackItem item, int index) {
        select(item, index, false, true);
    }

    private Attempt select(PlaybackItem item, int index, boolean playWhenReady, boolean standby) {
        checkMain();
        if (released) return null;
        if (item == null || index < 0) throw new IllegalArgumentException("Invalid selection");
        stop();
        PlaybackSourceResolver owner;
        try {
            owner = resolverFor(item);
            if (owner == null) throw new IllegalStateException("Missing source resolver");
        } catch (RuntimeException | LinkageError failure) {
            if (listener != null) listener.onError(item, failure, false);
            return null;
        }
        Attempt next = new Attempt(item, index, playWhenReady, owner, standby);
        current = next;
        next.resolution = SOURCES.submit(next::resolve);
        return next;
    }

    @Override public final void stop() {
        checkMain();
        Attempt old = current;
        if (old == null) return;
        current = null;
        old.resolution.cancel(true);
        if (!decoder.post(old::dispose)) disposalFailed = true;
    }

    @Override public final void release() {
        checkMain();
        if (released) return;
        released = true;
        listener = null;
        stop();
        output = new Output(null);
        if (!decoder.post(() -> {
            if (thread != null) thread.quitSafely();
            main.post(this::drained);
        })) {
            disposalFailed = true;
            main.post(this::drained);
        }
    }

    @Override public final void setSurface(Surface value) {
        checkMain();
        if (released || output.surface == value) return;
        if (value != null && !value.isValid()) throw new IllegalArgumentException("Invalid surface");
        output = new Output(value);
        Attempt a = current;
        if (a == null) return;
        // 17.0.0. SurfaceTexture can be destroyed as soon as this callback returns.
        // Main-looper decoders must stop writing to that queue before it is abandoned.
        if (decoder.getLooper() == Looper.myLooper()) a.run(a::bindOutput);
        else a.post(a::bindOutput);
    }

    @Override public final void awaitOutputDetached(Surface previous) {
        checkMain();
        if (previous != null && output.surface == previous) output = new Output(null);
        // 17.0.0. The outgoing driver may already be retired, or still inside
        // setSurface. Do not wait for an unrelated source resolver or new owner.
        Attempt owner;
        synchronized (bindingLock) {
            owner = producer;
            if (previous == null || owner == null) return;
            Output bound = owner.bound;
            if (attaching != previous && (bound == null || bound.surface != previous)) return;
        }
        Runnable unbind = () -> {
            if (owner.driver == null || owner.bound == null || owner.bound.surface != previous) return;
            try {
                // A borrowed output must detach even while prepare is outstanding.
                if (owner.active() && owner.prepared) owner.bindOutput();
                else {
                    owner.driver.surface(null);
                    owner.bound = null;
                    owner.notifyDetached();
                }
            } catch (RuntimeException | LinkageError failure) { owner.fail(failure); }
        };
        if (decoder.getLooper() == Looper.myLooper()) {
            unbind.run();
            return;
        }
        CountDownLatch done = new CountDownLatch(1);
        if (!decoder.postAtFrontOfQueue(() -> {
            try { unbind.run(); } finally { done.countDown(); }
        })) {
            if (owner.active()) failOutput(owner, new DecoderUnavailableException());
            return;
        }
        try {
            if (!done.await(OUTPUT_DETACH_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                failOutput(owner, new TimeoutException("Decoder output detach timed out"));
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            failOutput(owner, interrupted);
        }
    }

    private void failOutput(Attempt owner, Throwable failure) {
        // Never let a hung vendor call silently transfer ownership to another decoder.
        disposalFailed = true;
        if (!owner.active()) return;
        stop();
        if (listener != null) listener.onError(owner.item, failure, false);
    }

    @Override public final void whenOutputDetached(Surface previous, Runnable onDetached) {
        checkMain();
        if (released) {
            whenReleased(ok -> onDetached.run());
            return;
        }
        // Queue behind the detach or stop. A platform decoder can defer a surface
        // change until prepared, so the queue barrier alone need not be sufficient.
        Attempt attempt = current;
        if (!decoder.post(() -> {
            Output attached = attempt == null ? null : attempt.bound;
            if (attached != null && previous != null && attached.surface == previous) {
                attempt.detached.add(onDetached);
            } else main.post(onDetached);
        })) main.post(onDetached);
    }

    @Override public final void setPlayWhenReady(boolean value) {
        checkMain();
        Attempt a = current;
        if (a != null) {
            a.requested = value;
            a.post(a::transport);
        }
    }

    @Override public final void seekTo(long ms) {
        checkMain();
        if (ms < 0) throw new IllegalArgumentException("Negative position");
        Attempt previous = current;
        if (previous == null) return;
        // 17.0.0. System, IJK and Ali acknowledge seeks without an ID. If a
        // timed-out request has still not settled, only a fresh decoder can
        // guarantee that its late callback cannot complete this new request.
        Attempt a = previous.seekExpired
            ? select(previous.item, previous.index, previous.requested, false) : previous;
        if (a == null) return;
        long request = ++a.latestSeek;
        a.post(() -> {
            a.handoffPosition = -1;
            a.pendingSeekId = request;
            a.pendingSeek = ms;
            // An internal handoff or earlier standalone request may own a clock.
            // The new user request gets its full budget, including while queued.
            if (a.seeking) {
                decoder.removeCallbacks(a.seekDeadline);
                if (!externalSeekDeadline) decoder.postDelayed(a.seekDeadline, DEFAULT_SEEK_TIMEOUT_MS);
            }
            a.issueSeek();
        });
        if (a != previous) notifyDecoderRetry(a.item);
    }

    @Override public final void onSeekTimeout() {
        checkMain();
        if (current != null) current.seekExpired = true;
    }

    @Override public final void setMuted(boolean value) {
        checkMain();
        setGain(new Gain(value, gain.left, gain.right));
    }

    @Override public final boolean supportsVolume() { return true; }
    @Override public final void setVolume(float left, float right) {
        checkMain();
        if (!(left >= 0 && left <= 1 && right >= 0 && right <= 1)) {
            throw new IllegalArgumentException("Volume must be between 0 and 1");
        }
        setGain(new Gain(gain.muted, left, right));
    }

    protected final void applyOutputGain(Driver driver) {
        Gain value = gain;
        driver.outputGain(value.muted, value.left, value.right);
    }

    private void setGain(Gain value) {
        if (released) return;
        gain = value;
        Attempt a = current;
        if (a != null) a.post(a::applyVolume);
    }

    @Override public boolean supportsSpeed() {
        Attempt a = current;
        return a == null || a.speedSupported;
    }

    @Override public final void setSpeed(float value) {
        checkMain();
        if (!(value > 0) || Float.isInfinite(value)) throw new IllegalArgumentException("Invalid speed");
        if (released) return;
        if (!supportsSpeed()) throw new UnsupportedOperationException("Speed unavailable for this source");
        speed = value;
        Attempt a = current;
        if (a != null) a.post(a::applySpeed);
    }

    @Override public final long getCurrentPosition() {
        Attempt a = current;
        return a == null ? 0 : a.position;
    }

    @Override public final long getDuration() {
        Attempt a = current;
        return a == null ? 0 : a.duration;
    }

    @Override public final boolean isPlaying() {
        Attempt a = current;
        return a != null && a.requested && a.playing;
    }

    @Override public final boolean isSeekable() {
        Attempt a = current;
        return a != null && !a.item.live && a.seekable && a.duration > 0;
    }

    @Override public final List<Track> tracks() {
        Attempt a = current;
        TrackList snapshot = a == null ? null : a.trackList;
        return snapshot == null ? Collections.emptyList() : Collections.unmodifiableList(snapshot.tracks);
    }

    @Override public final boolean select(String id) {
        checkMain();
        Attempt a = current;
        TrackList list = a == null ? null : a.trackList;
        if (list == null) return false;
        for (int i = 0; i < list.tracks.size(); i++) {
            Track track = list.tracks.get(i);
            if (!track.supported || !track.id.equals(id)) continue;
            int index = list.indexes.get(i);
            a.post(() -> a.switchTrack(index, 0));
            return true;
        }
        return false;
    }

    protected boolean supportsAuto(int type) { return false; }

    @Override public final boolean canAuto(int type) {
        checkMain();
        Attempt a = current;
        TrackList list = a == null ? null : a.trackList;
        if (list == null || !supportsAuto(type)) return false;
        for (Track t : list.tracks) {
            if (t.type == type && t.supported) return true;
        }
        return false;
    }

    @Override public final boolean auto(int type) {
        if (!canAuto(type)) return false;
        Attempt a = current;
        a.post(() -> a.switchTrack(-1, type));
        return true;
    }

    private interface Notice { void send(Listener target); }

    private static void closeSource(PlaybackSourceResolver.Source source) {
        try { source.close(); } catch (RuntimeException e) {
            Log.w("GSY", "Source release failed: " + e.getClass().getSimpleName());
        }
    }

    private final class Attempt implements Events {
        final long id = IDS.incrementAndGet();
        final PlaybackItem item;
        final int index;
        Future<?> resolution;
        volatile boolean requested, playing;
        volatile boolean seekable = true, speedSupported = true;
        volatile long position, duration;
        volatile float appliedSpeed = Float.NaN;
        volatile int buffered = -1, sarNum = 1, sarDen = 1;
        volatile long bytesPerSecond, transferMs;
        volatile boolean cacheHit;
        volatile String videoDecoder = "";

        @Override public void appliedSpeed(float value) {
            appliedSpeed = value > 0 && !Float.isInfinite(value) ? value : Float.NaN;
        }
        @Override public void videoDecoder(String name) { videoDecoder = name == null ? "" : name; }
        @Override public void cacheHit(boolean value) { cacheHit = value; }
        volatile TrackList trackList;
        volatile Output bound;
        private PlaybackSourceResolver.Source source;
        private Driver driver;
        private boolean prepared, readyDelivered, started, seeking, disposed, audioReady;
        private long pendingSeek = -1;
        private long latestSeek; // Main-thread request number.
        private boolean seekExpired; // Main-thread acknowledgement fence.
        private long pendingSeekId, issuedSeekId; // Decoder-thread request numbers.
        private long handoffPosition = -1;
        private boolean restoringOutput;
        private final Runnable tick = () -> run(this::sample);

        private final PlaybackSourceResolver owner;
        private final boolean standby;
        private final List<Runnable> detached = new ArrayList<>();
        private final Runnable seekDeadline = () -> run(this::expireSeek);

        private void expireSeek() {
            if (!seeking) return;
            long request = pendingSeek >= 0 ? pendingSeekId : issuedSeekId;
            boolean internal = restoringOutput && pendingSeek < 0;
            postSeekState(request, true, internal ? null :
                l -> l.onSeekRejected(item, new TimeoutException("Decoder seek timed out")));
        }

        // 17.0.0. The recovery fence belongs to the attempt, even when a standalone
        // engine has no listener or a window handoff needs no public seek event.
        private void postSeekState(long request, boolean expired, Notice notice) {
            main.post(() -> {
                if (current != this || request != latestSeek) return;
                seekExpired = expired;
                if (notice != null && listener != null) notice.send(listener);
            });
        }

        Attempt(PlaybackItem item, int index, boolean requested, PlaybackSourceResolver owner, boolean standby) {
            this.index = index;
            this.owner = owner;
            this.standby = standby;
            this.item = item;
            this.requested = requested;
        }

        @Override public boolean active() { return current == this; }
        @Override public boolean standby() { return standby; }

        private void notifyDetached() {
            for (Runnable done : detached) main.post(done);
            detached.clear();
        }

        void resolve() {
            try {
                PlaybackSourceResolver.Source result = owner.resolve(app, item);
                if (result == null) throw new FileNotFoundException("No playback source");
                if (!active()) {
                    closeSource(result);
                    return;
                }
                // 17.0.0. Even a custom resolver must not redirect an offline request
                // to a network URL or a loopback proxy that can contact the origin.
                if (item.offlineOnly && !result.url.startsWith("/")) {
                    String scheme = Uri.parse(result.url).getScheme();
                    if (!"file".equals(scheme) && !"android.resource".equals(scheme) && !"assets".equals(scheme)) {
                        closeSource(result);
                        throw new FileNotFoundException("Offline playback requires a local file or packaged resource");
                    }
                }
                // Queue handoff on main, serialized with stop and quit. A slow resolver
                // can finish after the owning decoder thread has already terminated.
                main.post(() -> {
                    if (!active()) SOURCES.execute(() -> closeSource(result));
                    else if (!decoder.post(() -> {
                        source = result;
                        cacheHit = result.cacheHit;
                        if (current != this) {
                            dispose();
                            return;
                        }
                        try {
                            // JNI setup and Surface attachment can block. A stop queued
                            // behind either operation must not launch a stale source.
                            driver = createDriver(owner);
                            if (active() && driver.bindBeforePrepare()) attach();
                            if (active()) driver.prepare(app, item, source, this);
                            else dispose();
                        } catch (Exception | LinkageError failure) {
                            fail(failure);
                        }
                    })) {
                        SOURCES.execute(() -> closeSource(result));
                        current = null;
                        disposalFailed = true;
                        if (listener != null) listener.onError(item,
                            new DecoderUnavailableException(), false);
                    }
                });
            } catch (Exception | LinkageError failure) {
                error(failure);
            }
        }

        void run(Runnable work) {
            if (current != this || disposed) return;
            try { work.run(); } catch (RuntimeException | LinkageError failure) { fail(failure); }
        }

        void post(Runnable work) {
            if (current == this) decoder.post(() -> run(work));
        }

        void emit(Notice event) {
            main.post(() -> {
                if (current == this && listener != null) event.send(listener);
            });
        }

        private void attach() {
            Output snapshot;
            synchronized (bindingLock) {
                snapshot = output;
                producer = this;
                attaching = snapshot.surface;
            }
            Surface s = snapshot.surface;
            if (s != null && !s.isValid()) s = null;
            // 17.0.0. MediaPlayer on some Android 13 devices rewinds video to a sync
            // frame when the decoder output changes. Sample before detaching, including
            // direct surface-to-surface swaps. Never seek live streams or undo a scrub.
            boolean anchor = prepared && driver.anchorVideoHandoff() && seekable && !item.live
                && duration > 0 && !seeking && pendingSeek < 0;
            if (anchor && bound != null && bound.surface != null) {
                handoffPosition = driver.position();
            }
            driver.surface(s);
            Output previous = bound;
            bound = snapshot;
            synchronized (bindingLock) { attaching = null; }
            if (previous != null && previous.surface != s) notifyDetached();
            if (s != null) {
                long at = handoffPosition;
                handoffPosition = -1;
                if (anchor && at > 0 && at < duration) {
                    restoringOutput = true;
                    pendingSeek = at;
                    issueSeek();
                }
            }
        }

        void bindOutput() {
            // Platform MediaPlayer has undefined side effects while preparing.
            if (driver != null && bound != output && (prepared || driver.bindWhilePreparing())) attach();
        }

        void applyVolume() {
            if (!prepared) return;
            applyOutputGain(driver);
        }

        void applySpeed() {
            if (!prepared || !speedSupported) return;
            try { driver.speed(speed); }
            catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException e) {
                driver.speed(1f);
                speedRejected(e);
            }
        }

        @Override public void speedRejected(Throwable reason) {
            // A decoder may only discover its rate limits after start. The rejection
            // belongs to this attempt, not to a later selection of the same URL.
            if (!speedSupported) return;
            speedSupported = false;
            main.post(() -> {
                if (current != this) return;
                speed = 1f;
                if (listener != null) listener.onSpeedRejected(item, reason);
            });
        }

        void transport() {
            if (!readyDelivered) return;
            boolean play = requested;
            if (play != started) {
                if (play) {
                    bindOutput();
                    applyVolume();
                    if (current != this || !requested) return;
                    driver.start();
                } else driver.pause();
                started = play;
            }
            sample();
        }

        void sample() {
            decoder.removeCallbacks(tick);
            position = Math.max(0, driver.position());
            duration = Math.max(0, driver.duration());
            playing = started && driver.playing();
            try {
                driver.sampleMetrics(this, duration);
            } catch (RuntimeException | LinkageError ignored) {
                // A vendor can disable a stats getter independently of playback.
                transferRate(0);
                buffered(-1);
            }
            if (started) decoder.postDelayed(tick, 200);
        }

        @Override public void ready() {
            post(() -> {
                if (prepared) return;
                prepared = true;
                bindOutput();
                applyVolume();
                applySpeed();
                sample();
                refreshTracks();
                issueSeek();
                main.post(() -> {
                    if (current != this) return;
                    if (listener != null) listener.onReady(item);
                    post(() -> {
                        readyDelivered = true;
                        transport();
                    });
                });
            });
        }

        @Override public void firstFrame() {
            Output rendered = bound;
            if (rendered == null || rendered.surface == null) return;
            emit(l -> {
                if (rendered == output && rendered.surface.isValid()) l.onFirstFrame(item);
            });
        }

        @Override public void audioReady() {
            post(() -> {
                if (audioReady) return;
                audioReady = true;
                emit(l -> l.onAudioReady(item));
            });
        }

        @Override public void videoSize(int width, int height) {
            if (width > 0 && height > 0) emit(l -> l.onVideoSizeChanged(item, width, height));
        }

        @Override public void buffered(int percent) {
            buffered = percent >= 0 && percent <= 100 ? percent : -1;
        }

        @Override public void transferRate(long value) {
            bytesPerSecond = Math.max(0, value);
            transferMs = SystemClock.elapsedRealtime();
        }

        @Override public void aspectRatio(int num, int den) {
            sarNum = num > 0 && den > 0 ? num : 1;
            sarDen = num > 0 && den > 0 ? den : 1;
        }

        @Override public void buffering(boolean value) { emit(l -> l.onBuffering(item, value)); }

        @Override public void ended() {
            post(() -> {
                decoder.removeCallbacks(seekDeadline);
                seeking = restoringOutput = false;
                pendingSeek = -1;
                requested = started = playing = false;
                decoder.removeCallbacks(tick);
                position = duration;
                emit(l -> l.onEnded(item));
            });
        }

        @Override public void seekRejected(Throwable reason) {
            post(() -> {
                if (seeking || pendingSeek >= 0) rejectSeek(reason);
            });
        }

        @Override public void notSeekable() {
            post(() -> {
                seekable = false;
                if (seeking || pendingSeek >= 0) rejectSeek(new IllegalStateException("Source is not seekable"));
            });
        }

        void issueSeek() {
            if (!prepared || seeking || pendingSeek < 0) return;
            long target = pendingSeek;
            issuedSeekId = pendingSeekId;
            pendingSeek = -1;
            try {
                if (!seekable || item.live || duration <= 0)
                    throw new IllegalStateException("Source is not seekable");
                seeking = true;
                // Only unmanaged requests and internal handoffs need a local clock.
                if (!externalSeekDeadline || restoringOutput)
                    decoder.postDelayed(seekDeadline, DEFAULT_SEEK_TIMEOUT_MS);
                driver.seek(target);
            } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException e) {
                rejectSeek(e);
            }
        }

        void rejectSeek(Throwable reason) {
            decoder.removeCallbacks(seekDeadline);
            seeking = false;
            boolean internal = restoringOutput;
            restoringOutput = false;
            if (pendingSeek >= 0 && prepared) issueSeek();
            else {
                if (pendingSeek >= 0) issuedSeekId = pendingSeekId;
                pendingSeek = -1;
                postSeekState(issuedSeekId, false, internal ? null : l -> l.onSeekRejected(item, reason));
            }
        }

        @Override public void positionChanged() {
            post(() -> { if (prepared && !seeking) sample(); });
        }

        @Override public void seekComplete() {
            post(() -> {
                if (!seeking) return;
                decoder.removeCallbacks(seekDeadline);
                seeking = false;
                sample();
                boolean internal = restoringOutput;
                restoringOutput = false;
                if (pendingSeek >= 0) issueSeek();
                else postSeekState(issuedSeekId, false, internal ? null : l -> l.onSeekComplete(item));
            });
        }

        @Override public void tracksChanged() { post(this::refreshTracks); }

        void switchTrack(int index, int autoType) {
            try {
                if (autoType == 0) driver.selectTrack(index);
                else driver.automatic(autoType);
            } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException rejected) {
                // The stream may have replaced its track list since selection.
            }
            refreshTracks();
        }

        void refreshTracks() {
            if (!prepared) return;
            TrackList list = new TrackList(id);
            try {
                driver.tracks(list);
            } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException unavailable) {
                list = new TrackList(id);
            }
            trackList = list;
            emit(l -> l.onTracksChanged(item));
        }

        @Override public void error(Throwable error) { post(() -> fail(error)); }

        void fail(Throwable error) {
            if (disposed) return;
            dispose();
            main.post(() -> {
                if (current != this) return;
                current = null;
                if (listener != null) listener.onError(item, error, false);
            });
        }

        void dispose() {
            if (disposed) return;
            disposed = true;
            decoder.removeCallbacks(seekDeadline);
            decoder.removeCallbacks(tick);
            try {
                if (driver != null) driver.release();
            } catch (RuntimeException | LinkageError e) {
                disposalFailed = true;
                Log.w("GSY", "Player release failed: " + e.getClass().getSimpleName());
            } finally {
                driver = null;
                bound = null;
                synchronized (bindingLock) {
                    if (producer == this) {
                        producer = null;
                        attaching = null;
                    }
                }
                notifyDetached();
                if (source != null) {
                    closeSource(source);
                    source = null;
                }
            }
        }
    }
}
