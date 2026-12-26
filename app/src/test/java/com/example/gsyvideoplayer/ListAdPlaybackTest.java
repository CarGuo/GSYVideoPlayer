package com.example.gsyvideoplayer;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.example.gsyvideoplayer.video.RequestListADVideoPlayer;
import com.shuyu.gsyvideoplayer.GSYVideoADManager;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.concurrent.TimeUnit;

import static com.shuyu.gsyvideoplayer.video.base.GSYVideoView.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ListAdPlaybackTest {
    private Activity activity;
    private ListAdPlayback ads;
    private Content content;
    private Ad ad;

    public static class Content extends StandardGSYVideoPlayer {
        public Content(Context c) { super(c); }
        public Content(Context c, Boolean full) { super(c, full); }
        void play(int row) {
            setPlayPosition(row);
            getGSYVideoManager().setListener(this);
            getGSYVideoManager().setPlayPosition(row);
            mHadPlay = mHadPrepared = true;
            mCurrentState = CURRENT_STATE_PLAYING;
        }
    }

    public static class Ad extends GSYADVideoPlayer {
        public Ad(Context c) { super(c); }
        public Ad(Context c, Boolean full) { super(c, full); }
        @Override public void startPlayLogic() {
            getGSYVideoManager().setListener(this);
            mCurrentState = CURRENT_STATE_PREPAREING;
            onPrepared();
        }
        @Override public void startAfterPrepared() {
            mHadPlay = true;
            mCurrentState = CURRENT_STATE_PLAYING;
        }
    }

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        root.addView(content = new Content(activity));
        root.addView(ad = new Ad(activity));
        GSYVideoManager.instance().setNeedMute(true);
        GSYVideoADManager.instance().setNeedMute(true);
        ads = new ListAdPlayback(activity);
        ads.bind(ad);
        content.setUp("file:///main.mp4", false, "main");
        ad.setUp("file:///ad.mp4", false, "ad");
        content.setShowFullAnimation(false);
        content.setNeedOrientationUtils(false);
        ad.setShowFullAnimation(false);
        ad.setNeedOrientationUtils(false);
        content.play(4);
    }

    @After public void clean() {
        ads.release();
        GSYVideoManager.changeManager(null);
        GSYVideoADManager.instance().setListener(null);
        GSYVideoADManager.instance().setLastListener(null);
        GSYVideoADManager.instance().setNeedMute(false);
    }

    @Test public void adWindowTransfersOnlyToOriginalRow() {
        ads.start(ad, content);
        assertEquals(CURRENT_STATE_PAUSE, content.getCurrentState());
        ad.startWindowFullscreen(activity, false, true);
        assertNotNull(ad.getFullWindowPlayer());
        ad.getCurrentPlayer().onAutoCompletion();
        assertNull(ad.getFullWindowPlayer());
        assertNotNull(content.getFullWindowPlayer());
        assertEquals(CURRENT_STATE_PLAYING, content.getCurrentPlayer().getCurrentState());
    }

    @Test public void recycledRowCannotStartNextVideoOrTransferTheOldWindow() {
        ads.start(ad, content);
        ad.startWindowFullscreen(activity, false, true);
        content.setPlayPosition(5);
        ad.getCurrentPlayer().onAutoCompletion();
        assertNull(content.getFullWindowPlayer());
        assertEquals(CURRENT_STATE_PAUSE, content.getCurrentState());
        assertEquals(View.GONE, ad.getVisibility());
    }

    @Test public void adFailureInBackgroundResumesOnlyOnReturnAndHonorsManualPause() {
        ads.start(ad, content);
        ads.pause();
        ad.onError(1, 1);
        assertEquals(CURRENT_STATE_PAUSE, content.getCurrentState());
        ads.resume();
        assertEquals(CURRENT_STATE_PLAYING, content.getCurrentState());
        content.onVideoPause();
        ads.start(ad, content);
        ad.onAutoCompletion();
        ads.pause();
        ads.resume();
        assertEquals(CURRENT_STATE_PAUSE, content.getCurrentState());
    }

    @Test public void cancelledDelayedAdCannotStartWhilePausedOrAfterScroll() {
        RequestListADVideoPlayer delayed = new RequestListADVideoPlayer(activity);
        ((FrameLayout) ad.getParent()).addView(delayed);
        assertTrue(delayed.setUpLazy("file:///ad.mp4", false, null, null, "ad"));
        ads.bind(delayed);
        ads.start(delayed, content);
        assertTrue(ads.keepRequest(delayed, 4));
        ads.pause();
        shadowOf(Looper.getMainLooper()).idleFor(2500, TimeUnit.MILLISECONDS);
        assertNull(GSYVideoADManager.instance().listener());
        assertEquals(View.VISIBLE, delayed.getVisibility());
        assertEquals(CURRENT_STATE_NORMAL, delayed.getCurrentState());
        assertFalse(ads.keepRequest(delayed, 5));
        ads.resume();
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(GSYVideoADManager.instance().listener());
        assertEquals(View.GONE, delayed.getVisibility());
        assertNull(GSYVideoManager.instance().listener());
    }
}
