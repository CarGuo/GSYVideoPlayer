package com.example.gsyvideoplayer.session

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.gsyvideoplayer.R
import com.example.gsyvideoplayer.utils.DemoVideoUrls
import com.shuyu.gsyvideoplayer.ali.AliPlaybackEngine
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.core.TrackSelection
import com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine
import com.shuyu.gsyvideoplayer.media3.Media3Engine

/** 17.0.0: only this composition root knows concrete engines. Both presentations use session APIs. */
internal enum class Engine(@StringRes val title: Int, val factory: PlaybackEngine.Factory,
                           val feedFactory: PlaybackEngine.Factory = factory) {
    MEDIA3(R.string.demo_engine_media3_name, PlaybackEngine.Factory { Media3Engine(it) }, PlaybackEngine.Factory { Media3Engine.forFeed(it) }),
    SYSTEM(R.string.demo_engine_system_name, PlaybackEngine.Factory { SystemPlaybackEngine(it) }),
    IJK(R.string.demo_engine_ijk_name, PlaybackEngine.Factory { IjkPlaybackEngine(it) }),
    ALI(R.string.demo_engine_ali_name, PlaybackEngine.Factory { AliPlaybackEngine(it) }),
}

internal enum class Sample(@StringRes val title: Int, val raw: Int = 0, val web: String = "") {
    LOCAL(R.string.demo_sample_local, R.raw.test),
    PORTRAIT(R.string.demo_sample_vertical, R.raw.test4),
    AUDIO(R.string.demo_sample_audio, R.raw.test3),
    SIGNAL(R.string.demo_sample_signal, R.raw.dual_audio_test),
    MP4(R.string.demo_online_mp4, web = DemoVideoUrls.MP4_BBB),
    HLS(R.string.demo_online_hls, web = DemoVideoUrls.HLS_MUX),
    DASH(R.string.demo_online_dash, web = DemoVideoUrls.DASH_ENVIVIO);

    fun asItem(context: Context): PlaybackItem {
        val url = if (raw == 0) web else "android.resource://${context.packageName}/$raw"
        return PlaybackItem(name, url)
    }
}

abstract class SessionDemoActivity : AppCompatActivity() {
    private var engine = Engine.MEDIA3
    private var sample = Sample.LOCAL
    private lateinit var controller: PlaybackController

