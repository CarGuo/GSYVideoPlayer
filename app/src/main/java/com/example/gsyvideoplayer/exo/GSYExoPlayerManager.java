package com.example.gsyvideoplayer.exo;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.Message;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.SurfaceView;

import androidx.annotation.RequiresApi;
import androidx.media3.exoplayer.video.PlaceholderSurface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;

import java.util.List;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * Created by guoshuyu on 2018/5/16.
 * 自定义player管理器，装载自定义exo player，实现无缝切换效果
 */
public class GSYExoPlayerManager extends BasePlayerManager.WithVolume {
    private static final String SURFACE_CONTROL_NAME = "surfacedemo";

    private Context appContext;

    private GSYExo2MediaPlayer mediaPlayer;

    private Surface surface;

    private PlaceholderSurface dummySurface;
    private SurfaceControl surfaceControl;
    private Surface videoSurface;

    @Override
    public IMediaPlayer getMediaPlayer() {
        return mediaPlayer;
    }

    @Override
    public void initVideoPlayer(Context context, Message msg, List<VideoOptionModel> optionModelList, ICacheManager cacheManager) {
        this.appContext = context.getApplicationContext();
        mediaPlayer = new GSYExo2MediaPlayer(context);
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        try {
            // 16.0.0: setDataSource 立即为每个条目创建 MediaSource，目录及请求选项必须先就位。
            GSYExoModel model = (GSYExoModel) msg.obj;
            mediaPlayer.setLooping(model.isLooping());
            mediaPlayer.setOverrideExtension(model.getOverrideExtension());
            mediaPlayer.setCacheDir(model.getCachePath());
            mediaPlayer.setCache(model.isCache());
            mediaPlayer.setPreview(model.getMapHeadData() != null && !model.getMapHeadData().isEmpty());
            mediaPlayer.setDataSource(model.getUrls(), model.getMapHeadData(), model.index, model.isCache());
            if (model.getSpeed() != 1 && model.getSpeed() > 0) {
                mediaPlayer.setSpeed(model.getSpeed(), 1);
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                surfaceControl = new SurfaceControl.Builder().setName(SURFACE_CONTROL_NAME)
                    .setBufferSize(0, 0).build();
                // 15.0.0 之后：成员持有输出直到 release，避免同名局部变量泄漏。
                videoSurface = new Surface(surfaceControl);
                mediaPlayer.setSurface(videoSurface);
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Exo playlist initialization failed", failure);
        }
        initSuccess((GSYExoModel) msg.obj);
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    static final class Output {
        final SurfaceControl parent;
        final int width;
        final int height;

        Output(SurfaceView view) {
            parent = view.getSurfaceControl();
            width = view.getWidth();
            height = view.getHeight();
        }
    }

    @Override
    public void showDisplay(Message msg) {
        if (mediaPlayer == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && msg.obj instanceof Output) {
            Output output = (Output) msg.obj;
            if (output.parent == null || !output.parent.isValid()) return;
            mediaPlayer.setSurface(videoSurface);
            reparent(output);
        } else if (msg.obj == null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && surfaceControl != null) reparent(null);
            if (dummySurface == null && appContext != null) {
                try {
                    dummySurface = PlaceholderSurface.newInstanceV17(appContext, false);
                } catch (RuntimeException unavailable) {
                    dummySurface = null;
                }
            }
            mediaPlayer.setSurface(dummySurface);
        } else {
            surface = (Surface) msg.obj;
            mediaPlayer.setSurface(surface);
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private void reparent(Output output) {
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            transaction.reparent(surfaceControl, output == null ? null : output.parent)
                .setBufferSize(surfaceControl, output == null ? 0 : output.width, output == null ? 0 : output.height)
                .setVisibility(surfaceControl, output != null)
                .apply();
        }
    }

    @Override
    public void setSpeed(float speed, boolean soundTouch) {
        //很遗憾，EXO2的setSpeed只能在播放前生效
        //Debuger.printfError("很遗憾，目前EXO2的setSpeed只能在播放前设置生效");
        if (mediaPlayer != null) {
            try {
                mediaPlayer.setSpeed(speed, 1);
            } catch (Exception e) {
                e.printStackTrace();
            }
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
        if (mediaPlayer != null) {
            mediaPlayer.setSurface(null);
            mediaPlayer.release();
            mediaPlayer = null;
        }
        if (dummySurface != null) {
            dummySurface.release();
            dummySurface = null;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && surfaceControl != null) {
            surfaceControl.release();
            surfaceControl = null;
        }
        if (videoSurface != null) {
            videoSurface.release();
            videoSurface = null;
        }
    }

    @Override
    public int getBufferedPercentage() {
        return -1;
    }

    /**
     * 上一集
     */
    public void previous() {
        if (mediaPlayer == null) {
            return;
        }
        mediaPlayer.previous();
    }

    /**
     * 下一集
     */
    public void next() {
        if (mediaPlayer == null) {
            return;
        }
        mediaPlayer.next();
    }

    public List<GSYExo2MediaPlayer.VideoTrackInfo> getVideoTrackInfoList() {
        if (mediaPlayer == null) {
            return null;
        }
        return mediaPlayer.getVideoTrackInfoList();
    }

    public boolean clearVideoTrackOverride() {
        return mediaPlayer != null && mediaPlayer.clearVideoTrackOverride();
    }

    public boolean setVideoTrackOverride(int groupIndex, int trackIndex) {
        return mediaPlayer != null && mediaPlayer.setVideoTrackOverride(groupIndex, trackIndex);
    }

    @Override
    public long getNetSpeed() {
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
}
