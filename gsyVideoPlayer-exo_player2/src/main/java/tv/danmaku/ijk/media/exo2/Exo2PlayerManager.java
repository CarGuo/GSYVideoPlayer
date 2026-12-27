package tv.danmaku.ijk.media.exo2;

import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Message;
import android.view.Surface;

import androidx.annotation.Nullable;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.video.PlaceholderSurface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.PlaybackStartGuard;

import java.util.List;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * EXOPlayer2
 * Created by guoshuyu on 2018/1/11.
 */

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class Exo2PlayerManager extends BasePlayerManager.WithVolume implements PlaybackStartGuard {


    private IjkExo2MediaPlayer mediaPlayer;

    private Surface surface;

    private PlaceholderSurface dummySurface;
    private Context appContext;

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
        appContext = context.getApplicationContext();
        mediaPlayer = new IjkExo2MediaPlayer(context);
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        GSYModel gsyModel = (GSYModel) msg.obj;
        try {
            mediaPlayer.setLooping(gsyModel.isLooping());
            mediaPlayer.setPreview(gsyModel.getMapHeadData() != null && gsyModel.getMapHeadData().size() > 0);
            mediaPlayer.setOverrideExtension(gsyModel.getOverrideExtension());
            if (gsyModel.isCache() && cacheManager != null) {
                cacheManager.doCacheLogic(context, mediaPlayer, gsyModel.getUrl(), gsyModel.getMapHeadData(), gsyModel.getCachePath());
            } else {
                mediaPlayer.setCache(gsyModel.isCache());
                mediaPlayer.setCacheDir(gsyModel.getCachePath());
                mediaPlayer.setDataSource(context, Uri.parse(gsyModel.getUrl()), gsyModel.getMapHeadData());
            }
            if (mediaPlayer.getMediaSource() == null) {
                release();
                return;
            }
            if (gsyModel.getSpeed() != 1 && gsyModel.getSpeed() > 0) {
                mediaPlayer.setSpeed(gsyModel.getSpeed(), 1);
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
            if (surface != null) {
                if (dummySurface == null && appContext != null) {
                    try {
                        dummySurface = PlaceholderSurface.newInstanceV17(appContext, false);
                    } catch (RuntimeException unavailable) {
                        dummySurface = null;
                    }
                }
                mediaPlayer.setSurface(dummySurface);
            } else {
                mediaPlayer.setSurface(null);
            }
        } else {
            Surface holder = (Surface) msg.obj;
            surface = holder;
            mediaPlayer.setSurface(holder);
        }
    }

    @Override
    public void setSpeed(final float speed, final boolean soundTouch) {
        if (mediaPlayer != null) {
            try {
                mediaPlayer.setSpeed(speed, 1);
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
        if (dummySurface != null) {
            dummySurface.release();
            dummySurface = null;
        }
        appContext = null;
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
            return mediaPlayer.getTransferBytesPerSecond();
        }
        return 0;
    }


    @Override
    public void setSpeedPlaying(float speed, boolean soundTouch) {
        setSpeed(speed, soundTouch);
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
    public boolean isActuallyPlaying() {
        return mediaPlayer != null && mediaPlayer.isActuallyPlaying();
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


    /**
     * 设置seek 的临近帧。
     **/
    public void setSeekParameter(@Nullable SeekParameters seekParameters) {
        if (mediaPlayer != null) {
            mediaPlayer.setSeekParameter(seekParameters);
        }
    }

    /** 17.0.0. Session clients skip IMediaPlayer allocation and the native IJK runtime. */
    @Override public android.os.Looper requiredLooper() { return android.os.Looper.getMainLooper(); }

    @Override public com.shuyu.gsyvideoplayer.core.PlaybackEngine.Factory sessionFactory() {
        return app -> new com.shuyu.gsyvideoplayer.media3.Media3Engine(app, ExoSourceManager.getExoMediaSourceInterceptListener());
    }
}
