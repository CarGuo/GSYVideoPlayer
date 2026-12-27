package com.shuyu.gsyvideoplayer.render.view;

import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;

/** Post-15.0.0 / R05: one readback per output, one terminal result per request. */
public final class FrameCapture {
    private static final long TIMEOUT_MS = 3000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Request active;

    private static final ThreadPoolExecutor COPIER = new ThreadPoolExecutor(
            1, 1, 20, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1),
            task -> new Thread(task, "GSY-PixelCopy"));
    static {
        COPIER.allowCoreThreadTimeOut(true);
    }

    public static boolean fitsBudget(int width, int height, int bytesPerPixel) {
        return width > 0 && height > 0 && bytesPerPixel > 0
                && (long) width * height <= Math.min(Integer.MAX_VALUE,
                        Runtime.getRuntime().maxMemory() / 3) / bytesPerPixel;
    }

    /** 17.0.0. Both Standard and session outputs share the same timeout and readback budget. */
    public void read(View source, boolean high, GSYVideoShotListener listener) {
        if (listener == null) return;
        if (Looper.myLooper() != main.getLooper()) {
            main.post(() -> read(source, high, listener));
            return;
        }
        if (source instanceof SurfaceView) {
            readSurface(((SurfaceView) source).getHolder().getSurface(), source.getWidth(),
                    source.getHeight(), high, listener);
            return;
        }
        if (!(source instanceof TextureView) || !((TextureView) source).isAvailable()
                || !fitsBudget(source.getWidth(), source.getHeight(), 4)) {
            listener.getBitmap(null);
            return;
        }
        // TextureView requires an attached UI thread. PixelCopy runs on the worker below.
        Bitmap target = Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                high ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565);
        Bitmap frame = null;
        try {
            frame = ((TextureView) source).getBitmap(target);
        } catch (IllegalStateException detached) {
            // The output may have moved to another window since the last layout.
        } finally {
            if (frame != target) target.recycle();
        }
        listener.getBitmap(frame);
    }

    void readSurface(Surface source, int width, int height, boolean shotHigh, GSYVideoShotListener listener) {
        Request request = begin(listener);
        if (request == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || source == null || !source.isValid()
                || !fitsBudget(width, height, 4)) {
            request.run();
            return;
        }
        try {
            COPIER.execute(() -> {
                if (!request.isActive()) return;
                Bitmap bitmap = Bitmap.createBitmap(width, height,
                        shotHigh ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565);
                try {
                    PixelCopy.request(source, bitmap, result -> {
                        if (result == PixelCopy.SUCCESS) request.getBitmap(bitmap);
                        else {
                            bitmap.recycle();
                            request.run();
                        }
                    }, main);
                } catch (RuntimeException unavailable) {
                    bitmap.recycle();
                    request.run();
                }
            });
        } catch (RejectedExecutionException busy) {
            request.run();
        }
    }

    /** Called on the UI thread. A busy output rejects this shot without replacing the first one. */
    Request begin(GSYVideoShotListener listener) {
        if (listener == null) return null;
        if (active != null) {
            main.post(() -> listener.getBitmap(null));
            return null;
        }
        active = new Request(listener);
        main.postDelayed(active, TIMEOUT_MS);
        return active;
    }

    void cancel() {
        if (active != null) active.run();
    }

    final class Request implements GSYVideoShotListener, Runnable {
        private GSYVideoShotListener listener;

        Request(GSYVideoShotListener listener) {
            this.listener = listener;
        }

        boolean isActive() {
            return active == this;
        }

        @Override public void run() {
            getBitmap(null);
        }

        @Override public void getBitmap(Bitmap bitmap) {
            if (Looper.myLooper() != main.getLooper()) {
                main.post(() -> getBitmap(bitmap));
                return;
            }
            if (!isActive()) {
                if (bitmap != null) bitmap.recycle();
                return;
            }
            active = null;
            main.removeCallbacks(this);
            GSYVideoShotListener callback = listener;
            listener = null;
            callback.getBitmap(bitmap);
        }
    }
}
