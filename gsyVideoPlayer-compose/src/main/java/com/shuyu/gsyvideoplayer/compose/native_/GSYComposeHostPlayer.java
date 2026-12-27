package com.shuyu.gsyvideoplayer.compose.native_;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.shuyu.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;

/**
 * Compose 原生模式底层承载 Player：
 * 复用 StandardGSYVideoPlayer 的内核与渲染管线，但隐藏所有自带 UI，
 * 由 Compose 端自行绘制控制条与浮层。
 *
 * <p><b>类与构造器为 public 是反射克隆全屏所必需</b>——
 * {@link com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer#startWindowFullscreen}
 * 通过 {@link Class#getConstructor(Class[])} 反射构造同类全屏副本，
 * 该 API 仅返回 public 构造器；非 public 时会抛 NoSuchMethodException。
 * 业务上仍只通过 {@link GSYPlayerController} / {@link GSYPlayerSurface} 使用，
 * 避免直接持有此类引用。
 */
public class GSYComposeHostPlayer extends StandardGSYVideoPlayer {
    // 16.0.0: A direct View release invalidates queued controller work too.
    final Object playbackBinding() { return mPlaybackBinding; }
    final Object sourceBinding() { return mSourceBinding; }

    // 16.0.0: 已接纳但尚未起播的媒体（含预加载暂停）可接收本次起播位置。
    final boolean awaitingStart(Object admittedSource) {
        if (mSourceBinding != admittedSource) return false;
        return mCurrentState == CURRENT_STATE_NORMAL || mCurrentState == CURRENT_STATE_PREPAREING
            || (mCurrentState == CURRENT_STATE_PAUSE && mHadPrepared && !mHadPlay);
    }

    final void resumeInline() { resumeAfterHostPause(false); }

    /**
     * 16.0.0: A Compose slot can disappear while its Activity window is still visible.
     * Finish the exact window we own before moving its session, including mid-animation.
     */
    final void returnToInline() {
        GSYComposeHostPlayer current = activeWindow();
        if (current == this || getGSYVideoManager().lastListener() != this) return;
        if (current.getId() == getFullId()) {
            if (mOrientationUtils != null) mOrientationUtils.backToProtVideo();
            mIfCurrentIsFullscreen = current.mIfCurrentIsFullscreen = false;
            resolveNormalVideoShow(current, getViewGroup(), current);
        } else if (current.getId() == getSmallId()) {
            hideSmallVideo();
        }
    }

    /**
     * 16.0.0: Move the existing session, including its pending seek and pause reasons.
     * Only the new inline output may publish callbacks. Never replay a Builder to move a stream.
     */
    final void moveTo(GSYComposeHostPlayer next) {
        boolean current = isCurrentMediaListener();
        Object binding = mPlaybackBinding;
        moveInlinePlaybackTo(next);
        if (current) getGSYVideoManager().setListener(next);

        cancelProgressTimer();
        cancelDismissControlViewTimer();
        releaseSubtitleController();
        mGsyStateUiListener = null;
        mGSYVideoProgressListener = null;
        releaseRenderViewForTransfer();
        // Cancelling a screenshot during surface removal can synchronously release or replace it.
        if (current && next.isCurrentMediaListener() && next.mPlaybackBinding == binding
                && (next.mCurrentState == CURRENT_STATE_PLAYING
                    || next.mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START
                    || next.mCurrentState == CURRENT_STATE_PAUSE)) {
            next.addTextureView();
        }
    }

    /**
     * Compose 端 Controller 注入的 hook，转发底层 [com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener]
     * 中 VideoAllCallBack 不覆盖的 buffer / seek 边沿事件。
     *
     * Post-15.0.0 / U04: window clones share a subscription, never the View itself.
     */
    public interface BufferingHook { void onBufferingUpdate(int percent); }
    public interface SeekCompleteHook { void onSeekComplete(); }

