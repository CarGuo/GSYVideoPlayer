package com.shuyu.gsyvideoplayer.video.base;

import android.content.Context;
import android.graphics.Bitmap;
import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.util.AttributeSet;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.render.view.GSYTextureView;
import com.shuyu.gsyvideoplayer.render.effect.NoEffect;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewBaseRender;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.utils.MeasureHelper;

/**
 * 绘制View
 * Created by guoshuyu on 2017/8/2.
 */

public abstract class GSYTextureRenderView extends FrameLayout implements IGSYSurfaceListener, MeasureHelper.MeasureFormVideoParamsListener {

    //native绘制
    protected Surface mSurface;
    private Integer renderType;
    private View.OnLayoutChangeListener pendingLayout;
    private View pendingView;
    private Surface pendingSurface;
    private Surface boundTexture;

    // 16.0.0: only a pre-bound or deliberately moved texture keeps the same producer.
    // SurfaceView may reuse its Java Surface while replacing the native queue.
    final void receiveWindowTexture(Surface surface) {
        mSurface = boundTexture = surface;
    }

    final void transferBoundTextureTo(GSYTextureRenderView next) {
        // A move can occur synchronously from the PLAYING callback before the first layout.
        cancelPendingLayout();
        next.receiveWindowTexture(mSurface);
        boundTexture = null;
        mSurface = null;
    }

    final boolean usesTextureOutput() {
        return (renderType == null ? GSYVideoType.getRenderType() : renderType) == GSYVideoType.TEXTURE;
    }

    // 16.0.0: on Android 8+ a detached queue can be supplied before the first draw.
    // The framework will not send onSurfaceTextureAvailable for a supplied queue.
    @androidx.annotation.RequiresApi(26)
    final void bindInitialVideoTexture() {
        View output = mTextureView == null ? null : mTextureView.getShowView();
        if (output == null || output.getClass() != GSYTextureView.class) return;
        GSYTextureView texture = (GSYTextureView) output;
        if (texture.isAvailable() || texture.getIGSYSurfaceListener() != this) return;
        Surface initial = texture.prepareInitialOutput();
        if (initial == null) return;
        receiveWindowTexture(initial);
        // Framework availability is asynchronous. Keep the same callback order
        // even when the host switches windows synchronously during start.
        Runnable publish = () -> {
            if (mSurface == initial && boundTexture == initial && initial.isValid()
                    && texture.getIGSYSurfaceListener() == this) onSurfaceAvailable(initial);
        };
        if (texture.getWidth() > 0 && texture.getHeight() > 0) texture.post(publish);
        else afterLayout(texture, initial, publish);
        setDisplay(initial);
    }

    //渲染控件
    protected GSYRenderView mTextureView;

    //渲染控件父类
    protected ViewGroup mTextureViewContainer;

    //满屏填充暂停为徒
    protected Bitmap mFullPauseBitmap;

    //GL的滤镜
    protected GSYVideoGLView.ShaderInterface mEffectFilter = new NoEffect();

    //GL的自定义渲染
    protected GSYVideoGLViewBaseRender mRenderer;

    //GL的角度
    protected float[] mMatrixGL = null;

    //画面选择角度
    protected int mRotate;

    //GL的布局模式
    protected int mMode = GSYVideoGLView.MODE_LAYOUT_SIZE;

    public GSYTextureRenderView(@NonNull Context context) {
        super(context);
    }

