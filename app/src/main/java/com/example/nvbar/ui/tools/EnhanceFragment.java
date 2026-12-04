package com.example.nvbar.ui.tools;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.nvbar.R;
import com.example.nvbar.databinding.FragmentEnhanceBinding;
import com.example.nvbar.editor.EditorHost;
import com.example.nvbar.editor.ModelHub;
import com.example.nvbar.editor.ModelStore;

public class EnhanceFragment extends Fragment {
    private FragmentEnhanceBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentEnhanceBinding.inflate(inflater, container, false);
        EditorHost host = (EditorHost) requireActivity();

        binding.btnEnhance.setOnClickListener(v -> {
            int checked = binding.styleGroup.getCheckedButtonId();
            int modelId = checked == R.id.style_detail ? 1 : (checked == R.id.style_anime ? 2 : 0);
            ModelHub hub = ModelHub.get(requireContext());
            host.runJob(ModelStore.srKey(modelId), "已变清晰 4×", "已放大 4 倍", p -> hub.enhance(host.currentImage(), modelId, p), null);
        });
        host.setOnImageChangedListener(this::updateSizeInfo);
        updateSizeInfo();
        return binding.getRoot();
    }

    /** 提前告诉用户输出尺寸，大图会先缩小 */
    private void updateSizeInfo() {
        if (binding == null) return;
        Bitmap img = ((EditorHost) requireActivity()).currentImage();
        if (img == null) {
            binding.sizeInfo.setText("");
            return;
        }
        int w = img.getWidth(), h = img.getHeight();
        int longSide = Math.max(w, h);
        String text;
        if (longSide > ModelHub.SR_MAX_INPUT_SIDE) {
            float s = (float) ModelHub.SR_MAX_INPUT_SIDE / longSide;
            int iw = Math.round(w * s), ih = Math.round(h * s);
            text = getString(R.string.enhance_size, w, h, iw * ModelHub.SR_SCALE, ih * ModelHub.SR_SCALE)
                    + "\n" + getString(R.string.enhance_downscaled, ModelHub.SR_MAX_INPUT_SIDE);
        } else {
            text = getString(R.string.enhance_size, w, h, w * ModelHub.SR_SCALE, h * ModelHub.SR_SCALE);
        }
        binding.sizeInfo.setText(text);
    }

    @Override
    public void onResume() {
        super.onResume();
        ((EditorHost) requireActivity()).setBrushEnabled(false);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        ((EditorHost) requireActivity()).setOnImageChangedListener(null);
        binding = null;
    }
}
