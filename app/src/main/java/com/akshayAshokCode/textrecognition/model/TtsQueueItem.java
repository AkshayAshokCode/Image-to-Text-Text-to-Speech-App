package com.akshayAshokCode.textrecognition.model;

public class TtsQueueItem {
    public final String id;
    public final String title;
    public final String text;

    public TtsQueueItem(String id, String title, String text) {
        this.id    = id;
        this.title = title;
        this.text  = text;
    }
}
