package com.shuyu.gsyvideoplayer.video;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.text.TextUtils;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.shuyu.gsyvideoplayer.core.AudioFocusBinding;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import com.shuyu.gsyvideoplayer.listener.*;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.render.GSYRenderView;
import com.shuyu.gsyvideoplayer.render.effect.NoEffect;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewBaseRender;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleController;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleView;
import com.shuyu.gsyvideoplayer.ui.PlayerView;
import com.shuyu.gsyvideoplayer.ui.VideoOutput;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.utils.MeasureHelper;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 17.0.0. A standard widget owns one session. Fullscreen changes only its presentation.
 * No process-wide player, reflected constructors, or inherited manager state.
 */
public class SessionWidget extends FrameLayout {
    public static final int CURRENT_STATE_NORMAL = 0, CURRENT_STATE_PREPAREING = 1,
        CURRENT_STATE_PLAYING = 2, CURRENT_STATE_PLAYING_BUFFERING_START = 3,
        CURRENT_STATE_PAUSE = 5, CURRENT_STATE_AUTO_COMPLETE = 6, CURRENT_STATE_ERROR = 7;
    private final PlayerView inline;
    private final ImageButton fullscreen, inlineBack;
    private final TextView inlineTitle;
    private TextView fullTitle;
    private PlayerView expanded;
    private FullscreenWindow fullscreenWindow;
    private StandardGSYVideoPlayer standard;

    // 17.0.0. The Activity locates the actual window owner without taking over
    // the process manager or assuming that the content is a legacy player clone.
    public static final class FullscreenWindow extends FrameLayout {
        private final SessionWidget owner;
        private FullscreenWindow(Activity activity, SessionWidget owner) {
            super(activity);
            this.owner = owner;
            setId(GSYVideoManager.FULLSCREEN_ID);
            // 17.0.0. This window is a sibling of the host layout. Its insets
            // must follow bar visibility and rotation independently of that layout.
            setBackgroundColor(Color.BLACK);
            ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
                Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        public boolean exit() {
            return owner.fullscreenWindow == this && owner.backFromWindowFull();
        }
    }

    void setStandardHost(StandardGSYVideoPlayer host) {
        standard = host;
        inline.setUseController(false);
        inline.setShowStatus(false);
        fullscreen.setVisibility(GONE);
        inlineTitle.setVisibility(GONE);
    }
    private ImageButton collapse, fullBack;
    private Window window;
    private boolean restoreStatus, restoreAction, restoreSupportAction, mini;
    private GSYSubtitleController subtitles;
    private GSYSubtitleView subtitleView;
    private OnClickListener backListener;
    private VideoOutput output = VideoOutput.DIRECT;
    private static final VideoOutput IDLE = (context, callback) -> new View(context);
    private RenderOutput renderOutput;
    private PlaybackController session;
    private PlaybackController.Subscription watch;
    private boolean owned, hostPaused, adPaused, userPaused;
    private boolean autoPauseResume = true;
    private boolean pauseWhenAudioDucked;
    private long resumeSelection = -1;
    private boolean muteWhenInline, inlineMuted, previousMute;
    private long generation;
    private long selection = -1;
    private Object callbackOwner = this;

    /** Keep the visible public widget as the callback argument when this output is nested. */
    public void setCallbackOwner(Object host) { callbackOwner = host != null ? host : this; }

    private void observe(PlaybackController target) {
        PlaybackController.Subscription subscription = target.addObserver(s -> changed(target, s));
        // The first state is synchronous. A listener may already have replaced or released it.
        if (session != target) {
            subscription.close();
            return;
        }
        PlaybackController.Subscription released = target.onRelease(() -> {
            if (session == target) setController(null);
        });
        if (session == target) watch = () -> { subscription.close(); released.close(); };
        else { subscription.close(); released.close(); }
    }

    /** Bind a caller-owned controller. Detaching this widget never disposes the caller's session. */
    public void setController(PlaybackController value) {
        if (session == value) return;
        if (value != null && value.isReleased()) throw new IllegalArgumentException("Released session");
        if (!retire()) return;
        if (value == null) {
            if (expanded != null) closeOutput();
            return;
        }
        session = value;
        owned = false;
        getPlayerView().setVideoOutput(output);
        applyWindowMute();
        if (interrupted()) pauseForInterruption();
        if (session != value || value.isReleased()) return;
        getPlayerView().setController(value);
        if (session != value || value.isReleased()) return;
        observe(value);
        scheduleProgress();
    }
    // 17.0.0. Resolve the configured backend only when the widget owns a new session.
    private PlaybackEngine.Factory factory = context -> GSYVideoManager.instance().createPlaybackEngine(context);
    // 17.0.0. Observing an external queue must never rewrite the origin of the
    // host's configured request. Its headers and cache options belong to that origin.
    private String configuredUrl, url, title = "", extension, tag = "";
    private boolean cache, loop, autoStart = true, muted, prepared;
    private float speed = 1;
    private int listPosition = -1, state;
    private long seek;
    private Map<String,String> headers;
    private File directory;
    private VideoAllCallBack callback;
    private GSYVideoProgressListener progress;
    private GSYStateUiListener stateListener;
    private View thumbnail;
    private boolean thumbPlay;
    private Drawable seekTrack, seekThumb;
    private ProgressBar compactProgress;

