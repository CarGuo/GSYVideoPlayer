package com.shuyu.gsyvideoplayer.compose.native_

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.activity.ComponentActivity
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.compose.common.activeLifecyclePlayer
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowChoreographer

/** 17.0.0. Exercise the clone owner, not just a controller with no View attached. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class GSYPlayerLifecyclePauseTest {
    @Test fun inlineAndFullscreenSharePauseIntentButAnotherRowDoesNot() {
        val paused = ShadowChoreographer.isPaused()
        ShadowChoreographer.setPaused(true)
        GSYVideoManager.changeManager(null)
        val lifecycle = Robolectric.buildActivity(ComponentActivity::class.java)
        lifecycle.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat)
        val activity = lifecycle.setup().get()
        val inline = StandardGSYVideoPlayer(activity)
        val other = StandardGSYVideoPlayer(activity)
        activity.setContentView(inline)
        val manager = GSYVideoManager.instance()
        val engine = ControllerSessionTest.Engine()
        val texture = SurfaceTexture(0)
        val surface = Surface(texture)
        try {
            manager.setEngineFactory { engine }
            inline.setShowFullAnimation(false)
            inline.setNeedOrientationUtils(false)
            assertTrue(inline.setUp("file:///one.mp4", false, "first"))
            inline.startPlayLogic()
            manager.setDisplay(surface)
            val session = checkNotNull(inline.controller)
            inline.activeLifecyclePlayer().onHostPause()
            assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, inline.currentState)
            assertFalse(session.state().requested)
            inline.activeLifecyclePlayer().onHostResume()
            assertTrue(session.state().requested)
            val full = checkNotNull(inline.startWindowFullscreen(activity, false, false))
            assertNotSame(full, inline)
            assertSame(full, inline.activeLifecyclePlayer())
            assertSame(other, other.activeLifecyclePlayer())
            assertSame(session, full.controller)
            inline.activeLifecyclePlayer().onHostPause()
            assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, full.currentState)
            assertFalse(session.state().requested)
            inline.activeLifecyclePlayer().onHostResume()
            assertTrue(session.state().requested)
            full.onVideoPause()
            inline.activeLifecyclePlayer().onHostPause()
            inline.activeLifecyclePlayer().onHostResume()
            assertFalse(session.state().requested)
            assertEquals(1, engine.items.size)
        } finally {
            inline.release()
            GSYVideoManager.releaseAllVideos()
            GSYVideoManager.changeManager(null)
            surface.release()
            texture.release()
            lifecycle.pause().stop().destroy()
            ShadowChoreographer.setPaused(paused)
        }
    }
}
