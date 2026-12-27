package com.shuyu.gsyvideoplayer.cast.dlna;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.shuyu.gsyvideoplayer.cast.CastMediaInfo;
import com.shuyu.gsyvideoplayer.cast.CastSession;
import com.shuyu.gsyvideoplayer.cast.CastState;
import com.shuyu.gsyvideoplayer.cast.SessionListener;

import org.jupnp.android.AndroidUpnpService;
import org.jupnp.model.meta.RemoteDevice;
import org.jupnp.support.model.PositionInfo;
import org.jupnp.support.model.TransportInfo;
import org.jupnp.support.model.TransportState;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * DLNA session. jUPnP runs SOAP asynchronously. All transitions and submissions are
 * serialized under the session lock. Listener calls are always outside that lock on main.
 */
public class JupnpDlnaSession implements CastSession {
    interface Actions {
        void load(CastMediaInfo media, Consumer<Boolean> done);
        void play(Consumer<Boolean> done);
        void pause(Consumer<Boolean> done);
        void stop(Consumer<Boolean> done);
        void seek(long positionMs, Consumer<Boolean> done);
        void volume(long percent, Consumer<Boolean> done);
        void position(Consumer<PositionInfo> done);
        void transport(Consumer<TransportInfo> done);
    }

    private static final long TIMEOUT_MS = 10_000L;
    private static final long STARTUP_MS = 30_000L;
    private static final int WARNING_THRESHOLD = 5;

    private final Actions actions;
    private final ScheduledExecutorService timer;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<SessionListener> listeners = new CopyOnWriteArrayList<>();

    private volatile CastState state = CastState.IDLE;
    private volatile long positionMs;
    private volatile long durationMs;
    private volatile boolean released;
    private volatile long mediaGeneration;
    private volatile long pollGeneration;
    private PollRound currentRound;
    private ScheduledFuture<?> pollingTask;
    private ScheduledFuture<?> pollTimeout;
    private long loadingSince;
    private boolean startupPending;
    private int transportFailures;

    // 16.0.0: jUPnP execute() returns before the receiver has applied the action. Serializing
    // calls to execute() alone still lets a late Play overwrite a more recent Pause on the TV.
    private enum Command { LOAD, PLAY, PAUSE, STOP, SEEK, VOLUME }
    private long commandId;
    private ScheduledFuture<?> commandTimeout;
    private CastMediaInfo nextMedia;
    private CastMediaInfo unconfirmedMedia;
    private Command nextTransport;
    private long nextSeek = -1;
    private long nextVolume = -1;
    private boolean awaitingUri;
    private boolean awaitingPlay;
    private boolean tracking;

    public JupnpDlnaSession(AndroidUpnpService service, RemoteDevice device) {
        this(new JupnpActions(service, device), new ScheduledThreadPoolExecutor(1));
    }

    JupnpDlnaSession(Actions actions, ScheduledThreadPoolExecutor timer) {
        this.actions = actions;
        timer.setRemoveOnCancelPolicy(true);
        this.timer = timer;
    }

    @Override public void setMediaItem(CastMediaInfo media) { setMediaItem(media, true); }

    @Override public synchronized void setMediaItem(CastMediaInfo media, boolean playWhenReady) {
        if (released) return;
        resetMedia();
        nextMedia = unconfirmedMedia = media;
        awaitingUri = awaitingPlay = true;
        // 17.0.0. A paused handoff must never submit a Play before Pause.
        nextTransport = playWhenReady ? Command.PLAY : null;
        if (media.getStartPositionMs() > 0) nextSeek = media.getStartPositionMs();
        positionMs = 0;
        durationMs = media.getDurationMs();
        setState(CastState.LOADING);
        drain();
    }

    @Override public synchronized void play() {
        if (released) return;
        // A rejected SetAVTransportURI can leave the previous title loaded on the TV.
        // A retry must establish the intended URI before sending a bare Play.
        if (!awaitingUri && unconfirmedMedia != null) {
            setMediaItem(unconfirmedMedia);
            return;
        }
        stopPolling();
        nextTransport = Command.PLAY;
        drain();
    }

    @Override public synchronized void pause() {
        if (released || (!awaitingUri && unconfirmedMedia != null)) return;
        stopPolling();
        // Before URI acknowledgement the renderer has not been told to play yet.
        nextTransport = awaitingUri ? null : Command.PAUSE;
        drain();
    }

    @Override public synchronized void seekTo(long positionMs) {
        if (released) return;
        stopPolling();
        nextSeek = Math.max(0L, positionMs);
        drain();
    }

    @Override public synchronized void stop() {
        if (released) return;
        resetMedia();
        nextTransport = Command.STOP;
        drain();
    }

