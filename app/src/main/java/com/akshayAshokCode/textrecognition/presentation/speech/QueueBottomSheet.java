package com.akshayAshokCode.textrecognition.presentation.speech;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.akshayAshokCode.textrecognition.R;
import com.akshayAshokCode.textrecognition.model.TtsQueueItem;
import com.akshayAshokCode.textrecognition.tts.TtsQueueManager;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.ArrayList;
import java.util.List;

public class QueueBottomSheet extends BottomSheetDialogFragment {

    public interface QueueActionListener {
        void onPlayQueue();
    }

    private QueueActionListener listener;

    public void setListener(QueueActionListener l) { this.listener = l; }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_queue, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        ListView listView   = view.findViewById(R.id.queue_list);
        TextView emptyView  = view.findViewById(R.id.queue_empty);
        TtsQueueManager mgr = TtsQueueManager.getInstance();

        List<TtsQueueItem> snapshot = new ArrayList<>();
        List<TtsQueueItem> live = mgr.getQueue().getValue();
        if (live != null) snapshot.addAll(live);

        QueueAdapter adapter = new QueueAdapter(snapshot, id -> {
            mgr.remove(id);
            snapshot.clear();
            List<TtsQueueItem> updated = mgr.getQueue().getValue();
            if (updated != null) snapshot.addAll(updated);
            // rebuild adapter data without full recreate
            adapter(listView, snapshot, emptyView, id2 -> mgr.remove(id2));
        });

        listView.setAdapter(adapter);
        updateEmptyState(snapshot, listView, emptyView);

        mgr.getQueue().observe(getViewLifecycleOwner(), items -> {
            snapshot.clear();
            snapshot.addAll(items);
            adapter(listView, new ArrayList<>(items), emptyView, id -> {
                mgr.remove(id);
            });
        });

        view.findViewById(R.id.btn_play_queue).setOnClickListener(v -> {
            dismiss();
            if (listener != null) listener.onPlayQueue();
        });

        view.findViewById(R.id.btn_clear_queue).setOnClickListener(v -> {
            mgr.clear();
            dismiss();
        });
    }

    private void adapter(ListView listView, List<TtsQueueItem> items,
                         TextView emptyView, RemoveCallback cb) {
        QueueAdapter a = new QueueAdapter(items, cb);
        listView.setAdapter(a);
        updateEmptyState(items, listView, emptyView);
    }

    private void updateEmptyState(List<TtsQueueItem> items, ListView listView, TextView emptyView) {
        boolean empty = items.isEmpty();
        listView.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    interface RemoveCallback { void onRemove(String id); }

    private class QueueAdapter extends ArrayAdapter<TtsQueueItem> {

        private final List<TtsQueueItem> items;
        private final RemoveCallback cb;

        QueueAdapter(List<TtsQueueItem> items, RemoveCallback cb) {
            super(requireContext(), R.layout.item_queue, items);
            this.items = items;
            this.cb = cb;
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(getContext())
                        .inflate(R.layout.item_queue, parent, false);
            }
            TtsQueueItem item = items.get(position);

            ((TextView) convertView.findViewById(R.id.queue_item_title)).setText(item.title);
            String preview = item.text.length() > 60 ? item.text.substring(0, 60) + "…" : item.text;
            ((TextView) convertView.findViewById(R.id.queue_item_preview)).setText(preview);

            convertView.findViewById(R.id.queue_item_remove).setOnClickListener(v -> cb.onRemove(item.id));
            return convertView;
        }
    }
}
