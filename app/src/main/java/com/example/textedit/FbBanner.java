package com.example.textedit;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Nền "banner" của hộp thoại Mở file, theo kiểu QuickEdit: nền chàm #3F51B5, một tam giác tối ở góc trên trái, một dải
 * sáng chéo và mảng xanh lơ #03A9F4 cắt chéo 45° bên phải; phía trên có lớp tối dần để nối liền với thanh trạng thái.
 * Vẽ bằng mã (không dùng ảnh) nên góc chéo luôn đúng 45° ở mọi bề rộng.
 */
final class FbBanner extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int base;
    private final int dark;
    private final int cyan;
    private Shader vignette;

    /** deep = giao diện đen tuyền (AMOLED): dùng bảng màu tối hơn. */
    FbBanner(boolean deep) {
        if (deep) {
            base = 0xFF1A237E;
            dark = 0xFF0D1440;
            cyan = 0xFF0277BD;
        } else {
            base = 0xFF3F51B5;
            dark = 0xFF2C3B96;
            cyan = 0xFF03A9F4;
        }
    }

    @Override
    protected void onBoundsChange(Rect b) {
        vignette = new LinearGradient(0, b.top, 0, b.top + Math.max(1, b.height() * 0.42f), 0x73000000, 0x00000000,
                Shader.TileMode.CLAMP);
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        final float l = b.left;
        final float t = b.top;
        final float w = b.width();
        final float h = b.height();

        c.save();
        c.clipRect(b);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);

        paint.setColor(base);
        c.drawRect(b, paint);

        // Tam giác tối góc trên trái, cạnh huyền chéo 45°.
        float a = Math.min(w * 0.60f, h * 1.35f);
        path.reset();
        path.moveTo(l, t);
        path.lineTo(l + a, t);
        path.lineTo(l, t + a);
        path.close();
        paint.setColor(dark);
        c.drawPath(path, paint);

        // Dải sáng chạy chéo từ dưới trái lên trên phải.
        float s1 = w * 0.72f;
        float s2 = s1 + w * 0.20f;
        path.reset();
        path.moveTo(l + s1, t);
        path.lineTo(l + s2, t);
        path.lineTo(l + s2 - h, t + h);
        path.lineTo(l + s1 - h, t + h);
        path.close();
        paint.setColor(0x14FFFFFF);
        c.drawPath(path, paint);

        // Mảng xanh lơ bên phải, mép trái chéo 45° (xuống và sang phải).
        float x0 = w * 0.55f;
        float yEnd = Math.min(h, w - x0);
        path.reset();
        path.moveTo(l + x0, t);
        path.lineTo(l + w, t);
        path.lineTo(l + w, t + yEnd);
        if (yEnd >= h) path.lineTo(l + x0 + h, t + h);
        path.close();
        paint.setColor(cyan);
        c.drawPath(path, paint);

        // Lớp tối dần ở mép trên, nối với thanh trạng thái.
        paint.setShader(vignette);
        c.drawRect(b, paint);
        paint.setShader(null);
        c.restore();
    }

    @Override
    public void setAlpha(int alpha) { }

    @Override
    public void setColorFilter(ColorFilter colorFilter) { }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
