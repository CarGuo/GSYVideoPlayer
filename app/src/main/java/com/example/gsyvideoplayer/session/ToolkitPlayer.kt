package com.example.gsyvideoplayer.session

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.Gravity
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.SeekBar
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewFrame
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewProvider
import com.shuyu.gsyvideoplayer.preview.GSYVideoPreviewVttParser
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer

/** The bundled 21-second clip uses one small sprite. Parse and crop it once on a worker. */
internal class ToolkitPreviews(assets: AssetManager) {
    private val provider: GSYVideoPreviewProvider
    private val thumbnails: Map<GSYVideoPreviewFrame, Bitmap>

    init {
        val track = "preview/test.vtt"
        val text = assets.open(track).bufferedReader().use { it.readText() }
        provider = GSYVideoPreviewVttParser.parse(text, "assets:///$track")
        val frames = provider.frames
        val asset = requireNotNull(Uri.parse(frames.first().imageUrl).path).trimStart('/')
        val sheet = requireNotNull(assets.open(asset).use { BitmapFactory.decodeStream(it) })
        thumbnails = frames.associateWith { frame ->
            require(frame.hasCrop() && frame.imageUrl == frames.first().imageUrl)
            Bitmap.createBitmap(sheet, frame.cropX, frame.cropY, frame.cropWidth, frame.cropHeight)
        }
    }

    fun at(positionMs: Long): Bitmap? = thumbnails[provider.getPreviewFrame(positionMs)]
    fun release() = provider.release()
}

/** Let the standard widget own drag, cancel, keyboard and fullscreen seek semantics. */
internal class ToolkitPlayer(context: Context) : StandardGSYVideoPlayer(context) {
    var previews: ToolkitPreviews? = null
    val cueVisible: Boolean get() = mSubtitleView?.let {
        it.isShown && it.text.isNotEmpty() && it.getGlobalVisibleRect(android.graphics.Rect())
    } == true
    val timeline: SeekBar? get() = mProgressBar
    val previewVisible: Boolean get() = bubble.isShowing
    private val thumbnail = ImageView(context).apply {
        id = R.id.toolkit_preview
        contentDescription = context.getString(R.string.toolkit_preview)
    }
    private val bubble = PopupWindow(thumbnail, dp(144), dp(82), false).apply { isTouchable = false }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
        super.onProgressChanged(bar, progress, fromUser)
        if (fromUser && mHadSeekTouch) showPreview(bar, progress)
    }

    override fun onStartTrackingTouch(bar: SeekBar) {
        super.onStartTrackingTouch(bar)
        showPreview(bar, bar.progress)
    }

    private fun showPreview(bar: SeekBar, progress: Int) {
        if (!bar.isAttachedToWindow || bar.max <= 0 || duration <= 0) return
        val bitmap = previews?.at(duration * progress / bar.max) ?: return
        thumbnail.setImageBitmap(bitmap)
        val point = IntArray(2)
        bar.getLocationInWindow(point)
        val left = point[0] + (bar.width - bubble.width).coerceAtLeast(0) * progress / bar.max
        val top = (point[1] - bubble.height - dp(8)).coerceAtLeast(0)
        if (bubble.isShowing) bubble.update(left, top, -1, -1)
        else bubble.showAtLocation(bar, Gravity.TOP or Gravity.LEFT, left, top)
    }

    override fun onStopTrackingTouch(bar: SeekBar) {
        bubble.dismiss()
        super.onStopTrackingTouch(bar)
    }

    override fun release() {
        bubble.dismiss()
        previews = null
        super.release()
    }
}
