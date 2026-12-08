package com.akshayAshokCode.textrecognition.presentation.livecamera;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.databinding.FragmentLiveCameraBinding;
import com.akshayAshokCode.textrecognition.presentation.SharedTextViewModel;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LiveCameraFragment extends Fragment {

    private FragmentLiveCameraBinding binding;
    private SharedTextViewModel sharedViewModel;
    private ExecutorService cameraExecutor;
    private TextRecognizer recognizer;
    private volatile String lastDetected = "";
    // The main screen under this overlay, hidden from TalkBack while the overlay is open.
    private View coveredContent;
    private int coveredImportance;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLiveCameraBinding.inflate(inflater, container, false);
        sharedViewModel = new ViewModelProvider(requireActivity()).get(SharedTextViewModel.class);
        cameraExecutor = Executors.newSingleThreadExecutor();
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 100);
        }

        binding.btnCancel.setOnClickListener(v ->
                requireActivity().getSupportFragmentManager().popBackStack());

        binding.btnUseText.setOnClickListener(v -> {
            if (!lastDetected.isEmpty()) {
                sharedViewModel.sendLiveCameraText(lastDetected);
                requireActivity().getSupportFragmentManager().popBackStack();
            }
        });

        applyInsets();
        return binding.getRoot();
    }

    /**
     * This screen is added over android.R.id.content, outside the main layout's
     * system-bar padding, so pad the hint and the bottom sheet ourselves to keep
     * them clear of the status bar, cutout and navigation bar.
     */
    private void applyInsets() {
        View hint = binding.hintText;
        View sheet = binding.bottomSheet;
        int hintTop = ((ViewGroup.MarginLayoutParams) hint.getLayoutParams()).topMargin;
        int sheetLeft = sheet.getPaddingLeft();
        int sheetRight = sheet.getPaddingRight();
        int sheetBottom = sheet.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) hint.getLayoutParams();
            lp.topMargin = hintTop + bars.top;
            hint.setLayoutParams(lp);
            sheet.setPadding(sheetLeft + bars.left, sheet.getPaddingTop(),
                    sheetRight + bars.right, sheetBottom + bars.bottom);
            return insets;
        });
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        ViewCompat.requestApplyInsets(view);
        // Hide the main screen underneath from accessibility services so TalkBack
        // can't reach (and activate) buttons that are covered by this overlay.
        ViewGroup content = requireActivity().findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0 && content.getChildAt(0) != view) {
            coveredContent = content.getChildAt(0);
            coveredImportance = coveredContent.getImportantForAccessibility();
            coveredContent.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        if (requestCode == 100 && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (binding != null) startCamera();
        } else if (binding != null) {
            binding.liveText.setText(getString(R.string.camera_permission_denied));
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(requireContext());

        future.addListener(() -> {
            if (binding == null || !isAdded()) return;  // screen closed before the camera was ready
            try {
                ProcessCameraProvider provider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                analysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    if (imageProxy.getImage() == null) {
                        imageProxy.close();
                        return;
                    }
                    InputImage image = InputImage.fromMediaImage(
                            imageProxy.getImage(),
                            imageProxy.getImageInfo().getRotationDegrees());

                    recognizer.process(image)
                            .addOnSuccessListener(result -> {
                                String text = result.getText().trim();
                                if (!text.equals(lastDetected)) {
                                    lastDetected = text;
                                    runOnUi(() -> {
                                        binding.liveText.setText(
                                                text.isEmpty()
                                                        ? getString(R.string.live_no_text)
                                                        : text);
                                        binding.btnUseText.setEnabled(!text.isEmpty());
                                    });
                                }
                            })
                            .addOnCompleteListener(t -> imageProxy.close());
                });

                provider.unbindAll();
                provider.bindToLifecycle(getViewLifecycleOwner(),
                        CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);

            } catch (ExecutionException | InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }

    @Override
    public void onDestroyView() {
        if (coveredContent != null) {
            coveredContent.setImportantForAccessibility(coveredImportance);
            coveredContent = null;
        }
        super.onDestroyView();
        cameraExecutor.shutdown();
        recognizer.close();
        binding = null;
    }

    /**
     * Runs {@code action} on the main thread, but only if this screen still exists.
     * Background work (TTS, OCR, translation, export) can finish after the user has
     * left the screen; touching the view or calling requireActivity() then crashes.
     */
    private void runOnUi(Runnable action) {
        android.app.Activity activity = getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (binding != null && isAdded()) action.run();
        });
    }
}
