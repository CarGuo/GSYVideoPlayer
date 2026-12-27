package com.shuyu.gsyvideoplayer.cast;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 17.0.0. A main-thread routing policy for one controller, independent of its local engine.
 * A host opts in to discovery and chooses a device explicitly. Connecting never transfers
 * headers, local files or cached bytes. The receiver must be trusted with the entire URL.
 * A return to the phone waits for the receiver to confirm Stop, even across a queued Play.
 */
public final class CastRoute {
    public static PlaybackController.Extension extension(Context context, Supplier<CastProvider> factory) {
        Context app = context.getApplicationContext();
        return local -> {
            CastRoute route = new CastRoute(app, local, factory.get());
            PlaybackController.Subscription lease = local.install(CastRoute.class, route, route::close);
            route.localObserver = local.addObserver(route::onLocalState);
            return lease;
        };
    }

    /** Immutable and URL-free. A warning need not mean the remote player stopped. */
    public static final class State {
        public final List<CastDevice> devices;
        public final boolean discovering, discoveryReady, returning, seekable;
        public final CastDevice device;
        public final CastState transport;
        public final long positionMs, durationMs;
        public final Throwable error;

        private State(CastRoute route) {
            devices = route.devices;
            discovering = route.discovery != null;
            discoveryReady = route.discoveryReady;
            Attempt a = route.attempt;
            device = a == null ? null : a.device;
            transport = a == null ? CastState.IDLE : a.transport;
            returning = a != null && a.returning;
            positionMs = a == null ? 0 : a.position;
            durationMs = a == null ? 0 : a.duration;
            seekable = a != null && !a.item.live && durationMs > 0 && !returning
                    && (transport == CastState.PLAYING || transport == CastState.PAUSED);
            error = route.error;
        }
    }

    private final Context context;
    private final CastProvider provider;
    private final PlaybackController local;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Consumer<State>> listeners = new ArrayList<>();
    private PlaybackController.Subscription localObserver;
    private List<CastDevice> devices = Collections.emptyList();
    private CastProvider.DiscoveryListener discovery;
    private Attempt attempt;
    private Throwable error;
    private boolean closed, discoveryReady, releaseDiscovery;

    private CastRoute(Context context, PlaybackController local, CastProvider provider) {
        if (provider == null) throw new IllegalArgumentException("Missing cast provider");
        this.context = context;
        this.local = local;
        this.provider = provider;
    }

    public State state() { return new State(this); }

    public PlaybackController.Subscription addObserver(Consumer<State> listener) {
        checkOpen();
        listeners.add(listener);
        listener.accept(state());
        return () -> listeners.remove(listener);
    }

    private void publish() {
        if (closed) return;
        for (Consumer<State> listener : new ArrayList<>(listeners)) {
            if (listeners.contains(listener)) listener.accept(state());
        }
    }

    private void checkOpen() {
        if (closed || Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("A live cast route on the main thread is required");
        }
    }

    public void discover() {
        checkOpen();
        if (attempt != null) throw new IllegalStateException("Receiver is in use");
        stopDiscovery();
        error = null;
        discovery = new CastProvider.DiscoveryListener() {
            @Override public void onDeviceListChanged(List<CastDevice> found) {
                if (discovery != this || closed) return;
                discoveryReady = true;
                devices = Collections.unmodifiableList(new ArrayList<>(found));
                publish();
            }

            @Override public void onError(Throwable cause) {
                if (discovery != this || closed) return;
                error = cause;
                publish();
            }
        };
        try { provider.startDiscovery(context, discovery); }
        catch (RuntimeException failure) { discovery.onError(failure); }
        publish();
    }

    /** Keep the DLNA service bound throughout the active transfer. */
    public void stopDiscovery() {
        if (discovery == null) return;
        if (attempt != null) {
            releaseDiscovery = true;
            return;
        }
        releaseDiscovery = false;
        discovery = null;
        discoveryReady = false;
        devices = Collections.emptyList();
        provider.stopDiscovery();
        publish();
    }

