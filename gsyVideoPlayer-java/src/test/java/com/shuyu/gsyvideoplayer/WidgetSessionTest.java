package com.shuyu.gsyvideoplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowNetworkInfo;
import com.shuyu.gsyvideoplayer.model.GSYVideoModel;
import com.shuyu.gsyvideoplayer.video.GSYSampleADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.GSYSampleADVideoPlayer.GSYADVideoModel;
import android.graphics.SurfaceTexture;
import android.graphics.Insets;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.SeekBar;

import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.ui.VideoOutput;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.io.File;
import java.util.concurrent.TimeUnit;

/** 17.0.0. Exercise actual public View calls on both the standard and explicit-factory paths. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class WidgetSessionTest {
    private static final String URL = "https://video.example.org/movie";
    private Activity activity;
    private StandardGSYVideoPlayer host;
    private boolean wasFrameClockPaused;
    private final List<ManagerSessionTest.Decoder> players = new ArrayList<>();

    // 17.0.0. A tap on cellular now waits for consent. Give tests that exercise
    // immediate playback a real Wi-Fi route and cover mobile separately below.
    static void connect(Activity activity, int type) {
        ConnectivityManager connectivity = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
        shadowOf(connectivity).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, type, 0, true, true));
    }

    @Before public void open() {
        // 17.0.0. ENDownloadView loops until the decoder is ready. Bound virtual
        // vsyncs while testing the pending state of the standard player.
        wasFrameClockPaused = ShadowChoreographer.isPaused();
        ShadowChoreographer.setPaused(true);
        GSYVideoManager.changeManager(null);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        host = new StandardGSYVideoPlayer(activity);
        activity.setContentView(host);
        connect(activity, ConnectivityManager.TYPE_WIFI);
    }

    @After public void close() {
        try {
            host.release();
            GSYVideoManager.releaseAllVideos();
            GSYVideoManager.changeManager(null);
            activity.finish();
        } finally {
            ShadowChoreographer.setPaused(wasFrameClockPaused);
        }
    }

    private ManagerSessionTest.Decoder engine() {
        ManagerSessionTest.Decoder decoder = new ManagerSessionTest.Decoder();
        players.add(decoder);
        return decoder;
    }

    @Test public void readingPlayerViewDoesNotReplaceAStandardLayoutOrSelectAnotherEngine() {
        GSYVideoManager manager = GSYVideoManager.instance();
        manager.setEngineFactory(context -> engine());
        int count = host.getChildCount();
        View first = host.getChildAt(0);
        int visibility = first.getVisibility();
        assertNull(host.getPlayerView());
        host.setVideoOutput(VideoOutput.DIRECT);
        assertNull(host.getPlayerView());
        assertEquals(count, host.getChildCount());
        assertSame(first, host.getChildAt(0));
        assertEquals(visibility, first.getVisibility());
        assertTrue(host.setUp(URL, false, "plain"));
        host.startPlayLogic();
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
        assertSame(host, manager.listener());
        assertEquals(1, players.size());
        assertNotNull(manager.getController());
        assertSame(manager.getController(), host.getController());
        assertNull(host.getPlayerView());
        assertSame(manager.getController(), host.getController());
        players.get(0).prepared();
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
        assertSame(manager.getController(), host.getController());
        assertEquals(1, players.size());
        assertTrue(host.getController().state().ready);
    }

    @Test public void managerFirstFrameAndTouchSeekStayBoundToTheSameSelection() {
        List<Integer> info = new ArrayList<>();
        host = new StandardGSYVideoPlayer(activity) {
            @Override public void onInfo(int what, int extra) {
                super.onInfo(what, extra);
                info.add(what);
            }
        };
        activity.setContentView(host);
        GSYVideoManager.instance().setEngineFactory(context -> engine());
        assertTrue(host.setUp(URL, false, "first"));
        host.startPlayLogic();
        ManagerSessionTest.Decoder decoder = players.get(0);
        decoder.prepared();
        decoder.callback.onFirstFrame(decoder.item);
        decoder.callback.onFirstFrame(decoder.item);
        assertEquals(Collections.singletonList(android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START), info);
        SeekBar bar = host.findViewById(R.id.progress);
        host.onStartTrackingTouch(bar);
        bar.setProgress(40);
        host.onStopTrackingTouch(bar);
        assertEquals(12000L, decoder.position);
        decoder.callback.onSeekComplete(decoder.item);
        host.onStartTrackingTouch(bar);
        bar.setProgress(70);
        MotionEvent cancel = MotionEvent.obtain(0, 1, MotionEvent.ACTION_CANCEL, 1f, 1f, 0);
        try { host.onTouch(bar, cancel); } finally { cancel.recycle(); }
        host.onStopTrackingTouch(bar);
        assertEquals(12000L, decoder.position);
        assertEquals(1, decoder.selections);
    }

    @Test public void managerAudioFocusGainResumesAnInterruptionButNeverAManualPause() {
        GSYVideoManager.instance().setEngineFactory(context -> engine());
        assertTrue(host.setUp(URL, false, "movie"));
        host.startPlayLogic();
        ManagerSessionTest.Decoder decoder = players.get(0);
        // Robolectric does not create a hardware texture when attaching the test Activity.
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface output = new Surface(texture);
        try {
            GSYVideoManager.instance().setDisplay(output);
            assertSame(output, decoder.output);
            decoder.prepared();
            assertTrue(decoder.play);
            host.onAudioFocusLossTransient();
            assertFalse(decoder.play);
            host.onAudioFocusGain();
            assertTrue(decoder.play);
            host.onAudioFocusLossTransient();
            host.onVideoPause();
            host.onAudioFocusGain();
            assertFalse(decoder.play);
            assertFalse(host.getController().state().requested);
            assertEquals(1, decoder.selections);
        } finally {
            GSYVideoManager.instance().releaseSurface(output);
            output.release();
            texture.release();
        }
    }

    @Test public void publicButtonsBelongToTheCurrentPlayerAndCanStartAnIdleSource() {
        host.setEngineFactory(context -> engine());
        assertTrue(host.setUp(URL, false, "Inline title"));
        View play = host.getStartButton();
        View back = host.getBackButton();
        assertNotNull(play);
        assertTrue(play.isEnabled());
        assertTrue(play.performClick());
        players.get(0).prepared();
        assertEquals(1, players.size());
        assertEquals("Inline title", host.getTitleTextView().getText().toString());
        host.startWindowFullscreen(activity, false, false);
        assertNotSame(play, host.getStartButton());
        assertNotSame(back, host.getBackButton());
        assertTrue(host.getStartButton().performClick());
        assertFalse(host.getController().state().requested);
        assertTrue(host.getBackButton().performClick());
        assertSame(play, host.getStartButton());
        assertSame(back, host.getBackButton());
        assertEquals(1, players.size());
    }

    @Test public void sameUrlNewAccountReplacesHeadersAndRetiresThePreviousCallback() {
        host.setEngineFactory(context -> engine());
        List<Object> receivers = new ArrayList<>();
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... args) { receivers.add(args[1]); }
        });
        assertTrue(host.setUp(URL, false, null, Collections.singletonMap("X-Fixture", "A"), "first"));
        host.startPlayLogic();
        PlaybackController first = host.getController();
        assertEquals("A", players.get(0).item.headers.get("X-Fixture"));
        assertTrue(host.setUp(URL, false, null, Collections.singletonMap("X-Fixture", "B"), "second"));
        assertTrue(first.isReleased());
        host.startPlayLogic();
        assertEquals("B", players.get(1).item.headers.get("X-Fixture"));
        players.get(0).late();
        assertTrue(receivers.isEmpty());
        players.get(1).prepared();
        assertEquals(Collections.singletonList(host), receivers);
        assertEquals(1, players.get(0).releases);
    }

    @Test public void externalSessionSurvivesOutputHandoffAndExposesItsOwnMetrics() {
        PlaybackController session = new PlaybackController(engine());
        session.install(PlaybackMetrics.class, new PlaybackMetrics() {
            @Override public int getBufferedPercentage() { return 52; }
            @Override public long getNetSpeed() { return 123456; }
            @Override public int getVideoSarNum() { return 4; }
            @Override public int getVideoSarDen() { return 3; }
            @Override public boolean isCacheFile() { return true; }
        }, () -> {});
        try {
            host.setController(session);
            assertSame(session, host.getPlayerView().getController());
            assertEquals(123456, host.getNetSpeed());
            assertEquals(52, host.getBuffterPoint());
            assertEquals(4, host.getVideoSarNum());
            assertEquals(3, host.getVideoSarDen());
            host.setSpeed(1.5f);
            assertEquals(1.5f, session.state().speed, 0f);
            host.setController(null);
            assertFalse(session.isReleased());
            StandardGSYVideoPlayer next = new StandardGSYVideoPlayer(activity);
            next.setController(session);
            host.release();
            assertSame(session, next.getController());
            assertEquals(0, players.get(0).releases);
            next.release();
            assertFalse(session.isReleased());
        } finally { session.close(); }
        assertEquals(1, players.get(0).releases);
    }

    @Test public void pauseAndWindowMovesUseOneSelectionAndNeverDuplicatePrepared() {
        host.setEngineFactory(context -> engine());
        List<String> events = new ArrayList<>();
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... args) { events.add("ready"); }
            @Override public void onEnterFullscreen(String url, Object... args) { events.add("full"); }
            @Override public void onQuitFullscreen(String url, Object... args) { events.add("inline"); }
        });
        assertTrue(host.setUp(URL, false, "movie"));
        host.startPlayLogic();
        PlaybackController session = host.getController();
        players.get(0).prepared();
        long id = session.state().sessionId;
        host.onHostPause();
        host.onVideoPause();
        host.onHostResume();
        assertFalse(session.state().requested);
        host.startWindowFullscreen(activity, false, false);
        assertSame(host, host.getFullWindowPlayer());
        assertSame(session, host.getPlayerView().getController());
        assertTrue(host.backFromWindowFull());
        assertSame(session, host.getPlayerView().getController());
        assertEquals(id, session.state().sessionId);
        assertFalse(session.state().requested);
        assertEquals(java.util.Arrays.asList("ready", "full", "inline"), events);
    }

    @Test public void lazyBuilderConfiguresThumbnailAndUsesSeekExactlyOnce() {
        host.setEngineFactory(context -> engine());
        ImageView thumb = new ImageView(activity);
        new GSYVideoOptionBuilder().setUrl(URL).setSetUpLazy(true).setThumbPlay(true).setThumbImageView(thumb)
                .setOverrideExtension("m3u8").setSeekOnStart(4200).setSpeed(1.5f)
                .setStartAfterPrepared(false).build(host);
        assertTrue(players.isEmpty());
        assertTrue(thumb.performClick());
        assertEquals(URL, players.get(0).item.url);
        assertEquals("m3u8", players.get(0).item.overrideExtension);
        assertEquals(1.5f, players.get(0).rate, 0f);
        assertEquals(4200L, players.get(0).position);
        assertFalse(host.getController().state().requested);
        assertTrue(host.setUp(URL, false, "again"));
        host.startPlayLogic();
        assertEquals(0, players.get(1).position);
    }

    @Test public void standardSessionPreservesNetworkConsentAcrossRebinding() {
        connect(activity, ConnectivityManager.TYPE_MOBILE);
        host.setEngineFactory(context -> {
            ManagerSessionTest.Decoder decoder = engine();
            decoder.synchronous = true;
            return decoder;
        });
        assertTrue(host.setUp(URL, false, "first"));
        host.getStartButton().performClick();
        AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(first.isShowing());
        assertTrue(players.isEmpty());
        assertTrue(host.setUp(URL + "2", false, "replacement"));
        first.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
        assertTrue(players.isEmpty());
        host.getStartButton().performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
        assertTrue(players.isEmpty());
        host.getStartButton().performClick();
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
        assertEquals(1, players.size());
        assertEquals(URL + "2", players.get(0).item.url);
    }

    @Test public void firstCellularTapChecksTheConfiguredCacheBeforeCreatingASession() {
        connect(activity, ConnectivityManager.TYPE_MOBILE);
        File directory = activity.getCacheDir();
        List<String> probes = new ArrayList<>();
        GSYVideoBaseManager manager = new GSYVideoBaseManager() {
            @Override public void probeCacheAsync(Context app, File path, String url, Map<String, String> headers) {
                assertEquals(URL, url);
                assertEquals(directory, path);
                probes.add(headers.get("X-Viewer"));
            }
            @Override public boolean cachePreview(Context app, File path, String url, Map<String, String> headers) {
                return directory.equals(path) && URL.equals(url) && "first".equals(headers.get("X-Viewer"));
            }
        };
        manager.init();
        manager.initContext(activity.getApplicationContext());
        host = new StandardGSYVideoPlayer(activity) {
            @Override public GSYVideoBaseManager getGSYVideoManager() { return manager; }
        };
        activity.setContentView(host);
        host.setEngineFactory(context -> engine());
        assertTrue(host.setUp(URL, true, directory, Collections.singletonMap("X-Viewer", "first"), "cached"));
        assertEquals(Collections.singletonList("first"), probes);
        assertNull(host.getController());
        host.getStartButton().performClick();
        assertEquals(1, players.size());
        assertTrue(host.setUp(URL, true, directory, Collections.singletonMap("X-Viewer", "other"), "uncached"));
        assertEquals(java.util.Arrays.asList("first", "other"), probes);
        host.getStartButton().performClick();
        assertEquals(1, players.size());
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        ShadowAlertDialog.getLatestAlertDialog().dismiss();
    }

    @Test public void edgeToEdgeWindowKeepsControlsInsideNavigationBarsAcrossRotation() {
        host.setEngineFactory(context -> engine());
        host.startWindowFullscreen(activity, false, false);
        View window = activity.findViewById(GSYVideoManager.FULLSCREEN_ID);
        View bottom = window.findViewById(R.id.layout_bottom);
        for (Insets safe : new Insets[]{Insets.of(0, 0, 0, 84), Insets.of(0, 0, 60, 0), Insets.NONE}) {
            window.dispatchApplyWindowInsets(new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), safe).build());
            window.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY));
            window.layout(0, 0, 800, 600);
            assertEquals(600 - safe.bottom, bottom.getBottom());
            assertEquals(800 - safe.right, bottom.getRight());
        }
    }

    public static class BackActivity extends Activity {
        int backs;
        @Override public void onBackPressed() { backs++; }
    }

    @Test public void inlineBackDelegatesToHostWhileFullscreenBackOnlyClosesWindow() {
        BackActivity screen = Robolectric.buildActivity(BackActivity.class).setup().get();
        screen.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        StandardGSYVideoPlayer player = new StandardGSYVideoPlayer(screen);
        try {
            screen.setContentView(player);
            player.setEngineFactory(context -> engine());
            player.startWindowFullscreen(screen, false, false);
            player.getBackButton().performClick();
            assertFalse(player.isIfCurrentIsFullscreen());
            assertEquals(0, screen.backs);
            player.getBackButton().performClick();
            assertEquals(1, screen.backs);
        } finally {
            player.release();
            screen.finish();
        }
    }

    @Test public void windowKeepsStandardControlsAndActivityBackLeavesDecoderAlive() {
        host.setEngineFactory(context -> engine());
        host.setNeedLockFull(true);
        host.setLockLand(true);
        int original = activity.getRequestedOrientation();
        assertTrue(host.setUp(URL, false, "movie"));
        host.startPlayLogic();
        players.get(0).prepared();
        PlaybackController session = host.getController();
        assertSame(host.findViewById(R.id.start), host.getStartButton());
        assertTrue(host.getFullscreenButton().performClick());
        assertTrue(GSYVideoManager.isFullState(activity));
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activity.getRequestedOrientation());
        View window = activity.findViewById(GSYVideoManager.FULLSCREEN_ID);
        assertSame(window.findViewById(R.id.start), host.getStartButton());
        View lock = window.findViewById(R.id.lock_screen);
        assertEquals(View.VISIBLE, lock.getVisibility());
        SeekBar seek = window.findViewById(R.id.progress);
        lock.performClick();
        host.onStartTrackingTouch(seek);
        seek.setProgress(50);
        host.onStopTrackingTouch(seek);
        assertEquals(0, players.get(0).position);
        lock.performClick();
        host.onStartTrackingTouch(seek);
        seek.setProgress(50);
        host.onStopTrackingTouch(seek);
        assertEquals(15000, players.get(0).position);
        assertTrue(GSYVideoManager.backFromWindowFull(activity));
        assertFalse(GSYVideoManager.isFullState(activity));
        assertFalse(GSYVideoManager.backFromWindowFull(activity));
        assertEquals(original, activity.getRequestedOrientation());
        assertSame(session, host.getController());
        assertFalse(session.isReleased());
    }

    @Test public void legacyAdSubclassCanCustomizeSkipAfterSuperInitAndSkipOnlyOnce() {
        // 17.0.0. A v15/16 subclass can still customize the already-bound controls
        // during construction even though the new host also supports rebinding.
        GSYSampleADVideoPlayer custom = new GSYSampleADVideoPlayer(activity) {
            @Override protected void init(Context context) {
                super.init(context);
                mJumpAd.setContentDescription("Skip opening ad");
            }
        };
        host = custom;
        activity.setContentView(host);
        host.setEngineFactory(context -> engine());
        assertTrue(custom.setUp(java.util.Arrays.asList(
            new GSYADVideoModel(URL, "ad", GSYADVideoModel.TYPE_AD, false),
            new GSYVideoModel(URL + "2", "movie")), false, 0));
        host.startPlayLogic();
        ManagerSessionTest.Decoder ad = players.get(0);
        ad.prepared();
        View skip = host.findViewById(R.id.jump_ad);
        assertEquals("Skip opening ad", skip.getContentDescription());
        assertEquals(View.VISIBLE, skip.getVisibility());
        assertTrue(skip.performClick());
        assertEquals(2, players.size());
        assertEquals(URL + "2", players.get(1).item.url);
        players.get(1).prepared();
        ad.callback.onEnded(ad.item);
        assertEquals(2, players.size());
        assertEquals(View.GONE, host.findViewById(R.id.jump_ad).getVisibility());
    }

    @Test public void adCompletionAdvancesTheRealListAndKeepsTheWindow() {
        host = new GSYSampleADVideoPlayer(activity);
        activity.setContentView(host);
        host.setEngineFactory(context -> engine());
        List<GSYVideoModel> rows = java.util.Arrays.asList(
            new GSYADVideoModel(URL, "ad", GSYADVideoModel.TYPE_AD, false),
            new GSYVideoModel(URL + "2", "movie"));
        assertTrue(((GSYSampleADVideoPlayer) host).setUp(rows, false, 0));
        host.startPlayLogic();
        ManagerSessionTest.Decoder ad = players.get(0);
        ad.prepared();
        assertEquals(View.VISIBLE, host.findViewById(R.id.jump_ad).getVisibility());
        host.startWindowFullscreen(activity, false, false);
        View window = activity.findViewById(GSYVideoManager.FULLSCREEN_ID);
        assertEquals(View.VISIBLE, window.findViewById(R.id.jump_ad).getVisibility());
        ad.callback.onEnded(ad.item);
        assertEquals(2, players.size());
        assertEquals(1, ad.releases);
        assertEquals(URL + "2", players.get(1).item.url);
        players.get(1).prepared();
        assertEquals(View.GONE, window.findViewById(R.id.jump_ad).getVisibility());
        assertEquals("movie", host.getTitleTextView().getText().toString());
        assertTrue(GSYVideoManager.backFromWindowFull(activity));
        assertEquals(View.GONE, host.findViewById(R.id.jump_ad).getVisibility());
    }
}
