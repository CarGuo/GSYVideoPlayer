package com.shuyu.gsyvideoplayer.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.ThumbnailUtils;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.shuyu.gsyvideoplayer.listener.GSYVideoGifSaveListener;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Records a short GIF, or encodes caller-owned image files. */
public class GifCreateHelper {
    private static final long MAX_DURATION_MS = 60_000L;
    private static final long MAX_STAGING_BYTES = 64L << 20;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> new Thread(task, "GSY-GifEncoder"));
    private final StandardGSYVideoPlayer player;
    private final GSYVideoGifSaveListener listener;
    private final int delay;
    private final int sampleSize;
    private final int scale;
    private final int frequency;
    private Recording current;
    private Recording capturing;
    private volatile boolean released;

    public GifCreateHelper(StandardGSYVideoPlayer player, GSYVideoGifSaveListener listener) {
        this(player, listener, 0, 1, 5, 50);
    }

    public GifCreateHelper(StandardGSYVideoPlayer player, GSYVideoGifSaveListener listener,
                           int delay, int inSampleSize, int scaleSize, int frequencyCount) {
        this.player = player;
        this.listener = listener;
        this.delay = delay;
        sampleSize = Math.max(1, inSampleSize);
        scale = Math.max(1, scaleSize);
        frequency = Math.max(1, frequencyCount);
    }

    private void onMain(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else main.post(task);
    }

    public void startGif(File tmpPicPath) {
        onMain(() -> {
            if (released) return;
            if (current != null) current.cancel();
            current = new Recording(tmpPicPath);
            main.post(current);
        });
    }

    public void stopGif(File path) {
        onMain(() -> {
            Recording recording = current;
            current = null;
            if (recording == null) {
                if (!released && listener != null) listener.result(false, null);
                return;
            }
            main.removeCallbacks(recording);
            recording.stopped = true;
            recording.target = path;
            if (!recording.inFlight) recording.finish();
        });
    }

    /** Stop sampling, preserving the frames for a subsequent stopGif call. */
    public void cancelTask() {
        onMain(() -> {
            if (current != null) {
                main.removeCallbacks(current);
                current.paused = true;
            }
        });
    }

    public void release() {
        onMain(() -> {
            released = true;
            if (current != null) current.cancel();
            current = null;
            // A final frame may still be in the GL/PixelCopy callback. Let the worker
            // drain its close task and time out instead of rejecting that final task.
        });
    }

    // Post-15.0.0 / R04, R06: the UI owns the recording identity and one pending shot.
    // The worker owns exactly one private stream. A late frame always returns to its own recording.
    private final class Recording implements Runnable {
        final File directory;
        final long started = SystemClock.uptimeMillis();
        final AnimatedGifEncoder encoder = new AnimatedGifEncoder();
        boolean inFlight, stopped, paused;
        volatile boolean cancelled;
        File target;
        File staging;
        GifStagingStream output;
        int count;
        long previousFrame;
        boolean failed;

        Recording(File directory) {
            this.directory = directory;
        }

        @Override public void run() {
            if (current != this || stopped || paused || released || player == null) return;
            long now = SystemClock.uptimeMillis();
            if (now - started >= MAX_DURATION_MS) return;
            // Enforce one outstanding bitmap across a rapid stop/start, including
            // the final delayed callback of the preceding recording.
            if (capturing != null) {
                main.postDelayed(this, frequency);
                return;
            }
            capturing = this;
            inFlight = true;
            player.taskShotPic(bitmap -> onMain(() -> {
                if (cancelled || released || bitmap == null) {
                    if (bitmap != null) bitmap.recycle();
                    frameDone(now, false);
                    return;
                }
                worker.execute(() -> {
                    boolean full = false;
                    try {
                        if (!cancelled && !released) {
                            if (output == null) {
                                if (directory == null || (!directory.isDirectory() && !directory.mkdirs()
                                        && !directory.isDirectory())) throw new IOException();
                                staging = File.createTempFile(".gsy-gif-", ".part", directory);
                                output = new GifStagingStream(staging, MAX_STAGING_BYTES);
                                if (!encoder.start(output)) throw new IOException();
                                encoder.setRepeat(0);
                            }
                            int frameDelay = delay > 0 ? delay : count == 0 ? frequency : (int) (now - previousFrame);
                            encoder.setDelay(frameDelay);
                            int downsample = Math.max(scale, sampleSize);
                            full = !output.endFrame(addScaledFrame(encoder, bitmap, bitmap.getWidth() / downsample,
                                    bitmap.getHeight() / downsample));
                            if (!full) {
                                count++;
                                previousFrame = now;
                            } else if (count == 0) {
                                closeAndDiscard();
                            }
                        }
                    } catch (IOException | RuntimeException failure) {
                        failed = true;
                        full = true;
                        closeAndDiscard();
                    } finally {
                        bitmap.recycle();
                        boolean limit = full;
                        main.post(() -> frameDone(now, limit));
                    }
                });
            }));
        }

        void frameDone(long captured, boolean full) {
            inFlight = false;
            if (capturing == this) capturing = null;
            if (cancelled) return;
            if (stopped) finish();
            else if (!paused && !full && !released && current == this) {
                main.postAtTime(this, captured + frequency);
            }
        }

        void cancel() {
            main.removeCallbacks(this);
            cancelled = true;
            if (inFlight || count != 0) worker.execute(this::closeAndDiscard);
        }

        void finish() {
            if (count == 0) {
                if (!released && listener != null) listener.result(false, null);
                return;
            }
            worker.execute(() -> {
                boolean saved = false;
                try {
                    if (output != null) output.beginTrailer();
                    if (!released && !failed && count > 2 && encoder.finish()) {
                        output.close();
                        output = null;
                        if (listener != null) listener.process(count, count);
                        saved = FileUtils.writeAtomically(target, out -> {
                            try (BufferedInputStream input = new BufferedInputStream(new FileInputStream(staging))) {
                                byte[] buffer = new byte[16 * 1024];
                                int length;
                                while (!released && (length = input.read(buffer)) != -1) {
                                    out.write(buffer, 0, length);
                                }
                                return !released;
                            }
                        });
                    }
                } catch (IOException | RuntimeException failure) {
                    saved = false;
                } finally {
                    closeAndDiscard();
                }
                boolean result = saved;
                main.post(() -> {
                    if (!released && listener != null) listener.result(result, count > 2 ? target : null);
                });
            });
        }

        void closeAndDiscard() {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException ignored) {
                    // A failed stream is never published.
                }
                output = null;
            }
            if (staging != null) {
                staging.delete();
                staging = null;
            }
        }
    }

    private static boolean addScaledFrame(AnimatedGifEncoder encoder, Bitmap bitmap, int width, int height) {
        // GIF has a single logical canvas. A rotation must not cause the
        // encoder to retain an additional full-size intermediate bitmap.
        width = encoder.sizeSet ? encoder.width : Math.max(1, width);
        height = encoder.sizeSet ? encoder.height : Math.max(1, height);
        if (!fitsGif(width, height)) return false;
        Bitmap frame = ThumbnailUtils.extractThumbnail(bitmap, width, height);
        if (frame == null) return false;
        try {
            return encoder.addFrame(frame);
        } finally {
            if (frame != bitmap) frame.recycle();
        }
    }

    private static boolean fitsGif(int width, int height) {
        // Unsigned 16-bit GIF dimensions and memory for decoded, scaled and quantized pixels.
        return width <= 0xffff && height <= 0xffff
                && (long) width * height <= Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory()) / 32;
    }

    /** Synchronous worker API. Input files are borrowed, even if encoding or publication fails. */
    public void createGif(File file, List<String> pics, int delay, int inSampleSize, int scaleSize,
                          GSYVideoGifSaveListener callback) {
        boolean saved = pics != null && scaleSize > 0 && inSampleSize > 0 && FileUtils.writeAtomically(file, stream -> {
            File target = file.getCanonicalFile();
            AnimatedGifEncoder encoder = new AnimatedGifEncoder();
            if (!encoder.start(stream)) return false;
            encoder.setRepeat(0);
            encoder.setDelay(delay);
            boolean hasFrame = false;
            for (int i = 0; i < pics.size(); i++) {
                String path = pics.get(i);
                if (path == null) continue;
                if (target.equals(new File(path).getCanonicalFile())) return false;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(path, options);
                if (options.outWidth <= 0 || options.outHeight <= 0) continue;
                int factor = Math.max(scaleSize, inSampleSize);
                int width = Math.max(1, options.outWidth / factor);
                int height = Math.max(1, options.outHeight / factor);
                if (!fitsGif(width, height)) return false;
                options.inJustDecodeBounds = false;
                options.inSampleSize = Math.max(inSampleSize, Integer.highestOneBit(scaleSize));
                Bitmap bitmap = BitmapFactory.decodeFile(path, options);
                if (bitmap == null) continue;
                try {
                    if (!addScaledFrame(encoder, bitmap, width, height)) return false;
                    hasFrame = true;
                } finally {
                    bitmap.recycle();
                }
                if (callback != null) callback.process(i + 1, pics.size());
            }
            return hasFrame && encoder.finish();
        });
        if (callback != null) callback.result(saved, file);
    }
}
