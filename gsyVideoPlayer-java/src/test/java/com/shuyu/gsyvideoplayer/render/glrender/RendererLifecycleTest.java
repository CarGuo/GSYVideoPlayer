package com.shuyu.gsyvideoplayer.render.glrender;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.render.effect.InvertColorsEffect;
import com.shuyu.gsyvideoplayer.render.effect.NoEffect;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class RendererLifecycleTest {
    private final GLSurfaceView owner = new GLSurfaceView(RuntimeEnvironment.getApplication());

    private static final class Extension extends GSYVideoGLViewBaseRender {
        @Override public void releaseAll() { releaseForTransfer(); }
        @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {}
        @Override public void onSurfaceChanged(GL10 gl, int width, int height) {}
        @Override public void onDrawFrame(GL10 gl) {}
        @Override public void onFrameAvailable(SurfaceTexture texture) {}
    }

    @Test public void customMatrixIsCopiedAndSurvivesRecomputation() {
        GSYVideoGLViewBaseRender render = new Extension();
        owner.layout(0, 0, 640, 480);
        assertTrue(render.bindView(owner));
        render.setCurrentViewWidth(320);
        render.setCurrentViewHeight(120);
        render.setCurrentVideoWidth(1920);
        render.setCurrentVideoHeight(1080);
        assertEquals(320, render.getCurrentViewWidth());
        assertEquals(120, render.getCurrentViewHeight());
        assertEquals(1920, render.getCurrentVideoWidth());
        assertEquals(1080, render.getCurrentVideoHeight());
        render.initRenderSize();
        assertEquals(.5f, render.getMVPMatrix()[0], 0);
        assertEquals(.25f, render.getMVPMatrix()[5], 0);
        render.setMVPMatrix(new float[15]);
        assertFalse(render.hasCustomMVPMatrix());
        float[] copy = render.getMVPMatrix().clone();
        copy[0] = -.75f;
        render.setMVPMatrix(copy);
        copy[0] = 2;
        render.initRenderSize();
        assertTrue(render.hasCustomMVPMatrix());
        assertEquals(-.75f, render.getMVPMatrix()[0], 0);
        render.releaseAll();
        render.unbindView(owner);
    }

    @Test public void callbackBelongsToTheCurrentOutputAndIsRevokedOnTransfer() {
        GSYVideoGLViewBaseRender render = new Extension();
        GLSurfaceView next = new GLSurfaceView(owner.getContext());
        assertTrue(render.bindView(owner));
        assertFalse(render.bindView(next));
        List<String> reports = new ArrayList<>();
        render.setGSYVideoGLRenderErrorListener((source, issue, code, changed) -> {
            assertSame(render, source);
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            reports.add(issue + "/" + code + "/" + changed);
        });
        render.notifyRenderError("shader", 31, true);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList("shader/31/true"), reports);
        SurfaceTexture queue = new SurfaceTexture(0);
        Surface surface = new Surface(queue);
        try {
            render.setGSYSurfaceListener(ignored -> fail("stale surface"));
            render.sendSurfaceForPlayer(surface);
            render.notifyRenderError("stale", 32, false);
            render.releaseForTransfer();
            render.unbindView(owner);
            assertTrue(render.bindView(next));
            render.setGSYVideoGLRenderErrorListener((source, issue, code, changed) -> fail(issue));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, reports.size());
        } finally {
            render.unbindView(next);
            surface.release();
            queue.release();
        }
    }

    @Test public void unsupportedCaptureOrReleaseCompletesOneShotExactlyOnce() {
        for (GSYVideoGLViewBaseRender renderer : new GSYVideoGLViewBaseRender[]{
                new Extension(), new GSYVideoGLViewSimpleRender(), new GSYVideoGLViewMultiPassRender() }) {
            List<Bitmap> frames = new ArrayList<>();
            renderer.setGSYVideoShotListener(frames::add, true);
            renderer.takeShotPic();
            renderer.releaseNonGLResources();
            renderer.onDrawFrame(null);
            renderer.releaseNonGLResources();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Collections.singletonList(null), frames);
        }
    }

    @Test public void invalidReadbackAndProgramAreRejectedBeforeAccessingTheDriver() {
        GSYVideoGLViewBaseRender render = new Extension();
        assertNull(render.createBitmapFromGLSurface(0, 0, 0, 100, null));
        assertEquals(0, render.loadShader(GLES20.GL_FRAGMENT_SHADER, null));
        assertEquals(0, render.createProgram("", "void main(){}"));
        render.setEffect(new InvertColorsEffect());
        assertNull(render.getEffect());
        GSYVideoGLViewMultiPassRender several = new GSYVideoGLViewMultiPassRender();
        several.setEffect(new InvertColorsEffect());
        assertNull(several.getEffect());
        GSYVideoGLViewSimpleRender single = new GSYVideoGLViewSimpleRender();
        GSYVideoGLView.ShaderInterface original = single.getEffect();
        assertTrue(original instanceof NoEffect);
        single.setEffect(null);
        assertSame(original, single.getEffect());
        assertEquals(original.getShader(owner), single.getFragmentShader());
        assertTrue(single.getVertexShader().contains("uSTMatrix"));
    }

    @Test public void frameBufferCannotPublishAnEmptyTexture() {
        GLFrameBuffer buffer = new GLFrameBuffer();
        assertFalse(buffer.setup(64, 0));
        assertFalse(buffer.isReady());
        assertEquals(0, buffer.getTextureId());
        assertEquals(0, buffer.getWidth());
        assertEquals(0, buffer.getHeight());
        buffer.release();
        assertFalse(buffer.isReady());
    }
}
