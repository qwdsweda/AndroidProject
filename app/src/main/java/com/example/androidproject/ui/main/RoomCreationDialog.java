package com.example.androidproject.ui.main;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.androidproject.R;
import com.example.androidproject.data.RoomStore;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/** 날짜/시간 선택과 화면 검증. 저장은 RoomStore에서 담당한다. */
final class RoomCreationDialog {
    interface Listener { void onCreated(RoomStore.Room room); }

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
        date.setOnClickListener(v -> new DatePickerDialog(activity, (picker, year, month, day) -> {
            selected.set(Calendar.YEAR, year);
            selected.set(Calendar.MONTH, month);
            selected.set(Calendar.DAY_OF_MONTH, day);
            picked[0] = true;
            date.setText(new SimpleDateFormat("yyyy.MM.dd (E)", Locale.KOREA).format(selected.getTime()));
            error.setVisibility(View.GONE);
        }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH)).show());
        time.setOnClickListener(v -> new TimePickerDialog(activity, (picker, hour, minute) -> {
            selected.set(Calendar.HOUR_OF_DAY, hour);
            selected.set(Calendar.MINUTE, minute);
            picked[1] = true;
            time.setText(String.format(Locale.KOREA, "%02d:%02d", hour, minute));
            error.setVisibility(View.GONE);
        }, selected.get(Calendar.HOUR_OF_DAY), selected.get(Calendar.MINUTE), true).show());
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("약속 만들기")
                .setMessage("방 이름과 약속 날짜·시간을 모두 정해 주세요")
                .setView(form)
                .setPositiveButton("만들기", null)
                .setNegativeButton("취소", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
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
            RoomStore.Room room = RoomStore.get().create(value, selected.getTimeInMillis());
            dialog.dismiss();
            listener.onCreated(room);
        }));
        dialog.show();
    }
}
