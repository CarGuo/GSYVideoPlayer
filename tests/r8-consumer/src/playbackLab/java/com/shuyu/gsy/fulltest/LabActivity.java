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

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tv.danmaku.ijk.media.exo2.Exo2PlayerManager;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;

/** 16.0.0: the benchmark intentionally uses only public APIs shared with 15.0.0. */
public final class LabActivity extends AppCompatActivity {
    private boolean firstRow = true;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private Host host;
    private String mode, path, alternate;
    private int engine, count, sample, starts, loops, seconds;
    private long started, prepared, rendered, first, seek, sought, moved, lastUpdate, maxGap;
    private long frames, prior, lastProgress, lastReport, sessionStart, previousLoop, coverPosition;
    private long beforeSeek, lastTick, maxTickGap, maxProgressGap;
    private long resumeFrames, recoveredFrame;
    private boolean done, coverPending, covered, returned, verified, loopOnError;
    private int runId;

    private static long now() { return SystemClock.elapsedRealtime(); }
    private static GSYVideoManager manager() { return GSYVideoManager.instance(); }
    // Do not depend on logcat capacity. R8/decoder diagnostics can evict the measurements.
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

    public static final class Host extends StandardGSYVideoPlayer {
        private int updates;
        private long timestamp, lastVideoFrame;
        private int videoFrames;
        public Host(Context context) { super(context); }
        public Host(Context context, Boolean full) { super(context, full); }
        private LabActivity owner() { return (LabActivity) getContext(); }

        @Override public void onPrepared() {
            LabActivity a = owner();
            if (this == a.host || manager().listener() == this) {
                a.prepared = now();
                a.starts++;
            }
            super.onPrepared();
        }
        @Override public void onInfo(int what, int extra) {
            if (what == IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && owner().rendered == 0) {
                owner().rendered = now();
            }
            super.onInfo(what, extra);
        }
        @Override public void onSurfaceUpdated(Surface surface) {
            super.onSurfaceUpdated(surface);
            LabActivity a = owner();
            if (a.done || manager().listener() != this) return;
            updates++;
            long t = now();
            // 16.0.0: a layout change can trigger a texture update without a new buffer.
            if ("switch".equals(a.mode) && getRenderProxy() != null
                    && getRenderProxy().getShowView() instanceof TextureView) {
                android.graphics.SurfaceTexture buffer =
                        ((TextureView) getRenderProxy().getShowView()).getSurfaceTexture();
                long pts = buffer == null ? 0 : buffer.getTimestamp();
                if (pts > 0 && pts != timestamp) {
                    timestamp = pts;
                    lastVideoFrame = t;
                    videoFrames++;
                }
            }
            if ("loop".equals(a.mode) && a.lastUpdate > 0 && t - a.lastUpdate >= 350) {
                a.log("GAP millis=" + (t - a.lastUpdate) + " prior=" + a.prior
                        + " position=" + getCurrentPositionWhenPlaying());
            }
            if (a.lastUpdate != 0) a.maxGap = Math.max(a.maxGap, t - a.lastUpdate);
            a.lastUpdate = t;
            a.frames++;
            if (a.first == 0 && hasImage()) a.first = t;
            // 16.0.0: a stale non-black frame and an advancing audio clock do not prove recovery.
            if (a.returned && a.frames >= a.resumeFrames + 2 && a.recoveredFrame == 0
                    && getCurrentPositionWhenPlaying() > Math.max(15000, a.coverPosition + 500)
                    && hasImage()) a.recoveredFrame = a.frames;
            if (a.seek > 0 && a.moved == 0 && getCurrentPositionWhenPlaying() >= 5600 && hasImage()) {
                a.moved = t;
            }
        }
        boolean hasImage() {
            if (getRenderProxy() == null || !(getRenderProxy().getShowView() instanceof TextureView)) return false;
            TextureView v = (TextureView) getRenderProxy().getShowView();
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
        @Override public void onSeekComplete() {
            if (owner().seek > 0 && owner().sought == 0) owner().sought = now();
            super.onSeekComplete();
        }
        @Override public void onError(int what, int extra) {
            super.onError(what, extra);
            owner().fail("engine-" + what + "-" + extra);
        }
        @Override public void onAutoCompletion() {
            super.onAutoCompletion();
            owner().fail("unexpected-end");
        }
    }

