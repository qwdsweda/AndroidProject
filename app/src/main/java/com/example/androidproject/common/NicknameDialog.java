package com.example.androidproject.common;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.androidproject.R;
import com.example.androidproject.data.UserPrefs;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** 닉네임 수정 대화상자. 공백뿐이면 닫히지 않고 오류를 표시한다. */
public final class NicknameDialog {
    public interface OnSaved { void onSaved(String nickname); }

    private NicknameDialog() {}

    public static void show(AppCompatActivity activity, String current, OnSaved onSaved) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_nickname, null);
        TextInputLayout layout = view.findViewById(R.id.dialog_nickname_layout);
        TextInputEditText input = view.findViewById(R.id.dialog_nickname_input);
        input.setText(current);
        if (current != null) input.setSelection(current.length());

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.nickname_edit_title)
                .setView(view)
                .setPositiveButton(R.string.save, null) // 아래에서 직접 처리 (잘못된 값이면 닫지 않기 위해)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                String value = UserPrefs.normalize(input.getText());
                if (value == null) {
                    layout.setError(activity.getString(R.string.nickname_error_empty));
                    return;
                }
                new UserPrefs(activity).setNickname(value);
                dialog.dismiss();
                onSaved.onSaved(value);
            });
        });
        input.addTextChangedListener(new SimpleTextWatcher(() -> layout.setError(null)));
        dialog.show();
    }
}
