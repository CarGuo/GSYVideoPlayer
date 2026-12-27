package com.shuyu.aliplay;

import android.content.Context;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager.WithVolume;
import com.shuyu.gsyvideoplayer.player.PlaybackStartGuard;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.annotation.Size;

import com.aliyun.player.AliPlayer;
import com.aliyun.player.AliPlayerFactory;
import com.aliyun.player.IPlayer;
import com.aliyun.player.nativeclass.PlayerConfig;
import com.aliyun.player.bean.InfoBean;
import com.aliyun.player.bean.InfoCode;
import com.aliyun.player.source.UrlSource;

import java.io.FileDescriptor;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import tv.danmaku.ijk.media.player.AbstractMediaPlayer;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.MediaInfo;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;

/**
 * 阿里播放器
 * Created by https://github.com/iuhni on 2022/05/16.
 * @link https://github.com/CarGuo/GSYVideoPlayer/issues/3575
 */
public class AliMediaPlayer extends AbstractMediaPlayer implements WithVolume.Controlled {

    private String TAG = AliMediaPlayer.class.getSimpleName();

    protected Context mAppContext;
    protected Surface mSurface;
    protected AliPlayer mInternalPlayer;
    protected Map<String, String> mHeaders = new HashMap<>();
    protected String mDataSource;
    protected UrlSource mMediaSource;
    protected int mVideoWidth;
    protected int mVideoHeight;

    //原视频的buffered
    private long mVideoBufferedPosition = 0;
    //原视频的currentPosition
    private long mCurrentPosition = 0;

    public AliMediaPlayer(Context context) {
        mAppContext = context.getApplicationContext();
    }

    @Override
    public void setDisplay(SurfaceHolder sh) {
        if (sh == null)
            setSurface(null);
        else
            setSurface(sh.getSurface());
    }

    @Override
    public void setSurface(Surface surface) {
        mSurface = surface != null && surface.isValid() ? surface : null;
        if (mInternalPlayer != null) mInternalPlayer.setSurface(mSurface);
    }

    @Override
    public void setDataSource(Context context, Uri uri, Map<String, String> headers) throws IOException, IllegalArgumentException, SecurityException, IllegalStateException {
        // Post-15.0.0: preserve the map shared with the source factory, never reuse old headers.
        Map<String, String> snapshot = headers == null ? null : new HashMap<>(headers);
        mHeaders.clear();
        if (snapshot != null) mHeaders.putAll(snapshot);
        mDataSource = uri.toString();
        UrlSource urlSource = new UrlSource();
        urlSource.setUri(uri.toString());//播放地址，可以是第三方点播地址，或阿里云直播服务中的拉流地址。
        mMediaSource = urlSource;
    }

    @Override
    public void setDataSource(String path) throws IOException, IllegalArgumentException, SecurityException, IllegalStateException {
        setDataSource(mAppContext, Uri.parse(path));
    }

    @Override
    public void setDataSource(Context context, Uri uri) throws IOException, IllegalArgumentException, SecurityException, IllegalStateException {
        setDataSource(context, uri, null);
    }


    @Override
    public void setDataSource(FileDescriptor fd) throws IOException, IllegalArgumentException, IllegalStateException {
        throw new UnsupportedOperationException("no support");
    }


    @Override
    public String getDataSource() {
        return mDataSource;
    }

    @Override
    public void prepareAsync() throws IllegalStateException {
        if (mInternalPlayer != null || pendingPrepare != null)
            throw new IllegalStateException("can't prepare a prepared player");
        prepareAsyncInternal();

        isWaitOnSeekComplete = false;
    }

    private PlaybackStartGuard.Permission startPermission;
    private boolean pendingStart;

    void bindStartPermission(PlaybackStartGuard.Permission permission) {
        startPermission = permission;
    }

    @Override
    public void start() throws IllegalStateException {
        if (mInternalPlayer == null || isPreparing) {
            pendingStart = true;
            return;
        }
        mInternalPlayer.start();
    }

    @Override
    public void stop() throws IllegalStateException {
        pendingStart = false;
        cancelPreparation();
        isWaitOnSeekComplete = false;
        if (mInternalPlayer == null)
            return;
        mInternalPlayer.stop();
    }

    @Override
    public void pause() throws IllegalStateException {
        pendingStart = false;
        if (mInternalPlayer == null)
            return;
        mInternalPlayer.pause();
    }

    @Override
    public void setScreenOnWhilePlaying(boolean screenOn) {

    }

    @Override
    public int getVideoWidth() {
        return mVideoWidth;
    }

    @Override
    public int getVideoHeight() {
        return mVideoHeight;
    }

    @Override
    public boolean isPlaying() {
        if (mInternalPlayer == null) {
            return false;
        }

        return mPlayState == IPlayer.started;
    }

    /**
     * 是否等待Seek完成
     */
    private boolean isWaitOnSeekComplete = false;

