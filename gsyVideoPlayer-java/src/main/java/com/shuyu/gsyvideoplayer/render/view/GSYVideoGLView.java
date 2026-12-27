package com.shuyu.gsyvideoplayer.render.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotSaveListener;
import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.view.listener.GSYVideoGLRenderErrorListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewBaseRender;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewSimpleRender;
import com.shuyu.gsyvideoplayer.render.view.listener.GLSurfaceListener;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.FileUtils;
import com.shuyu.gsyvideoplayer.utils.MeasureHelper;
import com.shuyu.gsyvideoplayer.render.effect.NoEffect;

import java.io.File;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;


/**
 * 在videffects的基础上调整的
 * <p>
 * 原 @author sheraz.khilji
 */
@SuppressLint("ViewConstructor")
public class GSYVideoGLView extends GLSurfaceView implements GLSurfaceListener, IGSYRenderView, MeasureHelper.MeasureFormVideoParamsListener {

    private static final String TAG = GSYVideoGLView.class.getName();
    /**
     * 利用布局计算大小
     */
    public static final int MODE_LAYOUT_SIZE = 0;
    /**
     * 利用Render计算大小
     */
    public static final int MODE_RENDER_SIZE = 1;

    private GSYVideoGLViewBaseRender mRenderer;

    private Context mContext;

    private ShaderInterface mEffect = new NoEffect();

    private MeasureHelper.MeasureFormVideoParamsListener mVideoParamsListener;

    private MeasureHelper measureHelper;

    private GLSurfaceListener mOnGSYSurfaceListener;

    private IGSYSurfaceListener mIGSYSurfaceListener;

    private float[] mMVPMatrix;

    private int mMode = MODE_LAYOUT_SIZE;

    private boolean mRendererInitialized;

    private Surface mCurrentSurface;
    private final FrameCapture capture = new FrameCapture();
    private volatile boolean closed;
    private boolean transferring;
    private volatile boolean releasedOnGL;

    public interface ShaderInterface {
        String getShader(GLSurfaceView mGlSurfaceView);
    }

    /**
     * 需要自带 GL 纹理资产（如 LUT 查找表）的单 pass 效果。
     * <p>
     * 所有回调均在 GL 线程触发：{@link #onSurfaceReady} 负责加载并上传纹理，
     * {@link #onBindTextures} 每帧把资产纹理绑到主纹理（OES 占用 GL_TEXTURE0）
     * 之外的单元并设置 sampler，{@link #onSurfaceRelease} 删除纹理。
     */
    public interface TextureShaderInterface extends ShaderInterface {

        void onSurfaceReady(GLSurfaceView glSurfaceView);

        void onBindTextures(GLSurfaceView glSurfaceView, int program);

        void onSurfaceRelease(GLSurfaceView glSurfaceView);
    }

    public GSYVideoGLView(Context context) {
        super(context);
        init(context);
    }

