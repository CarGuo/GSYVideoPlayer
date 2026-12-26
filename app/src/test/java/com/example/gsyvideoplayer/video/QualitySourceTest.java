package com.example.gsyvideoplayer.video;

import android.app.Application;
import android.content.Context;
import android.os.Looper;
import android.view.ContextThemeWrapper;

import com.example.gsyvideoplayer.model.SwitchVideoModel;
import com.shuyu.gsyvideoplayer.GSYVideoManager;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 16.0.0: rendition selection must commit with the accepted media and its own headers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class QualitySourceTest {
    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            androidx.appcompat.R.style.Theme_AppCompat);
    private final SwitchVideoModel a = new SwitchVideoModel("A", "https://a.invalid");
    private final SwitchVideoModel b = new SwitchVideoModel("B", "https://b.invalid");

    private static class Sample extends SampleVideo {
        boolean blocked;
        int starts;
        String lastUrl;
        Sample(Context context) { super(context); }
        @Override public boolean canSetUp() { return !blocked; }
        @Override public void startPlayLogic() { starts++; lastUrl = mUrl; }
        void play() {
            getGSYVideoManager().setListener(this);
            mCurrentState = CURRENT_STATE_PLAYING;
        }
    }

    @After public void cleanup() { GSYVideoManager.changeManager(null); }

    @Test public void rejectedSelectionAndCallerMutationCannotReplaceCurrentList() {
        Sample player = new Sample(context);
        assertTrue(player.setUp(Arrays.asList(a, b), false, "one"));
        player.play();
        player.blocked = true;
        assertFalse(player.setUp(Collections.singletonList(a), false, "two"));
        player.switchQuality(1);
        assertEquals(0, player.starts);
        b.setUrl("https://different.invalid");
        player.blocked = false;
        player.switchQuality(1);
        assertEquals("https://b.invalid", player.lastUrl);
        assertTrue(player.setUp(Collections.singletonList(a), false, "three"));
        player.release();
        shadowOf(Looper.getMainLooper()).idleFor(550, TimeUnit.MILLISECONDS);
        assertEquals(1, player.starts);
    }

    @Test public void smartCandidateCannotBorrowActiveCredentials() {
        SmartPickVideo player = new SmartPickVideo(context);
        player.setMapHeadData(Collections.singletonMap("X-Fixture", "A"));
        assertTrue(player.setUp(Arrays.asList(a, b), false, "one"));
        assertEquals("A", player.headersForSource(a.getUrl()).get("X-Fixture"));
        assertTrue(player.headersForSource(b.getUrl()).isEmpty());
        player.setMapHeadData(Collections.singletonMap("X-Fixture", "B"));
        assertFalse(player.setUp(Collections.emptyList(), false, "two"));
        assertEquals("A", player.getMapHeadData().get("X-Fixture"));
        assertTrue(player.setUp("https://d.invalid", false, "three"));
        assertTrue(player.getMapHeadData().isEmpty());
        player.release();
    }
}
