package com.shuyu.gsyvideoplayer.compose.native_;

import android.app.Activity;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.Map;

import static android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
import static org.junit.Assert.*;

/** 16.0.0: playback follows its output without claiming the host's screen-on requests. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackScreenOnTest {
    private static class Manager extends GSYVideoBaseManager {
        Manager() { init(); }
        void releaseActive() { releaseCurrentPlayback(); }
    }

    private static class Host extends StandardGSYVideoPlayer {
        private final Manager manager;

        Host(Activity activity, Manager manager) {
            super(activity);
            this.manager = manager;
            setMuteWhenInline(true);
        }

        @Override public GSYVideoViewBridge getGSYVideoManager() { return manager; }
        @Override protected void releaseVideos() { manager.releaseActive(); }
        @Override protected void prepareSource(GSYVideoViewBridge bridge, Map<String, String> headers) {
            // Exercise the real preparation and release paths without creating a native decoder.
        }

        void start() {
            assertTrue(setUp("file:///sample.mp4", false, "sample"));
            startPlayLogic();
            assertSame(this, manager.listener());
        }

        void moveTo(Host target) {
            target.mCurrentState = mCurrentState;
            transferPlaybackTo(target);
            manager.setListener(target);
        }
    }

    private static Activity activity() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        return activity;
    }

    private static boolean windowKeepsScreenOn(Activity owner) {
        return (owner.getWindow().getAttributes().flags & FLAG_KEEP_SCREEN_ON) != 0;
    }

    @Test public void playingCallbackHandsOffTheRemainingStartWorkExactlyOnce() {
        Activity from = activity();
        Activity to = activity();
        class Playback extends Manager {
            int starts, seeks;
            long position;
            @Override public void start() { starts++; }
            @Override public void seekTo(long time) { position = time; seeks++; }
        }
        Playback playback = new Playback();
        class Window extends Host {
            Window next;
            int watches;
            Window(Activity activity) { super(activity, playback); }
            @Override protected void setStateAndUi(int state) {
                super.setStateAndUi(state);
                if (state == CURRENT_STATE_PLAYING && next != null) moveTo(next);
            }
            @Override protected void listenerNetWorkState() { watches++; }
            boolean started() { return mHadPlay; }
        }
        Window source = new Window(from);
        Window target = new Window(to);
        from.setContentView(source);
        to.setContentView(target);
        source.next = target;
        source.start();
        source.setSeekOnStart(1250);
        source.onPrepared();
        assertSame(target, playback.listener());
        assertEquals(1, playback.starts);
        assertEquals(1, playback.seeks);
        assertEquals(1250, playback.position);
        assertFalse(source.started());
        assertTrue(target.started());
        assertEquals(0, source.watches);
        assertEquals(1, target.watches);
        source.release();
        target.release();
    }

    @Test public void transferBetweenActivitiesMovesTheRequestAndDoesNotClearTheTargetWindow() {
        Activity from = activity();
        Activity to = activity();
        to.getWindow().addFlags(FLAG_KEEP_SCREEN_ON);
        Manager manager = new Manager();
        Host original = new Host(from, manager);
        Host target = new Host(to, manager);
        from.setContentView(original);
        to.setContentView(target);
        original.start();
        assertTrue(original.getKeepScreenOn());
        original.moveTo(target);
        assertFalse(original.getKeepScreenOn());
        assertFalse(windowKeepsScreenOn(from));
        assertTrue(target.getKeepScreenOn());
        original.release();
        assertSame(target, manager.listener());
        assertTrue(target.getKeepScreenOn());
        target.release();
        assertFalse(target.getKeepScreenOn());
        assertTrue(windowKeepsScreenOn(to));
        assertNull(manager.listener());
    }

    @Test public void hostViewKeepsItsOwnFlagOnBothSidesOfAHandoff() {
        Activity from = activity();
        Activity to = activity();
        Manager manager = new Manager();
        Host pinned = new Host(from, manager);
        Host regular = new Host(to, manager);
        from.setContentView(pinned);
        to.setContentView(regular);
        pinned.setKeepScreenOn(true);
        pinned.start();
        pinned.moveTo(regular);
        assertTrue(pinned.getKeepScreenOn());
        assertTrue(regular.getKeepScreenOn());
        regular.moveTo(pinned);
        assertFalse(regular.getKeepScreenOn());
        pinned.release();
        pinned.release();
        assertTrue(pinned.getKeepScreenOn());
        assertFalse(windowKeepsScreenOn(to));
    }

    @Test public void independentStreamsInOneActivityReleaseOnlyTheirOwnRequests() {
        Activity owner = activity();
        FrameLayout root = new FrameLayout(owner);
        owner.setContentView(root);
        Host first = new Host(owner, new Manager());
        Host second = new Host(owner, new Manager());
        root.addView(first);
        root.addView(second);
        first.start();
        second.start();
        assertTrue(first.getKeepScreenOn());
        assertTrue(second.getKeepScreenOn());
        first.release();
        assertFalse(first.getKeepScreenOn());
        assertTrue(second.getKeepScreenOn());
        assertSame(second, second.getGSYVideoManager().listener());
        second.release();
        assertFalse(second.getKeepScreenOn());
        assertFalse(windowKeepsScreenOn(owner));
    }

    @Test public void ownerCanAddOrWithdrawItsViewRequestDuringPlayback() {
        Activity owner = activity();
        Host player = new Host(owner, new Manager());
        owner.setContentView(player);
        player.start();
        player.setKeepScreenOn(true);
        player.release();
        assertTrue(player.getKeepScreenOn());
        player.start();
        player.setKeepScreenOn(false);
        assertTrue(player.getKeepScreenOn());
        player.release();
        assertFalse(player.getKeepScreenOn());
    }

    @Test public void movingAnIdleOutputDoesNotCopyTheHostsScreenPreference() {
        Manager manager = new Manager();
        Host idle = new Host(activity(), manager);
        Host target = new Host(activity(), manager);
        idle.setKeepScreenOn(true);
        idle.moveTo(target);
        assertTrue(idle.getKeepScreenOn());
        assertFalse(target.getKeepScreenOn());
        target.release();
    }

    @Test public void aHostWindowRequestMadeDuringPlaybackSurvivesCompletion() {
        Activity owner = activity();
        Host host = new Host(owner, new Manager());
        owner.setContentView(host);
        host.start();
        assertTrue(host.getKeepScreenOn());
        owner.getWindow().addFlags(FLAG_KEEP_SCREEN_ON);
        host.onAutoCompletion();
        assertFalse(host.getKeepScreenOn());
        host.release();
        assertTrue(windowKeepsScreenOn(owner));
    }
}
