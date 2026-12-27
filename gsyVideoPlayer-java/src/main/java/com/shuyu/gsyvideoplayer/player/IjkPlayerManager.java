package com.shuyu.gsyvideoplayer.player;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.text.TextUtils;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.RawDataSourceProvider;
import com.shuyu.gsyvideoplayer.utils.StreamDataSourceProvider;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.IjkLibLoader;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import tv.danmaku.ijk.media.player.MediaPlayerProxy;
import tv.danmaku.ijk.media.player.misc.IjkTrackInfo;
import tv.danmaku.ijk.media.player.misc.IMediaDataSource;

/**
 * IJKPLayer
 * Created by guoshuyu on 2018/1/11.
 */

public class IjkPlayerManager extends BasePlayerManager.WithVolume {

    /**
     * log level
     */
    private static int logLevel = IjkMediaPlayer.IJK_LOG_DEFAULT;

    private static IjkLibLoader ijkLibLoader;

    private IjkMediaPlayer mediaPlayer;

    private List<VideoOptionModel> optionModelList;

    private Surface surface;
    private IMediaDataSource localSource;


    @Override
    public IMediaPlayer getMediaPlayer() {
        return mediaPlayer;
    }

    // 16.0.0: 仅初始化参数使用代理。内部事件、缓存与 getMediaPlayer 仍持有真实 IJK。
    @Override
    protected IMediaPlayer initializationPlayer() {
        return new InitPlayer(this, getMediaPlayer());
    }

    private static final class InitPlayer extends MediaPlayerProxy implements IPlayerInitSuccessListener.WrappedPlayer {
        private final WeakReference<WithVolume> owner;

        InitPlayer(WithVolume manager, IMediaPlayer player) {
            super(player);
            owner = new WeakReference<>(manager);
        }

        @Override public void setVolume(float left, float right) {
            WithVolume manager = owner.get();
            if (manager != null) manager.onPlayerVolume(getInternalMediaPlayer(), left, right);
        }

        // 该版本的 MediaPlayerProxy 没有转发这两个方法。
        @Override public boolean isPlayable() {
            return getInternalMediaPlayer().isPlayable();
        }
        @Override public void setLogEnabled(boolean enabled) {
            getInternalMediaPlayer().setLogEnabled(enabled);
        }

        // MediaPlayerProxy 默认会把每个事件的 mp 参数换成代理，破坏原有内核身份判断。
        @Override public void setOnPreparedListener(OnPreparedListener listener) {
            getInternalMediaPlayer().setOnPreparedListener(listener);
        }
        @Override public void setOnCompletionListener(OnCompletionListener listener) {
            getInternalMediaPlayer().setOnCompletionListener(listener);
        }
        @Override public void setOnBufferingUpdateListener(OnBufferingUpdateListener listener) {
            getInternalMediaPlayer().setOnBufferingUpdateListener(listener);
        }
        @Override public void setOnSeekCompleteListener(OnSeekCompleteListener listener) {
            getInternalMediaPlayer().setOnSeekCompleteListener(listener);
        }
        @Override public void setOnVideoSizeChangedListener(OnVideoSizeChangedListener listener) {
            getInternalMediaPlayer().setOnVideoSizeChangedListener(listener);
        }
        @Override public void setOnErrorListener(OnErrorListener listener) {
            getInternalMediaPlayer().setOnErrorListener(listener);
        }
        @Override public void setOnInfoListener(OnInfoListener listener) {
            getInternalMediaPlayer().setOnInfoListener(listener);
        }
        @Override public void setOnTimedTextListener(OnTimedTextListener listener) {
            getInternalMediaPlayer().setOnTimedTextListener(listener);
        }
    }

