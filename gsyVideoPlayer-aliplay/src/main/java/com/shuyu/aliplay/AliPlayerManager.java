package com.shuyu.aliplay;

import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.PlaybackStartGuard;

import java.util.List;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * 阿里播放器
 * Created by https://github.com/iuhni on 2022/05/16.
 * @link https://github.com/CarGuo/GSYVideoPlayer/issues/3575
 */
public class AliPlayerManager extends BasePlayerManager.WithVolume implements PlaybackStartGuard {

    private Context context;

    private AliMediaPlayer mediaPlayer;

    private Surface surface;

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
        // 17.0.0. Direct callers can reuse a manager for a subsequent source.
        if (mediaPlayer != null) release();
        this.context = context.getApplicationContext();
        mediaPlayer = new AliMediaPlayer(context);
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);

        GSYModel gsyModel = (GSYModel) msg.obj;
        try {
            mediaPlayer.setLooping(gsyModel.isLooping());
            mediaPlayer.setOverrideExtension(gsyModel.getOverrideExtension());
            mediaPlayer.setPreview(gsyModel.getMapHeadData() != null && gsyModel.getMapHeadData().size() > 0);
            if (gsyModel.isCache() && cacheManager != null) {
                cacheManager.doCacheLogic(context, mediaPlayer, gsyModel.getUrl(), gsyModel.getMapHeadData(), gsyModel.getCachePath());
            } else {
                mediaPlayer.setDataSource(context, Uri.parse(gsyModel.getUrl()), gsyModel.getMapHeadData());
            }
            if (gsyModel.getSpeed() != 1 && gsyModel.getSpeed() > 0) {
                mediaPlayer.setSpeed(gsyModel.getSpeed());
            }
        } catch (Exception e) {
            android.util.Log.w("GSY", "Player operation failed: " + e.getClass().getSimpleName());
            release();
            return;
        }
        initSuccess(gsyModel);
    }

    @Override
    public void showDisplay(final Message msg) {
        if (mediaPlayer == null) {
            return;
        }
        if (msg.obj == null) {
            surface = null;
            mediaPlayer.setSurface(null);
        } else {
            Surface holder = (Surface) msg.obj;
            surface = holder;
            mediaPlayer.setSurface(holder);
        }
    }

    @Override
    public void setPlayerInitSuccessListener(IPlayerInitSuccessListener listener) {
        super.setPlayerInitSuccessListener(listener);
    }

    @Override
    public void setSpeed(final float speed, final boolean soundTouch) {
        if (mediaPlayer != null) {
            try {
                mediaPlayer.setSpeed(speed);
            } catch (Exception e) {
                android.util.Log.w("GSY", "Player operation failed: " + e.getClass().getSimpleName());
            }
        }
    }

    @Override
    public void releaseSurface() {
        // 17.0.0. Detach this manager's output in the engine as well. Another
        // window may already have installed a replacement via the raw player.
        Surface previous = surface;
        surface = null;
        if (previous != null && mediaPlayer != null && mediaPlayer.mSurface == previous) {
            mediaPlayer.setSurface(null);
        }
    }

    @Override
    public void release() {
        surface = null;
        if (mediaPlayer != null) {
            mediaPlayer.setSurface(null);
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }

    @Override
    public int getBufferedPercentage() {
        if (mediaPlayer != null) {
            return mediaPlayer.getBufferedPercentage();
        }
        return 0;
    }

    @Override
    public long getNetSpeed() {
        if (mediaPlayer != null) {
            return mediaPlayer.getNetSpeed();
        }
        return 0;
    }

    @Override
    public void setSpeedPlaying(float speed, boolean soundTouch) {
        setSpeed(speed, soundTouch);
    }

    @Override
    public boolean isSurfaceSupportLockCanvas() {
        return false;
    }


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


    /** 17.0.0. Session clients skip IMediaPlayer allocation and the native IJK runtime. */
    @Override public android.os.Looper requiredLooper() { return android.os.Looper.getMainLooper(); }

    @Override public com.shuyu.gsyvideoplayer.core.PlaybackEngine.Factory sessionFactory() {
        return com.shuyu.gsyvideoplayer.ali.AliPlaybackEngine::new;
    }
}