    public GSYTextureRenderView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public GSYTextureRenderView(@NonNull Context context, @Nullable AttributeSet attrs, @AttrRes int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /******************** start render  listener****************************/


    @Override
    public void onSurfaceAvailable(Surface surface) {
        if (surface == null || !surface.isValid()) return;
        cancelPendingLayout();
        View output = mTextureView == null ? null : mTextureView.getShowView();
        // Post-15.0.0 / U08: a surface may precede the first non-empty layout.
        if (output != null && (output.getWidth() <= 0 || output.getHeight() <= 0)) {
            afterLayout(output, surface, () -> {
                if (surface.isValid()) pauseLogic(surface, output instanceof TextureView);
            });
            return;
        }
        pauseLogic(surface, output instanceof TextureView);
    }

    private void afterLayout(View output, Surface surface, Runnable ready) {
        cancelPendingLayout();
        pendingView = output;
        pendingSurface = surface;
        pendingLayout = (view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r > l && b > t && pendingSurface == surface && view == pendingView) {
                cancelPendingLayout();
                ready.run();
            }
        };
        output.addOnLayoutChangeListener(pendingLayout);
    }

    @Override
    public void onSurfaceSizeChanged(Surface surface, int width, int height) {

    }

    @Override
    public boolean onSurfaceDestroyed(Surface surface) {
        if (surface == boundTexture) boundTexture = null;
        if (surface == pendingSurface) cancelPendingLayout();
        if (surface != null && surface == mSurface) {
            mSurface = null;
            detachSurface(surface);
        }
        return true;
    }

    /** Post-15.0.0 / R01: manager-backed Views also check that this output still owns the display. */
    protected void detachSurface(Surface surface) {
        setDisplay(null);
        releaseSurface(surface);
    }

    private void cancelPendingLayout() {
        if (pendingView != null) pendingView.removeOnLayoutChangeListener(pendingLayout);
        pendingView = null;
        pendingSurface = null;
        pendingLayout = null;
    }

    protected void releaseRenderViewForTransfer() {
        releaseRenderView(true);
    }

    protected void releaseRenderView() {
        releaseRenderView(false);
    }

    private void releaseRenderView(boolean transfer) {
        cancelPendingLayout();
        // A cancelled screenshot may synchronously configure a new output in its callback.
        GSYRenderView previous = mTextureView;
        Surface previousSurface = mSurface;
        mTextureView = null;
        if (!transfer && mFullPauseBitmap != null) {
            if (!mFullPauseBitmap.isRecycled()) mFullPauseBitmap.recycle();
            mFullPauseBitmap = null;
        }
        if (previous != null) {
            if (transfer && previous.getShowView() instanceof GSYVideoGLView) {
                ((GSYVideoGLView) previous.getShowView()).releaseForTransfer();
            } else {
                previous.releaseAll();
            }
        }
        if (previousSurface != null && previousSurface == mSurface) onSurfaceDestroyed(previousSurface);
    }

    protected void resetRenderConfig() {
        renderType = null;
    }

    protected void inheritRenderConfig(GSYTextureRenderView source) {
        renderType = source.renderType;
        mMatrixGL = source.mMatrixGL == null ? null : source.mMatrixGL.clone();
    }

    @Override
    public void onSurfaceUpdated(Surface surface) {
        if (surface != null && surface == mSurface) releasePauseCover();
    }


    /******************** end render listener****************************/

    /**
     * 暂停逻辑
     */
    protected void pauseLogic(Surface surface, boolean pauseLogic) {
        boolean kept = pauseLogic && surface != null && surface == boundTexture && surface == mSurface;
        boundTexture = null;
        mSurface = surface;
        if (pauseLogic)
            //显示暂停切换显示的图片
            showPauseCover();
        if (!kept) setDisplay(mSurface);
    }

    /**
     * 添加播放的view
     * 继承后重载addTextureView，继承GSYRenderView后实现自己的IGSYRenderView类，既可以使用自己自定义的显示层
     */
    protected void addTextureView() {
        releaseRenderViewForTransfer();
        if (renderType == null) renderType = GSYVideoType.getRenderType();
        mTextureView = new GSYRenderView(renderType);
        mTextureView.addView(getContext(), mTextureViewContainer, mRotate, this, this, mEffectFilter, mMatrixGL, mRenderer, mMode);
    }

