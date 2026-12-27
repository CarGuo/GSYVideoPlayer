package com.shuyu.gsyvideoplayer.preview;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.*;

public class PreviewTimelineTest {
    @Test public void retainsPrecedingFrameAcrossGapsAndHandlesNestedFrames() {
        GSYVideoPreviewFrame first = new GSYVideoPreviewFrame(0, 1000, "first");
        GSYVideoPreviewFrame middle = new GSYVideoPreviewFrame(2000, 3500, "middle");
        GSYVideoPreviewFrame nested = new GSYVideoPreviewFrame(2500, 3000, "nested");
        GSYVideoPreviewFrame last = new GSYVideoPreviewFrame(4000, 5000, "last");
        GSYVideoPreviewListProvider provider = new GSYVideoPreviewListProvider(
                Arrays.asList(middle, last, first, nested));
        assertSame(first, provider.getPreviewFrame(-1));
        assertSame(first, provider.getPreviewFrame(1500));
        assertSame(middle, provider.getPreviewFrame(2000));
        assertSame(nested, provider.getPreviewFrame(2500));
        assertSame(middle, provider.getPreviewFrame(3000));
        assertSame(last, provider.getPreviewFrame(5000));
    }

    @Test public void interfaceOwnsAnImmutableTimelineIndependentOfTheSourceAndWindow() {
        GSYVideoPreviewFrame sprite = new GSYVideoPreviewFrame(100, 200, "sheet", 16, 8, 64, 32);
        GSYVideoPreviewFrame other = new GSYVideoPreviewFrame(200, 300, "cover");
        ArrayList<GSYVideoPreviewFrame> source = new ArrayList<>(Arrays.asList(other, sprite));
        GSYVideoPreviewProvider provider = new GSYVideoPreviewListProvider(source);
        source.clear();
        assertEquals(Arrays.asList(sprite, other), provider.getFrames());
        assertThrows(UnsupportedOperationException.class, () -> provider.getFrames().clear());
        assertTrue(provider.getPreviewFrame(199).hasCrop());
        assertFalse(provider.getPreviewFrame(200).hasCrop());
        provider.release();
        provider.release();
        assertEquals("sheet", sprite.getImageUrl());
        assertEquals(64, sprite.getCropWidth());
    }
}
