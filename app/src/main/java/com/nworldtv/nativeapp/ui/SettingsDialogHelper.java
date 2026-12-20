package com.nworldtv.nativeapp.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.nworldtv.nativeapp.SettingsStore;

/**
 * Settings modal with two distinct styles:
 * - DEFAULT (默认彩色): borderless solid #151929 dialog with gradient accent strip,
 *   solid matte input wells, solid theme switcher, and solid toggle cards.
 * - GLASS (暗晶玻璃): dark sapphire crystal sheet with clipped diagonal beam and
 *   hairline-divided grouped cards.
 */
public final class SettingsDialogHelper {
    private SettingsDialogHelper() {
    }

    public static void show(Activity activity, SettingsStore prefs, Runnable onSaved) {
        DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        float density = metrics.density;
        int screenWidthDp = activity.getResources().getConfiguration().screenWidthDp;
        boolean wide = screenWidthDp >= 750;

        AppThemeMode mode = prefs.themeMode();
        boolean isGlass = mode.isGlass();
        int textSecondary = UiStyle.textSecondaryColor(mode);
        int textMuted = UiStyle.textMutedColor(mode);
        int accent = UiStyle.accentColor(mode);
        int iconColor = UiStyle.iconColor(mode);
        int focusWash = UiStyle.alpha(accent, 0x16);

        final AppThemeMode[] selectedTheme = {mode};

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(isGlass
                ? CrystalGlassDrawable.sheet(24f, density)
                : ColorfulDrawables.sheet(density, 24f));

        // ── Header ──
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(activity, 28), dp(activity, 22), dp(activity, 20), dp(activity, 18));
        if (!isGlass) {
            header.setBackground(ColorfulDrawables.sheetHeader(density, 24f));
        }

