package com.nworldtv.nativeapp.dlna;

public interface DlnaControlListener {
    void onIncomingStream();

    void onSetUrl(String url);

    void onSwitchVideo(String url);

    void onPlayRequest();

    void onPauseRequest();

    void onStopRequest();

    void onClearVideo();

    void onSeek(int positionMs);

    ProgressSnapshot getProgressSnapshot();

    int getVolume();

    void setVolume(int level);

    boolean isMuted();

    void setMuted(boolean muted);

    void onStatusMessage(String message);

    void onPhoneDiscovered(String remoteIp);

    String getProgressDiagnostic();
}
