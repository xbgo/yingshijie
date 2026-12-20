package com.nworldtv.nativeapp.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/** Design tokens and widget factories supporting DEFAULT (默认彩色无边框) and GLASS (暗晶玻璃). */
public final class UiStyle {
    public static final int COLOR_BG = 0xff05070b;
    public static final int COLOR_TEXT_PRIMARY = 0xfff2f6ff;
    public static final int COLOR_TEXT_SECONDARY = 0xff98a6bf;
    public static final int COLOR_TEXT_MUTED = 0xff6e7b94;
    public static final int COLOR_HAIRLINE = 0x22d8e6ff;
    public static final int COLOR_ACCENT = 0xff8ab4ff;
    public static final int COLOR_GREEN = 0xff5ce09e;
    public static final int COLOR_DANGER = 0xffff7a7a;
    public static final int COLOR_RIPPLE = 0x22cfe2ff;
    public static final int COLOR_ICON = 0xff9aaaca;

    private UiStyle() {
    }

    public static int bgColor(AppThemeMode mode) {
        return mode != null && mode.isGlass() ? 0xff05070b : 0xff0e111b;
    }

    public static int accentColor(AppThemeMode mode) {
        return mode != null && mode.isGlass() ? 0xff8ab4ff : 0xff38bdf8;
    }

    public static int textSecondaryColor(AppThemeMode mode) {
        return mode != null && mode.isGlass() ? 0xff98a6bf : 0xff9aa5c4;
    }

    public static int textMutedColor(AppThemeMode mode) {
        return mode != null && mode.isGlass() ? 0xff6e7b94 : 0xff6e7a99;
    }

    public static int hairlineColor(AppThemeMode mode) {
        return mode != null && mode.isGlass() ? 0x22d8e6ff : 0x16ffffff;
    }

    public static int iconColor(AppThemeMode mode) {
        return mode != null && mode.isGlass() ? 0xff9aaaca : 0xff9aa5c4;
    }

    public static int dp(Context context, float value) {
        return (int) (context.getResources().getDisplayMetrics().density * value + 0.5f);
    }

    public static float density(Context context) {
        return context.getResources().getDisplayMetrics().density;
    }

    public static float carTextScale(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        return metrics.widthPixels >= 1700 && metrics.densityDpi <= 180 ? 1.18f : 1f;
    }

    public static int alpha(int color, int alphaValue) {
        return (color & 0x00ffffff) | ((alphaValue & 0xff) << 24);
    }

    public static GradientDrawable rounded(Context context, int fillColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(dp(context, radiusDp));
        return drawable;
    }

    public static Drawable rippleDrawable(Context context, Drawable content, int rippleColor, int radiusDp) {
        GradientDrawable mask = rounded(context, Color.WHITE, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static View hairline(Context context, AppThemeMode mode) {
        View line = new View(context);
        line.setBackgroundColor(hairlineColor(mode));
        line.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(context, 0.85f))));
        return line;
    }

    public static void styleSwitch(Switch sw, AppThemeMode mode) {
        boolean isGlass = mode != null && mode.isGlass();
        ColorStateList track = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{isGlass ? 0xff5f8ff0 : 0xff38bdf8, isGlass ? 0xff232c3f : 0xff333c57}
        );
        ColorStateList thumb = ColorStateList.valueOf(Color.WHITE);
        sw.setTrackTintList(track);
        sw.setThumbTintList(thumb);
    }

    public static TextView text(Context context, String label, int sizeSp, int color) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * carTextScale(context));
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        return view;
    }

    public static Button primaryButton(Context context, String label, AppThemeMode mode, Runnable onClick) {
        float d = density(context);
        Drawable bg = mode != null && mode.isGlass()
                ? CrystalGlassDrawable.actionButton(14f, d)
                : ColorfulDrawables.primaryButton(d, 14f);
        return styledButton(context, label, Color.WHITE, bg, 14, 50, onClick);
    }

    public static Button secondaryButton(Context context, String label, AppThemeMode mode, Runnable onClick) {
        float d = density(context);
        Drawable bg = mode != null && mode.isGlass()
                ? CrystalGlassDrawable.quietButton(14f, d)
                : ColorfulDrawables.secondaryButton(d, 14f);
        return styledButton(context, label, 0xffdce6f7, bg, 14, 50, onClick);
    }

    public static Button pillPrimaryButton(Context context, String label, Runnable onClick) {
        Drawable bg = ColorfulDrawables.pillPrimary(density(context));
        Button btn = styledButton(context, label, Color.WHITE, bg, 999, 44, onClick);
        btn.setPadding(dp(context, 22), 0, dp(context, 22), 0);
        return btn;
    }

    public static Button pillSecondaryButton(Context context, String label, int textColor, Runnable onClick) {
        Drawable bg = ColorfulDrawables.secondaryButton(density(context), 999f);
        Button btn = styledButton(context, label, textColor, bg, 999, 44, onClick);
        btn.setPadding(dp(context, 22), 0, dp(context, 22), 0);
        return btn;
    }

    public static Button segmentedActiveButton(Context context, String label, AppThemeMode mode, Runnable onClick) {
        boolean isGlass = mode != null && mode.isGlass();
        float d = density(context);
        Drawable bg = isGlass
                ? CrystalGlassDrawable.activeTab(11f, d)
                : ColorfulDrawables.segmentedThumb(d, 11f);
        int textColor = isGlass ? COLOR_ACCENT : Color.WHITE;
        Button btn = styledButton(context, label, textColor, bg, 11, 40, onClick);
        btn.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        btn.setMinimumWidth(dp(context, 84));
        return btn;
    }

    public static Button segmentedQuietButton(Context context, String label, int textColor, Runnable onClick) {
        Button btn = styledButton(context, label, textColor, new ColorDrawable(Color.TRANSPARENT), 11, 40, onClick);
        btn.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        btn.setMinimumWidth(dp(context, 84));
        return btn;
    }

    private static Button styledButton(Context context, String label, int textColor,
                                       Drawable background, int rippleRadiusDp, int minHeightDp,
                                       Runnable onClick) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextColor(textColor);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * carTextScale(context));
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setAllCaps(false);
        button.setLetterSpacing(0.03f);
        button.setMinHeight(dp(context, minHeightDp));
        button.setMinimumWidth(dp(context, 96));
        button.setPadding(dp(context, 24), 0, dp(context, 24), 0);
        button.setStateListAnimator(null);
        button.setBackground(rippleDrawable(context, background, COLOR_RIPPLE, rippleRadiusDp));
        button.setOnClickListener(v -> {
            if (onClick != null) {
                onClick.run();
            }
        });
        return button;
    }

    public static String formatClock(long ms) {
        long seconds = Math.max(0L, ms / 1000L);
        if (seconds >= 3600L) {
            return String.format(Locale.US, "%d:%02d:%02d",
                    seconds / 3600L, (seconds / 60L) % 60L, seconds % 60L);
        }
        return String.format(Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L);
    }
}
