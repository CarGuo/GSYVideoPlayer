package com.shuyu.gsyvideoplayer.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import java.util.ArrayList;
import java.util.concurrent.TimeoutException;

/**
 * 17.0.0. Opt-in VOD queue policy. A backend implementing PreloadingEngine keeps
 * its own buffering strategy. Other factories must create independent players
 * that can prepare paused and without an output. They get one muted standby
 * player. Its readiness is a successful prepare, not a promise that a given
 * number of milliseconds have been downloaded. A zero budget cancels either mode.
 *
 * Pass the resulting engine to PlaybackController. It alone grants focus and
 * owns Surface, foreground and metering decisions. Resolve per-source capabilities
 * again after selection, as the foreground decoder can change.
 */
public final class FeedEngineFactory implements PlaybackEngine.Factory {
    private final PlaybackEngine.Factory backend;
    private final long prepareTimeoutMs;

    public FeedEngineFactory(PlaybackEngine.Factory backend) {
        this(backend, 15_000L);
    }

    public FeedEngineFactory(PlaybackEngine.Factory backend, long prepareTimeoutMs) {
        if (backend == null || prepareTimeoutMs <= 0) throw new IllegalArgumentException("Invalid feed configuration");
        this.backend = backend;
        this.prepareTimeoutMs = prepareTimeoutMs;
    }

    @Override public PreloadingEngine create(Context context) {
        Context app = context.getApplicationContext();
        PlaybackEngine engine = backend.create(app);
        if (engine instanceof PreloadingEngine) return (PreloadingEngine) engine;
        if (engine == null) throw new IllegalStateException("Missing feed engine");
        return new Pair(app, engine);
    }

    private final class Pair implements PreloadingEngine, ReleaseCompletion, PlaybackEngine.OutputFence {
        private final Context app;
        private final Handler main = new Handler(Looper.getMainLooper());
        private Slot current, pending;
        private Listener listener;
        private Surface output;
        private boolean muted, released, requested, outputDeferred;
        private int retiring, handingOff;
        private boolean disposalFailed, handoffFailed, closeQueued;
        private final ArrayList<ReleaseCompletion.Callback> completions = new ArrayList<>();
        private final ArrayList<Runnable> outputBarriers = new ArrayList<>();
        private final ArrayList<OutputFence> retiringOutputs = new ArrayList<>();
        private float left = 1, right = 1, speed = 1;

        Pair(Context app, PlaybackEngine engine) {
            this.app = app;
            current = new Slot(engine, null, -1);
        }

        @Override public void preload(PlaybackItem item, int index, long durationMs) {
            if (released) return;
            if (item == null || durationMs <= 0 || item.live || current.item == null ||
                    current.item.live || item == current.item || index < 0 || index == current.index) {
                cancel();
                return;
            }
            if (pending != null && pending.item == item && pending.index == index) return;
            cancel();
            PlaybackEngine player = backend.create(app);
            if (player == null || player == current.player) {
                throw new IllegalStateException("An independent engine is required for preloading");
            }
            Slot slot = new Slot(player, item, index);
            pending = slot;
            try {
                player.setListener(slot);
                player.setMuted(true);
                main.postDelayed(slot.deadline, prepareTimeoutMs);
                player.selectStandby(item, index);
            } catch (RuntimeException failure) {
                if (pending == slot) cancel();
                throw failure;
            }
        }

        private void cancel() {
            Slot slot = pending;
            if (slot == null) return;
            pending = null;
            main.removeCallbacks(slot.deadline);
            retire(slot, false);
        }

        // 17.0.0. The two decoder Loopers run independently. An asynchronous release
        // has not relinquished the Surface until the old driver has actually closed.
        // Do not race a second BufferQueue producer onto the same output, even when
        // another swipe, stop or window change arrives during the handoff.
        private void retire(Slot slot, boolean outputOwner) {
            ReleaseCompletion completion = slot.player.capability(ReleaseCompletion.class);
            OutputFence fence = slot.player.capability(OutputFence.class);
            retiring++;
            if (outputOwner) handingOff++;
            if (completion != null) {
                if (fence != null) retiringOutputs.add(fence);
                completion.whenReleased(ok -> {
                    retiringOutputs.remove(fence);
                    retired(outputOwner, ok);
                });
            }
            slot.player.release();
            if (completion == null) retired(outputOwner, true);
        }

