package probe

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerController
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerSurface
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager
import com.shuyu.gsyvideoplayer.player.PlayerFactory
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import tv.danmaku.ijk.media.exo2.Exo2PlayerManager
import java.io.File

/** 16.0.0: real Compose 1.5.5 bytecode must play through the minified AARs on Android. */
class OldHost : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val controller = rememberGSYPlayerController()
            LaunchedEffect(controller) {
                var stage = "fixture"
                try {
                    val file = withContext(Dispatchers.IO) {
                        File(cacheDir, "old.mp4").also { target ->
                            assets.open("test.mp4").use { input ->
                                target.outputStream().use { input.copyTo(it) }
                            }
                        }
                    }
                    val engines = listOf(IjkPlayerManager::class.java, Exo2PlayerManager::class.java, SystemPlayerManager::class.java)
                    for ((index, engine) in engines.withIndex()) {
                        stage = "start $index"
                        PlayerFactory.setPlayManager(engine)
                        GSYVideoManager.instance().setNeedMute(true)
                        val builder = GSYVideoOptionBuilder().setUrl(file.absolutePath)
                        controller.setHeaders(mapOf("Accept" to "video/mp4"))
                        controller.setUp(builder, autoPlay = true)
                        controller.awaitFrame(400)
                        check(engine.isInstance(GSYVideoManager.instance().player))
                        val initial = checkNotNull(controller.playbackSnapshot)
                        stage = "seek $index"
                        controller.pause()
                        delay(350)
                        check(!GSYVideoManager.instance().isPlaying)
                        val before = checkNotNull(controller.playbackSnapshot).positionMs
                        val requestedAt = SystemClock.elapsedRealtime()
                        controller.seekTo(4000)
                        delay(400)
                        controller.resume()
                        controller.awaitFrame(4200)
                        val after = checkNotNull(controller.playbackSnapshot)
                        val elapsed = SystemClock.elapsedRealtime() - requestedAt
                        check(after.positionMs - before > elapsed + 1000)
                        check(after.sessionId == initial.sessionId && after.attemptId == initial.attemptId)
                        check(after.playRequested && GSYVideoManager.instance().isNeedMute)
                        controller.release()
                        check(controller.playbackSnapshot == null)
                        Log.i("GSYOldHost", "PASS backend $index before=$before position=${after.positionMs} elapsed=$elapsed")
                    }
                    Log.i("GSYOldHost", "PASS all")
                } catch (e: Exception) {
                    Log.e("GSYOldHost", "FAIL $stage ${e.javaClass.simpleName}")
                } finally {
                    controller.release()
                    finish()
                }
            }
            GSYPlayerSurface(controller, Modifier.fillMaxSize())
        }
    }

    private suspend fun GSYPlayerController.awaitFrame(minimum: Long) = withTimeout(12000) {
        while (true) {
            delay(100)
            val host = withHost { it } ?: continue
            if (host.currentPositionWhenPlaying < minimum || !GSYVideoManager.instance().isPlaying) continue
            val output = host.renderProxy?.showView as? TextureView ?: continue
            val sample = output.getBitmap(16, 16) ?: continue
            val pixels = IntArray(256)
            try { sample.getPixels(pixels, 0, 16, 0, 0, 16, 16) } finally { sample.recycle() }
            if (pixels.any { it and 0xffffff != 0 }) break
        }
    }
}
