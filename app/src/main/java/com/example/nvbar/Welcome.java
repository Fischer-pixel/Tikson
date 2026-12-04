package com.example.nvbar;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.example.nvbar.databinding.ActivityWelcomeBinding;

/** 首次启动展示三页功能引导；之后直接进编辑器，不再等待 */
public class Welcome extends AppCompatActivity {
    private static final String PREF = "appDetails";
    private static final String KEY_ONBOARDED = "onboarded";

    private static final int[] IMAGES = {R.drawable.onboard_erase, R.drawable.onboard_cutout, R.drawable.onboard_enhance};
    private static final int[] TITLES = {R.string.onboard_erase_title, R.string.onboard_cutout_title, R.string.onboard_enhance_title};
    private static final int[] DESCS = {R.string.onboard_erase_desc, R.string.onboard_cutout_desc, R.string.onboard_enhance_desc};

    private ActivityWelcomeBinding binding;
    private View[] dots;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_ONBOARDED, false)) {
            goMain();
            return;
        }
        binding = ActivityWelcomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.pager.setAdapter(new OnboardAdapter());
        buildDots();
        binding.pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateUi(position);
            }
        });
        binding.btnSkip.setOnClickListener(v -> finishOnboarding());
        binding.btnNext.setOnClickListener(v -> {
            int last = IMAGES.length - 1;
            if (binding.pager.getCurrentItem() >= last) finishOnboarding();
            else binding.pager.setCurrentItem(binding.pager.getCurrentItem() + 1, true);
        });
        updateUi(0);
    }

    private void buildDots() {
        dots = new View[IMAGES.length];
        int size = dp(8);
        int gap = dp(6);
        for (int i = 0; i < dots.length; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMargins(gap, 0, gap, 0);
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(R.drawable.bg_dot);
            binding.dots.addView(dot);
            dots[i] = dot;
        }
    }

    private void updateUi(int position) {
        for (int i = 0; i < dots.length; i++) {
            dots[i].setSelected(i == position);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dots[i].getLayoutParams();
            lp.width = dp(i == position ? 20 : 8);
            dots[i].setLayoutParams(lp);
        }
        binding.btnNext.setText(position >= IMAGES.length - 1 ? R.string.onboard_start : R.string.onboard_next);
        binding.btnSkip.setVisibility(position >= IMAGES.length - 1 ? View.INVISIBLE : View.VISIBLE);
    }

    private void finishOnboarding() {
        getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_ONBOARDED, true).apply();
        goMain();
    }

    private void goMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private class OnboardAdapter extends RecyclerView.Adapter<OnboardAdapter.PageHolder> {
        @NonNull
        @Override
        public PageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_onboard, parent, false);
            return new PageHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull PageHolder holder, int position) {
            holder.image.setImageResource(IMAGES[position]);
            holder.title.setText(TITLES[position]);
            holder.desc.setText(DESCS[position]);
        }

        @Override
        public int getItemCount() {
            return IMAGES.length;
        }

        class PageHolder extends RecyclerView.ViewHolder {
            final ImageView image;
            final TextView title;
            final TextView desc;

            PageHolder(@NonNull View itemView) {
                super(itemView);
                image = itemView.findViewById(R.id.onboard_image);
                title = itemView.findViewById(R.id.onboard_title);
                desc = itemView.findViewById(R.id.onboard_desc);
            }
        }
    }
}
