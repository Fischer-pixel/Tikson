package com.example.nvbar.editor;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/** 透明背景常用的棋盘格 */
public class CheckerDrawable extends Drawable {
    private final Paint paint = new Paint();

    public CheckerDrawable(int cellPx, int light, int dark) {
        Bitmap tile = Bitmap.createBitmap(cellPx * 2, cellPx * 2, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(tile);
        Paint p = new Paint();
        p.setColor(light);
        c.drawRect(0, 0, cellPx * 2, cellPx * 2, p);
        p.setColor(dark);
        c.drawRect(0, 0, cellPx, cellPx, p);
        c.drawRect(cellPx, cellPx, cellPx * 2, cellPx * 2, p);
        paint.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        canvas.drawRect(getBounds(), paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
