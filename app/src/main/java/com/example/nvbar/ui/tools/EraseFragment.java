package com.example.nvbar.ui.tools;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.nvbar.R;
import com.example.nvbar.databinding.FragmentEraseBinding;
import com.example.nvbar.editor.EditorHost;
import com.example.nvbar.editor.ModelHub;
import com.example.nvbar.editor.ModelStore;

public class EraseFragment extends Fragment {
    private FragmentEraseBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        binding = FragmentEraseBinding.inflate(inflater, container, false);
        EditorHost host = (EditorHost) requireActivity();

        binding.brushValue.setText(String.valueOf((int) binding.brushSlider.getValue()));
        host.setBrushSize(binding.brushSlider.getValue());
        binding.brushSlider.addOnChangeListener((s, value, fromUser) -> {
            binding.brushValue.setText(String.valueOf((int) value));
            host.setBrushSize(value);
        });
        binding.btnUndoStroke.setOnClickListener(v -> host.undoStroke());
        binding.btnClearStroke.setOnClickListener(v -> host.clearStrokes());
        binding.btnErase.setOnClickListener(v -> {
            if (!host.hasImage()) {
                host.pickImage();
                return;
            }
            byte[] mask = host.strokeMask();
            if (mask == null) {
                Toast.makeText(requireContext(), R.string.erase_need_stroke, Toast.LENGTH_SHORT).show();
                return;
            }
            ModelHub hub = ModelHub.get(requireContext());
            host.runJob(ModelStore.LAMA, "已消除", "消除完成", p -> hub.erase(host.currentImage(), mask, p), null);
        });
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        ((EditorHost) requireActivity()).setBrushEnabled(true);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
