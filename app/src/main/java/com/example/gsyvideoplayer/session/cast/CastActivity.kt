package com.example.gsyvideoplayer.session.cast

import android.graphics.Rect
import android.os.Bundle
import android.text.InputType
import android.text.format.DateUtils
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.gsyvideoplayer.R
import com.example.gsyvideoplayer.session.Engine
import com.example.gsyvideoplayer.session.Sample
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.cast.CastDevice
import com.shuyu.gsyvideoplayer.cast.CastRoute
import com.shuyu.gsyvideoplayer.cast.CastState
import com.shuyu.gsyvideoplayer.cast.dlna.JupnpDlnaProvider
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.ui.PlayerView
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.Locale

/** 17.0.0. The phone owns the decoder. Only an explicit selection sends a URL to a receiver. */
class CastActivity : AppCompatActivity() {
    private lateinit var controller: PlaybackController
    private lateinit var route: CastRoute
    private lateinit var routeEvents: PlaybackController.Subscription
    private var engine = Engine.MEDIA3
    private val video by lazy { PlayerView(this) }
    private val address by lazy { EditText(this) }
    private val status by lazy { TextView(this) }
    private val progress by lazy { SeekBar(this) }
    private val devices by lazy { column() }
    private val remote by lazy { column() }
    private lateinit var toggle: Button
    private lateinit var volume: Button
    private lateinit var backToPhone: Button
    private lateinit var detach: Button
    private lateinit var preview: Button
    private lateinit var choose: Button
    private lateinit var discover: Button
    private var listed: List<CastDevice>? = null
    private var dragging = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = column()
        val inset = (16 * resources.displayMetrics.density).toInt()
        content.setPadding(inset, inset, inset, inset)
        content.addView(TextView(this).apply {
            setText(R.string.session_cast_title)
            textSize = 22f
        })
        content.addView(video, MATCH_PARENT, inset * 12)
        video.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val height = (right - left) * 9 / 16
            if (height > 0 && view.layoutParams.height != height) {
                view.layoutParams = view.layoutParams.apply { this.height = height }
            }
        }
        content.addView(TextView(this).apply { setText(R.string.session_cast_instructions) })
        address.setHint(R.string.session_cast_address)
        address.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        address.setSingleLine(true)
        address.setText(Sample.MP4.web)
        content.addView(address)
        choose = content.button(R.string.demo_engine_picker) { chooseEngine() }
        preview = content.button(R.string.session_cast_preview) {
            media()?.let {
                controller.setMediaItem(it)
                controller.play()
            }
        }
        discover = content.button(R.string.session_cast_discover) { route.discover() }
        content.addView(status)
        content.addView(devices)
        content.addView(remote)
        progress.max = 1000
        progress.contentDescription = getString(R.string.session_cast_seek)
        progress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                seek(bar.progress)
            }
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser && !dragging) seek(value)
            }
        })
        remote.addView(progress)
        toggle = remote.button(R.string.session_cast_pause) {
            if (route.state().transport == CastState.PAUSED) route.play() else route.pause()
        }
        volume = remote.button(R.string.session_cast_volume) {
            val options = (0..10).map { getString(R.string.session_cast_percent, it * 10) }
            val target = route.state().device
            AlertDialog.Builder(this).setTitle(R.string.session_cast_volume)
                .setItems(options.toTypedArray()) { _, index ->
                    if (route.state().device === target && volume.isEnabled) route.setVolume(index / 10f)
                }.show()
        }
        backToPhone = remote.button(R.string.session_cast_return) { route.disconnect() }
        detach = remote.button(R.string.session_cast_detach) {
            AlertDialog.Builder(this).setMessage(R.string.session_cast_detach_warning)
                .setPositiveButton(R.string.session_cast_detach) { _, _ -> route.detach() }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
        setContentView(ScrollView(this).apply { addView(content, MATCH_PARENT, WRAP_CONTENT) })
        val initial = intent.getStringExtra("engine")
        open(Engine.entries.firstOrNull { it.name.equals(initial, true) } ?: Engine.MEDIA3)
        // Offline preview is never shared. A receiver selection explicitly loads the entered public URL.
        controller.setMediaItem(Sample.LOCAL.asItem(this))
        controller.play()
    }

    private fun seek(value: Int) {
        val state = route.state()
        if (state.seekable) route.seekTo(state.durationMs * value / 1000)
    }

    private fun chooseEngine() {
        val engines = Engine.entries
        AlertDialog.Builder(this).setTitle(R.string.demo_engine_picker)
            .setSingleChoiceItems(engines.map { getString(it.title) }.toTypedArray(), engine.ordinal) { dialog, index ->
                dialog.dismiss()
                val selected = engines[index]
                if (selected == engine) return@setSingleChoiceItems
                if (selected != Engine.ALI) open(selected)
                else AlertDialog.Builder(this).setMessage(R.string.demo_ali_notice)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.demo_ali_continue) { _, _ -> open(selected) }.show()
            }.show()
    }

    private fun open(selected: Engine) {
        val previous = if (::controller.isInitialized) controller.currentItem else null
        val position = if (previous != null && controller.state().ready) controller.currentPosition else 0L
        val start = previous != null && controller.state().requested && !controller.state().ended
        if (::controller.isInitialized) release()
        engine = selected
        choose.text = getString(R.string.demo_action_label, getString(R.string.demo_engine_picker), getString(engine.title))
        controller = PlaybackController.Builder(this, engine.factory)
            .withAudioFocus().addExtension(CastRoute.extension(this, ::JupnpDlnaProvider)).build()
        controller.setPrepareTimeoutMs(15_000)
        video.controller = controller
        route = controller.capability(CastRoute::class.java)
        routeEvents = route.addObserver(::render)
        if (previous != null) {
            controller.setPlayWhenReady(start)
            controller.setMediaItem(previous)
            if (position > 0) controller.seekTo(position)
        }
    }

    private fun media(): PlaybackItem? {
        val url = address.text.toString().trim()
        val extension = MimeTypeMap.getFileExtensionFromUrl(url).lowercase(Locale.ROOT)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        val item = if (url.isEmpty()) null else PlaybackItem.Builder("preview", url).mimeType(mime).build()
        if (!CastRoute.canShare(item)) {
            address.error = getString(R.string.session_cast_invalid)
            address.requestFocus()
            return null
        }
        address.error = null
        return item
    }

    private fun connect(device: CastDevice) {
        val item = media() ?: return
        if (item.url != controller.currentItem?.url) {
            controller.setMediaItem(item)
            controller.play()
        }
        route.connect(device, getString(R.string.demo_brand))
    }

    private fun render(state: CastRoute.State) {
        val target = state.device
        val casting = target != null
        video.setUseController(!casting)
        address.isEnabled = !casting
        choose.isEnabled = !casting
        preview.isEnabled = !casting
        discover.isEnabled = !casting
        devices.visibility = if (casting) View.GONE else View.VISIBLE
        remote.visibility = if (casting) View.VISIBLE else View.GONE
        if (listed !== state.devices) {
            listed = state.devices
            devices.removeAllViews()
            state.devices.forEach { device ->
                devices.button(R.string.session_cast_title) { connect(device) }.text =
                    getString(R.string.session_cast_device, device.name, device.address)
            }
        }
        if (target == null) {
            status.setText(when {
                state.error != null -> R.string.session_cast_failed
                state.discovering && state.devices.isEmpty() -> R.string.session_cast_searching
                state.discovering -> R.string.session_cast_pick
                else -> R.string.session_cast_idle
            })
            return
        }
        val label = when {
            state.returning -> R.string.session_cast_stopping
            state.error != null -> R.string.session_cast_warning
            state.transport == CastState.PLAYING -> R.string.session_cast_playing
            state.transport == CastState.PAUSED -> R.string.session_cast_paused
            state.transport == CastState.BUFFERING -> R.string.session_cast_buffering
            else -> R.string.session_cast_connecting
        }
        val time = DateUtils.formatElapsedTime(state.positionMs / 1000)
        val total = if (state.durationMs > 0) DateUtils.formatElapsedTime(state.durationMs / 1000)
            else getString(R.string.session_cast_unknown)
        status.text = getString(R.string.session_cast_status, target.name, getString(label), time, total)
        progress.isEnabled = state.seekable
        if (!dragging) progress.progress =
            if (state.durationMs > 0) (1000L * state.positionMs / state.durationMs).toInt() else 0
        toggle.isEnabled = !state.returning && state.transport in listOf(CastState.PLAYING, CastState.PAUSED, CastState.BUFFERING)
        toggle.setText(if (state.transport == CastState.PAUSED) R.string.session_cast_play else R.string.session_cast_pause)
        volume.isEnabled = toggle.isEnabled
        backToPhone.isEnabled = !state.returning
        detach.visibility = if (state.error != null && !state.returning) View.VISIBLE else View.GONE
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun LinearLayout.button(label: Int, action: () -> Unit): Button =
        Button(context).apply {
            setText(label)
            isAllCaps = false
            setOnClickListener { action() }
        }.also { addView(it, MATCH_PARENT, WRAP_CONTENT) }

    override fun onStop() {
        route.stopDiscovery() // Active transfers retain their service connection.
        super.onStop()
    }

    private fun release() {
        routeEvents.close()
        video.controller = null
        controller.close()
    }

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-cast") != true) {
            super.dump(prefix, fd, writer, args)
            return
        }
        if (!::controller.isInitialized || controller.isReleased) return
        val s = controller.state()
        val cast = route.state()
        fun bounds(view: View): String {
            val r = Rect()
            if (!view.getGlobalVisibleRect(r)) return "hidden"
            return "${r.left},${r.top},${r.right},${r.bottom}"
        }
        val license = (s.error as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0
        writer.println("GSYCast mode=CAST engine=$engine first=${s.firstFrameMs} position=${controller.currentPosition} " +
            "active=${s.active} error=${s.error != null} license=$license video=${bounds(video)} " +
            "discover=${bounds(discover)} discovering=${cast.discovering} discovered=${cast.discoveryReady} receivers=${cast.devices.size} " +
            "transport=${cast.transport} castWarning=${cast.error != null}")
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }
}
