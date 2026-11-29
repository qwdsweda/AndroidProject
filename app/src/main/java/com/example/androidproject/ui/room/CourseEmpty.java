package com.example.androidproject.ui.room;

import android.app.Activity;
import android.view.View;
import com.example.androidproject.R;

/** 일정 탭에서 코스가 비었을 때 (시안 V6CourseEmpty): 지도·안내 줄·목록을 숨기고 가운데 안내만 보인다 */
final class CourseEmpty {
    private CourseEmpty() {}
    static void show(Activity a, boolean empty, Runnable goCandidates) {
        int[] full = {R.id.course_map, R.id.course_map_status, R.id.course_hint, R.id.course_list};
        for (int id : full) { View v = a.findViewById(id); if (v != null) v.setVisibility(empty ? View.GONE : View.VISIBLE); }
        View box = a.findViewById(R.id.course_empty);
        if (box == null) return;
        box.setVisibility(empty ? View.VISIBLE : View.GONE);
        a.findViewById(R.id.course_empty_go).setOnClickListener(v -> goCandidates.run());
    }
}
