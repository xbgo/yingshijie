package com.nworldtv.nativeapp.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;

/**
 * Hardware-accelerated dark sapphire crystal glass plate drawable dedicated to the
 * GLASS (暗晶玻璃) theme. Recreates the high-clarity translucent interior and
 * razor-sharp luminous top/bottom silver-white bevel rims without BlurMaskFilter.
 */
public final class CrystalGlassDrawable extends Drawable {
    private enum Variant {
        CARD,
        BAR,
        ACTIVE_TAB,
        ACTION_BUTTON,
        QUIET_BUTTON,
        SHEET
    }

    private final Variant variant;
    private final float radiusDp;
    private final float density;

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerCatchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF rect = new RectF();
    private final RectF innerRect = new RectF();
    private final Path clipPath = new Path();

    private int alpha = 255;
    private float cachedW = -1f;
    private float cachedH = -1f;

    private CrystalGlassDrawable(Variant variant, float radiusDp, float density) {
        this.variant = variant;
        this.radiusDp = radiusDp;
        this.density = density;
        rimPaint.setStyle(Paint.Style.STROKE);
        innerCatchPaint.setStyle(Paint.Style.STROKE);
    }

    public static CrystalGlassDrawable card(float radiusDp, float density) {
        return new CrystalGlassDrawable(Variant.CARD, radiusDp, density);
    }

    public static CrystalGlassDrawable bar(float radiusDp, float density) {
        return new CrystalGlassDrawable(Variant.BAR, radiusDp, density);
    }

    public static CrystalGlassDrawable activeTab(float radiusDp, float density) {
        return new CrystalGlassDrawable(Variant.ACTIVE_TAB, radiusDp, density);
    }

    public static CrystalGlassDrawable actionButton(float radiusDp, float density) {
        return new CrystalGlassDrawable(Variant.ACTION_BUTTON, radiusDp, density);
    }

    public static CrystalGlassDrawable quietButton(float radiusDp, float density) {
        return new CrystalGlassDrawable(Variant.QUIET_BUTTON, radiusDp, density);
    }

    public static CrystalGlassDrawable sheet(float radiusDp, float density) {
        return new CrystalGlassDrawable(Variant.SHEET, radiusDp, density);
    }

