package com.shuyu.gsyvideoplayer.media3;

import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.exoplayer.offline.DefaultDownloadIndex;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadProgress;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.Downloader;

import com.shuyu.gsyvideoplayer.core.OfflineMediaStore;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 17.0.0. Foreground downloads for a single request, with no process-wide
 * DownloadManager changes. Partial jobs stay resumable. The normal playback
 * resolver validates the same cache and index before going offline.
 */
public final class Media3OfflineStore implements OfflineMediaStore {
    private static final Set<String> BUSY = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final Media3SourceInterceptor interceptor;

    public Media3OfflineStore() { this(null); }

    /** 17.0.0. Only this store's HTTP hook may inspect the request. Never inherit
     * a different player's static compatibility hook, even for a default store. */
    public Media3OfflineStore(@Nullable Media3SourceInterceptor interceptor) {
        this.interceptor = interceptor;
    }

    DataSource.Factory upstream(Context app, PlaybackItem item) {
        return ExoSourceManager.getHttpDataSourceFactory(app, true, null, item.headers, interceptor);
    }

    @Override public boolean supports(PlaybackItem item) {
        if (item.live || !ExoSourceManager.supportsHttpCache(item.url, item.overrideExtension)) return false;
        return ExoSourceManager.typeOf(item) == contentType(request(item));
    }

    private static int contentType(DownloadRequest request) {
        return Util.inferContentTypeForUriAndMimeType(request.uri, request.mimeType);
    }

    // 17.0.0. Persist the effective type, including extension overrides on
    // signed/extensionless endpoints. Download, inspection and playback agree.
    private static DownloadRequest request(PlaybackItem item) {
        String mime;
        switch (ExoSourceManager.typeOf(item)) {
            case C.CONTENT_TYPE_HLS: mime = MimeTypes.APPLICATION_M3U8; break;
            case C.CONTENT_TYPE_DASH: mime = MimeTypes.APPLICATION_MPD; break;
            case C.CONTENT_TYPE_SS: mime = MimeTypes.APPLICATION_SS; break;
            default: mime = item.mimeType;
        }
        return new DownloadRequest.Builder(id(item), Uri.parse(item.url)).setMimeType(mime).build();
    }

    private void check(PlaybackItem item) {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Use a worker thread");
        if (!supports(item)) throw new IllegalArgumentException("Expected downloadable HTTP(S) VOD");
    }

    // Activity-local IDs can be reused for a different stream. Store credentials
    // in neither the ID nor the progress callback. Headers have their own index.
    private static String id(PlaybackItem item) {
        return "vod-" + UUID.nameUUIDFromBytes(item.url.getBytes(StandardCharsets.UTF_8));
    }

    // 17.0.0. The persisted ID identifies a URL, not its manifest type. Check
    // both before mutating the index or removing an existing download's segments.
    @Nullable private static Download matchingDownload(DefaultDownloadIndex index, DownloadRequest request)
            throws IOException {
        Download record = index.getDownload(request.id);
        if (record != null && (!record.request.uri.equals(request.uri)
                || contentType(record.request) != contentType(request))) {
            throw new IOException("Request conflict");
        }
        return record;
    }

    @Override public Status inspect(Context app, PlaybackItem item) throws IOException, InterruptedException {
        check(item);
        CacheHelper.Availability result = CacheHelper.inspect(app.getApplicationContext(), item.cacheDir,
            item.headers, id(item), item.url, ExoSourceManager.typeOf(item));
        switch (result) {
            case OFFLINE_READY:
            case COMPLETE: return Status.READY;
            case PARTIAL: return Status.PARTIAL;
            default: return Status.MISSING;
        }
    }

    @Override public void download(Context context, PlaybackItem item, CancellationSignal signal, Progress progress)
        throws IOException, InterruptedException {
        check(item);
        if (item.offlineOnly) throw new IllegalArgumentException("Cannot fetch an offline-only item");
        signal.throwIfCanceled();
        Context app = context.getApplicationContext();
        String indexName = CacheHelper.indexName(app, item.cacheDir, item.headers);
        String key = indexName + id(item);
        if (!BUSY.add(key)) throw new IOException("Request busy");
        try {
            ExoSourceManager.CacheHolder holder = ExoSourceManager.acquireDownloads(app, item.cacheDir, item.headers, true);
            if (holder == null) throw new IOException("Download store unavailable");
            try {
                DefaultDownloadIndex index = new DefaultDownloadIndex(ExoSourceManager.database(app), indexName);
                DownloadRequest request = request(item);
                Download existing = matchingDownload(index, request);
                CacheDataSource.Factory local = Media3DataSourceRouter.readOnly(holder.cache);
                if (existing != null && existing.state == Download.STATE_COMPLETED && CacheHelper.offlineReady(local, request)) {
                    progress.update(existing.getBytesDownloaded(), existing.contentLength);
                    return;
                }
                CacheDataSource.Factory route = new CacheDataSource.Factory().setCache(holder.cache)
                    .setUpstreamDataSourceFactory(upstream(app, item));
                Downloader loader = new DefaultDownloaderFactory(route).createDownloader(request);
                signal.setOnCancelListener(loader::cancel);
                try {
                    signal.throwIfCanceled();
                    long start = System.currentTimeMillis();
                    // Retain a stopped record on cancellation. A persistent queue
                    // must never restart this caller-owned job without consent.
                    index.putDownload(new Download(request, Download.STATE_STOPPED, start, start,
                        C.LENGTH_UNSET, 1, Download.FAILURE_REASON_NONE));
                    DownloadProgress state = new DownloadProgress();
                    loader.download((length, bytes, percent) -> {
                        state.bytesDownloaded = bytes;
                        state.percentDownloaded = percent;
                        progress.update(bytes, length);
                    });
                    signal.throwIfCanceled();
                    if (!CacheHelper.offlineReady(local, request)) throw new IOException("Incomplete offline media");
                    index.putDownload(new Download(request, Download.STATE_COMPLETED, start, System.currentTimeMillis(),
                        state.bytesDownloaded, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE, state));
                } finally {
                    signal.setOnCancelListener(null);
                }
            } finally { holder.release(); }
        } finally { BUSY.remove(key); }
    }

    @Override public void remove(Context context, PlaybackItem item) throws IOException {
        check(item);
        Context app = context.getApplicationContext();
        String indexName = CacheHelper.indexName(app, item.cacheDir, item.headers);
        String key = indexName + id(item);
        if (!BUSY.add(key)) throw new IOException("Request busy");
        try {
            ExoSourceManager.CacheHolder holder = ExoSourceManager.acquireDownloads(app, item.cacheDir, item.headers, false);
            if (holder != null) {
                try {
                    DefaultDownloadIndex index = new DefaultDownloadIndex(ExoSourceManager.database(app), indexName);
                    Download record = matchingDownload(index, request(item));
                    if (record != null) {
                        new DefaultDownloaderFactory(Media3DataSourceRouter.readOnly(holder.cache))
                            .createDownloader(record.request).remove();
                        index.removeDownload(record.request.id);
                    }
                } finally { holder.release(); }
            }
            if (ExoSourceManager.typeOf(item) == C.CONTENT_TYPE_OTHER) {
                Cache stream = ExoSourceManager.acquireCacheSingleInstance(app, item.cacheDir);
                try { stream.removeResource(ExoSourceManager.buildCacheKey(item.url, item.headers)); }
                finally { ExoSourceManager.releaseCacheSingleInstance(app, item.cacheDir); }
            }
        } finally { BUSY.remove(key); }
    }
}
