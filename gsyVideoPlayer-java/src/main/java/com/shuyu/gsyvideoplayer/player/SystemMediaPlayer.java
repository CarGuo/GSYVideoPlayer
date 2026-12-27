package com.shuyu.gsyvideoplayer.player;

import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.utils.Debuger;

import tv.danmaku.ijk.media.player.AndroidMediaPlayer;

/** Platform-only state, confined to the MediaPlayer Looper. The Manager owns the session. */
final class SystemMediaPlayer extends AndroidMediaPlayer implements BasePlayerManager.WithVolume.Controlled {
    private enum State { INITIALIZED, PREPARING, READY, PLAYING, PAUSED, ENDED, STOPPED, REPREPARING, FAILED, RELEASED }
    private enum Pending { NONE, START, STOP }

    private State state = State.INITIALIZED;
    private Pending pending = Pending.NONE;
    private BasePlayerManager.WithVolume manager;
    private PlaybackStartGuard.Permission startPermission;
    private boolean seekable = true;
    private long pendingSeek = -1;
    private float requestedSpeed = 1f;
    private float appliedSpeed = 1f;
    private boolean outputChanged, volumeChanged;
    private Surface requestedOutput;
    private float nextLeft, nextRight;

    SystemMediaPlayer() {
        bindPlatformListeners();
    }

    private void bindPlatformListeners() {
        // Post-16.0.0: update platform state before forwarding to the existing IMediaPlayer
        // listeners. A completion can synchronously lead to a new speed or play request.
        MediaPlayer platform = getInternalMediaPlayer();
        platform.setOnPreparedListener(ignored -> prepared());
        platform.setOnCompletionListener(ignored -> {
            // The session distinguishes a duplicate completion from a new seek round.
            if (!ready()) return;
            state = State.ENDED;
            notifyOnCompletion();
        });
        platform.setOnErrorListener((ignored, what, extra) -> {
            if (terminal()) return true;
            if (what != 38 && what != -38) state = State.FAILED;
            return notifyOnError(what, extra);
        });
        platform.setOnInfoListener((ignored, what, extra) -> {
            if (terminal()) return false;
            if (what == MediaPlayer.MEDIA_INFO_NOT_SEEKABLE) {
                // The Manager settles the current seek when it receives this info.
                seekable = false;
                pendingSeek = -1;
            }
            return notifyOnInfo(what, extra);
        });
        platform.setOnSeekCompleteListener(ignored -> {
            if (seekable && ready()) notifyOnSeekComplete();
        });
    }

    void bindStartPermission(PlaybackStartGuard.Permission permission) {
        startPermission = permission;
    }

    private boolean terminal() {
        return state == State.RELEASED || state == State.FAILED;
    }

    private boolean preparing() {
        return state == State.PREPARING || state == State.REPREPARING;
    }

    private boolean ready() {
        return state == State.READY || state == State.PLAYING || state == State.PAUSED || state == State.ENDED;
    }

    @Override public void prepareAsync() {
        state = State.PREPARING;
        super.prepareAsync();
    }

    private void prepared() {
        if (!preparing()) return;
        boolean restart = state == State.REPREPARING;
        state = State.READY;
        Pending command = pending;
        pending = Pending.NONE;
        long seek = pendingSeek;
        pendingSeek = -1;
        try {
            if (outputChanged) {
                Surface output = requestedOutput;
                outputChanged = false;
                setSurface(output != null && output.isValid() ? output : null);
            }
            if (volumeChanged) {
                volumeChanged = false;
                setOutputVolume(nextLeft, nextRight);
            }
            if (command == Pending.STOP) {
                stop();
            } else {
                if (command == Pending.START && (startPermission == null || startPermission.allowed())) start();
                if (seek >= 0) {
                    try {
                        seekTo(seek);
                    } catch (IllegalStateException | IllegalArgumentException unavailable) {
                        notifyOnError(-38, 0);
                    }
                }
            }
        } catch (IllegalStateException | IllegalArgumentException failure) {
            fail();
            return;
        }
        // stop -> start reuses this session. A second View.onPrepared could steal focus
        // or undo a pause received while MediaPlayer was preparing again.
        if (!restart && !terminal()) notifyOnPrepared();
    }

