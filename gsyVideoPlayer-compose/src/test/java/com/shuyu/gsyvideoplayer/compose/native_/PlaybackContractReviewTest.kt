package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.ContextThemeWrapper
import androidx.media3.common.Player
import com.danikula.videocache.file.FileCache
import com.shuyu.gsyvideoplayer.GSYVideoADManager
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.cast.CastCapability
import com.shuyu.gsyvideoplayer.cast.CastDevice
import com.shuyu.gsyvideoplayer.cast.CastProvider
import com.shuyu.gsyvideoplayer.cast.CastSession
import com.shuyu.gsyvideoplayer.cast.CastState
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.utils.RawDataSourceProvider
import com.shuyu.gsyvideoplayer.utils.StreamDataSourceProvider
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer
import tv.danmaku.ijk.media.player.IMediaPlayer
import java.io.RandomAccessFile
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit

/** v15 评审。断言面向期望行为。基线应暴露缺陷，修复后原断言应转绿。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class PlaybackContractReviewTest {
    @get:Rule val temp = TemporaryFolder()
    private val main get() = shadowOf(Looper.getMainLooper())
    private val context get() = ContextThemeWrapper(
        RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat
    )
    private val controller = GSYPlayerController()
    private val a = "file:///a.mp4"
    private val b = "file:///b.mp4"

    // 仅拦截启动边界，不触发网络、音频、原生解码或设备操作。
    private class Host(context: Context) : GSYComposeHostPlayer(context) {
        var starts = 0
        var resumes = 0
        var focusReleases = 0
        fun handOffTo(next: Host) = transferPlaybackTo(next)
        override fun releaseVideos() {
            focusReleases++
            super.releaseVideos()
        }
        var afterPrepared = 0
        override fun startAfterPrepared() { afterPrepared++ }
        var bridge: GSYVideoViewBridge? = null
        override fun getGSYVideoManager(): GSYVideoViewBridge = bridge ?: super.getGSYVideoManager()
        override fun onVideoResume(seek: Boolean) {
            resumes++
            super.onVideoResume(seek)
        }
        fun simulateState(value: Int) { mCurrentState = value }
        override fun startPlayLogic() { starts++ }
        override fun startPrepare() { starts++ }
        fun prepareLazy() = prepareVideo()
        fun networkChanged() { mNetChanged = true }
    }

    @After fun tearDown() {
        GSYVideoADManager.instance().setListener(null)
        controller.dispose()
        main.idle()
        GSYVideoManager.changeManager(null)
    }

    @Test fun latestSetupControlsAutoPlay() {
        val view = Host(context)
        controller.attachHost(view)
        controller.setUp(a, autoPlay = true)
        controller.setUp(b, autoPlay = false)
        main.idle()
        assertEquals(0, view.starts)
    }

    @Test fun releaseCancelsAutoPlay() {
        val view = Host(context)
        controller.attachHost(view)
        controller.setUp(a, autoPlay = true)
        controller.release()
        main.idle()
        assertEquals(0, view.starts)
    }

    @Test fun reusedHostResumesSampling() {
        val view = Host(context)
        controller.attachHost(view)
        controller.setUp(a)
        controller.release()
        controller.setUp(b)
        view.setSpeed(1.5f)
        main.idleFor(550, TimeUnit.MILLISECONDS)
        assertEquals(1.5f, controller.snapshot.value.speed, 0f)
    }

    @Suppress("DEPRECATION")
    @Test fun composePreservesBackendError() {
        val view = Host(context)
        controller.attachHost(view)
        controller.setUp(a)
        var result: Pair<Int, Int>? = null
        controller.setOnError { what, extra -> result = what to extra }
        view.onError(2004, -17)
        assertEquals(2004 to -17, result)
    }

    @Test fun lazySetupPreservesHeaders() {
        val headers = hashMapOf("X-Example" to "A")
        val view = Host(context)
        assertTrue(view.setUpLazy(a, false, null, headers, "test"))
        view.prepareLazy()
        assertEquals("A", headers["X-Example"])
        assertEquals("A", view.mapHeadData["X-Example"])
    }

    @Test fun remoteReasonIsNotEndOfMedia() {
        val player = IjkExo2MediaPlayer(context)
        var completions = 0
        player.setOnCompletionListener { completions++ }
        player.onPlaybackStateChanged(Player.STATE_READY)
        player.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
        assertEquals(0, completions)
    }

    @Test fun lossOfFocusIsNotBuffering() {
        val player = IjkExo2MediaPlayer(context)
        var buffers = 0
        player.setOnInfoListener { _, what, _ ->
            if (what == IMediaPlayer.MEDIA_INFO_BUFFERING_START) buffers++
            true
        }
        player.onPlaybackStateChanged(Player.STATE_READY)
        player.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        assertEquals(0, buffers)
    }

    @Test fun rawReadsLastByte() {
        val file = temp.newFile("raw.bin")
        file.writeBytes(byteArrayOf(10, 20, 30))
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        AssetFileDescriptor(pfd, 0, 3).use { descriptor ->
            val raw = RawDataSourceProvider(descriptor)
            val out = ByteArray(1)
            assertEquals(3L, raw.size)
            assertEquals(1, raw.readAt(2, out, 0, 1))
            assertEquals(30, out[0].toInt())
            assertEquals(-1, raw.readAt(3, out, 0, 1))
        }
    }

    @Test fun streamHonorsAbsoluteOffset() {
        val provider = StreamDataSourceProvider(byteArrayOf(10, 20, 30).inputStream().buffered())
        val out = ByteArray(1)
        assertEquals(1, provider.readAt(2, out, 0, 1))
        assertEquals(30, out[0].toInt())
        assertEquals(1, provider.readAt(0, out, 0, 1))
        assertEquals(10, out[0].toInt())
    }

    @Test fun cacheLengthDoesNotWrap() {
        val file = temp.newFile("sparse.bin")
        val boundary = 1L shl 31
        RandomAccessFile(file, "rw").use { it.setLength(boundary) }
        val cache = FileCache(file)
        try {
            assertEquals(boundary, cache.available())
        } finally {
            cache.close()
        }
    }

    @Test fun adResumeReachesOnlyAd() {
        val content = Host(context)
        val ad = Host(context)
        GSYVideoManager.instance().setListener(content)
        GSYVideoADManager.instance().setListener(ad)
        GSYVideoADManager.onResume(false)
        assertEquals(1 to 0, ad.resumes to content.resumes)
    }

    private class RecordingManager : GSYVideoBaseManager() {
        init { init() }
        var appliedSpeed = 1f
        var position = 10000L
        override fun getCurrentPosition() = position
        override fun seekTo(time: Long) { position = time }
        override fun setSpeed(speed: Float, soundTouch: Boolean) { appliedSpeed = speed }
    }

    @Test fun bindingListNeighbourPreservesSpeed() {
        val shared = RecordingManager()
        val playing = Host(context).apply { bridge = shared }
        val neighbour = Host(context).apply { bridge = shared }
        shared.setListener(playing)
        playing.simulateState(GSYVideoView.CURRENT_STATE_PLAYING)
        playing.setSpeed(1.5f)
        assertEquals(1.5f, shared.appliedSpeed, 0f)
        GSYVideoOptionBuilder().setUrl(b).build(neighbour)
        assertEquals(1.5f, shared.appliedSpeed, 0f)
    }

    @Test fun pausedSeekSurvivesResume() {
        val manager = RecordingManager()
        val view = Host(context).apply { bridge = manager }
        manager.setListener(view)
        view.simulateState(GSYVideoView.CURRENT_STATE_PLAYING)
        view.onVideoPause()
        view.seekTo(60000L)
        assertEquals(60000L, manager.position)
        view.onVideoResume()
        assertEquals(60000L, manager.position)
    }

    @Test fun bufferingTogglePauses() {
        val view = Host(context)
        controller.attachHost(view)
        view.simulateState(GSYVideoView.CURRENT_STATE_PLAYING_BUFFERING_START)
        controller.togglePlayPause()
        assertEquals(GSYVideoView.CURRENT_STATE_PAUSE, view.currentState)
    }

    @Test fun releasedViewDoesNotRetryAfterNetworkChange() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val view = Host(ContextThemeWrapper(activity.get(), androidx.appcompat.R.style.Theme_AppCompat))
            activity.get().setContentView(view)
            view.setUp(a, false, "A")
            GSYVideoManager.instance().setListener(view)
            view.networkChanged()
            view.onError(100, -17)
            view.release()
            main.idleFor(550, TimeUnit.MILLISECONDS)
            assertEquals(0, view.starts)
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test fun releasedDuringPreparedMustNotStart() {
        val view = Host(context)
        view.setUp(a, false, "A")
        GSYVideoManager.instance().setListener(view)
        var callbacks = 0
        view.setVideoAllCallBack(object : GSYSampleCallBack() {
            override fun onPrepared(url: String?, vararg objects: Any?) {
                callbacks++
                view.release()
            }
        })
        view.simulateState(GSYVideoView.CURRENT_STATE_PREPAREING)
        view.onPrepared()
        assertEquals(1, callbacks)
        assertEquals(0, view.afterPrepared)
    }

    @Test fun pendingPermanentFocusLossFollowsWindowHandoff() {
        val manager = GSYVideoManager.instance()
        val old = Host(context)
        val full = Host(context)
        manager.setListener(old)
        old.onAudioFocusLoss()
        old.handOffTo(full)
        manager.setListener(full)
        main.idle()
        assertEquals(0, old.focusReleases)
        assertEquals(1, full.focusReleases)
    }

    @Test fun staleFocusLossCannotReleaseNextPlayer() {
        val manager = GSYVideoManager.instance()
        val old = Host(context)
        val next = Host(context)
        manager.setListener(old)
        old.onAudioFocusLoss()
        manager.setListener(next)
        main.idle()
        assertTrue("新播放器应继续绑定", manager.listener() === next)
    }

    @Test fun latestCastConnectionWins() {
        val cap = CastCapability.getInstance()
        val callbacks = mutableListOf<CastProvider.ConnectCallback>()
        val sessions = mutableListOf<CastSession>()
        val released = mutableListOf<String>()
        val provider = object : CastProvider {
            override fun getProtocol() = "review"
            override fun startDiscovery(c: Context, l: CastProvider.DiscoveryListener) = Unit
            override fun stopDiscovery() = Unit
            override fun connect(device: CastDevice, cb: CastProvider.ConnectCallback): CastSession {
                callbacks.add(cb)
                val type = CastSession::class.java
                val session = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, m, args ->
                    when (m.name) {
                        "getState" -> CastState.CONNECTING
                        "equals" -> proxy === args?.firstOrNull()
                        "hashCode" -> System.identityHashCode(proxy)
                        "toString" -> device.id
                        "release" -> { released.add(device.id); null }
                        else -> null
                    }
                } as CastSession
                sessions.add(session)
                return session
            }
        }
        cap.registerProvider(provider)
        try {
            for (id in listOf("A", "B")) {
                cap.connect(CastDevice(id, id, "local", 0, provider.protocol, null), null)
            }
            callbacks[1].onConnected(sessions[1])
            callbacks[0].onConnected(sessions[0])
            main.idle()
            assertSame(sessions[1], cap.activeSession)
            assertEquals(listOf("A"), released)
        } finally {
            cap.disconnect()
            cap.unregisterProvider(provider.protocol)
        }
    }

    // 正常路径对照。避免因完全屏蔽回调而出现假通过。
    @Test fun controlAutoPlayStartsOnce() {
        val view = Host(context)
        controller.attachHost(view)
        controller.setUp(a, autoPlay = true)
        main.idle()
        assertEquals(1, view.starts)
    }

    @Test fun controlTrueEndCompletesOnce() {
        val player = IjkExo2MediaPlayer(context)
        var completions = 0
        player.setOnCompletionListener { completions++ }
        player.onPlaybackStateChanged(Player.STATE_READY)
        player.onPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(1, completions)
    }
}
