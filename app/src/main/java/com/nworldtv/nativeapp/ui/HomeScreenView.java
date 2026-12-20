package com.nworldtv.nativeapp.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nworldtv.nativeapp.R;
import com.nworldtv.nativeapp.SettingsStore;

/**
 * Landscape cockpit home with two distinct design languages:
 * - DEFAULT (默认彩色): borderless solid-surface colorful cards, gradient hero banner,
 *   3 vibrant step cards, and soft status pills (ZERO glass borders).
 * - GLASS (暗晶玻璃): dark sapphire crystal glass plates over a diagonal icy-silver beam
 *   with razor-sharp bevel rims and hairline-divided rows.
 */
public final class HomeScreenView extends FrameLayout {
    private static final int QR_BITMAP_SIZE_PX = 360;

    private final AppThemeMode themeMode;
    private final Runnable onOpenSettings;
    private final CrystalBackdropView backdrop;
    private final TextView statusText;
    private final TextView deviceNameText;
    private final LinearLayout qrConfiguredRow;
    private final ImageView qrImage;
    private final TextView qrSsidText;
    private final TextView qrPasswordText;
    private final LinearLayout qrEmptyState;
    private final TextView qrEmptyTitle;
    private final TextView qrEmptyHint;
    private TextView statusMetaText;
    private LinearLayout chipsRow;

    private String lastQrSsid;
    private String lastQrPassword;

    public HomeScreenView(Context context, String versionName,
                          Runnable onOpenSettings, Runnable onQuit) {
        this(context, versionName, AppThemeMode.DEFAULT, onOpenSettings, onQuit);
    }