    private void fail() {
        if (terminal()) return;
        state = State.FAILED;
        notifyOnError(MEDIA_ERROR_UNKNOWN, MEDIA_ERROR_UNKNOWN);
    }

    @Override public void start() {
        if (terminal()) return;
        if (state == State.STOPPED) {
            state = State.REPREPARING;
            pending = Pending.START;
            try {
                super.prepareAsync();
            } catch (IllegalStateException failure) {
                fail();
            }
        } else if (preparing() || state == State.INITIALIZED) {
            pending = Pending.START;
        } else {
            super.start();
            state = State.PLAYING;
            setSpeed(requestedSpeed);
        }
    }

    @Override public void pause() {
        if (pending == Pending.START) pending = Pending.NONE;
        if (state == State.PLAYING) {
            super.pause();
            state = State.PAUSED;
        }
    }

    @Override public void stop() {
        pendingSeek = -1;
        if (preparing() || state == State.INITIALIZED) {
            pending = Pending.STOP;
        } else if (ready()) {
            super.stop();
            state = State.STOPPED;
            if (appliedSpeed != 1f) appliedSpeed = Float.NaN;
        }
    }

    void setSpeed(float speed) {
        if (terminal() || !GSYModel.isValidSpeed(speed)) return;
        requestedSpeed = speed;
        // Non-zero PlaybackParams acts like start() even after natural completion.
        if (state != State.PLAYING || speed == appliedSpeed) return;
        try {
            getInternalMediaPlayer().setPlaybackParams(new PlaybackParams().setSpeed(speed));
            appliedSpeed = speed;
        } catch (IllegalStateException | IllegalArgumentException | UnsupportedOperationException unsupported) {
            Debuger.printfWarning("System player rejected playback speed");
        }
    }

    @Override public void seekTo(long time) {
        // AndroidMediaPlayer narrows to int. Reject rather than wrapping a timestamp.
        if (time < 0 || time > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid system seek position");
        if (!seekable || pending == Pending.STOP) throw new IllegalStateException("Source is not seekable");
        if (preparing()) {
            pendingSeek = time;
            return;
        }
        if (!ready()) throw new IllegalStateException("System player is not prepared");
        super.seekTo(time);
    }

    @Override public boolean isPlaying() {
        return ready() && super.isPlaying();
    }

    @Override public long getDuration() {
        return ready() ? super.getDuration() : 0;
    }

    @Override public long getCurrentPosition() {
        return ready() ? super.getCurrentPosition() : 0;
    }

    @Override public int getVideoWidth() {
        return ready() ? super.getVideoWidth() : 0;
    }

    @Override public int getVideoHeight() {
        return ready() ? super.getVideoHeight() : 0;
    }

    @Override public void reset() {
        if (state == State.RELEASED) return;
        state = State.INITIALIZED;
        pending = Pending.NONE;
        seekable = true;
        pendingSeek = -1;
        requestedSpeed = 1f;
        appliedSpeed = 1f;
        outputChanged = false;
        volumeChanged = false;
        requestedOutput = null;
        super.reset();
        bindPlatformListeners();
    }

    // 17.0.0. Include pending requests so a release during prepare cannot
    // resurrect an old window or displace a newer caller-owned output.
    boolean hasOutput(Surface surface) { return requestedOutput == surface; }

    @Override public void setSurface(Surface output) {
        if (terminal()) return;
        if (preparing()) {
            outputChanged = true;
            requestedOutput = output;
            return;
        }
        super.setSurface(output);
        requestedOutput = output;
        // #3649: some devices resume on setSurface despite an earlier pause or non-playing state.
        if (state != State.PLAYING && ready() && super.isPlaying()) super.pause();
    }

    @Override public void setVolumeManager(BasePlayerManager.WithVolume manager) {
        this.manager = manager;
    }

    @Override public void setVolume(float left, float right) {
        if (manager != null) manager.onPlayerVolume(this, left, right);
        else setOutputVolume(left, right);
    }

    @Override public void setOutputVolume(float left, float right) {
        if (terminal()) return;
        if (preparing()) {
            volumeChanged = true;
            nextLeft = left;
            nextRight = right;
            return;
        }
        super.setVolume(left, right);
    }

    @Override public void release() {
        if (state == State.RELEASED) return;
        state = State.RELEASED;
        startPermission = null;
        manager = null;
        requestedOutput = null;
        super.release();
    }
}
