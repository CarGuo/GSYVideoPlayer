package tv.danmaku.ijk.media.exo2;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;
import android.view.SurfaceHolder;
import java.io.FileDescriptor;
import java.lang.reflect.Proxy;

import androidx.media3.common.C;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.TransferListener;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.exoplayer.BaseRenderer;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.FormatHolder;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RendererCapabilities;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.metadata.MetadataOutput;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.video.VideoRendererEventListener;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
import com.shuyu.gsyvideoplayer.media3.Media3Engine;
import com.shuyu.gsyvideoplayer.model.GSYModel;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;

import static org.junit.Assert.*;

/** 17.0.0. Real Media3 source, MP4 extractor, track selector and sample queues.
 * The sample consumer deliberately does not claim hardware decoding or a rendered frame. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class ExoBridgeTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private final Exo2PlayerManager manager = new Exo2PlayerManager();
    private static final String URL = "https://example.invalid/Clip.mp4?id=a%2Fb";
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface output = new Surface(texture);
    private final List<String> events = new ArrayList<>();
    private IjkExo2MediaPlayer player;

    @After public void tearDown() {
        manager.release();
        if (player != null) player.release();
        ExoSourceManager.resetExoMediaSourceInterceptListener();
        output.release();
        texture.release();
    }

    private static Message request(Object value) {
        Message message = Message.obtain();
        message.obj = value;
        return message;
    }

    private void observe(IjkExo2MediaPlayer p) {
        player = p;
        p.setOnPreparedListener(mp -> events.add("ready"));
        p.setOnCompletionListener(mp -> events.add("end"));
        p.setOnSeekCompleteListener(mp -> events.add("seek"));
        p.setOnErrorListener((mp, what, extra) -> {
            events.add("error " + what + "/" + extra);
            return true;
        });
        p.setOnInfoListener((mp, what, extra) -> {
            events.add("info " + what);
            return true;
        });
    }

    private void await(BooleanSupplier condition) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
            if (player != null && player.getPlaybackFailure() != null) throw new AssertionError(player.getPlaybackFailure());
            if (condition.getAsBoolean()) return;
            Thread.sleep(3);
        } while (System.nanoTime() < limit);
        fail("Timed out, events " + events);
    }

    @Test public void managerRoutesCustomHttpsAndPreservesHeadersUntilReset() throws Exception {
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", "player-test");
        headers.put("X-Profile", "a");
        File root = new File(app.getCacheDir(), "legacy-source");
        GSYModel model = new GSYModel(URL, headers, true, 1.4f, false, root, "mp4");
        headers.clear();
        List<String> requests = new ArrayList<>();
        ExoMediaSourceInterceptListener hook = new ExoMediaSourceInterceptListener() {
            @Override public MediaSource getMediaSource(String url, boolean preview, boolean cache,
                                                          boolean looping, File dir) {
                requests.add(url);
                assertTrue(preview);
                assertFalse(cache);
                assertTrue(looping);
                assertEquals(root, dir);
                return null;
            }
            @Override public DataSource.Factory getHttpDataSourceFactory(String agent, TransferListener listener,
                    int connect, int read, Map<String, String> copied, boolean redirects) {
                assertEquals("player-test", agent);
                assertEquals("a", copied.get("X-Profile"));
                assertFalse(redirects);
                assertTrue(connect > 0 && read > 0);
                return () -> new ByteArrayDataSource(new byte[]{1, 2, 3});
            }
            @Override public DataSink.Factory cacheWriteDataSinkFactory(String path, String url) {
                throw new AssertionError("Disk cache disabled");
            }
        };
        ExoSourceManager.setExoMediaSourceInterceptListener(hook);
        assertSame(hook, ExoSourceManager.getExoMediaSourceInterceptListener());
        manager.setPlayerInitSuccessListener((mp, actual) -> {
            assertSame(model, actual);
            observe((IjkExo2MediaPlayer) mp);
        });
        manager.initVideoPlayer(app, request(model), Collections.emptyList(), null);
        assertSame(player, manager.getMediaPlayer());
        assertEquals(Collections.singletonList(URL), requests);
        assertEquals(URL, player.getDataSource());
        assertEquals("mp4", player.getOverrideExtension());
        assertEquals(root, player.getCacheDir());
        assertTrue(player.isLooping());
        assertTrue(player.isPreview());
        assertFalse(player.isCache());
        assertEquals(1.4f, player.getSpeed(), 0f);
        assertEquals(URL, player.getMediaSource().getMediaItem().localConfiguration.uri.toString());
        assertTrue(player.getExoHelper() instanceof ExoSourceManager);
        manager.setSpeedPlaying(1.25f, true);
        manager.setSpeed(Float.NaN, false);
        assertEquals(1.25f, player.getSpeed(), 0f);
        manager.showDisplay(request(output));
        assertSame(output, player.mSurface);
        manager.releaseSurface();
        assertNull(player.mSurface);
        assertTrue(output.isValid());
        SurfaceTexture otherTexture = new SurfaceTexture(1);
        Surface other = new Surface(otherTexture);
        try {
            manager.showDisplay(request(output));
            player.setSurface(other);
            manager.releaseSurface();
            assertSame(other, player.mSurface);
            player.clearVideoSurface();
        } finally {
            other.release();
            otherTexture.release();
        }
        ExoSourceManager.resetExoMediaSourceInterceptListener();
        assertNull(ExoSourceManager.getExoMediaSourceInterceptListener());
        player.setDataSource(app, Uri.parse("https://example.invalid/other.mp4"));
        assertTrue(player.mHeaders.isEmpty());
        player.reset();
        assertNull(player.getDataSource());
        assertNull(player.getMediaSource());
        assertNull(player.getCurrentTracks());
        manager.release();
        assertNull(manager.getMediaPlayer());
        assertFalse(manager.isActuallyPlaying());
        assertEquals(0, manager.getNetSpeed());
    }

    @Test public void preparedCacheLeaseSharesMedia3BytesButNeverAnotherProfilesHit() throws Exception {
        File directory = new File(app.getCacheDir(), "bridge-" + System.nanoTime());
        Map<String, String> profile = Collections.singletonMap("X-Profile", "first");
        class Host extends GSYVideoBaseManager {
            Host() { init(); initContext(app); setPlaybackFactories(Exo2PlayerManager.class, ExoPlayerCacheManager.class); }
        }
        Host host = new Host();
        FutureTask<Void> prepare = new FutureTask<>(() -> {
            Cache disk = ExoSourceManager.acquireCacheSingleInstance(app, directory);
            try {
                String key = ExoSourceManager.buildCacheKey(URL, profile);
                assertNotEquals(ExoSourceManager.buildCacheKey(URL), key);
                CacheDataSource source = new CacheDataSource.Factory().setCache(disk)
                    .setUpstreamDataSourceFactory(() -> new ByteArrayDataSource(new byte[8192])).createDataSource();
                new CacheWriter(source, new DataSpec.Builder().setUri(URL).setKey(key).build(), null, null).cache();
                assertTrue(disk.isCached(key, 0, 8192));
            } finally { ExoSourceManager.releaseCacheSingleInstance(app, directory); }
            return null;
        });
        new Thread(prepare, "GSY test cache").start();
        try {
            prepare.get(10, TimeUnit.SECONDS);
            List<ExoPlayerCacheManager> attached = new ArrayList<>();
            host.setPlayerInitSuccessListener((raw, model) -> {
                ExoPlayerCacheManager cache = (ExoPlayerCacheManager) host.getCurCacheManager();
                IjkExo2MediaPlayer active = (IjkExo2MediaPlayer) raw;
                assertSame(active.getExoHelper(), cache.mExoSourceManager);
                assertTrue(active.isCache());
                assertEquals(directory, active.getCacheDir());
                assertTrue(host.isCacheFile());
                assertTrue(cache.hadCached());
                assertTrue(cache.cachePreview(app, directory, URL, profile));
                assertFalse(cache.cachePreview(app, directory, URL, Collections.singletonMap("X-Profile", "second")));
                assertFalse(cache.cachePreview(app, directory, URL));
                attached.add(cache);
                host.stop();
            });
            host.prepare(URL, profile, false, 1f, true, directory);
            await(() -> !attached.isEmpty() && attached.get(0).mExoSourceManager == null);
            assertEquals(1, attached.size());
            assertFalse(attached.get(0).hadCached());
        } finally { host.releaseMediaPlayer(); }
    }

    @Test public void displayReplacementAndManagerMeasurementsUseTheActiveSource() {
        GSYModel model = new GSYModel(URL, null, false, 1f, false, null, null);
        manager.initVideoPlayer(app, request(model), null, null);
        observe((IjkExo2MediaPlayer) manager.getMediaPlayer());
        assertTrue(player.isPlayable());
        assertFalse(manager.isSurfaceSupportLockCanvas());
        assertEquals(0, manager.getBufferedPercentage());
        assertEquals("Media3", player.getMediaInfo().mMediaPlayerName);
        assertNull(player.getVideoFormat());
        assertNull(player.getVideoRenderer());
        assertEquals(C.AUDIO_SESSION_ID_UNSET, player.getAudioSessionId());
        assertThrows(UnsupportedOperationException.class, () -> player.setDataSource(new FileDescriptor()));
        assertEquals(URL, player.getDataSource());
        player.onVideoSizeChanged(null, new VideoSize(720, 480, 0, 8f / 9f));
        assertEquals(640, manager.getVideoWidth());
        assertEquals(480, manager.getVideoHeight());
        assertEquals(1, manager.getVideoSarNum());
        assertEquals(1, manager.getVideoSarDen());

        List<Boolean> wake = new ArrayList<>();
        SurfaceHolder holder = (SurfaceHolder) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SurfaceHolder.class}, (proxy, method, args) -> {
                if (method.getName().equals("getSurface")) return output;
                if (method.getName().equals("setKeepScreenOn")) {
                    wake.add((Boolean) args[0]);
                    return null;
                }
                throw new AssertionError(method.getName());
            });
        player.setScreenOnWhilePlaying(true);
        player.setDisplay(holder);
        assertSame(output, player.mSurface);
        player.setScreenOnWhilePlaying(false);
        player.setScreenOnWhilePlaying(true);
        player.setDisplay(null);
        assertNull(player.mSurface);
        assertEquals(Arrays.asList(true, false, true, false), wake);
        assertTrue(output.isValid());
        manager.release();
        assertEquals(0, manager.getVideoWidth());
        assertEquals(0, manager.getVideoHeight());
    }

    @Test public void metadataAndAnalyticsCannotAcknowledgePlaybackOrOverwriteIntent() {
        observe(new IjkExo2MediaPlayer(app));
        player.setSpeed(1.5f, 1f);
        player.setKeepInBackground(true);
        player.setLooping(false);
        player.onCues(CueGroup.EMPTY_TIME_ZERO);
        player.onRepeatModeChanged(Player.REPEAT_MODE_ALL);
        player.onRepeatModeChanged(null, Player.REPEAT_MODE_ONE);
        player.onShuffleModeEnabledChanged(true);
        player.onShuffleModeChanged(null, true);
        player.onMetadata(null, new Metadata());
        player.onPlaybackParametersChanged(PlaybackParameters.DEFAULT);
        player.onPlaybackParametersChanged(null, PlaybackParameters.DEFAULT);
        player.onDrmKeysLoaded(null);
        player.onDrmSessionManagerError(null, new IllegalStateException("renewal"));
        player.onDrmKeysRestored(null);
        player.onDrmKeysRemoved(null);
        player.onAudioUnderrun(null, 256, 20L, 10L);
        player.audioSessionId = 42;
        assertEquals(42, player.getAudioSessionId());
        player.onAudioDisabled(null, new DecoderCounters());
        assertEquals(C.AUDIO_SESSION_ID_UNSET, player.getAudioSessionId());
        assertEquals(1.5f, player.getSpeed(), 0f);
        assertFalse(player.isLooping());
        assertFalse(player.isPlaying());
        assertTrue(events.isEmpty());
        assertNull(player.getPlaybackFailure());
    }

    @Test public void stateEdgesAndOutputEventsRemainDistinctFromIntentAndAnalytics() {
        observe(new IjkExo2MediaPlayer(app));
        player.onPlayWhenReadyChanged(true, Player.STATE_READY);
        assertEquals(Player.STATE_READY, player.getPlayWhenReadyChangeReason());
        assertTrue(events.isEmpty());
        player.onPlaybackStateChanged(Player.STATE_BUFFERING);
        player.onPlaybackStateChanged(Player.STATE_BUFFERING);
        player.onPlaybackStateChanged(Player.STATE_READY);
        player.onPlaybackStateChanged(Player.STATE_READY);
        assertEquals(Arrays.asList("info " + IMediaPlayer.MEDIA_INFO_BUFFERING_START,
            "info " + IMediaPlayer.MEDIA_INFO_BUFFERING_END, "ready"), events);
        player.onPositionDiscontinuity(null, null, Player.DISCONTINUITY_REASON_SEEK);
        assertTrue(events.contains("seek"));
        player.onPlaybackStateChanged(Player.STATE_ENDED);
        player.onPlaybackStateChanged(Player.STATE_ENDED);
        assertEquals(1, Collections.frequency(events, "end"));
        player.setSurface(output);
        player.onRenderedFirstFrame(null, new Object(), 92);
        assertEquals(C.TIME_UNSET, player.getFirstFrameTimeMs());
        player.onRenderedFirstFrame(null, output, 127);
        player.onRenderedFirstFrame(null, output, 144);
        assertEquals(127, player.getFirstFrameTimeMs());
        player.clearVideoSurface();
        player.onVideoSizeChanged(null, new VideoSize(720, 480, 0, 8f / 9f));
        assertEquals(640, player.getVideoWidth());
        assertEquals(480, player.getVideoHeight());
        player.onDroppedVideoFrames(null, 3, 100);
        player.onDroppedVideoFrames(null, 2, 200);
        assertEquals(5, player.getDroppedVideoFrames());
        player.onBandwidthEstimate(null, 300, 50, 230000);
        assertEquals(230000, player.getBandwidthEstimateBitsPerSecond());
        assertEquals(0, player.getTransferBytesPerSecond());
        PlaybackException failure = new PlaybackException("test", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND);
        player.onPlayerError(failure);
        assertSame(failure, player.getPlaybackFailure());
        assertEquals("error " + failure.errorCode + "/" + IMediaPlayer.MEDIA_ERROR_UNKNOWN, events.get(events.size() - 1));
    }

    @Test public void releasingOrStoppingBeforeQueuedPrepareCancelsTheAttempt() {
        observe(new IjkExo2MediaPlayer(app));
        player.setDataSource(URL);
        player.start();
        player.prepareAsync();
        assertThrows(IllegalStateException.class, player::prepareAsync);
        player.stopPlayback();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(events.isEmpty());
        assertNull(player.mInternalPlayer);
        assertFalse(player.isPlaying());
        player.prepareAsync();
        player.release();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNull(player.mInternalPlayer);
        assertTrue(events.isEmpty());
        assertThrows(IllegalStateException.class, () -> player.seekTo(100));
    }

    @Test public void sourceFailureDoesNotEmitPreparedAndAReentrantReleaseCannotResume() {
        observe(new IjkExo2MediaPlayer(app));
        player.prepareAsync();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(player.getPlaybackFailure() instanceof IllegalStateException);
        assertEquals(Collections.singletonList("error " + IMediaPlayer.MEDIA_ERROR_UNKNOWN + "/" +
            IMediaPlayer.MEDIA_ERROR_UNKNOWN), events);
        assertFalse(player.isActuallyPlaying());
        events.clear();
        player.setOnInfoListener((mp, what, extra) -> {
            if (what == IMediaPlayer.MEDIA_INFO_BUFFERING_END) mp.release();
            return true;
        });
        player.onPlaybackStateChanged(Player.STATE_BUFFERING);
        player.onPlaybackStateChanged(Player.STATE_READY);
        assertTrue(events.isEmpty());
    }

    @Test public void suppliedSelectorAndRendererConsumeBothAudioTracksThroughThePublishedManager() throws Exception {
        assertSame(Looper.getMainLooper(), manager.requiredLooper());
        PlaybackEngine direct = manager.sessionFactory().create(app);
        try {
            assertTrue(direct instanceof Media3Engine);
            assertNotNull(direct.capability(TrackSelection.class));
        } finally { direct.release(); }
        File clip = new File("../app/src/main/res/raw/dual_audio_test.mp4");
        assertTrue(Files.size(clip.toPath()) > 0);
        GSYModel model = new GSYModel(Uri.fromFile(clip.getCanonicalFile()).toString(), null,
            false, 1f, false, null, null);
        manager.initVideoPlayer(app, request(model), null, null);
        observe((IjkExo2MediaPlayer) manager.getMediaPlayer());
        DefaultTrackSelector selector = new DefaultTrackSelector(app);
        DefaultLoadControl load = new DefaultLoadControl();
        AtomicInteger samples = new AtomicInteger();
        DefaultRenderersFactory factory = new DefaultRenderersFactory(app) {
            @Override public Renderer[] createRenderers(Handler handler, VideoRendererEventListener video,
                    AudioRendererEventListener audio, TextOutput text, MetadataOutput metadata) {
                return new Renderer[]{new SampleReader(samples)};
            }
        };
        player.setRendererFactory(factory);
        player.setTrackSelector(selector);
        player.setLoadControl(load);
        manager.setVolume(.25f, .75f);
        manager.setNeedMute(true);
        manager.setSeekParameter(SeekParameters.PREVIOUS_SYNC);
        manager.bindStartPermission(() -> false);
        manager.start();
        player.prepareAsync();
        await(() -> events.contains("ready") && samples.get() > 0);
        assertSame(selector, player.getTrackSelector());
        assertSame(load, player.getLoadControl());
        assertSame(factory, player.getRendererFactory());
        assertEquals(C.TRACK_TYPE_AUDIO, player.mInternalPlayer.getRendererType(0));
        assertNull("Audio-only pipelines cannot expose audio as the video renderer", player.getVideoRenderer());
        assertNull(player.getVideoFormat());
        assertEquals(player.mInternalPlayer.getAudioSessionId(), player.getAudioSessionId());
        assertEquals(player.mInternalPlayer.getBufferedPercentage(), manager.getBufferedPercentage());
        assertSame(SeekParameters.PREVIOUS_SYNC, player.mInternalPlayer.getSeekParameters());
        assertFalse(manager.isPlaying());
        assertEquals(0, player.mInternalPlayer.getVolume(), 0f);
        manager.setNeedMute(false);
        assertEquals(.5f, player.mInternalPlayer.getVolume(), 0f);
        player.setVolume(.1f, .3f);
        assertEquals(.2f, player.mInternalPlayer.getVolume(), .00001f);
        player.setLogEnabled(true);
        player.setLogEnabled(false);
        player.setWakeMode(app, 0);
        assertTrue(manager.getDuration() > 1000);
        assertEquals(2, Arrays.stream(player.getTrackInfo())
            .filter(t -> t.getTrackType() == ITrackInfo.MEDIA_TRACK_TYPE_AUDIO).count());
        Tracks.Group next = null;
        int index = -1;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSelected(i)) { next = group; index = i; break; }
            }
        }
        assertNotNull(next);
        TrackSelectionOverride change = new TrackSelectionOverride(next.getMediaTrackGroup(), index);
        selector.setParameters(selector.buildUponParameters().setOverrideForType(change));
        int selected = index;
        await(() -> samples.get() >= 2 && player.getCurrentTracks().getGroups().stream().anyMatch(group ->
            group.getMediaTrackGroup().equals(change.mediaTrackGroup) && group.isTrackSelected(selected)));
        assertTrue(samples.get() >= 2);
        manager.bindStartPermission(() -> true);
        manager.start();
        await(manager::isActuallyPlaying);
        manager.pause();
        assertFalse(manager.isPlaying());
        manager.setSeekParameter(SeekParameters.EXACT);
        manager.seekTo(700);
        await(() -> events.contains("seek") && !player.isAwaitingSeekReady());
        assertEquals(700, manager.getCurrentPosition());
        assertEquals(C.TIME_UNSET, player.getFirstFrameTimeMs());
        manager.stop();
        assertFalse(manager.isActuallyPlaying());
        assertNull(player.mInternalPlayer);
        assertEquals(0L, manager.getDuration());
        manager.release();
        assertNull(manager.getMediaPlayer());
    }

    @Test public void applicationSuppliedSourceFindsTheVideoRendererAfterAudio() throws Exception {
        File clip = new File("../app/src/main/res/raw/dual_audio_test.mp4").getCanonicalFile();
        observe(new IjkExo2MediaPlayer(app));
        MediaSource source = player.getExoHelper().getMediaSource(
            Uri.fromFile(clip).toString(), false, false, false, null, null);
        player.setMediaSource(source);
        assertSame(source, player.getMediaSource());
        AtomicInteger video = new AtomicInteger();
        SampleReader reader = new SampleReader(video, C.TRACK_TYPE_VIDEO);
        player.setRendererFactory(new DefaultRenderersFactory(app) {
            @Override public Renderer[] createRenderers(Handler handler, VideoRendererEventListener events,
                    AudioRendererEventListener audio, TextOutput text, MetadataOutput metadata) {
                return new Renderer[]{new SampleReader(new AtomicInteger()), reader};
            }
        });
        player.prepareAsync();
        await(() -> events.contains("ready") && video.get() > 0);
        assertTrue(player.getTrackSelector() instanceof DefaultTrackSelector);
        assertSame(reader, player.getVideoRenderer());
        player.reset();
        assertNull(player.getVideoRenderer());
    }

    @Test public void originalFeedBackendPreloadsThenAdoptsAndSeeksTheLocalSource() throws Exception {
        File clip = new File("../app/src/main/res/raw/dual_audio_test.mp4").getCanonicalFile();
        PlaybackItem current = new PlaybackItem("local", Uri.fromFile(clip).toString());
        Media3FeedBackend defaults = new Media3FeedBackend(app);
        try {
            assertNotNull(defaults.capability(TrackSelection.class));
            assertFalse(defaults.isPlaying());
        } finally {
            defaults.release();
        }
        AtomicInteger samples = new AtomicInteger();
        Media3FeedBackend feed = new Media3FeedBackend(app,
            (handler, video, audio, text, metadata) -> new Renderer[]{new SampleReader(samples)});
        try {
            feed.setListener(new PlaybackEngine.Listener() {
                @Override public void onReady(PlaybackItem item) { assertSame(current, item); events.add("ready"); }
                @Override public void onSeekComplete(PlaybackItem item) { assertSame(current, item); events.add("seek"); }
                @Override public void onPreloaded(PlaybackItem item) { assertSame(current, item); events.add("warm"); }
                @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                    throw new AssertionError(cause);
                }
            });
            feed.setSurface(output);
            feed.setMuted(true);
            feed.setSpeed(1.25f);
            feed.preload(current, 1, 1000);
            await(() -> events.contains("warm"));
            assertEquals(0, samples.get());
            feed.select(current, 1, false);
            await(() -> events.contains("ready") && samples.get() > 0);
            assertFalse(feed.isPlaying());
            assertTrue(feed.getDuration() > 1000L);
            feed.seekTo(720);
            await(() -> events.contains("seek"));
            assertEquals(720, feed.getCurrentPosition());
            feed.setPlayWhenReady(true);
            await(feed::isPlaying);
            feed.setPlayWhenReady(false);
            assertFalse(feed.isPlaying());
            assertEquals(Arrays.asList("warm", "ready", "seek"), events);
        } finally {
            feed.release();
        }
        assertTrue(output.isValid());
    }

    /** Consume real AAC or AVC samples without simulating a hardware decoder. */
    private static final class SampleReader extends BaseRenderer {
        private final AtomicInteger samples;
        private final FormatHolder format = new FormatHolder();
        private final DecoderInputBuffer buffer = new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL);
        private boolean loaded;
        SampleReader(AtomicInteger samples) { this(samples, C.TRACK_TYPE_AUDIO); }
        SampleReader(AtomicInteger samples, int type) { super(type); this.samples = samples; }
        @Override public String getName() { return "TestSamples-" + getTrackType(); }
        @Override public int supportsFormat(Format input) {
            String mime = getTrackType() == C.TRACK_TYPE_AUDIO ? MimeTypes.AUDIO_AAC : MimeTypes.VIDEO_H264;
            return RendererCapabilities.create(mime.equals(input.sampleMimeType)
                ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_TYPE);
        }
        @Override public boolean isReady() { return loaded; }
        @Override public boolean isEnded() { return hasReadStreamToEnd(); }
        @Override protected void onDisabled() { loaded = false; }
        @Override public void render(long now, long elapsed) {
            if (loaded) return;
            buffer.clear();
            int result = readSource(format, buffer, 0);
            if (result == C.RESULT_FORMAT_READ) result = readSource(format, buffer, 0);
            if (result == C.RESULT_BUFFER_READ && !buffer.isEndOfStream()
                && buffer.data != null && buffer.data.position() > 0) {
                loaded = true;
                samples.incrementAndGet();
            }
        }
    }
}
