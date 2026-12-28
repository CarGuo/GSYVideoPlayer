package com.shuyu.gsyvideoplayer.player;

import android.graphics.SurfaceTexture;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.PlaybackSnapshot;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowMediaPlayer;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import tv.danmaku.ijk.media.player.AndroidMediaPlayer;

import static org.junit.Assert.*;
import static org.robolectric.shadows.ShadowMediaPlayer.State.*;

/** 17.0.0: exercise the actual manager and adapter up to the platform boundary. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE, shadows = SystemPlayerManagerTest.Platform.class)
public class SystemPlayerManagerTest {
    @Implements(MediaPlayer.class)
    public static class Platform extends ShadowMediaPlayer {
        final List<Integer> seeks = new ArrayList<>();
        final List<Float> rates = new ArrayList<>();
        final List<Surface> outputs = new ArrayList<>();
        boolean autoResumeOnSetSurface;
        MediaDataSource stream;
        int width, height;

        @Override @Implementation protected int getVideoWidth() { return width; }
        @Override @Implementation protected int getVideoHeight() { return height; }

        @Implementation protected void setSurface(Surface surface) {
            outputs.add(surface);
            if (autoResumeOnSetSurface && surface != null && getState() == PREPARED) {
                start();
            }
        }

        @Implementation protected void setPlaybackParams(PlaybackParams params) {
            assertEquals(STARTED, getState());
            rates.add(params.getSpeed());
        }

        @Override @Implementation protected void setDataSource(MediaDataSource source) throws IOException {
            stream = source;
            super.setDataSource(source);
        }

        @Override @Implementation protected void seekTo(int ms) {
            seeks.add(ms);
            super.seekTo(ms);
        }
    }

    private static final class Manager extends GSYVideoBaseManager {
        Manager() {
            init();
            setLooper(Looper.getMainLooper());
            initContext(RuntimeEnvironment.getApplication());
            setPlaybackFactories(SystemPlayerManager.class, null);
        }
    }

    private Manager manager;
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface initial = new Surface(texture);

    @Before public void setUp() {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 100));
        manager = new Manager();
        manager.setDisplay(initial);
    }

    @After public void release() {
        manager.releaseMediaPlayer();
        idle();
        initial.release();
        texture.release();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void advance(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static Platform platform(Manager owner) {
        // Source resolution runs off the Looper. Do not advance simulated time until
        // the selected decoder is attached and prepareAsync has actually run.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            idle();
            if (System.nanoTime() > deadline) fail("No platform decoder");
            Thread.yield();
        } while (owner.getPlayer() == null || owner.getPlayer().getMediaPlayer() == null);
        AndroidMediaPlayer wrapper = (AndroidMediaPlayer) owner.getPlayer().getMediaPlayer();
        Platform player = Shadow.extract(wrapper.getInternalMediaPlayer());
        player.setInvalidStateBehavior(ShadowMediaPlayer.InvalidStateBehavior.ASSERT);
        assertEquals(PREPARING, player.getState());
        return player;
    }

    private static Platform prepare(Manager owner) {
        owner.prepare("file:///sample.mp4", null, false, 1f, false, null);
        owner.setPlaybackRequested(false);
        return platform(owner);
    }

    private static Platform playing(Manager owner) {
        Platform player = prepare(owner);
        advance(100);
        assertEquals(PREPARED, player.getState());
        owner.start();
        idle();
        assertEquals(STARTED, player.getState());
        return player;
    }

    @Test public void startWhilePreparingWaitsForPlatform() {
        Platform player = prepare(manager);
        manager.start();
        idle();
        assertEquals(PREPARING, player.getState());
        advance(100);
        assertEquals(STARTED, player.getState());
    }

    @Test public void directAdapterCommandsRespectPrepareAndRestoreIndependentChannels() {
        Platform player = prepare(manager);
        SystemPlayerManager adapter = (SystemPlayerManager) manager.getPlayer();
        player.width = 1920;
        player.height = 1080;
        assertFalse(adapter.isSurfaceSupportLockCanvas());
        assertEquals(0, adapter.getVideoWidth());
        assertEquals(0, adapter.getVideoHeight());
        adapter.setSpeed(1.5f, true);
        adapter.setNeedMute(true);
        adapter.setVolume(.75f, .2f);
        advance(100);
        assertEquals(PREPARED, player.getState());
        assertTrue(player.rates.isEmpty());
        assertEquals(1920, adapter.getVideoWidth());
        assertEquals(1080, adapter.getVideoHeight());
        assertEquals(0f, player.getLeftVolume(), 0f);
        assertEquals(0f, player.getRightVolume(), 0f);
        adapter.setNeedMute(false);
        assertEquals(.75f, player.getLeftVolume(), 0f);
        assertEquals(.2f, player.getRightVolume(), 0f);
        adapter.start();
        assertEquals(Arrays.asList(1.5f), player.rates);
        adapter.setSpeed(Float.NaN, false);
        assertEquals(Arrays.asList(1.5f), player.rates);
    }

    @Test public void releaseSurfaceDetachesOnlyTheManagersOutputAndKeepsTheDecoderAlive() {
        Platform player = playing(manager);
        SystemPlayerManager adapter = (SystemPlayerManager) manager.getPlayer();
        assertSame(initial, player.outputs.get(player.outputs.size() - 1));
        adapter.releaseSurface();
        assertNotSame(initial, player.outputs.get(player.outputs.size() - 1));
        assertTrue(initial.isValid());
        assertEquals(STARTED, player.getState());

        SurfaceTexture nextTexture = new SurfaceTexture(0);
        Surface next = new Surface(nextTexture);
        try {
            android.os.Message display = android.os.Message.obtain();
            display.obj = initial;
            adapter.showDisplay(display);
            adapter.getMediaPlayer().setSurface(next);
            adapter.releaseSurface();
            assertSame(next, player.outputs.get(player.outputs.size() - 1));
            assertTrue(next.isValid());
        } finally {
            adapter.getMediaPlayer().setSurface(null);
            next.release();
            nextTexture.release();
        }
    }

    @Test public void pauseWhilePreparingCancelsStart() {
        Platform player = prepare(manager);
        manager.start();
        idle();
        manager.pause();
        idle();
        advance(100);
        assertEquals(PREPARED, player.getState());
        assertFalse(manager.getPlaybackSnapshot().playRequested);
    }

    @Test public void completionDefersRateUntilExplicitReplay() {
        Platform player = playing(manager);
        player.invokeCompletionListener();
        manager.setSpeedPlaying(1.5f, false);
        idle();
        assertEquals(PLAYBACK_COMPLETED, player.getState());
        assertEquals(PlaybackSnapshot.Phase.ENDED, manager.getPlaybackSnapshot().phase);
        assertTrue(player.rates.isEmpty());
        manager.start();
        idle();
        Platform replay = platform(manager);
        assertNotSame(player, replay);
        assertEquals(END, player.getState());
        advance(100);
        assertEquals(STARTED, replay.getState());
        assertEquals(Arrays.asList(1.5f), replay.rates);
        assertTrue(player.rates.isEmpty());
        assertEquals(2, manager.getPlaybackSnapshot().playRound);
        manager.prepare("file:///another.mp4", null, false, 1f, false, null);
        platform(manager);
        assertEquals(1, manager.getPlaybackSnapshot().playRound);
    }

    @Test public void pausedRateAppliesOnceOnResume() {
        Platform player = playing(manager);
        manager.pause();
        idle();
        manager.setSpeed(1.2f, false);
        manager.setSpeedPlaying(1.5f, false);
        idle();
        assertTrue(player.rates.isEmpty());
        manager.start();
        idle();
        manager.setSpeedPlaying(1.5f, false);
        idle();
        assertEquals(Arrays.asList(1.5f), player.rates);
    }

    // 17.0.0. Controller.stop() retires an entire selection. Direct calls to the
    // published SystemPlayerManager must still reprepare its existing platform instance.
    @Test public void stoppedPlayerRepreparesWithoutSecondPreparedEvent() {
        Platform player = playing(manager);
        long events = manager.getPlaybackSnapshot().eventSeq;
        manager.getPlayer().stop();
        assertEquals(STOPPED, player.getState());
        manager.getPlayer().start();
        manager.getPlayer().start();
        assertEquals(PREPARING, player.getState());
        advance(100);
        assertEquals(STARTED, player.getState());
        assertEquals(events, manager.getPlaybackSnapshot().eventSeq);
    }

    @Test public void commandsDuringRestartKeepLastIntent() {
        Platform player = playing(manager);
        manager.getPlayer().stop();
        manager.getPlayer().start();
        manager.getPlayer().pause();
        advance(100);
        assertEquals(PREPARED, player.getState());
        manager.getPlayer().start();
        assertEquals(STARTED, player.getState());
        manager.getPlayer().stop();
        manager.getPlayer().start();
        manager.getPlayer().stop();
        advance(100);
        assertEquals(STOPPED, player.getState());
    }

    @Test public void hostCanSuppressPendingRestart() {
        Platform player = playing(manager);
        manager.getPlayer().stop();
        manager.getPlayer().start();
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.HOST, true);
        advance(100);
        assertEquals(PREPARED, player.getState());
    }

    @Test public void seekDuringRestartWaitsForPrepared() {
        Platform player = playing(manager);
        manager.getPlayer().stop();
        manager.getPlayer().start();
        manager.getPlayer().seekTo(1234);
        assertTrue(player.seeks.isEmpty());
        advance(100);
        assertEquals(Arrays.asList(1234), player.seeks);
    }

    @Test public void errorDuringRestartCancelsPendingStartAndRate() {
        Platform player = playing(manager);
        manager.getPlayer().stop();
        manager.getPlayer().start();
        manager.setSpeedPlaying(1.5f, false);
        idle();
        player.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO);
        advance(100);
        assertEquals(PlaybackSnapshot.Phase.ERROR, manager.getPlaybackSnapshot().phase);
        assertEquals(MediaPlayer.MEDIA_ERROR_UNKNOWN, manager.getPlaybackSnapshot().errorWhat);
        assertEquals(MediaPlayer.MEDIA_ERROR_IO, manager.getPlaybackSnapshot().errorExtra);
        assertTrue(player.rates.isEmpty());
        assertFalse(manager.isPlaying());
    }

    @Test public void rebindingDuringRestartForwardsOnlyTheNewestSurface() {
        Platform player = playing(manager);
        SurfaceTexture first = new SurfaceTexture(0), second = new SurfaceTexture(0);
        Surface a = new Surface(first), b = new Surface(second);
        try {
            manager.getPlayer().stop();
            manager.getPlayer().start();
            manager.setDisplay(a);
            idle();
            manager.setDisplay(b);
            idle();
            assertEquals(Arrays.asList(initial), player.outputs);
            advance(100);
            assertEquals(Arrays.asList(initial, b), player.outputs);
            assertEquals(STARTED, player.getState());
        } finally {
            manager.releaseSurface(b);
            idle();
            a.release();
            b.release();
            first.release();
            second.release();
        }
    }

    @Test public void releaseDuringRestartCancelsPendingSurfaceBeforeItReachesThePlatform() {
        Platform player = playing(manager);
        IPlayerManager adapter = manager.getPlayer();
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface pending = new Surface(texture);
        try {
            adapter.stop();
            adapter.start();
            assertEquals(PREPARING, player.getState());
            manager.setDisplay(pending);
            idle();
            adapter.releaseSurface();
            assertEquals(Arrays.asList(initial), player.outputs);
            advance(100);
            assertFalse(player.outputs.contains(pending));
            assertNotSame(initial, player.outputs.get(player.outputs.size() - 1));
            assertTrue(pending.isValid());
            assertEquals(STARTED, player.getState());
        } finally {
            pending.release();
            texture.release();
        }
    }

    @Test public void seekRangeDoesNotWrapAndNextRequestStillWorks() {
        Platform player = playing(manager);
        manager.seekTo((long) Integer.MAX_VALUE + 1);
        idle();
        assertTrue(player.seeks.isEmpty());
        assertFalse(manager.getPlaybackSnapshot().seeking);
        manager.seekTo(999);
        idle();
        assertEquals(Arrays.asList(999), player.seeks);
    }

    @Test public void seekBurstForwardsOnlyFirstAndLatest() {
        Platform player = playing(manager);
        player.setSeekDelay(-1);
        manager.seekTo(1000);
        idle();
        manager.seekTo(2000);
        idle();
        manager.seekTo(3000);
        idle();
        assertEquals(Arrays.asList(1000), player.seeks);
        player.invokeSeekCompleteListener();
        idle();
        assertEquals(Arrays.asList(1000, 3000), player.seeks);
        player.invokeSeekCompleteListener();
        idle();
        assertFalse(manager.getPlaybackSnapshot().seeking);
    }

    @Test public void liveSourceRejectsSeekWithoutFalseTimeoutOrLateCompletion() {
        Platform player = playing(manager);
        player.setSeekDelay(-1);
        manager.setTimeOut(8000, true);
        manager.seekTo(2000);
        idle();
        player.invokeInfoListener(MediaPlayer.MEDIA_INFO_NOT_SEEKABLE, 0);
        idle();
        assertFalse(manager.getPlaybackSnapshot().seeking);
        long events = manager.getPlaybackSnapshot().eventSeq;
        player.invokeSeekCompleteListener();
        idle();
        assertEquals(events, manager.getPlaybackSnapshot().eventSeq);
        manager.seekTo(3000);
        idle();
        advance(8010);
        assertEquals(Arrays.asList(2000), player.seeks);
        assertEquals(PlaybackSnapshot.Phase.READY, manager.getPlaybackSnapshot().phase);
        assertEquals(PlaybackSnapshot.Wait.NONE, manager.getPlaybackSnapshot().waitingFor);
    }

    @Test public void oldSurfaceReleaseCannotDetachTheReplacement() {
        Platform player = playing(manager);
        SurfaceTexture first = new SurfaceTexture(0), second = new SurfaceTexture(0);
        Surface a = new Surface(first), b = new Surface(second);
        try {
            manager.setDisplay(a);
            idle();
            manager.setDisplay(b);
            idle();
            manager.releaseSurface(a);
            idle();
            assertEquals(Arrays.asList(initial, a, b), player.outputs);
            assertEquals(3, manager.getPlaybackSnapshot().outputId);
        } finally {
            manager.releaseSurface(b);
            idle();
            a.release();
            b.release();
            first.release();
            second.release();
        }
    }

    @Test public void destroyedWindowCannotBeBoundAfterPrepareOrSurviveManagerDisposal() {
        Platform player = prepare(manager);
        Surface next = new Surface(texture);
        try {
            manager.releaseSurface(initial);
            assertFalse(player.outputs.contains(initial));
            manager.setDisplay(next);
            manager.releaseSurface(initial);
            advance(100);
            assertEquals(Arrays.asList(next), player.outputs);
            manager.releaseMediaPlayer();
            // The decoder release may be queued. The borrowed output cannot be.
            assertNotSame(next, player.outputs.get(player.outputs.size() - 1));
            assertTrue(next.isValid());
        } finally { next.release(); }
    }

    @Test public void simultaneousPlayersOwnTheirLifecycles() {
        Manager other = new Manager();
        other.setDisplay(initial);
        try {
            Platform a = playing(manager);
            Platform b = playing(other);
            assertNotEquals(manager.getPlaybackSnapshot().sessionId, other.getPlaybackSnapshot().sessionId);
            manager.pause();
            idle();
            assertEquals(PAUSED, a.getState());
            manager.releaseMediaPlayer();
            idle();
            assertEquals(STARTED, b.getState());
        } finally {
            other.releaseMediaPlayer();
            idle();
        }
    }

    @Test public void streamBypassesUriAndReadsOnDemand() throws Exception {
        checkStream(false);
    }

    @Test public void streamAlsoBypassesHttpCache() throws Exception {
        checkStream(true);
    }

    private void checkStream(boolean cache) throws Exception {
        byte[] bytes = { 1, 2, 3, 4, 5 };
        ByteArrayInputStream input = new ByteArrayInputStream(bytes);
        BufferedInputStream stream = new BufferedInputStream(input);
        manager.prepare(stream, null, false, 1f, cache, null);
        Platform player = platform(manager);
        assertNotNull(player.stream);
        assertEquals(bytes.length, input.available());
        FutureTask<Void> read = new FutureTask<>(() -> {
            byte[] result = new byte[2];
            assertEquals(2, player.stream.readAt(3, result, 0, 2));
            assertArrayEquals(new byte[]{4, 5}, result);
            assertEquals(2, player.stream.readAt(0, result, 0, 2));
            assertArrayEquals(new byte[]{1, 2}, result);
            return null;
        });
        new Thread(read).start();
        read.get(5, TimeUnit.SECONDS);
        manager.releaseMediaPlayer();
        idle();
        assertThrows(IOException.class, stream::read);
    }

    @Test public void videoSizeAndResetRespectPlatformStateMachine() {
        Platform player = prepare(manager);
        assertEquals(0, manager.getVideoWidth());
        assertEquals(0, manager.getVideoHeight());
        advance(100);
        assertEquals(PREPARED, player.getState());
        SurfaceTexture tex = new SurfaceTexture(0);
        Surface surface = new Surface(tex);
        try {
            // Simulate #3649 device auto-resuming on setSurface while READY (before start()).
            SystemMediaPlayer adapter = (SystemMediaPlayer) ownerPlayer(manager);
            adapter.start();
            assertEquals(STARTED, player.getState());
            adapter.reset();
            assertEquals(IDLE, player.getState());
            assertEquals(0, adapter.getVideoWidth());
            assertEquals(0, adapter.getVideoHeight());
            adapter.setDataSource("file:///sample.mp4");
            adapter.prepareAsync();
            advance(100);
            assertEquals(PREPARED, player.getState());
            player.autoResumeOnSetSurface = true;
            adapter.setSurface(surface);
            assertEquals(PAUSED, player.getState());
            adapter.release();
            assertEquals(0, adapter.getVideoWidth());
            assertEquals(0, adapter.getVideoHeight());
        } catch (IOException unexpected) {
            throw new AssertionError(unexpected);
        } finally {
            surface.release();
            tex.release();
        }
    }

    private static tv.danmaku.ijk.media.player.IMediaPlayer ownerPlayer(Manager owner) {
        return owner.getPlayer().getMediaPlayer();
    }
}