        private void retired(boolean outputOwner, boolean success) {
            retiring--;
            disposalFailed |= !success;
            if (outputOwner) {
                handoffFailed |= !success;
                if (--handingOff == 0) {
                    ArrayList<Runnable> barriers = new ArrayList<>(outputBarriers);
                    outputBarriers.clear();
                    for (Runnable barrier : barriers) barrier.run();
                }
                if (handingOff == 0 && !released && current.item != null && !current.terminal) {
                    if (handoffFailed) {
                        handoffFailed = false;
                        if (current.item != null) {
                            current.onError(current.item, new IllegalStateException("Previous output was not released"), false);
                        }
                    } else activate();
                }
            }
            notifyReleased();
        }

        @Override public void whenReleased(ReleaseCompletion.Callback listener) {
            if (closeQueued && retiring == 0) listener.onReleased(!disposalFailed);
            else completions.add(listener);
        }

        private void notifyReleased() {
            if (!closeQueued || retiring != 0) return;
            for (ReleaseCompletion.Callback callback : completions) callback.onReleased(!disposalFailed);
            completions.clear();
        }

        @Override public void select(PlaybackItem item, int index, boolean playWhenReady) {
            if (released) return;
            if (item == null || index < 0) throw new IllegalArgumentException("Invalid selection");
            requested = playWhenReady;
            Slot next = pending;
            if (next == null || next.item != item || next.index != index) {
                cancel();
                current = new Slot(current.player, item, index);
                current.player.setListener(current);
                if (handingOff == 0 && outputDeferred) configureOutput(current.player);
                current.player.select(item, index, playWhenReady && handingOff == 0);
                return;
            }
            // Promote the exact attempt, including an in-flight preparation. Only an
            // earlier onPreloaded counts as a warm selection. Never fabricate a frame.
            Slot previous = current;
            pending = null;
            current = next;
            outputDeferred = true;
            main.removeCallbacks(next.deadline);
            retire(previous, true);
        }

        private void configureOutput(PlaybackEngine player) {
            if (handoffFailed) throw new IllegalStateException("Previous output was not released");
            player.setSurface(output);
            // 17.0.0. Do not issue a synthetic unity-gain command to 16 engines.
            if (player.supportsVolume()) player.setVolume(left, right);
            else if (left != 1f || right != 1f) throw new UnsupportedOperationException("Volume unavailable");
            player.setMuted(muted);
            outputDeferred = false;
        }

        private void activate() {
            Slot next = current;
            PlaybackItem item = next.item;
            PlaybackEngine player = next.player;
            try {
                configureOutput(player);
                if (next.pendingSeek >= 0) {
                    long position = next.pendingSeek;
                    next.pendingSeek = -1;
                    player.seekTo(position);
                }
            } catch (RuntimeException failure) {
                if (next.visible(item)) listener.onError(item, failure, false);
                return;
            }
            if (speed != 1f) {
                try { player.setSpeed(speed); }
                catch (UnsupportedOperationException rejected) { next.onSpeedRejected(item, rejected); }
            }
            if (next.visible(item) && next.width > 0) listener.onVideoSizeChanged(item, next.width, next.height);
            if (next.visible(item) && next.buffering) listener.onBuffering(item, true);
            if (next.visible(item) && next.audio) listener.onAudioReady(item);
            if (next.visible(item) && next.ready) listener.onReady(item);
            if (!released && current == next && item != null) player.setPlayWhenReady(requested);
        }

        @Override public void whenOutputDetached(Surface previous, Runnable onDetached) {
            if (released) whenReleased(ok -> onDetached.run());
            else if (handingOff > 0) outputBarriers.add(onDetached);
            else current.player.whenOutputDetached(previous, onDetached);
        }

        @Override public void awaitOutputDetached(Surface previous) {
            // Promotion retires the old producer asynchronously. A destroyed
            // Surface can still belong to it until its release callback arrives.
            for (OutputFence outgoing : retiringOutputs) outgoing.awaitOutputDetached(previous);
            if (released) return;
            OutputFence owner = current.player.capability(OutputFence.class);
            if (owner != null) owner.awaitOutputDetached(previous);
        }

