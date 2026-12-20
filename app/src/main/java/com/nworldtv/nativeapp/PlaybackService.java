package com.nworldtv.nativeapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.nworldtv.nativeapp.ui.UiStyle;

/** Keeps one media player alive when the activity's VideoView surface is destroyed. */
public final class PlaybackService extends Service {
    static final String PLAY = "com.nworldtv.nativeapp.PLAY";
    static final String RETURN_FULLSCREEN = "com.nworldtv.nativeapp.RETURN_FULLSCREEN";
    static volatile PlaybackService instance;

    private static final String CHANNEL_ID = "nworld_playback";
    private static final int NOTIFICATION_ID = 301;
    private static final long PROGRESS_POLL_MS = 1000L;
    private static final long LONG_PRESS_MS = 420L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private AudioFocusHelper audioFocus;
    private WindowManager windowManager;

    private MediaPlayer media;
    private int mediaGeneration;
    private String currentUrl;
    private boolean shouldPlay;
    private int targetPositionMs;
    private boolean prepared;
    private int knownLengthMs;
    private int speedIndex;
    private boolean seeking;

    private FrameLayout overlay;
    private boolean overlayAttached;
    private WindowManager.LayoutParams overlayParams;
    private TextureView texture;
    private Surface surface;
    private TextView toggleButton;
    private LinearLayout controlBar;
    private SeekBar progressBar;
    private TextView speedButton;

