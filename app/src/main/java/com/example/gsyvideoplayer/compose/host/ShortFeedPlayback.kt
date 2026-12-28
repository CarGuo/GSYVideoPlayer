package com.example.gsyvideoplayer.compose.host

import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics
import com.shuyu.gsyvideoplayer.core.AudioFocusBinding
import com.shuyu.gsyvideoplayer.core.FeedEngineFactory
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException

internal typealias FeedEngine = com.example.gsyvideoplayer.session.Engine

internal data class FeedOptions(
    val urls: List<String> = emptyList(),
    val engine: FeedEngine = FeedEngine.MEDIA3,
    val preload: Boolean = true,
    val unmetered: Boolean = true,
    val cache: Boolean = true,
    val autoAdvance: Boolean = false,
    val live: Boolean = false
) {
    // A manifest suffix cannot reliably distinguish a sliding window from VOD.
    val liveQueue: Boolean get() = live && urls.isNotEmpty()

    fun item(index: Int, url: String): PlaybackItem = PlaybackItem.Builder(index.toString(), url)
        .live(liveQueue)
        .cache(cache && !liveQueue && urls.isNotEmpty())
        .looping(!liveQueue && !autoAdvance)
        .build()
}

internal enum class FeedPreload(val reason: Int?) {
    UNSUPPORTED(R.string.feed_no_preload),
    LIVE(R.string.feed_live_policy),
    SINGLE(R.string.feed_single),
    OFF(R.string.feed_preload_off),
    MEMORY(R.string.feed_memory),
    NETWORK(R.string.feed_metered),
    ALLOWED(null)
}

internal inline fun feedPreloadPolicy(
    supported: Boolean, count: Int, enabled: Boolean, memoryLow: Boolean,
    live: Boolean = false, networkAllowed: () -> Boolean
): FeedPreload = when {
    live -> FeedPreload.LIVE
    !supported -> FeedPreload.UNSUPPORTED
    count < 2 -> FeedPreload.SINGLE
    !enabled -> FeedPreload.OFF
    memoryLow -> FeedPreload.MEMORY
    !networkAllowed() -> FeedPreload.NETWORK
    else -> FeedPreload.ALLOWED
}

internal data class FeedResume(val position: Long, val muted: Boolean, val requested: Boolean)

