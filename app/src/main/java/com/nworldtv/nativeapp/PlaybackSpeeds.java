package com.nworldtv.nativeapp;

import android.media.MediaPlayer;
import android.util.Log;

final class PlaybackSpeeds {
    private static final float[] SPEEDS = {1f, 1.25f, 1.5f, 2f};
    private static final String[] LABELS = {"1×", "1.25×", "1.5×", "2×"};

    private PlaybackSpeeds() {
    }

    static int count() {
        return SPEEDS.length;
    }

    static int nextIndex(int currentIndex) {
        if (currentIndex < 0) {
            return 0;
        }
        return (currentIndex + 1) % SPEEDS.length;
    }

    static float valueAt(int index) {
        return SPEEDS[clampIndex(index)];
    }

    static String formatLabel(int index) {
        return LABELS[clampIndex(index)];
    }

    static boolean apply(MediaPlayer player, int index) {
        if (player == null) {
            return false;
        }
        float speed = valueAt(index);
        try {
            player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
            return true;
        } catch (Exception e) {
            Log.w(AppLog.TAG, "Failed to apply playback speed=" + speed, e);
            return false;
        }
    }

    private static int clampIndex(int index) {
        if (index < 0 || index >= SPEEDS.length) {
            return 0;
        }
        return index;
    }
}
