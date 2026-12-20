package com.nworldtv.nativeapp.ui;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/**
 * Borderless solid-surface drawable factory for the DEFAULT (默认彩色) theme.
 * Zero glass rims, zero SweepGradient strokes, and zero inner catch-lights.
 */
public final class ColorfulDrawables {
    private ColorfulDrawables() {
    }

    /** Solid matte-satin card surface (#181D2E) with zero border. */
    public static GradientDrawable card(float density, float radiusDp) {
        return solid(0xff181d2e, density * radiusDp);
    }

    /** Solid elevated inner well surface (#20263B) with zero border. */
    public static GradientDrawable well(float density, float radiusDp) {
        return solid(0xff20263b, density * radiusDp);
    }

    /** Input field background: solid #20263B resting, crisp cyan outline when focused. */
    public static Drawable inputField(float density) {
        float r = density * 12f;
        GradientDrawable focused = solid(0xff242c46, r);
        focused.setStroke(Math.max(1, Math.round(density * 1.5f)), 0xff38bdf8);

        GradientDrawable normal = solid(0xff20263b, r);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    /** Vibrant top-rounded gradient hero banner (#2563EB -> #7C3AED -> #DB2777). */
    public static GradientDrawable heroHeader(float density, float topRadiusDp) {
        float r = density * topRadiusDp;
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xff2563eb, 0xff7c3aed, 0xffdb2777}
        );
        d.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        return d;
    }

    /** Vibrant solid gradient icon tile. */
    public static GradientDrawable gradientTile(float density, float radiusDp, int startColor, int endColor) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{startColor, endColor}
        );
        d.setCornerRadius(density * radiusDp);
        return d;
    }

    /** Vibrant solid gradient primary button (#2563EB -> #6366F1 -> #9333EA), zero rim. */
    public static GradientDrawable primaryButton(float density, float radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff2563eb, 0xff6366f1, 0xff9333ea}
        );
        d.setCornerRadius(density * radiusDp);
        return d;
    }

    /** Solid blue-indigo full pill CTA button (#2563EB -> #4F46E5), zero rim. */
    public static GradientDrawable pillPrimary(float density) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff2563eb, 0xff4f46e5}
        );
        d.setCornerRadius(density * 999f);
        return d;
    }

    /** Clean solid matte secondary button (#232A40), zero border. */
    public static GradientDrawable secondaryButton(float density, float radiusDp) {
        return solid(0xff232a40, density * radiusDp);
    }

    /** Solid elevated modal surface (#151929), zero glass border. */
    public static GradientDrawable sheet(float density, float radiusDp) {
        return solid(0xff151929, density * radiusDp);
    }

    /** Solid modal header surface (#1C2236) with top rounded corners. */
    public static GradientDrawable sheetHeader(float density, float topRadiusDp) {
        float r = density * topRadiusDp;
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xff1c2236);
        d.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        return d;
    }

    /** Horizontal colorful accent strip (#06B6D4 -> #6366F1 -> #EC4899). */
    public static GradientDrawable accentStrip() {
        return new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff06b6d4, 0xff6366f1, 0xffec4899}
        );
    }

    /** Solid segmented control track (#20263B), zero border. */
    public static GradientDrawable segmentedTrack(float density, float radiusDp) {
        return solid(0xff20263b, density * radiusDp);
    }

    /** Solid vibrant segmented thumb (#2563EB -> #6366F1), zero border. */
    public static GradientDrawable segmentedThumb(float density, float radiusDp) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff2563eb, 0xff6366f1}
        );
        d.setCornerRadius(density * radiusDp);
        return d;
    }

    /** Solid translucent player dock (#EB151929), zero glass border. */
    public static GradientDrawable playerDock(float density, float radiusDp) {
        return solid(0xeb151929, density * radiusDp);
    }

    private static GradientDrawable solid(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }
}
