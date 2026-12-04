package com.example.nvbar.ui.tools;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.nvbar.R;
import com.example.nvbar.databinding.FragmentCutoutBinding;
import com.example.nvbar.editor.EditorHost;
import com.example.nvbar.editor.ModelHub;
import com.example.nvbar.editor.ModelStore;

public class CutoutFragment extends Fragment {
    private FragmentCutoutBinding binding;
    /** 最近一次抠图的透明结果，用于切换背景时无需重新推理 */
    @Nullable
    private Bitmap lastCutout;
    @Nullable
    private Bitmap lastShown;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentCutoutBinding.inflate(inflater, container, false);
        EditorHost host = (EditorHost) requireActivity();

        binding.btnCutout.setOnClickListener(v -> {
            int modelId = binding.qualityGroup.getCheckedButtonId() == R.id.quality_fast ? 1 : 0;
            ModelHub hub = ModelHub.get(requireContext());
            int bg = backgroundColor();
            host.runJob(ModelStore.u2netKey(modelId), "已抠图", "抠图完成，可在下方切换背景", p -> {
                Bitmap cut = hub.cutout(host.currentImage(), modelId, p);
                lastCutout = cut;
                return applyBackground(cut, bg);
            }, result -> lastShown = result);
        });

        binding.bgGroup.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked || lastCutout == null || host.currentImage() != lastShown) return;
            Bitmap next = applyBackground(lastCutout, backgroundColor());
            lastShown = next;
            host.replaceCurrent(next);
        });
        return binding.getRoot();
    }

    private int backgroundColor() {
        int id = binding.bgGroup.getCheckedButtonId();
        if (id == R.id.bg_white) return Color.WHITE;
        if (id == R.id.bg_black) return Color.BLACK;
        return Color.TRANSPARENT;
    }

    private static Bitmap applyBackground(Bitmap cutout, int color) {
        if (color == Color.TRANSPARENT) return cutout;
        Bitmap out = Bitmap.createBitmap(cutout.getWidth(), cutout.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(color);
        c.drawBitmap(cutout, 0, 0, null);
        out.setHasAlpha(false);
        return out;
    }

    @Override
    public void onResume() {
        super.onResume();
        ((EditorHost) requireActivity()).setBrushEnabled(false);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
