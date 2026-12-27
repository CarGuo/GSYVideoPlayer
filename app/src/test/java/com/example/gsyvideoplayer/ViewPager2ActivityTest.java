package com.example.gsyvideoplayer;

import android.app.Application;
import android.os.Looper;

import androidx.viewpager2.widget.ViewPager2;

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowMediaPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** 16.0.0：记录实际初始化的页，避免只检查选中位置而漏掉中间页串播和最终页未启动。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ViewPager2ActivityTest {
    private final List<Integer> prepared = new ArrayList<>();
    private ActivityController<ViewPager2Activity> screen;
    private ViewPager2 pager;

    @Before public void open() {
        ShadowMediaPlayer.setMediaInfoProvider(src -> new ShadowMediaPlayer.MediaInfo(12000, 100));
        GSYVideoManager manager = GSYVideoManager.instance();
        manager.setPlaybackFactories(SystemPlayerManager.class, null);
        manager.setPlayerInitSuccessListener((player, model) -> prepared.add(manager.getPlayPosition()));
        screen = Robolectric.buildActivity(ViewPager2Activity.class).setup();
        pager = screen.get().findViewById(R.id.view_pager2);
        checkPages(0);
    }

    @After public void close() {
        if (screen != null) screen.close();
        GSYVideoManager.changeManager(null);
        ShadowMediaPlayer.resetStaticState();
    }

    private void checkPages(Integer... positions) {
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
        assertEquals(Arrays.asList(positions), prepared);
    }

    @Test public void consecutiveSelectionsStartOnlyTheLastPage() {
        pager.setCurrentItem(1, false);
        pager.setCurrentItem(2, false);
        checkPages(0, 2);
    }

    @Test public void draggingAcrossTwoPagesWaitsForIdle() {
        assertTrue(pager.beginFakeDrag());
        pager.fakeDragBy(-pager.getHeight());
        checkPages(0);
        pager.fakeDragBy(-pager.getHeight());
        checkPages(0);
        pager.fakeDragBy(0);
        assertTrue(pager.endFakeDrag());
        checkPages(0, 2);
    }

    @Test public void pendingSwitchWaitsForForeground() {
        pager.setCurrentItem(1, false);
        screen.pause();
        checkPages(0);
        screen.resume();
        checkPages(0, 1);
    }
}
