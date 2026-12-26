package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.cache.CachePreparation;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import tv.danmaku.ijk.media.player.IMediaPlayer;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.shuyu.gsyvideoplayer.SessionLifecycleTest.*;

/** Post-15.0.0. Exercise request, attempt and output identities on deterministic queues. */
public final class PlaybackSessionTest {
    private static final String URL = "https://example.invalid/video";
    private static int cases;

    private static Fixture buffering() {
        Fixture f = new Fixture();
        f.m.onPrepared(f.m.current().mp);
        f.m.onInfo(f.m.current().mp, 701, 0);
        Looper.getMainLooper().drain();
        f.a.events.clear();
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.BUFFER);
        return f;
    }

    private static void pauseSuspendsWatchdog() {
        Fixture f = buffering();
        f.m.pause();
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
        Looper.advance(9000);
        empty(f.a);
        f.m.start();
        Looper.advance(16999);
        eq(f.m.getPlaybackSnapshot().totalWaitingMs, 7999L);
        empty(f.a);
        Looper.advance(17000);
        eq(f.a.events, Collections.singletonList("error:-192"));
    }

    private static void seekDoesNotHideBuffering() {
        Fixture f = buffering();
        f.m.seekTo(6500);
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.SEEK);
        Looper.advance(5000);
        f.m.onSeekComplete(f.m.current().mp);
        Looper.getMainLooper().drain();
        f.a.events.clear();
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.BUFFER);
        Looper.advance(12999);
        empty(f.a);
        Looper.advance(13000);
        eq(f.a.events, Collections.singletonList("error:-192"));
    }

    private static void pausedFallback() {
        GSYVideoType.smart = true;
        Fixture f = new Fixture();
        PlaybackSnapshot before = f.m.getPlaybackSnapshot();
        GSYVideoType.smart = false;
        f.m.pause();
        f.m.setSpeed(1.5f, false);
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        PlaybackSnapshot after = f.m.getPlaybackSnapshot();
        eq(before.sessionId, after.sessionId);
        eq(before.attemptId + 1, after.attemptId);
        eq(f.m.current().model.getSpeed(), 1.5f);
        f.m.onPrepared(f.m.current().mp);
        eq(f.m.current().starts, 0);
        eq(f.m.current().seek, 1234L);
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        eq(f.m.players.size(), 2);
    }

    private static void fallbackMustWaitForView() {
        GSYVideoType.smart = true;
        Fixture f = new Fixture();
        f.m.setViewStartPending(true);
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        f.m.onPrepared(f.m.current().mp);
        eq(f.m.current().starts, 0);
        Looper.getMainLooper().drain();
        eq(f.a.events, Collections.singletonList("prepared"));
        f.m.start();
        eq(f.m.current().starts, 1);
    }

    private static void softwareFailure() {
        GSYVideoType.smart = true;
        Fixture f = new Fixture();
        f.m.onPrepared(f.m.current().mp);
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        Looper.getMainLooper().drain();
        eq(f.m.players.size(), 1);
        eq(f.m.getPlaybackSnapshot().errorWhat, -1010);
    }

    private static void callbackHoldsNoManagerLock() {
        Fixture f = new Fixture();
        Listener listener = new Listener() {
            @Override public void onPrepared() {
                eq(Thread.holdsLock(f.m), false);
                f.m.releaseMediaPlayer();
                super.onPrepared();
            }
        };
        f.m.setListener(listener);
        f.m.onPrepared(f.m.current().mp);
        f.m.onBufferingUpdate(f.m.current().mp, 42);
        Looper.getMainLooper().drain();
        eq(listener.events, Collections.singletonList("prepared"));
        eq(f.m.getPlaybackSnapshot(), null);
    }

    private static void terminalErrorRejectsLateCallbacks() {
        Fixture f = new Fixture();
        IMediaPlayer player = f.m.current().mp;
        f.m.onError(player, 100, -17);
        f.m.onPrepared(player);
        f.m.onCompletion(player);
        Looper.getMainLooper().drain();
        f.m.onCompletion(player);
        Looper.getMainLooper().drain();
        eq(f.a.events, Collections.singletonList("error:100"));
        PlaybackSnapshot snapshot = f.m.getPlaybackSnapshot();
        eq(snapshot.phase, PlaybackSnapshot.Phase.ERROR);
        eq(snapshot.errorWhat, 100);
        eq(snapshot.errorExtra, -17);
    }

    private static void invalidOperationDoesNotEndBuffering() {
        for (int code : new int[] {38, -38}) {
            Looper.reset();
            Fixture f = buffering();
            Looper.advance(4000);
            f.m.onError(f.m.current().mp, code, 0);
            Looper.getMainLooper().drain();
            eq(f.a.events, Collections.singletonList("error:" + code));
            eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.BUFFER);
            eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.READY);
            f.a.events.clear();
            Looper.advance(8000);
            eq(f.a.events, Collections.singletonList("error:-192"));
        }
    }

    private static void completionOncePerPlay() {
        Fixture f = buffering();
        IMediaPlayer player = f.m.current().mp;
        f.m.onCompletion(player);
        f.m.onCompletion(player);
        Looper.getMainLooper().drain();
        f.m.onCompletion(player);
        Looper.getMainLooper().drain();
        eq(f.a.events, Collections.singletonList("completion"));
        eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.ENDED);
        f.a.events.clear();
        f.m.start();
        eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.READY);
        f.m.onCompletion(player);
        Looper.getMainLooper().drain();
        eq(f.a.events, Collections.singletonList("completion"));
    }

    private static void errorReentry() {
        Fixture f = new Fixture();
        Listener listener = new Listener() {
            @Override public void onError(int what, int extra) {
                eq(Thread.holdsLock(f.m), false);
                super.onError(what, extra);
                f.m.setListener(f.b);
                f.m.prepare(URL);
            }
        };
        f.m.setListener(listener);
        f.m.onError(f.m.current().mp, 100, -17);
        f.m.onError(f.m.current().mp, 100, -17);
        Looper.getMainLooper().drain();
        f.m.media.drain();
        eq(listener.events, Collections.singletonList("error:100"));
        empty(f.b);
        eq(f.m.current().model.getUrl(), URL);
        eq(f.m.current().releases, 0);
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.PREPARE);
    }

    private static void failedFallbackIsTerminalOnce() {
        GSYVideoType.smart = true;
        Fixture f = new Fixture();
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        Looper.advance(9000);
        eq(f.a.events, Collections.singletonList("error:-1010"));
        eq(f.m.players.size(), 2);
    }

    private static void replacementDuringCompletion() {
        Fixture f = new Fixture();
        Listener listener = new Listener() {
            @Override public void onCompletion() {
                f.m.setListener(f.b);
                f.m.prepare(URL);
            }
        };
        f.m.setListener(listener);
        f.m.releaseCurrentPlayback();
        f.m.media.drain();
        eq(f.m.current().model.getUrl(), URL);
        eq(f.m.current().releases, 0);
    }

    private static void handoff() {
        Fixture f = new Fixture();
        Looper next = new Looper();
        f.m.setLooper(next);
        IjkPlayerManager old = f.m.current();
        f.m.start();
        eq(old.starts, 0);
        eq(f.m.getCurrentPosition(), 0L);
        f.m.media.drain();
        eq(old.starts, 1);
        eq(f.m.getCurrentPosition(), 1234L);
        f.m.prepare(URL);
        next.drain();
        eq(f.m.players.size(), 1);
        f.m.media.drain();
        eq(old.releases, 1);
        next.drain();
        eq(f.m.current().model.getUrl(), URL);
        f.m.start();
        eq(f.m.current().starts, 1);
    }

    private static void sourceIsFrozen() {
        Manager manager = new Manager();
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "video/mp4");
        manager.prepare(URL, headers, false, 1f, false, null);
        headers.clear();
        manager.media.drain();
        eq(manager.current().model.getMapHeadData().get("Accept"), "video/mp4");
        VideoOptionModel option = new VideoOptionModel(1, "start-on-prepared", 0);
        VideoOptionModel copy = PlaybackSession.copyOptions(Collections.singletonList(option)).get(0);
        option.setValueInt(1);
        eq(copy.getValueInt(), 0);
    }

    static class Cache implements ICacheManager {
        int releases;
        ICacheAvailableListener listener;
        public void setCacheAvailableListener(ICacheAvailableListener listener) { this.listener = listener; }
        public void doCacheLogic(Context c, IMediaPlayer p, String u, Map<String, String> h, File f) {}
        public void clearCache(Context c, File f, String u) {}
        public void release() { releases++; }
        public boolean hadCached() { return false; }
        public boolean cachePreview(Context c, File d, String u) { return false; }
    }

    private static void staleCacheSameUrl() {
        Manager m = new Manager() {
            @Override protected ICacheManager getCacheManager() { return new Cache(); }
        };
        m.prepare(URL);
        m.media.drain();
        Cache old = (Cache) m.getCurCacheManager();
        ICacheManager.ICacheAvailableListener stale = old.listener;
        m.prepare(URL);
        stale.onCacheAvailable(null, URL, 70);
        eq(m.bufferPoint, 0);
        m.media.drain();
        eq(old.releases, 1);
        eq(old.listener, null);
        Cache current = (Cache) m.getCurCacheManager();
        current.listener.onCacheAvailable(null, URL, 33);
        stale.onCacheAvailable(null, URL, 75);
        current.listener.onCacheAvailable(null, URL + "/other", 90);
        eq(m.bufferPoint, 33);
    }

    private static void cacheTimeout() {
        class SlowCache extends Cache implements CachePreparation {
            final CountDownLatch started = new CountDownLatch(1);
            final CountDownLatch cancelled = new CountDownLatch(1);
            @Override public void prepareCache(Context context, GSYModel request) {
                started.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException expected) {
                    cancelled.countDown();
                    Thread.currentThread().interrupt();
                }
            }
        }
        SlowCache cache = new SlowCache();
        Manager m = new Manager() {
            @Override protected ICacheManager getCacheManager() { return cache; }
        };
        Listener listener = new Listener();
        m.setListener(listener);
        m.prepare(URL, null, false, 1f, true, null);
        m.media.drain();
        try {
            eq(cache.started.await(3, TimeUnit.SECONDS), true);
            Looper.advance(8000);
            eq(listener.events, Collections.singletonList("error:-192"));
            m.media.drain();
            eq(cache.cancelled.await(3, TimeUnit.SECONDS), true);
            eq(cache.releases, 1);
            eq(m.players.size(), 0);
        } catch (InterruptedException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void snapshotDistinguishesPlayingIntent() {
        Manager m = new Manager() {
            @Override protected IPlayerManager getPlayManager() {
                return new IjkPlayerManager() {
                    @Override public boolean isPlaying() { return true; }
                    @Override public boolean isActuallyPlaying() { return false; }
                };
            }
        };
        m.prepare(URL);
        eq(m.getPlaybackSnapshot().actualPlaying, null);
        eq(m.getPlaybackSnapshot().positionMs, PlaybackSnapshot.UNKNOWN);
        m.media.drain();
        m.onPrepared(m.current().mp);
        m.onInfo(m.current().mp, 701, 0);
        Looper.advance(200);
        PlaybackSnapshot snapshot = m.getPlaybackSnapshot();
        eq(snapshot.phase, PlaybackSnapshot.Phase.READY);
        eq(snapshot.eventSeq, 2L);
        eq(snapshot.playRequested, true);
        eq(snapshot.actualPlaying, false);
        eq(m.isPlaying(), true);
        eq(snapshot.positionMs, 1234L);
        eq(snapshot.sampledAtElapsedMs, 200L);
        eq(snapshot.durationMs, PlaybackSnapshot.UNKNOWN);
        m.setPlaybackSuppressed(PlaybackSnapshot.Suppression.AD, true);
        m.setPlaybackSuppressed(PlaybackSnapshot.Suppression.HOST, true);
        m.setPlaybackSuppressed(PlaybackSnapshot.Suppression.HOST, false);
        m.start();
        eq(m.current().starts, 0);
        eq(m.getPlaybackSnapshot().suppressions, Collections.singleton(PlaybackSnapshot.Suppression.AD));
        eq(m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
        eq(snapshot.suppressions, Collections.emptySet());
        m.setPlaybackSuppressed(PlaybackSnapshot.Suppression.AD, false);
        m.start();
        eq(m.current().starts, 1);
    }

    private static void staleSurface() {
        class Output extends IjkPlayerManager {
            Surface attached;
            int released;
            @Override public void showDisplay(Message m) { attached = (Surface) m.obj; }
            @Override public void releaseSurface() { released++; }
        }
        Output output = new Output();
        Manager m = new Manager() {
            @Override protected IPlayerManager getPlayManager() { return output; }
        };
        m.prepare(URL);
        m.media.drain();
        Surface old = new Surface();
        Surface current = new Surface();
        m.setDisplay(old);
        m.setDisplay(current);
        m.releaseSurface(old);
        eq(output.attached, current);
        eq(output.released, 0);
        m.releaseSurface(current);
        m.releaseSurface(old);
        m.releaseSurface(current);
        eq(output.attached, null);
        eq(output.released, 1);
    }

    private static void missingLibrary() {
        Manager m = new Manager() {
            @Override protected IPlayerManager getPlayManager() { throw new UnsatisfiedLinkError(); }
        };
        Listener listener = new Listener();
        m.setListener(listener);
        m.prepare(URL);
        m.media.drain();
        Looper.advance(9000);
        eq(listener.events, Collections.singletonList("error:1"));
        eq(m.getPlayer(), null);
    }

    private static void needMutePersistsAcrossRelease() {
        Fixture f = new Fixture();
        f.m.setNeedMute(true);
        eq(f.m.isNeedMute(), true);
        f.m.releaseMediaPlayer();
        f.m.media.drain();
        eq(f.m.isNeedMute(), true);
        f.m.prepare(URL);
        f.m.media.drain();
        eq(f.m.isNeedMute(), true);
    }

    private static void invalidSeekErrorClearsSeekWatchdog() {
        Fixture f = new Fixture();
        f.m.setTimeOut(5000, true);
        f.m.onPrepared(f.m.current().mp);
        Looper.getMainLooper().drain();
        f.a.events.clear();
        f.m.seekTo(2000L);
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.SEEK);
        f.m.onError(f.m.current().mp, -38, 0);
        Looper.getMainLooper().drain();
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
        Looper.advance(6000);
        eq(f.a.events, Collections.singletonList("error:-38"));
    }

    private static void deadLooperHandoff() {
        Fixture f = new Fixture();
        Looper dead = new Looper();
        f.m.setLooper(dead);
        f.m.prepare(URL);
        f.m.media.drain();
        dead.drain();
        f.m.releaseMediaPlayer();
        dead.drain();
        dead.quit();
        Looper next = new Looper();
        f.m.setLooper(next);
        f.m.prepare(URL);
        next.drain();
        eq(f.m.current().model.getUrl(), URL);
    }

    private static Fixture ready() {
        Fixture f = new Fixture();
        f.m.onPrepared(f.m.current().mp);
        Looper.getMainLooper().drain();
        f.a.events.clear();
        return f;
    }

    private static void seekResult(Fixture f, int code) {
        if (code == 0) f.m.onSeekComplete(f.m.current().mp);
        else f.m.onError(f.m.current().mp, code, 0);
    }

    private static void queuedSeekResultCannotCompleteReplacement() {
        for (int code : new int[]{0, -38, 38}) {
            for (long latest : new long[]{2000, 8300}) {
                Looper.reset();
                Fixture f = ready();
                f.m.seekTo(2000);
                long request = f.m.getPlaybackSnapshot().seekId;
                Looper.advance(4000);
                seekResult(f, code);
                f.m.seekTo(latest);
                Looper.getMainLooper().drain();
                PlaybackSnapshot snapshot = f.m.getPlaybackSnapshot();
                eq(snapshot.seekId, request + 1);
                eq(snapshot.seekTarget, latest);
                eq(snapshot.waitingFor, PlaybackSnapshot.Wait.SEEK);
                eq(f.m.current().seeks, 2);
                Looper.advance(11999);
                empty(f.a);
                Looper.advance(12000);
                eq(f.a.events, Collections.singletonList("error:-192"));
            }
        }
    }

    private static void seekBeforeNativeAckCoalescesLatest() {
        for (int code : new int[]{0, -38, 38}) {
            Looper.reset();
            Fixture f = ready();
            f.m.seekTo(1000);
            f.m.seekTo(2000);
            f.m.seekTo(3000);
            eq(f.m.current().seeks, 1);
            seekResult(f, code);
            f.m.media.drain();
            Looper.getMainLooper().drain();
            empty(f.a);
            eq(f.m.current().seeks, 2);
            eq(f.m.current().seek, 3000L);
            eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.SEEK);
            seekResult(f, 0);
            seekResult(f, 0);
            Looper.advance(9000);
            eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
            eq(f.a.events, Collections.singletonList("seek"));
        }
    }

    private static void seekBeforePreparedSurvivesRetry() {
        GSYVideoType.smart = true;
        Fixture f = new Fixture();
        f.m.seekTo(9700);
        eq(f.m.current().seeks, 0);
        f.m.onError(f.m.current().mp, -1010, 0);
        f.m.media.drain();
        f.m.onPrepared(f.m.current().mp);
        eq(f.m.current().seek, 9700L);
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.SEEK);
        f.m.onSeekComplete(f.m.current().mp);
        Looper.advance(9000);
        eq(f.a.events, Arrays.asList("prepared", "seek"));
    }

    private static void rejectedSeekLeavesNoWait() {
        Fixture f = ready();
        f.m.current().invalidSeek = true;
        f.m.seekTo(900);
        Looper.advance(9000);
        eq(f.a.events, Collections.singletonList("error:-38"));
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
        f.m.current().invalidSeek = false;
        f.m.seekTo(1200);
        eq(f.m.current().seek, 1200L);
    }

    private static void completionBeforeReplayIsObsolete() {
        for (boolean seek : new boolean[]{true, false}) {
            Looper.reset();
            Fixture f = ready();
            long round = f.m.getPlaybackSnapshot().playRound;
            f.m.onCompletion(f.m.current().mp);
            if (seek) f.m.seekTo(0);
            else f.m.start();
            Looper.getMainLooper().drain();
            empty(f.a);
            eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.READY);
            eq(f.m.getPlaybackSnapshot().playRound, round + 1);
            f.m.onCompletion(f.m.current().mp);
            Looper.getMainLooper().drain();
            eq(f.a.events, Collections.singletonList("completion"));
        }
    }

    private static void preparedThenErrorCannotRestart() {
        Fixture f = new Fixture();
        Listener listener = new Listener() {
            @Override public void onPrepared() {
                super.onPrepared();
                f.m.start();
                f.m.seekTo(4000);
            }
        };
        f.m.setListener(listener);
        f.m.onPrepared(f.m.current().mp);
        f.m.onError(f.m.current().mp, 99, -1);
        Looper.advance(9000);
        f.m.media.drain();
        eq(listener.events, Arrays.asList("prepared", "error:99"));
        eq(f.m.current().starts, 0);
        eq(f.m.current().seeks, 0);
        eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.ERROR);
        eq(f.m.getPlaybackSnapshot().errorExtra, -1);

        Looper.reset();
        Fixture lost = ready();
        lost.m.onError(lost.m.current().mp, 99, -1);
        lost.m.media.quit();
        lost.m.pause();
        Looper.advance(8000);
        eq(lost.a.events, Collections.singletonList("error:99"));
        eq(lost.m.getPlaybackSnapshot().errorExtra, -1);
        eq(lost.m.getPlayer(), null);
    }

    private static void assertOwnerError(Fixture f) {
        eq(f.a.events, Collections.singletonList("error:1"));
        eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.ERROR);
        eq(f.m.getPlaybackSnapshot().errorExtra, GSYVideoBaseManager.MEDIA_ERROR_LOOPER_UNAVAILABLE);
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
        eq(f.m.getPlayer(), null);
    }

    private static void releaseAfterQuitNeverCallsForeignEngine() {
        for (boolean quitFirst : new boolean[]{true, false}) {
            Looper.reset();
            Fixture f = ready();
            List<Boolean> results = new ArrayList<>();
            IjkPlayerManager previous = f.m.current();
            new Looper(); // release from a different Looper
            if (quitFirst) f.m.media.quit();
            f.m.releaseMediaPlayer(results::add);
            if (!quitFirst) f.m.media.quit();
            Looper.advance(18000);
            eq(results, Collections.singletonList(false));
            eq(previous.releases, 0);
            eq(f.m.getPlayer(), null);
            eq(f.m.getPlaybackSnapshot(), null);
            empty(f.a);
        }
    }

    private static void releaseAckAfterActualOwnerCleanup() {
        for (boolean fail : new boolean[]{true, false}) {
            Looper.reset();
            Fixture f = ready();
            IjkPlayerManager previous = f.m.current();
            previous.failRelease = fail;
            List<Boolean> results = new ArrayList<>();
            Looper next = new Looper();
            f.m.releaseMediaPlayer(success -> {
                eq(Looper.myLooper(), Looper.getMainLooper());
                eq(Thread.holdsLock(f.m), false);
                eq(previous.releaseOwner, f.m.media);
                results.add(success);
                f.m.media.quit();
                f.m.setLooper(next);
                f.m.prepare(URL);
            });
            Looper.getMainLooper().drain();
            eq(results.size(), 0);
            f.m.media.drain();
            Looper.getMainLooper().drain();
            next.drain();
            eq(results, Collections.singletonList(!fail));
            eq(previous.releases, 1);
            eq(f.m.current().model.getUrl(), URL);
        }
    }

    private static void quitAroundHandoffCannotHang() {
        for (boolean quitFirst : new boolean[]{true, false}) {
            Looper.reset();
            Fixture f = ready();
            f.m.setTimeOut(0, false);
            IjkPlayerManager previous = f.m.current();
            Looper next = new Looper();
            f.m.setLooper(next);
            if (quitFirst) f.m.media.quit();
            f.m.prepare(URL);
            if (!quitFirst) f.m.media.quit();
            Looper.advance(18000);
            next.drain();
            Looper.getMainLooper().drain();
            eq(previous.releases, 0);
            assertOwnerError(f);
            f.m.prepare(URL);
            next.drain();
            eq(f.m.current().model.getUrl(), URL);
        }
    }

    private static void deadDestinationRejectsPrepare() {
        for (boolean quitFirst : new boolean[]{true, false}) {
            Looper.reset();
            Fixture f = ready();
            IjkPlayerManager previous = f.m.current();
            Looper next = new Looper();
            f.m.setLooper(next);
            f.m.prepare(URL);
            if (quitFirst) next.quit();
            f.m.media.drain();
            if (!quitFirst) next.quit();
            Looper.advance(18000);
            eq(previous.releases, 1);
            eq(previous.releaseOwner, f.m.media);
            assertOwnerError(f);
        }
    }

    private static void stalledOwnerCannotResurrectTimedOutPrepare() {
        Fixture f = ready();
        IjkPlayerManager previous = f.m.current();
        Looper next = new Looper();
        f.m.setLooper(next);
        f.m.prepare(URL);
        Looper.advance(8000);
        eq(f.a.events, Collections.singletonList("error:1"));
        eq(previous.releases, 0);
        f.m.media.drain();
        next.drain();
        Looper.advance(24000);
        eq(previous.releases, 1);
        eq(f.m.players.size(), 1);
        assertOwnerError(f);
    }

    private static void intermediateLooperDiesDuringHandoff() {
        Fixture f = ready();
        IjkPlayerManager previous = f.m.current();
        Looper b = new Looper();
        Looper c = new Looper();
        f.m.setLooper(b);
        f.m.prepare("abandoned");
        f.m.setLooper(c);
        f.m.prepare(URL);
        f.m.media.drain();
        b.quit();
        Looper.advance(8000);
        c.drain();
        eq(previous.releases, 1);
        eq(f.m.players.size(), 2);
        eq(f.m.current().model.getUrl(), URL);
        empty(f.a);
    }

    private static void staleBufferStartCannotPoisonReplay() {
        Fixture f = ready();
        f.m.onInfo(f.m.current().mp, 701, 0);
        f.m.onCompletion(f.m.current().mp);
        f.m.start();
        Looper.advance(16000);
        empty(f.a);
        eq(f.m.getPlaybackSnapshot().waitingFor, PlaybackSnapshot.Wait.NONE);
        eq(f.m.getPlaybackSnapshot().phase, PlaybackSnapshot.Phase.READY);
    }

    private static void stopCancelsQueuedSeekAndResult() {
        Fixture f = ready();
        f.m.seekTo(500);
        f.m.onSeekComplete(f.m.current().mp);
        f.m.stop();
        f.m.start();
        Looper.advance(9000);
        empty(f.a);
        eq(f.m.getPlaybackSnapshot().seeking, false);

        new Looper();
        f.m.seekTo(800);
        f.m.stop();
        f.m.media.drain();
        eq(f.m.current().seeks, 1);
    }

    private static void ownerTimeoutDoesNotLeakAfterResume() {
        Fixture f = ready();
        IjkPlayerManager player = f.m.current();
        new Looper();
        f.m.seekTo(8);
        Looper.advance(8000);
        f.m.media.drain();
        eq(player.seeks, 0);
        eq(player.releaseOwner, f.m.media);
        eq(player.releases, 1);
        eq(f.m.getPlayer(), null);
        eq(f.a.events.size(), 1);
    }

    private static void stalledReleaseReportsFailureOnce() {
        Fixture f = ready();
        IjkPlayerManager player = f.m.current();
        List<Boolean> results = new ArrayList<>();
        f.m.releaseMediaPlayer(results::add);
        Looper.advance(8000);
        eq(results, Collections.singletonList(false));
        eq(player.releases, 0);
        f.m.media.drain();
        eq(player.releases, 1);
        eq(player.releaseOwner, f.m.media);
        Looper.advance(24000);
        eq(results, Collections.singletonList(false));
        empty(f.a);
    }

    private static void cacheCannotReturnToDeadOwner() {
        class ReturningCache extends Cache implements CachePreparation {
            final CountDownLatch started = new CountDownLatch(1);
            final CountDownLatch proceed = new CountDownLatch(1);
            final CountDownLatch disposed = new CountDownLatch(1);
            @Override public void prepareCache(Context context, GSYModel request) {
                started.countDown();
                try {
                    eq(proceed.await(3, TimeUnit.SECONDS), true);
                } catch (InterruptedException unexpected) {
                    throw new AssertionError(unexpected);
                }
            }
            @Override public void release() {
                super.release();
                disposed.countDown();
            }
        }
        ReturningCache cache = new ReturningCache();
        Manager m = new Manager() {
            @Override protected ICacheManager getCacheManager() { return cache; }
        };
        m.setTimeOut(0, false);
        Listener listener = new Listener();
        m.setListener(listener);
        m.prepare(URL, null, false, 1f, true, null);
        m.media.drain();
        try {
            eq(cache.started.await(3, TimeUnit.SECONDS), true);
            m.media.quit();
            cache.proceed.countDown();
            eq(cache.disposed.await(3, TimeUnit.SECONDS), true);
        } catch (InterruptedException failure) {
            throw new AssertionError(failure);
        }
        eq(m.getPlaybackSnapshot().errorExtra, GSYVideoBaseManager.MEDIA_ERROR_LOOPER_UNAVAILABLE);
        Looper.advance(16000);
        eq(listener.events, Collections.singletonList("error:1"));
        eq(cache.releases, 1);
        eq(cache.listener, null);
        eq(m.getCurCacheManager(), null);
        eq(m.players.size(), 0);
    }

    private static void watchdogEnabledWhileWaiting() {
        Fixture f = ready();
        f.m.setTimeOut(5000, false);
        f.m.seekTo(9000);
        Looper.advance(12000);
        empty(f.a);
        f.m.setTimeOut(5000, true);
        Looper.advance(16000);
        f.m.setTimeOut(5000, true);
        Looper.advance(16999);
        empty(f.a);
        Looper.advance(17000);
        eq(f.a.events, Collections.singletonList("error:-192"));
    }

    private static void check(String name, Runnable test) {
        Looper.reset();
        GSYVideoType.smart = false;
        test.run();
        System.out.println("PASS " + name);
        cases++;
    }

    public static void main(String[] args) {
        check("pause-suspends-buffer-watchdog", PlaybackSessionTest::pauseSuspendsWatchdog);
        check("seek-complete-still-buffering", PlaybackSessionTest::seekDoesNotHideBuffering);
        check("paused-fallback-keeps-session-and-speed", PlaybackSessionTest::pausedFallback);
        check("fallback-must-wait-for-view", PlaybackSessionTest::fallbackMustWaitForView);
        check("unsupported-after-software-prepared", PlaybackSessionTest::softwareFailure);
        check("release-during-unlocked-prepared", PlaybackSessionTest::callbackHoldsNoManagerLock);
        check("error-reentry-keeps-next-request", PlaybackSessionTest::errorReentry);
        check("terminal-error-rejects-late-callbacks", PlaybackSessionTest::terminalErrorRejectsLateCallbacks);
        check("invalid-operation-keeps-watchdog", PlaybackSessionTest::invalidOperationDoesNotEndBuffering);
        check("completion-once-per-play", PlaybackSessionTest::completionOncePerPlay);
        check("fallback-failure-once", PlaybackSessionTest::failedFallbackIsTerminalOnce);
        check("replacement-during-completion", PlaybackSessionTest::replacementDuringCompletion);
        check("looper-handoff-and-read-snapshot", PlaybackSessionTest::handoff);
        check("headers-and-options-frozen", PlaybackSessionTest::sourceIsFrozen);
        check("reused-url-rejects-previous-cache", PlaybackSessionTest::staleCacheSameUrl);
        check("cache-warmup-timeout-cancels-worker", PlaybackSessionTest::cacheTimeout);
        check("snapshot-intent-actual-and-suppression", PlaybackSessionTest::snapshotDistinguishesPlayingIntent);
        check("stale-and-duplicate-output-detach", PlaybackSessionTest::staleSurface);
        check("missing-library-terminal-error", PlaybackSessionTest::missingLibrary);
        check("need-mute-persists-across-release", PlaybackSessionTest::needMutePersistsAcrossRelease);
        check("invalid-seek-error-clears-watchdog", PlaybackSessionTest::invalidSeekErrorClearsSeekWatchdog);
        check("dead-looper-handoff-recovers", PlaybackSessionTest::deadLooperHandoff);
        check("queued-seek-result-cannot-complete-replacement", PlaybackSessionTest::queuedSeekResultCannotCompleteReplacement);
        check("seek-before-native-ack-coalesces-latest", PlaybackSessionTest::seekBeforeNativeAckCoalescesLatest);
        check("seek-before-prepared-survives-retry", PlaybackSessionTest::seekBeforePreparedSurvivesRetry);
        check("rejected-seek-leaves-no-wait", PlaybackSessionTest::rejectedSeekLeavesNoWait);
        check("completion-before-replay-is-obsolete", PlaybackSessionTest::completionBeforeReplayIsObsolete);
        check("prepared-then-error-cannot-restart", PlaybackSessionTest::preparedThenErrorCannotRestart);
        check("release-after-quit-never-calls-foreign-engine", PlaybackSessionTest::releaseAfterQuitNeverCallsForeignEngine);
        check("release-ack-after-actual-owner-cleanup", PlaybackSessionTest::releaseAckAfterActualOwnerCleanup);
        check("quit-around-handoff-cannot-hang", PlaybackSessionTest::quitAroundHandoffCannotHang);
        check("dead-destination-rejects-prepare", PlaybackSessionTest::deadDestinationRejectsPrepare);
        check("stalled-owner-cannot-resurrect-timed-out-prepare", PlaybackSessionTest::stalledOwnerCannotResurrectTimedOutPrepare);
        check("intermediate-looper-dies-during-handoff", PlaybackSessionTest::intermediateLooperDiesDuringHandoff);
        check("stale-buffer-start-cannot-poison-replay", PlaybackSessionTest::staleBufferStartCannotPoisonReplay);
        check("stop-cancels-queued-seek-and-result", PlaybackSessionTest::stopCancelsQueuedSeekAndResult);
        check("owner-timeout-does-not-leak-after-resume", PlaybackSessionTest::ownerTimeoutDoesNotLeakAfterResume);
        check("stalled-release-reports-failure-once", PlaybackSessionTest::stalledReleaseReportsFailureOnce);
        check("cache-cannot-return-to-dead-owner", PlaybackSessionTest::cacheCannotReturnToDeadOwner);
        check("watchdog-enabled-while-waiting", PlaybackSessionTest::watchdogEnabledWhileWaiting);
        System.out.println("SESSION RESULT passed=" + cases);
    }
}
