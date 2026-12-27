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
import androidx.media3.exoplayer.source.MediaSource;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import tv.danmaku.ijk.media.exo2.Exo2PlayerManager;
import tv.danmaku.ijk.media.exo2.ExoPlayerCacheManager;
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer;

import static org.junit.Assert.*;

/** 17.0.0. Go through GSYVideoBaseManager.prepare. No manual cache preparation or attachment. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class ManagerCacheRouteTest {
    static class Host extends GSYVideoBaseManager {
        Host(Context app) { init(); initContext(app); }
    }

    public static class CacheProbe extends ExoPlayerCacheManager {
        volatile Thread worker;
        @Override public void prepareCache(Context context, GSYModel model) {
            worker = Thread.currentThread();
            super.prepareCache(context, model);
        }
    }

    @Test public void downloadedBytesReachRealExoManagerWithoutCopyingIntoStreamingCache() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File dir = new File(app.getCacheDir(), "manager-cache-" + System.nanoTime());
        Uri uri = Uri.parse("https://example.invalid/retained.mp4");
        Map<String,String> headers = Collections.singletonMap("X-Profile", "one");
        byte[] content = new byte[8192];
        Arrays.fill(content, (byte) 37);
        Cache stream = ExoSourceManager.acquireCacheSingleInstance(app, dir);
        ExoSourceManager.CacheHolder download = ExoSourceManager.acquireDownloads(app, dir, headers, true);
        Host host = new Host(app);
        try {
            CacheDataSource seed = new CacheDataSource.Factory().setCache(download.cache)
                .setUpstreamDataSourceFactory(() -> new ByteArrayDataSource(content)).createDataSource();
            new CacheWriter(seed, new DataSpec(uri, 0, C.LENGTH_UNSET), null, null).cache();
            assertTrue(stream.getKeys().isEmpty());
            MediaSource[] chosen = new MediaSource[1];
            host.setPlaybackFactories(Exo2PlayerManager.class, CacheProbe.class);
            host.setPlayerInitSuccessListener((raw, request) -> {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                CacheProbe cache = (CacheProbe) host.getCurCacheManager();
                assertNotNull(cache.worker);
                assertNotSame(Thread.currentThread(), cache.worker);
                assertTrue(cache.hadCached());
                assertTrue(host.isCacheFile());
                chosen[0] = ((IjkExo2MediaPlayer) raw).getMediaSource();
                // No decoder for the synthetic test payload. Read the actual selected data source below.
                host.stop();
            });
            host.prepare(uri.toString(), headers, false, 1f, true, dir);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (chosen[0] == null && System.nanoTime() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                assertNull(host.getController().state().error);
                Thread.sleep(2);
            }
            assertNotNull(chosen[0]);
            Field field = chosen[0].getClass().getDeclaredField("dataSourceFactory");
            field.setAccessible(true);
            DataSource.Factory factory = (DataSource.Factory) field.get(chosen[0]);
            FutureTask<byte[]> read = new FutureTask<>(() -> {
                DataSource source = factory.createDataSource();
                try {
                    source.open(new DataSpec(uri));
                    return DataSourceUtil.readToEnd(source);
                } finally { source.close(); }
            });
            new Thread(read, "GSY read selected Media3 data source").start();
            assertArrayEquals(content, read.get(8, TimeUnit.SECONDS));
            assertTrue(stream.getKeys().isEmpty());
        } finally {
            host.releaseMediaPlayer();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            download.release();
            ExoSourceManager.releaseCacheSingleInstance(app, dir);
        }
    }
}
