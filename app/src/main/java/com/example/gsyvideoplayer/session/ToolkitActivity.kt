package com.example.gsyvideoplayer.session

import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.listener.GSYVideoGifSaveListener
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleMime
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleSource
import com.shuyu.gsyvideoplayer.utils.GifCreateHelper
import java.io.File
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.concurrent.Executors

/** 17.0.0. Standard View extensions on the same controller and engine picker as the basic examples. */
class ToolkitActivity : SessionDemoActivity() {
    private lateinit var stage: LinearLayout
    private lateinit var player: ToolkitPlayer
    private lateinit var engine: Button
    private lateinit var effect: Button
    private lateinit var captions: Button
    private lateinit var frame: Button
    private lateinit var record: Button
    private lateinit var status: TextView
    private lateinit var output: ImageView
    private lateinit var metrics: TextView
    private val captionLabels = intArrayOf(R.string.toolkit_vtt, R.string.toolkit_srt, R.string.toolkit_off)
    private var caption = 0
    private var selectedEffect = 0
    private val worker = Executors.newSingleThreadExecutor()
    private var watch: PlaybackController.Subscription? = null
    private var recorder: GifCreateHelper? = null
    private var saved = "none"
    private var exporting = false
    private var generation = 0
    private val stopGif = Runnable {
        status.setText(R.string.toolkit_encoding)
        recorder?.stopGif(File(cacheDir, "toolkit-loop.gif"))
    }

