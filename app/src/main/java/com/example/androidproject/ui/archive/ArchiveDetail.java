package com.example.androidproject.ui.archive;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.common.NaverMapLink;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.SharedSource;
import com.example.androidproject.data.SourceRepository;
import com.example.androidproject.ui.place.AddToRoomDialog;
import com.example.androidproject.ui.place.PlaceEditActivity;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

/**
 * 보관함 시트 안의 장소 상세 (시안 V6ArchiveDetail). 따로 화면을 열지 않고 지도 위 시트가 상세로 바뀐다.
 * ‹ 목록 · ⋮(정보 고치기 / 보관함에서 지우기) · 업종 칩 + 동네 · 이름 · 주소 + 네이버 지도 ·
 * 가고 싶은 곳/다녀온 곳 · 메모 · 어디서 봤더라 · 약속방 후보로 넣기
 */
final class ArchiveDetail {
    interface Host {
        /** 목록으로 돌아가기 */
        void closeDetail();
        /** 상태를 바꿔서 목록·핀을 다시 그려야 할 때 */
        void placeChanged();
    }

    private final AppCompatActivity a;
    private final LinearLayout content;
    private final Host host;
    private AddToRoomDialog addToRoom;
    private Place place;
    private CheckBox want, visited;
    private boolean binding;

    ArchiveDetail(AppCompatActivity activity, LinearLayout content, Host host) {
        this.a = activity; this.content = content; this.host = host;
    }

    String placeId() { return place == null ? null : place.id; }

    void close() { if (addToRoom != null) addToRoom.close(); }

    void show(Place p) {
        place = p;
        content.removeAllViews();
        topRow();
        tagRow();
        TextView name = text(p.displayName(), 24, R.color.gray_900, true);
        name.setLetterSpacing(-0.02f);
        margin(name, 10);
        addressRow();
        statusRow();
        if (!p.sourceNote.isEmpty()) memo(p.sourceNote);
        sources();

        MaterialButton add = new MaterialButton(a);
        add.setId(R.id.detail_add_to_room);
        add.setText("약속방 후보로 넣기");
        add.setTextSize(15); add.setTypeface(add.getTypeface(), Typeface.BOLD);
        add.setBackgroundTintList(ColorStateList.valueOf(a.getColor(R.color.blue_600)));
        add.setTextColor(a.getColor(R.color.white));
        add.setCornerRadius(dp(16)); add.setInsetTop(0); add.setInsetBottom(0);
        add.setOnClickListener(v -> {
            if (addToRoom == null) addToRoom = new AddToRoomDialog(a, content);
            addToRoom.show(place);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(24); lp.bottomMargin = dp(16);
        content.addView(add, lp);
    }

    // ---------- 조각 ----------
    /** ‹ 목록 (왼쪽) · ⋮ (오른쪽) */
    private void topRow() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = new TextView(a);
        back.setId(R.id.detail_back);
        back.setText("‹ 목록");
        back.setTextSize(14); back.setTypeface(back.getTypeface(), Typeface.BOLD);
        back.setTextColor(a.getColor(R.color.gray_700));
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setPadding(dp(4), 0, dp(12), 0);
        back.setMinHeight(dp(44));
        back.setBackgroundResource(ripple());
        back.setContentDescription("목록으로 돌아가기");
        back.setOnClickListener(v -> host.closeDetail());
        row.addView(back, new LinearLayout.LayoutParams(-2, dp(44)));
        row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));

