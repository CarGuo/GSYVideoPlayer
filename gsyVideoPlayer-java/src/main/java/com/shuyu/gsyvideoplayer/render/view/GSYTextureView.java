package com.shuyu.gsyvideoplayer.render.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotSaveListener;
import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewBaseRender;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.FileUtils;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.utils.MeasureHelper;

import java.io.File;

/**
 * 用于显示video的，做了横屏与竖屏的匹配，还有需要rotation需求的
 * Created by shuyu on 2016/11/11.
 */

public class GSYTextureView extends TextureView implements TextureView.SurfaceTextureListener, IGSYRenderView, MeasureHelper.MeasureFormVideoParamsListener {

    private IGSYSurfaceListener mIGSYSurfaceListener;

    private MeasureHelper.MeasureFormVideoParamsListener mVideoParamsListener;

    private MeasureHelper measureHelper;

    private SurfaceTexture mSaveTexture;
    private Surface mSurface;
    private final boolean retainTexture = GSYVideoType.isMediaCodecTexture();
    private boolean closed;
    private boolean moving;
    private SurfaceTexture attachedTexture;

    public GSYTextureView(Context context) {
        super(context);
        init();
    }

    public GSYTextureView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        measureHelper = new MeasureHelper(this, this);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        measureHelper.prepareMeasure(widthMeasureSpec, heightMeasureSpec, (int) getRotation());
        setMeasuredDimension(measureHelper.getMeasuredWidth(), measureHelper.getMeasuredHeight());
    }

    // 16.0.0: bind the decoder before start, without publishing a zero-size
    // output to a host that may change windows or sources in the callback.
    @androidx.annotation.RestrictTo(androidx.annotation.RestrictTo.Scope.LIBRARY)
    @androidx.annotation.RequiresApi(26)
    public final Surface prepareInitialOutput() {
        if (closed || moving || attachedTexture != null || mSurface != null
                || mSaveTexture != null || getSurfaceTexture() != null) return null;
        SurfaceTexture queue = new SurfaceTexture(false);
        try {
            setSurfaceTexture(queue);
        } catch (RuntimeException error) {
            queue.release();
            throw error;
        }
        if (retainTexture) mSaveTexture = queue;
        attachedTexture = queue;
        mSurface = new Surface(queue);
        return mSurface;
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        if (closed || attachedTexture == surface) return;
        if (retainTexture || moving) {
            if (mSaveTexture == null) mSaveTexture = surface;
            else if (surface != mSaveTexture) setSurfaceTexture(mSaveTexture);
            surface = mSaveTexture;
            moving = false;
            if (!retainTexture) mSaveTexture = null;
        }
        attachedTexture = surface;
        if (mSurface == null) mSurface = new Surface(surface);
        if (mIGSYSurfaceListener != null) mIGSYSurfaceListener.onSurfaceAvailable(mSurface);
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        if (surface == attachedTexture && mIGSYSurfaceListener != null) {
            mIGSYSurfaceListener.onSurfaceSizeChanged(mSurface, width, height);
        }
    }

    // 16.0.0: transfer the existing queue once. Some system decoders flush both
    // tracks and seek backwards to a keyframe on every MediaPlayer.setSurface().
    @androidx.annotation.RestrictTo(androidx.annotation.RestrictTo.Scope.LIBRARY)
    public final boolean retainForWindowMove(Surface expected) {
        if (closed || moving || attachedTexture == null || expected == null
                || expected != mSurface || !expected.isValid()) return false;
        mSaveTexture = attachedTexture;
        moving = true;
        return true;
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {

        if (surface != attachedTexture) return surface != mSaveTexture;
        if (moving && !closed) {
            attachedTexture = null;
            return false;
        }
        detachOutput();
        // Post-15.0.0 / R02: only a temporary detach may retain the framework texture.
        if (!closed && mSaveTexture == surface) return false;
        releaseOwnedSurface();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        //如果播放的是暂停全屏了
        if (surface == attachedTexture && mIGSYSurfaceListener != null) {
            mIGSYSurfaceListener.onSurfaceUpdated(mSurface);
        }
    }

    @Override
    public IGSYSurfaceListener getIGSYSurfaceListener() {
        return mIGSYSurfaceListener;
    }

    @Override
    public void setIGSYSurfaceListener(IGSYSurfaceListener surfaceListener) {
        setSurfaceTextureListener(this);
        mIGSYSurfaceListener = surfaceListener;
    }

    @Override
    public int getSizeH() {
        return getHeight();
    }

    @Override
    public int getSizeW() {
        return getWidth();
    }

    /**
     * 暂停时初始化位图
     */
    @Override
    public Bitmap initCover() {
        return captureBitmap(Bitmap.Config.RGB_565);
    }

    @Override
    public Bitmap initCoverHigh() {
        return captureBitmap(Bitmap.Config.ARGB_8888);
    }

    private Bitmap captureBitmap(Bitmap.Config config) {
        if (closed || !isAvailable() || !FrameCapture.fitsBudget(getSizeW(), getSizeH(), 4)) {
            return null;
        }
        Bitmap bitmap = Bitmap.createBitmap(getSizeW(), getSizeH(), config);
        Bitmap result = null;
        try {
            result = getBitmap(bitmap);
            return result;
        } catch (IllegalStateException detached) {
            return null;
        } finally {
            if (result != bitmap) bitmap.recycle();
        }
    }

    /**
     * 获取截图
     *
     * @param shotHigh 是否需要高清的
     */
    @Override
    public void taskShotPic(GSYVideoShotListener gsyVideoShotListener, boolean shotHigh) {
        if (gsyVideoShotListener == null) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> taskShotPic(gsyVideoShotListener, shotHigh));
            return;
        }
        if (shotHigh) {
            gsyVideoShotListener.getBitmap(initCoverHigh());
        } else {
            gsyVideoShotListener.getBitmap(initCover());
        }
    }

    /**
     * 保存截图
     *
     * @param high 是否需要高清的
     */
    @Override
    public void saveFrame(final File file, final boolean high, final GSYVideoShotSaveListener gsyVideoShotSaveListener) {
        taskShotPic(bitmap -> FileUtils.saveFrameAsync(bitmap, file, gsyVideoShotSaveListener), high);
    }

    @Override
    public View getRenderView() {
        return this;
    }

    @Override
    public void onRenderResume() {
        Debuger.printfLog(getClass().getSimpleName() + " not support onRenderResume now");
    }

    @Override
    public void onRenderPause() {
        Debuger.printfLog(getClass().getSimpleName() + " not support onRenderPause now");
    }

    @Override
    public void releaseRenderAll() {
        if (closed) return;
        closed = true;
        detachOutput();
        releaseOwnedSurface();
        if (mSaveTexture != null && mSaveTexture != getSurfaceTexture()) mSaveTexture.release();
        mSaveTexture = null;
        mIGSYSurfaceListener = null;
    }

    private void detachOutput() {
        if (attachedTexture == null && !moving) return;
        moving = false;
        attachedTexture = null;
        if (mSurface != null && mIGSYSurfaceListener != null) mIGSYSurfaceListener.onSurfaceDestroyed(mSurface);
    }

    private void releaseOwnedSurface() {
        if (mSurface != null) mSurface.release();
        mSurface = null;
    }

    @Override
    public void setRenderMode(int mode) {
        Debuger.printfLog(getClass().getSimpleName() + " not support setRenderMode now");
    }

    @Override
    public void setRenderTransform(Matrix transform) {
        setTransform(transform);
    }

    @Override
    public void setGLRenderer(GSYVideoGLViewBaseRender renderer) {
        Debuger.printfLog(getClass().getSimpleName() + " not support setGLRenderer now");
    }

    @Override
    public void setGLMVPMatrix(float[] MVPMatrix) {
        Debuger.printfLog(getClass().getSimpleName() + " not support setGLMVPMatrix now");
    }

    /**
     * 设置滤镜效果
     */
    @Override
    public void setGLEffectFilter(GSYVideoGLView.ShaderInterface effectFilter) {
        Debuger.printfLog(getClass().getSimpleName() + " not support setGLEffectFilter now");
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


    /**
     * 添加播放的view
     */
    public static GSYTextureView addTextureView(Context context, ViewGroup textureViewContainer, int rotate,
                                                final IGSYSurfaceListener gsySurfaceListener,
                                                final MeasureHelper.MeasureFormVideoParamsListener videoParamsListener) {
        if (textureViewContainer.getChildCount() > 0) {
            textureViewContainer.removeAllViews();
        }
        GSYTextureView gsyTextureView = new GSYTextureView(context);
        gsyTextureView.setIGSYSurfaceListener(gsySurfaceListener);
        gsyTextureView.setVideoParamsListener(videoParamsListener);
        gsyTextureView.setRotation(rotate);
        GSYRenderView.addToParent(textureViewContainer, gsyTextureView);
        return gsyTextureView;
    }
}
