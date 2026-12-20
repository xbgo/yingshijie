package com.nworldtv.nativeapp.dlna;

import java.util.ArrayList;
import java.util.List;

public final class PlaybackQueue {
    static final int MAX_HISTORY_SIZE = 25;

    public static final class SetUriResult {
        public final boolean changed;
        public final String url;

        SetUriResult(boolean changed, String url) {
            this.changed = changed;
            this.url = url;
        }
    }

    public static final class Snapshot {
        public final String currentUrl;
        public final String currentMetadata;
        public final String nextUrl;
        public final String nextMetadata;
        public final String transportState;

        Snapshot(String currentUrl, String currentMetadata,
                 String nextUrl, String nextMetadata, String transportState) {
            this.currentUrl = currentUrl;
            this.currentMetadata = currentMetadata;
            this.nextUrl = nextUrl;
            this.nextMetadata = nextMetadata;
            this.transportState = transportState;
        }
    }

    private final List<String> history = new ArrayList<>();
    private int historyIndex = -1;
    private String currentUrl = "";
    private String currentMetadata = "";
    private String nextUrl = "";
    private String nextMetadata = "";
    private String transportState = "STOPPED";

    public synchronized SetUriResult setCurrentUri(String incomingUrl, String metadata) {
        String safeUrl = incomingUrl == null ? "" : incomingUrl;
        String safeMetadata = metadata == null ? "" : metadata;
        boolean changed = !safeUrl.equals(currentUrl);
        if (changed) {
            // The queued next item either became current or is superseded by the new cast.
            nextUrl = "";
            nextMetadata = "";
            currentUrl = safeUrl;
            recordUrlLocked(safeUrl);
        }
        currentMetadata = safeMetadata;
        transportState = "STOPPED";
        return new SetUriResult(changed, currentUrl);
    }

    public synchronized void setNextUri(String uri, String metadata) {
        nextUrl = uri == null ? "" : uri;
        nextMetadata = metadata == null ? "" : metadata;
    }

    public synchronized void setTransportState(String state) {
        transportState = state == null ? "STOPPED" : state;
    }

    public synchronized String currentUrl() {
        return currentUrl;
    }

    public synchronized void clearCurrentStream() {
        currentUrl = "";
        currentMetadata = "";
        nextUrl = "";
        nextMetadata = "";
        transportState = "STOPPED";
    }

    public synchronized String movePrevious() {
        if (historyIndex <= 0) {
            return null;
        }
        historyIndex--;
        currentUrl = history.get(historyIndex);
        currentMetadata = "";
        transportState = "PLAYING";
        return currentUrl;
    }

    public synchronized String advanceToNext() {
        if (historyIndex + 1 < history.size()) {
            historyIndex++;
            currentUrl = history.get(historyIndex);
            currentMetadata = "";
            transportState = "PLAYING";
            return currentUrl;
        }
        if (!nextUrl.isEmpty()) {
            String target = nextUrl;
            String targetMetadata = nextMetadata;
            nextUrl = "";
            nextMetadata = "";
            currentUrl = target;
            currentMetadata = targetMetadata;
            transportState = "PLAYING";
            recordUrlLocked(target);
            return target;
        }
        return null;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(currentUrl, currentMetadata, nextUrl, nextMetadata, transportState);
    }

    private void recordUrlLocked(String target) {
        if (target.isEmpty()) {
            return;
        }
        if (historyIndex >= 0 && target.equals(history.get(historyIndex))) {
            return;
        }
        while (history.size() > historyIndex + 1) {
            history.remove(history.size() - 1);
        }
        history.add(target);
        if (history.size() > MAX_HISTORY_SIZE) {
            history.remove(0);
        }
        historyIndex = history.size() - 1;
    }
}
