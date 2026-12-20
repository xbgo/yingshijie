package com.nworldtv.nativeapp.ui;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import java.util.EnumMap;
import java.util.Map;

public final class WifiQrGenerator {
    private static final int QR_FOREGROUND = 0xff122041;

    private WifiQrGenerator() {
    }

    public static String escapeWifiField(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace(":", "\\:")
                .replace(",", "\\,");
    }

    public static String buildWifiQrPayload(String ssid, String password) {
        String safeSsid = ssid == null ? "" : ssid;
        String safePassword = password == null ? "" : password;
        if (safeSsid.isEmpty() || safePassword.isEmpty()) {
            return "";
        }
        return "WIFI:T:WPA;S:" + escapeWifiField(safeSsid) + ";P:" + escapeWifiField(safePassword) + ";;";
    }

    public static Bitmap generateBitmap(String content, int sizePx) {
        if (content == null || content.isEmpty() || sizePx <= 0) {
            return null;
        }
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
            int width = matrix.getWidth();
            int height = matrix.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                int rowOffset = y * width;
                for (int x = 0; x < width; x++) {
                    pixels[rowOffset + x] = matrix.get(x, y) ? QR_FOREGROUND : Color.WHITE;
                }
            }
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
            return bitmap;
        } catch (Exception e) {
            return null;
        }
    }
}
