package com.shuyu.gsyvideoplayer.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.shuyu.gsyvideoplayer.core.PlaybackController;

import java.util.ArrayList;
import java.util.Arrays;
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
    private static final Timeline EMPTY = new Timeline(Collections.emptyList());
    // NativePlaybackEngine refreshes its nonblocking media position every 200 ms.
    private static final int SAMPLE_INTERVAL_MS = 200;
    private static final class Line {
        final Cue cue;
        final int row;
        final CharSequence text;
        final float width;

        Line(Cue cue, int row, CharSequence text, float width) {
            this.cue = cue;
            this.row = row;
            this.text = text;
            this.width = width;
        }
    }

    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final long[] nextEntryMs = new long[MAX_ROWS];
    private final List<Line> lines = new ArrayList<>();
    private Timeline timeline = EMPTY;
    private PlaybackController controller;
    private PlaybackController.Subscription subscription;
    private boolean ready, advancing;
    private long position, anchorMs, sampleMs = -1, sampledAt, laidOutThrough = -1, selection = -1;
    private float pixelsPerMs, rate;
    private int layoutWidth, layoutRows, nextCue;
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
        laidOutThrough = -1;
        invalidate();
    }

    public void setTimeline(@Nullable Timeline value) {
        timeline = value == null ? EMPTY : value;
        laidOutThrough = -1;
        lines.clear();
        visibleCount = 0;
        invalidate();
    }

    public void setController(@Nullable PlaybackController next) {
        if (controller == next) return;
        unbind();
        controller = next;
        if (isAttachedToWindow()) bind();
    }

    private void bind() {
        PlaybackController owner = controller;
        if (owner == null || owner.isReleased()) return;
        PlaybackController.Subscription changes = owner.addObserver(state -> {
            ready = state.ready && !state.ended && state.error == null;
            boolean running = ready && state.active && !state.buffering && !state.seeking;
            if (running != advancing || selection != state.selection) {
                sampleMs = -1;
            } else if (running && rate != state.speed && sampleMs >= 0) {
                anchorMs = position;
                sampledAt = SystemClock.uptimeMillis();
            }
            advancing = running;
            rate = state.speed;
            selection = state.selection;
            invalidate();
        });
        // 17.0.0. A paused view may have no scheduled draw to clear the last
        // frame. Releasing the session is separate from its regular state events.
        PlaybackController.Subscription released = owner.onRelease(() -> {
            if (controller == owner) setController(null);
        });
        subscription = () -> { changes.close(); released.close(); };
    }

    private void unbind() {
        if (subscription != null) subscription.close();
        subscription = null;
        ready = advancing = false;
        sampleMs = laidOutThrough = -1;
        lines.clear();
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

    // 17.0.0. Interpolate at display-frame cadence for at most one decoder
    // sample. Pause, buffering, seeks and changes of speed re-anchor the clock.
    private long mediaTime() {
        long sample = Math.max(0, controller.getCurrentPosition());
        long now = SystemClock.uptimeMillis();
        if (!advancing || sample != sampleMs) {
            boolean forward = advancing && sampleMs >= 0 && sample >= sampleMs;
            sampleMs = sample;
            sampledAt = now;
            anchorMs = forward ? Math.max(position, sample) : sample;
            return anchorMs;
        }
        long cap = sample + 2L * (long) (SAMPLE_INTERVAL_MS * Math.max(rate, 1f));
        long interpolated = anchorMs + (long) (Math.min(now - sampledAt, SAMPLE_INTERVAL_MS) * rate);
        return Math.max(position, Math.min(interpolated, Math.max(anchorMs, cap)));
    }

    // 17.0.0. Admit each cue once at the right edge. All comments move at the
    // same speed, so the preceding tail only has to clear that edge plus a gap.
    private void layoutLines(int width, int rows) {
        long lookback = (long) Math.ceil((3f * width + paint.getTextSize()) / pixelsPerMs);
        if (laidOutThrough < 0 || position < laidOutThrough || position - laidOutThrough > lookback
                || width != layoutWidth || rows != layoutRows) {
            // A visible line spans at most two screens. Include the preceding
            // entry interval when rebuilding the occupied rows after a seek.
            lines.clear();
            Arrays.fill(nextEntryMs, 0);
            nextCue = timeline.first(position - lookback);
            layoutWidth = width;
            layoutRows = rows;
        }
        while (nextCue < timeline.cues.size()) {
            Cue cue = timeline.cues.get(nextCue);
            if (cue.timeMs > position) break;
            nextCue++;
            int row = 0;
            for (int i = 1; i < rows; i++) {
                if (nextEntryMs[i] < nextEntryMs[row]) row = i;
            }
            if (cue.timeMs < nextEntryMs[row]) continue;
            CharSequence text = TextUtils.ellipsize(cue.text, paint, width, TextUtils.TruncateAt.END);
            float length = paint.measureText(text, 0, text.length());
            nextEntryMs[row] = cue.timeMs + (long) Math.ceil((length + paint.getTextSize()) / pixelsPerMs);
            lines.add(new Line(cue, row, text, length));
        }
        laidOutThrough = position;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        visibleCount = 0;
        if (!ready || controller == null || controller.isReleased() || timeline.cues.isEmpty()) return;
        position = mediaTime();
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        int height = getHeight() - getPaddingTop() - getPaddingBottom();
        float rowHeight = paint.getFontSpacing() * 1.25f;
        int rows = Math.min(MAX_ROWS, (int) (height / rowHeight));
        if (rows < 1 || width < 1) return;
        layoutLines(width, rows);
        for (int i = 0; i < lines.size();) {
            Line line = lines.get(i);
            float x = width - (position - line.cue.timeMs) * pixelsPerMs;
            if (x + line.width <= 0) {
                lines.remove(i);
                continue;
            }
            i++;
            if (x >= width) continue;
            paint.setColor(line.cue.color);
            canvas.drawText(line.text, 0, line.text.length(), x + getPaddingLeft(),
                    getPaddingTop() + line.row * rowHeight - paint.ascent(), paint);
            visibleCount++;
        }
        if (advancing) postInvalidateOnAnimation();
    }
}
