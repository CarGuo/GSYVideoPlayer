package com.shuyu.gsyvideoplayer.utils;

import android.graphics.Bitmap;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotSaveListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class FileUtils {

    //private static final String SD_PATH = Environment.getExternalStorageDirectory().getPath();

    public static final String NAME = "GSYVideo";

    public static final String NAME_TEST = "GSYVideoTest";


    public static String getAppPath(String name) {
        StringBuilder sb = new StringBuilder();
        sb.append(Environment.getExternalStoragePublicDirectory("Download").getAbsolutePath());
        sb.append(File.separator);
        sb.append(name);
        sb.append(File.separator);
        return sb.toString();
    }

    public static String getPath() {
        String path = getAppPath(NAME);
        File file = new File(path);
        if (!file.exists()) {
            file.mkdirs();
        }
        return path;
    }

    public static String getTestPath() {
        String path = getAppPath(NAME_TEST);
        File file = new File(path);
        if (!file.exists()) {
            file.mkdirs();
        }
        return path;
    }

    public static void deleteFiles(File root) {
        File files[] = root.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.isDirectory() && f.exists()) { // 判断是否存在
                    try {
                        f.delete();
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
        }
    }

    public static void saveBitmap(Bitmap bitmap, File file) {
        saveBitmapToFile(bitmap, file);
    }

    // Post-15.0.0 / R04: the destination belongs to the caller until the final rename.
    interface Writer {
        boolean write(OutputStream out) throws IOException;
    }

    static boolean writeAtomically(File file, Writer writer) {
        if (file == null) return false;
        File staging = null;
        try {
            File directory = file.getAbsoluteFile().getParentFile();
            if (directory == null || (!directory.isDirectory() && !directory.mkdirs()
                    && !directory.isDirectory()) || file.isDirectory()) return false;
            staging = File.createTempFile(".gsy-", ".part", directory);
            try (FileOutputStream stream = new FileOutputStream(staging)) {
                if (!writer.write(stream)) return false;
                stream.flush();
                stream.getFD().sync();
            }
            // Same-directory rename replaces the old inode atomically on Android.
            if (staging.length() == 0 || !staging.renameTo(file)) return false;
            staging = null;
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        } finally {
            if (staging != null && staging.exists()) staging.delete();
        }
    }

    public static boolean saveBitmapToFile(Bitmap bitmap, File file) {
        if (bitmap == null || bitmap.isRecycled()) return false;
        try {
            return writeAtomically(file, out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out));
        } finally {
            bitmap.recycle();
        }
    }

    // Post-15.0.0 / 16.0.0 / R05: at most one encoding plus one queued frame. Never run JPEG on UI/GL.
    // corePoolSize=1 with allowCoreThreadTimeOut avoids rejecting the 2nd task before worker 1 starts.
    private static final ThreadPoolExecutor SHOT_WRITER = new ThreadPoolExecutor(
            1, 1, 20, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1),
            task -> new Thread(task, "GSY-FrameWriter"));
    static {
        SHOT_WRITER.allowCoreThreadTimeOut(true);
    }

    public static void saveFrameAsync(Bitmap bitmap, File file, GSYVideoShotSaveListener listener) {
        Handler main = new Handler(Looper.getMainLooper());
        if (bitmap != null) {
            try {
                SHOT_WRITER.execute(() -> {
                    boolean saved = saveBitmapToFile(bitmap, file);
                    if (listener != null) main.post(() -> listener.result(saved, file));
                });
                return;
            } catch (RejectedExecutionException busy) {
                bitmap.recycle();
            }
        }
        if (listener != null) main.post(() -> listener.result(false, file));
    }
}
