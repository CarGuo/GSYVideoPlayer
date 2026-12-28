package com.shuyu.gsyvideoplayer;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.Set;

/** 15.0.0 之后。只读状态，时间单位为毫秒，不包含地址或请求头。 */
public final class PlaybackSnapshot {
    public enum Wait { NONE, PREPARE, BUFFER, SEEK }
    public enum Phase { PREPARING, READY, ENDED, ERROR, STOPPED }
    public enum Suppression { PRELOAD, HOST, AUDIO_FOCUS, AD }

    public static final long UNKNOWN = -1;
    /** 已提交的内核事件序号，跨本会话的重试单调递增。 */
    public final long eventSeq;
    public final Phase phase;
    public final Set<Suppression> suppressions;
    /** 下列值为播放器所属线程最近一次采样。尚未采样时使用 UNKNOWN 或 null。 */
    public final long sampledAtElapsedMs;
    public final long positionMs;
    public final long durationMs;
    @Nullable public final Boolean actualPlaying;
    public final int bufferedPercent;

    public final long sessionId;
    /** 17.0.0. 同一条目重试、重播或内部更换解码器时递增，切换条目时从 1 开始。 */
    public final int attemptId;
    public final int outputId;
    public final boolean playRequested;
    public final boolean preparing;
    public final boolean buffering;
    public final boolean seeking;
    /** 16.0.0：当前播放轮次与定位序号。未发起定位时 seekId 为 0。 */
    public final long playRound;
    public final long seekId;
    public final long seekTarget;
    public final float speed;
    public final int errorWhat;
    public final int errorExtra;
    public final Wait waitingFor;
    /** 准备、缓冲与定位的累计等待时间，暂停期间不累加。 */
    public final long totalWaitingMs;
    /** 本次播放是否观测到硬件视频解码器，未知或仅观测到软件解码器时为 false。 */
    public final boolean hardwareDecoderObserved;

    PlaybackSnapshot(SessionState session, long sampleTime, long position, long duration,
                     boolean playing, int buffered) {
        eventSeq = session.eventSeq;
        phase = session.isStopped() ? Phase.STOPPED
            : session.ended ? Phase.ENDED
            : session.errorPending || session.errorWhat != 0 ? Phase.ERROR
            : session.preparing ? Phase.PREPARING : Phase.READY;
        suppressions = Collections.unmodifiableSet(session.suppressions.clone());
        sampledAtElapsedMs = sampleTime;
        positionMs = sampleTime < 0 || position < 0 ? UNKNOWN : position;
        durationMs = sampleTime < 0 || duration <= 0 ? UNKNOWN : duration;
        actualPlaying = sampleTime < 0 ? null : playing;
        bufferedPercent = sampleTime < 0 || buffered < 0 || buffered > 100 ? -1 : buffered;
        sessionId = session.id;
        attemptId = session.attempt;
        outputId = session.output;
        playRequested = session.playRequested;
        preparing = session.preparing;
        buffering = session.buffering;
        seeking = session.seeking;
        playRound = session.playRound;
        seekId = session.seekId;
        seekTarget = session.seekTarget;
        speed = session.speed;
        errorWhat = session.errorWhat;
        errorExtra = session.errorExtra;
        waitingFor = session.waitingFor();
        totalWaitingMs = session.totalWaitingMs();
        hardwareDecoderObserved = session.hardwareDecoderObserved;
    }
}
