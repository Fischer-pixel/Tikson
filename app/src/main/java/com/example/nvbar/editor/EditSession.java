package com.example.nvbar.editor;

import android.graphics.Bitmap;

import java.util.ArrayList;
import java.util.List;

/** 编辑历史：支持撤销 / 重做，限制步数以控制内存 */
public final class EditSession {
    private static final int MAX_STEPS = 8;

    private final List<Bitmap> steps = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private int index = -1;
    private int savedIndex = 0;
    private Bitmap original;

    public void start(Bitmap image) {
        steps.clear();
        labels.clear();
        original = image;
        steps.add(image);
        labels.add("原图");
        index = 0;
        savedIndex = 0;
    }

    public boolean hasImage() {
        return index >= 0;
    }

    public Bitmap current() {
        return index >= 0 ? steps.get(index) : null;
    }

    public String currentLabel() {
        return index >= 0 ? labels.get(index) : "";
    }

    public Bitmap original() {
        return original;
    }

    public void push(Bitmap image, String label) {
        while (steps.size() > index + 1) {
            steps.remove(steps.size() - 1);
            labels.remove(labels.size() - 1);
        }
        steps.add(image);
        labels.add(label);
        // 原图始终保留用于对比；超出步数时丢弃最早的中间结果
        if (steps.size() > MAX_STEPS) {
            steps.remove(1);
            labels.remove(1);
            savedIndex = Math.max(-1, savedIndex - 1);
        }
        index = steps.size() - 1;
    }

    /** 替换当前步骤（例如只换抠图背景色），不新增历史 */
    public void replaceCurrent(Bitmap image) {
        if (index > 0) steps.set(index, image);
    }

    public boolean canUndo() {
        return index > 0;
    }

    public boolean canRedo() {
        return index >= 0 && index < steps.size() - 1;
    }

    public void undo() {
        if (canUndo()) index--;
    }

    public void redo() {
        if (canRedo()) index++;
    }

    public boolean isEdited() {
        return index > 0;
    }

    public boolean hasUnsavedChanges() {
        return index > 0 && index != savedIndex;
    }

    public void markSaved() {
        savedIndex = index;
    }
}
