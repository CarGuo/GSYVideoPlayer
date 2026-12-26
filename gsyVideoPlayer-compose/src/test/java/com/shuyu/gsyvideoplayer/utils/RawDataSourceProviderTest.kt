package com.shuyu.gsyvideoplayer.utils

import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RawDataSourceProviderTest {
    @Test
    fun resolvesTwoAndThreeSlashAssetUris() {
        assertEquals("clip.mp4", RawDataSourceProvider.resolveAssetPath(Uri.parse("assets://clip.mp4")))
        assertEquals("dir/clip.mp4", RawDataSourceProvider.resolveAssetPath(Uri.parse("assets://dir/clip.mp4")))
        assertEquals("dir/clip.mp4", RawDataSourceProvider.resolveAssetPath(Uri.parse("assets:///dir/clip.mp4")))
        assertEquals("clip.mp4", RawDataSourceProvider.resolveAssetPath(Uri.parse("assets:///clip.mp4")))
        assertNull(RawDataSourceProvider.resolveAssetPath(null))
    }

    @Test
    fun pipeInputStreamHonorsStartOffsetAndDeclaredLengthWithoutSeek() {
        val prefix = "skip-me".toByteArray()
        val payload = "hello-pipe".toByteArray()
        val trailer = "-ignored".toByteArray()
        val pipe = ParcelFileDescriptor.createPipe()
        ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
            out.write(prefix)
            out.write(payload)
            out.write(trailer)
        }
        val afd = AssetFileDescriptor(pipe[0], prefix.size.toLong(), payload.size.toLong())
        val method = IjkPlayerManager::class.java.getDeclaredMethod("openPipeInputStream", AssetFileDescriptor::class.java)
        method.isAccessible = true
        val stream = method.invoke(null, afd) as InputStream
        val actual = stream.use { input ->
            val buffer = ByteArray(4)
            val out = ByteArrayOutputStream()
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
        assertArrayEquals(payload, actual)
    }
}
