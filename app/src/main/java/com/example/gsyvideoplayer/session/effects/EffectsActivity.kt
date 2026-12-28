package com.example.gsyvideoplayer.session.effects

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.gsyvideoplayer.R
import com.example.gsyvideoplayer.session.Engine
import com.example.gsyvideoplayer.session.Sample
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.ui.AdSchedule
import com.shuyu.gsyvideoplayer.ui.DanmakuView
import com.shuyu.gsyvideoplayer.ui.GlVideoOutput
import com.shuyu.gsyvideoplayer.ui.GlVideoOutput.Filter
import com.shuyu.gsyvideoplayer.ui.PlayerView
import java.io.FileDescriptor
import java.io.PrintWriter

/** 17.0.0. The same session drives GPU output, timed comments and ad breaks on each engine. */
class EffectsActivity : AppCompatActivity(), AdSchedule.Listener {
    private enum class Mode { GL, DANMAKU, ADS }

    private lateinit var session: PlaybackController
    private lateinit var player: PlayerView
    private lateinit var comments: DanmakuView
    private lateinit var renderer: GlVideoOutput
    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var action: Button
    private lateinit var engineButton: Button
    private val options = mutableListOf<Button>()
    private val cues = mutableListOf<DanmakuView.Cue>()
    private var engine = Engine.MEDIA3
    private var mode = Mode.GL
    private var ads: AdSchedule? = null
    private var adFailures = 0
    private var chosenFilter = Filter.MONO
    private var renderError = false
    private val breaks by lazy {
        listOf(
            AdSchedule.Ad(Sample.PORTRAIT.asItem(this), 0, 6_000, 2_000),
            AdSchedule.Ad(Sample.SIGNAL.asItem(this), 8_000, 5_000, 1_000),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activeEngine = savedInstanceState?.getString("engine") ?: intent.getStringExtra("engine")
        engine = Engine.entries.firstOrNull { it.name.equals(activeEngine, true) } ?: Engine.MEDIA3
        val initialMode = savedInstanceState?.getString("mode") ?: intent.getStringExtra("mode")
        mode = Mode.entries.firstOrNull { it.name.equals(initialMode, true) } ?: Mode.GL
        createLayout()
        renderer = GlVideoOutput {
            renderError = true
            status.setText(R.string.effects_gl_error)
        }
        chosenFilter = Filter.values().firstOrNull { it.name == savedInstanceState?.getString("filter") }
            ?: Filter.MONO
        resources.getStringArray(R.array.effects_comments).forEachIndexed { index, text ->
            cues += DanmakuView.Cue(index * 2_000L, text, if (index % 2 == 0) Color.WHITE else Color.YELLOW)
        }
        comments.setTimeline(DanmakuView.Timeline(cues))
        open(savedInstanceState)
    }

    private fun open(checkpoint: Bundle?) {
        session = PlaybackController.Builder(this, engine.factory).withAudioFocus().build()
        session.setPrepareTimeoutMs(15_000)
        session.setMuted(checkpoint?.getBoolean("muted") ?: false)
        session.setPlayWhenReady(checkpoint?.getBoolean("play") ?: true)
        engineButton.text = getString(R.string.demo_action_label,
            getString(R.string.demo_engine_picker), getString(engine.title))
        player.controller = session
        selectMode(mode, checkpoint, initial = true)
    }

    private fun selectMode(next: Mode, checkpoint: Bundle? = null, initial: Boolean = false) {
        if (!initial && next == mode) return
        val resume = checkpoint?.getLong("position") ?: ads?.contentPositionMs
            ?: if (!initial && session.state().ready) session.currentPosition.coerceAtLeast(0L) else 0L
        val leavingBreak = ads?.isPlayingAd == true
        ads?.close()
        ads = null
        mode = next
        options.forEachIndexed { i, button -> button.isEnabled = i != mode.ordinal }
        // 17.0.0. Paused decoders need not emit another frame after a Surface
        // replacement. Keep one output and redraw its retained texture instead.
        if (initial) player.setVideoOutput(renderer)
        renderer.filter = if (mode == Mode.GL) chosenFilter else Filter.ORIGINAL
        player.setSeekEnabled(true)
        val showComments = mode == Mode.DANMAKU
        comments.setController(if (showComments) session else null)
        comments.visibility = if (showComments) View.VISIBLE else View.GONE
        input.visibility = comments.visibility
        action.isEnabled = true
        if (mode == Mode.ADS) {
            val schedule = AdSchedule(session, Sample.LOCAL.asItem(this), breaks, this)
            ads = schedule
            val nextBreak = checkpoint?.getInt("next")
                ?: if (resume == 0L) 0 else breaks.count { it.atMs <= resume }
            schedule.start(resume, nextBreak, checkpoint?.getLong("ad") ?: -1)
            return
        }
        if (initial || leavingBreak) {
            session.setMediaItem(Sample.LOCAL.asItem(this))
            if (resume > 0) session.seekTo(resume)
        }
        if (showComments) {
            status.setText(R.string.effects_comment_hint)
            action.setText(R.string.effects_send)
        } else showFilter()
    }

    private fun showFilter() {
        val name = when (renderer.filter) {
            Filter.MONO -> R.string.effects_mono
            Filter.WARM -> R.string.effects_warm
            Filter.NEGATIVE -> R.string.effects_negative
            Filter.PIXELATE -> R.string.effects_pixelate
            Filter.HIGH_CONTRAST -> R.string.effects_contrast
            else -> R.string.effects_original
        }
        status.setText(if (renderError) R.string.effects_gl_error else R.string.effects_gl_hint)
        action.text = getString(R.string.demo_action_label, getString(R.string.effects_next_filter), getString(name))
    }

    private fun primaryAction() {
        when (mode) {
            Mode.GL -> {
                val filters = Filter.values()
                chosenFilter = filters[(chosenFilter.ordinal + 1) % filters.size]
                renderer.filter = chosenFilter
                showFilter()
            }
            Mode.DANMAKU -> {
                val text = input.text.toString().trim()
                if (text.isEmpty()) return
                cues += DanmakuView.Cue(session.currentPosition.coerceAtLeast(0), text, Color.CYAN)
                comments.setTimeline(DanmakuView.Timeline(cues))
                input.text.clear()
            }
            Mode.ADS -> ads?.let {
                if (it.isPlayingAd) it.skip() else {
                    it.start()
                    session.play()
                }
            }
        }
    }

    override fun onChange(schedule: AdSchedule) {
        if (ads !== schedule) return
        player.setSeekEnabled(!schedule.isPlayingAd)
        val index = schedule.nextAdIndex
        if (!schedule.isPlayingAd) {
            status.setText(if (index < breaks.size) R.string.effects_ad_hint else R.string.effects_ad_done)
            action.isEnabled = true
            action.setText(R.string.effects_ad_replay)
            return
        }
        val ad = breaks[index]
        val played = schedule.adPositionMs
        val name = getString(if (index == 0) R.string.effects_ad_intro else R.string.effects_ad_mid)
        val label = getString(R.string.effects_ad_countdown, name, (ad.durationMs - played + 999) / 1000)
        if (status.text != label) status.text = label
        action.isEnabled = schedule.canSkip()
        val button = if (action.isEnabled) getString(R.string.effects_skip) else
            getString(R.string.effects_skip_wait, (ad.skipAfterMs - played + 999) / 1000)
        if (action.text != button) action.text = button
    }

    override fun onAdFailure(adIndex: Int, cause: Throwable) {
        adFailures++
        Toast.makeText(this, R.string.effects_ad_failed, Toast.LENGTH_SHORT).show()
    }

    private fun changeEngine(next: Engine) {
        val checkpoint = Bundle().also(::save)
        disconnect()
        engine = next
        open(checkpoint)
    }

    private fun chooseEngine() {
        AlertDialog.Builder(this).setTitle(R.string.demo_engine_picker)
            .setSingleChoiceItems(Engine.entries.map { getString(it.title) }.toTypedArray(), engine.ordinal) { dialog, i ->
                dialog.dismiss()
                val next = Engine.entries[i]
                if (next == engine) return@setSingleChoiceItems
                if (next == Engine.ALI) {
                    AlertDialog.Builder(this).setTitle(next.title).setMessage(R.string.demo_ali_notice)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.demo_ali_continue) { _, _ -> changeEngine(next) }.show()
                } else changeEngine(next)
            }.show()
    }