    override fun bind(session: PlaybackController) {
        if (!::player.isInitialized) {
            createLayout()
            loadPreviews()
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { if (!player.backFromWindowFull()) finish() }
            })
        }
        engine.text = engineLabel()
        player.controller = session
        setCaptions(caption)
        setEffect(selectedEffect)
        watch = session.addObserver { state ->
            metrics.text = describe(state)
            refresh(state)
        }
    }

    private fun refresh(state: PlaybackController.State) {
        frame.isEnabled = !exporting && state.firstFrameMs >= 0 && state.ready && state.error == null
        record.isEnabled = frame.isEnabled && state.active && !state.buffering && !state.ended
        effect.isEnabled = !exporting
    }

    private fun loadPreviews() {
        val source = applicationContext.assets
        worker.execute {
            val previews = runCatching { ToolkitPreviews(source) }.getOrNull()
            runOnUiThread {
                if (isDestroyed || isFinishing) previews?.release() else {
                    player.previews = previews
                    if (previews == null) status.setText(R.string.toolkit_preview_error)
                }
            }
        }
    }

    private fun setEffect(index: Int) {
        selectedEffect = index
        val choice = toolkitEffects[index]
        effect.text = label(R.string.toolkit_filter, choice.label)
        choice.applyTo(player)
    }

    // StandardGSYVideoPlayer binds its GSYSubtitleController to the session clock in both windows.
    private fun setCaptions(index: Int) {
        caption = index
        captions.text = label(R.string.toolkit_captions, captionLabels[index])
        player.setSubtitleEnabled(index != 2)
        if (index == 2) return
        val id = if (index == 0) R.raw.demo_subtitle_vtt else R.raw.demo_subtitle
        val mime = if (index == 0) GSYSubtitleMime.TEXT_VTT else GSYSubtitleMime.APPLICATION_SUBRIP
        player.setSubtitleSource(GSYSubtitleSource.Builder("android.resource://$packageName/$id")
            .setMimeType(mime).setDefault(true).build())
    }

    private fun capture(animated: Boolean) {
        val session = player.controller ?: return
        if (exporting) return
        saved = "none"
        exporting = true
        refresh(session.state())
        val owner = ++generation
        if (!animated) {
            status.setText(R.string.toolkit_writing)
            player.saveFrame(File(cacheDir, "toolkit-shot.jpg"), true) { saved, file ->
                display(owner, file.takeIf { saved })
            }
            return
        }
        status.setText(R.string.toolkit_recording)
        recorder = GifCreateHelper(player, object : GSYVideoGifSaveListener {
            override fun process(curPosition: Int, total: Int) = Unit
            override fun result(success: Boolean, file: File?) = display(owner, file.takeIf { success })
        }, 0, 1, 3, 120).also { it.startGif(cacheDir) }
        player.postDelayed(stopGif, 3_000L)
    }

    private fun display(owner: Int, file: File?) {
        if (owner != generation) return
        recorder?.release()
        recorder = null
        worker.execute {
            val drawable = file?.let {
                runCatching {
                    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeDrawable(ImageDecoder.createSource(it))
                    else Drawable.createFromPath(it.absolutePath)
                }.getOrNull()
            }
            runOnUiThread {
                if (owner != generation) return@runOnUiThread
                exporting = false
                player.controller?.let { refresh(it.state()) }
                if (file == null || drawable == null) {
                    status.setText(R.string.toolkit_error)
                } else {
                    (output.drawable as? Animatable)?.stop()
                    output.setImageDrawable(drawable)
                    output.visibility = View.VISIBLE
                    (drawable as? Animatable)?.start()
                    status.text = getString(R.string.toolkit_saved, file.name)
                    saved = file.name
                }
            }
        }
    }

    private fun label(title: Int, value: Int) =
        getString(R.string.demo_action_label, getString(title), getString(value))

    private fun choose(title: Int, items: IntArray, checked: Int, selected: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(items.map { getString(it) }.toTypedArray(), checked) { dialog, index ->
                dialog.dismiss()
                selected(index)
            }.show()
    }

    private fun button(viewId: Int, title: Int, action: () -> Unit) = Button(this).apply {
        id = viewId
        setText(title)
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun createLayout() {
        val spacing = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(button(View.NO_ID, R.string.feed_back) { finish() })
        bar.addView(TextView(this).apply { textSize = 18f; setText(R.string.toolkit_title) })
        root.addView(bar, MATCH_PARENT, WRAP_CONTENT)
        stage = LinearLayout(this)
        root.addView(stage, MATCH_PARENT, MATCH_PARENT)
        player = ToolkitPlayer(this).apply {
            // 17.0.0. This page switches shaders while paused. Keep the initial
            // unfiltered frame on the same GL texture as the subsequent effects.
            setMatrixGL(FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) })
        }
        stage.addView(player)
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(spacing, spacing, spacing, spacing)
        }
        metrics = TextView(this)
        menu.addView(metrics)
        menu.addView(TextView(this).apply { setText(R.string.toolkit_preview) })
        engine = button(R.id.toolkit_engine, R.string.demo_engine_picker, ::chooseEngine)
        effect = button(R.id.toolkit_filter, R.string.toolkit_filter) {
            choose(R.string.toolkit_filter, toolkitEffects.map { it.label }.toIntArray(), selectedEffect, ::setEffect)
        }
        captions = button(R.id.toolkit_captions, R.string.toolkit_captions) {
            choose(R.string.toolkit_captions, captionLabels, caption, ::setCaptions)
        }
        menu.addView(engine, MATCH_PARENT, WRAP_CONTENT)
        menu.addView(effect, MATCH_PARENT, WRAP_CONTENT)
        menu.addView(captions, MATCH_PARENT, WRAP_CONTENT)
        val actions = LinearLayout(this)
        frame = button(R.id.toolkit_frame, R.string.toolkit_frame) { capture(false) }
        record = button(R.id.toolkit_record, R.string.toolkit_record) { capture(true) }
        actions.addView(frame, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        actions.addView(record, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        menu.addView(actions, MATCH_PARENT, WRAP_CONTENT)
        status = TextView(this).apply { id = R.id.toolkit_status }
        menu.addView(status)
        output = ImageView(this).apply {
            id = R.id.toolkit_output
            adjustViewBounds = true
            visibility = View.GONE
        }
        menu.addView(output, MATCH_PARENT, WRAP_CONTENT)
        stage.addView(ScrollView(this).apply { addView(menu) })
        arrange(resources.configuration)
        setContentView(root)
    }

    private fun arrange(config: Configuration) {
        val wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        stage.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        for (index in 0 until stage.childCount) {
            stage.getChildAt(index).layoutParams = if (wide) {
                LinearLayout.LayoutParams(0, MATCH_PARENT, if (index == 0) 1.5f else 1f)
            } else LinearLayout.LayoutParams(MATCH_PARENT, 0, if (index == 0) .8f else 1f)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrange(newConfig)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("effect", selectedEffect)
        outState.putInt("caption", caption)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        setEffect(savedInstanceState.getInt("effect").coerceIn(toolkitEffects.indices))
        setCaptions(savedInstanceState.getInt("caption").coerceIn(captionLabels.indices))
    }

    private fun cancelCapture() {
        generation++
        player.removeCallbacks(stopGif)
        recorder?.release()
        recorder = null
        if (exporting) status.text = ""
        exporting = false
    }

    override fun onStop() {
        cancelCapture()
        (output.drawable as? Animatable)?.stop()
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        player.controller?.let { refresh(it.state()) }
        (output.drawable as? Animatable)?.start()
    }

    override fun unbind() {
        watch?.close()
        watch = null
        cancelCapture()
        player.controller = null
    }

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-showcase") != true) return super.dump(prefix, fd, writer, args)
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 || !::player.isInitialized) return
        val session = player.controller?.takeUnless { it.isReleased } ?: return
        val state = session.state()
        val license = (state.error as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0
        fun bounds(view: View?): String {
            val rect = android.graphics.Rect()
            if (view == null || !view.isShown || !view.getGlobalVisibleRect(rect)) return "hidden"
            return "${rect.left},${rect.top},${rect.right},${rect.bottom}"
        }
        writer.println("GSYShowcase engine=${engineName()} video=${bounds(player)} position=${session.currentPosition} " +
            "first=${state.firstFrameMs} license=$license error=${state.error != null} active=${state.active} " +
            "play=${bounds(player.startButton)} requested=${state.requested} picker=${bounds(engine)} filter=${bounds(effect)} captions=${bounds(captions)} " +
            "frame=${bounds(frame)} record=${bounds(record)} seek=${bounds(player.timeline)} " +
            "effect=$selectedEffect caption=$caption saved=$saved exporting=$exporting " +
            "cueVisible=${player.cueVisible} previewVisible=${player.previewVisible}")
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
        player.previews?.release()
        player.release()
    }
}
