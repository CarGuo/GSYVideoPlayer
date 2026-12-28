package com.shuyu.gsyvideoplayer.ui;

import android.content.Context;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

/**
 * 17.0.0. Factory for a per-host decoder target. Each returned View owns its resources.
 * Report the input on the main thread and detach it before releasing it. A replacement
 * can be attached before an old window finishes its destruction callback.
 */
public interface VideoOutput {
    /**
     * 17.0.0. The producer can disappear as soon as destroyed() returns.
     * Outputs that can defer disposal should use destroyed(surface, onDetached) instead.
     */
    interface Borrowed extends VideoOutput {}

    interface Callback {
        void available(Surface surface);
        void destroyed(Surface surface);

        /** 17.0.0. Managed outputs release the producer only after the decoder is done. */
        default void destroyed(Surface surface, Runnable onDetached) {
            destroyed(surface);
            onDetached.run();
        }
    }

    View create(Context context, Callback callback);

    VideoOutput DIRECT = (Borrowed) (context, callback) -> {
        SurfaceView view = new SurfaceView(context);
        view.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder holder) {
                callback.available(holder.getSurface());
            }
            @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
            @Override public void surfaceDestroyed(SurfaceHolder holder) {
                callback.destroyed(holder.getSurface());
            }
        });
        return view;
    };
}
