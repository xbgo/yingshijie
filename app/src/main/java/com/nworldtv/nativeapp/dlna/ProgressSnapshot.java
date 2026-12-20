package com.nworldtv.nativeapp.dlna;

public final class ProgressSnapshot {
    public static final ProgressSnapshot EMPTY = new ProgressSnapshot(0, 0);

    public final int durationMs;
    public final int positionMs;

    public ProgressSnapshot(int durationMs, int positionMs) {
        int safeDuration = Math.max(0, durationMs);
        int safePosition = Math.max(0, positionMs);
        if (safeDuration > 0 && safePosition > safeDuration) {
            safePosition = safeDuration;
        }
        this.durationMs = safeDuration;
        this.positionMs = safePosition;
    }
}
