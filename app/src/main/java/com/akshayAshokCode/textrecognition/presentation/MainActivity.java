package com.akshayAshokCode.textrecognition.presentation;

import android.content.Intent;
import android.content.IntentSender;
import android.os.Bundle;
import android.util.Log;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentManager;
import androidx.viewpager2.widget.ViewPager2;

import com.akshayAshokCode.textrecognition.databinding.ActivityMainBinding;
import com.akshayAshokCode.textrecognition.presentation.adapter.FragmentAdapter;
import com.google.android.material.tabs.TabLayout;
import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.UpdateAvailability;
import com.google.android.gms.tasks.Task;

import com.akshayAshokCode.textrecognition.R;

import org.jetbrains.annotations.Nullable;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private final int REQUEST_CODE = 11;
    private ActivityMainBinding binding;
    FragmentAdapter fragmentAdapter;

    @Override
    protected void onStart() {
        super.onStart();
        checkUpdate();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Theme is applied globally by App.onCreate() — no forced dark mode here.

        EdgeToEdge.enable(this);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            // Edge-to-edge windows don't resize for the keyboard: pad for it ourselves so the
            // Talk/Stop buttons stay reachable (the tab's ScrollView can scroll them into view).
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        FragmentManager fm = getSupportFragmentManager();
        fragmentAdapter = new FragmentAdapter(fm, getLifecycle());
        binding.pager.setAdapter(fragmentAdapter);

        binding.tabLayout.addTab(binding.tabLayout.newTab()
                .setText("Talk").setIcon(R.drawable.volume_icon));
        binding.tabLayout.addTab(binding.tabLayout.newTab()
                .setText("Scanner").setIcon(R.drawable.camera_icon));

        binding.tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                binding.pager.setCurrentItem(tab.getPosition());
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });

        binding.pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) {
                binding.tabLayout.selectTab(binding.tabLayout.getTabAt(position));
            }
        });

        binding.settingsButton.setOnClickListener(v ->
                new SettingsBottomSheet().show(getSupportFragmentManager(), "settings"));

        // Widget tap: open directly to Scanner tab
        if (getIntent() != null && getIntent().getBooleanExtra("open_scanner", false)) {
            binding.pager.post(() -> binding.pager.setCurrentItem(1, false));
        }
    }

    /** Called by RecognitionFragment when Scan & Speak / Send-to-Talk is triggered. */
    public void navigateToTalkTab() {
        binding.pager.setCurrentItem(0, true);
    }

    private void checkUpdate() {
        AppUpdateManager appUpdateManager = AppUpdateManagerFactory.create(this);
        Task<AppUpdateInfo> appUpdateInfoTask = appUpdateManager.getAppUpdateInfo();
        appUpdateInfoTask.addOnSuccessListener(appUpdateInfo -> {
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                    && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                try {
                    appUpdateManager.startUpdateFlowForResult(
                            appUpdateInfo, AppUpdateType.IMMEDIATE, this, REQUEST_CODE);
                } catch (IntentSender.SendIntentException e) {
                    e.printStackTrace();
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE && resultCode != RESULT_OK) {
            Log.e(TAG, "Update failed — please update via Google Play Store.");
        }
    }
}