    final override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val restored = savedInstanceState?.getString("engine") ?: intent.getStringExtra("engine")
        engine = Engine.entries.find { it.name == restored } ?: Engine.MEDIA3
        val media = savedInstanceState?.getString("sample")
        sample = Sample.entries.find { it.name == media } ?: Sample.LOCAL
        openSession(savedInstanceState?.getLong("position") ?: 0,
            savedInstanceState?.getBoolean("muted") ?: false,
            savedInstanceState?.getBoolean("requested") ?: true)
    }

    private fun openSession(position: Long, muted: Boolean, requested: Boolean) {
        controller = PlaybackController.Builder(this, engine.factory).withAudioFocus().build()
        controller.setPrepareTimeoutMs(15_000L)
        controller.setMuted(muted)
        controller.setPlayWhenReady(requested)
        controller.setMediaItem(sample.asItem(this))
        if (position > 0) controller.seekTo(position)
        bind(controller)
    }

    protected abstract fun bind(session: PlaybackController)
    protected abstract fun unbind()

    protected fun engineName(): String = engine.name

    protected fun engineLabel(): String =
        getString(R.string.demo_action_label, getString(R.string.demo_engine_picker), getString(engine.title))

    protected fun mediaLabel(): String =
        getString(R.string.demo_action_label, getString(R.string.demo_sample_picker), getString(sample.title))

    protected fun describe(state: PlaybackController.State): String = when {
        (state.error as? AliPlaybackException)?.isLicenseError == true -> getString(R.string.demo_ali_rejected)
        state.error is java.util.concurrent.TimeoutException -> getString(R.string.demo_session_timed_out)
        state.seekError != null -> getString(R.string.demo_session_seek_failed)
        state.firstFrameMs >= 0 -> getString(R.string.demo_session_timing, state.sessionId, state.firstFrameMs)
        state.audioReady -> getString(R.string.demo_session_audio, state.sessionId)
        else -> getString(R.string.demo_session_label, state.sessionId)
    }

    private fun changeEngine(next: Engine) {
        if (next == engine) return
        val previous = controller.state()
        val useWeb = sample == Sample.DASH && next != Engine.MEDIA3
        val position = if (!useWeb && previous.ready && !previous.ended) controller.currentPosition else 0L
        closeSession()
        engine = next
        if (useWeb) sample = Sample.MP4
        openSession(position, previous.muted, previous.requested && !previous.ended)
    }

    protected fun chooseEngine() {
        AlertDialog.Builder(this).setTitle(R.string.demo_engine_picker)
            .setSingleChoiceItems(Engine.entries.map { getString(it.title) }.toTypedArray(), engine.ordinal) { dialog, i ->
                dialog.dismiss()
                val next = Engine.entries[i]
                if (next == Engine.ALI && next != engine) {
                    AlertDialog.Builder(this).setTitle(next.title).setMessage(R.string.demo_ali_notice)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.demo_ali_continue) { _, _ -> changeEngine(next) }.show()
                } else changeEngine(next)
            }.show()
    }

    protected fun chooseMedia() {
        val choices = Sample.entries.filter {
            it != Sample.DASH || engine == Engine.MEDIA3
        }
        AlertDialog.Builder(this).setTitle(R.string.demo_sample_picker)
            .setSingleChoiceItems(choices.map { getString(it.title) }.toTypedArray(), choices.indexOf(sample)) { dialog, i ->
                dialog.dismiss()
                sample = choices[i]
                controller.setMediaItem(sample.asItem(this))
                controller.play()
            }.show()
    }

    protected fun chooseTrack() {
        val target = controller
        val selection = target.state().selection
        val capability = target.capability(TrackSelection::class.java)
        val tracks = capability?.tracks().orEmpty().filter { it.type == TrackSelection.AUDIO && it.supported }
        if (capability == null || tracks.isEmpty()) {
            Toast.makeText(this, R.string.demo_track_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = tracks.mapIndexed { i, track ->
            // 17.0.0: both AAC tracks are language-neutral test signals with different pulse rates.
            if (sample == Sample.SIGNAL && tracks.size == 2) getString(R.string.demo_signal_rate, i + 1)
            else listOfNotNull(track.label, track.language).filter(String::isNotBlank).distinct().joinToString(" · ")
                .ifBlank { getString(R.string.demo_track_number, i + 1) }
        }.toMutableList()
        if (capability.canAuto(TrackSelection.AUDIO)) labels.add(getString(R.string.demo_track_auto))
        AlertDialog.Builder(this).setTitle(R.string.demo_audio_track)
            .setSingleChoiceItems(labels.toTypedArray(), tracks.indexOfFirst { it.selected }) { dialog, i ->
                dialog.dismiss()
                if (target.isReleased || target.state().selection != selection) return@setSingleChoiceItems
                val accepted = if (i == tracks.size) capability.auto(TrackSelection.AUDIO)
                    else capability.select(tracks[i].id)
                if (!accepted) Toast.makeText(this, R.string.demo_track_failed, Toast.LENGTH_SHORT).show()
            }.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("engine", engine.name)
        outState.putString("sample", sample.name)
        val state = controller.state()
        outState.putBoolean("muted", state.muted)
        outState.putBoolean("requested", state.requested && !state.ended)
        if (state.ready && !state.ended) outState.putLong("position", controller.currentPosition)
        super.onSaveInstanceState(outState)
    }

    private fun closeSession() {
        unbind()
        controller.close()
    }

    override fun onDestroy() {
        closeSession()
        super.onDestroy()
    }
}
