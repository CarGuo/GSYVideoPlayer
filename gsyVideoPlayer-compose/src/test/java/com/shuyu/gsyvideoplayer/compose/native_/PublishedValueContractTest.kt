package com.shuyu.gsyvideoplayer.compose.native_

import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerEvent as Event
import org.junit.Assert.*
import org.junit.Test

/** 17.0.0. Old Compose callers both destructure the public state and use it as StateFlow keys. */
class PublishedValueContractTest {
    @Test fun snapshotKeepsConstructorDefaultsCopyOrderAndStructuralIdentity() {
        val idle = GSYPlayerSnapshot()
        assertEquals(GSYPlayState.Idle, idle.state)
        assertFalse(idle.isPlaying)
        assertFalse(idle.isCacheReady)
        assertEquals(1f, idle.speed, 0f)
        val active = idle.copy(
            state = GSYPlayState.Playing, currentPosition = 53L, duration = 1200L, bufferPercent = 67,
            isPlaying = true, videoWidth = 720, videoHeight = 480, videoSarNum = 8, videoSarDen = 9,
            netSpeed = 2048L, netSpeedText = "2 KB/s", isCacheReady = true, speed = 1.5f, isLocked = true,
        )
        val (state, position, duration, buffer, playing, what, extra, width, height, num, den,
            bytes, rate, cache, speed, locked) = active
        assertEquals(listOf(GSYPlayState.Playing, 53L, 1200L, 67, true, 0, 0, 720, 480, 8, 9,
            2048L, "2 KB/s", true, 1.5f, true), listOf(state, position, duration, buffer, playing,
            what, extra, width, height, num, den, bytes, rate, cache, speed, locked))
        assertEquals(position, active.currentPosition)
        assertEquals(duration, active.duration)
        assertEquals(buffer, active.bufferPercent)
        assertEquals(width, active.videoWidth)
        assertEquals(height, active.videoHeight)
        assertEquals(num, active.videoSarNum)
        assertEquals(den, active.videoSarDen)
        assertEquals(bytes, active.netSpeed)
        assertEquals(rate, active.netSpeedText)
        assertEquals(cache, active.isCacheReady)
        assertTrue(active.isPlaying && active.isLocked)
        val failed = active.copy(state = GSYPlayState.Error, isPlaying = false, errorWhat = 1, errorExtra = -1004)
        assertEquals(1, failed.errorWhat)
        assertEquals(-1004, failed.errorExtra)
        assertTrue(failed.toString().contains("errorExtra=-1004"))
        assertEquals(0, active.errorExtra)
        assertEquals(3, setOf(idle, active, failed, failed.copy()).size)
        assertEquals(GSYPlayState.entries.toList(), GSYPlayState.values().toList())
        for (item in GSYPlayState.entries) assertSame(item, GSYPlayState.valueOf(item.name))
    }

    @Test fun gesturePayloadPreservesMillisecondPrecisionAndVolumeDragSaturates() {
        assertEquals(GSYGestureType.entries.toList(), GSYGestureType.values().toList())
        for (item in GSYGestureType.entries) assertSame(item, GSYGestureType.valueOf(item.name))
        val request = GSYGestureUpdate(GSYGestureType.Progress, .25f, 3_000_000_000L, 12_000_000_000L)
        val (kind, progress, seek, duration) = request
        assertEquals(GSYGestureType.Progress, kind)
        assertEquals(.25f, progress, 0f)
        assertEquals(3_000_000_000L, seek)
        assertEquals(12_000_000_000L, duration)
        val next = request.copy(progress = .5f, seekTimeMs = seek * 2)
        assertEquals(kind, next.type)
        assertEquals(.5f, next.progress, 0f)
        assertEquals(6_000_000_000L, next.seekTimeMs)
        assertEquals(duration, next.durationMs)
        assertTrue(next.toString().contains("6000000000"))
        assertEquals(2, setOf(request, next, next.copy()).size)
        assertEquals(9, volumeAfterDrag(6, 15, -100f, 1500))
        assertEquals(3, volumeAfterDrag(6, 15, 100f, 1500))
        assertEquals(15, volumeAfterDrag(15, 15, -30f, 0))
        assertEquals(0, volumeAfterDrag(0, 15, 30f, 1))
    }

    @Test fun typedErrorUnpacksBothCallbackLayoutsWithoutInventingCodes() {
        val pair = Event.Error.fromCallback(arrayOf(-8, 503))
        val expanded = Event.Error.fromCallback(arrayOf("title", this, -8, 503))
        val (what, extra) = expanded
        assertEquals(-8, what)
        assertEquals(503, extra)
        assertTrue(expanded.hasBackendCodes)
        assertEquals(pair, expanded)
        assertEquals(pair.hashCode(), expanded.hashCode())
        assertNotEquals(pair, pair.copy(extra = -1))
        assertTrue(pair.toString().contains("extra=503"))
        assertFalse(Event.Error.fromCallback(arrayOf("title", this, IllegalStateException())).hasBackendCodes)
        val update = Event.BufferingProgress(37)
        val (percent) = update
        assertEquals(37, percent)
        assertEquals(38, update.copy(percent = 38).percent)
        assertEquals(update, update.copy())
        assertEquals(update.hashCode(), update.copy().hashCode())
        assertTrue(update.toString().contains("percent=37"))
    }

    @Test fun edgeEventsHaveDistinctStableKeysForCollectorsAndLogs() {
        val edges = listOf(Event.StartPrepared, Event.Prepared, Event.AutoComplete, Event.Complete,
            Event.EnterFull, Event.QuitFull, Event.EnterSmall, Event.QuitSmall, Event.ClickStartIcon,
            Event.ClickStartError, Event.ClickStartThumb, Event.ClickResume, Event.ClickResumeFullscreen,
            Event.ClickStop, Event.ClickStopFullscreen, Event.ClickSeekbar, Event.ClickSeekbarFullscreen,
            Event.ClickBlank, Event.ClickBlankFullscreen, Event.TouchScreenSeekVolume,
            Event.TouchScreenSeekPosition, Event.TouchScreenSeekLight, Event.SeekComplete)
        val names = edges.map { it.toString() }
        assertEquals(23, names.toSet().size)
        assertEquals("SeekComplete", names.last())
        val counts = (edges + edges).groupingBy { it }.eachCount()
        assertEquals(23, counts.size)
        edges.forEachIndexed { index, event ->
            assertEquals(2, counts[event])
            assertNotEquals(event, edges[(index + 1) % edges.size])
        }
    }
}
