package com.shuyu.gsyvideoplayer.compose.native_;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class FullscreenExitTest {
    public static class Host extends StandardGSYVideoPlayer {
        public Host(Context context) { super(context); }
        public Host(Context context, Boolean full) { super(context, full); }
        void exitFullscreen() { clearFullscreenLayout(); }
    }

    @After public void clear() { GSYVideoManager.changeManager(null); }

    @Test public void releaseAtExitStartMiddleAndAfterAnimationRestoresWindowOnce() {
        for (int delay : new int[]{0, 200, 410}) checkExit(delay, false);
    }

    @Test public void cloneReleaseRespectsAlreadyFullscreenActivity() {
        checkExit(200, true);
    }

    private void checkExit(int delayMs, boolean releaseClone) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        int full = WindowManager.LayoutParams.FLAG_FULLSCREEN;
        if (releaseClone) activity.getWindow().addFlags(full);
        View decor = activity.getWindow().getDecorView();
        int before = View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        decor.setSystemUiVisibility(before);
        Host host = new Host(activity);
        activity.setContentView(host);
        host.setUp("file:///sample.mp4", false, "fullscreen");
        host.setNeedOrientationUtils(false);
        host.setRotateViewAuto(false);
        host.setShowFullAnimation(false);
        host.setHideKey(true);
        AtomicInteger exits = new AtomicInteger();
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onQuitFullscreen(String url, Object... objects) { exits.incrementAndGet(); }
        });
        GSYBaseVideoPlayer clone = host.startWindowFullscreen(activity, false, true);
        assertNotNull(clone);
        assertSame(clone, activity.findViewById(clone.getId()));
        assertEquals(full, activity.getWindow().getAttributes().flags & full);
        assertNotEquals(before, decor.getSystemUiVisibility());
        host.setShowFullAnimation(true);
        host.exitFullscreen();
        shadowOf(Looper.getMainLooper()).idleFor(delayMs, TimeUnit.MILLISECONDS);
        if (delayMs < 400) assertEquals(0, exits.get());
        if (releaseClone) clone.release();
        host.release();
        shadowOf(Looper.getMainLooper()).idleFor(550, TimeUnit.MILLISECONDS);
        assertNull(activity.findViewById(clone.getId()));
        assertEquals(before, decor.getSystemUiVisibility());
        assertEquals(releaseClone ? full : 0, activity.getWindow().getAttributes().flags & full);
        assertEquals(1, exits.get());
    }
}