    private int videoWidth;
    private int videoHeight;
    private boolean overlaySizeSet;
    private boolean firstFrameShown;
    private boolean handingOffToFullscreen;

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (overlay != null && controlBar != null
                    && controlBar.getVisibility() == View.VISIBLE
                    && progressBar != null && !seeking) {
                int length = duration();
                if (length > 0) {
                    knownLengthMs = length;
                } else {
                    length = knownLengthMs;
                }
                progressBar.setEnabled(length > 0);
                progressBar.setProgress(length > 0 ? (int) Math.min(1000L, 1000L * position() / length) : 0);
            }
            if (overlay != null) {
                ui.postDelayed(this, PROGRESS_POLL_MS);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        audioFocus = new AudioFocusHelper(this);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "影世界后台播放", NotificationManager.IMPORTANCE_LOW);
        NotificationManager notifications = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (notifications != null) {
            notifications.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.app_icon)
                .setContentTitle("影世界正在播放")
                .setContentText("点击返回全屏播放")
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !PLAY.equals(intent.getAction())) {
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, buildNotification());
        String incoming = intent.getStringExtra("url");
        if (incoming == null || incoming.isEmpty()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        targetPositionMs = Math.max(0, intent.getIntExtra("position", 0));
        shouldPlay = intent.getBooleanExtra("playing", true);
        if (intent.getBooleanExtra("floating", false) && Settings.canDrawOverlays(this)) {
            showOverlay();
        }
        if (!incoming.equals(currentUrl) || media == null) {
            openStream(incoming);
        } else if (prepared) {
            if (targetPositionMs > 0) {
                media.seekTo(targetPositionMs);
            }
            if (shouldPlay) {
                resume();
            } else {
                pause();
            }
        }
        return START_NOT_STICKY;
    }

    private void openStream(String incomingUrl) {
        releasePlayer();
        currentUrl = incomingUrl;
        prepared = false;
        knownLengthMs = 0;
        firstFrameShown = false;

        final int generation = ++mediaGeneration;
        try {
            MediaPlayer player = new MediaPlayer();
            media = player;
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            if (surface != null) {
                player.setSurface(surface);
            }
            player.setOnPreparedListener(mp -> {
                if (generation != mediaGeneration || media != mp) {
                    return;
                }
                prepared = true;
                videoWidth = mp.getVideoWidth();
                videoHeight = mp.getVideoHeight();
                updateOverlayAspect();
                fitTexture();
                knownLengthMs = duration();
                if (targetPositionMs > 0) {
                    mp.seekTo(targetPositionMs);
                }
                if (shouldPlay) {
                    resume();
                }
                if (shouldPlay && speedIndex != 0) {
                    applySpeedOrRollback(mp, speedIndex);
                }
            });
            player.setOnVideoSizeChangedListener((mp, width, height) -> {
                if (generation != mediaGeneration || media != mp) {
                    return;
                }
                videoWidth = width;
                videoHeight = height;
                updateOverlayAspect();
                fitTexture();
            });
            player.setOnInfoListener((mp, what, extra) -> {
                if (generation != mediaGeneration || media != mp) {
                    return false;
                }
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && !firstFrameShown) {
                    firstFrameShown = true;
                    if (overlay != null) {
                        overlay.setAlpha(1f);
                    }
                    MainActivity app = activeActivity();
                    if (app != null) {
                        app.onOverlayFrameReady();
                    }
                }
                return false;
            });
            player.setOnCompletionListener(mp -> {
                if (generation != mediaGeneration || media != mp) {
                    return;
                }
                shouldPlay = false;
                audioFocus.abandon();
                updateToggleIcon();
                MainActivity app = activeActivity();
                if (app != null && app.nextFromOverlay()) {
                    return;
                }
                stopSelf();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                if (generation != mediaGeneration || media != mp) {
                    return true;
                }
                Log.w(AppLog.TAG, "overlay playback error=" + what + "/" + extra);
                shouldPlay = false;
                audioFocus.abandon();
                updateToggleIcon();
                MainActivity app = activeActivity();
                if (app != null) {
                    app.onOverlayFailure();
                }
                return true;
            });
            player.setDataSource(this, Uri.parse(incomingUrl));
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(AppLog.TAG, "overlay openStream failed", e);
            MainActivity app = activeActivity();
            if (app != null) {
                app.onOverlayFailure();
            }
            stopSelf();
        }
    }

    private void resume() {
        if (!prepared || media == null) {
            return;
        }
        try {
            if (media.isPlaying()) {
                shouldPlay = true;
                updateToggleIcon();
                return;
            }
        } catch (IllegalStateException ignored) {
            return;
        }
        if (audioFocus.request(() -> {
            if (!handingOffToFullscreen) {
                pause();
            }
        })) {
            shouldPlay = true;
            try {
                media.start();
                if (speedIndex != 0) {
                    applySpeedOrRollback(media, speedIndex);
                }
            } catch (IllegalStateException e) {
                Log.w(AppLog.TAG, "overlay resume failed", e);
                shouldPlay = false;
            }
            updateToggleIcon();
        }
    }

    private void pause() {
        shouldPlay = false;
        if (media != null && prepared) {
            try {
                if (media.isPlaying()) {
                    media.pause();
                }
            } catch (IllegalStateException ignored) {
            }
        }
        audioFocus.abandon();
        updateToggleIcon();
    }

    private void applySpeedOrRollback(MediaPlayer mp, int targetIndex) {
        int previousIndex = speedIndex;
        speedIndex = targetIndex;
        if (!PlaybackSpeeds.apply(mp, targetIndex)) {
            speedIndex = previousIndex;
            if (speedButton != null) {
                speedButton.setText(PlaybackSpeeds.formatLabel(speedIndex));
            }
            Toast.makeText(this, "该视频不支持倍速", Toast.LENGTH_SHORT).show();
            return;
        }
        if (speedButton != null) {
            speedButton.setText(PlaybackSpeeds.formatLabel(speedIndex));
        }
    }

    int position() {
        try {
            return media == null || !prepared ? 0 : Math.max(0, media.getCurrentPosition());
        } catch (Exception e) {
            return 0;
        }
    }

    int duration() {
        try {
            return media == null || !prepared ? 0 : Math.max(0, media.getDuration());
        } catch (Exception e) {
            return 0;
        }
    }

    void seekTo(int positionMs) {
        if (media != null && prepared) {
            try {
                media.seekTo(Math.max(0, positionMs));
            } catch (IllegalStateException ignored) {
            }
        } else {
            targetPositionMs = Math.max(0, positionMs);
        }
    }

    boolean playing() {
        return shouldPlay;
    }

    void prepareFullscreenHandoff() {
        handingOffToFullscreen = true;
    }

    void restoreAfterFailedHandoff() {
        handingOffToFullscreen = false;
        if (overlay != null) {
            overlay.setAlpha(1f);
        }
        if (overlayParams != null) {
            overlayParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            safeUpdateOverlayLayout();
        }
    }

    String currentUrl() {
        return currentUrl == null ? "" : currentUrl;
    }

    void pauseFromController() {
        pause();
    }

    private void showOverlay() {
        if (overlay != null || windowManager == null) {
            return;
        }
        overlaySizeSet = false;
        overlayParams = null;

        overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.BLACK);
        overlay.setAlpha(0f);

        texture = new TextureView(this);
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
                surface = new Surface(st);
                if (media != null) {
                    try {
                        media.setSurface(surface);
                    } catch (IllegalStateException ignored) {
                    }
                }
                fitTexture();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
                fitTexture();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                if (media != null) {
                    try {
                        media.setSurface(null);
                    } catch (IllegalStateException ignored) {
                    }
                }
                if (surface != null) {
                    surface.release();
                    surface = null;
                }
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
            }
        });
        overlay.addView(texture, new FrameLayout.LayoutParams(-1, -1));
        texture.setOnTouchListener(new OverlayTouchHandler());

        controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.VERTICAL);
        controlBar.setPadding(0, UiStyle.dp(this, 10), 0, UiStyle.dp(this, 2));
        controlBar.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xbb060a14, 0xd9060a14}
        ));
        overlay.addView(controlBar, new FrameLayout.LayoutParams(-1, UiStyle.dp(this, 96), Gravity.BOTTOM));

        progressBar = new SeekBar(this);
        progressBar.setMax(1000);
        progressBar.setProgressTintList(ColorStateList.valueOf(UiStyle.COLOR_ACCENT));
        progressBar.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x55a5b4d4));
        controlBar.addView(progressBar, new LinearLayout.LayoutParams(-1, UiStyle.dp(this, 30)));
        progressBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seeking = true;
            }

            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                int length = duration();
                if (length <= 0) {
                    length = knownLengthMs;
                }
                if (length > 0) {
                    seekTo((int) (length * (long) bar.getProgress() / 1000L));
                }
                seeking = false;
            }
        });

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        controlBar.addView(buttons, new LinearLayout.LayoutParams(-1, UiStyle.dp(this, 55)));

        addControlButton(buttons, "⏮", () -> {
            MainActivity app = activeActivity();
            if (app != null) {
                app.previousFromOverlay();
            }
        });
        toggleButton = addControlButton(buttons, "Ⅱ", () -> {
            if (playing()) {
                pause();
            } else {
                resume();
            }
        });
        toggleButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addControlButton(buttons, "⏭", () -> {
            MainActivity app = activeActivity();
            if (app != null) {
                app.nextFromOverlay();
            }
        });
        speedButton = addControlButton(buttons, PlaybackSpeeds.formatLabel(speedIndex), () -> {
            int nextIndex = PlaybackSpeeds.nextIndex(speedIndex);
            if (prepared && media != null && shouldPlay) {
                applySpeedOrRollback(media, nextIndex);
            } else {
                speedIndex = nextIndex;
                speedButton.setText(PlaybackSpeeds.formatLabel(speedIndex));
            }
        });
        speedButton.setTextSize(21);
        addControlButton(buttons, "⛶", this::requestReturnToFullscreen);
        addControlButton(buttons, "×", () -> {
            MainActivity app = activeActivity();
            if (app != null) {
                app.closeFromOverlay();
            }
            stopSelf();
        });

        overlayParams = new WindowManager.LayoutParams(
                UiStyle.dp(this, 520),
                UiStyle.dp(this, 340),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        overlayParams.gravity = Gravity.TOP | Gravity.LEFT;
        overlayParams.x = UiStyle.dp(this, 60);
        overlayParams.y = UiStyle.dp(this, 90);

        try {
            windowManager.addView(overlay, overlayParams);
            overlayAttached = true;
            updateOverlayAspect();
            ui.post(progressTick);
        } catch (Exception e) {
            Log.w(AppLog.TAG, "Failed to attach overlay window", e);
            overlay = null;
            overlayParams = null;
            overlayAttached = false;
        }
    }

    private void requestReturnToFullscreen() {
        prepareFullscreenHandoff();
        if (overlay != null) {
            overlay.setAlpha(0f);
        }
        if (overlayParams != null) {
            overlayParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            safeUpdateOverlayLayout();
        }
        Intent open = new Intent(this, MainActivity.class)
                .setAction(RETURN_FULLSCREEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(open);
    }

    private TextView addControlButton(LinearLayout row, String label, Runnable onClick) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(19);
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        int margin = UiStyle.dp(this, 2);
        params.setMargins(margin, 0, margin, 0);
        row.addView(view, params);
        view.setOnClickListener(v -> onClick.run());
        return view;
    }

    private void updateToggleIcon() {
        if (toggleButton != null) {
            toggleButton.setText(shouldPlay ? "Ⅱ" : "▶");
        }
    }

    private void updateOverlayAspect() {
        if (!overlayAttached || overlay == null || overlayParams == null || videoWidth <= 0 || videoHeight <= 0) {
            return;
        }
        if (!overlaySizeSet) {
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            float scale = Math.min(
                    (float) UiStyle.dp(this, 520) / videoWidth,
                    (float) UiStyle.dp(this, 340) / videoHeight
            );
            scale = Math.min(scale, Math.min(screenWidth * 0.8f / videoWidth, screenHeight * 0.75f / videoHeight));
            overlayParams.width = Math.max(UiStyle.dp(this, 160), Math.round(videoWidth * scale));
            overlayParams.height = Math.max(UiStyle.dp(this, 100), Math.round(videoHeight * scale));
            overlaySizeSet = true;
        } else {
            overlayParams.height = Math.max(
                    UiStyle.dp(this, 100),
                    Math.round((float) overlayParams.width * videoHeight / videoWidth)
            );
        }
        safeUpdateOverlayLayout();
    }

    private void fitTexture() {
        if (texture == null || media == null || !prepared) {
            return;
        }
        int width = texture.getWidth();
        int height = texture.getHeight();
        int vw = videoWidth;
        int vh = videoHeight;
        if (width <= 0 || height <= 0 || vw <= 0 || vh <= 0) {
            return;
        }
        float scale = Math.min((float) width / vw, (float) height / vh);
        Matrix transform = new Matrix();
        transform.setScale(vw * scale / width, vh * scale / height, width / 2f, height / 2f);
        texture.setTransform(transform);
    }

    private void safeUpdateOverlayLayout() {
        if (!overlayAttached || overlay == null || overlayParams == null || windowManager == null) {
            return;
        }
        try {
            windowManager.updateViewLayout(overlay, overlayParams);
        } catch (IllegalArgumentException | WindowManager.BadTokenException e) {
            Log.w(AppLog.TAG, "updateViewLayout failed", e);
        }
    }

    private void safeRemoveOverlay() {
        if (overlay != null && overlayAttached && windowManager != null) {
            try {
                windowManager.removeView(overlay);
            } catch (IllegalArgumentException e) {
                Log.w(AppLog.TAG, "removeView failed", e);
            }
        }
        overlay = null;
        overlayAttached = false;
        overlayParams = null;
    }

    private static MainActivity activeActivity() {
        MainActivity app = MainActivity.instance;
        if (app == null || app.isFinishing() || app.isDestroyed()) {
            return null;
        }
        return app;
    }

    private final class OverlayTouchHandler implements View.OnTouchListener {
        private float lastX;
        private float lastY;
        private long downAt;
        private boolean dragging;
        private boolean resizing;

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            if (overlayParams == null || overlay == null || texture == null) {
                return true;
            }
            int action = event.getAction();
            if (action == MotionEvent.ACTION_DOWN) {
                downAt = SystemClock.uptimeMillis();
                lastX = event.getRawX();
                lastY = event.getRawY();
                int corner = UiStyle.dp(PlaybackService.this, 72);
                int width = texture.getWidth();
                int height = texture.getHeight();
                resizing = width > 0 && height > 0
                        && event.getX() >= width - corner
                        && event.getY() >= height - corner;
                dragging = false;
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (!dragging) {
                    if (SystemClock.uptimeMillis() - downAt < LONG_PRESS_MS) {
                        return true;
                    }
                    dragging = true;
                    lastX = event.getRawX();
                    lastY = event.getRawY();
                }
                int dx = (int) (event.getRawX() - lastX);
                int dy = (int) (event.getRawY() - lastY);
                if (resizing) {
                    overlayParams.width = Math.max(UiStyle.dp(PlaybackService.this, 160), overlayParams.width + dx);
                    overlayParams.height = videoWidth > 0
                            ? Math.max(UiStyle.dp(PlaybackService.this, 100),
                            Math.round((float) overlayParams.width * videoHeight / videoWidth))
                            : Math.max(UiStyle.dp(PlaybackService.this, 100), overlayParams.height + dy);
                } else {
                    overlayParams.x += dx;
                    overlayParams.y += dy;
                }
                lastX = event.getRawX();
                lastY = event.getRawY();
                safeUpdateOverlayLayout();
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                if (!dragging && SystemClock.uptimeMillis() - downAt < LONG_PRESS_MS && controlBar != null) {
                    controlBar.setVisibility(controlBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                }
                return true;
            }
            return true;
        }
    }

    private void releasePlayer() {
        mediaGeneration++;
        MediaPlayer old = media;
        media = null;
        if (old != null) {
            try {
                old.setOnPreparedListener(null);
                old.setOnVideoSizeChangedListener(null);
                old.setOnInfoListener(null);
                old.setOnCompletionListener(null);
                old.setOnErrorListener(null);
                old.reset();
            } catch (Exception ignored) {
            } finally {
                old.release();
            }
        }
        if (audioFocus != null) {
            audioFocus.abandon();
        }
        prepared = false;
    }

    @Override
    public void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        releasePlayer();
        if (surface != null) {
            surface.release();
            surface = null;
        }
        safeRemoveOverlay();
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
