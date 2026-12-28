package com.shuyu.gsyvideoplayer;

import android.os.SystemClock;

import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 17.0.0. One transport state per source. The native controller runs it on main.
 * No decoder, View or callback is retained here. Only expose snapshots to observers.
 */
public final class SessionState {
    private static final AtomicLong NEXT_ID = new AtomicLong();
    final long id = NEXT_ID.incrementAndGet();
    private boolean prepared;
    private volatile boolean stopped;
    volatile int attempt = 1;
    volatile int output;
    boolean preparing = true;
    boolean buffering;
    boolean seeking;
    boolean playRequested = true;
    boolean hardwareDecoderObserved;
    volatile boolean errorPending;
    boolean ended;
    // 16.0.0：同一内核可重播或反复定位。目标毫秒值相同也属于不同请求。
    long playRound = 1;
    long seekId;
    long inFlightSeek;
    long eventSeq;
    final EnumSet<PlaybackSnapshot.Suppression> suppressions =
        EnumSet.noneOf(PlaybackSnapshot.Suppression.class);
    private long waitingSinceMs = SystemClock.elapsedRealtime();
    private long waitedMs;
    long seekTarget = -1;
    float speed;
    int errorWhat;
    int errorExtra;


    public SessionState() { speed = 1f; }

    public PlaybackSnapshot sample(long position, long duration, boolean playing, float rate) {
        return sample(position, duration, playing, rate, -1);
    }

    public PlaybackSnapshot sample(long position, long duration, boolean playing, float rate, int buffered) {
        speed = rate;
        return new PlaybackSnapshot(this, SystemClock.elapsedRealtime(), position, duration, playing, buffered);
    }
    public void observedHardwareDecoder() { hardwareDecoderObserved = true; }
    public void onOutputAttached() { output++; }
    public void onChange() { eventSeq++; }
    public long id() { return id; }
    public boolean isReady() { return prepared; }
    public boolean isEnded() { return ended; }
    public boolean isBuffering() { return buffering; }
    public boolean isRequested() { return playRequested; }
    public boolean isSeeking() { return seeking; }
    public boolean isStopped() { return stopped; }

    public boolean requestPlay(boolean value) {
        if (playRequested == value) return false;
        playRequested = value;
        updateWaitingTime();
        return true;
    }

    public boolean suppress(PlaybackSnapshot.Suppression cause, boolean blocked) {
        boolean changed = blocked ? suppressions.add(cause) : suppressions.remove(cause);
        if (changed) updateWaitingTime();
        return changed;
    }

    public boolean allowed() {
        return !stopped && playRequested && suppressions.isEmpty() && !ended && !errorPending;
    }

    public void prepared() {
        if (stopped || errorPending || ended) return;
        prepared = true;
        preparing = buffering = false;
        updateWaitingTime();
    }

    public void buffer(boolean value) {
        if (stopped || errorPending || ended) return;
        buffering = value;
        updateWaitingTime();
    }

    public void stop() {
        stopped = true;
        prepared = preparing = buffering = seeking = playRequested = false;
        inFlightSeek = 0;
        updateWaitingTime();
    }

    public void completeSeek() {
        seeking = false;
        inFlightSeek = 0;
        updateWaitingTime();
    }

    public void end() { finish(0, 0); }

    /** A replay owns a fresh decoder attempt but remains the same item's next round. */
    public SessionState replay() {
        SessionState next = retry();
        next.playRound++;
        return next;
    }

    /** 17.0.0. Retry the same round without resetting the attempt or event counter. */
    public SessionState retry() {
        SessionState next = new SessionState();
        next.playRound = playRound;
        next.attempt = attempt + 1;
        next.eventSeq = eventSeq;
        return next;
    }

    /** 17.0.0. Internal decoder replacement preserves the outstanding user intent. */
    public void retryDecoder() {
        attempt++;
        prepared = buffering = false;
        preparing = true;
        updateWaitingTime();
    }

    public void fail() { fail(-1, 0); }

    public void fail(int what, int extra) {
        errorPending = true;
        prepared = false;
        finish(what, extra);
    }

    // 重复的缓冲开始可以延后超时，但累计等待不能归零，也不计入暂停时间。
    void updateWaitingTime() {
        if (waitingFor() == PlaybackSnapshot.Wait.NONE) {
            if (waitingSinceMs >= 0) waitedMs += SystemClock.elapsedRealtime() - waitingSinceMs;
            waitingSinceMs = -1;
        } else if (waitingSinceMs < 0) {
            waitingSinceMs = SystemClock.elapsedRealtime();
        }
    }

    long totalWaitingMs() {
        return waitedMs + (waitingSinceMs < 0 ? 0 : SystemClock.elapsedRealtime() - waitingSinceMs);
    }

    void restartIfEnded() {
        if (ended) {
            playRound++;
            ended = false;
        }
    }

    public void requestSeek(long position) {
        restartIfEnded();
        seekId++;
        seekTarget = position;
        seeking = true;
        updateWaitingTime();
    }

    void finish(int what, int extra) {
        preparing = buffering = seeking = false;
        inFlightSeek = 0;
        errorWhat = what;
        errorExtra = extra;
        ended = what == 0 && extra == 0 && !errorPending;
        updateWaitingTime();
    }

    PlaybackSnapshot.Wait waitingFor() {
        if (!playRequested || !suppressions.isEmpty() || ended || errorPending) return PlaybackSnapshot.Wait.NONE;
        if (preparing) return PlaybackSnapshot.Wait.PREPARE;
        if (seeking) return PlaybackSnapshot.Wait.SEEK;
        if (buffering) return PlaybackSnapshot.Wait.BUFFER;
        return PlaybackSnapshot.Wait.NONE;
    }

}