    @Override
    public void seekTo(long msec) throws IllegalStateException {
        if (mInternalPlayer == null) {
            // 16.0.0: 让 Manager 结算当前定位，不能静默留下无法完成的等待。
            throw new IllegalStateException("AliPlayer is not initialized");
        }

        if (msec < 0) {
            notifyOnSeekComplete();
            return;
        }
        long duration = getDuration();
        if (duration > 0 && msec > duration) {
            msec = duration;
        }

        isWaitOnSeekComplete = true;
        long previous = mCurrentPosition;
        mCurrentPosition = msec;
        try {
            mInternalPlayer.seekTo(msec);
        } catch (RuntimeException failure) {
            isWaitOnSeekComplete = false;
            mCurrentPosition = previous;
            throw new IllegalStateException("AliPlayer rejected seek", failure);
        }
    }

    @Override
    public long getCurrentPosition() {
        if (mInternalPlayer == null)
            return 0;
        return mCurrentPosition;
    }

    @Override
    public long getDuration() {
        if (mInternalPlayer == null)
            return 0;
        return mInternalPlayer.getDuration();
    }

    @Override
    public int getVideoSarNum() {
        return 1;
    }

    @Override
    public int getVideoSarDen() {
        return 1;
    }

    @Override
    public void reset() {
        pendingStart = false;
        startPermission = null;
        cancelPreparation();
        AliPlayer previous = mInternalPlayer;
        mInternalPlayer = null;
        if (previous != null) previous.release();
        mMediaSource = null;
        mHeaders.clear();
        mCurrentPosition = mVideoBufferedPosition = 0;
        netSpeedLong = 0;
        isPreparing = true;
        isWaitOnSeekComplete = false;
        mSurface = null;
        mDataSource = null;
        mVideoWidth = 0;
        mVideoHeight = 0;
        mPlayState = IPlayer.unknow;
    }

    @Override
    public void release() {
        reset();
    }

    private WithVolume volumeManager;

    @Override
    public void setVolumeManager(WithVolume manager) {
        volumeManager = manager;
    }

    @Override
    public void setVolume(float leftVolume, float rightVolume) {
        if (volumeManager != null) volumeManager.onPlayerVolume(this, leftVolume, rightVolume);
        else setOutputVolume(leftVolume, rightVolume);
    }

    @Override
    public void setOutputVolume(float leftVolume, float rightVolume) {
        requestedVolume = (leftVolume + rightVolume) / 2;
        if (mInternalPlayer != null) mInternalPlayer.setVolume(requestedVolume);
    }

    protected int audioSessionId = AudioManager.AUDIO_SESSION_ID_GENERATE;

    @Override
    public int getAudioSessionId() {
        return audioSessionId;
    }

    @Override
    public MediaInfo getMediaInfo() {
        return null;
    }

    @Override
    public void setLogEnabled(boolean enable) {

    }

    @Override
    public boolean isPlayable() {
        return false;
    }

    @Override
    public void setAudioStreamType(int streamtype) {

    }

    @Override
    public void setKeepInBackground(boolean keepInBackground) {

    }

    @Override
    public void setWakeMode(Context context, int mode) {

    }

    protected boolean isLooping = false;

    @Override
    public void setLooping(boolean looping) {
        isLooping = looping;
        if (mInternalPlayer != null) mInternalPlayer.setLoop(looping);
    }

    @Override
    public boolean isLooping() {
        return isLooping;
    }

    @Override
    public ITrackInfo[] getTrackInfo() {
        return new ITrackInfo[0];
    }


