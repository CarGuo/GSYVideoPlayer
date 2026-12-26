package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager
import com.shuyu.gsyvideoplayer.PlaybackSnapshot
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import com.shuyu.gsyvideoplayer.listener.VideoAllCallBack
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class GSYPlayerController internal constructor() {

    internal var host: GSYComposeHostPlayer? = null
        private set

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var ticking: Boolean = false

    @Volatile
    private var released: Boolean = false

    /**
     * host 是否仍挂在 window 上（即 [GSYPlayerSurface] 的 AndroidView 尚未走 onRelease）。
     *
     * 设计动机（GitHub issue #4259）：Compose 的清理顺序是 **子节点先于父节点**——
     * `AndroidView.onRelease` 会先于 `rememberGSYPlayerController` 的
     * `DisposableEffect.onDispose` 触发。因此不能在 [detachHost] 里把 [host] 直接置空，
     * 否则 [dispose] 阶段的 `host?.let { it.release() }` 会被跳过，内核永远拿不到 release。
     *
     * 因此把「View 从 window 摘下」与「host 引用释放」这两件事解耦：
     * - [attached] 表示 View 是否仍附着在 window（真正能被内核操作）；
     * - [host] 仅在 [dispose] 里释放并置空，保证内核 release 一定被调用。
     */
    @Volatile
    private var attached: Boolean = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!ticking || released) return
            activeHost()?.let { syncFromHost(it) }
            if (ticking && !released) {
                handler.postDelayed(this, 500)
            }
        }
    }

    private val _snapshot = mutableStateOf(GSYPlayerSnapshot())

    /**
     * Compose 友好的状态读取入口（保留兼容性）。
     *
     * 该字段同时被 [stateFlow] 镜像。两者数据来源同一处 [syncFromHost]，
     * 在 Compose 上下文里按需直接消费 `snapshot`；在协程上下文里推荐 [stateFlow]。
     */
    val snapshot: State<GSYPlayerSnapshot> = _snapshot

    private val _stateFlow = MutableStateFlow(GSYPlayerSnapshot())

    /**
     * 与 [snapshot] 等价的 Coroutine 形态。订阅者总能拿到最新状态，
     * 适合在 ViewModel / 业务层用 `collect` 跟踪播放状态。
     */
    val stateFlow: StateFlow<GSYPlayerSnapshot> = _stateFlow.asStateFlow()

    /**
     * 一次性"边沿事件"流：onPrepared / onAutoComplete / onPlayError /
     * onEnterFullscreen / onQuitFullscreen。
     *
     * - replay = 0：订阅前发生的事件不会重放（错过即错过，这是边沿事件的语义）。
     * - extraBufferCapacity = 16 + DROP_OLDEST：避免 emit 阻塞，极端情况只会丢老的。
     * - 调用 `controller.events.collect { event -> ... }` 即可订阅。
     *
     * 与已废弃的 [setOnError] / [setOnComplete] / [setOnPrepared] 互不冲突，
     * 同一事件会同时触发"setter 单 listener"与"flow 多订阅者"两边。
     */
    private val _events = MutableSharedFlow<GSYPlayerEvent>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<GSYPlayerEvent> = _events.asSharedFlow()

    // 16.0.0: A source request ends at admission. A one-shot play command ends at dispatch.
    // Moving an already playing session must never re-run either one.
    private class Setup(
        val builder: GSYVideoOptionBuilder,
        var play: Boolean,
        var previousSource: Any?,
    )

    private var request: Setup? = null
    private var admittedSource: Any? = null
    private var locked: Boolean = false
    private var lastError: GSYPlayerEvent.Error? = null
    private var pendingSetup: Runnable? = null
    private var pendingStart: Start? = null
    private var hostPaused = false

    /** 当前会话的只读诊断信息。未绑定、自定义 Manager 不支持时返回 null。 */
    val playbackSnapshot: PlaybackSnapshot?
        get() {
            val player = activeHost() ?: return null
            val manager = player.gsyVideoManager as? GSYVideoBaseManager ?: return null
            return if (manager.listener() === player) manager.playbackSnapshot else null
        }

    internal fun onHostPause() {
        hostPaused = true
        if (!released) host?.activeWindow()?.onHostPause()
    }

    internal fun onHostResume() {
        hostPaused = false
        val player = activeHost() ?: return
        player.onHostResume()
        postStartIfReady()
    }

    private inner class Start(val binding: Any, val resume: Boolean) : Runnable {
        override fun run() {
            if (pendingStart !== this || hostPaused) return
            val player = activeHost() ?: return
            pendingStart = null
            // Keep the original binding across a background interval or a Surface move.
            if (binding !== player.playbackBinding()) return
            if (resume) player.onVideoResume() else player.startPlayLogic()
        }
    }

    private fun cancelStart() {
        pendingStart?.let(handler::removeCallbacks)
        pendingStart = null
    }

    private fun postStartIfReady() {
        val start = pendingStart ?: return
        handler.removeCallbacks(start)
        if (attached && !hostPaused) handler.post(start)
    }

    private fun start(player: GSYComposeHostPlayer, resume: Boolean = false, post: Boolean = false) {
        cancelStart()
        val command = Start(player.playbackBinding(), resume)
        pendingStart = command
        if (post || hostPaused) postStartIfReady() else command.run()
    }

    private var onErrorListener: ((what: Int, extra: Int) -> Unit)? = null
    private var onCompleteListener: (() -> Unit)? = null
    private var onPreparedListener: (() -> Unit)? = null

    /**
     * 用户注入的 [VideoAllCallBack]，与内部 dispatcher 链式分发（详见 [installInternalCallback]）。
     *
     * 设计要点：内部 dispatcher 永远占据 host 的 `mVideoAllCallBack` 槽位，
     * 用户回调通过 [setUserVideoAllCallBack] 走入本字段，由 dispatcher 转发。
     * 这样既保留了 events SharedFlow 的事件流，又避免互相覆盖。
     */
    @Volatile
    private var userCallback: VideoAllCallBack? = null

    /**
     * 与 [installInternalCallback] 配对的稳定 dispatcher 实例。
     * 一次构造、跨 attach/detach 复用——避免 host 被克隆（全屏）后丢失内部 callback。
     */
    private val internalDispatcher: VideoAllCallBack = object : GSYSampleCallBack() {
        override fun onStartPrepared(url: String?, vararg objects: Any?) {
            lastError = null
            activeHost()?.let { syncFromHost(it) }
            _events.tryEmit(GSYPlayerEvent.StartPrepared)
            try { userCallback?.onStartPrepared(url, *objects) } catch (_: Throwable) {}
        }

        override fun onPrepared(url: String?, vararg objects: Any?) {
            activeHost()?.let { syncFromHost(it) }
            _events.tryEmit(GSYPlayerEvent.Prepared)
            onPreparedListener?.invoke()
            try { userCallback?.onPrepared(url, *objects) } catch (_: Throwable) {}
        }

        override fun onAutoComplete(url: String?, vararg objects: Any?) {
            activeHost()?.let { syncFromHost(it) }
            _events.tryEmit(GSYPlayerEvent.AutoComplete)
            onCompleteListener?.invoke()
            try { userCallback?.onAutoComplete(url, *objects) } catch (_: Throwable) {}
        }

        override fun onPlayError(url: String?, vararg objects: Any?) {
            val error = GSYPlayerEvent.Error.fromCallback(objects)
            lastError = error
            activeHost()?.let { syncFromHost(it) }
            _events.tryEmit(error)
            onErrorListener?.invoke(error.what, error.extra)
            try { userCallback?.onPlayError(url, *objects) } catch (_: Throwable) {}
        }

        override fun onEnterFullscreen(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.EnterFull)
            try { userCallback?.onEnterFullscreen(url, *objects) } catch (_: Throwable) {}
        }

        override fun onQuitFullscreen(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.QuitFull)
            try { userCallback?.onQuitFullscreen(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickStartIcon(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickStartIcon)
            try { userCallback?.onClickStartIcon(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickStartError(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickStartError)
            try { userCallback?.onClickStartError(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickStop(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickStop)
            try { userCallback?.onClickStop(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickStopFullscreen(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickStopFullscreen)
            try { userCallback?.onClickStopFullscreen(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickResume(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickResume)
            try { userCallback?.onClickResume(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickResumeFullscreen(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickResumeFullscreen)
            try { userCallback?.onClickResumeFullscreen(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickSeekbar(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickSeekbar)
            try { userCallback?.onClickSeekbar(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickSeekbarFullscreen(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickSeekbarFullscreen)
            try { userCallback?.onClickSeekbarFullscreen(url, *objects) } catch (_: Throwable) {}
        }

        override fun onQuitSmallWidget(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.QuitSmall)
            try { userCallback?.onQuitSmallWidget(url, *objects) } catch (_: Throwable) {}
        }

        override fun onEnterSmallWidget(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.EnterSmall)
            try { userCallback?.onEnterSmallWidget(url, *objects) } catch (_: Throwable) {}
        }

        override fun onTouchScreenSeekVolume(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.TouchScreenSeekVolume)
            try { userCallback?.onTouchScreenSeekVolume(url, *objects) } catch (_: Throwable) {}
        }

        override fun onTouchScreenSeekPosition(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.TouchScreenSeekPosition)
            try { userCallback?.onTouchScreenSeekPosition(url, *objects) } catch (_: Throwable) {}
        }

        override fun onTouchScreenSeekLight(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.TouchScreenSeekLight)
            try { userCallback?.onTouchScreenSeekLight(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickStartThumb(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickStartThumb)
            try { userCallback?.onClickStartThumb(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickBlank(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickBlank)
            try { userCallback?.onClickBlank(url, *objects) } catch (_: Throwable) {}
        }

        override fun onClickBlankFullscreen(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.ClickBlankFullscreen)
            try { userCallback?.onClickBlankFullscreen(url, *objects) } catch (_: Throwable) {}
        }

        override fun onComplete(url: String?, vararg objects: Any?) {
            _events.tryEmit(GSYPlayerEvent.Complete)
            try { userCallback?.onComplete(url, *objects) } catch (_: Throwable) {}
        }
    }

    private fun submitSetup(builder: GSYVideoOptionBuilder, autoPlay: Boolean) {
        if (released) return
        cancelStart()
        cancelSetup()
        // 16.0.0: 等待退出窗口时也要冻结本次请求，禁止下一条 URL 借用上一条的鉴权头。
        val frozen = builder.snapshotForPlayback()
        pendingCachePath?.let { frozen.setCachePath(it) }
        pendingHeaders?.let { frozen.setMapHeadData(it) }
        pendingHeaders = null
        this.request = Setup(frozen, autoPlay, host?.activeWindow()?.sourceBinding())
        activeHost()?.let(::configureHost)
    }

    fun setUp(builder: GSYVideoOptionBuilder, autoPlay: Boolean = false) {
        if (released) return
        // Explicit Builder options take precedence over earlier direct controller setters.
        clearPendingSetters()
        submitSetup(builder, autoPlay)
    }

    fun setUp(
        url: String,
        cacheWithPlay: Boolean = false,
        title: String = "",
        autoPlay: Boolean = false,
    ) {
        if (released) return
        val b = GSYVideoOptionBuilder()
            .setUrl(url)
            .setCacheWithPlay(cacheWithPlay)
            .setVideoTitle(title)
        pendingLooping?.let(b::setLooping)
        pendingStartAfterPrepared?.let(b::setStartAfterPrepared)
        pendingOverrideExtension?.let(b::setOverrideExtension)
        pendingShowPauseCover?.let(b::setShowPauseCover)
        pendingReleaseWhenLossAudio?.let(b::setReleaseWhenLossAudio)
        if (pendingSeekOnStart >= 0L) {
            b.setSeekOnStart(pendingSeekOnStart)
            pendingSeekOnStart = -1L
        }
        submitSetup(b, autoPlay)
    }

    @Deprecated(
        message = "改用响应式 events: SharedFlow<GSYPlayerEvent>。" +
            "示例：LaunchedEffect(controller) { controller.events.collect { if (it is GSYPlayerEvent.Error) ... } }",
        replaceWith = ReplaceWith("events.collect { if (it is GSYPlayerEvent.Error) listener(it.what, it.extra) }"),
    )
    fun setOnError(listener: ((what: Int, extra: Int) -> Unit)?) {
        onErrorListener = listener
    }

    @Deprecated(
        message = "改用响应式 events: SharedFlow<GSYPlayerEvent>。" +
            "示例：LaunchedEffect(controller) { controller.events.collect { if (it is GSYPlayerEvent.AutoComplete) ... } }",
        replaceWith = ReplaceWith("events.collect { if (it is GSYPlayerEvent.AutoComplete) listener?.invoke() }"),
    )
    fun setOnComplete(listener: (() -> Unit)?) {
        onCompleteListener = listener
    }

    @Deprecated(
        message = "改用响应式 events: SharedFlow<GSYPlayerEvent>。" +
            "示例：LaunchedEffect(controller) { controller.events.collect { if (it is GSYPlayerEvent.Prepared) ... } }",
        replaceWith = ReplaceWith("events.collect { if (it is GSYPlayerEvent.Prepared) listener?.invoke() }"),
    )
    fun setOnPrepared(listener: (() -> Unit)?) {
        onPreparedListener = listener
    }

    /**
     * 注入用户级 [VideoAllCallBack]，与内部 dispatcher **链式分发**：
     * - events SharedFlow 仍照常 emit；
     * - [setOnPrepared] / [setOnComplete] / [setOnError] 三个老 setter 仍照常触发；
     * - 你这里给的回调会在内部回调之后被调用，能拿到原始 22 项语义事件。
     *
     * 与历史 API 的差异：**禁止**直接在 host 上 `setVideoAllCallBack(yourCb)`——那会把
     * dispatcher 顶掉，导致 events / setOnXxx 全部失效。请改用本入口。
     *
     * 传 `null` 表示卸载用户回调，dispatcher 自身仍然挂在 host 上。
     *
     * @param callback 用户实现的 [VideoAllCallBack]（可继承 [GSYSampleCallBack] 只重写关心的项）
     */
    fun setUserVideoAllCallBack(callback: VideoAllCallBack?) {
        userCallback = callback
    }

    /**
     * **逃生口（Escape Hatch）**：以"主线程 + released 安全 + null 安全"的方式
     * 直接访问底层 [com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer] 实例，
     * 调用 Compose 端尚未封装的方法（字幕 / 镜像 / 滤镜 / setSeekOnStart / 列表小窗 / 截图 / GIF 等）。
     *
     * **使用约束**：
     * - 必须在主线程调用（内部不再切线程，避免与 GSY 内核线程模型冲突）；
     * - controller 已永久销毁或已解绑时返回 `null`，block 不会执行；
     * - **禁止**在 block 里调用 `player.setVideoAllCallBack(...)`——会把链式 dispatcher
     *   顶掉，导致 events / setOnXxx 全部失效。需要回调请改用 [setUserVideoAllCallBack]。
     *
     * 用法示例：
     * ```kotlin
     * // 设置外挂字幕（Compose 端尚未封装直 setter）
     * controller.withHost { player ->
     *     player.setSubTitle("https://example.com/sub.srt")
     * }
     *
     * // 拍快照
     * val bmp = controller.withHost { player -> player.bitmap }
     * ```
     *
     * @return block 的返回值；若 controller 已 released 或 host 尚未 attach 则返回 `null`
     */
    fun <R> withHost(block: (com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer) -> R): R? {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            throw IllegalStateException(
                "GSYPlayerController.withHost 必须在主线程调用：" +
                    "GSYVideoView 内核 (Surface / Handler / OrientationUtils) 都在主线程操作。",
            )
        }
        if (released) return null
        // View 已从 window 摘下（AndroidView.onRelease 已跑）时，禁止业务再操作 host——
        // 内核 Surface 可能已经 detach，这里返回 null 让调用方按 no-op 处理，避免闪退。
        if (!attached) return null
        val player = activeHost() ?: return null
        return block(player)
    }

    internal fun attachHost(player: GSYComposeHostPlayer) {
        if (released) return
        if (host === player && attached) return
        val old = host
        if (old !== player) old?.returnToInline()
        if (released || host !== old) return
        cancelSetup()
        old?.let(::removeCallbacks)
        val previous = old?.activeWindow()
        val waiting = currentRequest(previous)
        val move = old != null && previous === old && waiting == null &&
            player.gsyVideoManager === old.gsyVideoManager &&
            (old.gsyVideoManager.listener() === old || admittedSource === old.sourceBinding())
        host = player
        attached = true
        if (old !== player) waiting?.previousSource = player.sourceBinding()
        if (old != null && old !== player) {
            if (move) {
                old.moveTo(player)
            } else {
                cancelStart()
                admittedSource = null
                releaseHost(old)
            }
        }
        if (host !== player) return
        val current = activeHost() ?: return
        installInternalCallback(player)
        if (current !== player) installInternalCallback(current)
        installLowLevelHooks(current)
        if (hostPaused) current.onHostPause()
        if (waiting != null && request === waiting) {
            configureHost(current)
            if (!hostPaused && activeHost() === current) current.onHostResume()
        } else {
            if (!move && old !== player) reapplyPendingSetters(current)
            if (!hostPaused) {
                if (move) current.resumeInline() else current.onHostResume()
            }
            if (activeHost() !== current) return
            syncFromHost(current)
            startTicking()
            postStartIfReady()
        }
    }

    private fun removeCallbacks(old: GSYComposeHostPlayer) {
        old.activeWindow().setVideoAllCallBack(null)
        old.setVideoAllCallBack(null)
        old.setBufferingHook(null)
        old.setSeekCompleteHook(null)
    }

    /**
     * 把稳定的 [internalDispatcher] 挂到 host 上。
     *
     * 注意：dispatcher 是单例字段，既不会在 `setUp` / `attachHost` 反复 new，
     * 也不会因为外部调 `host.setVideoAllCallBack(null)` 而被重建——
     * 只是会被剥离一次后等下一次 `attachHost` / `setUp` 重新挂回。
     */
    private fun installInternalCallback(player: GSYComposeHostPlayer) {
        player.setVideoAllCallBack(internalDispatcher)
    }

    /**
     * 安装 [GSYComposeHostPlayer] 的两个底层 hook，把 [com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener]
     * 中 VideoAllCallBack 不覆盖的 buffer / seek 边沿信号，转成 [GSYPlayerEvent.BufferingProgress] /
     * [GSYPlayerEvent.SeekComplete] 两类事件 emit 到 [events]。
     *
     * Hook 在 [attachHost] 时安装，[detachHost] 时清理。全屏和小窗共享订阅，
     * 由当前 Manager 的 listener 分发。
     */
    private fun installLowLevelHooks(player: GSYComposeHostPlayer) {
        player.setBufferingHook { percent ->
            _events.tryEmit(GSYPlayerEvent.BufferingProgress(percent.coerceIn(0, 100)))
        }
        player.setSeekCompleteHook {
            _events.tryEmit(GSYPlayerEvent.SeekComplete)
        }
    }

    /**
     * View 端信号：[GSYPlayerSurface] 的 AndroidView 已从 composition 中移除。
     *
     * 该回调**只做 UI 侧解耦**：停 tick、卸 dispatcher、卸 hook；
     * 但 **保留 [host] 引用**，交给 [dispose] 统一释放内核。
     *
     * 原因见 [attached] 的说明：Compose 会先卸 AndroidView 再卸父 DisposableEffect，
     * 若这里就把 host 置空，[dispose] 里的 `host?.let { release() }` 会被跳过——
     * 内核 MediaPlayer / Surface / 音频焦点都得不到释放（issue #4259）。
     */
    internal fun detachHost() {
        pendingStart?.let(handler::removeCallbacks)
        cancelSetup()
        attached = false
        stopTicking()
        host?.let { old ->
            if (old.activeWindow() === old) {
                old.onHostPause()
                syncFromHost(old)
            }
            removeCallbacks(old)
        }
    }

    private fun currentRequest(player: GSYComposeHostPlayer?): Setup? {
        val setup = request ?: return null
        // Natural completion only retires a playback attempt. A direct View release,
        // reset or successful replacement invalidates the source itself.
        if (setup.previousSource == null || setup.previousSource === player?.sourceBinding()) return setup
        request = null
        cancelSetup()
        return null
    }

    private fun cancelSetup() {
        pendingSetup?.let(handler::removeCallbacks)
        pendingSetup = null
    }

    private fun configureHost(player: GSYComposeHostPlayer) {
        val setup = currentRequest(player) ?: return
        val revision = player.sourceRevision
        setup.builder.build(player)
        if (activeHost() !== player || request !== setup) return
        if (player.sourceRevision == revision) {
            val delay = player.setupDelayMs
            if (delay > 0 && currentRequest(player) === setup) {
                val task = object : Runnable {
                    override fun run() {
                        if (pendingSetup !== this) return
                        pendingSetup = null
                        if (request === setup) activeHost()?.let(::configureHost)
                    }
                }
                pendingSetup = task
                handler.postDelayed(task, delay)
            } else {
                request = null
            }
            return
        }
        request = null
        pendingSeekOnStart = -1L
        admittedSource = player.sourceBinding()
        lastError = null
        installInternalCallback(player)
        installLowLevelHooks(player)
        syncFromHost(player)
        startTicking()
        if (setup.play) start(player, post = true)
    }

    private fun startTicking() {
        if (released) return
        if (ticking) return
        ticking = true
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    private fun stopTicking() {
        ticking = false
        handler.removeCallbacks(tickRunnable)
    }

    private fun syncFromHost(player: GSYComposeHostPlayer) {
        val state = when (player.currentState) {
            GSYVideoView.CURRENT_STATE_NORMAL -> GSYPlayState.Idle
            GSYVideoView.CURRENT_STATE_PREPAREING -> GSYPlayState.Preparing
            GSYVideoView.CURRENT_STATE_PLAYING -> GSYPlayState.Playing
            GSYVideoView.CURRENT_STATE_PLAYING_BUFFERING_START -> GSYPlayState.Buffering
            GSYVideoView.CURRENT_STATE_PAUSE -> GSYPlayState.Paused
            GSYVideoView.CURRENT_STATE_AUTO_COMPLETE -> GSYPlayState.Completed
            GSYVideoView.CURRENT_STATE_ERROR -> GSYPlayState.Error
            else -> GSYPlayState.Idle
        }
        val manager = player.gsyVideoManager
        val listener = manager.listener()
        val ownsMetrics = listener == null || listener === player
        val duration = if (ownsMetrics) player.duration.coerceAtLeast(0L) else 0L
        val position = if (ownsMetrics) player.currentPositionWhenPlaying.coerceAtLeast(0L) else 0L
        val cur = if (duration > 0L) position.coerceAtMost(duration) else position
        // Exo2PlayerManager / AliPlayerManager 等内核不触发 onBufferingUpdate 回调，
        // 而是通过 getBufferedPercentage() 轮询返回 0..100（Ijk / System 返回 -1）。
        val managerBuffer = if (ownsMetrics) runCatching { manager.bufferedPercentage }.getOrDefault(-1) else -1
        val buffer = resolveBufferPercent(state, managerBuffer, player.buffterPoint)
        if (managerBuffer > 0 && buffer != _snapshot.value.bufferPercent && buffer > 0) {
            _events.tryEmit(GSYPlayerEvent.BufferingProgress(buffer))
        }
        // P1-4 扩展字段：SAR / 网速 / 缓存命中。这些 API 在 host detached / 内核未就绪时
        // 可能抛或返回 0，以 runCatching 兜底，保证 tick 不被 player 内部状态错位带崩。
        val sarNum = if (ownsMetrics) runCatching { player.videoSarNum }.getOrDefault(0) else 0
        val sarDen = if (ownsMetrics) runCatching { player.videoSarDen }.getOrDefault(0) else 0
        val netSpeed = if (ownsMetrics) runCatching { player.netSpeed }.getOrDefault(0L) else 0L
        // Post-15.0.0 / B01: format the same sample. Another getter may advance the counter.
        val netSpeedText = CommonUtil.getTextSpeed(netSpeed)
        val cacheReady = ownsMetrics && runCatching { manager.isCacheFile }.getOrDefault(false)
        val next = GSYPlayerSnapshot(
            state = state,
            currentPosition = cur,
            duration = duration,
            bufferPercent = buffer,
            isPlaying = ownsMetrics && (state == GSYPlayState.Playing ||
                (state == GSYPlayState.Buffering && playbackSnapshot?.playRequested != false)),
            errorWhat = lastError?.what ?: 0,
            errorExtra = lastError?.extra ?: 0,
            videoWidth = if (ownsMetrics) player.currentVideoWidth else 0,
            videoHeight = if (ownsMetrics) player.currentVideoHeight else 0,
            videoSarNum = sarNum,
            videoSarDen = sarDen,
            netSpeed = netSpeed,
            netSpeedText = netSpeedText,
            isCacheReady = cacheReady,
            // 14.1.0 / #4267: Builder and direct Host setters also change speed;
            // a Controller cache would keep publishing the previous video's value.
            speed = player.speed,
            isLocked = locked,
        )
        _snapshot.value = next
        // 双写守恒：stateFlow 与 snapshot 在同一行同步赋值（且整个 syncFromHost 由
        // tickRunnable 在主线程 post 调用），二者数据值永远 ===；订阅模型的 commit
        // 时机略有差异（Compose snapshot 在下一帧提交，StateFlow 立即可见），属语义
        // 而非数据漂移。详见 README "Compose 状态读取" 一节。
        _stateFlow.value = next
    }

    /**
     * 只有在「未 released 且 View 仍附着」时才返回 host，否则返回 null。
     *
     * 所有对外的播控 / setter 都通过这个门进入，保证：
     * - `dispose()` 永久销毁后不再触碰内核；
     * - `AndroidView.onRelease` 已跑到「controller.dispose 之前」的空窗期，业务
     *   调用 `play/pause/seek/setter` 会自动 no-op，不误操作已解绑的 View。
     *
     * 注意：读取 [snapshot] / [stateFlow] 不走这里——那两者只是缓存值，读取无副作用。
     */
    private fun activeHost(): GSYComposeHostPlayer? {
        if (released || !attached) return null
        return host?.activeWindow()
    }

    fun play() {
        currentRequest(host?.activeWindow())?.let { it.play = true; return }
        activeHost()?.let { start(it) }
    }

    fun togglePlayPause() {
        val p = activeHost() ?: return
        currentRequest(p)?.let { it.play = !it.play; return }
        if (pendingStart?.binding === p.playbackBinding()) {
            cancelStart()
            return
        }
        when (p.currentState) {
            GSYVideoView.CURRENT_STATE_PLAYING,
            GSYVideoView.CURRENT_STATE_PLAYING_BUFFERING_START -> pause()
            GSYVideoView.CURRENT_STATE_PAUSE -> resume()
            GSYVideoView.CURRENT_STATE_AUTO_COMPLETE,
            GSYVideoView.CURRENT_STATE_NORMAL,
            GSYVideoView.CURRENT_STATE_ERROR -> play()
            else -> {}
        }
    }

    fun pause() {
        cancelStart()
        request?.play = false
        if (!released) host?.activeWindow()?.onVideoPause()
    }

    fun resume() {
        currentRequest(host?.activeWindow())?.let { it.play = true; return }
        activeHost()?.let { start(it, resume = true) }
    }

    fun seekTo(positionMs: Long) {
        val p = activeHost() ?: return
        val duration = p.duration.coerceAtLeast(0L)
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        p.seekTo(target)
    }

    fun seekRelative(deltaMs: Long) {
        val p = activeHost() ?: return
        // 16.0.0: clamp before adding so a large forward seek cannot wrap to the start.
        val cur = p.currentPositionWhenPlaying.coerceAtLeast(0L)
        seekTo(cur + deltaMs.coerceAtMost(Long.MAX_VALUE - cur))
    }

    fun setSpeed(speed: Float, soundTouch: Boolean = true) {
        activeHost()?.let { p ->
            p.setSpeedPlaying(speed, soundTouch)
            syncFromHost(p)
        }
    }

    fun setLocked(locked: Boolean) {
        this.locked = locked
        activeHost()?.let { syncFromHost(it) }
    }

    fun retry() = play()

    /**
     * 调整渲染 View 布局参数以适应比例变化（配合 [com.shuyu.gsyvideoplayer.utils.GSYVideoType.setShowType] 使用），
     * 对应 [com.shuyu.gsyvideoplayer.video.base.GSYTextureRenderView.changeTextureViewShowType]。
     *
     * 用法示例：
     * ```kotlin
     * GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_16_9)
     * controller.changeTextureViewShowType()
     * ```
     */
    fun changeTextureViewShowType() {
        requireMainThread("changeTextureViewShowType")
        if (released) return
        val p = host?.takeIf { attached } ?: return
        p.changeTextureViewShowType()
        p.renderProxy?.requestLayout()
        val current = p.activeWindow()
        if (current !== p) {
            current.changeTextureViewShowType()
            current.renderProxy?.requestLayout()
        }
    }

    /**
     * 进入"窗口层全屏"——复用 GSY 内核的 [com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer.startWindowFullscreen]。
     *
     * 内核会反射克隆出**第二个** [GSYComposeHostPlayer] 作为全屏播放器，原 host 暂时停泊；
     * 由于 [installInternalCallback] 注入的是稳定 dispatcher 实例，且 Java 全屏管线会自动
     * 把 `mVideoAllCallBack` 一并复制到克隆体上，所以全屏期间 events / userCallback 仍然能
     * 正常触发。
     *
     * **使用约束**：必须在主线程；`activity` 必须是当前持有 [GSYPlayerSurface] 的 Activity。
     *
     * @param activity     宿主 Activity，用来挂全屏 ContentView
     * @param hideActionBar 是否隐藏 ActionBar
     * @param hideStatusBar 是否隐藏 StatusBar
     */
    fun enterFullscreen(activity: Activity, hideActionBar: Boolean = true, hideStatusBar: Boolean = true) {
        if (released) return
        val p = activeHost() ?: return
        if (p.isIfCurrentIsFullscreen) return
        p.startWindowFullscreen(activity, hideActionBar, hideStatusBar)
    }

    /**
     * 退出"窗口层全屏"——委托给 [GSYVideoManager.backFromWindowFull]，与原生
     * [com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer.backFromFull] 走同一通路。
     *
     * 退出后 [GSYPlayerEvent.QuitFull] 会自动 emit 到 [events]。
     *
     * @return 是否真正执行了退出（false 表示当前并不在全屏态）
     */
    fun exitFullscreen(activity: Activity): Boolean {
        val current = activeHost() ?: return false
        if (!current.isIfCurrentIsFullscreen || current.gsyVideoManager.listener() !== current) return false
        return GSYVideoManager.backFromWindowFull(activity)
    }

    /** 当前是否处于全屏态（直接读取 host）。 */
    val isFullscreen: Boolean
        get() = activeHost()?.isIfCurrentIsFullscreen == true

    // ==================== R3 P1-5 ｜ 直 setter（builder-only 字段的 controller 直访入口） ====================
    //
    // GSY 内核很多字段历史上仅在 [GSYVideoOptionBuilder] 中以"链式 builder"方式暴露——这意味着：
    // - setUp 之后想动态调整（比如 prepared 后再切换循环），只能通过 host 直访 / withHost 闭包；
    // - 这些字段语义稳定（与 mediaPlayer 配置 + UI 语义一一对应），适合在 controller 上提供
    //   一组幂等、null-safe、released-safe 的直 setter，免去用户每次都 withHost 的样板。
    //
    // 设计准则：
    // - 主线程门：与 [withHost] 一致，避免内核 Handler 与 OrientationUtils 混线程；
    // - released no-op：release 后所有 setter 不抛异常、不报错，保持组件解构安全；
    // - 字段值同步缓存到 controller 上，attach 新 host 时（含全屏克隆体）自动 reapply，避免丢配置。

    private var pendingHeaders: Map<String, String>? = null
    private var pendingCachePath: java.io.File? = null
    private var pendingSeekOnStart: Long = -1L
    private var pendingLooping: Boolean? = null
    private var pendingStartAfterPrepared: Boolean? = null
    private var pendingOverrideExtension: String? = null
    private var pendingShowPauseCover: Boolean? = null
    private var pendingReleaseWhenLossAudio: Boolean? = null

    private fun requireMainThread(name: String) {
        if (Looper.myLooper() !== Looper.getMainLooper()) {
            throw IllegalStateException(
                "GSYPlayerController.$name 必须在主线程调用：" +
                    "GSYVideoView 内核 (Surface / Handler / OrientationUtils) 都在主线程操作。",
            )
        }
    }

    /**
     * 设置 HTTP 请求头，对应 [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setMapHeadData]。
     * 仅由下一次 setUp 消费一次。不会修改当前播放或之前排队的媒体。
     */
    fun setHeaders(headers: Map<String, String>?) {
        requireMainThread("setHeaders")
        if (released) return
        pendingHeaders = headers?.toMap().orEmpty()
    }

    /**
     * 设置缓存目录，对应 [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setUp] 第三参数 `cachePath`。
     * 缓存目录只在 [setUp] 时传入内核。当前播放和之前排队的请求保持不变。
     */
    fun setCachePath(cachePath: java.io.File?) {
        requireMainThread("setCachePath")
        if (released) return
        pendingCachePath = cachePath
    }

    /**
     * 设置 prepared 之后自动 seek 到的位置，对应 [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setSeekOnStart]。
     * 列表分页 / 历史进度恢复场景常用。
     */
    fun setSeekOnStart(positionMs: Long) {
        requireMainThread("setSeekOnStart")
        if (released) return
        pendingSeekOnStart = positionMs
        request?.builder?.setSeekOnStart(positionMs)
        activeHost()?.setSeekOnStart(positionMs)
    }

    /**
     * 设置循环播放，对应 [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setLooping]。
     */
    fun setLooping(looping: Boolean) {
        requireMainThread("setLooping")
        if (released) return
        pendingLooping = looping
        request?.builder?.setLooping(looping)
        activeHost()?.setLooping(looping)
    }

    /**
     * 设置 prepared 后是否自动起播，对应 [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setStartAfterPrepared]。
     * 默认 true；置为 false 可实现"预加载 + 待用户点击"模式。
     */
    fun setStartAfterPrepared(startAfterPrepared: Boolean) {
        requireMainThread("setStartAfterPrepared")
        if (released) return
        pendingStartAfterPrepared = startAfterPrepared
        request?.builder?.setStartAfterPrepared(startAfterPrepared)
        activeHost()?.setStartAfterPrepared(startAfterPrepared)
    }

    /**
     * 设置 ExoPlayer 内核覆盖的扩展名（如 hls / dash），对应
     * [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setOverrideExtension]。
     * 仅 ExoPlayer 内核生效。
     */
    fun setOverrideExtension(overrideExtension: String?) {
        requireMainThread("setOverrideExtension")
        if (released) return
        pendingOverrideExtension = overrideExtension
        request?.builder?.setOverrideExtension(overrideExtension)
        activeHost()?.setOverrideExtension(overrideExtension)
    }

    /**
     * 设置暂停后是否显示最后一帧封面，对应 [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setShowPauseCover]。
     */
    fun setShowPauseCover(showPauseCover: Boolean) {
        requireMainThread("setShowPauseCover")
        if (released) return
        pendingShowPauseCover = showPauseCover
        request?.builder?.setShowPauseCover(showPauseCover)
        activeHost()?.setShowPauseCover(showPauseCover)
    }

    /**
     * 设置是否在丢失音频焦点时 release 内核，对应
     * [com.shuyu.gsyvideoplayer.video.base.GSYVideoView.setReleaseWhenLossAudio]。
     */
    fun setReleaseWhenLossAudio(releaseWhenLossAudio: Boolean) {
        requireMainThread("setReleaseWhenLossAudio")
        if (released) return
        pendingReleaseWhenLossAudio = releaseWhenLossAudio
        request?.builder?.setReleaseWhenLossAudio(releaseWhenLossAudio)
        activeHost()?.setReleaseWhenLossAudio(releaseWhenLossAudio)
    }

    private fun clearPendingSetters() {
        pendingSeekOnStart = -1L
        pendingLooping = null
        pendingStartAfterPrepared = null
        pendingOverrideExtension = null
        pendingShowPauseCover = null
        pendingReleaseWhenLossAudio = null
    }

    /**
     * 把 [P1-5] 缓存的 setter 值在 attach 新 host（含全屏克隆体）时一次性 reapply。
     * 由 [attachHost] 内部调用，对外不暴露。
     */
    private fun reapplyPendingSetters(player: GSYComposeHostPlayer) {
        if (pendingSeekOnStart >= 0) player.setSeekOnStart(pendingSeekOnStart)
        pendingLooping?.let { player.setLooping(it) }
        pendingStartAfterPrepared?.let { player.setStartAfterPrepared(it) }
        pendingOverrideExtension?.let { player.setOverrideExtension(it) }
        pendingShowPauseCover?.let { player.setShowPauseCover(it) }
        pendingReleaseWhenLossAudio?.let { player.setReleaseWhenLossAudio(it) }
    }

    private fun releaseHost(root: GSYComposeHostPlayer) {
        val window = root.activeWindow()
        try {
            if (window !== root) window.release()
        } finally {
            root.release()
        }
    }

    fun release() {
        // 业务侧软释放：释放当前播放（stopPlay + 还原 state 到 NORMAL），
        // 但保留 host 引用与 controller 自身，使后续 setUp() 仍可在同一 Surface 上重新起播。
        // 永久销毁请使用内部 dispose()，由 rememberGSYPlayerController 的 DisposableEffect 触发。
        if (released) return
        cancelStart()
        cancelSetup()
        request = null
        admittedSource = null
        pendingHeaders = null
        pendingSeekOnStart = -1L
        stopTicking()
        host?.let { old ->
            try {
                releaseHost(old)
            } catch (_: Throwable) {
            }
        }
        lastError = null
        val idle = GSYPlayerSnapshot(speed = host?.speed ?: 1f, isLocked = locked)
        _snapshot.value = idle
        _stateFlow.value = idle
        // 注意：不置空 host、不卸 dispatcher——保持 Surface 复用，setUp 可直接重新起播
    }

    /**
     * 永久销毁 controller。仅由 [rememberGSYPlayerController] 的 DisposableEffect 在
     * Composable 退出时调用。一旦 dispose，所有 setter / setUp 都变 no-op。
     *
     * 关键保证（issue #4259）：Compose 会先调 [detachHost]（由 AndroidView.onRelease
     * 触发），再调本方法（由 DisposableEffect.onDispose 触发）。[detachHost] **不再
     * 清空 host 引用**，因此这里的 `host?.let { it.release() }` 一定能拿到实例，
     * 保证 MediaPlayer / Surface / 音频焦点等内核资源被释放。
     */
    internal fun dispose() {
        if (released) return
        released = true
        cancelStart()
        cancelSetup()
        attached = false
        stopTicking()
        handler.removeCallbacksAndMessages(null)
        host?.let { old ->
            removeCallbacks(old)
            try {
                releaseHost(old)
            } catch (_: Throwable) {
            }
        }
        host = null
        request = null
        admittedSource = null
        pendingHeaders = null
        userCallback = null
        onErrorListener = null
        onCompleteListener = null
        onPreparedListener = null
    }
}

/**
 * 统一合并内核轮询缓冲百分比（Exo2 / AliPlayer 的 `getBufferedPercentage()`，返回 `0..100`）
 * 与回调缓冲点（Ijk / System / ProxyCache 的 `onBufferingUpdate` -> `mBufferPoint`）。
 */
internal fun resolveBufferPercent(
    state: GSYPlayState,
    managerBufferedPercentage: Int,
    hostBufferPoint: Int,
): Int {
    val activeState = state == GSYPlayState.Playing ||
        state == GSYPlayState.Buffering ||
        state == GSYPlayState.Paused ||
        state == GSYPlayState.Completed
    val effectiveManagerBuffer = if (activeState && managerBufferedPercentage > 0) {
        if (managerBufferedPercentage > 94) 100 else managerBufferedPercentage
    } else {
        -1
    }
    val rawBuffer = if (effectiveManagerBuffer > 0) {
        effectiveManagerBuffer
    } else {
        hostBufferPoint
    }
    return rawBuffer.coerceIn(0, 100)
}
