package tv.danmaku.ijk.media.exo2;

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
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.RenderersFactory;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.ForwardingTimeline;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.WrappingMediaSource;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager;
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager.PreloadStatus;
import androidx.media3.exoplayer.source.preload.PreloadException;
import androidx.media3.exoplayer.source.preload.PreloadManagerListener;

import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PreloadingEngine;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Post-16.0.0. One list, one player and at most one speculative VOD source.
 * Select the same immutable item instance to take over its samples. Changing accounts or
 * replacing a source requires a new item. Never pass live streams to preload().
 *
 * The limits are Media3 buffering targets. A segment may exceed either target and these
 * settings do not impose a hard cap on HTTP traffic. Only the selected item owns a renderer.
 */
public final class Media3FeedBackend implements PreloadingEngine {
    private static final int MAX_PRELOAD_MS = 3000;
    private static final int PRELOAD_BUFFER_BYTES = 8 * 1024 * 1024;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService sources = Executors.newSingleThreadExecutor(
        task -> new Thread(task, "GSY feed sources"));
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

    public Media3FeedBackend(Context context) {
        this(context, new DefaultRenderersFactory(context.getApplicationContext())
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER));
    }

    Media3FeedBackend(Context context, RenderersFactory renderers) {
        checkMain();
        app = context.getApplicationContext();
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
        }).setRenderersFactory(renderers).setLoadControl(new DefaultLoadControl.Builder()
            // Media3 defers preload while the current source loads. The standard 50 s
            // streaming buffer exhausts many clips before the first neighbour gets a turn.
            .setBufferDurationsMsForStreaming(2 * MAX_PRELOAD_MS, 4 * MAX_PRELOAD_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS)
            .setPlayerTargetBufferBytes(PlayerId.PRELOAD.name, PRELOAD_BUFFER_BYTES).build());
        preloader = builder.build();
        try {
            player = builder.buildExoPlayer(new ExoPlayer.Builder(app));
        } catch (RuntimeException | Error failure) {
            sources.shutdown();
            preloader.release();
            throw failure;
        }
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

    private static void checkMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Call the feed engine on the main thread");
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

    @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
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
        this.playWhenReady = playWhenReady;
        boolean promote = next != null && next.item == item && next.index == index;
        Entry selected = promote ? next : new Entry(item, index, 0);
        current = selected;
        selected.selectedMs = SystemClock.elapsedRealtime();
        if (promote) {
            if (selected.source != null) play(selected);
            // A pending source build will now complete as the selected item.
        } else {
            retire(next);
            prepare(selected);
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
        if (item == null || durationMs <= 0 || current != null && item == current.item) return;
        int type = ExoSourceManager.inferContentType(item.url, item.overrideExtension);
        if (type == C.CONTENT_TYPE_RTSP || type == ExoSourceManager.TYPE_RTMP) return;
        candidate = new Entry(item, index, durationMs);
        prepare(candidate);
    }

    private void prepare(Entry entry) {
        entry.work = sources.submit(() -> {
            PlaybackItem item = entry.item;
            ExoSourceManager manager = ExoSourceManager.newInstance(app, item.headers);
            try {
                boolean cache = item.cache && ExoSourceManager.supportsHttpCache(item.url, item.overrideExtension);
                if (cache) manager.attach(new ExoSourceManager.PreparedCache(
                    app, item.cacheDir, item.url, item.overrideExtension, item.headers));
                MediaSource source = manager.getMediaSource(item.url, !item.headers.isEmpty(),
                    cache, item.looping, item.cacheDir, item.overrideExtension, true);
                MediaSource scoped = new ScopedSource(source, entry.mediaId);
                main.post(() -> accept(entry, manager, scoped));
            } catch (RuntimeException | LinkageError failure) {
                manager.release();
                main.post(() -> fail(entry, failure));
            }
        });
    }

    private void accept(Entry entry, ExoSourceManager manager, MediaSource source) {
        if (entry != candidate && entry != current) {
            manager.release();
            return;
        }
        entry.owner = manager;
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

    private void play(Entry entry) {
        try {
            MediaSource source = entry.registered
                ? preloader.getMediaSource(entry.source.getMediaItem()) : entry.source;
            if (source == null) throw new IllegalStateException("Selected preload disappeared");
            player.setRepeatMode(entry.item.looping ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            if (entry.startMs == C.TIME_UNSET) player.setMediaSource(source);
            else player.setMediaSource(source, entry.startMs);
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
            player.stop();
            player.clearMediaItems();
        }
        retire(entry);
        if (listener != null) listener.onError(entry.item, error, speculative);
    }

    private void retire(@Nullable Entry entry) {
        if (entry == null) return;
        entry.work.cancel(false);
        if (entry.registered) preloader.remove(entry.source.getMediaItem());
        // PreloadMediaSource removal and the player's source detach are both enqueued on
        // this shared looper. Drop the GSY cache leases only after those operations.
        if (entry.owner != null && !playback.post(entry.owner::release)) entry.owner.release();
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
        if (!released) player.setVolume(muted ? 0f : 1f);
    }

    @Override public void seekTo(long positionMs) {
        checkMain();
        if (current == null) return;
        current.startMs = Math.max(0, positionMs);
        if (current.source != null) player.seekTo(current.startMs);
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

    @Override public long getDuration() {
        checkMain();
        return current == null ? 0 : Math.max(0, player.getDuration());
    }

    @Override public boolean isPlaying() {
        checkMain();
        return current != null && player.isPlaying();
    }

    private final class Entry {
        final PlaybackItem item;
        final String mediaId = "feed-" + (++sequence);
        final int index;
        final long durationMs;
        long startMs = C.TIME_UNSET;
        long selectedMs;
        Future<?> work;
        ExoSourceManager owner;
        MediaSource source;
        boolean registered;
        boolean loaded;
        boolean buffering;
        boolean ready;
        boolean firstFrame;
        int width;
        int height;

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
            boolean buffering = state == Player.STATE_BUFFERING;
            if (entry.buffering != buffering) {
                entry.buffering = buffering;
                if (listener != null) listener.onBuffering(entry.item, buffering);
            }
            if (entry != current || listener == null) return;
            if (state == Player.STATE_READY && !entry.ready) {
                entry.ready = true;
                size(entry, player.getVideoSize());
                if (entry == current && listener != null) listener.onReady(entry.item);
                // Audio-only streams never emit onRenderedFirstFrame; unblock UI and neighbor preload.
                if (entry == current && !entry.firstFrame
                    && player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_AUDIO)
                    && !player.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_VIDEO)) {
                    entry.firstFrame = true;
                    if (listener != null) listener.onFirstFrame(entry.item);
                }
            } else if (state == Player.STATE_ENDED) {
                listener.onEnded(entry.item);
            }
        }

        @Override public void onVideoSizeChanged(EventTime event, VideoSize size) {
            Entry entry = active(event);
            if (entry != null) size(entry, size);
        }

        private void size(Entry entry, VideoSize size) {
            int width = size.pixelWidthHeightRatio > 0 && size.pixelWidthHeightRatio != 1f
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
            if (entry != null) fail(entry, error);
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
