package com.example.gsyvideoplayer.session.library

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 17.0.0. Layout coordinates are local to the content area, after system insets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class LibraryPolicyTest {
    @Test fun verticalHingeOcclusionIsExcludedFromBothPanels() {
        val (player, controls) = LibraryActivity.panes(1600, 1200, true, Rect(720, 0, 770, 1200), true)
        assertEquals(Rect(0, 0, 720, 1200), player)
        assertEquals(Rect(770, 0, 1600, 1200), controls)
    }

    @Test fun tabletopPostureTakesPrecedenceOverWideLayoutEvenWithNoOcclusion() {
        val (player, controls) = LibraryActivity.panes(1500, 1200, true, Rect(0, 485, 1500, 485), false)
        assertEquals(Rect(0, 0, 1500, 485), player)
        assertEquals(Rect(0, 485, 1500, 1200), controls)
    }

    @Test fun foldOutsideCurrentWindowNeverCreatesNegativeOrEmptyPanels() {
        val (player, controls) = LibraryActivity.panes(720, 1360, false, Rect(-10, 0, -4, 1360), true)
        assertEquals(Rect(0, 0, 720, 405), player)
        assertEquals(Rect(0, 405, 720, 1360), controls)
    }

    @Test fun onlyGeneratedEpisodeLinksMaySelectFromTheQueue() {
        val origin = "https://appassets.androidplatform.net/episodes/"
        assertEquals(0, LibraryActivity.episodeForUrl(origin + "0", 3))
        assertEquals(2, LibraryActivity.episodeForUrl(origin + "2", 3))
        listOf(origin + "-1", origin + "3", origin + "1?token=fixture", origin + "1/../0",
            origin + "%31", "file:///episodes/1", "https://example.org/episodes/1",
            "https://appassets.androidplatform.net.example.org/episodes/1").forEach {
            assertNull(LibraryActivity.episodeForUrl(it, 3))
        }
    }
}
