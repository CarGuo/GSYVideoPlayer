package com.example.gsyvideoplayer.session

import org.junit.Assert.assertEquals
import org.junit.Test

class ListDetailActivityTest {
    private val tops = listOf(40, 280, 520, 760, 1000)
    private fun selected(y: Int) = ListDetailActivity.visibleClip(tops, 200, y, 500, 1240)

    @Test fun bothEndsAreReachableEvenWhenSeveralVideosFit() {
        assertEquals(0, selected(0))
        assertEquals(4, selected(740))
    }

    @Test fun highestVisibleAreaWinsThenNearestCenter() {
        assertEquals(1, selected(156))
        assertEquals(2, selected(255))
        assertEquals(3, selected(600))
    }

    @Test fun noSelectionWhileUnmeasuredOrBetweenVideos() {
        assertEquals(-1, ListDetailActivity.visibleClip(tops, 0, 0, 500, 1240))
        assertEquals(-1, ListDetailActivity.visibleClip(tops, 200, 245, 20, 1240))
    }
}
