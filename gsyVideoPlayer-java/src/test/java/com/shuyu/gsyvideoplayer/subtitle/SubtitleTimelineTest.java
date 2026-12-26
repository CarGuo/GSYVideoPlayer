package com.shuyu.gsyvideoplayer.subtitle;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.junit.Assert.*;

public class SubtitleTimelineTest {
    @Test public void overlapAndTiedBoundariesSurviveOutOfOrderSeeks() {
        GSYSubtitleProvider provider = new GSYSubtitleProvider(Arrays.asList(
                new GSYSubtitleCue(500, 600, "second"),
                new GSYSubtitleCue(100, 900, "long"),
                new GSYSubtitleCue(500, 800, "third"),
                new GSYSubtitleCue(600, 700, "fourth")));
        assertEquals(100, provider.nextBoundary(0));
        assertEquals("long", provider.findText(800));
        assertEquals("long\nsecond\nthird", provider.findText(500));
        assertEquals(600, provider.nextBoundary(500));
        assertEquals("long\nthird\nfourth", provider.findText(600));
        assertEquals(700, provider.nextBoundary(600));
        assertEquals("", provider.findText(900));
        assertEquals(Long.MAX_VALUE, provider.nextBoundary(900));
    }

    @Test(expected = IOException.class)
    public void rejectsOversizedStreamEvenWithoutContentLength() throws IOException {
        GSYSubtitleLoader.readAll(new ByteArrayInputStream(new byte[GSYSubtitleLoader.MAX_BYTES + 1]));
    }
}
