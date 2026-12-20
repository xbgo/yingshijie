package com.nworldtv.nativeapp;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;

final class AudioFocusHelper {
    private final AudioManager audioManager;
    private final AudioAttributes attributes;
    private AudioFocusRequest currentRequest;
    private boolean hasFocus;

    AudioFocusHelper(Context context) {
        this.audioManager = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        this.attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build();
    }

    boolean request(Runnable onLoss) {
        if (hasFocus) {
            return true;
        }
        if (audioManager == null) {
            return false;
        }
        AudioFocusRequest focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS && onLoss != null) {
                        onLoss.run();
                    }
                })
                .build();
        int result = audioManager.requestAudioFocus(focusRequest);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            currentRequest = focusRequest;
            hasFocus = true;
            return true;
        }
        return false;
    }

    void abandon() {
        if (!hasFocus && currentRequest == null) {
            return;
        }
        if (audioManager != null && currentRequest != null) {
            audioManager.abandonAudioFocusRequest(currentRequest);
        }
        currentRequest = null;
        hasFocus = false;
    }

    boolean hasFocus() {
        return hasFocus;
    }
}
