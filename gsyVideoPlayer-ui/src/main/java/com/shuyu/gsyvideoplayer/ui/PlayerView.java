package com.shuyu.gsyvideoplayer.ui;

import android.content.Context;
import android.graphics.Color;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewTreeLifecycleOwner;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command;

/**
 * 17.0.0. Standard Android controls for an externally owned playback session.
 * Bind on the main thread. Call setController(null) to unbind. Moving or removing
 * a view never closes the controller. The host closes it when the session ends.
 */
public final class PlayerView extends FrameLayout {
    private final VideoSurface video;
    private final FrameLayout overlay;
    private boolean seekEnabled = true;
    private boolean fitContent = true;
    private boolean showStatus = true;
    private final ProgressBar loading;
    private final LinearLayout controls;
    private final ImageButton play;
    private final ImageButton mute;
    private final TextView time;
    private final TextView error;
    private final SeekBar seek;
    private final Runnable tick = this::refreshProgress;
    private final LifecycleEventObserver lifecycle = (owner, event) -> syncForeground();
    private PlaybackController controller;
    private PlaybackController.Subscription subscription;
    private LifecycleOwner owner;
    private boolean autoPauseResume = true;
    private boolean foregroundClaim;
    private long draggingSelection = -1;
    private int videoWidth, videoHeight;

    public PlayerView(Context context) { this(context, null); }
    public PlayerView(Context context, @Nullable AttributeSet attrs) { this(context, attrs, 0); }

    public PlayerView(Context context, @Nullable AttributeSet attrs, int style) {
        super(context, attrs, style);
        setBackgroundColor(Color.BLACK);
        video = new VideoSurface(context, VideoOutput.DIRECT);
        addView(video, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        overlay = new FrameLayout(context);
        addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        loading = new ProgressBar(context);
        loading.setContentDescription(context.getString(R.string.gsy_view_loading));
        addView(loading, new LayoutParams(dp(36), dp(36), Gravity.CENTER));
        error = text();
        error.setText(R.string.gsy_view_error);
        addView(error, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        controls = new LinearLayout(context);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setBackgroundColor(0xAA000000);
        addView(controls, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        play = action();
        play.setId(R.id.gsy_player_play);
        play.setOnClickListener(v -> {
            if (!bound()) return;
            PlaybackController.State state = controller.state();
            if (state.can(Command.PAUSE)) controller.pause();
            else controller.play();
        });
        seek = new SeekBar(context);
        seek.setId(R.id.gsy_player_seek);
        seek.setSaveEnabled(false);
        seek.setContentDescription(context.getString(R.string.gsy_view_seek));
        seek.setMax(1000);
        controls.addView(seek, new LinearLayout.LayoutParams(0, dp(48), 1f));
        time = text();
        controls.addView(time);
        mute = action();
        mute.setOnClickListener(v -> {
            if (bound()) controller.setMuted(!controller.state().muted);
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                if (bound()) draggingSelection = controller.state().selection;
            }
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser || !bound()) return;
                if (draggingSelection < 0) seekToProgress(progress); // Remote or accessibility action.
                else if (draggingSelection == controller.state().selection) {
                    long duration = controller.getDuration();
                    showTime((long) (progress / 1000d * duration), duration);
                }
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                long dragged = draggingSelection;
                draggingSelection = -1;
                if (bound() && dragged == controller.state().selection) seekToProgress(bar.getProgress());
                refreshProgress();
            }
        });
        resetControls();
    }

    private void seekToProgress(int progress) {
        long duration = controller.getDuration();
        if (seekEnabled && duration > 0 && controller.state().can(Command.SEEK)) controller.seekTo((long) (duration * (progress / 1000d)));
    }

    private TextView text() {
        TextView label = new TextView(getContext());
        label.setTextColor(Color.WHITE);
        label.setSingleLine();
        return label;
    }

