package com.shuyu.gsyvideoplayer.placeholder;

import static com.shuyu.gsyvideoplayer.placeholder.EGLSurfaceTexture.SECURE_MODE_NONE;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.Nullable;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** A temporary output. Its EGL resources always live on the owning HandlerThread. */
public final class PlaceholderSurface extends Surface {
    private static final String TAG = "PlaceholderSurface";
    private static final long INIT_TIMEOUT_MS = 2000L;
    public final boolean secure;
    private final PlaceholderSurfaceThread thread;
    private final AtomicBoolean released = new AtomicBoolean();

    public static synchronized boolean isSecureSupported(Context context) {
        return false;
    }

    public interface Callback {
        /** Takes ownership of a ready output, or receives null on timeout/failure. */
        void onReady(@Nullable PlaceholderSurface surface);
    }

    /** Post-15.0.0 / R02: do not wait for a driver or even HandlerThread.getLooper() on UI. */
    public static void createAsync(Handler callbackHandler, Callback callback) {
        PlaceholderSurfaceThread thread = new PlaceholderSurfaceThread(callbackHandler, callback);
        callbackHandler.postDelayed(thread.timeout, INIT_TIMEOUT_MS);
        thread.start();
    }

    /** Compatibility entry point. Prefer createAsync for a non-blocking prepare. */
    public static PlaceholderSurface newInstanceV17(Context context, boolean secure) {
        if (secure && !isSecureSupported(context)) {
            throw new IllegalStateException("Secure placeholder output is unavailable");
        }
        PlaceholderSurfaceThread thread = new PlaceholderSurfaceThread(null, null);
        thread.start();
        try {
            if (!thread.ready.await(INIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                thread.cancel();
                throw new IllegalStateException("Timed out initializing EGL");
            }
        } catch (InterruptedException interrupted) {
            thread.cancel();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted initializing EGL", interrupted);
        }
        if (thread.failure != null) throw new IllegalStateException("EGL initialization failed", thread.failure);
        PlaceholderSurface ready = thread.surface;
        thread.surface = null;
        return ready;
    }

    private PlaceholderSurface(PlaceholderSurfaceThread thread, SurfaceTexture texture) {
        super(texture);
        this.thread = thread;
        secure = false;
    }

    @Override public void release() {
        if (released.compareAndSet(false, true)) {
            super.release();
            thread.owner.post(thread::close);
        }
    }

    private static final class PlaceholderSurfaceThread extends HandlerThread {
        final CountDownLatch ready = new CountDownLatch(1);
        final Handler dispatcher;
        Callback callback;
        final Runnable timeout = () -> deliver(null);
        final AtomicBoolean completed = new AtomicBoolean();
        volatile boolean cancelled;
        volatile PlaceholderSurface surface;
        Throwable failure;
        Handler owner;
        EGLSurfaceTexture texture;

        PlaceholderSurfaceThread(Handler dispatcher, Callback callback) {
            super("GSY-Placeholder");
            this.dispatcher = dispatcher;
            this.callback = callback;
        }

        @Override protected void onLooperPrepared() {
            owner = new Handler(Looper.myLooper());
            texture = new EGLSurfaceTexture(owner);
            try {
                if (!cancelled) {
                    texture.init(SECURE_MODE_NONE);
                    surface = new PlaceholderSurface(this, texture.getSurfaceTexture());
                }
            } catch (RuntimeException | Error error) {
                failure = error;
            }
            if (surface == null) close();
            ready.countDown();
            if (cancelled) {
                cancel();
            } else if (dispatcher != null && !dispatcher.post(() -> deliver(surface))) {
                cancel();
            }
        }

        void deliver(PlaceholderSurface value) {
            if (!completed.compareAndSet(false, true)) return;
            dispatcher.removeCallbacks(timeout);
            if (value == null) cancel();
            else surface = null;
            Callback receiver = callback;
            callback = null;
            receiver.onReady(value);
        }

        void cancel() {
            cancelled = true;
            PlaceholderSurface pending = surface;
            if (pending != null) pending.release();
        }

        void close() {
            try {
                texture.release();
            } catch (RuntimeException error) {
                Log.w(TAG, "Failed to close EGL output", error);
            } finally {
                quit();
            }
        }
    }
}
