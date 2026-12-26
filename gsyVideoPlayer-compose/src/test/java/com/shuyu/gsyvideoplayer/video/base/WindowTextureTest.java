package com.shuyu.gsyvideoplayer.video.base;

import android.graphics.SurfaceTexture;
import android.view.Surface;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class WindowTextureTest {
    private static final class Render extends GSYTextureRenderView {
        int binds, covers, notifications;
        @Override public void onSurfaceAvailable(Surface surface) {
            notifications++;
            super.onSurfaceAvailable(surface);
        }
        Render() { super(RuntimeEnvironment.getApplication()); }
        @Override protected void showPauseCover() { covers++; }
        @Override protected void releasePauseCover() {}
        @Override protected void setSmallVideoTextureView() {}
        @Override protected void setDisplay(Surface surface) { if (surface != null) binds++; }
        @Override protected void releaseSurface(Surface surface) {}
        @Override public int getCurrentVideoWidth() { return 320; }
        @Override public int getCurrentVideoHeight() { return 180; }
        @Override public int getVideoSarNum() { return 1; }
        @Override public int getVideoSarDen() { return 1; }
    }

    @Test public void onlyExplicitTextureMoveCanKeepProducerOnce() {
        Render render = new Render();
        SurfaceTexture queue = new SurfaceTexture(0);
        Surface surface = new Surface(queue);
        try {
            render.receiveWindowTexture(surface);
            render.pauseLogic(surface, true);
            assertEquals(1, render.covers);
            assertEquals(0, render.binds);
            render.pauseLogic(surface, true);
            assertEquals(1, render.binds);
            // A holder can swap the native queue without replacing its Java Surface.
            render.pauseLogic(surface, false);
            render.pauseLogic(surface, false);
            assertEquals(3, render.binds);
            render.receiveWindowTexture(surface);
            render.onSurfaceDestroyed(surface);
            render.pauseLogic(surface, true);
            assertEquals(4, render.binds);
        } finally {
            surface.release();
            queue.release();
        }
    }

    @Test public void initialVideoSurfaceBindsBeforeLayoutAndOnlyOnce() {
        Render render = new Render();
        render.mTextureViewContainer = new android.widget.FrameLayout(render.getContext());
        render.addTextureView();
        try {
            render.bindInitialVideoTexture();
            Surface output = render.mSurface;
            assertNotNull(output);
            assertTrue(output.isValid());
            assertEquals(1, render.binds);
            assertEquals(0, render.covers);
            assertEquals(0, render.notifications);
            render.bindInitialVideoTexture();
            render.mTextureView.getShowView().layout(0, 0, 160, 90);
            assertEquals(1, render.binds);
            assertEquals(1, render.covers);
            assertSame(output, render.mSurface);
            assertEquals(1, render.notifications);
        } finally {
            render.releaseRenderView();
        }
    }

    @Test public void movingBeforeLayoutCancelsTheOldDisplayCallback() {
        Render old = new Render(), next = new Render();
        old.mTextureViewContainer = new android.widget.FrameLayout(old.getContext());
        old.addTextureView();
        try {
            old.bindInitialVideoTexture();
            Surface output = old.mSurface;
            assertNotNull(output);
            old.transferBoundTextureTo(next);
            old.mTextureView.getShowView().layout(0, 0, 160, 90);
            assertNull(old.mSurface);
            assertEquals(0, old.covers);
            assertEquals(0, old.notifications);
            assertEquals(1, old.binds);
            next.pauseLogic(output, true);
            assertSame(output, next.mSurface);
            assertEquals(0, next.binds);
        } finally {
            old.releaseRenderView();
        }
    }

    @Test public void releasedOutputNeverPublishesAvailabilityOnLateLayout() {
        Render render = new Render();
        render.mTextureViewContainer = new android.widget.FrameLayout(render.getContext());
        render.addTextureView();
        render.bindInitialVideoTexture();
        android.view.View old = render.mTextureView.getShowView();
        assertNotNull(render.mSurface);
        render.releaseRenderView();
        old.layout(0, 0, 160, 90);
        assertNull(render.mSurface);
        assertEquals(0, render.notifications);
        assertEquals(1, render.binds);
    }
}
