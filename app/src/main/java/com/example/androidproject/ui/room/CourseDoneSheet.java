package com.example.androidproject.ui.room;

import android.app.Activity;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.example.androidproject.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import java.util.List;

/** 코스 확정 직후 바텀시트 (시안 V7RoomDone). 로컬 방·서버 방이 같이 쓴다. stops: {시간, 장소 이름} */
final class CourseDoneSheet {
    private CourseDoneSheet() {}

    static void show(Activity activity, String roomName, String when, List<String[]> stops) {
        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        View root = LayoutInflater.from(activity).inflate(R.layout.sheet_course_done, null);
        ((TextView) root.findViewById(R.id.done_when)).setText(when + " · " + roomName);
        LinearLayout list = root.findViewById(R.id.done_list);
        float dp = activity.getResources().getDisplayMetrics().density;
        StringBuilder text = new StringBuilder("[모아밥] " + roomName + " 코스가 정해졌어요!\n" + when + "\n");
        int i = 0;
        for (String[] stop : stops) {
            i++;
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, Math.round(9 * dp), 0, Math.round(9 * dp));
            TextView time = new TextView(activity);
            time.setText(stop[0].isEmpty() ? i + "." : stop[0]);
            time.setTextColor(activity.getColor(R.color.blue_600));
            time.setTextSize(14);
            time.setTypeface(time.getTypeface(), android.graphics.Typeface.BOLD);
            row.addView(time, new LinearLayout.LayoutParams(Math.round(52 * dp), -2));
            TextView name = new TextView(activity);
            name.setText(stop[1]);
            name.setTextColor(activity.getColor(R.color.gray_900));
            name.setTextSize(15);
            name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            list.addView(row);
            text.append('\n').append(stop[0].isEmpty() ? i + "." : stop[0]).append("  ").append(stop[1]);
        }
        root.findViewById(R.id.done_share).setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.toString());
            activity.startActivity(Intent.createChooser(send, "코스 보내기"));
            sheet.dismiss();
        });
        root.findViewById(R.id.done_close).setOnClickListener(v -> sheet.dismiss());
        sheet.setContentView(root);
        sheet.setOnShowListener(d -> {
            View frame = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (frame != null) frame.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        });
        sheet.show();
    }
}
