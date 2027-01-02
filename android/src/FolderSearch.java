package com.pocketcommander.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;

final class FolderSearch {
    static void open(Activity owner, PocketUi ui, FolderFilter filter, Runnable redraw) {
        EditText input = new EditText(owner);
        ui.input(input);
        input.setSingleLine(true);
        input.setSaveEnabled(false);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(255)});
        input.setHint(R.string.folder_hint);
        input.setText(filter.query());
        input.selectAll();
        int pad = ui.dp(20);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(owner);
        frame.setPadding(pad, pad, pad, 0);
        frame.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(owner)
            .setTitle(R.string.folder_search)
            .setView(frame)
            .setPositiveButton(R.string.folder_find, (d,w) -> {
                filter.set(input.getText().toString());
                redraw.run();
            })
            .setNeutralButton(R.string.folder_clear, (d,w) -> {
                filter.set("");
                redraw.run();
            })
            .setNegativeButton(R.string.cancel, null).create();
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        dialog.show();
        input.requestFocus();
    }
}
