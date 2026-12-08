package com.akshayAshokCode.textrecognition.presentation;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class SharedTextViewModel extends ViewModel {

    private final MutableLiveData<String> pendingText          = new MutableLiveData<>();
    private final MutableLiveData<String> detectedLanguageCode = new MutableLiveData<>();
    private final MutableLiveData<String> liveCameraText       = new MutableLiveData<>();

    public LiveData<String> getPendingText()          { return pendingText; }
    public LiveData<String> getDetectedLanguageCode() { return detectedLanguageCode; }
    public LiveData<String> getLiveCameraText()       { return liveCameraText; }

    public void sendText(String text)             { pendingText.setValue(text); }
    public void clearPendingText()                { pendingText.setValue(null); }

    public void sendLanguageCode(String code)     { detectedLanguageCode.setValue(code); }
    public void clearLanguageCode()               { detectedLanguageCode.setValue(null); }

    public void sendLiveCameraText(String text)   { liveCameraText.setValue(text); }
    public void clearLiveCameraText()             { liveCameraText.setValue(null); }
}