    public SessionWidget(Context context) { this(context, (AttributeSet) null); }
    public SessionWidget(Context context, AttributeSet attrs) {
        super(context, attrs);
        inline = new PlayerView(context);
        addView(inline, new LayoutParams(-1, -1));
        inlineTitle = titleFor(inline);
        inlineBack = backButton(context);
        inlineBack.setVisibility(GONE);
        inline.addView(inlineBack);
        fullscreen = button(context);
        addView(fullscreen);
        bindPlayButton(inline);
    }
    private TextView titleFor(PlayerView target) {
        TextView label = new TextView(target.getContext());
        int inset = Math.round(12 * getResources().getDisplayMetrics().density);
        label.setTextColor(Color.WHITE);
        label.setBackgroundColor(0x99000000);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setPadding(inset, inset, inset, inset);
        label.setText(title);
        label.setVisibility(TextUtils.isEmpty(title) ? GONE : VISIBLE);
        LayoutParams layout = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.START | Gravity.TOP);
        layout.setMarginEnd(4 * inset);
        if (target != inline && !mini) layout.setMarginStart(4 * inset);
        target.addView(label, layout);
        return label;
    }
    public TextView getTitleTextView() { return fullTitle == null ? inlineTitle : fullTitle; }

    private void bindPlayButton(PlayerView view) {
        View play = view.findViewById(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_play);
        play.setOnClickListener(v -> {
            if (view != getPlayerView()) return;
            PlaybackController current = session;
            if (current == null) {
                if (configuredUrl != null) startFromHost(false);
            } else if (!current.isReleased()) {
                if (current.state().can(PlaybackController.Command.PAUSE)) onVideoPause();
                else onVideoResume();
            }
        });
        if (session == null) play.setEnabled(configuredUrl != null);
    }

    void startFromHost(boolean thumb) {
        if (configuredUrl == null) return;
        if (standard != null && standard.confirmSessionNetwork()) return;
        long source = generation;
        if (callback != null) {
            if (thumb) callback.onClickStartThumb(url, title, callbackOwner);
            else callback.onClickStartIcon(url, title, callbackOwner);
        }
        if (source != generation) return;
        if (callbackOwner instanceof StandardGSYVideoPlayer) {
            ((StandardGSYVideoPlayer) callbackOwner).startPlayLogic();
        } else startPlayLogic();
    }

    private ImageButton backButton(Context context) {
        ImageButton back = button(context);
        back.setImageResource(com.shuyu.gsyvideoplayer.R.drawable.gsy_player_back);
        back.setContentDescription(context.getString(com.shuyu.gsyvideoplayer.R.string.gsy_player_back));
        ((LayoutParams) back.getLayoutParams()).gravity = Gravity.START | Gravity.TOP;
        back.setOnClickListener(v -> {
            if (isIfCurrentIsFullscreen() && backListener != null) backListener.onClick(v);
            else if (!backFromWindowFull()) activity(context).onBackPressed();
        });
        return back;
    }
    public ImageButton getBackButton() { return fullBack == null ? inlineBack : fullBack; }
    public void setBackListener(OnClickListener listener) { backListener = listener; }

