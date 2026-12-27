package com.shuyu.gsyvideoplayer.core;

import java.util.List;

/**
 * 17.0.0. Optional selection capability owned by a playback session. Track IDs are opaque
 * and scoped to the current source. Re-query after a selection or a track-list change.
 */
public interface TrackSelection {
    int AUDIO = 1, VIDEO = 2, TEXT = 3;

    final class Track {
        public final String id, label, language;
        public final int type;
        public final boolean selected, supported;

        public Track(String id, int type, String label, String language, boolean selected, boolean supported) {
            this.id = id;
            this.type = type;
            this.label = label;
            this.language = language;
            this.selected = selected;
            this.supported = supported;
        }
    }

    List<Track> tracks();
    boolean select(String id);
    /** 17.0.0. Query the current source before displaying an automatic selection option. */
    default boolean canAuto(int type) { return false; }
    boolean auto(int type);
}
