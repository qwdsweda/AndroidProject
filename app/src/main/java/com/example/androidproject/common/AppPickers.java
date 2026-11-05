package com.example.androidproject.common;

import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.androidproject.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 앱 공통 날짜·시간 선택.
 * 기본 DatePickerDialog / TimePickerDialog(시계 다이얼)는 글자가 얇고 대비가 낮아서,
 * 날짜는 Material 달력, 시간은 오전/오후·시·분 휠 바텀시트로 바꿨다.
 */
public final class AppPickers {
    private AppPickers() { }

    public interface OnDate { void picked(int year, int month0, int day); }
    public interface OnTime { void picked(int hour24, int minute); }

    public static final int MINUTE_STEP = 5;

    /** 오늘 이전 날짜는 고를 수 없다. month0 은 Calendar 와 같이 0부터 */
    public static void pickDate(AppCompatActivity activity, String title, int year, int month0, int day, OnDate listener) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(year, month0, day);
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(title)
                .setSelection(utc.getTimeInMillis())
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setOpenAt(utc.getTimeInMillis())
                        .setValidator(DateValidatorPointForward.now()).build())
                .setTheme(R.style.ThemeOverlay_App_DatePicker)
                .setPositiveButtonText("확인")
                .setNegativeButtonText("취소")
                .build();
        picker.addOnPositiveButtonClickListener(selection -> {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.setTimeInMillis(selection);
            listener.picked(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        });
        picker.show(activity.getSupportFragmentManager(), "app_date_picker");
    }

    /** 오전/오후 · 시(1~12) · 분(5분 단위) 휠 */
    public static void pickTime(AppCompatActivity activity, String title, int hour24, int minute, OnTime listener) {
        View sheet = LayoutInflater.from(activity).inflate(R.layout.sheet_time_picker, null);
        TextView titleView = sheet.findViewById(R.id.time_title);
        TextView preview = sheet.findViewById(R.id.time_preview);
        NumberPicker ampm = sheet.findViewById(R.id.time_ampm);
        NumberPicker hour = sheet.findViewById(R.id.time_hour);
        NumberPicker min = sheet.findViewById(R.id.time_minute);
        titleView.setText(title);

        ampm.setMinValue(0); ampm.setMaxValue(1);
        ampm.setDisplayedValues(new String[]{"오전", "오후"});
        ampm.setWrapSelectorWheel(false);

        String[] hours = new String[12];
        for (int i = 0; i < 12; i++) hours[i] = String.valueOf(i == 0 ? 12 : i);   // 12, 1, 2 ... 11
        hour.setMinValue(0); hour.setMaxValue(11);
        hour.setDisplayedValues(hours);

        int steps = 60 / MINUTE_STEP;
        String[] mins = new String[steps];
        for (int i = 0; i < steps; i++) mins[i] = String.format(Locale.KOREA, "%02d", i * MINUTE_STEP);
        min.setMinValue(0); min.setMaxValue(steps - 1);
        min.setDisplayedValues(mins);

        int roundedMinute = Math.min(steps - 1, Math.round(minute / (float) MINUTE_STEP));
        ampm.setValue(hour24 >= 12 ? 1 : 0);
        hour.setValue(hour24 % 12);
        min.setValue(roundedMinute);

        float textPx = 22 * activity.getResources().getDisplayMetrics().scaledDensity;
        for (NumberPicker p : new NumberPicker[]{ampm, hour, min}) {
            if (Build.VERSION.SDK_INT >= 29) {
                p.setTextSize(textPx);
                p.setSelectionDividerHeight(Ui.dp(activity, 1));
            }
            p.setOnValueChangedListener((v, o, n) -> updatePreview(preview, ampm, hour, min));
        }
        // 11시 → 12시로 넘어가면 오전/오후도 같이 바꾼다
        hour.setOnValueChangedListener((v, o, n) -> {
            if ((o == 11 && n == 0) || (o == 0 && n == 11)) ampm.setValue(1 - ampm.getValue());
            updatePreview(preview, ampm, hour, min);
        });
        updatePreview(preview, ampm, hour, min);

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        dialog.setContentView(sheet);
        sheet.findViewById(R.id.time_cancel).setOnClickListener(v -> dialog.dismiss());
        sheet.findViewById(R.id.time_ok).setOnClickListener(v -> {
            dialog.dismiss();
            listener.picked(to24(ampm, hour), min.getValue() * MINUTE_STEP);
        });
        dialog.show();
    }

    private static int to24(NumberPicker ampm, NumberPicker hour) { return hour.getValue() + (ampm.getValue() == 1 ? 12 : 0); }

    private static void updatePreview(TextView preview, NumberPicker ampm, NumberPicker hour, NumberPicker min) {
        preview.setText(formatKorean(to24(ampm, hour), min.getValue() * MINUTE_STEP));
    }

    /** 13:30 → "오후 1:30" */
    public static String formatKorean(int hour24, int minute) {
        int h = hour24 % 12 == 0 ? 12 : hour24 % 12;
        return (hour24 >= 12 ? "오후 " : "오전 ") + h + ":" + String.format(Locale.KOREA, "%02d", minute);
    }
}
