package ru.oneme.mirror;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

public final class QrUtil {
    private QrUtil() {}

    public static Bitmap encode(String content, int size) throws Exception {
        BitMatrix m = new MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, size, size);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                bmp.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            }
        }
        return bmp;
    }
}
