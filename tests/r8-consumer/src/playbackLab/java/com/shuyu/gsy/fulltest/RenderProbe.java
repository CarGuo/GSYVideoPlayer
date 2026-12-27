package com.shuyu.gsy.fulltest;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.placeholder.EGLSurfaceTexture;
import com.shuyu.gsyvideoplayer.placeholder.PlaceholderSurface;
import com.shuyu.gsyvideoplayer.render.effect.*;
import com.shuyu.gsyvideoplayer.render.glrender.*;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** 17.0.0. Run waits and readback verification off the Activity's UI thread. */
final class RenderProbe implements Runnable {
    private static final int SIZE = 96, INPUT = 0xffd04020;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicReference<String> glError = new AtomicReference<>();
    private final FrameLayout container;
    private final android.content.Context context;
    private final int runId;
    volatile String status = "RUNNING";

    RenderProbe(FrameLayout container, int runId) {
        this.container = container;
        this.runId = runId;
        context = container.getContext();
    }

    @androidx.annotation.WorkerThread
    @Override public void run() {
        // 17.0.0. Shell-initiated runs on MIUI must be distinguishable from earlier launches.
        String marker = "run=" + runId + " ";
        Log.i("GSYRenderLab", marker + "START");
        try {
            testEgl();
            testSingle();
            testMultiple();
            check(glError.get() == null, glError.get());
            status = "PASS EGL framebuffer shaders readback filters multipass";
            LabResults.terminal(context, "GL", runId, true);
            Log.i("GSYRenderLab", marker + status);
        } catch (Exception | AssertionError error) {
            status = "FAIL " + status + " " + error;
            LabResults.terminal(context, "GL", runId, false);
            Log.e("GSYRenderLab", marker + status, error);
        }
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static <T> T call(Handler target, Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        check(target.post(task), "owner stopped");
        return task.get(8, TimeUnit.SECONDS);
    }

    private static void draw(Surface surface) {
        Canvas canvas = surface.lockCanvas(null);
        try { canvas.drawColor(INPUT); }
        finally { surface.unlockCanvasAndPost(canvas); }
    }

    private void testEgl() throws Exception {
        status = "RUNNING EGL";
        PlaceholderSurface sync = PlaceholderSurface.newInstanceV17(context, false);
        try { check(!sync.secure && sync.isValid(), "placeholder invalid"); }
        finally { sync.release(); }
        sync.release();
        check(!sync.isValid(), "placeholder leaked");
        CountDownLatch ready = new CountDownLatch(1);
        AtomicReference<PlaceholderSurface> slot = new AtomicReference<>();
        PlaceholderSurface.createAsync(main, result -> {
            slot.set(result);
            ready.countDown();
        });
        check(ready.await(4, TimeUnit.SECONDS) && slot.get() != null, "async placeholder failed");
        try { check(slot.get().isValid(), "async placeholder invalid"); }
        finally { slot.get().release(); }

        HandlerThread thread = new HandlerThread("GSYLabEGL");
        thread.start();
        Handler owner = new Handler(thread.getLooper());
        CountDownLatch frames = new CountDownLatch(1);
        EGLSurfaceTexture texture = new EGLSurfaceTexture(owner, () -> {
            if (Looper.myLooper() == owner.getLooper()) frames.countDown();
        });
        try {
            Surface input = call(owner, () -> {
                texture.init(EGLSurfaceTexture.SECURE_MODE_NONE);
                texture.getSurfaceTexture().setDefaultBufferSize(SIZE, SIZE);
                return new Surface(texture.getSurfaceTexture());
            });
            try {
                draw(input);
                check(frames.await(4, TimeUnit.SECONDS), "no EGL frame on owner thread");
                call(owner, () -> { testFramebuffer(); return null; });
            } finally {
                input.release();
            }
        } finally {
            owner.post(texture::release);
            thread.quitSafely();
            thread.join(3000);
            check(!thread.isAlive(), "EGL thread leaked");
        }
    }

    private static void testFramebuffer() {
        GLFrameBuffer buffer = new GLFrameBuffer();
        try {
            check(!buffer.setup(0, 4) && !buffer.isReady(), "invalid FBO accepted");
            check(buffer.setup(32, 24) && buffer.isReady(), "FBO allocation failed");
            int id = buffer.getTextureId();
            check(id > 0 && buffer.setup(32, 24) && buffer.getTextureId() == id, "FBO replaced");
            check(buffer.getWidth() == 32 && buffer.getHeight() == 24, "FBO size");
            buffer.bind();
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
                    == GLES20.GL_FRAMEBUFFER_COMPLETE, "incomplete FBO");
            int[] viewport = new int[4];
            GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, viewport, 0);
            check(viewport[2] == 32 && viewport[3] == 24, "viewport");
            buffer.bindTexture(GLES20.GL_TEXTURE1);
            GLES20.glGetIntegerv(GLES20.GL_TEXTURE_BINDING_2D, viewport, 0);
            check(viewport[0] == id, "wrong sampler");
            check(buffer.setup(16, 12) && buffer.getWidth() == 16, "FBO resize");
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR, "FBO GL error");
        } finally {
            buffer.release();
        }
        check(!buffer.isReady() && buffer.getTextureId() == 0, "FBO leaked");
    }

    private GSYVideoGLView attach(GSYVideoGLViewBaseRender renderer, CountDownLatch frame) throws Exception {
        CountDownLatch available = new CountDownLatch(1);
        AtomicReference<Surface> queue = new AtomicReference<>();
        GSYVideoGLView target = call(main, () -> {
            GSYVideoGLView view = new GSYVideoGLView(context, null);
            view.setGLRenderer(renderer);
            view.setVideoParamsListener(new com.shuyu.gsyvideoplayer.utils.MeasureHelper.MeasureFormVideoParamsListener() {
                @Override public int getCurrentVideoWidth() { return SIZE; }
                @Override public int getCurrentVideoHeight() { return SIZE; }
                @Override public int getVideoSarNum() { return 1; }
                @Override public int getVideoSarDen() { return 1; }
            });
            view.setIGSYSurfaceListener(new IGSYSurfaceListener() {
                @Override public void onSurfaceAvailable(Surface surface) {
                    queue.set(surface);
                    available.countDown();
                }
                @Override public void onSurfaceSizeChanged(Surface surface, int width, int height) {}
                @Override public boolean onSurfaceDestroyed(Surface surface) { return true; }
                @Override public void onSurfaceUpdated(Surface surface) {}
            });
            view.setGSYVideoGLRenderErrorListener((source, message, code, changed) ->
                    glError.compareAndSet(null, message));
            view.initRender();
            container.addView(view, new FrameLayout.LayoutParams(SIZE, SIZE));
            return view;
        });
        check(available.await(5, TimeUnit.SECONDS) && queue.get().isValid(), "no input surface");
        draw(queue.get());
        check(frame.await(5, TimeUnit.SECONDS), "OES frame never acquired");
        return target;
    }

    private void detach(GSYVideoGLView view) throws Exception {
        CountDownLatch released = new CountDownLatch(1);
        call(main, () -> {
            view.releaseRenderAll();
            view.queueEvent(released::countDown);
            return null;
        });
        check(released.await(5, TimeUnit.SECONDS), "GL worker stalled");
        call(main, () -> {
            check(!view.getRenderer().ownsView(view), "GL owner leaked");
            container.removeView(view);
            return null;
        });
    }

    private int pixel(GSYVideoGLView view, boolean direct) throws Exception {
        AtomicReference<Bitmap> result = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        call(main, () -> {
            com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener cb = bitmap -> {
                result.set(bitmap);
                done.countDown();
            };
            if (direct) {
                view.setGSYVideoShotListener(cb, true);
                view.takeShotPic();
            } else view.taskShotPic(cb, true);
            return null;
        });
        check(done.await(5, TimeUnit.SECONDS) && result.get() != null, "no captured frame");
        Bitmap bitmap = result.get();
        try {
            check(glError.get() == null, glError.get());
            check(bitmap.getWidth() == SIZE && bitmap.getHeight() == SIZE, "readback size");
            return bitmap.getPixel(SIZE / 2, SIZE / 2);
        } finally { bitmap.recycle(); }
    }

    private static void color(int expected, int actual) {
        check(Math.abs(Color.red(actual) - Color.red(expected)) <= 6
                && Math.abs(Color.green(actual) - Color.green(expected)) <= 6
                && Math.abs(Color.blue(actual) - Color.blue(expected)) <= 6,
                "pixel expected " + Integer.toHexString(expected) + ", got " + Integer.toHexString(actual));
    }

    private static final class Single extends GSYVideoGLViewSimpleRender {
        final CountDownLatch frame = new CountDownLatch(1);
        @Override public synchronized void onFrameAvailable(SurfaceTexture texture) {
            super.onFrameAvailable(texture);
            frame.countDown();
        }
        void verifyShaders(GSYVideoGLView target) {
            check(getProgram() != 0 && getMaPositionHandle() >= 0 && getMaTextureHandle() >= 0
                    && getMuMVPMatrixHandle() >= 0 && getMuSTMatrixHandle() >= 0
                    && getSTMatrix().length == 16 && GLES20.glIsTexture(getTextureID()[0]), "shader bindings");
            GSYVideoGLView.ShaderInterface[] shaders = {
                    new AutoFixEffect(.5f), new BarrelBlurEffect(5), new BeautyEffect(.3f, .2f),
                    new BlackAndWhiteEffect(), new BrightnessEffect(.4f), new ContrastEffect(.7f),
                    new CrossProcessEffect(), new CrtEffect(.5f), new DocumentaryEffect(),
                    new DuotoneEffect(Color.BLACK, Color.CYAN), new FillLightEffect(.3f),
                    new GammaEffect(.5f), new GaussianBlurEffect(1.25f), new GlitchEffect(.5f),
                    new GrainEffect(.5f), new GreyScaleEffect(), new HueEffect(30),
                    new InvertColorsEffect(), new LamoishEffect(), new LookupEffect("lab-lut.png"),
                    new NoEffect(), new OldTvSignalEffect(.3f), new OverlayEffect(),
                    new PosterizeEffect(), new SampleBlurEffect(), new SaturationEffect(.6f),
                    new SepiaEffect(), new SharpnessEffect(.2f), new TemperatureEffect(.7f),
                    new TintEffect(Color.RED), new VignetteEffect(.5f)
            };
            for (int i = 0; i < shaders.length; ++i) {
                int program = createProgram(getVertexShader(), shaders[i].getShader(target));
                check(program != 0, "shader link index " + i);
                GLES20.glDeleteProgram(program);
            }
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR, "shader GL error");
        }
    }

    private void testSingle() throws Exception {
        status = "RUNNING single";
        Single renderer = new Single();
        GSYVideoGLView view = attach(renderer, renderer.frame);
        try {
            color(INPUT, pixel(view, true));
            FutureTask<Void> shaders = new FutureTask<>(() -> { renderer.verifyShaders(view); return null; });
            call(main, () -> { view.queueEvent(shaders); return null; });
            shaders.get(15, TimeUnit.SECONDS);
            call(main, () -> { view.setGLEffectFilter(new InvertColorsEffect()); return null; });
            color(0xff2fbfdf, pixel(view, false));
            call(main, () -> { view.setGLEffectFilter(new LookupEffect("lab-lut.png")); return null; });
            color(0xff1ab35c, pixel(view, false));
            call(main, () -> { view.setGLEffectFilter(new GreyScaleEffect()); return null; });
            color(0xff676767, pixel(view, false));
        } finally { detach(view); }
        check(renderer.getProgram() == 0 && renderer.getTextureID()[0] == 0, "program leaked");
    }

    private void testMultiple() throws Exception {
        status = "RUNNING multiple";
        CountDownLatch frame = new CountDownLatch(1);
        GSYVideoGLViewMultiPassRender renderer = new GSYVideoGLViewMultiPassRender() {
            @Override public synchronized void onFrameAvailable(SurfaceTexture texture) {
                super.onFrameAvailable(texture);
                frame.countDown();
            }
        };
        GSYVideoGLView view = attach(renderer, frame);
        try {
            renderer.setMultiPassEffect(new GaussianBlurMultiPassEffect(1.5f));
            color(INPUT, pixel(view, false));
            renderer.setMultiPassEffect(new IterativeBlurPyramidEffect(3));
            color(INPUT, pixel(view, false));
            renderer.setMultiPassEffect(new BloomEffect(3, .1f, .05f, .7f));
            int bright = pixel(view, false);
            check(Color.green(bright) > Color.green(INPUT) + 8
                    && Color.red(bright) > Color.red(INPUT), "no bloom composite");
            renderer.setMultiPassEffect(null);
            color(INPUT, pixel(view, false));
        } finally { detach(view); }
    }
}
