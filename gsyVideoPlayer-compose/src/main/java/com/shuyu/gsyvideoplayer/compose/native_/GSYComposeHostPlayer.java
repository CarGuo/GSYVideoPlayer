package com.shuyu.gsyvideoplayer.compose.native_;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import android.view.View;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.listener.VideoAllCallBack;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;

/** 17.0.0. A visible Android output for Compose. The surrounding controller owns the decoder. */
public class GSYComposeHostPlayer extends StandardGSYVideoPlayer {
    public interface BufferingHook { void onBufferingUpdate(int percent); }
    public interface SeekCompleteHook { void onSeekComplete(); }

    private BufferingHook buffering;
    private SeekCompleteHook seek;

    public GSYComposeHostPlayer(Context context) { super(context); presentation(false); }
    public GSYComposeHostPlayer(Context context, AttributeSet attrs) { super(context, attrs); presentation(false); }
    public GSYComposeHostPlayer(Context context, Boolean fullFlag) { super(context, fullFlag); presentation(Boolean.TRUE.equals(fullFlag)); }

    @Override protected boolean useStandardSessionControls() { return false; }

    void followLifecycle(boolean enabled) {
        sessionWidget().setAutoPauseResume(enabled);
    }

    private void presentation(boolean fullscreen) {
        sessionWidget().getPlayerView().setShowStatus(false);
        sessionWidget().getPlayerView().setUseController(fullscreen);
        sessionWidget().getFullscreenButton().setVisibility(fullscreen ? VISIBLE : GONE);
    }

    void showTitle(String title) {
        mTitle = title;
        sessionWidget().setVideoTitle(title);
    }

    // Leave a callback explicitly installed through withHost in its owner's hands.
    void replaceWindowCallbacks(VideoAllCallBack expected, VideoAllCallBack replacement) {
        if (mVideoAllCallBack == expected) setVideoAllCallBack(replacement);
    }

    int pushedBufferPoint() { return mBufferPoint; }
    void resetBufferPoint() { mBufferPoint = 0; }
    void restoreBufferPoint(int percent) { mBufferPoint = percent; }

    void renderPlaybackState(boolean playing) {
        setActivated(playing);
        // PlayerView manages the output's screen flag, including detach and release.
    }
    public void setBufferingHook(BufferingHook hook) { buffering = hook; }
    public void setSeekCompleteHook(SeekCompleteHook hook) { seek = hook; }
    public void onBufferingUpdate(int percent) {
        mBufferPoint = Math.max(0, Math.min(100, percent));
        if (buffering != null) buffering.onBufferingUpdate(percent);
    }
    public void onSeekComplete() {
        if (seek != null) seek.onSeekComplete();
    }

    public int getLayoutId() { return super.getLayoutId(); }

    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        if (from instanceof GSYComposeHostPlayer && to instanceof GSYComposeHostPlayer) {
            GSYComposeHostPlayer source = (GSYComposeHostPlayer) from;
            GSYComposeHostPlayer target = (GSYComposeHostPlayer) to;
            target.buffering = source.buffering;
            target.seek = source.seek;
            target.setController(source.getController());
        }
    }

    // Compose draws transport controls. The host supplies the corresponding view state
    // for selectors, accessibility and keep-screen-on without inflating another panel.
    private void render(boolean playing, boolean controlsVisible) {
        setActivated(playing);
        setSelected(controlsVisible);
        setKeepScreenOn(playing && isShown());
    }

    protected void changeUiToNormal() { render(false, false); }
    protected void changeUiToPreparingShow() { render(true, true); }
    protected void changeUiToPlayingBufferingShow() { render(true, true); }
    protected void changeUiToPlayingShow() { render(true, true); }
    protected void changeUiToPauseShow() { render(false, true); }
    protected void changeUiToError() { render(false, true); }
    protected void changeUiToCompleteShow() { render(false, true); }
    protected void changeUiToPlayingClear() { render(true, false); }
    protected void changeUiToPauseClear() { render(false, false); }
    protected void changeUiToCompleteClear() { render(false, false); }
    protected void changeUiToPrepareingClear() { render(true, false); }

    protected void touchSurfaceMoveFullLogic(float deltaX, float deltaY) {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(deltaX > deltaY);
    }
    protected void touchDoubleUp(MotionEvent event) {
        PlaybackController active = getController();
        if (active == null || active.isReleased()) return;
        if (active.state().can(PlaybackController.Command.PAUSE)) active.pause();
        else active.play();
    }
}
