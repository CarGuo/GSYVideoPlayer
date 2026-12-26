package com.example.gsyvideoplayer.video;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.video.NormalGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView;

/**
 * 继承自NormalGSYVideoPlayer,主要用于Android盒子，实现了用遥控器控制
 * 播放、暂停、快进、快退（快进快退时小窗口预览）等功能。
 * Created by Bill on 2023/7/25.
 */
public class TvVideoPlayer extends NormalGSYVideoPlayer {
    private static final long KEY_SEEK_DELAY_MS = 1500;
    private KeySeek pendingSeek;

    public TvVideoPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public TvVideoPlayer(Context context) {
        super(context);
    }

    public TvVideoPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public int getLayoutId() {
        return com.shuyu.gsyvideoplayer.R.layout.video_layout_custom;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (!canSeekByKey()) {
                    cancelKeySeek();
                    return false;
                }
                long duration = getDuration();
                if (duration <= 0) {
                    cancelKeySeek();
                    return false;
                }
                if (pendingSeek == null) pendingSeek = new KeySeek();
                pendingSeek.preview(keyCode == KeyEvent.KEYCODE_DPAD_RIGHT, duration);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (event.getRepeatCount() != 0) return true;
                switch (getCurrentState()) {
                    case CURRENT_STATE_PLAYING:
                        onVideoPause();
                        return true;
                    case CURRENT_STATE_PAUSE:
                        onVideoResume();
                        return true;
                    case CURRENT_STATE_AUTO_COMPLETE:
                        startPlayLogic();
                        return true;
                }
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean canSeekByKey() {
        return isCurrentMediaListener() && !mHadSeekTouch && !mTouchingProgressBar
                && !(mIfCurrentIsFullscreen && mLockCurScreen && mNeedLockFull)
                && (mCurrentState == CURRENT_STATE_PLAYING || mCurrentState == CURRENT_STATE_PAUSE
                || mCurrentState == CURRENT_STATE_PLAYING_BUFFERING_START);
    }

    // 16.0.0：遥控器预览不模拟 SeekBar 拖动。拖动与滑屏都能提交进度，
    // 混用会跳转两次，提前取消还会留下阻止正常进度刷新的触摸标志。
    private final class KeySeek implements Runnable {
        private final Object binding = mPlaybackBinding;
        private long target = getCurrentPositionWhenPlaying();
        private int steps;

        void preview(boolean forward, long duration) {
            // 保持原来的步长（半屏宽度的 1/13、1/20、1/200），避免按显示像素取整。
            int divisor = steps == 0 ? 26 : steps == 1 ? 40 : 400;
            steps++;
            double ratio = mSeekRatio > 0 ? mSeekRatio : 1;
            long step = Math.max(1L, Math.round(duration / (divisor * ratio)));
            target = Math.max(0L, Math.min(target, duration));
            target = forward ? target + Math.min(step, duration - target) : Math.max(0L, target - step);
            showProgressDialog(forward ? 1 : -1, CommonUtil.stringForTime(target), target,
                    CommonUtil.stringForTime(duration), duration);
            removeCallbacks(this);
            postDelayed(this, KEY_SEEK_DELAY_MS);
        }

        @Override public void run() {
            if (pendingSeek != this) return;
            cancelKeySeek();
            if (binding != mPlaybackBinding || !canSeekByKey()) return;
            long duration = getDuration();
            if (duration > 0) seekTo(Math.min(target, duration));
        }
    }

    private void cancelKeySeek() {
        if (pendingSeek == null) return;
        removeCallbacks(pendingSeek);
        pendingSeek = null;
        dismissProgressDialog();
    }

    @Override public boolean onTouch(View view, MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) cancelKeySeek();
        return super.onTouch(view, event);
    }

    @Override public void seekTo(long position) {
        cancelKeySeek();
        super.seekTo(position);
    }

    @Override public void onVideoPause() {
        cancelKeySeek();
        super.onVideoPause();
    }

    @Override protected void invalidateBinding() {
        cancelKeySeek();
        super.invalidateBinding();
    }

    @Override protected void transferPlaybackTo(GSYVideoView target) {
        cancelKeySeek();
        super.transferPlaybackTo(target);
    }

    @Override protected void onDetachedFromWindow() {
        cancelKeySeek();
        super.onDetachedFromWindow();
    }
}