    private String deviceId;

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }


    // Post-15.0.0: queued creation and all SDK callbacks are scoped to one player.
    private Handler prepareHandler;
    private Runnable pendingPrepare;
    private float requestedVolume = 1f;
    private float requestedSpeed = 1f;
    private Throwable prepareFailure;
    private int lastErrorCode;

    public Throwable getPrepareFailure() { return prepareFailure; }
    public int getLastErrorCode() { return lastErrorCode; }

    private void cancelPreparation() {
        if (pendingPrepare != null) prepareHandler.removeCallbacks(pendingPrepare);
        pendingPrepare = null;
        prepareHandler = null;
    }

    protected void prepareAsyncInternal() {
        Looper looper = Looper.myLooper();
        prepareHandler = new Handler(looper == null ? Looper.getMainLooper() : looper);
        pendingPrepare = new Runnable() {
            @Override public void run() {
                if (pendingPrepare != this) return;
                cancelPreparation();
                prepareFailure = null;
                lastErrorCode = 0;
                try {
                    if (mMediaSource == null) throw new IllegalStateException("Missing media source");
                    AliPlayer player = AliPlayerFactory.createAliPlayer(mAppContext);
                    mInternalPlayer = player;
                    if (mSurface != null && mSurface.isValid()) player.setSurface(mSurface);
                    if (deviceId != null && !deviceId.isEmpty()) player.setTraceId(deviceId);
                    if (!mHeaders.isEmpty()) {
                        PlayerConfig config = player.getConfig();
                        if (config != null) {
                            String[] headers = new String[mHeaders.size()];
                            int i = 0;
                            for (Map.Entry<String, String> entry : mHeaders.entrySet()) {
                                headers[i++] = entry.getKey() + ":" + entry.getValue();
                            }
                            config.setCustomHeaders(headers);
                            player.setConfig(config);
                        }
                    }
                    attachListeners(player);
                    player.setLoop(isLooping);
                    player.setVolume(requestedVolume);
                    player.setSpeed(requestedSpeed);
                    player.setDataSource(mMediaSource);
                    player.prepare();
                } catch (RuntimeException | LinkageError failure) {
                    prepareFailure = failure;
                    release();
                    notifyOnError(IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
                }
            }
        };
        if (!prepareHandler.post(pendingPrepare)) {
            cancelPreparation();
            throw new IllegalStateException("Player looper has stopped");
        }
    }

    protected boolean isPreview = false;

    /**
     * 是否需要带上header
     * setDataSource之前生效
     */
    public void setPreview(boolean preview) {
        isPreview = preview;
    }

    public boolean isPreview() {
        return isPreview;
    }


    /**
     * 倍速播放
     *
     * @param speed 倍速播放，默认为1
     */
    public void setSpeed(@Size(min = 0) float speed) {
        if (!GSYModel.isValidSpeed(speed)) return;
        requestedSpeed = speed;
        if (mInternalPlayer != null) {
            mInternalPlayer.setSpeed(speed);
        }
    }

    public float getSpeed() {
        return mInternalPlayer == null ? requestedSpeed : mInternalPlayer.getSpeed();
    }

    public int getBufferedPercentage() {
        if (mInternalPlayer == null) {
            return 0;
        }
        int percent = 0;
        if (getDuration() > 0) {
            percent = (int) ((float) mVideoBufferedPosition / getDuration() * 100f);
        }
        //Log.e(TAG, "getBufferedPercentage percent = " + percent + " mVideoBufferedPosition = " + mVideoBufferedPosition + " getDuration = " + getDuration());
        return percent;
    }


    protected boolean isPreparing = true;

    private void attachListeners(final AliPlayer player) {
        player.setOnPreparedListener(() -> {
            if (mInternalPlayer == player && isPreparing) {
                isPreparing = false;
                boolean startNow = pendingStart;
                pendingStart = false;
                if (startNow && (startPermission == null || startPermission.allowed())) {
                    player.start();
                }
                notifyOnPrepared();
            }
        });
        player.setOnRenderingStartListener(() -> {
            if (mInternalPlayer == player) notifyOnInfo(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
        });
        player.setOnErrorListener(error -> {
            if (mInternalPlayer != player) return;
            isWaitOnSeekComplete = false;
            lastErrorCode = error == null || error.getCode() == null
                    ? IMediaPlayer.MEDIA_ERROR_UNKNOWN : error.getCode().getValue();
            notifyOnError(IMediaPlayer.MEDIA_ERROR_UNKNOWN, lastErrorCode);
        });
        player.setOnInfoListener(info -> {
            if (mInternalPlayer == player) sourceVideoPlayerInfo(info);
        });
        player.setOnLoadingStatusListener(new IPlayer.OnLoadingStatusListener() {
            @Override public void onLoadingBegin() {
                if (mInternalPlayer == player) notifyOnInfo(IMediaPlayer.MEDIA_INFO_BUFFERING_START, 0);
            }
            @Override public void onLoadingProgress(int percent, float netSpeed) {}
            @Override public void onLoadingEnd() {
                if (mInternalPlayer == player) notifyOnInfo(IMediaPlayer.MEDIA_INFO_BUFFERING_END, 0);
            }
        });
        player.setOnStateChangedListener(state -> {
            if (mInternalPlayer == player) mPlayState = state;
        });
        player.setOnCompletionListener(() -> {
            if (mInternalPlayer == player) notifyOnCompletion();
        });
        player.setOnVideoSizeChangedListener((width, height) -> {
            if (mInternalPlayer != player) return;
            mVideoWidth = width;
            mVideoHeight = height;
            notifyOnVideoSizeChanged(width, height, 1, 1);
        });
        player.setOnSeekCompleteListener(() -> {
            if (mInternalPlayer != player || !isWaitOnSeekComplete) return;
            isWaitOnSeekComplete = false;
            notifyOnSeekComplete();
        });
    }

    private long netSpeedLong = 0;

    /**
     * 原视频Info
     */
    private void sourceVideoPlayerInfo(InfoBean infoBean) {
        if (isWaitOnSeekComplete) {
            return;
        }
        if (infoBean.getCode() == InfoCode.CurrentDownloadSpeed) {
            // Aliyun InfoCode.CurrentDownloadSpeed is reported in bits/s (bps); normalize to B/s.
            netSpeedLong = Math.max(0L, infoBean.getExtraValue()) / 8L;
            //Log.e(TAG, "sourceVideoPlayerInfo CurrentDownloadSpeed = " + netSpeedLong);
        } else if (infoBean.getCode() == InfoCode.BufferedPosition) {
            //更新bufferedPosition
            mVideoBufferedPosition = infoBean.getExtraValue();
        } else if (infoBean.getCode() == InfoCode.CurrentPosition) {
            //更新currentPosition
            mCurrentPosition = infoBean.getExtraValue();
        }
    }

    public long getNetSpeed() {
        return netSpeedLong;
    }


    private int mPlayState = IPlayer.unknow;
}
