package com.shuyu.gsyvideoplayer.render.view;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;

/** Post-15.0.0 / R05: one readback per output, one terminal result per request. */
public final class FrameCapture {
    private static final long TIMEOUT_MS = 3000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Request active;

    public static boolean fitsBudget(int width, int height, int bytesPerPixel) {
        return width > 0 && height > 0 && bytesPerPixel > 0
                && (long) width * height <= Math.min(Integer.MAX_VALUE,
                        Runtime.getRuntime().maxMemory() / 3) / bytesPerPixel;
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
