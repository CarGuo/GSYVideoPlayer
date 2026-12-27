package com.shuyu.gsyvideoplayer.media3;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.Tracks;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;

import static org.junit.Assert.*;

/** 17.0.0. Selection changes do not replace a track. A source reset or new rendition does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class TrackInventoryTest {
    private static Tracks audio(String language, boolean selected) {
        Format format = new Format.Builder().setLanguage(language)
            .setSampleMimeType(MimeTypes.AUDIO_AAC).build();
        return new Tracks(Collections.singletonList(new Tracks.Group(new TrackGroup(format), false,
            new int[]{C.FORMAT_HANDLED}, new boolean[]{selected})));
    }

    @Test public void selectionIsIndependentOfIdentity() {
        Tracks before = audio("en", false);
        Tracks after = audio("en", true);
        assertNotEquals(before, after);
        assertTrue(Media3Tracks.sameInventory(before, after));
        assertFalse(Media3Tracks.sameInventory(before, audio("zh", true)));
        assertFalse(Media3Tracks.sameInventory(null, after));
        assertFalse(Media3Tracks.sameInventory(before, Tracks.EMPTY));
    }
}
