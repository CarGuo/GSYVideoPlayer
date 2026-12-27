package com.shuyu.gsy.fulltest;

import android.content.Context;
import android.graphics.Point;
import android.os.Build;
import android.os.Bundle;
import android.os.StrictMode;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import tv.danmaku.ijk.media.exo2.Exo2PlayerManager;
import tv.danmaku.ijk.media.exo2.ExoSourceManager;
import tv.danmaku.ijk.media.player.IMediaPlayer;

/** Post-15.0.0. Local-only, minified consumer without application keep rules. */
public final class SmokeActivity extends AppCompatActivity {
    private static final String TAG = "GSYReleaseSmoke";
    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private Host host;
    private String url;
    private int backend;
    private long start;
    private long preparedAt;
    private long firstFrameAt;
    private boolean done;
    private volatile IMediaPlayer initialized;

    // 17.0.0. Sample on the engine's own looper. Reading the native handle
    // from the UI thread can turn a delayed sample into a release race.
    private int clockRounds, clockRound;
    private long lastDiagnostic;
    public static final class Engine extends IjkPlayerManager {
        volatile long sampledAt, position;
        volatile int samples, starts, pauses;
        volatile boolean playing;
        public Engine() {}
        @Override public void start() { super.start(); starts++; }
        @Override public void pause() { super.pause(); pauses++; }
        @Override public long getCurrentPosition() {
            long now = super.getCurrentPosition();
            position = now;
            sampledAt = SystemClock.elapsedRealtime();
            samples++;
            return now;
        }
        @Override public boolean isPlaying() {
            playing = super.isPlaying();
            return playing;
        }
    }

    private void traceClock(long now, long viewPosition) {
        GSYVideoManager manager = GSYVideoManager.instance();
        if (!(manager.getPlayer() instanceof Engine)) return;
        Engine driver = (Engine) manager.getPlayer();
        Log.i(TAG, "clock round=" + clockRound + " age=" + (now - start)
                + " state=" + host.getCurrentState() + " visible=" + host.isShown()
                + " view=" + viewPosition + " manager=" + manager.getCurrentPosition()
                + " native=" + driver.position + " nativePlaying=" + driver.playing
                + " samples=" + driver.samples + " lag=" + (now - driver.sampledAt)
                + " starts=" + driver.starts + " pauses=" + driver.pauses
                + " prepared=" + (preparedAt != 0) + " frame=" + (firstFrameAt != 0));
    }
    public static final class Cache extends ProxyCacheManager { public Cache() {} }

    public static final class Host extends StandardGSYVideoPlayer {
        private final boolean full;
        public Host(Context context) { super(context); full = false; }
        public Host(Context context, Boolean flag) { super(context, flag); full = flag; }
        @Override public void onPrepared() {
            ((SmokeActivity) getContext()).preparedAt = SystemClock.elapsedRealtime();
            super.onPrepared();
        }
        @Override public void onInfo(int what, int extra) {
            super.onInfo(what, extra);
            SmokeActivity owner = (SmokeActivity) getContext();
            if (what == IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && owner.firstFrameAt == 0) {
                owner.firstFrameAt = SystemClock.elapsedRealtime();
            }
        }
        @Override public void onError(int what, int extra) {
            super.onError(what, extra);
            ((SmokeActivity) getContext()).fail("error " + what + "/" + extra);
        }
    }

