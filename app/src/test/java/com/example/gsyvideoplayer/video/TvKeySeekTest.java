package com.example.gsyvideoplayer.video;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.KeyEvent;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.GSYVideoManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** 16.0.0: TV key previews must never outlive their playback or suppress normal progress. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class TvKeySeekTest {
    private ActivityController<Activity> host;
    private Player player;

    private static final class Player extends TvVideoPlayer {
        long duration = 104000;
        long preview = -1;
        long committed = -1;
        int commits;

        Player(Activity activity) { super(activity); }
        void play() {
            getGSYVideoManager().setListener(this);
            mCurrentState = CURRENT_STATE_PLAYING;
            mHadPlay = true;
        }
        void transferTo(Player next) {
            transferPlaybackTo(next);
            next.play();
        }
        boolean press(int key) {
            return onKeyDown(key, new KeyEvent(KeyEvent.ACTION_DOWN, key));
        }
        void checkProgress() {
            assertFalse(mHadSeekTouch || mTouchingProgressBar);
            setProgressAndTime(33, 0, 34320, duration, true);
            assertEquals(33, mProgressBar.getProgress());
        }
        @Override public long getDuration() { return duration; }
        @Override public long getCurrentPositionWhenPlaying() { return 26000; }
        @Override protected void showProgressDialog(float delta, String time, long position,
                                                   String total, long duration) {
            preview = position;
        }
        @Override protected void dismissProgressDialog() { preview = -1; }
        @Override public void seekTo(long position) {
            commits++;
            committed = position;
            super.seekTo(position);
        }
    }

    @Before public void setup() {
        host = Robolectric.buildActivity(Activity.class).setup();
        player = new Player(host.get());
        host.get().setContentView(player);
        player.play();
    }

    @After public void cleanup() {
        player.release();
        host.pause().stop().destroy();
        GSYVideoManager.changeManager(null);
    }

    private static void advance(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    @Test public void repeatedKeysPreviewOnlyAndCommitOnceAfterLastKey() {
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(30000, player.preview);
        advance(1000);
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(27400, player.preview);
        advance(1499);
        assertEquals(0, player.commits);
        advance(1);
        assertEquals(-1, player.preview);
        assertEquals(27400, player.committed);
        advance(2000);
        assertEquals(1, player.commits);
        player.checkProgress();
    }

    @Test public void sourceReplacementCannotReceiveOldSeekEvenOnTheSameView() {
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(player.setUp("https://example.invalid/next", false, "next"));
        assertEquals(-1, player.preview);
        player.play();
        advance(1600);
        assertEquals(0, player.commits);
        player.checkProgress();
    }

    @Test public void transferAndReturnCannotReviveAPreviousPreview() {
        Player next = new Player(host.get());
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        player.transferTo(next);
        assertEquals(-1, player.preview);
        next.transferTo(player);
        advance(1600);
        assertEquals(0, player.commits + next.commits);
        player.checkProgress();
    }

    @Test public void completionDuringPreviewDoesNotFreezeProgressOnReplay() {
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        player.onAutoCompletion();
        assertEquals(-1, player.preview);
        advance(1600);
        player.play();
        player.checkProgress();
        assertEquals(0, player.commits);
    }

    @Test public void pauseDetachAndUnknownDurationNeverCommit() {
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        player.onVideoPause();
        assertEquals(-1, player.preview);
        player.play();
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_LEFT));
        player.duration = 0;
        advance(1600);
        assertEquals(-1, player.preview);
        assertFalse(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        player.duration = 104000;
        assertTrue(player.press(KeyEvent.KEYCODE_DPAD_RIGHT));
        host.get().setContentView(new FrameLayout(host.get()));
        assertEquals(-1, player.preview);
        advance(1600);
        assertEquals(0, player.commits);
        player.checkProgress();
    }
}