    @Override public synchronized void setVolume(float volume) {
        if (released) return;
        nextVolume = Math.max(0, Math.min(100, Math.round(volume * 100f)));
        drain();
    }

    private void resetMedia() {
        ++mediaGeneration;
        stopPolling();
        transportFailures = 0;
        startupPending = awaitingUri = awaitingPlay = tracking = false;
        nextMedia = unconfirmedMedia = null;
        nextTransport = null;
        nextSeek = nextVolume = -1;
    }

    // One outstanding write. Superseding a media item retires follow-ups immediately, but
    // waits for the previous write (or its deadline) before issuing the next URI / Stop.
    private void drain() {
        if (released || commandTimeout != null) return;
        final Command command;
        final CastMediaInfo media = nextMedia;
        final long seek = nextSeek;
        final long volume = nextVolume;
        if (media != null) {
            command = Command.LOAD;
            nextMedia = null;
        } else if (nextTransport != null) {
            command = nextTransport;
            nextTransport = null;
            if (command == Command.PLAY && (state == CastState.STOPPED || state == CastState.ERROR)) {
                setState(CastState.LOADING);
            }
        } else if (seek >= 0 && !awaitingPlay) {
            command = Command.SEEK;
            nextSeek = -1;
        } else if (volume >= 0) {
            command = Command.VOLUME;
            nextVolume = -1;
        } else {
            if (tracking && pollingTask == null && currentRound == null) schedulePoll(0);
            return;
        }

        final long id = ++commandId;
        final long generation = mediaGeneration;
        Consumer<Boolean> done = ok -> finish(id, generation, command, ok);
        commandTimeout = timer.schedule(() -> done.accept(false), TIMEOUT_MS, TimeUnit.MILLISECONDS);
        try {
            switch (command) {
                case LOAD: actions.load(media, done); break;
                case PLAY: actions.play(done); break;
                case PAUSE: actions.pause(done); break;
                case STOP: actions.stop(done); break;
                case SEEK: actions.seek(seek, done); break;
                case VOLUME: actions.volume(volume, done); break;
            }
        } catch (RuntimeException failure) {
            done.accept(false);
        }
    }

    private synchronized void finish(long id, long generation, Command command, boolean success) {
        if (released || commandId != id || commandTimeout == null) return;
        commandTimeout.cancel(false);
        commandTimeout = null;
        if (generation == mediaGeneration) {
            if (!success) dispatchError(new IllegalStateException("DLNA " + command + " failed"));
            switch (command) {
                case LOAD:
                    awaitingUri = false;
                    if (!success) {
                        nextTransport = null;
                        nextSeek = -1;
                        setState(CastState.ERROR);
                    } else {
                        unconfirmedMedia = null;
                        if (nextTransport == null) setState(CastState.PAUSED);
                    }
                    break;
                case PLAY:
                    if (success) awaitingPlay = false;
                    startupPending = state == CastState.LOADING;
                    loadingSince = SystemClock.elapsedRealtime();
                    tracking = true;
                    break;
                case STOP:
                    // An unanswered or rejected Stop does not prove the receiver has stopped.
                    tracking = !success;
                    if (success && nextTransport == null) setState(CastState.STOPPED);
                    break;
                default:
                    break;
            }
        }
        drain();
    }

    @Override public CastState getState() { return state; }
    @Override public long getPositionMs() { return positionMs; }
    @Override public long getDurationMs() { return durationMs; }

    @Override public synchronized void addListener(SessionListener listener) {
        if (!released && listener != null) listeners.addIfAbsent(listener);
    }

    @Override public void removeListener(SessionListener listener) {
        listeners.remove(listener);
    }

    @Override public synchronized void release() {
        if (released) return;
        released = true;
        resetMedia();
        if (commandTimeout != null) commandTimeout.cancel(false);
        commandTimeout = null;
        mainHandler.removeCallbacksAndMessages(null);
        timer.shutdownNow();
        listeners.clear();
    }

    private void schedulePoll(long delayMs) {
        final long generation = pollGeneration;
        pollingTask = timer.schedule(() -> pollOnce(generation), delayMs, TimeUnit.MILLISECONDS);
    }

    private void stopPolling() {
        ++pollGeneration;
        currentRound = null;
        if (pollTimeout != null) pollTimeout.cancel(false);
        pollTimeout = null;
        if (pollingTask != null) pollingTask.cancel(false);
        pollingTask = null;
    }

