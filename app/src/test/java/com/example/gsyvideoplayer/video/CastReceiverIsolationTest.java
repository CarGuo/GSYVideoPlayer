package com.example.gsyvideoplayer.video;

import android.app.Application;
import android.content.Context;
import android.view.ContextThemeWrapper;

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** 16.0.0：接收窗口销毁时不能通过继承的 releaseVideos 误关发送端或下一个接收窗口。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class CastReceiverIsolationTest {
    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            androidx.appcompat.R.style.Theme_AppCompat);

    @After public void cleanup() {
        GSYVideoManager.changeManager(null);
    }

    @Test public void closingOneReceiverDoesNotReleaseEitherPeer() {
        StandardGSYVideoPlayer sender = new StandardGSYVideoPlayer(context);
        sender.getGSYVideoManager().setListener(sender);
        CastReceiverPlayer first = new CastReceiverPlayer(context);
        CastReceiverPlayer second = new CastReceiverPlayer(context);
        first.getGSYVideoManager().setListener(first);
        second.getGSYVideoManager().setListener(second);
        first.release();
        assertNull(first.getGSYVideoManager().listener());
        assertSame(sender, sender.getGSYVideoManager().listener());
        assertSame(second, second.getGSYVideoManager().listener());
    }
}
