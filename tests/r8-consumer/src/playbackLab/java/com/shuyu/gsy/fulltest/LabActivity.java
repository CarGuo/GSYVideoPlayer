package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Process;
import java.nio.charset.StandardCharsets;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import android.graphics.SurfaceTexture;
import com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine;
import com.shuyu.gsyvideoplayer.media3.Media3Engine;
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.ui.VideoOutput;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 17.0.0. Exercise the standard API with a real TextureView in each window. */
public final class LabActivity extends AppCompatActivity {
    private boolean firstRow = true;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private StandardGSYVideoPlayer host;
    private Output inline, expanded;
    private PlaybackController lastClosed;
    private String mode, path, alternate;
    private int engine, count, sample, starts, loops, seconds;
    private long started, prepared, rendered, first, seek, sought, moved, lastUpdate, maxGap;
    private long frames, prior, lastProgress, lastReport, sessionStart, previousLoop, coverPosition;
    private long beforeSeek, lastTick, maxTickGap, maxProgressGap;
    private long resumeFrames, recoveredFrame;
    private boolean videoOnly, done, coverPending, covered, returned, verified, loopOnError;
    private int runId;

    private static long now() { return SystemClock.elapsedRealtime(); }
    private void log(String s) {
        long elapsed = now();
        io.execute(() -> write(elapsed, s));
    }

    private void write(long elapsed, String message) {
        try (FileOutputStream stream = new FileOutputStream(LabResults.file(this), !firstRow)) {
            String line = runId + " " + Process.myPid() + " " + elapsed + " " + message + "\n";
            stream.write(line.getBytes(StandardCharsets.UTF_8));
            firstRow = false;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot record playback result", e);
        }
    }

