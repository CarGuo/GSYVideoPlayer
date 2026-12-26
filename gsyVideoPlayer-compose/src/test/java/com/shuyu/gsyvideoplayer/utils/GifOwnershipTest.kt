package com.shuyu.gsyvideoplayer.utils

import android.graphics.Bitmap
import android.os.Looper
import android.view.ContextThemeWrapper
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import com.shuyu.gsyvideoplayer.listener.GSYVideoGifSaveListener
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.io.File
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GifOwnershipTest {
    @get:Rule val temp = TemporaryFolder()
    private val outcomes = mutableListOf<Boolean>()
    private val callback = object : GSYVideoGifSaveListener {
        override fun process(curPosition: Int, total: Int) {}
        override fun result(success: Boolean, file: File?) { outcomes.add(success) }
    }

    @Test
    @LooperMode(LooperMode.Mode.PAUSED)
    fun stopWaitsForLastShotAndAReplacementCannotStealIt() {
        val context = ContextThemeWrapper(
            RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat
        )
        val shots = ArrayDeque<GSYVideoShotListener>()
        val player = object : StandardGSYVideoPlayer(context) {
            override fun taskShotPic(listener: GSYVideoShotListener) {
                assertSame(Looper.getMainLooper(), Looper.myLooper())
                shots.addLast(listener)
            }
        }
        val helper = GifCreateHelper(player, callback, 50, 1, 1, 50)
        val target = temp.newFile("last.gif")
        val looper = shadowOf(Looper.getMainLooper())
        fun await(predicate: () -> Boolean) {
            // Advance sampling virtually, allowing the real encoder thread to publish.
            repeat(1000) {
                looper.idleFor(50, TimeUnit.MILLISECONDS)
                if (predicate()) return
                Thread.sleep(2)
            }
            throw AssertionError("Encoder did not publish the expected callback")
        }
        fun frame() = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            helper.startGif(temp.root)
            repeat(2) {
                await { shots.isNotEmpty() }
                shots.removeFirst().getBitmap(frame())
            }
            await { shots.isNotEmpty() }
            val last = shots.removeFirst()
            helper.stopGif(target)
            helper.startGif(temp.root)
            looper.idleFor(200, TimeUnit.MILLISECONDS)
            assertTrue(outcomes.isEmpty())
            assertTrue(shots.isEmpty())
            last.getBitmap(frame())
            await { outcomes.isNotEmpty() && shots.isNotEmpty() }
            assertEquals(listOf(true), outcomes)
            ImageIO.createImageInputStream(target).use { input ->
                val decoder = ImageIO.getImageReadersByFormatName("gif").next()
                try {
                    decoder.input = input
                    assertEquals(3, decoder.getNumImages(true))
                    assertNotNull(decoder.read(2))
                } finally {
                    decoder.dispose()
                }
            }
            helper.release()
            val late = frame()
            shots.removeFirst().getBitmap(late)
            assertTrue(late.isRecycled)
            assertEquals(setOf(target), temp.root.listFiles()!!.toSet())
        } finally {
            helper.release()
            player.release()
            GSYVideoManager.changeManager(null)
        }
    }

    @Test fun externalFramesAreReadOnlyOnSuccessAndConflicts() {
        val helper = GifCreateHelper(null, callback)
        val source = temp.newFile("input.png")
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        val original = source.readBytes()
        val target = temp.newFile("animation.gif")
        helper.createGif(target, listOf(source.path), 50, 1, 1, callback)
        assertEquals(listOf(true), outcomes)
        assertNotNull(ImageIO.read(target))
        assertArrayEquals(original, source.readBytes())
        val complete = target.readBytes()
        helper.createGif(source, listOf(source.path), 50, 1, 1, callback)
        helper.createGif(target, emptyList(), 50, 1, 1, callback)
        assertEquals(listOf(true, false, false), outcomes)
        assertArrayEquals(original, source.readBytes())
        assertArrayEquals(complete, target.readBytes())
        assertEquals(setOf(source, target), temp.root.listFiles()!!.toSet())
        helper.release()
    }

    @Test fun createGifRespectsLargerInSampleSizeWithoutUpscaling() {
        val helper = GifCreateHelper(null, callback)
        val source = temp.newFile("big.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        source.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        val target = temp.newFile("downscaled.gif")
        helper.createGif(target, listOf(source.path), 50, 4, 1, callback)
        assertEquals(listOf(true), outcomes)
        val decoded = ImageIO.read(target)
        assertNotNull(decoded)
        assertEquals(16, decoded.width)
        assertEquals(16, decoded.height)
        helper.release()
    }
}