    /** No HTTP credentials are implicitly shared with another device. */
    public static boolean canShare(PlaybackItem item) {
        if (item == null || !item.headers.isEmpty() || item.offlineOnly) return false;
        try {
            URI uri = new URI(item.url);
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    /** Use the currently discovered object, never a stale raw device copied from another provider. */
    public void connect(CastDevice device, String title) {
        checkOpen();
        if (attempt != null) throw new IllegalStateException("Receiver is in use");
        int index = devices.indexOf(device);
        if (index < 0) throw new IllegalArgumentException("Unknown receiver");
        PlaybackItem item = local.getCurrentItem();
        if (!canShare(item)) throw new IllegalArgumentException("Expected a public HTTP(S) item");
        error = null;
        Attempt next = new Attempt(devices.get(index), item, title);
        attempt = next;
        main.postDelayed(next.timeout, 15_000);
        try {
            CastSession pending = provider.connect(next.device, next);
            // Providers can complete synchronously or post the result to main.
            if (attempt == next && next.session == null) next.session = pending;
        } catch (RuntimeException failure) { next.onError(failure); }
        publish();
    }

    public void play() { remote().play(); }
    public void pause() { remote().pause(); }

    public void seekTo(long positionMs) {
        if (!state().seekable || positionMs < 0 || positionMs > attempt.duration) {
            throw new IllegalArgumentException("Position unavailable");
        }
        remote().seekTo(positionMs);
    }

    public void setVolume(float fraction) {
        if (!(fraction >= 0 && fraction <= 1)) throw new IllegalArgumentException("Invalid volume");
        remote().setVolume(fraction);
    }

    private CastSession remote() {
        checkOpen();
        if (attempt == null || !attempt.loaded || attempt.returning) {
            throw new IllegalStateException("No active cast session");
        }
        error = null;
        return attempt.session;
    }

    public void disconnect() {
        checkOpen();
        if (attempt != null) attempt.stop();
    }

    /** Deliberate escape when the renderer is unreachable. Local playback stays paused. */
    public void detach() {
        checkOpen();
        if (attempt != null) attempt.finish(false);
    }

    private void onLocalState(PlaybackController.State state) {
        Attempt active = attempt;
        if (active == null) return;
        // A second control surface must not open local audio before Stop is acknowledged.
        if (active.loaded && state.requested) {
            // 17.0.0. Keep a Play for the new episode behind the remote Stop barrier.
            if (state.selection != active.selection) active.pendingPlay = state.selection;
            local.pause();
        }
        if (attempt == active && (state.selection != active.selection || state.index < 0)) active.stop();
    }

    private void close() {
        closed = true;
        listeners.clear();
        if (localObserver != null) localObserver.close();
        if (attempt != null) attempt.stop();
        else stopDiscovery();
    }

    private final class Attempt implements CastProvider.ConnectCallback, SessionListener {
        final CastDevice device;
        final PlaybackItem item;
        final String title;
        final long selection = local.state().selection;
        final Runnable timeout = () -> onError(new TimeoutException("Receiver did not respond"));
        CastState transport = CastState.CONNECTING;
        CastSession session;
        boolean loaded, returning, resume;
        long position, duration;
        long pendingPlay = -1;

        Attempt(CastDevice device, PlaybackItem item, String title) {
            this.device = device;
            this.item = item;
            this.title = title;
        }

        boolean ownsSelection() {
            return !closed && !local.isReleased() && local.state().selection == selection
                    && local.getCurrentItem() == item;
        }

        @Override public void onConnected(CastSession receiver) {
            if (attempt != this || loaded) {
                if (receiver != session) receiver.release();
                return;
            }
            main.removeCallbacks(timeout);
            session = receiver;
            if (!ownsSelection()) { finish(false); return; }
            PlaybackController.State state = local.state();
            resume = state.requested;
            if (state.ready && !item.live) {
                position = state.ended ? 0 : Math.max(0, local.getCurrentPosition());
                duration = Math.max(0, local.getDuration());
            }
            local.pause();
            if (attempt != this) return;
            loaded = true;
            transport = CastState.LOADING;
            receiver.addListener(this);
            try {
                receiver.setMediaItem(new CastMediaInfo(item.url, title, item.mimeType, duration, position), resume);
            } catch (RuntimeException failure) {
                error = failure;
                finish(true);
                return;
            }
            publish();
        }

        @Override public void onStateChanged(CastState state) {
            if (attempt != this) return;
            transport = state;
            if (state == CastState.STOPPED) {
                // An unsolicited end must never restart the program on the phone.
                if (!returning) resume = false;
                finish(true);
            } else if (state == CastState.ERROR) {
                // A terminal load failure means Play was never submitted.
                if (error == null) error = new IllegalStateException("Receiver rejected media");
                finish(true);
            } else {
                if (!returning && (state == CastState.PLAYING || state == CastState.PAUSED)) {
                    resume = state == CastState.PLAYING;
                }
                publish();
            }
        }

        @Override public void onPositionChanged(long ms, long total) {
            if (attempt != this || returning) return;
            if (ms >= 0) position = ms;
            if (total > 0) duration = total;
            publish();
        }

        @Override public void onError(Throwable failure) {
            if (attempt != this) return;
            error = failure;
            if (!loaded || closed) {
                finish(false);
                return;
            }
            // A timeout or failed command cannot prove silence. Keep local paused and allow retry.
            main.removeCallbacks(timeout);
            returning = false;
            publish();
        }

        void stop() {
            if (returning) return;
            if (!loaded) { finish(false); return; }
            returning = true;
            error = null;
            // DLNA serializes Stop behind a possible in-flight write, each with a 10 s deadline.
            main.postDelayed(timeout, 22_000);
            try { session.stop(); }
            catch (RuntimeException failure) { onError(failure); }
            publish();
        }

        void finish(boolean restore) {
            if (attempt != this) return;
            main.removeCallbacks(timeout);
            attempt = null;
            if (session != null) {
                session.removeListener(this);
                session.release();
            }
            if (closed || releaseDiscovery) stopDiscovery();
            if (closed || attempt != null || local.isReleased()) return;
            if (restore && loaded && pendingPlay >= 0 && pendingPlay == local.state().selection
                    && local.getCurrentItem() != null && !local.state().stopped) {
                local.play();
            }
            if (restore && loaded && ownsSelection()) {
                if (!item.live && local.state().seekable) local.seekTo(position);
                if (resume && ownsSelection()) local.play();
            }
            publish();
        }
    }
}
