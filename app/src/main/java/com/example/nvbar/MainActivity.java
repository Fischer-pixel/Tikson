package com.example.nvbar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.nvbar.databinding.ActivityMainBinding;
import com.example.nvbar.editor.CheckerDrawable;
import com.example.nvbar.editor.EditSession;
import com.example.nvbar.editor.EditorHost;
import com.example.nvbar.editor.ImageIO;
import com.example.nvbar.editor.ModelStore;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.hzw.doodle.DoodleColor;
import cn.hzw.doodle.DoodleOnTouchGestureListener;
import cn.hzw.doodle.DoodlePen;
import cn.hzw.doodle.DoodleShape;
import cn.hzw.doodle.DoodleTouchDetector;
import cn.hzw.doodle.DoodleView;
import cn.hzw.doodle.IDoodleListener;
import cn.hzw.doodle.core.IDoodle;
import cn.hzw.doodle.core.IDoodleItem;

public class MainActivity extends AppCompatActivity implements EditorHost {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final EditSession session = new EditSession();

    private ActivityMainBinding binding;
    private DoodleView doodle;
    private float brushSize = 20f;
    private boolean brushEnabled = true;
    private boolean busy;
    @Nullable
    private Runnable imageChangedListener;
    @Nullable
    private Runnable afterSave;

