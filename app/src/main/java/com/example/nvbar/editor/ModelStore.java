package com.example.nvbar.editor;

import android.content.Context;

import com.example.nvbar.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 模型权重不随 APK 打包，首次使用时从 GitHub Release 下载；.param 结构文件仍留在 assets。
 */
public final class ModelStore {
    public static final String LAMA = "big-lama.torchscripts";
    public static final String U2NET = "u2net-opt.bin";
    public static final String U2NETP = "u2netp-opt.bin";
    public static final String SR_GENERAL = "realesr-general-x4.bin";
    public static final String SR_X4 = "realesrgan-x4.bin";
    public static final String SR_ANIME = "realesrgan-anime-x4.bin";

    private static final String RELEASE =
            "https://github.com/Fischer-pixel/Tikson/releases/download/1.0.0/";
    /** 直连 GitHub Release 在部分网络下会超时，失败后自动改走镜像 */
    private static final String[] MIRRORS = {"https://gh-proxy.com/", "https://ghproxy.net/"};

    private static final Map<String, Entry> REGISTRY = new HashMap<>();

    static {
        put(LAMA, 205786876L, "70ad220d6dca117d615566b10e59a07662a753566fdfcb7046a605fea7783d16", R.string.model_lama);
        put(U2NET, 87991428L, "7adee4a41e74eaeb700b817ddae0ebe673c31e42a5631aadda17f1570b8ab110", R.string.model_u2net);
        put(U2NETP, 2257156L, "e9cbc6a779f02490ac16ef87e6b800d3b8dc29fe8cd65226318c089c5d21fd2e", R.string.model_u2netp);
        put(SR_GENERAL, 2435272L, "01450f4a79b81c0f1f3eeefc31121167886125c25e41a6d4773e8ec8062528a1", R.string.model_sr_general);
        put(SR_X4, 66793352L, "809511af01a5306207ba257bf5b45d8bc6ae9b75ab853236dee39996b259b82e", R.string.model_sr_x4);
        put(SR_ANIME, 8943500L, "d34af9be9918d02e2973d9e62eee4aeb35bcc5faf206463be04cb1b4d53d5f03", R.string.model_sr_anime);
    }

    private ModelStore() {
    }

    private static final class Entry {
        final long size;
        final String sha256;
        final int labelRes;

        Entry(long size, String sha256, int labelRes) {
            this.size = size;
            this.sha256 = sha256;
            this.labelRes = labelRes;
        }
    }

    private static void put(String name, long size, String sha256, int labelRes) {
        REGISTRY.put(name, new Entry(size, sha256, labelRes));
    }

    public static boolean isReady(Context context, String name) {
        Entry e = REGISTRY.get(name);
        return e != null && new File(dir(context), name).length() == e.size;
    }

    /** 抠图面板的精度选项：0 精细，1 快速 */
    public static String u2netKey(int modelId) {
        return modelId == 1 ? U2NETP : U2NET;
    }

    /** 高清面板的画面类型：0 通用，1 细节优先，2 动漫插画 */
    public static String srKey(int modelId) {
        if (modelId == 1) return SR_X4;
        if (modelId == 2) return SR_ANIME;
        return SR_GENERAL;
    }

    /** 供下载确认弹窗展示，例如「消除模型 · 196 MB」 */
    public static String describe(Context context, String name) {
        Entry e = REGISTRY.get(name);
        if (e == null) return name;
        return context.getString(e.labelRes) + " · " + mb(e.size) + " MB";
    }

    /**
     * 返回可直接加载的权重文件路径；缺失时下载并校验。调用前必须已经取得用户同意。
     */
    public static String acquire(Context context, String name, ModelHub.Progress progress) throws IOException {
        Entry e = REGISTRY.get(name);
        if (e == null) throw new IOException("未知模型：" + name);
        File target = new File(dir(context), name);
        if (isReady(context, name)) return target.getAbsolutePath();

        String label = context.getString(e.labelRes);
        File part = new File(dir(context), name + ".part");
        IOException last = new IOException("下载失败");
        for (String base : sources()) {
            try {
                fetch(base + name, part, e, label, progress);
                Files.move(part.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return target.getAbsolutePath();
            } catch (IOException ex) {
                last = ex;
            }
        }
        throw last;
    }

    private static String[] sources() {
        String[] all = new String[MIRRORS.length + 1];
        all[0] = RELEASE;
        for (int i = 0; i < MIRRORS.length; i++) all[i + 1] = MIRRORS[i] + RELEASE;
        return all;
    }

    private static File dir(Context context) {
        File d = new File(context.getNoBackupFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static void fetch(String url, File part, Entry e, String label, ModelHub.Progress progress)
            throws IOException {
        long have = part.length();
        if (have > e.size) {
            part.delete();
            have = 0;
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(20_000);
        conn.setRequestProperty("User-Agent", "Tikson/1.0");
        if (have > 0) conn.setRequestProperty("Range", "bytes=" + have + "-");
        try {
            int code = conn.getResponseCode();
            boolean append = code == HttpURLConnection.HTTP_PARTIAL && have > 0;
            if (code != HttpURLConnection.HTTP_OK && !append) throw new IOException("HTTP " + code);
            if (!append) have = 0;

            int lastPercent = -1;
            try (InputStream in = conn.getInputStream();
                 OutputStream out = new FileOutputStream(part, append)) {
                byte[] buf = new byte[64 * 1024];
                long done = have;
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    done += n;
                    int percent = (int) (done * 100 / e.size);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        progress.update("正在下载" + label + " " + mb(done) + "/" + mb(e.size) + " MB", percent);
                    }
                }
                out.flush();
            }
        } finally {
            conn.disconnect();
        }

        if (part.length() != e.size) throw new IOException("下载不完整");
        if (!sha256(part).equals(e.sha256)) {
            part.delete();
            throw new IOException("模型校验失败");
        }
    }

    private static String sha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
        try (InputStream in = Files.newInputStream(file.toPath())) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) digest.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : digest.digest()) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    private static String mb(long bytes) {
        float v = bytes / 1048576f;
        return String.format(Locale.CHINA, v < 10 ? "%.1f" : "%.0f", v);
    }
}