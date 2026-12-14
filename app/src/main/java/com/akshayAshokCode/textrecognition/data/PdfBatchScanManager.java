package com.akshayAshokCode.textrecognition.data;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class PdfBatchScanManager {

    public interface BatchScanCallback {
        void onProgress(int page, int total);
        void onComplete(String combinedText);
        void onError(String reason);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    /** Stops any scan in progress; its callback is not called again. */
    public void close() {
        executor.shutdownNow();
    }

    public void scanPdf(Context context, Uri pdfUri, BatchScanCallback callback) {
        executor.execute(() -> {
            try {
                ParcelFileDescriptor pfd = context.getContentResolver()
                        .openFileDescriptor(pdfUri, "r");
                if (pfd == null) {
                    callback.onError("Cannot open PDF");
                    return;
                }
                PdfRenderer renderer = new PdfRenderer(pfd);
                int pageCount = renderer.getPageCount();
                if (pageCount == 0) {
                    renderer.close();
                    pfd.close();
                    callback.onError("PDF has no pages");
                    return;
                }

                StringBuilder combined = new StringBuilder();
                AtomicInteger done = new AtomicInteger(0);
                Object lock = new Object();

                TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

                for (int i = 0; i < pageCount; i++) {
                    final int pageIndex = i;
                    callback.onProgress(i + 1, pageCount);

                    PdfRenderer.Page page = renderer.openPage(pageIndex);
                    Bitmap bmp = Bitmap.createBitmap(page.getWidth() * 2, page.getHeight() * 2,
                            Bitmap.Config.ARGB_8888);
                    // PdfRenderer leaves the background transparent. Without a white fill,
                    // OCR sees black text on a black background and finds nothing.
                    bmp.eraseColor(android.graphics.Color.WHITE);
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    page.close();

                    InputImage image = InputImage.fromBitmap(bmp, 0);
                    // Synchronise page results in order using a per-page holder
                    final String[] pageText = {""};
                    final boolean[] pageDone = {false};
                    recognizer.process(image)
                            .addOnSuccessListener(result -> {
                                pageText[0] = result.getText();
                                synchronized (lock) { pageDone[0] = true; lock.notifyAll(); }
                            })
                            .addOnFailureListener(e -> {
                                synchronized (lock) { pageDone[0] = true; lock.notifyAll(); }
                            });

                    synchronized (lock) {
                        while (!pageDone[0]) {
                            try { lock.wait(5000); } catch (InterruptedException ignored) {}
                        }
                    }

                    if (!pageText[0].isEmpty()) {
                        if (combined.length() > 0) combined.append("\n\n— Page ").append(pageIndex + 1).append(" —\n\n");
                        combined.append(pageText[0]);
                    }
                    bmp.recycle();
                }

                recognizer.close();
                renderer.close();
                pfd.close();

                String result = combined.toString().trim();
                if (result.isEmpty()) {
                    callback.onError("No text found in PDF");
                } else {
                    callback.onComplete(result);
                }
            } catch (IOException e) {
                callback.onError("Failed to read PDF: " + e.getMessage());
            }
        });
    }

    public void scanMultipleImages(Context context, java.util.List<Uri> uris, BatchScanCallback callback) {
        executor.execute(() -> {
            int total = uris.size();
            StringBuilder combined = new StringBuilder();
            TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            Object lock = new Object();

            for (int i = 0; i < total; i++) {
                callback.onProgress(i + 1, total);
                try {
                    InputImage image = InputImage.fromFilePath(context, uris.get(i));
                    final String[] pageText = {""};
                    final boolean[] pageDone = {false};

                    recognizer.process(image)
                            .addOnSuccessListener(result -> {
                                pageText[0] = result.getText();
                                synchronized (lock) { pageDone[0] = true; lock.notifyAll(); }
                            })
                            .addOnFailureListener(e -> {
                                synchronized (lock) { pageDone[0] = true; lock.notifyAll(); }
                            });

                    synchronized (lock) {
                        while (!pageDone[0]) {
                            try { lock.wait(5000); } catch (InterruptedException ignored) {}
                        }
                    }

                    if (!pageText[0].isEmpty()) {
                        if (combined.length() > 0) combined.append("\n\n— Image ").append(i + 1).append(" —\n\n");
                        combined.append(pageText[0]);
                    }
                } catch (IOException e) {
                    // skip unreadable images
                }
            }

            recognizer.close();
            String result = combined.toString().trim();
            if (result.isEmpty()) {
                callback.onError("No text found");
            } else {
                callback.onComplete(result);
            }
        });
    }
}
