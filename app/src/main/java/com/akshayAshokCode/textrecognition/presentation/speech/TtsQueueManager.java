package com.akshayAshokCode.textrecognition.presentation.speech;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.akshayAshokCode.textrecognition.model.TtsQueueItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class TtsQueueManager {

    private static TtsQueueManager instance;

    private final MutableLiveData<List<TtsQueueItem>> queueLiveData =
            new MutableLiveData<>(new ArrayList<>());

    private int currentIndex = -1;

    private TtsQueueManager() {}

    public static synchronized TtsQueueManager getInstance() {
        if (instance == null) instance = new TtsQueueManager();
        return instance;
    }

    public void add(String title, String text) {
        List<TtsQueueItem> copy = mutableCopy();
        copy.add(new TtsQueueItem(UUID.randomUUID().toString(), title, text));
        publish(Collections.unmodifiableList(copy));
    }

    public void remove(String id) {
        List<TtsQueueItem> copy = mutableCopy();
        int removedIdx = -1;
        for (int i = 0; i < copy.size(); i++) {
            if (copy.get(i).id.equals(id)) { removedIdx = i; break; }
        }
        if (removedIdx < 0) return;
        copy.remove(removedIdx);
        if (removedIdx <= currentIndex) currentIndex--;
        publish(Collections.unmodifiableList(copy));
    }

    public void clear() {
        currentIndex = -1;
        publish(new ArrayList<>());
    }

    public LiveData<List<TtsQueueItem>> getQueue() { return queueLiveData; }

    public int getSize() {
        List<TtsQueueItem> q = queueLiveData.getValue();
        return q != null ? q.size() : 0;
    }

    public int getCurrentIndex() { return currentIndex; }

    public TtsQueueItem current() {
        List<TtsQueueItem> q = queueLiveData.getValue();
        if (q == null || currentIndex < 0 || currentIndex >= q.size()) return null;
        return q.get(currentIndex);
    }

    public TtsQueueItem advance() {
        List<TtsQueueItem> q = queueLiveData.getValue();
        if (q == null || q.isEmpty()) return null;
        currentIndex++;
        if (currentIndex >= q.size()) { currentIndex = q.size(); return null; }
        return q.get(currentIndex);
    }

    public boolean hasNext() {
        List<TtsQueueItem> q = queueLiveData.getValue();
        return q != null && (currentIndex + 1) < q.size();
    }

    public void resetIndex() { currentIndex = -1; }

    public TtsQueueItem startFromBeginning() {
        currentIndex = -1;
        return advance();
    }

    /** Updates the queue synchronously on the main thread so getSize() and observers see it at once. */
    private void publish(List<TtsQueueItem> list) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            queueLiveData.setValue(list);
        } else {
            queueLiveData.postValue(list);
        }
    }

    private List<TtsQueueItem> mutableCopy() {
        List<TtsQueueItem> existing = queueLiveData.getValue();
        return existing != null ? new ArrayList<>(existing) : new ArrayList<>();
    }
}
