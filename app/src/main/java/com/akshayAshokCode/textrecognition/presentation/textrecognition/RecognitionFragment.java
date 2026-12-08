package com.akshayAshokCode.textrecognition.presentation.textrecognition;

import android.app.ProgressDialog;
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

import java.util.ArrayList;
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
    private ProgressDialog progressDialog;
    private ImagePickerBuilder imagePicker;
    private final AlphaAnimation buttonClick = new AlphaAnimation(1F, 0.5F);

    private TranslationManager translationManager;
    private List<LanguageType> translateLanguages;
    private String detectedLangCode = "en";

    private PdfBatchScanManager pdfBatchScanManager;
    private static final int REQUEST_PDF     = 900;
    private static final int REQUEST_BATCH   = 901;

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
        progressDialog = new ProgressDialog(getContext());

        viewModel = new ViewModelProvider(this).get(RecognitionViewModel.class);
        sharedViewModel = new ViewModelProvider(requireActivity()).get(SharedTextViewModel.class);

        translationManager   = new TranslationManager();
        pdfBatchScanManager  = new PdfBatchScanManager();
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
                hideResults();
            }
        });

        viewModel.getRecognizedText().observe(getViewLifecycleOwner(), text -> {
            if (text == null) return;
            showRecognizedText(text);
            sharedViewModel.sendText(text);
            if (binding.autoReadSwitch.isChecked()) {
                ((MainActivity) requireActivity()).navigateToTalkTab();
            }
        });

        // Text arriving from LiveCameraFragment via SharedTextViewModel
        sharedViewModel.getLiveCameraText().observe(getViewLifecycleOwner(), text -> {
            if (text == null) return;
            showRecognizedText(text);
            sharedViewModel.clearLiveCameraText();
        });

        viewModel.getDetectedLanguage().observe(getViewLifecycleOwner(), code -> {
            if (code != null) {
                detectedLangCode = code;
                sharedViewModel.sendLanguageCode(code);
            }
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
                hideResults();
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
            binding.translatedText.setVisibility(View.GONE);
            binding.translatedTextLabel.setVisibility(View.GONE);
            Snackbar.make(binding.lnGallery, getString(R.string.translating), Snackbar.LENGTH_SHORT).show();
            translationManager.translate(src, detectedLangCode, targetBcp47, new TranslationManager.Callback() {
                @Override
                public void onSuccess(String translated) {
                    runOnUi(() -> {
                        binding.translatedTextLabel.setVisibility(View.VISIBLE);
                        binding.translatedText.setVisibility(View.VISIBLE);
                        binding.translatedText.setText(translated);
                    });
                }
                @Override
                public void onFailure(String reason) {
                    int message = TranslationManager.REASON_TIMEOUT.equals(reason)
                            ? R.string.translation_timeout
                            : R.string.translation_error;
                    runOnUi(() ->
                            Snackbar.make(binding.lnGallery, getString(message), Snackbar.LENGTH_LONG).show());
                }
            });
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
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("application/pdf");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, REQUEST_PDF);
        });

        binding.lnBatch.setOnClickListener(v -> {
            v.startAnimation(buttonClick);
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, REQUEST_BATCH);
        });
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (data == null || resultCode != android.app.Activity.RESULT_OK) return;

        if (requestCode == REQUEST_PDF) {
            Uri uri = data.getData();
            if (uri == null) return;
            progressDialog.setMessage(getString(R.string.pdf_scanning));
            progressDialog.show();
            pdfBatchScanManager.scanPdf(requireContext(), uri, new PdfBatchScanManager.BatchScanCallback() {
                @Override public void onProgress(int page, int total) {
                    runOnUi(() ->
                            progressDialog.setMessage(getString(R.string.pdf_page_progress, page, total)));
                }
                @Override public void onComplete(String combinedText) {
                    runOnUi(() -> {
                        if (progressDialog.isShowing()) progressDialog.dismiss();
                        showRecognizedText(combinedText);
                        sharedViewModel.sendText(combinedText);
                    });
                }
                @Override public void onError(String reason) {
                    runOnUi(() -> {
                        if (progressDialog.isShowing()) progressDialog.dismiss();
                        Snackbar.make(binding.lnGallery, reason, Snackbar.LENGTH_LONG).show();
                    });
                }
            });
        } else if (requestCode == REQUEST_BATCH) {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++)
                    uris.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            if (uris.isEmpty()) return;
            progressDialog.setMessage(getString(R.string.batch_scanning));
            progressDialog.show();
            pdfBatchScanManager.scanMultipleImages(requireContext(), uris, new PdfBatchScanManager.BatchScanCallback() {
                @Override public void onProgress(int page, int total) {
                    runOnUi(() ->
                            progressDialog.setMessage(getString(R.string.batch_image_progress, page, total)));
                }
                @Override public void onComplete(String combinedText) {
                    runOnUi(() -> {
                        if (progressDialog.isShowing()) progressDialog.dismiss();
                        showRecognizedText(combinedText);
                        sharedViewModel.sendText(combinedText);
                    });
                }
                @Override public void onError(String reason) {
                    runOnUi(() -> {
                        if (progressDialog.isShowing()) progressDialog.dismiss();
                        Snackbar.make(binding.lnGallery, reason, Snackbar.LENGTH_LONG).show();
                    });
                }
            });
        }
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
        if (translationManager != null) translationManager.close();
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
