package com.shuyu.gsyvideoplayer.media3;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSourceUtil;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.exoplayer.hls.HlsDataSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;

import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

/** 17.0.0. Verify the actual factory attached to a source, including after eviction. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class Media3SessionRoutingTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private final File directory = new File(app.getCacheDir(), "session-" + System.nanoTime());
    private static final String URL = "https://media.invalid/stream";
    private final AtomicInteger opened = new AtomicInteger();
    private Cache stream;

    @Before public void open() {
        stream = ExoSourceManager.acquireCacheSingleInstance(app, directory);
        ExoSourceManager.setLegacyInterceptor((Media3SourceInterceptor)
            Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Media3SourceInterceptor.class},
                (proxy, method, args) -> { throw new AssertionError("Leaked legacy hook " + method.getName()); }));
    }

    @After public void close() {
        ExoSourceManager.resetLegacyInterceptor();
        ExoSourceManager.releaseCacheSingleInstance(app, directory);
    }

    private Media3SourceInterceptor interceptor(byte value) {
        return (Media3SourceInterceptor) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{Media3SourceInterceptor.class}, (proxy, method, args) -> {
                if (!method.getName().equals("getHttpDataSourceFactory")) return null;
                return (DataSource.Factory) () -> new ByteArrayDataSource(uri -> {
                    opened.incrementAndGet();
                    return new byte[]{value};
                });
            });
    }

    private static Object factory(ExoSourceManager manager) throws Exception {
        MediaSource source = manager.prepareSource(false);
        Field field = source.getClass().getDeclaredField("dataSourceFactory");
        field.setAccessible(true);
        return field.get(source);
    }

    private static byte[] read(DataSource source) throws IOException {
        try {
            source.open(new DataSpec(Uri.parse(URL)));
            return DataSourceUtil.readToEnd(source);
        } finally {
            source.close();
        }
    }

    @Test public void sessionsDoNotCrossGlobalOrPerPlayerHooks() throws Exception {
        PlaybackItem item = new PlaybackItem("id", URL);
        ExoSourceManager one = ExoSourceManager.forItem(app, item, interceptor((byte) 1));
        ExoSourceManager two = ExoSourceManager.forItem(app, item, interceptor((byte) 2));
        try {
            DataSource.Factory a = (DataSource.Factory) factory(one);
            DataSource.Factory b = (DataSource.Factory) factory(two);
            assertArrayEquals(new byte[]{2}, read(b.createDataSource()));
            assertArrayEquals(new byte[]{1}, read(a.createDataSource()));
            assertEquals(2, opened.get());
        } finally {
            one.release();
            two.release();
        }
    }

    @Test public void explicitLiveMimeSkipsBothCachedSegmentsAndLegacyHooks() throws Exception {
        PlaybackItem live = new PlaybackItem.Builder("live", URL).live(true)
            .mimeType(MimeTypes.APPLICATION_M3U8).cache(true).cacheDir(directory).build();
        ExoSourceManager manager = ExoSourceManager.forItem(app, live, interceptor((byte) 9));
        try {
            seed(new PlaybackItem("old", URL));
            HlsDataSourceFactory hls = (HlsDataSourceFactory) factory(manager);
            for (int type : new int[]{C.DATA_TYPE_MANIFEST, C.DATA_TYPE_DRM, C.DATA_TYPE_MEDIA}) {
                assertArrayEquals(new byte[]{9}, read(hls.createDataSource(type)));
            }
            assertEquals(3, opened.get());
        } finally {
            manager.release();
        }
    }

    private void seed(PlaybackItem item) throws IOException {
        DataSource.Factory source = () -> new ByteArrayDataSource(new byte[]{7, 8, 9});
        new CacheWriter(Media3DataSourceRouter.streaming(stream, item.headers, source).createDataSource(),
            new DataSpec(Uri.parse(URL)), null, null).cache();
    }

    private PlaybackItem offline(String account) {
        return new PlaybackItem.Builder("one", URL).headers(Collections.singletonMap("X-Account", account))
            .offlineOnly(true).cacheDir(directory).build();
    }

    @Test public void offlineRequiresExactScopeAndCannotFetchAfterEviction() throws Exception {
        PlaybackItem item = offline("first");
        seed(item);
        ExoSourceManager owner = ExoSourceManager.forItem(app, item, interceptor((byte) 8));
        ExoSourceManager other = ExoSourceManager.forItem(app, offline("other"), interceptor((byte) 1));
        try {
            assertThrows(IOException.class, () -> other.prepareSource(false));
            DataSource.Factory data = (DataSource.Factory) factory(owner);
            assertArrayEquals(new byte[]{7, 8, 9}, read(data.createDataSource()));
            stream.removeResource(ExoSourceManager.buildCacheKey(URL, item.headers));
            assertThrows(IOException.class, () -> read(data.createDataSource()));
            assertEquals(0, opened.get());
        } finally {
            owner.release();
            other.release();
        }
    }

    @Test public void aCachedManifestAloneNeverMakesAnAdaptiveSourceOffline() throws Exception {
        PlaybackItem request = new PlaybackItem.Builder("hls", URL).mimeType(MimeTypes.APPLICATION_M3U8)
            .offlineOnly(true).cacheDir(directory).build();
        seed(request);
        ExoSourceManager manager = ExoSourceManager.forItem(app, request, interceptor((byte) 2));
        try {
            assertThrows(IOException.class, () -> manager.prepareSource(false));
            assertEquals(0, opened.get());
        } finally {
            manager.release();
        }
    }

    @Test public void bytePrefetchRefusesManifestAndRealtimeSourcesBeforeOpeningAStore() {
        for (String url : new String[]{URL + ".m3u8", URL + ".mpd", URL + ".ism", "rtsp://media.invalid/live",
            "rtmp://media.invalid/live"}) {
            assertThrows(url, IllegalArgumentException.class, () ->
                new CacheHelper().preCacheVideo(app, Uri.parse(url), 4096, null));
        }
        assertTrue(stream.getKeys().isEmpty());
    }
}
