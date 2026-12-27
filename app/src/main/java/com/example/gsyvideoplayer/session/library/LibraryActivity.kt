package com.example.gsyvideoplayer.session.library

import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.text.TextUtils
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.window.java.layout.WindowInfoTrackerCallbackAdapter
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.example.gsyvideoplayer.R
import com.example.gsyvideoplayer.session.Engine
import com.example.gsyvideoplayer.session.Sample
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command
import com.shuyu.gsyvideoplayer.ui.PlayerView
import java.io.FileDescriptor
import java.io.PrintWriter

/** 17.0.0. One queue and one decoder per visible stream, independent of layout and input. */
class LibraryActivity : AppCompatActivity() {
    private enum class Mode(val title: Int) {
        PLAYLIST(R.string.session_library_playlist), MULTI(R.string.session_library_multi),
        POPUP(R.string.session_library_popup), TV(R.string.session_library_tv),
        FOLD(R.string.session_library_fold), WEB(R.string.session_library_web)
    }

    private val shows = listOf(Sample.LOCAL, Sample.PORTRAIT, Sample.SIGNAL)
    private val mode by lazy { Mode.entries.firstOrNull { it.name.equals(intent.getStringExtra("mode"), true) } ?: Mode.PLAYLIST }
    private val engine by lazy { Engine.entries.firstOrNull { it.name.equals(intent.getStringExtra("engine"), true) } ?: Engine.MEDIA3 }
    private val root by lazy { FrameLayout(this) }
    private val video by lazy { PlayerView(this) }
    private val secondary by lazy { PlayerView(this) }
    private val sidebar by lazy { ScrollView(this) }
    private val controls by lazy { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }
    private val heading by lazy { TextView(this).apply { textSize = 20f } }
    private val status by lazy { TextView(this) }
    private val posture by lazy { TextView(this) }
    private val tracker by lazy { WindowInfoTrackerCallbackAdapter(WindowInfoTracker.getOrCreate(this)) }
    private val layoutUpdates = Consumer<WindowLayoutInfo> { info ->
        hinge = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.isSeparating }
        arrange()
    }
    private var hinge: FoldingFeature? = null
    private var web: WebView? = null
    private var webLoaded = false
    private var webSelections = 0
    private var lastRemoteKey = 0
    private var remoteCommands = 0
    private lateinit var player: PlaybackController
    private var second: PlaybackController? = null
    private var autoplay = true
    private var floating = false
    private var inPip = false
    private val pictureOwner = Any()
    private lateinit var firstControl: Button
    private lateinit var secondControl: Button
    private lateinit var audioControl: Button
    private lateinit var popup: Button
    private lateinit var picture: Button
    private val episodes = mutableListOf<Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(mode.title)
        autoplay = savedInstanceState?.getBoolean("autoplay") ?: true
        floating = savedInstanceState?.getBoolean("floating") ?: false
        inPip = isInPictureInPictureMode
        val inset = dp(16)
        controls.setPadding(inset, inset, inset, inset)
        controls.addView(heading)
        controls.addView(status)
        sidebar.addView(controls)
        root.addView(sidebar)
        root.addView(video)
        player = session(video, savedInstanceState, "primary", 0)
        if (mode == Mode.MULTI) {
            controls.addView(secondary)
            second = session(secondary, savedInstanceState, "secondary", 1)
            secondary.setUseController(false)
        }
        when (mode) {
            Mode.TV -> label(R.string.session_library_tv_help)
            Mode.FOLD -> {
                controls.addView(posture)
                label(R.string.session_library_fold_help)
            }
            Mode.PLAYLIST -> controls.addView(CheckBox(this).apply {
                setText(R.string.session_library_autoplay)
                isChecked = autoplay
                setOnCheckedChangeListener { _, value -> autoplay = value }
            })
            Mode.POPUP -> {
                popup = button(R.string.session_library_pop) {
                    floating = !floating
                    arrange()
                }
                picture = button(R.string.session_library_pip) { enterPicture() }
            }
            Mode.MULTI -> multiControls(checkNotNull(second))
            Mode.WEB -> buildPage()
        }
        if (web == null && mode != Mode.MULTI) shows.forEachIndexed { i, sample ->
            episodes += button(sample.title) {
                if (mode == Mode.TV) video.requestFocus()
                select(i)
            }.apply { text = episodeTitle(i) }
        }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> arrange() }
        if (mode == Mode.MULTI) controls.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            arrange()
        }
        setContentView(root)
        player.addObserver(::render)
        if (mode == Mode.TV) {
            // 17.0.0. A touch launch otherwise consumes the first D-pad key just to find focus.
            video.isFocusableInTouchMode = true
            video.requestFocus()
        }
    }

    private fun session(view: PlayerView, saved: Bundle?, key: String, initial: Int): PlaybackController {
        val session = PlaybackController.Builder(this, engine.factory).withAudioFocus().build()
        session.setPrepareTimeoutMs(15_000)
        session.setMuted(saved?.getBoolean(key + "mute") ?: (initial == 1))
        session.setPlayWhenReady(saved?.getBoolean(key + "request") ?: true)
        val index = saved?.getInt(key + "index")?.coerceIn(shows.indices) ?: initial
        session.setItems(shows.map { it.asItem(this) }, index)
        val position = saved?.getLong(key + "position") ?: 0L
        if (position > 0) session.seekTo(position)
        view.controller = session
        return session
    }

    private fun multiControls(other: PlaybackController) {
        firstControl = button(R.string.session_library_first) { toggle(player) }
        secondControl = button(R.string.session_library_second) { toggle(other) }
        audioControl = button(R.string.session_library_audio) {
            val toSecond = other.state().muted
            // 17.0.0. Release current focus before asking for the other audible stream.
            (if (toSecond) player else other).setMuted(true)
            (if (toSecond) other else player).setMuted(false)
            text = getString(R.string.session_library_audio, if (toSecond) 1 else 2)
        }
        audioControl.text = getString(R.string.session_library_audio, if (other.state().muted) 2 else 1)
    }

    private fun render(state: PlaybackController.State) {
        heading.text = getString(mode.title)
        status.text = when {
            (state.error as? AliPlaybackException)?.isLicenseError == true -> getString(R.string.demo_ali_rejected)
            state.error != null -> getString(R.string.session_library_failed)
            state.seekError != null -> getString(R.string.demo_session_seek_failed)
            else -> getString(R.string.session_library_current, getString(engine.title), state.index + 1, state.itemCount)
        }
        episodes.forEachIndexed { i, button -> button.isEnabled = i != state.index || state.ended || state.error != null }
        // Seek and pause keep the current selection. A natural end advances only this mode.
        if (mode == Mode.PLAYLIST && autoplay && state.ended && state.index < state.itemCount - 1) {
            select(state.index + 1)
        }
    }

    private fun select(index: Int) {
        if (index !in shows.indices || player.isReleased) return
        player.select(index)
        player.play()
    }

    private fun toggle(controller: PlaybackController) {
        if (controller.state().can(Command.PAUSE)) controller.pause() else controller.play()
    }

    private fun episodeTitle(i: Int) = getString(R.string.session_library_episode, i + 1, getString(shows[i].title))

    // Only this app-generated document can request a known episode. No JavaScript bridge or network navigation.
    private fun buildPage() {
        val page = try { WebView(this) } catch (_: RuntimeException) {
            label(R.string.session_library_web_failed)
            return
        }
        web = page
        root.addView(page, 0)
        page.settings.apply {
            allowContentAccess = false
            allowFileAccess = false
            blockNetworkLoads = true
            javaScriptEnabled = false
        }
        page.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.isForMainFrame) episodeForUrl(request.url.toString(), shows.size)?.let {
                    webSelections++
                    select(it)
                }
                return true
            }
            override fun onPageFinished(view: WebView, url: String) { webLoaded = true }
        }
    }

    private var pageTop = -1
    private fun layoutPage(top: Int) {
        val page = web ?: return
        if (pageTop == top) return
        pageTop = top
        webLoaded = false
        val links = shows.indices.joinToString("") { i ->
            "<a href=\"" + PAGE + i + "\">" + TextUtils.htmlEncode(episodeTitle(i)) + "</a>"
        }
        val html = """<!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
            <style>body{font:16px sans-serif;margin:0}main{position:fixed;top:${top}px;left:0;right:0;bottom:0;overflow:auto;padding:0 16px}
            a{display:block;color:#1458ac;height:${LINK_HEIGHT}px;line-height:${LINK_HEIGHT}px;white-space:nowrap;
            overflow:hidden;text-overflow:ellipsis;border-bottom:1px solid #ddd;box-sizing:border-box}</style>
            <main>$links<h2>${TextUtils.htmlEncode(getString(mode.title))}</h2>
            <p>${TextUtils.htmlEncode(getString(R.string.session_library_web_help))}</p></main>"""
        page.loadDataWithBaseURL(PAGE, html, "text/html", "utf-8", null)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(id: Int) = controls.addView(TextView(this).apply { setText(id) })
    private fun button(id: Int, action: Button.() -> Unit): Button = Button(this).apply {
        setText(id)
        isAllCaps = false
        setOnClickListener { action() }
        controls.addView(this, -1, -2)
    }

    private fun View.place(bounds: Rect) {
        val lp = layoutParams as FrameLayout.LayoutParams
        if (lp.leftMargin == bounds.left && lp.topMargin == bounds.top &&
            lp.width == bounds.width() && lp.height == bounds.height()) return
        layoutParams = FrameLayout.LayoutParams(bounds.width(), bounds.height()).apply {
            leftMargin = bounds.left
            topMargin = bounds.top
        }
    }

    private fun arrange() {
        val width = root.width
        val height = root.height
        if (width <= 0 || height <= 0) return
        val full = Rect(0, 0, width, height)
        sidebar.visibility = if (web != null || inPip) View.GONE else View.VISIBLE
        video.setUseController(!inPip && mode != Mode.MULTI && !floating)
        if (inPip) {
            video.place(full)
            return
        }
        if (web != null) {
            val top = minOf(width * 9 / 16, height / 2)
            video.place(Rect(0, 0, width, top))
            layoutPage((top / resources.displayMetrics.density).toInt())
            return
        }
        if (mode == Mode.POPUP) {
            popup.setText(if (floating) R.string.session_library_expand else R.string.session_library_pop)
            if (floating) {
                val w = minOf(width / 2, dp(280))
                sidebar.place(full)
                video.place(Rect(width - w - dp(12), height - w * 9 / 16 - dp(12), width - dp(12), height - dp(12)))
                return
            }
        }
        val location = IntArray(2)
        root.getLocationInWindow(location)
        val fold = hinge?.let { Rect(it.bounds).apply { offset(-location[0], -location[1]) } }
        val vertical = hinge?.orientation == FoldingFeature.Orientation.VERTICAL
        val (a, b) = panes(width, height, width > height || width >= dp(720), fold, vertical)
        video.place(a)
        sidebar.place(b)
        if (mode == Mode.MULTI) {
            // 17.0.0. A nearly square unfolded screen can be narrower than 720dp.
            // Reserve the actual control heights before sizing the second video.
            val panel = controls.paddingTop + controls.paddingBottom + heading.measuredHeight +
                status.measuredHeight + firstControl.measuredHeight + secondControl.measuredHeight + audioControl.measuredHeight
            val target = minOf((b.width() - dp(32)) * 9 / 16, b.height() - panel).coerceAtLeast(dp(80))
            if (secondary.layoutParams.height != target) secondary.layoutParams = secondary.layoutParams.apply { this.height = target }
        } else if (mode == Mode.FOLD) {
            posture.setText(if (a.right == width) R.string.session_library_fold_stack else R.string.session_library_fold_wide)
        }
    }

    private fun enterPicture() {
        val supported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val entered = supported && try {
            val source = Rect()
            video.getGlobalVisibleRect(source)
            val params = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
            if (!source.isEmpty) params.setSourceRectHint(source)
            enterPictureInPictureMode(params.build())
        } catch (_: IllegalStateException) { false }
        catch (_: SecurityException) { false }
        if (!entered) Toast.makeText(this, R.string.session_library_unavailable, Toast.LENGTH_SHORT).show()
    }

    override fun onPictureInPictureModeChanged(inPicture: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPicture, newConfig)
        inPip = inPicture
        // The regular view releases its claim on pause. A visible PiP owns its own claim.
        if (::player.isInitialized && !player.isReleased) player.setForeground(pictureOwner, inPicture)
        arrange()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (mode != Mode.TV || !::player.isInitialized) return super.dispatchKeyEvent(event)
        val key = event.keyCode
        // 17.0.0. Let the Android focus system handle episode buttons and clicks.
        if (!video.hasFocus() && (key in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER
                || key == KeyEvent.KEYCODE_ENTER)) return super.dispatchKeyEvent(event)
        val action: () -> Unit = when (key) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { -> toggle(player) }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { -> player.play() }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { -> player.pause() }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> { -> skip(-10_000) }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { -> skip(10_000) }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { -> select(player.state().index - 1) }
            KeyEvent.KEYCODE_DPAD_DOWN -> { -> episodes.firstOrNull { it.isEnabled }?.requestFocus() }
            KeyEvent.KEYCODE_MEDIA_NEXT -> { -> select(player.state().index + 1) }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            remoteCommands++
            lastRemoteKey = key
            action()
        }
        return true
    }

    private fun skip(delta: Long) {
        if (player.state().can(Command.SEEK)) {
            val end = (player.duration - 1).coerceAtLeast(0)
            player.seekTo((player.currentPosition + delta).coerceIn(0L, end))
        }
    }

    override fun onStart() {
        super.onStart()
        if (mode == Mode.FOLD) tracker.addWindowLayoutInfoListener(this, ContextCompat.getMainExecutor(this), layoutUpdates)
        if (inPip) player.setForeground(pictureOwner, true)
        web?.onResume()
    }

    override fun onStop() {
        if (mode == Mode.FOLD) tracker.removeWindowLayoutInfoListener(layoutUpdates)
        player.setForeground(pictureOwner, false)
        web?.onPause()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("autoplay", autoplay)
        outState.putBoolean("floating", floating)
        fun save(session: PlaybackController, key: String) {
            val state = session.state()
            outState.putInt(key + "index", state.index)
            outState.putBoolean(key + "mute", state.muted)
            outState.putBoolean(key + "request", state.requested && !state.ended)
            if (state.ready && !state.ended) outState.putLong(key + "position", session.currentPosition)
        }
        save(player, "primary")
        second?.let { save(it, "secondary") }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        video.controller = null
        player.close()
        second?.let {
            secondary.controller = null
            it.close()
        }
        web?.let {
            root.removeView(it)
            it.destroy()
        }
        super.onDestroy()
    }

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-library") != true) {
            super.dump(prefix, fd, writer, args)
            return
        }
        if (!::player.isInitialized || player.isReleased) return
        val s = player.state()
        val other = second?.state()
        fun bounds(view: View): String {
            val r = Rect()
            if (!view.getGlobalVisibleRect(r)) return "hidden"
            return "${r.left},${r.top},${r.right},${r.bottom}"
        }
        val play = video.findViewById<View>(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_play)
        val seek = video.findViewById<View>(com.shuyu.gsyvideoplayer.ui.R.id.gsy_player_seek)
        val license = (s.error as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0
        val link = Rect()
        val webLink = if (web?.getGlobalVisibleRect(link) == true && pageTop >= 0) {
            val top = link.top + dp(pageTop + LINK_HEIGHT)
            "${link.left},$top,${link.right},${top + dp(LINK_HEIGHT)}"
        } else "hidden"
        writer.println("GSYLibrary mode=$mode engine=$engine index=${s.index} first=${s.firstFrameMs} " +
            "episodeFocus=${episodes.indexOfFirst { it.hasFocus() }} remoteKey=$lastRemoteKey commands=$remoteCommands webLink=$webLink webSelections=$webSelections " +
            "license=$license play=${bounds(play)} seek=${bounds(seek)} seekPending=${s.seeking} selection=${s.selection} " +
            "position=${player.currentPosition} requested=${s.requested} active=${s.active} error=${s.error != null} " +
            "first2=${other?.firstFrameMs ?: -1} position2=${second?.currentPosition ?: -1} active2=${other?.active == true} " +
            "failure2=${other?.error != null} muted=${s.muted} muted2=${other?.muted ?: false} " +
            "pip=$inPip floating=$floating web=$webLoaded fold=${hinge != null} video=${bounds(video)} " +
            "sidebar=${bounds(sidebar)} episode2=${episodes.getOrNull(1)?.let(::bounds) ?: "hidden"} " +
            "mini=${if (::popup.isInitialized) bounds(popup) else "hidden"} " +
            "video2=${if (second != null) bounds(secondary) else "hidden"} " +
            "primary=${if (::firstControl.isInitialized) bounds(firstControl) else "hidden"} " +
            "secondary=${if (::secondControl.isInitialized) bounds(secondControl) else "hidden"} " +
            "switchAudio=${if (::audioControl.isInitialized) bounds(audioControl) else "hidden"} " +
            "picture=${if (::picture.isInitialized) bounds(picture) else "hidden"}")
    }

    companion object {
        private const val LINK_HEIGHT = 56
        private const val PAGE = "https://appassets.androidplatform.net/episodes/"
        internal fun episodeForUrl(url: String, count: Int) = (0 until count).firstOrNull { url == PAGE + it }

        /** A hinge may have zero width or height. It still separates two panes. */
        internal fun panes(width: Int, height: Int, wide: Boolean, hinge: Rect?, vertical: Boolean): Pair<Rect, Rect> {
            if (hinge != null && vertical && hinge.left > 0 && hinge.right < width) {
                return Rect(0, 0, hinge.left, height) to Rect(hinge.right, 0, width, height)
            }
            if (hinge != null && !vertical && hinge.top > 0 && hinge.bottom < height) {
                return Rect(0, 0, width, hinge.top) to Rect(0, hinge.bottom, width, height)
            }
            if (wide) {
                val split = width * 3 / 5
                return Rect(0, 0, split, height) to Rect(split, 0, width, height)
            }
            val split = minOf(width * 9 / 16, height / 2)
            return Rect(0, 0, width, split) to Rect(0, split, width, height)
        }
    }
}
