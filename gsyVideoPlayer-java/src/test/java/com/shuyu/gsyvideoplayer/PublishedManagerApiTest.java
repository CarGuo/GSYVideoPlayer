package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.os.Looper;
import android.view.View;
import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager;
import com.shuyu.gsyvideoplayer.cast.CastCapability;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** 17.0.0. Keep both public managers wired to the owning session after a handoff. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class PublishedManagerApiTest extends LegacyUiFixture {
    static class Target extends ManagerSessionTest.ViewEvents {
        @Override public void onVideoPause() { add("pause"); }
        @Override public void onVideoResume() { add("resume"); }
        @Override public void onVideoResume(boolean seek) { add("resume " + seek); }
        @Override public void onBackFullscreen() { add("back"); }
    }

    @Test public void adAndContentUseIndependentWindowsAndLifecycleTargets() {
        Target main = new Target(), ad = new Target();
        GSYVideoManager.instance().setListener(main);
        GSYVideoManager.instance().setLastListener(main);
        GSYVideoADManager.instance().setListener(ad);
        GSYVideoADManager.instance().setLastListener(ad);
        try {
            assertFalse(GSYVideoManager.backFromWindowFull(activity.getApplicationContext()));
            assertFalse(GSYVideoADManager.backFromWindowFull(activity.getApplicationContext()));
            View reused = new View(activity);
            reused.setId(GSYVideoManager.FULLSCREEN_ID);
            row.addView(reused);
            assertFalse(GSYVideoManager.isFullState(activity));
            assertFalse(GSYVideoManager.backFromWindowFull(activity));
            row.removeView(reused);
            StandardGSYVideoPlayer player = new StandardGSYVideoPlayer(activity);
            player.setId(GSYVideoManager.FULLSCREEN_ID);
            row.addView(player);
            assertTrue(GSYVideoManager.isFullState(activity));
            assertFalse(GSYVideoADManager.isFullState(activity));
            GSYVideoManager.onPause();
            GSYVideoManager.onResume();
            GSYVideoManager.onResume(false);
            assertTrue(GSYVideoManager.backFromWindowFull(activity));
            assertEquals(Arrays.asList("pause","resume","resume false","back"), main.calls);
            assertTrue(ad.calls.isEmpty());
            row.removeView(player);
            GSYADVideoPlayer spot = new GSYADVideoPlayer(activity);
            spot.setId(GSYVideoADManager.FULLSCREEN_ID);
            row.addView(spot);
            assertFalse(GSYVideoManager.isFullState(activity));
            assertTrue(GSYVideoADManager.isFullState(activity));
            GSYVideoADManager.onPause();
            GSYVideoADManager.onResume();
            GSYVideoADManager.onResume(true);
            assertTrue(GSYVideoADManager.backFromWindowFull(activity));
            assertEquals(Arrays.asList("pause","resume","resume true","back"), ad.calls);
            assertEquals(4, main.calls.size());
        } finally {
            GSYVideoADManager.instance().setListener(null);
            GSYVideoADManager.instance().setLastListener(null);
        }
    }

    @Test public void handoffFollowsLiveRegistrationUntilOverriddenAndCopiesTypedOptions() {
        GSYVideoManager owner = GSYVideoManager.instance();
        VideoOptionModel option = new VideoOptionModel(1, "format", "hls");
        option.setCategory(4);
        option.setName("codec");
        option.setValueString("h264");
        option.setValueType(VideoOptionModel.VALUE_TYPE_STRING);
        owner.setOptionModelList(Collections.singletonList(option));
        owner.setTimeOut(12000, true);
        Target other = new Target();
        GSYVideoManager temp = GSYVideoManager.tmpInstance(other);
        assertEquals(12000,temp.getTimeOut());
        assertTrue(temp.isNeedTimeOutOther());
        assertSame(other,temp.listener());
        owner.setTimeOut(9000, false);
        assertFalse(owner.isNeedTimeOutOther());
        option.setValueInt(10);
        VideoOptionModel copy = temp.getOptionModelList().get(0);
        assertEquals(4,copy.getCategory());
        assertEquals("codec",copy.getName());
        assertEquals(VideoOptionModel.VALUE_TYPE_STRING,copy.getValueType());
        assertEquals("h264",copy.getValueString());
        IPlayerInitSuccessListener first = (p,m) -> {}, second = (p,m) -> {};
        owner.setPlayerInitSuccessListener(first);
        assertSame(first,temp.getPlayerPreparedSuccessListener());
        temp.setPlayerInitSuccessListener(second);
        owner.setPlayerInitSuccessListener(null);
        GSYVideoManager.changeManager(temp);
        assertSame(second,GSYVideoManager.instance().getPlayerPreparedSuccessListener());
        owner.releaseMediaPlayer();
    }

    @Test public void managerForwardsClearAllOnlyToTheConfiguredCache() {
        GSYVideoManager owner = GSYVideoManager.instance();
        owner.enableRawPlay(activity);
        assertSame(activity.getApplicationContext(), owner.context);
        assertSame(Looper.getMainLooper(),owner.getLooper());
        assertSame(CastCapability.getInstance(),owner.getCastCapability());
        Class<?> original = CacheFactory.getManagerClass();
        assertNotNull(new CacheFactory());
        assertSame(original, CacheFactory.getManagerClass());
        int[] clears = {0};
        owner.cacheManager = new ProxyCacheManager() {
            @Override public void clearCache(Context ctx, File dir, String url) {
                assertSame(activity,ctx);
                assertNull(dir);
                assertNull(url);
                clears[0]++;
            }
        };
        owner.clearAllDefaultCache(activity);
        assertEquals(1,clears[0]);
    }

    @Test public void driverWithoutVolumeCanStillMuteWithoutReceivingGainCommands() {
        ManagerSessionTest.Manager owner = new ManagerSessionTest.Manager();
        ManagerSessionTest.Decoder decoder = new ManagerSessionTest.Decoder() {
            @Override public boolean supportsVolume() { return false; }
            @Override public void setVolume(float l,float r) { fail("unsupported gain"); }
        };
        owner.setEngineFactory(context -> decoder);
        try {
            owner.open(FIRST);
            assertFalse(owner.canDuckAudio());
            owner.setAudioDucked(true);
            owner.setNeedMute(true);
            assertTrue(decoder.muted);
            owner.setAudioDucked(false);
            owner.setNeedMute(false);
            assertFalse(decoder.muted);
        } finally { owner.releaseMediaPlayer(); }
    }

    @Test public void requestKeepsHeadersAndValidSpeedAndExposesDriverOverrides() {
        GSYModel source = new GSYModel(FIRST,null,false,1f,false,null,null);
        Map<String,String> headers = new HashMap<>();
        headers.put("Range","bytes=300-");
        source.setMapHeadData(headers);
        headers.clear();
        source.setUrl(NEXT);
        source.setLooping(true);
        source.setSpeed(1.25f);
        source.setSpeed(Float.NaN);
        source.setSpeed(0f);
        source.setCache(true);
        source.setCachePath(activity.getCacheDir());
        source.setOverrideExtension("m3u8");
        source.setMediaCodecOptions(true,true);
        source.setMediaCodecDisabled(true);
        assertEquals("bytes=300-",source.getMapHeadData().get("Range"));
        assertEquals(NEXT,source.getUrl());
        assertTrue(source.isLooping());
        assertEquals(1.25f,source.getSpeed(),0f);
        assertTrue(source.isCache());
        assertEquals(activity.getCacheDir(),source.getCachePath());
        assertEquals("m3u8",source.getOverrideExtension());
        assertTrue(source.isMediaCodecEnabled());
        assertTrue(source.isSmartMediaCodecEnabled());
        assertTrue(source.isMediaCodecDisabled());
        BufferedInputStream stream = new BufferedInputStream(new ByteArrayInputStream(new byte[]{9}));
        source.setVideoBufferedInputStream(stream);
        assertSame(stream,source.getVideoBufferedInputStream());
    }

    @Test public void snapshotNamesRemainReadableByExistingStateRecorders() {
        for (PlaybackSnapshot.Phase phase : PlaybackSnapshot.Phase.values())
            assertSame(phase, PlaybackSnapshot.Phase.valueOf(phase.name()));
        for (PlaybackSnapshot.Wait wait : PlaybackSnapshot.Wait.values())
            assertSame(wait, PlaybackSnapshot.Wait.valueOf(wait.name()));
        for (PlaybackSnapshot.Suppression reason : PlaybackSnapshot.Suppression.values())
            assertSame(reason, PlaybackSnapshot.Suppression.valueOf(reason.name()));
        assertEquals(PlaybackSnapshot.Phase.ENDED,PlaybackSnapshot.Phase.valueOf("ENDED"));
        assertEquals(PlaybackSnapshot.Wait.SEEK,PlaybackSnapshot.Wait.valueOf("SEEK"));
        assertEquals(PlaybackSnapshot.Suppression.AUDIO_FOCUS,PlaybackSnapshot.Suppression.valueOf("AUDIO_FOCUS"));
    }
}
