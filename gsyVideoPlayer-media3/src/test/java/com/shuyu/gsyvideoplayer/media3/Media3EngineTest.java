package com.shuyu.gsyvideoplayer.media3;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.exoplayer.BaseRenderer;
import androidx.media3.exoplayer.FormatHolder;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RendererCapabilities;
import androidx.media3.exoplayer.video.VideoRendererEventListener;

import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

/** Post-16.0.0. Real Media3 extractor, sample queues and playback thread, no hardware decoder. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class Media3EngineTest {
    private static final File VIDEO = new File("../app/src/main/res/raw/test4.mp4");
    private static final String URL = "https://fixture.invalid/video.mp4";
    private final List<String> opens = new CopyOnWriteArrayList<>();
    private final List<PlaybackItem> loaded = new ArrayList<>();
    private final List<PlaybackItem> ready = new ArrayList<>();
    private final AtomicInteger samples = new AtomicInteger();
    private final AtomicInteger longItemBytes = new AtomicInteger();
    private byte[] longVideo;
    private VideoRendererEventListener rendererEvents;
    private SampleSink videoSink;
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);
    private int frames;
    private Throwable failure;
    private Media3Engine engine;
    private final List<PlaybackItem> seeks = new ArrayList<>();

    private PlaybackItem item(String account) {
        return new PlaybackItem("shared-id", URL, Collections.singletonMap("X-Account", account),
            false, null, null, false);
    }

    @Before public void setUp() throws Exception {
        byte[] video = Files.readAllBytes(VIDEO.toPath());
        Context context = RuntimeEnvironment.getApplication();
        ExoSourceManager.setLegacyInterceptor((Media3SourceInterceptor)
            Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Media3SourceInterceptor.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getHttpDataSourceFactory")) return null;
                    String account = (String) ((Map<?, ?>) args[4]).get("X-Account");
                    builds.add(account);
                    if ("wait".equals(account)) waitForRelease();
                    return (DataSource.Factory) () -> {
                        ByteArrayDataSource input = new ByteArrayDataSource(uri -> {
                            opens.add(account);
                            return "long".equals(account) ? longVideo : video;
                        });
                        if ("long".equals(account)) input.addTransferListener(new TransferListener() {
                            @Override public void onTransferInitializing(DataSource source, DataSpec spec, boolean network) {}
                            @Override public void onTransferStart(DataSource source, DataSpec spec, boolean network) {}
                            @Override public void onBytesTransferred(DataSource source, DataSpec spec, boolean network, int n) {
                                longItemBytes.addAndGet(n);
                            }
                            @Override public void onTransferEnd(DataSource source, DataSpec spec, boolean network) {}
                        });
                        return input;
                    };
                }));
        engine = new Media3Engine(context, (h, v, a, t, m) -> {
            rendererEvents = v;
            videoSink = new SampleSink(samples);
            return new Renderer[]{videoSink};
        }, ExoSourceManager.getLegacyInterceptor(), true);
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onReady(PlaybackItem item) { ready.add(item); }
            @Override public void onSeekComplete(PlaybackItem item) { seeks.add(item); }
            @Override public void onPreloaded(PlaybackItem item) { loaded.add(item); }
            @Override public void onFirstFrame(PlaybackItem item) { frames++; }
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                failure = cause;
            }
        });
    }

    @After public void close() {
        resume.countDown();
        if (engine != null) engine.release();
        ExoSourceManager.resetLegacyInterceptor();
    }

    @Test public void selectedSourceConsumesPreloadedSamplesWithoutOpeningAgain() throws Exception {
        PlaybackItem first = item("A");
        engine.preload(first, 1, 1000);
        await(() -> loaded.contains(first));
        int warmed = opens.size();
        assertTrue(warmed > 0);
        assertEquals(0, samples.get());
        engine.select(first, 1, false);
        await(() -> ready.contains(first));
        assertEquals(warmed, opens.size());
        assertTrue(engine.getDuration() > 0);
        assertEquals(1, samples.get());
        assertEquals(0, frames);

        // A cold request with the same identity must restart upstream. No disk cache is in use.
        PlaybackItem cold = item("A");
        engine.select(cold, 2, false);
        await(() -> ready.contains(cold));
        assertTrue(opens.size() > warmed);
        assertEquals(2, samples.get());
    }

    @Test public void sameUrlAndIdCannotMixAccountsOrServeCancelledCandidate() throws Exception {
        PlaybackItem selected = item("current");
        PlaybackItem cancelled = item("cancelled");
        PlaybackItem replacement = item("replacement");
        engine.select(selected, 0, false);
        await(() -> ready.contains(selected));
        engine.preload(cancelled, 1, 1000);
        await(() -> loaded.contains(cancelled));
        engine.preload(null, -1, 0);
        engine.preload(replacement, 1, 1000);
        await(() -> loaded.contains(replacement));
        int before = opens.size();
        PlaybackItem differentAccount = item("new-account");
        engine.select(differentAccount, 1, false);
        await(() -> ready.contains(differentAccount));
        assertTrue(opens.size() > before);
        assertTrue(opens.contains("new-account"));
        assertEquals(2, ready.size());
        assertEquals(2, samples.get());
    }

    @Test public void selectingOneCandidateAndImmediatelyLoadingTheNextKeepsBothQueues() throws Exception {
        PlaybackItem first = item("first");
        PlaybackItem second = item("second");
        PlaybackItem third = item("third");
        engine.select(first, 0, false);
        await(() -> ready.contains(first));
        engine.preload(second, 1, 1500);
        await(() -> loaded.contains(second));
        int openedSecond = Collections.frequency(opens, "second");
        assertTrue(openedSecond > 0);
        engine.select(second, 1, false);
        engine.preload(third, 2, 1500);
        await(() -> ready.contains(second) && loaded.contains(third));
        assertEquals(openedSecond, Collections.frequency(opens, "second"));
        int openedThird = Collections.frequency(opens, "third");
        assertTrue(openedThird > 0);
        engine.select(third, 2, false);
        await(() -> ready.contains(third));
        assertEquals(openedThird, Collections.frequency(opens, "third"));
        assertEquals(3, samples.get());
        assertEquals(3, ready.size());
        assertEquals(2, loaded.size());
    }

    @Test public void missingFileSignalsOnlyItsOwnFailureAndAllowsRetry() throws Exception {
        PlaybackItem missing = new PlaybackItem("missing", VIDEO.toURI() + ".missing", null,
            false, null, null, false);
        engine.select(missing, 0, false);
        for (int i = 0; i < 500 && failure == null; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
            Thread.sleep(5);
        }
        assertNotNull(failure);
        assertTrue(failure instanceof PlaybackEngine.CodedFailure);
        assertTrue(failure.getCause() instanceof androidx.media3.common.PlaybackException);
        assertEquals(((androidx.media3.common.PlaybackException) failure.getCause()).errorCode,
            ((PlaybackEngine.CodedFailure) failure).what());
        assertTrue(ready.isEmpty());
        failure = null;
        PlaybackItem replacement = item("replacement");
        engine.select(replacement, 1, false);
        await(() -> ready.contains(replacement));
        assertEquals(1, samples.get());
    }

    @Test public void supersededWorkCannotStartOrNotifyAndLocalFilePlays() throws Exception {
        PlaybackItem stale = item("wait");
        PlaybackItem local = new PlaybackItem("local", VIDEO.toURI().toString(), null, true, null, null, true);
        engine.preload(stale, 1, 500);
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        engine.select(local, 2, false);
        resume.countDown();
        await(() -> ready.contains(local));
        assertTrue(loaded.isEmpty());
        assertTrue(opens.isEmpty());
        assertEquals(1, samples.get());
        engine.release();
        engine.release();
        assertFalse(engine.isPlaying());
    }

    @Test public void firstFrameRequiresCurrentOutputAndSelectionIncludingReplay() throws Exception {
        SurfaceTexture first = new SurfaceTexture(0);
        SurfaceTexture second = new SurfaceTexture(0);
        Surface a = new Surface(first), b = new Surface(second);
        try {
            PlaybackItem item = item("replay");
            engine.setSurface(a);
            engine.select(item, 0, false);
            await(() -> ready.contains(item));
            long originalFrame = SystemClock.elapsedRealtime();
            // Synthetic renderer events test filtering only. No decoded frame is implied here.
            rendererEvents.onRenderedFirstFrame(a, originalFrame);
            assertEquals(1, frames);
            engine.setSurface(a);
            rendererEvents.onRenderedFirstFrame(a, originalFrame);
            assertEquals(1, frames);
            engine.setSurface(null);
            engine.setSurface(b);
            rendererEvents.onRenderedFirstFrame(a, SystemClock.elapsedRealtime());
            assertEquals(1, frames);
            rendererEvents.onRenderedFirstFrame(b, SystemClock.elapsedRealtime());
            assertEquals(2, frames);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40));
            engine.select(item, 0, false);
            await(() -> ready.size() == 2);
            rendererEvents.onRenderedFirstFrame(b, originalFrame);
            assertEquals(2, frames);
            rendererEvents.onRenderedFirstFrame(b, SystemClock.elapsedRealtime());
            assertEquals(3, frames);
            engine.release();
            assertTrue(a.isValid());
            assertTrue(b.isValid());
        } finally {
            engine.release();
            a.release();
            b.release();
            first.release();
            second.release();
        }
    }

    @Test public void cachedHandoffAndReleaseDropEveryMedia3DiskLease() throws Exception {
        // Post-16.0.0: the first SQLite open loads Robolectric's native libraries and fonts.
        // Initialize the test runtime before the bounded playback wait. Media3 still opens
        // its own database and a fresh, empty disk cache on the source worker.
        SQLiteDatabase.create(null).close();
        Context context = RuntimeEnvironment.getApplication();
        File parent = new File(context.getCacheDir(), "feed-" + System.nanoTime());
        File folder = new File(ExoSourceManager.getCachePath(context, parent));
        PlaybackItem active = new PlaybackItem("active", URL, item("A").headers, true, parent, null, false);
        PlaybackItem warm = new PlaybackItem("warm", URL, item("B").headers, true, parent, null, false);
        engine.select(active, 0, false);
        await(() -> ready.contains(active));
        assertTrue(SimpleCache.isCacheFolderLocked(folder));
        engine.preload(warm, 1, 1000);
        await(() -> loaded.contains(warm));
        assertTrue(opens.contains("A"));
        assertTrue(opens.contains("B"));
        engine.select(warm, 1, false);
        await(() -> ready.contains(warm));
        engine.preload(active, 0, 1000);
        await(() -> loaded.contains(active));
        assertTrue(SimpleCache.isCacheFolderLocked(folder));
        engine.release();
        await(() -> !SimpleCache.isCacheFolderLocked(folder));
    }

    @Test public void shortPreloadChecksItsBudgetBeforeReadingAMegabyteOfLowBitrateMp4() throws Exception {
        longVideo = Files.readAllBytes(new File(VIDEO.getParentFile(), "test1.mp4").toPath());
        PlaybackItem next = item("long");
        engine.preload(next, 1, 1500);
        await(() -> loaded.contains(next));
        // Fixture-specific guard, not a general limit on segment sizes or HTTP traffic.
        System.out.println("Progressive preload on test1.mp4 (1500 ms), bytes read = " + longItemBytes.get());
        assertTrue("short preload read " + longItemBytes.get(),
            longItemBytes.get() > 0 && longItemBytes.get() < 512 * 1024);
    }

    @Test public void candidateCanLoadWithoutFetchingEntireFiftySecondCurrentItem() throws Exception {
        longVideo = Files.readAllBytes(new File(VIDEO.getParentFile(), "test1.mp4").toPath());
        PlaybackItem first = item("long");
        PlaybackItem second = item("next");
        engine.select(first, 0, false);
        await(() -> ready.contains(first));
        assertTrue(engine.getDuration() > 45_000);
        engine.preload(second, 1, 1500);
        await(() -> loaded.contains(second));
        assertTrue(longItemBytes.get() > 0);
        assertTrue("upstream read " + longItemBytes.get() + " bytes out of " + longVideo.length,
            longItemBytes.get() < longVideo.length);
    }

    @Test public void preloadAtDifferentIndexIsNotPromotedAcrossIndices() throws Exception {
        PlaybackItem shared = item("shared");
        engine.preload(shared, 2, 1000);
        await(() -> loaded.contains(shared));
        int warmed = opens.size();
        engine.select(shared, 0, false);
        await(() -> ready.contains(shared));
        assertTrue("Expected fresh open when index differs", opens.size() > warmed);
    }

    @Test public void videoSizeScalesWidthByPixelWidthHeightRatio() throws Exception {
        List<String> sizes = new ArrayList<>();
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onReady(PlaybackItem item) { ready.add(item); }
            @Override public void onVideoSizeChanged(PlaybackItem item, int w, int h) { sizes.add(w + "x" + h); }
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) { failure = cause; }
        });
        PlaybackItem clip = item("sar");
        engine.select(clip, 0, false);
        await(() -> ready.contains(clip));
        rendererEvents.onVideoSizeChanged(new androidx.media3.common.VideoSize(100, 100, 2.0f));
        await(() -> sizes.contains("200x100"));
        assertTrue(sizes.contains("200x100"));
        assertEquals(1, engine.getVideoSarNum());
        assertEquals(1, engine.getVideoSarDen());
        rendererEvents.onVideoDecoderInitialized("c2.android.avc.decoder", 100L, 8L);
        await(() -> "c2.android.avc.decoder".equals(engine.getVideoDecoderName()));
        engine.stop();
        assertEquals("", engine.getVideoDecoderName());
    }

    @Test public void repeatedSeekToEndAcknowledgesTheRequestAndRestoresTerminalState() throws Exception {
        PlaybackItem first = item("end");
        com.shuyu.gsyvideoplayer.core.PlaybackController controller =
            new com.shuyu.gsyvideoplayer.core.PlaybackController(engine);
        controller.setSurfaceRequired(false);
        controller.setForeground(true);
        controller.setMediaItem(first);
        await(() -> controller.state().ready);
        videoSink.drain = true;
        long duration = controller.getDuration();
        assertTrue(duration > 0);
        controller.seekTo(duration);
        await(() -> controller.state().ended && !controller.state().seeking);
        controller.seekTo(duration + 100);
        await(() -> controller.state().ended && !controller.state().seeking);
        assertNull(controller.state().seekError);
        assertNull(controller.state().error);
        assertEquals(1, controller.state().selection);
        controller.close();
        engine = null;
    }

    @Test public void tracksAndSeekBelongToOnlyOneSelection() throws Exception {
        TrackSelection tracks = engine.capability(TrackSelection.class);
        assertNotNull(tracks);
        PlaybackItem first = item("first");
        engine.select(first, 0, false);
        engine.seekTo(1200);
        await(() -> seeks.contains(first));
        assertEquals(Collections.singletonList(first), ready);
        assertEquals(1, seeks.size());
        assertTrue(engine.isSeekable());
        assertEquals(1200, engine.getCurrentPosition());
        String video = null;
        for (TrackSelection.Track track : tracks.tracks()) {
            if (track.type == TrackSelection.VIDEO && track.supported && track.selected) video = track.id;
        }
        assertNotNull(video);
        assertTrue(tracks.select(video));
        assertTrue(tracks.canAuto(TrackSelection.VIDEO));
        assertFalse(tracks.canAuto(123456));
        assertTrue(tracks.auto(TrackSelection.VIDEO));
        assertFalse(tracks.auto(123456));
        engine.seekTo(3000);
        await(() -> seeks.size() == 2);
        assertEquals(3000, engine.getCurrentPosition());
        // Reselecting the very same item and identical track layout starts a new attempt.
        engine.select(first, 0, false);
        await(() -> ready.size() == 2);
        assertFalse(tracks.tracks().isEmpty());
        assertFalse(tracks.select(video));
        engine.stop();
        assertFalse(engine.isSeekable());
        assertTrue(tracks.tracks().isEmpty());
        assertFalse(engine.isPlaying());
        engine.select(item("second"), 1, false);
        await(() -> ready.size() == 3);
        engine.release();
        assertTrue(tracks.tracks().isEmpty());
        assertFalse(tracks.canAuto(TrackSelection.VIDEO));
        assertFalse(tracks.auto(TrackSelection.VIDEO));
    }

    @Test public void audioOnlySelectionReportsAudioReadyWithoutFakingAVideoFrame() throws Exception {
        engine.release();
        engine = new Media3Engine(RuntimeEnvironment.getApplication(),
            (h, v, a, t, m) -> new Renderer[]{new SampleSink(samples, C.TRACK_TYPE_AUDIO)},
            ExoSourceManager.getLegacyInterceptor(), false);
        List<PlaybackItem> audio = new ArrayList<>();
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onReady(PlaybackItem item) { ready.add(item); }
            @Override public void onAudioReady(PlaybackItem item) { audio.add(item); }
            @Override public void onFirstFrame(PlaybackItem item) { frames++; }
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) { failure = cause; }
        });
        PlaybackItem clip = item("audio");
        engine.select(clip, 0, false);
        await(() -> audio.contains(clip));
        assertEquals(Collections.singletonList(clip), ready);
        assertEquals(1, samples.get());
        assertEquals(0, frames);
    }

    @Test public void sourceBuildForActivePlaybackNeverWaitsForCancelledCandidate() throws Exception {
        PlaybackItem stale = item("wait");
        engine.preload(stale, 1, 800);
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        PlaybackItem selected = item("active");
        engine.select(selected, 0, false);
        // The speculative hook remains blocked until AFTER the selected source is ready.
        await(() -> ready.contains(selected));
        assertFalse(opens.contains("wait"));
        resume.countDown();
        assertTrue(loaded.isEmpty());
    }

    @Test public void aLiveItemNeverOpensAsASpeculativeSource() throws Exception {
        PlaybackItem live = new PlaybackItem.Builder("live", URL).headers(item("live").headers)
            .live(true).build();
        engine.preload(live, 1, 1500);
        PlaybackItem vod = item("vod");
        engine.preload(vod, 2, 1500);
        await(() -> loaded.contains(vod));
        assertFalse(opens.contains("live"));
        assertEquals(Collections.singletonList(vod), loaded);
    }

    private final List<String> builds = new CopyOnWriteArrayList<>();
    private final CountDownLatch interrupted = new CountDownLatch(1);

    private void waitForRelease() {
        entered.countDown();
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (resume.getCount() > 0) {
            long remaining = until - System.nanoTime();
            if (remaining <= 0) throw new IllegalStateException("Timed out");
            try { resume.await(remaining, TimeUnit.NANOSECONDS); }
            catch (InterruptedException ignored) {
                // Simulate an application hook that cannot return until its own I/O completes.
                interrupted.countDown();
            }
        }
    }

    @Test public void stalledSelectedSourceCannotStarveTheLocalReplacement() throws Exception {
        PlaybackItem stale = item("wait");
        PlaybackItem local = new PlaybackItem("local", VIDEO.toURI().toString());
        engine.select(stale, 0, false);
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        engine.stop();
        engine.select(local, 1, false);
        await(() -> ready.contains(local));
        assertEquals(0, interrupted.getCount());
        resume.countDown();
        assertEquals(Collections.singletonList(local), ready);
        assertFalse(opens.contains("wait"));
    }

    @Test public void reversingOntoAQueuedCandidateBypassesTheBlockedPreviousPrediction() throws Exception {
        PlaybackItem current = item("current");
        PlaybackItem stale = item("wait");
        PlaybackItem selected = item("reverse");
        engine.select(current, 1, false);
        await(() -> ready.contains(current));
        engine.preload(stale, 2, 800);
        assertTrue(entered.await(3, TimeUnit.SECONDS));
        engine.preload(selected, 0, 800);
        engine.select(selected, 0, false);
        // Promotion must not wait for the old interceptor to return.
        await(() -> ready.contains(selected));
        resume.countDown();
        // Drain the speculative queue to prove promotion didn't open the same source twice.
        PlaybackItem next = item("next");
        engine.preload(next, 1, 800);
        await(() -> loaded.contains(next));
        // MP4 extraction opens the same input multiple times for header and sample ranges.
        // Count source factory creation separately and compare I/O to the identical cold clip.
        assertEquals(1, Collections.frequency(builds, "reverse"));
        assertEquals(Collections.frequency(opens, "current"), Collections.frequency(opens, "reverse"));
        assertFalse(opens.contains("wait"));
        assertEquals(Collections.singletonList(next), loaded);
    }

    private void await(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 600 && !condition.getAsBoolean() && failure == null; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
            Thread.sleep(5);
        }
        if (failure != null) throw new AssertionError(failure);
        assertTrue("opens=" + opens + " ready=" + ready.size() + " loaded=" + loaded.size()
            + " samples=" + samples.get(), condition.getAsBoolean());
    }

    private static final class SampleSink extends BaseRenderer {
        private final AtomicInteger samples;
        private final DecoderInputBuffer input =
            new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL);
        private final FormatHolder format = new FormatHolder();
        private boolean received;
        volatile boolean drain;

        SampleSink(AtomicInteger samples) { this(samples, C.TRACK_TYPE_VIDEO); }
        SampleSink(AtomicInteger samples, int type) {
            super(type);
            this.samples = samples;
        }

        @Override public String getName() { return "SampleSink"; }
        @Override public int supportsFormat(Format format) {
            if (getTrackType() == C.TRACK_TYPE_AUDIO) {
                return RendererCapabilities.create(MimeTypes.AUDIO_AAC.equals(format.sampleMimeType)
                    ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_TYPE);
            }
            return RendererCapabilities.create((MimeTypes.VIDEO_H264.equals(format.sampleMimeType)
                || MimeTypes.VIDEO_H265.equals(format.sampleMimeType))
                ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_TYPE);
        }
        @Override public boolean isReady() { return received; }
        @Override public boolean isEnded() { return hasReadStreamToEnd(); }
        @Override protected void onDisabled() { received = false; }

        @Override public void render(long positionUs, long elapsedRealtimeUs) {
            if (received && !drain) return;
            input.clear();
            int result = readSource(format, input, 0);
            if (result == C.RESULT_FORMAT_READ) result = readSource(format, input, 0);
            if (result == C.RESULT_BUFFER_READ && !input.isEndOfStream()
                && input.data != null && input.data.position() > 0) {
                received = true;
                samples.incrementAndGet();
            }
        }
    }
}
