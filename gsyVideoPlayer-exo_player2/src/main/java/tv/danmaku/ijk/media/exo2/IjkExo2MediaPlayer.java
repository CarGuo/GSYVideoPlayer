package tv.danmaku.ijk.media.exo2;


import static androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK;

import android.content.Context;
import com.shuyu.gsyvideoplayer.media3.Media3Engine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager.WithVolume;
import com.shuyu.gsyvideoplayer.player.PlaybackStartGuard;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.Size;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.trackselection.MappingTrackSelector;


import java.io.File;
import java.io.FileDescriptor;
import java.util.HashMap;
import java.util.Map;

import tv.danmaku.ijk.media.exo2.demo.EventLogger;
import tv.danmaku.ijk.media.player.AbstractMediaPlayer;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.MediaInfo;
import tv.danmaku.ijk.media.player.misc.IjkTrackInfo;


/**
 * Created by guoshuyu on 2018/1/10.
 * 17.0.0. Optional IMediaPlayer surface over one Media3Engine. The protected player
 * is a borrowed reference for analytics, custom bindings and compiled subclasses.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class IjkExo2MediaPlayer extends AbstractMediaPlayer implements Player.Listener, AnalyticsListener, WithVolume.Controlled {

    public static int ON_POSITION_DISCOUNTINUITY = 2702;

    private Session engine;
    private boolean logEnabled;
    private SeekParameters seekPreference;
    private SurfaceHolder display;
    private boolean keepScreen;
    private int wakeMode = C.WAKE_MODE_NONE;

    private final class Session extends Media3Engine {
        Session(Context app, DefaultRenderersFactory renderers, LoadControl load, MappingTrackSelector selector) {
            super(app, renderers, null, false, load, selector);
        }
        ExoPlayer player() { return sessionPlayer(); }
        void prepare(boolean startNow) {
            String url = mDataSource != null ? mDataSource : mMediaSource.getMediaItem().mediaId;
            PlaybackItem request = new PlaybackItem.Builder("source", url.isEmpty() ? "media3://source" : url)
                .headers(mHeaders).cache(isCache).cacheDir(mCacheDir).looping(isLooping)
                .overrideExtension(mOverrideExtension).build();
            selectSource(request, 0, startNow, mMediaSource);
        }
        @Override protected void bindMediaSource(ExoPlayer target, MediaSource source) {
            MediaSource original = mMediaSource;
            mMediaSource = source;
            try { IjkExo2MediaPlayer.this.bindMediaSource(target); }
            finally { if (mMediaSource == source) mMediaSource = original; }
        }
    }

    protected Context mAppContext;
    protected ExoPlayer mInternalPlayer;
    protected EventLogger mEventLogger;
    protected DefaultRenderersFactory mRendererFactory;
    protected MediaSource mMediaSource;
    protected MappingTrackSelector mTrackSelector;
    protected LoadControl mLoadControl;
    protected String mDataSource;
    protected Surface mSurface;
    protected Map<String, String> mHeaders = new HashMap<>();
    protected PlaybackParameters mSpeedPlaybackParameters;
    protected int mVideoWidth;
    protected int mVideoHeight;
    protected int lastReportedPlaybackState;
    protected boolean isLastReportedPlayWhenReady;
    protected boolean isPreparing = true;
    protected boolean isBuffering = false;
    protected boolean isLooping = false;
    /**
     * 是否带上header
     */
    protected boolean isPreview = false;
    /**
     * 是否开启缓存
     */
    protected boolean isCache = false;
    /**
     * dataSource等的帮组类
     */
    protected ExoSourceManager mExoHelper;
    /**
     * 缓存目录，可以为空
     */
    protected File mCacheDir;
    /**
     * 类型覆盖
     */
    private String mOverrideExtension;
    /**
     * 当然 track
     */
    private Tracks mCurrentTracks;

    // Post-15.0.0: queued creation belongs to one prepare, even before a player exists.
    private Handler prepareHandler;
    private Runnable pendingPrepare;
    private float requestedVolume = 1f;
    private long firstFrameTimeMs = C.TIME_UNSET;
    private long droppedVideoFrames;
    private long bandwidthEstimateBitsPerSecond = C.RATE_UNSET_INT;
    private Throwable playbackFailure;
    private int playWhenReadyChangeReason;
    private boolean awaitingSeekReady;

    public boolean isActuallyPlaying() {
        return mInternalPlayer != null && mInternalPlayer.isPlaying();
    }

    public int getPlayWhenReadyChangeReason() { return playWhenReadyChangeReason; }
    public long getFirstFrameTimeMs() { return firstFrameTimeMs; }
    public long getDroppedVideoFrames() { return droppedVideoFrames; }
    public boolean isAwaitingSeekReady() { return awaitingSeekReady; }
    @Nullable public Throwable getPlaybackFailure() { return playbackFailure; }

    /** Per-source network reads. RTSP and external sources without callbacks report zero. */
    public long getTransferBytesPerSecond() {
        return mExoHelper.getTransferBytesPerSecond();
    }

    /** The adaptive bandwidth estimate is independent of this player's byte counter. */
    public long getBandwidthEstimateBitsPerSecond() { return bandwidthEstimateBitsPerSecond; }

    protected int audioSessionId = C.AUDIO_SESSION_ID_UNSET;


    public IjkExo2MediaPlayer(Context context) {
        mAppContext = context.getApplicationContext();
        lastReportedPlaybackState = Player.STATE_IDLE;
        mExoHelper = ExoSourceManager.newInstance(context, mHeaders);
    }


    public Format getVideoFormat() {
        if (mInternalPlayer != null) {
            return mInternalPlayer.getVideoFormat();
        }
        return null;
    }


    public Renderer getVideoRenderer() {
        // 17.0.0. A custom factory may return audio-only renderers. Index zero
        // is not necessarily video and can be absent altogether.
        ExoPlayer player = mInternalPlayer;
        if (player == null) return null;
        for (int i = 0; i < player.getRendererCount(); i++) {
            if (player.getRendererType(i) == C.TRACK_TYPE_VIDEO) return player.getRenderer(i);
        }
        return null;
    }


    @Override
    public void setDisplay(SurfaceHolder sh) {
        if (display != null && display != sh) display.setKeepScreenOn(false);
        display = sh;
        if (display != null) display.setKeepScreenOn(keepScreen);
        if (sh == null) setSurface(null);
        else setSurface(sh.getSurface());
    }

    @Override
    public void setSurface(Surface surface) {
        mSurface = surface != null && surface.isValid() ? surface : null;
        if (engine != null) engine.setSurface(mSurface);
    }

    public void clearVideoSurface() {
        setSurface(null);
    }


    @Override
    public void setDataSource(Context context, Uri uri, Map<String, String> headers) {
        // Post-15.0.0: preserve the map shared with the source factory, never reuse old headers.
        Map<String, String> snapshot = headers == null ? null : new HashMap<>(headers);
        mHeaders.clear();
        if (snapshot != null) mHeaders.putAll(snapshot);
        mDataSource = uri.toString();
        mMediaSource = mExoHelper.getMediaSource(mDataSource, isPreview, isCache, isLooping, mCacheDir, mOverrideExtension);
    }

    @Override
    public void setDataSource(String path) {
        setDataSource(mAppContext, Uri.parse(path));
    }

    @Override
    public void setDataSource(Context context, Uri uri) {
        setDataSource(context, uri, null);
    }

    @Override
    public void setDataSource(FileDescriptor fd) {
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
    }

    private PlaybackStartGuard.Permission startPermission;
    private boolean pendingStart;

    void bindStartPermission(PlaybackStartGuard.Permission permission) {
        startPermission = permission;
    }

    @Override
    public void start() throws IllegalStateException {
        if (mInternalPlayer == null) {
            pendingStart = true;
            return;
        }
        engine.setPlayWhenReady(startPermission == null || startPermission.allowed());
    }

    @Override
    public void stop() throws IllegalStateException {
        pendingStart = false;
        cancelPreparation();
        if (mInternalPlayer != null) {
            Session released = engine;
            engine = null;
            mInternalPlayer.removeListener(this);
            mInternalPlayer.removeAnalyticsListener(this);
            if (mEventLogger != null) mInternalPlayer.removeListener(mEventLogger);
            mInternalPlayer = null;
            released.release();
        }
        lastReportedPlaybackState = Player.STATE_IDLE;
        isLastReportedPlayWhenReady = false;
        isPreparing = true;
        isBuffering = false;
        awaitingSeekReady = false;
    }

    @Override
    public void pause() throws IllegalStateException {
        pendingStart = false;
        if (mInternalPlayer == null) return;
        engine.setPlayWhenReady(false);
    }

    @Override
    public void setWakeMode(Context context, int mode) {
        wakeMode = mode == 0 ? C.WAKE_MODE_NONE : C.WAKE_MODE_LOCAL;
        if (mInternalPlayer != null) mInternalPlayer.setWakeMode(wakeMode);
    }

    @Override
    public void setScreenOnWhilePlaying(boolean screenOn) {
        keepScreen = screenOn;
        if (display != null) display.setKeepScreenOn(screenOn);
    }

    @Override
    public IjkTrackInfo[] getTrackInfo() {
        if (engine == null) return new IjkTrackInfo[0];
        java.util.List<TrackSelection.Track> tracks = engine.capability(TrackSelection.class).tracks();
        IjkTrackInfo[] result = new IjkTrackInfo[tracks.size()];
        for (int i = 0; i < tracks.size(); i++) {
            TrackSelection.Track track = tracks.get(i);
            tv.danmaku.ijk.media.player.IjkMediaMeta.IjkStreamMeta metadata =
                new tv.danmaku.ijk.media.player.IjkMediaMeta.IjkStreamMeta(i);
            metadata.mMeta = new android.os.Bundle();
            metadata.mLanguage = track.language;
            metadata.mCodecLongName = track.label;
            result[i] = new IjkTrackInfo(metadata);
            result[i].setTrackType(track.type == TrackSelection.AUDIO ? IjkTrackInfo.MEDIA_TRACK_TYPE_AUDIO
                : track.type == TrackSelection.VIDEO ? IjkTrackInfo.MEDIA_TRACK_TYPE_VIDEO
                : IjkTrackInfo.MEDIA_TRACK_TYPE_SUBTITLE);
        }
        return result;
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
        if (mInternalPlayer == null) return false;
        int state = mInternalPlayer.getPlaybackState();
        switch (state) {
            case Player.STATE_BUFFERING:
            case Player.STATE_READY:
                return mInternalPlayer.getPlayWhenReady();
            case Player.STATE_IDLE:
            case Player.STATE_ENDED:
            default:
                return false;
        }
    }

    @Override
    public void seekTo(long msec) throws IllegalStateException {
        // 16.0.0：广告、不可定位的直播或已停止的实例不会产生 SEEK 回执。
        if (mInternalPlayer == null
            || !mInternalPlayer.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
            throw new IllegalStateException("Seek is unavailable for the current media item");
        }
        engine.seekTo(msec);
    }

    @Override
    public long getCurrentPosition() {
        if (mInternalPlayer == null) return 0;
        return engine.getCurrentPosition();
    }

    @Override
    public long getDuration() {
        if (mInternalPlayer == null) return 0;
        return engine.getDuration();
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
        stop();
        if (display != null) display.setKeepScreenOn(false);
        display = null;
        mMediaSource = null;
        mHeaders.clear();
        audioSessionId = C.AUDIO_SESSION_ID_UNSET;
        if (mExoHelper != null) {
            mExoHelper.release();
        }
        mSurface = null;
        mDataSource = null;
        mCurrentTracks = null;
        mVideoWidth = 0;
        mVideoHeight = 0;
    }

    @Override
    public void onCues(CueGroup cueGroup) {

    }

    @Override
    public void setLooping(boolean looping) {
        isLooping = looping;
        if (mInternalPlayer != null) {
            mInternalPlayer.setRepeatMode(looping ? Player.REPEAT_MODE_ALL : Player.REPEAT_MODE_OFF);
        }
    }

    @Override
    public boolean isLooping() {
        return isLooping;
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
        if (engine != null) engine.setVolume(leftVolume, rightVolume);
    }

    @Override
    public int getAudioSessionId() {
        if (mInternalPlayer != null) return mInternalPlayer.getAudioSessionId();
        return audioSessionId;
    }

    @Override
    public MediaInfo getMediaInfo() {
        MediaInfo info = new MediaInfo();
        info.mMediaPlayerName = "Media3";
        Format format = getVideoFormat();
        if (format != null) info.mVideoDecoder = format.sampleMimeType;
        return info;
    }

    @Override
    public void setLogEnabled(boolean enable) {
        if (logEnabled == enable) return;
        logEnabled = enable;
        if (mInternalPlayer != null) {
            if (enable) mInternalPlayer.addListener(mEventLogger);
            else mInternalPlayer.removeListener(mEventLogger);
        }
    }

    @Override
    public boolean isPlayable() {
        return true;
    }

    @Override
    public void setAudioStreamType(int streamtype) {
    }

    @Override
    public void setKeepInBackground(boolean keepInBackground) {
    }

    @Override
    public void release() {
        startPermission = null;
        pendingStart = false;
        reset();
        mEventLogger = null;
        volumeManager = null;
    }

    private void cancelPreparation() {
        if (pendingPrepare != null) prepareHandler.removeCallbacks(pendingPrepare);
        pendingPrepare = null;
        prepareHandler = null;
    }

    protected void prepareAsyncInternal() {
        prepareHandler = new Handler(Looper.getMainLooper());
        pendingPrepare = new Runnable() {
            @Override public void run() {
                if (pendingPrepare != this) return;
                boolean startOnBuild = pendingStart && (startPermission == null || startPermission.allowed());
                pendingStart = false;
                cancelPreparation();
                playbackFailure = null;
                firstFrameTimeMs = C.TIME_UNSET;
                droppedVideoFrames = 0;
                bandwidthEstimateBitsPerSecond = C.RATE_UNSET_INT;
                try {
                    if (mMediaSource == null) throw new IllegalStateException("Missing media source");
                    if (mTrackSelector == null) mTrackSelector = createTrackSelector();
                    mEventLogger = new EventLogger(mTrackSelector);
                    if (mRendererFactory == null) {
                        mRendererFactory = new DefaultRenderersFactory(mAppContext)
                                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);
                    }
                    if (mLoadControl == null) mLoadControl = new DefaultLoadControl();
                    engine = new Session(mAppContext, mRendererFactory, mLoadControl, mTrackSelector);
                    ExoPlayer player = engine.player();
                    mInternalPlayer = player;
                    player.addListener(IjkExo2MediaPlayer.this);
                    player.addAnalyticsListener(IjkExo2MediaPlayer.this);
                    if (logEnabled) player.addListener(mEventLogger);
                    // 17.0.0. A caller may configure seek accuracy from the
                    // initialization callback, before ExoPlayer has been built.
                    if (seekPreference != null) player.setSeekParameters(seekPreference);
                    if (wakeMode != C.WAKE_MODE_NONE) player.setWakeMode(wakeMode);
                    engine.setVolume(requestedVolume, requestedVolume);
                    if (mSpeedPlaybackParameters != null) player.setPlaybackParameters(mSpeedPlaybackParameters);
                    if (mSurface != null && mSurface.isValid()) engine.setSurface(mSurface);
                    engine.setListener(new com.shuyu.gsyvideoplayer.core.PlaybackEngine.Listener() {
                        @Override public void onError(PlaybackItem item, Throwable error, boolean preload) {
                            if (mInternalPlayer == player && !(error instanceof PlaybackException)) {
                                playbackFailure = error;
                                notifyOnError(IMediaPlayer.MEDIA_ERROR_UNKNOWN, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
                            }
                        }
                    });
                    engine.prepare(startOnBuild);
                } catch (RuntimeException | LinkageError failure) {
                    playbackFailure = failure;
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

    protected MappingTrackSelector createTrackSelector() {
        return new DefaultTrackSelector(mAppContext);
    }

    /** Called on the player looper before prepare, after mute/speed/output have been applied. */
    protected void bindMediaSource(ExoPlayer player) {
        player.setMediaSource(mMediaSource);
    }

    public String getOverrideExtension() {
        return mOverrideExtension;
    }

    public void setOverrideExtension(String overrideExtension) {
        this.mOverrideExtension = overrideExtension;
    }

    public void stopPlayback() {
        stop();
    }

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

    public boolean isCache() {
        return isCache;
    }


    /**
     * 设置seek 的临近帧。
     **/
    public void setSeekParameter(@Nullable SeekParameters seekParameters) {
        seekPreference = seekParameters;
        if (mInternalPlayer != null) mInternalPlayer.setSeekParameters(seekParameters);
    }


    /**
     * 是否开启cache
     * setDataSource之前生效
     */
    public void setCache(boolean cache) {
        isCache = cache;
    }

    public File getCacheDir() {
        return mCacheDir;
    }

    /**
     * cache文件的目录
     * setDataSource之前生效
     */
    public void setCacheDir(File cacheDir) {
        this.mCacheDir = cacheDir;
    }

    public MediaSource getMediaSource() {
        return mMediaSource;
    }

    public void setMediaSource(MediaSource mediaSource) {
        this.mMediaSource = mediaSource;
    }

    public ExoSourceManager getExoHelper() {
        return mExoHelper;
    }

    public Tracks getCurrentTracks() {
        return mCurrentTracks;
    }

    /**
     * 倍速播放
     *
     * @param speed 倍速播放，默认为1
     * @param pitch 音量缩放，默认为1，修改会导致声音变调
     */
    public void setSpeed(@Size(min = 0) float speed, @Size(min = 0) float pitch) {
        if (!GSYModel.isValidSpeed(speed) || !GSYModel.isValidSpeed(pitch)) return;
        PlaybackParameters playbackParameters = new PlaybackParameters(speed, pitch);
        mSpeedPlaybackParameters = playbackParameters;
        if (mInternalPlayer != null) {
            mInternalPlayer.setPlaybackParameters(playbackParameters);
        }
    }

    public float getSpeed() {
        return mInternalPlayer != null ? mInternalPlayer.getPlaybackParameters().speed
            : mSpeedPlaybackParameters == null ? 1f : mSpeedPlaybackParameters.speed;
    }

    public int getBufferedPercentage() {
        if (mInternalPlayer == null) return 0;

        return mInternalPlayer.getBufferedPercentage();
    }

    public MappingTrackSelector getTrackSelector() {
        return mTrackSelector;
    }

    public void setTrackSelector(MappingTrackSelector trackSelector) {
        this.mTrackSelector = trackSelector;
    }

    public LoadControl getLoadControl() {
        return mLoadControl;
    }

    public void setLoadControl(LoadControl loadControl) {
        this.mLoadControl = loadControl;
    }

    public DefaultRenderersFactory getRendererFactory() {
        return mRendererFactory;
    }

    public void setRendererFactory(DefaultRenderersFactory rendererFactory) {
        this.mRendererFactory = rendererFactory;
    }

    @Override
    public void onIsLoadingChanged(boolean isLoading) {

    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (lastReportedPlaybackState == state) return;
        lastReportedPlaybackState = state;
        int buffer = mInternalPlayer == null ? 0 : mInternalPlayer.getBufferedPercentage();
        if (state == Player.STATE_BUFFERING && !isBuffering) {
            isBuffering = true;
            notifyOnInfo(IMediaPlayer.MEDIA_INFO_BUFFERING_START, buffer);
            return;
        }
        if (state != Player.STATE_READY && state != Player.STATE_ENDED) return;
        awaitingSeekReady = false;
        if (isBuffering) {
            isBuffering = false;
            notifyOnInfo(IMediaPlayer.MEDIA_INFO_BUFFERING_END, buffer);
            if (lastReportedPlaybackState != state) return; // listener released or sought
        }
        if (state == Player.STATE_READY && isPreparing) {
            isPreparing = false;
            notifyOnPrepared();
        } else if (state == Player.STATE_ENDED) {
            notifyOnCompletion();
        }
    }

    @Override
    public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        // Post-15.0.0: reason values overlap BUFFERING/READY/ENDED. Only state events drive edges.
        isLastReportedPlayWhenReady = playWhenReady;
        playWhenReadyChangeReason = reason;
    }

    @Override
    public void onTracksChanged(Tracks tracks) {
        mCurrentTracks = tracks;
    }

    @Override
    public void onRepeatModeChanged(int repeatMode) {

    }

    @Override
    public void onShuffleModeEnabledChanged(boolean shuffleModeEnabled) {

    }

    @Override
    public void onPlayerError(@NonNull PlaybackException error) {
        awaitingSeekReady = false;
        playbackFailure = error;
        notifyOnError(error.errorCode, IMediaPlayer.MEDIA_ERROR_UNKNOWN);
    }

    @Override
    public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
        notifyOnInfo(ON_POSITION_DISCOUNTINUITY, reason);
        if (reason == DISCONTINUITY_REASON_SEEK) {
            // Historical callback acknowledges a position discontinuity, not a rendered frame.
            awaitingSeekReady = mInternalPlayer != null && mInternalPlayer.getPlaybackState() != Player.STATE_READY;
            notifyOnSeekComplete();
        }
    }

    @Override
    public void onPlaybackParametersChanged(PlaybackParameters playbackParameters) {

    }

    /// //////////////////////////////////AudioRendererEventListener/////////////////////////////////////////////


    @Override
    public void onPlayWhenReadyChanged(EventTime eventTime, boolean playWhenReady, int playbackState) {

    }

    @Override
    public void onTimelineChanged(EventTime eventTime, int reason) {

    }


    @Override
    public void onPlaybackParametersChanged(EventTime eventTime, PlaybackParameters playbackParameters) {

    }

    @Override
    public void onRepeatModeChanged(EventTime eventTime, int repeatMode) {

    }

    @Override
    public void onShuffleModeChanged(EventTime eventTime, boolean shuffleModeEnabled) {

    }

    @Override
    public void onIsLoadingChanged(EventTime eventTime, boolean isLoading) {

    }

    @Override
    public void onBandwidthEstimate(EventTime eventTime, int totalLoadTimeMs, long totalBytesLoaded, long bitrateEstimate) {
        bandwidthEstimateBitsPerSecond = bitrateEstimate;
    }

    @Override
    public void onMetadata(EventTime eventTime, Metadata metadata) {

    }

    @Override
    public void onAudioDisabled(EventTime eventTime, DecoderCounters counters) {
        audioSessionId = C.AUDIO_SESSION_ID_UNSET;
    }

    @Override
    public void onAudioUnderrun(EventTime eventTime, int bufferSize, long bufferSizeMs, long elapsedSinceLastFeedMs) {

    }

    @Override
    public void onDroppedVideoFrames(EventTime eventTime, int droppedFrames, long elapsedMs) {
        droppedVideoFrames += droppedFrames;

    }

    @Override
    public void onVideoSizeChanged(EventTime eventTime, VideoSize videoSize) {
        mVideoWidth = (int) (videoSize.width * videoSize.pixelWidthHeightRatio);
        mVideoHeight = videoSize.height;
        notifyOnVideoSizeChanged((int) (videoSize.width * videoSize.pixelWidthHeightRatio), videoSize.height, 1, 1);
        if (videoSize.unappliedRotationDegrees > 0)
            notifyOnInfo(IMediaPlayer.MEDIA_INFO_VIDEO_ROTATION_CHANGED, videoSize.unappliedRotationDegrees);
    }


    @Override
    public void onRenderedFirstFrame(EventTime eventTime, Object output, long renderTimeMs) {
        if (output != mSurface || mSurface == null || !mSurface.isValid()
                || output instanceof androidx.media3.exoplayer.video.PlaceholderSurface) return;
        if (firstFrameTimeMs == C.TIME_UNSET) firstFrameTimeMs = renderTimeMs;
        notifyOnInfo(IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);

    }

    @Override
    public void onDrmKeysLoaded(EventTime eventTime) {

    }

    @Override
    public void onDrmSessionManagerError(EventTime eventTime, Exception error) {

    }

    @Override
    public void onDrmKeysRestored(EventTime eventTime) {

    }

    @Override
    public void onDrmKeysRemoved(EventTime eventTime) {

    }
}
