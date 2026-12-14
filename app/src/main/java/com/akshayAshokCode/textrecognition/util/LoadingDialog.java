package com.akshayAshokCode.textrecognition.util;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.akshayAshokCode.textrecognition.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** A spinner with a message, replacing the deprecated {@link android.app.ProgressDialog}. */
public class LoadingDialog {

    private final AlertDialog dialog;
    private final TextView message;

    public LoadingDialog(Context context) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_progress, null);
        message = view.findViewById(R.id.progress_message);
        dialog = new MaterialAlertDialogBuilder(context).setView(view).create();
        dialog.setCanceledOnTouchOutside(false);
    }

    public void setMessage(CharSequence text) {
        message.setText(text);
    }

    public void show() {
        dialog.show();
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    public void dismiss() {
        dialog.dismiss();
    }
}
