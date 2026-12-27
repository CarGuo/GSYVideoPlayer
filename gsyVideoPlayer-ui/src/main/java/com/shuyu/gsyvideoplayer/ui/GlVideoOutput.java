package com.shuyu.gsyvideoplayer.ui;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * 17.0.0. GLES 2.0 external-texture output for clear video. Hosts can change
 * filters on main, including while paused. Decoder frames never leave GPU memory.
 * Protected content must use a secure output supplied by the host instead.
 */
public final class GlVideoOutput implements VideoOutput {
    public enum Filter { ORIGINAL, MONO, WARM, NEGATIVE, PIXELATE, HIGH_CONTRAST }
    public interface ErrorListener { void onRenderingError(RuntimeException error); }

    private final ArrayList<Window> windows = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ErrorListener listener;
    private volatile Filter filter = Filter.ORIGINAL;
    private volatile long renderedFrames;
    private volatile Filter renderedFilter;

    public GlVideoOutput(ErrorListener listener) {
        if (listener == null) throw new IllegalArgumentException("Missing GL error handler");
        this.listener = listener;
    }

    public void setFilter(Filter next) {
        if (next == null) throw new IllegalArgumentException("Missing filter");
        filter = next;
        for (Window window : windows) window.requestRender();
    }

    public Filter getFilter() { return filter; }
    /** Last filter drawn by the rendering thread, null until the first decoded frame. */
    public Filter getRenderedFilter() { return renderedFilter; }
    public long getRenderedFrames() { return renderedFrames; }

    @Override public View create(Context context, Callback callback) {
        return new Window(context, callback);
    }

    static final class Input {
        // 17.0.0. The main thread and an in-flight GL draw can finish in either order.
        private final java.util.concurrent.atomic.AtomicInteger owners =
                new java.util.concurrent.atomic.AtomicInteger(1);
        final int generation;
        final int texture;
        final SurfaceTexture decoder;
        final Surface surface;
        final AtomicBoolean pending = new AtomicBoolean();
        final float[] matrix = new float[16];
        boolean sampled;

        Input(int texture, int generation) {
            this.generation = generation;
            this.texture = texture;
            decoder = new SurfaceTexture(texture);
            surface = new Surface(decoder);
        }

        boolean beginDraw() {
            return owners.compareAndSet(1, 2);
        }

        void retire(Callback callback) {
            callback.destroyed(surface, this::release);
        }

        void release() {
            if (owners.decrementAndGet() != 0) return;
            decoder.setOnFrameAvailableListener(null);
            surface.release();
            decoder.release();
        }
    }