    /**
     * 获取布局参数
     *
     * @return
     */
    protected int getTextureParams() {
        boolean typeChanged = (GSYVideoType.getShowType() != GSYVideoType.SCREEN_TYPE_DEFAULT);
        return (typeChanged) ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
    }

    /**
     * 调整TextureView去适应比例变化
     */
    public void changeTextureViewShowType() {
        // 17.0.0. The current session or fullscreen window can own the render proxy.
        GSYRenderView output = getRenderProxy();
        if (output != null && output.getShowView() != null) {
            int params = getTextureParams();
            ViewGroup.LayoutParams layoutParams = output.getLayoutParams();
            if (layoutParams == null) return;
            layoutParams.width = params;
            layoutParams.height = params;
            output.setLayoutParams(layoutParams);
            output.requestLayout();
        }
    }

    /**
     * 暂停时初始化位图
     */
    protected void initCover() {
        if (mTextureView != null) {
            View output = mTextureView.getShowView();
            if (output instanceof TextureView) {
                // A pause cover only needs screen resolution. Keep at most one 1080p RGB565 image.
                int width = output.getWidth(), height = output.getHeight();
                if (width <= 0 || height <= 0 || !((TextureView) output).isAvailable()) return;
                double ratio = Math.min(1d, Math.sqrt((1920d * 1080) / ((double) width * height)));
                Bitmap cover = Bitmap.createBitmap(Math.max(1, (int) (width * ratio)),
                        Math.max(1, (int) (height * ratio)), Bitmap.Config.RGB_565);
                try {
                    mFullPauseBitmap = ((TextureView) output).getBitmap(cover);
                } finally {
                    if (mFullPauseBitmap != cover) cover.recycle();
                }
            }
        }
    }

    /**
     * 小窗口渲染
     **/
    protected void setSmallVideoTextureView(OnTouchListener onTouchListener) {
        mTextureViewContainer.setOnTouchListener(onTouchListener);
        mTextureViewContainer.setOnClickListener(null);
        setSmallVideoTextureView();
    }

    public GSYVideoGLView.ShaderInterface getEffectFilter() {
        return mEffectFilter;
    }

    /**
     * 获取渲染的代理层
     */
    public GSYRenderView getRenderProxy() {
        return mTextureView;
    }

    /**
     * 设置滤镜效果
     */
    public void setEffectFilter(GSYVideoGLView.ShaderInterface effectFilter) {
        this.mEffectFilter = effectFilter;
        if (mTextureView != null) {
            mTextureView.setEffectFilter(effectFilter);
        }
    }

    /**
     * GL模式下的画面matrix效果
     *
     * @param matrixGL 16位长度
     */
    public void setMatrixGL(float[] matrixGL) {
        this.mMatrixGL = matrixGL;
        if (mTextureView != null) {
            mTextureView.setMatrixGL(mMatrixGL);
        }
    }

    /**
     * 自定义GL的渲染render
     */
    public void setCustomGLRenderer(GSYVideoGLViewBaseRender renderer) {
        this.mRenderer = renderer;
        if (mTextureView != null) {
            mTextureView.setGLRenderer(renderer);
        }
    }

    /**
     * GL布局的绘制模式，利用布局计算大小还是使用render计算大小
     *
     * @param mode MODE_LAYOUT_SIZE = 0,  MODE_RENDER_SIZE = 1
     */
    public void setGLRenderMode(int mode) {
        mMode = mode;
        if (mTextureView != null) {
            mTextureView.setGLRenderMode(mode);
        }
    }


    //暂停时使用绘制画面显示暂停、避免黑屏
    protected abstract void showPauseCover();

    //清除暂停画面
    protected abstract void releasePauseCover();

    //小屏幕绘制层
    protected abstract void setSmallVideoTextureView();

    //设置播放
    protected abstract void setDisplay(Surface surface);

    //释放
    protected abstract void releaseSurface(Surface surface);

}