        LinearLayout titleBox = new LinearLayout(activity);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView title = UiStyle.text(activity, "影世界 · 设置", 20, UiStyle.COLOR_TEXT_PRIMARY);
        title.setTypeface(Typeface.create("sans-serif-medium", isGlass ? Typeface.NORMAL : Typeface.BOLD));
        title.setLetterSpacing(0.03f);
        titleBox.addView(title);
        TextView subtitle = UiStyle.text(activity, "保存后立即生效并刷新设备发现", 13, textSecondary);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(activity, 4);
        titleBox.addView(subtitle, subParams);
        header.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView closeBtn = new ImageView(activity);
        int closePad = dp(activity, 12);
        closeBtn.setPadding(closePad, closePad, closePad, closePad);
        closeBtn.setImageDrawable(CrystalIcons.close(density, iconColor));
        closeBtn.setContentDescription("关闭");
        closeBtn.setBackground(UiStyle.rippleDrawable(
                activity, new ColorDrawable(Color.TRANSPARENT), UiStyle.COLOR_RIPPLE, 999));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        header.addView(closeBtn, new LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 44)));
        card.addView(header, new LinearLayout.LayoutParams(-1, -2));

        if (isGlass) {
            card.addView(UiStyle.hairline(activity, mode));
        } else {
            View strip = new View(activity);
            strip.setBackground(ColorfulDrawables.accentStrip());
            card.addView(strip, new LinearLayout.LayoutParams(-1, Math.max(2, dp(activity, 2.5f))));
        }

        // ── Body ──
        ScrollView scroller = new ScrollView(activity);
        scroller.setFillViewport(false);
        card.addView(scroller, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 28), dp(activity, 22), dp(activity, 28), dp(activity, 22));
        scroller.addView(body, new ScrollView.LayoutParams(-1, -2));

        // Left column: Network & Device
        LinearLayout networkCol = new LinearLayout(activity);
        networkCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams netParams = wide
                ? new LinearLayout.LayoutParams(0, -2, 1.12f)
                : new LinearLayout.LayoutParams(-1, -2);
        if (wide) {
            netParams.rightMargin = dp(activity, 26);
        } else {
            netParams.bottomMargin = dp(activity, 20);
        }
        body.addView(networkCol, netParams);

        networkCol.addView(sectionLabel(activity, "网络与设备", textSecondary));

        EditText deviceName;
        EditText ssid;
        EditText password;
        EditText phoneIp;

        if (isGlass) {
            LinearLayout inputCard = new LinearLayout(activity);
            inputCard.setOrientation(LinearLayout.VERTICAL);
            inputCard.setBackground(CrystalGlassDrawable.card(18f, density));
            LinearLayout.LayoutParams icParams = new LinearLayout.LayoutParams(-1, -2);
            icParams.topMargin = dp(activity, 10);
            networkCol.addView(inputCard, icParams);

            deviceName = addGlassInputRow(activity, inputCard,
                    CrystalIcons.device(density, iconColor),
                    CrystalIcons.device(density, accent),
                    "投屏设备名称", "默认：领克OSN车机",
                    prefs.deviceName(), InputType.TYPE_CLASS_TEXT,
                    textSecondary, accent, focusWash);
            inputCard.addView(indentedHairline(activity, 18, mode));

            ssid = addGlassInputRow(activity, inputCard,
                    CrystalIcons.wifi(density, iconColor),
                    CrystalIcons.wifi(density, accent),
                    "车机热点名称（SSID）", "手动填写，用于生成二维码",
                    prefs.ssid(), InputType.TYPE_CLASS_TEXT,
                    textSecondary, accent, focusWash);
            inputCard.addView(indentedHairline(activity, 18, mode));

            password = addGlassInputRow(activity, inputCard,
                    CrystalIcons.key(density, iconColor),
                    CrystalIcons.key(density, accent),
                    "车机热点密码", "手动填写",
                    prefs.password(), InputType.TYPE_CLASS_TEXT,
                    textSecondary, accent, focusWash);
            inputCard.addView(indentedHairline(activity, 18, mode));

            phoneIp = addGlassInputRow(activity, inputCard,
                    CrystalIcons.network(density, iconColor),
                    CrystalIcons.network(density, accent),
                    "手机热点 IP（可选）", "例：192.168.15.4",
                    prefs.phone(), InputType.TYPE_CLASS_PHONE,
                    textSecondary, accent, focusWash);
        } else {
            deviceName = addColorfulInputField(activity, networkCol, density,
                    CrystalIcons.device(density, 0xff38bdf8),
                    "投屏设备名称", "默认：领克OSN车机",
                    prefs.deviceName(), InputType.TYPE_CLASS_TEXT, textSecondary, true);
            ssid = addColorfulInputField(activity, networkCol, density,
                    CrystalIcons.wifi(density, 0xff818cf8),
                    "车机热点名称（SSID）", "手动填写，用于生成二维码",
                    prefs.ssid(), InputType.TYPE_CLASS_TEXT, textSecondary, false);
            password = addColorfulInputField(activity, networkCol, density,
                    CrystalIcons.key(density, 0xfff472b6),
                    "车机热点密码", "手动填写",
                    prefs.password(), InputType.TYPE_CLASS_TEXT, textSecondary, false);
            phoneIp = addColorfulInputField(activity, networkCol, density,
                    CrystalIcons.network(density, 0xff34d399),
                    "手机热点 IP（可选）", "例：192.168.15.4",
                    prefs.phone(), InputType.TYPE_CLASS_PHONE, textSecondary, false);
        }

        // Right column: Theme switcher + Playback toggles
        LinearLayout playbackCol = new LinearLayout(activity);
        playbackCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams playParams = wide
                ? new LinearLayout.LayoutParams(0, -2, 0.88f)
                : new LinearLayout.LayoutParams(-1, -2);
        body.addView(playbackCol, playParams);

        playbackCol.addView(sectionLabel(activity, "界面主题", textSecondary));

        LinearLayout themeBar = new LinearLayout(activity);
        themeBar.setOrientation(LinearLayout.HORIZONTAL);
        themeBar.setGravity(Gravity.CENTER_VERTICAL);
        int barPad = dp(activity, 4);
        themeBar.setPadding(barPad, barPad, barPad, barPad);
        themeBar.setBackground(isGlass
                ? CrystalGlassDrawable.bar(14f, density)
                : ColorfulDrawables.segmentedTrack(density, 14f));
        LinearLayout.LayoutParams tbParams = new LinearLayout.LayoutParams(-1, dp(activity, 50));
        tbParams.topMargin = dp(activity, 10);
        playbackCol.addView(themeBar, tbParams);

        LinearLayout defaultOption = buildThemeOption(activity, AppThemeMode.DEFAULT, colorfulSwatch(activity));
        LinearLayout glassOption = buildThemeOption(activity, AppThemeMode.GLASS, glassSwatch(activity));
        TextView defaultLabel = defaultOption.findViewWithTag("label");
        TextView glassLabel = glassOption.findViewWithTag("label");

        themeBar.addView(defaultOption, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams optB = new LinearLayout.LayoutParams(0, -1, 1f);
        optB.leftMargin = dp(activity, 4);
        themeBar.addView(glassOption, optB);

        Runnable refreshThemeSelection = () -> {
            boolean defSelected = selectedTheme[0] == AppThemeMode.DEFAULT;
            int activeText = isGlass ? UiStyle.COLOR_ACCENT : Color.WHITE;
            Drawable activeBg = isGlass
                    ? CrystalGlassDrawable.activeTab(11f, density)
                    : ColorfulDrawables.segmentedThumb(density, 11f);
            Drawable activeBg2 = isGlass
                    ? CrystalGlassDrawable.activeTab(11f, density)
                    : ColorfulDrawables.segmentedThumb(density, 11f);

            defaultOption.setBackground(UiStyle.rippleDrawable(
                    activity,
                    defSelected ? activeBg : new ColorDrawable(Color.TRANSPARENT),
                    UiStyle.COLOR_RIPPLE,
                    11
            ));
            defaultLabel.setTextColor(defSelected ? activeText : textMuted);
            defaultOption.setSelected(defSelected);

            glassOption.setBackground(UiStyle.rippleDrawable(
                    activity,
                    !defSelected ? activeBg2 : new ColorDrawable(Color.TRANSPARENT),
                    UiStyle.COLOR_RIPPLE,
                    11
            ));
            glassLabel.setTextColor(!defSelected ? activeText : textMuted);
            glassOption.setSelected(!defSelected);
        };
        defaultOption.setOnClickListener(v -> {
            selectedTheme[0] = AppThemeMode.DEFAULT;
            refreshThemeSelection.run();
        });
        glassOption.setOnClickListener(v -> {
            selectedTheme[0] = AppThemeMode.GLASS;
            refreshThemeSelection.run();
        });
        refreshThemeSelection.run();

        TextView playbackLabel = sectionLabel(activity, "播放与后台", textSecondary);
        LinearLayout.LayoutParams plParams = new LinearLayout.LayoutParams(-1, -2);
        plParams.topMargin = dp(activity, 18);
        playbackCol.addView(playbackLabel, plParams);

        Switch backgroundSwitch = new Switch(activity);
        backgroundSwitch.setChecked(prefs.background());
        UiStyle.styleSwitch(backgroundSwitch, mode);

        Switch floatingSwitch = new Switch(activity);
        floatingSwitch.setChecked(prefs.floating());
        UiStyle.styleSwitch(floatingSwitch, mode);

        LinearLayout floatRow;
        if (isGlass) {
            LinearLayout toggleCard = new LinearLayout(activity);
            toggleCard.setOrientation(LinearLayout.VERTICAL);
            toggleCard.setBackground(CrystalGlassDrawable.card(18f, density));
            LinearLayout.LayoutParams tcParams = new LinearLayout.LayoutParams(-1, -2);
            tcParams.topMargin = dp(activity, 10);
            playbackCol.addView(toggleCard, tcParams);

            addToggleRow(activity, toggleCard, "后台播放",
                    "切到其它应用后继续保持播放", backgroundSwitch, textSecondary, false, 0);
            toggleCard.addView(indentedHairline(activity, 18, mode));
            floatRow = addToggleRow(activity, toggleCard, "悬浮窗播放",
                    "离开全屏时以可缩放小窗播放（需悬浮窗权限）", floatingSwitch, textSecondary, false, 0);
        } else {
            addToggleRow(activity, playbackCol, "后台播放",
                    "切到其它应用后继续保持播放", backgroundSwitch, textSecondary, true, 10);
            floatRow = addToggleRow(activity, playbackCol, "悬浮窗播放",
                    "离开全屏时以可缩放小窗播放（需悬浮窗权限）", floatingSwitch, textSecondary, true, 12);
        }

        Runnable syncFloatingState = () -> {
            boolean enabled = backgroundSwitch.isChecked();
            floatingSwitch.setEnabled(enabled);
            floatRow.setEnabled(enabled);
            floatRow.setAlpha(enabled ? 1f : 0.45f);
            if (!enabled) {
                floatingSwitch.setChecked(false);
            }
        };
        syncFloatingState.run();
        backgroundSwitch.setOnCheckedChangeListener((btn, checked) -> syncFloatingState.run());

        TextView note = UiStyle.text(activity,
                "车机热点密码无法由普通应用自动读取，手动填写后首页会自动生成扫码连接二维码；悬浮窗首次开启需授予系统悬浮窗权限。",
                12, textMuted);
        note.setLineSpacing(dp(activity, 4), 1f);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(activity, 14);
        playbackCol.addView(note, noteParams);

        // ── Footer ──
        card.addView(UiStyle.hairline(activity, mode));
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(activity, 28), dp(activity, 16), dp(activity, 28), dp(activity, 18));

        Button cancelBtn = UiStyle.secondaryButton(activity, "取消", mode, dialog::dismiss);
        cancelBtn.setMinimumWidth(dp(activity, 120));
        footer.addView(cancelBtn, new LinearLayout.LayoutParams(-2, dp(activity, 48)));

        Button saveBtn = UiStyle.primaryButton(activity, "保存并立即生效", mode, () -> {
            prefs.save(
                    ssid.getText().toString().trim(),
                    password.getText().toString(),
                    deviceName.getText().toString().trim(),
                    phoneIp.getText().toString().trim(),
                    backgroundSwitch.isChecked(),
                    floatingSwitch.isChecked(),
                    selectedTheme[0]
            );
            dialog.dismiss();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        saveBtn.setMinimumWidth(dp(activity, 196));
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-2, dp(activity, 48));
        saveParams.leftMargin = dp(activity, 14);
        footer.addView(saveBtn, saveParams);
        card.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        dialog.setContentView(card);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.dimAmount = isGlass ? 0.72f : 0.64f;
            lp.width = wide
                    ? Math.min((int) (metrics.widthPixels * 0.72f), dp(activity, 1080))
                    : (int) (metrics.widthPixels * 0.92f);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            window.setAttributes(lp);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
    }

    private static LinearLayout buildThemeOption(Activity activity, AppThemeMode optionMode, Drawable swatch) {
        LinearLayout opt = new LinearLayout(activity);
        opt.setOrientation(LinearLayout.HORIZONTAL);
        opt.setGravity(Gravity.CENTER);
        opt.setClickable(true);
        opt.setFocusable(true);
        opt.setContentDescription(optionMode.label());

        View dot = new View(activity);
        dot.setBackground(swatch);
        LinearLayout.LayoutParams dpParams = new LinearLayout.LayoutParams(dp(activity, 9), dp(activity, 9));
        dpParams.rightMargin = dp(activity, 8);
        opt.addView(dot, dpParams);

        TextView label = new TextView(activity);
        label.setTag("label");
        label.setText(optionMode.label());
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13 * UiStyle.carTextScale(activity));
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setSingleLine(true);
        opt.addView(label);
        return opt;
    }

    private static Drawable colorfulSwatch(Activity activity) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xff38bdf8, 0xff818cf8, 0xfffb7185}
        );
        d.setShape(GradientDrawable.OVAL);
        return d;
    }

    private static Drawable glassSwatch(Activity activity) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xffdce8f8, 0xff64748b}
        );
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(Math.max(1, dp(activity, 0.75f)), 0xccf2f6ff);
        return d;
    }

    private static TextView sectionLabel(Activity activity, String label, int color) {
        TextView view = UiStyle.text(activity, label, 12, color);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setLetterSpacing(0.06f);
        return view;
    }

    private static EditText addColorfulInputField(Activity activity, LinearLayout parent, float density,
                                                  Drawable iconDrawable, String label, String hint,
                                                  String value, int inputType, int labelColor,
                                                  boolean first) {
        TextView labelView = UiStyle.text(activity, label, 12, labelColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(activity, first ? 10 : 12);
        parent.addView(labelView, lp);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(activity, 14), dp(activity, 4), dp(activity, 14), dp(activity, 4));
        box.setBackground(ColorfulDrawables.inputField(density));

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(iconDrawable);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(activity, 18), dp(activity, 18));
        ip.rightMargin = dp(activity, 10);
        box.addView(icon, ip);

        EditText edit = new EditText(activity);
        edit.setSingleLine(true);
        edit.setText(value);
        edit.setHint(hint);
        edit.setInputType(inputType);
        edit.setTextSize(15 * UiStyle.carTextScale(activity));
        edit.setTextColor(UiStyle.COLOR_TEXT_PRIMARY);
        edit.setHintTextColor(0xff5e6c85);
        edit.setMinHeight(dp(activity, 42));
        edit.setBackground(null);
        edit.setPadding(0, 0, 0, 0);
        box.addView(edit, new LinearLayout.LayoutParams(0, -2, 1f));
        box.setOnClickListener(v -> edit.requestFocus());

        edit.setOnFocusChangeListener((v, hasFocus) -> {
            GradientDrawable bg = ColorfulDrawables.well(density, 12f);
            if (hasFocus) {
                bg.setColor(0xff242c46);
                bg.setStroke(Math.max(1, dp(activity, 1.5f)), 0xff38bdf8);
            }
            box.setBackground(bg);
            labelView.setTextColor(hasFocus ? 0xff38bdf8 : labelColor);
        });

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.topMargin = dp(activity, 6);
        parent.addView(box, bp);
        return edit;
    }

    private static EditText addGlassInputRow(Activity activity, LinearLayout parent,
                                             Drawable normalIcon, Drawable focusIcon,
                                             String label, String hint, String value,
                                             int inputType, int labelColor,
                                             int focusLabelColor, int focusWash) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 18), dp(activity, 11), dp(activity, 18), dp(activity, 11));
        row.setBackgroundColor(Color.TRANSPARENT);

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(normalIcon);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20));
        ip.rightMargin = dp(activity, 14);
        row.addView(icon, ip);

        LinearLayout fieldCol = new LinearLayout(activity);
        fieldCol.setOrientation(LinearLayout.VERTICAL);

        TextView labelView = UiStyle.text(activity, label, 11, labelColor);
        fieldCol.addView(labelView, new LinearLayout.LayoutParams(-1, -2));

        EditText edit = new EditText(activity);
        edit.setSingleLine(true);
        edit.setText(value);
        edit.setHint(hint);
        edit.setInputType(inputType);
        edit.setTextSize(15 * UiStyle.carTextScale(activity));
        edit.setTextColor(UiStyle.COLOR_TEXT_PRIMARY);
        edit.setHintTextColor(0xff5e6c85);
        edit.setBackground(null);
        edit.setPadding(0, dp(activity, 3), 0, 0);
        edit.setIncludeFontPadding(false);
        edit.setOnFocusChangeListener((v, hasFocus) -> {
            labelView.setTextColor(hasFocus ? focusLabelColor : labelColor);
            icon.setImageDrawable(hasFocus ? focusIcon : normalIcon);
            row.setBackgroundColor(hasFocus ? focusWash : Color.TRANSPARENT);
        });
        fieldCol.addView(edit, new LinearLayout.LayoutParams(-1, -2));

        row.addView(fieldCol, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setOnClickListener(v -> edit.requestFocus());
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return edit;
    }

    private static LinearLayout addToggleRow(Activity activity, LinearLayout parent,
                                             String title, String subtitle, Switch toggle,
                                             int subtitleColor, boolean standaloneCard,
                                             int topMarginDp) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(activity, 74));
        row.setPadding(dp(activity, standaloneCard ? 18 : 20), dp(activity, 14),
                dp(activity, 16), dp(activity, 14));
        row.setBackground(UiStyle.rippleDrawable(
                activity,
                standaloneCard
                        ? ColorfulDrawables.well(UiStyle.density(activity), 14f)
                        : new ColorDrawable(Color.TRANSPARENT),
                UiStyle.COLOR_RIPPLE,
                standaloneCard ? 14 : 0
        ));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            if (toggle.isEnabled()) {
                toggle.toggle();
            }
        });

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = UiStyle.text(activity, title, 15, UiStyle.COLOR_TEXT_PRIMARY);
        titleView.setTypeface(Typeface.create("sans-serif-medium",
                standaloneCard ? Typeface.BOLD : Typeface.NORMAL));
        texts.addView(titleView);
        TextView subView = UiStyle.text(activity, subtitle, 12, subtitleColor);
        subView.setLineSpacing(dp(activity, 3), 1f);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = dp(activity, 4);
        texts.addView(subView, sp);

        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.leftMargin = dp(activity, 14);
        row.addView(toggle, tp);

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        if (topMarginDp > 0) {
            rp.topMargin = dp(activity, topMarginDp);
        }
        parent.addView(row, rp);
        return row;
    }

    private static View indentedHairline(Activity activity, int marginDp, AppThemeMode mode) {
        View view = new View(activity);
        view.setBackgroundColor(UiStyle.hairlineColor(mode));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(activity, 0.85f)));
        int m = dp(activity, marginDp);
        lp.leftMargin = m;
        lp.rightMargin = m;
        view.setLayoutParams(lp);
        return view;
    }

    private static int dp(Activity activity, float value) {
        return UiStyle.dp(activity, value);
    }
}
