package com.shuyu.gsyvideoplayer;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.SeekBar;

import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.listener.GSYStateUiListener;
import com.shuyu.gsyvideoplayer.utils.GSYVideoHelper;
import com.shuyu.gsyvideoplayer.utils.GSYVideoHelper.GSYVideoHelperBuilder;
import com.shuyu.gsyvideoplayer.utils.ListVideoUtil;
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

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 17.0.0. Test the configured View and the request actually received by its decoder. */
@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class BuilderContractTest {
    private static final String URL = "https://a.example/first";
    private static final String NEXT = "https://b.example/second";
    private final List<ManagerSessionTest.Decoder> decoders = new ArrayList<>();
    private Activity activity;
    private FrameLayout row;
    private boolean framesPaused;

    static final class Display extends StandardGSYVideoPlayer {
        Display(Activity activity) { super(activity); }
        int highlight() { return mDialogProgressHighLightColor; }
        int normal() { return mDialogProgressNormalColor; }
        Drawable progressStyle() { return mDialogProgressBarDrawable; }
        Drawable volumeStyle() { return mVolumeProgressDrawable; }
        Drawable bottomStyle() { return mBottomProgressBar.getProgressDrawable(); }
    }

    @Before public void open() {
        framesPaused = ShadowChoreographer.isPaused();
        ShadowChoreographer.setPaused(true);
        GSYVideoManager.changeManager(null);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        row = new FrameLayout(activity);
        activity.setContentView(row);
    }

    @After public void close() {
        try {
            GSYVideoManager.releaseAllVideos();
            GSYVideoManager.changeManager(null);
            activity.finish();
        } finally { ShadowChoreographer.setPaused(framesPaused); }
    }

    private ManagerSessionTest.Decoder createDecoder() {
        ManagerSessionTest.Decoder decoder = new ManagerSessionTest.Decoder();
        decoders.add(decoder);
        return decoder;
    }

    @Test public void standardBuilderAppliesSignedArgbPartialTrackAndViewOptions() {
        Display host = new Display(activity);
        row.addView(host);
        SeekBar seek = host.findViewById(R.id.progress);
        Drawable previousThumb = seek.getThumb();
        Drawable track = new ColorDrawable(Color.BLUE);
        Drawable bottom = new ColorDrawable(Color.GREEN);
        Drawable volume = new ColorDrawable(Color.YELLOW);
        Drawable dialog = new ColorDrawable(Color.RED);
        new GSYVideoOptionBuilder().setUrl(URL).setVideoTitle("Clip")
            .setPlayPosition(7).setPlayTag("feed").setNeedLockFull(true).setHideKey(false)
            .setNeedShowWifiTip(false).setNeedOrientationUtils(false).setRotateWithSystem(false)
            .setRotateViewAuto(false).setLockLand(true).setIsTouchWiget(false).setIsTouchWigetFull(false)
            .setShowPauseCover(false).setReleaseWhenLossAudio(false).setSurfaceErrorPlay(false)
            .setSeekRatio(1.75f).setDismissControlTime(1375).setShowDragProgressTextOnSeekBar(true)
            .setFullHideActionBar(true).setFullHideStatusBar(true).setShowFullAnimation(false)
            .setDialogProgressColor(Color.WHITE, Color.TRANSPARENT).setDialogProgressBar(dialog)
            .setDialogVolumeProgressBar(volume).setBottomShowProgressBarDrawable(track, null)
            .setBottomProgressBarDrawable(bottom).build(host);
        assertEquals(7, host.getPlayPosition());
        assertEquals("feed", host.getPlayTag());
        assertEquals("Clip", host.getTitleTextView().getText().toString());
        assertTrue(host.isNeedLockFull());
        assertFalse(host.isHideKey());
        assertFalse(host.isNeedShowWifiTip());
        assertFalse(host.isNeedOrientationUtils());
        assertFalse(host.isRotateWithSystem());
        assertFalse(host.isRotateViewAuto());
        assertTrue(host.isLockLand());
        assertFalse(host.isTouchWiget());
        assertFalse(host.isTouchWigetFull());
        assertFalse(host.isShowPauseCover());
        assertFalse(host.isReleaseWhenLossAudio());
        assertFalse(host.isSurfaceErrorPlay());
        assertEquals(1.75f, host.getSeekRatio(), 0f);
        assertEquals(1375, host.getDismissControlTime());
        assertTrue(host.isShowDragProgressTextOnSeekBar());
        assertTrue(host.isFullHideActionBar());
        assertTrue(host.isFullHideStatusBar());
        assertFalse(host.isShowFullAnimation());
        assertEquals(Color.WHITE, host.highlight());
        assertEquals(Color.TRANSPARENT, host.normal());
        assertSame(track, seek.getProgressDrawable());
        assertSame(previousThumb, seek.getThumb());
        assertSame(bottom, host.bottomStyle());
        assertSame(volume, host.volumeStyle());
        assertSame(dialog, host.progressStyle());
        assertNull(host.getPlayerView());
        host.release();
    }

    @Test public void explicitNullClearsListenersAndThumbnailOnReusedBuilder() {
        Display host = new Display(activity);
        row.addView(host);
        host.setEngineFactory(context -> createDecoder());
        List<String> prepared = new ArrayList<>();
        ImageView cover = new ImageView(activity);
        GSYStateUiListener states = state -> {};
        GSYVideoOptionBuilder builder = new GSYVideoOptionBuilder().setUrl(URL)
            .setVideoAllCallBack(new GSYSampleCallBack() {
                @Override public void onPrepared(String url, Object... args) { prepared.add(url); }
            }).setThumbImageView(cover).setGSYStateUiListener(states);
        builder.build(host);
        assertSame(states, host.getGSYStateUiListener());
        assertSame(cover, host.getThumbImageView());
        host.startPlayLogic();
        decoders.get(0).prepared();
        builder.setUrl(NEXT).setVideoAllCallBack(null).setThumbImageView(null)
                .setGSYStateUiListener(null).build(host);
        assertNull(host.getGSYStateUiListener());
        assertNull(host.getThumbImageView());
        assertNull(cover.getParent());
        host.startPlayLogic();
        decoders.get(1).prepared();
        assertEquals(java.util.Collections.singletonList(URL), prepared);
        assertEquals(NEXT, decoders.get(1).item.url);
        host.release();
    }

    @Test public void coverToggleAndCustomProgressFollowTheVisibleSession() {
        WidgetSessionTest.connect(activity, android.net.ConnectivityManager.TYPE_WIFI);
        Display host = new Display(activity);
        row.addView(host);
        host.setEngineFactory(context -> createDecoder());
        ImageView cover = new ImageView(activity);
        new GSYVideoOptionBuilder().setUrl(URL).setThumbImageView(cover).setThumbPlay(false)
            .setBottomShowProgressBarDrawable(new ColorDrawable(Color.BLUE), new ColorDrawable(Color.GREEN))
            .build(host);
        cover.performClick();
        assertTrue(decoders.isEmpty());
        host.setThumbPlay(true);
        assertTrue(cover.performClick());
        assertEquals(1, decoders.size());
        decoders.get(0).prepared();
        SeekBar inline = host.getPlayerView().findViewById(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_seek);
        assertEquals(Color.BLUE, ((ColorDrawable) inline.getProgressDrawable()).getColor());
        assertEquals(Color.GREEN, ((ColorDrawable) inline.getThumb()).getColor());
        assertSame(inline, inline.getProgressDrawable().getCallback());
        assertSame(inline, inline.getThumb().getCallback());
        host.startWindowFullscreen(activity, false, false);
        SeekBar full = host.getPlayerView().findViewById(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_seek);
        assertNotSame(inline, full);
        assertEquals(Color.BLUE, ((ColorDrawable) full.getProgressDrawable()).getColor());
        assertEquals(Color.GREEN, ((ColorDrawable) full.getThumb()).getColor());
        assertSame(full, full.getProgressDrawable().getCallback());
        assertSame(full, full.getThumb().getCallback());
        assertTrue(host.backFromWindowFull());
        assertSame(inline, inline.getProgressDrawable().getCallback());
        assertSame(inline, inline.getThumb().getCallback());
        host.release();
    }

    @Test public void helperHonorsRowIdentityAndFreezesRequestAcrossFullScreen() {
        Display host = new Display(activity);
        host.setEngineFactory(context -> createDecoder());
        GSYVideoHelper helper = new GSYVideoHelper(activity, host);
        helper.setPlayPositionAndTag(9, "home");
        View play = new View(activity);
        helper.addVideoPlayer(9, new ImageView(activity), "home", row, play);
        assertSame(row, host.getParent());
        assertEquals(View.INVISIBLE, play.getVisibility());
        GSYVideoHelperBuilder request = new GSYVideoHelperBuilder();
        List<String> events = new ArrayList<>();
        Map<String,String> headers = new HashMap<>();
        headers.put("X-Fixture", "original");
        File directory = new File(activity.getCacheDir(), "row");
        request.setHideActionBar(true).setHideStatusBar(true).setUrl(URL).setVideoTitle("Entry")
            .setCachePath(directory).setCacheWithPlay(true).setLooping(true).setMapHeadData(headers)
            .setSeekOnStart(3500).setOverrideExtension("m3u8").setSpeed(1.5f).setStartAfterPrepared(false)
            .setVideoAllCallBack(new GSYSampleCallBack() {
                @Override public void onPrepared(String url, Object... args) {
                    assertSame(host, args[1]);
                    events.add("ready " + args[0]);
                }
                @Override public void onEnterFullscreen(String url, Object... args) { events.add("full " + url); }
                @Override public void onQuitFullscreen(String url, Object... args) { events.add("inline " + url); }
            });
        headers.clear();
        helper.setGsyVideoOptionBuilder(request);
        helper.startPlay();
        request.setUrl(NEXT).setVideoTitle("Next");
        ManagerSessionTest.Decoder decoder = decoders.get(0);
        decoder.prepared();
        PlaybackController session = host.getController();
        assertSame(request, helper.getGsyVideoOptionBuilder());
        assertEquals("home", host.getPlayTag());
        assertEquals(9, host.getPlayPosition());
        assertTrue(host.isFullHideActionBar());
        assertTrue(host.isFullHideStatusBar());
        assertEquals(URL, decoder.item.url);
        assertTrue(decoder.item.cache && decoder.item.looping);
        assertEquals(directory, decoder.item.cacheDir);
        assertEquals("original", decoder.item.headers.get("X-Fixture"));
        assertEquals("m3u8", decoder.item.overrideExtension);
        assertEquals(3500, decoder.position);
        assertEquals(1.5f, decoder.rate, 0f);
        assertFalse(session.state().requested);
        helper.doFullBtnLogic();
        assertTrue(helper.isFull());
        assertSame(session, host.getController());
        assertTrue(helper.backFromFull());
        assertFalse(helper.isFull());
        assertEquals(java.util.Arrays.asList("ready Entry", "full " + URL, "inline " + URL), events);
        View sibling = new View(activity);
        row.addView(sibling);
        helper.releaseVideoPlayer();
        assertTrue(session.isReleased());
        assertEquals(1, decoder.releases);
        assertSame(row, sibling.getParent());
        assertNull(host.getParent());
    }

    @Test public void listCanReuseScopedHeadersWithoutExposingThemToOtherOrigins() {
        ListVideoUtil list = new ListVideoUtil(activity);
        list.getGsyVideoPlayer().setEngineFactory(context -> createDecoder());
        list.setPlayPositionAndTag(4, "library");
        list.addVideoPlayer(4, new View(activity), "library", row, new View(activity));
        list.setNeedShowWifiTip(false);
        Map<String, String> supplied = new HashMap<>();
        supplied.put("X-Fixture", "shared");
        list.setListHeadersForOrigin(URL, supplied);
        supplied.clear();
        int index = 0;
        try {
            for (String url : new String[] {URL, "https://A.EXAMPLE:443/second"}) {
                list.startPlay(url);
                assertEquals("shared", decoders.get(index++).item.headers.get("X-Fixture"));
            }
            for (String url : new String[] {NEXT, "http://a.example/third", "https://a.example:8443/third"}) {
                list.startPlay(url);
                assertTrue(decoders.get(index++).item.headers.isEmpty());
            }
            list.setMapHeadData(java.util.Collections.singletonMap("X-Fixture", "once"));
            list.startPlay(URL);
            assertEquals("once", decoders.get(index++).item.headers.get("X-Fixture"));
            list.setMapHeadData(null);
            list.startPlay("https://a.example/second");
            assertTrue(decoders.get(index++).item.headers.isEmpty());
            list.startPlay(URL);
            assertEquals("shared", decoders.get(index++).item.headers.get("X-Fixture"));
            list.setListHeadersForOrigin(URL, null);
            list.startPlay("https://a.example/second");
            assertTrue(decoders.get(index).item.headers.isEmpty());
            assertThrows(IllegalArgumentException.class, () -> list.setListHeadersForOrigin(
                "https://a.example@b.example/third", supplied));
        } finally { list.releaseVideoPlayer(); }
    }

    @Test public void listUsesConfiguredOutputClearsOneShotHeadersAndReleasesOnlyItsOwnRow() {
        ListVideoUtil list = new ListVideoUtil(activity);
        StandardGSYVideoPlayer host = list.getGsyVideoPlayer();
        host.setEngineFactory(context -> createDecoder());
        assertFalse(list.backFromFull());
        list.setPlayPositionAndTag(4, "library");
        list.addVideoPlayer(4, new View(activity), "library", row, new View(activity));
        list.setNeedShowWifiTip(false);
        list.setNeedLockFull(false);
        list.setHideKey(false);
        list.setFullLandFrist(false);
        list.setAutoRotation(false);
        list.setShowFullAnimation(false);
        list.setTitle("First");
        list.setLoop(true);
        list.setSpeed(2);
        list.setCachePath(activity.getCacheDir());
        list.setMapHeadData(java.util.Collections.singletonMap("X-Fixture", "once"));
        List<Object> receivers = new ArrayList<>();
        list.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... args) { receivers.add(args[1]); }
        });
        list.startPlay(URL);
        ManagerSessionTest.Decoder first = decoders.get(0);
        first.prepared();
        assertEquals("library", host.getPlayTag());
        assertEquals(4, host.getPlayPosition());
        assertFalse(host.isHideKey());
        assertFalse(host.isNeedShowWifiTip());
        assertFalse(host.isNeedLockFull());
        assertFalse(host.isLockLand());
        assertFalse(host.isRotateViewAuto());
        assertFalse(host.isShowFullAnimation());
        assertEquals("First", host.getTitleTextView().getText().toString());
        assertEquals("once", first.item.headers.get("X-Fixture"));
        assertNull(list.getMapHeadData());
        assertEquals(activity.getCacheDir(), first.item.cacheDir);
        assertTrue(first.item.cache && first.item.looping);
        assertEquals(2f, first.rate, 0f);
        assertEquals(30000L, list.getDuration());
        list.startPlay(NEXT);
        assertEquals(1, first.releases);
        ManagerSessionTest.Decoder next = decoders.get(1);
        next.prepared();
        assertTrue(next.item.headers.isEmpty());
        assertEquals(java.util.Arrays.asList(host, host), receivers);
        View sibling = new View(activity);
        row.addView(sibling);
        list.releaseVideoPlayer();
        assertEquals(1, next.releases);
        assertEquals(-1, list.getPlayPosition());
        assertNull(host.getParent());
        assertSame(row, sibling.getParent());
    }
}