    private fun button(viewId: Int, label: Int, onClick: () -> Unit) = Button(this).apply {
        id = viewId
        isAllCaps = false
        setText(label)
        setOnClickListener { onClick() }
    }

    private lateinit var stage: LinearLayout

    // 17.0.0. Keep the same output, ad timeline and pending comment while rotating.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrange(newConfig)
    }

    private fun arrange(config: Configuration) {
        val wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        stage.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        for (i in 0 until stage.childCount) {
            val weight = if (i != 0) 1f else if (wide) 1.35f else .94f
            stage.getChildAt(i).layoutParams = if (wide) LinearLayout.LayoutParams(0, MATCH_PARENT, weight)
                else LinearLayout.LayoutParams(MATCH_PARENT, 0, weight)
        }
    }

    private fun createLayout() {
        val margin = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(button(View.NO_ID, R.string.feed_back) { finish() })
        bar.addView(TextView(this).apply {
            textSize = 18f
            setText(R.string.effects_title)
        })
        root.addView(bar, MATCH_PARENT, WRAP_CONTENT)
        stage = LinearLayout(this)
        root.addView(stage, MATCH_PARENT, MATCH_PARENT)
        player = PlayerView(this)
        comments = DanmakuView(this).apply { setPadding(0, margin / 2, 0, margin * 3) }
        player.overlayContainer.addView(comments, MATCH_PARENT, MATCH_PARENT)
        stage.addView(player)
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margin, margin, margin, margin)
        }
        val tabs = LinearLayout(this)
        options += button(R.id.effect_gl, R.string.effects_gl) { selectMode(Mode.GL) }
        options += button(R.id.effect_danmaku, R.string.effects_danmaku) { selectMode(Mode.DANMAKU) }
        options += button(R.id.effect_ads, R.string.effects_ads) { selectMode(Mode.ADS) }
        options.forEach { tabs.addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        menu.addView(tabs, MATCH_PARENT, WRAP_CONTENT)
        status = TextView(this).apply {
            id = R.id.effect_status
            textSize = 16f
            setPadding(0, margin, 0, margin)
        }
        input = EditText(this).apply {
            id = R.id.effect_input
            setHint(R.string.effects_comment_input)
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(80))
        }
        action = button(R.id.effect_action, R.string.effects_next_filter, ::primaryAction)
        engineButton = button(R.id.effect_engine, R.string.demo_engine_picker, ::chooseEngine)
        menu.addView(status, MATCH_PARENT, WRAP_CONTENT)
        menu.addView(input, MATCH_PARENT, WRAP_CONTENT)
        menu.addView(action, MATCH_PARENT, WRAP_CONTENT)
        menu.addView(engineButton, MATCH_PARENT, WRAP_CONTENT)
        stage.addView(ScrollView(this).apply { addView(menu) })
        arrange(resources.configuration)
        setContentView(root)
    }

    private fun save(out: Bundle) {
        val state = session.state()
        out.putString("mode", mode.name)
        out.putString("engine", engine.name)
        out.putString("filter", chosenFilter.name)
        out.putBoolean("muted", state.muted)
        out.putBoolean("play", state.requested && !state.ended)
        out.putLong("position", ads?.contentPositionMs ?: if (state.ready) session.currentPosition else 0)
        out.putInt("next", ads?.nextAdIndex ?: 0)
        out.putLong("ad", ads?.adPositionMs ?: -1)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        save(outState)
        super.onSaveInstanceState(outState)
    }

    private fun disconnect() {
        ads?.close()
        ads = null
        player.controller = null
        comments.setController(null)
        session.close()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-effects") != true) {
            super.dump(prefix, fd, writer, args)
            return
        }
        if (!::session.isInitialized || session.isReleased) return
        val state = session.state()
        fun bounds(view: View): String {
            val rect = Rect()
            if (!view.getGlobalVisibleRect(rect)) return "hidden"
            return "${rect.left},${rect.top},${rect.right},${rect.bottom}"
        }
        val play = player.findViewById<View>(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_play)
        val seek = player.findViewById<View>(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_seek)
        val license = (state.error as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0
        writer.println("GSYEffects mode=$mode engine=$engine selection=${state.selection} " +
            "play=${bounds(play)} seek=${bounds(seek)} action=${bounds(action)} video=${bounds(player)} " +
            "requested=${state.requested} seeking=${state.seeking} license=$license " +
            "position=${session.currentPosition} first=${state.firstFrameMs} active=${state.active} " +
            "error=${state.error != null || renderError} filter=${renderer.renderedFilter} " +
            "glFrames=${renderer.renderedFrames} cues=${comments.visibleCueCount} " +
            "commentsMs=${comments.renderedPositionMs} ad=${ads?.isPlayingAd == true} " +
            "slot=${ads?.nextAdIndex ?: -1} skip=${ads?.canSkip() == true} " +
            "contentMs=${ads?.contentPositionMs ?: -1} adFailures=$adFailures")
    }
}
