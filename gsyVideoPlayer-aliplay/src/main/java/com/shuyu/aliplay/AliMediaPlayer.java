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
import com.shuyu.gsyvideoplayer.ali.AliPlaybackEngine;
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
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

    // 17.0.0. Explicit IMediaPlayer requests own a single SDK engine. The vendor
    // handle is borrowed for clients compiled against the protected field.
    private final Handler main = new Handler(Looper.getMainLooper());
    private AliPlaybackEngine engine;
    private WithVolume volumeManager;
    private PlaybackStartGuard.Permission startPermission;
    private boolean pendingStart, released;
    private float volume = 1f, speed = 1f;
    private int code;
    private Throwable failure;
    private String trace;
    private SurfaceHolder display;
    private boolean screenOn;
    protected Context mAppContext;
    protected Surface mSurface;
    protected AliPlayer mInternalPlayer;
    protected Map<String, String> mHeaders = new HashMap<>();
    protected String mDataSource;
    protected UrlSource mMediaSource;
    protected int mVideoWidth, mVideoHeight;
    protected int audioSessionId = AudioManager.AUDIO_SESSION_ID_GENERATE;
    protected boolean isPreparing = true, isLooping, isPreview;
    private String mOverrideExtension;

    public AliMediaPlayer(Context context) { mAppContext = context.getApplicationContext(); }

    @Override public void setDisplay(SurfaceHolder holder) {
        if (display != null && display != holder) display.setKeepScreenOn(false);
        display = holder;
        if (holder != null) holder.setKeepScreenOn(screenOn);
        setSurface(holder == null ? null : holder.getSurface());
    }
    @Override public void setSurface(Surface value) {
        Surface previous = mSurface;
        mSurface = value != null && value.isValid() ? value : null;
        if (engine != null) {
            engine.setSurface(mSurface);
            // 17.0.0. This bridge has a second decoder looper. A synchronous
            // showDisplay(null) must also wait for the actual SDK producer.
            if (previous != null && previous != mSurface) engine.awaitOutputDetached(previous);
        }
    }
    @Override public void setDataSource(Context context, Uri uri, Map<String, String> headers) throws IOException {
        if (engine != null) throw new IllegalStateException("Reset the session before changing source");
        mHeaders = headers == null ? new HashMap<>() : new HashMap<>(headers);
        mDataSource = uri.toString();
        mMediaSource = new UrlSource();
        mMediaSource.setUri(mDataSource);
    }
    @Override public void setDataSource(String path) throws IOException { setDataSource(mAppContext, Uri.parse(path)); }
    @Override public void setDataSource(Context context, Uri uri) throws IOException { setDataSource(context, uri, null); }
    @Override public void setDataSource(FileDescriptor fd) throws IOException {
        throw new UnsupportedOperationException("Use a content Uri for AliPlayer");
    }
    @Override public String getDataSource() { return mDataSource; }
    public void setDeviceId(String id) { trace = id; }
    public void setOverrideExtension(String overrideExtension) { mOverrideExtension = overrideExtension; }
    void bindStartPermission(PlaybackStartGuard.Permission value) { startPermission = value; }
    @Override public void prepareAsync() {
        if (released || engine != null) throw new IllegalStateException("Session already prepared or released");
        prepareAsyncInternal();
    }
    protected void prepareAsyncInternal() {
        if (mMediaSource == null) throw new IllegalStateException("Missing media source");
        final PlaybackItem item = new PlaybackItem.Builder("ali", mMediaSource.getUri()).headers(mHeaders)
            .looping(isLooping).overrideExtension(mOverrideExtension).build();
        final String traceId = trace;
        final String path = mMediaSource.getCacheFilePath();
        final long size = mMediaSource.getOriginSize();
        code = 0;
        failure = null;
        isPreparing = true;
        final Object attempt = new Object();
        active = attempt;
        // 17.0.0. This bridge accepts provider URIs. Stage grants on the resolver
        // worker and let this attempt's source lease remove the copy on release.
        engine = AliPlaybackEngine.configuredWithPickedFiles(mAppContext, (player, source) -> {
            if (traceId != null && !traceId.isEmpty()) player.setTraceId(traceId);
            if (path != null) source.setCacheFilePath(path);
            if (size > 0) source.setOriginSize(size);
            main.post(() -> {
                if (active == attempt) mInternalPlayer = player;
            });
        });
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onReady(PlaybackItem request) {
                isPreparing = false;
                if (pendingStart) start();
                notifyOnPrepared();
            }
            @Override public void onSeekComplete(PlaybackItem request) { notifyOnSeekComplete(); }
            @Override public void onSeekRejected(PlaybackItem request, Throwable rejected) {
                failure = rejected;
                notifyOnError(IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNSUPPORTED);
            }
            @Override public void onFirstFrame(PlaybackItem request) {
                notifyOnInfo(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
            }
            @Override public void onVideoSizeChanged(PlaybackItem request, int width, int height) {
                mVideoWidth = width;
                mVideoHeight = height;
                notifyOnVideoSizeChanged(width, height, 1, 1);
            }
            @Override public void onEnded(PlaybackItem request) { notifyOnCompletion(); }
            @Override public void onBuffering(PlaybackItem request, boolean active) {
                notifyOnInfo(active ? IMediaPlayer.MEDIA_INFO_BUFFERING_START
                    : IMediaPlayer.MEDIA_INFO_BUFFERING_END, getBufferedPercentage());
            }
            @Override public void onError(PlaybackItem request, Throwable error, boolean preload) {
                failure = error;
                code = error instanceof AliPlaybackException
                    ? ((AliPlaybackException) error).getCode() : IMediaPlayer.MEDIA_ERROR_UNKNOWN;
                mInternalPlayer = null;
                active = null;
                notifyOnError(IMediaPlayer.MEDIA_ERROR_UNKNOWN, code);
            }
        });
        if (mSurface != null && mSurface.isValid()) engine.setSurface(mSurface);
        engine.setVolume(volume, volume);
        engine.setSpeed(speed);
        engine.select(item, 0, false);
    }
    private Object active;
    @Override public void start() {
        pendingStart = engine == null || isPreparing;
        if (!pendingStart) engine.setPlayWhenReady(startPermission == null || startPermission.allowed());
    }
    @Override public void pause() {
        pendingStart = false;
        if (engine != null) engine.setPlayWhenReady(false);
    }
    @Override public void stop() {
        active = null;
        pendingStart = false;
        if (engine != null) {
            engine.release();
            if (mSurface != null) engine.awaitOutputDetached(mSurface);
        }
        engine = null;
        mInternalPlayer = null;
        isPreparing = true;
    }
    @Override public void reset() {
        stop();
        startPermission = null;
        mHeaders.clear();
        mMediaSource = null;
        mDataSource = null;
        mVideoHeight = mVideoWidth = 0;
        setDisplay(null);
    }
    @Override public void release() {
        released = true;
        reset();
        volumeManager = null;
    }
    public Throwable getPrepareFailure() { return failure; }
    public int getLastErrorCode() { return code; }
    @Override public int getVideoWidth() { return mVideoWidth; }
    @Override public int getVideoHeight() { return mVideoHeight; }
    @Override public boolean isPlaying() { return engine != null && engine.isPlaying(); }
    @Override public void seekTo(long ms) {
        if (engine == null) throw new IllegalStateException("Missing session");
        long duration = engine.getDuration();
        engine.seekTo(Math.max(0, duration > 0 ? Math.min(ms, duration) : ms));
    }
    @Override public long getCurrentPosition() { return engine != null ? engine.getCurrentPosition() : 0L; }
    @Override public long getDuration() { return engine != null ? engine.getDuration() : 0L; }
    @Override public int getVideoSarNum() { return 1; }
    @Override public int getVideoSarDen() { return 1; }
    @Override public void setVolumeManager(WithVolume manager) { volumeManager = manager; }
    @Override public void setVolume(float left, float right) {
        if (volumeManager != null) volumeManager.onPlayerVolume(this, left, right);
        else setOutputVolume(left, right);
    }
    @Override public void setOutputVolume(float left, float right) {
        volume = (left + right) / 2f;
        if (engine != null) engine.setVolume(left, right);
    }
    @Override public int getAudioSessionId() { return audioSessionId; }
    @Override public MediaInfo getMediaInfo() {
        MediaInfo info = new MediaInfo();
        info.mMediaPlayerName = "AliPlayer";
        return info;
    }
    @Override public void setScreenOnWhilePlaying(boolean value) {
        screenOn = value;
        if (display != null) display.setKeepScreenOn(value);
    }
    @Override public void setLogEnabled(boolean value) { /* vendor logging is process-wide */ }
    @Override public boolean isPlayable() { return !released; }
    @Override public void setAudioStreamType(int value) { /* managed by the SDK */ }
    @Override public void setKeepInBackground(boolean value) { /* controlled by the session owner */ }
    @Override public void setWakeMode(Context context, int mode) { setScreenOnWhilePlaying(mode != 0); }
    @Override public void setLooping(boolean value) {
        isLooping = value;
        if (engine != null) engine.setLooping(value);
    }
    @Override public boolean isLooping() { return isLooping; }
    @Override public ITrackInfo[] getTrackInfo() {
        if (engine == null) return new ITrackInfo[0];
        java.util.List<TrackSelection.Track> tracks = engine.tracks();
        ITrackInfo[] result = new ITrackInfo[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            TrackSelection.Track track = tracks.get(i);
            tv.danmaku.ijk.media.player.IjkMediaMeta.IjkStreamMeta metadata =
                new tv.danmaku.ijk.media.player.IjkMediaMeta.IjkStreamMeta(i);
            metadata.mMeta = new android.os.Bundle();
            metadata.mLanguage = track.language;
            metadata.mCodecLongName = track.label;
            tv.danmaku.ijk.media.player.misc.IjkTrackInfo info = new tv.danmaku.ijk.media.player.misc.IjkTrackInfo(metadata);
            info.setTrackType(track.type == TrackSelection.AUDIO ? ITrackInfo.MEDIA_TRACK_TYPE_AUDIO
                : track.type == TrackSelection.VIDEO ? ITrackInfo.MEDIA_TRACK_TYPE_VIDEO : ITrackInfo.MEDIA_TRACK_TYPE_SUBTITLE);
            result[i] = info;
        }
        return result;
    }
    public void setPreview(boolean preview) { isPreview = preview; }
    public boolean isPreview() { return isPreview; }
    public void setSpeed(@Size(min = 0) float value) {
        if (!GSYModel.isValidSpeed(value)) return;
        if (engine != null) engine.setSpeed(value);
        speed = value;
    }
    public float getSpeed() { return speed; }
    public int getBufferedPercentage() {
        return engine == null ? 0 : Math.max(0, engine.getBufferedPercentage());
    }
    public long getNetSpeed() { return engine == null ? 0L : engine.getNetSpeed(); }
}