    @androidx.annotation.RequiresApi(28)
    private void checkCachePreview() {
        // 16.0.0: Exercise both cold default directories on the actual UI thread.
        StrictMode.ThreadPolicy previous = StrictMode.getThreadPolicy();
        StrictMode.ThreadPolicy check = new StrictMode.ThreadPolicy.Builder()
            .detectDiskReads().detectDiskWrites()
            .penaltyListener(main::post, violation -> fail("cachePreview disk I/O"))
            .build();
        String sample = "https://fixture.invalid/video.mp4";
        StrictMode.setThreadPolicy(check);
        try {
            if (new Cache().cachePreview(this, null, sample)
                    || ExoSourceManager.cachePreView(this, null, sample)) fail("unexpected cache hit");
        } finally {
            StrictMode.setThreadPolicy(previous);
        }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Log.i(TAG, "BEGIN " + getIntent().getIntExtra("run", 0));
        try {
            android.content.pm.ActivityInfo info = getPackageManager().getActivityInfo(getComponentName(), 0);
            if (!info.enabled || !info.exported || !"android.permission.DUMP".equals(info.permission)) {
                fail("manifest");
                return;
            }
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            fail("missing manifest entry");
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 28) checkCachePreview();
        CacheFactory.setCacheManager(Cache.class);
        if (!(CacheFactory.getCacheManager() instanceof Cache)) {
            fail("cache factory");
            return;
        }
        new Thread(() -> {
            File file = new File(getCacheDir(), "fixture.mp4");
            try (InputStream in = getAssets().open("test.mp4");
                 FileOutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[32768];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            } catch (IOException e) {
                main.post(() -> fail("fixture"));
                return;
            }
            main.post(() -> {
                clockRounds = Math.min(200, Math.max(0, getIntent().getIntExtra("ijkClockRounds", 0)));
                url = file.getAbsolutePath();
                next();
            });
        }, "local-media-fixture").start();
    }

    private void next() {
        if (done) return;
        if (clockRounds > 0 && clockRound == clockRounds) {
            done = true;
            Log.i(TAG, "PASS IJK clocks " + clockRounds);
            finish();
            return;
        }
        if (backend == 3) {
            done = true;
            Log.i(TAG, "PASS all");
            finish();
            return;
        }
        if (backend == 0) PlayerFactory.setPlayManager(Engine.class);
        if (backend == 1) PlayerFactory.setPlayManager(Exo2PlayerManager.class);
        if (backend == 2) PlayerFactory.setPlayManager(SystemPlayerManager.class);
        if (PlayerFactory.getPlayManager().getClass() != PlayerFactory.getManagerClass()) {
            fail("factory");
            return;
        }
        start = SystemClock.elapsedRealtime();
        preparedAt = firstFrameAt = 0;
        host = new Host(this);
        root.addView(host, new FrameLayout.LayoutParams(-1, 640));
        host.setShowFullAnimation(false);
        host.setRotateViewAuto(false);
        host.setUp(url, false, "");
        host.setMuteWhenInline(true);
        // 16.0.0: keep the fixture silent and exercise the public init argument on all engines.
        initialized = null;
        GSYVideoManager.instance().setPlayerInitSuccessListener((player, model) -> {
            player.setVolume(.05f, .2f);
            initialized = IPlayerInitSuccessListener.unwrap(player);
        });
        GSYVideoManager.instance().setNeedMute(true);
        host.startPlayLogic();
        main.postDelayed(this::waitForPlayback, 150);
    }

    private void waitForPlayback() {
        if (done) return;
        long position = host.getCurrentPositionWhenPlaying();
        long now = SystemClock.elapsedRealtime();
        if (backend == 0 && (clockRounds > 0 || now - start > 1500) && now - lastDiagnostic >= 400) {
            traceClock(now, position);
            lastDiagnostic = now;
        }
        if (preparedAt == 0 || position < 400 || firstFrameAt == 0) {
            if (SystemClock.elapsedRealtime() - start > 15000) {
                GSYVideoManager manager = GSYVideoManager.instance();
                fail("timeout prepared=" + preparedAt + " position=" + position + " frame=" + firstFrameAt
                    + " state=" + host.getCurrentState() + " active=" + manager.isPlaying()
                    + " clock=" + manager.getCurrentPosition() + " duration=" + manager.getDuration());
            } else main.postDelayed(this::waitForPlayback, 100);
            return;
        }
        if (initialized == null || initialized != GSYVideoManager.instance().getPlayer().getMediaPlayer()
                || !GSYVideoManager.instance().isNeedMute()) {
            fail("initialization identity or mute");
            return;
        }
        Log.i(TAG, "playing " + backend + " preparedMs=" + (preparedAt - start)
                + " firstFrameMs=" + (firstFrameAt - start));
        if (clockRounds > 0) {
            traceClock(now, position);
            if (!GSYVideoManager.instance().isPlaying() || position != GSYVideoManager.instance().getCurrentPosition()) {
                fail("clock disagreement");
                return;
            }
            clockRound++;
            host.release();
            GSYVideoManager.releaseAllVideos();
            root.removeView(host);
            main.postDelayed(this::next, 150);
            return;
        }
        host.onVideoPause();
        host.seekTo(1600);
        host.seekTo(3000);
        main.postDelayed(() -> {
            if (GSYVideoManager.instance().isPlaying()) {
                fail("pause");
                return;
            }
            host.onVideoResume();
            main.postDelayed(this::fullscreen, 700);
        }, 500);
    }

