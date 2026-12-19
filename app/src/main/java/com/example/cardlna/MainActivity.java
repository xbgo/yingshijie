package com.nworldtv.nativeapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.os.Process;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.util.HashMap;
import java.util.Map;

public class MainActivity extends Activity {
    static volatile MainActivity instance;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final int bg = 0xff0b1021, accent = 0xff806dff;
    private FrameLayout root, home, player, controls;
    private VideoView video;
    private VideoView pendingVideo;
    private int streamGeneration;
    private DlnaServer server;
    private SettingsStore prefs;
    private volatile String currentUrl = "";
    private AudioManager audio;
    private AudioFocusRequest focusRequest;
    private boolean hasFocus;
    private MediaSession session;
    private TextView info;
    private TextView playButton;
    private SeekBar progress;
    private TextView elapsed, total;
    private boolean seeking;
    private int knownDuration;
    private int knownPosition;
    private volatile int reportedDuration;
    private volatile int reportedPosition;
    private volatile boolean awaitingStream;
    private volatile boolean currentStreamReady;
    private volatile int preparedPendingDuration;
    private boolean startWhenPrepared;
    private boolean restoreOnResume;
    private int resumePosition;
    private boolean transferring;
    private boolean waitingForOverlayFrame;
    private boolean waitingForFullscreenFrame;
    private boolean appVisible;
    private boolean backgroundHandoff;
    private MediaPlayer fullscreenMedia;
    private final float[] speeds = {1f, 1.25f, 1.5f, 2f};
    private int speedIndex;
    private TextView speedButton;
    private int volume = 50;
    private boolean shuttingDown;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        instance = this;
        prefs = new SettingsStore(this);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
        buildUi(); createMediaSession();
        setPlayerFullscreen(false);
        server = new DlnaServer(this); server.start();
    }
    private int dp(float value) { return (int) (getResources().getDisplayMetrics().density * value + .5f); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private GradientDrawable gradient(int first, int second, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{first, second});
        d.setCornerRadius(dp(radius)); return d;
    }
    private GradientDrawable glass(int first, int second, int radius) {
        GradientDrawable d = gradient(first, second, radius);
        d.setStroke(dp(1), 0x66dceaff);
        return d;
    }
    /** Static soft light, drawn only behind the home page; no video capture or per-frame blur. */
    private final class GlassBackdrop extends View {
        private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
        GlassBackdrop() { super(MainActivity.this); }
        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            canvas.drawColor(0xff0a1429);
            glow(canvas, w * .18f, h * .12f, Math.max(w, h) * .70f, 0x88446ee8);
            glow(canvas, w * .86f, h * .38f, Math.max(w, h) * .54f, 0x8066d9d3);
            glow(canvas, w * .42f, h * .92f, Math.max(w, h) * .62f, 0x776e61bd);
        }
        private void glow(Canvas canvas, float x, float y, float radius, int color) {
            light.setShader(new RadialGradient(x, y, radius,
                new int[]{color, color & 0x00ffffff}, null, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, radius, light);
            light.setShader(null);
        }
    }
    private TextView text(String label, int size, int color) {
        TextView view = new TextView(this); view.setText(label); view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size * carTextScale());
        view.setTextColor(color); view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL)); return view;
    }
    private float carTextScale() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        return metrics.widthPixels >= 1700 && metrics.densityDpi <= 180 ? 1.32f : 1f;
    }
    private Button button(String label, Runnable click) {
        Button b = new Button(this); b.setText(label); b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * carTextScale()); b.setAllCaps(false);
        b.setMinHeight(dp(48)); b.setMinimumWidth(dp(76)); b.setPadding(dp(15), 0, dp(15), 0);
        b.setBackground(gradient(0xff444b72, 0xff2b3355, 18));
        b.setOnClickListener(v -> click.run()); return b;
    }
    private void buildUi() {
        root = new FrameLayout(this); root.setBackgroundColor(bg); setContentView(root);
        home = new FrameLayout(this); root.addView(home, new FrameLayout.LayoutParams(-1, -1));
        home.addView(new GlassBackdrop(), new FrameLayout.LayoutParams(-1, -1));
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        home.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout column = new LinearLayout(this); column.setOrientation(LinearLayout.VERTICAL);
        int side = getResources().getConfiguration().screenWidthDp >= 750 ? 90 : 24;
        column.setPadding(dp(side), dp(85), dp(side), dp(36)); scroll.addView(column);
        int available = getResources().getConfiguration().screenWidthDp;
        boolean compact = available < 600;
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this); icon.setImageResource(R.drawable.app_icon);
        header.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView title = text("影世界", compact ? 23 : 28, Color.WHITE);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1); titleParams.leftMargin = dp(9);
        header.addView(title, titleParams);
        LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(button("设置", this::showSettings));
        Button quitButton = button("退出应用", this::quit);
        LinearLayout.LayoutParams quitParams = new LinearLayout.LayoutParams(-2, -2); quitParams.leftMargin = dp(8);
        actions.addView(quitButton, quitParams); header.addView(actions);
        column.addView(header, new LinearLayout.LayoutParams(-1, -2));
        TextView eyebrow = text("无线影院  /  轻松连接", 14, 0xffa6a1ff);
        LinearLayout.LayoutParams eyebrowParams = new LinearLayout.LayoutParams(-1, -2); eyebrowParams.topMargin = dp(23);
        column.addView(eyebrow, eyebrowParams);
        TextView headline = text("把喜欢的影片，带到眼前。", compact ? 25 : 32, Color.WHITE);
        headline.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams headlineParams = new LinearLayout.LayoutParams(-1, -2); headlineParams.topMargin = dp(7);
        column.addView(headline, headlineParams);
        TextView caption = text("将手机连接车机热点，再从视频应用中选择投屏设备。", 16, 0xffb6c4dc);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(-1, -2); captionParams.topMargin = dp(9);
        column.addView(caption, captionParams);
        LinearLayout mode = new LinearLayout(this); mode.setOrientation(compact ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(-1, -2); modeParams.topMargin = dp(24);
        column.addView(mode, modeParams);
        TextView casting = text("◉  视频投送  ·  已就绪", 16, 0xffc9fff2);
        casting.setPadding(dp(16), dp(10), dp(16), dp(10)); casting.setBackground(glass(0xb9428c9b, 0x99334e83, 18));
        mode.addView(casting, new LinearLayout.LayoutParams(compact ? -1 : -2, -2));
        TextView mirroring = text("  屏幕镜像  ·  开发中", 16, 0xffc4c8e1);
        mirroring.setPadding(dp(16), dp(10), dp(16), dp(10)); mirroring.setBackground(glass(0x99596793, 0x9940476c, 18));
        LinearLayout.LayoutParams mirrorParams = new LinearLayout.LayoutParams(compact ? -1 : -2, -2);
        if (compact) mirrorParams.topMargin = dp(8); else mirrorParams.leftMargin = dp(10);
        mode.addView(mirroring, mirrorParams);
        LinearLayout card = new LinearLayout(this); card.setOrientation(compact ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL); card.setPadding(dp(25), dp(24), dp(25), dp(24));
        card.setBackground(glass(0xc1698dae, 0xc02a365d, 26));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2); cardParams.topMargin = dp(23);
        column.addView(card, cardParams);
        LinearLayout left = new LinearLayout(this); left.setOrientation(LinearLayout.VERTICAL);
        card.addView(left, new LinearLayout.LayoutParams(compact ? -1 : 0, -2, compact ? 0 : 1));
        TextView subtitle = text("连接车机热点", compact ? 22 : 26, Color.WHITE);
        subtitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD)); left.addView(subtitle);
        TextView wifi = text("", compact ? 19 : 22, 0xffe3e9fc);
        LinearLayout.LayoutParams wifiParams = new LinearLayout.LayoutParams(-1, -2); wifiParams.topMargin = dp(15);
        left.addView(wifi, wifiParams);
        TextView name = text("", compact ? 18 : 20, 0xffb6c7ea);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2); nameParams.topMargin = dp(9);
        left.addView(name, nameParams);
        info = text("等待接收视频 · 手机 IP 可在设置中填写", 17, 0xff9fe7dc);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2); infoParams.topMargin = dp(16);
        left.addView(info, infoParams);
        ImageView qr = new ImageView(this); qr.setBackground(shape(Color.WHITE, 18)); qr.setPadding(dp(8), dp(8), dp(8), dp(8));
        int qrSize = dp(compact ? 140 : 170);
        LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(qrSize, qrSize);
        if (compact) qrParams.topMargin = dp(18); else qrParams.leftMargin = dp(25);
        card.addView(qr, qrParams);
        String versionName = "1.3";
        try { versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        LinearLayout footer = new LinearLayout(this);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-1, -2);
        footerParams.topMargin = dp(18); column.addView(footer, footerParams);
        footer.addView(text("wu~", 13, 0xff8c9aba), new LinearLayout.LayoutParams(0, -2, 1));
        footer.addView(text("版本 v" + versionName, 13, 0xff8c9aba));
        Runnable refresh = () -> {
            String ssid = prefs.ssid(), password = prefs.password();
            // getConnectionInfo().getSSID() is the Wi-Fi *client* SSID, not the car's hotspot SSID.
            // Android 9 has no public API granting ordinary apps hotspot credentials.
            if (ssid.isEmpty()) { wifi.setText("热点名称暂无法读取\n请在设置中填写名称和密码"); qr.setVisibility(View.GONE); }
            else { wifi.setText("热点  " + ssid + "\n密码  " + (password.isEmpty() ? "请在设置中填写" : password));
                qr.setImageBitmap(password.isEmpty() ? null : qrCode("WIFI:T:WPA;S:" + escapeWifi(ssid) + ";P:" + escapeWifi(password) + ";;")); }
            qr.setVisibility(ssid.isEmpty() || password.isEmpty() ? View.GONE : View.VISIBLE);
            name.setText("投屏设备：" + prefs.deviceName());
        };
        home.setTag(refresh); refresh.run();

        player = new FrameLayout(this); player.setBackgroundColor(Color.BLACK); player.setVisibility(View.GONE);
        root.addView(player, new FrameLayout.LayoutParams(-1, -1));
        video = new VideoView(this); video.setVisibility(View.INVISIBLE);
        // VideoView otherwise requests/retains its own focus independently of our session.
        video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
        player.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        player.setOnClickListener(v -> showControls());
        video.setOnClickListener(v -> showControls());
        controls = new FrameLayout(this); controls.setVisibility(View.GONE);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, dp(104), Gravity.BOTTOM);
        cp.setMargins(dp(24), 0, dp(24), dp(80));
        player.addView(controls, cp);
        LinearLayout stack = new LinearLayout(this); stack.setOrientation(LinearLayout.VERTICAL);
        controls.addView(stack, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout timeline = new LinearLayout(this); timeline.setGravity(Gravity.CENTER_VERTICAL);
        stack.addView(timeline, new LinearLayout.LayoutParams(-1, dp(30)));
        elapsed = text("00:00", 13, Color.WHITE); elapsed.setGravity(Gravity.CENTER);
        timeline.addView(elapsed, new LinearLayout.LayoutParams(dp(64), -1));
        progress = new SeekBar(this); progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffb5c9ff));
        progress.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffe6ecff));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x8897a6cb));
        timeline.addView(progress, new LinearLayout.LayoutParams(0, -1, 1));
        total = text("00:00", 13, Color.WHITE); total.setGravity(Gravity.CENTER);
        timeline.addView(total, new LinearLayout.LayoutParams(dp(64), -1));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) { seeking = true; ui.removeCallbacks(hideControls); }
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser && knownDuration > 0) elapsed.setText(clock((long)knownDuration * value / 1000));
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                if (knownDuration > 0) seek((int)((long)knownDuration * bar.getProgress() / 1000));
                seeking = false; ui.postDelayed(hideControls, 4200);
            }
        });
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER);
        stack.addView(row, new LinearLayout.LayoutParams(-1, dp(74)));
        addControl(row, "⏮", "上一集", () -> server.previous());
        playButton = addControl(row, "Ⅱ", "暂停或播放", () -> { if (video.isPlaying()) server.localPause(); else server.localPlay(); });
        playButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addControl(row, "⏭", "下一集", () -> server.next());
        speedButton = addControl(row, "1×", "倍速", this::cycleSpeed);
        addControl(row, "悬浮窗", this::enterFloating);
        addControl(row, "关闭投屏", () -> server.closeCurrentStream());
        video.setOnPreparedListener(this::onVideoPrepared);
        video.setOnErrorListener((mp, what, extra) -> { Log.w("CarDlna", "full playback error=" + what + "/" + extra); fullscreenMedia = null; restoreOnResume = false; releaseFocus(); show("视频播放失败（" + what + "/" + extra + "）"); return true; });
        video.setOnCompletionListener(mp -> {
            if (pendingVideo != null) return;
            releaseFocus(); updatePlayback(PlaybackState.STATE_STOPPED);
            if (server != null) server.advanceToNext();
        });
    }
    private TextView addControl(LinearLayout row, String label, Runnable runnable) {
        return addControl(row, label, label, runnable);
    }
    private TextView addControl(LinearLayout row, String label, String description, Runnable runnable) {
        TextView b = text(label, 18, Color.WHITE); b.setGravity(Gravity.CENTER);
        if ("上一集".equals(description) || "下一集".equals(description) || "暂停或播放".equals(description))
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 32 * carTextScale());
        if ("倍速".equals(description)) b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20 * carTextScale());
        b.setContentDescription(description);
        b.setOnClickListener(v -> runnable.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(60), 1);
        p.setMargins(dp(4), 0, dp(4), 0); row.addView(b, p); return b;
    }
    private void showControls() {
        updatePlayIcon(video.isPlaying());
        if (player.getVisibility() != View.VISIBLE) return;
        controls.setVisibility(View.VISIBLE); ui.removeCallbacks(hideControls); ui.postDelayed(hideControls, 4200);
    }
    private void updatePlayIcon(boolean playing) {
        if (playButton != null) { playButton.setText(playing ? "Ⅱ" : "▶"); playButton.setContentDescription(playing ? "暂停" : "播放"); }
    }
    private String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
            : String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }
    private final Runnable updateProgress = new Runnable() {
        @Override public void run() {
            refreshReportedProgress();
            if (!shuttingDown && appVisible && player != null && player.getVisibility() == View.VISIBLE && progress != null && !seeking) {
                int d = reportedDuration, p = reportedPosition;
                knownDuration = Math.max(0, d);
                knownPosition = p;
                progress.setEnabled(knownDuration > 0);
                progress.setProgress(knownDuration > 0 ? (int)Math.min(1000, 1000L * p / knownDuration) : 0);
                elapsed.setText(clock(p)); total.setText(knownDuration > 0 ? clock(knownDuration) : "--:--");
                if (session != null && session.isActive()) updatePlayback(video.isPlaying() ||
                    (PlaybackService.instance != null && PlaybackService.instance.playing())
                    ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED);
            }
            if (!shuttingDown) ui.postDelayed(this, 1000);
        }
    };
    private void dismissControls() { ui.removeCallbacks(hideControls); controls.setVisibility(View.GONE); }
    private void onVideoPrepared(MediaPlayer mp) {
        fullscreenMedia = mp;
        currentStreamReady = true;
        Log.i("CarDlna", "full prepared initialPosition=" + video.getCurrentPosition() + " duration=" + mp.getDuration());
        if (startWhenPrepared) {
            startWhenPrepared = false;
            // Seeking to zero can land on the first seekable keyframe several seconds in.
            // A freshly opened stream already starts at zero; leave its decoder untouched.
            video.start();
        }
        mp.setOnInfoListener((m, what, extra) -> {
            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)
                Log.i("CarDlna", "full firstFramePosition=" + video.getCurrentPosition());
            return false;
        });
        refreshReportedProgress();
        if (video.isPlaying() && speedIndex != 0) applySpeed(mp);
    }
    private void applySpeed(MediaPlayer mp) {
        try {
            mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speeds[speedIndex]));
        } catch (Exception e) { show("该视频暂不支持倍速播放"); }
    }
    private void cycleSpeed() {
        speedIndex = (speedIndex + 1) % speeds.length;
        speedButton.setText(speeds[speedIndex] + "×");
        if (fullscreenMedia != null && video.isPlaying()) applySpeed(fullscreenMedia);
    }
    private void setPlayerFullscreen(boolean fullscreen) {
        getWindow().setStatusBarColor(fullscreen ? Color.BLACK : Color.TRANSPARENT);
        int flags = fullscreen
            ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            : View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    private final Runnable hideControls = () -> { if (controls != null) controls.setVisibility(View.GONE); };
    private String escapeWifi(String s) { return s.replace("\\", "\\\\").replace(";", "\\;").replace(":", "\\:").replace(",", "\\,"); }
    private Bitmap qrCode(String content) {
        try { Map<EncodeHintType, Object> hints = new HashMap<>(); hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 360, 360, hints);
            Bitmap image = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888);
            for (int y = 0; y < 360; y++) for (int x = 0; x < 360; x++) image.setPixel(x, y, matrix.get(x,y) ? 0xff122041 : Color.WHITE);
            return image;
        } catch (Exception e) { return null; }
    }
    private EditText input(String hint, String value) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(value); e.setHint(hint);
        e.setTextSize(20 * carTextScale()); e.setMinHeight(dp(56));
        e.setTextColor(Color.WHITE); e.setHintTextColor(0xffa5afc8); return e;
    }
    private void showSettings() {
        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setMinimumHeight(dp(460));
        backdrop.addView(new GlassBackdrop(), new FrameLayout.LayoutParams(-1, -1));
        ScrollView scroller = new ScrollView(this); scroller.setFillViewport(false);
        backdrop.addView(scroller, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(28), dp(20), dp(28), dp(28)); scroller.addView(body);
        TextView heading = text("影世界 · 设置", 23, Color.WHITE);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addSetting(body, heading);
        EditText ssid = input("热点名称（手动优先）", prefs.ssid()); addSetting(body, ssid);
        EditText pass = input("热点密码（手动填写）", prefs.password()); addSetting(body, pass);
        EditText name = input("投屏设备名称（默认：领克OSN车机）", prefs.deviceName()); addSetting(body, name);
        EditText phone = input("手机热点 IP（例：192.168.15.4）", prefs.phone()); phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE); addSetting(body, phone);
        Switch background = new Switch(this); background.setText("后台播放"); background.setTextColor(-1); background.setTextSize(20 * carTextScale()); background.setChecked(prefs.background()); addSetting(body, background);
        Switch floating = new Switch(this); floating.setText("悬浮窗播放（需要系统悬浮窗权限）"); floating.setTextColor(-1); floating.setTextSize(20 * carTextScale()); floating.setChecked(prefs.floating()); floating.setEnabled(background.isChecked()); addSetting(body, floating);
        background.setOnCheckedChangeListener((v, enabled) -> { floating.setEnabled(enabled); if (!enabled) floating.setChecked(false); });
        TextView tip = text("车机热点密码通常无法自动读取；镜像功能仍在开发。悬浮窗首次使用时需授予系统权限。", 14, 0xffaab8d5); body.addView(tip);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(backdrop)
            .setPositiveButton("保存并立即生效", (d, w) -> {
                prefs.save(ssid.getText().toString().trim(), pass.getText().toString(), name.getText().toString().trim(), phone.getText().toString().trim(), background.isChecked(), floating.isChecked());
                ((Runnable)home.getTag()).run(); server.restartDiscovery();
            }).setNegativeButton("取消", null).create();
        dialog.setOnShowListener(ignored -> {
            dialog.getWindow().setBackgroundDrawable(glass(0xdd344a73, 0xee141e39, 24));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xffc5eaff);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(0xffc5eaff);
        });
        dialog.show();
    }
    private void addSetting(LinearLayout body, View item) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = dp(12);
        if (item instanceof EditText) {
            item.setPadding(dp(15), dp(8), dp(15), dp(8));
            item.setBackground(glass(0xa64e688e, 0xb2273655, 15));
        } else if (item instanceof Switch) {
            item.setPadding(dp(15), dp(9), dp(15), dp(9));
            item.setBackground(glass(0x94516d8b, 0xa3263855, 15));
        }
        body.addView(item, p);
    }
    private void createMediaSession() {
        session = new MediaSession(this, "影世界");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { server.localPlay(); }
            @Override public void onPause() { server.localPause(); }
            @Override public void onStop() { server.closeCurrentStream(); }
            @Override public void onSkipToNext() { server.next(); }
            @Override public void onSkipToPrevious() { server.previous(); }
            @Override public void onSeekTo(long position) { seek((int)position); }
        });
        updatePlayback(PlaybackState.STATE_STOPPED);
        ui.post(updateProgress);
    }
    private void updatePlayback(int state) {
        if (session == null) return;
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions).setState(state, position(), state == PlaybackState.STATE_PLAYING ? 1f : 0f).build());
        session.setActive(state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED);
    }
    private boolean requestFocus() {
        if (hasFocus) return true;
        int result;
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS) {
                        if (waitingForOverlayFrame || waitingForFullscreenFrame) releaseFocus();
                        else pauseVideo();
                    }
                }).build();
            result = audio.requestAudioFocus(focusRequest);
        } else result = audio.requestAudioFocus(change -> { if (change == AudioManager.AUDIOFOCUS_LOSS) pauseVideo(); }, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return hasFocus;
    }
    private void releaseFocus() { if (!hasFocus) return; if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) audio.abandonAudioFocusRequest(focusRequest); else audio.abandonAudioFocus(null); focusRequest = null; hasFocus = false; }
    void show(String text) { ui.post(() -> { if (!shuttingDown) info.setText(text); }); }
    void showDiagnostic(String ignored) { }
    void onPhoneDiscovered(String remote) { show("已连接手机 " + remote); }
    void previousFromOverlay() { if (server != null) server.previous(); }
    boolean nextFromOverlay() { return server != null && server.advanceToNext(); }
    void closeFromOverlay() { if (server != null) server.closeCurrentStream(); }
    void setUrl(String url) { ui.post(() -> {
        if (shuttingDown) return;
        dismissControls();
        resetStreamProgress();
        if (appVisible) stopService(new Intent(this, PlaybackService.class));
        else { currentUrl = url; awaitingStream = false; return; }
        currentUrl = url;
        awaitingStream = false;
        if (player.getVisibility() == View.VISIBLE && video.getTag() != null) {
            cancelPendingVideo();
            return;
        }
        cancelPendingVideo(); fullscreenMedia = null; video.stopPlayback(); video.setTag(null); releaseFocus();
        show("视频已就绪，准备播放");
    }); }
    void incomingStream() { awaitingStream = true; reportedDuration = 0; reportedPosition = 0; }
    private void resetStreamProgress() {
        currentStreamReady = false;
        startWhenPrepared = false;
        preparedPendingDuration = 0;
        reportedDuration = 0; reportedPosition = 0;
        knownDuration = 0; knownPosition = 0;
        if (progress != null) { progress.setProgress(0); progress.setEnabled(false); }
        if (elapsed != null) elapsed.setText("00:00");
        if (total != null) total.setText("--:--");
    }
    private void cancelPendingVideo() {
        streamGeneration++;
        preparedPendingDuration = 0;
        if (pendingVideo != null) {
            pendingVideo.stopPlayback(); player.removeView(pendingVideo); pendingVideo = null;
        }
    }
    void switchVideo(String url) {
        ui.post(() -> {
            if (shuttingDown || url.isEmpty()) return;
            dismissControls();
            resetStreamProgress();
            if (!appVisible && backgroundHandoff && prefs.background()) {
                cancelPendingVideo();
                currentUrl = url;
                Intent intent = new Intent(this, PlaybackService.class).setAction(PlaybackService.PLAY);
                intent.putExtra("url", url).putExtra("position", 0).putExtra("playing", true)
                    .putExtra("floating", prefs.floating() && Settings.canDrawOverlays(this));
                startForegroundService(intent);
                return;
            }
            cancelPendingVideo();
            currentUrl = url;
            final int generation = streamGeneration;
            // Prepare under the currently displayed SurfaceView. Promote only after the first frame.
            VideoView next = new VideoView(this);
            pendingVideo = next;
            next.setTag(url);
            next.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
            next.setBackgroundColor(Color.TRANSPARENT);
            next.setOnClickListener(v -> showControls());
            FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
            player.addView(next, player.indexOfChild(video), layout);
            VideoView old = video;
            next.setOnPreparedListener(mp -> {
                if (shuttingDown || generation != streamGeneration) return;
                Log.i("CarDlna", "switch prepared initialPosition=" + next.getCurrentPosition() + " duration=" + mp.getDuration());
                preparedPendingDuration = Math.max(0, mp.getDuration());
                refreshReportedProgress();
                mp.setVolume(0f, 0f);
                Runnable promote = () -> {
                    if (generation != streamGeneration || pendingVideo != next || shuttingDown) return;
                    pendingVideo = null; video = next; fullscreenMedia = mp;
                    currentStreamReady = true;
                    preparedPendingDuration = 0;
                    old.stopPlayback(); player.removeView(old);
                    mp.setVolume(1f, 1f);
                    refreshReportedProgress();
                    if (speedIndex != 0) applySpeed(mp);
                    updatePlayback(PlaybackState.STATE_PLAYING);
                };
                mp.setOnInfoListener((m, what, extra) -> {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        Log.i("CarDlna", "switch firstFramePosition=" + next.getCurrentPosition());
                        promote.run();
                    }
                    return false;
                });
                // Do not seek a fresh stream: sparse keyframes may skip its opening.
                next.start();
                ui.postDelayed(promote, 2500); // Some Android 9 decoders omit the first-frame callback.
            });
            next.setOnCompletionListener(mp -> {
                if (video != next || generation != streamGeneration) return;
                releaseFocus(); updatePlayback(PlaybackState.STATE_STOPPED);
                if (server != null) server.advanceToNext();
            });
            next.setOnErrorListener((mp, what, extra) -> {
                Log.w("CarDlna", "switch error=" + what + "/" + extra);
                if (pendingVideo == next) { cancelPendingVideo(); video = old; }
                show("下一集加载失败，请在手机端重新投送");
                return true;
            });
            next.setVideoURI(Uri.parse(url));
            ui.postDelayed(() -> {
                if (pendingVideo == next && generation == streamGeneration && preparedPendingDuration == 0)
                    Log.w("CarDlna", "new stream not prepared after 5s; playback progress unavailable");
            }, 5000);
        });
    }
    void playVideo() { ui.post(() -> {
        if (shuttingDown || currentUrl.isEmpty()) return;
        if (!appVisible && backgroundHandoff && prefs.background()) {
            Log.i("CarDlna", "play route=background");
            Intent intent = new Intent(this, PlaybackService.class).setAction(PlaybackService.PLAY);
            PlaybackService active = PlaybackService.instance;
            intent.putExtra("url", currentUrl).putExtra("position", active == null ? 0 : active.position()).putExtra("playing", true)
                .putExtra("floating", prefs.floating() && Settings.canDrawOverlays(this));
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent); else startService(intent);
            return;
        }
        Log.i("CarDlna", "play route=fullscreen visible=" + appVisible + " handoff=" + backgroundHandoff);
        stopService(new Intent(this, PlaybackService.class));
        if (!requestFocus()) { show("无法取得媒体焦点，未开始播放"); return; }
        player.setVisibility(View.VISIBLE); home.setVisibility(View.GONE); video.setVisibility(View.VISIBLE);
        setPlayerFullscreen(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!currentUrl.equals(video.getTag())) {
            if (player.getVisibility() == View.VISIBLE && video.getTag() != null) {
                if (pendingVideo == null) switchVideo(currentUrl);
                return;
            }
            cancelPendingVideo(); fullscreenMedia = null; resetStreamProgress();
            startWhenPrepared = true;
            video.setTag(currentUrl); video.setVideoURI(Uri.parse(currentUrl));
            updatePlayIcon(true);
            return;
        }
        if (!video.isPlaying()) video.start();
        if (fullscreenMedia != null && speedIndex != 0) applySpeed(fullscreenMedia);
        updatePlayIcon(true);
        updatePlayback(PlaybackState.STATE_PLAYING);
    }); }
    void pauseVideo() { ui.post(() -> { startWhenPrepared = false; if (PlaybackService.instance != null && !waitingForOverlayFrame && !waitingForFullscreenFrame) PlaybackService.instance.pauseFromController(); if (video.isPlaying()) video.pause(); Log.i("CarDlna", "pause visible=" + appVisible + " videoReady=" + currentStreamReady); updatePlayback(PlaybackState.STATE_PAUSED); updatePlayIcon(false); releaseFocus(); }); }
    void stopVideo() { ui.post(() -> { restoreOnResume = false; waitingForOverlayFrame = false; waitingForFullscreenFrame = false; cancelPendingVideo(); resetStreamProgress(); stopService(new Intent(this, PlaybackService.class)); fullscreenMedia = null; video.stopPlayback(); video.setTag(null); video.setVisibility(View.INVISIBLE); player.setVisibility(View.GONE); home.setVisibility(View.VISIBLE); controls.setVisibility(View.GONE); setPlayerFullscreen(false); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); releaseFocus(); updatePlayback(PlaybackState.STATE_STOPPED); show("投屏已停止，可从手机重新选择视频"); }); }
    void clearVideo() { currentUrl = ""; stopVideo(); }
    private void refreshReportedProgress() {
        if (awaitingStream) { reportedDuration = 0; reportedPosition = 0; return; }
        PlaybackService active = PlaybackService.instance;
        if (active != null && (!appVisible || waitingForFullscreenFrame)) {
            reportedDuration = active.duration(); reportedPosition = active.position();
        } else if (pendingVideo != null && preparedPendingDuration > 0) {
            reportedDuration = preparedPendingDuration;
            try { reportedPosition = Math.max(0, pendingVideo.getCurrentPosition()); }
            catch (Exception e) { reportedPosition = 0; }
        } else if (currentStreamReady && pendingVideo == null && currentUrl.equals(video.getTag())) {
            try {
                reportedDuration = Math.max(0, video.getDuration());
                reportedPosition = Math.max(0, video.getCurrentPosition());
            } catch (Exception e) { reportedDuration = 0; reportedPosition = 0; }
        } else { reportedDuration = 0; reportedPosition = 0; }
        if (reportedDuration > 0 && reportedPosition > reportedDuration) reportedPosition = reportedDuration;
    }
    String progressDiagnostic() {
        return "ready=" + currentStreamReady + " pending=" + (pendingVideo != null)
            + " pendingDuration=" + preparedPendingDuration + " awaiting=" + awaitingStream
            + " visible=" + appVisible + " service=" + (PlaybackService.instance != null)
            + " duration=" + reportedDuration + " position=" + reportedPosition;
    }
    int duration() { return reportedDuration; }
    int position() { return reportedPosition; }
    void seek(int ms) { ui.post(() -> {
        PlaybackService active = PlaybackService.instance;
        if (active != null && (!appVisible || waitingForFullscreenFrame)) active.seekTo(ms);
        else if (pendingVideo != null && preparedPendingDuration > 0) pendingVideo.seekTo(ms);
        else if (currentStreamReady && pendingVideo == null) video.seekTo(ms);
        else return;
        knownPosition = ms; reportedPosition = Math.max(0, ms);
    }); }
    int volume() { return volume; }
    void setVolume(int level) { volume = Math.max(0, Math.min(100, level)); ui.post(() -> { int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume * max / 100, 0); }); }
    private void quit() { shuttingDown = true; ui.removeCallbacksAndMessages(null); stopService(new Intent(this, PlaybackService.class)); if (server != null) server.close(); cancelPendingVideo(); video.stopPlayback(); releaseFocus(); if (session != null) { session.setActive(false); session.release(); session = null; } finishAndRemoveTask(); }
    private void enterFloating() {
        if (!prefs.floating()) { Toast.makeText(this, "请在设置中开启后台及悬浮窗播放", Toast.LENGTH_LONG).show(); return; }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        if (!video.isPlaying()) { show("请先开始播放，再切换悬浮窗"); return; }
        waitingForOverlayFrame = true;
        backgroundHandoff = true;
        startHandoff(true);
        // Keep the old player visible until the overlay decoder renders a frame.
        ui.postDelayed(() -> { if (waitingForOverlayFrame) onOverlayFailure(); }, 6000);
    }
    private void startHandoff(boolean floating) {
        if (currentUrl.isEmpty() || !video.isPlaying()) return;
        resumePosition = Math.max(0, video.getCurrentPosition());
        restoreOnResume = video.isPlaying();
        Intent handoff = new Intent(this, PlaybackService.class).setAction(PlaybackService.PLAY);
        handoff.putExtra("url", currentUrl).putExtra("position", resumePosition).putExtra("playing", restoreOnResume).putExtra("floating", floating);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(handoff); else startService(handoff);
        if (!waitingForOverlayFrame) {
            video.stopPlayback(); releaseFocus(); updatePlayback(PlaybackState.STATE_STOPPED);
        }
    }
    void onOverlayFrameReady() { ui.post(() -> {
        if (!waitingForOverlayFrame || shuttingDown) return;
        waitingForOverlayFrame = false;
        backgroundHandoff = true;
        restoreOnResume = false;
        video.stopPlayback(); fullscreenMedia = null; releaseFocus(); updatePlayback(PlaybackState.STATE_STOPPED);
        moveTaskToBack(true);
    }); }
    void onOverlayFailure() { ui.post(() -> {
        if (!waitingForOverlayFrame) return;
        waitingForOverlayFrame = false;
        backgroundHandoff = false;
        stopService(new Intent(this, PlaybackService.class));
        if (!video.isPlaying()) { requestFocus(); video.start(); }
        restoreOnResume = false;
        show("悬浮窗视频加载失败，保持全屏播放");
    }); }
    @Override protected void onStop() {
        appVisible = false;
        if (!shuttingDown && !transferring && !waitingForOverlayFrame && video != null && player.getVisibility() == View.VISIBLE && video.isPlaying()) {
            if (prefs.background()) { backgroundHandoff = true; startHandoff(prefs.floating() && Settings.canDrawOverlays(this)); }
            else { resumePosition = video.getCurrentPosition(); restoreOnResume = true;
                video.pause(); releaseFocus(); updatePlayback(PlaybackState.STATE_PAUSED); }
        }
        super.onStop();
    }
    @Override protected void onResume() {
        super.onResume();
        instance = this;
        appVisible = true;
        restoreFullscreenPlayback();
        backgroundHandoff = false;
    }
    private void restoreFullscreenPlayback() {
        if (waitingForFullscreenFrame) return;
        PlaybackService active = PlaybackService.instance;
        if (PlaybackService.RETURN_FULLSCREEN.equals(getIntent().getAction()) && active != null) {
            currentUrl = active.currentUrl();
            player.setVisibility(View.VISIBLE); home.setVisibility(View.GONE); video.setVisibility(View.VISIBLE);
            setPlayerFullscreen(true);
            getIntent().setAction(null);
        }
        if (active != null && !waitingForOverlayFrame && !currentUrl.isEmpty() && player != null && player.getVisibility() == View.VISIBLE) {
            active.prepareFullscreenHandoff();
            resumePosition = active.position();
            restoreOnResume = active.playing();
            waitingForFullscreenFrame = active.playing();
            if (!waitingForFullscreenFrame) { stopService(new Intent(this, PlaybackService.class)); backgroundHandoff = false; }
        }
        if (!currentUrl.isEmpty() && player != null && player.getVisibility() == View.VISIBLE && (restoreOnResume || active != null)) {
            boolean resumePlaying = restoreOnResume;
            restoreOnResume = false;
            // The former VideoView was stopped when the service took over. Reopen the stream;
            // keep the overlay on screen until this surface renders a frame.
            fullscreenMedia = null; video.stopPlayback();
            video.setTag(currentUrl);
            final int target = resumePosition;
            VideoView restoring = video;
            restoring.setOnPreparedListener(mp -> {
                if (restoring != video || !currentUrl.equals(restoring.getTag())) return;
                onVideoPrepared(mp);
                if (waitingForFullscreenFrame) mp.setOnInfoListener((m, what, extra) -> {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        finishFullscreenHandoff();
                    }
                    return false;
                });
                video.seekTo(target);
                if (resumePlaying && (waitingForFullscreenFrame || requestFocus())) {
                    video.start(); updatePlayback(PlaybackState.STATE_PLAYING);
                    if (waitingForFullscreenFrame) ui.postDelayed(() -> {
                        if (waitingForFullscreenFrame && video == restoring && video.isPlaying()) finishFullscreenHandoff();
                    }, 1400);
                }
            });
            video.setVideoURI(Uri.parse(currentUrl));
            if (resumePlaying) video.start(); // Queue start if surface preparation is still pending.
            if (waitingForFullscreenFrame) ui.postDelayed(() -> {
                if (waitingForFullscreenFrame && !shuttingDown) {
                    waitingForFullscreenFrame = false;
                    backgroundHandoff = false;
                    PlaybackService fallback = PlaybackService.instance;
                    if (fallback != null) fallback.restoreAfterFailedHandoff();
                    show("全屏视频加载较慢，可切回悬浮窗继续播放");
                }
            }, 6000);
            setPlayerFullscreen(true);
        }
    }
    private void finishFullscreenHandoff() {
        if (!waitingForFullscreenFrame || shuttingDown) return;
        waitingForFullscreenFrame = false;
        backgroundHandoff = false;
        stopService(new Intent(this, PlaybackService.class));
        requestFocus();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        instance = this;
        if (PlaybackService.RETURN_FULLSCREEN.equals(intent.getAction())) ui.post(this::restoreFullscreenPlayback);
    }
    @Override public void onBackPressed() { if (player.getVisibility() == View.VISIBLE) showControls(); else super.onBackPressed(); }
    @Override protected void onDestroy() { shuttingDown = true; ui.removeCallbacksAndMessages(null); if (instance == this) instance = null; if (server != null) server.close(); cancelPendingVideo(); video.stopPlayback(); releaseFocus(); if (session != null) { session.setActive(false); session.release(); session = null; } currentUrl = ""; super.onDestroy(); }
}