    private float corner(RectF bounds) {
        float half = Math.min(bounds.width(), bounds.height()) / 2f;
        return radiusDp < 0f ? half : Math.min(half, radiusDp * density);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        super.onBoundsChange(b);
        float strokeInset = strokeWidthPx() * 0.5f + 0.5f * density;
        rect.set(b.left + strokeInset, b.top + strokeInset, b.right - strokeInset, b.bottom - strokeInset);
        float innerInset = Math.max(1f * density, strokeWidthPx() * 0.85f);
        innerRect.set(rect.left + innerInset, rect.top + innerInset,
                rect.right - innerInset, rect.bottom - innerInset);
        clipPath.rewind();
        if (!rect.isEmpty()) {
            float r = corner(rect);
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW);
        }
        cachedW = -1f;
    }

    private float strokeWidthPx() {
        switch (variant) {
            case ACTION_BUTTON:
                return Math.max(1.2f, 1.45f * density);
            case SHEET:
                return Math.max(1.2f, 1.4f * density);
            case CARD:
                return Math.max(1.1f, 1.35f * density);
            case BAR:
            case ACTIVE_TAB:
                return Math.max(1.1f, 1.25f * density);
            case QUIET_BUTTON:
            default:
                return Math.max(1f, 1.15f * density);
        }
    }

    private void ensureShaders() {
        float w = rect.width();
        float h = rect.height();
        if (w <= 0f || h <= 0f) {
            return;
        }
        if (cachedW == w && cachedH == h) {
            return;
        }
        cachedW = w;
        cachedH = h;

        float cx = rect.centerX();
        float cy = rect.centerY();

        switch (variant) {
            case CARD:
                bodyPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        new int[]{0x340b1220, 0x200d1525, 0x2b09101b},
                        new float[]{0f, 0.50f, 1f},
                        Shader.TileMode.CLAMP
                ));
                sheenPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        new int[]{0x12e0ecff, 0x03ffffff, 0x0bbcd2f4},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                ));
                break;
            case BAR:
                bodyPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        new int[]{0x420a101c, 0x320d1524},
                        null,
                        Shader.TileMode.CLAMP
                ));
                sheenPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.top + h * 0.45f,
                        new int[]{0x10e0ecff, 0x00ffffff},
                        null,
                        Shader.TileMode.CLAMP
                ));
                break;
            case ACTIVE_TAB:
                bodyPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        new int[]{0x46284272, 0x301b2e52},
                        null,
                        Shader.TileMode.CLAMP
                ));
                sheenPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.top + h * 0.48f,
                        new int[]{0x20e4f0ff, 0x00ffffff},
                        null,
                        Shader.TileMode.CLAMP
                ));
                break;
            case ACTION_BUTTON:
                bodyPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        new int[]{0x54121e34, 0x3a0d1526, 0x4c111c30},
                        new float[]{0f, 0.50f, 1f},
                        Shader.TileMode.CLAMP
                ));
                sheenPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.top + h * 0.50f,
                        new int[]{0x1ee8f4ff, 0x00ffffff},
                        null,
                        Shader.TileMode.CLAMP
                ));
                break;
            case QUIET_BUTTON:
                bodyPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        new int[]{0x300d1422, 0x220a101c},
                        null,
                        Shader.TileMode.CLAMP
                ));
                sheenPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.top + h * 0.45f,
                        new int[]{0x10e0ecff, 0x00ffffff},
                        null,
                        Shader.TileMode.CLAMP
                ));
                break;
            case SHEET:
                bodyPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        new int[]{0xf0070c15, 0xeb0a111e, 0xf2060a12},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP
                ));
                sheenPaint.setShader(new LinearGradient(
                        rect.left, rect.top, rect.left, rect.top + Math.min(h * 0.25f, 44f * density),
                        new int[]{0x12e0ecff, 0x00ffffff},
                        null,
                        Shader.TileMode.CLAMP
                ));
                beamPaint.setShader(new LinearGradient(
                        rect.left + w * 0.16f, rect.top + h * 0.10f,
                        rect.left + w * 0.86f, rect.top + h * 0.86f,
                        new int[]{0x00000000, 0x104e6792, 0x2688a4ce, 0x2eaec4e6, 0x166c86b2, 0x00000000},
                        new float[]{0f, 0.28f, 0.47f, 0.57f, 0.72f, 1f},
                        Shader.TileMode.CLAMP
                ));
                spinePaint.setShader(new LinearGradient(
                        rect.left + w * 0.36f, rect.top + h * 0.28f,
                        rect.left + w * 0.68f, rect.top + h * 0.66f,
                        new int[]{0x00000000, 0x18c6daf8, 0x00000000},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP
                ));
                break;
        }

        rimPaint.setStrokeWidth(strokeWidthPx());
        rimPaint.setShader(new SweepGradient(cx, cy, rimColors(), rimPositions()));

        innerCatchPaint.setStrokeWidth(Math.max(0.75f, 0.75f * density));
        float catchSpan = Math.min(innerRect.height() * 0.35f, 24f * density);
        int catchPeak = variant == Variant.ACTION_BUTTON ? 0x58ffffff : 0x44ffffff;
        if (variant == Variant.QUIET_BUTTON) {
            catchPeak = 0x26ffffff;
        }
        innerCatchPaint.setShader(new LinearGradient(
                innerRect.left, innerRect.top,
                innerRect.left, innerRect.top + Math.max(1f, catchSpan),
                new int[]{catchPeak, 0x00ffffff},
                null,
                Shader.TileMode.CLAMP
        ));
    }

    private float[] rimPositions() {
        return new float[]{0f, 0.14f, 0.25f, 0.36f, 0.50f, 0.64f, 0.75f, 0.86f, 1f};
    }

    private int[] rimColors() {
        switch (variant) {
            case ACTION_BUTTON:
                return new int[]{
                        0x4e8ea8cf, 0x9ac6dcf8, 0xc6d8eeff, 0x9ac6dcf8,
                        0x4e8ea8cf, 0xcce2f0ff, 0xf5ffffff, 0xcce2f0ff, 0x4e8ea8cf
                };
            case ACTIVE_TAB:
                return new int[]{
                        0x688bb2e8, 0x9cbbe0ff, 0xc4daf8ff, 0x9cbbe0ff,
                        0x688bb2e8, 0xc8e0f6ff, 0xe6d4e8ff, 0xc8e0f6ff, 0x688bb2e8
                };
            case QUIET_BUTTON:
                return new int[]{
                        0x3a889ec0, 0x5c9db5d8, 0x7ab4c9e8, 0x5c9db5d8,
                        0x3a889ec0, 0x78b8cde8, 0x9ad0e0f8, 0x78b8cde8, 0x3a889ec0
                };
            case SHEET:
                return new int[]{
                        0x488ca2c6, 0x80b0c8ea, 0xbcd6ecff, 0x80b0c8ea,
                        0x488ca2c6, 0xd8e8f6ff, 0xf5ffffff, 0xd8e8f6ff, 0x488ca2c6
                };
            case BAR:
                return new int[]{
                        0x408ca2c6, 0x74a9c2e4, 0xa8c8def8, 0x74a9c2e4,
                        0x408ca2c6, 0xc4dcf4ff, 0xe8f4ffff, 0xc4dcf4ff, 0x408ca2c6
                };
            case CARD:
            default:
                return new int[]{
                        0x428ca2c6, 0x7caac4e6, 0xb8d6ecff, 0x9ec2d8f6,
                        0x428ca2c6, 0xdce8f4ff, 0xf2ffffff, 0xdce8f4ff, 0x428ca2c6
                };
        }
    }

    @Override
    public void draw(Canvas canvas) {
        if (rect.isEmpty()) {
            return;
        }
        ensureShaders();
        float r = corner(rect);

        bodyPaint.setAlpha(alpha);
        canvas.drawRoundRect(rect, r, r, bodyPaint);

        if (variant == Variant.SHEET) {
            int save = canvas.save();
            canvas.clipPath(clipPath);
            beamPaint.setAlpha(alpha);
            canvas.drawRect(rect, beamPaint);
            spinePaint.setAlpha(alpha);
            canvas.drawRect(rect, spinePaint);
            canvas.restoreToCount(save);
        }

        sheenPaint.setAlpha(alpha);
        canvas.drawRoundRect(rect, r, r, sheenPaint);

        rimPaint.setAlpha(alpha);
        canvas.drawRoundRect(rect, r, r, rimPaint);

        float innerR = Math.max(0f, r - (innerRect.left - rect.left));
        innerCatchPaint.setAlpha(alpha);
        canvas.drawRoundRect(innerRect, innerR, innerR, innerCatchPaint);
    }

    @Override
    public void getOutline(Outline outline) {
        if (!rect.isEmpty()) {
            outline.setRoundRect(
                    Math.round(rect.left), Math.round(rect.top),
                    Math.round(rect.right), Math.round(rect.bottom),
                    corner(rect)
            );
        } else {
            super.getOutline(outline);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alpha != alpha) {
            this.alpha = alpha;
            invalidateSelf();
        }
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        bodyPaint.setColorFilter(colorFilter);
        sheenPaint.setColorFilter(colorFilter);
        beamPaint.setColorFilter(colorFilter);
        spinePaint.setColorFilter(colorFilter);
        rimPaint.setColorFilter(colorFilter);
        innerCatchPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