    // A second Activity produces real pause/stop/resume without changing device settings.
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
        boolean videoOnly = getIntent().getBooleanExtra("videoOnly", false);
        boolean httpHook = getIntent().getBooleanExtra("httpHook", false);
        loopOnError = getIntent().getBooleanExtra("loopOnError", false);
        engine = getIntent().getIntExtra("engine", 0);
        seconds = getIntent().getIntExtra("seconds", 120);
        count = getIntent().getIntExtra("count", 1);
        if ((httpHook && (engine != 0 || !("slow".equals(mode) || "broken".equals(mode))))
                || (loopOnError && (engine != 0 || !"broken".equals(mode)))
                || (videoOnly && (engine != 0 || !"loop".equals(mode)))
                || engine < 0 || engine > 2 || count < 1 || count > 200 || seconds < 10 || seconds > 43200
                || !("bench".equals(mode) || "loop".equals(mode) || "switch".equals(mode)
                || network())) {
            fail("arguments");
            return;
        }
        log("BEGIN mode=" + mode + " engine=" + engine + " seconds=" + seconds + " count=" + count);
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
                // Reset all per-run options. Muting alone still exercises the full audio pipeline.
                manager().setOptionModelList(Collections.emptyList());
                if (videoOnly) {
                    manager().setOptionModelList(Collections.singletonList(
                            new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "an", 1)));
                    log("DIAGNOSTIC audioDecode=off");
                }
                if ("rtsp".equals(mode) || "redirect".equals(mode)) {
                    path = "rtsp://127.0.0.1:18745/" + mode;
                    if (engine == 0) manager().setOptionModelList(Collections.singletonList(
                            new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "rtsp_transport", "tcp")));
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
        if (engine == 0) PlayerFactory.setPlayManager(IjkPlayerManager.class);
        if (engine == 1) PlayerFactory.setPlayManager(Exo2PlayerManager.class);
        if (engine == 2) PlayerFactory.setPlayManager(SystemPlayerManager.class);
        manager().setNeedMute(true);
        manager().setTimeOut(25000, true);
        starts = 0;
        prepared = rendered = first = seek = sought = moved = lastUpdate = maxGap = frames = prior = 0;
        verified = false;
        started = lastProgress = lastTick = now();
        host = new Host(this);
        root.addView(host, new FrameLayout.LayoutParams(-1, 640));
        host.setShowFullAnimation(false);
        host.setNeedOrientationUtils(false);
        host.setRotateViewAuto(false);
        String source = alternate != null && sample % 2 == 1 ? alternate : path;
        if (!host.setUp(source, false, "")) { fail("setup"); return; }
        // 16.0.0: an I/O error must not follow the normal EOF path and restart the movie.
        host.setLooping("loop".equals(mode) || loopOnError);
        if (loopOnError) log("LOOPING enabled");
        host.startPlayLogic();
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
            Object player = manager().getPlayer();
            if ((engine == 0 && !(player instanceof IjkPlayerManager))
                    || (engine == 1 && !(player instanceof Exo2PlayerManager))
                    || (engine == 2 && !(player instanceof SystemPlayerManager))) {
                fail("backend");
                return;
            }
            if (starts != 1 || manager().listener() != host) { fail("ownership"); return; }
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
            if (("rtsp".equals(mode) || "redirect".equals(mode)) && p > 8000 && frames >= 100 && host.hasImage()) {
                log("LIVE age=" + age + " maxGap=" + maxGap + " position=" + p + " frames=" + frames);
                pass();
                return;
            }
            if (network() && p > 11000 && !coverPending) {
                coverPending = true;
                startActivity(new Intent(this, Cover.class));
            }
            if (network() && recoveredFrame > 0 && p > 15000 && p > coverPosition + 500 && host.hasImage()) {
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
                if (!host.hasImage()) { fail("last-frame"); return; }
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

    private boolean freshFrames(String stage, Host view, int before, long position) {
        long age = now() - view.lastVideoFrame;
        int count = view.videoFrames - before;
        android.util.Log.i("GSYDeviceTest", "WINDOW sample=" + sample + " engine=" + engine
                + " stage=" + stage + " position=" + position + " frames=" + count
                + " ageMs=" + age + " timestampNs=" + view.timestamp);
        // Both bundled files are at least 15 fps. Require a recent, distinct buffer as well as pixels.
        return count >= 2 && age >= 0 && age <= 500;
    }

    private void fullscreen() {
        int width = manager().getVideoWidth(), height = manager().getVideoHeight();
        if (width <= 0 || height <= 0 || (height > width) != (sample % 2 == 1)) { fail("source"); return; }
        long origin = host.getCurrentPositionWhenPlaying();
        Host full = (Host) host.startWindowFullscreen(this, false, false);
        if (full == null) { fail("full-create"); return; }
        main.postDelayed(() -> {
            if (done) return;
            if (manager().listener() != full || full.updates < 2 || !full.hasImage()) { fail("full-frame"); return; }
            long at = full.getCurrentPositionWhenPlaying();
            if (!freshFrames("full", full, 0, at)) { fail("full-stale"); return; }
            if (at <= origin) { fail("full-progress"); return; }
            int before = host.updates;
            int priorVideoFrames = host.videoFrames;
            if (!GSYVideoManager.backFromWindowFull(this)) { fail("full-exit"); return; }
            main.postDelayed(() -> {
                if (done) return;
                long pos = host.getCurrentPositionWhenPlaying();
                if (!freshFrames("back", host, priorVideoFrames, pos)) { fail("back-stale"); return; }
                if (manager().listener() != host || pos <= at || host.updates < before + 2 || !host.hasImage()
                        || findViewById(full.getId()) != null || starts != 1) {
                    fail("restore");
                    return;
                }
                long switchedAt = now();
                sample++;
                log("SWITCH sample=" + sample + " engine=" + engine + " position=" + pos
                        + " video=" + width + "x" + height + " fullUpdates=" + full.updates
                        + " backUpdates=" + (host.updates - before) + " maxGap=" + maxGap);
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
        if (manager().isPlaying() || gap > 500) { fail("background-progress"); return; }
        resumeFrames = frames;
        returned = true;
        host.onVideoResume(false);
        log("RESUME delta=" + gap);
    }

    private void closePlayer() {
        if (host == null) return;
        Host old = host;
        host = null;
        old.release();
        GSYVideoManager.releaseAllVideos();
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
            if (manager().listener() != null || manager().isPlaying() || root.getChildCount() != 0
                    || (soak && manager().getPlayer() != null)) {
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
