package com.akshayAshokCode.textrecognition.presentation.speech;

import android.app.Application;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.data.LanguageRepository;
import com.akshayAshokCode.textrecognition.model.LanguageType;
import com.akshayAshokCode.textrecognition.model.VoiceType;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class SpeechViewModel extends AndroidViewModel {

    private final MutableLiveData<List<LanguageType>> languages = new MutableLiveData<>();
    private final MutableLiveData<List<VoiceType>> voices = new MutableLiveData<>();

    public SpeechViewModel(@NonNull Application application) {
        super(application);
    }

    /** Languages the device's speech engine offers; empty until the engine reports in. */
    public LiveData<List<LanguageType>> getLanguages() { return languages; }

    public LiveData<List<VoiceType>> getVoices() { return voices; }

    // ── Languages (#13, #66) ──────────────────────────────────────────────────

    /**
     * Builds the language list from every voice the engine reports, one entry per
     * locale, sorted by name. Languages whose voices aren't on the device yet are
     * labelled so the user knows they need a download. Falls back to the built-in
     * list if the engine reports no voices (some third-party engines don't).
     * Publishes only when the list actually changed, so the spinner isn't reset.
     */
    public void setEngineVoices(Set<Voice> allVoices) {
        List<LanguageType> list = (allVoices == null || allVoices.isEmpty())
                ? new LanguageRepository().getLanguageData()
                : languagesFromVoices(allVoices);
        if (!sameLanguages(list, languages.getValue())) languages.postValue(list);
    }

    private List<LanguageType> languagesFromVoices(Set<Voice> allVoices) {
        // locale -> best availability among its voices
        Map<Locale, Availability> byLocale = new LinkedHashMap<>();
        for (Voice v : allVoices) {
            Locale locale = v.getLocale();
            if (locale == null || locale.getLanguage().isEmpty()) continue;
            Availability a = Availability.of(v);
            Availability current = byLocale.get(locale);
            if (current == null || a.ordinal() < current.ordinal()) byLocale.put(locale, a);
        }

        Application app = getApplication();
        List<LanguageType> list = new ArrayList<>();
        for (Map.Entry<Locale, Availability> e : byLocale.entrySet()) {
            String name = capitalize(e.getKey().getDisplayName());
            Availability a = e.getValue();
            if (a == Availability.NEEDS_INTERNET) {
                name = app.getString(R.string.language_needs_internet, name);
            } else if (a == Availability.NOT_DOWNLOADED) {
                name = app.getString(R.string.language_needs_download, name);
            }
            list.add(new LanguageType(name, e.getKey(), a == Availability.NOT_DOWNLOADED));
        }
        Collator collator = Collator.getInstance();
        list.sort((x, y) -> collator.compare(x.getName(), y.getName()));
        return list;
    }

    private static boolean sameLanguages(List<LanguageType> a, List<LanguageType> b) {
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).getName().equals(b.get(i).getName())
                    || !a.get(i).getLocale().equals(b.get(i).getLocale())) return false;
        }
        return true;
    }

    /**
     * Shows just the saved language until the engine reports its full list, so
     * the spinner isn't blank while the engine starts (it can take a few seconds).
     */
    public void showPlaceholder(Locale locale) {
        if (languages.getValue() != null || locale == null) return;
        List<LanguageType> one = new ArrayList<>();
        one.add(new LanguageType(capitalize(locale.getDisplayName()), locale));
        languages.setValue(one);
    }

    // ── Voices (#10, #13) ─────────────────────────────────────────────────────

    /**
     * Lists the voices for {@code locale}, best first: downloaded offline voices,
     * then ones that stream over the internet, then ones not downloaded yet, each
     * group by quality. Voices for the exact region are preferred; if there are
     * none, other regions of the same language are shown with their region named.
     */
    public void loadVoicesForLanguage(Set<Voice> availableVoices, Locale locale) {
        List<Voice> exact = new ArrayList<>();
        List<Voice> sameLanguage = new ArrayList<>();
        if (availableVoices != null && locale != null) {
            for (Voice v : availableVoices) {
                if (v.getLocale() == null) continue;
                if (v.getLocale().equals(locale)) exact.add(v);
                else if (v.getLocale().getLanguage().equals(locale.getLanguage())) sameLanguage.add(v);
            }
        }
        boolean showRegion = exact.isEmpty();
        List<Voice> chosen = showRegion ? sameLanguage : exact;
        chosen.sort(Comparator
                .comparing((Voice v) -> Availability.of(v).ordinal())
                .thenComparing(Voice::getQuality, Comparator.reverseOrder())
                .thenComparing(Voice::getName));

        Application app = getApplication();
        List<VoiceType> voiceList = new ArrayList<>();
        int n = 1;
        for (Voice v : chosen) {
            String quality = app.getString(qualityLabel(v.getQuality()));
            String availability = app.getString(Availability.of(v).label);
            String label = showRegion
                    ? app.getString(R.string.voice_label_region, n,
                        v.getLocale().getDisplayCountry(), quality, availability)
                    : app.getString(R.string.voice_label, n, quality, availability);
            voiceList.add(new VoiceType(label, v));
            n++;
        }
        voices.postValue(voiceList);
    }

    /** True if {@code locale} has at least one voice installed on the device (offline or streamed). */
    public static boolean hasInstalledVoice(Set<Voice> allVoices, Locale locale) {
        if (allVoices == null || locale == null) return false;
        boolean anyForLanguage = false;
        for (Voice v : allVoices) {
            if (v.getLocale() == null || !v.getLocale().getLanguage().equals(locale.getLanguage())) continue;
            anyForLanguage = true;
            if (v.getLocale().equals(locale) && Availability.of(v) != Availability.NOT_DOWNLOADED) return true;
        }
        // Engines that report no voices for the language at all: nothing to offer, don't warn.
        return !anyForLanguage;
    }

    private static int qualityLabel(int quality) {
        if (quality >= Voice.QUALITY_VERY_HIGH) return R.string.voice_quality_very_high;
        if (quality >= Voice.QUALITY_HIGH) return R.string.voice_quality_high;
        if (quality >= Voice.QUALITY_NORMAL) return R.string.voice_quality_normal;
        return R.string.voice_quality_low;
    }

    /** How usable a voice is right now; declaration order is best first. */
    private enum Availability {
        OFFLINE(R.string.voice_offline),
        NEEDS_INTERNET(R.string.voice_needs_internet),
        NOT_DOWNLOADED(R.string.voice_not_downloaded);

        final int label;

        Availability(int label) { this.label = label; }

        static Availability of(Voice v) {
            Set<String> features = v.getFeatures();
            if (features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                return NOT_DOWNLOADED;
            }
            return v.isNetworkConnectionRequired() ? NEEDS_INTERNET : OFFLINE;
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return Objects.toString(s, "");
        return s.substring(0, 1).toUpperCase(Locale.getDefault()) + s.substring(1);
    }

    // ── Sliders ───────────────────────────────────────────────────────────────

    public int getColor(int i) {
        int color;
        if (i <= 30) {
            color = R.color.seekbar_low;
        } else if (i <= 70) {
            color = R.color.seekbar_mid;
        } else {
            color = R.color.seekbar_high;
        }
        return color;
    }
}
