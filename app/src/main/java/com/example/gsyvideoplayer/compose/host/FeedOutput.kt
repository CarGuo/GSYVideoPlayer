package com.example.gsyvideoplayer.compose.host

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers


/** Surface destruction from a recycled page must never detach a newer page's output. */
private class FeedTexture(
    context: Context,
    private val owner: ShortFeedPlayback,
    private val page: Int
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var output: Surface? = null
    private var aspect = 0f
    private var fit = false

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun layoutVideo(width: Int, height: Int, fit: Boolean) {
        if (height <= 0 || width <= 0) return
        val ratio = width.toFloat() / height
        if (aspect == ratio && this.fit == fit) return
        aspect = ratio
        this.fit = fit
        transformVideo()
    }

    private fun transformVideo() {
        if (width == 0 || height == 0 || aspect == 0f) return
        val ratio = aspect * height / width
        val scaleX = if (fit) minOf(1f, ratio) else maxOf(1f, ratio)
        val scaleY = if (fit) minOf(1f, 1 / ratio) else maxOf(1f, 1 / ratio)
        setTransform(Matrix().apply { setScale(scaleX, scaleY, width / 2f, height / 2f) })
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
        releaseOutput()
        transformVideo()
        output = Surface(texture).also { owner.attach(page, it) }
    }
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        releaseOutput()
        return true
    }
    fun releaseOutput() {
        val old = output ?: return
        output = null
        owner.detach(page, old)
        old.release()
    }
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = transformVideo()
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (texture === surfaceTexture) output?.let { owner.visible(page, it) }
    }
}

@Composable
internal fun FeedOutput(owner: ShortFeedPlayback, page: Int, fit: Boolean) {
    val state = owner.state
    val current = page == state.index
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                FeedTexture(ctx, owner, page).apply {
                    if (current) layoutVideo(state.width, state.height, fit)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.releaseOutput() },
            update = { if (current) it.layoutVideo(state.width, state.height, fit) }
        )
        // Local covers only. Network clips use their prepared media source and never spawn a second fetch.
        if (owner.options.urls.isEmpty() && (!current || owner.visibleSelection != state.selection)) {
            val resource = owner.clips[page % owner.clips.size]
            val cover by produceState<Bitmap?>(null, resource) {
                value = owner.covers.get(resource)
            }
            cover?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxSize(),
                    contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
            }
        }
    }
}

/** The demo has four bundled resources. Decode each cover at most once per screen on an IO worker. */
internal class LocalCovers(private val app: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val cache = mutableMapOf<Int, Deferred<Bitmap?>>()

    suspend fun get(id: Int): Bitmap? = cache.getOrPut(id) {
        scope.async { lock.withLock { preview(app, id) } }
    }.await()

    fun clear() {
        cache.values.forEach { it.cancel() }
        cache.clear()
    }
    fun close() {
        clear()
        scope.cancel()
    }
}

private fun preview(context: Context, resource: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        context.resources.openRawResourceFd(resource).use {
            retriever.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
        if (Build.VERSION.SDK_INT >= 27) {
            retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 540, 960)
        } else retriever.getFrameAtTime(0)
    } catch (_: Exception) {
        null
    } finally {
        retriever.release()
    }
}
