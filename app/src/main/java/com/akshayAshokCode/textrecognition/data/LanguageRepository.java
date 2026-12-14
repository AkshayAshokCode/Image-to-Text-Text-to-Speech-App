package com.akshayAshokCode.textrecognition.data;

import com.akshayAshokCode.textrecognition.model.LanguageType;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class LanguageRepository {
    public List<LanguageType> getLanguageData() {

        LanguageType[] languageTypes = new LanguageType[30];
        languageTypes[0] = new LanguageType("American English", Locale.US);
        languageTypes[1] = new LanguageType("British English", Locale.UK);
        languageTypes[2] = new LanguageType("Chinese (Mandarin)", Locale.CHINA);
        languageTypes[3] = new LanguageType("Spanish", Locale.forLanguageTag("es-ES"));
        languageTypes[4] = new LanguageType("Hindi", Locale.forLanguageTag("hi-IN"));
        languageTypes[5] = new LanguageType("Arabic", Locale.forLanguageTag("ar-SA"));
        languageTypes[6] = new LanguageType("Portuguese", Locale.forLanguageTag("pt-BR"));
        languageTypes[7] = new LanguageType("Russian", Locale.forLanguageTag("ru-RU"));
        languageTypes[8] = new LanguageType("Japanese", Locale.JAPAN);
        languageTypes[9] = new LanguageType("German", Locale.GERMANY);
        languageTypes[10] = new LanguageType("Korean", Locale.KOREA);
        languageTypes[11] = new LanguageType("French", Locale.FRANCE);
        languageTypes[12] = new LanguageType("Persian (Farsi)", Locale.forLanguageTag("fa-IR"));
        languageTypes[13] = new LanguageType("Turkish", Locale.forLanguageTag("tr-TR"));
        languageTypes[14] = new LanguageType("Italian", Locale.ITALY);
        languageTypes[15] = new LanguageType("Bengali", Locale.forLanguageTag("bn-IN"));
        languageTypes[16] = new LanguageType("Telugu", Locale.forLanguageTag("te-IN"));
        languageTypes[17] = new LanguageType("Marathi", Locale.forLanguageTag("mr-IN"));
        languageTypes[18] = new LanguageType("Tamil", Locale.forLanguageTag("ta-IN"));
        languageTypes[19] = new LanguageType("Urdu", Locale.forLanguageTag("ur-PK"));
        languageTypes[20] = new LanguageType("Gujarati", Locale.forLanguageTag("gu-IN"));
        languageTypes[21] = new LanguageType("Kannada", Locale.forLanguageTag("kn-IN"));
        languageTypes[22] = new LanguageType("Malayalam", Locale.forLanguageTag("ml-IN"));
        languageTypes[23] = new LanguageType("Punjabi", Locale.forLanguageTag("pa-IN"));
        languageTypes[24] = new LanguageType("Polish", Locale.forLanguageTag("pl-PL"));
        languageTypes[25] = new LanguageType("Dutch", Locale.forLanguageTag("nl-NL"));
        languageTypes[26] = new LanguageType("Finnish", Locale.forLanguageTag("fi-FI"));
        languageTypes[27] = new LanguageType("Swedish", Locale.forLanguageTag("sv-SE"));
        languageTypes[28] = new LanguageType("Norwegian", Locale.forLanguageTag("no-NO"));
        languageTypes[29] = new LanguageType("Danish", Locale.forLanguageTag("da-DK"));


        return Arrays.asList(languageTypes.clone());
    }
}
