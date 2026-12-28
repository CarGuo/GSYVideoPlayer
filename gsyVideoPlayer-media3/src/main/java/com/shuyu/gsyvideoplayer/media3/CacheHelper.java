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
package com.shuyu.gsyvideoplayer.media3;


import static com.shuyu.gsyvideoplayer.media3.ExoSourceManager.getHttpDataSourceFactory;

import android.content.Context;
import android.net.Uri;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.WorkerThread;
import androidx.media3.common.C;
import androidx.media3.common.util.Util;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;
import androidx.media3.exoplayer.offline.DownloadCursor;
import androidx.media3.exoplayer.upstream.ParsingLoadable;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DefaultDownloadIndex;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.exoplayer.dash.DashSegmentIndex;
import androidx.media3.exoplayer.dash.DashUtil;
import androidx.media3.exoplayer.dash.DashWrappingSegmentIndex;
import androidx.media3.exoplayer.dash.manifest.AdaptationSet;
import androidx.media3.exoplayer.dash.manifest.DashManifest;
import androidx.media3.exoplayer.dash.manifest.DashManifestParser;
import androidx.media3.exoplayer.dash.manifest.Period;
import androidx.media3.exoplayer.dash.manifest.RangedUri;
import androidx.media3.exoplayer.dash.manifest.Representation;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.smoothstreaming.manifest.SsManifest;
import androidx.media3.exoplayer.smoothstreaming.manifest.SsManifestParser;
import androidx.media3.extractor.ChunkIndex;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;

///https://github.com/google/ExoPlayer/issues/10831
public class CacheHelper extends ProgressivePreloader {

    // 17.0.0. One writer per download index. Selecting another profile must
    // never pause or release the workers still writing the previous profile.
    private static final Map<String, Queue> queues = new HashMap<>();
    private static final ExecutorService cleanup = Executors.newSingleThreadExecutor();
    private static Queue selected;

    private static final class Queue {
        final ExecutorService workers;
        final DownloadManager manager;
        final Cache cache;
        // 17.0.0. A job may wait for charging or a worker slot. Keep its HTTP
        // settings across pause/resume without putting credentials in the index.
        final Map<String, DefaultDownloaderFactory> jobs = new ConcurrentHashMap<>();
        volatile DefaultDownloaderFactory factory;

        Queue(Context app, String index, ExoSourceManager.CacheHolder lease, CacheDataSource.Factory source) {
            cache = lease.cache;
            workers = new ThreadPoolExecutor(6, 6, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>()) {
                @Override protected void terminated() { cleanup.execute(lease::release); }
            };
            try {
                factory = new DefaultDownloaderFactory(source, workers);
                manager = new DownloadManager(app, new DefaultDownloadIndex(ExoSourceManager.database(app), index),
                    request -> {
                        DefaultDownloaderFactory bound = jobs.get(request.id);
                        return (bound != null ? bound : factory).createDownloader(request);
                    });
                manager.addListener(new DownloadManager.Listener() {
                    @Override public void onDownloadChanged(DownloadManager owner, Download download, Exception error) {
                        if (download.isTerminalState()) jobs.remove(download.request.id);
                    }
                    @Override public void onDownloadRemoved(DownloadManager owner, Download download) {
                        jobs.remove(download.request.id);
                    }
                });
            } catch (RuntimeException failure) {
                workers.shutdownNow();
                throw failure;
            }
        }

        void close() {
            onOwner(manager, () -> {
                try {
                    manager.pauseDownloads();
                    manager.release();
                } finally {
                    workers.shutdownNow();
                }
            });
        }
    }

    public static synchronized DownloadManager getDownloadManager() throws Exception {
        if (selected == null) throw new Exception("downloadManager never init");
        return selected.manager;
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
        selected = null;
        Queue queue = queues.get(indexName);
        androidx.media3.datasource.DataSource.Factory http =
            getHttpDataSourceFactory(app, preview, uerAgent, snapshot);
        if (queue == null) {
            ExoSourceManager.CacheHolder lease = ExoSourceManager.acquireDownloads(app, cacheDir, snapshot, true);
            if (lease == null) return;
            queue = new Queue(app, indexName, lease, new CacheDataSource.Factory()
                .setCache(lease.cache).setUpstreamDataSourceFactory(http));
            queues.put(indexName, queue);
        } else {
            // Keep one index writer. Only subsequently submitted jobs inherit the update.
            queue.factory = new DefaultDownloaderFactory(new CacheDataSource.Factory()
                .setCache(queue.cache).setUpstreamDataSourceFactory(http), queue.workers);
        }
        selected = queue;
    }

