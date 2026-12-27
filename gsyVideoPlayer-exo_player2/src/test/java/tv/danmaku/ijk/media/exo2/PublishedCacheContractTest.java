package tv.danmaku.ijk.media.exo2;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.provider.MediaStore;
import org.robolectric.shadows.ShadowContentResolver;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import android.net.Uri;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.source.MediaSource;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

/** 17.0.0. Call the v15/v16 facade against real Media3 cache files, byte ranges and indexes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class PublishedCacheContractTest {
    private static final String URL = "https://example.invalid/Clip.mp4?sample=A%2Fb";
    private static final Map<String, String> PROFILE = Collections.singletonMap("X-Profile", "A");
    private final Context app = RuntimeEnvironment.getApplication();
    private final File root = new File(app.getCacheDir(), "consumer-" + System.nanoTime());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger sinks = new AtomicInteger();
    private volatile String sinkPath;
    private volatile int connectTimeout, readTimeout;
    private final boolean originalTcp = ExoSourceManager.isForceRtspTcp();
    private final int originalConnect = ExoSourceManager.getHttpConnectTimeout();
    private final int originalRead = ExoSourceManager.getHttpReadTimeout();
    private final androidx.media3.database.DatabaseProvider originalDb = ExoSourceManager.getDatabaseProvider();
    private byte[] movie;

    @Before public void installOrigin() throws Exception {
        movie = Files.readAllBytes(new File("../app/src/main/res/raw/dual_audio_test.mp4").toPath());
        ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
            @Override public MediaSource getMediaSource(String url, boolean preview, boolean cache,
                                                         boolean looping, File root) {
                assertTrue(URL.equals(url) || "rtsp://example.invalid/live".equals(url));
                return null;
            }
            @Override public DataSource.Factory getHttpDataSourceFactory(String userAgent, TransferListener listener,
                    int connect, int read, Map<String, String> headers, boolean redirects) {
                connectTimeout = connect;
                readTimeout = read;
                return () -> new ByteArrayDataSource(uri -> {
                    requests.incrementAndGet();
                    return movie;
                });
            }
            @Override public DataSink.Factory cacheWriteDataSinkFactory(String path, String url) {
                assertEquals(URL, url);
                sinkPath = path;
                sinks.incrementAndGet();
                return null;
            }
        });
    }

    @After public void cleanUp() {
        CacheHelper.release();
        worker.shutdownNow();
        ExoSourceManager.resetExoMediaSourceInterceptListener();
        ExoSourceManager.setHttpConnectTimeout(originalConnect);
        ExoSourceManager.setHttpReadTimeout(originalRead);
        ExoSourceManager.setRtspTimeout(-1);
        ExoSourceManager.setForceRtspTcp(originalTcp);
        ExoSourceManager.setDatabaseProvider(originalDb);
    }

    private <T> T io(Callable<T> task) throws Exception {
        return worker.submit(task).get(12, TimeUnit.SECONDS);
    }

    private void waitFor(BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (ready.getAsBoolean()) return;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        fail("Timed out waiting for a Media3 cache transition");
    }

    @Test public void stringAndUriOverloadsChooseTheSameProtocol() {
        for (String url : new String[]{"rtmp://media.invalid/live", "RTMP://media.invalid/live.m3u8"}) {
            assertEquals(ExoSourceManager.TYPE_RTMP, ExoSourceManager.inferContentType(url, null));
            assertEquals(ExoSourceManager.TYPE_RTMP, ExoSourceManager.inferContentType(Uri.parse(url), null));
        }
        assertEquals(C.CONTENT_TYPE_HLS, ExoSourceManager.inferContentType("HTTPS://example.invalid/Video.M3U8", null));
        assertEquals(C.CONTENT_TYPE_RTSP, ExoSourceManager.inferContentType("RTSP://example.invalid/live", null));
        assertEquals(C.CONTENT_TYPE_HLS, ExoSourceManager.inferContentType(Uri.parse(URL), ".m3u8"));
        assertEquals(C.CONTENT_TYPE_DASH, ExoSourceManager.inferContentType(URL, "mpd"));
        ExoSourceManager.setRtspTimeout(1300);
        ExoSourceManager.setForceRtspTcp(!originalTcp);
        assertEquals(!originalTcp, ExoSourceManager.isForceRtspTcp());
        ExoSourceManager rtsp = ExoSourceManager.newInstance(app, PROFILE);
        try {
            assertTrue(rtsp.getMediaSource("rtsp://example.invalid/live", false, false, false, null, null)
                instanceof androidx.media3.exoplayer.rtsp.RtspMediaSource);
        } finally {
            rtsp.release();
        }
    }

    @Test public void decoratingAnExistingInterceptorPreservesItsTransportAndDiskRequests() throws Exception {
        ExoMediaSourceInterceptListener previous = ExoSourceManager.getExoMediaSourceInterceptListener();
        List<String> stages = new ArrayList<>();
        ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
            @Override public MediaSource getMediaSource(String url, boolean preview, boolean cache,
                                                         boolean loop, File dir) {
                stages.add("source");
                assertTrue(cache);
                assertEquals(root, dir);
                return previous.getMediaSource(url, preview, cache, loop, dir);
            }
            @Override public DataSink.Factory cacheWriteDataSinkFactory(String path, String url) {
                stages.add("disk");
                return previous.cacheWriteDataSinkFactory(path, url);
            }
            @Override public DataSource.Factory getHttpDataSourceFactory(String agent, TransferListener listener,
                    int connect, int read, Map<String, String> headers, boolean redirects) {
                stages.add("transport");
                assertEquals(PROFILE, headers);
                return previous.getHttpDataSourceFactory(agent, listener, connect, read, headers, redirects);
            }
        });
        io(() -> {
            ExoSourceManager source = ExoSourceManager.newInstance(app, PROFILE);
            try {
                assertEquals(URL, source.getMediaSource(URL, false, true, false, root, null)
                    .getMediaItem().localConfiguration.uri.toString());
                assertEquals(ExoSourceManager.getCachePath(app, root), sinkPath);
            } finally {
                source.release();
            }
            return null;
        });
        assertEquals(java.util.Arrays.asList("source", "disk", "transport"), stages);
        assertEquals(0, requests.get());
    }

    @Test public void inheritedFactoriesUseTheSameTimeoutsAndDiskLeases() throws Exception {
        ExoSourceManager.setSkipSSLChain(false);
        assertFalse(ExoSourceManager.isSkipSSLChain());
        ExoSourceManager.setHttpConnectTimeout(1703);
        ExoSourceManager.setHttpReadTimeout(4201);
        ExoSourceManager.setCacheMaxSize(3_000_000L);
        StandaloneDatabaseProvider db = new StandaloneDatabaseProvider(app);
        ExoSourceManager.setDatabaseProvider(db);
        assertSame(db, ExoSourceManager.getDatabaseProvider());
        try {
            io(() -> {
                DataSource.Factory[] factories = {
                    ExoSourceManager.getHttpDataSourceFactory(app, false, null, PROFILE),
                    ExoSourceManager.getDataSourceFactory(app, true, "fixture", PROFILE)
                };
                for (DataSource.Factory f : factories) {
                    DataSource data = f.createDataSource();
                    try {
                        assertEquals(ExoSourceManager.getHttpConnectTimeout(), connectTimeout);
                        assertEquals(1703, connectTimeout);
                        assertEquals(ExoSourceManager.getHttpReadTimeout(), readTimeout);
                        assertEquals(4201, readTimeout);
                        assertEquals(movie.length, data.open(new DataSpec(Uri.parse(URL))));
                    } finally {
                        data.close();
                    }
                }
                assertEquals(3_000_000L, ExoSourceManager.getCacheMaxSize());
                Cache cache = ExoSourceManager.acquireCacheSingleInstance(app, root, true);
                try {
                    assertSame(cache, ExoSourceManager.getCacheSingleInstance(app, root));
                    assertThrows(IllegalStateException.class, ExoSourceManager::resetCacheMaxSize);
                    ExoSourceManager source = ExoSourceManager.newInstance(app, PROFILE);
                    try {
                        assertNotNull(source.getMediaSource(URL, false, true, false, root, null));
                        assertFalse(source.hadCached());
                        assertEquals(1, sinks.get());
                        assertEquals(ExoSourceManager.getCachePath(app, root), sinkPath);
                    } finally {
                        source.release();
                    }
                } finally {
                    ExoSourceManager.releaseCacheSingleInstance(app, root);
                }
                return null;
            });
        } finally {
            ExoSourceManager.resetCacheMaxSize();
            db.close();
        }
        assertEquals(ExoSourceManager.DEFAULT_CACHE_MAX_SIZE, ExoSourceManager.getCacheMaxSize());
    }

    @Test public void cancelledPrefetchCanBeRetriedAndPurgedWithoutAnotherAccountsBytes() throws Exception {
        CacheHelper preloader = new CacheHelper();
        ExoPlayerCacheManager facade = new ExoPlayerCacheManager();
        Uri uri = Uri.parse(URL);
        io(() -> {
            assertThrows(IllegalArgumentException.class, () -> preloader.preCacheVideo(app,
                Uri.parse("https://example.invalid/live.m3u8"), 1024, null));
            AtomicInteger bytes = new AtomicInteger();
            preloader.preCacheVideo(app, uri, 1024, (total, done, added) -> {
                assertNotNull(preloader.cacheWriter);
                bytes.set((int) done);
            });
            assertNull(preloader.cacheWriter);
            assertEquals(1024, bytes.get());
            assertFalse(ExoSourceManager.cachePreView(app, null, URL));
            assertThrows(InterruptedIOException.class, () -> preloader.preCacheVideo(app, uri,
                root, false, null, PROFILE, C.LENGTH_UNSET, (total, done, added) -> preloader.cancel()));
            assertEquals(CacheHelper.Availability.UNKNOWN, CacheHelper.inspect(app, root, PROFILE, "clip", URL));
            preloader.preCacheVideo(app, uri, root, false, null, PROFILE, 2048, null);
            assertEquals(CacheHelper.Availability.PARTIAL, CacheHelper.inspect(app, root, PROFILE, "clip", URL));
            preloader.preCacheVideo(app, uri, root, false, null, PROFILE, C.LENGTH_UNSET, null);
            assertEquals(CacheHelper.Availability.COMPLETE, CacheHelper.inspect(app, root, PROFILE, "clip", URL));
            assertFalse(ExoSourceManager.cachePreView(app, root, URL));
            assertTrue(ExoSourceManager.cachePreView(app, root, URL, PROFILE));
            Cache disk = ExoSourceManager.acquireCacheSingleInstance(app, root);
            try {
                assertTrue(Media3CacheExportHelper.isCompleteMp4Cache(disk, URL, PROFILE));
                assertFalse(Media3CacheExportHelper.isCompleteMp4Cache(disk, URL));
                ExoSourceManager.removeCache(disk, URL);
                assertTrue(disk.isCached(ExoSourceManager.buildCacheKey(URL, PROFILE), 0, movie.length));
            } finally {
                ExoSourceManager.releaseCacheSingleInstance(app, root);
            }
            return null;
        });
        // A format-agnostic cache progress listener requires real downloaded bytes.
        // Probing the index must not invent progress or download the source again.
        AtomicInteger notifications = new AtomicInteger();
        facade.setCacheAvailableListener((file, url, progress) -> notifications.incrementAndGet());
        int before = requests.get();
        facade.probeCacheAsync(app, root, URL, PROFILE);
        waitFor(() -> facade.cachePreview(app, root, URL, PROFILE));
        assertEquals(0, notifications.get());
        assertEquals(before, requests.get());
        io(() -> {
            facade.clearCache(app, root, URL);
            assertFalse(facade.cachePreview(app, root, URL, PROFILE));
            return null;
        });
        facade.release();
    }

    /** Existing app subclasses rely on both the constructor and inherited static helpers. */
    private static final class CachedMovie extends Media3CacheExportHelper {
        final File file;
        CachedMovie(File file) { this.file = file; }
        byte[] readVerified() throws Exception {
            assertTrue(Media3CacheExportHelper.verifyMp4Header(file));
            return Files.readAllBytes(file.toPath());
        }
    }

    private static final class ExportJob extends Media3CacheExportUtils implements Media3CacheExportUtils.ExportCallback {
        final List<Float> progress = new ArrayList<>();
        CachedMovie result;
        Exception error;
        @Override public void onProgress(float value) {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            assertFalse(finished());
            assertTrue(value >= 0 && value <= 1);
            if (!progress.isEmpty()) assertTrue(value >= progress.get(progress.size() - 1));
            progress.add(value);
        }
        @Override public void onSuccess(File file) {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            assertFalse(finished());
            assertEquals(1f, progress.get(progress.size() - 1), 0f);
            result = new CachedMovie(file);
        }
        @Override public void onError(Exception cause) {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            assertFalse(finished());
            error = cause;
        }
        boolean finished() { return result != null || error != null; }
        CachedMovie verified() {
            if (error != null) throw new AssertionError(error);
            return result;
        }
    }

    // A caller compiled against the old nested interface may route all export
    // results through its own dispatcher. Check thread ownership at that boundary.
    private Media3CacheExportUtils.ExportCallback dispatchTo(Media3CacheExportUtils.ExportCallback target) {
        return new Media3CacheExportUtils.ExportCallback() {
            @Override public void onProgress(float value) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                target.onProgress(value);
            }
            @Override public void onSuccess(File file) {
                assertTrue(file.isFile());
                target.onSuccess(file);
            }
            @Override public void onError(Exception error) {
                assertNotNull(error);
                target.onError(error);
            }
        };
    }

    @Test public void offlineExportIsByteExactAndFailedProfileCannotReplacePreviousTarget() throws Exception {
        io(() -> {
            new CacheHelper().preCacheVideo(app, Uri.parse(URL), root, false, null, PROFILE, C.LENGTH_UNSET, null);
            return null;
        });
        int fetched = requests.get();
        File target = new File(root, "saved.mp4");
        ExportJob success = new ExportJob();
        Media3CacheExportUtils.export(app, URL, root, PROFILE, target, false, dispatchTo(success));
        waitFor(success::finished);
        assertEquals(target, success.verified().file);
        assertArrayEquals(movie, success.result.readVerified());
        ExportJob wrongProfile = new ExportJob();
        Media3CacheExportUtils.export(app, URL, root, Collections.singletonMap("X-Profile", "B"),
            target, false, dispatchTo(wrongProfile));
        waitFor(wrongProfile::finished);
        assertTrue(wrongProfile.error instanceof java.io.IOException);
        assertTrue(wrongProfile.progress.isEmpty());
        assertArrayEquals(movie, Files.readAllBytes(target.toPath()));
        assertEquals(fetched, requests.get());
    }

    @Test public void legacyExportFetchesWhenNeededAndPublishesOnlyAfterTheGalleryCopy() throws Exception {
        ExportJob job = new ExportJob();
        File destination = new File(root, "local.mp4");
        Media3CacheExportUtils.export(app, URL, destination, job);
        waitFor(job::finished);
        assertArrayEquals(movie, job.verified().readVerified());
        assertEquals(1, requests.get());
        Uri item = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "71");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Shadows.shadowOf(app.getContentResolver()).registerOutputStream(item, bytes);
        CountDownLatch done = new CountDownLatch(1);
        List<ContentValues> rows = new ArrayList<>();
        ShadowContentResolver.registerProviderInternal("media", new ContentProvider() {
            @Override public boolean onCreate() { return true; }
            @Override public Cursor query(Uri uri, String[] projection, String selection,
                    String[] args, String order) { throw new AssertionError(uri); }
            @Override public String getType(Uri uri) { return "video/mp4"; }
            @Override public Uri insert(Uri uri, ContentValues values) {
                assertEquals(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, uri);
                rows.add(new ContentValues(values));
                return item;
            }
            @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
                assertEquals(item, uri);
                assertArrayEquals(movie, bytes.toByteArray());
                rows.add(new ContentValues(values));
                done.countDown();
                return 1;
            }
            @Override public int delete(Uri uri, String where, String[] args) { throw new AssertionError(uri); }
        });
        Media3CacheExportUtils.copyToSystemGallery(app, destination, "saved.mp4");
        assertTrue(done.await(6, TimeUnit.SECONDS));
        assertEquals(2, rows.size());
        assertEquals("saved.mp4", rows.get(0).getAsString(MediaStore.Video.Media.DISPLAY_NAME));
        assertEquals("video/mp4", rows.get(0).getAsString(MediaStore.Video.Media.MIME_TYPE));
        assertEquals(Integer.valueOf(1), rows.get(0).getAsInteger(MediaStore.Video.Media.IS_PENDING));
        assertEquals(Integer.valueOf(0), rows.get(1).getAsInteger(MediaStore.Video.Media.IS_PENDING));
    }

    @Test public void downloadFacadeUsesOneScopedIndexAndPausesBeforeRemovingById() throws Exception {
        assertEquals("downloadManager never init",
            assertThrows(Exception.class, CacheHelper::getDownloadManager).getMessage());
        assertEquals(CacheHelper.Availability.OFFLINE_READY, CacheHelper.Availability.valueOf("OFFLINE_READY"));
        assertArrayEquals(new CacheHelper.Availability[]{CacheHelper.Availability.UNKNOWN,
            CacheHelper.Availability.PARTIAL, CacheHelper.Availability.COMPLETE,
            CacheHelper.Availability.OFFLINE_READY}, CacheHelper.Availability.values());
        io(() -> {
            CacheHelper.ensureDownloadManagerInitialized(app, root, false, "fixture", PROFILE);
            return null;
        });
        DownloadManager manager = CacheHelper.getDownloadManager();
        assertSame(com.shuyu.gsyvideoplayer.media3.CacheHelper.getDownloadManager(), manager);
        waitFor(manager::isInitialized);
        // Require a charging device so both requests can be inspected before completion.
        manager.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(
            androidx.media3.exoplayer.scheduler.Requirements.DEVICE_CHARGING));
        CacheHelper.download("one", Uri.parse(URL));
        CacheHelper.download(app, root, false, "fixture", PROFILE, "two", Uri.parse(URL + "&variant=two"));
        CacheHelper.pause();
        assertTrue(manager.getDownloadsPaused());
        waitFor(() -> manager.getCurrentDownloads().size() == 2);
        CacheHelper.removeDownload(app, root, PROFILE, "one");
        waitFor(() -> manager.getCurrentDownloads().size() == 1);
        assertEquals("two", manager.getCurrentDownloads().get(0).request.id);
        CacheHelper.clearDownloads(app, root, PROFILE);
        waitFor(() -> manager.getCurrentDownloads().isEmpty());
        CacheHelper.release();
        assertEquals("downloadManager never init",
            assertThrows(Exception.class, CacheHelper::getDownloadManager).getMessage());
    }
}