    private ImageButton button(Context context) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(android.R.drawable.ic_menu_crop);
        button.setContentDescription(context.getString(com.shuyu.gsyvideoplayer.R.string.gsy_session_fullscreen));
        button.setBackgroundColor(0x99000000);
        button.setColorFilter(Color.WHITE);
        int size = Math.round(48 * getResources().getDisplayMetrics().density);
        button.setLayoutParams(new LayoutParams(size, size, Gravity.END | Gravity.TOP));
        button.setOnClickListener(v -> {
            if (!backFromWindowFull()) startWindowFullscreen(getContext(), true, true);
        });
        return button;
    }
    public ImageButton getFullscreenButton() { return collapse == null ? fullscreen : collapse; }
    public PlaybackMetrics metrics() {
        return session == null || session.isReleased() ? null : session.capability(PlaybackMetrics.class);
    }
    public PlayerView getPlayerView() { return expanded == null ? inline : expanded; }
    ViewGroup detachedPresentation() { return fullscreenWindow == null ? expanded : fullscreenWindow; }
    /** 17.0.0. A host that manages lifecycle itself must also own it after a window handoff. */
    public void setAutoPauseResume(boolean enabled) {
        autoPauseResume = enabled;
        inline.setAutoPauseResume(enabled);
        if (expanded != null) expanded.setAutoPauseResume(enabled);
    }
    public PlaybackController getController() { return session; }
    public void setEngineFactory(PlaybackEngine.Factory value) {
        if (value == null) throw new IllegalArgumentException("factory");
        if (factory != value) { factory = value; release(); }
    }
    public void setVideoOutput(VideoOutput value) {
        if (value == null) throw new IllegalArgumentException("Missing output");
        if (renderOutput != null) {
            renderOutput.release(false);
            renderOutput = null;
        }
        output = value;
        getPlayerView().setFitContent(true);
        getPlayerView().setVideoOutput(value);
    }

    // 17.0.0. The public rendering proxy must address the surface actually owned by
    // VideoSurface. Reusing the rendering implementations also preserves custom shaders.
    private static final class RenderOutput implements VideoOutput.Borrowed {
        private final MeasureHelper.MeasureFormVideoParamsListener params;
        private final int type, rotation;
        private final GSYVideoGLViewBaseRender renderer;
        private int mode;
        private GSYVideoGLView.ShaderInterface shader;
        private float[] matrix;
        private GSYRenderView proxy;

        RenderOutput(MeasureHelper.MeasureFormVideoParamsListener params, int type,
                     int rotation, GSYVideoGLViewBaseRender renderer) {
            this.params = params;
            this.type = type;
            this.rotation = rotation;
            this.renderer = renderer;
        }

        @Override public View create(Context context, Callback callback) {
            FrameLayout parent = new FrameLayout(context);
            proxy = new GSYRenderView(type);
            // A queued callback from an outgoing GL worker belongs to its original
            // VideoSurface generation, even when the renderer itself is transferred.
            IGSYSurfaceListener listener = new IGSYSurfaceListener() {
                @Override public void onSurfaceAvailable(Surface surface) { callback.available(surface); }
                @Override public boolean onSurfaceDestroyed(Surface surface) {
                    callback.destroyed(surface);
                    return true;
                }
                @Override public void onSurfaceSizeChanged(Surface surface, int width, int height) {}
                @Override public void onSurfaceUpdated(Surface surface) {}
            };
            proxy.addView(context, parent, rotation, listener, params, shader, matrix, renderer, mode);
            return parent;
        }
        void release(boolean transfer) {
            GSYRenderView current = proxy;
            if (current == null) return;
            proxy = null;
            if (transfer && current.getShowView() instanceof GSYVideoGLView)
                ((GSYVideoGLView) current.getShowView()).releaseForTransfer();
            else current.releaseAll();
        }
    }
    public GSYRenderView getRenderProxy() { return renderOutput == null ? null : renderOutput.proxy; }

    public void setRenderOptions(MeasureHelper.MeasureFormVideoParamsListener params, int rotation,
                                GSYVideoGLView.ShaderInterface effect, float[] matrix,
                                GSYVideoGLViewBaseRender renderer, int mode) {
        boolean gl = renderer != null || matrix != null || (effect != null && effect.getClass() != NoEffect.class);
        int type = gl ? GSYVideoType.GLSURFACE : GSYVideoType.getRenderType();
        if (renderOutput == null || renderOutput.type != type || renderOutput.renderer != renderer
                || renderOutput.rotation != rotation) {
            if (renderOutput != null) renderOutput.release(renderOutput.renderer == renderer);
            renderOutput = new RenderOutput(params, type, rotation, renderer);
            output = renderOutput;
        }
        RenderOutput config = renderOutput;
        config.shader = effect == null ? new NoEffect() : effect;
        config.matrix = matrix == null ? null : matrix.clone();
        config.mode = mode;
        if (config.proxy != null && type == GSYVideoType.GLSURFACE) {
            config.proxy.setEffectFilter(config.shader);
            config.proxy.setMatrixGL(config.matrix);
            config.proxy.setGLRenderMode(mode);
            config.proxy.requestLayout();
        }
        getPlayerView().setFitContent(false);
        if (active()) getPlayerView().setVideoOutput(config);
    }

    public void setSubtitleOverlay(GSYSubtitleController controller, GSYSubtitleView view) {
        if (subtitleView != null && subtitleView != view && subtitleView.getParent() instanceof ViewGroup)
            ((ViewGroup) subtitleView.getParent()).removeView(subtitleView);
        subtitles = controller;
        subtitleView = view;
        if (controller != null) {
            moveSubtitles();
            controller.setPlaybackClock(this::getCurrentPositionWhenPlaying, this::getSpeed, () -> {
                if (!active()) return false;
                PlaybackController.State s = session.state();
                return s.active && s.ready && !s.buffering;
            });
        }
    }

    private void moveSubtitles() {
        if (subtitleView == null) return;
        FrameLayout container = getPlayerView().getOverlayContainer();
        if (subtitleView.getParent() == container) return;
        if (subtitleView.getParent() instanceof ViewGroup)
            ((ViewGroup) subtitleView.getParent()).removeView(subtitleView);
        container.addView(subtitleView);
    }
    public boolean setUp(String source, boolean useCache, String name) {
        return setUp(source, useCache, null, null, name);
    }
    public boolean setUp(String source, boolean useCache, File path, String name) {
        return setUp(source, useCache, path, null, name);
    }
    public boolean setUp(String source, boolean useCache, File path, Map<String,String> request, String name) {
        if (source == null || source.trim().isEmpty()) return false;
        if (!retire()) return false;
        configuredUrl = url = source;
        setVideoTitle(name);
        cache = useCache;
        directory = path;
        setMapHeadData(request);
        if (thumbnail != null) thumbnail.setVisibility(VISIBLE);
        getPlayerView().findViewById(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_play).setEnabled(true);
        return true;
    }
    public void startPlayLogic() {
        if (session != null) { onVideoResume(); return; }
        if (configuredUrl == null) throw new IllegalStateException("Call setUp first");
        PlaybackItem item = new PlaybackItem.Builder("video", configuredUrl).cache(cache).cacheDir(directory)
            .headers(headers).overrideExtension(extension).looping(loop).build();
        PlaybackController c;
        long source = generation;
        try {
            c = new PlaybackController.Builder(getContext(), factory).withAudioFocus().build();
        } catch (RuntimeException | LinkageError failure) {
            if (source != generation) return;
            state = CURRENT_STATE_ERROR;
            if (standard != null) standard.sessionState(state);
            if (source != generation) return;
            if (stateListener != null) stateListener.onStateChanged(state);
            if (source == generation && callback != null) callback.onPlayError(url, title, callbackOwner, failure);
            return;
        }
        if (source != generation) { c.close(); return; }
        session = c;
        owned = true;
        c.capability(AudioFocusBinding.class).setPauseWhenDucked(pauseWhenAudioDucked);
        getPlayerView().setVideoOutput(output);
        c.setPrepareTimeoutMs(25000);
        c.setMuted(muted);
        applyWindowMute();
        c.setPlayWhenReady(autoStart && !interrupted());
        observe(c);
        getPlayerView().setController(c);
        if (callback != null) callback.onStartPrepared(url, title, callbackOwner);
        if (session != c || c.isReleased()) return;
        c.setMediaItem(item);
        if (session != c || c.isReleased() || c.getCurrentItem() != item || c.state().error != null) return;
        if (interrupted() && autoStart && !userPaused) resumeSelection = c.state().selection;
        if (speed != 1) c.setSpeed(speed);
        long start = seek;
        seek = 0;
        if (start > 0) c.seekTo(start);
        scheduleProgress();
    }
    private int videoWidth, videoHeight;

    private boolean current(PlaybackController c, PlaybackController.State s) {
        return session == c && !c.isReleased() && c.state().selection == s.selection;
    }

    private void changed(PlaybackController c, PlaybackController.State s) {
        if (session != c || c.isReleased()) return;
        if (selection != s.selection) {
            selection = s.selection;
            prepared = false;
            state = CURRENT_STATE_NORMAL;
            PlaybackItem item = c.getCurrentItem();
            url = item == null ? configuredUrl : item.url;
        }
        if (s.error != null || s.ended || s.stopped) resumeSelection = -1;
        if (s.requested && interrupted() && resumable(s)) {
            pauseForInterruption();
            return;
        }
        if (subtitles != null) {
            if (s.error != null || s.ended || s.stopped) subtitles.clear();
            else if (s.ready) subtitles.update(c.getCurrentPosition());
        }
        if (renderOutput != null && renderOutput.proxy != null && (s.width != videoWidth || s.height != videoHeight)) {
            videoWidth = s.width;
            videoHeight = s.height;
            renderOutput.proxy.requestLayout();
        }
        int next = s.error != null ? CURRENT_STATE_ERROR : s.ended ? CURRENT_STATE_AUTO_COMPLETE
            : s.index < 0 || s.stopped ? CURRENT_STATE_NORMAL : !s.ready ? CURRENT_STATE_PREPAREING
            : !s.requested ? CURRENT_STATE_PAUSE : s.buffering ? CURRENT_STATE_PLAYING_BUFFERING_START
            : CURRENT_STATE_PLAYING;
        int before = state;
        state = next;
        if (s.firstFrameMs >= 0 && thumbnail != null) thumbnail.setVisibility(GONE);
        if (s.ready && !prepared) {
            prepared = true;
            if (standard != null) standard.sessionPrepared();
            if (!current(c, s)) return;
            if (callback != null) callback.onPrepared(url, title, callbackOwner);
        }
        if (!current(c, s) || state != next || before == next) return;
        if (next == CURRENT_STATE_PREPAREING) prepared = false;
        if (standard != null) {
            // A playlist or ad can consume completion by synchronously selecting
            // the next item. A retired selection must not overwrite its controls.
            if (s.ended) standard.onAutoCompletion();
            if (!current(c, s) || state != next) return;
            standard.sessionState(next);
            if (!current(c, s) || state != next) return;
            refreshProgress(false);
        }
        if (stateListener != null) stateListener.onStateChanged(next);
        if (!current(c, s) || state != next || callback == null) return;
        if (s.error instanceof com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine.PlayerFailure) {
            com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine.PlayerFailure failure =
                (com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine.PlayerFailure) s.error;
            callback.onPlayError(url, title, callbackOwner, failure.what, failure.extra);
        } else if (s.error != null) callback.onPlayError(url, title, callbackOwner, s.error);
        else if (s.ended) callback.onAutoComplete(url, title, callbackOwner);
        else if (next == CURRENT_STATE_PAUSE && before == CURRENT_STATE_PLAYING) {
            if (!isIfCurrentIsFullscreen()) callback.onClickStop(url, title, callbackOwner);
            else callback.onClickStopFullscreen(url, title, callbackOwner);
        } else if (before == CURRENT_STATE_PAUSE && next == CURRENT_STATE_PLAYING) {
            if (!isIfCurrentIsFullscreen()) callback.onClickResume(url, title, callbackOwner);
            else callback.onClickResumeFullscreen(url, title, callbackOwner);
        }
    }
    /** 17.0.0. A drawable belongs to the active window, never the hidden legacy controls. */
    public void setBottomShowProgressBarDrawable(Drawable track, Drawable thumb) {
        if (track != null) seekTrack = track;
        if (thumb != null) seekThumb = thumb;
        styleProgress();
    }
    ProgressBar compactProgress() { return compactProgress; }
    public void setBottomProgressBarDrawable(Drawable track) {
        if (track == null) {
            if (compactProgress != null && compactProgress.getParent() instanceof ViewGroup)
                ((ViewGroup) compactProgress.getParent()).removeView(compactProgress);
            compactProgress = null;
        } else {
            if (compactProgress == null) {
                compactProgress = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleHorizontal);
                compactProgress.setId(com.shuyu.gsyvideoplayer.R.id.bottom_progressbar);
                compactProgress.setSaveEnabled(false);
                compactProgress.setMax(100);
            }
            compactProgress.setProgressDrawable(track);
            styleProgress();
            refreshProgress(false);
        }
        scheduleProgress();
    }
    private void styleProgress() {
        PlayerView target = getPlayerView();
        SeekBar seekBar = target.findViewById(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_seek);
        if (seekTrack != null) {
            seekBar.setProgressDrawable(seekTrack);
            seekTrack.setCallback(seekBar);
        }
        if (seekThumb != null) {
            seekBar.setThumb(seekThumb);
            seekThumb.setCallback(seekBar);
        }
        if (compactProgress != null && compactProgress.getParent() != target) {
            if (compactProgress.getParent() instanceof ViewGroup)
                ((ViewGroup) compactProgress.getParent()).removeView(compactProgress);
            int height = Math.max(1, Math.round(2 * getResources().getDisplayMetrics().density));
            target.addView(compactProgress, new LayoutParams(-1, height, Gravity.BOTTOM));
        }
    }
    private void refreshProgress(boolean notifyListener) {
        long p = getCurrentPositionWhenPlaying(), d = getDuration();
        PlaybackMetrics stats = metrics();
        int buffered = stats == null ? 0 : Math.max(0, stats.getBufferedPercentage());
        int percent = d > 0 ? (int) Math.min(100, p * 100 / d) : 0;
        if (compactProgress != null) {
            compactProgress.setProgress(percent);
            compactProgress.setSecondaryProgress(buffered);
        }
        if (standard != null) standard.sessionProgress(percent, buffered, p, d);
        if (notifyListener && progress != null) progress.onProgress(percent, buffered, p, d);
    }
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!active() || !isAttachedToWindow()) return;
            refreshProgress(true);
            scheduleProgress();
        }
    };
    private void scheduleProgress() {
        removeCallbacks(tick);
        if (active() && (progress != null || compactProgress != null || standard != null) && isAttachedToWindow()) postDelayed(tick, 300);
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); scheduleProgress(); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    private static Activity activity(Context ctx) {
        while (ctx instanceof ContextWrapper && !(ctx instanceof Activity)) ctx = ((ContextWrapper) ctx).getBaseContext();
        if (!(ctx instanceof Activity)) throw new IllegalArgumentException("Activity context required");
        return (Activity) ctx;
    }
    public boolean isDetachedOutput() { return expanded != null; }
    public boolean isSmallWindow() { return mini; }

    public SessionWidget startWindowFullscreen(Context context, boolean actionBar, boolean statusBar) {
        long source = generation;
        if (mini) hideSmallVideo();
        if (expanded != null || source != generation) return this;
        Activity a = activity(context);
        View previous = a.findViewById(GSYVideoManager.FULLSCREEN_ID);
        if (previous instanceof FullscreenWindow) ((FullscreenWindow) previous).exit();
        else if (previous instanceof com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer)
            ((com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer) previous).release();
        if (source != generation || a.findViewById(GSYVideoManager.FULLSCREEN_ID) != null) return this;
        window = a.getWindow();
        restoreStatus = statusBar && (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN) == 0;
        androidx.appcompat.app.AppCompatActivity host = CommonUtil.getAppCompActivity(a);
        restoreSupportAction = actionBar && host != null && host.getSupportActionBar() != null
            && host.getSupportActionBar().isShowing();
        restoreAction = actionBar && host == null && a.getActionBar() != null && a.getActionBar().isShowing();
        CommonUtil.hideSupportActionBar(a, restoreSupportAction, restoreStatus);
        if (restoreAction) a.getActionBar().hide();
        openOutput(a, new LayoutParams(-1, -1));
        if (source == generation && isIfCurrentIsFullscreen() && callback != null)
            callback.onEnterFullscreen(url, title, callbackOwner);
        return this;
    }

    // 17.0.0. A small output belongs to this widget. It must never replace
    // the process manager's listener or clone a controller from another window.
    public void showSmallVideo(Point size, boolean actionBar, boolean statusBar) {
        if (size == null || size.x <= 0 || size.y <= 0) throw new IllegalArgumentException("Invalid size");
        if (mini) return;
        long source = generation;
        if (expanded != null) backFromWindowFull();
        if (source != generation || expanded != null) return;
        Activity a = activity(getContext());
        window = a.getWindow();
        View root = window.getDecorView();
        int width = root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        int height = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
        int extra = (actionBar ? CommonUtil.getActionBarHeight(a) : 0) + (statusBar ? CommonUtil.getStatusBarHeight(a) : 0);
        LayoutParams layout = new LayoutParams(Math.min(width, size.x), Math.min(height, size.y), Gravity.TOP | Gravity.LEFT);
        layout.leftMargin = width - layout.width;
        layout.topMargin = Math.max(0, height - layout.height - extra);
        mini = true;
        openOutput(a, layout);
        if (source == generation && mini && callback != null)
            callback.onEnterSmallWidget(url, title, callbackOwner);
    }

    private void openOutput(Activity a, LayoutParams layout) {
        if (renderOutput != null) {
            // The GL renderer may own only one context. Retire the old view before
            // binding a new one and leave no hidden decoder target behind.
            renderOutput.release(true);
            inline.setVideoOutput(IDLE);
        }
        expanded = new PlayerView(a);
        expanded.setAutoPauseResume(autoPauseResume);
        expanded.setFitContent(renderOutput == null);
        if (renderOutput == null || active()) expanded.setVideoOutput(output);
        bindPlayButton(expanded);
        styleProgress();
        fullTitle = titleFor(expanded);
        collapse = button(a);
        if (mini) {
            expanded.setUseController(false);
            expanded.setOnTouchListener(new MiniDrag());
            collapse.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
            collapse.setContentDescription(a.getString(com.shuyu.gsyvideoplayer.R.string.gsy_player_close_small));
            collapse.setOnClickListener(v -> {
                if (callbackOwner instanceof StandardGSYVideoPlayer) ((StandardGSYVideoPlayer) callbackOwner).release();
                else release();
            });
        } else {
            collapse.setContentDescription(a.getString(com.shuyu.gsyvideoplayer.R.string.gsy_player_exit_fullscreen));
            fullBack = backButton(a);
            expanded.addView(fullBack);
        }
        expanded.addView(collapse);
        if (mini) {
            ((ViewGroup) window.getDecorView()).addView(expanded, layout);
        } else {
            fullscreenWindow = new FullscreenWindow(a, this);
            if (standard == null) {
                fullscreenWindow.addView(expanded, new LayoutParams(-1, -1));
            } else {
                expanded.setUseController(false);
                expanded.setShowStatus(false);
                collapse.setVisibility(GONE);
                fullTitle.setVisibility(GONE);
                fullBack.setVisibility(GONE);
                standard.bindSessionWindow(a, fullscreenWindow, expanded);
            }
            ViewGroup content = a.findViewById(Window.ID_ANDROID_CONTENT);
            content.addView(fullscreenWindow, layout);
            ViewCompat.requestApplyInsets(fullscreenWindow);
        }
        PlayerView target = expanded;
        inline.setController(null);
        if (target != expanded) return;
        moveSubtitles();
        applyWindowMute();
        if (expanded != null && active()) expanded.setController(session);
    }

    private static final class MiniDrag implements OnTouchListener {
        private float dx, dy;

        @Override public boolean onTouch(View view, MotionEvent event) {
            if (!(view.getParent() instanceof ViewGroup)) return false;
            ViewGroup root = (ViewGroup) view.getParent();
            LayoutParams p = (LayoutParams) view.getLayoutParams();
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                dx = event.getRawX() - p.leftMargin;
                dy = event.getRawY() - p.topMargin;
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                p.leftMargin = Math.max(0, Math.min(root.getWidth() - view.getWidth(), Math.round(event.getRawX() - dx)));
                p.topMargin = Math.max(0, Math.min(root.getHeight() - view.getHeight(), Math.round(event.getRawY() - dy)));
                view.setLayoutParams(p);
            }
            return true;
        }
    }

    public boolean backFromWindowFull() {
        if (!isIfCurrentIsFullscreen()) return false;
        closeOutput();
        return true;
    }
    public void hideSmallVideo() {
        if (mini) closeOutput();
    }
    private void closeOutput() {
        boolean small = mini;
        // Retire ownership before detaching. An observer can synchronously
        // release this widget or open a new window on foreground loss.
        long source = generation;
        PlayerView previous = expanded;
        FullscreenWindow outgoing = fullscreenWindow;
        fullscreenWindow = null;
        expanded = null;
        mini = false;
        collapse = fullBack = null;
        fullTitle = null;
        if (!small) {
            Activity owner = activity(window.getContext());
            if (standard != null) standard.unbindSessionWindow(owner);
            if (restoreAction && owner.getActionBar() != null) owner.getActionBar().show();
            CommonUtil.showSupportActionBar(owner, restoreSupportAction, restoreStatus);
        }
        window = null;
        styleProgress();
        moveSubtitles();
        previous.setController(null);
        if (renderOutput != null) renderOutput.release(active());
        if (previous.getParent() instanceof ViewGroup) ((ViewGroup) previous.getParent()).removeView(previous);
        if (outgoing != null && outgoing.getParent() instanceof ViewGroup)
            ((ViewGroup) outgoing.getParent()).removeView(outgoing);
        if (source != generation || expanded != null) return;
        applyWindowMute();
        inline.setFitContent(renderOutput == null);
        if (renderOutput == null || active()) inline.setVideoOutput(output);
        if (expanded == null && active()) inline.setController(session);
        if (source == generation && callback != null) {
            if (small) callback.onQuitSmallWidget(url, title, callbackOwner);
            else callback.onQuitFullscreen(url, title, callbackOwner);
        }
    }
    public boolean isIfCurrentIsFullscreen() { return expanded != null && !mini; }
    public SessionWidget getCurrentPlayer() { return this; }
    public SessionWidget getFullWindowPlayer() { return isIfCurrentIsFullscreen() ? this : null; }
    private boolean active() { return session != null && !session.isReleased(); }
    private boolean interrupted() { return hostPaused || adPaused; }
    private static boolean resumable(PlaybackController.State s) {
        return s.index >= 0 && s.error == null && !s.ended && !s.stopped;
    }
    private void pauseForInterruption() {
        if (!active()) return;
        PlaybackController.State s = session.state();
        if (s.requested && resumable(s)) {
            resumeSelection = s.selection;
            session.pause();
        }
    }
    private void resumeIfAllowed() {
        if (interrupted() || resumeSelection < 0) return;
        long interruptedSelection = resumeSelection;
        resumeSelection = -1;
        if (!active()) return;
        PlaybackController.State state = session.state();
        if (state.selection == interruptedSelection && resumable(state)) session.setPlayWhenReady(true);
    }
    public void setHostPaused(boolean pause) {
        if (hostPaused == pause) return;
        hostPaused = pause;
        if (pause) pauseForInterruption(); else resumeIfAllowed();
    }
    public void setAdPaused(boolean pause) {
        if (adPaused == pause || !active()) return;
        adPaused = pause;
        if (!pause) { resumeIfAllowed(); return; }
        // A pre-roll may reserve the first start during a paused prepare. A
        // user pause or a later selection cancels that permission.
        PlaybackController.State state = session.state();
        if (owned && !autoStart && !userPaused && !state.ready && resumable(state))
            resumeSelection = state.selection;
        pauseForInterruption();
    }
    public void onVideoPause() {
        resumeSelection = -1;
        userPaused = true;
        if (active()) session.pause();
    }
    public void onVideoResume() {
        if (!active()) return;
        userPaused = false;
        if (interrupted()) {
            PlaybackController.State state = session.state();
            resumeSelection = resumable(state) ? state.selection : -1;
        }
        else session.play();
    }
    public void onVideoResume(boolean seekToPausedPosition) {
        if (active() && !interrupted() && seekToPausedPosition && session.state().seekable) session.seekTo(session.getCurrentPosition());
        onVideoResume();
    }
    public void seekTo(long position) {
        if (position < 0) return;
        if (session == null) seek = position; else if (active()) session.seekTo(position);
    }
    public long getCurrentPositionWhenPlaying() { return active() ? session.getCurrentPosition() : 0; }
    public long getDuration() { return active() ? session.getDuration() : 0; }
    public boolean isInPlayingState() {
        return active() && state != CURRENT_STATE_NORMAL && state != CURRENT_STATE_AUTO_COMPLETE && state != CURRENT_STATE_ERROR;
    }
    public int getCurrentState() { return state; }
    public String getUrl() { return url; }
    public String getOriginUrl() { return url; }
    public String getVideoTitle() { return title; }
    public void setVideoTitle(String value) {
        title = value == null ? "" : value;
        inlineTitle.setText(title);
        inlineTitle.setVisibility(standard != null || title.isEmpty() ? GONE : VISIBLE);
        if (fullTitle != null) {
            fullTitle.setText(title);
            fullTitle.setVisibility(inlineTitle.getVisibility());
        }
    }
    public void setLooping(boolean value) { loop = value; }
    public boolean isLooping() { return loop; }
    public void setSeekOnStart(long value) { seek = value; }
    public void setStartAfterPrepared(boolean value) { autoStart = value; }
    public void setOverrideExtension(String value) { extension = value; }
    public void setMapHeadData(Map<String,String> value) { headers = value == null ? null : new LinkedHashMap<>(value); }
    public void setSpeed(float value) { if (active()) session.setSpeed(value); speed = value; }
    public float getSpeed() { return active() ? session.state().speed : speed; }
    public void setNeedMute(boolean value) {
        muted = value;
        if (inlineMuted) previousMute = value;
        if (active()) session.setMuted(value || inlineMuted);
    }
    public void setMuteWhenInline(boolean value) {
        muteWhenInline = value;
        applyWindowMute();
    }
    public void setPauseWhenAudioDucked(boolean pause) {
        pauseWhenAudioDucked = pause;
        // Borrowed controllers retain their application's audio policy.
        if (owned && active()) {
            AudioFocusBinding focus = session.capability(AudioFocusBinding.class);
            if (focus != null) focus.setPauseWhenDucked(pause);
        }
    }
    private void applyWindowMute() {
        if (!active()) return;
        boolean apply = muteWhenInline && !isIfCurrentIsFullscreen();
        if (inlineMuted == apply) return;
        if (apply) previousMute = session.state().muted;
        inlineMuted = apply;
        session.setMuted(apply || previousMute);
    }
    public void setPlayTag(String value) { tag = value; }
    public String getPlayTag() { return tag; }
    public void setPlayPosition(int value) { listPosition = value; }
    public int getPlayPosition() { return listPosition; }
    public void setVideoAllCallBack(VideoAllCallBack value) { callback = value; }
    public void setGSYStateUiListener(GSYStateUiListener value) { stateListener = value; }
    public void setGSYVideoProgressListener(GSYVideoProgressListener value) { progress = value; scheduleProgress(); }
    public void setThumbPlay(boolean enabled) {
        thumbPlay = enabled;
        if (thumbnail == null) return;
        thumbnail.setOnClickListener(enabled ? v -> {
            if (v == thumbnail && thumbPlay && configuredUrl != null) startFromHost(true);
        } : null);
        thumbnail.setClickable(enabled);
    }
    public void setThumbImageView(View value) {
        FrameLayout overlay = inline.getOverlayContainer();
        if (thumbnail != null) {
            thumbnail.setOnClickListener(null);
            thumbnail.setClickable(false);
            overlay.removeView(thumbnail);
        }
        thumbnail = value;
        if (value != null) {
            if (value.getParent() instanceof ViewGroup) ((ViewGroup) value.getParent()).removeView(value);
            overlay.addView(value, new LayoutParams(-1,-1));
            value.setVisibility(active() && session.state().firstFrameMs >= 0 ? GONE : VISIBLE);
            setThumbPlay(thumbPlay);
        }
    }
    private boolean retire() {
        long source = ++generation;
        removeCallbacks(tick);
        PlaybackController previous = session;
        boolean closePrevious = owned;
        boolean restoreMute = inlineMuted;
        boolean originalMute = previousMute;
        PlaybackController.Subscription subscription = watch;
        session = null;
        if (compactProgress != null) refreshProgress(false);
        url = configuredUrl;
        watch = null;
        owned = false;
        inlineMuted = userPaused = adPaused = false;
        resumeSelection = -1;
        selection = -1;
        state = CURRENT_STATE_NORMAL;
        prepared = false;
        // Detaching may synchronously deliver state or release callbacks.
        // They must see a retired owner and cannot mutate the new subscription.
        if (subscription != null) subscription.close();
        getPlayerView().setController(null);
        if (source == generation && renderOutput != null) {
            renderOutput.release(false);
            getPlayerView().setVideoOutput(IDLE);
        }
        if (source == generation && subtitles != null) {
            if (previous != null) subtitles.clearEmbeddedText();
            subtitles.clear();
        }
        if (previous != null && !previous.isReleased()) {
            if (closePrevious) previous.close();
            else if (restoreMute) previous.setMuted(originalMute);
        }
        if (source == generation && previous != null && standard != null)
            standard.sessionState(CURRENT_STATE_NORMAL);
        return source == generation;
    }
    public void release() {
        VideoAllCallBack outgoing = session == null ? null : callback;
        String source = url, label = title;
        if (!retire()) return;
        if (expanded != null) closeOutput();
        if (outgoing != null) outgoing.onComplete(source, label, callbackOwner);
    }
}
