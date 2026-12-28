package com.shuyu.gsyvideoplayer.media3;


import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.VideoSize;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.trackselection.TrackSelector;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.ForwardingTimeline;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.WrappingMediaSource;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager.PreloadStatus;
import androidx.media3.exoplayer.source.preload.PreloadException;
import androidx.media3.exoplayer.source.preload.PreloadManagerListener;

import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import com.shuyu.gsyvideoplayer.core.DecoderPreference;
import com.shuyu.gsyvideoplayer.core.VideoDecoderInfo;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import com.shuyu.gsyvideoplayer.core.PreloadingEngine;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
import com.shuyu.gsyvideoplayer.core.engine.DecoderFailure;

import java.io.IOException;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 17.0.0. One player per session, with optional preloading of one adjacent VOD item.
 * The regular profile uses Media3's streaming defaults. Use forFeed for short clips.
 * Select the same immutable item instance to take over its samples. Changing accounts or
 * replacing a source requires a new item. Never pass live streams to preload().
 *
 * The limits are Media3 buffering targets. A segment may exceed either target and these
 * settings do not impose a hard cap on HTTP traffic. Only the selected item owns a renderer.
 */
public class Media3Engine implements PreloadingEngine, PlaybackMetrics, VideoDecoderInfo {
    private static final int MAX_PRELOAD_MS = 3000;
    private static final int PRELOAD_BUFFER_BYTES = 8 * 1024 * 1024;
    private final Handler main = new Handler(Looper.getMainLooper());
    // 17.0.0. A cancelled resolver can ignore interruption. Allow one replacement
    // to proceed while it unwinds. Keep prediction independent and retain at most
    // the latest queued request in each pool, even during rapid source changes.
    private final ThreadPoolExecutor sources = workers(2, "GSY Media3 source");
    private final ThreadPoolExecutor candidates = workers(1, "GSY Media3 candidate");

