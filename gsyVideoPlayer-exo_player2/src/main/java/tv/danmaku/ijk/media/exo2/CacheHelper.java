package tv.danmaku.ijk.media.exo2;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.WorkerThread;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.exoplayer.offline.DownloadManager;

import com.shuyu.gsyvideoplayer.media3.ProgressivePreloader;

import java.io.File;
import java.io.IOException;
import java.util.Map;

/**
 * 17.0.0. Keep the v16 Availability type and binary signatures. All download
 * operations use the same manager and index as the standalone Media3 engine.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class CacheHelper extends ProgressivePreloader {
    // 17.0.0. Moving this protected field out of the original package breaks peer bytecode.
    protected volatile CacheWriter cacheWriter;

    @Override protected final void onActiveWriterChanged(CacheWriter writer) {
        cacheWriter = writer;
    }

    public enum Availability { UNKNOWN, PARTIAL, COMPLETE, OFFLINE_READY }

    @WorkerThread
    public static Availability inspect(Context context, File dir, Map<String, String> headers,
                                       String contentId, String url) throws IOException, InterruptedException {
        return Availability.valueOf(com.shuyu.gsyvideoplayer.media3.CacheHelper
            .inspect(context, dir, headers, contentId, url).name());
    }

    public static DownloadManager getDownloadManager() throws Exception {
        return com.shuyu.gsyvideoplayer.media3.CacheHelper.getDownloadManager();
    }

    public static void ensureDownloadManagerInitialized(Context context, File dir, boolean preview,
                                                         String userAgent, Map<String, String> headers) {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.ensureDownloadManagerInitialized(
            context, dir, preview, userAgent, headers);
    }

    public static void removeDownload(Context context, File dir, Map<String, String> headers, String id) {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.removeDownload(context, dir, headers, id);
    }

    public static void clearDownloads(Context context, File dir, Map<String, String> headers) {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.clearDownloads(context, dir, headers);
    }

    public static void download(Context context, File dir, boolean preview, String userAgent,
                                Map<String, String> headers, String contentId, Uri uri) {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.download(
            context, dir, preview, userAgent, headers, contentId, uri);
    }

    public static void download(String contentId, Uri uri) {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.download(contentId, uri);
    }

    public static void pause() {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.pause();
    }

    /** 17.0.0. Close only the requested profile while other queues continue downloading. */
    public static void release(Context context, File dir, Map<String, String> headers) {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.release(context, dir, headers);
    }

    public static void release() {
        com.shuyu.gsyvideoplayer.media3.CacheHelper.release();
    }
}
