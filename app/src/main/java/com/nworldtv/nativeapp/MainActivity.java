package com.nworldtv.nativeapp;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import com.nworldtv.nativeapp.dlna.DlnaControlListener;
import com.nworldtv.nativeapp.dlna.DlnaServer;
import com.nworldtv.nativeapp.dlna.ProgressSnapshot;
import com.nworldtv.nativeapp.ui.AppThemeMode;
import com.nworldtv.nativeapp.ui.ColorfulDrawables;
import com.nworldtv.nativeapp.ui.CrystalGlassDrawable;
import com.nworldtv.nativeapp.ui.HomeScreenView;
import com.nworldtv.nativeapp.ui.SettingsDialogHelper;
import com.nworldtv.nativeapp.ui.UiStyle;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements DlnaControlListener {
    static volatile MainActivity instance;

    private static final long PROGRESS_POLL_MS = 1000L;
    private static final long CONTROLS_AUTO_HIDE_MS = 4200L;
    private static final long SWITCH_FALLBACK_PROMOTE_MS = 2500L;
    private static final long SWITCH_WATCHDOG_MS = 5000L;
    private static final long HANDOFF_TIMEOUT_MS = 6000L;
    private static final long FULLSCREEN_HANDOFF_FALLBACK_MS = 1400L;
    private static final long REMOTE_STOP_EXIT_DELAY_MS = 900L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SettingsStore prefs;
    private DlnaServer server;
    private AudioManager audioManager;
    private AudioFocusHelper audioFocus;
    private MediaSession mediaSession;

    // UI views
    private FrameLayout root;
    private HomeScreenView home;
    private FrameLayout player;
    private FrameLayout controls;
    private LinearLayout playerDock;
    private final List<TextView> playerSecondaryButtons = new ArrayList<>();
    private TextView playButton;
    private TextView speedButton;
    private SeekBar progressBar;
    private TextView elapsedText;
    private TextView totalText;
    private AppThemeMode currentTheme = AppThemeMode.DEFAULT;
    private String lastStatusMessage;

    // Playback views & state
    private VideoView video;
    private VideoView pendingVideo;
    private MediaPlayer fullscreenMedia;
    private String activeVideoUrl;
    private volatile String currentUrl = "";
    private int streamGeneration;
    private int handoffGeneration;
    private int speedIndex;

    private boolean seeking;
    private int knownDurationMs;
    private volatile ProgressSnapshot reportedProgress = ProgressSnapshot.EMPTY;
    private volatile boolean awaitingStream;
    private volatile boolean currentStreamReady;
    private volatile int preparedPendingDurationMs;

    private boolean startWhenPrepared;
    private int pendingResumeSeekMs = -1;
    private boolean restoringFromHandoff;
    private boolean restoreOnResume;
    private int resumePositionMs;
    private boolean waitingForOverlayFrame;
    private boolean waitingForFullscreenFrame;
    private boolean appVisible;
    private boolean backgroundHandoff;
    private boolean shuttingDown;

    private volatile int volume = 50;
    private volatile int volumeBeforeMute = 50;
    private volatile boolean muted;

    // Tracked delayed tasks for clean cancellation
    private Runnable pendingPromoteTask;
    private Runnable pendingWatchdogTask;
    private Runnable pendingRemoteStopTask;
    private Runnable overlayTimeoutTask;
    private Runnable fullscreenFallbackTask;
    private Runnable fullscreenTimeoutTask;

    private final Runnable hideControlsTask = () -> {
        if (controls != null) {
            controls.setVisibility(View.GONE);
        }
    };

    private final Runnable progressPollTask = new Runnable() {
        @Override
        public void run() {
            refreshReportedProgress();
            if (!shuttingDown && appVisible && player != null
                    && player.getVisibility() == View.VISIBLE
                    && progressBar != null && !seeking) {
                ProgressSnapshot snapshot = reportedProgress;
                knownDurationMs = snapshot.durationMs;
                progressBar.setEnabled(knownDurationMs > 0);
                progressBar.setProgress(knownDurationMs > 0
                        ? (int) Math.min(1000L, 1000L * snapshot.positionMs / knownDurationMs)
                        : 0);
                elapsedText.setText(UiStyle.formatClock(snapshot.positionMs));
                totalText.setText(knownDurationMs > 0 ? UiStyle.formatClock(knownDurationMs) : "--:--");
                if (mediaSession != null && mediaSession.isActive()) {
                    boolean isPlaying = isVideoPlayingSafe()
                            || (PlaybackService.instance != null && PlaybackService.instance.playing());
                    updateMediaSessionState(isPlaying ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED);
                }
            }
            if (!shuttingDown) {
                ui.postDelayed(this, PROGRESS_POLL_MS);
            }
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;
        prefs = new SettingsStore(this);
        currentTheme = prefs.themeMode();
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        audioFocus = new AudioFocusHelper(this);
        int bg = UiStyle.bgColor(currentTheme);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);

        buildUi();
        createMediaSession();
        setPlayerFullscreen(false);

        server = new DlnaServer(this, prefs, this);
        server.start();
    }

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(UiStyle.bgColor(currentTheme));
        setContentView(root);

        buildHomeUi();
        buildPlayerUi();
        refreshHomeView();
    }

    private void buildHomeUi() {
        home = createHomeView(currentTheme);
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));
    }

    private HomeScreenView createHomeView(AppThemeMode mode) {
        return new HomeScreenView(
                this,
                readAppVersionName(),
                mode,
                () -> SettingsDialogHelper.show(this, prefs, this::onSettingsSaved),
                this::quit
        );
    }

    private void onSettingsSaved() {
        AppThemeMode nextTheme = prefs.themeMode();
        if (nextTheme != currentTheme) {
            currentTheme = nextTheme;
            int bg = UiStyle.bgColor(nextTheme);
            getWindow().setStatusBarColor(bg);
            getWindow().setNavigationBarColor(bg);
            root.setBackgroundColor(bg);
            int prevVisibility = home != null ? home.getVisibility() : View.VISIBLE;
            if (home != null) {
                root.removeView(home);
            }
            home = createHomeView(nextTheme);
            home.setVisibility(prevVisibility);
            if (lastStatusMessage != null) {
                home.setStatusMessage(lastStatusMessage);
            }
            root.addView(home, 0, new FrameLayout.LayoutParams(-1, -1));
            applyPlayerTheme(nextTheme);
        }
        refreshHomeView();
        if (server != null) {
            server.restartDiscovery();
        }
    }

    private void applyPlayerTheme(AppThemeMode mode) {
        float density = UiStyle.density(this);
        boolean isGlass = mode != null && mode.isGlass();
        if (progressBar != null) {
            progressBar.setProgressTintList(ColorStateList.valueOf(UiStyle.accentColor(mode)));
        }
        if (playerDock != null) {
            playerDock.setBackground(isGlass
                    ? CrystalGlassDrawable.sheet(24f, density)
                    : ColorfulDrawables.playerDock(density, 24f));
        }
        if (playButton != null) {
            playButton.setBackground(UiStyle.rippleDrawable(
                    this,
                    isGlass
                            ? CrystalGlassDrawable.activeTab(-1f, density)
                            : ColorfulDrawables.segmentedThumb(density, 999f),
                    UiStyle.COLOR_RIPPLE,
                    999
            ));
        }
        for (TextView btn : playerSecondaryButtons) {
            btn.setBackground(UiStyle.rippleDrawable(
                    this,
                    isGlass
                            ? CrystalGlassDrawable.quietButton(-1f, density)
                            : ColorfulDrawables.secondaryButton(density, 999f),
                    UiStyle.COLOR_RIPPLE,
                    999
            ));
        }
    }

    private String readAppVersionName() {
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return name == null ? "" : name;
        } catch (Exception e) {
            return "";
        }
    }

    private void refreshHomeView() {
        if (home != null) {
            home.bindSettings(prefs);
        }
    }

    private void buildPlayerUi() {
        player = new FrameLayout(this);
        player.setBackgroundColor(Color.BLACK);
        player.setVisibility(View.GONE);
        root.addView(player, new FrameLayout.LayoutParams(-1, -1));

        video = new VideoView(this);
        video.setVisibility(View.INVISIBLE);
        // VideoView otherwise requests/retains its own focus independently of our session.
        video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
        player.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        attachVideoListeners(video);

        player.setOnClickListener(v -> showControls());

        controls = new FrameLayout(this);
        controls.setVisibility(View.GONE);
        controls.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xbb050811, 0xe6050811}
        ));
        player.addView(controls, new FrameLayout.LayoutParams(-1, UiStyle.dp(this, 176), Gravity.BOTTOM));

        LinearLayout stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setGravity(Gravity.BOTTOM);
        stack.setPadding(UiStyle.dp(this, 40), UiStyle.dp(this, 16), UiStyle.dp(this, 40), UiStyle.dp(this, 26));
        controls.addView(stack, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout timeline = new LinearLayout(this);
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(timeline, new LinearLayout.LayoutParams(-1, UiStyle.dp(this, 36)));

        elapsedText = UiStyle.text(this, "00:00", 14, UiStyle.COLOR_TEXT_PRIMARY);
        elapsedText.setGravity(Gravity.CENTER);
        timeline.addView(elapsedText, new LinearLayout.LayoutParams(UiStyle.dp(this, 76), -1));

        progressBar = new SeekBar(this);
        progressBar.setMax(1000);
        progressBar.setProgressTintList(ColorStateList.valueOf(UiStyle.accentColor(currentTheme)));
        progressBar.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x55a5b4d4));
        timeline.addView(progressBar, new LinearLayout.LayoutParams(0, -1, 1));

        totalText = UiStyle.text(this, "--:--", 14, UiStyle.COLOR_TEXT_SECONDARY);
        totalText.setGravity(Gravity.CENTER);
        timeline.addView(totalText, new LinearLayout.LayoutParams(UiStyle.dp(this, 76), -1));

        progressBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seeking = true;
                ui.removeCallbacks(hideControlsTask);
            }

            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser && knownDurationMs > 0) {
                    elapsedText.setText(UiStyle.formatClock((long) knownDurationMs * value / 1000L));
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                if (knownDurationMs > 0) {
                    onSeek((int) ((long) knownDurationMs * bar.getProgress() / 1000L));
                }
                seeking = false;
                ui.postDelayed(hideControlsTask, CONTROLS_AUTO_HIDE_MS);
            }
        });

        float density = UiStyle.density(this);
        playerSecondaryButtons.clear();
        LinearLayout dock = new LinearLayout(this);
        playerDock = dock;
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(UiStyle.dp(this, 16), UiStyle.dp(this, 8), UiStyle.dp(this, 16), UiStyle.dp(this, 8));
        dock.setBackground(currentTheme.isGlass()
                ? CrystalGlassDrawable.sheet(24f, density)
                : ColorfulDrawables.playerDock(density, 24f));
        LinearLayout.LayoutParams dockParams = new LinearLayout.LayoutParams(-1, UiStyle.dp(this, 76));
        dockParams.topMargin = UiStyle.dp(this, 14);
        stack.addView(dock, dockParams);

        addControl(dock, "⏮", "上一集", 28, false, Color.WHITE, () -> {
            if (server != null) {
                server.previous();
            }
        });
        playButton = addControl(dock, "Ⅱ", "暂停或播放", 28, true, Color.WHITE, () -> {
            if (server == null) {
                return;
            }
            if (isVideoPlayingSafe()) {
                server.localPause();
            } else {
                server.localPlay();
            }
        });
        playButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addControl(dock, "⏭", "下一集", 28, false, Color.WHITE, () -> {
            if (server != null) {
                server.next();
            }
        });
        speedButton = addControl(dock, PlaybackSpeeds.formatLabel(speedIndex), "倍速", 16,
                false, UiStyle.COLOR_TEXT_PRIMARY, this::cycleSpeed);
        addControl(dock, "悬浮窗", "悬浮窗", 15,
                false, UiStyle.COLOR_TEXT_PRIMARY, this::enterFloating);
        addControl(dock, "关闭投屏", "关闭投屏", 15,
                false, UiStyle.COLOR_DANGER, () -> {
                    if (server != null) {
                        server.closeCurrentStream();
                    }
                });
    }

    private void attachVideoListeners(VideoView target) {
        target.setOnClickListener(v -> showControls());
        target.setOnPreparedListener(mp -> {
            if (target != video) {
                return;
            }
            onVideoPrepared(mp, target);
        });
        target.setOnErrorListener((mp, what, extra) -> {
            if (target != video) {
                return true;
            }
            Log.w(AppLog.TAG, "full playback error=" + what + "/" + extra);
            fullscreenMedia = null;
            restoreOnResume = false;
            restoringFromHandoff = false;
            pendingResumeSeekMs = -1;
            audioFocus.abandon();
            onStatusMessage("视频播放失败（" + what + "/" + extra + "）");
            return true;
        });
        target.setOnCompletionListener(mp -> {
            if (target != video || pendingVideo != null) {
                return;
            }
            audioFocus.abandon();
            updateMediaSessionState(PlaybackState.STATE_STOPPED);
            if (server != null) {
                server.advanceToNext();
            }
        });
    }

    private TextView addControl(LinearLayout row, String label, String description,
                                int textSizeSp, boolean primary, int textColor, Runnable onClick) {
        TextView view = UiStyle.text(this, label, textSizeSp, textColor);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setContentDescription(description);
        float density = UiStyle.density(this);
        boolean isGlass = currentTheme.isGlass();
        android.graphics.drawable.Drawable bg;
        if (primary) {
            bg = isGlass
                    ? CrystalGlassDrawable.activeTab(-1f, density)
                    : ColorfulDrawables.segmentedThumb(density, 999f);
        } else {
            bg = isGlass
                    ? CrystalGlassDrawable.quietButton(-1f, density)
                    : ColorfulDrawables.secondaryButton(density, 999f);
        }
        view.setBackground(UiStyle.rippleDrawable(this, bg, UiStyle.COLOR_RIPPLE, 999));
        if (!primary) {
            playerSecondaryButtons.add(view);
        }
        view.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, UiStyle.dp(this, 54), 1);
        int margin = UiStyle.dp(this, 6);
        params.setMargins(margin, 0, margin, 0);
        row.addView(view, params);
        return view;
    }

    private void showControls() {
        updatePlayIcon(isVideoPlayingSafe());
        if (player.getVisibility() != View.VISIBLE) {
            return;
        }
        controls.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideControlsTask);
        ui.postDelayed(hideControlsTask, CONTROLS_AUTO_HIDE_MS);
    }

    private void dismissControls() {
        ui.removeCallbacks(hideControlsTask);
        if (controls != null) {
            controls.setVisibility(View.GONE);
        }
    }

    private void updatePlayIcon(boolean playing) {
        if (playButton != null) {
            playButton.setText(playing ? "Ⅱ" : "▶");
            playButton.setContentDescription(playing ? "暂停" : "播放");
        }
    }

    private void onVideoPrepared(MediaPlayer mp, VideoView target) {
        fullscreenMedia = mp;
        currentStreamReady = true;
        int resumeSeekMs = pendingResumeSeekMs;
        boolean shouldStart = startWhenPrepared;
        boolean fromHandoff = restoringFromHandoff;
        pendingResumeSeekMs = -1;
        startWhenPrepared = false;
        restoringFromHandoff = false;

        Log.i(AppLog.TAG, "full prepared initialPosition=" + safeCurrentPosition(target)
                + " duration=" + mp.getDuration());

        final int handoffToken = handoffGeneration;
        mp.setOnInfoListener((m, what, extra) -> {
            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                Log.i(AppLog.TAG, "full firstFramePosition=" + safeCurrentPosition(target));
                if (fromHandoff && handoffToken == handoffGeneration && waitingForFullscreenFrame) {
                    finishFullscreenHandoff();
                }
            }
            return false;
        });

        // Only seek when explicitly resuming a previously playing stream (never seekTo(0) on fresh open).
        if (resumeSeekMs > 0) {
            target.seekTo(resumeSeekMs);
        }
        if (shouldStart && (!fromHandoff || requestAudioFocus())) {
            safeStart(target);
            updateMediaSessionState(PlaybackState.STATE_PLAYING);
            if (fromHandoff && waitingForFullscreenFrame) {
                cancelTask(fullscreenFallbackTask);
                fullscreenFallbackTask = () -> {
                    if (waitingForFullscreenFrame && handoffToken == handoffGeneration
                            && video == target && isVideoPlayingSafe()) {
                        finishFullscreenHandoff();
                    }
                };
                ui.postDelayed(fullscreenFallbackTask, FULLSCREEN_HANDOFF_FALLBACK_MS);
            }
        }

        refreshReportedProgress();
        if (isVideoPlayingSafe() && speedIndex != 0) {
            applySpeedOrRollback(mp, speedIndex);
        }
    }

    private void applySpeedOrRollback(MediaPlayer mp, int targetIndex) {
        int previousIndex = speedIndex;
        speedIndex = targetIndex;
        if (!PlaybackSpeeds.apply(mp, targetIndex)) {
            speedIndex = previousIndex;
            if (speedButton != null) {
                speedButton.setText(PlaybackSpeeds.formatLabel(speedIndex));
            }
            onStatusMessage("该视频暂不支持倍速播放");
            return;
        }
        if (speedButton != null) {
            speedButton.setText(PlaybackSpeeds.formatLabel(speedIndex));
        }
    }

    private void cycleSpeed() {
        int nextIndex = PlaybackSpeeds.nextIndex(speedIndex);
        if (fullscreenMedia != null && isVideoPlayingSafe()) {
            applySpeedOrRollback(fullscreenMedia, nextIndex);
        } else {
            speedIndex = nextIndex;
            if (speedButton != null) {
                speedButton.setText(PlaybackSpeeds.formatLabel(speedIndex));
            }
        }
    }

    private void setPlayerFullscreen(boolean fullscreen) {
        getWindow().setStatusBarColor(fullscreen ? Color.BLACK : Color.TRANSPARENT);
        int flags = fullscreen
                ? View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                : View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !shuttingDown && player != null && player.getVisibility() == View.VISIBLE) {
            setPlayerFullscreen(true);
        }
    }

    private void createMediaSession() {
        mediaSession = new MediaSession(this, "影世界");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (server != null) {
                    server.localPlay();
                }
            }

            @Override
            public void onPause() {
                if (server != null) {
                    server.localPause();
                }
            }

            @Override
            public void onStop() {
                if (server != null) {
                    server.closeCurrentStream();
                }
            }

            @Override
            public void onSkipToNext() {
                if (server != null) {
                    server.next();
                }
            }

            @Override
            public void onSkipToPrevious() {
                if (server != null) {
                    server.previous();
                }
            }

            @Override
            public void onSeekTo(long position) {
                onSeek((int) position);
            }
        });
        updateMediaSessionState(PlaybackState.STATE_STOPPED);
        ui.post(progressPollTask);
    }

    private void updateMediaSessionState(int state) {
        if (mediaSession == null) {
            return;
        }
        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO;
        float rate = state == PlaybackState.STATE_PLAYING ? 1f : 0f;
        mediaSession.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, reportedProgress.positionMs, rate)
                .build());
        mediaSession.setActive(state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED);
    }

    private boolean requestAudioFocus() {
        return audioFocus.request(() -> {
            if (waitingForOverlayFrame || waitingForFullscreenFrame) {
                audioFocus.abandon();
            } else {
                onPauseRequest();
            }
        });
    }

    // ---- Overlay callbacks ----

    void previousFromOverlay() {
        if (server != null) {
            server.previous();
        }
    }

    boolean nextFromOverlay() {
        return server != null && server.advanceToNext();
    }

    void closeFromOverlay() {
        if (server != null) {
            server.closeCurrentStream();
        }
    }

    // ---- DlnaControlListener ----

    @Override
    public void onStatusMessage(String message) {
        lastStatusMessage = message;
        ui.post(() -> {
            if (!shuttingDown && home != null) {
                home.setStatusMessage(message);
            }
        });
    }

    @Override
    public void onPhoneDiscovered(String remoteIp) {
        onStatusMessage("已连接手机 " + remoteIp);
    }

    @Override
    public void onIncomingStream() {
        awaitingStream = true;
        reportedProgress = ProgressSnapshot.EMPTY;
    }

    @Override
    public void onSetUrl(String url) {
        ui.post(() -> {
            if (shuttingDown) {
                return;
            }
            cancelRemoteStop();
            dismissControls();
            resetStreamProgress();
            if (appVisible) {
                stopService(new Intent(this, PlaybackService.class));
            } else {
                currentUrl = url;
                awaitingStream = false;
                return;
            }
            currentUrl = url;
            awaitingStream = false;
            if (player.getVisibility() == View.VISIBLE && activeVideoUrl != null) {
                cancelPendingVideo();
                return;
            }
            cancelPendingVideo();
            fullscreenMedia = null;
            video.stopPlayback();
            activeVideoUrl = null;
            audioFocus.abandon();
            onStatusMessage("视频已就绪，准备播放");
        });
    }

    @Override
    public void onSwitchVideo(String url) {
        ui.post(() -> {
            if (shuttingDown || url == null || url.isEmpty()) {
                return;
            }
            cancelRemoteStop();
            dismissControls();
            resetStreamProgress();
            if (!appVisible && backgroundHandoff && prefs.background()) {
                cancelPendingVideo();
                currentUrl = url;
                startPlaybackService(url, 0, true, prefs.floating() && Settings.canDrawOverlays(this));
                return;
            }

            cancelPendingVideo();
            final String previousUrl = currentUrl;
            currentUrl = url;
            final int generation = streamGeneration;

            VideoView next = new VideoView(this);
            pendingVideo = next;
            next.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
            next.setBackgroundColor(Color.TRANSPARENT);
            next.setOnClickListener(v -> showControls());

            FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
            int insertIndex = Math.max(0, player.indexOfChild(video));
            player.addView(next, insertIndex, layout);

            final VideoView old = video;
            next.setOnPreparedListener(mp -> {
                if (shuttingDown || generation != streamGeneration || pendingVideo != next) {
                    return;
                }
                Log.i(AppLog.TAG, "switch prepared initialPosition=" + safeCurrentPosition(next)
                        + " duration=" + mp.getDuration());
                preparedPendingDurationMs = Math.max(0, mp.getDuration());
                refreshReportedProgress();
                mp.setVolume(0f, 0f);

                Runnable promote = () -> {
                    if (generation != streamGeneration || pendingVideo != next || shuttingDown) {
                        return;
                    }
                    cancelTask(pendingPromoteTask);
                    cancelTask(pendingWatchdogTask);
                    pendingVideo = null;
                    video = next;
                    activeVideoUrl = url;
                    fullscreenMedia = mp;
                    currentStreamReady = true;
                    preparedPendingDurationMs = 0;
                    attachVideoListeners(next);

                    old.stopPlayback();
                    player.removeView(old);
                    mp.setVolume(1f, 1f);
                    refreshReportedProgress();
                    if (speedIndex != 0) {
                        applySpeedOrRollback(mp, speedIndex);
                    }
                    updateMediaSessionState(PlaybackState.STATE_PLAYING);
                };

                mp.setOnInfoListener((m, what, extra) -> {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        Log.i(AppLog.TAG, "switch firstFramePosition=" + safeCurrentPosition(next));
                        promote.run();
                    }
                    return false;
                });

                // Do not seek a fresh stream: sparse keyframes may skip its opening.
                safeStart(next);
                cancelTask(pendingPromoteTask);
                pendingPromoteTask = promote;
                ui.postDelayed(promote, SWITCH_FALLBACK_PROMOTE_MS);
            });

            next.setOnCompletionListener(mp -> {
                if (video != next || generation != streamGeneration) {
                    return;
                }
                audioFocus.abandon();
                updateMediaSessionState(PlaybackState.STATE_STOPPED);
                if (server != null) {
                    server.advanceToNext();
                }
            });

            next.setOnErrorListener((mp, what, extra) -> {
                Log.w(AppLog.TAG, "switch error=" + what + "/" + extra);
                if (pendingVideo == next) {
                    cancelPendingVideo();
                    video = old;
                    // Restore currentUrl to the video that remained active on screen.
                    currentUrl = activeVideoUrl != null ? activeVideoUrl : previousUrl;
                }
                onStatusMessage("下一集加载失败，请在手机端重新投送");
                return true;
            });

            next.setVideoURI(Uri.parse(url));
            cancelTask(pendingWatchdogTask);
            pendingWatchdogTask = () -> {
                if (pendingVideo == next && generation == streamGeneration && preparedPendingDurationMs == 0) {
                    Log.w(AppLog.TAG, "new stream not prepared after 5s; playback progress unavailable");
                }
            };
            ui.postDelayed(pendingWatchdogTask, SWITCH_WATCHDOG_MS);
        });
    }

    @Override
    public void onPlayRequest() {
        ui.post(() -> {
            if (shuttingDown || currentUrl.isEmpty()) {
                return;
            }
            cancelRemoteStop();
            if (!appVisible && backgroundHandoff && prefs.background()) {
                Log.i(AppLog.TAG, "play route=background");
                PlaybackService active = PlaybackService.instance;
                int resumePos = (active != null && currentUrl.equals(active.currentUrl()))
                        ? active.position() : 0;
                startPlaybackService(currentUrl, resumePos, true,
                        prefs.floating() && Settings.canDrawOverlays(this));
                return;
            }
            Log.i(AppLog.TAG, "play route=fullscreen visible=" + appVisible + " handoff=" + backgroundHandoff);
            stopService(new Intent(this, PlaybackService.class));
            if (!requestAudioFocus()) {
                onStatusMessage("无法取得媒体焦点，未开始播放");
                return;
            }
            player.setVisibility(View.VISIBLE);
            home.setVisibility(View.GONE);
            video.setVisibility(View.VISIBLE);
            setPlayerFullscreen(true);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

            if (!currentUrl.equals(activeVideoUrl)) {
                if (player.getVisibility() == View.VISIBLE && activeVideoUrl != null) {
                    if (pendingVideo == null) {
                        onSwitchVideo(currentUrl);
                    }
                    return;
                }
                cancelPendingVideo();
                fullscreenMedia = null;
                resetStreamProgress();
                startWhenPrepared = true;
                pendingResumeSeekMs = -1;
                restoringFromHandoff = false;
                activeVideoUrl = currentUrl;
                video.setVideoURI(Uri.parse(currentUrl));
                updatePlayIcon(true);
                return;
            }

            if (!isVideoPlayingSafe()) {
                safeStart(video);
            }
            if (fullscreenMedia != null && speedIndex != 0) {
                applySpeedOrRollback(fullscreenMedia, speedIndex);
            }
            updatePlayIcon(true);
            updateMediaSessionState(PlaybackState.STATE_PLAYING);
        });
    }

    @Override
    public void onPauseRequest() {
        ui.post(() -> {
            startWhenPrepared = false;
            PlaybackService active = PlaybackService.instance;
            if (active != null && !waitingForOverlayFrame && !waitingForFullscreenFrame) {
                active.pauseFromController();
            }
            if (isVideoPlayingSafe()) {
                video.pause();
            }
            Log.i(AppLog.TAG, "pause visible=" + appVisible + " videoReady=" + currentStreamReady);
            updateMediaSessionState(PlaybackState.STATE_PAUSED);
            updatePlayIcon(false);
            audioFocus.abandon();
        });
    }

    @Override
    public void onStopRequest() {
        ui.post(() -> {
            if (shuttingDown) {
                return;
            }
            boolean fullscreenActive = player != null
                    && player.getVisibility() == View.VISIBLE
                    && activeVideoUrl != null;
            PlaybackService activeService = PlaybackService.instance;
            if (!fullscreenActive && activeService == null) {
                stopVideoInternal(false);
                return;
            }
            cancelRemoteStop();
            cancelPendingVideo();
            startWhenPrepared = false;
            if (activeService != null && !waitingForOverlayFrame && !waitingForFullscreenFrame) {
                activeService.pauseFromController();
            }
            if (isVideoPlayingSafe()) {
                video.pause();
            }
            audioFocus.abandon();
            updateMediaSessionState(PlaybackState.STATE_PAUSED);
            updatePlayIcon(false);
            Log.i(AppLog.TAG, "remote stop deferred ms=" + REMOTE_STOP_EXIT_DELAY_MS);
            pendingRemoteStopTask = () -> {
                pendingRemoteStopTask = null;
                if (!shuttingDown) {
                    stopVideoInternal(false);
                }
            };
            ui.postDelayed(pendingRemoteStopTask, REMOTE_STOP_EXIT_DELAY_MS);
        });
    }

    @Override
    public void onClearVideo() {
        ui.post(() -> stopVideoInternal(true));
    }

    private void stopVideoInternal(boolean clearUrl) {
        cancelRemoteStop();
        if (clearUrl) {
            currentUrl = "";
        }
        restoreOnResume = false;
        waitingForOverlayFrame = false;
        waitingForFullscreenFrame = false;
        handoffGeneration++;
        cancelOverlayTimeout();
        cancelFullscreenTimers();
        cancelPendingVideo();
        resetStreamProgress();
        stopService(new Intent(this, PlaybackService.class));

        fullscreenMedia = null;
        video.stopPlayback();
        activeVideoUrl = null;
        video.setVisibility(View.INVISIBLE);
        player.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
        controls.setVisibility(View.GONE);
        setPlayerFullscreen(false);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        audioFocus.abandon();
        updateMediaSessionState(PlaybackState.STATE_STOPPED);
        onStatusMessage("投屏已停止，可从手机重新选择视频");
    }

    @Override
    public void onSeek(int positionMs) {
        int clamped = Math.max(0, positionMs);
        ui.post(() -> {
            PlaybackService active = PlaybackService.instance;
            if (active != null && (!appVisible || waitingForFullscreenFrame)) {
                active.seekTo(clamped);
            } else if (pendingVideo != null && preparedPendingDurationMs > 0) {
                pendingVideo.seekTo(clamped);
            } else if (currentStreamReady && pendingVideo == null) {
                video.seekTo(clamped);
            } else {
                return;
            }
            reportedProgress = new ProgressSnapshot(reportedProgress.durationMs, clamped);
        });
    }

    @Override
    public ProgressSnapshot getProgressSnapshot() {
        return reportedProgress;
    }

    @Override
    public int getVolume() {
        return volume;
    }

    @Override
    public void setVolume(int level) {
        int clamped = Math.max(0, Math.min(100, level));
        volume = clamped;
        if (clamped > 0) {
            volumeBeforeMute = clamped;
            muted = false;
        } else {
            muted = true;
        }
        applySystemVolume(clamped);
    }

    @Override
    public boolean isMuted() {
        return muted;
    }

    @Override
    public void setMuted(boolean mute) {
        muted = mute;
        if (mute) {
            if (volume > 0) {
                volumeBeforeMute = volume;
            }
            volume = 0;
            applySystemVolume(0);
        } else {
            int restored = volumeBeforeMute > 0 ? volumeBeforeMute : 50;
            volume = restored;
            applySystemVolume(restored);
        }
    }

    private void applySystemVolume(int percent) {
        ui.post(() -> {
            if (audioManager == null) {
                return;
            }
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, percent * max / 100, 0);
        });
    }

    @Override
    public String getProgressDiagnostic() {
        ProgressSnapshot snapshot = reportedProgress;
        return "ready=" + currentStreamReady
                + " pending=" + (pendingVideo != null)
                + " pendingDuration=" + preparedPendingDurationMs
                + " awaiting=" + awaitingStream
                + " visible=" + appVisible
                + " service=" + (PlaybackService.instance != null)
                + " duration=" + snapshot.durationMs
                + " position=" + snapshot.positionMs;
    }

    private void refreshReportedProgress() {
        if (awaitingStream) {
            reportedProgress = ProgressSnapshot.EMPTY;
            return;
        }
        PlaybackService active = PlaybackService.instance;
        if (active != null && (!appVisible || waitingForFullscreenFrame)) {
            reportedProgress = new ProgressSnapshot(active.duration(), active.position());
        } else if (pendingVideo != null && preparedPendingDurationMs > 0) {
            reportedProgress = new ProgressSnapshot(preparedPendingDurationMs, safeCurrentPosition(pendingVideo));
        } else if (currentStreamReady && pendingVideo == null && currentUrl.equals(activeVideoUrl)) {
            try {
                reportedProgress = new ProgressSnapshot(video.getDuration(), video.getCurrentPosition());
            } catch (Exception e) {
                reportedProgress = ProgressSnapshot.EMPTY;
            }
        } else {
            reportedProgress = ProgressSnapshot.EMPTY;
        }
    }

    private void resetStreamProgress() {
        currentStreamReady = false;
        startWhenPrepared = false;
        pendingResumeSeekMs = -1;
        restoringFromHandoff = false;
        preparedPendingDurationMs = 0;
        reportedProgress = ProgressSnapshot.EMPTY;
        knownDurationMs = 0;
        if (progressBar != null) {
            progressBar.setProgress(0);
            progressBar.setEnabled(false);
        }
        if (elapsedText != null) {
            elapsedText.setText("00:00");
        }
        if (totalText != null) {
            totalText.setText("--:--");
        }
    }

    private void cancelPendingVideo() {
        streamGeneration++;
        preparedPendingDurationMs = 0;
        cancelTask(pendingPromoteTask);
        pendingPromoteTask = null;
        cancelTask(pendingWatchdogTask);
        pendingWatchdogTask = null;
        if (pendingVideo != null) {
            pendingVideo.stopPlayback();
            player.removeView(pendingVideo);
            pendingVideo = null;
        }
    }

    private void cancelRemoteStop() {
        cancelTask(pendingRemoteStopTask);
        pendingRemoteStopTask = null;
    }

    private void cancelOverlayTimeout() {
        cancelTask(overlayTimeoutTask);
        overlayTimeoutTask = null;
    }

    private void cancelFullscreenTimers() {
        cancelTask(fullscreenFallbackTask);
        fullscreenFallbackTask = null;
        cancelTask(fullscreenTimeoutTask);
        fullscreenTimeoutTask = null;
    }

    private void cancelTask(Runnable task) {
        if (task != null) {
            ui.removeCallbacks(task);
        }
    }

    private void startPlaybackService(String url, int positionMs, boolean playing, boolean floating) {
        Intent intent = new Intent(this, PlaybackService.class)
                .setAction(PlaybackService.PLAY)
                .putExtra("url", url)
                .putExtra("position", Math.max(0, positionMs))
                .putExtra("playing", playing)
                .putExtra("floating", floating);
        startForegroundService(intent);
    }

    private void enterFloating() {
        if (!prefs.floating()) {
            Toast.makeText(this, "请在设置中开启后台及悬浮窗播放", Toast.LENGTH_LONG).show();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (currentUrl.isEmpty() || !isVideoPlayingSafe()) {
            onStatusMessage("请先开始播放，再切换悬浮窗");
            return;
        }

        final int token = ++handoffGeneration;
        waitingForOverlayFrame = true;
        backgroundHandoff = true;
        startHandoff(true);
        cancelOverlayTimeout();
        overlayTimeoutTask = () -> {
            if (waitingForOverlayFrame && token == handoffGeneration) {
                onOverlayFailure();
            }
        };
        ui.postDelayed(overlayTimeoutTask, HANDOFF_TIMEOUT_MS);
    }

    private void startHandoff(boolean floating) {
        if (currentUrl.isEmpty() || !isVideoPlayingSafe()) {
            return;
        }
        resumePositionMs = safeCurrentPosition(video);
        restoreOnResume = true;
        startPlaybackService(currentUrl, resumePositionMs, true, floating);
        if (!waitingForOverlayFrame) {
            video.stopPlayback();
            audioFocus.abandon();
            updateMediaSessionState(PlaybackState.STATE_STOPPED);
        }
    }

    void onOverlayFrameReady() {
        ui.post(() -> {
            if (!waitingForOverlayFrame || shuttingDown) {
                return;
            }
            waitingForOverlayFrame = false;
            cancelOverlayTimeout();
            backgroundHandoff = true;
            restoreOnResume = false;
            video.stopPlayback();
            fullscreenMedia = null;
            audioFocus.abandon();
            updateMediaSessionState(PlaybackState.STATE_STOPPED);
            moveTaskToBack(true);
        });
    }

    void onOverlayFailure() {
        ui.post(() -> {
            if (!waitingForOverlayFrame) {
                return;
            }
            waitingForOverlayFrame = false;
            cancelOverlayTimeout();
            backgroundHandoff = false;
            stopService(new Intent(this, PlaybackService.class));
            if (!isVideoPlayingSafe()) {
                requestAudioFocus();
                safeStart(video);
            }
            restoreOnResume = false;
            onStatusMessage("悬浮窗视频加载失败，保持全屏播放");
        });
    }

    @Override
    protected void onStop() {
        appVisible = false;
        if (!shuttingDown && !waitingForOverlayFrame
                && video != null && player.getVisibility() == View.VISIBLE
                && isVideoPlayingSafe()) {
            if (prefs.background()) {
                backgroundHandoff = true;
                startHandoff(prefs.floating() && Settings.canDrawOverlays(this));
            } else {
                resumePositionMs = safeCurrentPosition(video);
                restoreOnResume = true;
                video.pause();
                audioFocus.abandon();
                updateMediaSessionState(PlaybackState.STATE_PAUSED);
            }
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        instance = this;
        appVisible = true;
        restoreFullscreenPlayback();
        backgroundHandoff = false;
    }

    private void restoreFullscreenPlayback() {
        if (waitingForFullscreenFrame) {
            return;
        }
        PlaybackService active = PlaybackService.instance;
        if (PlaybackService.RETURN_FULLSCREEN.equals(getIntent().getAction()) && active != null) {
            currentUrl = active.currentUrl();
            player.setVisibility(View.VISIBLE);
            home.setVisibility(View.GONE);
            video.setVisibility(View.VISIBLE);
            setPlayerFullscreen(true);
            getIntent().setAction(null);
        }
        if (active != null && !waitingForOverlayFrame && !currentUrl.isEmpty()
                && player != null && player.getVisibility() == View.VISIBLE) {
            active.prepareFullscreenHandoff();
            resumePositionMs = active.position();
            restoreOnResume = active.playing();
            waitingForFullscreenFrame = active.playing();
            if (!waitingForFullscreenFrame) {
                stopService(new Intent(this, PlaybackService.class));
                backgroundHandoff = false;
            }
        }
        if (!currentUrl.isEmpty() && player != null
                && player.getVisibility() == View.VISIBLE
                && (restoreOnResume || active != null)) {
            if (active == null && !waitingForFullscreenFrame
                    && currentUrl.equals(activeVideoUrl)
                    && fullscreenMedia != null && currentStreamReady) {
                boolean resumePlaying = restoreOnResume;
                restoreOnResume = false;
                setPlayerFullscreen(true);
                if (resumePlaying && !isVideoPlayingSafe() && requestAudioFocus()) {
                    safeStart(video);
                    updatePlayIcon(true);
                    updateMediaSessionState(PlaybackState.STATE_PLAYING);
                }
                return;
            }
            boolean resumePlaying = restoreOnResume;
            restoreOnResume = false;
            final int token = ++handoffGeneration;

            fullscreenMedia = null;
            video.stopPlayback();
            activeVideoUrl = currentUrl;
            startWhenPrepared = resumePlaying;
            pendingResumeSeekMs = resumePositionMs;
            restoringFromHandoff = waitingForFullscreenFrame;
            video.setVideoURI(Uri.parse(currentUrl));

            if (waitingForFullscreenFrame) {
                cancelFullscreenTimers();
                fullscreenTimeoutTask = () -> {
                    if (waitingForFullscreenFrame && token == handoffGeneration && !shuttingDown) {
                        waitingForFullscreenFrame = false;
                        restoringFromHandoff = false;
                        backgroundHandoff = false;
                        PlaybackService fallback = PlaybackService.instance;
                        if (fallback != null) {
                            fallback.restoreAfterFailedHandoff();
                        }
                        onStatusMessage("全屏视频加载较慢，可切回悬浮窗继续播放");
                    }
                };
                ui.postDelayed(fullscreenTimeoutTask, HANDOFF_TIMEOUT_MS);
            }
            setPlayerFullscreen(true);
        }
    }

    private void finishFullscreenHandoff() {
        if (!waitingForFullscreenFrame || shuttingDown) {
            return;
        }
        waitingForFullscreenFrame = false;
        restoringFromHandoff = false;
        backgroundHandoff = false;
        cancelFullscreenTimers();
        stopService(new Intent(this, PlaybackService.class));
        requestAudioFocus();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        instance = this;
        if (PlaybackService.RETURN_FULLSCREEN.equals(intent.getAction())) {
            ui.post(this::restoreFullscreenPlayback);
        }
    }

    @Override
    public void onBackPressed() {
        if (player != null && player.getVisibility() == View.VISIBLE) {
            showControls();
        } else {
            super.onBackPressed();
        }
    }

    private void quit() {
        shuttingDown = true;
        cancelRemoteStop();
        ui.removeCallbacksAndMessages(null);
        stopService(new Intent(this, PlaybackService.class));
        if (server != null) {
            server.close();
        }
        cancelPendingVideo();
        video.stopPlayback();
        audioFocus.abandon();
        releaseMediaSession();
        finishAndRemoveTask();
    }

    @Override
    protected void onDestroy() {
        shuttingDown = true;
        cancelRemoteStop();
        ui.removeCallbacksAndMessages(null);
        if (instance == this) {
            instance = null;
        }
        if (server != null) {
            server.close();
        }
        cancelPendingVideo();
        if (video != null) {
            video.stopPlayback();
        }
        if (audioFocus != null) {
            audioFocus.abandon();
        }
        releaseMediaSession();
        currentUrl = "";
        super.onDestroy();
    }

    private void releaseMediaSession() {
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
    }

    private boolean isVideoPlayingSafe() {
        if (video == null) {
            return false;
        }
        try {
            return video.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private static int safeCurrentPosition(VideoView target) {
        if (target == null) {
            return 0;
        }
        try {
            return Math.max(0, target.getCurrentPosition());
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    private static void safeStart(VideoView target) {
        if (target == null) {
            return;
        }
        try {
            target.start();
        } catch (IllegalStateException e) {
            Log.w(AppLog.TAG, "VideoView start failed", e);
        }
    }
}
