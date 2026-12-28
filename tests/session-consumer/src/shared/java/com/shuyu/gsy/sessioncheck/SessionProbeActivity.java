package com.shuyu.gsy.sessioncheck;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
import com.shuyu.gsyvideoplayer.ui.PlayerView;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.Arrays;

/**
 * 17.0.0. Shared test-only session checks for the isolated consumer and the R8 playback lab.
 * A PASS requires rendered video, advancing playback and clean session shutdown.
 */
public abstract class SessionProbeActivity extends Activity {
    private static final String TAG = "GSY17Check";
    private final Handler main = new Handler(Looper.getMainLooper());
    private PlaybackController controller;
    private PlayerView view;
    protected String run;
    private String backend;
    private boolean lab, requireWarm;
    private boolean copying;
    private long captured = -1;
    private long previousSelection;
    private int seekTarget;
    // 17.0.0 Some devices rate-limit logcat. Keep the current run's bounded, non-sensitive
    // event list in this test Activity so a dropped log cannot turn a failure into a timeout.
    private final StringBuilder receipts = new StringBuilder();
    private String expectedAudio;
    private String cacheUrl;
    private int secondResource;
    private String scenario;
    private int phase;
    private boolean live;
    private long started, phaseAt, anchor;
    private long lastRatePosition;
    private long first;
    private int transitions;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new PlayerView(this);
        setContentView(view);
        run = Integer.toString(getIntent().getIntExtra("run", 0));
    }

    protected final void recordFixtureError(String engine, String name) {
        backend = engine;
        scenario = name;
        record("BEGIN");
        record("FAIL fixture");
    }

    protected final void startProbe(String engine, PlaybackEngine.Factory factory, String name,
                                    String url, int secondResource, boolean live, boolean lab) {
        this.backend = engine;
        this.scenario = name;
        this.live = live;
        this.lab = lab;
        this.secondResource = secondResource;
        requireWarm = lab;
        seekTarget = lab ? 6000 : 2000;
        if ("offline".equals(name) || "cache".equals(name)) cacheUrl = url;
        controller = new PlaybackController.Builder(this, factory).withAudioFocus().build();
        controller.setPrepareTimeoutMs(15000L);
        view.setController(controller);
        controller.setMuted(true);
        if (scenario.equals("local") || requireWarm) controller.setPreloadDurationMs(1500);
        PlaybackItem item = cacheUrl != null ? cached("A", false) : new PlaybackItem.Builder("first", url)
            .cache(scenario.equals("cache")).live(live).build();
        started = phaseAt = SystemClock.elapsedRealtime();
        record("BEGIN");
        controller.setItems(Arrays.asList(item, new PlaybackItem("second", local(secondResource))));
        if (scenario.equals("cancel")) {
            controller.stop();
            phase = 8;
        }
        main.postDelayed(this::sample, 100);
    }

    private PlaybackItem cached(String account, boolean offlineOnly) {
        return new PlaybackItem.Builder("same-content", cacheUrl)
            .headers(java.util.Collections.singletonMap("X-Test-Account", account))
            .cache(true).offlineOnly(offlineOnly).build();
    }

    protected final String local(int resource) { return "android.resource://" + getPackageName() + "/" + resource; }

    protected final void record(String what) {
        String entry = run + " " + backend + " " + scenario + " " + what;
        receipts.append(TAG).append(' ').append(entry).append('\n');
        Log.i(TAG, entry);
    }

    @Override public void dump(String prefix, FileDescriptor fd, PrintWriter writer, String[] args) {
        if (args != null && Arrays.asList(args).contains("--gsy-results")) {
            writer.print(receipts);
        } else {
            super.dump(prefix, fd, writer, args);
        }
    }

    private void next(int stage, long position) {
        phase = stage;
        transitions++;
        phaseAt = SystemClock.elapsedRealtime();
        anchor = position;
    }

    private int firstRequests;

    // Measure the ordinary replay against the actual loopback HTTP server.
    // Read only our own fixture's count and never block the UI thread.
    private void countRequests(boolean beforeReplay) {
        new Thread(() -> {
            int requests = -1;
            try {
                java.net.URL url = new java.net.URL("http://127.0.0.1:18747/request-count?trial=" + run);
                java.net.HttpURLConnection connection = (java.net.HttpURLConnection) url.openConnection();
                try {
                    connection.setConnectTimeout(2000);
                    connection.setReadTimeout(2000);
                    connection.setUseCaches(false);
                    if (connection.getResponseCode() == 200) {
                        requests = connection.getHeaderFieldInt("X-Media-Requests", -1);
                    }
                } finally { connection.disconnect(); }
            } catch (java.io.IOException ignored) { /* A missing receipt fails the trial. */ }
            int total = requests;
            main.post(() -> {
                if (controller == null || controller.isReleased()) return;
                if (total <= 0) { report("FAIL missing origin request count"); return; }
                if (beforeReplay) {
                    firstRequests = total;
                    controller.setMediaItem(cached("A", false));
                    controller.play();
                    next(16, 0);
                } else {
                    if (total != firstRequests) { report("FAIL cache replay contacted origin"); return; }
                    record("CACHE normal replay originDelta=0");
                    controller.setItems(Arrays.asList(cached("A", true), new PlaybackItem("second", local(secondResource))));
                    controller.play();
                    next(15, 0);
                }
                sample();
            });
        }, "cache-origin-count").start();
    }

    private void sample() {
        if (controller == null || controller.isReleased()) return;
        long now = SystemClock.elapsedRealtime();
        long elapsed = now - phaseAt;
        long pos = live ? controller.getStreamPositionMs() : controller.getCurrentPosition();
        PlaybackController.State s = controller.state();
        if (phase == 12 && s.error instanceof java.io.FileNotFoundException
            && s.firstFrameMs < 0 && !s.ready) {
            report("PASS offline hit and changed account rejected");
            return;
        }
        if (s.error != null || s.seekError != null || s.speedError != null) {
            Throwable cause = s.error != null ? s.error : s.seekError != null ? s.seekError : s.speedError;
            // 17.0.0 Keep only the numeric vendor code. Source URLs and headers are private.
            String message = cause.getMessage();
            String code = message != null && message.matches("AliPlayer error -?[0-9]+")
                ? " code=" + message.substring(message.lastIndexOf(' ') + 1) : "";
            report("FAIL stage=" + phase + " error=" + cause.getClass().getSimpleName() + code);
            return;
        }
        if (requireWarm && phase == 4 && s.preloadError != null) {
            report("FAIL preload " + s.preloadError.getClass().getSimpleName());
            return;
        }
        if (now - started > 28000) {
            report("FAIL timeout stage=" + phase + " ready=" + s.ready + " first=" + s.firstFrameMs
                + " playing=" + controller.isPlaying() + " pos=" + pos);
            return;
        }
        switch (phase) {
            case 0:
                if (s.ready && s.firstFrameMs >= 0 && s.width > 0 && s.height > 0 && controller.isPlaying()) {
                    if ((lab && (s.index != 0 || s.width <= s.height)) || !visibleFrame(view, s.selection)) break;
                    if (requireWarm && !s.can(PlaybackController.Command.PRELOAD)) {
                        report("FAIL missing preload command"); return;
                    }
                    TrackSelection tracks = controller.capability(TrackSelection.class);
                    if (lab) {
                        int audio = 0, selected = 0;
                        if (tracks != null) for (TrackSelection.Track track : tracks.tracks()) {
                            if (track.supported && track.type == TrackSelection.AUDIO) {
                                audio++;
                                if (track.selected) selected++;
                            }
                        }
                        // A decoder can publish the first frame before its track inventory.
                        if (audio != 2 || selected != 1) break;
                        record("AUDIO available=" + audio + " selected=" + selected);
                    }
                    previousSelection = s.selection;
                    first = s.firstFrameMs;
                    record("FRAME ms=" + first + " tracks=" + (tracks == null ? -1 : tracks.tracks().size())
                        + " size=" + s.width + "x" + s.height);
                    if ("offline".equals(scenario)) {
                        controller.setSpeed(1.5f);
                        next(10, pos);
                    } else if ("tracks".equals(scenario)) {
                        if (tracks == null || !s.can(PlaybackController.Command.SELECT_TRACK)) {
                            report("FAIL missing tracks"); return;
                        }
                        for (TrackSelection.Track track : tracks.tracks()) {
                            if (track.supported && track.type == TrackSelection.AUDIO && !track.selected) {
                                expectedAudio = track.id;
                                break;
                            }
                        }
                        if (expectedAudio == null || !tracks.select(expectedAudio)) {
                            report("FAIL second track not selectable"); return;
                        }
                        next(9, pos);
                    } else next(1, pos);
                }
                break;
            case 10:
                // Force a complete read before requiring an offline hit, with a fresh URL per run.
                if (s.ended) {
                    controller.setSpeed(1f);
                    controller.setMediaItem(cached("A", true));
                    controller.play();
                    next(11, pos);
                }
                break;
            case 11:
                if (s.ready && s.firstFrameMs >= 0 && pos > 700 && controller.isPlaying()) {
                    controller.setMediaItem(cached("B", true));
                    next(12, pos);
                }
                break;
            case 12:
                if (s.ready || s.firstFrameMs >= 0) { report("FAIL offline account leak"); return; }
                break;
            case 9:
                if (pos > anchor + 600 && controller.isPlaying()) {
                    TrackSelection tracks = controller.capability(TrackSelection.class);
                    for (TrackSelection.Track track : tracks.tracks()) {
                        if (track.selected && expectedAudio.equals(track.id)) {
                            record("CHANGED audio");
                            next(1, pos);
                            break;
                        }
                    }
                }
                break;
            case 1:
                if (live) {
                    if (elapsed >= 8000 && pos - anchor > 4000 && controller.isPlaying()) {
                        report("PASS live progress=" + (pos - anchor) + " window=" + controller.getCurrentPosition());
                        return;
                    }
                } else if (pos - anchor >= 400 && controller.isPlaying()) {
                    if (lab) record("PROGRESS delta=" + (pos - anchor));
                    controller.pause();
                    next(2, pos);
                }
                break;
            case 2:
                if (elapsed >= 450 && !controller.isPlaying()) {
                    if (Math.abs(pos - anchor) > 300) { report("FAIL pause drift"); return; }
                    if (lab) {
                        if (s.requested || !s.can(PlaybackController.Command.SEEK) || Math.abs(pos - seekTarget) < 2000) {
                            report("FAIL pause or seek command"); return;
                        }
                        record("PAUSED drift=" + Math.abs(pos - anchor));
                    }
                    controller.seekTo(seekTarget);
                    next(3, pos);
                }
                break;
            case 3:
                if (!s.seeking && Math.abs(pos - seekTarget) < 750) {
                    if (controller.isPlaying()) { report("FAIL seek lost pause"); return; }
                    if (lab) {
                        if (s.requested || !s.can(PlaybackController.Command.CHANGE_SPEED)) {
                            report("FAIL paused speed command"); return;
                        }
                        record("SEEK target=" + seekTarget + " position=" + pos);
                    }
                    controller.setSpeed(1.5f);
                    controller.play();
                    lastRatePosition = pos;
                    next(13, pos);
                }
                break;
            case 13:
                // Exclude decoder wake-up from the rate window. Measure media time against
                // monotonic elapsed time so waiting longer at 1x can never pass.
                // 17.0.0. This probe polls faster than the native engines publish
                // position. Timestamp new samples at both ends of the rate window.
                if (pos == lastRatePosition) break;
                lastRatePosition = pos;
                if (controller.isPlaying() && pos - anchor >= 250 && elapsed >= 300) next(4, pos);
                break;
            case 4:
                if (pos == lastRatePosition) break;
                lastRatePosition = pos;
                if (elapsed >= 1500 && controller.isPlaying() && pos - anchor >= 900) {
                    {
                        if (requireWarm && (!s.preloaded || s.preloadIndex != 1)) break;
                        long delta = pos - anchor;
                        if (s.speed != 1.5f || delta * 10 < elapsed * 12 || delta * 10 > elapsed * 18) {
                            report("FAIL speed elapsed=" + elapsed + " delta=" + delta); return;
                        }
                        record("RATE elapsed=" + elapsed + " delta=" + delta);
                        if (requireWarm) record("PRELOADED index=" + s.preloadIndex);
                    }
                    controller.setSpeed(1f);
                    if ("cache".equals(scenario)) {
                        next(14, pos);
                        break;
                    }
                    controller.select(1);
                    next(5, 0);
                }
                break;
            case 14:
                if (s.ended) {
                    countRequests(true);
                    return;
                }
                break;
            case 16:
                if (s.ready && controller.isPlaying() && pos > 700 && visibleFrame(view, s.selection)) {
                    countRequests(false);
                    return;
                }
                break;
            case 15:
                if (s.ready && controller.isPlaying() && pos > 500 && visibleFrame(view, s.selection)) {
                    record("CACHE offline replay");
                    controller.select(1);
                    next(5, 0);
                }
                break;
            case 5:
                if (s.index == 1 && s.ready && s.firstFrameMs >= 0 && controller.isPlaying() && pos > 300) {
                    if (!visibleFrame(view, s.selection)) break;
                    if (lab) {
                        if (s.selection <= previousSelection || s.width <= 0 || s.height <= s.width) break;
                        if (s.warmSelection != requireWarm) { report("FAIL preload handoff"); return; }
                        previousSelection = s.selection;
                    }
                    record("SWITCH ms=" + s.firstFrameMs + " warm=" + s.warmSelection);
                    controller.stop();
                    next(6, pos);
                }
                break;
            case 6: case 8:
                if (s.active || s.ready || !s.stopped || controller.isPlaying()) {
                    report("FAIL stop revived session"); return;
                }
                if (elapsed >= 600) {
                    if (lab) record("STOPPED elapsed=" + elapsed);
                    controller.play();
                    next(7, pos);
                }
                break;
            case 7:
                if (s.ready && s.active && s.firstFrameMs >= 0 && controller.isPlaying() && pos > 350) {
                    if (!visibleFrame(view, s.selection)) break;
                    if (lab) {
                        if (s.index != 1 || s.selection <= previousSelection || s.width <= 0 || s.height <= s.width) break;
                        record("REPLAY index=" + s.index + " position=" + pos);
                    }
                    report("PASS transitions=" + transitions + " first=" + first);
                    return;
                }
                break;
            default: throw new IllegalStateException();
        }
        main.postDelayed(this::sample, 100);
    }

    private void report(String result) {
        shutdown();
        record(result);
    }

    private void shutdown() {
        main.removeCallbacksAndMessages(null);
        if (controller == null) return;
        view.setController(null);
        controller.close();
        if (!controller.isReleased()) throw new IllegalStateException("Session not closed");
        controller = null;
        onProbeClosed();
        if (lab) record("CLOSED");
    }

    protected void onProbeClosed() {}

    private static SurfaceView output(View root) {
        if (root instanceof SurfaceView) return (SurfaceView) root;
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                SurfaceView result = output(children.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }

    private boolean visibleFrame(PlayerView view, long selection) {
        if (android.os.Build.VERSION.SDK_INT < 24) {
            report("FAIL PixelCopy requires API 24");
            return false;
        }
        if (selection == captured) return true;
        if (copying) return false;
        SurfaceView surface = output(view);
        if (surface == null || !surface.isShown() || !surface.getHolder().getSurface().isValid()) return false;
        // Sample the video plane directly. A screenshot could pass on the controls or spinner alone.
        Bitmap sample = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        copying = true;
        try {
            PixelCopy.request(surface, sample, result -> {
                copying = false;
                try {
                    if (isDestroyed() || result != PixelCopy.SUCCESS) return;
                    int[] pixels = new int[256];
                    sample.getPixels(pixels, 0, 16, 0, 0, 16, 16);
                    int lit = 0;
                    for (int pixel : pixels) if ((pixel & 0xffffff) != 0) lit++;
                    if (lit >= 16) {
                        captured = selection;
                        record("PIXELS selection=" + selection + " nonBlack=" + lit);
                    }
                } finally { sample.recycle(); }
            }, main);
        } catch (IllegalArgumentException invalidatedSurface) {
            copying = false;
            sample.recycle();
        }
        return false;
    }

    @Override protected void onDestroy() { shutdown(); super.onDestroy(); }
}
