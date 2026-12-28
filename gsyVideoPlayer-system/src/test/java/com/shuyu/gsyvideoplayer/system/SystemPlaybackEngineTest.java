package com.shuyu.gsyvideoplayer.system;

import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Looper;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowMediaPlayer;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;
import static org.robolectric.shadows.ShadowMediaPlayer.State.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = SystemPlaybackEngineTest.Platform.class)
public class SystemPlaybackEngineTest {
    @Implements(MediaPlayer.class)
    public static class Platform extends ShadowMediaPlayer {
        static volatile Platform instance;
        volatile float applied;
        volatile boolean refuseSpeed;
        volatile int mode = -1;
        volatile int seeks;
        volatile long target = -1;
        volatile boolean rejectSeek;
        volatile float gain;
        volatile Surface output;
        volatile MediaPlayer.OnErrorListener error;
        @Override @Implementation protected void setOnErrorListener(MediaPlayer.OnErrorListener value) {
            super.setOnErrorListener(value);
            error = value;
        }
        volatile MediaPlayer.OnBufferingUpdateListener progress;
        @Implementation protected void setOnBufferingUpdateListener(MediaPlayer.OnBufferingUpdateListener value) {
            progress = value;
        }
        @Override @Implementation protected int getVideoWidth() { return 1280; }
        @Override @Implementation protected int getVideoHeight() { return 720; }
        @Override @Implementation protected void setVolume(float left, float right) {
            super.setVolume(left, right);
            gain = left;
        }
        @Implementation protected void setSurface(Surface surface) {
            if (getState() == PAUSED && output != null && output != surface) setCurrentPosition(0);
            output = surface;
        }
        @Override @Implementation protected void seekTo(long ms, int mode) {
            if (rejectSeek) throw new IllegalStateException("Device refused seek");
            super.seekTo(ms, mode);
            // Simulate a device that starts as soon as a paused frame is replaced.
            if (getState() == PAUSED) start();
            this.mode = mode;
            target = ms;
            seeks++;
        }
        @Override @Implementation protected void prepareAsync() {
            super.prepareAsync();
            instance = this;
        }
        @Implementation protected void setPlaybackParams(PlaybackParams params) {
            assertEquals(STARTED, getState());
            if (refuseSpeed && params.getSpeed() != 1f) throw new UnsupportedOperationException();
            applied = params.getSpeed();
        }
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < limit);
        fail("Unexpected player state");
    }

    @Test public void rejectedPlatformOperationsKeepPreparingPlayingAndPausedSeekAlive() throws Exception {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 5000));
        SystemPlaybackEngine engine = new SystemPlaybackEngine(RuntimeEnvironment.getApplication());
        int[] errors = {0}, rejected = {0}, completed = {0};
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                assertTrue(cause instanceof PlaybackEngine.CodedFailure);
                assertEquals(1, ((PlaybackEngine.CodedFailure) cause).what());
                assertEquals(-1004, ((PlaybackEngine.CodedFailure) cause).extra());
                errors[0]++;
            }
            @Override public void onSeekRejected(PlaybackItem item, Throwable cause) { rejected[0]++; }
            @Override public void onSeekComplete(PlaybackItem item) { completed[0]++; }
        });
        try {
            Platform.instance = null;
            engine.select(new PlaybackItem("clip", "file:///sample.mp4"), 0, true);
            await(() -> Platform.instance != null);
            Platform device = Platform.instance;
            assertTrue(device.error.onError(null, -38, 1));
            device.invokePreparedListener();
            await(engine::isPlaying);
            assertTrue(device.error.onError(null, 38, 2));
            engine.setPlayWhenReady(false);
            await(() -> device.getState() == PAUSED);
            device.setSeekDelay(-1);
            engine.seekTo(1500);
            await(() -> device.seeks == 1);
            assertTrue(device.error.onError(null, -38, 3));
            await(() -> rejected[0] == 1);
            assertEquals(0, errors[0]);
            assertFalse(engine.isPlaying());
            assertTrue(engine.isSeekable());
            engine.seekTo(3250);
            await(() -> device.seeks == 2);
            device.invokeSeekCompleteListener();
            await(() -> completed[0] == 1);
            engine.setPlayWhenReady(true);
            await(engine::isPlaying);
            assertTrue(device.error.onError(null, 1, -1004));
            await(() -> errors[0] == 1 && device.getState() == END);
        } finally {
            engine.release();
            ShadowMediaPlayer.resetStaticState();
        }
    }

    @Test public void rejectedRateRestoresNormalSpeedAndOnlyDisablesThisSelection() throws Exception {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 5000));
        PlaybackItem item = new PlaybackItem("a", "file:///sample.mp4");
        SystemPlaybackEngine engine = new SystemPlaybackEngine(RuntimeEnvironment.getApplication());
        int[] failures = {0};
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onSpeedRejected(PlaybackItem item, Throwable reason) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                failures[0]++;
            }
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                throw new AssertionError(cause);
            }
        });
        try {
            engine.setSpeed(1.5f);
            Platform.instance = null;
            engine.select(item, 0, true);
            await(() -> Platform.instance != null);
            Platform first = Platform.instance;
            first.invokePreparedListener();
            await(() -> first.applied == 1.5f && engine.isPlaying());
            first.refuseSpeed = true;
            engine.setSpeed(2f);
            await(() -> failures[0] == 1);
            assertEquals(1f, first.applied, 0);
            assertTrue(engine.isPlaying());
            assertFalse(engine.supportsSpeed());
            assertThrows(UnsupportedOperationException.class, () -> engine.setSpeed(1.5f));
            engine.select(item, 0, true);
            await(() -> Platform.instance != first);
            assertTrue(engine.supportsSpeed());
            Platform.instance.invokePreparedListener();
            await(engine::isPlaying);
            engine.setSpeed(1.25f);
            await(() -> Platform.instance.applied == 1.25f);
            assertEquals(1, failures[0]);
        } finally {
            engine.release();
            ShadowMediaPlayer.resetStaticState();
        }
    }

    @Test public void stopWhilePreparingCancelsNativeWorkAndPausedSpeedDoesNotAutostart() throws Exception {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 5000));
        PlaybackItem item = new PlaybackItem("a", "file:///sample.mp4");
        SystemPlaybackEngine engine = new SystemPlaybackEngine(RuntimeEnvironment.getApplication());
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                throw new AssertionError(cause);
            }
        });
        try {
            Platform.instance = null;
            engine.select(item, 0, true);
            await(() -> Platform.instance != null);
            Platform first = Platform.instance;
            engine.stop();
            await(() -> first.getState() == END);
            engine.select(item, 0, false);
            await(() -> Platform.instance != first);
            Platform second = Platform.instance;
            engine.setSpeed(1.5f);
            second.invokePreparedListener();
            await(() -> engine.getDuration() == 12000);
            assertEquals(PREPARED, second.getState());
            assertEquals(0, second.applied, 0);
            engine.setPlayWhenReady(true);
            await(engine::isPlaying);
            assertEquals(1.5f, second.applied, 0);
            engine.setPlayWhenReady(false);
            await(() -> second.getState() == PAUSED);
            second.setSeekDelay(-1);
            engine.seekTo(2000);
            await(() -> second.mode == MediaPlayer.SEEK_CLOSEST);
            second.invokeSeekCompleteListener();
            await(() -> engine.getCurrentPosition() == 2000 && second.getState() == PAUSED);
            engine.setSpeed(2f);
            assertFalse(engine.isPlaying());
            assertEquals(1.5f, second.applied, 0);
            engine.setPlayWhenReady(true);
            await(() -> second.applied == 2f && engine.isPlaying());
        } finally {
            engine.release();
            ShadowMediaPlayer.resetStaticState();
        }
    }

    /** 17.0.0. The shadow rewinds a paused video on Surface replacement, as seen on Android 13. */
    private static final class Handoff implements AutoCloseable {
        final SurfaceTexture first = new SurfaceTexture(0), second = new SurfaceTexture(0);
        final Surface a = new Surface(first), b = new Surface(second);
        final SystemPlaybackEngine engine = new SystemPlaybackEngine(RuntimeEnvironment.getApplication());
        Platform device;
        int userSeeks, rejected;
        float marker = .5f;

        void open(boolean live) throws Exception {
            ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 5000));
            engine.setListener(new PlaybackEngine.Listener() {
                @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                    throw new AssertionError(cause);
                }
                @Override public void onSeekComplete(PlaybackItem item) { userSeeks++; }
                @Override public void onSeekRejected(PlaybackItem item, Throwable reason) { rejected++; }
            });
            Platform.instance = null;
            engine.setSurface(a);
            engine.select(new PlaybackItem.Builder("source", "file:///clip.mp4").live(live).build(), 0, true);
            await(() -> Platform.instance != null);
            device = Platform.instance;
            assertNull("No borrowed output while setSurface is unsafe", device.output);
            device.invokePreparedListener();
            await(engine::isPlaying);
            engine.setPlayWhenReady(false);
            await(() -> device.getState() == PAUSED);
            assertSame(a, device.output);
            device.setSeekDelay(-1);
            device.setCurrentPosition(3471);
        }

        /** Serialize the assertion behind the driver's async command, even when no seek is expected. */
        void settled() throws Exception {
            marker += .05f;
            engine.setVolume(marker, marker);
            await(() -> device.gain == marker);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }

        @Override public void close() {
            engine.release();
            a.release();
            b.release();
            first.release();
            second.release();
            ShadowMediaPlayer.resetStaticState();
        }
    }

    @Test public void bufferEventsBelongToOneAttemptAndLocalFilesAreNotCacheHits() throws Exception {
        try (Handoff f = new Handoff()) {
            f.open(false);
            PlaybackMetrics metrics = f.engine.capability(PlaybackMetrics.class);
            assertNotNull(metrics);
            assertEquals(-1, metrics.getBufferedPercentage());
            assertFalse(metrics.isCacheFile());
            assertEquals(0, metrics.getNetSpeed());
            assertEquals(1, metrics.getVideoSarNum());
            assertEquals(1, metrics.getVideoSarDen());
            MediaPlayer.OnBufferingUpdateListener old = f.device.progress;
            old.onBufferingUpdate(null, 36);
            assertEquals(36, metrics.getBufferedPercentage());
            f.engine.stop();
            assertEquals(-1, metrics.getBufferedPercentage());
            f.open(true);
            old.onBufferingUpdate(null, 100);
            assertEquals(-1, metrics.getBufferedPercentage());
            f.device.progress.onBufferingUpdate(null, 15);
            assertEquals(15, metrics.getBufferedPercentage());
        }
    }

    @Test public void directOutputSwapRestoresPausedPositionWithoutReportingUserSeek() throws Exception {
        try (Handoff f = new Handoff()) {
            f.open(false);
            f.engine.setSurface(f.b);
            f.settled();
            assertSame(f.b, f.device.output);
            assertEquals(1, f.device.seeks);
            assertEquals(3471L, f.device.target);
            f.device.invokeSeekCompleteListener();
            await(() -> f.engine.getCurrentPosition() == 3471 && f.device.getState() == PAUSED);
            f.settled();
            assertEquals(0, f.userSeeks);
            assertEquals(0, f.rejected);
            assertFalse(f.engine.isPlaying());
        }
    }

    @Test public void detachThenUserSeekSupersedesTheOldOutputPosition() throws Exception {
        try (Handoff f = new Handoff()) {
            f.open(false);
            f.engine.setSurface(null);
            f.settled();
            assertNull(f.device.output);
            f.engine.seekTo(7355);
            await(() -> f.device.seeks == 1);
            f.device.invokeSeekCompleteListener();
            await(() -> f.userSeeks == 1);
            f.engine.setSurface(f.b);
            f.settled();
            assertEquals(1, f.device.seeks);
            assertEquals(7355L, f.engine.getCurrentPosition());
            assertEquals(PAUSED, f.device.getState());
        }
    }

    @Test public void scrubQueuedDuringHandoffReceivesOnePublicAcknowledgement() throws Exception {
        try (Handoff f = new Handoff()) {
            f.open(false);
            f.engine.setSurface(null);
            f.settled();
            f.engine.setSurface(f.b);
            await(() -> f.device.seeks == 1);
            f.engine.seekTo(5600);
            f.engine.seekTo(6400);
            f.settled();
            assertEquals(1, f.device.seeks);
            f.device.invokeSeekCompleteListener();
            await(() -> f.device.seeks == 2);
            assertEquals(6400L, f.device.target);
            assertEquals(0, f.userSeeks);
            f.device.invokeSeekCompleteListener();
            await(() -> f.userSeeks == 1);
            assertEquals(6400L, f.engine.getCurrentPosition());
            assertEquals(PAUSED, f.device.getState());
        }
    }

    @Test public void liveWithDurationNeverRewindsToAnOldWindowOnSurfaceSwap() throws Exception {
        try (Handoff f = new Handoff()) {
            f.open(true);
            f.engine.setSurface(f.b);
            f.settled();
            assertSame(f.b, f.device.output);
            assertEquals(0, f.device.seeks);
            assertEquals(0, f.userSeeks);
            assertFalse(f.engine.isPlaying());
        }
    }

    @Test public void failedInternalRestoreDoesNotReportARejectedUserCommand() throws Exception {
        try (Handoff f = new Handoff()) {
            f.open(false);
            f.device.rejectSeek = true;
            f.engine.setSurface(f.b);
            f.settled();
            assertEquals(0, f.rejected);
            assertEquals(0, f.userSeeks);
            f.device.rejectSeek = false;
            f.engine.seekTo(2900);
            await(() -> f.device.target == 2900);
            f.device.invokeSeekCompleteListener();
            await(() -> f.userSeeks == 1);
            assertEquals(2900, f.engine.getCurrentPosition());
        }
    }
}
