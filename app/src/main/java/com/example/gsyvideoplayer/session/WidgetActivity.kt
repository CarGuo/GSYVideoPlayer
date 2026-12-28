package com.example.gsyvideoplayer.session

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer

/** 17.0.0. Ordinary Builder use, now backed by exactly the same session as the low-level example. */
class WidgetActivity : AppCompatActivity() {
    private lateinit var player: StandardGSYVideoPlayer
    private val engine by lazy { Engine.entries.find { it.name == intent.getStringExtra("engine") } ?: Engine.MEDIA3 }

    override fun dump(prefix: String, fd: java.io.FileDescriptor?, writer: java.io.PrintWriter,
                      args: Array<out String>?) {
        if (args?.contains("--gsy-showcase") != true) return super.dump(prefix, fd, writer, args)
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0
            || !::player.isInitialized) return
        val session = player.controller?.takeUnless { it.isReleased } ?: return
        val state = session.state()
        val error = state.error as? com.shuyu.gsyvideoplayer.ali.AliPlaybackException
        val box = android.graphics.Rect()
        val bounds = if (player.getGlobalVisibleRect(box))
            "${box.left},${box.top},${box.right},${box.bottom}" else "hidden"
        writer.println("GSYShowcase engine=$engine video=$bounds position=${session.currentPosition} " +
            "active=${state.active} first=${state.firstFrameMs} error=${state.error != null} " +
            "license=${error?.takeIf { it.isLicenseError }?.code ?: 0}")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = StandardGSYVideoPlayer(this)
        player.setEngineFactory(engine.factory)
        setContentView(player)
        GSYVideoOptionBuilder().setUrl(Sample.LOCAL.asItem(this).url)
            .setVideoTitle(getString(R.string.home_widget))
            .setSeekOnStart(savedInstanceState?.getLong("at") ?: 0L)
            .setStartAfterPrepared(savedInstanceState?.getBoolean("play") ?: true)
            .setIsTouchWiget(true).setIsTouchWigetFull(true)
            .setNeedLockFull(true).setRotateViewAuto(true).setLockLand(true)
            .setLooping(true).build(player)
        player.startPlayLogic()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (!player.backFromWindowFull()) finish() }
        })
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("at", player.currentPositionWhenPlaying)
        outState.putBoolean("play", player.controller?.state()?.requested == true)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}
