package com.example.gsyvideoplayer.session.media

import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.ui.SubtitleView
import com.example.gsyvideoplayer.R
import com.example.gsyvideoplayer.session.Engine
import com.example.gsyvideoplayer.session.Sample
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.DecoderPreference
import com.shuyu.gsyvideoplayer.core.OfflineMediaStore
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.TrackSelection
import com.shuyu.gsyvideoplayer.ui.PlayerView
import java.io.FileDescriptor
import java.io.InputStream
import java.io.PrintWriter
import java.util.concurrent.Executors

/** 17.0.0. All five examples use the same source, lifecycle, controls and controller. */
class MediaActivity : AppCompatActivity() {
    private enum class Mode(val title: Int) {
        SOURCE(R.string.media_source), CACHE(R.string.media_cache), SUBTITLES(R.string.media_subtitles),
        TRACKS(R.string.media_tracks), CODEC(R.string.media_codec)
    }

    private enum class Operation { DOWNLOAD, INSPECT, REMOVE }

    private var mode = Mode.SOURCE
    private var engine = Engine.MEDIA3
    private var preference = DecoderPreference.DEFAULT
    private lateinit var controller: PlaybackController
    private lateinit var source: MediaSource
    private lateinit var player: PlayerView
    private lateinit var panel: LinearLayout
    private lateinit var status: TextView
    private lateinit var headline: TextView
    private lateinit var engineButton: Button
    private lateinit var note: TextView
    private lateinit var subtitles: SubtitleView
    private lateinit var captionsEnabled: CheckBox
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var preserve = true
    private var offline = false
    private var currentOp: Operation? = null
    private var cancellation: CancellationSignal? = null
    private var localStatus: OfflineMediaStore.Status? = null
    private var storeError = false
    private var storageFailure = "none"
    private var subtitleGeneration = 0
    private var track: CaptionTrack? = null
    private var captionSource = ""
    private var captionSize = 18
    private var captionDelay = 0L
    private var shownCues = 0
    private var previousCues: List<androidx.media3.common.text.Cue>? = null
    private val captionTick = object : Runnable {
        override fun run() {
            if (closed || mode != Mode.SUBTITLES || !::controller.isInitialized) return
            updateCues()
            main.postDelayed(this, 100)
        }
    }

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) changeSource(MediaSource(uri.toString(), R.string.media_file))
    }
    private val openSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) loadCaptions("FILE") { requireNotNull(contentResolver.openInputStream(uri)) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = Mode.entries.firstOrNull { it.name.equals(intent.getStringExtra("mode"), true) } ?: Mode.SOURCE
        val key = savedInstanceState?.getString("engine") ?: intent.getStringExtra("engine")
        engine = Engine.entries.firstOrNull { it.name == key } ?: Engine.MEDIA3
        val initial = when (mode) {
            Mode.CACHE -> Sample.MP4
            Mode.TRACKS -> Sample.SIGNAL
            else -> Sample.LOCAL
        }
        source = sample(initial)
        createLayout()
        openSession()
        if (mode == Mode.SUBTITLES) bundledCaptions(true)
    }

    private fun sample(value: Sample) = MediaSource(value.asItem(this).url, value.title)

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    private fun createLayout() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.rgb(241, 245, 247))
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(button(R.id.media_back, R.string.feed_back) { finish() })
        top.addView(label().apply {
            textSize = 17f
            setText(mode.title)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        root.addView(top, MATCH_PARENT, WRAP_CONTENT)
        player = PlayerView(this)
        root.addView(player, MATCH_PARENT, playerHeight())
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(16))
        }
        root.addView(ScrollView(this).apply { addView(panel, MATCH_PARENT, WRAP_CONTENT) },
            LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        headline = label(R.id.media_headline)
        status = label(R.id.media_status)
        panel.addView(headline)
        panel.addView(status)
        engineButton = button(R.id.media_engine, engine.title, ::chooseEngine)
        row(engineButton, button(R.id.media_samples, R.string.media_samples, ::chooseSample))
        row(button(R.id.media_url, R.string.media_url, ::enterUrl),
            button(R.id.media_file, R.string.media_file) { openFile.launch(arrayOf("video/*", "audio/*")) })
        note = label()
        when (mode) {
            Mode.SOURCE -> {
                panel.addView(toggle(R.id.media_preserve, R.string.media_preserve, true) { preserve = it })
                note.setText(R.string.media_live_help)
            }
            Mode.CACHE -> {
                note.id = R.id.media_cache_status
                row(button(R.id.media_download, R.string.media_download) { operate(Operation.DOWNLOAD) },
                    button(R.id.media_cancel, R.string.media_cancel) { cancelJob() })
                row(button(R.id.media_play, R.string.media_play) { load(false) },
                    button(R.id.media_offline, R.string.media_offline) { load(true) })
                row(button(R.id.media_inspect, R.string.media_inspect) { operate(Operation.INSPECT) },
                    button(R.id.media_remove, R.string.media_remove) {
                        AlertDialog.Builder(this).setMessage(R.string.media_remove_prompt)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.media_remove) { _, _ -> operate(Operation.REMOVE) }.show()
                    })
            }
            Mode.SUBTITLES -> {
                subtitles = SubtitleView(this).apply {
                    setBottomPaddingFraction(.28f)
                    setApplyEmbeddedFontSizes(false)
                }
                player.overlayContainer.addView(subtitles, MATCH_PARENT, MATCH_PARENT)
                row(button(R.id.media_vtt, R.string.media_caption_vtt) { bundledCaptions(true) },
                    button(R.id.media_srt, R.string.media_caption_srt) { bundledCaptions(false) })
                captionsEnabled = toggle(R.id.media_caption_toggle, R.string.media_caption_toggle, true) { updateCues() }
                row(captionsEnabled, button(R.id.media_caption_file, R.string.media_caption_file) {
                    openSubtitle.launch(arrayOf("*/*"))
                })
                row(button(R.id.media_smaller, R.string.media_caption_smaller) { changeStyle(-2, 0) },
                    button(R.id.media_larger, R.string.media_caption_larger) { changeStyle(2, 0) })
                row(button(R.id.media_earlier, R.string.media_caption_earlier) { changeStyle(0, -500) },
                    button(R.id.media_later, R.string.media_caption_later) { changeStyle(0, 500) })
                changeStyle(0, 0)
            }
            Mode.TRACKS -> row(button(R.id.media_audio, R.string.media_audio) { chooseTrack(TrackSelection.AUDIO) },
                button(R.id.media_video, R.string.media_video) { chooseTrack(TrackSelection.VIDEO) })
            Mode.CODEC -> {
                note.id = R.id.media_decoder_status
                row(button(R.id.media_decoder, R.string.media_decoder, ::chooseDecoder))
            }
        }
        panel.addView(note)
        setContentView(root)
    }

    private fun playerHeight(): Int {
        val config = resources.configuration
        return dp(minOf(config.screenWidthDp * 9 / 16, config.screenHeightDp * 2 / 5))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        player.layoutParams = player.layoutParams.apply { height = playerHeight() }
    }

    private fun label(viewId: Int = View.NO_ID) = TextView(this).apply {
        id = viewId
        setTextColor(Color.rgb(21, 54, 66))
        textSize = 14f
        setPadding(dp(6), dp(5), dp(6), dp(5))
    }

    private fun button(viewId: Int, title: Int, action: () -> Unit) = Button(this).apply {
        id = viewId
        setText(title)
        isAllCaps = false
        minHeight = dp(48)
        setOnClickListener { action() }
    }

    private fun toggle(viewId: Int, title: Int, value: Boolean, change: (Boolean) -> Unit) = CheckBox(this).apply {
        id = viewId
        setText(title)
        isChecked = value
        setOnCheckedChangeListener { _, enabled -> change(enabled) }
    }

    private fun row(vararg views: View) {
        panel.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            views.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        }, MATCH_PARENT, WRAP_CONTENT)
    }

    private fun toast(label: Int) = Toast.makeText(this, label, Toast.LENGTH_SHORT).show()

    private fun openSession(next: Engine = engine, decoder: DecoderPreference = preference) {
        val previous = if (::controller.isInitialized) controller.state() else null
        val offset = if (previous?.ready == true && !previous.ended && !source.live) controller.currentPosition else 0
        val playing = previous?.requested ?: true
        val selected = previous == null || previous.index >= 0
        val sameBackend = next == engine
        if (previous != null) {
            player.controller = null
            controller.close()
        }
        engine = next
        preference = decoder
        controller = PlaybackController.Builder(this, engine.decoderFactory(preference)).withAudioFocus().build()
        controller.setMuted(previous?.muted ?: false)
        controller.setPrepareTimeoutMs(15_000L)
        player.controller = controller
        engineButton.setText(engine.title)
        controller.addObserver(::render)
        if (mode != Mode.CACHE) {
            load(false, offset, playing)
        } else {
            localStatus = null
            offline = false
            updateStorage()
            if (sameBackend && previous != null && selected) load(false, offset, playing)
            else refreshSourceLabel()
        }
        if (mode == Mode.CODEC) {
            val canChoose = engine != Engine.SYSTEM
            findViewById<Button>(R.id.media_decoder).apply {
                isEnabled = canChoose
                setText(if (canChoose) decoderLabel(preference) else R.string.media_default)
            }
            note.setText(if (canChoose) R.string.media_decoder_hint else R.string.media_decoder_system)
        }
    }

    private fun load(localOnly: Boolean, offset: Long = 0L, requested: Boolean = true) {
        offline = localOnly
        val item = source.item(mode == Mode.CACHE, localOnly)
        if (controller.state().index >= 0) controller.stop()
        controller.setPlayWhenReady(requested)
        controller.setMediaItem(item)
        if (offset > 0 && !source.live) controller.seekTo(offset)
        refreshSourceLabel()
    }

    private fun refreshSourceLabel() {
        val label = getString(source.title)
        headline.text = when {
            offline -> getString(R.string.demo_action_label, label, getString(R.string.media_offline))
            source.live -> getString(R.string.demo_action_label, label, getString(R.string.media_live))
            else -> label
        }
    }

    private fun changeSource(next: MediaSource) {
        val state = controller.state()
        val restore = preserve && mode == Mode.SOURCE && !source.live && !next.live && state.ready && !state.ended
        val offset = if (restore) controller.currentPosition else 0L
        source = next
        if (mode == Mode.CACHE) {
            controller.stop()
            offline = false
            localStatus = null
            storeError = false
            refreshSourceLabel()
            updateStorage()
        } else {
            if (mode == Mode.SUBTITLES) {
                ++subtitleGeneration
                track = null
                captionSource = ""
                updateCues()
            }
            load(false, offset, !restore || state.requested)
        }
    }

    private fun render(state: PlaybackController.State) {
        status.text = when {
            (state.error as? AliPlaybackException)?.isLicenseError == true -> getString(R.string.demo_ali_rejected)
            state.error is java.util.concurrent.TimeoutException -> getString(R.string.demo_session_timed_out)
            state.error != null -> getString(R.string.media_failed)
            state.seekError != null -> getString(R.string.demo_session_seek_failed)
            state.index < 0 -> ""
            state.firstFrameMs >= 0 -> getString(R.string.demo_session_timing, state.sessionId, state.firstFrameMs)
            state.audioReady -> getString(R.string.demo_session_audio, state.sessionId)
            else -> getString(R.string.demo_session_label, state.sessionId)
        }
        if (mode == Mode.CODEC && engine != Engine.SYSTEM) {
            // 17.0.0. A preference can fall back to software on the current device.
            val active = if (state.firstFrameMs >= 0) currentDecoder() else ""
            note.text = if (active.isEmpty()) getString(R.string.media_decoder_hint)
                else getString(R.string.media_decoder_active, active)
        }
        if (mode == Mode.TRACKS) {
            val tracks = controller.capability(TrackSelection::class.java)?.tracks().orEmpty()
            val audio = tracks.filter { it.type == TrackSelection.AUDIO }
            val video = tracks.filter { it.type == TrackSelection.VIDEO }
            findViewById<Button>(R.id.media_audio).isEnabled = audio.any { it.supported }
            findViewById<Button>(R.id.media_video).isEnabled = video.any { it.supported }
            note.text = getString(R.string.media_track_count, audio.size, video.size)
        }
    }

    private fun chooseEngine() {
        AlertDialog.Builder(this).setTitle(R.string.demo_engine_picker)
            .setSingleChoiceItems(Engine.entries.map { getString(it.title) }.toTypedArray(), engine.ordinal) { d, i ->
                d.dismiss()
                val next = Engine.entries[i]
                if (next == engine) return@setSingleChoiceItems
                if (next == Engine.ALI) {
                    AlertDialog.Builder(this).setMessage(R.string.demo_ali_notice)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.demo_ali_continue) { _, _ -> openSession(next, DecoderPreference.DEFAULT) }.show()
                } else openSession(next, DecoderPreference.DEFAULT)
            }.show()
    }

    private fun chooseSample() {
        val samples = Sample.entries.filter { it != Sample.DASH || engine == Engine.MEDIA3 }
        AlertDialog.Builder(this).setTitle(R.string.demo_sample_picker)
            .setItems(samples.map { getString(it.title) }.toTypedArray()) { _, i -> changeSource(sample(samples[i])) }
            .show()
    }

    private fun enterUrl() {
        val address = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
            setHint(R.string.media_url_hint)
            isSaveEnabled = false
        }
        val live = CheckBox(this).apply { setText(R.string.media_live) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(address, MATCH_PARENT, WRAP_CONTENT)
            addView(live)
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.media_url).setView(content)
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val chosen = MediaSource.online(address.text.toString(), live.isChecked)
            if (chosen == null) address.error = getString(R.string.media_url_error)
            else {
                dialog.dismiss()
                changeSource(chosen)
            }
        }
    }

    private fun chooseTrack(type: Int) {
        val target = controller
        val selection = target.state().selection
        val capability = target.capability(TrackSelection::class.java)
        val list = capability?.tracks().orEmpty().filter { it.type == type && it.supported }
        if (list.isEmpty() || capability == null) return toast(R.string.media_track_none)
        val labels = list.mapIndexed { index, track ->
            val detail = listOf(track.label, track.language).filter(String::isNotBlank).distinct().joinToString(" · ")
            val title = getString(R.string.demo_track_number, index + 1)
            if (detail.isEmpty()) title else getString(R.string.demo_action_label, title, detail)
        }.toMutableList()
        if (capability.canAuto(type)) labels.add(getString(R.string.demo_track_auto))
        val title = if (type == TrackSelection.AUDIO) R.string.media_audio else R.string.media_video
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), list.indexOfFirst { it.selected }) { dialog, i ->
                dialog.dismiss()
                if (target.isReleased || target.state().selection != selection) return@setSingleChoiceItems
                val accepted = if (i == list.size) capability.auto(type) else capability.select(list[i].id)
                if (!accepted) toast(R.string.demo_track_failed)
            }.show()
    }

    private fun decoderLabel(option: DecoderPreference) = when (option) {
        DecoderPreference.DEFAULT -> R.string.media_default
        DecoderPreference.PREFER_HARDWARE -> R.string.media_hardware
        DecoderPreference.PREFER_SOFTWARE -> R.string.media_software
    }

    private fun chooseDecoder() {
        val options = DecoderPreference.entries
        AlertDialog.Builder(this).setTitle(R.string.media_decoder)
            .setSingleChoiceItems(options.map { getString(decoderLabel(it)) }.toTypedArray(), preference.ordinal) { dialog, i ->
                dialog.dismiss()
                if (options[i] != preference) openSession(engine, options[i])
            }.show()
    }

    private fun changeStyle(size: Int, delay: Long) {
        captionSize = (captionSize + size).coerceIn(10, 36)
        captionDelay = (captionDelay + delay).coerceIn(-30_000L, 30_000L)
        subtitles.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, captionSize.toFloat())
        note.text = getString(R.string.media_caption_info, captionSize, captionDelay)
    }

    private fun bundledCaptions(vtt: Boolean) {
        loadCaptions(if (vtt) "VTT" else "SRT") {
            resources.openRawResource(if (vtt) R.raw.demo_subtitle_vtt else R.raw.demo_subtitle)
        }
    }

    private fun loadCaptions(name: String, open: () -> InputStream) {
        val generation = ++subtitleGeneration
        worker.execute {
            val parsed = try { open().use(CaptionTrack::read) } catch (_: Exception) { null }
            main.post {
                if (closed || generation != subtitleGeneration) return@post
                if (parsed == null) toast(R.string.media_caption_error)
                else {
                    track = parsed
                    captionSource = name
                    captionsEnabled.isChecked = true
                    updateCues()
                }
            }
        }
    }

    private fun updateCues() {
        val cues = if (!captionsEnabled.isChecked) emptyList()
            else track?.at(controller.currentPosition - captionDelay).orEmpty()
        if (previousCues != cues) {
            subtitles.setCues(cues)
            previousCues = cues
            shownCues = cues.size
        }
    }

    private fun updateStorage() {
        val idle = currentOp == null
        val canDownload = engine.createStore().supports(source.item(true))
        listOf(R.id.media_engine, R.id.media_samples, R.id.media_url, R.id.media_file, R.id.media_play)
            .forEach { findViewById<View>(it).isEnabled = idle }
        listOf(R.id.media_download, R.id.media_inspect, R.id.media_remove)
            .forEach { findViewById<View>(it).isEnabled = idle && canDownload }
        findViewById<View>(R.id.media_offline).isEnabled = idle && canDownload && localStatus == OfflineMediaStore.Status.READY
        findViewById<View>(R.id.media_cancel).isEnabled = currentOp == Operation.DOWNLOAD
        note.setText(when {
            currentOp != null -> R.string.media_cache_busy
            !canDownload -> R.string.media_cache_blocked
            storeError -> R.string.media_cache_failed
            localStatus == OfflineMediaStore.Status.READY -> R.string.media_cache_ready
            localStatus == OfflineMediaStore.Status.PARTIAL -> R.string.media_cache_partial
            localStatus == OfflineMediaStore.Status.MISSING -> R.string.media_cache_missing
            else -> R.string.media_cache_hint
        })
    }

    private fun operate(operation: Operation) {
        if (currentOp != null) return
        val request = source.item(true)
        val storage = engine.createStore()
        if (!storage.supports(request)) return
        if (operation != Operation.INSPECT) {
            controller.stop()
            offline = false
            refreshSourceLabel()
        }
        val app = applicationContext
        currentOp = operation
        storageFailure = "none"
        val signal = CancellationSignal()
        cancellation = signal
        localStatus = null
        storeError = false
        updateStorage()
        worker.execute {
            var last = 0L
            var failure = "none"
            val result = try {
                when (operation) {
                    Operation.DOWNLOAD -> storage.download(app, request, signal) { bytes, total ->
                        val now = SystemClock.elapsedRealtime()
                        if (now - last >= 200) {
                            last = now
                            main.post {
                                if (closed || signal !== cancellation || signal.isCanceled) return@post
                                val value = Formatter.formatShortFileSize(app, bytes)
                                note.text = if (total > 0) getString(R.string.media_cache_progress,
                                    value, Formatter.formatShortFileSize(app, total))
                                else getString(R.string.media_cache_unknown_size, value)
                            }
                        }
                    }
                    Operation.REMOVE -> storage.remove(app, request)
                    Operation.INSPECT -> Unit
                }
                storage.inspect(app, request)
            } catch (exception: Exception) {
                failure = operation.name + "_" + exception.javaClass.simpleName
                null
            }
            main.post {
                if (closed || signal !== cancellation) return@post
                currentOp = null
                cancellation = null
                localStatus = result
                storageFailure = failure
                storeError = !signal.isCanceled && result == null
                updateStorage()
                if (signal.isCanceled) note.setText(R.string.media_cache_cancelled)
            }
        }
    }

    private fun cancelJob() {
        val signal = cancellation ?: return
        if (currentOp != Operation.DOWNLOAD) return
        findViewById<View>(R.id.media_cancel).isEnabled = false
        // Disconnecting a network socket can block. Do not queue cancellation
        // behind the very download it must stop.
        Thread({ signal.cancel() }, "GSY cancel download").start()
    }

    override fun onResume() {
        super.onResume()
        if (mode == Mode.SUBTITLES) main.post(captionTick)
    }

    override fun onPause() {
        main.removeCallbacks(captionTick)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("engine", engine.name)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        closed = true
        cancelJob()
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
        player.controller = null
        controller.close()
        super.onDestroy()
    }

    private fun currentDecoder() =
        controller.capability(com.shuyu.gsyvideoplayer.core.VideoDecoderInfo::class.java)
            ?.videoDecoderName.orEmpty()

    // Only expose bounded, non-sensitive evidence from the debug Demo.
    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-media") != true) return super.dump(prefix, fd, writer, args)
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 || closed || !::controller.isInitialized) return
        val state = controller.state()
        val tracks = controller.capability(TrackSelection::class.java)?.tracks().orEmpty()
        val audio = tracks.filter { it.type == TrackSelection.AUDIO && it.supported }
        val video = tracks.filter { it.type == TrackSelection.VIDEO && it.supported }
        val error = state.error as? AliPlaybackException
        val decoder = currentDecoder().replace(' ', '_').ifEmpty { "pending" }
        val box = android.graphics.Rect()
        val bounds = if (player.getGlobalVisibleRect(box))
            "${box.left},${box.top},${box.right},${box.bottom}" else "hidden"
        writer.println("GSYMedia pixels=$bounds mode=$mode engine=$engine session=${state.sessionId} " +
            "frameMs=${state.firstFrameMs} active=${state.active} requested=${state.requested} " +
            "ready=${state.ready} position=${controller.currentPosition} seeking=${state.seeking} " +
            "audio=${audio.size} selected=${audio.indexOfFirst { it.selected }} video=${video.size} " +
            "codec=$preference decoderName=$decoder muted=${state.muted} captions=$captionSource cues=$shownCues size=$captionSize delay=$captionDelay " +
            "storage=$localStatus operation=$currentOp storageFailed=$storeError reason=$storageFailure offline=$offline live=${source.live} " +
            "license=${error?.takeIf { it.isLicenseError }?.code ?: 0} failed=${state.error != null}")
        // UI Automator waits indefinitely on continuously changing playback clocks.
        // Report visible tap positions only. Test actions still go through Android input.
        for (i in 0 until panel.childCount) {
            val row = panel.getChildAt(i) as? LinearLayout ?: continue
            for (j in 0 until row.childCount) {
                val button = row.getChildAt(j)
                val rect = android.graphics.Rect()
                if (button.id != View.NO_ID && button.isEnabled && button.getGlobalVisibleRect(rect) &&
                    rect.height() >= button.height / 2) {
                    writer.println("GSYButton ${resources.getResourceEntryName(button.id)} ${rect.centerX()} ${rect.centerY()}")
                }
            }
        }
    }
}