    private final class Output extends TextureView implements TextureView.SurfaceTextureListener {
        private final VideoOutput.Callback target;
        private int updates, videoFrames;
        private long timestamp, lastVideoFrame;
        private Surface surface;
        Output(Context context, VideoOutput.Callback target) {
            super(context);
            this.target = target;
            setSurfaceTextureListener(this);
        }
        @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
            surface = new Surface(texture);
            target.available(surface);
        }
        @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {}
        @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
            target.destroyed(surface);
            surface.release();
            return true;
        }
        @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {
            LabActivity a = LabActivity.this;
            if (done || host == null || this != (host.isIfCurrentIsFullscreen() ? expanded : inline)) return;
            long pts = texture.getTimestamp();
            if (pts <= 0 || pts == timestamp) return;
            updates++;
            long t = now();
            timestamp = pts;
            lastVideoFrame = t;
            videoFrames++;
            if ("loop".equals(mode) && a.lastUpdate > 0 && t - a.lastUpdate >= 350) {
                a.log("GAP millis=" + (t - a.lastUpdate) + " prior=" + a.prior
                        + " position=" + host.getCurrentPositionWhenPlaying());
            }
            if (a.lastUpdate != 0) a.maxGap = Math.max(a.maxGap, t - a.lastUpdate);
            a.lastUpdate = t;
            a.frames++;
            if (a.first == 0 && hasImage()) a.first = t;
            // 16.0.0: a stale non-black frame and an advancing audio clock do not prove recovery.
            if (a.returned && a.frames >= a.resumeFrames + 2 && a.recoveredFrame == 0
                    && host.getCurrentPositionWhenPlaying() > Math.max(15000, a.coverPosition + 500)
                    && hasImage()) a.recoveredFrame = a.frames;
            if (a.seek > 0 && a.moved == 0 && host.getCurrentPositionWhenPlaying() >= 5600 && hasImage()) {
                a.moved = t;
            }
        }
        boolean hasImage() {
            TextureView v = this;
            if (!v.isAvailable()) return false;
            Bitmap frame = v.getBitmap(16, 16);
            if (frame == null) return false;
            try {
                int[] pixels = new int[256];
                frame.getPixels(pixels, 0, 16, 0, 0, 16, 16);
                for (int p : pixels) if ((p & 0xffffff) != 0) return true;
                return false;
            } finally { frame.recycle(); }
        }
    }

    public static final class Cover extends Activity {
        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            new Handler(Looper.getMainLooper()).postDelayed(this::finish, 2500);
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams window = getWindow().getAttributes();
        window.screenBrightness = 0.06f;
        getWindow().setAttributes(window);
        root = new FrameLayout(this);
        setContentView(root);
        runId = getIntent().getIntExtra("run", 0);
        mode = getIntent().getStringExtra("mode");
        videoOnly = getIntent().getBooleanExtra("videoOnly", false);
        boolean httpHook = getIntent().getBooleanExtra("httpHook", false);
        loopOnError = getIntent().getBooleanExtra("loopOnError", false);
        engine = getIntent().getIntExtra("engine", 0);
        seconds = getIntent().getIntExtra("seconds", 120);
        count = getIntent().getIntExtra("count", 1);
        if ((httpHook && (engine != 0 || !("slow".equals(mode) || "broken".equals(mode))))
                || (videoOnly && (engine != 0 || !"loop".equals(mode)))
                || (loopOnError && (engine != 0 || !"broken".equals(mode)))
                || engine < 0 || engine > 2 || count < 1 || count > 200 || seconds < 10 || seconds > 43200
                || !("bench".equals(mode) || "loop".equals(mode) || "switch".equals(mode)
                || network())) {
            fail("arguments");
            return;
        }
        log("BEGIN mode=" + mode + " engine=" + engine + " seconds=" + seconds + " count=" + count + " videoOnly=" + videoOnly);
        io.execute(() -> {
            try {
                path = copyFixture("test.mp4");
                if ("switch".equals(mode)) alternate = copyFixture("test4.mp4");
            } catch (IOException e) {
                main.post(() -> fail("fixture"));
                return;
            }
            main.post(() -> {
                if (done) return;
                if ("rtsp".equals(mode) || "redirect".equals(mode)) {
                    path = "rtsp://127.0.0.1:18745/" + mode;
                } else if (network()) {
                    String leaf = "hls".equals(mode) ? "index.m3u8" : "dash".equals(mode) ? "index.mpd" : "video.mp4";
                    path = "http://127.0.0.1:18744/" + mode + "/" + runId + "/" + leaf;
                    if (httpHook) {
                        path = "ijkhttphook:" + path;
                        log("TRANSPORT ijkhttphook");
                    }
                }
                sessionStart = now();
                open();
            });
        });
    }

    private String copyFixture(String name) throws IOException {
        File local = new File(getCacheDir(), name);
        try (InputStream input = getAssets().open(name);
             FileOutputStream out = new FileOutputStream(local)) {
            byte[] data = new byte[32768];
            int n;
            while ((n = input.read(data)) != -1) out.write(data, 0, n);
        }
        return local.getAbsolutePath();
    }

    private boolean network() {
        return "slow".equals(mode) || "broken".equals(mode) || "hls".equals(mode)
                || "dash".equals(mode) || "rtsp".equals(mode) || "redirect".equals(mode);
    }

    private void open() {
        if (done) return;
        PlaybackEngine.Factory[] factories = { IjkPlaybackEngine::new, Media3Engine::new, SystemPlaybackEngine::new };
        starts = 0;
        prepared = rendered = first = seek = sought = moved = lastUpdate = maxGap = frames = prior = 0;
        verified = false;
        started = lastProgress = lastTick = now();
        host = new StandardGSYVideoPlayer(this);
        host.setEngineFactory(videoOnly ? IjkPlaybackEngine::videoOnly : factories[engine]);
        host.setNeedMute(true);
        inline = expanded = null;
        host.setVideoOutput((ctx, callback) -> {
            Output output = new Output(ctx, callback);
            if (inline == null) inline = output;
            else expanded = output;
            return output;
        });
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... args) { starts++; prepared = now(); }
            @Override public void onPlayError(String url, Object... args) { fail("playback"); }
            @Override public void onAutoComplete(String url, Object... args) { fail("unexpected-end"); }
        });
        root.addView(host, new FrameLayout.LayoutParams(-1, 640));
        String source = alternate != null && sample % 2 == 1 ? alternate : path;
        if (!host.setUp(source, false, "")) { fail("setup"); return; }
        // 16.0.0: an I/O error must not follow the normal EOF path and restart the movie.
        host.setLooping("loop".equals(mode) || loopOnError);
        if (loopOnError) log("LOOPING enabled");
        host.startPlayLogic();
        host.getController().addObserver(s -> {
            if (s.firstFrameMs >= 0 && rendered == 0) rendered = now();
            if (seek > 0 && !s.seeking && sought == 0 && s.seekError == null) sought = now();
        });
        main.postDelayed(this::tick, 30);
    }

    private void tick() {
        if (done || host == null) return;
        long t = now();
        long age = t - started;
        long p = host.getCurrentPositionWhenPlaying();
        maxTickGap = Math.max(maxTickGap, t - lastTick);
        lastTick = t;
        maxProgressGap = Math.max(maxProgressGap, t - lastProgress);
        if (starts > 1) { fail("repeat-prepare"); return; }
        if (p > prior) lastProgress = t;
        if (first == 0 || prepared == 0 || frames < 2 || p < 100 && !verified) {
            if (age > (network() ? 40000 : 15000)) { fail("first-frame"); return; }
            main.postDelayed(this::tick, 20);
            return;
        }
        if (!verified) {
            verified = true;
            Class<?>[] types = { IjkPlaybackEngine.class, Media3Engine.class, SystemPlaybackEngine.class };
            if (host.getController().capability(types[engine]) == null) { fail("backend"); return; }
            if (starts != 1 || host.getPlayerView().getController() != host.getController()) { fail("ownership"); return; }
            if (!"bench".equals(mode)) log("PLAY engine=" + engine + " first=" + (first - started));
        }
        if ("bench".equals(mode)) {
            if (seek == 0 && p >= 180 && first > 0) {
                beforeSeek = p;
                seek = now();
                host.seekTo(6000);
            }
            if (moved != 0 && p >= 6050 && frames > 4 && (rendered > 0 || engine == 1)) {
                if (p - beforeSeek <= t - seek + 1000) { fail("no-seek-jump"); return; }
                log("SAMPLE engine=" + engine + " index=" + sample + " prepare=" + (prepared - started)
                        + " render=" + (rendered == 0 ? -1 : rendered - started) + " first=" + (first - started)
                        + " seekEvent=" + (sought == 0 ? -1 : sought - seek) + " seekFrame=" + (moved - seek)
                        + " position=" + p + " frames=" + frames);
                sample++;
                closePlayer();
                if (sample >= count) pass(); else main.postDelayed(this::open, 250);
                return;
            }
            if (age > 10000) { fail("seek-or-render"); return; }
        } else if ("switch".equals(mode)) {
            if (p > 800) { fullscreen(); return; }
            if (age > 15000) { fail("switch-progress"); return; }
        } else {
            if (prior >= 17000 && p < 3500) {
                loops++;
                previousLoop = t;
                lastProgress = t;
            }
            long limit = network() ? 30000 : 5000;
            if (maxProgressGap > limit || maxTickGap > limit || maxGap > limit || t - lastUpdate > limit) {
                fail("stalled");
                return;
            }
            if (("rtsp".equals(mode) || "redirect".equals(mode)) && p > 8000 && frames >= 100 && inline.hasImage()) {
                log("LIVE age=" + age + " maxGap=" + maxGap + " position=" + p + " frames=" + frames);
                pass();
                return;
            }
            if (network() && p > 11000 && !coverPending) {
                coverPending = true;
                startActivity(new Intent(this, Cover.class));
            }
            if (network() && recoveredFrame > 0 && p > 15000 && p > coverPosition + 500 && inline.hasImage()) {
                log("RECOVERED age=" + age + " maxGap=" + maxGap + " position=" + p + " frames=" + frames
                        + " newFrames=" + (recoveredFrame - resumeFrames));
                pass();
                return;
            }
            if (network() && age > 65000) { fail("network-timeout"); return; }
            if ("loop".equals(mode) && age >= seconds * 1000L) {
                // 20.833 s fixture. A fast loop, repeated reset or slow drift must also be visible.
                if (seconds >= 60 && (loops < age / 22000 || loops > age / 20000
                        || t - previousLoop > 26000)) { fail("loop-count"); return; }
                if (!inline.hasImage()) { fail("last-frame"); return; }
                log("LOOP elapsed=" + age + " loops=" + loops + " frames=" + frames + " maxGap=" + maxGap
                        + " maxProgressGap=" + maxProgressGap + " maxTickGap=" + maxTickGap);
                pass();
                return;
            }
            if (t - lastReport >= (network() ? 2000 : 30000)) report(t, p);
        }
        prior = p;
        main.postDelayed(this::tick, "bench".equals(mode) ? 20 : 150);
    }

    private boolean freshFrames(String stage, Output view, int before, long position) {
        long age = now() - view.lastVideoFrame;
        int count = view.videoFrames - before;
        android.util.Log.i("GSYDeviceTest", "WINDOW sample=" + sample + " engine=" + engine
                + " stage=" + stage + " position=" + position + " frames=" + count
                + " ageMs=" + age + " timestampNs=" + view.timestamp);
        // Both bundled files are at least 15 fps. Require a recent, distinct buffer as well as pixels.
        return count >= 2 && age >= 0 && age <= 500;
    }

    private void fullscreen() {
        PlaybackController session = host.getController();
        int width = session.state().width, height = session.state().height;
        long selection = session.state().sessionId;
        if (width <= 0 || height <= 0 || (height > width) != (sample % 2 == 1)) { fail("source"); return; }
        long origin = host.getCurrentPositionWhenPlaying();
        host.startWindowFullscreen(this, false, false);
        Output full = expanded;
        if (full == null) { fail("full-create"); return; }
        main.postDelayed(() -> {
            if (done) return;
            if (host.getPlayerView().getController() != session || !host.isIfCurrentIsFullscreen() || full.updates < 2 || !full.hasImage()) { fail("full-frame"); return; }
            long at = session.getCurrentPosition();
            if (!freshFrames("full", full, 0, at)) { fail("full-stale"); return; }
            if (at <= origin) { fail("full-progress"); return; }
            int before = inline.updates;
            int priorVideoFrames = inline.videoFrames;
            if (!host.backFromWindowFull()) { fail("full-exit"); return; }
            main.postDelayed(() -> {
                if (done) return;
                long pos = host.getCurrentPositionWhenPlaying();
                if (!freshFrames("back", inline, priorVideoFrames, pos)) { fail("back-stale"); return; }
                if (host.getPlayerView().getController() != session || session.state().sessionId != selection || pos <= at || inline.updates < before + 2 || !inline.hasImage()
                        || full.isAttachedToWindow() || starts != 1) {
                    fail("restore");
                    return;
                }
                long switchedAt = now();
                sample++;
                log("SWITCH sample=" + sample + " engine=" + engine + " position=" + pos
                        + " video=" + width + "x" + height + " fullUpdates=" + full.updates
                        + " backUpdates=" + (inline.updates - before) + " maxGap=" + maxGap);
                if (now() - lastReport > 30000) report(now(), pos);
                closePlayer();
                if (switchedAt - sessionStart >= seconds * 1000L) { pass(); return; }
                engine = (engine + 1) % 3;
                main.postDelayed(this::open, 400);
            }, 1300);
        }, 950);
    }

    private void report(long t, long p) {
        lastReport = t;
        String state = "HEALTH elapsed=" + (t - sessionStart) + " position=" + p + " loops=" + loops
                + " frames=" + frames + " maxGap=" + maxGap + " sample=" + sample + " engine=" + engine;
        memory(t, state);
    }
    private void memory(long t, String state) {
        io.execute(() -> {
            Debug.MemoryInfo info = new Debug.MemoryInfo();
            Debug.getMemoryInfo(info);
            write(t, state + " pssKB=" + info.getTotalPss() + " nativeKB=" + Debug.getNativeHeapAllocatedSize() / 1024
                    + " fd=" + entries("/proc/self/fd") + " threads=" + entries("/proc/self/task"));
        });
    }
    private static int entries(String directory) {
        String[] items = new File(directory).list();
        return items == null ? -1 : items.length;
    }

    @Override protected void onPause() {
        super.onPause();
        if (done || host == null) return;
        if (!coverPending || returned) { fail("interrupted"); return; }
        covered = true;
        coverPosition = host.getCurrentPositionWhenPlaying();
        host.onVideoPause();
        log("PAUSE position=" + coverPosition);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!covered || done) return;
        covered = false;
        long gap = Math.abs(host.getCurrentPositionWhenPlaying() - coverPosition);
        if (host.isInPlayingState() || gap > 500) { fail("background-progress"); return; }
        resumeFrames = frames;
        returned = true;
        host.onVideoResume(false);
        log("RESUME delta=" + gap);
    }

    private void closePlayer() {
        if (host == null) return;
        StandardGSYVideoPlayer old = host;
        lastClosed = old.getController();
        host = null;
        old.release();
        root.removeView(old);
    }

    private void fail(String reason) {
        if (done) return;
        done = true;
        log("FAIL reason=" + reason + " index=" + sample + " engine=" + engine
                + " frames=" + frames + " position=" + prior + " starts=" + starts);
        main.post(this::finish);
    }

    private void pass() {
        if (done) return;
        done = true;
        closePlayer();
        boolean soak = "loop".equals(mode) || "switch".equals(mode);
        if (soak) main.postDelayed(() -> memory(now(), "DRAIN seconds=1"), 1000);
        main.postDelayed(() -> {
            if (host != null || root.getChildCount() != 0 || lastClosed == null || !lastClosed.isReleased()
                    || inline.isAttachedToWindow() || (expanded != null && expanded.isAttachedToWindow())) {
                log("FAIL reason=not-released");
            } else {
                if (soak) memory(now(), "DRAIN seconds=30");
                log("PASS all elapsed=" + (now() - sessionStart) + " samples=" + sample);
            }
            finish();
        }, soak ? 30000 : 750);
    }

    @Override protected void onDestroy() {
        done = true;
        main.removeCallbacksAndMessages(null);
        closePlayer();
        io.shutdown();
        super.onDestroy();
    }
}
