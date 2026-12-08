package com.akshayAshokCode.textrecognition.presentation;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import com.akshayAshokCode.textrecognition.Prefs;
import com.akshayAshokCode.textrecognition.R;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

public class SettingsBottomSheet extends BottomSheetDialogFragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        SharedPreferences prefs = requireActivity()
                .getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);

        RadioGroup themeGroup    = view.findViewById(R.id.theme_group);
        RadioGroup fontSizeGroup = view.findViewById(R.id.font_size_group);

        // ── Restore current selections ────────────────────────────────────────

        int themeIndex = prefs.getInt(Prefs.KEY_THEME, 0);
        switch (themeIndex) {
            case 1:  themeGroup.check(R.id.rb_light);  break;
            case 2:  themeGroup.check(R.id.rb_system); break;
            default: themeGroup.check(R.id.rb_dark);   break;
        }

        int fontIndex = prefs.getInt(Prefs.KEY_FONT_SIZE, 1);
        switch (fontIndex) {
            case 0:  fontSizeGroup.check(R.id.rb_font_small);  break;
            case 2:  fontSizeGroup.check(R.id.rb_font_large);  break;
            default: fontSizeGroup.check(R.id.rb_font_medium); break;
        }

        // ── Theme change ──────────────────────────────────────────────────────

        themeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            int newIndex;
            int newMode;
            if (checkedId == R.id.rb_light) {
                newIndex = 1;
                newMode  = AppCompatDelegate.MODE_NIGHT_NO;
            } else if (checkedId == R.id.rb_system) {
                newIndex = 2;
                newMode  = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            } else {
                newIndex = 0;
                newMode  = AppCompatDelegate.MODE_NIGHT_YES;
            }
            prefs.edit().putInt(Prefs.KEY_THEME, newIndex).apply();
            AppCompatDelegate.setDefaultNightMode(newMode);
            dismiss();
            requireActivity().recreate();
        });

        // ── Font size change ──────────────────────────────────────────────────

        fontSizeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            int newIndex;
            if (checkedId == R.id.rb_font_small)      newIndex = 0;
            else if (checkedId == R.id.rb_font_large)  newIndex = 2;
            else                                        newIndex = 1;
            prefs.edit().putInt(Prefs.KEY_FONT_SIZE, newIndex).apply();
        });
    }
}
