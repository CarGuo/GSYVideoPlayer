package com.example.gsyvideoplayer.video;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.SeekBar;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.Key;
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool;
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation;
import com.bumptech.glide.request.target.Target;
import com.example.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewFrame;
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewProvider;
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewVttParser;
import com.shuyu.gsyvideoplayer.video.NormalGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 进度图小图预览实现，使用 WebVTT 指向独立缩略图或 sprite 坐标。
 * Created by shuyu on 2016/12/10.
 */

public class PreViewGSYVideoPlayer extends NormalGSYVideoPlayer {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_VTT_BYTES = 4 * 1024 * 1024;

    private static final class Client {
        static final OkHttpClient HTTP = new OkHttpClient.Builder()
                .callTimeout(15, TimeUnit.SECONDS).build();
    }

    private RelativeLayout mPreviewLayout;
    private final Rect mSeekBounds = new Rect();

    private ImageView mPreView;

    private boolean mTrackingPreview;

    //是否打开滑动预览
    private boolean mOpenPreView = true;

    private PreviewTrack mTrack;
    private boolean mTrackRetained;
    private GSYVideoPreviewFrame mRequestedFrame;

    /**
     * 1.5.0开始加入，如果需要不同布局区分功能，需要重载
     */
    public PreViewGSYVideoPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public PreViewGSYVideoPlayer(Context context) {
        super(context);
    }

    public PreViewGSYVideoPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void init(Context context) {
        super.init(context);
        initView();
    }

    private void initView() {
        mPreviewLayout = (RelativeLayout) findViewById(R.id.preview_layout);
        mPreView = (ImageView) findViewById(R.id.preview_image);
        mPreView.setScaleType(ImageView.ScaleType.CENTER_CROP);
    }

    @Override
    public int getLayoutId() {
        return R.layout.video_layout_preview;
    }


    @Override
    protected void prepareVideo() {
        retainTrack();
        super.prepareVideo();
    }

    @Override
    public void onProgressChanged(SeekBar seekBar, final int progress, boolean fromUser) {
        super.onProgressChanged(seekBar, progress, fromUser);
        // 16.0.0: keyboard and accessibility seeks have no matching touch-up to clear a preview.
        if (fromUser && mTrackingPreview && canShowPreView()) {
            double ratio = (double) progress / Math.max(1, seekBar.getMax());
            showPreView((long) (ratio * getDuration()));
            positionPreview(seekBar, ratio);
        }
    }

    // 16.0.0: map the padded track into the preview's parent. Translate the centered
    // overlay so dragging never requests a fresh measure/layout for every frame.
    private void positionPreview(SeekBar seekBar, double ratio) {
        ViewGroup parent = (ViewGroup) mPreviewLayout.getParent();
        seekBar.getDrawingRect(mSeekBounds);
        parent.offsetDescendantRectToMyCoords(seekBar, mSeekBounds);
        if (seekBar.getLayoutDirection() == LAYOUT_DIRECTION_RTL) ratio = 1 - ratio;
        int trackWidth = Math.max(0, mSeekBounds.width() - seekBar.getPaddingLeft() - seekBar.getPaddingRight());
        int thumb = mSeekBounds.left + seekBar.getPaddingLeft() + (int) Math.round(trackWidth * ratio);
        // The first drag callback can arrive before the previously GONE preview has been measured.
        int width = mPreviewLayout.getLayoutParams().width;
        int travel = Math.max(0, parent.getWidth() - width);
        int left = Math.max(0, Math.min(thumb - width / 2, travel));
        mPreviewLayout.setTranslationX(left - travel / 2);
    }

    @Override
    public void onStartTrackingTouch(SeekBar seekBar) {
        super.onStartTrackingTouch(seekBar);
        if (canShowPreView()) {
            mTrackingPreview = true;
            mPreviewLayout.setVisibility(VISIBLE);
        }
    }

    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {
        // 16.0.0: only the base player can commit a drag. A new source may already own the bar.
        endPreview();
        super.onStopTrackingTouch(seekBar);
    }

    @Override
    protected void invalidateBinding() {
        super.invalidateBinding();
        if (mTrackingPreview) endPreview();
    }

    private void clearImage() {
        if (mRequestedFrame != null) {
            Glide.with(getContext().getApplicationContext()).clear(mPreView);
            mRequestedFrame = null;
        }
    }

    private void endPreview() {
        mTrackingPreview = false;
        mPreviewLayout.setVisibility(GONE);
        clearImage();
    }

    @Override
    protected void setTextAndProgress(int secProgress) {
        if (mTrackingPreview) {
            return;
        }
        super.setTextAndProgress(secProgress);
    }