        @Override public void setListener(Listener value) { listener = value; }
        @Override public void setSurface(Surface value) {
            if (handingOff == 0) current.player.setSurface(value);
            output = value;
        }
        @Override public boolean supportsVolume() { return current.player.supportsVolume(); }
        @Override public void setVolume(float l, float r) {
            if (!supportsVolume()) throw new UnsupportedOperationException("Volume unavailable");
            if (handingOff == 0) current.player.setVolume(l, r);
            left = l;
            right = r;
        }
        @Override public void setMuted(boolean value) {
            if (handingOff == 0) current.player.setMuted(value);
            muted = value;
        }
        @Override public void setSpeed(float value) {
            float previous = speed;
            speed = value;
            try { current.player.setSpeed(value); }
            catch (RuntimeException failure) { speed = previous; throw failure; }
        }
        // A client may hold the capability across selections. Do not leak the old
        // decoder or expose the standby decoder's requests before it takes over.
        private <T> T selected(Class<T> type) {
            return released || current.item == null ? null : current.player.capability(type);
        }
        private final PlaybackMetrics metrics = new PlaybackMetrics() {
            @Override public int getBufferedPercentage() {
                PlaybackMetrics m = selected(PlaybackMetrics.class);
                return m == null ? -1 : m.getBufferedPercentage();
            }
            @Override public long getNetSpeed() {
                PlaybackMetrics m = selected(PlaybackMetrics.class);
                return m == null ? 0 : m.getNetSpeed();
            }
            @Override public float getAppliedPlaybackSpeed() {
                PlaybackMetrics m = selected(PlaybackMetrics.class);
                return m == null ? Float.NaN : m.getAppliedPlaybackSpeed();
            }
            @Override public int getVideoSarNum() {
                PlaybackMetrics m = selected(PlaybackMetrics.class);
                return m == null ? 1 : m.getVideoSarNum();
            }
            @Override public int getVideoSarDen() {
                PlaybackMetrics m = selected(PlaybackMetrics.class);
                return m == null ? 1 : m.getVideoSarDen();
            }
            @Override public boolean isCacheFile() {
                PlaybackMetrics m = selected(PlaybackMetrics.class);
                return m != null && m.isCacheFile();
            }
        };

        private final VideoDecoderInfo decoder = new VideoDecoderInfo() {
            @Override public String getVideoDecoderName() {
                VideoDecoderInfo info = selected(VideoDecoderInfo.class);
                return info == null ? "" : info.getVideoDecoderName();
            }
            @Override public boolean isHardwareVideoDecoder() {
                VideoDecoderInfo info = selected(VideoDecoderInfo.class);
                return info != null && info.isHardwareVideoDecoder();
            }
        };
        private final TrackSelection tracks = new TrackSelection() {
            @Override public java.util.List<Track> tracks() {
                TrackSelection selection = selected(TrackSelection.class);
                return selection == null ? java.util.Collections.emptyList() : selection.tracks();
            }
            @Override public boolean select(String id) {
                TrackSelection selection = selected(TrackSelection.class);
                return selection != null && selection.select(id);
            }
            @Override public boolean canAuto(int type) {
                TrackSelection selection = selected(TrackSelection.class);
                return selection != null && selection.canAuto(type);
            }
            @Override public boolean auto(int type) {
                TrackSelection selection = selected(TrackSelection.class);
                return selection != null && selection.auto(type);
            }
        };

        @Override public <T> T capability(Class<T> type) {
            if (type == OutputFence.class) return type.cast(this);
            if (released) return null;
            if (type.isInstance(this)) return type.cast(this);
            T feature = current.player.capability(type);
            if (feature == null) return null;
            if (type == PlaybackMetrics.class) return type.cast(metrics);
            if (type == VideoDecoderInfo.class) return type.cast(decoder);
            if (type == TrackSelection.class) return type.cast(tracks);
            return feature;
        }
        @Override public void setPlayWhenReady(boolean value) {
            requested = value;
            if (handingOff == 0) current.player.setPlayWhenReady(value);
        }
        @Override public boolean supportsSpeed() { return current.player.supportsSpeed(); }
        @Override public boolean isSeekable() { return current.player.isSeekable(); }
        @Override public void seekTo(long ms) {
            if (ms < 0) throw new IllegalArgumentException("Negative position");
            if (handingOff != 0) current.pendingSeek = ms;
            else current.player.seekTo(ms);
        }
        @Override public long getCurrentPosition() { return current.player.getCurrentPosition(); }
        @Override public long getStreamPositionMs() { return current.player.getStreamPositionMs(); }
        @Override public long getDuration() { return current.player.getDuration(); }
        @Override public boolean isPlaying() { return current.player.isPlaying(); }

