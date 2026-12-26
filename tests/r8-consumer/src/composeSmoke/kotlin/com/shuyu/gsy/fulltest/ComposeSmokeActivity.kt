package com.shuyu.gsy.fulltest

import android.os.Bundle
import android.util.Log
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerController
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerSurface
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager
import com.shuyu.gsyvideoplayer.player.PlayerFactory
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import tv.danmaku.ijk.media.exo2.Exo2PlayerManager
import java.io.File

/** 16.0.0: key replaces the AndroidView. Verify the new output actually receives video. */
class ComposeSmokeActivity : AppCompatActivity() {
    private val tag = "GSYComposeSmoke"
    private var driverEntries = 0

    // Keep the test driver outside the moving composition group. Only the output reads slot.
    @Composable
    private fun Output(controller: GSYPlayerController, slot: IntState) {
        key(slot.intValue) { GSYPlayerSurface(controller, Modifier.fillMaxSize()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val controller = rememberGSYPlayerController()
            val slot = remember { mutableIntStateOf(0) }
            Output(controller, slot)
            LaunchedEffect(controller) {
                var stage = "fixture"
                try {
                    check(++driverEntries == 1)
                    val path = withContext(Dispatchers.IO) {
                        val target = File(cacheDir, "compose.mp4")
                        assets.open("test.mp4").use { input -> target.outputStream().use { input.copyTo(it) } }
                        target.absolutePath
                    }
                    val engines = listOf(IjkPlayerManager::class.java, Exo2PlayerManager::class.java, SystemPlayerManager::class.java)
                    for ((index, engine) in engines.withIndex()) {
                        stage = "prepare $index"
                        PlayerFactory.setPlayManager(engine)
                        GSYVideoManager.instance().setNeedMute(true)
                        var starts = 0
                        controller.setUserVideoAllCallBack(object : GSYSampleCallBack() {
                            override fun onStartPrepared(url: String?, vararg objects: Any?) { starts++ }
                        })
                        controller.setUp(path, autoPlay = true)
                        var host = controller.awaitOutput(null, 0)
                        val session = checkNotNull(controller.playbackSnapshot)
                        var outputId = session.outputId
                        check(starts == 1)
                        repeat(3) { move ->
                            stage = "move $index/$move"
                            if (move != 0) {
                                controller.pause()
                                delay(300)
                                check(!GSYVideoManager.instance().isPlaying)
                                if (move == 1) controller.resume()
                            }
                            val before = host.currentPositionWhenPlaying
                            slot.intValue++
                            if (move == 2) {
                                // A manual pause must survive replacement until the user resumes.
                                withTimeout(3000) {
                                    while (controller.withHost { it !== host && it.isAttachedToWindow } != true) delay(16)
                                }
                                delay(300)
                                check(!GSYVideoManager.instance().isPlaying)
                                check(controller.playbackSnapshot?.playRequested == false)
                                controller.resume()
                            }
                            host = controller.awaitOutput(host, before)
                            val after = checkNotNull(controller.playbackSnapshot)
                            check(after.sessionId == session.sessionId && after.attemptId == session.attemptId)
                            check(after.outputId > outputId && after.playRequested)
                            check(starts == 1 && GSYVideoManager.instance().listener() === host)
                            outputId = after.outputId
                            Log.i(tag, "move $index/$move session=${after.sessionId} attempt=${after.attemptId} " +
                                "output=$outputId starts=$starts position=$before->${host.currentPositionWhenPlaying}")
                        }
                        controller.release()
                        Log.i(tag, "PASS backend $index")
                    }
                    Log.i(tag, "PASS all")
                } catch (failure: Exception) {
                    if (failure is CancellationException && failure !is kotlinx.coroutines.TimeoutCancellationException) throw failure
                    Log.e(tag, "FAIL $stage ${failure.javaClass.simpleName}")
                } finally {
                    controller.release()
                    finish()
                }
            }
        }
    }

    private suspend fun GSYPlayerController.awaitOutput(
        previous: StandardGSYVideoPlayer?, position: Long,
    ): StandardGSYVideoPlayer = withTimeout(12000) {
        val pixels = IntArray(16 * 16)
        var output: StandardGSYVideoPlayer? = null
        while (output == null) {
            delay(100)
            val host = withHost { it } ?: continue
            if (host === previous || !host.isAttachedToWindow || host.currentPositionWhenPlaying < position + 400) continue
            val texture = host.renderProxy?.showView as? TextureView ?: continue
            if (!texture.isAvailable) continue
            val sample = texture.getBitmap(16, 16) ?: continue
            try {
                sample.getPixels(pixels, 0, 16, 0, 0, 16, 16)
                if (pixels.any { it and 0xffffff != 0 }) output = host
            } finally {
                sample.recycle()
            }
        }
        output
    }
}
