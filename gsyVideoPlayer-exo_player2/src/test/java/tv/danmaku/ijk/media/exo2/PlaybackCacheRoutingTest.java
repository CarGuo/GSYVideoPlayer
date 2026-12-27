package tv.danmaku.ijk.media.exo2;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSourceUtil;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.exoplayer.hls.HlsDataSourceFactory;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;
import androidx.media3.exoplayer.offline.DefaultDownloadIndex;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.upstream.ParsingLoadable;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

/** Post-16.0.0. Exercise the factories wired to real Media3 sources, with independent disk stores. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class PlaybackCacheRoutingTest {
    private static final Uri MP4 = Uri.parse("https://media.invalid/movie.mp4");
    private static final Uri HLS = Uri.parse("https://media.invalid/live.m3u8");
    private static final Uri SEGMENT = Uri.parse("https://media.invalid/chunk.ts");
    private static final Uri KEY = Uri.parse("https://media.invalid/rotate");
    private final List<ExoSourceManager> managers = new ArrayList<>();
    private final AtomicInteger hits = new AtomicInteger();
    private final Context app = RuntimeEnvironment.getApplication();
    private File dir;
    private Cache stream;
    private ExoSourceManager.CacheHolder download;
    private byte[] response;

    @Before public void open() {
        dir = new File(app.getCacheDir(), "routing-" + System.nanoTime());
        stream = ExoSourceManager.acquireCacheSingleInstance(app, dir);
        download = ExoSourceManager.acquireDownloads(app, dir, null, true);
        ExoSourceManager.setExoMediaSourceInterceptListener((ExoMediaSourceInterceptListener)
            Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ExoMediaSourceInterceptListener.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getHttpDataSourceFactory")) return null;
                    return (DataSource.Factory) () -> new ByteArrayDataSource(uri -> {
                        hits.incrementAndGet();
                        return response;
                    });
                }));
    }

    @After public void close() {
        ExoSourceManager.resetExoMediaSourceInterceptListener();
        for (ExoSourceManager manager : managers) manager.release();
        download.release();
        ExoSourceManager.releaseCacheSingleInstance(app, dir);
    }

    private Object factory(Uri uri, Map<String, String> headers) throws Exception {
        ExoSourceManager manager = ExoSourceManager.newInstance(app, headers);
        managers.add(manager);
        manager.attach(new ExoSourceManager.PreparedCache(app, dir, uri.toString(), null, headers));
        MediaSource source = manager.getMediaSource(uri.toString(), false, true, false, dir, null);
        Field field = source.getClass().getDeclaredField("dataSourceFactory");
        field.setAccessible(true);
        return field.get(source);
    }

    private static byte[] bytes(int value, int count) {
        byte[] data = new byte[count];
        Arrays.fill(data, (byte) value);
        return data;
    }

    private static byte[] read(DataSource source, Uri uri, int length) throws IOException {
        try {
            source.open(new DataSpec(uri, 0, length));
            return DataSourceUtil.readToEnd(source);
        } finally {
            source.close();
        }
    }

    private static void seed(Cache cache, Uri uri, byte[] data, int length) throws IOException {
        CacheDataSource source = new CacheDataSource.Factory().setCache(cache)
            .setUpstreamDataSourceFactory(() -> new ByteArrayDataSource(data)).createDataSource();
        new CacheWriter(source, new DataSpec(uri, 0, length), null, null).cache();
    }

    private static byte[] playlist(int sequence, boolean vod) {
        return ("#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:" + sequence +
            "\n#EXTINF:5,\nchunk.ts\n" + (vod ? "#EXT-X-ENDLIST\n" : "")).getBytes(StandardCharsets.UTF_8);
    }

    private static long sequence(HlsDataSourceFactory factory) throws IOException {
        return ((HlsMediaPlaylist) ParsingLoadable.load(factory.createDataSource(C.DATA_TYPE_MANIFEST),
            new HlsPlaylistParser(), HLS, C.DATA_TYPE_MANIFEST)).mediaSequence;
    }

    @Test public void livePlaylistRefreshesAndSkipsLegacyManifestSpans() throws Exception {
        seed(stream, HLS, playlist(11, false), C.LENGTH_UNSET);
        HlsDataSourceFactory hls = (HlsDataSourceFactory) factory(HLS, null);
        response = playlist(12, false);
        assertEquals(12, sequence(hls));
        response = playlist(13, false);
        assertEquals(13, sequence(hls));
        assertEquals(2, hits.get());
    }

    @Test public void onlyMediaIsPersistedNotManifestsOrRotatingKeys() throws Exception {
        HlsDataSourceFactory hls = (HlsDataSourceFactory) factory(HLS, null);
        response = playlist(20, false);
        assertEquals(20, sequence(hls));
        for (int i = 1; i <= 2; i++) {
            response = bytes(i, 16);
            assertArrayEquals(response, read(hls.createDataSource(C.DATA_TYPE_DRM), KEY, C.LENGTH_UNSET));
        }
        response = bytes(55, 8192);
        assertArrayEquals(response, read(hls.createDataSource(C.DATA_TYPE_MEDIA), SEGMENT, C.LENGTH_UNSET));
        response = bytes(99, 8192);
        assertArrayEquals(bytes(55, 8192), read(hls.createDataSource(C.DATA_TYPE_MEDIA), SEGMENT, C.LENGTH_UNSET));
        assertEquals(Collections.singleton(SEGMENT.toString()), stream.getKeys());
        assertTrue(download.cache.getKeys().isEmpty());
        assertEquals(4, hits.get());
    }

    @Test public void retainedPrefixMustNotOverlayFreshPrefetchOrFillItsHoles() throws Exception {
        seed(download.cache, MP4, bytes(34, 16384), 4096);
        response = bytes(77, 16384);
        new CacheHelper().preCacheVideo(app, MP4, dir, false, null, null, 8192, null);
        DataSource.Factory source = (DataSource.Factory) factory(MP4, null);
        assertArrayEquals(bytes(77, 8192), read(source.createDataSource(), MP4, 8192));
        assertEquals(1, hits.get());
        assertArrayEquals(response, read(source.createDataSource(), MP4, C.LENGTH_UNSET));
        assertEquals(2, hits.get());
        assertEquals(4096, download.cache.getCacheSpace());
    }

    @Test public void completedDownloadWinsAndNeverLeaksToAnotherHeaderScope() throws Exception {
        seed(download.cache, MP4, bytes(34, 16384), C.LENGTH_UNSET);
        seed(stream, MP4, bytes(77, 16384), C.LENGTH_UNSET);
        response = bytes(99, 16384);
        DataSource.Factory source = (DataSource.Factory) factory(MP4, null);
        assertArrayEquals(bytes(34, 16384), read(source.createDataSource(), MP4, C.LENGTH_UNSET));
        assertEquals(0, hits.get());
        source = (DataSource.Factory) factory(MP4, Collections.singletonMap("X-Viewer", "B"));
        assertArrayEquals(response, read(source.createDataSource(), MP4, C.LENGTH_UNSET));
        assertEquals(1, hits.get());
    }

    private void completed(Uri uri) throws IOException {
        DefaultDownloadIndex records = new DefaultDownloadIndex(ExoSourceManager.database(app),
            CacheHelper.indexName(app, dir, null));
        DownloadRequest request = new DownloadRequest.Builder("offline", uri).build();
        records.putDownload(new Download(request, Download.STATE_COMPLETED, 1, 2, C.LENGTH_UNSET,
            Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE));
    }

    @Test public void completedVodReadsOfflineButFallsBackAsOneSourceAfterSegmentLoss() throws Exception {
        seed(download.cache, HLS, playlist(31, true), C.LENGTH_UNSET);
        seed(download.cache, SEGMENT, bytes(42, 8192), C.LENGTH_UNSET);
        completed(HLS);
        response = playlist(32, false);
        HlsDataSourceFactory offline = (HlsDataSourceFactory) factory(HLS, null);
        assertEquals(31, sequence(offline));
        assertArrayEquals(bytes(42, 8192), read(offline.createDataSource(C.DATA_TYPE_MEDIA), SEGMENT, C.LENGTH_UNSET));
        assertTrue(stream.getKeys().isEmpty());
        assertEquals(0, hits.get());

        download.cache.removeResource(SEGMENT.toString());
        assertEquals(32, sequence((HlsDataSourceFactory) factory(HLS, null)));
        assertEquals(1, hits.get());
    }

    @Test public void completedSnapshotOfAnOngoingPlaylistCannotFreezePlayback() throws Exception {
        seed(download.cache, HLS, playlist(41, false), C.LENGTH_UNSET);
        seed(download.cache, SEGMENT, bytes(11, 8192), C.LENGTH_UNSET);
        completed(HLS);
        response = playlist(42, false);
        HlsDataSourceFactory online = (HlsDataSourceFactory) factory(HLS, null);
        assertEquals(42, sequence(online));
        response = bytes(22, 8192);
        assertArrayEquals(response, read(online.createDataSource(C.DATA_TYPE_MEDIA), SEGMENT, C.LENGTH_UNSET));
        assertEquals(2, hits.get());
    }

    @Test public void scopedOfflineDownloadCannotBeReusedByAnotherAccount() throws Exception {
        Map<String, String> headers = Collections.singletonMap("X-Viewer", "A");
        ExoSourceManager.CacheHolder account = ExoSourceManager.acquireDownloads(app, dir, headers, true);
        try {
            seed(account.cache, MP4, bytes(12, 8192), C.LENGTH_UNSET);
            DataSource.Factory source = (DataSource.Factory) factory(MP4, headers);
            assertArrayEquals(bytes(12, 8192), read(source.createDataSource(), MP4, C.LENGTH_UNSET));
            assertEquals(0, hits.get());
            source = (DataSource.Factory) factory(MP4, null);
            response = bytes(23, 8192);
            assertArrayEquals(response, read(source.createDataSource(), MP4, C.LENGTH_UNSET));
            assertEquals(1, hits.get());
        } finally {
            account.release();
        }
    }

    @Test public void incompleteDownloadWithActiveWriterDoesNotBlockPlayback() throws Exception {
        seed(download.cache, HLS, playlist(20, true), C.LENGTH_UNSET);
        completed(HLS);
        CacheSpan hole = download.cache.startReadWrite(SEGMENT.toString(), 0, 8192);
        try {
            response = playlist(21, false);
            FutureTask<Long> read = new FutureTask<>(() -> sequence((HlsDataSourceFactory) factory(HLS, null)));
            new Thread(read).start();
            assertEquals(21L, read.get(5, TimeUnit.SECONDS).longValue());
            assertEquals(1, hits.get());
        } finally {
            download.cache.releaseHoleSpan(hole);
        }
    }

    @Test public void changedHeadersBetweenPreparationAndBindingRejectPreviousDownload() throws Exception {
        seed(download.cache, MP4, bytes(12, 8192), C.LENGTH_UNSET);
        ExoSourceManager manager = ExoSourceManager.newInstance(app, Collections.singletonMap("X-Viewer", "B"));
        managers.add(manager);
        manager.attach(new ExoSourceManager.PreparedCache(app, dir, MP4.toString(), null, null));
        response = bytes(23, 8192);
        MediaSource source = manager.getMediaSource(MP4.toString(), false, true, false, dir, null);
        Field field = source.getClass().getDeclaredField("dataSourceFactory");
        field.setAccessible(true);
        DataSource.Factory factory = (DataSource.Factory) field.get(source);
        assertArrayEquals(response, read(factory.createDataSource(), MP4, C.LENGTH_UNSET));
        assertEquals(1, hits.get());
        assertFalse(manager.hadCached());
    }

    @Test public void httpLiveReloadReadsTwoServerVersionsWithCacheEnabled() throws Exception {
        ExoSourceManager.resetExoMediaSourceInterceptListener();
        try (ServerSocket server = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            FutureTask<Void> origin = new FutureTask<>(() -> {
                for (int i = 0; i < 2; i++) {
                    try (Socket client = server.accept()) {
                        client.setSoTimeout(5000);
                        BufferedReader request = new BufferedReader(
                            new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
                        String line;
                        while ((line = request.readLine()) != null && !line.isEmpty()) { /* headers */ }
                        byte[] body = playlist(20 + hits.incrementAndGet(), false);
                        String headers = "HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\n"
                            + "Cache-Control: no-store, no-cache, must-revalidate\r\nConnection: close\r\n"
                            + "Content-Length: " + body.length + "\r\n\r\n";
                        client.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
                        client.getOutputStream().write(body);
                    }
                }
                return null;
            });
            new Thread(origin).start();
            Uri uri = Uri.parse("http://127.0.0.1:" + server.getLocalPort() + "/live.m3u8");
            HlsDataSourceFactory hls = (HlsDataSourceFactory) factory(uri, null);
            for (long expected = 21; expected <= 22; expected++) {
                HlsMediaPlaylist media = (HlsMediaPlaylist) ParsingLoadable.load(
                    hls.createDataSource(C.DATA_TYPE_MANIFEST), new HlsPlaylistParser(), uri, C.DATA_TYPE_MANIFEST);
                assertEquals(expected, media.mediaSequence);
            }
            origin.get(6, TimeUnit.SECONDS);
            assertEquals(2, hits.get());
            assertTrue(stream.getKeys().isEmpty());
        }
    }
}