    private final ActivityResultLauncher<PickVisualMediaRequest> picker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) openImage(uri);
            });

    private final ActivityResultLauncher<String> storagePermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) save();
                else toast(getString(R.string.storage_denied));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        NavHostFragment host = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment_activity_main);
        NavController nav = host.getNavController();
        NavigationUI.setupWithNavController(binding.navView, nav);

        binding.btnOpen.setOnClickListener(v -> pickImage());
        binding.btnEmptyPick.setOnClickListener(v -> pickImage());
        binding.btnUndo.setOnClickListener(v -> {
            session.undo();
            onImageChanged();
        });
        binding.btnRedo.setOnClickListener(v -> {
            session.redo();
            onImageChanged();
        });
        binding.btnSave.setOnClickListener(v -> requestSave());
        binding.btnShare.setOnClickListener(v -> share());
        setupCompare();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (busy) return;
                confirmDiscard(() -> finish());
            }
        });
        onImageChanged();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdownNow();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupCompare() {
        binding.btnCompare.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    binding.compareView.setImageBitmap(withChecker(session.original()));
                    binding.compareView.setVisibility(View.VISIBLE);
                    binding.compareBadge.setVisibility(View.VISIBLE);
                    v.setPressed(true);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    binding.compareView.setVisibility(View.GONE);
                    binding.compareBadge.setVisibility(View.GONE);
                    v.setPressed(false);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                    return true;
                default:
                    return true;
            }
        });
    }

    // ---------------- 图片打开 / 画布 ----------------

    @Override
    public void pickImage() {
        if (busy) return;
        confirmDiscard(() -> picker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));
    }

    private void openImage(Uri uri) {
        setBusy(true, "正在打开图片…", -1);
        worker.execute(() -> {
            try {
                Bitmap bmp = ImageIO.decode(this, uri);
                main.post(() -> {
                    setBusy(false, null, -1);
                    session.start(bmp);
                    onImageChanged();
                });
            } catch (Throwable t) {
                main.post(() -> {
                    setBusy(false, null, -1);
                    toast(getString(R.string.open_failed, describe(t)));
                });
            }
        });
    }

    private void onImageChanged() {
        boolean has = session.hasImage();
        binding.emptyState.setVisibility(has ? View.GONE : View.VISIBLE);
        binding.doodleContainer.removeAllViews();
        doodle = null;
        if (has) buildDoodle(session.current());

        binding.title.setText(has && session.isEdited() ? session.currentLabel() : getString(R.string.app_name));
        binding.btnUndo.setEnabled(session.canUndo());
        binding.btnRedo.setEnabled(session.canRedo());
        binding.btnSave.setEnabled(has);
        binding.btnShare.setEnabled(has);
        binding.btnCompare.setVisibility(session.isEdited() ? View.VISIBLE : View.GONE);
        if (imageChangedListener != null) imageChangedListener.run();
    }

    private void buildDoodle(Bitmap image) {
        doodle = new DoodleView(this, withChecker(image), new IDoodleListener() {
            @Override
            public void onSaved(IDoodle d, Bitmap bitmap, Runnable callback) {
            }

            @Override
            public void onReady(IDoodle d) {
                d.setSize(brushSize * d.getUnitSize());
            }
        });
        DoodleOnTouchGestureListener gestures = new DoodleOnTouchGestureListener(doodle, null);
        doodle.setDefaultTouchDetector(new DoodleTouchDetector(this, gestures));
        doodle.setPen(DoodlePen.BRUSH);
        doodle.setShape(DoodleShape.HAND_WRITE);
        doodle.setColor(new DoodleColor(ContextCompat.getColor(this, R.color.brush)));
        binding.doodleContainer.addView(doodle);
        binding.doodleContainer.setTouchEnabled(brushEnabled);
    }

    /** 透明图片在棋盘格上展示；不改变真正参与处理的图片 */
    private Bitmap withChecker(Bitmap image) {
        if (image == null || !image.hasAlpha()) return image;
        Bitmap out = Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        CheckerDrawable checker = new CheckerDrawable(Math.max(8, image.getWidth() / 40),
                ContextCompat.getColor(this, R.color.checker_light),
                ContextCompat.getColor(this, R.color.checker_dark));
        checker.setBounds(0, 0, out.getWidth(), out.getHeight());
        checker.draw(c);
        c.drawBitmap(image, 0, 0, null);
        return out;
    }

    // ---------------- EditorHost ----------------

    @Override
    public boolean hasImage() {
        return session.hasImage();
    }

    @Override
    public Bitmap currentImage() {
        return session.current();
    }

    @Nullable
    @Override
    public byte[] strokeMask() {
        if (doodle == null) return null;
        List<IDoodleItem> items = doodle.getAllItem();
        if (items.isEmpty()) return null;
        Bitmap image = session.current();
        int w = image.getWidth(), h = image.getHeight();
        Bitmap layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(layer);
        for (IDoodleItem item : items) item.draw(c);
        int[] px = new int[w * h];
        layer.getPixels(px, 0, w, 0, 0, w, h);
        layer.recycle();
        byte[] mask = new byte[w * h];
        boolean any = false;
        for (int i = 0; i < px.length; i++) {
            if (Color.alpha(px[i]) > 0) {
                mask[i] = 1;
                any = true;
            }
        }
        return any ? mask : null;
    }

    @Override
    public void undoStroke() {
        if (doodle != null) doodle.undo();
    }

    @Override
    public void clearStrokes() {
        if (doodle != null) doodle.clear();
    }

    @Override
    public void setBrushSize(float size) {
        brushSize = size;
        if (doodle != null) doodle.setSize(size * doodle.getUnitSize());
    }

    @Override
    public void setBrushEnabled(boolean enabled) {
        brushEnabled = enabled;
        binding.doodleContainer.setTouchEnabled(enabled);
        // 切到其他工具时笔迹没有意义，避免带入下一步
        if (!enabled) clearStrokes();
    }

    @Override
    public void runJob(String modelKey, String doneLabel, String doneToast, Job job, @Nullable Callback callback) {
        if (busy) return;
        if (!session.hasImage()) {
            toast(getString(R.string.need_image));
            pickImage();
            return;
        }
        if (ModelStore.isReady(this, modelKey)) {
            startJob(doneLabel, doneToast, job, callback);
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.download_title)
                .setMessage(getString(R.string.download_message, ModelStore.describe(this, modelKey)))
                .setPositiveButton(R.string.download_confirm, (d, w) -> startJob(doneLabel, doneToast, job, callback))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void startJob(String doneLabel, String doneToast, Job job, @Nullable Callback callback) {
        setBusy(true, "准备中…", -1);
        worker.execute(() -> {
            try {
                Bitmap result = job.run((text, percent) -> main.post(() -> setBusy(true, text, percent)));
                main.post(() -> {
                    setBusy(false, null, -1);
                    if (result == null) return;
                    session.push(result, doneLabel);
                    onImageChanged();
                    if (callback != null) callback.onResult(result);
                    Snackbar.make(binding.root, doneToast, Snackbar.LENGTH_LONG)
                            .setAnchorView(binding.navHostFragmentActivityMain)
                            .setAction(R.string.action_undo, v -> {
                                session.undo();
                                onImageChanged();
                            })
                            .show();
                });
            } catch (Throwable t) {
                main.post(() -> {
                    setBusy(false, null, -1);
                    toast(getString(R.string.task_failed, describe(t)));
                });
            }
        });
    }

    @Override
    public void replaceCurrent(Bitmap image) {
        session.replaceCurrent(image);
        onImageChanged();
    }

    @Override
    public void setOnImageChangedListener(@Nullable Runnable listener) {
        imageChangedListener = listener;
    }

    // ---------------- 保存 / 分享 ----------------

    private void requestSave() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        save();
    }

    private void save() {
        Bitmap image = session.current();
        if (image == null || busy) return;
        setBusy(true, "正在保存…", -1);
        worker.execute(() -> {
            try {
                ImageIO.saveToGallery(this, image);
                main.post(() -> {
                    setBusy(false, null, -1);
                    session.markSaved();
                    Snackbar.make(binding.root, R.string.saved_to_album, Snackbar.LENGTH_LONG)
                            .setAnchorView(binding.navHostFragmentActivityMain)
                            .setAction(R.string.action_share, v -> share())
                            .show();
                    if (afterSave != null) {
                        Runnable r = afterSave;
                        afterSave = null;
                        r.run();
                    }
                });
            } catch (Throwable t) {
                main.post(() -> {
                    setBusy(false, null, -1);
                    afterSave = null;
                    toast(getString(R.string.save_failed, describe(t)));
                });
            }
        });
    }

    private void share() {
        Bitmap image = session.current();
        if (image == null || busy) return;
        setBusy(true, "正在准备分享…", -1);
        worker.execute(() -> {
            try {
                Uri uri = ImageIO.writeForShare(this, image);
                main.post(() -> {
                    setBusy(false, null, -1);
                    Intent send = new Intent(Intent.ACTION_SEND)
                            .setType(image.hasAlpha() ? "image/png" : "image/jpeg")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, getString(R.string.share_title)));
                });
            } catch (Throwable t) {
                main.post(() -> {
                    setBusy(false, null, -1);
                    toast(getString(R.string.task_failed, describe(t)));
                });
            }
        });
    }

    // ---------------- 通用 ----------------

    private void confirmDiscard(Runnable proceed) {
        if (!session.hasUnsavedChanges()) {
            proceed.run();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.discard_title)
                .setMessage(R.string.discard_message)
                .setPositiveButton(R.string.discard_save, (d, w) -> {
                    afterSave = proceed;
                    requestSave();
                })
                .setNegativeButton(R.string.discard_confirm, (d, w) -> proceed.run())
                .setNeutralButton(R.string.cancel, null)
                .show();
    }

    private void setBusy(boolean on, @Nullable String text, int percent) {
        busy = on;
        binding.busyOverlay.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) return;
        binding.busyText.setText(text);
        if (percent >= 0) {
            binding.busyProgress.setVisibility(View.VISIBLE);
            binding.busyProgress.setProgressCompat(percent, true);
        } else {
            binding.busyProgress.setVisibility(View.GONE);
        }
    }

    private static String describe(Throwable t) {
        if (t instanceof OutOfMemoryError) return "内存不足，请换一张小一些的图片";
        String m = t.getMessage();
        return m == null || m.isEmpty() ? t.getClass().getSimpleName() : m;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
