package com.shuyu.gsyvideoplayer.ui;

import android.content.Context;
import android.view.Surface;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import com.shuyu.gsyvideoplayer.core.PlaybackController;

/**
 * 17.0.0. Output-only host shared by View and Compose. The surrounding UI manages
 * foreground visibility. This view never calls play, changes focus or releases a session.
 */
public final class VideoSurface extends FrameLayout {
    private PlaybackController controller;
    private VideoOutput factory;
    private Surface surface;
    private int generation;

    public VideoSurface(Context context, VideoOutput output) {
        super(context);
        setVideoOutput(output);
    }

    public void setVideoOutput(VideoOutput output) {
        if (output == null) throw new IllegalArgumentException("Missing video output");
        if (factory == output) return;
        int owner = ++generation;
        detach();
        surface = null;
        removeAllViews();
        factory = output;
        View child = output.create(getContext(), new VideoOutput.Callback() {
            @Override public void available(Surface next) {
                if (owner != generation || next == null || !next.isValid()) return;
                surface = next;
                attach();
            }
            @Override public void destroyed(Surface previous) {
                if (owner != generation || surface != previous) return;
                detach();
                surface = null;
            }
        });
        addView(child, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    public void setController(@Nullable PlaybackController next) {
        if (controller == next) return;
        detach();
        controller = next;
        attach();
    }

    private void attach() {
        if (isAttachedToWindow() && controller != null && !controller.isReleased()
                && surface != null && surface.isValid()) controller.setSurface(surface);
    }

    private void detach() {
        if (controller != null && surface != null) controller.detachSurface(surface);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attach();
    }

    @Override protected void onDetachedFromWindow() {
        detach();
        super.onDetachedFromWindow();
    }
}
