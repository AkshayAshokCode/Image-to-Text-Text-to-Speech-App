package com.akshayAshokCode.textrecognition.presentation.textrecognition;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.widget.ArrayAdapter;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.akshayAshokCode.textrecognition.Prefs;
import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.data.LanguageRepository;
import com.akshayAshokCode.textrecognition.databinding.FragmentRecognitionBinding;
import com.akshayAshokCode.textrecognition.model.LanguageType;
import com.akshayAshokCode.textrecognition.presentation.MainActivity;
import com.akshayAshokCode.textrecognition.presentation.SharedTextViewModel;
import com.akshayAshokCode.textrecognition.presentation.livecamera.LiveCameraFragment;
import com.akshayAshokCode.textrecognition.util.LoadingDialog;

import java.util.List;
import com.akshayashokcode.imagecropper.AspectRatio;
import com.akshayashokcode.imagecropper.CropShape;
import com.akshayashokcode.imagecropper.CropperOptions;
import com.akshayashokcode.imagecropper.MediaKitCropProvider;
import com.akshayashokcode.imagecropper.OutputFormat;
import com.akshayashokcode.imagepicker.builder.ImagePickerBuilder;
import com.akshayashokcode.imagepicker.entrypoint.ImagePicker;
import com.akshayashokcode.imagepicker.model.ImagePickerResult;
import com.akshayashokcode.imagepicker.model.MediaSource;
import com.google.android.material.snackbar.Snackbar;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

public class RecognitionFragment extends Fragment {

    private FragmentRecognitionBinding binding;
    private RecognitionViewModel viewModel;
    private SharedTextViewModel sharedViewModel;
    private SharedPreferences prefs;
    private LoadingDialog progressDialog;
    private ImagePickerBuilder imagePicker;
    private final AlphaAnimation buttonClick = new AlphaAnimation(1F, 0.5F);

    private List<LanguageType> translateLanguages;
    private String detectedLangCode = "en";

