package com.shuyu.gsyvideoplayer;

import android.os.SystemClock;

import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 15.0.0 之后。一个 prepare 对应一个会话。切换输出只换绑定，软解重建只换尝试。
 * 事件提交由 Manager 串行化，不持有 View 和外部回调。
 */
final class PlaybackSession {
    private static final AtomicLong NEXT_ID = new AtomicLong();

    final long id = NEXT_ID.incrementAndGet();
    final int generation;
    final Class<? extends IPlayerManager> playerClass;
    final Class<? extends ICacheManager> cacheClass;
    final List<VideoOptionModel> options;

    volatile BasePlayerManager.WithVolume.Target volume = new BasePlayerManager.WithVolume.Target();
    volatile int attempt = 1;
    volatile int output;
    boolean preparing = true;
    boolean buffering;
    boolean seeking;
    boolean playRequested = true;
    boolean awaitingViewStart;
    // Post-16.0.0. Explicit transport intent is separate from a View's automatic first start.
    boolean startWhenPrepared;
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
    Boolean soundTouch;
    int errorWhat;
    int errorExtra;

    PlaybackSession(int generation, GSYModel model, List<VideoOptionModel> options,
                    Class<? extends IPlayerManager> playerClass, Class<? extends ICacheManager> cacheClass) {
        this.generation = generation;
        this.options = copyOptions(options);
        this.playerClass = playerClass == null ? PlayerFactory.getManagerClass() : playerClass;
        this.cacheClass = cacheClass == null ? CacheFactory.getManagerClass() : cacheClass;
        model.setMediaCodecOptions(GSYVideoType.isMediaCodec(), GSYVideoType.isSmartMediaCodec());
        speed = model.getSpeed();
        soundTouch = model.getSoundTouch();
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

    void requestSeek(long position) {
        restartIfEnded();
        seekId++;
        seekTarget = position;
        seeking = true;
    }

    void retry() {
        attempt++;
        errorPending = false;
        ended = false;
        preparing = true;
        buffering = false;
        // 内核替换后，未完成的用户定位优先于回退位置。
        inFlightSeek = 0;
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

    static List<VideoOptionModel> copyOptions(List<VideoOptionModel> source) {
        if (source == null) return null;
        List<VideoOptionModel> copy = new ArrayList<>(source.size());
        for (VideoOptionModel option : source) {
            if (option == null) continue;
            copy.add(option.getValueType() == VideoOptionModel.VALUE_TYPE_STRING
                ? new VideoOptionModel(option.getCategory(), option.getName(), option.getValueString())
                : new VideoOptionModel(option.getCategory(), option.getName(), option.getValueInt()));
        }
        return copy;
    }
}
