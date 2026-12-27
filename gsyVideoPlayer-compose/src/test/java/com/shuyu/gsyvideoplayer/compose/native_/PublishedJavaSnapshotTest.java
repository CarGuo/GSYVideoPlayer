package com.shuyu.gsyvideoplayer.compose.native_;

import org.junit.Test;

import static org.junit.Assert.*;

/** 17.0.0. Java callers use the zero-argument JVM constructor rather than Kotlin's default mask. */
public class PublishedJavaSnapshotTest {
    @Test public void newJavaSnapshotIsIdleAndHasNoStaleMediaOrFailure() {
        GSYPlayerSnapshot snapshot = new GSYPlayerSnapshot();
        assertSame(GSYPlayState.Idle, snapshot.getState());
        assertFalse(snapshot.isPlaying());
        assertFalse(snapshot.isLocked());
        assertFalse(snapshot.isCacheReady());
        assertEquals(0L, snapshot.getCurrentPosition());
        assertEquals(0L, snapshot.getDuration());
        assertEquals(0, snapshot.getErrorWhat());
        assertEquals(0, snapshot.getErrorExtra());
        assertEquals(1f, snapshot.getSpeed(), 0f);
        assertEquals("", snapshot.getNetSpeedText());
    }
}
