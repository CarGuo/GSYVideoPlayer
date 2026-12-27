package com.shuyu.gsyvideoplayer;

import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.listener.VideoAllCallBack;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

/** 17.0.0. Old detail screens use the current content controller and a distinct ad owner. */
@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyDetailActivityTest extends LegacyUiFixture {
    private static GSYVideoOptionBuilder request(String url) {
        return new GSYVideoOptionBuilder().setUrl(url).setVideoTitle("feature")
            .setShowFullAnimation(false).setNeedOrientationUtils(false).setRotateViewAuto(false);
    }

    public static final class Page extends GSYBaseActivityDetail<StandardGSYVideoPlayer> {
        StandardGSYVideoPlayer content;
        int clicks;
        @Override protected void onCreate(Bundle state) {
            setTheme(androidx.appcompat.R.style.Theme_AppCompat);
            super.onCreate(state);
            content = new StandardGSYVideoPlayer(this);
            setContentView(content);
            initVideoBuilderMode();
        }
        @Override public StandardGSYVideoPlayer getGSYVideoPlayer() { return content; }
        @Override public GSYVideoOptionBuilder getGSYVideoOptionBuilder() { return request(FIRST); }
        @Override public void clickForFullScreen() { clicks++; }
        @Override public boolean getDetailOrientationRotateAuto() { return true; }
    }

    public static final class AdPage extends GSYBaseADActivityDetail<StandardGSYVideoPlayer,GSYADVideoPlayer> {
        StandardGSYVideoPlayer content;
        GSYADVideoPlayer spot;
        @Override protected void onCreate(Bundle state) {
            setTheme(androidx.appcompat.R.style.Theme_AppCompat);
            super.onCreate(state);
            FrameLayout root = new FrameLayout(this);
            setContentView(root);
            root.addView(content = new StandardGSYVideoPlayer(this));
            root.addView(spot = new GSYADVideoPlayer(this));
            spot.setVisibility(View.GONE);
            initVideoBuilderMode();
        }
        @Override public StandardGSYVideoPlayer getGSYVideoPlayer() { return content; }
        @Override public GSYADVideoPlayer getGSYADVideoPlayer() { return spot; }
        @Override public boolean isNeedAdOnStart() { return true; }
        @Override public boolean getDetailOrientationRotateAuto() { return false; }
        @Override public GSYVideoOptionBuilder getGSYVideoOptionBuilder() {
            return request(FIRST).setStartAfterPrepared(false);
        }
        @Override public GSYVideoOptionBuilder getGSYADVideoOptionBuilder() { return request(NEXT); }
    }

    private ActivityController<? extends GSYBaseActivityDetail<?>> lifecycle;

    @After public void closePage() {
        if (lifecycle != null) lifecycle.pause().stop().destroy();
        GSYVideoADManager.releaseAllVideos();
        GSYVideoADManager.instance().setEngineFactory(null);
        GSYVideoADManager.instance().setListener(null);
        GSYVideoADManager.instance().setLastListener(null);
    }

    private Configuration landscape() {
        Configuration value = new Configuration(activity.getResources().getConfiguration());
        value.orientation = Configuration.ORIENTATION_LANDSCAPE;
        return value;
    }

    @Test public void contentPageRoutesFullscreenClickAndBackToTheOriginalController() {
        ActivityController<Page> pageHost = Robolectric.buildActivity(Page.class).setup();
        lifecycle = pageHost;
        Page page = pageHost.get();
        assertFalse(page.orientationUtils.isEnable());
        assertTrue(page.hideActionBarWhenFull());
        assertTrue(page.hideStatusBarWhenFull());
        assertFalse(page.isAutoFullWithSize());
        assertNull(page.getOrientationOption());
        page.content.startPlayLogic();
        decoders.get(0).prepared();
        assertTrue(page.isPlay);
        assertTrue(page.orientationUtils.isEnable());
        PlaybackController session = page.content.getController();
        assertTrue(page.content.getFullscreenButton().performClick());
        assertEquals(1,page.clicks);
        assertNotNull(page.content.getFullWindowPlayer());
        assertSame(session,page.content.getCurrentPlayer().getController());
        page.onBackPressed();
        idle();
        assertFalse(page.isFinishing());
        assertNull(page.content.getFullWindowPlayer());
        pageHost.pause();
        page.onConfigurationChanged(landscape());
        assertNull(page.content.getFullWindowPlayer());
        pageHost.resume();
        page.onConfigurationChanged(landscape());
        assertSame(session,page.content.getFullWindowPlayer().getController());
        assertEquals(1,decoders.size());
        page.onBackPressed();
        idle();
    }

    @Test public void inheritedCallbacksAreNotificationsAndCannotDriveTheTransport() {
        ActivityController<Page> pageHost = Robolectric.buildActivity(Page.class).setup();
        lifecycle = pageHost;
        Page page = pageHost.get();
        page.content.startPlayLogic();
        ManagerSessionTest.Decoder engine = decoders.get(0);
        engine.prepared();
        PlaybackController session = page.content.getController();
        boolean requested = session.state().requested;
        for (VideoAllCallBack notifications : new VideoAllCallBack[]{new GSYSampleCallBack(),page}) {
            Object[] args = {"feature",page.content};
            notifications.onStartPrepared(FIRST,args);
            notifications.onPrepared(FIRST,args);
            notifications.onClickStartIcon(FIRST,args);
            notifications.onClickStartError(FIRST,args);
            notifications.onClickStartThumb(FIRST,args);
            notifications.onClickResume(FIRST,args);
            notifications.onClickResumeFullscreen(FIRST,args);
            notifications.onClickStop(FIRST,args);
            notifications.onClickStopFullscreen(FIRST,args);
            notifications.onClickSeekbar(FIRST,args);
            notifications.onClickSeekbarFullscreen(FIRST,args);
            notifications.onClickBlank(FIRST,args);
            notifications.onClickBlankFullscreen(FIRST,args);
            notifications.onEnterFullscreen(FIRST,args);
            notifications.onQuitFullscreen(FIRST,args);
            notifications.onEnterSmallWidget(FIRST,args);
            notifications.onQuitSmallWidget(FIRST,args);
            notifications.onTouchScreenSeekLight(FIRST,args);
            notifications.onTouchScreenSeekPosition(FIRST,args);
            notifications.onTouchScreenSeekVolume(FIRST,args);
            notifications.onPlayError(FIRST,args);
            notifications.onAutoComplete(FIRST,args);
            notifications.onComplete(FIRST,args);
            assertSame(session,page.content.getController());
            assertSame(page.content,GSYVideoManager.instance().listener());
            assertEquals(requested,session.state().requested);
            assertFalse(session.isReleased());
            assertEquals(1,engine.selections);
            assertEquals(0L,engine.position);
            assertEquals(0,engine.releases);
            assertEquals(0,page.clicks);
        }
    }

    private AdPage openWithAd() {
        GSYVideoADManager.instance().setEngineFactory(context -> newDecoder());
        ActivityController<AdPage> pageHost = Robolectric.buildActivity(AdPage.class).setup();
        lifecycle = pageHost;
        AdPage page = pageHost.get();
        assertFalse(page.isADStarted());
        page.content.startPlayLogic();
        decoders.get(0).prepared();
        assertEquals(2,decoders.size());
        assertEquals(NEXT,decoders.get(1).item.url);
        decoders.get(1).prepared();
        assertTrue(page.isADStarted());
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE,page.content.getCurrentState());
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING,page.spot.getCurrentState());
        return page;
    }

    @Test public void adRotationAndBackDoNotMoveContentUntilTheAdEnds() {
        AdPage page = openWithAd();
        page.onConfigurationChanged(landscape());
        assertTrue(page.isPlay);
        assertNotNull(page.spot.getFullWindowPlayer());
        assertNull(page.content.getFullWindowPlayer());
        page.onBackPressed();
        idle();
        assertFalse(page.isFinishing());
        assertNull(page.spot.getFullWindowPlayer());
        assertTrue(page.spot.getFullscreenButton().performClick());
        assertNotNull(page.spot.getFullWindowPlayer());
        page.spot.getCurrentPlayer().onAutoCompletion();
        idle();
        assertEquals(View.GONE,page.spot.getVisibility());
        assertNotNull(page.content.getFullWindowPlayer());
        assertEquals(1,decoders.get(1).releases);
        assertEquals(0,decoders.get(0).releases);
        assertEquals(1,decoders.get(0).selections);
        page.onBackPressed();
        idle();
    }

    @Test public void removingTheAdWindowOnlyPreservesTheContentView() {
        AdPage page = openWithAd();
        page.showADFull();
        assertNotNull(page.spot.getFullWindowPlayer());
        page.spot.removeFullWindowViewOnly();
        assertNull(page.spot.getFullWindowPlayer());
        assertNotNull(page.content.getParent());
        assertSame(page.content,GSYVideoManager.instance().listener());
        assertEquals(0,decoders.get(0).releases);
    }
}
