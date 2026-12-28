package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shuyu.gsyvideoplayer.PlaybackSnapshot
import com.shuyu.gsyvideoplayer.builder.ControllerOptions
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerEvent as Event
import com.shuyu.gsyvideoplayer.core.AudioFocusBinding
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.listener.VideoAllCallBack
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.player.ManagerPlaybackEngine
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * 17.0.0. A Compose owner for a single PlaybackController. The View is only a visible output.
 * Replacing that output keeps the session, queued media, callbacks and user pause intent.
 */
class GSYPlayerController internal constructor() {
    private var context: Context? = null
    private var factory = configuredFactory
    private var current: PlaybackController? = null
    private var previous: PlaybackController.State? = null
    private var request: GSYVideoOptionBuilder? = null
    private var admittedItem: PlaybackItem? = null
    private var options = ControllerOptions()
    private var disposed = false
    private var admitted = false
    private var starting: GSYVideoOptionBuilder? = null
    private var hostPaused = false
    private var autoPauseResume = true
    private var intended = false
    private var locked = false
    private var pushedBufferPoint = 0
    private var startPosition = 0L
    private var awaitingStart = false
    private var applyingStartPosition = false
    private var userCallback: VideoAllCallBack? = null
    private var prepared: (() -> Unit)? = null
    private var complete: (() -> Unit)? = null
    private var failure: ((Int, Int) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val observable = mutableStateOf(GSYPlayerSnapshot())
    private val updates = MutableStateFlow(observable.value)
    private val notifications = MutableSharedFlow<Event>(
        extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    internal constructor(context: Context, factory: PlaybackEngine.Factory) : this() {
        this.context = context.applicationContext
        this.factory = factory
    }

    val snapshot: State<GSYPlayerSnapshot> = observable
    val stateFlow: StateFlow<GSYPlayerSnapshot> = updates.asStateFlow()
    val events: SharedFlow<Event> = notifications.asSharedFlow()
    val playbackSnapshot: PlaybackSnapshot? get() = current?.takeUnless { it.isReleased }?.playbackSnapshot
    internal var host: GSYComposeHostPlayer? = null
        private set
    var isFullscreen by mutableStateOf(false)
        private set
    internal var hideActionBar = true
        private set
    internal var hideStatusBar = true
        private set

    val session: PlaybackController
        get() {
            checkMain()
            check(!disposed) { "Controller has been disposed" }
            current?.let { if (!it.isReleased) return it }
            val app = checkNotNull(context) { "Attach a surface before accessing the session" }
            val owner = PlaybackController.Builder(app, factory).withAudioFocus().build()
            current = owner
            // 17.0.0. This is a borrowed session from the widget's perspective.
            // Apply the Compose owner's policy to the single focus binding.
            owner.capability(AudioFocusBinding::class.java).apply {
                setPauseWhenDucked(false)
                setOnPermanentLoss {
                    if (current === owner) onPermanentLoss()
                }
            }
            previous = null
            owner.setPrepareTimeoutMs(25_000)
            owner.setPlayWhenReady(false)
            owner.addObserver { update(owner, it) }
            host?.setController(owner)
            return owner
        }

    private fun checkMain() {
        check(Looper.myLooper() === Looper.getMainLooper()) { "GSYPlayerController requires the main thread" }
    }

    private fun emit(event: Event, dispatch: VideoAllCallBack.(String, String, Any) -> Unit) {
        notifications.tryEmit(event)
        val callback = request?.videoAllCallBack ?: userCallback ?: return
        val url = current?.currentItem?.url ?: request?.toMediaItem()?.url ?: ""
        callback.dispatch(url, request?.videoTitle.orEmpty(), host ?: this)
    }

    private fun publish(value: GSYPlayerSnapshot) {
        observable.value = value
        updates.value = value
    }

    private val tick = object : Runnable {
        override fun run() {
            val owner = current ?: return
            if (!owner.isReleased && host != null) sample(owner, owner.state())
        }
    }

    private fun sample(owner: PlaybackController, state: PlaybackController.State) {
        main.removeCallbacks(tick)
        val phase = when {
            state.error != null -> GSYPlayState.Error
            state.ended -> GSYPlayState.Completed
            state.index < 0 -> GSYPlayState.Idle
            !state.ready -> GSYPlayState.Preparing
            !state.requested || !state.active -> GSYPlayState.Paused
            state.buffering -> GSYPlayState.Buffering
            else -> GSYPlayState.Playing
        }
        val visible = host?.takeIf { it.controller === owner }
        visible?.renderPlaybackState(state.active && state.ready)
        // Never sample another widget's global manager. Metrics belong to this exact selection.
        val metrics = if (state.ready && state.index >= 0) owner.capability(PlaybackMetrics::class.java) else null
        val speed = metrics?.netSpeed ?: 0L
        val duration = if (state.ready) owner.duration.coerceAtLeast(0L) else 0L
        val position = if (state.ready) owner.currentPosition.coerceAtLeast(0L) else 0L
        val buffer = resolveBufferPercent(phase, metrics?.bufferedPercentage ?: -1,
            if (state.ready && state.index >= 0) pushedBufferPoint else 0)
        if (buffer > 0 && buffer != observable.value.bufferPercent) notifications.tryEmit(Event.BufferingProgress(buffer))
        // 17.0.0. Keep legacy StateFlow and Compose errors aligned with the common
        // engine contract, including application-supplied drivers. A retry clears both.
        val details = state.error as? PlaybackEngine.CodedFailure
        publish(GSYPlayerSnapshot(
            errorWhat = details?.what() ?: 0, errorExtra = details?.extra() ?: 0,
            state = phase, currentPosition = if (duration == 0L) position else minOf(position, duration),
            duration = duration, bufferPercent = buffer, isPlaying = state.active && state.ready,
            videoWidth = state.width, videoHeight = state.height, videoSarNum = metrics?.videoSarNum ?: 0,
            videoSarDen = metrics?.videoSarDen ?: 0, netSpeed = speed, netSpeedText = CommonUtil.getTextSpeed(speed),
            isCacheReady = metrics?.isCacheFile == true,
            speed = state.speed, isLocked = locked,
        ))
        if (state.active && host != null) main.postDelayed(tick, 300)
    }

    private fun update(owner: PlaybackController, state: PlaybackController.State) {
        if (owner !== current || owner.isReleased) return
        val before = previous
        previous = state
        if (before?.selection != state.selection) {
            pushedBufferPoint = 0
            host?.resetBufferPoint()
        }
        sample(owner, state)
        if (state.index < 0) return
        val selected = before?.selection != state.selection
        // A pause from the bound View is also a user pause. A host suspension
        // temporarily masks that intent and must not overwrite it.
        if (!hostPaused && admitted && !applyingStartPosition && state.error == null && !state.ended) intended = state.requested
        if (state.error != null && state.error !== before?.error) {
            intended = false
            val cause = state.error
            val error = if (cause is PlaybackEngine.CodedFailure) Event.Error(cause.what(), cause.extra())
                else Event.Error.fromCallback(emptyArray())
            emit(error) { url, title, source ->
                if (error.hasBackendCodes) onPlayError(url, title, source, error.what, error.extra)
                else onPlayError(url, title, source, cause)
            }
            if (owner === current && owner.state().selection == state.selection) failure?.invoke(error.what, error.extra)
            return
        }
        if (state.ready && (selected || before?.ready != true)) {
            emit(Event.Prepared) { url, title, source -> onPrepared(url, title, source) }
            if (owner !== current || owner.state().selection != state.selection) return
            prepared?.invoke()
        }
        if (owner !== current || owner.state().selection != state.selection) return
        if (!selected && before?.seeking == true && !state.seeking && state.seekError == null) {
            notifications.tryEmit(Event.SeekComplete)
            host?.onSeekComplete()
        }
        if (state.ended && (selected || before?.ended != true)) {
            intended = false
            emit(Event.AutoComplete) { url, title, source -> onAutoComplete(url, title, source) }
            if (owner === current && owner.state().selection == state.selection) complete?.invoke()
        }
    }

    /** A caller may queue a source before Compose has created its first visible output. */
    fun setUp(builder: GSYVideoOptionBuilder, autoPlay: Boolean = false) {
        checkMain()
        if (disposed) return
        val frozen = options.snapshot(builder)
        frozen.toMediaItem() // Validate before retiring the current source.
        request = frozen
        admittedItem = null
        admitted = false
        intended = autoPlay
        startPosition = frozen.seekOnStart.coerceAtLeast(0L)
        awaitingStart = true
        if (factory === configuredFactory) {
            // setUp, not composition, snapshots PlayerFactory and CacheFactory. A host can
            // already be visible when the caller changes backends for the next source.
            retireSession()
        } else current?.let { if (!it.isReleased) it.stop() }
        if (request !== frozen) return
        if (context != null) configure(frozen)
        if (autoPlay && context != null) admit()
    }

    fun setUp(url: String, cacheWithPlay: Boolean = false, title: String = "", autoPlay: Boolean = false) {
        setUp(GSYVideoOptionBuilder().setUrl(url).setCacheWithPlay(cacheWithPlay).setVideoTitle(title), autoPlay)
    }

    private fun configure(frozen: GSYVideoOptionBuilder) {
        val owner = session
        // 17.0.0. Select the audio mode before setMediaItem opens the decoder.
        // Independent engines keep their native speed policy.
        val bridge = owner.capability(ManagerPlaybackEngine::class.java)
        val soundTouch = options.soundTouch(frozen)
        if (soundTouch == null) bridge?.clearSpeedMode() else bridge?.setSpeedMode(soundTouch, true)
        if (owner.state().speed != frozen.speed) owner.setSpeed(frozen.speed)
        host?.showTitle(frozen.videoTitle)
        host?.resetBufferPoint()
        host?.let { options.applyTo(it, frozen) }
        publish(GSYPlayerSnapshot(speed = owner.state().speed, isLocked = locked))
    }

    private fun admit() {
        val frozen = request ?: return
        if (context == null || admitted || starting === frozen) return
        if (current == null) configure(frozen)
        val owner = session
        starting = frozen
        try {
            emit(Event.StartPrepared) { url, title, source -> onStartPrepared(url, title, source) }
        } finally {
            if (starting === frozen) starting = null
        }
        if (disposed || frozen !== request || owner !== current) return
        if (factory === configuredFactory) {
            val shared = GSYVideoManager.instance()
            shared.initContext(checkNotNull(context))
            if (shared.controller !== owner) shared.bindController(owner)
            owner.setMuted(shared.isNeedMute)
            if (shared.isNeedTimeOutOther) owner.setPrepareTimeoutMs(shared.timeOut.toLong())
        }
        admitted = true
        intended = intended && frozen.isStartAfterPrepared
        owner.setPlayWhenReady(intended && !hostPaused)
        owner.setMediaItem(frozen.toMediaItem().also { admittedItem = it })
        if (frozen === request && owner === current && intended && !hostPaused) consumeStartPosition(owner)
    }

    // 17.0.0. Preparing a paused item must not consume the first-play seek.
    private fun consumeStartPosition(owner: PlaybackController) {
        if (!awaitingStart) return
        awaitingStart = false
        val position = startPosition
        startPosition = 0L
        if (position > 0) {
            // A synchronous seek-complete still reports the preloaded (paused) state.
            // Do not erase the pending user play command before play() is issued.
            applyingStartPosition = true
            try { owner.seekTo(position) } finally { applyingStartPosition = false }
        }
    }

    fun play() {
        checkMain()
        if (disposed || request == null) return
        intended = true
        if (!admitted) admit() else if (!hostPaused) {
            val owner = session
            val selection = owner.state().selection
            consumeStartPosition(owner)
            if (owner === current && !owner.isReleased && owner.state().selection == selection &&
                intended && !hostPaused) owner.play()
        }
    }

    fun pause() {
        checkMain()
        intended = false
        current?.takeUnless { it.isReleased }?.pause()
    }

    fun resume() = play()
    fun retry() = play()

    fun togglePlayPause() {
        checkMain()
        if (locked || disposed || request == null) return
        if (intended) {
            pause()
            if (isFullscreen) emit(Event.ClickStopFullscreen) { u, t, p -> onClickStopFullscreen(u, t, p) }
            else emit(Event.ClickStop) { u, t, p -> onClickStop(u, t, p) }
        } else {
            when {
                !admitted -> emit(Event.ClickStartIcon) { u, t, p -> onClickStartIcon(u, t, p) }
                snapshot.value.state == GSYPlayState.Error -> emit(Event.ClickStartError) { u, t, p -> onClickStartError(u, t, p) }
                isFullscreen -> emit(Event.ClickResumeFullscreen) { u, t, p -> onClickResumeFullscreen(u, t, p) }
                else -> emit(Event.ClickResume) { u, t, p -> onClickResume(u, t, p) }
            }
            play()
        }
    }

    fun seekTo(positionMs: Long) {
        checkMain()
        if (disposed) return
        if (!admitted) { setSeekOnStart(positionMs); return }
        startPosition = 0L
        val end = session.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        session.seekTo(positionMs.coerceIn(0L, end))
    }

    fun seekRelative(deltaMs: Long) {
        val position = current?.currentPosition?.coerceAtLeast(0L) ?: 0L
        seekTo(position + deltaMs.coerceAtMost(Long.MAX_VALUE - position))
    }

    internal fun gestureCommitted(type: GSYGestureType) {
        when (type) {
            GSYGestureType.Progress -> emit(Event.TouchScreenSeekPosition) { u, t, p -> onTouchScreenSeekPosition(u, t, p) }
            GSYGestureType.Volume -> emit(Event.TouchScreenSeekVolume) { u, t, p -> onTouchScreenSeekVolume(u, t, p) }
            GSYGestureType.Brightness -> emit(Event.TouchScreenSeekLight) { u, t, p -> onTouchScreenSeekLight(u, t, p) }
            GSYGestureType.None -> Unit
        }
    }

    internal fun seekFromControls(positionMs: Long) {
        if (isFullscreen) emit(Event.ClickSeekbarFullscreen) { u, t, p -> onClickSeekbarFullscreen(u, t, p) }
        else emit(Event.ClickSeekbar) { u, t, p -> onClickSeekbar(u, t, p) }
        seekTo(positionMs)
    }

    fun setSpeed(speed: Float, soundTouch: Boolean = true) {
        checkMain()
        if (disposed) return
        require(speed.isFinite() && speed > 0f)
        current?.let { owner ->
            val bridge = owner.capability(ManagerPlaybackEngine::class.java)
            bridge?.setSpeedMode(soundTouch, true)
            // The common controller coalesces equal numeric rates. A mode-only
            // change must still reach a prepared IPlayerManager on its owner.
            if (bridge != null && owner.state().speed == speed) {
                if (bridge.supportsSpeed()) bridge.setSpeed(speed)
            } else owner.setSpeed(speed)
        }
        request?.setSpeed(speed)?.setSoundTouch(soundTouch)
        host?.setSpeed(speed, soundTouch, false)
    }

    fun setLocked(locked: Boolean) {
        checkMain()
        this.locked = locked
        publish(observable.value.copy(isLocked = locked))
    }

    fun setOnError(listener: ((what: Int, extra: Int) -> Unit)?) { failure = listener }
    fun setOnPrepared(listener: (() -> Unit)?) { prepared = listener }
    fun setOnComplete(listener: (() -> Unit)?) { complete = listener }
    fun setUserVideoAllCallBack(callback: VideoAllCallBack?) {
        checkMain()
        userCallback = callback
        request?.setVideoAllCallBack(callback)
    }
    /** Headers belong only to the configured source, or the next setup if none exists. */
    fun setHeaders(headers: Map<String, String>?) {
        checkMain()
        val configured = request
        if (configured == null) options.headers = headers?.toMap().orEmpty()
        else {
            configured.setMapHeadData(headers)
            refreshRequest()
        }
    }
    fun setCachePath(cachePath: File?) {
        checkMain()
        options.cachePath = cachePath
        request?.setCachePath(cachePath)
        refreshRequest()
    }

    // 17.0.0. A queued builder is consumed by admit(). Once selected, replace
    // the immutable source once per main-loop turn, preserving the user's seek
    // and pause. A new setup or an external selection owns its own credentials.
    private fun refreshRequest() {
        if (!admitted) return
        main.removeCallbacks(reloadRequest)
        main.post(reloadRequest)
    }

    private val reloadRequest = Runnable {
        val owner = current ?: return@Runnable
        val previousItem = admittedItem ?: return@Runnable
        if (!admitted || owner.isReleased || owner.currentItem !== previousItem) return@Runnable
        val updated = request?.toMediaItem() ?: return@Runnable
        if (updated.headers == previousItem.headers && updated.cacheDir == previousItem.cacheDir
            && updated.looping == previousItem.looping && updated.overrideExtension == previousItem.overrideExtension) return@Runnable
        val snapshot = owner.playbackSnapshot ?: return@Runnable
        val position = if (snapshot.seeking) snapshot.seekTarget else snapshot.positionMs
        admittedItem = updated
        owner.setMediaItem(updated)
        if (owner === current && !owner.isReleased && owner.currentItem === updated &&
            position > 0 && owner.playbackSnapshot?.seekId == 0L) owner.seekTo(position)
    }
    fun setSeekOnStart(positionMs: Long) {
        checkMain()
        val target = positionMs.coerceAtLeast(0L)
        when {
            request == null -> options.seekOnStart = target
            !admitted || awaitingStart -> startPosition = target
            current?.state()?.ready == false && intended -> session.seekTo(target)
            else -> options.seekOnStart = target
        }
    }

    fun setLooping(looping: Boolean) {
        checkMain()
        options.looping = looping
        request?.setLooping(looping)
        host?.setLooping(looping)
        refreshRequest()
    }
    fun setStartAfterPrepared(startAfterPrepared: Boolean) {
        checkMain()
        options.startAfterPrepared = startAfterPrepared
        request?.setStartAfterPrepared(startAfterPrepared)
        host?.setStartAfterPrepared(startAfterPrepared)
    }
    fun setOverrideExtension(overrideExtension: String?) {
        checkMain()
        options.overrideExtension = overrideExtension
        request?.setOverrideExtension(overrideExtension)
        host?.setOverrideExtension(overrideExtension)
        refreshRequest()
    }
    fun setShowPauseCover(showPauseCover: Boolean) {
        checkMain()
        options.showPauseCover = showPauseCover
        request?.setShowPauseCover(showPauseCover)
        host?.setShowPauseCover(showPauseCover)
    }
    fun setReleaseWhenLossAudio(releaseWhenLossAudio: Boolean) {
        checkMain()
        options.releaseWhenLossAudio = releaseWhenLossAudio
        request?.setReleaseWhenLossAudio(releaseWhenLossAudio)
        host?.setReleaseWhenLossAudio(releaseWhenLossAudio)
    }

    private fun onPermanentLoss() {
        if (!options.releaseOnLoss(request)) return pause()
        // 17.0.0. Release the decoder but keep the configured source for a
        // manual restart. A remembered URL will not trigger setUp a second time.
        val source = request ?: return release()
        val sample = playbackSnapshot ?: return release()
        startPosition = if (sample.seeking) sample.seekTarget else sample.positionMs.coerceAtLeast(0L)
        awaitingStart = true
        intended = false
        admitted = false
        retireSession()
        if (current == null && request === source) {
            publish(GSYPlayerSnapshot(speed = source.speed, isLocked = locked))
        }
    }

    // 17.0.0. Window transitions originate in the host widget. Playback state
    // alone cannot distinguish them, and replaying playback callbacks here would duplicate events.
    private val windowCallbacks = object : GSYSampleCallBack() {
        override fun onEnterSmallWidget(url: String?, vararg objects: Any?) {
            if (current != null && !disposed) emit(Event.EnterSmall) { u, t, p -> onEnterSmallWidget(u, t, p) }
        }
        override fun onQuitSmallWidget(url: String?, vararg objects: Any?) {
            if (current != null && !disposed) emit(Event.QuitSmall) { u, t, p -> onQuitSmallWidget(u, t, p) }
        }
        override fun onClickStartThumb(url: String?, vararg objects: Any?) {
            if (current != null && !disposed) emit(Event.ClickStartThumb) { u, t, p -> onClickStartThumb(u, t, p) }
        }
    }

    // 17.0.0. The v15 release AAR included a variant suffix in Kotlin internal
    // symbols. Existing callers must resolve both that ABI and v16's unsuffixed one.
    @JvmName("getHost\$gsyVideoPlayer_compose_release")
    internal fun releaseVariantHost(): GSYComposeHostPlayer? = host

    @JvmName("attachHost\$gsyVideoPlayer_compose_release")
    internal fun attachReleaseVariantHost(player: GSYComposeHostPlayer) = attachHost(player)

    @JvmName("detachHost\$gsyVideoPlayer_compose_release")
    internal fun detachReleaseVariantHost() = detachHost()

    @JvmName("dispose\$gsyVideoPlayer_compose_release")
    internal fun disposeReleaseVariant() = dispose()

    internal fun attachHost(player: GSYComposeHostPlayer) {
        checkMain()
        if (disposed || host === player) return
        detachHost()
        context = player.context.applicationContext
        host = player
        player.followLifecycle(autoPauseResume)
        // 17.0.0. The original no-factory API retains the user's GSY render type.
        // Independent Compose sessions own a direct output unless the host overrides it.
        if (factory !== configuredFactory) player.setVideoOutput(com.shuyu.gsyvideoplayer.ui.VideoOutput.DIRECT)
        player.showTitle(request?.videoTitle)
        player.replaceWindowCallbacks(null, windowCallbacks)
        player.setController(session)
        // 17.0.0. Preserve a pushed percentage across output changes when a
        // backend reports progress through callbacks only. A new selection clears it.
        player.restoreBufferPoint(pushedBufferPoint)
        player.setBufferingHook { percent ->
            val owner = current
            if (host === player && owner != null && !owner.isReleased) {
                pushedBufferPoint = percent.coerceIn(0, 100)
                sample(owner, owner.state())
            }
        }
        player.setOnClickListener {
            if (isFullscreen) emit(Event.ClickBlankFullscreen) { u, t, p -> onClickBlankFullscreen(u, t, p) }
            else emit(Event.ClickBlank) { u, t, p -> onClickBlank(u, t, p) }
        }
        options.applyTo(player, request)
        if (!admitted) {
            request?.let(::configure)
            if (intended) admit()
        } else sample(session, session.state())
    }

    internal fun detachHost() {
        checkMain()
        val previous = host ?: return
        host = null
        main.removeCallbacks(tick)
        previous.setOnClickListener(null)
        previous.setBufferingHook(null)
        previous.replaceWindowCallbacks(windowCallbacks, null)
        previous.setController(null)
        previous.renderPlaybackState(false)
    }

    internal fun followLifecycle(enabled: Boolean) {
        if (autoPauseResume == enabled) return
        autoPauseResume = enabled
        host?.followLifecycle(enabled)
        if (!enabled) onHostResume()
    }

    internal fun onHostPause() {
        if (hostPaused || disposed) return
        hostPaused = true
        if (intended) current?.takeUnless { it.isReleased }?.pause()
    }
    internal fun onHostResume() {
        if (!hostPaused || disposed) return
        hostPaused = false
        if (intended && current?.isReleased != true) play()
    }

    fun <R> withHost(block: (StandardGSYVideoPlayer) -> R): R? {
        checkMain()
        return host?.let(block)
    }

    fun changeTextureViewShowType() {
        checkMain()
        host?.let { it.changeTextureViewShowType(); it.playerView.requestLayout() }
    }

    fun enterFullscreen(activity: Activity, hideActionBar: Boolean = true, hideStatusBar: Boolean = true) {
        checkMain()
        if (disposed || activity.isFinishing || activity.isDestroyed || isFullscreen) return
        this.hideActionBar = hideActionBar
        this.hideStatusBar = hideStatusBar
        isFullscreen = true
        emit(Event.EnterFull) { u, t, p -> onEnterFullscreen(u, t, p) }
    }

    fun exitFullscreen(activity: Activity): Boolean {
        checkMain()
        if (!isFullscreen) return false
        isFullscreen = false
        if (!activity.isDestroyed) emit(Event.QuitFull) { u, t, p -> onQuitFullscreen(u, t, p) }
        return true
    }

    private fun retireSession() {
        main.removeCallbacks(reloadRequest)
        admittedItem = null
        val owner = current ?: return
        current = null
        previous = null
        pushedBufferPoint = 0
        host?.renderPlaybackState(false)
        main.removeCallbacks(tick)
        host?.setController(null)
        if (factory === configuredFactory) {
            val shared = GSYVideoManager.instance()
            if (shared.controller === owner) shared.bindController(null)
        }
        owner.close()
    }

    /** Release the decoder. Reusing the same composable with setUp builds a fresh session. */
    fun release() {
        checkMain()
        main.removeCallbacks(tick)
        isFullscreen = false
        val outgoing = request
        intended = false
        admitted = false
        request = null
        retireSession()
        options = ControllerOptions()
        host?.showTitle(null)
        publish(GSYPlayerSnapshot(isLocked = locked))
        if (outgoing != null) {
            notifications.tryEmit(Event.Complete)
            (outgoing.videoAllCallBack ?: userCallback)?.onComplete(
                outgoing.toMediaItem().url, outgoing.videoTitle, host ?: this)
        }
    }

    internal fun dispose() {
        if (disposed) return
        disposed = true
        try { release() } finally {
            detachHost()
            context = null
            userCallback = null
            failure = null
            complete = null
            prepared = null
        }
    }
}

/** Normalize polled and push buffering updates without carrying data across selections. */
internal fun resolveBufferPercent(
    state: GSYPlayState,
    managerBufferedPercentage: Int,
    hostBufferPoint: Int,
): Int {
    val active = state == GSYPlayState.Playing || state == GSYPlayState.Buffering ||
        state == GSYPlayState.Paused || state == GSYPlayState.Completed
    val percentage = if (active && managerBufferedPercentage > 0) {
        if (managerBufferedPercentage > 94) 100 else managerBufferedPercentage
    } else hostBufferPoint
    return percentage.coerceIn(0, 100)
}
