package com.example.gsyvideoplayer.compose.host

import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager
import com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager
import tv.danmaku.ijk.media.exo2.Media3FeedBackend

internal enum class FeedEngine { MEDIA3, IJK, SYSTEM }

internal data class FeedOptions(
    val urls: List<String> = emptyList(),
    val engine: FeedEngine = FeedEngine.MEDIA3,
    val preload: Boolean = true,
    val unmetered: Boolean = true,
    val cache: Boolean = true,
    val autoAdvance: Boolean = false
)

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
    private val playlist = List(count) { i ->
        PlaybackItem(i.toString(), urls[i % urls.size], emptyMap(), options.cache && options.urls.isNotEmpty(),
            null, null, !options.autoAdvance)
    }
    private val engine = when (options.engine) {
        FeedEngine.MEDIA3 -> Media3FeedBackend(app)
        FeedEngine.IJK -> ManagerPlaybackEngine(app, IjkPlayerManager::class.java, ProxyCacheManager::class.java)
        FeedEngine.SYSTEM -> ManagerPlaybackEngine(app, SystemPlayerManager::class.java, ProxyCacheManager::class.java)
    }
    val controller = PlaybackController(engine, playlist)
    private val surfaces = mutableMapOf<Int, Surface>()
    private val debug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val audio = app.getSystemService(AudioManager::class.java)
    private val network = app.getSystemService(ConnectivityManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var resumed = false
    private var ownsFocus = false
    private var transientLoss = false
    private var memoryLow = false
    private var preload = options.preload
    private var unmetered = options.unmetered
    private var selectedAt = 0L
    val covers = LocalCovers(app)
    var visibleSelection by mutableLongStateOf(-1L)
        private set
    var foreground by mutableStateOf(false)
        private set
    private var listening = false
    private var closed = false
    private var interrupted = false
    private var output: Surface? = null
    var state by mutableStateOf(controller.state())
        private set

    private val audioRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener({ change ->
            if (!closed && resumed && !state.muted && ownsFocus) {
                if (change == AudioManager.AUDIOFOCUS_LOSS) {
                    controller.setPlayWhenReady(false)
                    abandonAudio()
                } else {
                    transientLoss = change != AudioManager.AUDIOFOCUS_GAIN
                    controller.setAudioFocus(!transientLoss)
                }
            }
        }, main).build()

    private val networkEvents = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) = adjustBudget()
        override fun onLost(n: Network) = adjustBudget()
    }

    init {
        controller.setMuted(resume?.muted ?: true)
        controller.setPlayWhenReady(resume?.requested ?: true)
        controller.setSequentialPreload(options.autoAdvance)
        controller.setObserver { s ->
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
        preload = enabled && controller.supportsPreload()
        unmetered = onlyUnmetered
        val observe = options.urls.isNotEmpty() && unmetered && preload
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
        val allowed = !memoryLow && preload && (options.urls.isEmpty() || !unmetered || !network.isActiveNetworkMetered)
        controller.setPreloadDurationMs(if (allowed) 1500L else 0L)
    }

    fun attach(index: Int, surface: Surface) {
        if (closed) return
        surfaces[index] = surface
        if (index == state.index) useOutput(surface)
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
        if (closed || page != state.index || output !== surface || visibleSelection == state.selection) return
        visibleSelection = state.selection
        if (debug) Log.i("GSYOutput", "page=$page selection=${state.selection} " +
            "textureMs=${SystemClock.elapsedRealtime() - selectedAt} warm=${state.warmSelection} engine=${options.engine}")
    }

    fun snapshot() = FeedResume(controller.currentPosition.coerceAtLeast(0), state.muted, state.requested)

    fun select(index: Int) {
        if (closed || index == state.index && state.error == null && !state.ended) return
        val restoring = if (state.index < 0) resume else null
        useOutput(null)
        controller.setSpeed(1f)
        selectedAt = SystemClock.elapsedRealtime()
        controller.select(index)
        restoring?.position?.takeIf { it > 0 }?.let(controller::seekTo)
        requestPlayback(restoring?.requested ?: true)
        useOutput(surfaces[index]?.takeIf { it.isValid })
    }

    private fun updateFocus() {
        if (!foreground) return
        if (state.muted || !state.requested) {
            abandonAudio()
        } else if (!ownsFocus) {
            ownsFocus = audio.requestAudioFocus(audioRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!ownsFocus) {
                controller.setMuted(true)
                Toast.makeText(host, R.string.feed_focus, Toast.LENGTH_SHORT).show()
            }
        }
        controller.setAudioFocus(state.muted || ownsFocus && !transientLoss)
    }

    private fun abandonAudio() {
        if (ownsFocus) audio.abandonAudioFocusRequest(audioRequest)
        ownsFocus = false
        transientLoss = false
    }

    fun toggleAudio() {
        if (closed) return
        if (state.muted) controller.setAudioFocus(false)
        controller.setMuted(!state.muted)
        updateFocus()
    }

    fun resetSpeed() { if (!closed) controller.setSpeed(1f) }

    private fun requestPlayback(play: Boolean) {
        if (play && !state.muted && !ownsFocus) controller.setAudioFocus(false)
        controller.setPlayWhenReady(play)
        updateFocus()
    }

    fun togglePlay() {
        if (!closed) requestPlayback(!state.requested)
    }

    fun interrupt(open: Boolean) {
        if (closed) return
        interrupted = open
        updateForeground()
    }

    private fun updateForeground() {
        foreground = resumed && !interrupted
        if (foreground) {
            updateFocus()
            controller.setForeground(true)
        } else {
            controller.setForeground(false)
            abandonAudio()
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        memoryLow = false
        adjustBudget()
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
        abandonAudio()
        host.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        covers.close()
        surfaces.clear()
        output = null
        controller.close()
    }
}
