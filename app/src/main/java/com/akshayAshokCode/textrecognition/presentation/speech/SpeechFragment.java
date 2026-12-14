package com.akshayAshokCode.textrecognition.presentation.speech;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.graphics.ColorFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.speech.tts.Voice;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.SeekBar;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.BlendModeColorFilterCompat;
import androidx.core.graphics.BlendModeCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.akshayAshokCode.textrecognition.Prefs;
import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.data.LanguageRepository;
import com.akshayAshokCode.textrecognition.databinding.FragmentSpeechBinding;
import com.akshayAshokCode.textrecognition.model.LanguageType;
import com.akshayAshokCode.textrecognition.model.VoiceType;
import com.akshayAshokCode.textrecognition.presentation.SharedTextViewModel;
import com.akshayAshokCode.textrecognition.util.PitchAndSpeedManager;
import com.akshayAshokCode.textrecognition.tts.TtsPlaybackService;
import com.akshayAshokCode.textrecognition.tts.TtsQueueManager;
import com.google.android.material.snackbar.Snackbar;

import androidx.core.content.FileProvider;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class SpeechFragment extends Fragment {

    private FragmentSpeechBinding binding;

    // Notification permission (Android 13+): asked once, the first time the user
    // starts playback, so the playback notification and its Stop button can show.
    private Runnable afterNotificationPrompt;
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                Runnable action = afterNotificationPrompt;
                afterNotificationPrompt = null;
                // Play either way: without the permission speech still works,
                // only the notification is hidden.
                if (action != null && binding != null) action.run();
            });
    private SpeechViewModel viewModel;
    private SharedTextViewModel sharedViewModel;
    private SharedPreferences prefs;

    // Service binding
    private TtsPlaybackService service;
    private boolean isBound = false;
    private boolean bindRequested = false;
    private boolean reloadLanguageOnReturn = false;
    private Locale warnedLocale;   // language we last offered a voice download for
    private boolean ttsReady = false;

    // Re-applies the text size as soon as it changes in Settings (kept as a field:
    // SharedPreferences only holds listeners weakly).
    private final SharedPreferences.OnSharedPreferenceChangeListener fontSizeListener =
            (sp, key) -> {
                if (Prefs.KEY_FONT_SIZE.equals(key) && binding != null) applyFontSize();
            };

    private ArrayAdapter<LanguageType> adapter;
    private ArrayAdapter<VoiceType>    voiceAdapter;

    // ── Service connection ────────────────────────────────────────────────────

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((TtsPlaybackService.TtsBinder) binder).getService();
            isBound = true;
            service.setCallback(playbackCallback);
            // Connect the engine with the user's language; it then reports which
            // languages and voices the device has, which fills the spinners.
            service.initForLanguage(selectedLocale());
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            isBound = false;
            service = null;
            ttsReady = false;
        }
    };

    // ── Playback callback (relayed from service, runs on calling thread) ──────

    private final TtsPlaybackService.PlaybackCallback playbackCallback =
            new TtsPlaybackService.PlaybackCallback() {

        @Override
        public void onEngineReady(Set<Voice> allVoices) {
            viewModel.setEngineVoices(allVoices);
        }

        @Override
        public void onLanguageReady(Set<Voice> voices, Locale locale) {
            ttsReady = true;
            viewModel.loadVoicesForLanguage(voices, locale);
            // Some engines (e.g. Google's) accept a language whose voice isn't on the
            // device and fetch it on first use, which fails offline. Offer the
            // download up front, once per language.
            if (!SpeechViewModel.hasInstalledVoice(voices, locale) && !locale.equals(warnedLocale)) {
                warnedLocale = locale;
                runOnUi(() -> showLanguageError(capitalize(locale.getDisplayName()), true));
            }
        }

        @Override
        public void onLanguageError(String languageName, boolean missingData) {
            ttsReady = false;
            viewModel.loadVoicesForLanguage(null, null);
            runOnUi(() -> showLanguageError(languageName, missingData));
        }

        @Override
        public void onWordHighlight(int start, int end) {
            runOnUi(() -> {
                android.text.Editable text = binding.text.getText();
                if (text == null) return;
                // Clear previous highlight spans
                ForegroundColorSpan[] old = text.getSpans(0, text.length(), ForegroundColorSpan.class);
                for (ForegroundColorSpan s : old) text.removeSpan(s);
                // Apply new highlight
                if (start >= 0 && end > start && end <= text.length()) {
                    text.setSpan(
                            new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.accent_primary)),
                            start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            });
        }

        @Override
        public void onAudioAvailable(byte[] audio) {
            runOnUi(() -> binding.audioVisualizer.updateVisualizer(audio));
        }

        @Override
        public void onPlaybackDone() {
            runOnUi(() -> {
                binding.audioVisualizer.updateVisualizer(null);
                // Clear word highlight
                android.text.Editable text = binding.text.getText();
                if (text != null) {
                    ForegroundColorSpan[] spans = text.getSpans(0, text.length(), ForegroundColorSpan.class);
                    for (ForegroundColorSpan s : spans) text.removeSpan(s);
                }
            });
        }
    };

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentSpeechBinding.inflate(inflater);
        prefs = requireActivity().getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE);
        viewModel = new ViewModelProvider(this).get(SpeechViewModel.class);
        sharedViewModel = new ViewModelProvider(requireActivity()).get(SharedTextViewModel.class);

        setupVoiceObserver();
        setupLanguageObserver();
        viewModel.showPlaceholder(selectedLocale());
        setupSeekBars();
        setupButtons();
        observeSharedText();

        // Keep the Queue button count in step with every add/remove/clear,
        // including changes made in the queue sheet.
        TtsQueueManager.getInstance().getQueue().observe(getViewLifecycleOwner(),
                items -> updateQueueBadge(items == null ? 0 : items.size()));
        prefs.registerOnSharedPreferenceChangeListener(fontSizeListener);

        return binding.getRoot();
    }

    @Override
    public void onStart() {
        super.onStart();
        Intent intent = new Intent(requireContext(), TtsPlaybackService.class);
        requireContext().startService(intent);
        // BIND_AUTO_CREATE keeps the service (and its TextToSpeech engine) alive while
        // this screen is bound, even after it calls stopSelf() at the end of an utterance.
        // Without it the service was destroyed after the first playback and Talk went silent.
        bindRequested = requireContext().bindService(intent, connection, Context.BIND_AUTO_CREATE);
    }

    @Override
    public void onResume() {
        super.onResume();
        applyFontSize();
        if (isBound && service != null) {
            service.setCallback(playbackCallback);
            // Back from the voice installer: reconnect so newly downloaded voices
            // (and the language list's "download needed" labels) are picked up.
            if (reloadLanguageOnReturn) {
                reloadLanguageOnReturn = false;
                ttsReady = false;
                service.initForLanguage(selectedLocale());
            }
        }
    }

    private void updateQueueBadge(int size) {
        if (binding == null) return;
        binding.viewQueue.setText(size > 0
                ? getString(R.string.queue_view, size)
                : "Queue");
    }

    @Override
    public void onStop() {
        if (isBound && service != null) service.clearCallback();
        if (bindRequested) {
            requireContext().unbindService(connection);
            bindRequested = false;
        }
        isBound = false;
        service = null;
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        prefs.unregisterOnSharedPreferenceChangeListener(fontSizeListener);
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden && isBound && service != null && service.isSpeaking()) {
            // Keep playing; just clear the UI callback to avoid updates to invisible views
            service.clearCallback();
        } else if (!hidden && isBound && service != null) {
            service.setCallback(playbackCallback);
        }
    }

    // ── Setup helpers ─────────────────────────────────────────────────────────

    private void setupVoiceObserver() {
        viewModel.getVoices().observe(getViewLifecycleOwner(), voiceTypes -> {
            if (voiceTypes.isEmpty()) {
                binding.voiceSpinner.setVisibility(View.GONE);
                return;
            }
            voiceAdapter = new ArrayAdapter<>(getContext(), R.layout.custom_spinner_item, voiceTypes);
            voiceAdapter.setDropDownViewResource(R.layout.custom_spinner_dropdown_item);
            binding.voiceSpinner.setAdapter(voiceAdapter);
            binding.voiceSpinner.setVisibility(View.VISIBLE);
        });

        binding.voiceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (voiceAdapter == null) return;
                VoiceType selected = voiceAdapter.getItem(pos);
                if (selected != null && isBound && service != null) {
                    service.setVoice(selected.getVoice());
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void setupLanguageObserver() {
        viewModel.getLanguages().observe(getViewLifecycleOwner(), languageTypes -> {
            LanguageType[] arr = languageTypes.toArray(new LanguageType[0]);
            adapter = new ArrayAdapter<>(getContext(), R.layout.custom_spinner_item, arr);
            adapter.setDropDownViewResource(R.layout.custom_spinner_dropdown_item);
            binding.spinner.setAdapter(adapter);
            int pos = positionFor(selectedLocale());
            if (pos >= 0) binding.spinner.setSelection(pos, false);
        });

        binding.spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                if (adapter == null) return;
                LanguageType selected = adapter.getItem(i);
                if (selected == null) return;
                Locale locale = selected.getLocale();
                prefs.edit().putString(Prefs.KEY_LANGUAGE_TAG, locale.toLanguageTag()).apply();
                // The engine is already set up for this language (e.g. the list was
                // just rebuilt around the current choice): nothing to do.
                if (isBound && service != null && locale.equals(service.getCurrentLocale())) return;
                ttsReady = false;
                if (isBound && service != null) service.initForLanguage(locale);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    /**
     * The language to speak in: the user's saved choice, else (first run, or an
     * upgrade from the old fixed list, which saved a position) the matching entry
     * of that list, else the device's language.
     */
    @SuppressWarnings("deprecation") // reads the old setting once, to migrate it
    private Locale selectedLocale() {
        String tag = prefs.getString(Prefs.KEY_LANGUAGE_TAG, null);
        if (tag != null) return Locale.forLanguageTag(tag);
        int oldIndex = prefs.getInt(Prefs.KEY_LANGUAGE_INDEX, -1);
        List<LanguageType> oldList = new LanguageRepository().getLanguageData();
        if (oldIndex >= 0 && oldIndex < oldList.size()) return oldList.get(oldIndex).getLocale();
        return Locale.getDefault();
    }

    /** Best spinner position for {@code locale}: exact match, then same language, then US English. */
    private int positionFor(Locale locale) {
        if (adapter == null || adapter.getCount() == 0) return -1;
        int sameLanguage = -1;
        int english = -1;
        for (int i = 0; i < adapter.getCount(); i++) {
            Locale l = adapter.getItem(i).getLocale();
            if (l.equals(locale)) return i;
            if (sameLanguage < 0 && l.getLanguage().equals(locale.getLanguage())) sameLanguage = i;
            if (english < 0 && l.equals(Locale.US)) english = i;
        }
        if (sameLanguage >= 0) return sameLanguage;
        return english >= 0 ? english : 0;
    }

    private static String capitalize(String s) {
        return s == null || s.isEmpty() ? "" : s.substring(0, 1).toUpperCase(Locale.getDefault()) + s.substring(1);
    }

    /** Tells the user the language can't be spoken yet and, where possible, offers the download (#66). */
    private void showLanguageError(String languageName, boolean missingData) {
        String message = getString(missingData ? R.string.language_missing_data : R.string.language_unsupported,
                languageName);
        Snackbar bar = Snackbar.make(binding.talk, message, Snackbar.LENGTH_LONG);
        Intent install = isBound && service != null ? service.buildInstallVoiceDataIntent() : null;
        if (install != null) {
            bar.setDuration(8000);   // long enough to read and reach the button
            bar.setAction(missingData ? R.string.install_voice : R.string.get_voices, v -> {
                try {
                    reloadLanguageOnReturn = true;
                    startActivity(install);
                } catch (ActivityNotFoundException e) {
                    reloadLanguageOnReturn = false;
                    Snackbar.make(binding.talk, R.string.no_voice_installer, Snackbar.LENGTH_SHORT).show();
                }
            });
        }
        bar.show();
    }

    private void tintSeekBar(SeekBar seekBar, int progress) {
        int color = ContextCompat.getColor(requireContext(), viewModel.getColor(progress));
        ColorFilter filter = BlendModeColorFilterCompat
                .createBlendModeColorFilterCompat(color, BlendModeCompat.SRC_IN);
        seekBar.getProgressDrawable().setColorFilter(filter);
        seekBar.getThumb().setColorFilter(filter);
    }

    private void setupSeekBars() {
        binding.pitch.setProgress(prefs.getInt(Prefs.KEY_PITCH, 50));
        binding.speed.setProgress(prefs.getInt(Prefs.KEY_SPEED, 50));
        // Colour the sliders for their restored values; the listener below only
        // fires on later changes.
        tintSeekBar(binding.pitch, binding.pitch.getProgress());
        tintSeekBar(binding.speed, binding.speed.getProgress());

        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int i, boolean fromUser) {
                tintSeekBar(seekBar, i);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                String key = seekBar.getId() == R.id.pitch ? Prefs.KEY_PITCH : Prefs.KEY_SPEED;
                prefs.edit().putInt(key, seekBar.getProgress()).apply();
                if (isBound && service != null && service.isSpeaking()) speak();
            }
        };
        binding.pitch.setOnSeekBarChangeListener(listener);
        binding.speed.setOnSeekBarChangeListener(listener);
    }

    private void setupButtons() {
        binding.talk.setOnClickListener(v -> {
            if (binding.text.getText().toString().trim().isEmpty()) {
                Snackbar.make(binding.talk, "No text entered", Snackbar.LENGTH_SHORT).show();
                return;
            }
            InputMethodManager imm = (InputMethodManager) requireActivity()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(v.getApplicationWindowToken(), 0);
            withNotificationPermission(this::speak);
        });
        binding.stop.setOnClickListener(v -> {
            // Stop ends queue playback too, so the next item doesn't start.
            if (isBound && service != null) service.stopQueue();
        });

        binding.addToQueue.setOnClickListener(v -> {
            String text = binding.text.getText().toString().trim();
            if (text.isEmpty()) {
                Snackbar.make(binding.talk, getString(R.string.queue_no_text), Snackbar.LENGTH_SHORT).show();
                return;
            }
            String title = text.length() > 40 ? text.substring(0, 40) + "…" : text;
            TtsQueueManager.getInstance().add(title, text);
            int newSize = TtsQueueManager.getInstance().getSize();
            Snackbar.make(binding.talk,
                    getString(R.string.queue_added, newSize),
                    Snackbar.LENGTH_SHORT).show();
        });

        binding.viewQueue.setOnClickListener(v -> {
            QueueBottomSheet sheet = new QueueBottomSheet();
            sheet.setListener(() -> withNotificationPermission(() -> {
                if (binding == null) return;
                if (!isBound || service == null || !ttsReady) {
                    Snackbar.make(binding.talk, getString(R.string.queue_tts_not_ready), Snackbar.LENGTH_SHORT).show();
                    return;
                }
                float pitch = new com.akshayAshokCode.textrecognition.util.PitchAndSpeedManager().getPitch(binding.pitch);
                float speed = new com.akshayAshokCode.textrecognition.util.PitchAndSpeedManager().getSpeed(binding.speed);
                service.playQueue(pitch, speed);
            }));
            sheet.show(getParentFragmentManager(), "queue");
        });

        binding.exportAudio.setOnClickListener(v -> {
            if (binding.text.getText().toString().trim().isEmpty()) {
                Snackbar.make(binding.talk, "No text to export", Snackbar.LENGTH_SHORT).show();
                return;
            }
            if (!isBound || service == null || !ttsReady) {
                Snackbar.make(binding.talk, "TTS not ready yet", Snackbar.LENGTH_SHORT).show();
                return;
            }
            Snackbar.make(binding.talk, getString(R.string.exporting_audio), Snackbar.LENGTH_SHORT).show();
            float pitch = new com.akshayAshokCode.textrecognition.util.PitchAndSpeedManager().getPitch(binding.pitch);
            float speed = new com.akshayAshokCode.textrecognition.util.PitchAndSpeedManager().getSpeed(binding.speed);
            service.exportToFile(binding.text.getText().toString(), pitch, speed, new TtsPlaybackService.ExportCallback() {
                @Override
                public void onExportSuccess(File file) {
                    runOnUi(() -> {
                        Uri uri = FileProvider.getUriForFile(requireContext(),
                                requireContext().getPackageName() + ".fileprovider", file);
                        Intent share = new Intent(Intent.ACTION_SEND);
                        share.setType("audio/wav");
                        share.putExtra(Intent.EXTRA_STREAM, uri);
                        // Lets the share sheet itself read the file to show its preview.
                        share.setClipData(ClipData.newRawUri(null, uri));
                        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(Intent.createChooser(share, getString(R.string.export_success)));
                    });
                }
                @Override
                public void onExportFailure(String reason) {
                    runOnUi(() ->
                            Snackbar.make(binding.talk, getString(R.string.export_error), Snackbar.LENGTH_LONG).show());
                }
            });
        });
    }

    // ── Shared text + auto language selection ─────────────────────────────────

    private void observeSharedText() {
        sharedViewModel.getPendingText().observe(getViewLifecycleOwner(), text -> {
            if (text == null) return;
            binding.text.setText(text);
            sharedViewModel.clearPendingText();
            boolean autoRead = prefs.getBoolean(Prefs.KEY_AUTO_READ, false);
            if (autoRead && ttsReady) speak();
        });

        // Auto-select language detected from OCR result (FR-3.2)
        sharedViewModel.getDetectedLanguageCode().observe(getViewLifecycleOwner(), code -> {
            if (code == null || adapter == null) return;
            sharedViewModel.clearLanguageCode();
            // Already speaking this language (in whichever region the user picked).
            int current = binding.spinner.getSelectedItemPosition();
            if (current >= 0 && current < adapter.getCount()
                    && adapter.getItem(current).getLocale().getLanguage().equals(code)) return;
            // Prefer the device's own region for that language, then one with voices installed.
            String country = Locale.getDefault().getCountry();
            Locale preferred = Locale.forLanguageTag(country.isEmpty() ? code : code + "-" + country);
            int best = -1;
            for (int i = 0; i < adapter.getCount(); i++) {
                LanguageType lt = adapter.getItem(i);
                if (lt == null || !lt.getLocale().getLanguage().equals(code)) continue;
                if (lt.getLocale().equals(preferred)) { best = i; break; }
                if (best < 0 || (adapter.getItem(best).needsDownload() && !lt.needsDownload())) best = i;
            }
            if (best >= 0) {
                LanguageType lt = adapter.getItem(best);
                binding.spinner.setSelection(best);
                Snackbar.make(binding.talk,
                        getString(R.string.language_auto_selected, lt.getLocale().getDisplayLanguage()),
                        Snackbar.LENGTH_SHORT).show();
            }
        });
    }

    // ── Speak ─────────────────────────────────────────────────────────────────

    private void speak() {
        if (!isBound || service == null || !ttsReady) return;
        float pitch = new PitchAndSpeedManager().getPitch(binding.pitch);
        float speed = new PitchAndSpeedManager().getSpeed(binding.speed);
        service.speak(binding.text.getText().toString(), pitch, speed);
    }

    // ── Font size ─────────────────────────────────────────────────────────────

    private void applyFontSize() {
        int idx = prefs.getInt(Prefs.KEY_FONT_SIZE, 1);
        float sp = Prefs.FONT_SIZES[idx < Prefs.FONT_SIZES.length ? idx : 1];
        binding.text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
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

    /**
     * Runs {@code action}, first asking for notification permission if this is
     * Android 13+, it isn't granted, and we haven't asked before. Never asks twice.
     */
    private void withNotificationPermission(Runnable action) {
        boolean needsAsking = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean(Prefs.KEY_NOTIFICATION_ASKED, false);
        if (!needsAsking) {
            action.run();
            return;
        }
        prefs.edit().putBoolean(Prefs.KEY_NOTIFICATION_ASKED, true).apply();
        afterNotificationPrompt = action;
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
    }
}