    private static ThreadPoolExecutor workers(int count, String name) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(count, count, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), task -> new Thread(task, name));
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }
    private final boolean shortVideo;
    private final Media3SourceInterceptor interceptor;
    private final Media3Tracks tracks;
    private float volume = 1f;
    private boolean muted;
    private final Context app;
    private final DefaultPreloadManager preloader;
    private final ExoPlayer player;
    private final Handler playback;
    private Listener listener;
    private Entry current;
    private Entry candidate;
    private long sequence;
    private Surface output;
    private long outputStartMs;
    private boolean released;
    private boolean playWhenReady;

    public Media3Engine(Context context) {
        this(context, null);
    }

    public Media3Engine(Context context, @Nullable Media3SourceInterceptor interceptor) {
        this(context, interceptor, false);
    }

    private Media3Engine(Context context, @Nullable Media3SourceInterceptor interceptor, boolean shortVideo) {
        this(context, defaultRenderers(context), interceptor, shortVideo);
    }

    public static Media3Engine forFeed(Context context) {
        return forFeed(context, null);
    }

    public static Media3Engine forFeed(Context context, @Nullable Media3SourceInterceptor interceptor) {
        return new Media3Engine(context, interceptor, true);
    }

    /** 17.0.0. Decoder preference applies just to this player's renderer factory. */
    public static Media3Engine withDecoderPreference(Context context, DecoderPreference preference) {
        if (preference == null) throw new IllegalArgumentException("Missing preference");
        if (preference == DecoderPreference.DEFAULT) return new Media3Engine(context);
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(context.getApplicationContext())
            .setExtensionRendererMode(preference == DecoderPreference.PREFER_SOFTWARE
                ? DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                : DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector((mime, secure, tunneling) -> {
                MediaCodecSelector selector = preference == DecoderPreference.PREFER_SOFTWARE
                    && mime.startsWith("video/") ? MediaCodecSelector.PREFER_SOFTWARE : MediaCodecSelector.DEFAULT;
                java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> codecs =
                    selector.getDecoderInfos(mime, secure, tunneling);
                if (!mime.startsWith("video/") || preference != DecoderPreference.PREFER_HARDWARE) return codecs;
                java.util.List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> ordered =
                    new java.util.ArrayList<>(codecs);
                java.util.Collections.sort(ordered,
                    (a, b) -> Boolean.compare(b.hardwareAccelerated, a.hardwareAccelerated));
                return ordered;
            });
        return new Media3Engine(context, renderers, null, false);
    }

    protected static RenderersFactory defaultRenderers(Context context) {
        return new DefaultRenderersFactory(context.getApplicationContext())
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);
    }

    protected Media3Engine(Context context, RenderersFactory renderers,
                         @Nullable Media3SourceInterceptor interceptor, boolean shortVideo) {
        this(context, renderers, interceptor, shortVideo, null, null);
    }

    /** 17.0.0. Integrations can supply rendering, buffering and track policy without a second player. */
    protected Media3Engine(Context context, RenderersFactory renderers, @Nullable Media3SourceInterceptor interceptor,
                           boolean shortVideo, @Nullable LoadControl customLoadControl,
                           @Nullable TrackSelector selector) {
        checkMain();
        app = context.getApplicationContext();
        this.interceptor = interceptor;
        this.shortVideo = shortVideo;
        DefaultLoadControl.Builder loadControl = new DefaultLoadControl.Builder()
            .setPlayerTargetBufferBytes(PlayerId.PRELOAD.name, PRELOAD_BUFFER_BYTES);
        if (shortVideo) {
            // Media3 defers preload while the current source loads. A long streaming buffer
            // exhausts many clips before the first neighbour gets a turn.
            loadControl.setBufferDurationsMsForStreaming(2 * MAX_PRELOAD_MS, 4 * MAX_PRELOAD_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS);
        }
        // Use GSY's header-scoped data source for both playback and loading. Media3 1.10.1's
        // disk specifiedRangeCached path constructs its own, unscoped CacheDataSource.
        DefaultPreloadManager.Builder builder = new DefaultPreloadManager.Builder(app, rank -> {
            // A rank change invalidates the whole queue. NOT_PRELOADED would asynchronously
            // clear the selected period before ExoPlayer takes it over on the playback looper.
            Entry request = current != null && current.registered && current.index == rank
                ? current : candidate;
            return request != null && request.index == rank
                ? PreloadStatus.specifiedRangeLoaded(request.durationMs)
                : PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED;
        }).setRenderersFactory(renderers)
            .setLoadControl(customLoadControl != null ? customLoadControl : loadControl.build());
        // The preloader and player must never share a mutable selector. Supply the
        // requested instance only during the synchronous foreground player build.
        java.util.concurrent.atomic.AtomicReference<TrackSelector> selected = new java.util.concurrent.atomic.AtomicReference<>();
        if (selector != null) builder.setTrackSelectorFactory(ctx -> {
            TrackSelector requested = Looper.myLooper() == Looper.getMainLooper() ? selected.getAndSet(null) : null;
            return requested != null ? requested : new DefaultTrackSelector(ctx);
        });
        preloader = builder.build();
        try {
            selected.set(selector);
            player = builder.buildExoPlayer(new ExoPlayer.Builder(app));
        } catch (RuntimeException | Error failure) {
            sources.shutdown();
            candidates.shutdown();
            preloader.release();
            throw failure;
        }
        tracks = new Media3Tracks(player);
        playback = new Handler(player.getPlaybackLooper());
        player.addAnalyticsListener(new Events());
        preloader.addListener(new PreloadManagerListener() {
            @Override public void onCompleted(MediaItem item) {
                Entry next = candidate;
                if (next != null && next.matches(item) && !next.loaded) {
                    next.loaded = true;
                    if (listener != null) listener.onPreloaded(next.item);
                }
            }

            @Override public void onError(PreloadException failure) {
                Entry next = candidate;
                if (next != null && next.matches(failure.mediaItem)) fail(next, failure);
            }
        });
    }

    @Override public <T> T capability(Class<T> type) {
        checkMain();
        if (released) return null;
        return type == TrackSelection.class ? type.cast(tracks) : PreloadingEngine.super.capability(type);
    }

    static void checkMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Call the Media3 engine on the main thread");
        }
    }

    @Override public void setListener(@Nullable Listener listener) {
        checkMain();
        if (!released) this.listener = listener;
    }

    @Override public void setSurface(@Nullable Surface surface) {
        checkMain();
        if (released || output == surface) return;
        output = surface;
        outputStartMs = SystemClock.elapsedRealtime();
        if (current != null) current.firstFrame = false;
        player.setVideoSurface(surface);
    }

    /** For extensions that bind analytics or a custom timeline on the same session. */
    protected final ExoPlayer sessionPlayer() { return player; }

    @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
        selectSource(item, index, playWhenReady, null);
    }

    protected final void selectSource(PlaybackItem item, int index, boolean playWhenReady,
                                      @Nullable MediaSource supplied) {
        checkMain();
        if (released) return;
        if (item == null) throw new IllegalArgumentException("Missing playback item");
        Entry old = current;
        Entry next = candidate;
        current = null;
        candidate = null;
        if (old != null) {
            player.stop();
            player.clearMediaItems();
            retire(old);
        }
        tracks.reset();
        this.playWhenReady = playWhenReady;
        boolean promote = supplied == null && next != null && next.item == item && next.index == index;
        Entry selected = promote ? next : new Entry(item, index, 0);
        current = selected;
        selected.selectedMs = SystemClock.elapsedRealtime();
        if (promote) {
            if (selected.source != null) play(selected);
            // 17.0.0. A reversed swipe can leave this build queued behind a cancelled
            // candidate still in a blocking hook. Run the *same* task on the playback
            // worker as well. FutureTask admits one runner, even if both workers race.
            else {
                candidates.remove(selected.work);
                sources.execute(selected.work);
            }
        } else {
            retire(next);
            if (supplied == null) prepare(selected);
            else {
                selected.source = new ScopedSource(supplied, selected.mediaId);
                play(selected);
            }
        }
        if (current == selected) preloader.setCurrentPlayingIndex(index);
    }

    @Override public void preload(@Nullable PlaybackItem item, int index, long durationMs) {
        checkMain();
        if (released) return;
        durationMs = Math.min(durationMs, MAX_PRELOAD_MS);
        Entry old = candidate;
        if (old != null && old.item == item && old.index == index && old.durationMs == durationMs) return;
        candidate = null;
        retire(old);
        if (item == null || item.live || durationMs <= 0 || current != null && (item == current.item || current.item.live)) return;
        int type = ExoSourceManager.typeOf(item);
        if (type == C.CONTENT_TYPE_RTSP || type == ExoSourceManager.TYPE_RTMP) return;
        candidate = new Entry(item, index, durationMs);
        prepare(candidate);
    }

    private void prepare(Entry entry) {
        ThreadPoolExecutor executor = entry == current ? sources : candidates;
        entry.work = new FutureTask<>(() -> {
            ExoSourceManager manager = ExoSourceManager.forItem(app, entry.item, interceptor);
            try {
                MediaSource source = manager.prepareSource(shortVideo);
                MediaSource scoped = new ScopedSource(source, entry.mediaId);
                main.post(() -> accept(entry, manager, scoped));
            } catch (IOException | RuntimeException | LinkageError failure) {
                manager.release();
                main.post(() -> fail(entry, failure));
            }
        }, null);
        executor.execute(entry.work);
    }

    private void accept(Entry entry, ExoSourceManager manager, MediaSource source) {
        if (entry != candidate && entry != current) {
            manager.release();
            return;
        }
        entry.owner = manager;
        playback.post(entry);
        entry.source = source;
        if (entry == current) {
            play(entry);
            return;
        }
        try {
            preloader.add(source, entry.index);
            entry.registered = true;
            preloader.invalidate();
        } catch (RuntimeException failure) {
            fail(entry, failure);
        }
    }

    protected void bindMediaSource(ExoPlayer target, MediaSource source) {
        target.setMediaSource(source);
    }

    private void play(Entry entry) {
        try {
            MediaSource source = entry.registered
                ? preloader.getMediaSource(entry.source.getMediaItem()) : entry.source;
            if (source == null) throw new IllegalStateException("Selected preload disappeared");
            player.setRepeatMode(entry.item.looping ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            bindMediaSource(player, source);
            if (current != entry || released) return;
            player.setPlayWhenReady(playWhenReady);
            player.prepare();
        } catch (RuntimeException failure) {
            fail(entry, failure);
        }
    }

    private void fail(Entry entry, Throwable error) {
        boolean speculative = entry == candidate;
        if (!speculative && entry != current) return;
        if (speculative) {
            candidate = null;
        } else {
            current = null;
            tracks.reset();
            player.stop();
            player.clearMediaItems();
        }
        retire(entry);
        if (listener != null) listener.onError(entry.item, error, speculative);
    }

    private void retire(@Nullable Entry entry) {
        if (entry == null) return;
        if (entry.work != null) {
            entry.work.cancel(true);
            sources.remove(entry.work);
            candidates.remove(entry.work);
        }
        entry.retired = true;
        playback.removeCallbacks(entry);
        if (entry.registered) preloader.remove(entry.source.getMediaItem());
        // PreloadMediaSource removal and the player's source detach are both enqueued on
        // this shared looper. Drop the GSY cache leases only after those operations.
        if (entry.owner != null && !playback.post(entry.owner::release)) entry.owner.release();
    }

    @Override public void stop() {
        checkMain();
        if (released) return;
        Entry selected = current;
        Entry next = candidate;
        current = candidate = null;
        playWhenReady = false;
        player.stop();
        player.clearMediaItems();
        tracks.reset();
        retire(selected);
        retire(next);
    }

    @Override public void release() {
        checkMain();
        if (released) return;
        released = true;
        listener = null;
        output = null;
        Entry selected = current;
        Entry next = candidate;
        current = candidate = null;
        sources.shutdown();
        candidates.shutdown();
        tracks.close();
        try {
            player.release();
        } finally {
            retire(selected);
            retire(next);
            preloader.release();
        }
    }

    @Override public void setPlayWhenReady(boolean play) {
        checkMain();
        if (released) return;
        playWhenReady = play;
        player.setPlayWhenReady(play);
    }

    @Override public void setMuted(boolean muted) {
        checkMain();
        if (released) return;
        this.muted = muted;
        player.setVolume(muted ? 0f : volume);
    }

    /** Media3 exposes a single gain. Preserve the requested gain across mute and unmute. */
    @Override public boolean supportsVolume() { return true; }
    @Override public void setVolume(float left, float right) {
        checkMain();
        if (released || Float.isNaN(left) || Float.isNaN(right)) return;
        volume = (Math.min(1f, Math.max(0f, left)) + Math.min(1f, Math.max(0f, right))) * 0.5f;
        if (!muted) player.setVolume(volume);
    }

    @Override public boolean isSeekable() {
        checkMain();
        return current != null && player.isCurrentMediaItemSeekable();
    }

    @Override public void seekTo(long positionMs) {
        checkMain();
        Entry entry = current;
        if (entry == null) return;
        entry.startMs = Math.max(0, positionMs);
        entry.pendingSeek = ++sequence;
        // The placeholder timeline cannot tell whether a progressive or live source can seek.
        if (entry.ready) applySeek(entry, entry.pendingSeek);
    }

    private void applySeek(Entry entry, long request) {
        if (entry != current || request == 0 || request != entry.pendingSeek) return;
        if (!isSeekable()) {
            entry.pendingSeek = 0;
            if (listener != null) listener.onSeekRejected(entry.item,
                new UnsupportedOperationException("The active Media3 timeline is not seekable"));
            return;
        }
        player.seekTo(entry.startMs);
        // 17.0.0. Repeated seeks can leave Media3 in READY or ENDED without a
        // transition. Cross the playback looper before acknowledging that case.
        if (entry == current && request == entry.pendingSeek && settled()) {
            playback.post(() -> main.post(() -> completeSeek(entry, request)));
        }
    }

    private boolean settled() {
        int state = player.getPlaybackState();
        return state == Player.STATE_READY || state == Player.STATE_ENDED;
    }

    private void completeSeek(Entry entry, long request) {
        if (entry != current || request == 0 || request != entry.pendingSeek || !entry.ready || !settled()) return;
        entry.pendingSeek = 0;
        if (listener != null) listener.onSeekComplete(entry.item);
        if (entry == current && entry.pendingSeek == 0 && player.getPlaybackState() == Player.STATE_ENDED
            && listener != null) listener.onEnded(entry.item);
    }

    @Override public void setSpeed(float speed) {
        checkMain();
        if (!released && speed > 0 && !Float.isInfinite(speed)) player.setPlaybackSpeed(speed);
    }

    @Override public long getCurrentPosition() {
        checkMain();
        if (current == null) return 0;
        return current.source == null ? Math.max(0, current.startMs) : player.getCurrentPosition();
    }

    @Override public long getStreamPositionMs() {
        long position = getCurrentPosition();
        if (current == null || current.source == null || !current.item.live) return position;
        Timeline timeline = player.getCurrentTimeline();
        if (timeline.isEmpty()) return position;
        // 17.0.0. HLS expires old segments. Window coordinates move backwards at each
        // playlist refresh, while the decoded period continues to advance.
        Timeline.Period period = timeline.getPeriod(player.getCurrentPeriodIndex(), new Timeline.Period());
        return position - period.getPositionInWindowMs();
    }

    @Override public long getDuration() {
        checkMain();
        return current == null ? 0 : Math.max(0, player.getDuration());
    }

    @Override public boolean isPlaying() {
        checkMain();
        return current != null && player.isPlaying();
    }

    @Override public int getBufferedPercentage() {
        checkMain();
        // ExoPlayer exposes its application-looper snapshot; never access the codec from here.
        return current == null || current.source == null || !current.ready
            ? -1 : player.getBufferedPercentage();
    }

    @Override public long getNetSpeed() {
        checkMain();
        Entry entry = current;
        return entry != null && android.os.SystemClock.elapsedRealtime() - entry.transferMs < 2000
            ? entry.bytesPerSecond : 0L;
    }

    @Override public boolean isCacheFile() {
        checkMain();
        return current != null && current.owner != null && current.owner.hadCached();
    }

    @Override public String getVideoDecoderName() {
        checkMain();
        return current == null ? "" : current.decoderName;
    }

    @Override public int getVideoSarNum() {
        checkMain();
        return 1;
    }

    @Override public int getVideoSarDen() {
        checkMain();
        return 1;
    }

    private final class Entry implements Runnable {
        final PlaybackItem item;
        final String mediaId = "gsy-" + (++sequence);
        final int index;
        final long durationMs;
        long startMs = C.TIME_UNSET;
        long selectedMs;
        long pendingSeek;
        FutureTask<Void> work;
        ExoSourceManager owner;
        MediaSource source;
        boolean registered;
        boolean loaded;
        boolean buffering;
        boolean ready;
        boolean firstFrame;
        String decoderName = "";
        int width;
        int height;
        volatile boolean retired;
        volatile long bytesPerSecond, transferMs;

        @Override public void run() {
            if (retired) return;
            bytesPerSecond = owner.getTransferBytesPerSecond();
            transferMs = android.os.SystemClock.elapsedRealtime();
            if (!retired) playback.postDelayed(this, 500);
        }

        Entry(PlaybackItem item, int index, long durationMs) {
            this.item = item;
            this.index = index;
            this.durationMs = durationMs;
        }

        boolean matches(@Nullable MediaItem media) {
            return media != null && mediaId.equals(media.mediaId);
        }
    }

    private final class Events implements AnalyticsListener {
        private final Timeline.Window window = new Timeline.Window();

        private Entry active(EventTime event) {
            Entry selected = current;
            if (selected == null || !selected.matches(player.getCurrentMediaItem())
                || event.windowIndex < 0 || event.windowIndex >= event.timeline.getWindowCount()) return null;
            return selected.matches(event.timeline.getWindow(event.windowIndex, window).mediaItem)
                ? selected : null;
        }

        @Override public void onPlaybackStateChanged(EventTime event, int state) {
            Entry entry = active(event);
            if (entry == null) return;
            long seek = entry.pendingSeek;
            boolean buffering = state == Player.STATE_BUFFERING;
            if (entry.buffering != buffering) {
                entry.buffering = buffering;
                if (listener != null) listener.onBuffering(entry.item, buffering);
            }
            if (entry != current) return;
            if (state == Player.STATE_READY && !entry.ready) {
                entry.ready = true;
                size(entry, player.getVideoSize());
                if (entry == current && listener != null) listener.onReady(entry.item);
                // Audio readiness releases the session's wait without manufacturing a video frame.
                if (entry == current && !entry.firstFrame
                    && player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_AUDIO)
                    && !player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_VIDEO)) {
                    if (listener != null) listener.onAudioReady(entry.item);
                }
                applySeek(entry, seek);
            } else if (state == Player.STATE_ENDED) {
                if (seek != 0 && entry.ready) completeSeek(entry, seek);
                else if (listener != null && entry.pendingSeek == 0) listener.onEnded(entry.item);
            } else if (state == Player.STATE_READY) {
                completeSeek(entry, seek);
            }
        }

        @Override public void onTracksChanged(EventTime event, Tracks changed) {
            Entry entry = active(event);
            if (entry != null && listener != null) listener.onTracksChanged(entry.item);
        }

        @Override public void onVideoDecoderInitialized(EventTime event, String name,
                                                         long initializedAtMs, long initializationDurationMs) {
            Entry entry = active(event);
            if (entry != null) entry.decoderName = name;
        }

        @Override public void onVideoSizeChanged(EventTime event, VideoSize size) {
            Entry entry = active(event);
            if (entry != null) size(entry, size);
        }

        private void size(Entry entry, VideoSize size) {
            // 17.0.0. Listeners already receive display pixels. Expose unity SAR
            // through PlaybackMetrics so hosts do not scale a second time.
            int width = size.pixelWidthHeightRatio > 0 && !Float.isInfinite(size.pixelWidthHeightRatio)
                ? Math.round(size.width * size.pixelWidthHeightRatio) : size.width;
            if (listener == null || width <= 0 || size.height <= 0
                || entry.width == width && entry.height == size.height) return;
            entry.width = width;
            entry.height = size.height;
            listener.onVideoSizeChanged(entry.item, width, size.height);
        }

        @Override public void onRenderedFirstFrame(EventTime event, Object surface, long renderTimeMs) {
            Entry entry = active(event);
            if (entry == null || entry.firstFrame || output == null || surface != output
                || !output.isValid() || renderTimeMs < outputStartMs || renderTimeMs < entry.selectedMs) return;
            entry.firstFrame = true;
            if (listener != null) listener.onFirstFrame(entry.item);
        }

        @Override public void onPlayerError(EventTime event, PlaybackException error) {
            Entry entry = active(event);
            if (entry != null) fail(entry, new DecoderFailure("Media3", error.errorCode, 0, error));
        }
    }

    /**
     * Media3 indexes sources by MediaItem. Distinct GSY requests can share a URI even when
     * their headers differ. Scope the item AND the event timeline without publishing headers.
     */
    private static final class ScopedSource extends WrappingMediaSource {
        private final MediaItem item;

        ScopedSource(MediaSource source, String mediaId) {
            super(source);
            item = source.getMediaItem().buildUpon().setMediaId(mediaId).build();
        }

        @Override public MediaItem getMediaItem() { return item; }

        @Nullable @Override public Timeline getInitialTimeline() {
            Timeline initial = super.getInitialTimeline();
            return initial == null ? null : scoped(initial);
        }

        @Override protected void onChildSourceInfoRefreshed(Timeline timeline) {
            refreshSourceInfo(scoped(timeline));
        }

        private Timeline scoped(Timeline timeline) {
            return new ForwardingTimeline(timeline) {
                @Override public Window getWindow(int index, Window target, long projectionUs) {
                    Window result = super.getWindow(index, target, projectionUs);
                    result.mediaItem = item;
                    return result;
                }
            };
        }
    }
}
