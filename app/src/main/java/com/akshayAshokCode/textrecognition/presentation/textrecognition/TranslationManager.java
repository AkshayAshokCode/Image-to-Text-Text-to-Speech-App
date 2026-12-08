package com.akshayAshokCode.textrecognition.presentation.textrecognition;

import android.os.Handler;
import android.os.Looper;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class TranslationManager {

    public interface Callback {
        void onSuccess(String translatedText);
        void onFailure(String reason);
    }

    /** Reason passed to {@link Callback#onFailure} when the model download or translation takes too long. */
    public static final String REASON_TIMEOUT = "timeout";

    // ML Kit's model download never fails on its own when the device is offline; it just
    // waits. Give up after this long so the user gets an answer instead of an endless wait.
    private static final long TIMEOUT_MS = 20_000;

    // Cache translators so models aren't re-downloaded per call
    private final Map<String, Translator> translators = new HashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void translate(String text, String sourceLangBcp47, String targetLangBcp47, Callback cb) {
        String sourceCode = TranslateLanguage.fromLanguageTag(sourceLangBcp47);
        String targetCode = TranslateLanguage.fromLanguageTag(targetLangBcp47);

        if (sourceCode == null || targetCode == null) {
            cb.onFailure("unsupported");
            return;
        }
        if (sourceCode.equals(targetCode)) {
            cb.onSuccess(text);
            return;
        }

        String key = sourceCode + "_" + targetCode;
        Translator translator = translators.computeIfAbsent(key, k -> {
            TranslatorOptions opts = new TranslatorOptions.Builder()
                    .setSourceLanguage(sourceCode)
                    .setTargetLanguage(targetCode)
                    .build();
            return Translation.getClient(opts);
        });

        // Exactly one of success, failure or timeout reaches the caller.
        AtomicBoolean finished = new AtomicBoolean(false);
        Runnable timeout = () -> {
            if (finished.compareAndSet(false, true)) cb.onFailure(REASON_TIMEOUT);
        };
        mainHandler.postDelayed(timeout, TIMEOUT_MS);

        DownloadConditions conditions = new DownloadConditions.Builder().build();
        translator.downloadModelIfNeeded(conditions)
                .addOnSuccessListener(v -> translator.translate(text)
                        .addOnSuccessListener(result -> {
                            if (finished.compareAndSet(false, true)) {
                                mainHandler.removeCallbacks(timeout);
                                cb.onSuccess(result);
                            }
                        })
                        .addOnFailureListener(e -> fail(finished, timeout, cb, e.getMessage())))
                .addOnFailureListener(e -> fail(finished, timeout, cb, e.getMessage()));
    }

    private void fail(AtomicBoolean finished, Runnable timeout, Callback cb, String reason) {
        if (finished.compareAndSet(false, true)) {
            mainHandler.removeCallbacks(timeout);
            cb.onFailure(reason);
        }
    }

    public void close() {
        mainHandler.removeCallbacksAndMessages(null);
        for (Translator t : translators.values()) t.close();
        translators.clear();
    }
}