    @Override
    public void initVideoPlayer(Context context, Message msg, List<VideoOptionModel> optionModelList, ICacheManager cacheManager) {
        mediaPlayer = (ijkLibLoader == null) ? new IjkMediaPlayer() : new IjkMediaPlayer(ijkLibLoader);
        mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
        mediaPlayer.setOnMediaCodecSelectListener(GSYIjkMediaCodecSelector.INSTANCE);
        GSYModel gsyModel = (GSYModel) msg.obj;
        String url = gsyModel.getUrl();
        mediaPlayer.setOnNativeInvokeListener(new HttpRecovery(gsyModel.getMapHeadData(), optionModelList));
        BufferedInputStream videoBufferedInputStream = gsyModel.getVideoBufferedInputStream();


        try {
            //开启硬解码
            if (gsyModel.isMediaCodecEnabled() && !gsyModel.isMediaCodecDisabled()) {
                Debuger.printfLog("enable mediaCodec");
                mediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", 1);
                mediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-auto-rotate", 1);
                mediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-handle-resolution-change", 1);
                if (gsyModel.isSmartMediaCodecEnabled()) {
                    mediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec-auto-fallback", 1);
                }
            } else if (gsyModel.isMediaCodecEnabled() && gsyModel.isMediaCodecDisabled()) {
                Debuger.printfLog("smart mediaCodec fallback, disable mediaCodec for this player");
            }

            // Post-15.0.0 N03: one-shot streams and provider resources have no proxy URL.
            Uri uri = TextUtils.isEmpty(url) ? Uri.EMPTY : Uri.parse(url);
            String scheme = uri.getScheme();
            if (videoBufferedInputStream != null) {
                localSource = new StreamDataSourceProvider(videoBufferedInputStream, context != null ? context.getCacheDir() : null);
                mediaPlayer.setDataSource(localSource);
            } else if (ContentResolver.SCHEME_ANDROID_RESOURCE.equals(scheme) || "assets".equals(scheme)) {
                RawDataSourceProvider raw = RawDataSourceProvider.create(context, uri);
                if (raw == null) throw new IOException("Cannot open media resource");
                localSource = raw;
                mediaPlayer.setDataSource(localSource);
            } else if (ContentResolver.SCHEME_CONTENT.equals(scheme)) {
                localSource = openContentSource(context, uri);
                mediaPlayer.setDataSource(localSource);
            } else if (gsyModel.isCache() && cacheManager != null) {
                cacheManager.doCacheLogic(context, mediaPlayer, url, gsyModel.getMapHeadData(), gsyModel.getCachePath());
            } else {
                mediaPlayer.setDataSource(url, gsyModel.getMapHeadData());
            }

            mediaPlayer.setLooping(gsyModel.isLooping());
            if (gsyModel.getSpeed() != 1 && gsyModel.getSpeed() > 0) {
                mediaPlayer.setSpeed(gsyModel.getSpeed());
            }
            mediaPlayer.native_setLogLevel(logLevel);
            setOptionModelList(optionModelList);
            if (gsyModel.getSoundTouch() != null) updateSoundTouch(gsyModel.getSoundTouch());
            initIJKOption(mediaPlayer, this.optionModelList);
            // 17.0.0. Only the active controller may start audio after prepare, including for preloads.
            mediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 0);
        } catch (IOException | SecurityException e) {
            Debuger.printfWarning("IJK data source failed: " + e.getClass().getSimpleName());
            release();
            return;
        }

