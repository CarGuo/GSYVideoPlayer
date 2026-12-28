package com.shuyu.gsyvideoplayer.core;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.io.Closeable;

/**
 * 17.0.0. Opt-in Android focus owner for a foreground video session. Use one binding OR
 * an application focus policy. A muted feed can run without interrupting background music.
 * A loss that permits ducking pauses playback by default. Widgets can instead attenuate
 * the current volume without relinquishing or requesting a second focus grant.
 */
public final class AudioFocusBinding implements Closeable {
    private final AudioManager audio;
    private final PlaybackController controller;
    private final Handler main = new Handler(Looper.getMainLooper());
    private PlaybackController.Subscription binding, updates;
    private AudioManager.OnAudioFocusChangeListener active;
    private AudioFocusRequest request;
    private Runnable onPermanentLoss;
    private boolean closed, pauseWhenDucked = true, duckRequested;

    public AudioFocusBinding(Context context, PlaybackController controller) {
        this.controller = controller;
        audio = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        binding = controller.install(AudioFocusBinding.class, this, this::dispose);
        try {
            updates = controller.addObserver(this::sync);
        } catch (RuntimeException failure) {
            close();
            throw failure;
        }
    }

    /** 17.0.0. Changes the current request's behavior without registering another listener. */
    public void setPauseWhenDucked(boolean pause) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Main thread required");
        if (closed || pauseWhenDucked == pause) return;
        pauseWhenDucked = pause;
        if (duckRequested) applyFocus(false);
    }

    /** 17.0.0. The owner may release its decoder on permanent loss. Without an
     * override the session pauses. Transient losses never invoke this callback. */
    public void setOnPermanentLoss(Runnable action) {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Main thread required");
        if (!closed) onPermanentLoss = action;
    }

    private void applyFocus(boolean granted) {
        // Silence before restoring the original gain, attenuate before resuming.
        AudioManager.OnAudioFocusChangeListener owner = active;
        // 17.0.0. A mute-only 16 engine must pause, never continue at full volume.
        boolean attenuate = duckRequested && !pauseWhenDucked
                && controller.state().can(PlaybackController.Command.CHANGE_VOLUME);
        if (!granted && !attenuate) controller.setAudioFocus(false);
        if (closed || controller.isReleased() || owner != active) return;
        controller.setAudioDucked(attenuate);
        if ((granted || attenuate) && !closed && !controller.isReleased() && owner == active)
            controller.setAudioFocus(true);
    }

    private void sync(PlaybackController.State state) {
        if (closed || controller.isReleased()) return;
        boolean wantsAudio = !state.muted && state.foreground && state.requested
            && !state.ended && !state.stopped && state.index >= 0 && state.error == null;
        if (!wantsAudio) {
            abandon();
            // A future audible selection must wait for its own grant.
            controller.setAudioFocus(state.muted);
            return;
        }
        if (active != null) return;
        active = new AudioManager.OnAudioFocusChangeListener() {
            @Override public void onAudioFocusChange(int change) {
                main.post(() -> {
                    if (this != active || closed || controller.isReleased()) return;
                    duckRequested = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK;
                    if (change == AudioManager.AUDIOFOCUS_LOSS) {
                        if (onPermanentLoss != null) onPermanentLoss.run();
                        else controller.pause();
                    } else {
                        // 17.0.0. Android defines four positive grants, including transient ones.
                        applyFocus(change == AudioManager.AUDIOFOCUS_GAIN
                            || change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                            || change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                            || change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
                    }
                });
            }
        };
        boolean granted;
        try {
            granted = acquire() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (SecurityException denied) {
            granted = false;
        }
        if (!granted) {
            abandon();
            controller.pause();
        } else controller.setAudioFocus(true);
    }

    @SuppressWarnings("deprecation")
    private int acquire() {
        if (audio == null) return AudioManager.AUDIOFOCUS_REQUEST_FAILED;
        if (Build.VERSION.SDK_INT >= 26) {
            request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                // Always request explicit callbacks. The host may toggle pause/duck at
                // runtime and automatic platform ducking would bypass that policy.
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(active, main).build();
            return audio.requestAudioFocus(request);
        }
        return audio.requestAudioFocus(active, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
    }

    @SuppressWarnings("deprecation")
    private void abandon() {
        AudioManager.OnAudioFocusChangeListener previous = active;
        active = null;
        if (previous != null && audio != null) {
            if (Build.VERSION.SDK_INT >= 26 && request != null) audio.abandonAudioFocusRequest(request);
            else audio.abandonAudioFocus(previous);
        }
        request = null;
        duckRequested = false;
        if (!controller.isReleased()) controller.setAudioDucked(false);
    }

    private void dispose() {
        closed = true;
        onPermanentLoss = null;
        if (updates != null) updates.close();
        abandon();
        if (!controller.isReleased()) controller.setAudioFocus(true);
    }

    @Override public void close() { binding.close(); }
}
