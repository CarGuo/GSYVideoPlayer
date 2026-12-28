package com.shuyu.gsyvideoplayer.media3;

import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;

import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSourceUtil;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.scheduler.Requirements;

import com.shuyu.gsyvideoplayer.core.OfflineMediaStore.Status;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

/** 17.0.0. Explicit jobs and offline playback must agree on headers, segments and completed downloads. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class Media3OfflineStoreTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private final File root = new File(app.getCacheDir(), "offline-" + System.nanoTime());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicInteger reads = new AtomicInteger();
    private static final String URL = "https://example.invalid/vod.m3u8";
    private static final String HLS = "#EXTM3U\n#EXT-X-TARGETDURATION:3\n#EXTINF:3,\nfirst.ts\n" +
        "#EXTINF:3,\nsecond.ts\n#EXT-X-ENDLIST\n";

    @After public void close() {
        worker.shutdownNow();
        ExoSourceManager.resetLegacyInterceptor();
    }

    private PlaybackItem item(String account, boolean offline) {
        return new PlaybackItem.Builder("demo", URL).cacheDir(root).cache(true)
            .headers(Collections.singletonMap("X-Profile", account)).offlineOnly(offline).build();
    }

    private final Media3SourceInterceptor origin = new Media3SourceInterceptor() {
        @Override public DataSource.Factory getHttpDataSourceFactory(String agent, TransferListener listener,
                int connect, int read, Map<String, String> headers, boolean redirects) {
            assertEquals("alice", headers.get("X-Profile"));
            return () -> new ByteArrayDataSource(uri -> {
                reads.incrementAndGet();
                if (URL.equals(uri.toString()) || "/manifest".equals(uri.getPath())) return HLS.getBytes(StandardCharsets.UTF_8);
                if ("/dash".equals(uri.getPath())) return PlaybackCacheRoutingTest.dashManifest(false);
                if ("https://media.invalid/dash-seg.m4s".equals(uri.toString())) return new byte[4096];
                assertTrue(uri.toString().endsWith(".ts"));
                return new byte[4096];
            });
        }
    };

    @Test public void defaultDownloadNeverInheritsAnUnrelatedPlayersHttpHook() throws Exception {
        ExoSourceManager.setLegacyInterceptor(origin);
        worker.submit(() -> {
            PlaybackItem request = item("bob", false);
            Media3OfflineStore local = new Media3OfflineStore();
            assertTrue(local.upstream(app, request) instanceof DefaultHttpDataSource.Factory);
            CancellationSignal cancelled = new CancellationSignal();
            cancelled.cancel();
            assertThrows(OperationCanceledException.class, () -> local.download(app, request, cancelled,
                (bytes, total) -> fail("Cancelled before download")));
            return null;
        }).get(5, TimeUnit.SECONDS);
    }

    @Test public void explicitHttpHooksKeepHttpsHeadersAndByteRangesOnBothEntryPoints() throws Exception {
        String https = "https://example.invalid/Clip.mp4?media=first%2Flast";
        Map<String, String> headers = new java.util.HashMap<>();
        headers.put("User-Agent", "test-client");
        headers.put("X-Profile", "alice");
        headers.put("allowCrossProtocolRedirects", "false");
        PlaybackItem request = new PlaybackItem.Builder("clip", https).headers(headers).build();
        headers.put("X-Profile", "other");
        AtomicInteger legacy = new AtomicInteger(), scoped = new AtomicInteger();
        class HttpHook implements Media3SourceInterceptor {
            final AtomicInteger calls;
            HttpHook(AtomicInteger calls) { this.calls = calls; }
            @Override public DataSource.Factory getHttpDataSourceFactory(String agent, TransferListener listener,
                    int connect, int read, Map<String, String> copied, boolean redirects) {
                calls.incrementAndGet();
                assertEquals("test-client", agent);
                assertFalse(redirects);
                assertEquals("alice", copied.get("X-Profile"));
                return () -> new ByteArrayDataSource(uri -> {
                    assertEquals(https, uri.toString());
                    return new byte[]{10, 11, 12, 13, 14, 15, 16};
                });
            }
        }
        ExoSourceManager.setLegacyInterceptor(new HttpHook(legacy));
        worker.submit(() -> {
            DataSource.Factory compatibility = ExoSourceManager.getHttpDataSourceFactory(app, true, null, request.headers);
            DataSource.Factory current = new Media3OfflineStore(new HttpHook(scoped)).upstream(app, request);
            DataSpec range = new DataSpec.Builder().setUri(Uri.parse(https)).setPosition(2).setLength(3).build();
            for (DataSource.Factory factory : new DataSource.Factory[]{compatibility, current}) {
                DataSource source = factory.createDataSource();
                try {
                    assertEquals(3L, source.open(range));
                    assertArrayEquals(new byte[]{12, 13, 14}, DataSourceUtil.readToEnd(source));
                } finally { source.close(); }
            }
            assertEquals(1, legacy.get());
            assertEquals(1, scoped.get());
            return null;
        }).get(5, TimeUnit.SECONDS);
    }

    @Test public void hlsCompletionRequiresAllSegmentsAndTheSameProfile() throws Exception {
        worker.submit(() -> {
            Media3OfflineStore store = new Media3OfflineStore(origin);
            PlaybackItem online = item("alice", false);
            PlaybackItem local = item("alice", true);
            PlaybackItem other = item("bob", true);
            assertEquals(Status.MISSING, store.inspect(app, online));
            store.download(app, online, new CancellationSignal(), (bytes, total) -> {});
            assertEquals(3, reads.get());
            assertEquals(Status.READY, store.inspect(app, local));
            assertEquals(Status.MISSING, store.inspect(app, other));
            ExoSourceManager hit = ExoSourceManager.forItem(app, local, origin);
            try {
                assertNotNull(hit.prepareSource(false));
                assertTrue(hit.hadCached());
            } finally { hit.release(); }
            ExoSourceManager miss = ExoSourceManager.forItem(app, other, origin);
            try {
                assertThrows(FileNotFoundException.class, () -> miss.prepareSource(false));
            } finally { miss.release(); }
            ExoSourceManager.CacheHolder holder = ExoSourceManager.acquireDownloads(app, root, online.headers, false);
            assertNotNull(holder);
            try { holder.cache.removeResource("https://example.invalid/second.ts"); }
            finally { holder.release(); }
            assertEquals(Status.PARTIAL, store.inspect(app, local));
            store.remove(app, online);
            assertEquals(Status.MISSING, store.inspect(app, local));
            assertEquals("Offline verification and removal must never re-open the origin", 3, reads.get());
            return null;
        }).get(15, TimeUnit.SECONDS);
    }

    @Test public void extensionlessManifestSurvivesDownloadInspectAndOfflinePlayback() throws Exception {
        worker.submit(() -> {
            Media3OfflineStore store = new Media3OfflineStore(origin);
            String url = "https://example.invalid/manifest";
            PlaybackItem mime = new PlaybackItem.Builder("hls", url).cacheDir(root).cache(true)
                .mimeType("application/x-mpegURL").headers(item("alice", false).headers).build();
            PlaybackItem override = new PlaybackItem.Builder("replay", url).cacheDir(root).cache(true)
                .overrideExtension(".m3u8").headers(mime.headers).offlineOnly(true).build();
            assertTrue(store.supports(mime));
            assertTrue(store.supports(override));
            store.download(app, mime, new CancellationSignal(), (bytes, total) -> {});
            assertEquals(Status.READY, store.inspect(app, override));
            ExoSourceManager manager = ExoSourceManager.forItem(app, override, origin);
            try {
                assertNotNull(manager.prepareSource(false));
                assertTrue(manager.hadCached());
            } finally { manager.release(); }
            assertEquals(3, reads.get());
            PlaybackItem dash = new PlaybackItem.Builder("dash", url).cacheDir(root)
                .mimeType("application/dash+xml").headers(mime.headers).build();
            assertTrue(store.supports(dash));
            assertEquals(Status.MISSING, store.inspect(app, dash));
            store.remove(app, mime);
            return null;
        }).get(15, TimeUnit.SECONDS);
    }

    @Test public void extensionlessDashDownloadByExtensionReplaysByMimeWithoutOrigin() throws Exception {
        worker.submit(() -> {
            Media3OfflineStore store = new Media3OfflineStore(origin);
            String url = "https://example.invalid/dash?quality=one";
            PlaybackItem download = new PlaybackItem.Builder("dash", url).cacheDir(root).cache(true)
                .overrideExtension("mpd").headers(item("alice", false).headers).build();
            PlaybackItem local = new PlaybackItem.Builder("replay", url).cacheDir(root).cache(true)
                .mimeType("application/dash+xml").headers(download.headers).offlineOnly(true).build();
            store.download(app, download, new CancellationSignal(), (bytes, total) -> {});
            assertEquals(2, reads.get());
            assertEquals(Status.READY, store.inspect(app, local));
            ExoSourceManager manager = ExoSourceManager.forItem(app, local, origin);
            try {
                assertNotNull(manager.prepareSource(false));
                assertTrue(manager.hadCached());
            } finally { manager.release(); }
            store.remove(app, download);
            assertEquals(Status.MISSING, store.inspect(app, local));
            assertEquals(2, reads.get());
            return null;
        }).get(15, TimeUnit.SECONDS);
    }

    // 17.0.0. An extensionless URL may identify different manifest types in the
    // same profile. Neither downloading nor removing a conflicting type may evict it.
    @Test public void missingDashCannotRemoveHls() throws Exception {
        checkForeignRemoval("https://example.invalid/manifest", ".m3u8", "application/x-mpegURL", "application/dash+xml");
    }

    @Test public void missingHlsCannotRemoveDash() throws Exception {
        checkForeignRemoval("https://example.invalid/dash?quality=one", "mpd", "application/dash+xml", "application/x-mpegURL");
    }

    private void checkForeignRemoval(String url, String extension, String mime, String otherMime) throws Exception {
        worker.submit(() -> {
            Media3OfflineStore store = new Media3OfflineStore(origin);
            PlaybackItem saved = new PlaybackItem.Builder("saved", url).cacheDir(root).cache(true)
                .overrideExtension(extension).headers(item("alice", false).headers).build();
            PlaybackItem alias = new PlaybackItem.Builder("alias", url).cacheDir(root).cache(true)
                .mimeType(mime).headers(saved.headers).build();
            PlaybackItem other = new PlaybackItem.Builder("other", url).cacheDir(root).cache(true)
                .mimeType(otherMime).headers(saved.headers).build();
            store.download(app, saved, new CancellationSignal(), (bytes, total) -> {});
            int count = reads.get();
            assertEquals(Status.READY, store.inspect(app, alias));
            assertEquals(Status.MISSING, store.inspect(app, other));
            ExoSourceManager.CacheHolder holder = ExoSourceManager.acquireDownloads(app, root, saved.headers, false);
            assertNotNull(holder);
            try {
                long size = holder.cache.getCacheSpace();
                assertTrue(size > 0);
                assertEquals("Request conflict", assertThrows(IOException.class, () ->
                    store.download(app, other, new CancellationSignal(), (bytes, total) -> fail())).getMessage());
                assertEquals(Status.READY, store.inspect(app, saved));
                assertEquals("Request conflict", assertThrows(IOException.class, () ->
                    store.remove(app, other)).getMessage());
                assertEquals(size, holder.cache.getCacheSpace());
                assertEquals(Status.READY, store.inspect(app, saved));
                assertEquals(Status.MISSING, store.inspect(app, other));
                store.remove(app, alias);
                assertEquals(Status.MISSING, store.inspect(app, saved));
                assertEquals(0, holder.cache.getCacheSpace());
                assertEquals(count, reads.get());
            } finally { holder.release(); }
            return null;
        }).get(15, TimeUnit.SECONDS);
    }

    @Test public void delayedDownloadsKeepTheirOwnUserAgentsWithinOneProfile() throws Exception {
        Map<String, String> requests = new ConcurrentHashMap<>();
        CountDownLatch fetched = new CountDownLatch(2);
        ExoSourceManager.setLegacyInterceptor(new Media3SourceInterceptor() {
            @Override public DataSource.Factory getHttpDataSourceFactory(String agent, TransferListener listener,
                    int connect, int read, Map<String, String> headers, boolean redirects) {
                return () -> new ByteArrayDataSource(uri -> {
                    requests.put(uri.getLastPathSegment(), agent);
                    fetched.countDown();
                    return new byte[4096];
                });
            }
        });
        Map<String, String> headers = item("alice", false).headers;
        try {
            CacheHelper.ensureDownloadManagerInitialized(app, root, false, "first", headers);
            DownloadManager manager = CacheHelper.getDownloadManager();
            manager.setRequirements(new Requirements(Requirements.DEVICE_CHARGING));
            assertNotEquals(0, manager.getNotMetRequirements());
            CacheHelper.download("one", Uri.parse("https://example.invalid/a.mp4"));
            CacheHelper.download(app, root, false, "second", headers, "two", Uri.parse("https://example.invalid/b.mp4"));
            manager.setRequirements(new Requirements(0));
            assertTrue(fetched.await(8, TimeUnit.SECONDS));
            assertEquals("first", requests.get("a.mp4"));
            assertEquals("second", requests.get("b.mp4"));
        } finally { CacheHelper.release(app, root, headers); }
    }

    @Test public void queuesRemainOwnedByTheirDirectoryAndProfile() throws Exception {
        File other = new File(root, "other");
        try {
            CacheHelper.ensureDownloadManagerInitialized(app, root, false, null, item("alice", false).headers);
            androidx.media3.exoplayer.offline.DownloadManager a = CacheHelper.getDownloadManager();
            a.setRequirements(new androidx.media3.exoplayer.scheduler.Requirements(
                androidx.media3.exoplayer.scheduler.Requirements.DEVICE_CHARGING));
            CacheHelper.download("a", Uri.parse(URL));
            CacheHelper.ensureDownloadManagerInitialized(app, root, false, null, item("bob", false).headers);
            androidx.media3.exoplayer.offline.DownloadManager b = CacheHelper.getDownloadManager();
            assertNotSame(a, b);
            CacheHelper.ensureDownloadManagerInitialized(app, other, false, null, item("alice", false).headers);
            assertNotSame(a, CacheHelper.getDownloadManager());
            CacheHelper.ensureDownloadManagerInitialized(app, root, false, "new-agent", item("alice", false).headers);
            assertSame(a, CacheHelper.getDownloadManager());
            assertFalse(a.getDownloadsPaused());
            CacheHelper.release(app, root, item("bob", false).headers);
            assertSame(a, CacheHelper.getDownloadManager());
            CacheHelper.pause();
            assertTrue(a.getDownloadsPaused());
        } finally { CacheHelper.release(); }
    }

    @SuppressWarnings("deprecation")
    @Test public void oldTlsFlagNeverPromisesADisabledCertificateCheck() {
        ExoSourceManager.setSkipSSLChain(true);
        assertFalse(ExoSourceManager.isSkipSSLChain());
    }
}
