package com.example.gsyvideoplayer.core;

import android.app.Application;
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

    private static final class Recorder implements PreloadingEngine {
        final List<String> calls = new ArrayList<>();
        PlaybackEngine.Listener events;
        PlaybackItem playing, next, taken;
        Surface surface;
        boolean play, muted;
        long durationMs, position;
        float speed;
        int releases;

        @Override public void setListener(Listener listener) { events = listener; }
        @Override public void setSurface(Surface output) { surface = output; }
        @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
            calls.add("select " + index);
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
        @Override public void setMuted(boolean value) { muted = value; }
        @Override public void setSpeed(float value) { speed = value; }
        @Override public void seekTo(long positionMs) { position = positionMs; }
        @Override public long getCurrentPosition() { return position; }
        @Override public long getDuration() { return 1000; }
        @Override public boolean isPlaying() { return play; }
        @Override public void release() { releases++; }
    }
}
