package com.nworldtv.nativeapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Dual-theme studio backdrop:
 * - DEFAULT (默认彩色): calm charcoal-midnight base with restrained directional studio
 *   warmth (cobalt upper-right, soft violet-rose lower-left) and NO horizon line.
 * - GLASS (暗晶玻璃): deep obsidian studio canvas with a single diagonal icy-silver
 *   beam and silver horizontal horizon line.
 * All shaders are cached in onSizeChanged with zero per-frame allocations.
 */
public final class CrystalBackdropView extends View {
    private final AppThemeMode mode;

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint horizonLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint horizonGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint warmCobalt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint warmViolet = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float horizonY = -1f;
    private float cachedW = -1f;
    private float cachedH = -1f;

    public CrystalBackdropView(Context context, AppThemeMode mode) {
        super(context);
        this.mode = mode == null ? AppThemeMode.DEFAULT : mode;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
    }

    /** Optional override for the horizontal specular horizon Y coordinate (GLASS mode). */
    public void setHorizonY(float yPx) {
        if (!mode.isGlass() || Math.abs(horizonY - yPx) < 0.5f) {
            return;
        }
        horizonY = yPx;
        if (cachedW > 0f && cachedH > 0f) {
            rebuildHorizonShaders(cachedW, effectiveHorizonY(cachedH));
        }
        invalidate();
    }

    private float effectiveHorizonY(float h) {
        if (horizonY >= 0f) {
            return horizonY;
        }
        float density = getResources().getDisplayMetrics().density;
        return Math.min(h * 0.28f, 88f * density);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) {
            return;
        }
        cachedW = w;
        cachedH = h;

        if (mode.isGlass()) {
            buildGlassShaders(w, h);
            rebuildHorizonShaders(w, effectiveHorizonY(h));
        } else {
            buildColorfulShaders(w, h);
        }
    }

    private void buildGlassShaders(float w, float h) {
        basePaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{0xff05070b, 0xff090d16, 0xff090d16, 0xff05070b},
                new float[]{0f, 0.42f, 0.62f, 1f},
                Shader.TileMode.CLAMP
        ));

        beamPaint.setShader(new LinearGradient(
                w * 0.22f, h * 0.20f, w * 0.84f, h * 0.78f,
                new int[]{
                        0x00000000,
                        0x164e6792,
                        0x3a88a4ce,
                        0x4aaec4e6,
                        0x2a6c86b2,
                        0x00000000
                },
                new float[]{0f, 0.26f, 0.46f, 0.56f, 0.72f, 1f},
                Shader.TileMode.CLAMP
        ));

        spinePaint.setShader(new LinearGradient(
                w * 0.40f, h * 0.36f, w * 0.66f, h * 0.61f,
                new int[]{0x00000000, 0x24c6daf8, 0x00000000},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP
        ));

        vignettePaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{0xe605070b, 0x4005070b, 0x0005070b, 0x0005070b, 0x4005070b, 0xe605070b},
                new float[]{0f, 0.14f, 0.28f, 0.76f, 0.89f, 1f},
                Shader.TileMode.CLAMP
        ));
    }

    private void buildColorfulShaders(float w, float h) {
        basePaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[]{0xff0e111b, 0xff131829, 0xff0e111b},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP
        ));

        warmCobalt.setShader(new RadialGradient(
                w * 0.84f, h * 0.18f, Math.max(1f, w * 0.54f),
                new int[]{0x223b82f6, 0x0c2563eb, 0x002563eb},
                new float[]{0f, 0.50f, 1f},
                Shader.TileMode.CLAMP
        ));

        warmViolet.setShader(new RadialGradient(
                w * 0.16f, h * 0.86f, Math.max(1f, w * 0.50f),
                new int[]{0x1ca855f7, 0x0adb2777, 0x00db2777},
                new float[]{0f, 0.52f, 1f},
                Shader.TileMode.CLAMP
        ));
    }

    private void rebuildHorizonShaders(float w, float y) {
        float density = getResources().getDisplayMetrics().density;
        float left = w * 0.12f;
        float right = w * 0.88f;

        horizonLinePaint.setStrokeWidth(Math.max(1f, density));
        horizonLinePaint.setShader(new LinearGradient(
                left, y, right, y,
                new int[]{0x00ffffff, 0x42d2e2ff, 0x00ffffff},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP
        ));
        horizonGlowPaint.setShader(new LinearGradient(
                0f, y, 0f, y + 18f * density,
                new int[]{0x129bb4dc, 0x009bb4dc},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP
        ));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) {
            return;
        }
        canvas.drawRect(0f, 0f, w, h, basePaint);

        if (mode.isGlass()) {
            canvas.drawRect(0f, 0f, w, h, beamPaint);
            canvas.drawRect(0f, 0f, w, h, spinePaint);
            canvas.drawRect(0f, 0f, w, h, vignettePaint);

            float y = effectiveHorizonY(h);
            float density = getResources().getDisplayMetrics().density;
            float left = w * 0.12f;
            float right = w * 0.88f;
            canvas.drawRect(left, y, right, y + 18f * density, horizonGlowPaint);
            canvas.drawLine(left, y, right, y, horizonLinePaint);
        } else {
            canvas.drawRect(0f, 0f, w, h, warmCobalt);
            canvas.drawRect(0f, 0f, w, h, warmViolet);
        }
    }
}
