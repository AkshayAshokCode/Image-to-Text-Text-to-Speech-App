package com.akshayAshokCode.textrecognition.presentation.textrecognition;

import android.app.Application;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.data.PdfBatchScanManager;
import com.akshayAshokCode.textrecognition.data.TranslationManager;
import com.akshayAshokCode.textrecognition.util.Event;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the Scanner tab's work (OCR, PDF and batch scans, translation) so it
 * survives the screen being recreated, e.g. on rotation.
 */
public class RecognitionViewModel extends AndroidViewModel {

    public enum Status { IDLE, LOADING, SUCCESS, ERROR }

    private final MutableLiveData<Status> status              = new MutableLiveData<>(Status.IDLE);
    private final MutableLiveData<Bitmap> imageBitmap         = new MutableLiveData<>();
    // The text shown on screen (null when none), from any source.
    private final MutableLiveData<String> shownText           = new MutableLiveData<>();
    // New text from OCR or a batch scan, to pass on to the Talk tab once.
    private final MutableLiveData<Event<String>> recognizedText = new MutableLiveData<>();
    private final MutableLiveData<String> detectedLanguage    = new MutableLiveData<>();

    // PDF / batch scans: the progress message while one runs (null when none), and
    // an error to show once. The text they find goes to shownText and batchResult.
    private final MutableLiveData<String> batchProgress         = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> batchResult    = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> batchError     = new MutableLiveData<>();

    // Translation of the shown text (null when none); a failure, true if it timed out.
    private final MutableLiveData<String> translatedText            = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> translationFailed = new MutableLiveData<>();
    // Bumped whenever the shown text changes, so a late translation of older text is dropped.
    private int translationRequest;

    private final PdfBatchScanManager batchScanner = new PdfBatchScanManager();
    private final TranslationManager translator = new TranslationManager();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public RecognitionViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<Status> getStatus()           { return status; }
    public LiveData<Bitmap> getImageBitmap()      { return imageBitmap; }
    public LiveData<String> getShownText()        { return shownText; }
    public LiveData<Event<String>> getRecognizedText() { return recognizedText; }
    public LiveData<String> getDetectedLanguage() { return detectedLanguage; }
    public LiveData<String> getBatchProgress()    { return batchProgress; }
    public LiveData<Event<String>> getBatchResult() { return batchResult; }
    public LiveData<Event<String>> getBatchError()  { return batchError; }
    public LiveData<String> getTranslatedText()   { return translatedText; }
    public LiveData<Event<Boolean>> getTranslationFailed() { return translationFailed; }

    public void setImage(Bitmap bitmap) {
        showText(null);
        imageBitmap.setValue(bitmap);
        status.setValue(Status.IDLE);
    }

    // ── PDF and batch scans ──────────────────────────────────────────────────

    public void scanPdf(Uri uri) {
        batchProgress.setValue(getApplication().getString(R.string.pdf_scanning));
        batchScanner.scanPdf(getApplication(), uri, batchCallback(R.string.pdf_page_progress));
    }

    public void scanImages(List<Uri> uris) {
        batchProgress.setValue(getApplication().getString(R.string.batch_scanning));
        batchScanner.scanMultipleImages(getApplication(), uris,
                batchCallback(R.string.batch_image_progress));
    }

    private PdfBatchScanManager.BatchScanCallback batchCallback(int progressMessage) {
        return new PdfBatchScanManager.BatchScanCallback() {
            @Override public void onProgress(int page, int total) {
                batchProgress.postValue(getApplication().getString(progressMessage, page, total));
            }
            @Override public void onComplete(String combinedText) {
                batchProgress.postValue(null);
                postShownText(combinedText);
                batchResult.postValue(new Event<>(combinedText));
            }
            @Override public void onError(String reason) {
                batchProgress.postValue(null);
                batchError.postValue(new Event<>(reason));
            }
        };
    }

    // ── Translation ──────────────────────────────────────────────────────────

    public void translate(String text, String sourceLanguage, String targetLanguage) {
        clearTranslation();
        int request = translationRequest;
        translator.translate(text, sourceLanguage, targetLanguage, new TranslationManager.Callback() {
            @Override public void onSuccess(String translated) {
                if (request == translationRequest) translatedText.postValue(translated);
            }
            @Override public void onFailure(String reason) {
                if (request == translationRequest) translationFailed.postValue(
                        new Event<>(TranslationManager.REASON_TIMEOUT.equals(reason)));
            }
        });
    }

    /** Shows {@code text} (null hides the results) and drops any translation of the old text. */
    public void showText(String text) {
        clearTranslation();
        shownText.setValue(text);
    }

    private void postShownText(String text) {
        mainHandler.post(() -> showText(text));
    }

    /** Hides the translation; call when the text it was made from goes away. */
    public void clearTranslation() {
        translationRequest++;
        translatedText.setValue(null);
    }

    @Override
    protected void onCleared() {
        mainHandler.removeCallbacksAndMessages(null);
        batchScanner.close();
        translator.close();
    }

    // ── Single-image OCR ─────────────────────────────────────────────────────

    public void recognizeText(int scriptIndex) {
        Bitmap bitmap = imageBitmap.getValue();
        if (bitmap == null) return;
        showText(null);
        status.setValue(Status.LOADING);
        InputImage image = InputImage.fromBitmap(bitmap, 0);
        List<TextRecognizer> recognizers = buildRecognizers(scriptIndex);
        recognizeSequentially(image, recognizers, 0, "", scriptIndex == 0);
    }

    private List<TextRecognizer> buildRecognizers(int scriptIndex) {
        List<TextRecognizer> list = new ArrayList<>();
        switch (scriptIndex) {
            case 0: // Auto-Detect
                list.add(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS));
                list.add(TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build()));
                list.add(TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build()));
                list.add(TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build()));
                list.add(TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build()));
                break;
            case 1:  list.add(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)); break;
            case 2:  list.add(TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build())); break;
            case 3:  list.add(TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build())); break;
            case 4:  list.add(TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build())); break;
            case 5:  list.add(TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build())); break;
            default: list.add(TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS));
        }
        return list;
    }

    private void recognizeSequentially(InputImage image, List<TextRecognizer> recognizers,
                                       int index, String bestSoFar, boolean earlyStop) {
        if (index >= recognizers.size()) {
            onRecognitionComplete(bestSoFar);
            return;
        }
        recognizers.get(index).process(image)
                .addOnSuccessListener(result -> {
                    String text = result.getText();
                    String best = text.length() > bestSoFar.length() ? text : bestSoFar;
                    if (earlyStop && best.length() >= 10) {
                        onRecognitionComplete(best);
                        return;
                    }
                    recognizeSequentially(image, recognizers, index + 1, best, earlyStop);
                })
                .addOnFailureListener(e ->
                        recognizeSequentially(image, recognizers, index + 1, bestSoFar, earlyStop));
    }

    private void onRecognitionComplete(String bestText) {
        String trimmed = bestText.trim();
        if (trimmed.isEmpty()) {
            status.postValue(Status.ERROR);
            return;
        }
        postShownText(trimmed);
        recognizedText.postValue(new Event<>(trimmed));
        LanguageIdentification.getClient()
                .identifyLanguage(trimmed)
                .addOnSuccessListener(code -> {
                    if (!"und".equals(code)) detectedLanguage.postValue(code);
                    status.postValue(Status.SUCCESS);
                })
                .addOnFailureListener(e -> status.postValue(Status.SUCCESS));
    }
}
