package com.akshayAshokCode.textrecognition.util;

import androidx.annotation.Nullable;

/**
 * A LiveData value that should be acted on once (a snackbar, a one-off result),
 * not again when the screen is recreated and observes the LiveData afresh.
 */
public class Event<T> {

    private final T content;
    private boolean handled;

    public Event(T content) {
        this.content = content;
    }

    /** The content the first time this is called, then null. */
    @Nullable
    public T getContentIfNotHandled() {
        if (handled) return null;
        handled = true;
        return content;
    }
}
