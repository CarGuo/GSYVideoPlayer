package com.shuyu.gsyvideoplayer.core;

import android.app.Application;
import android.media.AudioManager;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import static com.shuyu.gsyvideoplayer.core.PlaybackController.Command.*;
import android.graphics.SurfaceTexture;
import android.os.SystemClock;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PreloadingEngine;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

/** Post-16.0.0. Exercise the public queue and output contract with actual Android Surface objects. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public class PlaybackControllerTest {
    private final PlaybackItem a = item("a"), b = item("b"), c = item("c");
    private final Recorder engine = new Recorder();
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface surface = new Surface(texture);
    private PlaybackController queue;

    private static PlaybackItem item(String account) {
        // Equal IDs and URLs are intentional. They cannot authenticate a callback or a preload.
        return new PlaybackItem("id", "https://fixture.invalid/video.mp4",
            Collections.singletonMap("X-Account", account), false, null, null, false);
    }

    @Before public void open() {
        queue = new PlaybackController(engine, Arrays.asList(a, b, c));
        queue.setSurface(surface);
        queue.setForeground(true);
    }

    @After public void release() {
        queue.close();
        surface.release();
        texture.release();
    }

    private void start(int index) {
        queue.setPreloadDurationMs(1200);
        queue.select(index);
        engine.events.onReady(engine.playing);
        engine.events.onFirstFrame(engine.playing);
    }

    @Test public void audioOnlySelectionBypassesMissingOutputWithoutLeakingToTheNextVideo() {
        queue.setSurface(null);
        queue.select(0);
        engine.events.onReady(a);
        assertFalse(engine.play);
        queue.setAudioFocus(false);
        engine.events.onAudioReady(a);
        assertFalse(engine.play);
        queue.setAudioFocus(true);
        assertTrue(engine.play);
        queue.setSurface(surface);
        queue.detachSurface(surface);
        assertTrue(engine.play);
        queue.select(1);
        engine.events.onReady(b);
        assertFalse(engine.play);
        engine.events.onAudioReady(a);
        assertFalse(engine.play);
        queue.setSurface(surface);
        assertTrue(engine.play);
    }

    @Test public void snapshotFollowsActualDecoderBufferAndRetriesWithoutTrustingPreferences() {
        String[] decoder = { "MediaCodec/c2.android.avc.decoder" };
        int[] buffered = { 35 };
        queue.install(VideoDecoderInfo.class, () -> decoder[0], () -> {});
        queue.install(PlaybackMetrics.class, new PlaybackMetrics() {
            @Override public int getBufferedPercentage() { return buffered[0]; }
            @Override public long getNetSpeed() { return 0; }
            @Override public int getVideoSarNum() { return 1; }
            @Override public int getVideoSarDen() { return 1; }
            @Override public boolean isCacheFile() { return false; }
        }, () -> {});
        start(0);
        assertFalse(queue.getPlaybackSnapshot().hardwareDecoderObserved);
        assertEquals(35, queue.getPlaybackSnapshot().bufferedPercent);
        decoder[0] = "MediaCodec/c2.vendor.avc.decoder";
        buffered[0] = 97;
        assertTrue(queue.getPlaybackSnapshot().hardwareDecoderObserved);
        assertEquals(97, queue.getPlaybackSnapshot().bufferedPercent);
        decoder[0] = "avcodec/h264";
        assertTrue(queue.getPlaybackSnapshot().hardwareDecoderObserved);
        engine.events.onError(a, new com.shuyu.gsyvideoplayer.core.engine.DecoderFailure(
            "test", 1, -1004, null), false);
        assertEquals(1, queue.getPlaybackSnapshot().errorWhat);
        assertEquals(-1004, queue.getPlaybackSnapshot().errorExtra);
        long seq = queue.getPlaybackSnapshot().eventSeq;
        queue.play();
        assertEquals(2, queue.getPlaybackSnapshot().attemptId);
        assertTrue(queue.getPlaybackSnapshot().eventSeq > seq);
        assertEquals(1, queue.getPlaybackSnapshot().playRound);
        engine.events.onReady(a);
        engine.events.onEnded(a);
        queue.play();
        assertEquals(3, queue.getPlaybackSnapshot().attemptId);
        assertEquals(2, queue.getPlaybackSnapshot().playRound);
        queue.select(1);
        assertEquals(1, queue.getPlaybackSnapshot().attemptId);
        assertFalse(queue.getPlaybackSnapshot().hardwareDecoderObserved);
    }

    @Test public void headlessAudioStillHonoursForegroundFocusPauseAndOutputPolicy() {
        queue.setSurface(null);
        queue.setSurfaceRequired(false);
        queue.select(0);
        assertTrue(engine.play);
        engine.events.onReady(a);
        engine.events.onAudioReady(a);
        queue.setSurface(surface);
        queue.detachSurface(surface);
        assertTrue(engine.play);
        queue.setAudioFocus(false);
        assertFalse(engine.play);
        queue.setForeground(false);
        queue.setAudioFocus(true);
        assertFalse(engine.play);
        queue.setForeground(true);
        assertTrue(engine.play);
        queue.setSurfaceRequired(true);
        assertFalse(engine.play);
        queue.pause();
        queue.setSurfaceRequired(false);
        assertFalse(engine.play);
    }

    @Test public void foregroundOwnersAreIndependentEvenWhenEqualAndRemovedInReverseOrder() {
        Object page = new String("host"), dialog = new String("host");
        queue.setForeground(false);
        queue.setForeground(page, true);
        start(0);
        queue.setForeground(dialog, true);
        queue.setForeground(dialog, false);
        queue.setForeground(dialog, false);
        assertTrue(engine.play);
        queue.setForeground(page, false);
        assertFalse(engine.play);
    }

    @Test public void releaseSnapshotHasNoCommandsAndDoesNotReenterOrdinaryObservers() {
        start(0);
        List<PlaybackController.State> snapshots = new ArrayList<>();
        queue.addObserver(state -> assertSame(a, queue.getCurrentItem()));
        queue.onRelease(() -> fail("retired subscription")).close();
        queue.onRelease(() -> snapshots.add(queue.stateOrReleased()));
        queue.close();
        queue.close();
        assertEquals(1, snapshots.size());
        assertTrue(snapshots.get(0).stopped);
        assertEquals(-1, snapshots.get(0).index);
        assertEquals(0, snapshots.get(0).itemCount);
        assertTrue(snapshots.get(0).availableCommands.isEmpty());
        assertThrows(IllegalStateException.class, queue::state);
        queue.onRelease(() -> snapshots.add(queue.stateOrReleased()));
        assertEquals(2, snapshots.size());
    }

    @Test public void seekTimeoutSettlesPausedPlaybackAndDoesNotAffectTheNextAttempt() {
        queue.setPrepareTimeoutMs(100);
        start(0);
        queue.pause();
        queue.seekTo(210);
        assertTrue(queue.state().seeking);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(110));
        assertFalse(queue.state().seeking);
        assertTrue(queue.state().seekError instanceof java.util.concurrent.TimeoutException);
        assertNull(queue.state().error);
        assertFalse(engine.play);
        queue.seekTo(330);
        engine.events.onSeekComplete(a);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(110));
        assertFalse(queue.state().seeking);
        assertNull(queue.state().seekError);
        assertEquals(330, engine.position);
    }

    @Test public void liveSeekIsRejectedBeforeAndAfterReadyWithoutTouchingTheDriver() {
        PlaybackItem live = new PlaybackItem.Builder("live", "https://example.invalid/live").live(true).build();
        queue.setMediaItem(live);
        queue.seekTo(200);
        assertEquals(0, engine.position);
        assertFalse(queue.state().seeking);
        engine.events.onReady(live);
        queue.seekTo(400);
        assertEquals(0, engine.position);
        assertFalse(queue.state().can(SEEK));
        assertTrue(queue.state().seekError instanceof UnsupportedOperationException);
        assertTrue(engine.play);
    }

    @Test public void lateTextureFrameRestartsPreloadOnlyForItsReadySelectionAndOutput() {
        queue.setPreloadDurationMs(1200);
        queue.select(0);
        long previous = queue.state().selection;
        queue.select(1);
        long current = queue.state().selection;
        queue.reportPresentedFrame(current, surface);
        engine.events.onReady(b);
        queue.reportPresentedFrame(previous, surface);
        assertNull(engine.next);
        Surface other = new Surface(texture);
        try {
            queue.reportPresentedFrame(current, other);
            assertEquals(-1, queue.state().firstFrameMs);
            queue.setSurface(null);
            queue.reportPresentedFrame(current, surface);
            queue.setSurface(other);
            queue.reportPresentedFrame(current, surface);
            assertNull(engine.next);
            queue.reportPresentedFrame(current, other);
            long first = queue.state().firstFrameMs;
            assertTrue(first >= 0);
            assertSame(c, engine.next);
            ShadowSystemClock.advanceBy(Duration.ofMillis(20));
            engine.events.onFirstFrame(b);
            assertEquals(first, queue.state().firstFrameMs);
            queue.close();
            queue.reportPresentedFrame(current, other);
        } finally {
            other.release();
        }
    }

    @Test public void onlyARealFirstFrameAndReadyAllowPreloadingAndSelectionTakesItBeforeCancellation() {
        queue.setPreloadDurationMs(1200);
        long start = SystemClock.elapsedRealtime();
        queue.select(0);
        engine.events.onReady(a);
        assertTrue(queue.state().ready);
        assertEquals(-1, queue.state().firstFrameMs);
        assertNull(engine.next);
        ShadowSystemClock.advanceBy(Duration.ofMillis(35));
        engine.events.onFirstFrame(a);
        long elapsed = SystemClock.elapsedRealtime() - start;
        assertEquals(elapsed, queue.state().firstFrameMs);
        assertSame(b, engine.next);
        assertEquals(1200, engine.durationMs);
        ShadowSystemClock.advanceBy(Duration.ofMillis(30));
        engine.events.onFirstFrame(a);
        assertEquals(elapsed, queue.state().firstFrameMs);
        engine.events.onPreloaded(item("b"));
        assertFalse(queue.state().preloaded);
        engine.events.onPreloaded(b);
        assertTrue(queue.state().preloaded);

        queue.select(1);
        queue.select(1);
        assertEquals(Arrays.asList("select 0", "load 1", "select 1"), engine.calls);
        assertSame(b, engine.taken);
        assertTrue(queue.state().warmSelection);
        assertEquals(2, queue.state().selection);
        assertFalse(queue.state().ready);
        assertEquals(-1, queue.state().firstFrameMs);
        engine.events.onFirstFrame(b);
        assertNull(engine.next);
        engine.events.onReady(b);
        assertSame(c, engine.next);
    }

    @Test public void appendUpdatesOnlyThePredictionWithoutInterruptingTheLastPlayingVideo() {
        start(2);
        assertSame(b, engine.next);
        long selection = queue.state().selection;
        PlaybackItem d = new PlaybackItem("d", "https://fixture.invalid/d.mp4");
        List<PlaybackItem> page = new ArrayList<>(Collections.singletonList(d));
        queue.append(page);
        page.clear();
        assertEquals(4, queue.state().itemCount);
        assertEquals(selection, queue.state().selection);
        assertSame(c, engine.playing);
        assertSame(d, engine.next);
        assertThrows(IllegalArgumentException.class, () -> queue.append(Arrays.asList(a, null)));
        assertEquals(4, queue.state().itemCount);
        queue.select(3);
        assertSame(d, engine.taken);
    }

    @Test public void sequentialModeWrapsAndKeepsNextSourceUntilTakeover() {
        queue.setSequentialPreload(true);
        start(2);
        queue.anticipate(1);
        assertSame(a, engine.next);
        engine.events.onPreloaded(a);
        engine.events.onEnded(c);
        assertTrue(queue.state().ended);
        queue.select(0);
        assertTrue(queue.state().warmSelection);
        assertSame(a, engine.taken);
        engine.events.onReady(a);
        engine.events.onFirstFrame(a);
        assertSame(b, engine.next);
    }

    @Test public void directionChangeReplacesOnlyCandidateAndPressureCancelsWithoutStoppingPlayback() {
        start(1);
        assertSame(c, engine.next);
        queue.anticipate(0);
        assertSame(a, engine.next);
        engine.events.onPreloaded(c);
        engine.events.onError(c, new IllegalStateException(), true);
        assertNull(queue.state().preloadError);
        assertFalse(queue.state().preloaded);
        engine.events.onPreloaded(a);
        assertTrue(queue.state().preloaded);
        queue.setPreloadDurationMs(0);
        engine.events.onPreloaded(a);
        assertEquals(-1, queue.state().preloadIndex);
        assertFalse(queue.state().preloaded);
        assertNull(engine.next);
        assertTrue(queue.isPlaying());
        queue.setPreloadDurationMs(800);
        assertSame(a, engine.next);
        assertEquals(800, engine.durationMs);
        engine.events.onBuffering(b, true);
        assertNull(engine.next);
        engine.events.onBuffering(b, false);
        assertSame(a, engine.next);
        assertEquals(1, queue.state().selection);
    }

    @Test public void outputHandoffPreservesCandidateAndLateDetachCannotStealNewOutput() {
        start(0);
        engine.events.onPreloaded(b);
        SurfaceTexture texture2 = new SurfaceTexture(0);
        Surface other = new Surface(texture2);
        try {
            queue.detachSurface(surface);
            assertNull(engine.surface);
            assertFalse(engine.play);
            assertSame(b, engine.next);
            queue.setSurface(other);
            queue.detachSurface(surface);
            assertSame(other, engine.surface);
            assertTrue(queue.isPlaying());
            assertTrue(queue.state().preloaded);
            assertEquals(Arrays.asList("select 0", "load 1"), engine.calls);
            queue.close();
            queue.detachSurface(other);
            assertTrue(other.isValid());
            assertTrue(surface.isValid());
        } finally {
            other.release();
            texture2.release();
        }
    }

    @Test public void backgroundFocusAndExplicitPauseAreIndependent() {
        start(0);
        queue.setForeground(false);
        assertFalse(queue.isPlaying());
        assertTrue(queue.state().requested);
        assertNull(engine.next);
        queue.setAudioFocus(false);
        queue.setForeground(true);
        assertFalse(engine.play);
        queue.setAudioFocus(true);
        assertTrue(engine.play);
        assertSame(b, engine.next);
        queue.setPlayWhenReady(false);
        queue.setForeground(false);
        queue.setAudioFocus(false);
        queue.setForeground(true);
        queue.setAudioFocus(true);
        assertFalse(queue.state().requested);
        assertFalse(engine.play);
        assertNull(engine.next);
        queue.setPlayWhenReady(true);
        assertTrue(queue.isPlaying());
        assertSame(b, engine.next);
        assertEquals(1, queue.state().selection);
    }

    @Test public void neighbourFailureIsLocalAndReplacedSourceCannotPublishOrStopCurrentItem() {
        start(0);
        Throwable denied = new IllegalStateException("denied");
        engine.events.onError(b, denied, true);
        assertSame(denied, queue.state().preloadError);
        assertNull(queue.state().error);
        assertTrue(queue.isPlaying());
        queue.select(1);
        assertFalse(queue.state().warmSelection);
        engine.events.onFirstFrame(a);
        engine.events.onVideoSizeChanged(a, 20, 10);
        engine.events.onReady(a);
        engine.events.onEnded(a);
        engine.events.onError(a, denied, false);
        assertFalse(queue.state().ready);
        assertFalse(queue.state().ended);
        assertNull(queue.state().error);
        assertEquals(-1, queue.state().firstFrameMs);
        assertEquals(0, queue.state().width);
        engine.events.onReady(b);
        assertTrue(queue.state().ready);
        engine.events.onVideoSizeChanged(b, 1080, 1920);
        engine.events.onError(b, denied, false);
        assertSame(denied, queue.state().error);
        assertFalse(queue.state().ready);
        assertFalse(queue.isPlaying());
        queue.select(1);
        assertEquals(3, queue.state().selection);
        assertNull(queue.state().error);
        assertEquals(0, queue.state().width);
    }

    @Test public void finishedVideoKeepsCompletedCandidateForImmediateAdvance() {
        start(0);
        engine.events.onPreloaded(b);
        queue.setObserver(state -> {
            if (state.ended && state.index == 0) queue.select(1);
        });
        engine.events.onEnded(a);
        assertSame(b, engine.taken);
        assertSame(b, engine.playing);
        assertTrue(queue.state().warmSelection);
        assertFalse(queue.state().ended);
        assertEquals(Arrays.asList("select 0", "load 1", "select 1"), engine.calls);
    }

    @Test public void coldByDefaultAndReleaseDropsCallbacksWithoutOwningSurface() {
        queue.select(1);
        engine.events.onReady(b);
        engine.events.onFirstFrame(b);
        assertNull(engine.next);
        queue.setMuted(true);
        queue.setSpeed(1.5f);
        queue.seekTo(900);
        assertTrue(engine.muted);
        assertEquals(1.5f, engine.speed, 0);
        assertEquals(900, queue.getCurrentPosition());
        assertThrows(IllegalArgumentException.class, () -> queue.setSpeed(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> queue.seekTo(-1));
        assertThrows(IllegalArgumentException.class, () -> queue.setPreloadDurationMs(-1));
        List<PlaybackController.State> states = new ArrayList<>();
        queue.setObserver(states::add);
        int published = states.size();
        queue.close();
        queue.close();
        engine.events.onFirstFrame(b);
        engine.events.onVideoSizeChanged(b, 1920, 1080);
        engine.events.onError(b, new IllegalStateException(), false);
        assertEquals(published, states.size());
        assertEquals(1, engine.releases);
        assertTrue(surface.isValid());
        assertThrows(IllegalStateException.class, () -> queue.select(0));
    }

    @Test public void selectChecksBoundsAndCancelsUnpromotedCandidate() {
        assertThrows(IndexOutOfBoundsException.class, () -> queue.select(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> queue.select(3));
        start(0);
        assertSame(b, engine.next);
        engine.calls.clear();
        queue.select(2);
        assertEquals(Arrays.asList("cancel", "select 2"), engine.calls);
        assertNull(engine.next);
        assertFalse(queue.state().warmSelection);
    }

    @Test public void seekAfterEndedRevivesSelectionAndRespectsPauseIntent() {
        start(0);
        engine.events.onEnded(a);
        assertTrue(queue.state().ended);
        assertFalse(queue.state().active);
        assertFalse(engine.play);

        queue.seekTo(400);
        assertFalse(queue.state().ended);
        assertTrue(queue.state().active);
        assertTrue(engine.play);
        assertEquals(400, engine.position);

        queue.setForeground(false);
        assertFalse(engine.play);
        queue.setPlayWhenReady(false);
        queue.setForeground(true);
        assertFalse(engine.play);

        // Seeking while paused after ending clears ended without forcing playback.
        queue.setPlayWhenReady(true);
        engine.events.onEnded(a);
        queue.setPlayWhenReady(false);
        queue.seekTo(250);
        assertFalse(queue.state().ended);
        assertFalse(queue.state().active);
        assertFalse(engine.play);
    }

    @Test public void commandsBelongToCurrentRequestAndNeverChangeInOldSnapshots() {
        assertFalse(queue.state().can(SEEK));
        start(0);
        PlaybackController.State initial = queue.state();
        assertTrue(initial.can(PRELOAD));
        assertTrue(initial.can(SEEK));
        assertTrue(initial.can(PAUSE));
        assertThrows(UnsupportedOperationException.class, initial.availableCommands::clear);
        queue.setSpeed(1.5f);
        engine.events.onSpeedRejected(a, new UnsupportedOperationException());
        assertEquals(1f, queue.state().speed, 0f);
        assertFalse(queue.state().can(CHANGE_SPEED));
        assertTrue(initial.can(CHANGE_SPEED));
        assertNull(queue.state().error);
        queue.select(1);
        assertTrue(queue.state().can(CHANGE_SPEED));
        assertFalse(queue.state().can(SEEK));
        engine.events.onSpeedRejected(a, new UnsupportedOperationException());
        assertNull(queue.state().speedError);
        queue.stop();
        assertTrue(queue.state().can(PLAY));
        assertFalse(queue.state().can(PAUSE));
        assertFalse(queue.state().can(STOP));
        engine.events.onReady(b);
        assertFalse(queue.state().ready);
        queue.play();
        assertEquals(1, queue.state().index);
        assertNotEquals(initial.sessionId, queue.state().sessionId);
    }

    @Test public void extensionFailureUnwindsInReverseAndDoesNotLeaveAnEngine() {
        queue.close();
        Recorder owned = new Recorder();
        List<String> order = new ArrayList<>();
        PlaybackController.Builder builder = new PlaybackController.Builder(
                RuntimeEnvironment.getApplication(), app -> owned)
            .addExtension(q -> q.install(Runnable.class, () -> {}, () -> order.add("first")))
            .addExtension(q -> () -> order.add("second"))
            .addExtension(q -> q.install(Runnable.class, () -> {}, () -> fail("duplicate")));
        assertThrows(IllegalStateException.class, builder::build);
        assertEquals(Arrays.asList("second", "first"), order);
        assertEquals(1, owned.releases);
    }

    @Test public void selectingFromOneSubscriberDoesNotPublishStaleStateToTheNext() {
        List<Integer> seen = new ArrayList<>();
        queue.addObserver(s -> { if (s.index == 0) queue.select(1); });
        PlaybackController.Subscription lease = queue.addObserver(s -> seen.add(s.index));
        queue.select(0);
        assertEquals(Arrays.asList(-1, 1), seen);
        lease.close();
        queue.stop();
        assertEquals(2, seen.size());
    }

    @Test public void focusDenialDuringUnmuteCannotLeakSoundOrOverwriteAPause() {
        queue.close();
        Recorder owned = new Recorder();
        Application app = RuntimeEnvironment.getApplication();
        AudioManager audio = (AudioManager) app.getSystemService(Application.AUDIO_SERVICE);
        Shadows.shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        try (PlaybackController player = new PlaybackController.Builder(app, ignored -> owned)
                .withAudioFocus().build()) {
            player.setMuted(true);
            player.setSurface(surface);
            player.setForeground(true);
            player.setMediaItem(a);
            assertTrue(owned.play);
            player.setMuted(false);
            assertFalse(owned.audibleDuringUnmute);
            assertFalse(owned.play);
            assertFalse(player.state().requested);
            assertFalse(player.state().focused);
            player.setMuted(true);
            assertFalse(owned.play);
        }
        assertEquals(1, owned.releases);
    }

    @Test public void playlistSnapshotsProtectHeadersAndOfflineRules() {
        java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
        headers.put("X-Account", "A");
        PlaybackItem request = new PlaybackItem.Builder("id", "HTTP://example.invalid/Case?X=Y")
                .headers(headers).offlineOnly(true).build();
        headers.clear();
        assertTrue(request.cache);
        assertEquals("A", request.headers.get("X-Account"));
        assertEquals("http://example.invalid/Case?X=Y", request.url);
        assertThrows(IllegalArgumentException.class,
            () -> new PlaybackItem.Builder("live", "rtsp://example.invalid/")
                .offlineOnly(true).live(true).build());
    }

    @Test public void prepareBeforeFirstSurfaceHasADeadlineButCannotStartPlayback() {
        org.robolectric.shadows.ShadowLooper main = Shadows.shadowOf(android.os.Looper.getMainLooper());
        queue.setSurface(null);
        queue.setPrepareTimeoutMs(1000);
        queue.select(0);
        assertFalse(engine.play);
        assertFalse(queue.state().active);
        main.idleFor(Duration.ofMillis(999));
        assertNull(queue.state().error);
        main.idleFor(Duration.ofMillis(1));
        assertTrue(queue.state().error instanceof java.util.concurrent.TimeoutException);
        assertNull(engine.playing);

        // A real host may create its first Surface inside the prepared callback.
        queue.play();
        engine.events.onReady(a);
        main.idleFor(Duration.ofSeconds(2));
        assertNull(queue.state().error);
        assertFalse(engine.play);
        queue.setSurface(surface);
        assertTrue(engine.play);
        assertEquals(2, queue.state().selection);
    }

    @Test public void initialDeadlineHonoursHostFocusAndOutputHandoff() {
        org.robolectric.shadows.ShadowLooper main = Shadows.shadowOf(android.os.Looper.getMainLooper());
        queue.setSurface(null);
        queue.setPrepareTimeoutMs(1000);
        queue.setForeground(false);
        queue.select(0);
        main.idleFor(Duration.ofSeconds(2));
        queue.setAudioFocus(false);
        queue.setForeground(true);
        main.idleFor(Duration.ofSeconds(2));
        assertNull(queue.state().error);
        queue.setAudioFocus(true);
        main.idleFor(Duration.ofMillis(600));
        queue.setSurface(surface);
        main.idleFor(Duration.ofMillis(400));
        assertTrue(queue.state().error instanceof java.util.concurrent.TimeoutException);

        queue.select(1);
        main.idleFor(Duration.ofMillis(750));
        queue.detachSurface(surface);
        main.idleFor(Duration.ofSeconds(2));
        assertNull(queue.state().error);
        queue.setSurface(surface);
        main.idleFor(Duration.ofMillis(999));
        assertNull(queue.state().error);
        main.idleFor(Duration.ofMillis(1));
        assertTrue(queue.state().error instanceof java.util.concurrent.TimeoutException);
    }

    @Test public void synchronousFailureIsRetriedOnlyByExplicitPlay() {
        queue.setPlayWhenReady(false);
        RuntimeException failure = new IllegalStateException("selection rejected");
        engine.selectionFailure = failure;
        queue.select(0);
        assertSame(failure, queue.state().error);
        queue.setPlayWhenReady(true);
        queue.setForeground(false);
        queue.setAudioFocus(false);
        queue.setPlayWhenReady(true);
        queue.setForeground(true);
        queue.setAudioFocus(true);
        queue.setPlayWhenReady(true);
        assertSame(failure, queue.state().error);
        assertEquals(Collections.singletonList("select 0"), engine.calls);
        assertFalse(queue.isPlaying());
        engine.selectionFailure = null;
        queue.play();
        assertNull(queue.state().error);
        assertTrue(engine.play);
        assertEquals(Arrays.asList("select 0", "select 0"), engine.calls);
    }

    @Test public void rejectedHandoffStopsThePreviousDecoderBeforePublishingFailure() {
        start(0);
        engine.events.onPreloaded(b);
        assertTrue(engine.play);
        RuntimeException failure = new IllegalStateException("handoff failed");
        engine.selectionFailure = failure;
        List<Throwable> failures = new ArrayList<>();
        queue.addObserver(s -> {
            if (s.error == null) return;
            assertNull(engine.playing);
            assertFalse(engine.play);
            assertNull(engine.next);
            failures.add(s.error);
        });
        queue.select(1);
        engine.events.onReady(a);
        engine.events.onReady(b);
        assertEquals(Collections.singletonList(failure), failures);
        assertFalse(queue.state().ready);
        engine.selectionFailure = null;
        queue.play();
        assertSame(b, engine.playing);
        assertTrue(engine.play);
    }

    @Test public void stoppingAfterCompletionDoesNotPublishAnotherEnd() {
        queue.select(1);
        engine.events.onReady(b);
        engine.events.onEnded(b);
        assertTrue(queue.state().ended);
        queue.stop();
        assertTrue(queue.state().stopped);
        assertFalse(queue.state().ended);
        assertFalse(engine.play);
        queue.play();
        assertSame(b, engine.playing);
        assertTrue(engine.play);
    }

    @Test public void lifecycleIntentCannotReplayEndedOrFailedSources() {
        queue.select(0);
        engine.events.onReady(a);
        engine.events.onEnded(a);
        queue.setForeground(false);
        queue.setPlayWhenReady(false);
        queue.setAudioFocus(false);
        queue.setForeground(true);
        queue.setAudioFocus(true);
        queue.setPlayWhenReady(true);
        assertTrue(queue.state().ended);
        assertFalse(engine.play);
        assertEquals(1, queue.state().selection);
        queue.play();
        assertTrue(engine.play);
        assertFalse(queue.state().ended);
        assertEquals(2, queue.state().selection);

        Throwable failure = new IllegalArgumentException("decoder error");
        engine.events.onError(a, failure, false);
        queue.setPlayWhenReady(false);
        queue.setPlayWhenReady(true);
        assertSame(failure, queue.state().error);
        assertEquals(2, queue.state().selection);
        queue.select(1);
        assertSame(b, engine.playing);
        assertTrue(engine.play);
        assertNull(queue.state().error);
    }

    @Test public void preparationDeadlineSurvivesNoiseButNeverCrossesPauseOrSelection() {
        org.robolectric.shadows.ShadowLooper main = Shadows.shadowOf(android.os.Looper.getMainLooper());
        queue.setPrepareTimeoutMs(1000);
        queue.select(0);
        main.idleFor(Duration.ofMillis(750));
        queue.pause();
        main.idleFor(Duration.ofSeconds(2));
        assertNull(queue.state().error);
        queue.play();
        main.idleFor(Duration.ofMillis(750));
        queue.select(1);
        main.idleFor(Duration.ofMillis(600));
        assertNull(queue.state().error);
        engine.events.onBuffering(b, true);
        main.idleFor(Duration.ofMillis(401));
        assertTrue(queue.state().error instanceof java.util.concurrent.TimeoutException);
        assertFalse(queue.state().active);
        assertNull(engine.playing);
        engine.events.onReady(b);
        assertFalse(queue.state().ready);
        queue.play();
        engine.events.onReady(b);
        main.idleFor(Duration.ofSeconds(2));
        assertTrue(queue.state().ready);
        assertNull(queue.state().error);
    }

    @Test public void audibleAutoAdvanceKeepsTheCandidateWhileReacquiringFocus() {
        Application app = RuntimeEnvironment.getApplication();
        AudioManager audio = (AudioManager) app.getSystemService(Application.AUDIO_SERVICE);
        Shadows.shadowOf(audio).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        new AudioFocusBinding(app, queue);
        queue.setSequentialPreload(true);
        start(0);
        engine.events.onPreloaded(b);
        assertTrue(queue.state().focused);
        engine.events.onEnded(a);
        assertFalse(queue.state().focused);
        assertTrue(queue.state().preloaded);
        queue.select(1);
        assertSame(b, engine.taken);
        assertTrue(queue.state().warmSelection);
        assertTrue(engine.play);
        engine.events.onReady(b);
        engine.events.onFirstFrame(b);
        engine.events.onPreloaded(c);
        engine.events.onEnded(b);
        queue.setForeground(false);
        assertNull(engine.next);
        assertFalse(queue.state().preloaded);
    }

    private static void focus(AudioManager.OnAudioFocusChangeListener listener, int change) {
        listener.onAudioFocusChange(change);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    @Test public void transientFocusGainsResumeOnlyRequestedPlayback() {
        Application app = RuntimeEnvironment.getApplication();
        AudioManager audio = (AudioManager) app.getSystemService(Application.AUDIO_SERVICE);
        new AudioFocusBinding(app, queue);
        start(0);
        AudioManager.OnAudioFocusChangeListener listener = Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
        for (int grant : new int[]{AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE}) {
            focus(listener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
            assertFalse(engine.play);
            focus(listener, grant);
            assertTrue(engine.play);
        }
        queue.pause();
        focus(listener, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        assertFalse(engine.play);
    }

    @Test public void duckPolicyUsesOneGrantAndRestoresTheMostRecentStereoVolume() {
        Application app = RuntimeEnvironment.getApplication();
        AudioManager audio = (AudioManager) app.getSystemService(Application.AUDIO_SERVICE);
        AudioFocusBinding binding = new AudioFocusBinding(app, queue);
        queue.setVolume(.5f, .8f);
        start(0);
        AudioManager.OnAudioFocusChangeListener listener = Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
        assertTrue(Shadows.shadowOf(audio).getLastAudioFocusRequest().audioFocusRequest.willPauseWhenDucked());
        focus(listener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertFalse(engine.play);
        assertTrue(queue.state().requested);
        binding.setPauseWhenDucked(false);
        assertTrue(engine.play);
        assertEquals(.10f, engine.left, .0001f);
        assertEquals(.16f, engine.right, .0001f);
        focus(listener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertEquals(.10f, engine.left, .0001f);
        queue.setVolume(.75f, .2f);
        assertEquals(.15f, engine.left, .0001f);
        assertEquals(.04f, engine.right, .0001f);
        focus(listener, AudioManager.AUDIOFOCUS_GAIN);
        assertEquals(.75f, engine.left, .0001f);
        assertEquals(.20f, engine.right, .0001f);
        focus(listener, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertFalse(engine.play);
        focus(listener, AudioManager.AUDIOFOCUS_GAIN);
        assertTrue(engine.play);
        assertSame(listener, Shadows.shadowOf(audio).getLastAudioFocusRequest().listener);
        assertEquals(1, queue.state().selection);
    }

    @Test public void staleDuckCallbacksCannotUndoMuteOrReviveAnAbandonedSelection() {
        Application app = RuntimeEnvironment.getApplication();
        AudioManager audio = (AudioManager) app.getSystemService(Application.AUDIO_SERVICE);
        new AudioFocusBinding(app, queue).setPauseWhenDucked(false);
        queue.setVolume(.6f, .9f);
        start(0);
        AudioManager.OnAudioFocusChangeListener old = Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
        focus(old, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertEquals(.12f, engine.left, .0001f);
        queue.setMuted(true);
        assertTrue(engine.muted);
        assertEquals(.6f, engine.left, .0001f);
        queue.setMuted(false);
        assertFalse(engine.audibleDuringUnmute);
        AudioManager.OnAudioFocusChangeListener next = Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
        assertNotSame(old, next);
        focus(old, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertEquals(.6f, engine.left, .0001f);
        focus(next, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertEquals(.12f, engine.left, .0001f);
        focus(next, AudioManager.AUDIOFOCUS_LOSS);
        assertFalse(engine.play);
        assertFalse(queue.state().requested);
        assertEquals(.6f, engine.left, .0001f);
        focus(next, AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(engine.play);
        assertFalse(queue.state().requested);
    }

    private static final class Recorder implements PreloadingEngine {
        final List<String> calls = new ArrayList<>();
        PlaybackEngine.Listener events;
        PlaybackItem playing, next, taken;
        RuntimeException selectionFailure;
        Surface surface;
        boolean play, muted, audibleDuringUnmute;
        long durationMs, position;
        float speed;
        int releases;

        @Override public void stop() { play = false; playing = next = null; }
        float left, right;
        @Override public boolean supportsVolume() { return true; }
        @Override public void setVolume(float left, float right) { this.left = left; this.right = right; }
        @Override public void setListener(Listener listener) { events = listener; }
        @Override public void setSurface(Surface output) { surface = output; }
        @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
            calls.add("select " + index);
            if (selectionFailure != null) throw selectionFailure;
            taken = next == item ? next : null;
            next = null;
            playing = item;
            play = playWhenReady;
        }
        @Override public void preload(PlaybackItem item, int index, long durationMs) {
            calls.add(item == null ? "cancel" : "load " + index);
            next = item;
            this.durationMs = durationMs;
        }
        @Override public void setPlayWhenReady(boolean value) { play = value; }
        @Override public void setMuted(boolean value) { audibleDuringUnmute |= muted && !value && play; muted = value; }
        @Override public void setSpeed(float value) { speed = value; }
        @Override public void seekTo(long positionMs) { position = positionMs; }
        @Override public long getCurrentPosition() { return position; }
        @Override public long getDuration() { return 1000; }
        @Override public boolean isPlaying() { return play; }
        @Override public void release() { releases++; }
    }
}
