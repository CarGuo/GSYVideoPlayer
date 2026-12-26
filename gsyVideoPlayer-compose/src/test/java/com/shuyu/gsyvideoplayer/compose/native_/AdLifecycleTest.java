package com.shuyu.gsyvideoplayer.compose.native_;

import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.GSYBaseADActivityDetail;
import com.shuyu.gsyvideoplayer.GSYVideoADManager;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static com.shuyu.gsyvideoplayer.video.base.GSYVideoView.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 16.0.0: drive real Activity callbacks and player windows, replacing only decoder work. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class AdLifecycleTest {
    public static class Content extends StandardGSYVideoPlayer {
        public Content(Context context) { super(context); }
        public Content(Context context, Boolean full) { super(context, full); }
        void preparing() {
            getGSYVideoManager().setListener(this);
            mCurrentState = CURRENT_STATE_PREPAREING;
        }
        @Override public void startAfterPrepared() {
            mHadPlay = true;
            mCurrentState = CURRENT_STATE_PLAYING;
        }
    }

    public static class Ad extends GSYADVideoPlayer {
        int requests;
        public Ad(Context context) { super(context); }
        public Ad(Context context, Boolean full) { super(context, full); }
        @Override public void startPlayLogic() {
            requests++;
            getGSYVideoManager().setListener(this);
            mCurrentState = CURRENT_STATE_PREPAREING;
            onPrepared();
        }
        @Override public void startAfterPrepared() {
            mHadPlay = true;
            mCurrentState = CURRENT_STATE_PLAYING;
        }
    }

    public static class Detail extends GSYBaseADActivityDetail<Content, Ad> {
        Content content;
        Ad ad;
        @Override protected void onCreate(Bundle state) {
            setTheme(androidx.appcompat.R.style.Theme_AppCompat);
            super.onCreate(state);
            FrameLayout root = new FrameLayout(this);
            setContentView(root);
            root.addView(content = new Content(this));
            root.addView(ad = new Ad(this));
            ad.setVisibility(View.GONE);
            initVideoBuilderMode();
            GSYVideoManager.instance().setNeedMute(true);
            GSYVideoADManager.instance().setNeedMute(true);
        }
        @Override public Content getGSYVideoPlayer() { return content; }
        @Override public Ad getGSYADVideoPlayer() { return ad; }
        @Override public boolean isNeedAdOnStart() { return true; }
        @Override public boolean getDetailOrientationRotateAuto() { return false; }
        @Override public GSYVideoOptionBuilder getGSYVideoOptionBuilder() {
            return new GSYVideoOptionBuilder().setUrl("file:///main.mp4").setStartAfterPrepared(false)
                    .setShowFullAnimation(false).setNeedOrientationUtils(false);
        }
        @Override public GSYVideoOptionBuilder getGSYADVideoOptionBuilder() {
            return new GSYVideoOptionBuilder().setUrl("file:///ad.mp4")
                    .setShowFullAnimation(false).setNeedOrientationUtils(false);
        }
        @Override public void showFull() { content.startWindowFullscreen(this, false, true); }
        @Override public void showADFull() { ad.startWindowFullscreen(this, false, true); }
    }

    private ActivityController<Detail> controller;
    private Detail page;

    @Before public void setUp() {
        controller = Robolectric.buildActivity(Detail.class).setup();
        page = controller.get();
    }

    @After public void tearDown() {
        if (page != null) controller.pause().stop().destroy();
        GSYVideoManager.changeManager(null);
        GSYVideoADManager.instance().setListener(null);
        GSYVideoADManager.instance().setLastListener(null);
        GSYVideoADManager.instance().setNeedMute(false);
    }

    @Test public void hiddenAdReceivesPairedHostCallbacksBeforeFirstPlay() {
        controller.pause().resume();
        page.content.preparing();
        page.content.onPrepared();
        assertEquals(CURRENT_STATE_PLAYING, page.ad.getCurrentState());
        assertEquals(CURRENT_STATE_PAUSE, page.content.getCurrentState());
        page.ad.onAutoCompletion();
        assertEquals(CURRENT_STATE_PLAYING, page.content.getCurrentState());
    }

    @Test public void preparedInBackgroundDefersAdAndBackgroundCompletionDefersContent() {
        page.content.preparing();
        controller.pause();
        page.content.onPrepared();
        assertEquals(0, page.ad.requests);
        controller.resume();
        assertEquals(1, page.ad.requests);
        assertEquals(CURRENT_STATE_PLAYING, page.ad.getCurrentState());
        controller.pause();
        page.ad.onAutoCompletion();
        assertEquals(CURRENT_STATE_PAUSE, page.content.getCurrentState());
        controller.resume();
        assertEquals(CURRENT_STATE_PLAYING, page.content.getCurrentState());
        assertEquals(1, page.ad.requests);
    }

    @Test public void releasedContentCancelsPendingAdAndManualPauseWins() {
        page.content.preparing();
        controller.pause();
        page.content.onPrepared();
        page.content.release();
        controller.resume();
        assertEquals(0, page.ad.requests);
        page.content.preparing();
        page.content.onPrepared();
        assertEquals(1, page.ad.requests);
        page.content.onVideoPause();
        page.ad.onAutoCompletion();
        assertEquals(CURRENT_STATE_PAUSE, page.content.getCurrentState());
    }

    @Test public void enteringFullDuringAdHandsOffToContent() {
        page.content.preparing();
        page.content.onPrepared();
        page.showADFull();
        assertNotNull(page.ad.getFullWindowPlayer());
        page.ad.getCurrentPlayer().onAutoCompletion();
        assertNull(page.ad.getFullWindowPlayer());
        assertNotNull(page.content.getFullWindowPlayer());
        assertEquals(CURRENT_STATE_PLAYING, page.content.getCurrentPlayer().getCurrentState());
    }

    @Test public void adHandoffPreservesExistingFullWindowButUserExitClosesBoth() {
        page.content.preparing();
        page.content.onPrepared();
        page.ad.onAutoCompletion();
        page.showFull();
        assertNotNull(page.content.getFullWindowPlayer());
        page.startAdPlay();
        assertNotNull(page.ad.getFullWindowPlayer());
        page.ad.getCurrentPlayer().onAutoCompletion();
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(page.content.getFullWindowPlayer());
        page.startAdPlay();
        assertTrue(GSYVideoADManager.backFromWindowFull(page));
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(page.ad.getFullWindowPlayer());
        assertNull(page.content.getFullWindowPlayer());
        assertEquals(CURRENT_STATE_PAUSE, page.content.getCurrentState());
    }
}