    private final class Window extends GLSurfaceView implements GLSurfaceView.Renderer {
        private final Callback callback;
        private final FloatBuffer quad = ByteBuffer.allocateDirect(16 * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        // The view thread owns 'bound'. All GL handles belong to the render thread.
        private Input bound;
        private volatile int generation;
        private volatile boolean visible;
        private Input input;
        private int program, coords, transform, mode;
        private boolean failed;

        Window(Context context, Callback callback) {
            super(context);
            this.callback = callback;
            quad.put(new float[] {
                    -1,-1, 0,0,    1,-1, 1,0,
                    -1, 1, 0,1,    1, 1, 1,1,
            }).rewind();
            setEGLContextClientVersion(2);
            setRenderer(this);
            setRenderMode(RENDERMODE_WHEN_DIRTY);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            windows.add(this);
        }

        @Override protected void onDetachedFromWindow() {
            windows.remove(this);
            retire();
            super.onDetachedFromWindow();
        }

        @Override public void surfaceCreated(SurfaceHolder holder) {
            generation++;
            visible = true;
            super.surfaceCreated(holder);
        }

        @Override public void surfaceDestroyed(SurfaceHolder holder) {
            retire();
            super.surfaceDestroyed(holder);
        }

        private void retire() {
            visible = false;
            generation++;
            unbind();
            // GLSurfaceView exits without draining queueEvent. EGL destroys its own
            // context on detach. If it survives surface loss, delete the old names
            // on the next onSurfaceChanged, with that same context current.
        }

        private void unbind() {
            Input previous = bound;
            bound = null;
            if (previous != null) previous.retire(callback);
        }

        private void clearGl() {
            if (input != null) GLES20.glDeleteTextures(1, new int[]{input.texture}, 0);
            if (program != 0) GLES20.glDeleteProgram(program);
            input = null;
            program = 0;
            failed = false;
        }

        @Override public void onSurfaceCreated(GL10 ignored, EGLConfig config) {
            // EGL can recreate the context without replacing the Android window.
            // Names from the previous context are invalid in this one.
            program = 0;
            input = null;
            failed = false;
        }

        @Override public void onSurfaceChanged(GL10 ignored, int width, int height) {
            GLES20.glViewport(0, 0, width, height);
            if (input != null && input.generation != generation || failed) clearGl();
            if (input != null || !visible) return;
            final int owner = generation;
            try {
                program = link();
                coords = GLES20.glGetAttribLocation(program, "coords");
                transform = GLES20.glGetUniformLocation(program, "transform");
                mode = GLES20.glGetUniformLocation(program, "mode");
                int[] textures = new int[1];
                GLES20.glGenTextures(1, textures, 0);
                int target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
                GLES20.glBindTexture(target, textures[0]);
                GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                checkGl();
                Input created = new Input(textures[0], owner);
                input = created;
                created.decoder.setOnFrameAvailableListener(source -> {
                    if (bound == created) {
                        created.pending.set(true);
                        requestRender();
                    }
                }, main);
                main.post(() -> {
                    if (!visible || owner != generation) {
                        created.release();
                        return;
                    }
                    unbind();
                    bound = created;
                    callback.available(created.surface);
                });
            } catch (RuntimeException error) {
                report(error, owner);
            }
        }

        private void report(RuntimeException error, int owner) {
            clearGl();
            failed = true;
            main.post(() -> {
                if (!visible || owner != generation) return;
                unbind();
                listener.onRenderingError(error);
            });
        }

        @Override public void onDrawFrame(GL10 ignored) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            Input frame = input;
            int owner = generation;
            if (!visible || failed || frame == null || owner != frame.generation || !frame.beginDraw()) return;
            try {
                boolean fresh = frame.pending.getAndSet(false);
                if (fresh) {
                    frame.decoder.updateTexImage();
                    frame.decoder.getTransformMatrix(frame.matrix);
                    frame.sampled = true;
                }
                if (!frame.sampled) return;
                Filter selected = filter;
                GLES20.glUseProgram(program);
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, frame.texture);
                GLES20.glUniformMatrix4fv(transform, 1, false, frame.matrix, 0);
                GLES20.glUniform1i(mode, selected.ordinal());
                GLES20.glEnableVertexAttribArray(coords);
                GLES20.glVertexAttribPointer(coords, 4, GLES20.GL_FLOAT, false, 16, quad);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                checkGl();
                if (fresh) renderedFrames++;
                renderedFilter = selected;
            } catch (RuntimeException error) {
                report(error, owner);
            } finally {
                frame.release();
            }
        }
    }

    private static void checkGl() {
        int result = GLES20.glGetError();
        if (result != GLES20.GL_NO_ERROR) throw new IllegalStateException("GLES error " + result);
    }

    private static int compile(int type, String code) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, code);
        GLES20.glCompileShader(shader);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] != 0) return shader;
        String log = GLES20.glGetShaderInfoLog(shader);
        GLES20.glDeleteShader(shader);
        throw new IllegalStateException(log);
    }

    private static int link() {
        int vertex = compile(GLES20.GL_VERTEX_SHADER,
                "attribute vec4 coords; uniform mat4 transform; varying mediump vec2 uv;\n"
                + "void main(){ gl_Position=vec4(coords.xy,0.,1.); uv=(transform*vec4(coords.zw,0.,1.)).xy; }");
        int fragment = 0;
        try {
            fragment = compile(GLES20.GL_FRAGMENT_SHADER,
                    "#extension GL_OES_EGL_image_external : require\n"
                    + "precision mediump float; varying mediump vec2 uv; uniform samplerExternalOES video; uniform int mode;\n"
                    + "void main(){ vec2 p=uv; if(mode==4) p=(floor(p*64.)+.5)/64.;"
                    + "vec3 rgb=texture2D(video,p).rgb;"
                    + "if(mode==1) rgb=vec3(dot(rgb,vec3(.299,.587,.114)));"
                    + "else if(mode==2) rgb*=vec3(1.16,1.02,.76);"
                    + "else if(mode==3) rgb=1.-rgb;"
                    + "else if(mode==5) rgb=(rgb-.5)*1.65+.5;"
                    + "gl_FragColor=vec4(clamp(rgb,0.,1.),1.); }");
            int handle = GLES20.glCreateProgram();
            GLES20.glAttachShader(handle, vertex);
            GLES20.glAttachShader(handle, fragment);
            GLES20.glLinkProgram(handle);
            int[] ok = new int[1];
            GLES20.glGetProgramiv(handle, GLES20.GL_LINK_STATUS, ok, 0);
            if (ok[0] != 0) return handle;
            String log = GLES20.glGetProgramInfoLog(handle);
            GLES20.glDeleteProgram(handle);
            throw new IllegalStateException(log);
        } finally {
            GLES20.glDeleteShader(vertex);
            if (fragment != 0) GLES20.glDeleteShader(fragment);
        }
    }
}