    public GSYVideoGLView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        mContext = context;
        setEGLContextClientVersion(2);
        mRenderer = new GSYVideoGLViewSimpleRender();
        measureHelper = new MeasureHelper(this, this);
        mRenderer.setSurfaceView(GSYVideoGLView.this);
    }

    @Override
    public void onResume() {
        // 17.0.0. GLSurfaceView does not create a GL thread until setRenderer.
        if (!mRendererInitialized || closed) return;
        super.onResume();
        if (mRenderer != null) {
            mRenderer.initRenderSize();
        }
        requestRender();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (mMode == MODE_RENDER_SIZE) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            measureHelper.prepareMeasure(widthMeasureSpec, heightMeasureSpec, (int) getRotation());
            initRenderMeasure();
        } else {
            measureHelper.prepareMeasure(widthMeasureSpec, heightMeasureSpec, (int) getRotation());
            setMeasuredDimension(measureHelper.getMeasuredWidth(), measureHelper.getMeasuredHeight());
        }
    }

    @Override
    public IGSYSurfaceListener getIGSYSurfaceListener() {
        return mIGSYSurfaceListener;
    }

    @Override
    public void setIGSYSurfaceListener(IGSYSurfaceListener surfaceListener) {
        setOnGSYSurfaceListener(this);
        mIGSYSurfaceListener = surfaceListener;
    }

    @Override
    public void onSurfaceAvailable(Surface surface) {
        if (closed || !mRenderer.ownsView(this) || !surface.isValid()) return;
        if (mCurrentSurface != null && mCurrentSurface != surface) notifySurfaceDestroyedForPlayer();
        mCurrentSurface = surface;
        if (mIGSYSurfaceListener != null) {
            mIGSYSurfaceListener.onSurfaceAvailable(surface);
        }
    }

    @Override
    public int getSizeH() {
        return getHeight();
    }

    @Override
    public int getSizeW() {
        return getWidth();
    }

    @Override
    public Bitmap initCover() {
        Debuger.printfLog(getClass().getSimpleName() + " not support initCover now");
        return null;
    }

    @Override
    public Bitmap initCoverHigh() {
        Debuger.printfLog(getClass().getSimpleName() + " not support initCoverHigh now");
        return null;
    }

    /**
     * 获取截图
     *
     * @param shotHigh 是否需要高清的
     */
    @Override
    public void taskShotPic(GSYVideoShotListener gsyVideoShotListener, boolean shotHigh) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> taskShotPic(gsyVideoShotListener, shotHigh));
            return;
        }
        FrameCapture.Request request = capture.begin(gsyVideoShotListener);
        if (request == null) return;
        if (closed || !mRendererInitialized || !mRenderer.ownsView(this) || mCurrentSurface == null) {
            request.run();
            return;
        }
        runOnGLThread(() -> {
            if (request.isActive() && mRenderer.ownsView(this)) {
                mRenderer.setGSYVideoShotListener(request, shotHigh);
                mRenderer.takeShotPic();
            }
        });
    }

    @Override
    public void saveFrame(final File file, final boolean high, final GSYVideoShotSaveListener listener) {
        taskShotPic(bitmap -> FileUtils.saveFrameAsync(bitmap, file, listener), high);
    }

    @Override
    public View getRenderView() {
        return this;
    }


    @Override
    public void onRenderResume() {
        requestLayout();
        onResume();
    }

    @Override
    public void onRenderPause() {
        if (!mRendererInitialized || closed) return;
        requestLayout();
        onPause();

    }

    @Override
    public void releaseRenderAll() {
        requestLayout();
        releaseAll();

    }

    @Override
    public void setRenderMode(int mode) {
        setMode(mode);
    }


    @Override
    public void setRenderTransform(Matrix transform) {
        Debuger.printfLog(getClass().getSimpleName() + " not support setRenderTransform now");
    }

    @Override
    public void setGLRenderer(GSYVideoGLViewBaseRender renderer) {
        setCustomRenderer(renderer);
    }

    @Override
    public void setGLMVPMatrix(float[] MVPMatrix) {
        setMVPMatrix(MVPMatrix);
    }

    /**
     * 设置滤镜效果
     */
    @Override
    public void setGLEffectFilter(GSYVideoGLView.ShaderInterface effectFilter) {
        setEffect(effectFilter);
    }


    @Override
    public void setVideoParamsListener(MeasureHelper.MeasureFormVideoParamsListener listener) {
        mVideoParamsListener = listener;
    }

    @Override
    public int getCurrentVideoWidth() {
        if (mVideoParamsListener != null) {
            return mVideoParamsListener.getCurrentVideoWidth();
        }
        return 0;
    }

    @Override
    public int getCurrentVideoHeight() {
        if (mVideoParamsListener != null) {
            return mVideoParamsListener.getCurrentVideoHeight();
        }
        return 0;
    }

    @Override
    public int getVideoSarNum() {
        if (mVideoParamsListener != null) {
            return mVideoParamsListener.getVideoSarNum();
        }
        return 0;
    }

    @Override
    public int getVideoSarDen() {
        if (mVideoParamsListener != null) {
            return mVideoParamsListener.getVideoSarDen();
        }
        return 0;
    }

    protected void initRenderMeasure() {
        if (mVideoParamsListener != null && mMode == MODE_RENDER_SIZE) {
            try {
                int videoWidth = mVideoParamsListener.getCurrentVideoWidth();
                int videoHeight = mVideoParamsListener.getCurrentVideoHeight();
                if (this.mRenderer != null) {
                    this.mRenderer.setCurrentViewWidth(measureHelper.getMeasuredWidth());
                    this.mRenderer.setCurrentViewHeight(measureHelper.getMeasuredHeight());
                    this.mRenderer.setCurrentVideoWidth(videoWidth);
                    this.mRenderer.setCurrentVideoHeight(videoHeight);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }


    public void initRender() {
        // Post-15.0.0 / R03: late EGL callbacks from a closed window must not
        // recreate the input or overwrite the next window's GL names.
        setRenderer(new Renderer() {
            @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
                if (!closed && mRenderer.ownsView(GSYVideoGLView.this)) mRenderer.onSurfaceCreated(gl, config);
            }

            @Override public void onSurfaceChanged(GL10 gl, int width, int height) {
                if (!closed && mRenderer.ownsView(GSYVideoGLView.this)) mRenderer.onSurfaceChanged(gl, width, height);
            }

            @Override public void onDrawFrame(GL10 gl) {
                if (!closed && mRenderer.ownsView(GSYVideoGLView.this)) mRenderer.onDrawFrame(gl);
            }
        });
        mRendererInitialized = true;
        super.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        requestRender();
    }


    public void setGSYVideoGLRenderErrorListener(GSYVideoGLRenderErrorListener videoGLRenderErrorListener) {
        this.mRenderer.setGSYVideoGLRenderErrorListener(videoGLRenderErrorListener);
    }

    /**
     * 设置自定义的render，其他自定义设置会被取消，需要重新设置
     * 在initRender() 前设置才会生效
     *
     * @param CustomRender
     */
    public void setCustomRenderer(GSYVideoGLViewBaseRender CustomRender) {
        if (CustomRender == null) {
            return;
        }
        if (mRendererInitialized) {
            Debuger.printfLog(getClass().getSimpleName() + " not support setCustomRenderer after initRender");
            return;
        }
        if (!CustomRender.bindView(this)) {
            Debuger.printfWarning("GL renderer is already owned by another output");
            return;
        }
        if (mRenderer != CustomRender) mRenderer.unbindView(this);
        this.mRenderer = CustomRender;
        mRenderer.setGSYSurfaceListener(this.mOnGSYSurfaceListener);
        mRenderer.setEffect(mEffect);
        if (mMVPMatrix != null && mMVPMatrix.length == 16) {
            mRenderer.setMVPMatrix(mMVPMatrix);
        }
        initRenderMeasure();
    }

    public void setOnGSYSurfaceListener(GLSurfaceListener mGSYSurfaceListener) {
        this.mOnGSYSurfaceListener = mGSYSurfaceListener;
        mRenderer.setGSYSurfaceListener(this.mOnGSYSurfaceListener);
    }

    public void setEffect(ShaderInterface shaderEffect) {
        if (shaderEffect != null) {
            mEffect = shaderEffect;
            runOnGLThread(new Runnable() {
                @Override
                public void run() {
                    if (mRenderer != null) {
                        mRenderer.setEffect(mEffect);
                    }
                }
            });
        }
    }

    public void setMVPMatrix(float[] MVPMatrix) {
        if (MVPMatrix != null && MVPMatrix.length == 16) {
            mMVPMatrix = MVPMatrix.clone();
            runOnGLThread(new Runnable() {
                @Override
                public void run() {
                    if (mRenderer != null) {
                        mRenderer.setMVPMatrix(mMVPMatrix);
                    }
                }
            });
        }
    }

    public void takeShotPic() {
        runOnGLThread(new Runnable() {
            @Override
            public void run() {
                if (mRenderer != null) {
                    mRenderer.takeShotPic();
                }
            }
        });
    }


    public void setGSYVideoShotListener(GSYVideoShotListener listener, boolean high) {
        this.mRenderer.setGSYVideoShotListener(listener, high);
    }

    public int getMode() {
        return mMode;
    }

    /**
     * @param mode MODE_LAYOUT_SIZE = 0,  MODE_RENDER_SIZE = 1
     */
    public void setMode(int mode) {
        this.mMode = mode;
    }

    public void releaseAll() {
        closeOutput(false);
    }

    public void releaseForTransfer() {
        closeOutput(true);
    }

    private void closeOutput(boolean transfer) {
        if (closed) return;
        closed = true;
        transferring = transfer;
        capture.cancel();
        notifySurfaceDestroyedForPlayer();
        final GSYVideoGLViewBaseRender renderer = mRenderer;
        if (renderer == null || !renderer.ownsView(this)) return;
        renderer.markReleaseRequested();
        if (mRendererInitialized && isAttachedToWindow()) {
            queueEvent(() -> {
                if (!renderer.ownsView(this)) return;
                if (transfer) renderer.releaseForTransfer();
                else renderer.releaseAll();
                releasedOnGL = true;
                renderer.unbindView(this);
            });
        } else {
            releaseAfterDetach();
        }
    }

    @Override protected void onDetachedFromWindow() {
        capture.cancel();
        notifySurfaceDestroyedForPlayer();
        if (mRenderer.ownsView(this)) mRenderer.markReleaseRequested();
        super.onDetachedFromWindow();
        // GLSurfaceView may terminate its worker before a queued cleanup can run.
        releaseAfterDetach();
    }

    private void releaseAfterDetach() {
        if (releasedOnGL || !mRenderer.ownsView(this)) return;
        if (closed && !transferring) mRenderer.releaseNonGLResources();
        else mRenderer.releaseVideoInput();
        if (closed) mRenderer.unbindView(this);
    }

    public GSYVideoGLViewBaseRender getRenderer() {
        return mRenderer;
    }

    private void notifySurfaceDestroyedForPlayer() {
        Surface surface = mCurrentSurface;
        mCurrentSurface = null;
        if (surface != null && mIGSYSurfaceListener != null) {
            mIGSYSurfaceListener.onSurfaceDestroyed(surface);
        }
    }

    public ShaderInterface getEffect() {
        return mEffect;
    }

    public float[] getMVPMatrix() {
        return mMVPMatrix;
    }

    /**
     * 添加播放的view
     */
    public static GSYVideoGLView addGLView(final Context context, final ViewGroup textureViewContainer, final int rotate, final IGSYSurfaceListener gsySurfaceListener, final MeasureHelper.MeasureFormVideoParamsListener videoParamsListener, final GSYVideoGLView.ShaderInterface effect, final float[] transform, final GSYVideoGLViewBaseRender customRender, final int renderMode) {
        if (textureViewContainer.getChildCount() > 0) {
            textureViewContainer.removeAllViews();
        }
        final GSYVideoGLView gsyVideoGLView = new GSYVideoGLView(context);
        if (customRender != null) {
            gsyVideoGLView.setCustomRenderer(customRender);
        }
        gsyVideoGLView.setEffect(effect);
        gsyVideoGLView.setVideoParamsListener(videoParamsListener);
        gsyVideoGLView.setRenderMode(renderMode);
        gsyVideoGLView.setIGSYSurfaceListener(gsySurfaceListener);
        gsyVideoGLView.setRotation(rotate);
        gsyVideoGLView.initRender();
        // A rejected shader retains the last valid program. Recreating a View with the
        // same invalid shader used to retry indefinitely and orphan the render proxy.
        gsyVideoGLView.setGSYVideoGLRenderErrorListener((render, error, code, changed) ->
                Debuger.printfError("GL renderer: " + error));
        if (transform != null && transform.length == 16) {
            gsyVideoGLView.setMVPMatrix(transform);
        } else if (rotate != 0) {
            float[] rotateMatrix = new float[16];
            android.opengl.Matrix.setIdentityM(rotateMatrix, 0);
            android.opengl.Matrix.rotateM(rotateMatrix, 0, -rotate, 0, 0, 1);
            gsyVideoGLView.setMVPMatrix(rotateMatrix);
        }
        GSYRenderView.addToParent(textureViewContainer, gsyVideoGLView);
        return gsyVideoGLView;
    }

    private void runOnGLThread(final Runnable runnable) {
        if (runnable == null || closed) {
            return;
        }
        if (!mRendererInitialized) {
            runnable.run();
            return;
        }
        try {
            queueEvent(() -> {
                if (!closed && mRenderer.ownsView(this)) runnable.run();
            });
            requestRender();
        } catch (IllegalStateException e) {
            capture.cancel();
        }
    }


}
