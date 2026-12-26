package com.example.gsyvideoplayer.video;

import android.app.Application;
import android.content.Context;
import android.graphics.Rect;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;

import com.example.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewFrame;
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewProvider;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 16.0.0: exercise the actual nested timeline and detail controls in both layout directions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PreviewPositionTest {
    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            androidx.appcompat.R.style.Theme_AppCompat);

    private static final class Preview extends PreViewGSYVideoPlayer {
        Preview(Context context) { super(context); }
        @Override public long getDuration() { return 10000; }
        void markPlayed() { mHadPlay = true; }
    }

    private static final class Track implements GSYVideoPreviewProvider {
        final List<GSYVideoPreviewFrame> frames = Collections.singletonList(
                new GSYVideoPreviewFrame(1000, 2000, "https://example.invalid/preview.jpg"));
        long requested = -1;

        @Override public List<GSYVideoPreviewFrame> getFrames() { return frames; }
        @Override public GSYVideoPreviewFrame getPreviewFrame(long time) {
            requested = time;
            return null; // Seek into a gap so the test does not need a network or image loader.
        }
        @Override public void release() {}
    }

    private void layout(View view, int widthDp, int heightDp) {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(widthDp * density);
        int height = Math.round(heightDp * density);
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    @After public void cleanup() { GSYVideoManager.changeManager(null); }

    @Test public void previewFollowsActualThumbAndStaysAboveTheTimeline() {
        for (int direction : new int[]{View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL}) {
            Preview player = new Preview(context);
            Track track = new Track();
            player.setPreviewProvider(track);
            player.setLayoutDirection(direction);
            View controls = player.findViewById(R.id.layout_bottom);
            controls.setVisibility(View.VISIBLE);
            SeekBar bar = player.findViewById(R.id.progress);
            View preview = player.findViewById(R.id.preview_layout);
            ViewGroup host = (ViewGroup) preview.getParent();
            layout(player, 400, 240);
            assertEquals(direction, host.getLayoutDirection());
            assertEquals(View.LAYOUT_DIRECTION_LTR, bar.getLayoutDirection());
            player.onProgressChanged(bar, 50, true);
            assertEquals(-1, track.requested);
            player.onStartTrackingTouch(bar);
            for (int progress : new int[]{50, 0, 100}) {
                bar.setProgress(progress);
                player.onProgressChanged(bar, progress, true);
                layout(player, 400, 240);
                assertEquals(progress * 100L, track.requested);
                assertEquals(View.VISIBLE, preview.getVisibility());
                assertTrue(preview.getWidth() > 0 && preview.getX() >= 0);
                assertTrue(preview.getX() + preview.getWidth() <= host.getWidth());
                assertTrue(preview.getBottom() <= controls.getTop());
                Rect thumb = bar.getThumb().copyBounds();
                thumb.offset(bar.getPaddingLeft() - bar.getThumbOffset(), 0);
                host.offsetDescendantRectToMyCoords(bar, thumb);
                float half = preview.getWidth() / 2f;
                float anchor = Math.max(half, Math.min(host.getWidth() - half, thumb.exactCenterX()));
                assertEquals(anchor, preview.getX() + half, 1f);
            }
            player.onStopTrackingTouch(bar);
            assertEquals(View.GONE, preview.getVisibility());
            player.release();
        }
    }

    @Test public void changingSourceDuringDragDoesNotWriteOldProgressIntoNewTimeline() {
        Preview player = new Preview(context);
        assertTrue(player.setUp("https://example.invalid/first", false, "first"));
        player.markPlayed();
        Track track = new Track();
        player.setPreviewProvider(track);
        SeekBar bar = player.findViewById(R.id.progress);
        player.findViewById(R.id.layout_bottom).setVisibility(View.VISIBLE);
        layout(player, 400, 240);
        player.onStartTrackingTouch(bar);
        bar.setProgress(75);
        player.onProgressChanged(bar, 75, true);
        assertEquals(7500, track.requested);

        assertTrue(player.setUp("https://example.invalid/next", false, "next"));
        assertEquals(View.GONE, player.findViewById(R.id.preview_layout).getVisibility());
        bar.setProgress(0);
        player.onStopTrackingTouch(bar);
        assertEquals(0, bar.getProgress());
        player.release();
    }

    @Test public void trackActionsRemainDistinctAndReachableInShortWindows() {
        for (int direction : new int[]{View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL}) {
            ViewGroup root = (ViewGroup) LayoutInflater.from(context).inflate(
                    R.layout.activity_detail_player, new FrameLayout(context), false);
            root.setLayoutDirection(direction);
            layout(root, 320, 320);
            ViewGroup scroll = root.findViewById(R.id.post_detail_nested_scroll);
            assertTrue(scroll.getTop() >= root.findViewById(R.id.detail_player).getBottom());
            int bottom = 0;
            for (int id : new int[]{R.id.open_btn, R.id.change, R.id.show_track, R.id.pip}) {
                View action = root.findViewById(id);
                assertTrue(action.getHeight() > 0 && action.getWidth() > 0);
                assertTrue(action.getTop() >= bottom);
                bottom = action.getBottom();
                scroll.scrollTo(0, action.getTop());
                Rect bounds = new Rect();
                action.getDrawingRect(bounds);
                root.offsetDescendantRectToMyCoords(action, bounds);
                assertTrue(bounds.top >= scroll.getTop() && bounds.bottom <= scroll.getBottom());
            }
        }
    }

    @Test public void rtlFoldPanelsMirrorNavigationWhileTimeStillRunsLeftToRight() {
        for (int layoutId : new int[]{R.layout.sample_video_full_book, R.layout.sample_video_full_tabletop}) {
            ViewGroup root = (ViewGroup) LayoutInflater.from(context).inflate(
                    layoutId, new FrameLayout(context), false);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            View row = root.findViewById(R.id.layout_bottom);
            row.setVisibility(View.VISIBLE);
            layout(root, 800, 640);

            ImageView back = root.findViewById(R.id.back);
            assertEquals(root.findViewById(R.id.layout_top).getWidth(), back.getRight());
            assertTrue(back.getDrawable().isAutoMirrored());
            View progress = root.findViewById(R.id.progress);
            assertTrue(progress.getWidth() > 0);
            assertTrue(root.findViewById(R.id.current).getRight() <= progress.getLeft());
            assertTrue(progress.getRight() <= root.findViewById(R.id.total).getLeft());
            assertEquals(View.LAYOUT_DIRECTION_LTR, progress.getLayoutDirection());
            assertEquals(View.LAYOUT_DIRECTION_LTR,
                    root.findViewById(R.id.bottom_progressbar).getLayoutDirection());

            View surface = root.findViewById(R.id.surface_container);
            Rect video = new Rect();
            Rect controls = new Rect();
            surface.getDrawingRect(video);
            row.getDrawingRect(controls);
            root.offsetDescendantRectToMyCoords(surface, video);
            root.offsetDescendantRectToMyCoords(row, controls);
            assertFalse(video.isEmpty() || controls.isEmpty());
            assertFalse(Rect.intersects(video, controls));
        }
    }
}
