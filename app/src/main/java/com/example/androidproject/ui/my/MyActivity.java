package com.example.androidproject.ui.my;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.common.NicknameDialog;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.main.MainActivity;
import com.example.androidproject.ui.room.RoomActivity;
import com.example.androidproject.ui.room.SharedRoomActivity;
import com.example.androidproject.ui.start.StartActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 마이 탭 (시안 V6My). 예전 사이드바 메뉴를 대신한다.
 * 프로필(누르면 닉네임 바꾸기) · 지난 약속 · 다녀온 곳 기록 방식 · 사용법 · 앱 정보.
 */
public class MyActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my);
        InsetsHelper.applySystemBars(findViewById(R.id.my_root));
        findViewById(R.id.my_avatar_box).setOnClickListener(v ->
                NicknameDialog.show(this, new UserPrefs(this).getNickname(), nickname -> renderProfile()));
        findViewById(R.id.my_past).setOnClickListener(v -> showPastRooms());
        findViewById(R.id.my_visit_setting).setOnClickListener(v ->
                startActivity(new Intent(this, com.example.androidproject.ui.settings.VisitSettingsActivity.class)));
        findViewById(R.id.my_intro).setOnClickListener(v ->
                startActivity(new Intent(this, StartActivity.class).putExtra(StartActivity.EXTRA_INTRO_ONLY, true)));
        findViewById(R.id.my_about).setOnClickListener(v -> showAbout());
        findViewById(R.id.my_nav_home).setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish(); overridePendingTransition(0, 0);
        });
        findViewById(R.id.my_nav_archive).setOnClickListener(v -> {
            startActivity(new Intent(this, ArchiveActivity.class).putExtra(ArchiveActivity.EXTRA_FROM_TAB, true));
            finish(); overridePendingTransition(0, 0);
        });
    }

    @Override protected void onResume() { super.onResume(); renderProfile(); }

    private void renderProfile() {
        String name = new UserPrefs(this).getNickname();
        ((TextView) findViewById(R.id.my_name)).setText(name.isEmpty() ? "모아밥 친구" : name + "님");
        ((TextView) findViewById(R.id.my_avatar)).setText(name.isEmpty() ? "모" : name.substring(0, 1));
    }

    /** 지난 약속: 로컬 방 + (서버 모드) 홈이 저장해 둔 목록에서 날짜가 지난 것. 최근 것부터 */
    private void showPastRooms() {
        List<String> labels = new ArrayList<>();
        List<Intent> opens = new ArrayList<>();
        List<Long> whens = new ArrayList<>();
        if (BuildConfig.TEAM_MODE) {
            try {
                JSONArray items = new JSONArray(getSharedPreferences("team_rooms_cache", MODE_PRIVATE).getString("rooms", "[]"));
                for (int i = 0; i < items.length(); i++) {
                    JSONObject r = items.optJSONObject(i);
                    long t = r == null ? 0 : r.optLong("appointmentAtMillis");
                    if (t <= 0 || Ui.daysFromToday(t) >= 0) continue;
                    add(labels, opens, whens, t, r.optString("name") + " · " + RoomStore.formatAppointment(t),
                            new Intent(this, SharedRoomActivity.class).putExtra("room_id", r.optString("id")));
                }
            } catch (Exception ignored) { /* 저장된 목록이 없으면 비어 있는 것으로 */ }
        } else {
            for (RoomStore.Room r : RoomStore.get().rooms()) {
                if (r.appointmentAtMillis <= 0 || Ui.daysFromToday(r.appointmentAtMillis) >= 0) continue;
                add(labels, opens, whens, r.appointmentAtMillis, r.name + " · " + r.date,
                        new Intent(this, RoomActivity.class).putExtra(RoomActivity.EXTRA_ROOM, r.id).putExtra(RoomActivity.EXTRA_TAB, 2));
            }
        }
        if (labels.isEmpty()) {
            new MaterialAlertDialogBuilder(this).setTitle("지난 약속").setMessage("아직 지난 약속이 없어요.").setPositiveButton("닫기", null).show();
            return;
        }
        new MaterialAlertDialogBuilder(this).setTitle("지난 약속")
                .setItems(labels.toArray(new String[0]), (d, i) -> startActivity(opens.get(i)))
                .setNegativeButton("닫기", null).show();
    }

    /** 날짜가 늦은(최근) 약속이 위로 오게 끼워 넣는다 */
    private static void add(List<String> labels, List<Intent> opens, List<Long> whens, long when, String label, Intent open) {
        int at = 0;
        while (at < whens.size() && whens.get(at) > when) at++;
        labels.add(at, label); opens.add(at, open); whens.add(at, when);
    }

    private void showAbout() {
        new MaterialAlertDialogBuilder(this).setTitle("모아밥 " + BuildConfig.VERSION_NAME)
                .setMessage("친구들과 갈 곳을 모으고, 투표로 정하는 앱이에요.\n\n"
                        + "사용한 글꼴·라이브러리\n"
                        + "· Pretendard (SIL OFL 1.1)\n"
                        + "· Bagel Fat One (SIL OFL 1.1)\n"
                        + "· NAVER Maps SDK\n"
                        + "· Google ML Kit 글자 인식\n"
                        + "· AndroidX · Material Components (Apache 2.0)")
                .setPositiveButton("닫기", null).show();
    }
}