    private void fullscreen() {
        if (host.getCurrentPositionWhenPlaying() < 2000) {
            fail("seek/resume");
            return;
        }
        Host full = (Host) host.startWindowFullscreen(this, false, false);
        if (full == null || !full.full) {
            fail("fullscreen constructor");
            return;
        }
        main.postDelayed(() -> {
            // Simulate a transient interruption on a real player, then return to the muted list.
            full.onAudioFocusLossTransient();
            if (GSYVideoManager.instance().getPlaybackSnapshot().playRequested) {
                fail("focus interruption");
                return;
            }
            if (!GSYVideoManager.backFromWindowFull(this)) {
                fail("back");
                return;
            }
            main.postDelayed(this::small, 800);
        }, 700);
    }

    private void small() {
        if (!GSYVideoManager.instance().isNeedMute() || !GSYVideoManager.instance().isPlaying()
                || !GSYVideoManager.instance().getPlaybackSnapshot().playRequested) {
            fail("muted focus recovery");
            return;
        }
        Host small = (Host) host.showSmallVideo(new Point(360, 240), false, false);
        if (small == null || small.full) {
            fail("small constructor");
            return;
        }
        main.postDelayed(() -> {
            host.hideSmallVideo();
            main.postDelayed(() -> {
                if (!GSYVideoManager.instance().isPlaying() || host.getCurrentPositionWhenPlaying() < 4000) {
                    fail("restore");
                    return;
                }
                verifyInterruptedExit();
            }, 600);
        }, 500);
    }

    // 16.0.0: Exercise real R8-created windows at the start, middle and end of the exit.
    private void verifyInterruptedExit() {
        int flag = WindowManager.LayoutParams.FLAG_FULLSCREEN;
        int before = getWindow().getAttributes().flags & flag;
        int[] exits = {0};
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onQuitFullscreen(String url, Object... objects) { exits[0]++; }
        });
        host.setNeedOrientationUtils(false);
        Host full = (Host) host.startWindowFullscreen(this, false, true);
        if (full == null || !full.full) {
            fail("second fullscreen");
            return;
        }
        host.setShowFullAnimation(true);
        if (!GSYVideoManager.backFromWindowFull(this)) {
            fail("second back");
            return;
        }
        main.postDelayed(() -> {
            host.release();
            main.postDelayed(() -> {
                if (findViewById(full.getId()) != null || exits[0] != 1
                        || (getWindow().getAttributes().flags & flag) != before) {
                    fail("window cleanup");
                    return;
                }
                GSYVideoManager.releaseAllVideos();
                root.removeView(host);
                Log.i(TAG, "PASS backend " + backend++);
                main.postDelayed(this::next, 400);
            }, 550);
        }, backend * 220L);
    }

    private void fail(String reason) {
        if (done) return;
        done = true;
        Log.e(TAG, "FAIL " + backend + " " + reason);
        finish();
    }

    @Override protected void onDestroy() {
        done = true;
        main.removeCallbacksAndMessages(null);
        GSYVideoManager.instance().setPlayerInitSuccessListener(null);
        GSYVideoManager.releaseAllVideos();
        super.onDestroy();
    }
}
