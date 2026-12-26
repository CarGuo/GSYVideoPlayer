/*
 * Copyright (C) 2017 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package tv.danmaku.ijk.media.exo2;


import static tv.danmaku.ijk.media.exo2.ExoSourceManager.getDataSourceFactory;
import static tv.danmaku.ijk.media.exo2.ExoSourceManager.getHttpDataSourceFactory;

import android.content.Context;
import android.net.Uri;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.WorkerThread;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DefaultDownloadIndex;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;

///https://github.com/google/ExoPlayer/issues/10831
public class CacheHelper {

    private static boolean init = false;

    private static DownloadManager downloadManager;

    private static ExecutorService downloadExecutorService;

    private static final ExecutorService cleanup = Executors.newSingleThreadExecutor();
    private static ExoSourceManager.CacheHolder downloaded;
    private static String configuration;

    public CacheHelper() {

    }

    protected volatile CacheWriter cacheWriter;
    private final Set<CacheWriter> activeWriters = new HashSet<>();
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
        CacheDataSource.Factory factory = new CacheDataSource.Factory();
        DataSpec dataSpec = new DataSpec(uri, /* position= */ 0, length);
        long generation;
        synchronized (this) {
            generation = cancellation;
        }
        Map<String, String> snapshot = mapHeadData == null ? null : snapshotHeaders(mapHeadData);
        CacheWriter writer = null;
        Cache cache = ExoSourceManager.acquireCacheSingleInstance(context, cacheDir);
        try {
            factory.setCache(cache)
                .setCacheKeyFactory(ExoSourceManager.keysFor(snapshot))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .setUpstreamDataSourceFactory(getDataSourceFactory(context, preview, uerAgent, snapshot));

            // 16.0.0: overlapping preloads must never run or cancel another
            // invocation's writer. Cancellation also covers cache initialization.
            writer = new CacheWriter(factory.createDataSource(), dataSpec, null, progressListener);
            synchronized (this) {
                if (generation != cancellation) throw new java.io.InterruptedIOException("Cancelled preload");
                activeWriters.add(writer);
                cacheWriter = writer;
            }
            writer.cache();
        } finally {
            synchronized (this) {
                activeWriters.remove(writer);
                if (cacheWriter == writer) {
                    cacheWriter = activeWriters.isEmpty() ? null : activeWriters.iterator().next();
                }
            }
            ExoSourceManager.releaseCacheSingleInstance(context, cacheDir);
        }
    }

    public synchronized void cancel() {
        cancellation++;
        for (CacheWriter writer : activeWriters) writer.cancel();
    }

    public static synchronized DownloadManager getDownloadManager() throws Exception {
        if (!init) {
            throw new Exception("downloadManager never init");
        }
        return downloadManager;
    }


    // 16.0.0: cache identity and the HTTP request must see the same credentials,
    // even if the caller changes accounts while the disk cache is opening.
    static Map<String, String> snapshotHeaders(Map<String, String> mapHeadData) {
        Map<String, String> headers = new HashMap<>();
        if (mapHeadData != null) {
            for (Map.Entry<String, String> entry : mapHeadData.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    headers.put(entry.getKey(), entry.getValue());
                }
            }
        }
        return Collections.unmodifiableMap(headers);
    }

    public static synchronized void ensureDownloadManagerInitialized(Context context, File cacheDir, boolean preview, String uerAgent, Map<String, String> mapHeadData) {
        // Post-15.0.0 / 16.0.0 N06: the retained store and download index must have the
        // same identity as PreparedCache / inspect / export (derived solely from mapHeadData).
        Context app = context.getApplicationContext();
        Map<String, String> snapshot = snapshotHeaders(mapHeadData);
        String indexName = indexName(app, cacheDir, snapshot);
        String key = indexName + ":" + preview + ":" + (uerAgent == null ? "" : uerAgent);
        if (downloadManager != null && key.equals(configuration)) return;
        if (downloadManager != null) release();
        downloaded = ExoSourceManager.acquireDownloads(app, cacheDir, snapshot, true);
        if (downloaded == null) return;
        try {
            ExoSourceManager.CacheHolder lease = downloaded;
            downloadExecutorService = new ThreadPoolExecutor(6, 6, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>()) {
                @Override protected void terminated() {
                    cleanup.execute(lease::release);
                }
            };
            CacheDataSource.Factory factory = new CacheDataSource.Factory().setCache(downloaded.cache)
                .setUpstreamDataSourceFactory(getHttpDataSourceFactory(app, preview, uerAgent, snapshot));
            downloadManager = new DownloadManager(app, new DefaultDownloadIndex(ExoSourceManager.database(app), indexName),
                new DefaultDownloaderFactory(factory, downloadExecutorService));
            configuration = key;
            init = true;
        } catch (RuntimeException error) {
            release();
            throw error;
        }
    }

    private static String indexName(Context context, File dir, Map<String, String> headers) {
        String root = (dir == null ? ExoSourceManager.filesRoot(context) : dir).getAbsolutePath();
        return "gsy" + ExoSourceManager.cacheScope(
            Collections.singletonMap(root, ExoSourceManager.cacheScope(headers))).substring(0, 64);
    }

    /** 16.0.0 N06: 移除指定离线下载条目及分片。 */
    public static synchronized void removeDownload(Context context, File cacheDir,
                                                   Map<String, String> headers, String contentId) {
        if (contentId == null || contentId.isEmpty()) return;
        requestRemoval(context.getApplicationContext(), cacheDir, headers, contentId);
    }

    /** 16.0.0 N06: 清理指定作用域下的全部离线下载条目与分片。 */
    public static synchronized void clearDownloads(Context context, File cacheDir, Map<String, String> headers) {
        requestRemoval(context.getApplicationContext(), cacheDir, headers, null);
    }

    private static void requestRemoval(Context app, File dir, Map<String, String> headers, String contentId) {
        Map<String, String> snapshot = snapshotHeaders(headers);
        File knownRoot = dir == null ? ExoSourceManager.knownDownloadRoot() : dir;
        if (knownRoot != null && removeFromActive(app, knownRoot, snapshot, contentId)) return;
        cleanup.execute(() -> {
            // 16.0.0: resolve cold storage on the worker. Recheck ownership
            // after queueing so a newly active manager owns its index changes.
            File root;
            try {
                root = dir == null ? ExoSourceManager.filesRoot(app) : dir;
            } catch (IllegalStateException | SecurityException unavailable) {
                android.util.Log.w("GSYDownload", "Download storage unavailable");
                return;
            }
            if (removeFromActive(app, root, snapshot, contentId)) return;
            ExoSourceManager.CacheHolder holder = ExoSourceManager.acquireDownloads(app, root, snapshot, false);
            if (holder == null) return;
            try {
                DefaultDownloadIndex index = new DefaultDownloadIndex(ExoSourceManager.database(app),
                    indexName(app, root, snapshot));
                CacheDataSource.Factory local = new CacheDataSource.Factory()
                    .setCache(holder.cache).setCacheWriteDataSinkFactory(null);
                DefaultDownloaderFactory factory = new DefaultDownloaderFactory(local);
                if (contentId != null) {
                    Download record = index.getDownload(contentId);
                    if (record != null) removeRecord(index, factory, record);
                } else {
                    try (androidx.media3.exoplayer.offline.DownloadCursor cursor = index.getDownloads()) {
                        while (cursor.moveToNext()) removeRecord(index, factory, cursor.getDownload());
                    }
                }
            } catch (IOException failure) {
                android.util.Log.w("GSYDownload", "Download index cleanup failed");
            } finally {
                ExoSourceManager.clearKnownCompleteForDownloads(app, root, snapshot);
                holder.release();
            }
        });
    }

    private static synchronized boolean removeFromActive(Context app, File root, Map<String, String> headers,
                                                           String contentId) {
        if (downloadManager == null || configuration == null
            || !configuration.startsWith(indexName(app, root, headers) + ":")) return false;
        DownloadManager manager = downloadManager;
        onOwner(manager, () -> {
            if (contentId == null) manager.removeAllDownloads();
            else manager.removeDownload(contentId);
        });
        ExoSourceManager.clearKnownCompleteForDownloads(app, root, headers);
        return true;
    }

    private static void removeRecord(DefaultDownloadIndex index, DefaultDownloaderFactory factory, Download record)
        throws IOException {
        try {
            factory.createDownloader(record.request).remove();
        } catch (RuntimeException failure) {
            // Keep the index record so the host can retry cleanup.
            android.util.Log.w("GSYDownload", "Download removal failed");
            return;
        }
        index.removeDownload(record.request.id);
    }

    public enum Availability { UNKNOWN, PARTIAL, COMPLETE, OFFLINE_READY }

    /**
     * Post-15.0.0 N05. Verify the selected Media3 request, including its manifest,
     * initialization ranges and segments. No network upstream or cache writer is supplied.
     * This checks bytes, not DRM license validity.
     */
    @WorkerThread
    public static Availability inspect(Context context, File dir, Map<String, String> headers,
                                       String contentId, String url) throws IOException, InterruptedException {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Use a worker thread");
        Map<String, String> snapshot = snapshotHeaders(headers);
        try (ExoSourceManager.PreparedCache caches =
                 new ExoSourceManager.PreparedCache(context, dir, url, null, snapshot)) {
            if (caches.downloads != null && contentId != null) {
                DefaultDownloadIndex index = new DefaultDownloadIndex(ExoSourceManager.database(context),
                    indexName(context, dir, snapshot));
                Download record = index.getDownload(contentId);
                if (record != null && record.request.uri.toString().equals(url)) {
                    if (record.state != Download.STATE_COMPLETED) return Availability.PARTIAL;
                    CacheDataSource.Factory local = new CacheDataSource.Factory().setCache(caches.downloads.cache)
                        .setCacheWriteDataSinkFactory(null);
                    try {
                        new DefaultDownloaderFactory(local).createDownloader(record.request).download(null);
                        return record.request.keySetId == null ? Availability.OFFLINE_READY : Availability.COMPLETE;
                    } catch (IOException missing) {
                        return Availability.PARTIAL;
                    }
                }
            }
            if (caches.complete) return Availability.COMPLETE;
            if (caches.streaming != null && !caches.streaming.cache.getCachedSpans(
                ExoSourceManager.buildCacheKey(url, snapshot)).isEmpty()) return Availability.PARTIAL;
            return Availability.UNKNOWN;
        }
    }

    /** Bind a task and its immutable request settings in one operation. */
    public static synchronized void download(Context context, File cacheDir, boolean preview, String userAgent,
                                             Map<String, String> headers, String contentId, Uri contentUri) {
        ensureDownloadManagerInitialized(context, cacheDir, preview, userAgent, headers);
        if (downloadManager == null) throw new IllegalStateException("Download cache unavailable");
        download(contentId, contentUri);
    }

    private static void onOwner(DownloadManager manager, Runnable action) {
        if (manager.getApplicationLooper() == Looper.myLooper()) action.run();
        else new Handler(manager.getApplicationLooper()).post(action);
    }

    public static synchronized void download(String contentId, Uri contentUri) {
        DownloadManager manager = downloadManager;
        if (manager != null) onOwner(manager, () -> {
            manager.addDownload(new DownloadRequest.Builder(contentId, contentUri).build());
            manager.resumeDownloads();
        });
    }

    public static synchronized void pause() {
        DownloadManager manager = downloadManager;
        if (manager != null) onOwner(manager, manager::pauseDownloads);
    }

    public static synchronized void release() {
        DownloadManager manager = downloadManager;
        ExecutorService executor = downloadExecutorService;
        ExoSourceManager.CacheHolder cache = downloaded;
        downloadManager = null;
        downloadExecutorService = null;
        downloaded = null;
        configuration = null;
        init = false;
        if (manager != null) {
            onOwner(manager, () -> {
                try {
                    manager.pauseDownloads();
                    manager.release();
                } finally {
                    // The last worker releases the cache, never join it from a UI callback.
                    executor.shutdownNow();
                }
            });
        } else if (executor != null) {
            executor.shutdownNow();
        } else if (cache != null) {
            cleanup.execute(cache::release);
        }
    }
}