        initSuccess(gsyModel);
    }

    // 16.0.0: IJK maps a bare FD to pipe: and loses both random access and slice bounds.
    // Probe without moving the cursor. Each provider owns and closes its descriptor.
    private static IMediaDataSource openContentSource(Context context, Uri uri) throws IOException {
        AssetFileDescriptor source = context.getContentResolver().openAssetFileDescriptor(uri, "r");
        if (source == null) throw new IOException("Cannot open media descriptor");
        try {
            try {
                Os.lseek(source.getFileDescriptor(), 0, OsConstants.SEEK_CUR);
            } catch (ErrnoException error) {
                if (error.errno != OsConstants.ESPIPE) throw new IOException("Cannot inspect content descriptor", error);
                return new StreamDataSourceProvider(new BufferedInputStream(openPipeInputStream(source)),
                    context != null ? context.getCacheDir() : null);
            }
            return new RawDataSourceProvider(source);
        } catch (IOException | RuntimeException failure) {
            try {
                source.close();
            } catch (IOException closing) {
                failure.addSuppressed(closing);
            }
            throw failure;
        }
    }

    // 16.0.0: AssetFileDescriptor.AutoCloseInputStream calls FileInputStream.skip() on
    // declared-length descriptors, which invokes lseek64 and fails with ESPIPE on pipes,
    // and truncates lengths >= 2 GiB on API <= 33. Drain startOffset via read and track
    // remaining bytes in 64-bit arithmetic instead.
    static InputStream openPipeInputStream(final AssetFileDescriptor source) {
        final InputStream raw = new ParcelFileDescriptor.AutoCloseInputStream(source.getParcelFileDescriptor());
        final long declared = source.getDeclaredLength();
        final boolean bounded = declared >= 0L;
        final long startOffset = Math.max(0L, source.getStartOffset());
        return new InputStream() {
            private long skipRemaining = startOffset;
            private long remaining = declared;
            private byte[] scratch;
            private boolean closed;

            private boolean ensureSkipped() throws IOException {
                if (skipRemaining <= 0L) return true;
                if (scratch == null) scratch = new byte[8192];
                while (skipRemaining > 0L) {
                    int toRead = (int) Math.min(scratch.length, skipRemaining);
                    int n = raw.read(scratch, 0, toRead);
                    if (n < 0) return false;
                    skipRemaining -= n;
                }
                return true;
            }

            @Override
            public int read() throws IOException {
                if (closed) throw new IOException("Closed pipe stream");
                if (bounded && remaining <= 0L) return -1;
                if (!ensureSkipped()) return -1;
                int value = raw.read();
                if (value >= 0 && bounded) remaining--;
                return value;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (closed) throw new IOException("Closed pipe stream");
                if (len == 0) return 0;
                if (bounded && remaining <= 0L) return -1;
                if (!ensureSkipped()) return -1;
                int allowed = bounded ? (int) Math.min(len, remaining) : len;
                int n = raw.read(b, off, allowed);
                if (n > 0 && bounded) remaining -= n;
                return n;
            }

            @Override
            public void close() throws IOException {
                if (closed) return;
                closed = true;
                try {
                    raw.close();
                } finally {
                    source.close();
                }
            }
        };
    }

    @Override
    public void showDisplay(Message msg) {
        if (mediaPlayer == null) return;
        Surface requested = (Surface) msg.obj;
        surface = requested != null && requested.isValid() ? requested : null;
        mediaPlayer.setSurface(surface);
    }

    @Override
    public void setPlaybackRate(float speed) {
        if (mediaPlayer != null && GSYModel.isValidSpeed(speed)) mediaPlayer.setSpeed(speed);
    }

    @Override
    public void setSpeed(float speed, boolean soundTouch) {
        if (!GSYModel.isValidSpeed(speed)) return;
        updateSoundTouch(soundTouch);
        if (mediaPlayer != null) {
            mediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", soundTouch ? 1 : 0);
            mediaPlayer.setSpeed(speed);
        }
    }

    // 16.0.0: SoundTouch 是当前配置，不是变速历史。保留其他分类的同名选项，不改宿主列表。
    private void updateSoundTouch(boolean enabled) {
        int value = enabled ? 1 : 0;
        List<VideoOptionModel> next = new ArrayList<>();
        if (optionModelList != null) {
            for (VideoOptionModel option : optionModelList) {
                if (option != null && (option.getCategory() != IjkMediaPlayer.OPT_CATEGORY_PLAYER
                    || !"soundtouch".equals(option.getName()))) next.add(option);
            }
        }
        next.add(new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", value));
        optionModelList = next;
    }

    @Override
    public void releaseSurface() {
        // 17.0.0. Disconnect the native output before a window reuses its Surface.
        // The host owns the Surface and is responsible for releasing it.
        if (surface == null) return;
        surface = null;
        if (mediaPlayer != null) mediaPlayer.setSurface(null);
    }

    @Override
    public void release() {
        surface = null;
        try {
            // Post-15.0.0 N03: interrupt one-shot reads before native release can wait
            // for the decoder. Pause keeps this source and its rewind window alive.
            try {
                if (localSource instanceof StreamDataSourceProvider) closeLocalSource();
            } finally {
                if (mediaPlayer != null) mediaPlayer.release();
            }
        } finally {
            mediaPlayer = null;
            closeLocalSource();
        }
    }

    private void closeLocalSource() {
        IMediaDataSource source = localSource;
        localSource = null;
        if (source == null) return;
        try {
            source.close();
        } catch (IOException e) {
            Debuger.printfWarning("IJK local source close failed");
        }
    }

    @Override
    public int getBufferedPercentage() {
        return -1;
    }

    @Override
    public long getNetSpeed() {
        if (mediaPlayer != null) {
            return mediaPlayer.getTcpSpeed();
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
        return true;
    }


    public IjkTrackInfo[] getTrackInfo() {
        if (mediaPlayer != null) {
            return mediaPlayer.getTrackInfo();
        }
        return null;
    }

    public int getSelectedTrack(int trackType) {
        if (mediaPlayer != null) {
            return mediaPlayer.getSelectedTrack(trackType);
        }
        return -1;
    }

    public void selectTrack(int track) {
        if (mediaPlayer != null) {
            mediaPlayer.selectTrack(track);
        }
    }

    public void deselectTrack(int track) {
        if (mediaPlayer != null) {
            mediaPlayer.deselectTrack(track);
        }
    }

    /** Post-15.0.0 N11: opt in to peer verification for a direct IJK source using a trusted PEM. */
    public static List<VideoOptionModel> verifiedHttpsOptions(String caFile) {
        if (caFile == null || caFile.trim().isEmpty()) {
            throw new IllegalArgumentException("A trusted PEM path is required");
        }
        List<VideoOptionModel> options = new ArrayList<>();
        options.add(new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "tls_verify", 1));
        options.add(new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "ca_file", caFile));
        return options;
    }

    // 16.0.0: ijkhttphook resets retry_counter per native read. Grant one
    // recovery per player, even when the server keeps returning empty ranges.
    static final class HttpRecovery implements IjkMediaPlayer.OnNativeInvokeListener {
        private boolean available;

        HttpRecovery(Map<String, String> headers, List<VideoOptionModel> options) {
            available = canRetry(headers, options);
        }

        @Override public boolean onNativeInvoke(int what, Bundle args) {
            if (what != CTRL_WILL_HTTP_OPEN) return true;
            return args != null && allow(args.getInt(ARG_RETRY_COUNTER, -1));
        }

        synchronized boolean allow(int retry) {
            if (retry == 0) return true;
            if (!available || retry != 1) return false;
            available = false;
            return true;
        }
    }

    // A custom request or FFmpeg reconnect policy owns its own transport semantics.
    private static boolean canRetry(Map<String, String> headers, List<VideoOptionModel> options) {
        if (headers != null) {
            for (String key : headers.keySet()) {
                if ("Range".equalsIgnoreCase(key) || "If-Range".equalsIgnoreCase(key)) return false;
            }
        }
        if (options != null) {
            for (VideoOptionModel option : options) {
                if (option == null || option.getCategory() != IjkMediaPlayer.OPT_CATEGORY_FORMAT) continue;
                String name = option.getName();
                if (name == null || name.startsWith("reconnect") || "method".equals(name)
                        || "post_data".equals(name) || "headers".equals(name)
                        || "offset".equals(name) || "end_offset".equals(name)
                        || "seekable".equals(name)) return false;
            }
        }
        return true;
    }

    private void initIJKOption(IjkMediaPlayer ijkMediaPlayer, List<VideoOptionModel> optionModelList) {
        if (optionModelList != null && optionModelList.size() > 0) {
            for (VideoOptionModel videoOptionModel : optionModelList) {
                if (videoOptionModel.getValueType() == VideoOptionModel.VALUE_TYPE_INT) {
                    ijkMediaPlayer.setOption(videoOptionModel.getCategory(),
                        videoOptionModel.getName(), videoOptionModel.getValueInt());
                } else {
                    ijkMediaPlayer.setOption(videoOptionModel.getCategory(),
                        videoOptionModel.getName(), videoOptionModel.getValueString());
                }
            }
        }
    }

    public List<VideoOptionModel> getOptionModelList() {
        return optionModelList;
    }

    public void setOptionModelList(List<VideoOptionModel> optionModelList) {
        this.optionModelList = optionModelList;
    }

    public static IjkLibLoader getIjkLibLoader() {
        return ijkLibLoader;
    }

    public static void setIjkLibLoader(IjkLibLoader ijkLibLoader) {
        IjkPlayerManager.ijkLibLoader = ijkLibLoader;
    }

    public static int getLogLevel() {
        return logLevel;
    }

    public static void setLogLevel(int logLevel) {
        IjkPlayerManager.logLevel = logLevel;
    }

    @Override public com.shuyu.gsyvideoplayer.core.PlaybackEngine.Factory sessionFactory() {
        return com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine::new;
    }
}