        ImageButton more = new ImageButton(a);
        more.setId(R.id.detail_more);
        more.setImageResource(R.drawable.ic_more);
        more.setImageTintList(ColorStateList.valueOf(a.getColor(R.color.gray_500)));
        more.setBackgroundResource(ripple());
        more.setContentDescription("더 보기");
        more.setOnClickListener(this::menu);
        row.addView(more, new LinearLayout.LayoutParams(dp(44), dp(44)));
        content.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void menu(View anchor) {
        PopupMenu m = new PopupMenu(a, anchor);
        m.getMenu().add(0, 1, 0, "정보 고치기");
        m.getMenu().add(0, 2, 1, "보관함에서 지우기");
        m.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                a.startActivity(new Intent(a, PlaceEditActivity.class).putExtra("place_id", place.id));
            } else {
                confirmDelete();
            }
            return true;
        });
        m.show();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(a).setTitle("이 장소를 지울까요?")
                .setMessage("공유한 캡처는 확인할 자료로 남아요. 약속방에 넣은 후보는 그대로예요.")
                .setNegativeButton("취소", null)
                .setPositiveButton("지우기", (d, w) -> {
                    try {
                        new SourceRepository(a).detachPlace(place.id);
                        new PlaceRepository(a).delete(place.id);
                        host.closeDetail();
                        host.placeChanged();
                    } catch (Exception e) {
                        Snackbar.make(content, "지우지 못했어요. 다시 시도해 주세요.", Snackbar.LENGTH_LONG).show();
                    }
                }).show();
    }

    /** 업종 칩 (업종 색) + 동네 */
    private void tagRow() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView chip = new TextView(a);
        chip.setText(place.category);
        chip.setTextSize(12); chip.setTypeface(chip.getTypeface(), Typeface.BOLD);
        chip.setTextColor(a.getColor(Ui.categoryFg(place.category)));
        chip.setBackgroundResource(R.drawable.bg_chip_gray);
        chip.setBackgroundTintList(ColorStateList.valueOf(a.getColor(Ui.categoryBg(place.category))));
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        row.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        String area = Ui.shortArea(place.address, place.region);
        if (!area.isEmpty()) {
            TextView t = new TextView(a);
            t.setText(area); t.setTextSize(13); t.setTextColor(a.getColor(R.color.gray_500));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(dp(8));
            row.addView(t, lp);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        content.addView(row, lp);
    }

    /** 주소 (회색) + 오른쪽 '네이버 지도 ›'. 위치가 없으면 '위치 찾기 ›' → 정보 고치기의 주소 찾기 */
    private void addressRow() {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView address = new TextView(a);
        address.setText(place.address.isEmpty() ? "주소가 아직 없어요" : place.address);
        address.setTextSize(14);
        address.setTextColor(a.getColor(place.address.isEmpty() ? R.color.text_faint : R.color.gray_500));
        address.setMaxLines(2); address.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(address, new LinearLayout.LayoutParams(0, -2, 1));
        TextView link = new TextView(a);
        link.setId(R.id.detail_naver_map);
        boolean located = place.hasCoordinates();
        link.setText(located ? "네이버 지도 ›" : "위치 찾기 ›");
        link.setTextSize(13); link.setTypeface(link.getTypeface(), Typeface.BOLD);
        link.setTextColor(a.getColor(R.color.blue_600));
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setMinHeight(dp(40));
        link.setPadding(dp(10), 0, 0, 0);
        link.setBackgroundResource(ripple());
        link.setOnClickListener(v -> {
            if (located) NaverMapLink.open(a, place.displayName(), place.address, place.latitude, place.longitude);
            else a.startActivity(new Intent(a, PlaceEditActivity.class).putExtra("place_id", place.id));
        });
        row.addView(link, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(2);
        content.addView(row, lp);
    }

    /** 가고 싶은 곳 / 다녀온 곳: 알약 토글, 누르면 바로 저장 */
    private void statusRow() {
        LinearLayout row = new LinearLayout(a);
        row.setId(R.id.detail_status_group);
        want = pill(R.id.detail_want, R.string.status_want);
        visited = pill(R.id.detail_visited, R.string.status_visited);
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, dp(44), 1);
        first.setMarginEnd(dp(8));
        row.addView(want, first);
        row.addView(visited, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        content.addView(row, lp);
        binding = true;
        want.setChecked(place.wantToGo); visited.setChecked(place.visited);
        binding = false;
        want.setOnCheckedChangeListener((b, c) -> saveStatuses());
        visited.setOnCheckedChangeListener((b, c) -> saveStatuses());
    }

    private CheckBox pill(int id, int label) {
        CheckBox box = new CheckBox(a);
        box.setId(id); box.setText(label);
        box.setButtonDrawable((android.graphics.drawable.Drawable) null);
        box.setBackgroundResource(R.drawable.bg_toggle_pill);
        box.setTextColor(a.getColorStateList(R.color.toggle_text));
        box.setTextSize(14); box.setTypeface(box.getTypeface(), Typeface.BOLD);
        box.setGravity(Gravity.CENTER);
        return box;
    }

    private void saveStatuses() {
        if (binding || place == null) return;
        try {
            place = new PlaceRepository(a).updateStatuses(place.id, want.isChecked(), visited.isChecked());
        } catch (Exception e) {
            binding = true;
            want.setChecked(place.wantToGo); visited.setChecked(place.visited);
            binding = false;
            Snackbar.make(content, R.string.detail_status_save_failed, Snackbar.LENGTH_LONG).show();
            return;
        }
        host.placeChanged();
    }

    private void memo(String value) {
        TextView v = text(value, 14, R.color.gray_900, false);
        v.setLineSpacing(dp(3), 1f);
        v.setBackgroundResource(R.drawable.bg_memo);
        v.setPadding(dp(16), dp(14), dp(16), dp(14));
        margin(v, 16);
    }

    /** 어디서 봤더라: 연결한 캡처·링크, 서버 모드면 방문 이력 */
    private void sources() {
        List<SharedSource> list;
        try { list = new SourceRepository(a).forPlace(place.id); } catch (Exception e) { list = java.util.Collections.emptyList(); }
        boolean history = BuildConfig.TEAM_MODE;
        if (list.isEmpty() && !history) return;
        TextView title = text("어디서 봤더라", 13, R.color.text_faint, true);
        margin(title, 22);
        int index = 0;
        for (SharedSource s : list) {
            final String id = s.id;
            linkRow(sourceLabel(s, ++index), v -> a.startActivity(new Intent(a, ShareReceiveActivity.class).putExtra("source_id", id)));
        }
        if (history) linkRow("이 장소에 다녀온 약속", v -> a.startActivity(
                new Intent(a, com.example.androidproject.ui.settings.VisitHistoryActivity.class)
                        .putExtra("name", place.displayName()).putExtra("address", place.address)));
    }

    private void linkRow(String label, View.OnClickListener click) {
        TextView v = new TextView(a);
        v.setText(label); v.setTextSize(15); v.setTextColor(a.getColor(R.color.gray_900));
        v.setMaxLines(1); v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL); v.setMinHeight(dp(48));
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_right, 0);
        v.setCompoundDrawableTintList(ColorStateList.valueOf(a.getColor(R.color.gray_300)));
        v.setBackgroundResource(ripple());
        v.setOnClickListener(click);
        content.addView(v, new LinearLayout.LayoutParams(-1, -2));
    }

    private static String sourceLabel(SharedSource s, int index) {
        if (s.url != null && !s.url.isEmpty()) {
            return s.url.contains("instagram.com") ? "인스타그램에서 공유한 링크"
                    : s.url.contains("naver") ? "네이버 지도에서 공유한 링크"
                    : s.url.contains("kakao") ? "카카오맵에서 공유한 링크" : "공유한 링크";
        }
        if (s.imageFile != null && !s.imageFile.isEmpty()) return "공유한 캡처";
        String t = s.text == null ? "" : s.text.trim().replace('\n', ' ');
        return t.isEmpty() ? "공유한 자료 " + index : t;
    }

    // ---------- 도우미 ----------
    private TextView text(String value, int sp, int color, boolean bold) {
        TextView v = new TextView(a);
        v.setText(value); v.setTextSize(sp); v.setTextColor(a.getColor(color));
        if (bold) v.setTypeface(v.getTypeface(), Typeface.BOLD);
        content.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    private void margin(View v, int top) { ((LinearLayout.LayoutParams) v.getLayoutParams()).topMargin = dp(top); }

    private int ripple() {
        android.util.TypedValue tv = new android.util.TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }

    private int dp(int v) { return Ui.dp(a, v); }
}
