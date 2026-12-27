package com.example.gsyvideoplayer.session

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.shuyu.gsyvideoplayer.core.PlaybackController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.compose.native_.GSYComposePlayer
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController
import com.shuyu.gsyvideoplayer.compose.wrapper.GSYVideoPlayerView
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer

/** 17.0.0. Both public Compose entry points use the engine chosen on the home screen. */
class ComposeWidgetsActivity : AppCompatActivity() {
    private var active: (() -> PlaybackController?)? = null
    private var isWrapper = false
    private var bounds = "hidden"
    private var composeButton = "hidden"
    private var wrapperButton = "hidden"
    private val debug by lazy {
        applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    }

    // 17.0.0. Continuous rendering can prevent accessibility from reporting an
    // idle hierarchy. Expose actual button bounds for Debug device taps only.
    private fun Modifier.reportBounds(update: (String) -> Unit): Modifier {
        if (!debug) return this
        return onGloballyPositioned {
            val rect = it.boundsInWindow()
            update(if (rect.isEmpty) "hidden" else
                "${rect.left.toInt()},${rect.top.toInt()},${rect.right.toInt()},${rect.bottom.toInt()}")
        }
    }

    private val engine by lazy { Engine.entries.find { it.name == intent.getStringExtra("engine") } ?: Engine.MEDIA3 }

    override fun dump(prefix: String, fd: java.io.FileDescriptor?, writer: java.io.PrintWriter,
                      args: Array<out String>?) {
        if (args?.contains("--gsy-showcase") != true) {
            super.dump(prefix, fd, writer, args)
            return
        }
        if (!debug) return
        val controller = active?.invoke()?.takeUnless { it.isReleased } ?: return
        val state = controller.state()
        val ali = state.error as? com.shuyu.gsyvideoplayer.ali.AliPlaybackException
        writer.println("GSYShowcase engine=$engine video=$bounds position=${controller.currentPosition} " +
            "GSYComposePlayer=$composeButton GSYVideoPlayerView=$wrapperButton " +
            "first=${state.firstFrameMs} error=${state.error != null} wrapped=$isWrapper license=${ali?.takeIf { it.isLicenseError }?.code ?: 0}")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = Sample.LOCAL.asItem(this).url
        setContent {
            MaterialTheme {
                var wrapped by rememberSaveable { mutableStateOf(false) }
                val title = stringResource(R.string.home_compose_widgets)
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        Row {
                            TextButton(onClick = { wrapped = false }, enabled = wrapped,
                                modifier = Modifier.reportBounds { composeButton = it }) {
                                Text("GSYComposePlayer")
                            }
                            TextButton(onClick = { wrapped = true }, enabled = !wrapped,
                                modifier = Modifier.reportBounds { wrapperButton = it }) {
                                Text("GSYVideoPlayerView")
                            }
                        }
                        val output = Modifier.fillMaxWidth().weight(1f).reportBounds { bounds = it }
                        if (wrapped) {
                            val host = remember { arrayOfNulls<StandardGSYVideoPlayer>(1) }
                            DisposableEffect(host) {
                                isWrapper = true
                                active = { host[0]?.controller }
                                onDispose { active = null }
                            }
                            BackHandler { if (host[0]?.backFromWindowFull() != true) finish() }
                            GSYVideoPlayerView(modifier = output, setUpKey = url, setUp = { player ->
                                host[0] = player
                                player.setEngineFactory(engine.factory)
                                player.setNeedLockFull(true)
                                player.setUp(url, false, title)
                                player.startPlayLogic()
                            })
                        } else {
                            val controller = rememberGSYPlayerController(url = url, title = title,
                                autoPlay = true, factory = engine.factory)
                            DisposableEffect(controller) {
                                isWrapper = false
                                active = { controller.session }
                                onDispose { active = null }
                            }
                            GSYComposePlayer(controller, output)
                        }
                    }
                }
            }
        }
    }
}
