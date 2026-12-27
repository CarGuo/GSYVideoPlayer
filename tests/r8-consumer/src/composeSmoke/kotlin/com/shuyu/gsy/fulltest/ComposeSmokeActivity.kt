package com.shuyu.gsy.fulltest

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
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
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerController
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerSurface
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.media3.Media3Engine
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** 17.0.0. A Compose key replaces the actual output, never the engine. Read pixels from that SurfaceView. */
class ComposeSmokeActivity : AppCompatActivity() {
    private val tag = "GSYComposeSmoke"
    private var drivers = 0
    private var lastCopy = -1
    private var lastPixels = 0
    private var expectedTitle = ""
    private val engines = listOf(
        PlaybackEngine.Factory { IjkPlaybackEngine(it) },
        PlaybackEngine.Factory { Media3Engine(it) },
        PlaybackEngine.Factory { SystemPlaybackEngine(it) },
    )

    @Composable
    private fun Output(controller: GSYPlayerController, slot: IntState) {
        key(slot.intValue) { GSYPlayerSurface(controller, Modifier.fillMaxSize()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(tag, "BEGIN " + intent.getIntExtra("run", 0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val current = remember { mutableIntStateOf(0) }
            val index = current.intValue
            val controller = rememberGSYPlayerController(factory = engines[index])
            val slot = remember(controller) { mutableIntStateOf(0) }
            Output(controller, slot)
            LaunchedEffect(controller) {
                var stage = "manifest"
                try {
                    val declared = packageManager.getActivityInfo(componentName, 0)
                    check(declared.enabled && declared.exported && declared.permission == "android.permission.DUMP")
                    check(Build.VERSION.SDK_INT >= 24)
                    stage = "fixture"
                    check(++drivers == index + 1)
                    val url = withContext(Dispatchers.IO) {
                        val file = File(cacheDir, "compose.mp4")
                        assets.open("test.mp4").use { input -> file.outputStream().use { input.copyTo(it) } }
                        Uri.fromFile(file).toString()
                    }
                    stage = "prepare $index"
                    val core = controller.session
                    core.setMuted(true)
                    var starts = 0
                    expectedTitle = applicationInfo.loadLabel(packageManager).toString() + " " + (index + 1)
                    val request = GSYVideoOptionBuilder().setUrl(url).setVideoTitle(expectedTitle).setVideoAllCallBack(object : GSYSampleCallBack() {
                        override fun onStartPrepared(url: String?, vararg objects: Any?) { starts++ }
                    })
                    controller.setUp(request, autoPlay = true)
                    val requestSession = checkNotNull(core.currentItem)
                    check(requestSession.url == url)
                    stage = "first-frame $index"
                    var host = controller.awaitOutput(null, 0)
                    val source = checkNotNull(controller.playbackSnapshot)
                    var outputId = source.outputId
                    check(starts == 1)
                    repeat(3) { move ->
                        stage = "move $index/$move"
                        if (move != 0) {
                            controller.pause()
                            delay(300)
                            check(!core.isPlaying)
                            if (move == 1) controller.resume()
                        }
                        val before = core.currentPosition
                        slot.intValue++
                        if (move == 2) {
                            withTimeout(3000) {
                                while (controller.withHost { it !== host && it.isAttachedToWindow } != true) delay(16)
                            }
                            delay(300)
                            check(!core.isPlaying && controller.playbackSnapshot?.playRequested == false)
                            controller.resume()
                        }
                        host = controller.awaitOutput(host, before)
                        val after = checkNotNull(controller.playbackSnapshot)
                        check(after.sessionId == source.sessionId && after.attemptId == source.attemptId)
                        check(after.outputId > outputId && after.playRequested)
                        check(starts == 1 && controller.session === core && host.controller === core)
                        check(core.currentItem === requestSession)
                        stage = "title $index/$move"
                        check(host.titleTextView.text.toString() == expectedTitle && host.titleTextView.isShown)
                        stage = "capture $index/$move"
                        val shot = host.readFrame(withControls = move == 2)
                        outputId = after.outputId
                        Log.i(tag, "move $index/$move session=${after.sessionId} attempt=${after.attemptId} " +
                            "output=$outputId starts=$starts pixels=$lastPixels shot=$shot position=$before->${core.currentPosition}")
                    }
                    controller.release()
                    check(core.isReleased)
                    Log.i(tag, "PASS backend $index")
                    if (index < engines.lastIndex) current.intValue++
                    else {
                        Log.i(tag, "PASS all")
                        finish()
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException && failure !is kotlinx.coroutines.TimeoutCancellationException) throw failure
                    Log.e(tag, "FAIL $stage ${failure.javaClass.simpleName} copy=$lastCopy pixels=$lastPixels")
                    controller.release()
                    finish()
                }
            }
        }
    }

    private suspend fun GSYPlayerController.awaitOutput(
        previous: StandardGSYVideoPlayer?, position: Long,
    ): StandardGSYVideoPlayer = withTimeout(12000) {
        var output: StandardGSYVideoPlayer? = null
        while (output == null) {
            delay(100)
            val host = withHost { it } ?: continue
            if (host === previous || !host.isAttachedToWindow || session.currentPosition < position + 400) continue
            val surface = surfaceOf(host.playerView) ?: continue
            if (!surface.holder.surface.isValid) continue
            if (hasPixels(surface) && host === withHost { it }) output = host
        }
        output
    }

    private suspend fun StandardGSYVideoPlayer.readFrame(withControls: Boolean): Int {
        val frame = checkNotNull(suspendCoroutine<Bitmap?> { continuation ->
            val listener = com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener { continuation.resume(it) }
            if (withControls) taskShotPicWithView(listener, true) else taskShotPic(listener, true)
        })
        return try {
            if (withControls) check(frame.width == width && frame.height == height)
            val pixels = withContext(Dispatchers.Default) {
                val preview = Bitmap.createScaledBitmap(frame, 16, 16, true)
                try {
                    IntArray(256).also { preview.getPixels(it, 0, 16, 0, 0, 16, 16) }
                } finally { if (preview !== frame) preview.recycle() }
            }
            val nonBlack = pixels.count { it and 0xffffff != 0 }
            check(nonBlack > 32 && pixels.distinct().size > 8)
            nonBlack
        } finally { frame.recycle() }
    }

    private fun surfaceOf(view: View): SurfaceView? {
        if (view is SurfaceView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            surfaceOf(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private suspend fun hasPixels(surface: SurfaceView): Boolean {
        if (Build.VERSION.SDK_INT < 24) error("PixelCopy requires API 24")
        return copyPixels(surface)
    }

    @androidx.annotation.RequiresApi(24)
    private suspend fun copyPixels(surface: SurfaceView): Boolean {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        return try {
            val result = suspendCoroutine { continuation ->
                PixelCopy.request(surface, bitmap, { continuation.resume(it) }, Handler(Looper.getMainLooper()))
            }
            val colors = IntArray(256)
            bitmap.getPixels(colors, 0, 16, 0, 0, 16, 16)
            lastCopy = result
            lastPixels = colors.count { it and 0xffffff != 0 }
            result == PixelCopy.SUCCESS && lastPixels > 32 && colors.distinct().size > 8
        } finally { bitmap.recycle() }
    }
}
