package com.shuyu.gsyvideoplayer.subtitle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Immutable index shared by the inline, full-screen and floating views. */
public class GSYSubtitleProvider {
    private final List<GSYSubtitleCue> cues;
    private final long[] maxEnd;
    private final long[] boundaries;

    public GSYSubtitleProvider(List<GSYSubtitleCue> cues) {
        this.cues = cues == null ? new ArrayList<>() : new ArrayList<>(cues);
        Collections.sort(this.cues);
        maxEnd = new long[this.cues.size()];
        boundaries = new long[this.cues.size() * 2];
        long end = Long.MIN_VALUE;
        for (int i = 0; i < this.cues.size(); i++) {
            GSYSubtitleCue cue = this.cues.get(i);
            maxEnd[i] = end = Math.max(end, cue.getEndTimeMs());
            boundaries[i * 2] = cue.getStartTimeMs();
            boundaries[i * 2 + 1] = cue.getEndTimeMs();
        }
        Arrays.sort(boundaries);
    }

    // Post-15.0.0 / U05: a long cue can outlive several later cues. Search the prefix
    // maximum, preserving stable ordering, overlaps and half-open [start,end) ranges.
    public String findText(long positionMs) {
        StringBuilder builder = new StringBuilder();
        for (int i = firstAfter(maxEnd, positionMs); i < cues.size(); i++) {
            GSYSubtitleCue cue = cues.get(i);
            if (cue.getStartTimeMs() > positionMs) break;
            if (cue.contains(positionMs)) {
                if (builder.length() > 0) builder.append('\n');
                builder.append(cue.getText());
            }
        }
        return builder.toString();
    }

    long nextBoundary(long positionMs) {
        int index = firstAfter(boundaries, positionMs);
        return index == boundaries.length ? Long.MAX_VALUE : boundaries[index];
    }

    private static int firstAfter(long[] values, long position) {
        int low = 0, high = values.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (values[middle] <= position) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    public int size() {
        return cues.size();
    }
}
