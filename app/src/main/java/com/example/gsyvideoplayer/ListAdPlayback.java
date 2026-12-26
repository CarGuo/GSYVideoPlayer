package com.example.gsyvideoplayer;

import android.app.Activity;
import android.view.View;

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;

/** 16.0.0: both list demos must transfer only the active row, including delayed ad requests. */
final class ListAdPlayback {
    private final Activity activity;
    private StandardGSYVideoPlayer content;
    private GSYADVideoPlayer ad;
    private int position;
    private boolean paused, pendingStart, adPrepared, returnFullscreen;

    ListAdPlayback(Activity activity) { this.activity = activity; }

    // A delayed ad has no decoder yet. Rebinding its visible row must not
    // replace the pending request, and recycling the row must cancel it.
    boolean keepRequest(GSYADVideoPlayer row, int newPosition) {
        if (ad != row) return false;
        if (position == newPosition && ownsContent()) return true;
        if (ownsContent()) release();
        else cancel();
        return false;
    }

    void bind(GSYADVideoPlayer row) {
        row.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... objects) {
                // Wait for a real request before transferring its binding to the full window.
                if (ad != row) return;
                adPrepared = true;
                advance();
            }

            @Override public void onAutoComplete(String url, Object... objects) {
                if (ad != row) return;
                returnFullscreen = row.getCurrentPlayer().isIfCurrentIsFullscreen();
                closeAd();
                advance();
            }

            @Override public void onPlayError(String url, Object... objects) {
                if (ad == row && row.getCurrentPlayer().getCurrentState() == GSYBaseVideoPlayer.CURRENT_STATE_ERROR) {
                    onAutoComplete(url, objects);
                }
            }

            @Override public void onQuitFullscreen(String url, Object... objects) {
                // release() also emits this callback. Only a user exit closes the content window.
                if (ad == row && ownsContent() && content.isIfCurrentIsFullscreen()) content.onBackFullscreen();
            }
        });
    }

    void start(GSYADVideoPlayer row, StandardGSYVideoPlayer player) {
        if (player.getGSYVideoManager().listener() != player.getCurrentPlayer()) return;
        cancel();
        content = player;
        position = player.getPlayPosition();
        ad = row;
        pendingStart = true;
        player.getCurrentPlayer().pauseForAd();
        advance();
    }

    private boolean ownsContent() {
        return content != null && content.getPlayPosition() == position
                && content.getGSYVideoManager().getPlayPosition() == position
                && content.getGSYVideoManager().listener() == content.getCurrentPlayer();
    }

    private void advance() {
        if (paused || content == null) return;
        if (!ownsContent()) {
            cancel();
        } else if (pendingStart) {
            pendingStart = false;
            ad.onHostResume();
            ad.setVisibility(View.VISIBLE);
            ad.startPlayLogic();
        } else if (ad != null && adPrepared) {
            adPrepared = false;
            if (content.getCurrentPlayer().isIfCurrentIsFullscreen()) {
                ad.startWindowFullscreen(activity, false, true);
            }
        } else if (ad == null) {
            StandardGSYVideoPlayer owner = content;
            content = null;
            owner.getCurrentPlayer().resumeAfterAd();
            if (returnFullscreen && owner.getGSYVideoManager().listener() == owner) {
                owner.startWindowFullscreen(activity, false, true);
            }
        }
    }

    private GSYBaseVideoPlayer current() {
        GSYMediaPlayerListener listener = GSYVideoManager.instance().listener();
        if (!(listener instanceof GSYBaseVideoPlayer)) return null;
        GSYBaseVideoPlayer player = (GSYBaseVideoPlayer) listener;
        return CommonUtil.scanForActivity(player.getContext()) == activity ? player : null;
    }

    void pause() {
        paused = true;
        GSYBaseVideoPlayer owner = current();
        if (owner != null) owner.onHostPause();
        if (ad != null) ad.getCurrentPlayer().onHostPause();
    }

    void resume() {
        paused = false;
        GSYBaseVideoPlayer owner = current();
        if (owner != null) owner.onHostResume();
        if (ad != null && !ownsContent()) cancel();
        if (ad != null && !pendingStart) ad.getCurrentPlayer().onHostResume();
        advance();
    }

    void release() {
        cancel();
        GSYBaseVideoPlayer owner = current();
        if (owner != null) owner.release();
    }

    void cancel() {
        content = null;
        pendingStart = adPrepared = returnFullscreen = false;
        closeAd();
    }

    private void closeAd() {
        GSYADVideoPlayer row = ad;
        ad = null;
        if (row == null) return;
        row.getCurrentPlayer().release();
        row.onVideoReset();
        row.setVisibility(View.GONE);
    }
}
