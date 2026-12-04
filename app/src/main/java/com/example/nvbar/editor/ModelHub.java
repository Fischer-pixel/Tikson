package com.example.nvbar.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

import com.example.nvbar.DetectNcnn;

import org.pytorch.Module;

import java.io.IOException;

/**
 * 统一管理三个模型的懒加载与推理。所有方法都应在后台线程调用。
 */
public final class ModelHub {
    public interface Progress {
        void update(String text, int percent);
    }

    public static final int SR_SCALE = 4;
    /** 超分输入长边上限：输出最多 4096 像素，避免内存溢出 */
    public static final int SR_MAX_INPUT_SIDE = 1024;
    private static final int SR_TILE = 160;
    private static final int SR_PAD = 12;

    private static ModelHub instance;

    private final Context app;
    private final DetectNcnn ncnn = new DetectNcnn();
    private Module lama;
    private int u2netId = -1;
    private int ganId = -1;

    private ModelHub(Context context) {
        app = context.getApplicationContext();
    }

    public static synchronized ModelHub get(Context context) {
        if (instance == null) instance = new ModelHub(context);
        return instance;
    }

    public synchronized Bitmap erase(Bitmap source, byte[] mask, Progress p) throws IOException {
        if (lama == null) {
            p.update("正在准备消除模型…", -1);
            lama = Module.load(ModelStore.acquire(app, ModelStore.LAMA, p));
        }
        p.update("正在消除…", -1);
        return InpaintEngine.inpaint(lama, source, mask);
    }

    /** @return 带软边透明度的抠图结果 */
    public synchronized Bitmap cutout(Bitmap source, int modelId, Progress p) throws IOException {
        if (u2netId != modelId) {
            p.update("正在准备抠图模型…", -1);
            String bin = ModelStore.acquire(app, ModelStore.u2netKey(modelId), p);
            if (!ncnn.U2netInit(app.getAssets(), modelId, bin)) throw new IllegalStateException("抠图模型加载失败");
            u2netId = modelId;
        }
        p.update("正在识别主体…", -1);
        Bitmap in = source.copy(Bitmap.Config.ARGB_8888, false);
        Bitmap mask = Bitmap.createBitmap(in.getWidth(), in.getHeight(), Bitmap.Config.ARGB_8888);
        ncnn.U2netInfer(in, mask);

        Bitmap out = in.copy(Bitmap.Config.ARGB_8888, true);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        new Canvas(out).drawBitmap(mask, 0, 0, paint);
        out.setHasAlpha(true);
        return out;
    }

    /** 分块推理，任意尺寸都不会一次性占满内存 */
    public synchronized Bitmap enhance(Bitmap source, int modelId, Progress p) throws IOException {
        if (ganId != modelId) {
            p.update("正在准备高清模型…", -1);
            String bin = ModelStore.acquire(app, ModelStore.srKey(modelId), p);
            if (!ncnn.GanInit(app.getAssets(), modelId, bin)) throw new IllegalStateException("高清模型加载失败");
            ganId = modelId;
        }
        Bitmap src = fitForEnhance(source);
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w * SR_SCALE, h * SR_SCALE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        int cols = (w + SR_TILE - 1) / SR_TILE;
        int rows = (h + SR_TILE - 1) / SR_TILE;
        int total = cols * rows;
        int done = 0;
        for (int ty = 0; ty < rows; ty++) {
            for (int tx = 0; tx < cols; tx++) {
                p.update("正在变清晰 " + (done + 1) + "/" + total, done * 100 / total);
                int x0 = tx * SR_TILE, y0 = ty * SR_TILE;
                int x1 = Math.min(w, x0 + SR_TILE), y1 = Math.min(h, y0 + SR_TILE);
                int px0 = Math.max(0, x0 - SR_PAD), py0 = Math.max(0, y0 - SR_PAD);
                int px1 = Math.min(w, x1 + SR_PAD), py1 = Math.min(h, y1 + SR_PAD);

                Bitmap tile = Bitmap.createBitmap(src, px0, py0, px1 - px0, py1 - py0).copy(Bitmap.Config.ARGB_8888, false);
                Bitmap tileOut = Bitmap.createBitmap(tile.getWidth() * SR_SCALE, tile.getHeight() * SR_SCALE, Bitmap.Config.ARGB_8888);
                ncnn.GanInfer(tile, tileOut);

                // 只保留去掉重叠边的中心部分，避免块与块之间出现接缝
                int sx = (x0 - px0) * SR_SCALE, sy = (y0 - py0) * SR_SCALE;
                Bitmap core = Bitmap.createBitmap(tileOut, sx, sy, (x1 - x0) * SR_SCALE, (y1 - y0) * SR_SCALE);
                canvas.drawBitmap(core, x0 * SR_SCALE, y0 * SR_SCALE, null);
                tile.recycle();
                tileOut.recycle();
                done++;
            }
        }
        p.update("正在变清晰 " + total + "/" + total, 100);
        if (src.hasAlpha()) {
            Bitmap alpha = Bitmap.createScaledBitmap(src.extractAlpha(), out.getWidth(), out.getHeight(), true);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            canvas.drawBitmap(alpha, 0, 0, paint);
            out.setHasAlpha(true);
        } else {
            out.setHasAlpha(false);
        }
        return out;
    }

    public static Bitmap fitForEnhance(Bitmap source) {
        int longSide = Math.max(source.getWidth(), source.getHeight());
        if (longSide <= SR_MAX_INPUT_SIDE) return source;
        float s = (float) SR_MAX_INPUT_SIDE / longSide;
        return Bitmap.createScaledBitmap(source, Math.round(source.getWidth() * s), Math.round(source.getHeight() * s), true);
    }
}
