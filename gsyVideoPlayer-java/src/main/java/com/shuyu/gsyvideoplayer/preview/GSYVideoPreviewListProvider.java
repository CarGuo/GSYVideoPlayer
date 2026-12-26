package com.shuyu.gsyvideoplayer.preview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * A simple immutable preview provider backed by sorted frame metadata.
 */
public class GSYVideoPreviewListProvider implements GSYVideoPreviewProvider {

    private final List<GSYVideoPreviewFrame> frames;
    private final long[] maxEnd;

    public GSYVideoPreviewListProvider(List<GSYVideoPreviewFrame> frames) {
        List<GSYVideoPreviewFrame> sortedFrames = new ArrayList<>(frames);
        Collections.sort(sortedFrames, new Comparator<GSYVideoPreviewFrame>() {
            @Override
            public int compare(GSYVideoPreviewFrame left, GSYVideoPreviewFrame right) {
                return Long.compare(left.getStartTimeMs(), right.getStartTimeMs());
            }
        });
        this.frames = Collections.unmodifiableList(sortedFrames);
        maxEnd = new long[frames.size()];
        long latest = Long.MIN_VALUE;
        for (int i = 0; i < frames.size(); i++) {
            maxEnd[i] = latest = Math.max(latest, this.frames.get(i).getEndTimeMs());
        }
    }

    @Override
    public GSYVideoPreviewFrame getPreviewFrame(long positionMs) {
        if (frames.isEmpty()) {
            return null;
        }
        // Post-15.0.0 / U06: use the latest matching frame. Hold its predecessor
        // across a gap, preserving the first/last frame outside the timeline.
        int low = 0, high = frames.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (frames.get(middle).getStartTimeMs() <= positionMs) low = middle + 1;
            else high = middle;
        }
        int preceding = Math.max(0, low - 1);
        for (int i = preceding; i >= 0 && maxEnd[i] > positionMs; i--) {
            if (frames.get(i).getEndTimeMs() > positionMs) return frames.get(i);
        }
        return frames.get(preceding);
    }

    @Override
    public List<GSYVideoPreviewFrame> getFrames() {
        return frames;
    }

    @Override
    public void release() {
    }
}
