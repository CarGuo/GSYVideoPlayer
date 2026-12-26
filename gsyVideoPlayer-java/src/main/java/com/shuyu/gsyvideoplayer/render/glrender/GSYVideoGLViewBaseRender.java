package com.shuyu.gsyvideoplayer.render.glrender;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.opengl.GLException;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.render.view.listener.GSYVideoGLRenderErrorListener;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.render.view.FrameCapture;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;
import com.shuyu.gsyvideoplayer.render.view.listener.GLSurfaceListener;
import com.shuyu.gsyvideoplayer.utils.Debuger;

import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicLong;

import javax.microedition.khronos.opengles.GL10;


/**
 *
 */
@SuppressLint("ViewConstructor")
public abstract class GSYVideoGLViewBaseRender implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    //是否需要高清截图
    protected boolean mHighShot = false;

    protected GLSurfaceListener mGSYSurfaceListener;

    protected volatile GLSurfaceView mSurfaceView;
    private final AtomicLong bindingId = new AtomicLong();

    protected float[] mMVPMatrix = new float[16];

    protected float[] mSTMatrix = new float[16];

    protected boolean mCustomMVPMatrix = false;

    protected int mCurrentViewWidth = 0;

    protected int mCurrentViewHeight = 0;

    protected int mCurrentVideoWidth = 0;

    protected int mCurrentVideoHeight = 0;

    protected boolean mChangeProgram = false;

    protected boolean mChangeProgramSupportError = false;

    protected GSYVideoGLRenderErrorListener mGSYVideoGLRenderErrorListener;

    protected volatile GSYVideoShotListener mGSYVideoShotListener;

    protected Handler mHandler = new Handler(Looper.getMainLooper());

    protected volatile boolean mReleased = false;

    public abstract void releaseAll();

    public void setSurfaceView(GLSurfaceView surfaceView) {
        this.mSurfaceView = surfaceView;
        bindingId.incrementAndGet();
    }

    public boolean ownsView(GLSurfaceView view) {
        return mSurfaceView == view;
    }

    /** Post-15.0.0 / R03: a custom renderer has a single GL thread and context at a time. */
    public synchronized boolean bindView(GLSurfaceView view) {
        if (mSurfaceView != null && mSurfaceView != view) return false;
        setSurfaceView(view);
        return true;
    }

    public synchronized void unbindView(GLSurfaceView view) {
        if (mSurfaceView != view) return;
        markReleaseRequested();
        mSurfaceView = null;
        mGSYSurfaceListener = null;
        mGSYVideoGLRenderErrorListener = null;
    }

    /** Post-15.0.0 / R02: output migration must preserve extension-owned input assets. */
    public void releaseForTransfer() {
        releaseVideoInput();
    }

    public void releaseVideoInput() {
        mReleased = true;
        notifyShotBitmap(null);
    }

    public void sendSurfaceForPlayer(final Surface surface) {
        final long id = bindingId.incrementAndGet();
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!mReleased && id == bindingId.get() && mGSYSurfaceListener != null) {
                    mGSYSurfaceListener.onSurfaceAvailable(surface);
                }
            }
        });
    }

    public void markReleaseRequested() {
        bindingId.incrementAndGet();
        mReleased = true;
    }

    public void releaseNonGLResources() {
        mReleased = true;
        notifyShotBitmap(null);
    }

    protected int loadShader(int shaderType, String source) {
        if (source == null || source.isEmpty()) return 0;
        int shader = GLES20.glCreateShader(shaderType);
        if (shader != 0) {
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] compiled = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS,
                    compiled, 0);
            if (compiled[0] == 0) {
                Debuger.printfError("Could not compile shader " + shaderType + ":");
                Debuger.printfError(GLES20.glGetShaderInfoLog(shader));
                GLES20.glDeleteShader(shader);
                shader = 0;
            }
        }
        return shader;
    }

    protected int createProgram(String vertexSource, String fragmentSource) {
        int vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource);
        if (vertexShader == 0) {
            return 0;
        }
        int pixelShader = loadShader(GLES20.GL_FRAGMENT_SHADER,
                fragmentSource);
        if (pixelShader == 0) {
            GLES20.glDeleteShader(vertexShader);
            return 0;
        }

        int program = GLES20.glCreateProgram();
        if (program != 0) {
            GLES20.glAttachShader(program, vertexShader);
            checkGlError("glAttachShader");
            GLES20.glAttachShader(program, pixelShader);
            checkGlError("glAttachShader");
            GLES20.glLinkProgram(program);
            int[] linkStatus = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS,
                    linkStatus, 0);
            if (linkStatus[0] != GLES20.GL_TRUE) {
                Debuger.printfError("Could not link program: ");
                Debuger.printfError(GLES20.glGetProgramInfoLog(program));
                GLES20.glDeleteProgram(program);
                program = 0;
            }
        }
        GLES20.glDeleteShader(vertexShader);
        GLES20.glDeleteShader(pixelShader);
        return program;
    }

    protected void checkGlError(final String op) {
        int error = GLES20.glGetError();
        if (error != GLES20.GL_NO_ERROR) {
            notifyRenderError(op + ": glError " + error, error, mChangeProgramSupportError);
            mChangeProgramSupportError = false;
        }
    }

    protected void notifyRenderError(final String error, final int code, final boolean byChangedRenderError) {
        final GLSurfaceView owner = mSurfaceView;
        mHandler.post(() -> {
            GSYVideoGLRenderErrorListener listener = mGSYVideoGLRenderErrorListener;
            if (owner != null && ownsView(owner) && listener != null) {
                listener.onError(this, error, code, byChangedRenderError);
            }
        });
    }

    protected void notifyShotBitmap(final Bitmap bitmap) {
        final GSYVideoShotListener listener = mGSYVideoShotListener;
        mGSYVideoShotListener = null;
        if (listener != null) {
            mHandler.post(new Runnable() {
                @Override
                public void run() {
                    listener.getBitmap(bitmap);
                }
            });
        } else if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }

    /**
     * 创建bitmap截图
     */
    protected Bitmap createBitmapFromGLSurface(int x, int y, int w, int h, GL10 gl) {
        // Post-15.0.0 / R05: convert rows in place, avoiding a second full-size int[].
        if (!FrameCapture.fitsBudget(w, h, mHighShot ? 8 : 6)) return null;
        int[] pixels = new int[w * h];
        try {
            gl.glReadPixels(x, y, w, h, GL10.GL_RGBA, GL10.GL_UNSIGNED_BYTE, IntBuffer.wrap(pixels));
            if (gl.glGetError() != GL10.GL_NO_ERROR) return null;
            flipAndConvert(pixels, w, h);
        } catch (GLException e) {
            return null;
        }
        return Bitmap.createBitmap(pixels, w, h,
                mHighShot ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565);
    }

    static void flipAndConvert(int[] pixels, int width, int height) {
        for (int y = 0; y < (height + 1) / 2; y++) {
            int top = y * width;
            int bottom = (height - 1 - y) * width;
            for (int x = 0; x < width; x++) {
                int a = pixels[top + x], b = pixels[bottom + x];
                pixels[top + x] = swapRedAndBlue(b);
                pixels[bottom + x] = swapRedAndBlue(a);
            }
        }
    }

    private static int swapRedAndBlue(int rgba) {
        return (rgba & 0xff00ff00) | ((rgba >> 16) & 0xff) | ((rgba & 0xff) << 16);
    }

    public void setGSYSurfaceListener(GLSurfaceListener onSurfaceListener) {
        this.mGSYSurfaceListener = onSurfaceListener;
    }

    public float[] getMVPMatrix() {
        return mMVPMatrix;
    }

    /**
     * 形变动画
     */
    public void setMVPMatrix(float[] MVPMatrix) {
        if (MVPMatrix != null && MVPMatrix.length == 16) {
            System.arraycopy(MVPMatrix, 0, this.mMVPMatrix, 0, 16);
            mCustomMVPMatrix = true;
        }
    }

    public boolean hasCustomMVPMatrix() {
        return mCustomMVPMatrix;
    }

    /**
     * 打开截图
     */
    public void takeShotPic() {
        notifyShotBitmap(null);
    }

    /**
     * 截图监听
     */
    public void setGSYVideoShotListener(GSYVideoShotListener listener, boolean high) {
        this.mGSYVideoShotListener = listener;
        this.mHighShot = high;
    }

    /**
     * 设置滤镜效果
     *
     * @param shaderEffect
     */
    public void setEffect(GSYVideoGLView.ShaderInterface shaderEffect) {
    }


    public GSYVideoGLView.ShaderInterface getEffect() {
        return null;
    }


    public int getCurrentViewWidth() {
        return mCurrentViewWidth;
    }

    public void setCurrentViewWidth(int currentViewWidth) {
        this.mCurrentViewWidth = currentViewWidth;
    }

    public int getCurrentViewHeight() {
        return mCurrentViewHeight;
    }

    public void setCurrentViewHeight(int currentViewHeight) {
        this.mCurrentViewHeight = currentViewHeight;
    }

    public int getCurrentVideoWidth() {
        return mCurrentVideoWidth;
    }

    public void setCurrentVideoWidth(int currentVideoWidth) {
        this.mCurrentVideoWidth = currentVideoWidth;
    }

    public int getCurrentVideoHeight() {
        return mCurrentVideoHeight;
    }

    public void setCurrentVideoHeight(int currentVideoHeight) {
        this.mCurrentVideoHeight = currentVideoHeight;
    }

    public void initRenderSize() {
        if (mCurrentViewWidth != 0 && mCurrentViewHeight != 0
                && mSurfaceView != null && mSurfaceView.getWidth() > 0 && mSurfaceView.getHeight() > 0
                && !mCustomMVPMatrix) {
            Matrix.setIdentityM(mMVPMatrix, 0);
            Matrix.scaleM(mMVPMatrix, 0, (float) mCurrentViewWidth / mSurfaceView.getWidth(),
                    (float) mCurrentViewHeight / mSurfaceView.getHeight(), 1);
        }
    }

    public void setGSYVideoGLRenderErrorListener(GSYVideoGLRenderErrorListener videoGLRenderErrorListener) {
        this.mGSYVideoGLRenderErrorListener = videoGLRenderErrorListener;
    }
}
