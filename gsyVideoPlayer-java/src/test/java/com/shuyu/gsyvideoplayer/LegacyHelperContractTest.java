package com.shuyu.gsyvideoplayer;

import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.ColorDrawable;
import android.view.Surface;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.listener.GSYVideoProgressListener;
import com.shuyu.gsyvideoplayer.listener.LockClickListener;
import com.shuyu.gsyvideoplayer.render.effect.NoEffect;
import com.shuyu.gsyvideoplayer.utils.GSYVideoHelper;
import com.shuyu.gsyvideoplayer.utils.GSYVideoHelper.GSYVideoHelperBuilder;
import com.shuyu.gsyvideoplayer.utils.ListVideoUtil;
import com.shuyu.gsyvideoplayer.utils.OrientationOption;
import com.shuyu.gsyvideoplayer.utils.OrientationUtils;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

/** 17.0.0. Existing feed builders must describe the same request that the new session plays. */
@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyHelperContractTest extends LegacyUiFixture {
    @Test public void frozenBuilderRetainsAllPerRowControlsWithoutBorrowingFutureHeaders() {
        GSYVideoHelperBuilder source = new GSYVideoHelperBuilder();
        ColorDrawable bottom = new ColorDrawable(Color.RED);
        ColorDrawable track = new ColorDrawable(Color.GREEN);
        ColorDrawable thumb = new ColorDrawable(Color.WHITE);
        ColorDrawable dialog = new ColorDrawable(Color.BLACK);
        ColorDrawable volume = new ColorDrawable(Color.BLUE);
        NoEffect effect = new NoEffect();
        ImageView cover = new ImageView(activity);
        Map<String,String> headers = new HashMap<>();
        headers.put("X-Row","initial");
        GSYSampleCallBack events = new GSYSampleCallBack();
        LockClickListener lock = (v, value) -> v.setSelected(value);
        GSYVideoProgressListener listener = (p, s, c, d) -> cover.setTag(c);
        source.setUrl(FIRST).setVideoTitle("First").setMapHeadData(headers)
            .setCachePath(activity.getCacheDir()).setCacheWithPlay(true)
            .setPlayPosition(8).setPlayTag("collection").setSpeed(1.25f).setSoundTouch(false)
            .setSeekOnStart(1250L).setSeekRatio(2f).setLooping(true)
            .setFullHideStatusBar(true).setFullHideActionBar(false).setShowFullAnimation(false)
            .setNeedLockFull(true).setLockLand(true).setOnlyRotateLand(true)
            .setAutoFullWithSize(true).setRotateViewAuto(false).setRotateWithSystem(false)
            .setNeedShowWifiTip(false).setHideKey(false).setIsTouchWiget(false).setIsTouchWigetFull(true)
            .setShowPauseCover(false).setThumbPlay(true).setThumbImageView(cover).setSetUpLazy(true)
            .setDismissControlTime(2800).setEnlargeImageRes(android.R.drawable.ic_media_play)
            .setShrinkImageRes(android.R.drawable.ic_media_pause)
            .setEffectFilter(effect).setBottomProgressBarDrawable(bottom)
            .setBottomShowProgressBarDrawable(track,thumb).setDialogProgressColor(Color.GREEN,Color.BLACK)
            .setDialogProgressBar(dialog).setDialogVolumeProgressBar(volume)
            .setVideoAllCallBack(events).setLockClickListener(lock).setGSYVideoProgressListener(listener);
        GSYVideoHelperBuilder frozen = (GSYVideoHelperBuilder) source.snapshotForPlayback();
        source.setUrl(NEXT).setPlayTag("other").setPlayPosition(20).setSpeed(2f);
        headers.put("X-Row","recycled");
        assertEquals(FIRST, frozen.getUrl());
        assertEquals("First", frozen.getVideoTitle());
        assertEquals("initial", frozen.getMapHeadData().get("X-Row"));
        assertEquals(activity.getCacheDir(), frozen.getCachePath());
        assertTrue(frozen.isCacheWithPlay());
        assertEquals(8, frozen.getPlayPosition());
        assertEquals("collection", frozen.getPlayTag());
        assertEquals(1.25f, frozen.getSpeed(), 0f);
        assertFalse(frozen.isSounchTouch());
        assertEquals(1250L, frozen.getSeekOnStart());
        assertEquals(2f, frozen.getSeekRatio(), 0f);
        assertTrue(frozen.isLooping());
        assertTrue(frozen.isHideStatusBar());
        assertFalse(frozen.isHideActionBar());
        assertFalse(frozen.isShowFullAnimation());
        assertTrue(frozen.isNeedLockFull());
        assertTrue(frozen.isLockLand());
        assertFalse(frozen.isRotateViewAuto());
        assertFalse(frozen.isRotateWithSystem());
        assertFalse(frozen.isNeedShowWifiTip());
        assertFalse(frozen.isHideKey());
        assertFalse(frozen.isIsTouchWiget());
        assertTrue(frozen.isIsTouchWigetFull());
        assertFalse(frozen.isShowPauseCover());
        assertTrue(frozen.isThumbPlay());
        assertSame(cover, frozen.getThumbImageView());
        assertTrue(frozen.isSetUpLazy());
        assertEquals(2800, frozen.getDismissControlTime());
        assertEquals(android.R.drawable.ic_media_play, frozen.getEnlargeImageRes());
        assertEquals(android.R.drawable.ic_media_pause, frozen.getShrinkImageRes());
        assertSame(effect, frozen.getEffectFilter());
        assertSame(bottom, frozen.getBottomProgressDrawable());
        assertSame(track, frozen.getBottomShowProgressDrawable());
        assertSame(thumb, frozen.getBottomShowProgressThumbDrawable());
        assertEquals(Color.GREEN, frozen.getDialogProgressHighLightColor());
        assertEquals(Color.BLACK, frozen.getDialogProgressNormalColor());
        assertSame(dialog, frozen.getDialogProgressBarDrawable());
        assertSame(volume, frozen.getVolumeProgressDrawable());
        assertSame(events, frozen.getVideoAllCallBack());
        assertSame(lock, frozen.getLockClickListener());
        assertSame(listener, frozen.getGSYVideoProgressListener());
        StandardGSYVideoPlayer player = new StandardGSYVideoPlayer(activity);
        row.addView(player);
        frozen.build(player);
        assertTrue(player.isAutoFullWithSize());
        assertTrue(player.isOnlyRotateLand());
        assertEquals(frozen.getShrinkImageRes(), player.getShrinkImageRes());
        assertEquals(frozen.getEnlargeImageRes(), player.getEnlargeImageRes());
        assertSame(effect, player.getEffectFilter());
        assertSame(cover, player.getThumbImageView());
        assertEquals(1250L, player.getSeekOnStart());
        assertTrue(decoders.isEmpty());
        player.release();
    }

    @Test public void listUtilityKeepsRowAndSessionWhenMovingToCustomFullscreenAndBack() {
        ListVideoUtil list = new ListVideoUtil(activity);
        FrameLayout full = new FrameLayout(activity);
        activity.addContentView(full, new FrameLayout.LayoutParams(-1,-1));
        list.setFullViewContainer(full);
        list.setPlayPositionAndTag(3, "home");
        list.addVideoPlayer(3, new View(activity), "home", row, new View(activity));
        list.setAutoRotation(false);
        list.setFullLandFrist(false);
        list.setShowFullAnimation(false);
        list.setHideActionBar(false);
        list.setHideStatusBar(true);
        list.setHideKey(false);
        list.setNeedLockFull(false);
        list.setNeedShowWifiTip(false);
        list.setLoop(true);
        list.setSpeed(2);
        list.setCachePath(activity.getCacheDir());
        list.setTitle("Clip 3");
        StandardGSYVideoPlayer host = list.getGsyVideoPlayer();
        host.setEngineFactory(context -> newDecoder());
        try {
            list.startPlay(FIRST);
            ManagerSessionTest.Decoder engine = decoders.get(0);
            engine.prepared();
            PlaybackController session = host.getController();
            engine.position = 4300;
            assertEquals(4300L, list.getCurrentPositionWhenPlaying());
            assertEquals(3, list.getPlayPosition());
            assertEquals("home", list.getPlayTAG());
            assertFalse(list.isAutoRotation());
            assertFalse(list.isFullLandFrist());
            assertFalse(list.isShowFullAnimation());
            assertFalse(list.isHideActionBar());
            assertTrue(list.isHideStatusBar());
            assertFalse(list.isHideKey());
            assertFalse(list.isNeedLockFull());
            assertFalse(list.isNeedShowWifiTip());
            assertTrue(list.isLoop());
            assertEquals(2, list.getSpeed());
            assertEquals(activity.getCacheDir(), list.getCachePath());
            assertEquals("Clip 3", list.getTitle());
            list.resolveFullBtn();
            assertTrue(list.isFull());
            assertSame(full, host.getParent());
            assertTrue(list.backFromFull());
            idle();
            assertFalse(list.isFull());
            assertSame(row, host.getParent());
            assertSame(session, host.getController());
            assertEquals(1, engine.selections);
        } finally { list.releaseVideoPlayer(); }
    }

    @Test public void smallWindowRequiresPlaybackAndDoesNotOpenAnotherDecoder() {
        ListVideoUtil list = new ListVideoUtil(activity);
        Point size = new Point(160,90);
        list.setPlayPositionAndTag(2, "grid");
        list.addVideoPlayer(2, new View(activity), "grid", row, new View(activity));
        list.showSmallVideo(size,false,false);
        assertFalse(list.isSmall());
        list.setShowFullAnimation(false);
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface surface = new Surface(texture);
        try {
            list.startPlay(FIRST);
            GSYVideoManager.instance().setDisplay(surface);
            ManagerSessionTest.Decoder engine = decoders.get(0);
            engine.prepared();
            idle();
            assertTrue(engine.play);
            list.showSmallVideo(size,false,false);
            assertTrue(list.isSmall());
            assertEquals(1, decoders.size());
            list.smallVideoToNormal();
            assertFalse(list.isSmall());
            assertSame(list.getGsyVideoPlayer(), GSYVideoManager.instance().listener());
            assertEquals(1, engine.selections);
        } finally {
            list.releaseVideoPlayer();
            surface.release();
            texture.release();
        }
    }

    @Test public void clickRotationUsesTheSuppliedPolicyAndBackDoesNotRequestPortraitTwice() {
        OrientationOption limits = new OrientationOption();
        limits.setNormalLandAngleStart(232);
        limits.setNormalLandAngleEnd(308);
        limits.setNormalPortraitAngleStart(23);
        limits.setNormalPortraitAngleEnd(332);
        limits.setReverseLandAngleStart(34);
        limits.setReverseLandAngleEnd(103);
        StandardGSYVideoPlayer host = new StandardGSYVideoPlayer(activity);
        GSYVideoHelper helper = new GSYVideoHelper(activity, host);
        helper.setOrientationOption(limits);
        OrientationUtils orientation = new OrientationUtils(activity, host);
        try {
            orientation.setOrientationOption(limits);
            assertSame(limits,orientation.getOrientationOption());
            assertEquals(232, limits.getNormalLandAngleStart());
            assertEquals(308, limits.getNormalLandAngleEnd());
            assertEquals(23, limits.getNormalPortraitAngleStart());
            assertEquals(332, limits.getNormalPortraitAngleEnd());
            assertEquals(34, limits.getReverseLandAngleStart());
            assertEquals(103, limits.getReverseLandAngleEnd());
            orientation.setEnable(false);
            orientation.setRotateWithSystem(false);
            orientation.setOnlyRotateLand(true);
            orientation.setIsPause(true);
            assertFalse(orientation.isEnable());
            assertFalse(orientation.isRotateWithSystem());
            assertTrue(orientation.isOnlyRotateLand());
            assertTrue(orientation.isPause());
            orientation.setScreenType(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            orientation.setIsLand(0);
            orientation.setClick(false);
            orientation.setClickLand(true);
            orientation.setClickPort(false);
            assertFalse(orientation.isClick());
            assertTrue(orientation.isClickLand());
            assertFalse(orientation.isClickPort());
            orientation.setIsPause(false);
            orientation.resolveByClick();
            assertTrue(orientation.isClick());
            assertFalse(orientation.isClickLand());
            assertEquals(1, orientation.getIsLand());
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, orientation.getScreenType());
            assertEquals(orientation.getScreenType(), activity.getRequestedOrientation());
            assertTrue(orientation.backToProtVideo() > 0);
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,activity.getRequestedOrientation());
            assertEquals(0, orientation.backToProtVideo());
        } finally {
            orientation.releaseListener();
            helper.releaseVideoPlayer();
        }
    }
}