    public HomeScreenView(Context context, String versionName, AppThemeMode themeMode,
                          Runnable onOpenSettings, Runnable onQuit) {
        super(context);
        this.themeMode = themeMode == null ? AppThemeMode.DEFAULT : themeMode;
        this.onOpenSettings = onOpenSettings;
        float density = UiStyle.density(context);
        boolean isGlass = this.themeMode.isGlass();

        int textSecondary = UiStyle.textSecondaryColor(this.themeMode);
        int textMuted = UiStyle.textMutedColor(this.themeMode);

        setBackgroundColor(UiStyle.bgColor(this.themeMode));

        backdrop = new CrystalBackdropView(context, this.themeMode);
        addView(backdrop, new LayoutParams(-1, -1));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        addView(scroll, new LayoutParams(-1, -1));

        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        boolean wide = screenWidthDp >= 750;
        boolean narrowSteps = screenWidthDp < 520;

        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        int hPad = dp(wide ? 64 : 24);
        int topPad = dp(wide ? 26 : 18);
        page.setPadding(hPad, topPad, hPad, dp(22));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -1));

        // ── Top bar ──
        LinearLayout topBar = isGlass
                ? buildGlassTopBar(context, wide, density, onOpenSettings, onQuit)
                : buildColorfulTopBar(context, wide, onOpenSettings, onQuit);
        page.addView(topBar, new LinearLayout.LayoutParams(-1, -2));
        if (isGlass) {
            topBar.post(() -> {
                if (backdrop != null && topBar.getHeight() > 0) {
                    backdrop.setHorizonY(topBar.getBottom() + dp(12));
                }
            });
        }

        // ── Main stage ──
        LinearLayout stage = new LinearLayout(context);
        stage.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        stage.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams stageParams = new LinearLayout.LayoutParams(-1, 0, 1f);
        stageParams.topMargin = dp(wide ? 24 : 20);
        stageParams.bottomMargin = dp(wide ? 18 : 16);
        page.addView(stage, stageParams);

        // Left column
        LinearLayout left = isGlass
                ? buildGlassHeroColumn(context, wide, density)
                : buildColorfulHeroColumn(context, wide, narrowSteps, density);
        statusText = left.findViewWithTag("statusText");
        LinearLayout.LayoutParams leftParams = wide
                ? new LinearLayout.LayoutParams(0, -2, isGlass ? 1.08f : 1.12f)
                : new LinearLayout.LayoutParams(-1, -2);
        if (wide) {
            leftParams.rightMargin = dp(44);
        } else {
            leftParams.bottomMargin = dp(20);
        }
        stage.addView(left, leftParams);

        // Right column
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(isGlass
                ? CrystalGlassDrawable.card(20f, density)
                : ColorfulDrawables.card(density, 22f));
        LinearLayout.LayoutParams cardParams = wide
                ? new LinearLayout.LayoutParams(0, -2, isGlass ? 0.92f : 0.88f)
                : new LinearLayout.LayoutParams(-1, -2);
        stage.addView(card, cardParams);

        if (isGlass) {
            // Glass top device row
            LinearLayout deviceRow = new LinearLayout(context);
            deviceRow.setOrientation(LinearLayout.HORIZONTAL);
            deviceRow.setGravity(Gravity.CENTER_VERTICAL);
            deviceRow.setPadding(dp(24), dp(22), dp(24), dp(20));

            ImageView devIcon = new ImageView(context);
            devIcon.setImageDrawable(CrystalIcons.device(density, UiStyle.COLOR_ICON));
            LinearLayout.LayoutParams diParams = new LinearLayout.LayoutParams(dp(22), dp(22));
            diParams.rightMargin = dp(16);
            deviceRow.addView(devIcon, diParams);

            LinearLayout devTextCol = new LinearLayout(context);
            devTextCol.setOrientation(LinearLayout.VERTICAL);
            devTextCol.addView(UiStyle.text(context, "投屏设备名", 12, textSecondary));

            deviceNameText = UiStyle.text(context, "领克OSN车机", 23, UiStyle.COLOR_TEXT_PRIMARY);
            deviceNameText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            deviceNameText.setSingleLine(true);
            deviceNameText.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dnParams = new LinearLayout.LayoutParams(-1, -2);
            dnParams.topMargin = dp(3);
            devTextCol.addView(deviceNameText, dnParams);
            deviceRow.addView(devTextCol, new LinearLayout.LayoutParams(0, -2, 1f));

            deviceRow.addView(UiStyle.text(context, "端口 49152", 12, textMuted));
            card.addView(deviceRow, new LinearLayout.LayoutParams(-1, -2));
            card.addView(indentedHairline(context, 24));
        } else {
            // Colorful vibrant gradient top banner (zero glass border)
            LinearLayout heroBanner = new LinearLayout(context);
            heroBanner.setOrientation(LinearLayout.HORIZONTAL);
            heroBanner.setGravity(Gravity.CENTER_VERTICAL);
            heroBanner.setPadding(dp(24), dp(22), dp(24), dp(22));
            heroBanner.setBackground(ColorfulDrawables.heroHeader(density, 22f));

            ImageView devIcon = new ImageView(context);
            devIcon.setImageDrawable(CrystalIcons.device(density, Color.WHITE));
            FrameLayout devTile = iconBadge(context, devIcon, 0x2cffffff, 42, 12, 22);
            LinearLayout.LayoutParams dtParams = new LinearLayout.LayoutParams(dp(42), dp(42));
            dtParams.rightMargin = dp(14);
            heroBanner.addView(devTile, dtParams);

            LinearLayout devTextCol = new LinearLayout(context);
            devTextCol.setOrientation(LinearLayout.VERTICAL);
            devTextCol.addView(UiStyle.text(context, "投屏设备名", 12, 0xdce8fffe));

            deviceNameText = UiStyle.text(context, "领克OSN车机", 24, Color.WHITE);
            deviceNameText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            deviceNameText.setSingleLine(true);
            deviceNameText.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams dnParams = new LinearLayout.LayoutParams(-1, -2);
            dnParams.topMargin = dp(2);
            devTextCol.addView(deviceNameText, dnParams);
            heroBanner.addView(devTextCol, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView portPill = UiStyle.text(context, "端口 49152", 12, Color.WHITE);
            portPill.setPadding(dp(11), dp(5), dp(11), dp(5));
            portPill.setBackground(UiStyle.rounded(context, 0x28ffffff, 999));
            heroBanner.addView(portPill);

            card.addView(heroBanner, new LinearLayout.LayoutParams(-1, -2));
        }

        // Middle QR / Empty state section
        FrameLayout middle = new FrameLayout(context);
        middle.setPadding(dp(24), dp(24), dp(24), dp(isGlass ? 24 : 18));
        card.addView(middle, new LinearLayout.LayoutParams(-1, -2));

        // Configured QR row
        qrConfiguredRow = new LinearLayout(context);
        qrConfiguredRow.setOrientation(LinearLayout.HORIZONTAL);
        qrConfiguredRow.setGravity(Gravity.CENTER_VERTICAL);
        middle.addView(qrConfiguredRow, new FrameLayout.LayoutParams(-1, -2));

        qrImage = new ImageView(context);
        qrImage.setBackground(UiStyle.rounded(context, Color.WHITE, 14));
        int qrPad = dp(9);
        qrImage.setPadding(qrPad, qrPad, qrPad, qrPad);
        qrConfiguredRow.addView(qrImage, new LinearLayout.LayoutParams(dp(172), dp(172)));

        LinearLayout qrInfo = new LinearLayout(context);
        qrInfo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams qrInfoParams = new LinearLayout.LayoutParams(0, -2, 1f);
        qrInfoParams.leftMargin = dp(20);
        qrConfiguredRow.addView(qrInfo, qrInfoParams);

        TextView qrHeading = UiStyle.text(context, "扫码连车机热点", 16, UiStyle.COLOR_TEXT_PRIMARY);
        qrHeading.setTypeface(Typeface.create("sans-serif-medium", isGlass ? Typeface.NORMAL : Typeface.BOLD));
        qrInfo.addView(qrHeading);

        TextView ssidCaption = UiStyle.text(context, "热点名称", 12,
                isGlass ? textSecondary : 0xff38bdf8);
        LinearLayout.LayoutParams scParams = new LinearLayout.LayoutParams(-1, -2);
        scParams.topMargin = dp(12);
        qrInfo.addView(ssidCaption, scParams);

        qrSsidText = UiStyle.text(context, "", 15, UiStyle.COLOR_TEXT_PRIMARY);
        qrSsidText.setTypeface(Typeface.create("sans-serif-medium", isGlass ? Typeface.NORMAL : Typeface.BOLD));
        qrSsidText.setSingleLine(true);
        qrSsidText.setEllipsize(TextUtils.TruncateAt.END);
        qrInfo.addView(qrSsidText);

        TextView pwCaption = UiStyle.text(context, "热点密码", 12,
                isGlass ? textSecondary : 0xfff472b6);
        LinearLayout.LayoutParams pcParams = new LinearLayout.LayoutParams(-1, -2);
        pcParams.topMargin = dp(10);
        qrInfo.addView(pwCaption, pcParams);

        qrPasswordText = UiStyle.text(context, "", 15, UiStyle.COLOR_TEXT_PRIMARY);
        qrPasswordText.setTypeface(Typeface.create("monospace", Typeface.BOLD));
        qrPasswordText.setSingleLine(true);
        qrPasswordText.setEllipsize(TextUtils.TruncateAt.END);
        qrInfo.addView(qrPasswordText);

        TextView scanHint = UiStyle.text(context, "手机相机扫码即可直连", 12,
                isGlass ? UiStyle.COLOR_GREEN : 0xff34d399);
        LinearLayout.LayoutParams shParams = new LinearLayout.LayoutParams(-1, -2);
        shParams.topMargin = dp(12);
        qrInfo.addView(scanHint, shParams);

        // Unconfigured empty state
        qrEmptyState = new LinearLayout(context);
        qrEmptyState.setOrientation(LinearLayout.VERTICAL);
        qrEmptyState.setGravity(Gravity.CENTER_HORIZONTAL);
        if (isGlass) {
            qrEmptyState.setPadding(dp(8), dp(12), dp(8), dp(6));
        } else {
            qrEmptyState.setPadding(dp(20), dp(22), dp(20), dp(20));
            qrEmptyState.setBackground(ColorfulDrawables.well(density, 16f));
        }
        middle.addView(qrEmptyState, new FrameLayout.LayoutParams(-1, -2));

        ImageView wifiHero = new ImageView(context);
        wifiHero.setImageDrawable(CrystalIcons.wifi(density, isGlass ? 0xff9eb6dc : Color.WHITE));
        if (isGlass) {
            qrEmptyState.addView(wifiHero, new LinearLayout.LayoutParams(dp(34), dp(34)));
        } else {
            FrameLayout wifiBadge = new FrameLayout(context);
            wifiBadge.setBackground(ColorfulDrawables.gradientTile(density, 15f, 0xff06b6d4, 0xff2563eb));
            wifiBadge.addView(wifiHero, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
            qrEmptyState.addView(wifiBadge, new LinearLayout.LayoutParams(dp(50), dp(50)));
        }

        qrEmptyTitle = UiStyle.text(context, "尚未配置车机热点", 16, UiStyle.COLOR_TEXT_PRIMARY);
        qrEmptyTitle.setGravity(Gravity.CENTER);
        qrEmptyTitle.setTypeface(Typeface.create("sans-serif-medium", isGlass ? Typeface.NORMAL : Typeface.BOLD));
        LinearLayout.LayoutParams etParams = new LinearLayout.LayoutParams(-1, -2);
        etParams.topMargin = dp(14);
        qrEmptyState.addView(qrEmptyTitle, etParams);

        qrEmptyHint = UiStyle.text(context, "填写热点名称和密码后自动生成扫码连接二维码", 13, textSecondary);
        qrEmptyHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ehParams = new LinearLayout.LayoutParams(-1, -2);
        ehParams.topMargin = dp(6);
        qrEmptyState.addView(qrEmptyHint, ehParams);

        Button goSettings = UiStyle.primaryButton(context, "去设置热点", this.themeMode, this.onOpenSettings);
        LinearLayout.LayoutParams gsParams = new LinearLayout.LayoutParams(-1, dp(50));
        gsParams.topMargin = dp(18);
        qrEmptyState.addView(goSettings, gsParams);

        if (isGlass) {
            card.addView(indentedHairline(context, 24));
            statusMetaText = UiStyle.text(context, "后台播放 开  ·  悬浮窗 开", 12, 0xff8898b4);
            statusMetaText.setGravity(Gravity.CENTER);
            statusMetaText.setSingleLine(true);
            statusMetaText.setEllipsize(TextUtils.TruncateAt.END);
            statusMetaText.setPadding(dp(24), dp(14), dp(24), dp(16));
            card.addView(statusMetaText, new LinearLayout.LayoutParams(-1, -2));
        } else {
            chipsRow = new LinearLayout(context);
            chipsRow.setOrientation(LinearLayout.HORIZONTAL);
            chipsRow.setGravity(Gravity.CENTER_VERTICAL);
            chipsRow.setPadding(dp(24), dp(0), dp(24), dp(22));
            card.addView(chipsRow, new LinearLayout.LayoutParams(-1, -2));
        }

        // ── Footer ──
        LinearLayout footer = new LinearLayout(context);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-1, -2);
        footerParams.topMargin = dp(6);
        page.addView(footer, footerParams);

        footer.addView(UiStyle.text(context, "原作者：Wu~   小八二次开发", 13, textMuted),
                new LinearLayout.LayoutParams(0, -2, 1f));
        String versionLabel = versionName == null || versionName.isEmpty()
                ? "屏幕镜像开发中"
                : "版本 v" + versionName + "  ·  屏幕镜像开发中";
        footer.addView(UiStyle.text(context, versionLabel, 13, textMuted));
    }

    private LinearLayout buildColorfulTopBar(Context context, boolean wide,
                                             Runnable onOpenSettings, Runnable onQuit) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.app_icon);
        bar.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView title = UiStyle.text(context, "影世界", wide ? 23 : 20, Color.WHITE);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-2, -2);
        titleParams.leftMargin = dp(12);
        bar.addView(title, titleParams);

        if (wide) {
            TextView badge = UiStyle.text(context, "DLNA 投屏", 12, 0xff38bdf8);
            badge.setPadding(dp(11), dp(4), dp(11), dp(4));
            badge.setBackground(UiStyle.rounded(context, 0x2638bdf8, 999));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.leftMargin = dp(12);
            bar.addView(badge, bp);
        }

        View spacer = new View(context);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        Button settingsBtn = UiStyle.pillPrimaryButton(context, "设置", onOpenSettings);
        bar.addView(settingsBtn, new LinearLayout.LayoutParams(-2, dp(44)));

        Button quitBtn = UiStyle.pillSecondaryButton(context, "退出应用", 0xfffb7185, onQuit);
        LinearLayout.LayoutParams qbParams = new LinearLayout.LayoutParams(-2, dp(44));
        qbParams.leftMargin = dp(12);
        bar.addView(quitBtn, qbParams);

        return bar;
    }

    private LinearLayout buildGlassTopBar(Context context, boolean wide, float density,
                                          Runnable onOpenSettings, Runnable onQuit) {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.app_icon);
        bar.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));

        TextView title = UiStyle.text(context, "影世界", wide ? 22 : 19, UiStyle.COLOR_TEXT_PRIMARY);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-2, -2);
        titleParams.leftMargin = dp(12);
        bar.addView(title, titleParams);

        if (wide) {
            TextView tag = UiStyle.text(context, "DLNA CAST", 12, 0xff7c8aa4);
            tag.setLetterSpacing(0.14f);
            LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(-2, -2);
            tagParams.leftMargin = dp(14);
            bar.addView(tag, tagParams);
        }

        View spacer = new View(context);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout segmented = new LinearLayout(context);
        segmented.setOrientation(LinearLayout.HORIZONTAL);
        segmented.setGravity(Gravity.CENTER_VERTICAL);
        int segPad = dp(4);
        segmented.setPadding(segPad, segPad, segPad, segPad);
        segmented.setBackground(CrystalGlassDrawable.bar(14f, density));

        Button settingsBtn = UiStyle.segmentedActiveButton(context, "设置", themeMode, onOpenSettings);
        segmented.addView(settingsBtn, new LinearLayout.LayoutParams(-2, dp(42)));

        Button quitBtn = UiStyle.segmentedQuietButton(context, "退出应用", 0xfff08a8a, onQuit);
        LinearLayout.LayoutParams qbParams = new LinearLayout.LayoutParams(-2, dp(42));
        qbParams.leftMargin = dp(4);
        segmented.addView(quitBtn, qbParams);

        bar.addView(segmented, new LinearLayout.LayoutParams(-2, -2));
        return bar;
    }

    private LinearLayout buildColorfulHeroColumn(Context context, boolean wide,
                                                 boolean narrowSteps, float density) {
        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);

        // Soft emerald ready pill
        LinearLayout readyPill = new LinearLayout(context);
        readyPill.setOrientation(LinearLayout.HORIZONTAL);
        readyPill.setGravity(Gravity.CENTER_VERTICAL);
        readyPill.setPadding(dp(14), dp(7), dp(16), dp(7));
        readyPill.setBackground(UiStyle.rounded(context, 0xff142e27, 999));
        View readyDot = new View(context);
        readyDot.setBackground(UiStyle.rounded(context, 0xff34d399, 999));
        readyPill.addView(readyDot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        TextView readyText = UiStyle.text(context, "视频投送 · 已就绪", 13, 0xff34d399);
        readyText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams rtParams = new LinearLayout.LayoutParams(-2, -2);
        rtParams.leftMargin = dp(8);
        readyPill.addView(readyText, rtParams);
        col.addView(readyPill, new LinearLayout.LayoutParams(-2, -2));

        TextView headline = UiStyle.text(context, "把喜欢的影片，带到眼前。", wide ? 33 : 24, Color.WHITE);
        headline.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams hlParams = new LinearLayout.LayoutParams(-1, -2);
        hlParams.topMargin = dp(14);
        col.addView(headline, hlParams);

        TextView caption = UiStyle.text(context,
                "手机连上车机热点，在视频应用中点击投屏即可播放；锁屏或切应用不影响。",
                14, 0xff9aa5c4);
        caption.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams cpParams = new LinearLayout.LayoutParams(-1, -2);
        cpParams.topMargin = dp(10);
        col.addView(caption, cpParams);

        // 3 borderless solid matte step cards with vibrant gradient icon tiles
        LinearLayout steps = new LinearLayout(context);
        steps.setOrientation(narrowSteps ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams stepsParams = new LinearLayout.LayoutParams(-1, -2);
        stepsParams.topMargin = dp(26);
        col.addView(steps, stepsParams);

        LinearLayout[] cards = {
                buildColorfulStepCard(context, density,
                        CrystalIcons.wifi(density, Color.WHITE), 0xff06b6d4, 0xff2563eb,
                        "01", 0xff38bdf8, "连接热点", "扫码或手动连车机热点"),
                buildColorfulStepCard(context, density,
                        CrystalIcons.cast(density, Color.WHITE), 0xff6366f1, 0xff9333ea,
                        "02", 0xffa78bfa, "点击投屏", "B 站、抖音等点投屏图标"),
                buildColorfulStepCard(context, density,
                        CrystalIcons.device(density, Color.WHITE), 0xfff43f5e, 0xfff97316,
                        "03", 0xfffb7185, "选中设备", "选择右侧设备名即可开播")
        };
        for (int i = 0; i < cards.length; i++) {
            LinearLayout.LayoutParams p = narrowSteps
                    ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -1, 1f);
            if (i > 0) {
                if (narrowSteps) {
                    p.topMargin = dp(12);
                } else {
                    p.leftMargin = dp(14);
                }
            }
            steps.addView(cards[i], p);
        }

        // Borderless solid live status bar
        LinearLayout statusBar = new LinearLayout(context);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setGravity(Gravity.CENTER_VERTICAL);
        statusBar.setMinimumHeight(dp(52));
        statusBar.setPadding(dp(20), dp(12), dp(20), dp(12));
        statusBar.setBackground(ColorfulDrawables.card(density, 14f));
        LinearLayout.LayoutParams sbParams = new LinearLayout.LayoutParams(-1, -2);
        sbParams.topMargin = dp(16);
        col.addView(statusBar, sbParams);

        View dot = new View(context);
        dot.setBackground(UiStyle.rounded(context, 0xff34d399, 999));
        statusBar.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));

        TextView status = UiStyle.text(context, "等待接收视频 · 手机 IP 可在设置中填写", 13, Color.WHITE);
        status.setTag("statusText");
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stParams = new LinearLayout.LayoutParams(0, -2, 1f);
        stParams.leftMargin = dp(12);
        statusBar.addView(status, stParams);

        return col;
    }

    private LinearLayout buildColorfulStepCard(Context context, float density, Drawable iconDrawable,
                                               int startColor, int endColor, String index,
                                               int indexColor, String title, String subtitle) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackground(ColorfulDrawables.card(density, 18f));

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout tile = new FrameLayout(context);
        tile.setBackground(ColorfulDrawables.gradientTile(density, 12f, startColor, endColor));
        ImageView icon = new ImageView(context);
        icon.setImageDrawable(iconDrawable);
        tile.addView(icon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        top.addView(tile, new LinearLayout.LayoutParams(dp(40), dp(40)));

        View spacer = new View(context);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView num = UiStyle.text(context, index, 13, indexColor);
        num.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        top.addView(num);
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));

        TextView titleView = UiStyle.text(context, title, 16, Color.WHITE);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = dp(16);
        card.addView(titleView, tp);

        TextView subView = UiStyle.text(context, subtitle, 12, 0xff9aa5c4);
        subView.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(4);
        card.addView(subView, sp);

        return card;
    }

    private LinearLayout buildGlassHeroColumn(Context context, boolean wide, float density) {
        int textSecondary = UiStyle.textSecondaryColor(themeMode);

        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout readyRow = new LinearLayout(context);
        readyRow.setGravity(Gravity.CENTER_VERTICAL);
        View readyDot = new View(context);
        readyDot.setBackground(UiStyle.rounded(context, UiStyle.COLOR_GREEN, 999));
        readyRow.addView(readyDot, new LinearLayout.LayoutParams(dp(7), dp(7)));
        TextView readyText = UiStyle.text(context, "视频投送 · 已就绪", 13, textSecondary);
        LinearLayout.LayoutParams rtParams = new LinearLayout.LayoutParams(-2, -2);
        rtParams.leftMargin = dp(9);
        readyRow.addView(readyText, rtParams);
        col.addView(readyRow);

        TextView headline = UiStyle.text(context, "把喜欢的影片，带到眼前。", wide ? 32 : 24, 0xfff4f8ff);
        headline.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        headline.setLetterSpacing(0.02f);
        LinearLayout.LayoutParams hlParams = new LinearLayout.LayoutParams(-1, -2);
        hlParams.topMargin = dp(10);
        col.addView(headline, hlParams);

        TextView caption = UiStyle.text(context,
                "手机连上车机热点，在视频应用中点击投屏即可播放；锁屏或切应用不影响。",
                14, textSecondary);
        caption.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams cpParams = new LinearLayout.LayoutParams(-1, -2);
        cpParams.topMargin = dp(10);
        col.addView(caption, cpParams);

        LinearLayout stepsCard = new LinearLayout(context);
        stepsCard.setOrientation(LinearLayout.VERTICAL);
        stepsCard.setBackground(CrystalGlassDrawable.card(20f, density));
        LinearLayout.LayoutParams scParams = new LinearLayout.LayoutParams(-1, -2);
        scParams.topMargin = dp(24);
        col.addView(stepsCard, scParams);

        stepsCard.addView(buildGlassStepRow(context, CrystalIcons.wifi(density, UiStyle.COLOR_ICON),
                "连接热点", "扫码或手动连车机热点", "01"));
        stepsCard.addView(indentedHairline(context, 22));
        stepsCard.addView(buildGlassStepRow(context, CrystalIcons.cast(density, UiStyle.COLOR_ICON),
                "点击投屏", "B 站、抖音等视频应用点投屏图标", "02"));
        stepsCard.addView(indentedHairline(context, 22));
        stepsCard.addView(buildGlassStepRow(context, CrystalIcons.device(density, UiStyle.COLOR_ICON),
                "选中设备", "在投屏列表选择右侧设备名即播", "03"));

        LinearLayout statusBar = new LinearLayout(context);
        statusBar.setOrientation(LinearLayout.HORIZONTAL);
        statusBar.setGravity(Gravity.CENTER_VERTICAL);
        statusBar.setMinimumHeight(dp(50));
        statusBar.setPadding(dp(20), dp(12), dp(20), dp(12));
        statusBar.setBackground(CrystalGlassDrawable.card(14f, density));
        LinearLayout.LayoutParams sbParams = new LinearLayout.LayoutParams(-1, -2);
        sbParams.topMargin = dp(16);
        col.addView(statusBar, sbParams);

        View dot = new View(context);
        dot.setBackground(UiStyle.rounded(context, UiStyle.COLOR_GREEN, 999));
        statusBar.addView(dot, new LinearLayout.LayoutParams(dp(7), dp(7)));

        TextView status = UiStyle.text(context, "等待接收视频 · 手机 IP 可在设置中填写", 13, UiStyle.COLOR_TEXT_PRIMARY);
        status.setTag("statusText");
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams stParams = new LinearLayout.LayoutParams(0, -2, 1f);
        stParams.leftMargin = dp(12);
        statusBar.addView(status, stParams);

        return col;
    }

    private LinearLayout buildGlassStepRow(Context context, Drawable iconDrawable,
                                           String title, String subtitle, String index) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(22), dp(17), dp(22), dp(17));

        ImageView icon = new ImageView(context);
        icon.setImageDrawable(iconDrawable);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(20), dp(20));
        ip.rightMargin = dp(16);
        row.addView(icon, ip);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = UiStyle.text(context, title, 15, UiStyle.COLOR_TEXT_PRIMARY);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        texts.addView(titleView);

        TextView subView = UiStyle.text(context, subtitle, 13, 0xff8e9db7);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(3);
        texts.addView(subView, sp);

        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView num = UiStyle.text(context, index, 12, 0xff6e7d98);
        num.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.leftMargin = dp(12);
        row.addView(num, np);

        return row;
    }

    private FrameLayout iconBadge(Context context, ImageView icon, int bgColor,
                                  int sizeDp, int radiusDp, int iconSizeDp) {
        FrameLayout frame = new FrameLayout(context);
        frame.setBackground(UiStyle.rounded(context, bgColor, radiusDp));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp), Gravity.CENTER);
        frame.addView(icon, lp);
        return frame;
    }

    private View indentedHairline(Context context, int marginDp) {
        View line = new View(context);
        line.setBackgroundColor(UiStyle.hairlineColor(themeMode));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.85f)));
        int m = dp(marginDp);
        params.leftMargin = m;
        params.rightMargin = m;
        line.setLayoutParams(params);
        return line;
    }

    public void bindSettings(SettingsStore prefs) {
        deviceNameText.setText(prefs.deviceName());
        String ssid = prefs.ssid();
        String password = prefs.password();

        // getConnectionInfo().getSSID() returns the Wi-Fi *client* SSID, not the car hotspot SSID.
        if (!ssid.isEmpty() && !password.isEmpty()) {
            if (!ssid.equals(lastQrSsid) || !password.equals(lastQrPassword)) {
                String payload = WifiQrGenerator.buildWifiQrPayload(ssid, password);
                Bitmap bitmap = WifiQrGenerator.generateBitmap(payload, QR_BITMAP_SIZE_PX);
                qrImage.setImageBitmap(bitmap);
                lastQrSsid = ssid;
                lastQrPassword = password;
            }
            qrSsidText.setText(ssid);
            qrPasswordText.setText(password);
            qrConfiguredRow.setVisibility(View.VISIBLE);
            qrEmptyState.setVisibility(View.GONE);
        } else {
            qrImage.setImageBitmap(null);
            lastQrSsid = ssid;
            lastQrPassword = "";
            qrConfiguredRow.setVisibility(View.GONE);
            qrEmptyState.setVisibility(View.VISIBLE);
            if (ssid.isEmpty()) {
                qrEmptyTitle.setText("尚未配置车机热点");
                qrEmptyHint.setText("填写热点名称和密码后自动生成扫码连接二维码");
            } else {
                qrEmptyTitle.setText("热点 " + ssid + "（未填密码）");
                qrEmptyHint.setText("补充热点密码后即可生成扫码连接二维码");
            }
        }

        if (themeMode.isGlass() && statusMetaText != null) {
            StringBuilder meta = new StringBuilder();
            meta.append("后台播放 ").append(prefs.background() ? "开" : "关");
            meta.append("  ·  悬浮窗 ").append(prefs.floating() ? "开" : "关");
            String phone = prefs.phone();
            if (!phone.isEmpty()) {
                meta.append("  ·  定向 IP ").append(phone);
            }
            statusMetaText.setText(meta.toString());
        } else if (chipsRow != null) {
            chipsRow.removeAllViews();
            addSoftPill("后台播放 " + (prefs.background() ? "开" : "关"),
                    prefs.background() ? 0xff142e27 : 0xff22283c,
                    prefs.background() ? 0xff34d399 : 0xff7a85a3);
            addSoftPill("悬浮窗 " + (prefs.floating() ? "开" : "关"),
                    prefs.floating() ? 0xff142840 : 0xff22283c,
                    prefs.floating() ? 0xff38bdf8 : 0xff7a85a3);
            String phone = prefs.phone();
            if (!phone.isEmpty()) {
                addSoftPill("定向 IP " + phone, 0xff251d44, 0xffc084fc);
            }
        }
    }

    private void addSoftPill(String label, int bgColor, int textColor) {
        TextView chip = UiStyle.text(getContext(), label, 12, textColor);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setBackground(UiStyle.rounded(getContext(), bgColor, 999));
        chip.setSingleLine(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        if (chipsRow.getChildCount() > 0) {
            params.leftMargin = dp(8);
        }
        chipsRow.addView(chip, params);
    }

    public void setStatusMessage(String message) {
        if (statusText != null && message != null) {
            statusText.setText(message);
        }
    }

    private int dp(float value) {
        return UiStyle.dp(getContext(), value);
    }
}
