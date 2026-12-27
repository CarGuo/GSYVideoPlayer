package com.shuyu.gsyvideoplayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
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
}
