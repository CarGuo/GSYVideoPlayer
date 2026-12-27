package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;

import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.placeholder.PlaceholderSurface;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;

/** 17.0.0. Exercise the published IJK driver and native clock with the bundled two-audio fixture. */
public final class IjkContractActivity extends Activity {
    private static final String TAG = "GSYDriverLab";
    private final HandlerThread worker = new HandlerThread("GSY-driver-contract");
    private final AtomicBoolean finished = new AtomicBoolean();
    private final IjkPlayerManager ijk = new IjkPlayerManager();
    private final IPlayerManager driver = ijk;
    private Handler owner;
    private PlaceholderSurface surface;
    private IMediaPlayer initialized;
    private int run, phase;
    private long deadline, resumed, speedSample;
    private boolean prepared, seekDone;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        run = getIntent().getIntExtra("run", 0);
        worker.start();
        owner = new Handler(worker.getLooper());
        owner.post(this::tick);
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private void tick() {
        if (finished.get()) return;
        try {
            if (phase == 0) {
                Log.i(TAG, "START " + run);
                deadline = SystemClock.elapsedRealtime() + 16000;
                GSYModel source = new GSYModel("android.resource://" + getPackageName() + "/" + R.raw.dual_audio_test,
                        null, false, 1f, false, null, null);
                ijk.setPlayerInitSuccessListener(IPlayerInitSuccessListener.withRawPlayer((player, model) -> {
                    require(model == source, "lost request");
                    initialized = player;
                }));
                Message request = Message.obtain();
                request.obj = source;
                driver.initVideoPlayer(getApplicationContext(), request, Collections.emptyList(), null);
                request.recycle();
                IMediaPlayer player = driver.getMediaPlayer();
                require(player != null && player == initialized, "init player identity");
                player.setOnErrorListener((p, what, extra) -> {
                    owner.post(() -> complete(new AssertionError("native error " + what + "/" + extra)));
                    return true;
                });
                player.setOnPreparedListener(p -> owner.post(() -> prepared = true));
                player.setOnSeekCompleteListener(p -> owner.post(() -> seekDone = true));
                surface = PlaceholderSurface.newInstanceV17(getApplicationContext(), false);
                bind();
                driver.setNeedMute(true);
                driver.setVolume(.1f, .2f);
                player.prepareAsync();
                phase = 1;
            } else if (phase == 1 && prepared) {
                require(driver.getDuration() == 24000, "duration " + driver.getDuration());
                require(ijk.getTrackInfo().length == 3 && ijk.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO) == 1,
                        "initial audio");
                driver.start();
                // Request SoundTouch after start, while the audio queue may still be priming.
                driver.setSpeedPlaying(1f, true);
                phase = 2;
            } else if (phase == 2 && driver.isPlaying() && driver.getCurrentPosition() > 450) {
                require(driver.getVideoWidth() == 384 && driver.getVideoHeight() == 216, "video size");
                require(driver.getVideoSarNum() == driver.getVideoSarDen(), "square pixels");
                driver.pause();
                driver.releaseSurface();
                require(surface.isValid(), "driver released borrowed surface");
                bind();
                ijk.deselectTrack(1);
                ijk.selectTrack(2);
                phase = 3;
            } else if (phase == 3 && ijk.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO) == 2) {
                require(!driver.isPlaying(), "pause");
                driver.seekTo(4000);
                phase = 4;
            } else if (phase == 4 && seekDone) {
                driver.setSpeed(1.25f, false);
                driver.start();
                phase = 5;
            } else if (phase == 5 && driver.isPlaying() && driver.getCurrentPosition() > 4600) {
                require(ijk.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO) == 2, "lost audio after seek");
                phase = 6;
            } else if (phase == 6 && driver.getCurrentPosition() >= 6600) {
                // Exclude queued samples at the previous tempo and the seek discontinuity.
                speedSample = driver.getCurrentPosition();
                resumed = SystemClock.elapsedRealtime();
                phase = 7;
            } else if (phase == 7 && SystemClock.elapsedRealtime() - resumed >= 2600) {
                long elapsed = SystemClock.elapsedRealtime() - resumed;
                long progress = driver.getCurrentPosition() - speedSample;
                require(progress * 10 >= elapsed * 11 && progress * 10 <= elapsed * 14,
                        "1.25x media=" + progress + " elapsed=" + elapsed);
                require(driver.getBufferedPercentage() == -1, "unknown buffering");
                Log.i(TAG, "delta=" + progress + " elapsed=" + elapsed + " net=" + driver.getNetSpeed());
                driver.stop();
                require(!driver.isPlaying(), "stop");
                complete(null);
                return;
            }
            require(SystemClock.elapsedRealtime() < deadline, "timeout at " + phase + " pos=" + driver.getCurrentPosition());
            owner.postDelayed(this::tick, 40);
        } catch (RuntimeException | LinkageError | AssertionError failure) {
            complete(failure);
        }
    }

    private void bind() {
        Message output = Message.obtain();
        output.obj = surface;
        driver.showDisplay(output);
        output.recycle();
    }

    private void complete(Throwable failure) {
        if (!finished.compareAndSet(false, true)) return;
        try {
            driver.releaseSurface();
            driver.release();
            require(driver.getMediaPlayer() == null, "driver survived release");
            LabResults.terminal(this, "IJK", run, failure == null);
            if (failure == null) Log.i(TAG, "PASS " + run + " tracks clock pause output seek stop release");
            else Log.e(TAG, "FAIL " + run + " phase=" + phase, failure);
        } catch (RuntimeException | LinkageError | AssertionError cleanup) {
            LabResults.terminal(this, "IJK", run, false);
            Log.e(TAG, "FAIL " + run + " cleanup", cleanup);
        } finally {
            if (surface != null) surface.release();
            worker.quitSafely();
            runOnUiThread(this::finish);
        }
    }

    @Override protected void onDestroy() {
        if (!finished.get()) owner.post(() -> complete(new IllegalStateException("host destroyed")));
        super.onDestroy();
    }
}
