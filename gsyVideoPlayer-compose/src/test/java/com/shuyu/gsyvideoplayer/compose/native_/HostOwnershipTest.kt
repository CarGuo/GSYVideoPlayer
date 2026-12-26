package com.shuyu.gsyvideoplayer.compose.native_

import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.view.ContextThemeWrapper
import androidx.appcompat.app.AppCompatActivity
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class HostOwnershipTest {
    private val controller = GSYPlayerController()
    private val context get() = ContextThemeWrapper(
        RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat
    )

    private class Host(context: Context) : GSYComposeHostPlayer(context) {
        var releaseCount = 0
        var speedReads = 0
        var starts = 0
        override fun startPlayLogic() { starts++ }
        var bridge: GSYVideoViewBridge? = null
        override fun getGSYVideoManager(): GSYVideoViewBridge = bridge ?: super.getGSYVideoManager()
        override fun getNetSpeed(): Long = 1023L + ++speedReads
        override fun release() { releaseCount++ }
        fun copyHooksTo(other: Host) = cloneParams(this, other)
    }

    @After fun tearDown() {
        controller.dispose()
        shadowOf(Looper.getMainLooper()).idle()
        GSYVideoManager.changeManager(null)
    }

    @Test fun fullscreenFindsOnlyTheOwningActivityThroughPublicWrappers() {
        val owner = Robolectric.buildActivity(AppCompatActivity::class.java).get()
        val wrapped = ContextWrapper(ContextThemeWrapper(owner, androidx.appcompat.R.style.Theme_AppCompat))
        assertSame(owner, CommonUtil.getActivityContext(wrapped))
        assertSame(owner, CommonUtil.getAppCompActivity(wrapped))
        assertNull(CommonUtil.getActivityNestWrapper(context))
        assertFalse(CommonUtil.isEdgeToEdgeEnabled(context))
        CommonUtil.hideSupportActionBar(context, true, true)
        CommonUtil.showSupportActionBar(context, true, true)
        CommonUtil.showNavKey(context, 0)
    }

    @Test fun detachRetainsOwnershipUntilDisposeAndRejectsCommands() {
        val host = Host(context)
        controller.attachHost(host)
        controller.detachHost()
        assertNull(controller.withHost { it })
        assertEquals(0, host.releaseCount)
        controller.dispose()
        controller.dispose()
        assertEquals(1, host.releaseCount)
    }

    @Test fun backgroundedAutoStartIsDeferredAndManualPauseCancelsIt() {
        val host = Host(context)
        controller.attachHost(host)
        controller.setUp("file:///clip.mp4", autoPlay = true)
        controller.onHostPause()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, host.starts)
        controller.onHostResume()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, host.starts)
        controller.setUp("file:///next.mp4", autoPlay = true)
        controller.onHostPause()
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause()
        controller.onHostResume()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, host.starts)
    }

    @Test fun activeCloneReceivesCommandsAndOnlyItForwardsSeek() {
        val inline = Host(context)
        val fullscreen = Host(context)
        controller.attachHost(inline)
        controller.setUp("file:///clip.mp4")
        inline.copyHooksTo(fullscreen)
        var seekEvents = 0
        inline.setSeekCompleteHook { seekEvents++ }
        GSYVideoManager.instance().setListener(fullscreen)
        assertSame(fullscreen, controller.withHost { it })
        inline.onSeekComplete()
        fullscreen.onSeekComplete()
        assertEquals(1, seekEvents)
        GSYVideoManager.instance().setListener(inline)
        assertSame(inline, controller.withHost { it })
        fullscreen.onSeekComplete()
        inline.onSeekComplete()
        assertEquals(2, seekEvents)
        controller.detachHost()
        inline.onSeekComplete()
        assertEquals(2, seekEvents)
    }

    @Test fun samplesNetSpeedOnceAndReadsBoundManagerCache() {
        val host = Host(context)
        val fallback = host.gsyVideoManager
        val bridge = GSYVideoViewBridge::class.java
        host.bridge = Proxy.newProxyInstance(bridge.classLoader, arrayOf(bridge)) { _, method, args ->
            if (method.name == "isCacheFile") true else method.invoke(fallback, *(args ?: emptyArray()))
        } as GSYVideoViewBridge
        controller.attachHost(host)
        val snapshot = controller.snapshot.value
        assertEquals(1, host.speedReads)
        assertEquals(1024L, snapshot.netSpeed)
        assertEquals(CommonUtil.getTextSpeed(1024L), snapshot.netSpeedText)
        assertTrue(snapshot.isCacheReady)
    }

    @Test fun absentCodesDifferFromExplicitZeroAndLegacyPair() {
        val missing = GSYPlayerEvent.Error.fromCallback(arrayOf<Any?>("title", null))
        val zero = GSYPlayerEvent.Error.fromCallback(arrayOf<Any?>("title", null, 0, 0))
        assertFalse(missing.hasBackendCodes)
        assertTrue(zero.hasBackendCodes)
        assertEquals(GSYPlayerEvent.Error(17, -4), GSYPlayerEvent.Error.fromCallback(arrayOf(17, -4)))
    }

    @Test fun smallVolumeDeltasAccumulateAndClamp() {
        var delta = 0f
        repeat(20) { delta -= 5f }
        assertEquals(9, volumeAfterDrag(5, 15, delta, 1080))
        assertEquals(15, volumeAfterDrag(14, 15, delta, 1080))
        assertEquals(0, volumeAfterDrag(1, 15, -delta, 1080))
    }

    @Test fun detachPausesInlineHostWithoutReleasing() {
        var paused = 0
        val host = object : GSYComposeHostPlayer(context) {
            var releases = 0
            override fun release() { releases++ }
            override fun onHostPause() { paused++ }
        }
        controller.attachHost(host)
        controller.detachHost()
        assertEquals(1, paused)
        assertEquals(0, host.releases)
        controller.dispose()
        assertEquals(1, host.releases)
    }

    @Test fun audioFocusDuckingKeepsPlayingByDefaultAndOptionBuilderAppliesTagFirst() {
        val owner = context
        val player = com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer(owner)
        var canSetUpSawTag: String? = null
        val tagged = object : com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer(owner) {
            override fun canSetUp(): Boolean {
                canSetUpSawTag = mPlayTag
                return true
            }
        }
        com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder()
            .setPlayTag("row-tag")
            .setPlayPosition(7)
            .build(tagged)
        assertEquals("row-tag", canSetUpSawTag)
        assertFalse(player.isPauseWhenAudioDucked)
        player.setPauseWhenAudioDucked(true)
        assertTrue(player.isPauseWhenAudioDucked)
        player.release()
    }
}
