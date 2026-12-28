package com.shuyu.gsyvideoplayer.core;

import android.app.Application;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Inspect decoder ownership and output events independently of a network or vendor SDK. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public final class FeedEngineFactoryTest {
    private final PlaybackItem a = item("a"), b = item("b"), c = item("c");
    private final List<Player> players = new ArrayList<>();
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface surface = new Surface(texture);
    private PlaybackController queue;
    private PreloadingEngine engine;

    private static PlaybackItem item(String account) {
        return new PlaybackItem.Builder("same", "https://example.invalid/video")
            .headers(Collections.singletonMap("Account", account)).build();
    }

    private Player newPlayer() {
        Player player = new Player();
        players.add(player);
        return player;
    }

    private Player start(PlaybackItem... items) {
        engine = new FeedEngineFactory(context -> newPlayer(), 500)
            .create(RuntimeEnvironment.getApplication());
        queue = new PlaybackController(engine, Arrays.asList(items));
        queue.setPreloadDurationMs(1500);
        queue.setForeground(true);
        queue.setSurface(surface);
        queue.setPlayWhenReady(true);
        queue.select(0);
        Player first = players.get(0);
        first.events.onReady(first.item);
        assertEquals(1, players.size());
        first.events.onFirstFrame(first.item);
        return first;
    }

    @After public void close() {
        if (queue != null) queue.close();
        for (Player player : players) assertEquals("Every player released once", 1, player.releases);
        surface.release();
        texture.release();
    }

    @Test public void keepsNativePreloader() {
        class Native extends Player implements PreloadingEngine {
            @Override public void preload(PlaybackItem item, int index, long durationMs) {}
        }
        Native nativeEngine = new Native();
        players.add(nativeEngine);
        PreloadingEngine selected = new FeedEngineFactory(context -> nativeEngine)
            .create(RuntimeEnvironment.getApplication());
        assertSame(nativeEngine, selected);
        selected.release();
    }

    @Test public void mutedPrepareAndExactHandoffRequireRealFrame() {
        Player first = start(a, b, c);
        queue.setVolume(.7f, .5f);
        queue.setSpeed(1.5f);
        Player second = players.get(1);
        assertSame(b, second.item);
        assertTrue(second.muted);
        assertFalse(second.requested);
        assertNull(second.output);
        second.events.onBuffering(b, true);
        second.events.onReady(b);
        second.events.onFirstFrame(b);
        second.events.onVideoSizeChanged(b, 720, 1280);
        assertEquals(0, queue.state().width);
        assertFalse(queue.state().preloaded);
        second.events.onBuffering(b, false);
        assertTrue(queue.state().preloaded);
        queue.setSurface(null);
        queue.select(1);
        assertEquals(1, first.releases);
        assertTrue(queue.state().warmSelection);
        assertTrue(queue.state().ready);
        assertEquals(720, queue.state().width);
        assertEquals(1280, queue.state().height);
        assertEquals(-1, queue.state().firstFrameMs);
        assertFalse(second.requested);
        assertFalse(second.muted);
        assertEquals(.7f, second.left, 0f);
        assertEquals(.5f, second.right, 0f);
        assertEquals(1.5f, second.speed, 0f);
        assertEquals(1, second.selects);
        queue.setSurface(surface);
        assertSame(surface, second.output);
        assertTrue(second.requested);
        assertSame(second, queue.capability(Player.class));
        first.events.onError(a, new IOException(), false);
        assertNull(queue.state().error);
        assertEquals(2, players.size());
        second.events.onFirstFrame(b);
        assertTrue(queue.state().firstFrameMs >= 0);
        assertEquals(3, players.size());
        assertSame(c, players.get(2).item);
    }

    @Test public void inFlightHandoffRetiresOnlyThePreloadDeadline() {
        start(a, b);
        Player next = players.get(1);
        queue.select(1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(0, next.releases);
        assertFalse(queue.state().warmSelection);
        assertFalse(queue.state().ready);
        next.events.onReady(b);
        assertTrue(queue.state().ready);
        assertNull(queue.state().preloadError);
        IOException failure = new IOException();
        next.events.onError(b, failure, false);
        assertSame(failure, queue.state().error);
    }

    @Test public void equalIdsOrUrlsDoNotPermitAnotherAccountsHandoff() {
        Player first = start(a, b);
        Player second = players.get(1);
        second.events.onReady(b);
        engine.select(item("new"), 1, true);
        assertEquals(1, second.releases);
        assertEquals(2, first.selects);
        assertEquals("new", first.item.headers.get("Account"));
        assertSame(first, engine.capability(Player.class));
    }

    @Test public void staleCallbacksCannotStealCurrentCandidateForSameRequest() {
        start(a, b, c);
        Player old = players.get(1);
        queue.setAudioFocus(false);
        assertEquals(1, old.releases);
        queue.setAudioFocus(true);
        Player next = players.get(2);
        old.events.onReady(b);
        assertFalse(queue.state().preloaded);
        next.events.onReady(b);
        old.events.onError(b, new IOException(), false);
        assertTrue(queue.state().preloaded);
        assertNull(queue.state().preloadError);
        queue.setForeground(false);
        assertEquals(1, next.releases);
        assertEquals(-1, queue.state().preloadIndex);
        queue.setForeground(true);
        queue.setPreloadDurationMs(0);
        assertEquals(1, players.get(3).releases);
        assertEquals(0, players.get(0).releases);
    }

    @Test public void failedPreloadNeverPoisonsCurrentOrPretendsToBeWarm() {
        Player first = start(a, b);
        Player next = players.get(1);
        next.events.onReady(b);
        IOException failure = new IOException();
        next.events.onError(b, failure, false);
        assertFalse(queue.state().preloaded);
        assertSame(failure, queue.state().preloadError);
        assertNull(queue.state().error);
        assertTrue(first.requested);
        queue.select(1);
        assertSame(b, first.item);
        assertFalse(queue.state().warmSelection);
        assertNull(queue.state().preloadError);
        assertEquals(1, next.releases);
    }

    @Test public void timeoutReleasesOnlyStalledCandidate() {
        Player first = start(a, b);
        Player stalled = players.get(1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(501));
        assertTrue(queue.state().preloadError instanceof TimeoutException);
        assertEquals(1, stalled.releases);
        stalled.events.onReady(b);
        assertFalse(queue.state().preloaded);
        assertTrue(first.requested);
        queue.stop();
        assertEquals(1, first.stops);
        queue.play();
        assertSame(a, first.item);
        assertEquals(2, first.selects);
    }

    @Test public void disabledAndLiveInputsNeverAllocateSecondDecoder() {
        PlaybackItem live = new PlaybackItem.Builder("l", "https://example.invalid/live").live(true).build();
        start(a, live);
        engine.preload(live, 1, 500);
        engine.preload(b, 1, 0);
        assertEquals(1, players.size());
        queue.select(1);
        engine.preload(a, 0, 500);
        assertEquals(1, players.size());
        assertFalse(queue.state().can(PlaybackController.Command.PRELOAD));
    }

    @Test public void aliasedFactoryFailsWithoutMutingOrReleasingForeground() {
        Player player = newPlayer();
        engine = new FeedEngineFactory(context -> player).create(RuntimeEnvironment.getApplication());
        queue = new PlaybackController(engine, Arrays.asList(a, b));
        queue.setForeground(true);
        queue.setSurface(surface);
        queue.setPreloadDurationMs(1500);
        queue.play();
        player.events.onReady(a);
        player.events.onFirstFrame(a);
        assertTrue(queue.state().preloadError instanceof IllegalStateException);
        assertTrue(player.requested);
        assertFalse(player.muted);
        assertEquals(0, player.releases);
        assertEquals(1, player.selects);
    }

    private static final class DeferredPlayer extends Player implements ReleaseCompletion, PlaybackEngine.OutputFence {
        Callback callback;
        Surface fenced;
        @Override public void awaitOutputDetached(Surface previous) { fenced = previous; }
        long seek = -1;
        @Override public void whenReleased(Callback callback) {
            assertEquals("Must subscribe before release", 0, releases);
            this.callback = callback;
        }
        @Override public void seekTo(long ms) { seek = ms; }
        void finish(boolean ok) {
            assertEquals(1, releases);
            Callback value = callback;
            callback = null;
            value.onReleased(ok);
        }
    }

    private void startAsync() {
        engine = new FeedEngineFactory(context -> {
            DeferredPlayer player = new DeferredPlayer();
            players.add(player);
            return player;
        }).create(RuntimeEnvironment.getApplication());
        queue = new PlaybackController(engine, Arrays.asList(a, b, c));
        queue.setPreloadDurationMs(1500);
        queue.setForeground(true);
        queue.setSurface(surface);
        queue.setPlayWhenReady(true);
        queue.select(0);
        players.get(0).events.onReady(a);
        players.get(0).events.onFirstFrame(a);
        players.get(1).events.onReady(b);
        assertTrue(queue.state().preloaded);
        queue.select(1);
        assertTrue(queue.state().warmSelection);
        assertFalse(queue.state().ready);
        assertNull(players.get(1).output);
        assertFalse(players.get(1).requested);
    }

    @Test public void asyncHandoffDoesNotRaceAnOccupiedSurfaceOrLosePausedSeek() {
        startAsync();
        DeferredPlayer first = (DeferredPlayer) players.get(0);
        DeferredPlayer next = (DeferredPlayer) players.get(1);
        queue.pause();
        queue.setSurface(null);
        assertSame(surface, first.fenced);
        queue.setSurface(surface);
        queue.seekTo(3100);
        assertEquals(-1, next.seek);
        assertNull(next.output);
        assertTrue(next.muted);
        first.finish(true);
        assertTrue(queue.state().ready);
        assertFalse(next.requested);
        assertEquals(3100, next.seek);
        next.events.onSeekComplete(b);
        assertFalse(queue.state().seeking);
        assertSame(surface, next.output);
        queue.play();
        assertTrue(next.requested);
    }

    @Test public void stoppingDuringHandoffDoesNotActivateUntilExplicitReplay() {
        startAsync();
        DeferredPlayer next = (DeferredPlayer) players.get(1);
        queue.stop();
        ((DeferredPlayer) players.get(0)).finish(true);
        assertNull(next.output);
        assertFalse(next.requested);
        assertTrue(queue.state().stopped);
        queue.play();
        assertSame(surface, next.output);
        assertTrue(next.requested);
        assertFalse(next.muted);
    }

    @Test public void endedDuringHandoffIsDeliveredWithoutStartingTheDecoderAgain() {
        startAsync();
        DeferredPlayer next = (DeferredPlayer) players.get(1);
        next.events.onEnded(b);
        assertTrue(queue.state().ended);
        ((DeferredPlayer) players.get(0)).finish(true);
        assertNull(next.output);
        assertFalse(next.requested);
        assertTrue(queue.state().ended);
        queue.play();
        assertSame(surface, next.output);
        assertTrue(next.requested);
    }

    @Test public void anotherSwipeBeforeCloseActivatesOnlyTheLatestAttempt() {
        startAsync();
        DeferredPlayer first = (DeferredPlayer) players.get(0);
        DeferredPlayer next = (DeferredPlayer) players.get(1);
        queue.select(2);
        next.events.onReady(c);
        next.events.onVideoSizeChanged(c, 400, 700);
        assertSame(c, next.item);
        assertFalse(next.requested);
        assertNull(next.output);
        first.finish(true);
        assertTrue(queue.state().ready);
        assertEquals(2, queue.state().index);
        assertEquals(400, queue.state().width);
        assertSame(surface, next.output);
        assertTrue(next.requested);
    }

    @Test public void closingDuringPromotionWaitsForEveryDecoderAndDoesNotRevivePlayback() {
        startAsync();
        DeferredPlayer first = (DeferredPlayer) players.get(0);
        DeferredPlayer next = (DeferredPlayer) players.get(1);
        List<Boolean> results = new ArrayList<>();
        queue.capability(ReleaseCompletion.class).whenReleased(results::add);
        queue.close();
        next.finish(true);
        assertTrue(results.isEmpty());
        first.finish(true);
        assertEquals(Collections.singletonList(true), results);
        assertNull(next.output);
        assertFalse(next.requested);
    }

    @Test public void aFailedNativeCloseDoesNotStartAnotherProducerOnTheSameSurface() {
        startAsync();
        DeferredPlayer first = (DeferredPlayer) players.get(0);
        DeferredPlayer next = (DeferredPlayer) players.get(1);
        first.finish(false);
        assertTrue(queue.state().error instanceof IllegalStateException);
        assertNull(next.output);
        assertFalse(next.requested);
        List<Boolean> results = new ArrayList<>();
        queue.capability(ReleaseCompletion.class).whenReleased(results::add);
        queue.close();
        next.finish(true);
        assertEquals(Collections.singletonList(false), results);
    }

    @Test public void heldMetricsFollowForegroundPlayerOnlyAndClearOnStop() {
        Player first = start(a, b);
        PlaybackMetrics metrics = engine.capability(PlaybackMetrics.class);
        assertNotNull(metrics);
        first.percent = 30;
        first.speed = 2f;
        Player second = players.get(1);
        second.percent = 100;
        second.events.onReady(b);
        assertEquals(30, metrics.getBufferedPercentage());
        assertFalse(metrics.isCacheFile());
        assertEquals(3072L, metrics.getNetSpeed());
        assertEquals(2f, metrics.getAppliedPlaybackSpeed(), 0f);
        assertEquals(8, metrics.getVideoSarNum());
        assertEquals(9, metrics.getVideoSarDen());
        queue.select(1);
        assertEquals(1, first.releases);
        assertSame(metrics, engine.capability(PlaybackMetrics.class));
        assertTrue(metrics.isCacheFile());
        assertEquals(100, metrics.getBufferedPercentage());
        assertEquals(1f, metrics.getAppliedPlaybackSpeed(), 0f);
        assertEquals(0L, metrics.getNetSpeed());
        assertEquals(1, metrics.getVideoSarNum());
        assertEquals(1, metrics.getVideoSarDen());
        queue.stop();
        assertFalse(metrics.isCacheFile());
        assertEquals(-1, metrics.getBufferedPercentage());
        assertTrue(Float.isNaN(metrics.getAppliedPlaybackSpeed()));
        assertEquals(0L, metrics.getNetSpeed());
    }

    @Test public void heldTrackAndDecoderCapabilitiesFollowPromotionAndClearWhenRetired() {
        Player first = start(a, b);
        TrackSelection tracks = engine.capability(TrackSelection.class);
        VideoDecoderInfo decoder = engine.capability(VideoDecoderInfo.class);
        first.decoder = "avcodec/h264";
        Player second = players.get(1);
        second.decoder = "MediaCodec/c2.vendor.avc.decoder";
        second.events.onReady(b);
        assertEquals(first.decoder, decoder.getVideoDecoderName());
        String oldId = tracks.tracks().get(0).id;
        assertTrue(tracks.select(oldId));
        assertFalse(tracks.canAuto(TrackSelection.AUDIO));
        queue.select(1);
        assertSame(tracks, engine.capability(TrackSelection.class));
        assertSame(decoder, engine.capability(VideoDecoderInfo.class));
        assertEquals(second.decoder, decoder.getVideoDecoderName());
        assertTrue(queue.getPlaybackSnapshot().hardwareDecoderObserved);
        assertFalse(tracks.select(oldId));
        assertTrue(tracks.select(tracks.tracks().get(0).id));
        assertTrue(tracks.canAuto(TrackSelection.AUDIO));
        assertTrue(tracks.auto(TrackSelection.AUDIO));
        queue.stop();
        assertEquals("", decoder.getVideoDecoderName());
        assertTrue(tracks.tracks().isEmpty());
        assertFalse(tracks.auto(TrackSelection.AUDIO));
        queue.close();
        assertEquals("", decoder.getVideoDecoderName());
        assertTrue(tracks.tracks().isEmpty());
    }

    private static class Player implements PlaybackEngine, PlaybackMetrics, TrackSelection, VideoDecoderInfo {
        String decoder = "";
        @Override public String getVideoDecoderName() { return decoder; }
        @Override public List<Track> tracks() {
            return Collections.singletonList(new Track(item.headers.get("Account"), AUDIO, "", "", true, true));
        }
        @Override public boolean select(String id) { return tracks().get(0).id.equals(id); }
        @Override public boolean canAuto(int type) { return type == AUDIO && "b".equals(item.headers.get("Account")); }
        @Override public boolean auto(int type) { return canAuto(type); }
        int percent = -1;
        @Override public int getBufferedPercentage() { return percent; }
        @Override public long getNetSpeed() { return percent == 30 ? 3072L : 0L; }
        @Override public float getAppliedPlaybackSpeed() { return speed; }
        @Override public boolean isCacheFile() { return percent == 100; }
        @Override public int getVideoSarNum() { return percent == 30 ? 8 : 1; }
        @Override public int getVideoSarDen() { return percent == 30 ? 9 : 1; }
        PlaybackItem item;
        Listener events;
        Surface output;
        float left = 1, right = 1, speed = 1;
        int releases, stops, selects;
        boolean requested, muted;
        @Override public void setListener(Listener value) { events = value; }
        @Override public void setSurface(Surface value) { output = value; }
        @Override public boolean supportsVolume() { return true; }
        @Override public void setVolume(float l, float r) { left = l; right = r; }
        @Override public void setMuted(boolean value) { muted = value; }
        @Override public void setPlayWhenReady(boolean value) { requested = value; }
        @Override public void setSpeed(float value) { speed = value; }
        @Override public void select(PlaybackItem value, int index, boolean playWhenReady) {
            selects++;
            item = value;
            requested = playWhenReady;
        }
        @Override public void seekTo(long ms) {}
        @Override public long getCurrentPosition() { return 0; }
        @Override public long getDuration() { return 30000; }
        @Override public boolean isPlaying() { return requested; }
        @Override public void stop() { stops++; }
        @Override public void release() { releases++; }
    }
}
