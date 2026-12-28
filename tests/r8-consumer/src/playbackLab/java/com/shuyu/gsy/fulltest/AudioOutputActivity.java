package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.content.Context;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.WindowManager;
import android.widget.ProgressBar;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;

import com.shuyu.gsyvideoplayer.ali.AliPlaybackEngine;
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
import com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine;
import com.shuyu.gsyvideoplayer.media3.Media3Engine;
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine;
import com.shuyu.gsyvideoplayer.ui.PlayerView;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** 17.0.0. Media3 exposes its PCM sink. For native backends run-audio.py verifies
 * mixer consumption for this process only. No recording or system volume changes. */
@androidx.media3.common.util.UnstableApi
public final class AudioOutputActivity extends Activity {
    private final Meter meter = new Meter();
    private final Handler main = new Handler(Looper.getMainLooper());
    private PlaybackController controller;
    private int run, phase;
    private long deadline, firstHead;
    private long sampleStart;
    private String engine;
    private AudioTrack playing;
    private String result = "BEGIN";
    private String first = "";

    private static final class Meter implements TeeAudioProcessor.AudioBufferSink {
        volatile AudioTrack output;
        volatile int gain = -1;
        private int rate, channels, peak;
        private long frames, previous, intervalMs;
        private int pulses;

        @Override public synchronized void flush(int sampleRate, int channelCount, int encoding) {
            channels = channelCount;
            rate = encoding == C.ENCODING_PCM_16BIT ? sampleRate : 0;
            reset();
        }

        synchronized void reset() {
            frames = intervalMs = pulses = peak = 0;
            previous = -1;
        }

        @Override public synchronized void handleBuffer(ByteBuffer input) {
            if (rate <= 0 || channels <= 0) return;
            ByteBuffer samples = input.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            int stride = channels * 2;
            for (int offset = samples.position(); offset + stride <= samples.limit(); offset += stride) {
                int value = Math.abs((int) samples.getShort(offset));
                peak = Math.max(value, peak);
                // Merge the 90 ms of one pulse. The bundled tracks repeat every 1 s and 0.5 s.
                if (value > 400 && (previous < 0 || frames - previous > rate / 4)) {
                    if (previous >= 0) intervalMs = (frames - previous) * 1000 / rate;
                    previous = frames;
                    pulses++;
                }
                frames++;
            }
        }

        synchronized String report(int expected, long headMs) {
            if (pulses < 3 || peak <= 400 || Math.abs(intervalMs - expected) > 60 || headMs < 2100) return null;
            return "gain=" + gain + " peak=" + peak + " pulses=" + pulses
                + " interval=" + intervalMs + " head=" + headMs;
        }

        synchronized String diagnostic() {
            return "rate=" + rate + " peak=" + peak + " pulses=" + pulses
                + " interval=" + intervalMs + " gain=" + gain;
        }
    }