/** One owner per screen. Recycled pages own only a picture and a borrowed output. */
internal class ShortFeedPlayback(
    private val host: Activity,
    val options: FeedOptions,
    private val resume: FeedResume?
) : DefaultLifecycleObserver, ComponentCallbacks2 {
    private val app = host.applicationContext
    val clips = listOf(R.raw.test5, R.raw.test, R.raw.test1, R.raw.test4)
    private val urls = options.urls.ifEmpty { clips.map { "android.resource://${app.packageName}/$it" } }
    val count = if (options.urls.isEmpty()) clips.size * 5 else urls.size
    private val playlist = List(count) { i -> options.item(i, urls[i % urls.size]) }
    private val engine = FeedEngineFactory(options.engine.feedFactory).create(app)
    val controller = PlaybackController(engine, playlist).apply { setPrepareTimeoutMs(15_000L) }
    private val surfaces = mutableMapOf<Int, Surface>()
    private val debug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val network = app.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var resumed = false
    private var memoryLow = false
    private var preload = options.preload
    var preloadPolicy by mutableStateOf(FeedPreload.OFF)
        private set
    private var unmetered = options.unmetered
    private var selectedAt = 0L
    private var textureMs = -1L
    val covers = LocalCovers(app)
    var visibleSelection by mutableLongStateOf(-1L)
        private set
    var foreground by mutableStateOf(false)
        private set
    private var listening = false
    private var closed = false
    private var interrupted = false
    private var output: Surface? = null
    private var pendingRestore: Int? = null
    var state by mutableStateOf(controller.state())
        private set

    private val networkEvents = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) = adjustBudget()
        override fun onLost(n: Network) = adjustBudget()
    }

    init {
        controller.setMuted(resume?.muted ?: true)
        AudioFocusBinding(app, controller)
        controller.setPlayWhenReady(resume?.requested ?: true)
        controller.setSequentialPreload(!options.liveQueue && options.autoAdvance)
        controller.addObserver { s ->
            if (debug && (s.index != state.index || s.firstFrameMs != state.firstFrameMs ||
                    s.preloaded != state.preloaded || s.preloadIndex != state.preloadIndex ||
                    s.active != state.active || s.error != state.error || s.preloadError != state.preloadError ||
                    s.buffering != state.buffering || s.ended != state.ended)) {
                // Never log the URL, exception text, or request headers.
                Log.d("GSYFeed", "page=${s.index} selection=${s.selection} active=${s.active} " +
                    "frameMs=${s.firstFrameMs} warm=${s.warmSelection} candidate=${s.preloadIndex} " +
                    "loaded=${s.preloaded} buffer=${s.buffering} end=${s.ended} " +
                    "error=${s.error?.javaClass?.simpleName} preloadError=${s.preloadError?.javaClass?.simpleName}")
            }
            if (state.active != s.active) {
                if (s.active) host.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else host.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            state = s
        }
        app.registerComponentCallbacks(this)
        setPreloading(preload, unmetered)
    }

    fun setPreloading(enabled: Boolean, onlyUnmetered: Boolean) {
        if (closed) return
        preload = enabled
        unmetered = onlyUnmetered
        val observe = !options.liveQueue && options.urls.isNotEmpty() && unmetered && preload && count > 1 && controller.supportsPreload()
        if (!observe && listening) {
            try {
                network?.unregisterNetworkCallback(networkEvents)
            } catch (_: RuntimeException) {
            }
            listening = false
        } else if (observe && !listening && network != null) {
            try {
                network.registerDefaultNetworkCallback(networkEvents, main)
                listening = true
            } catch (_: RuntimeException) {
                listening = false
            }
        }
        adjustBudget()
    }

    private fun adjustBudget() {
        if (closed) return
        // 17.0.0: an initial Wi-Fi reading is unsafe if we cannot observe a handoff to mobile.
        preloadPolicy = feedPreloadPolicy(controller.supportsPreload(), count, preload, memoryLow, options.liveQueue) {
            options.urls.isEmpty() || !unmetered || canPreloadUnmetered(listening) { network?.isActiveNetworkMetered }
        }
        controller.setPreloadDurationMs(if (preloadPolicy == FeedPreload.ALLOWED) 1500L else 0L)
    }

    fun attach(index: Int, surface: Surface) {
        if (closed) return
        surfaces[index] = surface
        if (pendingRestore == index) select(index)
        else if (index == state.index) useOutput(surface)
    }

    fun detach(index: Int, surface: Surface) {
        if (surfaces[index] === surface) surfaces.remove(index)
        if (!closed && output === surface) useOutput(null)
    }

    private fun useOutput(surface: Surface?) {
        if (surface === output) return
        controller.setSurface(surface)
        output = surface
    }

    fun visible(page: Int, surface: Surface) {
        if (closed || page != state.index || output !== surface) return
        val selection = state.selection
        // The native decoder may have emitted its one-shot event with no output
        // while the old page was retiring. Only a real texture update qualifies.
        if (state.firstFrameMs < 0) controller.reportPresentedFrame(selection, surface)
        if (closed || state.selection != selection || output !== surface || visibleSelection == selection) return
        visibleSelection = selection
        if (debug) {
            textureMs = SystemClock.elapsedRealtime() - selectedAt
            Log.i("GSYOutput", "page=$page selection=${state.selection} " +
                "textureMs=$textureMs warm=${state.warmSelection} engine=${options.engine}")
        }
    }

    fun debugSnapshot(): String? {
        if (!debug || closed) return null
        val s = state
        val visibleMs = if (s.selection == visibleSelection) textureMs else -1L
        val applied = controller.capability(PlaybackMetrics::class.java)?.appliedPlaybackSpeed
        return "GSYFeed page=${s.index} selection=${s.selection} active=${s.active} " +
            "requested=${s.requested} foreground=$foreground muted=${s.muted} speed=${s.speed} " +
            "appliedSpeed=${applied ?: Float.NaN} " +
            "frameMs=${s.firstFrameMs} textureMs=$visibleMs position=${controller.currentPosition} " +
            "timeMs=${SystemClock.elapsedRealtime()} buffering=${s.buffering} " +
            "warm=${s.warmSelection} candidate=${s.preloadIndex} loaded=${s.preloaded} " +
            "engine=${options.engine} failed=${s.error != null} preloadFailed=${s.preloadError != null} " +
            "ready=${s.ready} seeking=${s.seeking} policy=$preloadPolicy duration=${controller.duration} " +
            "license=${(s.error as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0} " +
            "errorType=${s.error?.javaClass?.simpleName} code=${(s.error as? AliPlaybackException)?.code ?: 0} " +
            "candidateLicense=${(s.preloadError as? AliPlaybackException)?.takeIf { it.isLicenseError }?.code ?: 0} " +
            "candidateError=${s.preloadError?.javaClass?.simpleName} candidateCode=${(s.preloadError as? AliPlaybackException)?.code ?: 0}"
    }

    fun snapshot() = FeedResume(controller.currentPosition.coerceAtLeast(0), state.muted, state.requested)

    fun select(index: Int) {
        if (closed || index == state.index && state.error == null && !state.ended) return
        val restoring = if (state.index < 0) resume else null
        val target = surfaces[index]?.takeIf { it.isValid }
        // A paused restoration needs its real output before prepare. Deferring
        // to attach avoids treating the resumed source as a headless standby.
        pendingRestore = if (restoring != null && target == null) index else null
        if (pendingRestore != null) return
        useOutput(if (restoring != null) target else null)
        resetSpeed()
        selectedAt = SystemClock.elapsedRealtime()
        controller.select(index)
        // A late rejection on the previous item can prevent the first reset.
        if (state.speed != 1f) resetSpeed()
        restoring?.position?.takeIf { it > 0 && !options.liveQueue }?.let(controller::seekTo)
        controller.setPlayWhenReady(restoring?.requested ?: true)
        useOutput(surfaces[index]?.takeIf { it.isValid })
    }

    fun toggleAudio() {
        if (!closed) controller.setMuted(!state.muted)
    }

    fun startFastPlayback(): Boolean =
        !closed && state.active && state.can(Command.CHANGE_SPEED) && controller.tryFeedSpeed(2f)

    fun resetSpeed() {
        if (!closed && state.speed != 1f) controller.tryFeedSpeed(1f)
    }

    fun togglePlay() {
        if (closed) return
        if (state.can(Command.PAUSE)) controller.pause()
        else if (state.can(Command.PLAY)) controller.play()
    }

    fun interrupt(open: Boolean) {
        if (closed) return
        interrupted = open
        updateForeground()
    }

    private fun updateForeground() {
        foreground = resumed && !interrupted
        if (!closed) controller.setForeground(this, foreground)
    }

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        memoryLow = false
        setPreloading(preload, unmetered)
        updateForeground()
    }
    override fun onPause(owner: LifecycleOwner) {
        resumed = false
        updateForeground()
    }

    override fun onTrimMemory(level: Int) {
        if (!closed && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            memoryLow = true
            covers.clear()
            adjustBudget()
        }
    }
    override fun onLowMemory() = onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    override fun onConfigurationChanged(newConfig: Configuration) {}

    fun close() {
        if (closed) return
        closed = true
        if (listening) {
            try {
                network?.unregisterNetworkCallback(networkEvents)
            } catch (_: RuntimeException) {
            }
        }
        app.unregisterComponentCallbacks(this)
        host.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        covers.close()
        surfaces.clear()
        output = null
        controller.close() // Releases the session-scoped AudioFocusBinding as well.
    }
}

/** Unknown or unobservable network state disables speculative traffic only. */
internal inline fun canPreloadUnmetered(listening: Boolean, metered: () -> Boolean?): Boolean {
    if (!listening) return false
    return try {
        metered() == false
    } catch (_: RuntimeException) {
        false
    }
}

// 17.0.0: native decoders can reject a rate on their worker before the main-thread state
// callback arrives. A release gesture must also be safe during this interval.
internal fun PlaybackController.tryFeedSpeed(rate: Float): Boolean {
    if (isReleased) return false
    return try {
        setSpeed(rate)
        true
    } catch (_: UnsupportedOperationException) {
        false
    }
}
