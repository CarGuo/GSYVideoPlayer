package com.shuyu.gsyvideoplayer.compose.native_

import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import com.shuyu.aliplay.AliMediaPlayer
import com.shuyu.gsyvideoplayer.cast.CastCapability
import com.shuyu.gsyvideoplayer.cast.CastDevice
import com.shuyu.gsyvideoplayer.cast.CastProvider
import com.shuyu.gsyvideoplayer.cast.CastSession
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer
import tv.danmaku.ijk.media.player.IMediaPlayer
import java.lang.reflect.Proxy

/** Post-15.0.0. Exercise async boundaries without a network, a vendor license or a decoder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class EngineContractTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun releaseCancelsCreationEvenBeforeNativePlayerExists() {
        val exo = IjkExo2MediaPlayer(context)
        val ali = AliMediaPlayer(context)
        ali.setSpeed(1.5f)
        assertEquals(1.5f, ali.speed, 0f)
        for (engine in listOf<IMediaPlayer>(exo, ali)) {
            var errors = 0
            engine.setOnErrorListener { _, _, _ -> errors++; true }
            engine.setVolume(0f, 0f)
            engine.prepareAsync()
            engine.release()
            engine.release()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, errors)
            assertFalse(engine.isPlaying)
        }
        assertNull(exo.playbackFailure)
        assertNull(ali.prepareFailure)
    }

    @Test fun missingSourceDeliversExactlyOneErrorAndRetainsCause() {
        val exo = IjkExo2MediaPlayer(context)
        val ali = AliMediaPlayer(context)
        for (engine in listOf<IMediaPlayer>(exo, ali)) {
            var errors = 0
            engine.setOnErrorListener { _, _, _ -> errors++; true }
            engine.prepareAsync()
            shadowOf(Looper.getMainLooper()).idle()
            engine.release()
            assertEquals(1, errors)
        }
        assertTrue(exo.playbackFailure is IllegalStateException)
        assertTrue(ali.prepareFailure is IllegalStateException)
    }

    @Test fun intentChangesCannotCreateDuplicateBufferingPreparedOrEndEdges() {
        val player = IjkExo2MediaPlayer(context)
        val states = mutableListOf<String>()
        player.setOnInfoListener { _, what, _ ->
            states += if (what == IMediaPlayer.MEDIA_INFO_BUFFERING_START) "begin" else "end"
            true
        }
        player.setOnPreparedListener { states += "prepared" }
        player.setOnCompletionListener { states += "completed" }
        for (state in listOf(Player.STATE_IDLE, Player.STATE_BUFFERING, Player.STATE_READY, Player.STATE_ENDED)) {
            repeat(2) {
                player.onPlaybackStateChanged(state)
                for (reason in 1..6) player.onPlayWhenReadyChanged(reason % 2 == 0, reason)
            }
        }
        assertEquals(listOf("begin", "end", "prepared", "completed"), states)
    }

    @Test fun disconnectAndStoppedDiscoveryRejectLateCallbacks() {
        val cap = CastCapability.getInstance()
        lateinit var discovery: CastProvider.DiscoveryListener
        lateinit var callback: CastProvider.ConnectCallback
        var released = 0
        val type = CastSession::class.java
        val session = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            if (method.name == "release") released++
            null
        } as CastSession
        val provider = object : CastProvider {
            override fun getProtocol() = "local-review"
            override fun startDiscovery(c: Context, listener: CastProvider.DiscoveryListener) {
                discovery = listener
            }
            override fun stopDiscovery() {}
            override fun connect(device: CastDevice, cb: CastProvider.ConnectCallback): CastSession {
                callback = cb
                return session
            }
        }
        val device = CastDevice("fixture", "fixture", "local", 0, provider.protocol, null)
        cap.registerProvider(provider)
        try {
            cap.startDiscovery(context)
            cap.stopDiscovery()
            discovery.onDeviceListChanged(listOf(device))
            assertFalse(cap.availableDevices.contains(device))
            cap.connect(device, null)
            cap.disconnect()
            callback.onConnected(session)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(cap.activeSession)
            assertEquals(1, released)
        } finally {
            cap.disconnect()
            cap.unregisterProvider(provider.protocol)
        }
    }

    @Test fun networkRateHasNoDiscontinuityAt1024Bytes() {
        assertEquals("", CommonUtil.getTextSpeed(-1))
        assertEquals("0 B/s", CommonUtil.getTextSpeed(0))
        assertEquals("1023 B/s", CommonUtil.getTextSpeed(1023))
        assertEquals("1 KB/s", CommonUtil.getTextSpeed(1024))
        assertEquals("1 MB/s", CommonUtil.getTextSpeed(1024 * 1024))
        assertEquals("1 GB/s", CommonUtil.getTextSpeed(1024 * 1024 * 1024))
    }
}
