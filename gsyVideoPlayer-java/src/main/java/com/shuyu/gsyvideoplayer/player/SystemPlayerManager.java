package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.media.AudioManager;
import android.media.PlaybackParams;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.placeholder.PlaceholderSurface;

import java.util.List;

import tv.danmaku.ijk.media.player.AndroidMediaPlayer;
import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * 系统播放器，总觉得不好用
 * Created by guoshuyu on 2018/1/11.
 */

public class SystemPlayerManager extends BasePlayerManager.WithVolume {

    private Context context;

    private AndroidMediaPlayer mediaPlayer;

    private static final class SystemPlayer extends AndroidMediaPlayer implements Controlled {
        private WithVolume manager;

        @Override public void setVolumeManager(WithVolume manager) {
            this.manager = manager;
        }

        @Override public void setVolume(float left, float right) {
            if (manager != null) manager.onPlayerVolume(this, left, right);
            else super.setVolume(left, right);
        }

        @Override public void setOutputVolume(float left, float right) {
            super.setVolume(left, right);
        }
    }

    private Surface surface;

    private boolean release;

    private long lastTotalRxBytes = 0;

    private long lastTimeStamp = 0;

    private boolean isPlaying = false;
    private boolean started;
    private float requestedSpeed = 1f;
    private float appliedSpeed = 1f;

    private PlaceholderSurface dummySurface;
    private boolean outputDetached;


    @Override
    public IMediaPlayer getMediaPlayer() {
        return mediaPlayer;
    }

    @Override
    public void initVideoPlayer(Context context, Message msg, List<VideoOptionModel> optionModelList, ICacheManager cacheManager) {
        this.context = context.getApplicationContext();
        mediaPlayer = new SystemPlayer();
        outputDetached = false;
        surface = null;
        if (dummySurface == null) {
            // Post-15.0.0 / R02: create on EGL's owner without blocking prepare. A late
            // placeholder must not replace a real output or revive a released player.
            AndroidMediaPlayer owner = mediaPlayer;
            Looper looper = Looper.myLooper();
            PlaceholderSurface.createAsync(new Handler(looper != null ? looper : Looper.getMainLooper()), ready -> {
                if (ready == null) return;
                if (release || owner != mediaPlayer) {
                    ready.release();
                    return;
                }
                dummySurface = ready;
                if (outputDetached) bindOutput(ready);
            });
        }
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        release = false;
        started = isPlaying = false;
        requestedSpeed = appliedSpeed = 1f;
        GSYModel gsyModel = (GSYModel) msg.obj;
        try {
            if (gsyModel.isCache() && cacheManager != null) {
                cacheManager.doCacheLogic(context, mediaPlayer, gsyModel.getUrl(), gsyModel.getMapHeadData(), gsyModel.getCachePath());
            } else {
                mediaPlayer.setDataSource(context, Uri.parse(gsyModel.getUrl()), gsyModel.getMapHeadData());
            }
            mediaPlayer.setLooping(gsyModel.isLooping());
            if (gsyModel.getSpeed() != 1 && gsyModel.getSpeed() > 0) {
                setSpeed(gsyModel.getSpeed());
            }
        } catch (Exception e) {
            e.printStackTrace();
            release();
            return;
        }
        initSuccess(gsyModel);
    }

    @Override
    public void showDisplay(Message msg) {
        if (mediaPlayer == null || release) return;
        Surface requested = (Surface) msg.obj;
        outputDetached = requested == null || !requested.isValid();
        surface = outputDetached ? null : requested;
        bindOutput(outputDetached ? dummySurface : surface);
    }

    private void bindOutput(Surface output) {
        mediaPlayer.setSurface(output);
        /// 目前setSurface会导致暂时失效然后出现播放的情况，关联 #3649
        if (started && !isPlaying && mediaPlayer != null && mediaPlayer.isPlaying()) {
            pause();
        }
    }

    @Override
    public void setSpeed(float speed, boolean soundTouch) {
        setSpeed(speed);
    }

    @Override
    protected void writePlayerVolume(float left, float right) {
        if (release) return;
        try {
            super.writePlayerVolume(left, right);
        } catch (IllegalStateException ignored) {
            // Android MediaPlayer may already have entered the terminal state.
        }
    }

