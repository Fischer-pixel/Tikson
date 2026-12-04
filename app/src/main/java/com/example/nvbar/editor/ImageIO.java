package com.example.nvbar.editor;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class ImageIO {
    /** 编辑用的最大长边：兼顾清晰度与推理速度、内存 */
    public static final int MAX_EDIT_SIDE = 2048;
    public static final String ALBUM = "Tikson";

    private ImageIO() {
    }

    public static Bitmap decode(Context context, Uri uri) throws IOException {
        ContentResolver cr = context.getContentResolver();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("无法识别的图片格式");

        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDIT_SIDE) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp;
        try (InputStream in = cr.openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bmp == null) throw new IOException("图片读取失败");

        int rotate = 0;
        try (InputStream in = cr.openInputStream(uri)) {
            if (in != null) {
                int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) rotate = 90;
                else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotate = 180;
                else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotate = 270;
            }
        } catch (IOException ignored) {
            // 没有 EXIF 信息时按原方向处理
        }

        Matrix m = new Matrix();
        float scale = Math.min(1f, (float) MAX_EDIT_SIDE / Math.max(bmp.getWidth(), bmp.getHeight()));
        m.postScale(scale, scale);
        m.postRotate(rotate);
        Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        return out.getConfig() == Bitmap.Config.ARGB_8888 && out.isMutable() ? out : out.copy(Bitmap.Config.ARGB_8888, true);
    }

    private static String fileName(Bitmap bmp) {
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date());
        return "Tikson_" + ts + (bmp.hasAlpha() ? ".png" : ".jpg");
    }

    private static void compress(Bitmap bmp, OutputStream os) throws IOException {
        boolean ok = bmp.hasAlpha()
                ? bmp.compress(Bitmap.CompressFormat.PNG, 100, os)
                : bmp.compress(Bitmap.CompressFormat.JPEG, 95, os);
        if (!ok) throw new IOException("图片编码失败");
    }

    /** 保存到 Pictures/Tikson，透明图存 PNG，其余存 JPEG */
    public static Uri saveToGallery(Context context, Bitmap bmp) throws IOException {
        String name = fileName(bmp);
        String mime = bmp.hasAlpha() ? "image/png" : "image/jpeg";
        ContentResolver cr = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Images.Media.MIME_TYPE, mime);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM);
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM);
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建相册目录");
            values.put(MediaStore.Images.Media.DATA, new File(dir, name).getAbsolutePath());
        }
        Uri uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("无法写入相册");
        try (OutputStream os = cr.openOutputStream(uri)) {
            if (os == null) throw new IOException("无法写入相册");
            compress(bmp, os);
        } catch (IOException e) {
            cr.delete(uri, null, null);
            throw e;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            cr.update(uri, values, null, null);
        }
        return uri;
    }

    /** 写入缓存目录并返回可分享的 content:// 地址 */
    public static Uri writeForShare(Context context, Bitmap bmp) throws IOException {
        File dir = new File(context.getCacheDir(), "shared");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建缓存目录");
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        File file = new File(dir, fileName(bmp));
        try (OutputStream os = new FileOutputStream(file)) {
            compress(bmp, os);
        }
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }
}