    private static final class ProbeEngine extends Media3Engine {
        ProbeEngine(Context app, Meter meter) {
            super(app, new DefaultRenderersFactory(app) {
                @Override protected AudioSink buildAudioSink(Context context, boolean floating, boolean params) {
                    // Keep the platform output. The provider observes the exact AudioTrack
                    // receiving the PCM, and the forwarding sink sees actual gain commands.
                    AudioSink sink = new DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(false)
                        .setAudioProcessors(new AudioProcessor[]{new TeeAudioProcessor(meter)})
                        .setAudioTrackProvider((config, attributes, sessionId, ctx) -> {
                            AudioTrack actual = DefaultAudioSink.AudioTrackProvider.DEFAULT
                                .getAudioTrack(config, attributes, sessionId, ctx);
                            meter.output = actual;
                            return actual;
                        }).build();
                    return new ForwardingAudioSink(sink) {
                        @Override public void setVolume(float volume) {
                            super.setVolume(volume);
                            meter.gain = Math.round(volume * 1000);
                        }
                    };
                }
            }, null, false);
            sessionPlayer().setTrackSelectionParameters(sessionPlayer().getTrackSelectionParameters()
                .buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        run = getIntent().getIntExtra("run", 0);
        if (run <= 0) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        engine = getIntent().getStringExtra("engine");
        if (engine == null) engine = "MEDIA3";
        PlaybackEngine.Factory factory;
        switch (engine) {
            case "MEDIA3": factory = ctx -> new ProbeEngine(ctx, meter); break;
            case "SYSTEM": factory = SystemPlaybackEngine::new; break;
            case "IJK": factory = IjkPlaybackEngine::new; break;
            case "ALI": factory = AliPlaybackEngine::new; break;
            default: finish(); return;
        }
        controller = new PlaybackController.Builder(this, factory).withAudioFocus().build();
        if ("MEDIA3".equals(engine)) {
            setContentView(new ProgressBar(this));
            controller.setSurfaceRequired(false);
        } else {
            // The same fixture also contains video. Keep a real surface attached
            // to avoid stalling video decoders while testing the audio tracks.
            PlayerView view = new PlayerView(this);
            view.setUseController(false);
            view.setController(controller);
            setContentView(view);
        }
        controller.setVolume(.25f, .25f);
        controller.setMediaItem(new PlaybackItem("pulses",
            "android.resource://" + getPackageName() + "/" + R.raw.dual_audio_test));
        controller.play();
        deadline = SystemClock.elapsedRealtime() + 20_000;
    }

    @Override protected void onResume() {
        super.onResume();
        if (controller == null || controller.isReleased()) return;
        controller.setForeground(true);
        main.post(this::check);
    }

    private void check() {
        if (controller.isReleased()) return;
        PlaybackController.State state = controller.state();
        if (state.error instanceof AliPlaybackException && ((AliPlaybackException) state.error).isLicenseError()) {
            done("BLOCKED ALI license");
            return;
        }
        if (state.error != null || state.seekError != null || state.ended || SystemClock.elapsedRealtime() >= deadline) {
            done("FAIL phase=" + phase + " ready=" + state.ready + " focused=" + state.focused
                + " error=" + (state.error != null) + " " + meter.diagnostic());
            return;
        }
        boolean nativeEngine = !"MEDIA3".equals(engine);
        if (nativeEngine) result = "BEGIN";
        if (state.ready && !state.seeking && !state.buffering && (!nativeEngine || state.active)) {
            TrackSelection tracks = controller.capability(TrackSelection.class);
            if (tracks == null) { done("FAIL no track selection"); return; }
            List<TrackSelection.Track> audio = new ArrayList<>();
            for (TrackSelection.Track track : tracks.tracks()) {
                if (track.type == TrackSelection.AUDIO && track.supported) audio.add(track);
            }
            if (audio.size() == 2) {
                if (nativeEngine) sampleNativeTrack(tracks, audio);
                else advance(tracks, audio);
            }
        }
        if (nativeEngine && "BEGIN".equals(result)) sampleStart = 0;
        if (!controller.isReleased()) main.postDelayed(this::check, 80);
    }

    // This receipt only identifies the active stream. A timer or decoder
    // position cannot establish that the audio server actually consumed frames.
    private void sampleNativeTrack(TrackSelection tracks, List<TrackSelection.Track> audio) {
        if (phase == 0) {
            if (!audio.get(0).selected && !tracks.select(audio.get(0).id)) {
                done("FAIL first track");
                return;
            }
            phase = 1;
        }
        if (!audio.get(phase - 1).selected || audio.get(2 - phase).selected) return;
        long now = SystemClock.elapsedRealtime();
        if (sampleStart == 0) sampleStart = now;
        result = "MEASURE " + engine + " " + phase + " " + Process.myPid() + " " + Process.myUid();
        if (now - sampleStart < 5_000) return;
        if (phase == 2) {
            done("COMPLETE " + engine);
            return;
        }
        if (!tracks.select(audio.get(1).id)) { done("FAIL second track"); return; }
        result = "BEGIN";
        sampleStart = 0;
        controller.seekTo(12_000);
        controller.setVolume(.5f, .5f);
        phase = 2;
    }

    private void advance(TrackSelection tracks, List<TrackSelection.Track> audio) {
        if (phase == 0) {
            if (!tracks.select(audio.get(0).id)) { done("FAIL first track"); return; }
            phase = 1;
            return;
        }
        if (phase == 2) {
            if (meter.gain != 0) return;
            if (!tracks.select(audio.get(1).id)) { done("FAIL second track"); return; }
            controller.seekTo(12_000);
            controller.setVolume(.5f, .5f);
            controller.setMuted(false);
            phase = 3;
            return;
        }
        boolean second = phase == 3;
        if (!audio.get(second ? 1 : 0).selected || meter.gain != (second ? 500 : 250)) return;
        AudioTrack actual = meter.output;
        if (actual == null || actual.getState() != AudioTrack.STATE_INITIALIZED
            || actual.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) return;
        long head = actual.getPlaybackHeadPosition() & 0xffffffffL; // Also valid on API 24 and 25.
        if (playing != actual || head < firstHead) {
            playing = actual;
            firstHead = head;
            meter.reset();
            return;
        }
        int sampleRate = actual.getSampleRate();
        if (actual != meter.output || sampleRate <= 0) return;
        long elapsed = (head - firstHead) * 1000 / sampleRate;
        String reading = meter.report(second ? 500 : 1000, elapsed);
        if (reading == null) return;
        if (second) {
            done("PASS " + first + " mute=0 " + reading);
        } else {
            first = reading;
            controller.setMuted(true);
            phase = 2;
            playing = null;
        }
    }

    private void done(String record) {
        controller.close();
        result = record;
        main.postDelayed(this::finish, 5000);
    }

    @Override protected void onPause() {
        if (controller != null && !controller.isReleased()) done("FAIL interrupted");
        super.onPause();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (controller != null) controller.close();
        super.onDestroy();
    }

    @Override public void dump(String prefix, FileDescriptor fd, PrintWriter writer, String[] args) {
        if (args != null && java.util.Arrays.asList(args).contains("--gsy-audio")) {
            writer.println("GSYAudio " + run + " " + result);
        } else super.dump(prefix, fd, writer, args);
    }
}