    @Override
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        PreViewGSYVideoPlayer source = (PreViewGSYVideoPlayer) from;
        PreViewGSYVideoPlayer target = (PreViewGSYVideoPlayer) to;
        target.mOpenPreView = source.mOpenPreView;
        target.setTrack(source.mTrack);
    }

    public boolean isOpenPreView() {
        return mOpenPreView;
    }

    /**
     * 如果是需要进度条预览的设置打开，默认关闭
     */
    public void setOpenPreView(boolean openPreView) {
        this.mOpenPreView = openPreView;
        if (!openPreView) endPreview();
    }

    public String getPreviewVttUrl() {
        return mTrack == null ? null : mTrack.url;
    }

    public void setPreviewVttUrl(String previewVttUrl) {
        setTrack(previewVttUrl == null || previewVttUrl.isEmpty()
                ? null : new PreviewTrack(previewVttUrl, null));
    }

    public GSYVideoPreviewProvider getPreviewProvider() {
        return mTrack == null ? null : mTrack.provider;
    }

    public void setPreviewProvider(GSYVideoPreviewProvider provider) {
        if (provider != null && provider == getPreviewProvider()) return;
        setTrack(provider == null ? null : new PreviewTrack(null, provider));
    }

    private void setTrack(PreviewTrack track) {
        if (mTrack == track) return;
        endPreview();
        releaseTrack();
        mTrack = track;
        retainTrack();
    }

    private void retainTrack() {
        if (mTrack != null && !mTrackRetained) {
            mTrackRetained = true;
            mTrack.retain();
        }
    }

    private void releaseTrack() {
        if (mTrackRetained) {
            mTrackRetained = false;
            mTrack.release();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        retainTrack();
    }

    @Override protected void onDetachedFromWindow() {
        endPreview();
        releaseTrack();
        super.onDetachedFromWindow();
    }

    @Override public void release() {
        endPreview();
        releaseTrack();
        super.release();
    }

    private boolean canShowPreView() {
        GSYVideoPreviewProvider provider = getPreviewProvider();
        return mOpenPreView && provider != null && !provider.getFrames().isEmpty();
    }

    private void showPreView(long time) {
        GSYVideoPreviewFrame frame = getPreviewProvider().getPreviewFrame(time);
        if (frame == mRequestedFrame) return;
        if (frame == null) {
            clearImage();
            return;
        }
        // Glide replaces the preceding request for this ImageView, including sprite crops.
        mRequestedFrame = frame;
        int width = CommonUtil.dip2px(getContext(), 150);
        int height = CommonUtil.dip2px(getContext(), 100);
        if (frame.hasCrop()) {
            Glide.with(getContext().getApplicationContext())
                    .load(frame.getImageUrl())
                    .override(Target.SIZE_ORIGINAL)
                    .dontAnimate()
                    .transform(new PreviewSpriteTransformation(frame.getCropX(), frame.getCropY(),
                            frame.getCropWidth(), frame.getCropHeight()))
                    .into(mPreView);
        } else {
            Glide.with(getContext().getApplicationContext())
                    .load(frame.getImageUrl())
                    .override(width, height)
                    .dontAnimate()
                    .centerCrop()
                    .into(mPreView);
        }
    }

    // Post-15.0.0 / U06: window clones share the same request and immutable track.
    // The last owner cancels I/O. A delayed callback can only complete its own call.
    private static final class PreviewTrack implements Callback {
        final String url;
        GSYVideoPreviewProvider provider;
        private int owners;
        private Call active;

        PreviewTrack(String url, GSYVideoPreviewProvider provider) {
            this.url = url;
            this.provider = provider;
        }

        void retain() {
            owners++;
            if (url == null || active != null || provider != null) return;
            try {
                Request request = new Request.Builder().url(url).build();
                active = Client.HTTP.newCall(request);
                active.enqueue(this);
            } catch (IllegalArgumentException invalidUrl) {
                Debuger.printfWarning("Invalid preview VTT URL");
            }
        }

        void release() {
            if (--owners != 0) return;
            if (active != null) active.cancel();
            active = null;
            if (provider != null) provider.release();
            provider = null;
        }

        @Override public void onFailure(@NonNull Call call, @NonNull IOException error) {
            complete(call, null);
        }

        @Override public void onResponse(@NonNull Call call, @NonNull Response response) {
            GSYVideoPreviewProvider result = null;
            try (Response ignored = response) {
                ResponseBody body = response.body();
                if (response.isSuccessful() && body != null && !call.isCanceled()
                        && !body.source().request(MAX_VTT_BYTES + 1L)) {
                    String text = body.string();
                    if (!call.isCanceled()) result = GSYVideoPreviewVttParser.parse(text, url);
                }
            } catch (IOException | RuntimeException failed) {
                // Never log URLs, headers or network exception messages.
            }
            complete(call, result);
        }

        private void complete(Call call, GSYVideoPreviewProvider result) {
            MAIN.post(() -> {
                if (active != call) {
                    if (result != null) result.release();
                    return;
                }
                active = null;
                provider = result;
                if (result == null) Debuger.printfWarning("Preview VTT unavailable");
            });
        }
    }

    private static class PreviewSpriteTransformation extends BitmapTransformation {

        private static final String ID = "com.example.gsyvideoplayer.video.PreviewSpriteTransformation";
        private final int x;
        private final int y;
        private final int width;
        private final int height;

        PreviewSpriteTransformation(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        @Override
        protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap toTransform,
                                   int outWidth, int outHeight) {
            int safeX = Math.max(0, Math.min(x, toTransform.getWidth() - 1));
            int safeY = Math.max(0, Math.min(y, toTransform.getHeight() - 1));
            int safeWidth = Math.max(1, Math.min(width, toTransform.getWidth() - safeX));
            int safeHeight = Math.max(1, Math.min(height, toTransform.getHeight() - safeY));
            return Bitmap.createBitmap(toTransform, safeX, safeY, safeWidth, safeHeight);
        }

        @Override
        public void updateDiskCacheKey(@NonNull MessageDigest messageDigest) {
            messageDigest.update((ID + x + "," + y + "," + width + "," + height)
                    .getBytes(Key.CHARSET));
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof PreviewSpriteTransformation)) {
                return false;
            }
            PreviewSpriteTransformation other = (PreviewSpriteTransformation) object;
            return x == other.x && y == other.y && width == other.width && height == other.height;
        }

        @Override
        public int hashCode() {
            int result = ID.hashCode();
            result = 31 * result + x;
            result = 31 * result + y;
            result = 31 * result + width;
            result = 31 * result + height;
            return result;
        }
    }
}
