package com.shuyu.gsyvideoplayer.compose.native_;

import android.content.Context;
import android.content.ContextWrapper;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import com.danikula.videocache.HttpProxyCacheServer;
import com.danikula.videocache.StorageUtils;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.view.SmallVideoTouch;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import tv.danmaku.ijk.media.exo2.ExoSourceManager;

import static org.junit.Assert.*;

/** 16.0.0: exercise Android control input and storage resolution in the real library. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerControlsTest {
    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
        androidx.appcompat.R.style.Theme_AppCompat);

    private static class Player extends StandardGSYVideoPlayer {
        final List<Long> seeks = new ArrayList<>();
        Player(Context context) {
            super(context);
            mHadPlay = true;
            mNeedLockFull = true;
        }
        @Override public long getDuration() { return 100_000L; }
        @Override public void seekTo(long position) { seeks.add(position); }
        void state(int state) { setStateAndUi(state); }
        void replaceSession() { invalidateBinding(); }
    }

    @After public void clear() { GSYVideoManager.changeManager(null); }

    @Test public void controlLabelsFollowStateWithoutReplacingHostText() {
        Player player = new Player(context);
        View start = player.findViewById(R.id.start);
        View full = player.findViewById(R.id.fullscreen);
        View lock = player.findViewById(R.id.lock_screen);
        assertEquals(context.getString(R.string.gsy_player_play), start.getContentDescription());
        player.setIfCurrentIsFullscreen(true);
        assertEquals(context.getString(R.string.gsy_player_exit_fullscreen), full.getContentDescription());
        player.state(Player.CURRENT_STATE_PLAYING);
        assertEquals(context.getString(R.string.gsy_player_pause), start.getContentDescription());
        assertTrue(lock.performClick());
        assertEquals(context.getString(R.string.gsy_player_unlock), lock.getContentDescription());
        assertTrue(lock.performClick());
        assertEquals(context.getString(R.string.gsy_player_lock), lock.getContentDescription());
        player.setIfCurrentIsFullscreen(false);
        assertEquals(context.getString(R.string.gsy_player_fullscreen), full.getContentDescription());
        player.state(Player.CURRENT_STATE_AUTO_COMPLETE);
        assertEquals(context.getString(R.string.gsy_player_replay), start.getContentDescription());
        player.state(Player.CURRENT_STATE_ERROR);
        assertEquals(context.getString(R.string.gsy_player_retry), start.getContentDescription());
        start.setContentDescription("Host action");
        player.state(Player.CURRENT_STATE_PLAYING);
        assertEquals("Host action", start.getContentDescription());
    }

    @Test public void keyboardAndAccessibilitySeekOnceWhileProgrammaticUpdatesDoNot() {
        Player player = new Player(context);
        GSYVideoManager.instance().setListener(player);
        SeekBar bar = player.findViewById(R.id.progress);
        bar.setProgress(15);
        assertTrue(player.seeks.isEmpty());
        bar.setKeyProgressIncrement(5);
        assertTrue(bar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
        assertEquals(Collections.singletonList(20_000L), player.seeks);
        Bundle args = new Bundle();
        args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 75f);
        assertTrue(bar.performAccessibilityAction(
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), args));
        assertEquals(Arrays.asList(20_000L, 75_000L), player.seeks);
    }

    @Test public void seekCommitsOnceAndNeverAfterCancelRebindOrOwnerTransfer() {
        Player player = new Player(context);
        GSYVideoManager.instance().setListener(player);
        SeekBar bar = player.findViewById(R.id.progress);
        player.onStartTrackingTouch(bar);
        bar.setProgress(30);
        player.onProgressChanged(bar, 30, true);
        assertTrue(player.seeks.isEmpty());
        player.onStopTrackingTouch(bar);
        assertEquals(Collections.singletonList(30_000L), player.seeks);
        player.onStartTrackingTouch(bar);
        bar.setProgress(80);
        dispatch(player, bar, MotionEvent.ACTION_CANCEL, 5, 5);
        player.onStopTrackingTouch(bar);
        player.onStartTrackingTouch(bar);
        player.replaceSession();
        player.onStopTrackingTouch(bar);
        player.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onClickSeekbar(String url, Object... args) { player.replaceSession(); }
        });
        player.onProgressChanged(bar, 70, true);
        player.setVideoAllCallBack(null);
        GSYVideoManager.instance().setListener(new Player(context));
        player.onProgressChanged(bar, 65, true);
        assertEquals(Collections.singletonList(30_000L), player.seeks);
    }

    @Test public void miniPlayerDistinguishesTapDragAndCancelAndClampsMargins() {
        Player player = new Player(context);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(120, 70);
        player.setLayoutParams(params);
        SmallVideoTouch touch = new SmallVideoTouch(player, 250, 170);
        View target = player.findViewById(R.id.thumb);
        List<View> taps = new ArrayList<>();
        target.setOnClickListener(taps::add);
        dispatch(touch, target, MotionEvent.ACTION_DOWN, 20, 20);
        dispatch(touch, target, MotionEvent.ACTION_UP, 20, 20);
        assertEquals(Collections.singletonList(target), taps);
        dispatch(touch, target, MotionEvent.ACTION_DOWN, 20, 20);
        dispatch(touch, target, MotionEvent.ACTION_MOVE, 500, 500);
        assertEquals(250, params.leftMargin);
        assertEquals(170, params.topMargin);
        dispatch(touch, target, MotionEvent.ACTION_UP, 20, 20);
        dispatch(touch, target, MotionEvent.ACTION_DOWN, 20, 20);
        dispatch(touch, target, MotionEvent.ACTION_CANCEL, 20, 20);
        dispatch(touch, target, MotionEvent.ACTION_UP, 20, 20);
        assertEquals(Collections.singletonList(target), taps);
    }

    private void dispatch(View.OnTouchListener listener, View target, int action, int x, int y) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, x, y, 0);
        try { listener.onTouch(target, event); }
        finally { event.recycle(); }
    }

    @Test public void nullSystemCacheNeverProducesARelativePathOrProbesAnExplicitRoot() {
        File data = new File(context.getDataDir(), "profile");
        Context missing = new ContextWrapper(context) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getExternalCacheDir() { throw new AssertionError("Scoped storage"); }
            @Override public File getDataDir() { return data; }
            @Override public File getCacheDir() { return null; }
        };
        assertEquals(new File(data, "cache/video-cache"), StorageUtils.getIndividualCacheDirectory(missing));
        assertEquals(new File(data, "cache/exo-v2").getAbsolutePath(), ExoSourceManager.getCachePath(missing, null));
        Context explicit = new ContextWrapper(context) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getCacheDir() { throw new AssertionError("Unexpected default lookup"); }
        };
        new HttpProxyCacheServer.Builder(explicit).cacheDirectory(data);
        assertEquals(new File(data, "exo-v2").getAbsolutePath(), ExoSourceManager.getCachePath(explicit, data));
    }
}
