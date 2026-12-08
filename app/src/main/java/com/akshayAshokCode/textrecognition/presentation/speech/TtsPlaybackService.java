package com.akshayAshokCode.textrecognition.presentation.speech;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.IBinder;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.io.File;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.model.TtsQueueItem;
import com.akshayAshokCode.textrecognition.presentation.MainActivity;

import java.util.Locale;
import java.util.Set;

public class TtsPlaybackService extends Service {

    public interface PlaybackCallback {
        void onLanguageReady(Set<Voice> voices);
        void onLanguageError(String languageName);
        void onWordHighlight(int start, int end);
        void onAudioAvailable(byte[] audio);
        void onPlaybackDone();
        default void onQueueItemStarted(int index, int total, String title) {}
        default void onQueueFinished() {}
    }

    public interface ExportCallback {
        void onExportSuccess(File file);
        void onExportFailure(String reason);
    }

    private static final String CHANNEL_ID = "tts_playback";
    private static final int    NOTIF_ID   = 1001;
    public  static final String ACTION_STOP = "com.akshayAshokCode.tts.STOP";

    private final IBinder binder = new TtsBinder();
    private TextToSpeech  tts;
    private PlaybackCallback callback;
    private boolean ttsReady    = false;
    private boolean queueMode   = false;
    private float   queuePitch  = 1f;
    private float   queueSpeed  = 1f;

    public class TtsBinder extends Binder {
        public TtsPlaybackService getService() { return TtsPlaybackService.this; }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public IBinder onBind(Intent intent) { return binder; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Notification Stop ends the whole queue, not just the current item.
        if (intent != null && ACTION_STOP.equals(intent.getAction())) stopQueue();
        return START_NOT_STICKY;
    }

    // ── Public API (called from bound fragment) ───────────────────────────────

    public void setCallback(PlaybackCallback cb)  { this.callback = cb; }
    public void clearCallback()                    { this.callback = null; }
    public boolean isReady()                       { return ttsReady; }
    public boolean isSpeaking()                    { return tts != null && tts.isSpeaking(); }

    public void initForLanguage(Locale locale) {
        ttsReady = false;
        if (tts != null) { tts.stop(); tts.shutdown(); }
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            int result = tts.setLanguage(locale);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                if (callback != null) callback.onLanguageError(locale.getDisplayName());
            } else {
                ttsReady = true;
                if (callback != null) callback.onLanguageReady(tts.getVoices());
            }
        });
    }

    public void setVoice(Voice voice) {
        if (tts != null) tts.setVoice(voice);
    }

    public void speak(String text, float pitch, float speed) {
        speakWithSystemTts(text, pitch, speed);
    }

    private void speakWithSystemTts(String text, float pitch, float speed) {
        if (tts == null || !ttsReady) return;
        // A single Talk replaces any queue playback in progress.
        queueMode = false;
        tts.setPitch(pitch);
        tts.setSpeechRate(speed);
        tts.setOnUtteranceProgressListener(utteranceListener);
        startForegroundCompat(buildNotification(text));
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID);
    }

    public void stop() {
        if (tts != null && tts.isSpeaking()) tts.stop();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        if (callback != null) callback.onPlaybackDone();
    }

    public void playQueue(float pitch, float speed) {
        TtsQueueManager mgr = TtsQueueManager.getInstance();
        if (mgr.getSize() == 0 || tts == null || !ttsReady) return;
        queueMode  = true;
        queuePitch = pitch;
        queueSpeed = speed;
        mgr.resetIndex();
        playNextQueueItem();
    }

    private void playNextQueueItem() {
        TtsQueueManager mgr = TtsQueueManager.getInstance();
        TtsQueueItem item = mgr.advance();
        if (item == null) {
            queueMode = false;
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            if (callback != null) callback.onQueueFinished();
            return;
        }
        int idx   = mgr.getCurrentIndex();
        int total = mgr.getSize();
        if (callback != null) callback.onQueueItemStarted(idx, total, item.title);
        tts.setPitch(queuePitch);
        tts.setSpeechRate(queueSpeed);
        tts.setOnUtteranceProgressListener(utteranceListener);
        startForegroundCompat(buildQueueNotification(item.title, idx + 1, total));
        tts.speak(item.text, TextToSpeech.QUEUE_FLUSH, null,
                TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID);
    }

    public void stopQueue() {
        queueMode = false;
        TtsQueueManager.getInstance().resetIndex();
        stop();
    }

    public void exportToFile(String text, float pitch, float speed, ExportCallback exportCb) {
        if (tts == null || !ttsReady) {
            exportCb.onExportFailure("TTS not ready");
            return;
        }
        tts.setPitch(pitch);
        tts.setSpeechRate(speed);

        File dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        if (dir == null) dir = getFilesDir();
        String fileName = "tts_export_" + System.currentTimeMillis() + ".wav";
        File outFile = new File(dir, fileName);

        Bundle params = new Bundle();
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "export");

        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) {
                exportCb.onExportSuccess(outFile);
                // restore normal listener
                tts.setOnUtteranceProgressListener(utteranceListener);
            }
            @Override public void onError(String id) {
                exportCb.onExportFailure("Synthesis failed");
                tts.setOnUtteranceProgressListener(utteranceListener);
            }
        });
        tts.synthesizeToFile(text, params, outFile, "export");
    }

    // ── TTS listener ──────────────────────────────────────────────────────────

    private final UtteranceProgressListener utteranceListener = new UtteranceProgressListener() {
        @Override public void onStart(String id) {}

        @Override
        public void onDone(String id) {
            if (queueMode && TtsQueueManager.getInstance().hasNext()) {
                playNextQueueItem();
                return;
            }
            queueMode = false;
            ServiceCompat.stopForeground(TtsPlaybackService.this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
            if (callback != null) callback.onPlaybackDone();
        }

        @Override
        public void onError(String id) {
            ServiceCompat.stopForeground(TtsPlaybackService.this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
        }

        @Override
        public void onStop(String id, boolean interrupted) {
            super.onStop(id, interrupted);
            ServiceCompat.stopForeground(TtsPlaybackService.this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        }

        @Override
        public void onRangeStart(String id, int start, int end, int frame) {
            super.onRangeStart(id, start, end, frame);
            if (callback != null) callback.onWordHighlight(start, end);
        }

        @Override
        public void onAudioAvailable(String id, byte[] audio) {
            super.onAudioAvailable(id, audio);
            if (callback != null) callback.onAudioAvailable(audio);
        }
    };

    // ── Notification ──────────────────────────────────────────────────────────

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, notification);
        }
    }

    private Notification buildNotification(String text) {
        String preview = text.length() > 60 ? text.substring(0, 60) + "…" : text;

        Intent stopIntent = new Intent(this, TtsPlaybackService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE);

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Speaking…")
                .setContentText(preview)
                .setSmallIcon(R.drawable.volume_icon)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private Notification buildQueueNotification(String title, int current, int total) {
        Intent stopIntent = new Intent(this, TtsPlaybackService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE);

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE);

        String titleText = title.isEmpty() ? "Track " + current : title;

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Queue  " + current + " / " + total)
                .setContentText(titleText)
                .setSmallIcon(R.drawable.volume_icon)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_pause, "Stop", stopPi)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Text-to-Speech Playback", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shown while text is being spoken");
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    @Override
    public void onDestroy() {
        if (tts != null) { tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }
}
