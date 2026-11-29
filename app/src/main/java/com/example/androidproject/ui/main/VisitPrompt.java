package com.example.androidproject.ui.main;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.archive.ArchiveActivity;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import com.google.android.material.snackbar.Snackbar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 약속 날이 지나면 "다녀왔어요?"를 묻고, 코스 장소를 보관함에 '다녀온 곳'으로 남긴다.
 * 방문 후 보관 설정(UserPrefs.visitMode)을 따른다: 0 매번 묻기, 1 자동 보관, 2 보관하지 않기.
 * 한 방은 한 번만 처리한다 ("나중에"를 누르면 앱을 다시 켤 때 다시 묻는다).
 */
final class VisitPrompt {
    /** 약속 시작 뒤 이만큼 지나면 다녀온 것으로 본다 */
    private static final long AFTER_MILLIS = 3L * 60 * 60 * 1000;
    /** "나중에"는 앱이 켜져 있는 동안만 기억 */
    private static final Set<String> SNOOZED = new HashSet<>();

    private final AppCompatActivity activity;
    private final View anchor;
    private final SharedPreferences done;
    private boolean showing;
    /** 처리하고 나면 홈 배너를 다시 그리도록 알린다 */
    Runnable onChange = () -> {};

    VisitPrompt(AppCompatActivity activity, View anchor) {
        this.activity = activity; this.anchor = anchor;
        done = activity.getSharedPreferences("visit_prompt", Context.MODE_PRIVATE);
    }

    /**
     * 자동 보관(설정 1)이면 바로 처리한다. 매번 묻기(설정 0)는 팝업을 띄우지 않고
     * 홈 배너가 pending()으로 보여 준다 (누르면 ask).
     */
    void check() {
        if (showing || new UserPrefs(activity).getVisitMode() != 1) return;
        RoomStore.Room room = pending();
        if (room == null) return;
        List<RoomStore.Candidate> course = room.courseCandidates();
        saveVisited(room, course); markDone(room);
        notice("'" + room.name + "' 코스 " + course.size() + "곳을 다녀온 곳으로 보관했어요");
    }

    /** 다녀왔는지 물어볼 약속 (없으면 null). '보관하지 않기' 설정이면 항상 null */
    RoomStore.Room pending() {
        if (new UserPrefs(activity).getVisitMode() == 2) return null;
        long now = System.currentTimeMillis();
        for (RoomStore.Room room : RoomStore.get().rooms()) {
            if (!"확정".equals(room.status) || room.appointmentAtMillis <= 0
                    || room.appointmentAtMillis + AFTER_MILLIS > now) continue;
            if (room.courseCandidates().isEmpty() || done.getBoolean(room.code, false) || SNOOZED.contains(room.code)) continue;
            return room;
        }
        return null;
    }

    void ask(RoomStore.Room room) { if (!showing) ask(room, room.courseCandidates()); }

    /** 바텀시트 (시안 V6VisitSheet): 핀 아이콘 → "약속 이름, 잘 다녀왔어요?" → 날짜 칩 → 그날 코스(번호·점선) → 버튼 하나 */
    private void ask(RoomStore.Room room, List<RoomStore.Candidate> course) {
        showing = true;
        BottomSheetDialog sheet = new BottomSheetDialog(activity);
        View root = LayoutInflater.from(activity).inflate(R.layout.sheet_visit, null);
        int blue = ContextCompat.getColor(activity, R.color.blue_600);
        android.text.SpannableString title = new android.text.SpannableString(room.name + ",\n잘 다녀왔어요?");
        title.setSpan(new android.text.style.ForegroundColorSpan(blue), 0, room.name.length(), 0);
        ((TextView) root.findViewById(R.id.visit_title)).setText(title);
        String when = room.appointmentAtMillis > 0
                ? new SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA).format(new Date(room.appointmentAtMillis)) : room.date;
        TextView whenView = root.findViewById(R.id.visit_when);
        whenView.setText(when);
        android.graphics.drawable.Drawable cal = ContextCompat.getDrawable(activity, R.drawable.ic_cal);
        if (cal != null) {
            cal = cal.mutate(); int px = Math.round(13 * activity.getResources().getDisplayMetrics().density);
            cal.setBounds(0, 0, px, px); cal.setTint(ContextCompat.getColor(activity, R.color.gray_500));
            whenView.setCompoundDrawables(cal, null, null, null);
        }

