package com.shuyu.gsyvideoplayer.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.shuyu.gsyvideoplayer.core.PlaybackController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 17.0.0. Timed comments over a shared playback session. Times are media positions
 * in milliseconds. Only visible cues are drawn, including after a backward seek.
 * Prepare the sorted Timeline off the UI thread for large comment files.
 */
public final class DanmakuView extends View {
    public static final class Cue {
        public final long timeMs;
        public final String text;
        public final int color;

        public Cue(long timeMs, String text, int color) {
            if (timeMs < 0 || TextUtils.isEmpty(text)) throw new IllegalArgumentException("Invalid cue");
            this.timeMs = timeMs;
            this.text = text;
            this.color = color;
        }
    }

    public static final class Timeline {
        private final List<Cue> cues;

        public Timeline(List<Cue> source) {
            cues = new ArrayList<>(source);
            Collections.sort(cues, (a, b) -> Long.compare(a.timeMs, b.timeMs));
        }

        int first(long timeMs) {
            int lo = 0, hi = cues.size();
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (cues.get(mid).timeMs < timeMs) lo = mid + 1;
                else hi = mid;
            }
            return lo;
        }
    }

    private static final int MAX_ROWS = 8;
    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final float[] right = new float[MAX_ROWS];
    private Timeline timeline = new Timeline(Collections.emptyList());
    private PlaybackController controller;
    private PlaybackController.Subscription subscription;
    private boolean ready, advancing;
    private long position;
    private float pixelsPerMs;
    private int visibleCount;

    public DanmakuView(Context context) { this(context, null); }

    public DanmakuView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        paint.setTextSize(17f * getResources().getDisplayMetrics().scaledDensity);
        paint.setShadowLayer(2 * density, 0, density, Color.BLACK);
        setScrollSpeed(84f);
    }

    public void setScrollSpeed(float dpPerSecond) {
        if (!(dpPerSecond > 0) || Float.isInfinite(dpPerSecond)) throw new IllegalArgumentException("Invalid speed");
        pixelsPerMs = dpPerSecond * getResources().getDisplayMetrics().density / 1000f;
        invalidate();
    }

    public void setTimeline(Timeline value) {
        timeline = value;
        invalidate();
    }

    public void setController(@Nullable PlaybackController next) {
        if (controller == next) return;
        unbind();
        controller = next;
        if (isAttachedToWindow()) bind();
    }

    private void bind() {
        if (controller == null || controller.isReleased()) return;
        subscription = controller.addObserver(state -> {
            ready = state.ready && !state.ended && state.error == null;
            advancing = state.active && !state.buffering && !state.seeking;
            invalidate();
        });
    }

    private void unbind() {
        if (subscription != null) subscription.close();
        subscription = null;
        ready = advancing = false;
        visibleCount = 0;
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        bind();
    }

    @Override protected void onDetachedFromWindow() {
        unbind();
        super.onDetachedFromWindow();
    }

    public int getVisibleCueCount() { return visibleCount; }
    public long getRenderedPositionMs() { return position; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        visibleCount = 0;
        if (!ready || controller == null || controller.isReleased() || timeline.cues.isEmpty()) return;
        // Use the decoder clock. Pausing, rebuffering, playback rate and seeking therefore
        // affect the video and comments together, without restarting a wall-clock animator.
        position = Math.max(0, controller.getCurrentPosition());
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        int height = getHeight() - getPaddingTop() - getPaddingBottom();
        float rowHeight = paint.getFontSpacing() * 1.25f;
        int rows = Math.min(MAX_ROWS, (int) (height / rowHeight));
        if (rows < 1 || width < 1) return;
        for (int i = 0; i < rows; i++) right[i] = Float.NEGATIVE_INFINITY;
        // Equal speed and a one-screen text limit bound the visible interval.
        int first = timeline.first(position - (long) Math.ceil(2f * width / pixelsPerMs));
        for (int i = first; i < timeline.cues.size(); i++) {
            Cue cue = timeline.cues.get(i);
            if (cue.timeMs > position) break;
            float x = width - (position - cue.timeMs) * pixelsPerMs;
            int row = i % rows;
            if (x < right[row]) continue;
            CharSequence text = TextUtils.ellipsize(cue.text, paint, width, TextUtils.TruncateAt.END);
            float end = x + paint.measureText(text, 0, text.length());
            if (end <= 0 || x >= width) continue;
            right[row] = end + paint.getTextSize();
            paint.setColor(cue.color);
            canvas.drawText(text, 0, text.length(), x + getPaddingLeft(),
                    getPaddingTop() + row * rowHeight - paint.ascent(), paint);
            visibleCount++;
        }
        if (advancing) postInvalidateOnAnimation();
    }
}
