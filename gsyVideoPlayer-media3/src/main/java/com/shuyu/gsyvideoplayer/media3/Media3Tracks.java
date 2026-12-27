package com.shuyu.gsyvideoplayer.media3;

import androidx.media3.common.Format;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;

import com.shuyu.gsyvideoplayer.core.TrackSelection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** 17.0.0. Keep Media3 groups and overrides local to one playback attempt. */
final class Media3Tracks implements TrackSelection {
    private static final AtomicLong IDS = new AtomicLong();
    private final ExoPlayer player;
    private Tracks snapshot;
    private long generation;
    private boolean closed;

    Media3Tracks(ExoPlayer player) {
        this.player = player;
    }

    void reset() {
        snapshot = null;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .clearOverrides().build());
    }

    void close() {
        closed = true;
        snapshot = null;
    }

    private static boolean supportedType(int type) {
        return type == AUDIO || type == VIDEO || type == TEXT;
    }

    private String id(int group, int track) {
        return generation + "/" + group + "/" + track;
    }

    // 17.0.0. Tracks.equals also compares selection bits. Switching audio must
    // not invalidate the ID used to confirm that switch. reset() fences sources.
    static boolean sameInventory(Tracks before, Tracks after) {
        if (before == null || after == null) return false;
        if (before == after) return true;
        List<Tracks.Group> left = before.getGroups();
        List<Tracks.Group> right = after.getGroups();
        if (left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) {
            if (!left.get(i).getMediaTrackGroup().equals(right.get(i).getMediaTrackGroup())) return false;
        }
        return true;
    }

    @Override public List<Track> tracks() {
        Media3Engine.checkMain();
        if (closed) return Collections.emptyList();
        Tracks active = player.getCurrentTracks();
        if (!sameInventory(snapshot, active)) generation = IDS.incrementAndGet();
        snapshot = active;
        List<Track> entries = new ArrayList<>();
        for (int g = 0; g < active.getGroups().size(); g++) {
            Tracks.Group group = active.getGroups().get(g);
            if (!supportedType(group.getType())) continue;
            for (int i = 0; i < group.length; i++) {
                Format format = group.getTrackFormat(i);
                String label = format.label;
                if (label == null && format.height > 0) label = format.height + "p";
                if (label == null) label = format.language;
                if (label == null) label = format.sampleMimeType;
                entries.add(new Track(id(g, i), group.getType(), label == null ? "" : label,
                    format.language, group.isTrackSelected(i), group.isTrackSupported(i)));
            }
        }
        return Collections.unmodifiableList(entries);
    }

    @Override public boolean select(String id) {
        Media3Engine.checkMain();
        if (closed) return false;
        Tracks active = player.getCurrentTracks();
        if (!sameInventory(snapshot, active)) return false;
        List<Tracks.Group> groups = active.getGroups();
        for (int g = 0; g < groups.size(); g++) {
            Tracks.Group group = groups.get(g);
            if (!supportedType(group.getType())) continue;
            for (int i = 0; i < group.length; i++) {
                if (!id(g, i).equals(id) || !group.isTrackSupported(i)) continue;
                TrackSelectionOverride override = new TrackSelectionOverride(group.getMediaTrackGroup(), i);
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(group.getType(), false).setOverrideForType(override).build());
                return true;
            }
        }
        return false;
    }

    @Override public boolean canAuto(int type) {
        Media3Engine.checkMain();
        return !closed && supportedType(type) && player.getCurrentTracks().isTypeSupported(type);
    }

    @Override public boolean auto(int type) {
        if (!canAuto(type)) return false;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .clearOverridesOfType(type).setTrackTypeDisabled(type, false).build());
        return true;
    }
}
