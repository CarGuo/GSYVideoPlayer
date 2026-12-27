package com.shuyu.gsyvideoplayer.compose.native_

import android.content.Context
import android.os.Looper
import android.os.Message
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.cache.ICacheManager
import com.shuyu.gsyvideoplayer.model.GSYModel
import com.shuyu.gsyvideoplayer.model.VideoOptionModel
import com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import tv.danmaku.ijk.media.player.IMediaPlayer

/** 17.0.0. Inspect the driver boundary, including the option used before opening audio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
class SpeedModeContractTest {
    class Driver : SystemPlayerManager() {
        lateinit var model: GSYModel
        val rates = mutableListOf<Pair<Float, Boolean>>()
        private var prepared: IMediaPlayer.OnPreparedListener? = null
        private val raw = Proxy.newProxyInstance(IMediaPlayer::class.java.classLoader,
            arrayOf(IMediaPlayer::class.java)) { self, method, args ->
            when (method.name) {
                "setOnPreparedListener" -> { prepared = args[0] as IMediaPlayer.OnPreparedListener?; null }
                "prepareAsync" -> { requireNotNull(prepared).onPrepared(self as IMediaPlayer); null }
                "getVideoWidth" -> 720
                "getVideoHeight" -> 480
                "setVolume" -> null
                else -> if (method.name.startsWith("setOn")) null else throw AssertionError(method.name)
            }
        } as IMediaPlayer

        override fun requiredLooper(): Looper = Looper.getMainLooper()
        override fun getMediaPlayer(): IMediaPlayer? = if (::model.isInitialized) raw else null
        override fun initVideoPlayer(context: Context, message: Message,
                                     options: MutableList<VideoOptionModel>?, cache: ICacheManager?) {
            model = message.obj as GSYModel
        }
        override fun setSpeedPlaying(speed: Float, soundTouch: Boolean) {
            rates += speed to soundTouch
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        do {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(2)
        } while (System.nanoTime() < deadline)
        fail("Expected driver state was never reached")
    }

    @Test fun delayedSetupFreezesBuilderAndSameRateChangesOnlyTheMode() {
        val app = RuntimeEnvironment.getApplication()
        val bridge = ManagerPlaybackEngine(app, Driver::class.java, null)
        val player = GSYPlayerController(app) { bridge }
        try {
            val first = GSYVideoOptionBuilder().setUrl("file:///first")
                .setSoundTouch(true).setSpeed(1.25f).setStartAfterPrepared(false)
            player.setUp(first)
            first.setSoundTouch(false)
            player.play()
            await { player.session.state().ready }
            val driver = bridge.manager() as Driver
            assertEquals(true, driver.model.soundTouch)
            assertEquals(1.25f to true, driver.rates.last())
            player.setSpeed(1.25f, false)
            await { driver.rates.last() == 1.25f to false }
            assertSame(driver, bridge.manager())
            player.setSpeed(1.75f, true)
            await { driver.rates.last() == 1.75f to true }
            assertEquals(1.75f, player.snapshot.value.speed, 0f)
            player.setUp(GSYVideoOptionBuilder().setUrl("file:///second")
                .setSoundTouch(false).setStartAfterPrepared(false), autoPlay = true)
            await { player.session.state().ready && bridge.manager() !== driver }
            val explicit = bridge.manager() as Driver
            assertEquals(false, explicit.model.soundTouch)
            assertEquals(1f to false, explicit.rates.last())
            player.setUp(GSYVideoOptionBuilder().setUrl("file:///third")
                .setStartAfterPrepared(false), autoPlay = true)
            await { player.session.state().ready && bridge.manager() !== explicit }
            val defaults = bridge.manager() as Driver
            assertNull(defaults.model.soundTouch)
            assertTrue(defaults.rates.isEmpty())
        } finally {
            player.dispose()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
