package com.akshayAshokCode.textrecognition;

public final class Prefs {
    private Prefs() {}

    public static final String NAME = "TTS_PREFS";

    // Scanner
    public static final String KEY_AUTO_READ      = "auto_read";

    // Speech
    public static final String KEY_NOTIFICATION_ASKED = "notification_permission_asked";
    /** @deprecated position in the old fixed language list; read once to migrate to {@link #KEY_LANGUAGE_TAG}. */
    @Deprecated
    public static final String KEY_LANGUAGE_INDEX = "language_index";
    public static final String KEY_LANGUAGE_TAG   = "language_tag";   // BCP 47, e.g. "en-US"
    public static final String KEY_PITCH          = "pitch";
    public static final String KEY_SPEED          = "speed";

    // Appearance (used by SettingsBottomSheet + App)
    public static final String KEY_THEME          = "theme";       // 0=Dark,1=Light,2=System
    public static final String KEY_FONT_SIZE      = "font_size";   // 0=Small,1=Medium,2=Large

    // Font size values in sp
    public static final float[] FONT_SIZES = {14f, 16f, 20f};

}