        MaterialButton confirm = root.findViewById(R.id.visit_confirm);
        Set<RoomStore.Candidate> picked = new LinkedHashSet<>(course);
        Runnable label = () -> {
            confirm.setEnabled(!picked.isEmpty());
            confirm.setAlpha(picked.isEmpty() ? 0.4f : 1f);
            confirm.setText(picked.isEmpty() ? "다녀온 곳을 골라 주세요" : picked.size() + "곳 다녀왔어요");
        };
        LinearLayout list = root.findViewById(R.id.visit_places);
        int faint = ContextCompat.getColor(activity, R.color.text_faint);
        int ink = ContextCompat.getColor(activity, R.color.gray_900);
        int sub = ContextCompat.getColor(activity, R.color.gray_500);
        int no = 0;
        for (RoomStore.Candidate c : course) {
            View row = LayoutInflater.from(activity).inflate(R.layout.item_visit_place, list, false);
            TextView number = row.findViewById(R.id.visit_place_no);
            number.setText(String.valueOf(++no));
            TextView name = row.findViewById(R.id.visit_place_name);
            name.setText(c.name);
            StringBuilder meta = new StringBuilder();
            for (String part : new String[]{c.time, c.category, c.area})
                if (part != null && !part.trim().isEmpty()) meta.append(meta.length() == 0 ? "" : " · ").append(part.trim());
            TextView metaView = row.findViewById(R.id.visit_place_meta);
            metaView.setText(meta);
            ImageView check = row.findViewById(R.id.visit_place_check);
            row.setOnClickListener(v -> {
                boolean on = !picked.remove(c);
                if (on) picked.add(c);
                row.setBackgroundResource(on ? R.drawable.bg_card_outline_blue : R.drawable.bg_card_soft_14);
                number.setBackgroundResource(on ? R.drawable.bg_check_on : R.drawable.bg_check_off);
                check.setBackgroundResource(on ? R.drawable.bg_check_on : R.drawable.bg_check_off);
                check.setImageDrawable(on ? ContextCompat.getDrawable(activity, R.drawable.ic_check) : null);
                name.setTextColor(on ? ink : faint);
                metaView.setTextColor(on ? sub : faint);
                name.setPaintFlags(on ? name.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        : name.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                row.setContentDescription(c.name + (on ? ", 다녀온 곳" : ", 안 간 곳"));
                label.run();
            });
            row.setContentDescription(c.name + ", 다녀온 곳");
            list.addView(row);
        }
        if (course.size() > 1) addCourseLine((FrameLayout) root.findViewById(R.id.visit_places_wrap));
        label.run();

        confirm.setOnClickListener(v -> {
            List<RoomStore.Candidate> visited = new ArrayList<>(picked);
            saveVisited(room, visited); markDone(room); sheet.dismiss();
            notice(visited.size() + "곳을 다녀온 곳으로 기록했어요");
        });
        root.findViewById(R.id.visit_skip).setOnClickListener(v -> { markDone(room); sheet.dismiss(); });
        root.findViewById(R.id.visit_later).setOnClickListener(v -> { SNOOZED.add(room.code); sheet.dismiss(); });
        sheet.setOnDismissListener(d -> { showing = false; onChange.run(); });
        sheet.setContentView(root);
        sheet.setOnShowListener(d -> {
            // 시트 자체 배경(둥근 흰 판)은 레이아웃이 그리므로 바깥 판은 투명하게
            View frame = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (frame != null) frame.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        });
        sheet.show();
    }

    /** 코스 카드들 뒤로 번호 동그라미를 잇는 세로 점선 */
    private void addCourseLine(FrameLayout wrap) {
        float dp = activity.getResources().getDisplayMetrics().density;
        View dash = new View(activity) {
            final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            { paint.setStyle(android.graphics.Paint.Style.STROKE); paint.setStrokeWidth(1.5f * dp);
              paint.setColor(ContextCompat.getColor(activity, R.color.gray_300));
              paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{4 * dp, 4 * dp}, 0)); }
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                float x = getWidth() / 2f; canvas.drawLine(x, 0, x, getHeight(), paint);
            }
        };
        dash.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(4 * dp), FrameLayout.LayoutParams.MATCH_PARENT);
        // 카드 왼쪽 여백 14 + 번호 반지름 13 = 27dp 지점, 위아래는 첫·마지막 번호 가운데까지
        lp.leftMargin = Math.round(27 * dp - 2 * dp);
        lp.topMargin = Math.round(40 * dp);
        lp.bottomMargin = Math.round(32 * dp);
        wrap.addView(dash, 0, lp);
    }

    /** 보관함에 있으면 '다녀온 곳'만 켜고, 없으면 새로 '다녀온 곳'으로 저장한다 */
    private void saveVisited(RoomStore.Room room, List<RoomStore.Candidate> course) {
        PlaceRepository repo = new PlaceRepository(activity);
        int failed = 0;
        for (RoomStore.Candidate c : course) {
            try {
                Place existing = c.placeId.isEmpty() ? null : repo.find(c.placeId);
                if (existing == null) existing = repo.find(RoomStore.savedPlaceId(c));
                if (existing == null && !c.address.isEmpty()) existing = repo.findSame(c.name, "", c.address, "");
                if (existing != null) { repo.updateStatuses(existing.id, existing.wantToGo, true); continue; }
                Place base = RoomStore.toPlace(c, room);
                repo.save(new Place(base.id, base.name, base.branch, base.region, base.address, base.category,
                        false, true, base.source, "'" + room.name + "' 약속에서 다녀온 곳 (" + room.date + ")",
                        System.currentTimeMillis(), "", base.latitude, base.longitude, base.providerCategory));
            } catch (Exception e) { failed++; }
        }
        if (failed > 0) notice(failed + "곳은 보관하지 못했어요. 저장 공간을 확인해 주세요.");
    }

    private void markDone(RoomStore.Room room) { done.edit().putBoolean(room.code, true).apply(); }

    private void notice(String message) {
        Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).setAction("보관함", v -> activity.startActivity(
                new Intent(activity, ArchiveActivity.class).putExtra(ArchiveActivity.EXTRA_FROM_TAB, true))).show();
    }
}
