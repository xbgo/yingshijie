package com.nworldtv.nativeapp.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Crisp 1.6dp monochrome stroke icons matching the crystal-glass aesthetic. */
public final class CrystalIcons {
    public enum Kind {
        WIFI,
        CAST,
        DEVICE,
        KEY,
        NETWORK,
        CLOSE
    }

    private CrystalIcons() {
    }

    public static Drawable wifi(float density, int color) {
        return new StrokeIconDrawable(Kind.WIFI, density, color);
    }

    public static Drawable cast(float density, int color) {
        return new StrokeIconDrawable(Kind.CAST, density, color);
    }

    public static Drawable device(float density, int color) {
        return new StrokeIconDrawable(Kind.DEVICE, density, color);
    }

    public static Drawable key(float density, int color) {
        return new StrokeIconDrawable(Kind.KEY, density, color);
    }

    public static Drawable network(float density, int color) {
        return new StrokeIconDrawable(Kind.NETWORK, density, color);
    }

    public static Drawable close(float density, int color) {
        return new StrokeIconDrawable(Kind.CLOSE, density, color);
    }

    private static final class StrokeIconDrawable extends Drawable {
        private final Kind kind;
        private final float density;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final Path path = new Path();

        StrokeIconDrawable(Kind kind, float density, int color) {
            this.kind = kind;
            this.density = density;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            if (s <= 0f) {
                return;
            }
            float ox = b.left + (b.width() - s) * 0.5f;
            float oy = b.top + (b.height() - s) * 0.5f;
            stroke.setStrokeWidth(Math.max(1.2f, Math.min(1.85f * density, s * 0.082f)));

            switch (kind) {
                case WIFI:
                    drawWifi(canvas, ox, oy, s);
                    break;
                case CAST:
                    drawCast(canvas, ox, oy, s);
                    break;
                case DEVICE:
                    drawDevice(canvas, ox, oy, s);
                    break;
                case KEY:
                    drawKey(canvas, ox, oy, s);
                    break;
                case NETWORK:
                    drawNetwork(canvas, ox, oy, s);
                    break;
                case CLOSE:
                    drawClose(canvas, ox, oy, s);
                    break;
            }
        }

        private void drawWifi(Canvas canvas, float ox, float oy, float s) {
            float cx = ox + s * 0.5f;
            float cy = oy + s * 0.78f;
            float[] radii = {s * 0.58f, s * 0.39f, s * 0.21f};
            for (float r : radii) {
                box.set(cx - r, cy - r, cx + r, cy + r);
                canvas.drawArc(box, 224f, 92f, false, stroke);
            }
            canvas.drawCircle(cx, cy, Math.max(1.6f, s * 0.055f), fill);
        }

        private void drawCast(Canvas canvas, float ox, float oy, float s) {
            path.rewind();
            float l = ox + s * 0.12f;
            float t = oy + s * 0.20f;
            float r = ox + s * 0.88f;
            float b = oy + s * 0.80f;
            float cr = s * 0.10f;
            // Open frame leaving bottom-left clear for cast waves.
            path.moveTo(l, t + s * 0.18f);
            path.lineTo(l, t + cr);
            path.quadTo(l, t, l + cr, t);
            path.lineTo(r - cr, t);
            path.quadTo(r, t, r, t + cr);
            path.lineTo(r, b - cr);
            path.quadTo(r, b, r - cr, b);
            path.lineTo(l + s * 0.44f, b);
            canvas.drawPath(path, stroke);

            float wx = l;
            float wy = b;
            float[] radii = {s * 0.32f, s * 0.18f};
            for (float rad : radii) {
                box.set(wx - rad, wy - rad, wx + rad, wy + rad);
                canvas.drawArc(box, 270f, 90f, false, stroke);
            }
            canvas.drawCircle(wx + s * 0.03f, wy - s * 0.03f, Math.max(1.4f, s * 0.048f), fill);
        }

        private void drawDevice(Canvas canvas, float ox, float oy, float s) {
            box.set(ox + s * 0.10f, oy + s * 0.19f, ox + s * 0.90f, oy + s * 0.72f);
            float cr = s * 0.10f;
            canvas.drawRoundRect(box, cr, cr, stroke);

            float baseY = oy + s * 0.84f;
            canvas.drawLine(ox + s * 0.34f, baseY, ox + s * 0.66f, baseY, stroke);
            canvas.drawLine(ox + s * 0.50f, oy + s * 0.72f, ox + s * 0.50f, baseY, stroke);

            // Subtle play triangle inside screen
            path.rewind();
            path.moveTo(ox + s * 0.44f, oy + s * 0.36f);
            path.lineTo(ox + s * 0.61f, oy + s * 0.455f);
            path.lineTo(ox + s * 0.44f, oy + s * 0.55f);
            path.close();
            canvas.drawPath(path, stroke);
        }

        private void drawKey(Canvas canvas, float ox, float oy, float s) {
            float headX = ox + s * 0.34f;
            float headY = oy + s * 0.64f;
            float headR = s * 0.19f;
            canvas.drawCircle(headX, headY, headR, stroke);

            float sx = headX + headR * 0.707f;
            float sy = headY - headR * 0.707f;
            float ex = ox + s * 0.82f;
            float ey = oy + s * 0.18f;
            canvas.drawLine(sx, sy, ex, ey, stroke);

            // Teeth
            float t1x = ox + s * 0.72f;
            float t1y = oy + s * 0.28f;
            canvas.drawLine(t1x, t1y, t1x + s * 0.10f, t1y + s * 0.10f, stroke);
            float t2x = ox + s * 0.60f;
            float t2y = oy + s * 0.40f;
            canvas.drawLine(t2x, t2y, t2x + s * 0.08f, t2y + s * 0.08f, stroke);
        }

        private void drawNetwork(Canvas canvas, float ox, float oy, float s) {
            float cx = ox + s * 0.5f;
            float cy = oy + s * 0.5f;
            float r = s * 0.36f;
            canvas.drawCircle(cx, cy, r, stroke);
            box.set(cx - r * 0.46f, cy - r, cx + r * 0.46f, cy + r);
            canvas.drawOval(box, stroke);
            canvas.drawLine(cx - r, cy, cx + r, cy, stroke);
        }

        private void drawClose(Canvas canvas, float ox, float oy, float s) {
            float m = s * 0.26f;
            canvas.drawLine(ox + m, oy + m, ox + s - m, oy + s - m, stroke);
            canvas.drawLine(ox + s - m, oy + m, ox + m, oy + s - m, stroke);
        }

        @Override
        public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
            fill.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            stroke.setColorFilter(colorFilter);
            fill.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
