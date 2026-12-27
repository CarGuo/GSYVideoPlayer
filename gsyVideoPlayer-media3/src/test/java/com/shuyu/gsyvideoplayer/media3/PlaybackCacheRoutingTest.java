package com.shuyu.gsyvideoplayer.media3;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;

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
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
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
import java.nio.file.Files;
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
        ExoSourceManager.setLegacyInterceptor((Media3SourceInterceptor)
            Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Media3SourceInterceptor.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("getHttpDataSourceFactory")) return null;
                    return (DataSource.Factory) () -> new ByteArrayDataSource(uri -> {
                        hits.incrementAndGet();
                        return response;
                    });
                }));
    }

    @After public void close() {
        ExoSourceManager.resetLegacyInterceptor();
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

    // 17.0.0. Full cache coverage alone does not guarantee a playable standalone MP4.
    @Test public void failedOfflineExportPreservesExistingTargetAndNeverReportsCompletion() throws Exception {
        seed(download.cache, MP4, bytes(33, 8192), C.LENGTH_UNSET);
        File target = new File(dir, "existing.mp4");
        byte[] previous = bytes(12, 32);
        Files.write(target.toPath(), previous);
        List<Float> progress = new ArrayList<>();
        List<Exception> errors = new ArrayList<>();
        Media3CacheExportUtils.export(app, MP4.toString(), dir, null, target, false,
            new Media3CacheExportUtils.ExportCallback() {
                @Override public void onSuccess(File result) { fail("Invalid MP4 published"); }
                @Override public void onProgress(float value) {
                    assertSame(Looper.getMainLooper(), Looper.myLooper());
                    progress.add(value);
                }
                @Override public void onError(Exception error) {
                    assertSame(Looper.getMainLooper(), Looper.myLooper());
                    errors.add(error);
                }
            });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (!errors.isEmpty() && target.getParentFile().listFiles((d, n) -> n.endsWith(".part")).length == 0) break;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        assertEquals(1, errors.size());
        assertTrue(errors.get(0) instanceof IOException);
        assertEquals("Invalid MP4 export", errors.get(0).getMessage());
        assertFalse(progress.isEmpty());
        for (float value : progress) assertTrue(value > 0 && value < 1f);
        assertArrayEquals(previous, Files.readAllBytes(target.toPath()));
        assertEquals(0, dir.listFiles((d, n) -> n.endsWith(".part")).length);
        assertEquals(0, hits.get());
        assertTrue(stream.getKeys().isEmpty());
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
        ExoSourceManager.resetLegacyInterceptor();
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

    private static byte[] dashManifest(boolean dynamic) {
        String type = dynamic ? "dynamic" : "static";
        String duration = dynamic ? "" : " mediaPresentationDuration=\"PT5S\"";
        return ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"" + type + "\"" + duration
            + " minBufferTime=\"PT2S\" profiles=\"urn:mpeg:dash:profile:isoff-live:2011\">"
            + "<Period start=\"PT0S\" duration=\"PT5S\">"
            + "<AdaptationSet mimeType=\"video/mp4\">"
            + "<Representation id=\"1\" bandwidth=\"500000\" width=\"640\" height=\"360\">"
            + "<BaseURL>https://media.invalid/</BaseURL>"
            + "<SegmentList timescale=\"1\" duration=\"5\">"
            + "<SegmentURL media=\"dash-seg.m4s\"/>"
            + "</SegmentList></Representation></AdaptationSet></Period></MPD>").getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] ssManifest(boolean live) {
        String isLive = live ? " IsLive=\"TRUE\"" : "";
        return ("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
            + "<SmoothStreamingMedia MajorVersion=\"2\" MinorVersion=\"0\" Duration=\"50000000\"" + isLive + ">"
            + "<StreamIndex Type=\"video\" Subtype=\"AVC1\" Chunks=\"1\" Url=\"QualityLevels({bitrate})/Fragments(video={start time})\">"
            + "<QualityLevel Index=\"0\" Bitrate=\"500000\" FourCC=\"AVC1\" MaxWidth=\"640\" MaxHeight=\"360\"/>"
            + "<c t=\"0\" d=\"50000000\"/></StreamIndex></SmoothStreamingMedia>").getBytes(StandardCharsets.UTF_8);
    }

    private CacheHelper.Availability inspect(Uri uri) throws Exception {
        FutureTask<CacheHelper.Availability> result = new FutureTask<>(() ->
            CacheHelper.inspect(app, dir, null, "offline", uri.toString()));
        new Thread(result).start();
        return result.get(5, TimeUnit.SECONDS);
    }

    @Test public void openDashRangeNeedsEveryRequestedByteButNoUnrequestedPrefix() throws Exception {
        Uri mpd = Uri.parse("https://media.invalid/partial.mpd");
        Uri segment = Uri.parse("https://media.invalid/dash-seg.m4s");
        byte[] manifest = new String(dashManifest(false), StandardCharsets.UTF_8)
            .replace("<SegmentURL media=", "<SegmentURL mediaRange=\"128-\" media=")
            .getBytes(StandardCharsets.UTF_8);
        byte[] body = bytes(42, 4096);
        DataSource.Factory upstream = () -> new ByteArrayDataSource(uri -> uri.equals(mpd) ? manifest : body);
        CacheDataSource.Factory writer = new CacheDataSource.Factory().setCache(download.cache)
            .setUpstreamDataSourceFactory(upstream);
        // 17.0.0. Check the exact spans the real Media3 downloader creates.
        new DefaultDownloaderFactory(writer)
            .createDownloader(new DownloadRequest.Builder("offline", mpd).build()).download(null);
        completed(mpd);
        assertFalse(download.cache.isCached(segment.toString(), 0, 1));
        assertTrue(download.cache.isCached(segment.toString(), 128, 3968));
        assertEquals(CacheHelper.Availability.OFFLINE_READY, inspect(mpd));
        try (ExoSourceManager.PreparedCache prepared =
                 new ExoSourceManager.PreparedCache(app, dir, mpd.toString(), null, null)) {
            assertTrue(prepared.useDownloads());
        }
        for (CacheSpan span : download.cache.getCachedSpans(segment.toString())) download.cache.removeSpan(span);
        new CacheWriter(writer.createDataSource(), new DataSpec(segment, 128, 3967), null, null).cache();
        assertFalse(download.cache.isCached(segment.toString(), 4095, 1));
        assertEquals(CacheHelper.Availability.PARTIAL, inspect(mpd));
        try (ExoSourceManager.PreparedCache prepared =
                 new ExoSourceManager.PreparedCache(app, dir, mpd.toString(), null, null)) {
            assertFalse(prepared.useDownloads());
        }
    }

    @Test public void dashIncompleteDownloadWithActiveWriterDoesNotBlockPlayback() throws Exception {
        Uri mpd = Uri.parse("https://media.invalid/vod.mpd");
        Uri seg = Uri.parse("https://media.invalid/dash-seg.m4s");
        seed(download.cache, mpd, dashManifest(false), C.LENGTH_UNSET);
        completed(mpd);
        CacheSpan hole = download.cache.startReadWrite(seg.toString(), 0, 8192);
        try {
            response = dashManifest(false);
            FutureTask<Object> check = new FutureTask<>(() -> {
                try (ExoSourceManager.PreparedCache prepared =
                         new ExoSourceManager.PreparedCache(app, dir, mpd.toString(), null, null)) {
                    return prepared.adaptiveDownload;
                }
            });
            new Thread(check).start();
            assertNull(check.get(5, TimeUnit.SECONDS));
        } finally {
            download.cache.releaseHoleSpan(hole);
        }
    }

    @Test public void dashStaticPlaysOfflineButDynamicSnapshotStaysOnline() throws Exception {
        Uri mpd = Uri.parse("https://media.invalid/vod.mpd");
        Uri seg = Uri.parse("https://media.invalid/dash-seg.m4s");
        seed(download.cache, mpd, dashManifest(false), C.LENGTH_UNSET);
        seed(download.cache, seg, bytes(42, 4096), C.LENGTH_UNSET);
        completed(mpd);
        try (ExoSourceManager.PreparedCache prepared =
                 new ExoSourceManager.PreparedCache(app, dir, mpd.toString(), null, null)) {
            assertNotNull(prepared.adaptiveDownload);
            assertTrue(prepared.useDownloads());
        }

        download.cache.removeResource(mpd.toString());
        seed(download.cache, mpd, dashManifest(true), C.LENGTH_UNSET);
        try (ExoSourceManager.PreparedCache prepared =
                 new ExoSourceManager.PreparedCache(app, dir, mpd.toString(), null, null)) {
            assertNull(prepared.adaptiveDownload);
            assertFalse(prepared.useDownloads());
        }
    }

    @Test public void smoothStreamingBareIsmPlaysOfflineAndLiveStaysOnline() throws Exception {
        Uri ism = Uri.parse("https://media.invalid/movie.ism");
        Uri manifest = Uri.parse("https://media.invalid/movie.ism/Manifest");
        Uri chunk = Uri.parse("https://media.invalid/movie.ism/QualityLevels(500000)/Fragments(video=0)");
        seed(download.cache, manifest, ssManifest(false), C.LENGTH_UNSET);
        seed(download.cache, chunk, bytes(33, 4096), C.LENGTH_UNSET);
        completed(ism);
        assertEquals(CacheHelper.Availability.OFFLINE_READY, inspect(ism));
        assertEquals(CacheHelper.Availability.OFFLINE_READY, inspect(manifest));
        assertEquals(CacheHelper.Availability.UNKNOWN, inspect(Uri.parse(manifest + "?account=other")));
        try (ExoSourceManager.PreparedCache prepared =
                 new ExoSourceManager.PreparedCache(app, dir, ism.toString(), null, null)) {
            assertNotNull(prepared.adaptiveDownload);
            assertTrue(prepared.useDownloads());
        }

        download.cache.removeResource(manifest.toString());
        seed(download.cache, manifest, ssManifest(true), C.LENGTH_UNSET);
        try (ExoSourceManager.PreparedCache prepared =
                 new ExoSourceManager.PreparedCache(app, dir, ism.toString(), null, null)) {
            assertNull(prepared.adaptiveDownload);
            assertFalse(prepared.useDownloads());
        }
    }
}
