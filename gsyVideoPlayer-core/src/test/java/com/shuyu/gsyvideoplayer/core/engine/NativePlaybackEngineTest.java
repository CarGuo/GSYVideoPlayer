package com.shuyu.gsyvideoplayer.core.engine;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class NativePlaybackEngineTest {
    private final PlaybackItem item = new PlaybackItem("one", "file:///clip.mp4");
    private final List<Decoder> decoders = new CopyOnWriteArrayList<>();
    private final List<String> callbacks = new ArrayList<>();
    private final AtomicInteger leases = new AtomicInteger();
    private NativePlaybackEngine engine;

    private static class Decoder implements NativePlaybackEngine.Driver {
        volatile NativePlaybackEngine.Events out;
        volatile int starts, pauses, selected, attachments;
        volatile float left, right, speed;
        volatile Surface surface;
        volatile boolean released, anchorHandoff;
        final List<Long> seeks = new CopyOnWriteArrayList<>();
        @Override public void prepare(Context app, PlaybackItem item, PlaybackSourceResolver.Source source,
                                      NativePlaybackEngine.Events out) {
            assertNotSame(Looper.getMainLooper(), Looper.myLooper());
            this.out = out;
        }
        @Override public void surface(Surface value) { attachments++; surface = value; }
        @Override public boolean anchorVideoHandoff() { return anchorHandoff; }
        @Override public void start() { starts++; }
        @Override public void pause() { pauses++; }
        @Override public void speed(float value) { speed = value; }
        @Override public void volume(float l, float r) { left = l; right = r; }
        @Override public void seek(long ms) { seeks.add(ms); }
        volatile long duration = 5000;
        @Override public long duration() { return duration; }
        @Override public long position() { return 42; }
        @Override public boolean playing() { return starts > pauses; }
        @Override public void tracks(NativePlaybackEngine.TrackList list) {
            list.add(9, TrackSelection.AUDIO, "zh", null, selected == 9, true);
        }
        @Override public void selectTrack(int index) { selected = index; }
        @Override public void release() { released = true; }
    }

    private PlaybackSourceResolver.Source lease() {
        leases.incrementAndGet();
        return new PlaybackSourceResolver.Source(item.url, null, leases::decrementAndGet);
    }

    private void create(PlaybackSourceResolver resolver) {
        engine = new NativePlaybackEngine(RuntimeEnvironment.getApplication(), resolver) {
            @Override protected Driver createDriver() {
                Decoder d = new Decoder();
                decoders.add(d);
                return d;
            }
        };
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onReady(PlaybackItem item) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                callbacks.add("ready");
            }
            @Override public void onEnded(PlaybackItem item) { callbacks.add("ended"); }
            @Override public void onFirstFrame(PlaybackItem item) { callbacks.add("frame"); }
            @Override public void onSeekComplete(PlaybackItem item) { callbacks.add("seek"); }
            @Override public void onSeekRejected(PlaybackItem item, Throwable error) { callbacks.add("rejected"); }
            @Override public void onError(PlaybackItem item, Throwable e, boolean preload) { callbacks.add("error"); }
        });
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        fail("Decoder did not reach expected state");
    }

    private Decoder select() throws Exception {
        if (engine == null) create((app, request) -> lease());
        int i = decoders.size();
        engine.select(item, 0, true);
        await(() -> decoders.size() > i && decoders.get(i).out != null);
        return decoders.get(i);
    }

    @Test public void deferredOutputIsAcknowledgedOnlyAfterTheDriverHasUnbound() throws Exception {
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface output = new Surface(texture);
        try {
            create((app, request) -> lease());
            engine.setSurface(output);
            Decoder d = select();
            assertSame(output, d.surface);
            engine.setSurface(null);
            engine.whenOutputDetached(output, () -> {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                assertNull(d.surface);
                callbacks.add("detached");
            });
            assertSame(output, d.surface);
            d.out.ready();
            await(() -> callbacks.contains("detached") && callbacks.contains("ready"));
            assertEquals(1, Collections.frequency(callbacks, "detached"));
        } finally {
            engine.release();
            output.release();
            texture.release();
        }
    }

    @Test public void borrowedOutputIsUnboundBeforeDestructionEvenDuringPrepare() throws Exception {
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface output = new Surface(texture);
        create((app, request) -> lease());
        try (PlaybackController controller = new PlaybackController(engine)) {
            controller.setSurface(output);
            controller.setMediaItem(item);
            await(() -> !decoders.isEmpty() && decoders.get(0).out != null);
            Decoder driver = decoders.get(0);
            assertSame(output, driver.surface);
            controller.detachSurface(output);
            assertNull(driver.surface);
            assertTrue(output.isValid());
            driver.out.ready();
            await(() -> controller.state().ready);
            controller.setSurface(output);
            await(() -> driver.surface == output);
            Surface replacement = new Surface(texture);
            try {
                controller.setSurface(replacement);
                controller.detachSurface(output);
                assertSame(replacement, driver.surface);
                assertTrue(output.isValid());
                controller.setSurface(output);
                controller.detachSurface(replacement);
                assertSame(output, driver.surface);
            } finally { replacement.release(); }
            controller.setSurface(null);
            assertNull(driver.surface);
            assertFalse(driver.released);
        } finally {
            output.release();
            texture.release();
        }
    }

    @Test public void controllerTimeoutCanRecoverLateOrRetryWithoutAcceptingOldCallbacks() throws Exception {
        create((app, request) -> lease());
        try (PlaybackController controller = new PlaybackController(engine)) {
            controller.setPrepareTimeoutMs(3000);
            controller.pause();
            controller.setMediaItem(item);
            await(() -> !decoders.isEmpty() && decoders.get(0).out != null);
            Decoder first = decoders.get(0);
            first.out.ready();
            await(() -> controller.state().ready);
            controller.seekTo(550);
            await(() -> first.seeks.size() == 1);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
            assertTrue(controller.state().seekError instanceof java.util.concurrent.TimeoutException);
            assertTrue(controller.state().seekable);
            first.out.seekComplete();
            await(() -> controller.state().seekError == null);
            assertEquals(1, controller.getPlaybackSnapshot().attemptId);
            controller.seekTo(1100);
            await(() -> first.seeks.size() == 2);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
            assertFalse(controller.state().seeking);
            controller.seekTo(2200);
            await(() -> decoders.size() == 2 && decoders.get(1).out != null);
            Decoder next = decoders.get(1);
            next.out.ready();
            await(() -> next.seeks.size() == 1 && controller.state().ready);
            assertEquals(Long.valueOf(2200), next.seeks.get(0));
            assertEquals(2, controller.getPlaybackSnapshot().attemptId);
            first.out.seekComplete();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(controller.state().seeking);
            next.out.seekComplete();
            await(() -> !controller.state().seeking);
            assertNull(controller.state().seekError);
            assertFalse(controller.state().requested);
            assertEquals(0, next.starts);
        }
    }

    // 17.0.0. A decoder deadline and its main-thread state update run on different
    // loopers. The barrier ensures both have run without relying on a listener.
    private void drainDecoder() throws Exception {
        CountDownLatch drained = new CountDownLatch(1);
        assertTrue(engine.onCurrentDriver(driver -> drained.countDown()));
        assertTrue(drained.await(5, TimeUnit.SECONDS));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void expireNativeSeek() throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlaybackEngine.DEFAULT_SEEK_TIMEOUT_MS));
        drainDecoder();
    }

    @Test public void standaloneTimeoutWithoutListenerRetiresAnUnresponsiveDecoder() throws Exception {
        create((app, request) -> lease());
        engine.setListener(null);
        Decoder first = select();
        first.out.ready();
        await(() -> first.starts == 1);
        engine.seekTo(300);
        await(() -> first.seeks.size() == 1);
        expireNativeSeek();
        engine.seekTo(600);
        await(() -> decoders.size() == 2 && decoders.get(1).out != null);
        Decoder replacement = decoders.get(1);
        assertTrue(first.released);
        replacement.out.ready();
        await(() -> replacement.seeks.size() == 1);
        assertEquals(Collections.singletonList(600L), replacement.seeks);
        assertTrue(callbacks.isEmpty());
    }

    @Test public void lateCompletionAfterRemovingListenerReusesTheRecoveredDecoder() throws Exception {
        Decoder d = select();
        d.out.ready();
        await(() -> d.starts == 1);
        engine.seekTo(300);
        await(() -> d.seeks.size() == 1);
        expireNativeSeek();
        assertTrue(callbacks.contains("rejected"));
        engine.setListener(null);
        d.out.seekComplete();
        drainDecoder();
        engine.seekTo(600);
        await(() -> d.seeks.size() == 2);
        assertEquals(Long.valueOf(600), d.seeks.get(1));
        assertEquals(1, decoders.size());
        assertFalse(callbacks.contains("seek"));
    }

    @Test public void lateInternalHandoffRejectionClearsRecoveryWithoutAUserEvent() throws Exception {
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface first = new Surface(texture), next = new Surface(texture);
        try {
            create((app, request) -> lease());
            engine.setSurface(first);
            Decoder d = select();
            d.anchorHandoff = true;
            d.out.ready();
            await(() -> d.starts == 1);
            engine.setSurface(next);
            await(() -> d.seeks.size() == 1);
            assertEquals(Long.valueOf(42), d.seeks.get(0));
            expireNativeSeek();
            d.out.seekRejected(new IllegalStateException("late handoff rejection"));
            drainDecoder();
            assertFalse(callbacks.contains("rejected"));
            assertFalse(callbacks.contains("seek"));
            engine.seekTo(800);
            await(() -> d.seeks.size() == 2);
            assertEquals(Long.valueOf(800), d.seeks.get(1));
            assertEquals(1, decoders.size());
        } finally {
            engine.release();
            first.release();
            next.release();
            texture.release();
        }
    }

    @Test public void closingControllerDetachesBorrowedOutputBeforeReturning() throws Exception {
        create((app, request) -> lease());
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface surface = new Surface(texture);
        PlaybackController controller = new PlaybackController(engine);
        AtomicReference<Surface> observed = new AtomicReference<>(surface);
        try {
            controller.setSurface(surface);
            controller.setMediaItem(item);
            await(() -> !decoders.isEmpty() && decoders.get(0).out != null);
            Decoder d = decoders.get(0);
            d.out.ready();
            await(() -> controller.state().ready && d.surface == surface);
            controller.onRelease(() -> {
                controller.detachSurface(surface);
                assertFalse("Decoder must detach before closing", d.released);
                observed.set(d.surface);
            });
            controller.close();
            assertNull(observed.get());
        } finally {
            controller.close();
            surface.release();
            texture.release();
        }
    }

    @Test public void longerControllerDeadlineIsNotCutShortByTheStandaloneTimer() throws Exception {
        create((app, request) -> lease());
        try (PlaybackController controller = new PlaybackController(engine)) {
            controller.setPrepareTimeoutMs(30_000);
            controller.setMediaItem(item);
            await(() -> !decoders.isEmpty() && decoders.get(0).out != null);
            Decoder first = decoders.get(0);
            first.out.ready();
            await(() -> controller.state().ready);
            controller.seekTo(900);
            await(() -> first.seeks.size() == 1);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16));
            assertTrue(controller.state().seeking);
            assertNull(controller.state().seekError);
            first.out.seekComplete();
            await(() -> !controller.state().seeking);
            assertNull(controller.state().seekError);
            assertTrue(controller.state().seekable);
        }
    }

    @Test public void aRejectedSeekIsNonFatalAndDoesNotDisableLaterSeeks() throws Exception {
        Decoder d = select();
        d.out.ready();
        await(() -> callbacks.contains("ready"));
        engine.seekTo(900);
        await(() -> d.seeks.size() == 1);
        d.out.seekRejected(new IllegalStateException("interrupted"));
        await(() -> callbacks.contains("rejected"));
        assertTrue(engine.isSeekable());
        engine.seekTo(1200);
        await(() -> d.seeks.size() == 2);
        d.out.seekComplete();
        await(() -> callbacks.contains("seek"));
        assertFalse(callbacks.contains("error"));
    }

    @Test public void unknownDurationRejectsQueuedAndLaterSeeksWithoutBlockingPlayback() throws Exception {
        Decoder d = select();
        d.duration = 0;
        engine.seekTo(300);
        d.out.ready();
        await(() -> callbacks.contains("rejected") && engine.isPlaying());
        assertFalse(engine.isSeekable());
        engine.seekTo(900);
        await(() -> Collections.frequency(callbacks, "rejected") == 2);
        assertTrue(d.seeks.isEmpty());
        assertFalse(callbacks.contains("error"));
    }

    @After public void close() throws Exception {
        if (engine != null) engine.release();
        await(() -> leases.get() == 0 && decoders.stream().allMatch(d -> d.released));
    }

    @Test public void stopBeforePreparedDropsLateCallbacksEvenForSameItem() throws Exception {
        Decoder first = select();
        engine.stop();
        first.out.ready();
        first.out.ended();
        first.out.error(new IOException());
        Decoder second = select();
        second.out.ready();
        await(() -> second.starts == 1);
        assertEquals(0, first.starts);
        assertTrue(first.released);
        assertEquals(Collections.singletonList("ready"), callbacks);
        assertEquals(1, leases.get());
    }

    @Test public void stopDuringNativeCreationReleasesWithoutPreparingOrBinding() throws Exception {
        CountDownLatch creating = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        AtomicInteger closed = new AtomicInteger();
        Decoder d = new Decoder();
        engine = new NativePlaybackEngine(RuntimeEnvironment.getApplication(),
            (app, request) -> new PlaybackSourceResolver.Source(request.url, null, () -> {
                assertTrue("Release the decoder before closing its lease", d.released);
                closed.incrementAndGet();
            })) {
            @Override protected Driver createDriver() {
                creating.countDown();
                try {
                    if (!finish.await(8, TimeUnit.SECONDS)) throw new IllegalStateException("Test timed out");
                } catch (InterruptedException e) { throw new AssertionError(e); }
                return d;
            }
        };
        try {
            engine.select(item, 0, true);
            await(() -> creating.getCount() == 0);
            engine.stop();
            engine.release();
        } finally { finish.countDown(); }
        await(() -> closed.get() == 1);
        assertNull(d.out);
        assertEquals(0, d.attachments);
        assertTrue(d.released);
        assertEquals(0, d.starts);
    }

    @Test public void cancelledResolverCannotBindOrLeakItsFileLease() throws Exception {
        CountDownLatch resolving = new CountDownLatch(1);
        CountDownLatch unblock = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger retired = new AtomicInteger();
        create((app, request) -> {
            if (calls.incrementAndGet() == 1) {
                resolving.countDown();
                while (unblock.getCount() > 0) {
                    try { unblock.await(); } catch (InterruptedException ignored) { /* non-interruptible provider */ }
                }
                return new PlaybackSourceResolver.Source(item.url, null, retired::incrementAndGet);
            }
            return lease();
        });
        try {
            engine.select(item, 0, true);
            assertTrue(resolving.await(5, TimeUnit.SECONDS));
            Decoder next = select();
            next.out.ready();
            await(() -> next.starts == 1);
        } finally { unblock.countDown(); }
        await(() -> retired.get() == 1);
        assertEquals(1, decoders.size());
    }

    @Test public void offlineNeverOpensRemoteFallbackFromCustomResolver() throws Exception {
        AtomicInteger closed = new AtomicInteger();
        create((app, request) -> new PlaybackSourceResolver.Source(request.url, null, closed::incrementAndGet));
        engine.select(new PlaybackItem.Builder("one", "https://example.invalid/a.mp4").offlineOnly(true).build(), 0, true);
        await(() -> callbacks.contains("error"));
        assertTrue(decoders.isEmpty());
        assertEquals(1, closed.get());
    }

    @Test public void mutedPrepareUsesLatestRateGainAndIntentAcrossHandoff() throws Exception {
        SurfaceTexture t = new SurfaceTexture(0);
        Surface a = new Surface(t), b = new Surface(t);
        try {
            create((app, request) -> lease());
            engine.setSurface(a);
            Decoder d = select();
            assertSame(a, d.surface);
            engine.setPlayWhenReady(false);
            engine.setVolume(.3f, .7f);
            engine.setMuted(true);
            engine.setSpeed(1.5f);
            engine.setSurface(b);
            d.out.firstFrame();
            d.out.ready();
            await(() -> callbacks.contains("ready"));
            assertEquals(0, d.starts);
            assertFalse(callbacks.contains("frame"));
            assertSame(b, d.surface);
            assertEquals(0, d.left, 0);
            assertEquals(1.5f, d.speed, 0);
            engine.setMuted(false);
            engine.setPlayWhenReady(true);
            await(() -> d.starts == 1);
            assertEquals(.3f, d.left, 0);
            assertEquals(.7f, d.right, 0);
            engine.release();
            await(() -> d.released);
            assertTrue(a.isValid() && b.isValid());
        } finally { a.release(); b.release(); t.release(); }
    }

    @Test public void newestSeekWinsAndRejectionDoesNotTerminatePlayback() throws Exception {
        Decoder d = select();
        engine.seekTo(10);
        engine.seekTo(20);
        d.out.ready();
        await(() -> d.seeks.size() == 1);
        assertEquals(20L, (long) d.seeks.get(0));
        engine.seekTo(30);
        engine.seekTo(40);
        d.out.seekComplete();
        await(() -> d.seeks.size() == 2);
        assertEquals(40L, (long) d.seeks.get(1));
        assertFalse(callbacks.contains("seek"));
        d.out.seekComplete();
        await(() -> callbacks.contains("seek"));
        d.out.notSeekable();
        engine.seekTo(50);
        await(() -> callbacks.contains("rejected"));
        assertTrue(engine.isPlaying());
        assertFalse(engine.isSeekable());
        assertEquals(2, d.seeks.size());
    }

    @Test public void trackIdsAndTerminalEventsBelongToOneAttempt() throws Exception {
        Decoder first = select();
        first.out.ready();
        await(() -> first.starts == 1);
        TrackSelection cap = engine.capability(TrackSelection.class);
        // 17.0.0 Manual selection does not imply automatic fallback.
        assertFalse(cap.canAuto(TrackSelection.AUDIO));
        assertFalse(cap.auto(TrackSelection.AUDIO));
        String old = cap.tracks().get(0).id;
        assertTrue(cap.select(old));
        await(() -> cap.tracks().get(0).selected);
        Decoder next = select();
        next.out.ready();
        await(() -> next.starts == 1);
        assertFalse(cap.select(old));
        next.out.error(new IOException());
        next.out.error(new IOException());
        next.out.ended();
        await(() -> callbacks.contains("error"));
        assertEquals(1, Collections.frequency(callbacks, "error"));
        assertFalse(callbacks.contains("ended"));
        assertEquals(0, leases.get());
    }
}
