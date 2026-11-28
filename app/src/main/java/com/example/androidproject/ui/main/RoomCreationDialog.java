package com.example.androidproject.ui.main;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.androidproject.R;
import com.example.androidproject.common.AppPickers;
import com.example.androidproject.data.RoomStore;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** 날짜/시간 선택과 화면 검증. 저장은 RoomStore에서 담당한다. */
final class RoomCreationDialog {
    interface Listener { void onSubmit(String name, long appointment); }

    static void show(AppCompatActivity activity, Listener listener) {
        View form = LayoutInflater.from(activity).inflate(R.layout.dialog_create_room, null);
        EditText name = form.findViewById(R.id.create_room_name);
        TextView date = form.findViewById(R.id.create_room_date);
        TextView time = form.findViewById(R.id.create_room_time);
        TextView error = form.findViewById(R.id.create_room_error);
        Calendar selected = Calendar.getInstance();
        selected.set(Calendar.SECOND, 0);
        selected.set(Calendar.MILLISECOND, 0);
        boolean[] picked = {false, false};
        // 시간을 아직 안 골랐으면 휠은 낮 12시에서 시작한다
        if (!picked[1]) { selected.set(Calendar.HOUR_OF_DAY, 12); selected.set(Calendar.MINUTE, 0); }
        date.setOnClickListener(v -> AppPickers.pickDate(activity, "약속 날짜",
                selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH),
                (year, month, day) -> {
                    selected.set(Calendar.YEAR, year);
                    selected.set(Calendar.MONTH, month);
                    selected.set(Calendar.DAY_OF_MONTH, day);
                    picked[0] = true;
                    date.setText(new SimpleDateFormat("yyyy.MM.dd (E)", Locale.KOREA).format(selected.getTime()));
                    error.setVisibility(View.GONE);
                }));
        time.setOnClickListener(v -> AppPickers.pickTime(activity, "약속 시간",
                selected.get(Calendar.HOUR_OF_DAY), selected.get(Calendar.MINUTE), (hour, minute) -> {
                    selected.set(Calendar.HOUR_OF_DAY, hour);
                    selected.set(Calendar.MINUTE, minute);
                    picked[1] = true;
                    time.setText(AppPickers.formatKorean(hour, minute));
                    error.setVisibility(View.GONE);
                }));
        // v5: 화면 전체를 덮는 폼. 뒤로가기/화살표로 닫는다
        androidx.appcompat.app.AppCompatDialog dialog = new androidx.appcompat.app.AppCompatDialog(activity, R.style.Theme_App_FullScreenDialog);
        dialog.setContentView(form);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
        }
        // 화면 전체 창이라 상태바·내비게이션바·키보드 높이만큼 안쪽 여백을 준다 (뒤로가기가 시계와 겹치지 않게)
        com.example.androidproject.common.InsetsHelper.applySystemBars(form);
        androidx.core.view.ViewCompat.requestApplyInsets(form);
        form.findViewById(R.id.create_room_back).setOnClickListener(v -> dialog.dismiss());
        form.findViewById(android.R.id.button1).setOnClickListener(v -> {
            String value = RoomStore.trimWhitespace(name.getText().toString());
            if (value.isEmpty()) {
                name.setError("약속 이름을 입력해 주세요");
                name.requestFocus();
                return;
            }
            if (!picked[0] || !picked[1]) {
                error.setText(!picked[0] ? "약속 날짜를 선택해 주세요" : "약속 시간을 선택해 주세요");
                error.setVisibility(View.VISIBLE);
                return;
            }
            dialog.dismiss();
            listener.onSubmit(value, selected.getTimeInMillis());
        });
        dialog.show();
    }
}
