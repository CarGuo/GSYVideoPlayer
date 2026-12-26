package com.example.gsyvideoplayer;

import android.app.Application;
import android.view.View;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;

import com.example.gsyvideoplayer.databinding.ActivityDetailPlayerBinding;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/** 16.0.0: the shared detail layout must not expose unbound actions or stale tracks. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class DetailTracksTest {
    @Test public void plainDetailHidesAdvancedControls() {
        try (ActivityController<DetailNormalActivityPlayer> screen =
                     Robolectric.buildActivity(DetailNormalActivityPlayer.class).create()) {
            ActivityDetailPlayerBinding page = ActivityDetailPlayerBinding.bind(
                    screen.get().findViewById(R.id.activity_detail_player));
            assertEquals(View.GONE, page.detailActions.getVisibility());
            assertEquals(View.VISIBLE, page.postDetailNestedScroll.getVisibility());
        }
    }

    @Test public void onlyCyclesThroughSupportedAudioFromCurrentSnapshot() {
        Format audio = new Format.Builder().setSampleMimeType("audio/mp4a-latm").build();
        TrackGroup first = new TrackGroup("first", audio, audio);
        TrackGroup second = new TrackGroup("second", audio);
        TrackGroup video = new TrackGroup("video", new Format.Builder().setSampleMimeType("video/avc").build());
        Tracks.Group selected = new Tracks.Group(first, false,
                new int[]{C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_TYPE}, new boolean[]{true, false});
        Tracks.Group candidate = new Tracks.Group(second, false, new int[]{C.FORMAT_HANDLED}, new boolean[]{false});
        Tracks.Group picture = new Tracks.Group(video, false, new int[]{C.FORMAT_HANDLED}, new boolean[]{false});
        assertNull(DetailPlayer.nextAudio(null));
        assertNull(DetailPlayer.nextAudio(new Tracks(Collections.singletonList(selected))));
        assertEquals(new TrackSelectionOverride(second, 0),
                DetailPlayer.nextAudio(new Tracks(Arrays.asList(selected, picture, candidate))));
        assertEquals(new TrackSelectionOverride(second, 0),
                DetailPlayer.nextAudio(new Tracks(Arrays.asList(candidate, picture, selected))));
    }
}