    static String indexName(Context context, File dir, Map<String, String> headers) {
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
                CacheDataSource.Factory local = Media3DataSourceRouter.readOnly(holder.cache);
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
        Queue queue = queues.get(indexName(app, root, headers));
        if (queue == null) return false;
        DownloadManager manager = queue.manager;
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

    // Post-16.0.0. Only an explicitly completed download can supply a whole
    // adaptive presentation. An unfinished download must not shadow a live URL.
    @WorkerThread
    static DownloadRequest completedAdaptive(Context context, File dir, Map<String, String> headers,
                                             String url, int type, Cache cache) {
        if (type != C.CONTENT_TYPE_HLS && type != C.CONTENT_TYPE_DASH && type != C.CONTENT_TYPE_SS) return null;
        Uri expectedUri = manifestUri(Uri.parse(url), type);
        if (!ExoSourceManager.complete(cache, ExoSourceManager.buildCacheKey(expectedUri.toString()))) return null;
        DefaultDownloadIndex index = new DefaultDownloadIndex(ExoSourceManager.database(context),
            indexName(context, dir, headers));
        try (DownloadCursor cursor = index.getDownloads(Download.STATE_COMPLETED)) {
            while (cursor.moveToNext()) {
                DownloadRequest request = cursor.getDownload().request;
                if (request.timeRange != null || request.byteRange != null || request.customCacheKey != null
                    || type != Util.inferContentTypeForUriAndMimeType(request.uri, request.mimeType)) continue;
                if (!expectedUri.equals(manifestUri(request.uri, type))) continue;
                CacheDataSource.Factory local = Media3DataSourceRouter.readOnly(cache);
                if (offlineReady(local, request)) return request;
            }
        } catch (IOException | RuntimeException unavailable) {
            // An outdated index, a removed segment or an unreadable playlist
            // must leave the entire online source in control.
            android.util.Log.w("GSYDownload", "Offline presentation unavailable");
        }
        return null;
    }

    // 17.0.0. Query and playback must agree on .ism and .ism/Manifest, including the query.
    private static Uri manifestUri(Uri uri, int type) {
        return type == C.CONTENT_TYPE_SS ? Util.fixSmoothStreamingIsmManifestUri(uri) : uri;
    }

    private static boolean sameResource(DownloadRequest request, String url) {
        int type = Util.inferContentTypeForUriAndMimeType(request.uri, request.mimeType);
        return manifestUri(request.uri, type).equals(manifestUri(Uri.parse(url), type));
    }

    // Never invoke Downloader.download(null) here: Media3 forces FLAG_BLOCK_ON_CACHE,
    // which would stall on another writer holding a hole in a stale download.
    static boolean offlineReady(CacheDataSource.Factory local, DownloadRequest request)
        throws IOException {
        Cache cache = local.getCache();
        int type = Util.inferContentTypeForUriAndMimeType(request.uri, request.mimeType);
        switch (type) {
            case C.CONTENT_TYPE_OTHER:
                return progressiveReady(cache, request);
            case C.CONTENT_TYPE_HLS:
                return hlsReady(local, request);
            case C.CONTENT_TYPE_DASH:
                return dashReady(local, request);
            case C.CONTENT_TYPE_SS:
                return ssReady(local, request);
            default:
                return false;
        }
    }

    private static boolean progressiveReady(Cache cache, DownloadRequest request) {
        String key = request.customCacheKey != null
            ? request.customCacheKey : ExoSourceManager.buildCacheKey(request.uri.toString());
        if (request.byteRange == null) return ExoSourceManager.complete(cache, key);
        return coveredRange(cache, key, request.byteRange.offset, request.byteRange.length);
    }

    // 17.0.0. For an open-ended range (e.g. mediaRange="128-") the bytes
    // before the requested offset need not exist in the local cache.
    private static boolean coveredRange(Cache cache, String key, long start, long length) {
        if (start < 0) return false;
        if (length == C.LENGTH_UNSET) {
            long total = ContentMetadata.getContentLength(cache.getContentMetadata(key));
            if (total <= start) return false;
            length = total - start;
        }
        return length > 0 && length <= Long.MAX_VALUE - start && cache.isCached(key, start, length);
    }

    private static boolean hlsReady(CacheDataSource.Factory local, DownloadRequest request) throws IOException {
        HlsPlaylist root = ParsingLoadable.load(local.createDataSource(), new HlsPlaylistParser(),
            request.uri, C.DATA_TYPE_MANIFEST);
        if (root instanceof HlsMediaPlaylist) {
            return available(local.getCache(), (HlsMediaPlaylist) root, request.timeRange);
        }
        HlsMultivariantPlaylist master = (HlsMultivariantPlaylist) root;
        if (!request.streamKeys.isEmpty()) master = master.copy(request.streamKeys);
        for (Uri uri : master.mediaPlaylistUrls) {
            HlsPlaylist child = ParsingLoadable.load(local.createDataSource(), new HlsPlaylistParser(master, null),
                uri, C.DATA_TYPE_MANIFEST);
            if (!(child instanceof HlsMediaPlaylist)
                || !available(local.getCache(), (HlsMediaPlaylist) child, request.timeRange)) return false;
        }
        return !master.mediaPlaylistUrls.isEmpty();
    }

    private static boolean available(Cache cache, HlsMediaPlaylist playlist, DownloadRequest.TimeRange range) {
        if (!playlist.hasEndTag || playlist.segments.isEmpty()) return false;
        long rangeStartUs = range == null ? 0 : range.startPositionUs;
        long rangeEndUs = range == null || range.durationUs == C.TIME_UNSET
            ? C.TIME_UNSET : rangeStartUs + range.durationUs;
        int checked = 0;
        for (HlsMediaPlaylist.Segment segment : playlist.segments) {
            // Match HlsDownloader when EXT-X-PROGRAM-DATE-TIME defines a timeline origin.
            long segStart = playlist.startTimeUs + segment.relativeStartTimeUs;
            long segEnd = segStart + segment.durationUs;
            if (range != null && (segEnd <= rangeStartUs || (rangeEndUs != C.TIME_UNSET && segStart >= rangeEndUs))) {
                continue;
            }
            if (!covered(cache, playlist.baseUri, segment)
                || (segment.initializationSegment != null
                    && !covered(cache, playlist.baseUri, segment.initializationSegment))) return false;
            checked++;
        }
        return checked > 0;
    }

    private static boolean dashReady(CacheDataSource.Factory local, DownloadRequest request) throws IOException {
        Cache cache = local.getCache();
        DashManifest dash = ParsingLoadable.load(local.createDataSource(), new DashManifestParser(),
            request.uri, C.DATA_TYPE_MANIFEST);
        if (dash.dynamic || dash.getPeriodCount() == 0) return false;
        if (!request.streamKeys.isEmpty()) dash = dash.copy(request.streamKeys);
        long rangeStartUs = request.timeRange == null ? 0 : request.timeRange.startPositionUs;
        long rangeEndUs = request.timeRange == null || request.timeRange.durationUs == C.TIME_UNSET
            ? C.TIME_UNSET : rangeStartUs + request.timeRange.durationUs;
        int checked = 0;
        for (int p = 0; p < dash.getPeriodCount(); p++) {
            Period period = dash.getPeriod(p);
            long periodStartUs = Util.msToUs(period.startMs);
            long periodDurationUs = dash.getPeriodDurationUs(p);
            if (request.timeRange != null && periodDurationUs != C.TIME_UNSET
                && periodStartUs + periodDurationUs <= rangeStartUs) continue;
            if (rangeEndUs != C.TIME_UNSET && periodStartUs >= rangeEndUs) break;
            for (AdaptationSet set : period.adaptationSets) {
                for (Representation rep : set.representations) {
                    if (rep.baseUrls.isEmpty()) return false;
                    String baseUrl = rep.baseUrls.get(0).url;
                    RangedUri init = rep.getInitializationUri();
                    if (init != null && !coveredDash(cache, rep, baseUrl, init)) return false;
                    RangedUri indexUri = rep.getIndexUri();
                    if (indexUri != null && !coveredDash(cache, rep, baseUrl, indexUri)) return false;
                    DashSegmentIndex idx = rep.getIndex();
                    if (idx == null) {
                        ChunkIndex chunk = DashUtil.loadChunkIndex(local.createDataSource(), set.type, rep);
                        if (chunk == null) return false;
                        idx = new DashWrappingSegmentIndex(chunk, rep.presentationTimeOffsetUs);
                    }
                    long count = idx.getSegmentCount(periodDurationUs);
                    if (count <= 0) return false;
                    long first = idx.getFirstSegmentNum();
                    long last = first + count - 1;
                    for (long seg = first; seg <= last; seg++) {
                        long segStart = periodStartUs + idx.getTimeUs(seg);
                        long segEnd = segStart + idx.getDurationUs(seg, periodDurationUs);
                        if (request.timeRange != null
                            && (segEnd <= rangeStartUs || (rangeEndUs != C.TIME_UNSET && segStart >= rangeEndUs))) {
                            continue;
                        }
                        if (!coveredDash(cache, rep, baseUrl, idx.getSegmentUrl(seg))) return false;
                        checked++;
                    }
                }
            }
        }
        return checked > 0;
    }

    private static boolean coveredDash(Cache cache, Representation rep, String baseUrl, RangedUri rangedUri) {
        DataSpec spec = DashUtil.buildDataSpec(rep, baseUrl, rangedUri, 0, Collections.emptyMap());
        String key = spec.key != null ? spec.key : ExoSourceManager.buildCacheKey(spec.uri.toString());
        return coveredRange(cache, key, spec.position, spec.length);
    }

    private static boolean ssReady(CacheDataSource.Factory local, DownloadRequest request) throws IOException {
        Cache cache = local.getCache();
        Uri manifestUri = Util.fixSmoothStreamingIsmManifestUri(request.uri);
        SsManifest ss = ParsingLoadable.load(local.createDataSource(), new SsManifestParser(),
            manifestUri, C.DATA_TYPE_MANIFEST);
        if (ss.isLive) return false;
        if (!request.streamKeys.isEmpty()) ss = ss.copy(request.streamKeys);
        long rangeStartUs = request.timeRange == null ? 0 : request.timeRange.startPositionUs;
        long rangeEndUs = request.timeRange == null || request.timeRange.durationUs == C.TIME_UNSET
            ? C.TIME_UNSET : rangeStartUs + request.timeRange.durationUs;
        int checked = 0;
        for (SsManifest.StreamElement element : ss.streamElements) {
            for (int track = 0; track < element.formats.length; track++) {
                for (int chunk = 0; chunk < element.chunkCount; chunk++) {
                    long start = element.getStartTimeUs(chunk);
                    long end = start + element.getChunkDurationUs(chunk);
                    if (request.timeRange != null
                        && (end <= rangeStartUs || (rangeEndUs != C.TIME_UNSET && start >= rangeEndUs))) {
                        continue;
                    }
                    String key = ExoSourceManager.buildCacheKey(element.buildRequestUri(track, chunk).toString());
                    if (!ExoSourceManager.complete(cache, key)) return false;
                    checked++;
                }
            }
        }
        return checked > 0;
    }

    private static boolean covered(Cache cache, String base, HlsMediaPlaylist.Segment segment) {
        if (segment.fullSegmentEncryptionKeyUri != null && !ExoSourceManager.complete(cache,
            androidx.media3.common.util.UriUtil.resolve(base, segment.fullSegmentEncryptionKeyUri))) return false;
        String key = androidx.media3.common.util.UriUtil.resolve(base, segment.url);
        return coveredRange(cache, key, segment.byteRangeOffset, segment.byteRangeLength);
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
        return inspect(context, dir, headers, contentId, url, C.INDEX_UNSET);
    }

    static Availability inspect(Context context, File dir, Map<String, String> headers,
                                String contentId, String url, int type) throws IOException, InterruptedException {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Use a worker thread");
        Map<String, String> snapshot = snapshotHeaders(headers);
        try (ExoSourceManager.PreparedCache caches =
                 new ExoSourceManager.PreparedCache(context, dir, url, type == C.INDEX_UNSET
                     ? (url == null ? C.CONTENT_TYPE_OTHER : ExoSourceManager.inferContentType(url, null)) : type,
                     snapshot, false)) {
            if (caches.downloads != null && contentId != null) {
                DefaultDownloadIndex index = new DefaultDownloadIndex(ExoSourceManager.database(context),
                    indexName(context, dir, snapshot));
                Download record = index.getDownload(contentId);
                if (record != null && url != null && sameResource(record.request, url)) {
                    if (type != C.INDEX_UNSET && type != Util.inferContentTypeForUriAndMimeType(
                        record.request.uri, record.request.mimeType)) return Availability.UNKNOWN;
                    if (record.state != Download.STATE_COMPLETED) return Availability.PARTIAL;
                    CacheDataSource.Factory local = Media3DataSourceRouter.readOnly(caches.downloads.cache);
                    try {
                        if (!offlineReady(local, record.request)) return Availability.PARTIAL;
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
        if (selected == null) throw new IllegalStateException("Download cache unavailable");
        download(contentId, contentUri);
    }

    private static void onOwner(DownloadManager manager, Runnable action) {
        if (manager.getApplicationLooper() == Looper.myLooper()) action.run();
        else new Handler(manager.getApplicationLooper()).post(action);
    }

    public static synchronized void download(String contentId, Uri contentUri) {
        Queue queue = selected;
        if (queue == null) return;
        DefaultDownloaderFactory factory = queue.factory;
        DownloadRequest request = new DownloadRequest.Builder(contentId, contentUri).build();
        onOwner(queue.manager, () -> {
            queue.jobs.put(contentId, factory);
            queue.manager.addDownload(request);
            queue.manager.resumeDownloads();
        });
    }

    public static synchronized void pause() {
        if (selected != null) onOwner(selected.manager, selected.manager::pauseDownloads);
    }

    /** Close a specific account without affecting other active transfers. */
    public static synchronized void release(Context context, File dir, Map<String, String> headers) {
        Queue queue = queues.remove(indexName(context.getApplicationContext(), dir, snapshotHeaders(headers)));
        if (queue == null) return;
        if (queue == selected) selected = null;
        queue.close();
    }

    public static synchronized void release() {
        selected = null;
        for (Queue queue : queues.values()) queue.close();
        queues.clear();
    }
}
