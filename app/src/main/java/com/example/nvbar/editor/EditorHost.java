package com.example.nvbar.editor;

import android.graphics.Bitmap;

import androidx.annotation.Nullable;

/** 工具面板与编辑器宿主之间的约定 */
public interface EditorHost {
    interface Job {
        Bitmap run(ModelHub.Progress progress) throws Exception;
    }

    interface Callback {
        void onResult(Bitmap result);
    }

    boolean hasImage();

    Bitmap currentImage();

    /** @return 涂抹遮罩，与当前图片同尺寸；没有笔迹时返回 null */
    @Nullable
    byte[] strokeMask();

    void undoStroke();

    void clearStrokes();

    void setBrushSize(float size);

    void setBrushEnabled(boolean enabled);

    void pickImage();

    /** @param modelKey 本次任务需要的权重文件，缺失时先向用户确认下载 */
    void runJob(String modelKey, String doneLabel, String doneToast, Job job, @Nullable Callback callback);

    void replaceCurrent(Bitmap image);

    void setOnImageChangedListener(@Nullable Runnable listener);
}
