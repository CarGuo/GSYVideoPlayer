package com.shuyu.gsyvideoplayer.compose.native_

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.os.ParcelFileDescriptor
import android.view.ContextThemeWrapper
import com.danikula.videocache.HttpUrlSource
import com.danikula.videocache.ProxyRequest
import com.danikula.videocache.file.FileCache
import com.danikula.videocache.sourcestorage.SourceInfoStorageFactory
import com.shuyu.gsyvideoplayer.GSYVideoManager
import com.shuyu.gsyvideoplayer.builder.GSYVideoOptionBuilder
import com.shuyu.gsyvideoplayer.model.GSYVideoModel
import com.shuyu.gsyvideoplayer.utils.RawDataSourceProvider
import com.shuyu.gsyvideoplayer.utils.StreamDataSourceProvider
import com.shuyu.gsyvideoplayer.video.ListGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** 17.0.0. The shared Java admission APIs still expose real proxy requests and local data providers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@LooperMode(LooperMode.Mode.PAUSED)
class SourceIoRegressionTest {
    private val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat)
    private val b = "https://b.invalid"
    private class Host(context: Context) : StandardGSYVideoPlayer(context) {
        lateinit var request: ProxyRequest
        var blocked = false
        override fun canSetUp() = !blocked
        override fun prepareSource(manager: GSYVideoViewBridge, headers: MutableMap<String, String>?) {
            request = ProxyRequest(mUrl, headers)
        }
    }

    @After fun reset() { GSYVideoManager.changeManager(null) }

    @Test fun rejectedHeadersDoNotReachAnotherOrigin() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val url = "http://127.0.0.1:${server.localPort}/media"
                val attempts = listOf<(Host) -> Unit>(
                    { assertFalse(it.setUp(b, false, "B")) },
                    { assertFalse(it.setUp(b, false, null, null, "B")) },
                    { assertFalse(it.setUpLazy(b, false, null, null, "B")) },
                    { GSYVideoOptionBuilder().setUrl(b).build(it) },
                )
                // The last iteration is a positive control for the socket and the header reader.
                for (i in 0..attempts.size) {
                    val host = Host(context)
                    val original = hashMapOf("X-Fixture" to "A")
                    assertTrue(host.setUp(url, false, null, original, "A"))
                    host.gsyVideoManager.setListener(host)
                    host.setMapHeadData(mapOf("X-Fixture" to "B"))
                    if (i < attempts.size) {
                        host.blocked = true
                        attempts[i](host)
                        assertEquals(original, host.mapHeadData)
                        host.blocked = false
                    }
                    assertTrue(host.setUp(url, false, "D"))
                    host.startPlayLogic()
                    val expected = if (i == attempts.size) "B" else null
                    val request = host.request
                    val expectedHeaders = expected?.let { mapOf("X-Fixture" to it) }
                    assertEquals(ProxyRequest(url, expectedHeaders).fileName { "asset" }, request.fileName { "asset" })
                    val origin = executor.submit<String?> {
                        server.accept().use { client ->
                            client.soTimeout = 5000
                            val input = client.getInputStream().bufferedReader()
                            var marker: String? = null
                            while (true) {
                                val line = input.readLine() ?: error("truncated request")
                                if (line.isEmpty()) break
                                if (line.startsWith("X-Fixture:", true)) marker = line.substringAfter(':').trim()
                            }
                            client.getOutputStream().write(
                                "HTTP/1.1 200 OK\r\nContent-Length: 1\r\nConnection: close\r\n\r\nx".toByteArray())
                            marker
                        }
                    }
                    executor.submit {
                        val source = HttpUrlSource(url, SourceInfoStorageFactory.newEmptySourceInfoStorage(), request, null, null)
                        try {
                            source.open(0)
                            assertEquals(1, source.read(ByteArray(1)))
                        } finally {
                            source.close()
                        }
                    }.get(8, TimeUnit.SECONDS)
                    assertEquals(expected, origin.get(5, TimeUnit.SECONDS))
                    host.release()
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun playlistPublishesHeadersBeforeCallbacksAndClearsRejectedStaging() {
        val player = object : ListGSYVideoPlayer(context) {
            var blocked = false
            var marker: String? = null
            override fun canSetUp() = !blocked
            override fun setStateAndUi(state: Int) {
                marker = mMapHeadData?.get("X-Fixture")
                super.setStateAndUi(state)
            }
        }
        val queue = listOf(GSYVideoModel(b, "B"))
        val headers = hashMapOf("X-Fixture" to "one")
        assertTrue(player.setUp(queue, false, 0, null, headers))
        headers.clear()
        assertEquals("one", player.marker)
        assertEquals("one", player.mapHeadData["X-Fixture"])
        player.setMapHeadData(mapOf("X-Fixture" to "two"))
        player.blocked = true
        assertFalse(player.setUp(queue, false, 0))
        player.blocked = false
        assertTrue(player.setUp("https://d.invalid", false, "D"))
        assertTrue(player.mapHeadData.isEmpty())
    }

    @get:Rule val temp = TemporaryFolder()

    @Test fun rawReadsLastByte() {
        val file = temp.newFile("raw.bin")
        file.writeBytes(byteArrayOf(10, 20, 30))
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val raw = RawDataSourceProvider(AssetFileDescriptor(pfd, 0, 3))
        try {
            val out = ByteArray(1)
            assertEquals(3L, raw.size)
            assertEquals(1, raw.readAt(2, out, 0, 1))
            assertEquals(30, out[0].toInt())
            assertEquals(-1, raw.readAt(3, out, 0, 1))
        } finally {
            raw.close()
        }
    }

    @Test fun streamHonorsAbsoluteOffset() {
        val provider = StreamDataSourceProvider(byteArrayOf(10, 20, 30).inputStream().buffered())
        try {
            val out = ByteArray(1)
            assertEquals(1, provider.readAt(2, out, 0, 1))
            assertEquals(30, out[0].toInt())
            assertEquals(1, provider.readAt(0, out, 0, 1))
            assertEquals(10, out[0].toInt())
        } finally {
            provider.close()
        }
    }

    @Test fun cacheLengthDoesNotWrap() {
        val file = temp.newFile("sparse.bin")
        val boundary = 1L shl 31
        RandomAccessFile(file, "rw").use { it.setLength(boundary) }
        val cache = FileCache(file)
        try {
            assertEquals(boundary, cache.available())
        } finally {
            cache.close()
        }
    }
}