    private final ActivityResultLauncher<String[]> pickPdf =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) viewModel.scanPdf(uri);
            });
    private final ActivityResultLauncher<String[]> pickImages =
            registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
                if (uris != null && !uris.isEmpty()) viewModel.scanImages(uris);
            });

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        imagePicker = ImagePicker.INSTANCE.with(requireContext(), this)
                .crop(new MediaKitCropProvider(new CropperOptions(
                        Arrays.asList(AspectRatio.Free.INSTANCE, AspectRatio.Square.INSTANCE,
                                AspectRatio.Companion.getSixteenNine()),
                        false, CropShape.Rectangle.INSTANCE,
                        true, true, new OutputFormat.JPEG(90),
                        2048, 2048, 100, 100
                )))
                .onResult(result -> {
                    if (result instanceof ImagePickerResult.Success) {
                        loadImageFromUri(((ImagePickerResult.Success) result).getUri());
                    } else if (result instanceof ImagePickerResult.Error && binding != null) {
                        Snackbar.make(binding.lnGallery,
                                "Error: " + ((ImagePickerResult.Error) result).getMessage(),
                                Snackbar.LENGTH_SHORT).show();
                    }
                    return kotlin.Unit.INSTANCE;
                });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentRecognitionBinding.inflate(inflater);
        prefs = requireActivity().getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
        progressDialog = new LoadingDialog(requireContext());

        viewModel = new ViewModelProvider(this).get(RecognitionViewModel.class);
        sharedViewModel = new ViewModelProvider(requireActivity()).get(SharedTextViewModel.class);

        setupTranslateSpinner();
        setupObservers();
        setupListeners();
        prefs.registerOnSharedPreferenceChangeListener(fontSizeListener);

        return binding.getRoot();
    }

    // Re-applies the text size as soon as it changes in Settings (kept as a field:
    // SharedPreferences only holds listeners weakly).
    private final SharedPreferences.OnSharedPreferenceChangeListener fontSizeListener =
            (sp, key) -> {
                if (Prefs.KEY_FONT_SIZE.equals(key) && binding != null) applyFontSize();
            };

    @Override
    public void onResume() {
        super.onResume();
        applyFontSize();
    }

    // ── Observers ────────────────────────────────────────────────────────────

    private void setupObservers() {
        viewModel.getStatus().observe(getViewLifecycleOwner(), status -> {
            switch (status) {
                case LOADING:
                    progressDialog.setMessage("Processing image…");
                    progressDialog.show();
                    break;
                case SUCCESS:
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    break;
                case ERROR:
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    Snackbar.make(binding.lnGallery, getString(R.string.no_text_found), Snackbar.LENGTH_SHORT).show();
                    break;
                default:
                    break;
            }
        });

        viewModel.getImageBitmap().observe(getViewLifecycleOwner(), bitmap -> {
            if (bitmap != null) {
                binding.imageview.setImageBitmap(bitmap);
                binding.imageview.setVisibility(View.VISIBLE);
                binding.cardView.setVisibility(View.VISIBLE);
            }
        });

        viewModel.getShownText().observe(getViewLifecycleOwner(), text -> {
            if (text == null) hideResults();
            else showRecognizedText(text);
        });

        viewModel.getRecognizedText().observe(getViewLifecycleOwner(), event -> {
            String text = event.getContentIfNotHandled();
            if (text == null) return;
            sharedViewModel.sendText(text);
            if (binding.autoReadSwitch.isChecked()) {
                ((MainActivity) requireActivity()).navigateToTalkTab();
            }
        });

        // Text arriving from LiveCameraFragment via SharedTextViewModel
        sharedViewModel.getLiveCameraText().observe(getViewLifecycleOwner(), text -> {
            if (text == null) return;
            viewModel.showText(text);
            sharedViewModel.clearLiveCameraText();
        });

        viewModel.getDetectedLanguage().observe(getViewLifecycleOwner(), code -> {
            if (code != null) {
                detectedLangCode = code;
                sharedViewModel.sendLanguageCode(code);
            }
        });

        viewModel.getBatchProgress().observe(getViewLifecycleOwner(), message -> {
            if (message != null) {
                progressDialog.setMessage(message);
                if (!progressDialog.isShowing()) progressDialog.show();
            } else if (progressDialog.isShowing()
                    && viewModel.getStatus().getValue() != RecognitionViewModel.Status.LOADING) {
                progressDialog.dismiss();
            }
        });
        viewModel.getBatchResult().observe(getViewLifecycleOwner(), event -> {
            String text = event.getContentIfNotHandled();
            if (text != null) sharedViewModel.sendText(text);
        });
        viewModel.getBatchError().observe(getViewLifecycleOwner(), event -> {
            String reason = event.getContentIfNotHandled();
            if (reason != null) Snackbar.make(binding.lnGallery, reason, Snackbar.LENGTH_LONG).show();
        });

        // After the shown-text observer, which hides the translation views.
        viewModel.getTranslatedText().observe(getViewLifecycleOwner(), translated -> {
            int visibility = translated == null ? View.GONE : View.VISIBLE;
            binding.translatedTextLabel.setVisibility(visibility);
            binding.translatedText.setVisibility(visibility);
            binding.translatedText.setText(translated);
        });
        viewModel.getTranslationFailed().observe(getViewLifecycleOwner(), event -> {
            Boolean timedOut = event.getContentIfNotHandled();
            if (timedOut == null) return;
            Snackbar.make(binding.lnGallery, getString(timedOut
                    ? R.string.translation_timeout : R.string.translation_error),
                    Snackbar.LENGTH_LONG).show();
        });
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    private void setupListeners() {
        int iconTint = ContextCompat.getColor(requireContext(), R.color.icon_tint);
        binding.ivGallery.setColorFilter(iconTint, android.graphics.PorterDuff.Mode.SRC_IN);
        binding.ivCamera.setColorFilter(iconTint, android.graphics.PorterDuff.Mode.SRC_IN);

        binding.autoReadSwitch.setChecked(prefs.getBoolean(Prefs.KEY_AUTO_READ, false));
        binding.autoReadSwitch.setOnCheckedChangeListener((btn, checked) ->
                prefs.edit().putBoolean(Prefs.KEY_AUTO_READ, checked).apply());

        binding.lnGallery.setOnClickListener(v -> {
            v.startAnimation(buttonClick);
            imagePicker.source(MediaSource.Gallery.INSTANCE).launch();
        });
        binding.lnCamera.setOnClickListener(v -> {
            v.startAnimation(buttonClick);
            imagePicker.source(MediaSource.Camera.INSTANCE).launch();
        });
        binding.lnDetect.setOnClickListener(v -> {
            if (binding.imageview.getVisibility() == View.VISIBLE) {
                v.startAnimation(buttonClick);
                viewModel.recognizeText(binding.scriptSpinner.getSelectedItemPosition());
            } else {
                Snackbar.make(binding.lnGallery, getString(R.string.no_image_selected), Snackbar.LENGTH_SHORT).show();
            }
        });
        binding.copy.setOnClickListener(v -> {
            ClipboardManager cb = (ClipboardManager) requireActivity().getSystemService(Context.CLIPBOARD_SERVICE);
            cb.setPrimaryClip(ClipData.newPlainText("DetectedText", binding.text.getText().toString()));
            Snackbar.make(binding.copy, getString(R.string.text_copied), Snackbar.LENGTH_SHORT).show();
        });
        binding.share.setOnClickListener(v -> {
            String text = binding.text.getText().toString();
            if (!text.isEmpty()) {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("text/plain");
                intent.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(intent, null));
            }
        });
        binding.sendToTalk.setOnClickListener(v -> {
            String text = binding.text.getText().toString();
            if (!text.isEmpty()) {
                sharedViewModel.sendText(text);
                ((MainActivity) requireActivity()).navigateToTalkTab();
                Snackbar.make(binding.lnGallery, getString(R.string.text_sent_to_talk), Snackbar.LENGTH_SHORT).show();
            }
        });

        binding.translateBtn.setOnClickListener(v -> {
            String src = binding.text.getText().toString();
            if (src.isEmpty()) return;
            int pos = binding.translateSpinner.getSelectedItemPosition();
            if (translateLanguages == null || pos < 0) return;
            // ML Kit wants the bare language code ("es"), not a regional tag ("es-ES"),
            // otherwise fromLanguageTag() returns null and every translation fails.
            String targetBcp47 = translateLanguages.get(pos).getLocale().getLanguage();
            Snackbar.make(binding.lnGallery, getString(R.string.translating), Snackbar.LENGTH_SHORT).show();
            viewModel.translate(src, detectedLangCode, targetBcp47);
        });

        binding.lnLive.setOnClickListener(v -> {
            v.startAnimation(buttonClick);
            requireActivity().getSupportFragmentManager()
                    .beginTransaction()
                    .replace(android.R.id.content, new LiveCameraFragment())
                    .addToBackStack(null)
                    .commit();
        });

        binding.lnPdf.setOnClickListener(v -> {
            v.startAnimation(buttonClick);
            pickPdf.launch(new String[]{"application/pdf"});
        });

        binding.lnBatch.setOnClickListener(v -> {
            v.startAnimation(buttonClick);
            pickImages.launch(new String[]{"image/*"});
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void loadImageFromUri(Uri uri) {
        try {
            InputStream stream = requireContext().getContentResolver().openInputStream(uri);
            if (stream == null) return;
            Bitmap bitmap = BitmapFactory.decodeStream(stream);
            stream.close();
            if (bitmap == null) return;
            viewModel.setImage(bitmap);
        } catch (IOException e) {
            if (binding != null)
                Snackbar.make(binding.lnGallery, getString(R.string.recognition_error), Snackbar.LENGTH_SHORT).show();
        }
    }

    private void applyFontSize() {
        int idx = prefs.getInt(Prefs.KEY_FONT_SIZE, 1);
        float sp = Prefs.FONT_SIZES[idx < Prefs.FONT_SIZES.length ? idx : 1];
        binding.text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
    }

    private void showRecognizedText(String text) {
        applyFontSize();
        binding.heading.setVisibility(View.VISIBLE);
        binding.text.setVisibility(View.VISIBLE);
        binding.text.setText(text);
        binding.actionButtons.setVisibility(View.VISIBLE);
        binding.translateSection.setVisibility(View.VISIBLE);
        binding.translatedText.setVisibility(View.GONE);
        binding.translatedTextLabel.setVisibility(View.GONE);
    }

    private void setupTranslateSpinner() {
        translateLanguages = new LanguageRepository().getLanguageData();
        String[] names = new String[translateLanguages.size()];
        for (int i = 0; i < translateLanguages.size(); i++) names[i] = translateLanguages.get(i).toString();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.custom_spinner_item, names);
        adapter.setDropDownViewResource(R.layout.custom_spinner_dropdown_item);
        binding.translateSpinner.setAdapter(adapter);
    }

    private void hideResults() {
        binding.text.setVisibility(View.GONE);
        binding.heading.setVisibility(View.GONE);
        binding.actionButtons.setVisibility(View.GONE);
        binding.translateSection.setVisibility(View.GONE);
        binding.translatedText.setVisibility(View.GONE);
        binding.translatedTextLabel.setVisibility(View.GONE);
    }

    @Override
    public void onDestroyView() {
        prefs.unregisterOnSharedPreferenceChangeListener(fontSizeListener);
        super.onDestroyView();
        if (progressDialog != null && progressDialog.isShowing()) progressDialog.dismiss();
        binding = null;
    }

}
