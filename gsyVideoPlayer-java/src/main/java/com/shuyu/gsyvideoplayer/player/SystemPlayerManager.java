package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.media.AudioManager;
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
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.StreamDataSourceProvider;

import java.io.IOException;
import java.util.List;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * Android 系统播放器适配。设备状态与异步重备由 SystemMediaPlayer 管理。
 * Created by guoshuyu on 2018/1/11.
 */

public class SystemPlayerManager extends BasePlayerManager.WithVolume implements PlaybackStartGuard {

    private Context context;

    private SystemMediaPlayer mediaPlayer;
    private StreamDataSourceProvider stream;

    private Surface surface;

    private boolean release;

    private long lastTotalRxBytes = 0;

    private long lastTimeStamp = 0;

    private PlaceholderSurface dummySurface;
    private boolean outputDetached;


    @Override
    public void bindStartPermission(Permission permission) {
        if (mediaPlayer != null) mediaPlayer.bindStartPermission(permission);
    }

    @Override
    public IMediaPlayer getMediaPlayer() {
        return mediaPlayer;
    }

    @Override
    public void initVideoPlayer(Context context, Message msg, List<VideoOptionModel> optionModelList, ICacheManager cacheManager) {
        this.context = context.getApplicationContext();
        mediaPlayer = new SystemMediaPlayer();
        outputDetached = false;
        surface = null;
        release = false;
        if (dummySurface == null) {
            // Post-15.0.0 / R02: create on EGL's owner without blocking prepare. A late
            // placeholder must not replace a real output or revive a released player.
            SystemMediaPlayer owner = mediaPlayer;
            Looper looper = Looper.myLooper();
            PlaceholderSurface.createAsync(new Handler(looper != null ? looper : Looper.getMainLooper()), ready -> {
                if (ready == null) return;
                if (release || owner != mediaPlayer) {
                    ready.release();
                    return;
                }
                if (outputDetached && mediaPlayer.hasOutput(null)) {
                    try {
                        mediaPlayer.setSurface(ready);
                    } catch (IllegalStateException ignored) {
                        ready.release();
                        return;
                    }
                }
                dummySurface = ready;
            });
        }
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        GSYModel gsyModel = (GSYModel) msg.obj;
        try {
            // Post-16.0.0: stream requests have no URL. Read on demand through
            // Android MediaDataSource, bypassing both URI parsing and the HTTP proxy.
            if (gsyModel.getVideoBufferedInputStream() != null) {
                stream = new StreamDataSourceProvider(gsyModel.getVideoBufferedInputStream(), this.context.getCacheDir());
                mediaPlayer.setDataSource(stream);
            } else if (gsyModel.isCache() && cacheManager != null) {
                cacheManager.doCacheLogic(context, mediaPlayer, gsyModel.getUrl(), gsyModel.getMapHeadData(), gsyModel.getCachePath());
            } else {
                mediaPlayer.setDataSource(context, Uri.parse(gsyModel.getUrl()), gsyModel.getMapHeadData());
            }
            mediaPlayer.setLooping(gsyModel.isLooping());
            if (gsyModel.getSpeed() != 1 && gsyModel.getSpeed() > 0) {
                mediaPlayer.setSpeed(gsyModel.getSpeed());
            }
        } catch (Exception e) {
            Debuger.printfWarning("System data source failed: " + e.getClass().getSimpleName());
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
        mediaPlayer.setSurface(outputDetached ? dummySurface : surface);
    }

    @Override
    public void setSpeed(float speed, boolean soundTouch) {
        if (mediaPlayer != null) mediaPlayer.setSpeed(speed);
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
        // 17.0.0. Detach from the platform too. A raw adapter call may already
        // have installed another output while this manager owned its old window.
        Surface previous = surface;
        surface = null;
        if (previous == null || mediaPlayer == null || !mediaPlayer.hasOutput(previous)) return;
        outputDetached = true;
        mediaPlayer.setSurface(dummySurface);
    }

    @Override
    public void release() {
        outputDetached = false;
        surface = null;
        release = true;
        try {
            // Let an outstanding readAt exit before native release waits for its reader.
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException e) {
                    Debuger.printfWarning("System stream close failed");
                }
            }
        } finally {
            stream = null;
            try {
                if (mediaPlayer != null) mediaPlayer.release();
            } finally {
                mediaPlayer = null;
                if (dummySurface != null) {
                    dummySurface.release();
                    dummySurface = null;
                }
                lastTotalRxBytes = 0;
                lastTimeStamp = 0;
            }
        }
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
        if (mediaPlayer != null) mediaPlayer.setSpeed(speed);
    }


    @Deprecated
    @Override public boolean canRestartAfterStop() { return true; }

    @Override
    public void start() {
        if (mediaPlayer != null) {
            mediaPlayer.start();
        }
    }

    @Override
    public void stop() {
        if (mediaPlayer != null) {
            mediaPlayer.stop();
        }
    }

    @Override
    public void pause() {
        if (mediaPlayer != null) {
            mediaPlayer.pause();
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

    @Override public com.shuyu.gsyvideoplayer.core.PlaybackEngine.Factory sessionFactory() {
        return com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine::new;
    }
}
