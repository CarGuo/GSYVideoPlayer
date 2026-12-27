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

/** Post-16.0.0: exercise the actual manager and adapter up to the platform boundary. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = SystemPlayerManagerTest.Platform.class)
public class SystemPlayerManagerTest {
    @Implements(MediaPlayer.class)
    public static class Platform extends ShadowMediaPlayer {
        final List<Integer> seeks = new ArrayList<>();
        final List<Float> rates = new ArrayList<>();
        final List<Surface> outputs = new ArrayList<>();
        boolean autoResumeOnSetSurface;
        MediaDataSource stream;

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
            initContext(RuntimeEnvironment.getApplication());
            setPlaybackFactories(SystemPlayerManager.class, null);
        }
    }

    private Manager manager;

    @Before public void setUp() {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 100));
        manager = new Manager();
    }

    @After public void release() {
        manager.releaseMediaPlayer();
        idle();
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void advance(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static Platform platform(Manager owner) {
        idle();
        AndroidMediaPlayer wrapper = (AndroidMediaPlayer) owner.getPlayer().getMediaPlayer();
        Platform player = Shadow.extract(wrapper.getInternalMediaPlayer());
        player.setInvalidStateBehavior(ShadowMediaPlayer.InvalidStateBehavior.ASSERT);
        assertEquals(PREPARING, player.getState());
        return player;
    }

    private static Platform prepare(Manager owner) {
        owner.prepare("file:///sample.mp4", null, false, 1f, false, null);
        return platform(owner);
    }

    private static Platform playing(Manager owner) {
        Platform player = prepare(owner);
        advance(100);
        assertEquals(PREPARED, player.getState());
        owner.start();
        assertEquals(STARTED, player.getState());
        return player;
    }

    @Test public void startWhilePreparingWaitsForPlatform() {
        Platform player = prepare(manager);
        manager.start();
        assertEquals(PREPARING, player.getState());
        advance(100);
        assertEquals(STARTED, player.getState());
    }

    @Test public void pauseWhilePreparingCancelsStart() {
        Platform player = prepare(manager);
        manager.start();
        manager.pause();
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
        assertEquals(Arrays.asList(1.5f), player.rates);
        assertEquals(2, manager.getPlaybackSnapshot().playRound);
    }

    @Test public void pausedRateAppliesOnceOnResume() {
        Platform player = playing(manager);
        manager.pause();
        manager.setSpeed(1.2f, false);
        manager.setSpeedPlaying(1.5f, false);
        assertTrue(player.rates.isEmpty());
        manager.start();
        manager.setSpeedPlaying(1.5f, false);
        assertEquals(Arrays.asList(1.5f), player.rates);
    }

    @Test public void stoppedPlayerRepreparesWithoutSecondPreparedEvent() {
        Platform player = playing(manager);
        long events = manager.getPlaybackSnapshot().eventSeq;
        manager.stop();
        assertEquals(STOPPED, player.getState());
        manager.start();
        manager.start();
        assertEquals(PREPARING, player.getState());
        advance(100);
        assertEquals(STARTED, player.getState());
        assertEquals(events, manager.getPlaybackSnapshot().eventSeq);
    }

    @Test public void commandsDuringRestartKeepLastIntent() {
        Platform player = playing(manager);
        manager.stop();
        manager.start();
        manager.pause();
        advance(100);
        assertEquals(PREPARED, player.getState());
        manager.start();
        assertEquals(STARTED, player.getState());
        manager.stop();
        manager.start();
        manager.stop();
        advance(100);
        assertEquals(STOPPED, player.getState());
    }

    @Test public void hostCanSuppressPendingRestart() {
        Platform player = playing(manager);
        manager.stop();
        manager.start();
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.HOST, true);
        advance(100);
        assertEquals(PREPARED, player.getState());
    }

    @Test public void seekDuringRestartWaitsForPrepared() {
        Platform player = playing(manager);
        manager.stop();
        manager.start();
        manager.seekTo(1234);
        assertTrue(player.seeks.isEmpty());
        advance(100);
        assertEquals(Arrays.asList(1234), player.seeks);
    }

    @Test public void errorDuringRestartCancelsPendingStartAndRate() {
        Platform player = playing(manager);
        manager.stop();
        manager.start();
        manager.setSpeedPlaying(1.5f, false);
        player.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, MediaPlayer.MEDIA_ERROR_IO);
        advance(100);
        assertEquals(PlaybackSnapshot.Phase.ERROR, manager.getPlaybackSnapshot().phase);
        assertEquals(MediaPlayer.MEDIA_ERROR_IO, manager.getPlaybackSnapshot().errorExtra);
        assertTrue(player.rates.isEmpty());
        assertFalse(manager.isPlaying());
    }

    @Test public void rebindingDuringRestartForwardsOnlyTheNewestSurface() {
        Platform player = playing(manager);
        SurfaceTexture first = new SurfaceTexture(0), second = new SurfaceTexture(0);
        Surface a = new Surface(first), b = new Surface(second);
        try {
            manager.stop();
            manager.start();
            manager.setDisplay(a);
            manager.setDisplay(b);
            assertTrue(player.outputs.isEmpty());
            advance(100);
            assertEquals(Arrays.asList(b), player.outputs);
            assertEquals(STARTED, player.getState());
        } finally {
            manager.releaseSurface(b);
            a.release();
            b.release();
            first.release();
            second.release();
        }
    }

    @Test public void seekRangeDoesNotWrapAndNextRequestStillWorks() {
        Platform player = playing(manager);
        manager.seekTo((long) Integer.MAX_VALUE + 1);
        idle();
        assertTrue(player.seeks.isEmpty());
        assertFalse(manager.getPlaybackSnapshot().seeking);
        manager.seekTo(999);
        assertEquals(Arrays.asList(999), player.seeks);
    }

    @Test public void seekBurstForwardsOnlyFirstAndLatest() {
        Platform player = playing(manager);
        player.setSeekDelay(-1);
        manager.seekTo(1000);
        manager.seekTo(2000);
        manager.seekTo(3000);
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
        player.invokeInfoListener(MediaPlayer.MEDIA_INFO_NOT_SEEKABLE, 0);
        idle();
        assertFalse(manager.getPlaybackSnapshot().seeking);
        long events = manager.getPlaybackSnapshot().eventSeq;
        player.invokeSeekCompleteListener();
        idle();
        assertEquals(events, manager.getPlaybackSnapshot().eventSeq);
        manager.seekTo(3000);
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
            manager.setDisplay(b);
            manager.releaseSurface(a);
            assertEquals(Arrays.asList(a, b), player.outputs);
            assertEquals(2, manager.getPlaybackSnapshot().outputId);
        } finally {
            manager.releaseSurface(b);
            a.release();
            b.release();
            first.release();
            second.release();
        }
    }

    @Test public void simultaneousPlayersOwnTheirLifecycles() {
        Manager other = new Manager();
        try {
            Platform a = playing(manager);
            Platform b = playing(other);
            assertNotEquals(manager.getPlaybackSnapshot().sessionId, other.getPlaybackSnapshot().sessionId);
            manager.pause();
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
