package com.akshayAshokCode.textrecognition.model;

import androidx.annotation.NonNull;

import java.util.Locale;

public class LanguageType {
    private String name;
    private Locale locale;
    // True when the speech engine knows this language but has no voice for it
    // installed on the device yet (#66: the user can download one).
    private boolean needsDownload;

    public LanguageType(String name, Locale locale) {
        this.name = name;
        this.locale = locale;
    }

    public LanguageType(String name, Locale locale, boolean needsDownload) {
        this.name = name;
        this.locale = locale;
        this.needsDownload = needsDownload;
    }

    public boolean needsDownload() {
        return needsDownload;
    }

    public LanguageType() {
    }

    @NonNull
    @Override
    public String toString() {
        return name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Locale getLocale() {
        return locale;
    }

    public void setLocale(Locale locale) {
        this.locale = locale;
    }
}
