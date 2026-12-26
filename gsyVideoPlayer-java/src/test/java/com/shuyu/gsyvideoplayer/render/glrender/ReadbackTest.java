package com.shuyu.gsyvideoplayer.render.glrender;

import com.shuyu.gsyvideoplayer.render.view.FrameCapture;

import org.junit.Test;

import static org.junit.Assert.*;

public class ReadbackTest {
    @Test public void convertsRgbaAndFlipsOddRowsInPlace() {
        int[] pixels = { 0xaa112233, 0xbb445566, 0xcc778899, 0xdd001122, 0xee334455, 0xff667788 };
        GSYVideoGLViewBaseRender.flipAndConvert(pixels, 2, 3);
        assertArrayEquals(new int[] {
                0xee554433, 0xff887766, 0xcc998877, 0xdd221100, 0xaa332211, 0xbb665544
        }, pixels);
    }

    @Test public void rejectsImpossibleSizesBeforeReadback() {
        assertFalse(FrameCapture.fitsBudget(0, 1, 8));
        assertFalse(FrameCapture.fitsBudget(Integer.MAX_VALUE, Integer.MAX_VALUE, 8));
        assertTrue(FrameCapture.fitsBudget(32, 32, 8));
    }
}
