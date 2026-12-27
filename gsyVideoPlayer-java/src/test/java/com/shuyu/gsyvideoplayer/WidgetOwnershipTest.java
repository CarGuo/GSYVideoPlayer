package com.shuyu.gsyvideoplayer;

import android.app.Activity;
import android.graphics.Point;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.opengl.GLSurfaceView;
import android.os.Looper;
import android.view.Surface;
import android.view.View;
import android.widget.ProgressBar;

import com.shuyu.gsyvideoplayer.core.AudioFocusBinding;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.render.effect.NoEffect;
import com.shuyu.gsyvideoplayer.render.glrender.GSYVideoGLViewSimpleRender;
import com.shuyu.gsyvideoplayer.render.view.GSYTextureView;
import com.shuyu.gsyvideoplayer.render.view.GSYVideoGLView;
import com.shuyu.gsyvideoplayer.render.view.listener.IGSYSurfaceListener;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleView;
import com.shuyu.gsyvideoplayer.ui.PlayerView;
import com.shuyu.gsyvideoplayer.ui.VideoOutput;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowGLSurfaceView;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

/** 17.0.0. Ownership of independent widgets, requests and temporary presentation policies. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class WidgetOwnershipTest {
    private static final String FIRST = "https://first.invalid/private";
    private static final String SECOND = "https://second.invalid/movie";
    private final List<ManagerSessionTest.Decoder> engines = new ArrayList<>();
    private StandardGSYVideoPlayer player;
    private Activity activity;
    private ActivityController<Activity> screen;
    private boolean wasPaused;

    @Before public void setUp() {
        wasPaused = ShadowChoreographer.isPaused();
        ShadowChoreographer.setPaused(false);
        GSYVideoManager.changeManager(null);
        screen = Robolectric.buildActivity(Activity.class).create();
        activity = screen.get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        player = new StandardGSYVideoPlayer(activity);
        activity.setContentView(player);
        screen.start().resume().visible().windowFocusChanged(true);
        ShadowChoreographer.setPaused(true);
        player.setEngineFactory(context -> {
            ManagerSessionTest.Decoder engine = new ManagerSessionTest.Decoder();
            engines.add(engine);
            return engine;
        });
    }

    @After public void tearDown() {
        try {
            player.release();
            GSYVideoManager.releaseAllVideos();
            GSYVideoManager.changeManager(null);
            screen.pause().stop().destroy();
        } finally {
            ShadowChoreographer.setPaused(wasPaused);
        }
        for (ManagerSessionTest.Decoder engine : engines) assertEquals(1, engine.releases);
    }

    private PlaybackController start() {
        assertTrue(player.setUp(FIRST, false, "first"));
        player.startPlayLogic();
        engines.get(0).prepared();
        return player.getController();
    }

    private void showWindow() {
        ShadowChoreographer.setPaused(false);
        // API 33 Robolectric attaches the window but omits the framework's visibility callback.
        Object root = org.robolectric.util.ReflectionHelpers.callInstanceMethod(player, "getViewRootImpl");
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(root, "handleAppVisibility",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, true));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32));
        assertTrue(player.getPlayerView().isAttachedToWindow());
        assertTrue(player.getPlayerView().isShown());
    }

    @Test public void compactProgressTracksPlaybackWithoutAppCallbackAndFollowsWindow() {
        showWindow();
        ColorDrawable track = new ColorDrawable(0xffff0000);
        player.setBottomProgressBarDrawable(track);
        PlaybackController controller = start();
        controller.seekTo(12000);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(325));
        PlayerView inline = player.getPlayerView();
        ProgressBar bar = inline.findViewById(R.id.bottom_progressbar);
        assertSame(track, bar.getProgressDrawable());
        assertSame(bar, track.getCallback());
        assertEquals(40, bar.getProgress());
        player.startWindowFullscreen(activity, false, false);
        assertNull(inline.findViewById(R.id.bottom_progressbar));
        assertSame(bar, player.getPlayerView().findViewById(R.id.bottom_progressbar));
        controller.seekTo(18000);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(325));
        assertEquals(60, bar.getProgress());
        assertTrue(player.backFromWindowFull());
        assertSame(bar, inline.findViewById(R.id.bottom_progressbar));
        player.setBottomProgressBarDrawable(null);
        assertNull(bar.getParent());
    }

    @Test public void defaultRenderProxyFollowsDecoderSurfaceAndDropsRetiredWindowCallbacks() {
        showWindow();
        PlaybackController controller = start();
        GSYTextureView texture = (GSYTextureView) player.getRenderProxy().getShowView();
        IGSYSurfaceListener old = texture.getIGSYSurfaceListener();
        SurfaceTexture producer = new SurfaceTexture(0);
        Surface late = new Surface(producer), next = new Surface(producer);
        try {
            old.onSurfaceAvailable(late);
            assertSame(late, engines.get(0).output);
            player.startWindowFullscreen(activity, false, false);
            GSYTextureView fullscreen = (GSYTextureView) player.getRenderProxy().getShowView();
            assertNotSame(texture, fullscreen);
            assertNull(texture.getIGSYSurfaceListener());
            assertNull(engines.get(0).output);
            fullscreen.getIGSYSurfaceListener().onSurfaceAvailable(next);
            old.onSurfaceAvailable(late);
            old.onSurfaceDestroyed(late);
            assertSame(next, engines.get(0).output);
            assertTrue(player.backFromWindowFull());
            assertNull(engines.get(0).output);
            assertNull(fullscreen.getIGSYSurfaceListener());
            assertSame(controller, player.getController());
            assertEquals(1, engines.get(0).selections);
            player.setVideoOutput(VideoOutput.DIRECT);
            player.setEffectFilter(view -> new NoEffect().getShader(view));
            assertNull(player.getRenderProxy());
            assertEquals(1, engines.get(0).selections);
        } finally {
            late.release();
            next.release();
            producer.release();
        }
    }

    // Robolectric has no EGL context. Exercise the real renderer configuration, output
    // ownership and GL queue ordering without creating an Android graphics thread.
    @Implements(GLSurfaceView.class)
    public static class GlQueue extends ShadowGLSurfaceView {
        @Implementation protected void setRenderer(GLSurfaceView.Renderer renderer) {}
        @Implementation protected void setRenderMode(int mode) {}
        @Implementation protected void requestRender() {}
        @Implementation protected void queueEvent(Runnable work) { work.run(); }
        @Implementation protected void onDetachedFromWindow() {}
    }

    @Test @Config(shadows = GlQueue.class)
    public void shaderMatrixAndRendererTransferWithoutReplacingTheController() {
        showWindow();
        GSYVideoGLViewSimpleRender renderer = new GSYVideoGLViewSimpleRender();
        GSYVideoGLView.ShaderInterface first = view -> new NoEffect().getShader(view);
        GSYVideoGLView.ShaderInterface next = view -> first.getShader(view);
        player.setEffectFilter(first);
        player.setCustomGLRenderer(renderer);
        PlaybackController controller = start();
        GSYVideoGLView inline = (GSYVideoGLView) player.getRenderProxy().getShowView();
        assertSame(first, inline.getEffect());
        assertSame(renderer, inline.getRenderer());
        assertTrue(renderer.ownsView(inline));
        float[] matrix = new float[16];
        matrix[0] = matrix[5] = matrix[10] = matrix[15] = 1;
        matrix[12] = .25f;
        player.setMatrixGL(matrix);
        matrix[12] = .5f;
        player.setGLRenderMode(GSYVideoGLView.MODE_RENDER_SIZE);
        player.setEffectFilter(next);
        assertSame(inline, player.getRenderProxy().getShowView());
        assertSame(next, inline.getEffect());
        assertEquals(.25f, inline.getMVPMatrix()[12], 0f);
        player.startWindowFullscreen(activity, false, false);
        GSYVideoGLView expanded = (GSYVideoGLView) player.getRenderProxy().getShowView();
        assertNotSame(inline, expanded);
        assertFalse(renderer.ownsView(inline));
        assertTrue(renderer.ownsView(expanded));
        assertSame(renderer, expanded.getRenderer());
        assertSame(next, expanded.getEffect());
        assertEquals(GSYVideoGLView.MODE_RENDER_SIZE, expanded.getMode());
        assertEquals(.25f, expanded.getMVPMatrix()[12], 0f);
        player.backFromWindowFull();
        GSYVideoGLView restored = (GSYVideoGLView) player.getRenderProxy().getShowView();
        assertTrue(renderer.ownsView(restored));
        assertSame(controller, player.getController());
        assertEquals(1, engines.get(0).selections);
        player.release();
        assertFalse(renderer.ownsView(restored));
        assertNull(player.getRenderProxy());
    }

    @Test public void ownedFocusFollowsWidgetPolicyButBorrowedControllersKeepTheirOwn() {
        showWindow();
        AudioManager audio = (AudioManager) activity.getApplicationContext().getSystemService(Activity.AUDIO_SERVICE);
        player.setPauseWhenAudioDucked(true);
        PlaybackController session = start();
        session.setForeground(true);
        AudioFocusBinding owner = session.capability(AudioFocusBinding.class);
        assertNotNull(owner);
        AudioManager.OnAudioFocusChangeListener grant = Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
        grant.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(session.state().focused);
        assertTrue(session.state().requested);
        player.setPauseWhenAudioDucked(false);
        assertTrue(session.state().focused);
        assertEquals(.2f, engines.get(0).gain, .0001f);
        assertSame(owner, session.capability(AudioFocusBinding.class));
        assertSame(grant, Shadows.shadowOf(audio).getLastAudioFocusRequest().listener);
        grant.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1f, engines.get(0).gain, .0001f);
        // Foreground focus callbacks are asynchronous. Finish preparation
        // before draining the main queue so the loading animation can stop.
        ManagerSessionTest.Decoder borrowed = new ManagerSessionTest.Decoder();
        borrowed.synchronous = true;
        try (PlaybackController external = new PlaybackController(borrowed)) {
            AudioFocusBinding externalFocus = new AudioFocusBinding(activity, external);
            player.setController(external);
            external.setForeground(true);
            external.setMediaItem(new PlaybackItem("second", SECOND));
            player.setPauseWhenAudioDucked(false);
            AudioManager.OnAudioFocusChangeListener other = Shadows.shadowOf(audio).getLastAudioFocusRequest().listener;
            assertNotSame(grant, other);
            assertSame(externalFocus, external.capability(AudioFocusBinding.class));
            other.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(external.state().focused);
        }
    }

    @Test public void observingAnotherOriginCannotRetargetTheHostsRequest() {
        File directory = new File(activity.getCacheDir(), "first-account");
        assertTrue(player.setUp(FIRST, true, directory, Collections.singletonMap("X-Account", "first"), "first"));
        player.startPlayLogic();
        try (PlaybackController external = new PlaybackController(new ManagerSessionTest.Decoder())) {
            external.setMediaItem(new PlaybackItem("second", SECOND));
            player.setController(external);
            assertEquals(1, engines.get(0).releases);
            player.setController(null);
            assertFalse(external.isReleased());
            player.startPlayLogic();
            PlaybackItem resumed = engines.get(1).item;
            assertEquals(FIRST, resumed.url);
            assertEquals("first", resumed.headers.get("X-Account"));
            assertEquals(directory, resumed.cacheDir);
        }
    }

    @Test public void adAndHostPausesAreIndependentAndNeverUndoUserPause() {
        PlaybackController session = start();
        assertTrue(session.state().requested);
        player.pauseForAd();
        assertFalse(session.state().requested);
        player.onHostPause();
        player.resumeAfterAd();
        assertFalse(session.state().requested);
        player.onHostResume();
        assertTrue(session.state().requested);
        player.pauseForAd();
        player.onVideoPause();
        player.resumeAfterAd();
        assertFalse(session.state().requested);
        player.pauseForAd();
        player.resumeAfterAd();
        assertFalse(session.state().requested);
        assertEquals(1, session.state().selection);
    }

    @Test public void terminalStateIsNeverRetriedByHostOrAdReturn() {
        PlaybackController session = start();
        ManagerSessionTest.Decoder engine = engines.get(0);
        Throwable failure = new IllegalStateException("decoder unavailable");
        engine.callback.onError(engine.item, failure, false);
        player.onHostPause();
        player.onHostResume();
        player.pauseForAd();
        player.resumeAfterAd();
        assertSame(failure, session.state().error);
        assertEquals(1, engine.selections);
        player.onVideoResume(false);
        assertEquals(2, engine.selections);
        assertNull(session.state().error);
    }

    @Test public void preRollCanReserveFirstStartButUserPauseAlwaysWins() {
        player.setStartAfterPrepared(false);
        for (int i = 0; i < 2; i++) {
            assertTrue(player.setUp(FIRST, false, "first"));
            player.startPlayLogic();
            PlaybackController session = player.getController();
            assertFalse(session.state().requested);
            player.pauseForAd();
            engines.get(i).prepared();
            assertFalse(session.state().requested);
            if (i == 1) player.onVideoPause();
            player.resumeAfterAd();
            assertEquals(i == 0, session.state().requested);
        }
    }

    @Test public void resumePermissionBelongsOnlyToTheSelectionPausedByThisHost() {
        try (PlaybackController session = new PlaybackController(new ManagerSessionTest.Decoder())) {
            session.setMediaItem(new PlaybackItem("first", FIRST));
            player.onHostPause();
            player.setController(session);
            assertFalse(session.state().requested);
            player.onHostResume();
            assertTrue(session.state().requested);
            player.onHostPause();
            session.setMediaItem(new PlaybackItem("second", SECOND));
            player.onHostResume();
            assertFalse(session.state().requested);
        }
    }

    @Test public void inlineMutingDoesNotOverwriteUserPreferenceOrAnotherSession() {
        player.setMuteWhenInline(true);
        PlaybackController session = start();
        assertTrue(session.state().muted);
        assertFalse(GSYVideoManager.instance().isMutePreferred());
        player.startWindowFullscreen(activity, false, false);
        assertFalse(session.state().muted);
        assertTrue(player.backFromWindowFull());
        assertTrue(session.state().muted);
        player.setNeedMute(true);
        player.startWindowFullscreen(activity, false, false);
        assertTrue(session.state().muted);
        assertEquals(1, session.state().selection);
    }

    @Test public void returningABorrowedControllerRestoresOnlyTemporaryMute() {
        try (PlaybackController session = new PlaybackController(new ManagerSessionTest.Decoder())) {
            session.setMediaItem(new PlaybackItem("second", SECOND));
            player.setMuteWhenInline(true);
            player.setController(session);
            assertTrue(session.state().muted);
            player.setController(null);
            assertFalse(session.isReleased());
            assertFalse(session.state().muted);
        }
    }

    @Test public void smallOutputMovesTheSameControllerAndCaptionsWithoutStealingGlobalPlayer() {
        ManagerSessionTest.ViewEvents global = new ManagerSessionTest.ViewEvents();
        GSYVideoManager.instance().setListener(global);
        List<String> windows = new ArrayList<>();
        player.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onEnterSmallWidget(String url, Object... args) { windows.add("small"); }
            @Override public void onQuitSmallWidget(String url, Object... args) { windows.add("inline"); }
        });
        PlaybackController session = start();
        PlayerView inline = player.getPlayerView();
        player.setSubtitleTextFromPlayer("video caption");
        View caption = inline.getOverlayContainer().getChildAt(0);
        assertTrue(caption instanceof GSYSubtitleView);
        assertEquals("video caption", ((GSYSubtitleView) caption).getText().toString());
        assertSame(player, player.showSmallVideo(new Point(300, 180), false, false));
        PlayerView small = player.getPlayerView();
        assertNotSame(inline, small);
        assertNull(inline.getController());
        assertSame(session, small.getController());
        assertSame(small.getOverlayContainer(), caption.getParent());
        assertSame(global, GSYVideoManager.instance().listener());
        assertSame(player, player.getSmallWindowPlayer());
        assertNull(player.getFullWindowPlayer());
        assertFalse(player.isIfCurrentIsFullscreen());
        assertFalse(player.backFromWindowFull());
        assertEquals("first", player.getTitleTextView().getText().toString());
        player.hideSmallVideo();
        assertNull(player.getSmallWindowPlayer());
        assertNull(small.getParent());
        assertSame(session, inline.getController());
        assertSame(inline.getOverlayContainer(), caption.getParent());
        assertSame(global, GSYVideoManager.instance().listener());
        assertEquals(Arrays.asList("small", "inline"), windows);
        assertEquals(1, engines.get(0).selections);
    }

    @Test public void releaseRemovesDetachedOutputWithoutClosingBorrowedSession() {
        try (PlaybackController session = new PlaybackController(new ManagerSessionTest.Decoder())) {
            session.setMediaItem(new PlaybackItem("second", SECOND));
            player.setController(session);
            player.showSmallVideo(new Point(300, 180), true, true);
            PlayerView small = player.getPlayerView();
            player.release();
            assertNull(small.getParent());
            assertNull(small.getController());
            assertFalse(session.isReleased());
        }
    }

    @Test public void backListenerAndDetachRespectBorrowedOutputOwnership() {
        try (PlaybackController session = new PlaybackController(new ManagerSessionTest.Decoder())) {
            session.setMediaItem(new PlaybackItem("second", SECOND));
            player.setController(session);
            List<View> calls = new ArrayList<>();
            player.setBackFromFullScreenListener(calls::add);
            player.startWindowFullscreen(activity, false, false);
            PlayerView window = player.getPlayerView();
            assertTrue(player.getBackButton().performClick());
            assertEquals(Collections.singletonList(player.getBackButton()), calls);
            assertTrue(player.isIfCurrentIsFullscreen());
            player.setController(null);
            assertNull(window.getParent());
            assertNull(window.getController());
            assertFalse(player.isIfCurrentIsFullscreen());
            assertFalse(session.isReleased());
        }
    }

    @Test public void idleClickCallbackCanReplaceTheSourceWithoutStartingIt() {
        WidgetSessionTest.connect(activity, android.net.ConnectivityManager.TYPE_WIFI);
        player.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onClickStartIcon(String url, Object... args) {
                assertTrue(player.setUp(SECOND, false, "next"));
            }
        });
        assertTrue(player.setUp(FIRST, false, "first"));
        assertTrue(player.getStartButton().performClick());
        assertTrue(engines.isEmpty());
        player.startPlayLogic();
        assertEquals(SECOND, engines.get(0).item.url);
    }

    @Test public void widgetFactoryFailureIsDeliveredOnceAndUserMayRetry() {
        IllegalStateException failure = new IllegalStateException("factory unavailable");
        List<Object> errors = new ArrayList<>();
        player.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPlayError(String url, Object... args) { errors.add(args[2]); }
        });
        player.setEngineFactory(context -> { throw failure; });
        assertTrue(player.setUp(FIRST, false, "first"));
        player.startPlayLogic();
        assertEquals(StandardGSYVideoPlayer.CURRENT_STATE_ERROR, player.getCurrentState());
        assertEquals(Collections.singletonList(failure), errors);
        assertNull(player.getController());
        player.setEngineFactory(context -> {
            ManagerSessionTest.Decoder engine = new ManagerSessionTest.Decoder();
            engines.add(engine);
            return engine;
        });
        player.startPlayLogic();
        assertEquals(FIRST, engines.get(0).item.url);
    }

    @Test public void sharedWidgetAcceptsSynchronousReadyBeforePrepareReturns() {
        player.release();
        player = new StandardGSYVideoPlayer(activity);
        activity.setContentView(player);
        List<String> events = new ArrayList<>();
        player.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... args) { events.add(url); }
        });
        GSYVideoManager.instance().setEngineFactory(context -> {
            ManagerSessionTest.Decoder engine = new ManagerSessionTest.Decoder();
            engine.synchronous = true;
            engines.add(engine);
            return engine;
        });
        player.setStartAfterPrepared(false);
        assertTrue(player.setUp(FIRST, false, "first"));
        player.startPlayLogic();
        assertEquals(Collections.singletonList(FIRST), events);
        assertEquals(StandardGSYVideoPlayer.CURRENT_STATE_PAUSE, player.getCurrentState());
        assertFalse(player.getController().state().requested);
    }
}
