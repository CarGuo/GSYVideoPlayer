package com.shuyu.gsyvideoplayer.subtitle;

import android.content.Context;
import android.text.TextUtils;
import android.os.Handler;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.utils.Debuger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

public class GSYSubtitleController {

    private final Context context;
    private final GSYSubtitleView subtitleView;
    private PendingLoad pending;
    private final List<GSYSubtitleSource> sources = new ArrayList<>();

    private GSYSubtitleStyle style = GSYSubtitleStyle.defaultStyle();
    private GSYSubtitleSource selectedSource;
    private GSYSubtitleProvider provider;
    private boolean loadingExternalSubtitle;
    private boolean enabled = true;
    private boolean reloadAfterLoaderRelease;
    private long offsetMs;
    private int loadVersion;
    private String embeddedText = "";

    public interface Position { long get(); }
    public interface Speed { float get(); }
    public interface Playing { boolean get(); }
    private Position position;
    private Speed speed;
    private Playing playing;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable boundary = this::refreshPlaybackClock;
    private boolean detached;

    /** Post-15.0.0 / U05: schedule subtitle boundaries independently of the 1s UI tick. */
    public void setPlaybackClock(Position position, Speed speed, Playing playing) {
        this.position = position;
        this.speed = speed;
        this.playing = playing;
        refreshPlaybackClock();
    }

    public void refreshPlaybackClock() {
        main.removeCallbacks(boundary);
        // 17.0.0. Paused playback still needs an immediate redraw when the source
        // or offset changes. Only update() schedules a future boundary while playing.
        if (!detached && enabled && provider != null && position != null) {
            update(position.get());
        }
    }

    public GSYSubtitleController(Context context, GSYSubtitleView subtitleView) {
        this.context = context.getApplicationContext();
        this.subtitleView = subtitleView;
        if (this.subtitleView != null) {
            this.subtitleView.applyStyle(style);
        }
    }

    public void setSources(List<GSYSubtitleSource> sourceList) {
        setSources(sourceList, true);
    }

    private void setSources(List<GSYSubtitleSource> sourceList, boolean autoSelect) {
        cancelLoad();
        sources.clear();
        provider = null;
        selectedSource = null;
        loadingExternalSubtitle = false;
        embeddedText = "";
        if (sourceList != null) {
            sources.addAll(sourceList);
        }
        if (autoSelect) {
            selectInitialSource();
        } else {
            clear();
        }
    }

    public void setSource(GSYSubtitleSource source) {
        if (source == null) {
            setSources(null);
            return;
        }
        List<GSYSubtitleSource> list = new ArrayList<>();
        list.add(source);
        setSources(list);
    }

    public List<GSYSubtitleSource> getSources() {
        return Collections.unmodifiableList(sources);
    }

    public boolean selectSubtitle(String id) {
        if (TextUtils.isEmpty(id)) {
            cancelLoad();
            selectedSource = null;
            provider = null;
            loadingExternalSubtitle = false;
            clear();
            return false;
        }
        for (GSYSubtitleSource source : sources) {
            if (id.equals(source.getId()) || id.equals(source.getUrl())
                || id.equals(source.getLanguage()) || id.equals(source.getLabel())) {
                loadSource(source);
                return true;
            }
        }
        return false;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) clear();
        else refreshPlaybackClock();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean hasExternalSubtitle() {
        return selectedSource != null && (loadingExternalSubtitle || provider != null);
    }

    public void setOffsetMs(long offsetMs) {
        this.offsetMs = offsetMs;
        refreshPlaybackClock();
    }

    public long getOffsetMs() {
        return offsetMs;
    }

    public void setStyle(GSYSubtitleStyle style) {
        if (style == null) {
            return;
        }
        this.style = style;
        if (subtitleView != null) {
            subtitleView.applyStyle(style);
        }
    }

    public GSYSubtitleStyle getStyle() {
        return style;
    }

    public void update(long positionMs) {
        main.removeCallbacks(boundary);
        if (detached || !enabled || subtitleView == null) {
            return;
        }
        if (provider != null && selectedSource != null) {
            long sourcePosition = positionMs + offsetMs + selectedSource.getOffsetMs();
            subtitleView.showText(provider.findText(sourcePosition));
            if (speed != null && playing != null && playing.get()) {
                long next = provider.nextBoundary(sourcePosition);
                float rate = speed.get();
                if (next != Long.MAX_VALUE && rate > 0) {
                    long delay = (long) Math.ceil((next - (double) sourcePosition) / rate);
                    main.postDelayed(boundary, Math.max(16L, delay));
                }
            }
        } else if (!hasExternalSubtitle() && !TextUtils.isEmpty(embeddedText)) {
            subtitleView.showText(embeddedText);
        }
    }

    public void setEmbeddedText(String text) {
        embeddedText = text == null ? "" : text;
        if (!hasExternalSubtitle() && enabled && subtitleView != null) {
            subtitleView.showText(embeddedText);
        }
    }

    public void clearEmbeddedText() {
        embeddedText = "";
        if (!hasExternalSubtitle()) {
            clear();
        }
    }

    public void clear() {
        main.removeCallbacks(boundary);
        if (subtitleView != null) {
            subtitleView.showText("");
        }
    }

    private void showEmbeddedTextOrClear() {
        if (!TextUtils.isEmpty(embeddedText) && enabled && subtitleView != null) {
            subtitleView.showText(embeddedText);
        } else {
            clear();
        }
    }

    public void cancelLoad() {
        loadVersion++;
        loadingExternalSubtitle = false;
        reloadAfterLoaderRelease = false;
        if (pending != null) {
            pending.detach(this);
            pending = null;
        }
    }

    public void release() {
        cancelLoad();
        clear();
        releaseLoader();
    }