    private static final class Hooks {
        volatile BufferingHook buffering;
        volatile SeekCompleteHook seek;
    }
    private Hooks hooks = new Hooks();

    @Override
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        ((GSYComposeHostPlayer) to).hooks = ((GSYComposeHostPlayer) from).hooks;
    }

    GSYComposeHostPlayer activeWindow() {
        Object listener = getGSYVideoManager().listener();
        if (listener instanceof GSYComposeHostPlayer && ((GSYComposeHostPlayer) listener).hooks == hooks) {
            return (GSYComposeHostPlayer) listener;
        }
        return this;
    }

    private boolean ownsCallback() {
        Object listener = getGSYVideoManager().listener();
        return listener == null || listener == this;
    }

    public void setBufferingHook(BufferingHook hook) {
        hooks.buffering = hook;
    }

    public void setSeekCompleteHook(SeekCompleteHook hook) {
        hooks.seek = hook;
    }

    public GSYComposeHostPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
        hideSelfWidgets();
    }

    public GSYComposeHostPlayer(Context context) {
        super(context);
        hideSelfWidgets();
    }

    public GSYComposeHostPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
        hideSelfWidgets();
    }

    @Override
    public void onBufferingUpdate(int percent) {
        super.onBufferingUpdate(percent);
        BufferingHook h = ownsCallback() ? hooks.buffering : null;
        if (h != null) {
            try { h.onBufferingUpdate(percent); } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onSeekComplete() {
        super.onSeekComplete();
        SeekCompleteHook h = ownsCallback() ? hooks.seek : null;
        if (h != null) {
            try { h.onSeekComplete(); } catch (Throwable ignored) {}
        }
    }

    @Override
    public int getLayoutId() {
        // 复用默认布局，仅保留 surface_container 可见
        return R.layout.video_layout_normal;
    }

    private void hideSelfWidgets() {
        hideIfPresent(R.id.start);
        hideIfPresent(R.id.layout_bottom);
        hideIfPresent(R.id.layout_top);
        hideIfPresent(R.id.bottom_progressbar);
        hideIfPresent(R.id.loading);
        hideIfPresent(R.id.thumb);
        hideIfPresent(R.id.lock_screen);
        hideIfPresent(R.id.small_close);
        hideIfPresent(R.id.back_tiny);
    }

    private void hideIfPresent(int id) {
        try {
            View v = findViewById(id);
            if (v != null) {
                v.setVisibility(GONE);
            }
        } catch (Throwable ignored) {
            // 不同版本/扩展子类可能缺失某个 id，这里安全降级，不影响其它控件
        }
    }

    @Override
    protected void changeUiToNormal() { /* no-op，UI 由 Compose 接管 */ }

    @Override
    protected void changeUiToPreparingShow() { /* no-op */ }

    @Override
    protected void changeUiToPlayingBufferingShow() { /* no-op */ }

    @Override
    protected void changeUiToPlayingShow() { /* no-op */ }

    @Override
    protected void changeUiToPauseShow() { /* no-op */ }

    @Override
    protected void changeUiToError() { /* no-op */ }

    @Override
    protected void changeUiToCompleteShow() { /* no-op */ }

    @Override
    protected void changeUiToPlayingClear() { /* no-op */ }

    @Override
    protected void changeUiToPauseClear() { /* no-op */ }

    @Override
    protected void changeUiToCompleteClear() { /* no-op */ }

    @Override
    protected void changeUiToPrepareingClear() { /* no-op */ }

    @Override
    protected void touchSurfaceMoveFullLogic(float absDeltaX, float absDeltaY) {
        super.touchSurfaceMoveFullLogic(absDeltaX, absDeltaY);
        // 默认禁用所有手势，Compose 端可自定义
        mChangePosition = false;
        mChangeVolume = false;
        mBrightness = false;
    }

    @Override
    protected void touchDoubleUp(MotionEvent e) { /* 不响应双击 */ }
}