        @Override public void stop() {
            if (released) return;
            cancel();
            requested = false;
            current = new Slot(current.player, null, -1);
            current.player.setListener(null);
            current.player.stop();
        }

        @Override public void release() {
            if (released) return;
            released = true;
            listener = null;
            output = null;
            try { cancel(); }
            finally {
                retire(current, false);
                closeQueued = true;
                notifyReleased();
            }
        }

        /** One listener per attempt, even when a caller retries the same immutable item. */
        private final class Slot implements Listener {
            final PlaybackEngine player;
            final PlaybackItem item;
            final int index;
            final Runnable deadline;
            int width, height;
            long pendingSeek = -1;
            boolean ready, buffering, audio, reported, terminal;

            Slot(PlaybackEngine player, PlaybackItem item, int index) {
                this.player = player;
                this.item = item;
                this.index = index;
                deadline = () -> {
                    if (pending == this) onError(item, new TimeoutException("Feed preload timed out"), true);
                };
            }

            boolean visible(PlaybackItem value) {
                return current == this && item == value && listener != null && !released && !terminal && handingOff == 0;
            }

            @Override public boolean handlesSeekTimeout() {
                return listener != null && listener.handlesSeekTimeout();
            }

            @Override public void onDecoderRetry(PlaybackItem value) {
                if (item != value) return;
                ready = false;
                if (visible(value)) listener.onDecoderRetry(item);
            }

            private void reportPrepared() {
                if (pending != this || reported || !ready || buffering) return;
                reported = true;
                main.removeCallbacks(deadline);
                if (listener != null) listener.onPreloaded(item);
            }

            @Override public void onError(PlaybackItem value, Throwable reason, boolean preload) {
                if (item != value || terminal) return;
                terminal = true;
                if (pending == this) {
                    cancel();
                    if (listener != null) listener.onError(item, reason, true);
                } else if (current == this && listener != null && !released) {
                    listener.onError(item, reason, false);
                }
            }
            @Override public void onReady(PlaybackItem value) {
                if (item != value) return;
                ready = true;
                if (visible(value)) listener.onReady(item);
                else reportPrepared();
            }
            @Override public void onBuffering(PlaybackItem value, boolean busy) {
                if (item != value) return;
                buffering = busy;
                if (visible(value)) listener.onBuffering(item, busy);
                else reportPrepared();
            }
            @Override public void onAudioReady(PlaybackItem value) {
                if (item != value) return;
                audio = true;
                if (visible(value)) listener.onAudioReady(item);
            }
            @Override public void onVideoSizeChanged(PlaybackItem value, int w, int h) {
                if (item != value || w <= 0 || h <= 0) return;
                width = w;
                height = h;
                if (visible(value)) listener.onVideoSizeChanged(item, w, h);
            }
            @Override public void onSpeedRejected(PlaybackItem value, Throwable reason) {
                if (visible(value)) {
                    speed = 1;
                    listener.onSpeedRejected(item, reason);
                }
            }
            @Override public void onSeekComplete(PlaybackItem value) {
                if (visible(value)) listener.onSeekComplete(item);
            }
            @Override public void onSeekRejected(PlaybackItem value, Throwable reason) {
                if (visible(value)) listener.onSeekRejected(item, reason);
            }
            @Override public void onTracksChanged(PlaybackItem value) {
                if (visible(value)) listener.onTracksChanged(item);
            }
            @Override public void onFirstFrame(PlaybackItem value) {
                if (visible(value)) listener.onFirstFrame(item);
            }
            @Override public void onEnded(PlaybackItem value) {
                if (value != item || terminal || released) return;
                if (pending == this) onError(value, new IllegalStateException("Standby decoder ended"), true);
                else if (current == this && listener != null) {
                    // 17.0.0. A terminal event belongs to the selection immediately,
                    // including while the old producer is still relinquishing output.
                    terminal = handingOff > 0;
                    listener.onEnded(item);
                }
            }
        }
    }
}
