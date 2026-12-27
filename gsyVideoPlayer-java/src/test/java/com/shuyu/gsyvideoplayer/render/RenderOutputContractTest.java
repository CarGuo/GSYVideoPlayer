package com.shuyu.gsyvideoplayer.render;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;
import android.view.View;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotSaveListener;
import com.shuyu.gsyvideoplayer.placeholder.PlaceholderSurface;
import com.shuyu.gsyvideoplayer.render.effect.InvertColorsEffect;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewSimpleRender;
import com.shuyu.gsyvideoplayer.render.view.GSYSurfaceView;
import com.shuyu.gsyvideoplayer.render.view.GSYTextureView;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.render.view.IGSYRenderView;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.utils.MeasureHelper;

import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Exercise the 15/16 output interfaces, including callbacks during window teardown. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class RenderOutputContractTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final FrameLayout container = new FrameLayout(context);
    private final List<String> events = new ArrayList<>();
    private Surface active;
    private boolean retain;
    private int previousAspect;

    private final MeasureHelper.MeasureFormVideoParamsListener params =
            new MeasureHelper.MeasureFormVideoParamsListener() {
                @Override public int getCurrentVideoWidth() { return 720; }
                @Override public int getCurrentVideoHeight() { return 576; }
                @Override public int getVideoSarNum() { return 16; }
                @Override public int getVideoSarDen() { return 15; }
            };
    private final IGSYSurfaceListener callbacks = new IGSYSurfaceListener() {
        @Override public void onSurfaceAvailable(Surface surface) {
            assertNull(active);
            active = surface;
            events.add("available");
        }
        @Override public void onSurfaceSizeChanged(Surface surface, int w, int h) {
            assertSame(active, surface);
            events.add(w + "x" + h);
        }
        @Override public boolean onSurfaceDestroyed(Surface surface) {
            assertSame(active, surface);
            events.add("destroy");
            active = null;
            return true;
        }
        @Override public void onSurfaceUpdated(Surface surface) {
            assertSame(active, surface);
            events.add("update");
        }
    };

    @Before public void setUp() {
        retain = GSYVideoType.isMediaCodecTexture();
        previousAspect = GSYVideoType.getShowType();
        GSYVideoType.disableMediaCodecTexture();
        GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_DEFAULT);
    }

    @After public void restore() {
        if (retain) GSYVideoType.enableMediaCodecTexture();
        GSYVideoType.setShowType(previousAspect);
    }

    private void measure(IGSYRenderView output) {
        output.setVideoParamsListener(params);
        View child = output.getRenderView();
        int max = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.AT_MOST);
        child.measure(max, max);
        assertEquals(320, child.getMeasuredWidth());
        assertEquals(240, child.getMeasuredHeight());
        child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
        assertEquals(320, output.getSizeW());
        assertEquals(240, output.getSizeH());
    }

    @Test public void proxyPreservesLayoutTransformsAndHolderOwnership() {
        container.addView(new View(context));
        GSYRenderView output = new GSYRenderView(GSYVideoType.SURFACE);
        output.addView(context, container, 90, callbacks, params, null, null, null, 0);
        GSYSurfaceView view = (GSYSurfaceView) output.getShowView();
        assertEquals(1, container.getChildCount());
        assertSame(view, container.getChildAt(0));
        assertSame(callbacks, view.getIGSYSurfaceListener());
        assertEquals(90, output.getRotation(), 0);
        output.setRotation(0);
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(320, 240);
        output.setLayoutParams(bounds);
        assertSame(bounds, output.getLayoutParams());
        measure(view);
        assertEquals(320, output.getWidth());
        assertEquals(240, output.getHeight());
        assertEquals(Bitmap.Config.RGB_565, output.initCover().getConfig());
        assertEquals(Bitmap.Config.ARGB_8888, output.initCoverHigh().getConfig());
        // Robolectric's default holder has no buffer queue. Supply a holder-owned Surface.
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface owned = new Surface(texture);
        android.view.SurfaceHolder holder = new org.robolectric.shadows.ShadowSurfaceView.FakeSurfaceHolder() {
            @Override public Surface getSurface() { return owned; }
        };
        view.surfaceCreated(holder);
        assertSame(owned, active);
        view.surfaceChanged(holder, PixelFormat.RGBA_8888, 320, 240);
        view.surfaceRedrawNeeded(holder);
        output.invalidate();
        output.onPause();
        output.onResume();
        output.releaseAll();
        view.surfaceDestroyed(holder);
        assertNull(view.getIGSYSurfaceListener());
        assertEquals(Arrays.asList("available", "320x240", "destroy"), events);
        assertTrue(owned.isValid());
        owned.release();
        texture.release();
    }

    @Test public void textureEventsCannotReenterFromThePreviousQueue() {
        GSYRenderView output = new GSYRenderView(GSYVideoType.TEXTURE);
        output.addView(context, container, 0, callbacks, params, null, null, null, 0);
        GSYTextureView view = (GSYTextureView) output.getShowView();
        measure(view);
        Matrix mirror = new Matrix();
        mirror.setScale(-1f, 1f, 160f, 120f);
        output.setTransform(mirror);
        assertEquals(mirror, view.getTransform(null));
        SurfaceTexture queue = new SurfaceTexture(0);
        SurfaceTexture other = new SurfaceTexture(0);
        try {
            view.onSurfaceTextureAvailable(queue, 320, 240);
            view.onSurfaceTextureAvailable(queue, 320, 240);
            view.onSurfaceTextureUpdated(other);
            view.onSurfaceTextureUpdated(queue);
            view.onSurfaceTextureSizeChanged(queue, 640, 480);
            output.onPause();
            output.onResume();
            assertTrue(view.onSurfaceTextureDestroyed(queue));
            view.onSurfaceTextureUpdated(queue);
            view.onSurfaceTextureSizeChanged(queue, 800, 600);
            output.releaseAll();
            assertNull(view.getIGSYSurfaceListener());
            assertEquals(Arrays.asList("available", "update", "640x480", "destroy"), events);
        } finally {
            queue.release();
            other.release();
        }
    }

    @Test public void detachedCapturesResolveExactlyOnceAndKeepTheCallersPath() {
        File file = new File(context.getCacheDir(), "render-not-attached.jpeg");
        for (int type : new int[] { GSYVideoType.TEXTURE, GSYVideoType.SURFACE }) {
            GSYRenderView output = new GSYRenderView(type);
            output.addView(context, container, 0, callbacks, params, null, null, null, 0);
            output.releaseAll();
            List<Bitmap> shots = new ArrayList<>();
            List<File> saves = new ArrayList<>();
            GSYVideoShotSaveListener save = (success, result) -> {
                assertFalse(success);
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                saves.add(result);
            };
            output.taskShotPic(shots::add);
            output.taskShotPic(shots::add, true);
            output.saveFrame(file, save);
            output.saveFrame(file, true, save);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Arrays.asList(null, null), shots);
            assertEquals(Arrays.asList(file, file), saves);
            assertFalse(file.exists());
        }
    }

    @Test public void renderingOptionsAreScopedToOutputsThatSupportThem() {
        for (IGSYRenderView output : new IGSYRenderView[] {
                new GSYSurfaceView(context, null), new GSYTextureView(context, null) }) {
            output.setIGSYSurfaceListener(callbacks);
            measure(output);
            GSYVideoGLViewSimpleRender renderer = new GSYVideoGLViewSimpleRender();
            output.setGLRenderer(renderer);
            output.setGLMVPMatrix(new float[16]);
            output.setRenderMode(GSYVideoGLView.MODE_RENDER_SIZE);
            output.setGLEffectFilter(new InvertColorsEffect());
            output.setRenderTransform(new Matrix());
            assertFalse(renderer.hasCustomMVPMatrix());
            assertSame(callbacks, output.getIGSYSurfaceListener());
            assertEquals(320, output.getSizeW());
            assertEquals(240, output.getSizeH());
            output.releaseRenderAll();
        }
    }

    @Test public void glConfigurationAndUnavailableCaptureAreSafeBeforeAttachment() {
        GSYVideoGLView view = new GSYVideoGLView(context, null);
        GSYVideoGLViewSimpleRender renderer = new GSYVideoGLViewSimpleRender();
        GSYRenderView proxy = new GSYRenderView(GSYVideoType.GLSURFACE);
        proxy.mShowView = view;
        proxy.setGLRenderer(renderer);
        float[] mvp = new float[16];
        android.opengl.Matrix.setIdentityM(mvp, 0);
        mvp[0] = -1f;
        proxy.setMatrixGL(mvp);
        Matrix textureOnly = new Matrix();
        textureOnly.setScale(.5f, .5f);
        proxy.setTransform(textureOnly);
        assertArrayEquals(mvp, renderer.getMVPMatrix(), 0f);
        view.setIGSYSurfaceListener(callbacks);
        view.setGLEffectFilter(new InvertColorsEffect());
        assertSame(callbacks, view.getIGSYSurfaceListener());
        assertSame(renderer, view.getRenderer());
        assertSame(view.getEffect(), renderer.getEffect());
        measure(view);
        assertNull(view.initCover());
        assertNull(view.initCoverHigh());
        List<Bitmap> frames = new ArrayList<>();
        List<Boolean> saved = new ArrayList<>();
        view.taskShotPic(frames::add, true);
        view.saveFrame(new File(context.getCacheDir(), "no-gl-queue.png"), false,
                (success, file) -> saved.add(success));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList((Bitmap) null), frames);
        assertEquals(Arrays.asList(false), saved);
        view.onRenderPause();
        view.onRenderResume();
        view.releaseRenderAll();
        assertFalse(renderer.ownsView(view));
    }

    @Test public void securePlaceholderRequestNeverDowngradesToAnUnprotectedOutput() {
        assertFalse(PlaceholderSurface.isSecureSupported(context));
        assertThrows(IllegalStateException.class, () -> PlaceholderSurface.newInstanceV17(context, true));
    }

    @Test public void proxyCanBeReadBeforeAnOutputHasBeenSelected() {
        GSYRenderView proxy = new GSYRenderView();
        assertEquals(0, proxy.getRotation(), 0);
        assertNull(proxy.getLayoutParams());
        assertNull(proxy.getShowView());
    }
}
