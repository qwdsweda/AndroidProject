package com.example.androidproject.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.menu.MenuDrawerController;
import com.example.androidproject.ui.room.RoomActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;

/**
 * 홈 · 약속 목록.
 * ⚠ 방 목록·생성·코드 참여는 나준상 담당 범위의 "제안 프로토타입"이다 (RoomStore 메모리 데이터, 서버 없음).
 * 메뉴 슬라이드바와 보관함 이동은 이송은 담당 그대로다.
 */
public class MainActivity extends AppCompatActivity implements MenuDrawerController.Listener {
    private MenuDrawerController menu;
    private TextView nicknameView;
    private RecyclerView list;
    private final RoomAdapter adapter = new RoomAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        InsetsHelper.applySystemBars(findViewById(R.id.main_content));

        DrawerLayout drawer = findViewById(R.id.drawer_layout);
        menu = new MenuDrawerController(this, drawer, this);
        findViewById(R.id.main_menu).setOnClickListener(v -> menu.open());

        nicknameView = findViewById(R.id.main_nickname);
        list = findViewById(R.id.main_rooms);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        findViewById(R.id.main_find_places).setOnClickListener(v -> startActivity(new Intent(this,
                com.example.androidproject.ui.map.PlaceMapActivity.class)));
        findViewById(R.id.main_open_archive).setOnClickListener(v -> startActivity(new Intent(this, ArchiveActivity.class)));
        findViewById(R.id.nav_rooms).setOnClickListener(v -> list.smoothScrollToPosition(0));
        findViewById(R.id.main_create).setOnClickListener(v -> createRoom());
        findViewById(R.id.main_join).setOnClickListener(v -> joinRoom());
    }

    @Override
    protected void onResume() {
        super.onResume();
        showNickname(new UserPrefs(this).getNickname());
        menu.refreshNickname();
        adapter.submit(RoomStore.get().rooms());
    }

    private void showNickname(String nickname) {
        nicknameView.setText(nickname + "님, 친구들과 갈 곳을 정해요");
    }

    private EditText dialogInput(String hint, String value) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setText(value);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        return input;
    }

    private View padded(View child) {
        FrameLayout box = new FrameLayout(this);
        int p = Ui.dp(this, 24);
        box.setPadding(p, Ui.dp(this, 8), p, 0);
        box.addView(child);
        return box;
    }

    private void createRoom() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText name = dialogInput("약속 이름 (예: 성수 나들이)", "");
        EditText date = dialogInput("날짜 (예: 11월 15일 (토))", "");
        form.addView(name);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 8);
        form.addView(date, lp);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("약속 만들기")
                .setMessage("친구들과 갈 곳을 모을 방을 만들어요")
                .setView(padded(form))
                .setPositiveButton("만들기", null)
                .setNegativeButton("취소", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) { name.setError("약속 이름을 입력해 주세요"); return; }
            String dt = date.getText().toString().trim();
            RoomStore.Room room = RoomStore.get().create(n, dt.isEmpty() ? "날짜 미정" : dt);
            dialog.dismiss();
            openRoom(room);
        }));
        dialog.show();
    }

    private void joinRoom() {
        EditText code = dialogInput("초대 코드 (예: MOA-2024)", "");
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("코드로 참여")
                .setMessage("친구에게 받은 초대 코드를 입력해 주세요")
                .setView(padded(code))
                .setPositiveButton("참여하기", null)
                .setNegativeButton("취소", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String c = code.getText().toString().trim();
            if (c.isEmpty()) { code.setError("코드를 입력해 주세요"); return; }
            RoomStore.Room room = RoomStore.get().join(c);
            if (room == null) { code.setError("맞는 약속을 찾지 못했어요. 코드를 다시 확인해 주세요"); return; }
            dialog.dismiss();
            openRoom(room);
        }));
        dialog.show();
    }

    private void openRoom(RoomStore.Room room) {
        startActivity(new Intent(this, RoomActivity.class).putExtra(RoomActivity.EXTRA_ROOM, room.id));
    }

    @Override public void onMyRoomsSelected() { list.smoothScrollToPosition(0); }

    @Override public void onNicknameChanged(String nickname) {
        showNickname(nickname);
        Snackbar.make(findViewById(R.id.main_content), R.string.nickname_saved, Snackbar.LENGTH_SHORT).show();
    }

    private class RoomAdapter extends RecyclerView.Adapter<RoomAdapter.Holder> {
        private final List<RoomStore.Room> items = new ArrayList<>();

        void submit(List<RoomStore.Room> rooms) { items.clear(); items.addAll(rooms); notifyDataSetChanged(); }

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_room, parent, false));
        }

        @Override public void onBindViewHolder(@NonNull Holder h, int position) {
            RoomStore.Room r = items.get(position);
            h.name.setText(r.name);
            h.status.setText(r.status);
            boolean done = "확정".equals(r.status);
            h.status.setBackgroundResource(done ? R.drawable.bg_pill_gray : R.drawable.bg_pill_blue);
            h.status.setTextColor(getColor(done ? R.color.gray_700 : R.color.blue_600));
            String count = done ? r.course.size() + "곳 확정" : "후보 " + r.candidates.size() + "곳";
            h.meta.setText(r.date + " · " + count);
            Ui.fillStack(h.members, r.members, 26, 4);
            h.itemView.setOnClickListener(v -> openRoom(r));
            h.itemView.setContentDescription(r.name + ", " + r.status + ", " + h.meta.getText());
        }

        @Override public int getItemCount() { return items.size(); }

        class Holder extends RecyclerView.ViewHolder {
            final TextView name, status, meta;
            final LinearLayout members;
            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.room_name);
                status = v.findViewById(R.id.room_status);
                meta = v.findViewById(R.id.room_meta);
                members = v.findViewById(R.id.room_members);
            }
        }
    }
}
