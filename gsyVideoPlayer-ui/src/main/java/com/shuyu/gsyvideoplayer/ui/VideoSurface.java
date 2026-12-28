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
    // 17.0.0. A requested controller may still be waiting for the previous decoder
    // to disconnect from this Surface. Only the actual owner can detach it.
    private PlaybackController bound;
    private Surface waiting;
    private VideoOutput factory;
    private Surface surface;
    private int generation;
    // A window may retire after its controller has already been replaced.
    private final java.util.IdentityHashMap<Surface, Retirement> retiring = new java.util.IdentityHashMap<>();

    private static final class Retirement {
        final PlaybackController owner;
        int outstanding;
        Runnable release;

        Retirement(PlaybackController owner) { this.owner = owner; }
    }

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
                if (surface != next) detach();
                surface = next;
                attach();
            }
            @Override public void destroyed(Surface previous) {
                if (owner != generation || surface != previous) return;
                detach();
                surface = null;
            }
            @Override public void destroyed(Surface previous, Runnable onDetached) {
                destroyed(previous);
                Retirement pending = retiring.get(previous);
                if (pending == null) onDetached.run();
                else pending.release = onDetached;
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
        if (!isAttachedToWindow() || controller == null || controller.isReleased()
                || surface == null || !surface.isValid()) return;
        Retirement pending = retiring.get(surface);
        if (pending != null) {
            if (pending.release != null) return;
            // The same decoder serializes its own commands. Waiting on its detach
            // here can deadlock a quick return to the same output during a handoff.
            if (pending.owner != controller) {
                waiting = surface;
                return;
            }
        }
        waiting = null;
        bound = controller;
        controller.setSurface(surface);
    }

    private void detach() {
        // Cancel deferred attachment before a synchronous acknowledgement can
        // reattach the outgoing controller or a window that is being removed.
        waiting = null;
        PlaybackController owner = bound;
        bound = null;
        if (owner == null || surface == null) return;
        Surface previous = surface;
        // 17.0.0. Both the default holder and the View renderer can lose the
        // window immediately. Managed textures retain asynchronous retirement.
        if (factory instanceof VideoOutput.Borrowed) {
            owner.detachSurface(previous);
            return;
        }
        Retirement existing = retiring.get(previous);
        Retirement pending = existing == null ? new Retirement(owner) : existing;
        if (existing == null) retiring.put(previous, pending);
        pending.outstanding++;
        owner.detachSurface(previous, () -> {
            if (--pending.outstanding != 0) return;
            retiring.remove(previous);
            if (pending.release != null) pending.release.run();
            else if (waiting == previous && surface == previous) attach();
        });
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
