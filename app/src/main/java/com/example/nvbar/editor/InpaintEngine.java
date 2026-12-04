package com.example.nvbar.editor;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import org.pytorch.IValue;
import org.pytorch.MemoryFormat;
import org.pytorch.Module;
import org.pytorch.Tensor;
import org.pytorch.torchvision.TensorImageUtils;

/**
 * LaMa 局部修复：只把涂抹区域（含少量外扩）替换为模型结果，其余像素保持原图。
 */
public final class InpaintEngine {
    private static final float[] MEAN = {0f, 0f, 0f};
    private static final float[] STD = {1f, 1f, 1f};
    private static final int MAX_MODEL_SIDE = 768;
    private static final int MIN_MODEL_SIDE = 256;
    private static final int MIN_CROP_SIDE = 384;

    private InpaintEngine() {
    }

    /** @param mask 与 source 同尺寸，非 0 表示需要消除 */
    public static Bitmap inpaint(Module model, Bitmap source, byte[] mask) {
        final int imgW = source.getWidth();
        final int imgH = source.getHeight();

        Rect box = boundingBox(mask, imgW, imgH);
        if (box == null) {
            return null;
        }

        int dilate = Math.max(4, Math.round(Math.max(imgW, imgH) * 0.006f));
        Rect crop = contextCrop(box, dilate, imgW, imgH);
        int cw = crop.width();
        int ch = crop.height();

        byte[] cropMask = new byte[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(mask, (crop.top + y) * imgW + crop.left, cropMask, y * cw, cw);
        }
        float[] dilated = boxBlur(toFloat(cropMask), cw, ch, dilate);
        for (int i = 0; i < dilated.length; i++) {
            dilated[i] = dilated[i] > 0.001f ? 1f : 0f;
        }
        // 羽化半径不超过膨胀半径，保证原涂抹区域内权重恒为 1
        float[] alpha = boxBlur(dilated, cw, ch, dilate);

        Bitmap cropBmp = Bitmap.createBitmap(source, crop.left, crop.top, cw, ch);
        float scale = Math.min(1f, (float) MAX_MODEL_SIDE / Math.max(cw, ch));
        if (Math.min(cw, ch) * scale < MIN_MODEL_SIDE) {
            scale = (float) MIN_MODEL_SIDE / Math.min(cw, ch);
        }
        int mw = Math.max(8, Math.round(cw * scale / 8f) * 8);
        int mh = Math.max(8, Math.round(ch * scale / 8f) * 8);

        Bitmap modelIn = Bitmap.createScaledBitmap(cropBmp, mw, mh, true);
        Tensor imageTensor = TensorImageUtils.bitmapToFloat32Tensor(modelIn, MEAN, STD, MemoryFormat.CHANNELS_LAST);
        Tensor maskTensor = Tensor.fromBlob(resizeMaskNearest(dilated, cw, ch, mw, mh), new long[]{1, 1, mh, mw});

        Tensor out = model.forward(IValue.from(imageTensor), IValue.from(maskTensor)).toTensor();
        Bitmap modelOut = tensorToBitmap(out.getDataAsFloatArray(), mw, mh);
        Bitmap patch = Bitmap.createScaledBitmap(modelOut, cw, ch, true);

        int[] orig = new int[cw * ch];
        int[] fill = new int[cw * ch];
        cropBmp.getPixels(orig, 0, cw, 0, 0, cw, ch);
        patch.getPixels(fill, 0, cw, 0, 0, cw, ch);
        for (int i = 0; i < orig.length; i++) {
            float a = alpha[i];
            if (a <= 0f) continue;
            if (a >= 1f) {
                orig[i] = fill[i];
                continue;
            }
            int o = orig[i];
            int f = fill[i];
            int r = Math.round(Color.red(f) * a + Color.red(o) * (1 - a));
            int g = Math.round(Color.green(f) * a + Color.green(o) * (1 - a));
            int b = Math.round(Color.blue(f) * a + Color.blue(o) * (1 - a));
            orig[i] = Color.rgb(r, g, b);
        }

        Bitmap result = source.copy(Bitmap.Config.ARGB_8888, true);
        result.setPixels(orig, 0, cw, crop.left, crop.top, cw, ch);
        return result;
    }

