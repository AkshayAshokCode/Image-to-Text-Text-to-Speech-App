package com.akshayAshokCode.textrecognition.presentation.textrecognition;

import android.app.Application;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;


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

public class RecognitionViewModel extends AndroidViewModel {

    public enum Status { IDLE, LOADING, SUCCESS, ERROR }

    private final MutableLiveData<Status> status              = new MutableLiveData<>(Status.IDLE);
    private final MutableLiveData<Bitmap> imageBitmap         = new MutableLiveData<>();
    private final MutableLiveData<String> recognizedText      = new MutableLiveData<>();
    private final MutableLiveData<String> detectedLanguage    = new MutableLiveData<>();

    public RecognitionViewModel(@NonNull Application application) {
        super(application);
    }

    public LiveData<Status> getStatus()           { return status; }
    public LiveData<Bitmap> getImageBitmap()      { return imageBitmap; }
    public LiveData<String> getRecognizedText()   { return recognizedText; }
    public LiveData<String> getDetectedLanguage() { return detectedLanguage; }

    public void setImage(Bitmap bitmap) {
        imageBitmap.setValue(bitmap);
        status.setValue(Status.IDLE);
    }

    public void recognizeText(int scriptIndex) {
        Bitmap bitmap = imageBitmap.getValue();
        if (bitmap == null) return;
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
        recognizedText.postValue(trimmed);
        LanguageIdentification.getClient()
                .identifyLanguage(trimmed)
                .addOnSuccessListener(code -> {
                    if (!"und".equals(code)) detectedLanguage.postValue(code);
                    status.postValue(Status.SUCCESS);
                })
                .addOnFailureListener(e -> status.postValue(Status.SUCCESS));
    }
}
