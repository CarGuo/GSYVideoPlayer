package com.example.gsyvideoplayer.session

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.OneShotPreDrawListener
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.FeedEngineFactory
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.ui.PlayerView
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.concurrent.Executors
import kotlin.math.abs

/** 17.0.0. One attached output follows a row, the detail page and system PiP.
 * Only selecting a different clip creates a playback attempt. */
class ListDetailActivity : AppCompatActivity() {
    private val engine by lazy {
        Engine.entries.find { it.name.equals(intent.getStringExtra("engine"), true) } ?: Engine.MEDIA3
    }
    private val clips = listOf(
        R.raw.test to R.string.demo_sample_local,
        R.raw.test4 to R.string.demo_sample_vertical,
        R.raw.test1 to R.string.list_detail_wide_hevc,
        R.raw.test5 to R.string.list_detail_tall_hevc,
        R.raw.dual_audio_test to R.string.demo_sample_signal
    )
    private val posters = Executors.newSingleThreadExecutor()
    private val rows = mutableListOf<ImageView>()
    private val links = mutableListOf<Button>()
    private val header by lazy { LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL } }
    private val back by lazy { action(R.string.feed_back) { navigateBack() } }
    private val picture by lazy { action(R.string.list_detail_pip) { enterPicture() } }
    private val heading by lazy { label(19f) }
    private val status by lazy { label(13f) }
    private val viewport by lazy { ScrollView(this).apply { isFillViewport = true } }
    private val content by lazy { FrameLayout(this) }
    private val list by lazy { column() }
    private val details by lazy { column() }
    private val spacer by lazy { View(this) }
    private val titleView by lazy { label(21f) }
    private val video by lazy { PlayerView(this) }
    private val pictureOwner = Any()
    private lateinit var session: PlaybackController
    private var inPicture = false
    private var inDetail = false
    private var listOffset = 0
    private var restoring = true
    private var restoration: OneShotPreDrawListener? = null
    private var revision = 0
    private var rowHeight = 0
    private val settle = Runnable {
        if (inDetail || inPicture || restoring || session.isReleased) return@Runnable
        val index = visibleClip(rows.map { it.top }, rowHeight, viewport.scrollY, viewport.height, list.height)
        if (index >= 0) select(index)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inPicture = isInPictureInPictureMode
        inDetail = savedInstanceState?.getBoolean("detail") ?: false
        listOffset = savedInstanceState?.getInt("offset") ?: 0
        val index = savedInstanceState?.getInt("clip")?.coerceIn(clips.indices) ?: 0
        session = PlaybackController.Builder(this, FeedEngineFactory(engine.feedFactory)).withAudioFocus().build()
        session.setPrepareTimeoutMs(15_000L)
        session.setPreloadDurationMs(1_500L)
        session.setMuted(savedInstanceState?.getBoolean("muted") ?: false)
        session.setPlayWhenReady(savedInstanceState?.getBoolean("play") ?: true)
        session.setItems(clips.map { (raw, _) -> PlaybackItem("clip-$raw", "android.resource://$packageName/$raw") }, index)
        savedInstanceState?.getLong("position")?.takeIf { it > 0 }?.let(session::seekTo)

        header.addView(back)
        header.addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(picture)
        list.addView(label(14f).apply { setText(R.string.list_detail_hint) })
        clips.forEachIndexed { i, (raw, title) ->
            val poster = ImageView(this).apply {
                setBackgroundColor(Color.BLACK)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = getString(title)
                setOnClickListener { openDetails(i) }
            }
            rows += poster
            list.addView(poster, MATCH_PARENT, dp(180))
            loadPoster(raw, poster)
            val link = action(title) { openDetails(i) }.apply {
                text = getString(R.string.list_detail_open, i + 1, getString(title))
            }
            links += link
            list.addView(link, MATCH_PARENT, WRAP_CONTENT)
        }
        details.addView(spacer, MATCH_PARENT, dp(180))
        details.addView(titleView)
        details.addView(label(16f).apply { setText(R.string.list_detail_about) })
        content.addView(list, MATCH_PARENT, WRAP_CONTENT)
        content.addView(details, MATCH_PARENT, WRAP_CONTENT)
        content.addView(video, MATCH_PARENT, dp(180))
        viewport.addView(content)
        val root = column()
        root.addView(header)
        root.addView(status)
        root.addView(viewport, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(root)
        video.controller = session
        session.addObserver { state ->
            val message = when {
                (state.error as? AliPlaybackException)?.isLicenseError == true -> getString(R.string.demo_ali_rejected)
                state.error != null -> getString(R.string.session_library_failed)
                state.seekError != null -> getString(R.string.demo_session_seek_failed)
                state.firstFrameMs >= 0 -> getString(R.string.demo_session_timing, state.sessionId, state.firstFrameMs)
                else -> getString(R.string.demo_session_label, state.sessionId)
            }
            status.text = getString(R.string.list_detail_status, getString(engine.title), message)
        }
        onBackPressedDispatcher.addCallback(this) { navigateBack() }
        viewport.setOnScrollChangeListener { _, _, y, _, _ ->
            if (!restoring && !inDetail && !inPicture) {
                listOffset = y
                viewport.removeCallbacks(settle)
                viewport.postDelayed(settle, 120)
            }
        }
        viewport.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (r - l != oldR - oldL || b - t != oldB - oldT) {
                sizeRows()
                restoreViewport()
            }
        }
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placePlayer() }
        renderPage()
    }

    private fun select(index: Int) {
        if (index == session.state().index) return
        session.select(index)
        session.play()
        placePlayer()
    }

    private fun openDetails(index: Int) {
        viewport.removeCallbacks(settle)
        listOffset = viewport.scrollY
        select(index)
        inDetail = true
        renderPage()
    }

    private fun navigateBack() {
        if (!inDetail) return finish()
        inDetail = false
        renderPage()
    }

    private fun renderPage() {
        restoring = true
        viewport.removeCallbacks(settle)
        heading.setText(if (inDetail) R.string.list_detail_page else R.string.list_detail_title)
        titleView.setText(clips[session.state().index].second)
        header.visibility = if (inPicture) View.GONE else View.VISIBLE
        status.visibility = header.visibility
        list.visibility = if (!inPicture && !inDetail) View.VISIBLE else View.GONE
        details.visibility = if (!inPicture && inDetail) View.VISIBLE else View.GONE
        video.setUseController(!inPicture)
        sizeRows()
        restoreViewport()
    }

    // 17.0.0. PiP exit may deliver a new window size after the first pre-draw.
    // Preserve the list anchor across all layout passes. A clamped scroll during
    // measurement must never trigger autoplay or replace the saved offset.
    private fun restoreViewport() {
        viewport.removeCallbacks(settle)
        restoring = true
        val generation = ++revision
        restoration?.removeListener()
        restoration = OneShotPreDrawListener.add(viewport) {
            restoration = null
            if (session.isReleased) return@add
            if (list.isLayoutRequested && !inDetail && !inPicture) {
                restoreViewport()
                return@add
            }
            val target = if (inDetail || inPicture) 0 else {
                val row = rows[session.state().index]
                val centered = row.top - (viewport.height - row.height) / 2
                // Preserve the exact pixel offset where possible. If rotation
                // moved that row out of view, keep the selected video in view.
                if (row.bottom <= listOffset || row.top >= listOffset + viewport.height) centered else listOffset
            }
            viewport.scrollTo(0, target.coerceAtLeast(0))
            viewport.postOnAnimation { if (generation == revision) restoring = false }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::session.isInitialized && !session.isReleased) restoreViewport()
    }

    private fun sizeRows() {
        if (viewport.height <= 0 || viewport.width <= 0) return
        rowHeight = minOf(viewport.width * 9 / 16, viewport.height * 3 / 4).coerceAtLeast(dp(112))
        for (view in rows + spacer) {
            if (view.layoutParams.height != rowHeight) view.layoutParams = view.layoutParams.apply { height = rowHeight }
        }
        placePlayer()
    }

    private fun placePlayer() {
        if (session.isReleased || rowHeight <= 0) return
        val top = if (inDetail || inPicture) 0 else rows[session.state().index].top
        val h = if (inPicture) viewport.height else rowHeight
        val params = video.layoutParams as FrameLayout.LayoutParams
        if (params.topMargin != top || params.height != h) {
            params.topMargin = top
            params.height = h
            video.layoutParams = params
        }
    }

    private fun enterPicture() {
        val supported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        if (supported) session.setForeground(pictureOwner, true)
        val entered = supported && try {
            val source = Rect()
            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
            if (video.getGlobalVisibleRect(source)) params.setSourceRectHint(source)
            enterPictureInPictureMode(params.build())
        } catch (_: IllegalStateException) { false }
        catch (_: SecurityException) { false }
        if (!entered) {
            session.setForeground(pictureOwner, false)
            Toast.makeText(this, R.string.list_detail_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onPictureInPictureModeChanged(inPicture: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPicture, newConfig)
        this.inPicture = inPicture
        if (!::session.isInitialized || session.isReleased) return
        session.setForeground(pictureOwner, inPicture)
        renderPage()
    }

    override fun onStart() {
        super.onStart()
        if (inPicture) session.setForeground(pictureOwner, true)
    }

    override fun onStop() {
        viewport.removeCallbacks(settle)
        session.setForeground(pictureOwner, false)
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        val state = session.state()
        outState.putBoolean("detail", inDetail)
        outState.putInt("offset", listOffset)
        outState.putInt("clip", state.index)
        outState.putBoolean("muted", state.muted)
        outState.putBoolean("play", state.requested && !state.ended)
        if (state.ready && !state.ended) outState.putLong("position", session.currentPosition)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        restoration?.removeListener()
        posters.shutdownNow()
        viewport.removeCallbacks(settle)
        video.controller = null
        session.close()
        super.onDestroy()
    }

    private fun loadPoster(raw: Int, target: ImageView) {
        posters.execute {
            val reader = MediaMetadataRetriever()
            try {
                resources.openRawResourceFd(raw).use {
                    reader.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                val poster = if (Build.VERSION.SDK_INT >= 27) {
                    reader.getScaledFrameAtTime(1_200_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 540, 540)
                } else reader.getFrameAtTime(1_200_000)
                if (poster != null) runOnUiThread { if (!isDestroyed) target.setImageBitmap(poster) }
            } catch (_: RuntimeException) {
                // Unsupported thumbnail codecs do not determine playback support.
            } catch (_: java.io.IOException) {
                // The title and playback action remain available without a poster.
            } finally {
                try { reader.release() } catch (_: java.io.IOException) { /* Already closed. */ }
            }
        }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun label(size: Float) = TextView(this).apply {
        textSize = size
        setPadding(dp(12), dp(7), dp(12), dp(7))
    }
    private fun action(textId: Int, run: () -> Unit) = Button(this).apply {
        setText(textId)
        isAllCaps = false
        setOnClickListener { run() }
    }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-list-detail") != true) return super.dump(prefix, fd, writer, args)
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        if (!::session.isInitialized || session.isReleased) return
        val state = session.state()
        fun bounds(view: View): String {
            val rect = Rect()
            if (!view.getGlobalVisibleRect(rect)) return "hidden"
            return "${rect.left},${rect.top},${rect.right},${rect.bottom}"
        }
        val license = (state.error as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0
        writer.println("GSYListDetail engine=$engine index=${state.index} selection=${state.selection} " +
            "license=$license viewport=${bounds(viewport)} " +
            "session=${state.sessionId} first=${state.firstFrameMs} position=${session.currentPosition} " +
            "active=${state.active} error=${state.error != null} detail=$inDetail pip=$inPicture " +
            "video=${bounds(video)} link=${bounds(links[state.index])} back=${bounds(back)} picture=${bounds(picture)}")
    }

    companion object {
        // Prefer visible pixels. At an edge, the first or last clip must remain reachable.
        internal fun visibleClip(tops: List<Int>, height: Int, y: Int, viewport: Int, total: Int): Int {
            if (tops.isEmpty() || height <= 0 || viewport <= 0) return -1
            if (y <= 0) return 0
            if (y + viewport >= total) return tops.lastIndex
            fun visible(top: Int) = minOf(top + height, y + viewport) - maxOf(top, y)
            return tops.indices.filter { visible(tops[it]) > 0 }.maxWithOrNull(
                compareBy<Int> { visible(tops[it]) }.thenBy { -abs(2 * (tops[it] - y) + height - viewport) }
            ) ?: -1
        }
    }
}