    @Override
    public void releaseSurface() {
        if (surface != null) {
            //surface.release();
            surface = null;
        }
    }

    @Override
    public void release() {
        outputDetached = false;
        surface = null;
        if (mediaPlayer != null) {
            release = true;
            mediaPlayer.release();
            mediaPlayer = null;
        }
        if (dummySurface != null) {
            dummySurface.release();
            dummySurface = null;
        }
        lastTotalRxBytes = 0;
        lastTimeStamp = 0;
    }

    @Override
    public int getBufferedPercentage() {
        return -1;
    }

    @Override
    public long getNetSpeed() {
        if (mediaPlayer != null) {
            return getNetSpeed(context);
        }
        return 0;
    }

    @Override
    public void setSpeedPlaying(float speed, boolean soundTouch) {
        setSpeed(speed);
    }


    @Override
    public void start() {
        if (mediaPlayer != null) {
            mediaPlayer.start();
            started = isPlaying = true;
            setSpeed(requestedSpeed);
        }
    }

    @Override
    public void stop() {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            started = false;
            isPlaying = false;
        }
    }

    @Override
    public void pause() {
        if (mediaPlayer != null) {
            mediaPlayer.pause();
            isPlaying = false;
        }
    }

    @Override
    public int getVideoWidth() {
        if (mediaPlayer != null) {
            return mediaPlayer.getVideoWidth();
        }
        return 0;
    }

    @Override
    public int getVideoHeight() {
        if (mediaPlayer != null) {
            return mediaPlayer.getVideoHeight();
        }
        return 0;
    }

    @Override
    public boolean isPlaying() {
        if (mediaPlayer != null) {
            return mediaPlayer.isPlaying();
        }
        return false;
    }

    @Override
    public void seekTo(long time) {
        if (mediaPlayer != null) {
            mediaPlayer.seekTo(time);
        }
    }

    @Override
    public long getCurrentPosition() {
        if (mediaPlayer != null) {
            return mediaPlayer.getCurrentPosition();
        }
        return 0;
    }

    @Override
    public long getDuration() {
        if (mediaPlayer != null) {
            return mediaPlayer.getDuration();
        }
        return 0;
    }

    @Override
    public int getVideoSarNum() {
        if (mediaPlayer != null) {
            return mediaPlayer.getVideoSarNum();
        }
        return 1;
    }

    @Override
    public int getVideoSarDen() {
        if (mediaPlayer != null) {
            return mediaPlayer.getVideoSarDen();
        }
        return 1;
    }

    @Override
    public boolean isSurfaceSupportLockCanvas() {
        return false;
    }

    private void setSpeed(float speed) {
        // Post-15.0.0 / #3649: nonzero PlaybackParams can restart a paused MediaPlayer.
        if (release || !GSYModel.isValidSpeed(speed)) return;
        requestedSpeed = speed;
        if (!isPlaying || speed == appliedSpeed) return;
        if (mediaPlayer != null && mediaPlayer.getInternalMediaPlayer() != null && mediaPlayer.isPlayable()) {
            try {
                PlaybackParams playbackParams = new PlaybackParams();
                playbackParams.setSpeed(speed);
                mediaPlayer.getInternalMediaPlayer().setPlaybackParams(playbackParams);
                appliedSpeed = speed;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private long getNetSpeed(Context context) {
        if (context == null) {
            return 0;
        }
        long bytes = TrafficStats.getUidRxBytes(context.getApplicationInfo().uid);
        long now = android.os.SystemClock.elapsedRealtime();
        long elapsed = now - lastTimeStamp;
        if (bytes == TrafficStats.UNSUPPORTED || lastTimeStamp == 0 || bytes < lastTotalRxBytes) {
            lastTimeStamp = bytes == TrafficStats.UNSUPPORTED ? 0 : now;
            lastTotalRxBytes = bytes;
            return 0;
        }
        if (elapsed <= 0) return 0;
        long speed = (long) ((bytes - lastTotalRxBytes) * 1000d / elapsed);
        lastTimeStamp = now;
        lastTotalRxBytes = bytes;
        return speed;
    }
}