    private static Rect boundingBox(byte[] mask, int w, int h) {
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if (mask[row + x] != 0) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        return maxX < 0 ? null : new Rect(minX, minY, maxX + 1, maxY + 1);
    }

    /** 在涂抹框四周留出足够的背景，让模型参考周边纹理 */
    private static Rect contextCrop(Rect box, int dilate, int w, int h) {
        int margin = Math.max(64, Math.round(Math.max(box.width(), box.height()) * 0.6f)) + dilate * 2;
        int cx = box.centerX();
        int cy = box.centerY();
        int halfW = Math.max(box.width() / 2 + margin, MIN_CROP_SIDE / 2);
        int halfH = Math.max(box.height() / 2 + margin, MIN_CROP_SIDE / 2);
        int left = cx - halfW, right = cx + halfW, top = cy - halfH, bottom = cy + halfH;
        // 超出边界时整体平移，而不是简单截断，尽量保持上下文大小
        if (left < 0) { right -= left; left = 0; }
        if (top < 0) { bottom -= top; top = 0; }
        if (right > w) { left -= right - w; right = w; }
        if (bottom > h) { top -= bottom - h; bottom = h; }
        return new Rect(Math.max(0, left), Math.max(0, top), Math.min(w, right), Math.min(h, bottom));
    }

    private static float[] toFloat(byte[] mask) {
        float[] f = new float[mask.length];
        for (int i = 0; i < mask.length; i++) f[i] = mask[i] != 0 ? 1f : 0f;
        return f;
    }

    /** 三次可分离均值模糊，近似高斯 */
    static float[] boxBlur(float[] src, int w, int h, int radius) {
        int r = Math.max(1, radius / 2);
        float[] a = src.clone();
        float[] b = new float[a.length];
        for (int pass = 0; pass < 3; pass++) {
            blurH(a, b, w, h, r);
            blurV(b, a, w, h, r);
        }
        return a;
    }

    private static void blurH(float[] in, float[] out, int w, int h, int r) {
        float norm = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float acc = 0;
            for (int x = -r; x <= r; x++) acc += in[row + clampI(x, w)];
            for (int x = 0; x < w; x++) {
                out[row + x] = acc * norm;
                acc += in[row + clampI(x + r + 1, w)] - in[row + clampI(x - r, w)];
            }
        }
    }

    private static void blurV(float[] in, float[] out, int w, int h, int r) {
        float norm = 1f / (2 * r + 1);
        for (int x = 0; x < w; x++) {
            float acc = 0;
            for (int y = -r; y <= r; y++) acc += in[clampI(y, h) * w + x];
            for (int y = 0; y < h; y++) {
                out[y * w + x] = acc * norm;
                acc += in[clampI(y + r + 1, h) * w + x] - in[clampI(y - r, h) * w + x];
            }
        }
    }

    private static int clampI(int v, int n) {
        return v < 0 ? 0 : (v >= n ? n - 1 : v);
    }

    private static int[] resizeMaskNearest(float[] mask, int w, int h, int nw, int nh) {
        int[] out = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            int sy = Math.min(h - 1, y * h / nh);
            for (int x = 0; x < nw; x++) {
                int sx = Math.min(w - 1, x * w / nw);
                out[y * nw + x] = mask[sy * w + sx] > 0.5f ? 1 : 0;
            }
        }
        return out;
    }

    /** 输出可能是 0~1 或 0~255，按实际值域换算并截断，避免 min-max 拉伸造成整体偏色 */
    private static Bitmap tensorToBitmap(float[] chw, int w, int h) {
        float max = 0f;
        for (float v : chw) if (v > max) max = v;
        float k = max > 1.5f ? 1f : 255f;
        int plane = w * h;
        int[] px = new int[plane];
        for (int i = 0; i < plane; i++) {
            int r = clamp255(chw[i] * k);
            int g = clamp255(chw[i + plane] * k);
            int b = clamp255(chw[i + 2 * plane] * k);
            px[i] = Color.rgb(r, g, b);
        }
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.setPixels(px, 0, w, 0, 0, w, h);
        return bmp;
    }

    private static int clamp255(float v) {
        int i = Math.round(v);
        return i < 0 ? 0 : (i > 255 ? 255 : i);
    }
}
