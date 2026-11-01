package com.example.androidproject.common;

import android.text.Editable;
import android.text.TextWatcher;

/** 글자가 바뀔 때마다 한 가지 동작만 하면 될 때 쓰는 TextWatcher. */
public class SimpleTextWatcher implements TextWatcher {
    private final Runnable onChanged;

    public SimpleTextWatcher(Runnable onChanged) { this.onChanged = onChanged; }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    @Override public void onTextChanged(CharSequence s, int start, int before, int count) { onChanged.run(); }
    @Override public void afterTextChanged(Editable s) {}
}
