package com.nworldtv.nativeapp;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Keeps one media player alive when the activity's VideoView surface is destroyed. */
public final class PlaybackService extends Service {
    static final String PLAY = "com.nworldtv.nativeapp.PLAY";
    static final String RETURN_FULLSCREEN = "com.nworldtv.nativeapp.RETURN_FULLSCREEN";
    static volatile PlaybackService instance;
    private static final String CHANNEL = "nworld_playback";
    private MediaPlayer media;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private WindowManager windows;
    private FrameLayout overlay;
    private WindowManager.LayoutParams params;
    private TextureView texture;
    private Surface surface;
    private String url;
    private boolean shouldPlay;
    private int target;
    private boolean prepared;
    private TextView toggle;
    private LinearLayout buttons;
    private LinearLayout bottom;
    private SeekBar progress;
    private TextView speedButton;
    private int knownLength;
    private final float[] speeds = {1f, 1.25f, 1.5f, 2f};
    private int speedIndex;
    private boolean seeking;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (overlay != null && bottom != null && bottom.getVisibility() == View.VISIBLE && progress != null && !seeking) {
                int length = duration();
                if (length > 0) knownLength = length;
                else length = knownLength;
                progress.setEnabled(length > 0);
                progress.setProgress(length > 0 ? (int)Math.min(1000, 1000L * position() / length) : 0);
            }
            if (overlay != null) ui.postDelayed(this, 1000);
        }
    };
    private int videoWidth, videoHeight;
    private boolean overlaySizeSet;
    private boolean firstFrameShown;
    private boolean handingOffToFullscreen;
    void restoreAfterFailedHandoff() {
        handingOffToFullscreen = false;
        if (overlay != null) overlay.setAlpha(1f);
        if (overlay != null && params != null) {
            params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            windows.updateViewLayout(overlay, params);
        }
    }
    private int dp(float value) { return (int)(getResources().getDisplayMetrics().density * value + .5f); }

    @Override public void onCreate() {
        super.onCreate(); instance = this;
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "影世界后台播放", NotificationManager.IMPORTANCE_LOW);
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        windows = (WindowManager)getSystemService(WINDOW_SERVICE);
    }
    private Notification notification() {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.app_icon)
            .setContentTitle("影世界正在播放").setContentText("点击返回全屏播放")
            .setContentIntent(pending).setOngoing(true).build();
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || !PLAY.equals(intent.getAction())) return START_NOT_STICKY;
        startForeground(301, notification());
        String incoming = intent.getStringExtra("url");
        if (incoming == null || incoming.isEmpty()) { stopSelf(); return START_NOT_STICKY; }
        target = intent.getIntExtra("position", 0);
        shouldPlay = intent.getBooleanExtra("playing", true);
        if (intent.getBooleanExtra("floating", false) && Settings.canDrawOverlays(this)) showOverlay();
        if (!incoming.equals(url) || media == null) open(incoming);
        else if (prepared) { media.seekTo(target); if (shouldPlay) resume(); else pause(); }
        return START_NOT_STICKY;
    }
    private void open(String incoming) {
        releasePlayer(); url = incoming; prepared = false; knownLength = 0;
        firstFrameShown = false;
        try {
            media = new MediaPlayer();
            media.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            if (surface != null) media.setSurface(surface);
            media.setOnPreparedListener(mp -> {
                prepared = true;
                videoWidth = mp.getVideoWidth(); videoHeight = mp.getVideoHeight();
                updateOverlayAspect();
                fitTexture();
                knownLength = duration();
                if (target > 0) mp.seekTo(target);
                if (shouldPlay) resume();
                if (shouldPlay && speedIndex != 0) setSpeed(speeds[speedIndex]);
            });
            media.setOnVideoSizeChangedListener((mp, w, h) -> {
                videoWidth = w; videoHeight = h; updateOverlayAspect(); fitTexture();
            });
            media.setOnInfoListener((mp, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && !firstFrameShown) {
                    firstFrameShown = true;
                    if (overlay != null) overlay.setAlpha(1f);
                    MainActivity app = MainActivity.instance;
                    if (app != null) app.onOverlayFrameReady();
                }
                return false;
            });
            media.setOnCompletionListener(mp -> {
                shouldPlay = false; abandonFocus(); updateToggle();
                MainActivity app = MainActivity.instance;
                if (app != null && app.nextFromOverlay()) return;
                stopSelf();
            });
            media.setOnErrorListener((mp, what, extra) -> { shouldPlay = false; abandonFocus(); updateToggle(); MainActivity app = MainActivity.instance; if (app != null) app.onOverlayFailure(); return true; });
            media.setDataSource(this, Uri.parse(incoming)); media.prepareAsync();
        } catch (Exception e) { MainActivity app = MainActivity.instance; if (app != null) app.onOverlayFailure(); stopSelf(); }
    }
    private void resume() {
        if (!prepared || media == null) return;
        if (media.isPlaying()) { shouldPlay = true; updateToggle(); return; }
        if (focus == null) focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setOnAudioFocusChangeListener(change -> { if (change == AudioManager.AUDIOFOCUS_LOSS && !handingOffToFullscreen) pause(); }).build();
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            shouldPlay = true; media.start();
            if (speedIndex != 0) setSpeed(speeds[speedIndex]);
            updateToggle();
        }
    }
    private void pause() {
        shouldPlay = false; if (media != null && prepared && media.isPlaying()) media.pause();
        abandonFocus(); updateToggle();
    }
    private void abandonFocus() { if (focus != null) { audio.abandonAudioFocusRequest(focus); focus = null; } }
    int position() { try { return media == null || !prepared ? 0 : Math.max(0, media.getCurrentPosition()); } catch (Exception e) { return 0; } }
    int duration() { try { return media == null || !prepared ? 0 : Math.max(0, media.getDuration()); } catch (Exception e) { return 0; } }
    void seekTo(int position) { if (media != null && prepared) media.seekTo(position); else target = position; }
    boolean playing() { return shouldPlay; }
    void prepareFullscreenHandoff() { handingOffToFullscreen = true; }
    String currentUrl() { return url == null ? "" : url; }
    void pauseFromController() { pause(); }
    private void setSpeed(float speed) {
        if (!prepared || media == null || !shouldPlay) return;
        try { media.setPlaybackParams(media.getPlaybackParams().setSpeed(speed)); }
        catch (Exception e) { Toast.makeText(this, "该视频不支持倍速", Toast.LENGTH_SHORT).show(); }
    }
    private void showOverlay() {
        if (overlay != null) return;
        overlaySizeSet = false;
        params = null;
        overlay = new FrameLayout(this); overlay.setBackgroundColor(Color.BLACK);
        overlay.setAlpha(0f);
        texture = new TextureView(this);
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                surface = new Surface(st); if (media != null) media.setSurface(surface); fitTexture();
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { fitTexture(); }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                if (media != null) try { media.setSurface(null); } catch (IllegalStateException ignored) { }
                if (surface != null) surface.release(); surface = null; return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
        overlay.addView(texture, new FrameLayout.LayoutParams(-1, -1));
        bottom = new LinearLayout(this); bottom.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, dp(85), Gravity.BOTTOM);
        overlay.addView(bottom, bp);
        progress = new SeekBar(this); progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffcbd7ff));
        progress.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        bottom.addView(progress, new LinearLayout.LayoutParams(-1, dp(30)));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar b) { seeking = true; }
            @Override public void onProgressChanged(SeekBar b, int value, boolean fromUser) { }
            @Override public void onStopTrackingTouch(SeekBar b) {
                int length = duration(); if (length <= 0) length = knownLength;
                if (length > 0) seekTo((int)(length * (long)b.getProgress() / 1000));
                seeking = false;
            }
        });
        buttons = new LinearLayout(this); buttons.setGravity(Gravity.CENTER);
        texture.setOnTouchListener(longPressListener());
        bottom.addView(buttons, new LinearLayout.LayoutParams(-1, dp(55)));
        control(buttons, "⏮", () -> { MainActivity app = MainActivity.instance; if (app != null) app.previousFromOverlay(); });
        toggle = control(buttons, "Ⅱ", () -> { if (playing()) pause(); else resume(); });
        toggle.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        control(buttons, "⏭", () -> { MainActivity app = MainActivity.instance; if (app != null) app.nextFromOverlay(); });
        speedButton = control(buttons, "1×", () -> {
            speedIndex = (speedIndex + 1) % speeds.length;
            speedButton.setText(speeds[speedIndex] + "×"); setSpeed(speeds[speedIndex]);
        });
        speedButton.setTextSize(21);
        control(buttons, "⛶", () -> {
            prepareFullscreenHandoff();
            if (overlay != null) overlay.setAlpha(0f);
            if (overlay != null && params != null) {
                params.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                windows.updateViewLayout(overlay, params);
            }
            Intent open = new Intent(this, MainActivity.class).setAction(RETURN_FULLSCREEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(open);
        });
        control(buttons, "×", () -> {
            MainActivity app = MainActivity.instance;
            if (app != null) app.closeFromOverlay();
            stopSelf();
        });
        params = new WindowManager.LayoutParams(dp(520), dp(340), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT; params.x = dp(60); params.y = dp(90);
        try { windows.addView(overlay, params); updateOverlayAspect(); ui.post(tick); } catch (Exception e) { overlay = null; params = null; }
    }
    private TextView label(String text, int size) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(Color.WHITE); v.setGravity(Gravity.CENTER); return v;
    }
    private TextView control(LinearLayout row, String text, Runnable run) {
        TextView b = label(text, 19);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); p.setMargins(dp(2), 0, dp(2), 0);
        row.addView(b, p); b.setOnClickListener(v -> run.run()); return b;
    }
    private void updateToggle() { if (toggle != null) toggle.setText(shouldPlay ? "Ⅱ" : "▶"); }
    private void updateOverlayAspect() {
        if (overlay == null || params == null || videoWidth <= 0 || videoHeight <= 0) return;
        if (!overlaySizeSet) {
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            float scale = Math.min((float)dp(520) / videoWidth, (float)dp(340) / videoHeight);
            scale = Math.min(scale, Math.min(screenWidth * .8f / videoWidth, screenHeight * .75f / videoHeight));
            params.width = Math.max(dp(160), Math.round(videoWidth * scale));
            params.height = Math.max(dp(100), Math.round(videoHeight * scale));
            overlaySizeSet = true;
        } else params.height = Math.max(dp(100), Math.round((float)params.width * videoHeight / videoWidth));
        windows.updateViewLayout(overlay, params);
    }
    private void fitTexture() {
        if (texture == null || media == null || !prepared) return;
        int w = texture.getWidth(), h = texture.getHeight(), vw = media.getVideoWidth(), vh = media.getVideoHeight();
        if (w == 0 || h == 0 || vw == 0 || vh == 0) return;
        float scale = Math.min((float)w / vw, (float)h / vh);
        Matrix transform = new Matrix();
        transform.setScale(vw * scale / w, vh * scale / h, w / 2f, h / 2f);
        texture.setTransform(transform);
    }
    private View.OnTouchListener longPressListener() {
        return new View.OnTouchListener() {
            float lastX, lastY, downX, downY;
            long downAt;
            boolean dragging, resizing;
            @Override public boolean onTouch(View v, android.view.MotionEvent event) {
                if (params == null || overlay == null) return true;
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    downAt = android.os.SystemClock.uptimeMillis();
                    lastX = downX = event.getRawX(); lastY = downY = event.getRawY();
                    resizing = event.getX() >= texture.getWidth() - dp(72) && event.getY() >= texture.getHeight() - dp(72);
                    dragging = false; return true;
                }
                if (event.getAction() == android.view.MotionEvent.ACTION_MOVE) {
                    if (!dragging) {
                        if (android.os.SystemClock.uptimeMillis() - downAt < 420) return true;
                        dragging = true; lastX = event.getRawX(); lastY = event.getRawY();
                    }
                    int dx = (int)(event.getRawX() - lastX), dy = (int)(event.getRawY() - lastY);
                    if (resizing) {
                        params.width = Math.max(dp(160), params.width + dx);
                        params.height = videoWidth > 0 ? Math.max(dp(100), Math.round((float)params.width * videoHeight / videoWidth)) : Math.max(dp(100), params.height + dy);
                    }
                    else { params.x += dx; params.y += dy; }
                    lastX = event.getRawX(); lastY = event.getRawY();
                    windows.updateViewLayout(overlay, params); return true;
                }
                if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                    if (!dragging && android.os.SystemClock.uptimeMillis() - downAt < 420)
                        bottom.setVisibility(bottom.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    return true;
                }
                return true;
            }
        };
    }
    private void releasePlayer() {
        if (media != null) { media.setOnCompletionListener(null); media.setOnErrorListener(null); media.reset(); media.release(); media = null; }
        abandonFocus(); prepared = false;
    }
    @Override public void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        releasePlayer(); if (surface != null) { surface.release(); surface = null; }
        if (overlay != null) { windows.removeView(overlay); overlay = null; }
        instance = null; super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
