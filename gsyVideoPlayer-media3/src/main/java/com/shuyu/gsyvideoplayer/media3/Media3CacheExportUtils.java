package com.shuyu.gsyvideoplayer.media3;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.cache.CacheDataSource;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public class Media3CacheExportUtils {

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface ExportCallback {
        void onSuccess(File file);
        void onProgress(float progress);
        void onError(Exception e);
    }

    /**
     * 导出 Media3 缓存（核心入口）
     *
     * @param context    上下文
     * @param videoUrl   视频 URL
     * @param targetFile 目标文件。
     * 1. 如果传 null，默认保存到 context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
     * 2. 如果传自定义路径，请确保应用有写入权限（Android 10+ 非私有目录可能会失败）
     * @param callback   回调
     */
    public static void export(Context context, String videoUrl, File targetFile, ExportCallback callback) {
        // Legacy entry point permits a network export if no complete local copy exists.
        export(context, videoUrl, null, null, targetFile, true, callback);
    }

    /**
     * Post-15.0.0 N05 / #4218. For an offline export no upstream network factory is
     * constructed. Pass the same directory and headers as the playback request.
     */
    public static void export(Context context, String videoUrl, File cacheDir, Map<String, String> headers,
                              File targetFile, boolean allowNetwork, ExportCallback callback) {
        Context app = context.getApplicationContext();
        Map<String, String> snapshot = headers == null ? Collections.emptyMap() : new HashMap<>(headers);
        executor.execute(() -> {
            File temp = null;
            try {
                File target = targetFile;
                if (target == null) {
                    File dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) dir = ExoSourceManager.filesRoot(app);
                    target = new File(dir, "video_export_" + System.currentTimeMillis() + ".mp4");
                }
                File parent = target.getAbsoluteFile().getParentFile();
                if (parent == null || (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory())) {
                    throw new IOException("Cannot create export folder");
                }
                temp = File.createTempFile("gsy-export-", ".part", parent);
                try (ExoSourceManager.PreparedCache caches =
                         new ExoSourceManager.PreparedCache(app, cacheDir, videoUrl, null, snapshot)) {
                    if (!allowNetwork && !caches.complete) throw new IOException("Incomplete offline cache");
                    // 16.0.0: use a single representation end to end. A partial cache
                    // has no validator tying its bytes to a fresh network response.
                    DataSource.Factory factory;
                    if (caches.useStreamingOnly) {
                        factory = new CacheDataSource.Factory().setCache(caches.streaming.cache)
                            .setCacheKeyFactory(ExoSourceManager.keysFor(snapshot))
                            .setCacheWriteDataSinkFactory(null);
                    } else if (caches.complete) {
                        factory = new CacheDataSource.Factory().setCache(caches.downloads.cache)
                            .setCacheWriteDataSinkFactory(null);
                    } else {
                        factory = ExoSourceManager.getDataSourceFactory(app, false,
                            snapshot.get("User-Agent"), snapshot);
                    }
                    writeExport(factory.createDataSource(), videoUrl, temp, callback);
                }
                if (!Media3CacheExportHelper.verifyStandaloneMp4(temp)) throw new IOException("Invalid MP4 export");
                if (!temp.renameTo(target)) throw new IOException("Cannot publish exported file");
                temp = null;
                scanFile(app, target);
                File result = target;
                if (callback != null) mainHandler.post(() -> {
                    callback.onProgress(1f);
                    callback.onSuccess(result);
                });
            } catch (Exception error) {
                if (callback != null) mainHandler.post(() -> callback.onError(error));
            } finally {
                if (temp != null) temp.delete();
            }
        });
    }

    private static void writeExport(DataSource source, String url, File temp, ExportCallback callback) throws IOException {
        try {
            long size = source.open(new DataSpec(Uri.parse(url)));
            if (size <= 0) throw new IOException("Cannot verify export length");
            try (FileOutputStream output = new FileOutputStream(temp)) {
                byte[] buffer = new byte[64 * 1024];
                long written = 0;
                int progress = -1;
                int count;
                while ((count = source.read(buffer, 0, buffer.length)) != -1) {
                    if (count == 0 || count > size - written) throw new IOException("Unexpected media length");
                    output.write(buffer, 0, count);
                    written += count;
                    int percent = Math.min(99, (int) (100d * written / size));
                    if (percent != progress) {
                        progress = percent;
                        if (callback != null) mainHandler.post(() -> callback.onProgress(percent / 100f));
                    }
                }
                if (written != size) throw new IOException("Truncated export");
                output.getFD().sync();
            }
        } finally {
            source.close();
        }
    }

    /**
     * 【高版本适配工具】将导出的私有文件复制到系统相册（Gallery/Movies）
     * 解决 Android 10+ 无法直接写入 /sdcard/Movies 的问题。
     * * 使用场景：
     * 1. 先调用 export() 导出到私有目录 (targetFile传null)。
     * 2. 在 onSuccess 中调用此方法，将视频“发布”到相册给用户看。
     *
     * @param context    上下文
     * @param privateFile 刚刚导出的私有文件
     * @param displayName 在相册中显示的文件名 (如 "my_video.mp4")
     */
    public static void copyToSystemGallery(Context context, File privateFile, String displayName) {
        executor.execute(() -> {
            Uri insertUri = null;
            boolean published = false;
            try {
                if (privateFile == null || !privateFile.exists()) return;

                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.DISPLAY_NAME, displayName);
                values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                values.put(MediaStore.Video.Media.DATE_ADDED, System.currentTimeMillis() / 1000);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Android 10+ 建议存入 Movies 下的子目录，例如 "GSYVideo"
                    values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + File.separator + "GSYVideo");
                    values.put(MediaStore.Video.Media.IS_PENDING, 1); // 标记为写入中
                }

                Uri externalContentUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                insertUri = context.getContentResolver().insert(externalContentUri, values);

                if (insertUri != null) {
                    try (OutputStream os = context.getContentResolver().openOutputStream(insertUri);
                         InputStream is = new FileInputStream(privateFile)) {

                        if (os == null) throw new IOException("Cannot open gallery item");
                        byte[] buffer = new byte[8192];
                        int len;
                        while ((len = is.read(buffer)) != -1) os.write(buffer, 0, len);
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear();
                        values.put(MediaStore.Video.Media.IS_PENDING, 0); // 写入完成，解除标记
                        if (context.getContentResolver().update(insertUri, values, null, null) != 1) {
                            throw new IOException("Cannot publish gallery item");
                        }
                    }
                    published = true;
                }
            } catch (Exception error) {
                android.util.Log.w("GSYExport", "Gallery export failed: " + error.getClass().getSimpleName());
            } finally {
                if (!published && insertUri != null) {
                    try {
                        context.getContentResolver().delete(insertUri, null, null);
                    } catch (RuntimeException ignored) {
                        // Only the row created by this attempt can be rolled back.
                    }
                }
            }
        });
    }

    private static void scanFile(Context context, File file) {
        try {
            MediaScannerConnection.scanFile(context,
                new String[]{file.getAbsolutePath()},
                new String[]{"video/mp4"}, null);
        } catch (Exception ignored) {
            // Scanning is optional for an already published private file.
        }
    }
}