    private synchronized void pollOnce(long generation) {
        if (released || generation != pollGeneration || currentRound != null) return;
        pollingTask = null;
        final PollRound round = new PollRound();
        currentRound = round;
        pollTimeout = timer.schedule(() -> {
            complete(round, true, null, null);
            complete(round, false, null, null);
        }, TIMEOUT_MS, TimeUnit.MILLISECONDS);
        try {
            actions.position(info -> complete(round, true, info, null));
        } catch (RuntimeException failure) {
            complete(round, true, null, null);
        }
        try {
            actions.transport(info -> complete(round, false, null, info));
        } catch (RuntimeException failure) {
            complete(round, false, null, null);
        }
    }

    private synchronized void complete(PollRound round, boolean position,
                                       PositionInfo info, TransportInfo transport) {
        if (released || round != currentRound || !round.accept(position)) return;
        try {
            if (position && info != null && info.getRelTime() != null
                    && !"NOT_IMPLEMENTED".equals(info.getRelTime())) {
                long elapsed = info.getTrackElapsedSeconds() * 1000L;
                long duration = info.getTrackDurationSeconds() * 1000L;
                if (elapsed >= 0) {
                    positionMs = elapsed;
                    if (duration > 0) durationMs = duration;
                    final long total = durationMs;
                    final long generation = pollGeneration;
                    dispatch(listener -> {
                        if (generation == pollGeneration) listener.onPositionChanged(elapsed, total);
                    });
                }
            } else if (!position && transport != null) {
                TransportState remote = transport.getCurrentTransportState();
                if (mapState(remote) != null) {
                    round.transportAvailable = true;
                    CastState result = resolvePolledState(state, remote);
                    // 17.0.0. STOPPED/TRANSITIONING before the first frame can be
                    // transient. Serialize an actual Stop and wait for its acknowledgement.
                    if (startupPending) {
                        if (result == CastState.PLAYING || result == CastState.PAUSED) {
                            startupPending = false;
                        } else if (SystemClock.elapsedRealtime() - loadingSince >= STARTUP_MS) {
                            stop();
                            dispatchError(new java.util.concurrent.TimeoutException("DLNA startup timed out"));
                            return;
                        } else if (result == CastState.STOPPED) {
                            result = state;
                        }
                    }
                    if (result == CastState.PLAYING) awaitingPlay = false;
                    setState(result);
                }
            }
        } catch (RuntimeException malformedResponse) {
            // A malformed leg is unavailable. Never replace a valid last value with a default.
        }
        if (!round.finished()) return;
        pollTimeout.cancel(false);
        pollTimeout = null;
        currentRound = null;
        // 16.0.0: GetPositionInfo is optional. Only transport health drives backoff.
        // Missing telemetry, even both legs, cannot establish that a renderer is silent.
        transportFailures = round.transportAvailable ? 0 : transportFailures + 1;
        if (transportFailures == WARNING_THRESHOLD) {
            dispatchError(new IllegalStateException("DLNA transport unavailable"));
        }
        if (!awaitingPlay && nextSeek >= 0) {
            // A transport observation can confirm Play after its reply timed out.
            drain();
            return;
        }
        long delay = 1000L << Math.min(5, Math.max(0, transportFailures - 1));
        schedulePoll(Math.min(delay, 30_000L));
    }

    /** 13.2.1: ignore a renderer's transient STOPPED between URI acknowledgement and playback. */
    static CastState resolvePolledState(CastState currentState, TransportState remoteState) {
        CastState mapped = mapState(remoteState);
        if (mapped == null || (mapped == CastState.STOPPED && currentState == CastState.LOADING)) {
            return currentState;
        }
        return mapped;
    }

    private static CastState mapState(TransportState state) {
        if (state == null) return null;
        switch (state) {
            case PLAYING: return CastState.PLAYING;
            case PAUSED_PLAYBACK:
            case PAUSED_RECORDING: return CastState.PAUSED;
            case TRANSITIONING: return CastState.BUFFERING;
            case STOPPED:
            case NO_MEDIA_PRESENT: return CastState.STOPPED;
            default: return null;
        }
    }

    private void setState(CastState next) {
        if (state == next) return;
        state = next;
        final long generation = pollGeneration;
        dispatch(listener -> {
            if (next != CastState.STOPPED || generation == pollGeneration && state == next) {
                listener.onStateChanged(next);
            }
        });
    }

    private void dispatchError(Throwable error) {
        dispatch(listener -> listener.onError(error));
    }

    private void dispatch(Consumer<SessionListener> event) {
        final long generation = mediaGeneration;
        mainHandler.post(() -> {
            for (SessionListener listener : listeners) {
                if (released || generation != mediaGeneration) return;
                try {
                    event.accept(listener);
                } catch (RuntimeException ignored) {
                    // Isolate clients so a faulty listener cannot starve the rest.
                }
            }
        });
    }
}