    private ImageButton action() {
        ImageButton button = new ImageButton(getContext());
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setColorFilter(Color.WHITE);
        controls.addView(button, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    public void setController(@Nullable PlaybackController next) {
        if (controller == next) return;
        disconnect();
        controller = next;
        if (isAttachedToWindow()) connect();
    }

    @Nullable public PlaybackController getController() { return controller; }

    /** Replaces only the decoder target. The controller retains playback and focus. */
    public void setVideoOutput(VideoOutput output) { video.setVideoOutput(output); }

    /** A layer above video and below controls for captions, comments or interactive content. */
    public FrameLayout getOverlayContainer() { return overlay; }

    /** Disable timeline scrubbing during an ad break without disabling pause or mute. */
    public void setSeekEnabled(boolean enabled) {
        if (seekEnabled == enabled) return;
        seekEnabled = enabled;
        if (!enabled) draggingSelection = -1;
        refreshProgress();
    }

    /** 17.0.0. Outputs with their own measurement policy need the complete viewport. */
    public void setFitContent(boolean fit) {
        fitContent = fit;
        fitVideo();
    }

    /** Disable duplicate indicators when the host supplies loading and error views. */
    public void setShowStatus(boolean show) {
        showStatus = show;
        if (bound()) render(controller.state());
    }

    /** Hide the default control strip when providing custom controls. */
    public void setUseController(boolean show) {
        controls.setVisibility(show ? VISIBLE : GONE);
        refreshProgress();
    }

    /** 17.0.0. A visible split-screen or PiP host may stay active while paused.
     * Hidden and detached outputs always give up their foreground claim. */
    public void setAutoPauseResume(boolean enabled) {
        if (autoPauseResume == enabled) return;
        autoPauseResume = enabled;
        if (isAttachedToWindow()) {
            observeLifecycle();
            syncForeground();
        }
    }

    private void observeLifecycle() {
        if (owner != null) owner.getLifecycle().removeObserver(lifecycle);
        owner = autoPauseResume ? ViewTreeLifecycleOwner.get(this) : null;
        if (owner != null) owner.getLifecycle().addObserver(lifecycle);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        observeLifecycle();
        connect();
    }

    @Override protected void onDetachedFromWindow() {
        if (owner != null) owner.getLifecycle().removeObserver(lifecycle);
        owner = null;
        disconnect();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncForeground(visibility);
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        syncForeground();
    }

    private boolean bound() {
        return controller != null && !controller.isReleased() && subscription != null;
    }

    private void connect() {
        PlaybackController session = controller;
        if (session == null || session.isReleased()) return;
        PlaybackController.Subscription changes = session.addObserver(this::render);
        PlaybackController.Subscription released = session.onRelease(() -> {
            if (controller == session) setController(null);
        });
        subscription = () -> { changes.close(); released.close(); };
        video.setController(session);
        syncForeground();
        if (bound()) render(session.state());
    }

    private void syncForeground() {
        syncForeground(getWindowVisibility());
    }

    private void syncForeground(int visibility) {
        if (!bound()) return;
        boolean resumed = owner == null || owner.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED);
        // 17.0.0: Android may dispatch GONE before the old window updates its visibility.
        // Do not let redundant callbacks reclaim a session already moved to another view.
        boolean visible = resumed && visibility == VISIBLE && isShown();
        if (foregroundClaim == visible) return;
        foregroundClaim = visible;
        controller.setForeground(this, visible);
    }

    private void disconnect() {
        foregroundClaim = false;
        if (subscription != null) {
            // onRelease can synchronously detach another owner of this output.
            PlaybackController previous = controller;
            PlaybackController.Subscription binding = subscription;
            subscription = null;
            binding.close();
            video.setController(null);
            if (!previous.isReleased()) previous.setForeground(this, false);
        }
        resetControls();
    }

    private void resetControls() {
        removeCallbacks(tick);
        draggingSelection = -1;
        loading.setVisibility(GONE);
        error.setVisibility(GONE);
        play.setEnabled(false);
        mute.setEnabled(false);
        seek.setEnabled(false);
        seek.setProgress(0);
        time.setText(null);
        setKeepScreenOn(false);
    }

    private void render(PlaybackController.State state) {
        if (!bound()) return;
        setKeepScreenOn(state.active);
        if (videoWidth != state.width || videoHeight != state.height) {
            videoWidth = state.width;
            videoHeight = state.height;
            fitVideo();
        }
        boolean failed = state.error != null;
        boolean pause = state.can(Command.PAUSE);
        error.setVisibility(showStatus && failed ? VISIBLE : GONE);
        loading.setVisibility(showStatus && state.index >= 0 && !failed && !state.ended && state.requested
                && (!state.ready || state.buffering) ? VISIBLE : GONE);
        play.setEnabled(pause || state.can(Command.PLAY));
        play.setImageResource(pause ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        play.setContentDescription(getContext().getString(failed ? R.string.gsy_view_retry
                : state.ended ? R.string.gsy_view_replay : pause ? R.string.gsy_view_pause : R.string.gsy_view_play));
        mute.setEnabled(state.can(Command.MUTE));
        mute.setImageResource(state.muted ? android.R.drawable.ic_lock_silent_mode
                : android.R.drawable.ic_lock_silent_mode_off);
        mute.setContentDescription(getContext().getString(state.muted ? R.string.gsy_view_unmute : R.string.gsy_view_mute));
        refreshProgress();
    }

    private void refreshProgress() {
        removeCallbacks(tick);
        if (!bound() || controls.getVisibility() != VISIBLE) return;
        PlaybackController.State state = controller.state();
        long duration = state.ready ? controller.getDuration() : 0;
        seek.setEnabled(seekEnabled && state.can(Command.SEEK) && duration > 0);
        if (draggingSelection < 0) {
            long position = state.ready ? Math.max(0, controller.getCurrentPosition()) : 0;
            seek.setProgress(duration > 0 ? (int) (Math.min(1d, (double) position / duration) * 1000) : 0);
            showTime(position, duration);
        }
        if (state.active && state.ready) postDelayed(tick, 500);
    }

    private void showTime(long position, long duration) {
        time.setText(duration > 0 ? getResources().getString(R.string.gsy_view_progress,
                DateUtils.formatElapsedTime(position / 1000), DateUtils.formatElapsedTime(duration / 1000)) : null);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        fitVideo();
    }

    private void fitVideo() {
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        if (fitContent && videoWidth > 0 && videoHeight > 0) {
            double ratio = (double) videoWidth / videoHeight;
            if ((double) w / h > ratio) w = Math.max(1, (int) Math.round(h * ratio));
            else h = Math.max(1, (int) Math.round(w / ratio));
        }
        LayoutParams params = (LayoutParams) video.getLayoutParams();
        if (params.width == w && params.height == h) return;
        params.width = w;
        params.height = h;
        video.setLayoutParams(params);
    }
}
