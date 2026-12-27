package com.shuyu.gsyvideoplayer.cast.dlna;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import com.shuyu.gsyvideoplayer.cast.CastMediaInfo;
import com.shuyu.gsyvideoplayer.cast.CastSession;
import com.shuyu.gsyvideoplayer.cast.CastState;
import com.shuyu.gsyvideoplayer.cast.SessionListener;

import org.jupnp.support.model.PositionInfo;
import org.jupnp.support.model.TransportInfo;
import org.jupnp.support.model.TransportState;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.Delayed;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** 16.0.0: control acknowledgement, callbacks and timeouts independently, without network sleeps. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class JupnpDlnaSessionTest {
    private static final class Renderer implements JupnpDlnaSession.Actions {
        final List<String> writes = new ArrayList<>();
        Consumer<Boolean> reply;
        Consumer<PositionInfo> position;
        Consumer<TransportInfo> transport;
        boolean rejectVolume;

        void record(String name, Consumer<Boolean> done) { writes.add(name); reply = done; }
        @Override public void load(CastMediaInfo media, Consumer<Boolean> done) { record(media.getTitle(), done); }
        @Override public void play(Consumer<Boolean> done) { record("play", done); }
        @Override public void pause(Consumer<Boolean> done) { record("pause", done); }
        @Override public void stop(Consumer<Boolean> done) { record("stop", done); }
        @Override public void seek(long ms, Consumer<Boolean> done) { record("seek " + ms, done); }
        @Override public void volume(long n, Consumer<Boolean> done) {
            if (rejectVolume) throw new IllegalArgumentException("Unsupported action");
            record("volume " + n, done);
        }
        @Override public void position(Consumer<PositionInfo> done) { position = done; }
        @Override public void transport(Consumer<TransportInfo> done) { transport = done; }
    }

    private static final class Task extends FutureTask<Void> implements ScheduledFuture<Void> {
        final long at;
        boolean running;
        @Override public void run() {
            running = true;
            try { super.run(); } finally { running = false; }
        }
        @Override public boolean cancel(boolean interrupt) {
            // A completed timeout cancels its own handle. Preserve exceptions from the job.
            return !running && super.cancel(interrupt);
        }
        Task(Runnable job, long at) { super(job, null); this.at = at; }
        @Override public long getDelay(TimeUnit unit) { return unit.convert(at, TimeUnit.MILLISECONDS); }
        @Override public int compareTo(Delayed other) { return Long.compare(at, ((Task) other).at); }
    }

    private static final class Clock extends ScheduledThreadPoolExecutor {
        long now;
        final PriorityQueue<Task> tasks = new PriorityQueue<>();
        Clock() { super(1); }
        @Override public ScheduledFuture<?> schedule(Runnable job, long delay, TimeUnit unit) {
            Task task = new Task(job, now + unit.toMillis(delay));
            tasks.add(task);
            return task;
        }
        long next() {
            while (!tasks.isEmpty() && tasks.peek().isCancelled()) tasks.remove();
            Task task = tasks.remove();
            long delay = task.at - now;
            now = task.at;
            task.run();
            try { task.get(); } catch (Exception failure) { throw new AssertionError(failure); }
            return delay;
        }
    }

    private final Clock timer = new Clock();
    private final Renderer tv = new Renderer();
    private JupnpDlnaSession session;
    private final List<CastState> states = new ArrayList<>();
    private int errors;
    private int positions;

    @Before public void create() {
        session = new JupnpDlnaSession(tv, timer);
        session.addListener(new SessionListener() {
            @Override public void onStateChanged(CastState state) { states.add(state); }
            @Override public void onPositionChanged(long ms, long duration) { positions++; }
            @Override public void onError(Throwable error) { errors++; }
        });
    }
    @After public void release() { session.release(); }

    private void load(String title, long seek) {
        session.setMediaItem(new CastMediaInfo("https://example.org/video", title, "video/mp4", 60_000, seek));
    }

    private void start() {
        load("A", 0);
        tv.reply.accept(true);
        tv.reply.accept(true);
        assertEquals(0, timer.next());
        tv.position.accept(null);
        tv.transport.accept(new TransportInfo(TransportState.PLAYING));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(CastState.PLAYING, session.getState());
    }

    // 17.0.0. Exercise the published interface against the DLNA command queue and cached readings.
    @Test public void acknowledgedTransportAndPositionReachOnlySubscribedListeners() {
        CastSession remote = session;
        List<String> seen = new ArrayList<>();
        SessionListener observer = new SessionListener() {
            @Override public void onStateChanged(CastState state) { seen.add(state.name()); }
            @Override public void onPositionChanged(long ms, long total) { seen.add(ms + "/" + total); }
            @Override public void onError(Throwable error) { seen.add("rejected"); }
        };
        remote.addListener(observer);
        remote.addListener(observer);
        remote.setMediaItem(new CastMediaInfo("https://example.org/video", "A", "video/mp4", 48000));
        assertEquals(CastState.LOADING, remote.getState());
        assertEquals(48000, remote.getDurationMs());
        tv.reply.accept(true);
        tv.reply.accept(true);
        assertEquals(0, timer.next());
        tv.position.accept(new PositionInfo(1, "00:01:00", "", "", "00:00:05", "00:00:05", 0, 0));
        tv.transport.accept(new TransportInfo(TransportState.PLAYING));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(5000, remote.getPositionMs());
        assertEquals(60000, remote.getDurationMs());
        assertEquals(Arrays.asList("LOADING", "5000/60000", "PLAYING"), seen);
        remote.setVolume(.51f);
        tv.reply.accept(false);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("LOADING", "5000/60000", "PLAYING", "rejected"), seen);
        remote.removeListener(observer);
        remote.pause();
        tv.reply.accept(true);
        remote.seekTo(12345);
        tv.reply.accept(true);
        remote.play();
        tv.reply.accept(true);
        remote.stop();
        tv.reply.accept(true);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(CastState.STOPPED, remote.getState());
        assertEquals(Arrays.asList("A", "play", "volume 51", "pause", "seek 12345", "play", "stop"), tv.writes);
        assertEquals(4, seen.size());
        assertTrue(states.contains(CastState.STOPPED));
        remote.release();
        remote.play();
        assertEquals(7, tv.writes.size());
        assertTrue(timer.isShutdown());
    }

    @Test public void pausedHandoffNeverSubmitsPlayAndRetainsInitialSeekUntilRemoteResume() {
        session.setMediaItem(new CastMediaInfo("https://example.org/video", "A", "video/mp4", 60_000, 4500), false);
        tv.reply.accept(true);
        assertEquals(CastState.PAUSED, session.getState());
        assertEquals(Arrays.asList("A"), tv.writes);
        session.play();
        tv.reply.accept(true);
        assertEquals(Arrays.asList("A", "play", "seek 4500"), tv.writes);
    }

    @Test public void pauseDuringUriAndLatestSeekOverrideInitialAutoplayAndPosition() {
        load("A", 5000);
        session.pause();
        session.seekTo(7000);
        tv.reply.accept(true);
        assertEquals(Arrays.asList("A"), tv.writes);
        assertEquals(CastState.PAUSED, session.getState());
        session.play();
        session.seekTo(9000);
        tv.reply.accept(true);
        assertEquals(Arrays.asList("A", "play", "seek 9000"), tv.writes);
    }

    @Test public void replacementRetiresOldPlayAndDuplicateAndTimedOutReplies() {
        load("A", 5000);
        tv.reply.accept(true);
        Consumer<Boolean> oldPlay = tv.reply;
        load("B", 0);
        assertEquals(Arrays.asList("A", "play"), tv.writes);
        assertEquals(10_000, timer.next());
        oldPlay.accept(true);
        oldPlay.accept(false);
        assertEquals(Arrays.asList("A", "play", "B"), tv.writes);
        Consumer<Boolean> newUri = tv.reply;
        newUri.accept(true);
        newUri.accept(false);
        assertEquals(Arrays.asList("A", "play", "B", "play"), tv.writes);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, errors);
        assertEquals(CastState.LOADING, session.getState());
    }

    @Test public void rejectedControlsDoNotEndPlaybackAndStopFailureResumesObservation() {
        start();
        session.play();
        tv.reply.accept(false);
        session.pause();
        tv.reply.accept(false);
        session.seekTo(17_000);
        tv.reply.accept(false);
        tv.rejectVolume = true;
        session.setVolume(.5f);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(4, errors);
        session.stop();
        tv.reply.accept(false);
        assertEquals(0, timer.next());
        tv.transport.accept(new TransportInfo(TransportState.PLAYING));
        tv.position.accept(null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(5, errors);
        assertEquals(CastState.PLAYING, session.getState());
        assertFalse(states.contains(CastState.ERROR));
        assertFalse(states.contains(CastState.STOPPED));
    }

    @Test public void missingPositionNeverTripsTransportBackoffAndStopRemainsObservable() {
        start();
        for (int i = 0; i < 8; i++) {
            assertEquals(1000, timer.next());
            tv.position.accept(null);
            tv.transport.accept(new TransportInfo(TransportState.PLAYING));
        }
        assertEquals(1000, timer.next());
        tv.transport.accept(new TransportInfo(TransportState.STOPPED));
        assertEquals(10_000, timer.next());
        tv.position.accept(new PositionInfo(1, "00:01:00", "", "", "00:00:05", "00:00:05", 0, 0));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, positions);
        assertEquals(0, errors);
        assertEquals(CastState.STOPPED, session.getState());
        assertTrue(states.contains(CastState.STOPPED));
    }

    @Test public void transportLossWarnsOnceWithoutClaimingAnEndAndRecovers() {
        start();
        for (int round = 0; round < 2; round++) {
            for (long interval : new long[]{1000, 1000, 2000, 4000, 8000, 16_000, 30_000}) {
                assertEquals(interval, timer.next());
                tv.position.accept(null);
                tv.transport.accept(null);
            }
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(round + 1, errors);
            assertEquals(CastState.PLAYING, session.getState());
            assertEquals(30_000, timer.next());
            tv.transport.accept(new TransportInfo(TransportState.PLAYING));
            tv.position.accept(null);
        }
    }

    @Test public void oldPollAndQueuedStopCannotUndoSeekOrRestart() {
        start();
        timer.next();
        Consumer<TransportInfo> old = tv.transport;
        session.seekTo(30_000);
        old.accept(new TransportInfo(TransportState.STOPPED));
        assertEquals(CastState.PLAYING, session.getState());
        tv.reply.accept(true);
        session.stop();
        tv.reply.accept(true);
        assertEquals(CastState.STOPPED, session.getState());
        session.play();
        tv.reply.accept(true);
        assertEquals(0, timer.next());
        tv.transport.accept(new TransportInfo(TransportState.PLAYING));
        tv.position.accept(null);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(CastState.PLAYING, session.getState());
        assertFalse(states.contains(CastState.STOPPED));
    }

    @Test public void retryAfterRejectedUriCannotPlayTheReceiversPreviousTitle() {
        load("A", 5000);
        tv.reply.accept(false);
        assertEquals(CastState.ERROR, session.getState());
        session.play();
        assertEquals(Arrays.asList("A", "A"), tv.writes);
        tv.reply.accept(true);
        assertEquals(Arrays.asList("A", "A", "play"), tv.writes);
        tv.reply.accept(true);
        assertEquals(Arrays.asList("A", "A", "play", "seek 5000"), tv.writes);
    }

    @Test public void actualPlaybackAfterLostPlayReplyRestoresLatestRequestedPosition() {
        load("A", 5000);
        tv.reply.accept(true);
        session.seekTo(7500);
        assertEquals(10_000, timer.next());
        assertEquals(0, timer.next());
        tv.position.accept(null);
        tv.transport.accept(new TransportInfo(TransportState.PLAYING));
        assertEquals(Arrays.asList("A", "play", "seek 7500"), tv.writes);
        tv.reply.accept(true);
        assertEquals(0, timer.next());
    }

    @Test public void startupDeadlineSubmitsStopButDoesNotInventSilence() {
        load("A", 0);
        tv.reply.accept(true);
        tv.reply.accept(true);
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(31));
        timer.next();
        tv.position.accept(null);
        tv.transport.accept(new TransportInfo(TransportState.STOPPED));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("A", "play", "stop"), tv.writes);
        assertEquals(1, errors);
        assertFalse(states.contains(CastState.STOPPED));
        tv.reply.accept(true);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(states.contains(CastState.STOPPED));
    }

    @Test public void releaseRetiresAllCallbacksAndPendingWrites() {
        load("A", 0);
        session.setVolume(.5f);
        session.release();
        tv.reply.accept(true);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(states.isEmpty());
        assertEquals(Arrays.asList("A"), tv.writes);
        assertTrue(timer.isShutdown());
    }
}
