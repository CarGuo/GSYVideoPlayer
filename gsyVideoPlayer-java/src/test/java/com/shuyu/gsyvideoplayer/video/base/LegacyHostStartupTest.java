package com.shuyu.gsyvideoplayer.video.base;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.os.Looper;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.utils.Debuger;
import com.shuyu.gsyvideoplayer.utils.FileUtils;
import com.shuyu.gsyvideoplayer.utils.GSYAudioFocusManagerTest;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.File;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLog;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Run in a host package outside utils to enforce the old public access boundary. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyHostStartupTest {
    @Test public void legacyHelperConstructionIsSideEffectFreeAfterHostConfiguration() {
        boolean originalDebug = Debuger.getDebugMode();
        int originalRender = GSYVideoType.getRenderType();
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity host = controller.get();
            AudioManager audio = (AudioManager)host.getSystemService(Context.AUDIO_SERVICE);
            File folder = new File(FileUtils.getAppPath(FileUtils.NAME));
            boolean existed = folder.exists();
            int flags = host.getWindow().getAttributes().flags;
            GSYVideoType.setRenderType(GSYVideoType.SURFACE);
            Debuger.enable();
            ShadowLog.clear();
            // 15/16 clients could construct these static helpers. Linking them must not
            // reset application settings, initialize storage or start audio diagnostics.
            new CommonUtil();
            new Debuger();
            new FileUtils();
            new GSYVideoType();
            new GSYAudioFocusManagerTest();
            assertEquals(flags,host.getWindow().getAttributes().flags);
            assertTrue(Debuger.getDebugMode());
            assertEquals(existed,folder.exists());
            assertEquals(GSYVideoType.SURFACE,GSYVideoType.getRenderType());
            assertNull(shadowOf(audio).getLastAudioFocusRequest());
            assertTrue(ShadowLog.getLogsForTag("GSYVideoPlayer").isEmpty());
        } finally {
            GSYVideoType.setRenderType(originalRender);
            if (originalDebug) Debuger.enable(); else Debuger.disable();
        }
    }

    @Test public void exitingFullscreenBeforePlayRestoresTheUnstartedPreviewAndConsumesBackOnce() {
        GSYVideoManager.changeManager(null);
        GSYVideoManager.instance().setEngineFactory(context -> {
            throw new AssertionError("Preview navigation must not open a decoder");
        });
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity host = controller.get();
            host.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
            FrameLayout row = new FrameLayout(host);
            host.setContentView(row);
            StandardGSYVideoPlayer preview = new StandardGSYVideoPlayer(host);
            row.addView(preview);
            preview.setNeedOrientationUtils(false);
            preview.setShowFullAnimation(false);
            assertTrue(preview.setUp("https://example.org/preview.mp4",false,"Preview"));
            GSYVideoView inline = preview;
            assertFalse(inline.backFromFull(host));
            GSYVideoView full = preview.startWindowFullscreen(host,false,false);
            assertNotNull(full);
            assertSame(full,preview.getFullWindowPlayer());
            assertTrue(full.backFromFull(host));
            shadowOf(Looper.getMainLooper()).idleFor(32,TimeUnit.MILLISECONDS);
            assertNull(preview.getFullWindowPlayer());
            assertFalse(inline.backFromFull(host));
            assertEquals(GSYVideoView.CURRENT_STATE_NORMAL,inline.getCurrentState());
            assertEquals("Preview",preview.getTitleTextView().getText().toString());
            assertSame(row,preview.getParent());
            inline.release();
        } finally {
            GSYVideoManager.releaseAllVideos();
            GSYVideoManager.changeManager(null);
        }
    }
}
