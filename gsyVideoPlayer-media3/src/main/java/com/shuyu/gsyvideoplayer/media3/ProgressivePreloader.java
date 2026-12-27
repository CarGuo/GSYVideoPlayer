package com.shuyu.gsyvideoplayer.media3;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Map;

/**
 * 17.0.0. Worker-thread byte prefetch for progressive HTTP(S) VOD. A single
 * instance owns its writers, including requests started through the v16 facade.
 */
public class ProgressivePreloader {
    private final ArrayDeque<CacheWriter> activeWriters = new ArrayDeque<>();

    // 17.0.0. Keep the protected field in its original package for already compiled
    // callers. Only this queue controls cancellation, even when clients edit the field.
    protected void onActiveWriterChanged(CacheWriter writer) {}
    private long cancellation;

    /**
     * 需要自己创建线程
     * length 是需要提前缓存的长度
     * */
    public void preCacheVideo(Context context, Uri uri, long length, CacheWriter.ProgressListener progressListener) throws IOException {
        preCacheVideo(context, uri, null, false, null, null, length, progressListener);
    }


    /**
     * 需要自己创建线程
     * length 是需要提前缓存的长度
     * */
    public void preCacheVideo(Context context, Uri uri, File cacheDir,
                              boolean preview, String uerAgent, Map<String, String> mapHeadData,
                              long length, CacheWriter.ProgressListener progressListener)
        throws IOException {
        // 17.0.0. This API caches one progressive byte range. A manifest, camera stream
        // or RTMP session cannot be warmed into reusable media samples by CacheWriter.
        if (!ExoSourceManager.supportsHttpCache(uri.toString(), null)
            || ExoSourceManager.inferContentType(uri.toString(), null) != C.CONTENT_TYPE_OTHER) {
            throw new IllegalArgumentException("Byte prefetch requires a progressive HTTP(S) URL");
        }
        DataSpec dataSpec = new DataSpec(uri, /* position= */ 0, length);
        long generation;
        synchronized (this) {
            generation = cancellation;
        }
        Map<String, String> snapshot = mapHeadData == null ? null : CacheHelper.snapshotHeaders(mapHeadData);
        CacheWriter writer = null;
        Cache cache = ExoSourceManager.acquireCacheSingleInstance(context, cacheDir);
        try {
            CacheDataSource.Factory factory = Media3DataSourceRouter.streaming(cache, snapshot,
                ExoSourceManager.getDataSourceFactory(context, preview, uerAgent, snapshot));

            // 16.0.0: overlapping preloads must never run or cancel another
            // invocation's writer. Cancellation also covers cache initialization.
            writer = new CacheWriter(factory.createDataSource(), dataSpec, null, progressListener);
            synchronized (this) {
                if (generation != cancellation) throw new java.io.InterruptedIOException("Cancelled preload");
                activeWriters.addLast(writer);
                onActiveWriterChanged(writer);
            }
            writer.cache();
        } finally {
            try {
                synchronized (this) {
                    if (writer != null && activeWriters.remove(writer)) {
                        onActiveWriterChanged(activeWriters.peekLast());
                    }
                }
            } finally {
                ExoSourceManager.releaseCacheSingleInstance(context, cacheDir);
            }
        }
    }

    public synchronized void cancel() {
        cancellation++;
        for (CacheWriter writer : activeWriters) writer.cancel();
    }
}
