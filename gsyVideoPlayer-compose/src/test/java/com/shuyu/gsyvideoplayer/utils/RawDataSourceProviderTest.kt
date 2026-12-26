package com.shuyu.gsyvideoplayer.utils

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
