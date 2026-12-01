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
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.example.androidproject.data.TeamCalls;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.RoomApi;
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
    private final TeamCalls pastRoomEdits = new TeamCalls();
    private RoomApi roomApi;
    private AlertDialog pastRoomsDialog;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my);
        if (BuildConfig.TEAM_MODE) roomApi = new RoomApi(this);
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

    @Override protected void onDestroy() {
    if (pastRoomsDialog != null) pastRoomsDialog.dismiss();
    if (roomApi != null) roomApi.close();
    super.onDestroy();
    }

    private void renderProfile() {
        String name = new UserPrefs(this).getNickname();
        ((TextView) findViewById(R.id.my_name)).setText(name.isEmpty() ? "모아밥 친구" : name + "님");
        ((TextView) findViewById(R.id.my_avatar)).setText(name.isEmpty() ? "모" : name.substring(0, 1));
    }

        private static final class PastRoom {
        final String id, label;
        final long time;
        final Intent open;

    PastRoom(String id, String label, long time, Intent open) {
            this.id = id;
            this.label = label;
            this.time = time;
            this.open = open;
        }
    }

    private void showPastRooms() {
        List<PastRoom> rooms = new ArrayList<>();
        if (roomApi != null) {
            JSONArray items = roomApi.cachedRooms();
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject room = items.optJSONObject(i);
                if (room == null) continue;
                long time = room.optLong("appointmentAtMillis");
                if (!RoomStore.isPastAppointment(time)) continue;
                String id = room.optString("id");
                String label = room.optString("name") + " · " + RoomStore.formatAppointment(time);
                Intent open = new Intent(this, SharedRoomActivity.class).putExtra("room_id", id);
                rooms.add(new PastRoom(id, label, time, open));
            }
        } else {
            for (RoomStore.Room room : RoomStore.get().visibleRooms()) {
                if (!RoomStore.isPastAppointment(room.appointmentAtMillis)) continue;
                Intent open = new Intent(this, RoomActivity.class)
                        .putExtra(RoomActivity.EXTRA_ROOM, room.id)
                        .putExtra(RoomActivity.EXTRA_TAB, 2);
                rooms.add(new PastRoom(room.id, room.name + " · " + room.date,
                        room.appointmentAtMillis, open));
            }
        }
        java.util.Collections.sort(rooms, (a, b) -> Long.compare(b.time, a.time));

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this)
                .setTitle("지난 약속");
        if (rooms.isEmpty()) {
            builder.setMessage("아직 지난 약속이 없어요.").setPositiveButton("닫기", null);
        } else {
            String[] labels = new String[rooms.size()];
            for (int i = 0; i < rooms.size(); i++) labels[i] = rooms.get(i).label;
            builder.setItems(labels, (dialog, position) -> startActivity(rooms.get(position).open))
                    .setNegativeButton("닫기", null);
        }

        AlertDialog dialog = builder.create();
        pastRoomsDialog = dialog;
        dialog.setOnDismissListener(d -> {
            if (pastRoomsDialog == dialog) pastRoomsDialog = null;
        });
        dialog.show();

        if (!rooms.isEmpty()) {
            dialog.getListView().setOnItemLongClickListener((parent, view, position, id) -> {
                if (!pastRoomEdits.writing()) confirmPastRoomRemoval(rooms.get(position));
                return true;
            });
        }
    }

    private void confirmPastRoomRemoval(PastRoom room) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("내 목록에서 제거할까요?")
                .setMessage(room.label)
                .setNegativeButton("취소", null)
                .setPositiveButton("제거", (dialog, which) -> removePastRoom(room))
                .show();
    }

    private void removePastRoom(PastRoom room) {
        if (roomApi != null) {
            pastRoomEdits.write(roomApi, "POST", "/v1/rooms/" + room.id + "/hide",
                    TeamCalls.body(), result -> refreshPastRooms(),
                    error -> Toast.makeText(this, TeamCalls.message(error), Toast.LENGTH_LONG).show());
        } else if (RoomStore.get().hidePastRoom(room.id)) {
            refreshPastRooms();
        } else {
            Toast.makeText(this, "약속을 제거하지 못했어요.", Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshPastRooms() {
        if (pastRoomsDialog == null || !pastRoomsDialog.isShowing() || isFinishing()) return;
        pastRoomsDialog.dismiss();
        showPastRooms();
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