    public void releaseLoader() {
        detached = true;
        main.removeCallbacks(boundary);
        if (pending != null) {
            cancelLoad();
            reloadAfterLoaderRelease = selectedSource != null && provider == null;
        }
    }

    public void resumeReleasedLoader() {
        detached = false;
        refreshPlaybackClock();
        if (reloadAfterLoaderRelease && selectedSource != null && provider == null) {
            GSYSubtitleSource source = selectedSource;
            reloadAfterLoaderRelease = false;
            loadSource(source);
        }
    }

    public GSYSubtitleSnapshot snapshot() {
        return new GSYSubtitleSnapshot(new ArrayList<>(sources), selectedSource,
            enabled, offsetMs, style, embeddedText, provider, pending);
    }

    public void restore(GSYSubtitleSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        setStyle(snapshot.getStyle());
        setEnabled(snapshot.isEnabled());
        setOffsetMs(snapshot.getOffsetMs());
        setSources(snapshot.getSources(), false);
        embeddedText = snapshot.getEmbeddedText();
        if (snapshot.selected != null && snapshot.provider != null) {
            selectedSource = snapshot.selected;
            provider = snapshot.provider;
            refreshPlaybackClock();
        } else if (snapshot.selected != null) {
            loadSource(snapshot.selected, snapshot.pending);
        } else if (!TextUtils.isEmpty(embeddedText) && enabled && subtitleView != null) {
            subtitleView.showText(embeddedText);
        }
    }

    private void selectInitialSource() {
        if (sources.isEmpty()) {
            clear();
            return;
        }
        GSYSubtitleSource first = sources.get(0);
        for (GSYSubtitleSource source : sources) {
            if (source.isDefault()) {
                first = source;
                break;
            }
        }
        loadSource(first);
    }

    private void loadSource(GSYSubtitleSource source) {
        loadSource(source, null);
    }

    private void loadSource(GSYSubtitleSource source, PendingLoad shared) {
        cancelLoad();
        selectedSource = source;
        provider = null;
        loadingExternalSubtitle = true;
        clear();
        pending = shared == null || shared.cancelled ? new PendingLoad() : shared;
        pending.attach(this);
    }

    // Post-15.0.0 / U05: share an in-flight read only with windows cloned from
    // this selection. Never use a process-wide URL key (headers may differ).
    private static final class PendingLoad implements GSYSubtitleLoader.Callback {
        final GSYSubtitleLoader loader = new GSYSubtitleLoader();
        final Map<GSYSubtitleController, Integer> windows = new LinkedHashMap<>();
        boolean cancelled;
        boolean finished;
        GSYSubtitleProvider result;

        void attach(GSYSubtitleController window) {
            if (finished) {
                window.publish(this, window.loadVersion);
                return;
            }
            windows.put(window, window.loadVersion);
            if (windows.size() == 1) loader.load(window.context, window.selectedSource, this);
        }

        void detach(GSYSubtitleController window) {
            windows.remove(window);
            if (!finished && windows.isEmpty()) {
                cancelled = true;
                loader.release();
            }
        }

        @Override public void onLoaded(GSYSubtitleSource source, GSYSubtitleProvider provider) {
            if (provider == null || provider.size() == 0) {
                Debuger.printfWarning("GSY subtitle load returned empty cues");
            } else {
                result = provider;
            }
            finish();
        }

        @Override public void onFailed(GSYSubtitleSource source, Exception error) {
            finish();
        }

        private void finish() {
            if (finished || cancelled) return;
            finished = true;
            loader.release();
            // Text watchers can change the selected source while publishing a cue.
            Map<GSYSubtitleController, Integer> targets = new LinkedHashMap<>(windows);
            windows.clear();
            for (Map.Entry<GSYSubtitleController, Integer> entry : targets.entrySet()) {
                entry.getKey().publish(this, entry.getValue());
            }
        }
    }

    private void publish(PendingLoad load, int version) {
        if (pending != load || loadVersion != version) return;
        pending = null;
        loadingExternalSubtitle = false;
        provider = load.result;
        if (provider == null) showEmbeddedTextOrClear();
        else refreshPlaybackClock();
    }

    public static class GSYSubtitleSnapshot {
        private final List<GSYSubtitleSource> sources;
        private final GSYSubtitleSource selected;
        private final GSYSubtitleProvider provider;
        private final PendingLoad pending;
        private final boolean enabled;
        private final long offsetMs;
        private final GSYSubtitleStyle style;
        private final String embeddedText;

        GSYSubtitleSnapshot(List<GSYSubtitleSource> sources, GSYSubtitleSource selected, boolean enabled,
                            long offsetMs, GSYSubtitleStyle style, String embeddedText, GSYSubtitleProvider provider) {
            this(sources, selected, enabled, offsetMs, style, embeddedText, provider, null);
        }

        private GSYSubtitleSnapshot(List<GSYSubtitleSource> sources, GSYSubtitleSource selected, boolean enabled,
                                    long offsetMs, GSYSubtitleStyle style, String embeddedText,
                                    GSYSubtitleProvider provider, PendingLoad pending) {
            this.pending = pending;
            this.sources = Collections.unmodifiableList(sources);
            this.selected = selected;
            this.provider = provider;
            this.enabled = enabled;
            this.offsetMs = offsetMs;
            this.style = style;
            this.embeddedText = embeddedText;
        }

        public List<GSYSubtitleSource> getSources() {
            return sources;
        }

        public String getSelectedId() {
            return selected == null ? null : selected.getId();
        }

        public boolean isEnabled() {
            return enabled;
        }

        public long getOffsetMs() {
            return offsetMs;
        }

        public GSYSubtitleStyle getStyle() {
            return style;
        }

        public String getEmbeddedText() {
            return embeddedText;
        }
    }
}
