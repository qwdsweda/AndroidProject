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
    /** 보관함 하단 탭의 '마이'에서 돌아올 때 메뉴를 열어 준다 */
    public static final String EXTRA_OPEN_MENU = "open_menu";
    private MenuDrawerController menu;
    private TextView nicknameView;
    private RecyclerView list;
    private final RoomAdapter adapter = new RoomAdapter();
    private boolean previewEmptyRooms;
    private TeamLobby team;
    private VisitPrompt visitPrompt;
    /** 홈 목록: 기본은 다가오는 약속만, '전체보기'를 누르면 지난 약속까지 */
    private boolean showAllRooms;
    private final PlaceCardAdapter places = new PlaceCardAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        InsetsHelper.applySystemBars(findViewById(R.id.main_content));

        DrawerLayout drawer = findViewById(R.id.drawer_layout);
        menu = new MenuDrawerController(this, drawer, this);
        findViewById(R.id.main_menu).setOnClickListener(v -> openMyTab());

        nicknameView = findViewById(R.id.main_nickname);
        list = findViewById(R.id.main_rooms);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        if (com.example.androidproject.BuildConfig.TEAM_MODE) team = new TeamLobby(this, list);
        previewEmptyRooms = savedInstanceState != null && savedInstanceState.getBoolean("preview_empty_rooms");
        // Debug 전용 표시 스위치: 저장소의 방·의견은 삭제하지 않는다. 릴리스에서는 등록하지 않음.
        if (team == null && (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            findViewById(R.id.nav_rooms).setOnLongClickListener(v -> {
                previewEmptyRooms = !previewEmptyRooms;
                refreshRooms();
                Snackbar.make(findViewById(R.id.main_content),
                        previewEmptyRooms ? "테스트: 빈 방 목록 표시 (자료 유지)" : "전체 방 목록으로 돌아왔어요", Snackbar.LENGTH_SHORT).show();
                return true;
            });
        }
        if (team != null && com.example.androidproject.BuildConfig.DEBUG) {
            findViewById(R.id.nav_rooms).setOnLongClickListener(v -> {
                RoomStore.Room preview = RoomStore.get().previewRoom();
                startActivity(new Intent(this, RoomActivity.class)
                        .putExtra(RoomActivity.EXTRA_ROOM, preview.id)
                        .putExtra(RoomActivity.EXTRA_TAB, 0));
                return true;
            });
        }

        findViewById(R.id.main_open_archive).setOnClickListener(v -> openArchiveTab());
        findViewById(R.id.nav_rooms).setOnClickListener(v -> ((androidx.core.widget.NestedScrollView) findViewById(R.id.home_scroll)).smoothScrollTo(0, 0));
        findViewById(R.id.main_create).setOnClickListener(v -> createRoom());
        findViewById(R.id.main_collect).setOnClickListener(v -> collectPlaces());
        findViewById(R.id.nav_my).setOnClickListener(v -> openMyTab());
        findViewById(R.id.main_archive_more).setOnClickListener(v -> openArchiveTab());
        showAllRooms = savedInstanceState != null && savedInstanceState.getBoolean("show_all_rooms");
        updateRoomFilterLabels();
        findViewById(R.id.main_rooms_all).setOnClickListener(v -> {
            showAllRooms = !showAllRooms;
            updateRoomFilterLabels();
            if (team != null) team.onRoomFilterChanged();
            else refreshRooms();
        });
        RecyclerView archive = findViewById(R.id.main_archive_list);
        archive.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        archive.setAdapter(places);
        if (team == null) {
            visitPrompt = new VisitPrompt(this, findViewById(R.id.main_content));
            visitPrompt.onChange = this::renderBanner;
        }
        findViewById(R.id.main_join).setOnClickListener(v -> joinRoom());
    }

    @Override
    protected void onResume() {
        super.onResume();
        showNickname(new UserPrefs(this).getNickname());
        menu.refreshNickname();
        showLocalPreview();
        refreshRooms();
        renderArchive();
        renderCollectBadge();
        // 약속 날이 지난 확정 방: 자동 보관 설정이면 바로 처리, 아니면 배너로 묻는다 (기기 안의 방만)
        if (visitPrompt != null) visitPrompt.check();
        renderBanner();
    }

    // ---------- 배너: 다녀온 약속 기록 > 사용법 ----------
    private void renderBanner() {
        TextView eyebrow = findViewById(R.id.main_banner_eyebrow), title = findViewById(R.id.main_banner_title),
                sub = findViewById(R.id.main_banner_sub);
        android.widget.ImageView icon = findViewById(R.id.main_banner_icon);
        View banner = findViewById(R.id.main_banner);
        RoomStore.Room visited = visitPrompt == null ? null : visitPrompt.pending();
        if (visited != null) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(visited.appointmentAtMillis);
            eyebrow.setText((c.get(java.util.Calendar.MONTH) + 1) + "월 " + c.get(java.util.Calendar.DAY_OF_MONTH) + "일 " + visited.name);
            title.setText("다녀왔어요?");
            sub.setText("코스 장소를 보관함에 남겨 둘게요");
            icon.setImageResource(R.drawable.ic_check);
            banner.setOnClickListener(v -> visitPrompt.ask(visited));
        } else {
            eyebrow.setText("장소 모으는 법");
            title.setText("인스타·네이버에서 본 곳");
            sub.setText("공유 버튼 → 모아밥으로 바로 모아요");
            icon.setImageResource(R.drawable.ic_link2);
            banner.setOnClickListener(v -> startActivity(new Intent(this, com.example.androidproject.ui.share.ShareReceiveActivity.class)));
        }
        banner.setContentDescription(eyebrow.getText() + ", " + title.getText() + " " + sub.getText());
    }

    // ---------- 장소 모으기 ----------
    private int pendingSources() {
        int n = 0;
        try {
            for (com.example.androidproject.data.SharedSource s : new com.example.androidproject.data.SourceRepository(this).all())
                if (s.placeId.isEmpty() || "저장 실패".equals(s.status)) n++;
        } catch (Exception ignored) { /* 배지만 숨긴다 */ }
        return n;
    }

    private void renderCollectBadge() {
        int n = pendingSources();
        TextView badge = findViewById(R.id.main_collect_badge);
        badge.setText(String.valueOf(n));
        badge.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        findViewById(R.id.main_collect).setContentDescription(n > 0 ? "장소 모으기, 확인할 장소 " + n + "곳" : "장소 모으기");
    }

    /** 장소 모으기 화면 (시안 V6Collect): 붙여 넣기 · 캡처 · 확인할 장소 · 지도에서 찾기가 한 화면에 있다 */
    private void collectPlaces() {
        startActivity(new Intent(this, com.example.androidproject.ui.share.ShareReceiveActivity.class));
    }

    /** 하단 탭 '마이' (시안 V6My): 사이드바 대신 화면으로 */
    private void openMyTab() {
        startActivity(new Intent(this, com.example.androidproject.ui.my.MyActivity.class));
        overridePendingTransition(0, 0);
    }

    // ---------- 내 보관함 ----------
    private void openArchiveTab() {
        startActivity(new Intent(this, ArchiveActivity.class).putExtra(ArchiveActivity.EXTRA_FROM_TAB, true));
        overridePendingTransition(0, 0);
    }

    private void renderArchive() {
        List<com.example.androidproject.data.Place> all;
        try { all = new com.example.androidproject.data.PlaceRepository(this).getMyPlaces(); }
        catch (Exception e) { all = new ArrayList<>(); }
        List<com.example.androidproject.data.Place> recent = new ArrayList<>(all);
        java.util.Collections.sort(recent, (a, b) -> Long.compare(b.savedAt, a.savedAt));
        if (recent.size() > 8) recent = new ArrayList<>(recent.subList(0, 8));
        places.submit(recent);
        TextView count = findViewById(R.id.main_archive_count);
        android.text.SpannableString text = new android.text.SpannableString("내 보관함 " + all.size() + "곳");
        text.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.blue_600)), "내 보관함 ".length(), text.length(), 0);
        count.setText(text);
        ((TextView) findViewById(R.id.main_archive_hint)).setText(all.isEmpty()
                ? "아직 모은 장소가 없어요. 장소 모으기로 시작해 보세요" : "약속방 후보로 바로 넣을 수 있어요");
        findViewById(R.id.main_archive_list).setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra(EXTRA_OPEN_MENU, false)) menu.open();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        out.putBoolean("preview_empty_rooms", previewEmptyRooms);
        out.putBoolean("show_all_rooms", showAllRooms);
        super.onSaveInstanceState(out);
    }

    private void showLocalPreview() {
        View card = findViewById(R.id.main_local_room);
        card.setVisibility(com.example.androidproject.BuildConfig.DEBUG && team != null ? View.VISIBLE : View.GONE);
        if (card.getVisibility() != View.VISIBLE) return;
        RoomStore.Room preview = RoomStore.get().previewRoom();
        ((TextView) card.findViewById(R.id.room_name)).setText(preview.name);
        ((TextView) card.findViewById(R.id.room_status)).setText("로컬");
        ((TextView) card.findViewById(R.id.room_meta)).setText("로컬 · 후보 " + preview.candidates.size()
                + "곳 · 일정 " + preview.course.size() + "곳 · 서버 연결 없이 사용");
        card.findViewById(R.id.room_members).setVisibility(View.GONE);
        Ui.bindDateBadge(card, preview.appointmentAtMillis, "확정".equals(preview.status));
        card.setOnClickListener(v -> startActivity(new Intent(this, RoomActivity.class)
                .putExtra(RoomActivity.EXTRA_ROOM, preview.id).putExtra(RoomActivity.EXTRA_TAB, 0)));
    }

    boolean showsAllRooms() { return showAllRooms; }

    private void updateRoomFilterLabels() {
        ((TextView) findViewById(R.id.main_rooms_all)).setText(showAllRooms ? "접기" : "전체보기 ›");
        ((TextView) findViewById(R.id.main_rooms_title)).setText(showAllRooms ? "모든 약속" : "다가오는 약속");
    }

    private void refreshRooms() {
        if (team != null) { team.refresh(); return; }
        List<RoomStore.Room> rooms = previewEmptyRooms ? java.util.Collections.emptyList() : homeRooms(RoomStore.get().visibleRooms());
        adapter.submit(rooms);
        ((TextView) findViewById(R.id.main_rooms_state_title)).setText(showAllRooms ? "아직 약속방이 없어요." : "다가오는 약속이 없어요.");
        findViewById(R.id.main_rooms_state).setVisibility(rooms.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.main_rooms_empty).setVisibility(rooms.isEmpty() ? View.VISIBLE : View.GONE);
        list.setVisibility(rooms.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showNickname(String nickname) {
        nicknameView.setText(nickname + "님,");
    }

    /** 다가오는 약속은 가까운 날짜 순. 전체보기면 그 뒤에 지난 약속을 최근 순으로 */
    private List<RoomStore.Room> homeRooms(List<RoomStore.Room> all) {
        List<RoomStore.Room> upcoming = new ArrayList<>(), past = new ArrayList<>();
        for (RoomStore.Room r : all) (r.appointmentAtMillis <= 0 || Ui.daysFromToday(r.appointmentAtMillis) >= 0 ? upcoming : past).add(r);
        java.util.Collections.sort(upcoming, (a, b) -> Long.compare(a.appointmentAtMillis, b.appointmentAtMillis));
        java.util.Collections.sort(past, (a, b) -> Long.compare(b.appointmentAtMillis, a.appointmentAtMillis));
        if (showAllRooms) upcoming.addAll(past);
        return upcoming;
    }

    /** 내가 지금 해야 할 일 (없으면 null): 재투표, 후보 넣기, 투표 */
    static String myAction(RoomStore.Room r) {
        if ("확정".equals(r.status)) return null;
        if (r.inRevote()) {
            for (RoomStore.Candidate c : r.candidates) if (r.inRevote(c) && c.revoters.contains("나")) return null;
            return "재투표해 주세요";
        }
        if (r.candidates.isEmpty()) return "후보를 넣어 주세요";
        for (RoomStore.Candidate c : r.candidates) if (c.voters.contains("나")) return null;
        return "투표해 주세요";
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

    /** 서버 모드에서 아직 약속 목록을 못 받았으면 이유를 알려 주고 멈춘다 */
    private boolean teamBlocked() {
        String reason = team == null ? null : team.blockedReason();
        if (reason == null) return false;
        com.google.android.material.snackbar.Snackbar bar = com.google.android.material.snackbar.Snackbar.make(
                findViewById(android.R.id.content), reason, com.google.android.material.snackbar.Snackbar.LENGTH_LONG);
        // 목록이 이미 보이면 화면에 '다시 시도' 버튼이 없어서, 안내 줄에 바로 붙인다
        if (TeamLobby.OFFLINE.equals(reason)) bar.setAction("다시 시도", v -> team.refresh(true));
        bar.show();
        return true;
    }

    private void createRoom() {
        if (teamBlocked()) return;
        RoomCreationDialog.show(this, (name, time) -> {
            if (team != null) team.create(name, time);
            else openRoom(RoomStore.get().create(name, time));
        });
    }

    private void joinRoom() {
        if (teamBlocked()) return;
        EditText code = dialogInput("초대 코드 5자리 (예: SS24K)", "");
        code.setId(R.id.join_room_code);
        code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(),
                new android.text.InputFilter.LengthFilter(RoomStore.INVITE_CODE_LENGTH)});
        code.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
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
            if (!RoomStore.isValidCode(c)) { code.setError("영문과 숫자를 섞은 5자리 코드예요"); return; }
            if (team != null) { dialog.dismiss(); team.join(c); return; }
            RoomStore.Room room = RoomStore.get().join(c);
            if (room == null) { code.setError("맞는 약속을 찾지 못했어요. 코드를 다시 확인해 주세요"); return; }
            dialog.dismiss();
            openRoom(room);
        }));
        dialog.show();
    }

    private void openRoom(RoomStore.Room room) {
        previewEmptyRooms = false;
        startActivity(new Intent(this, RoomActivity.class).putExtra(RoomActivity.EXTRA_ROOM, room.id));
    }

    private void scrollToRooms() {
        androidx.core.widget.NestedScrollView scroll = findViewById(R.id.home_scroll);
        scroll.smoothScrollTo(0, Math.max(0, list.getTop() - Ui.dp(this, 48)));
    }

    @Override public void onMyRoomsSelected() { scrollToRooms(); }

    @Override public void onNicknameChanged(String nickname) {
        showNickname(nickname);
        if (team != null) team.refresh(true);
        Snackbar.make(findViewById(R.id.main_content), R.string.nickname_saved, Snackbar.LENGTH_SHORT).show();
    }

    @Override protected void onPause() {
        if (team != null) team.pause();
        super.onPause();
    }

    @Override protected void onDestroy() { if (team != null) team.close(); super.onDestroy(); }

    private class RoomAdapter extends RecyclerView.Adapter<RoomAdapter.Holder> {
        private final List<RoomStore.Room> items = new ArrayList<>();

        void submit(List<RoomStore.Room> rooms) { items.clear(); items.addAll(rooms); notifyDataSetChanged(); }

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_room, parent, false));
        }

        @Override public void onBindViewHolder(@NonNull Holder h, int position) {
            RoomStore.Room r = items.get(position);
            h.name.setText(r.name);
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(r.appointmentAtMillis);
            String time = r.appointmentAtMillis > 0
                    ? com.example.androidproject.common.AppPickers.formatKorean(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE)) : "시간 미정";
            h.meta.setText(time + " · " + Ui.people(r.members, new UserPrefs(MainActivity.this).getNickname()));
            Ui.bindDateBadge(h.itemView, r.appointmentAtMillis, "확정".equals(r.status));
            boolean upcoming = r.appointmentAtMillis > 0 && Ui.daysFromToday(r.appointmentAtMillis) >= 0;
            Ui.highlightDday(h.itemView, position == 0 && upcoming);
            String action = upcoming ? myAction(r) : null;
            h.action.setText(action == null ? "" : action);
            h.action.setVisibility(action == null ? View.GONE : View.VISIBLE);
            h.divider.setVisibility(position == getItemCount() - 1 ? View.INVISIBLE : View.VISIBLE);
            h.itemView.setOnClickListener(v -> openRoom(r));
            h.itemView.setContentDescription(r.name + ", " + r.date + ", " + Ui.ddayText(r.appointmentAtMillis)
                    + (action == null ? "" : ", " + action));
        }

        @Override public int getItemCount() { return items.size(); }

        class Holder extends RecyclerView.ViewHolder {
            final TextView name, meta, action;
            final View divider;
            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.room_name);
                meta = v.findViewById(R.id.room_meta);
                action = v.findViewById(R.id.room_action);
                divider = v.findViewById(R.id.room_divider);
            }
        }
    }
    /** 홈 '내 보관함' 가로 카드 */
    private class PlaceCardAdapter extends RecyclerView.Adapter<PlaceCardAdapter.Card> {
        private final List<com.example.androidproject.data.Place> items = new ArrayList<>();
        void submit(List<com.example.androidproject.data.Place> list) { items.clear(); items.addAll(list); notifyDataSetChanged(); }
        @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Card(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_home_place, parent, false));
        }
        @Override public void onBindViewHolder(@NonNull Card h, int position) {
            com.example.androidproject.data.Place p = items.get(position);
            h.name.setText(p.displayName());
            String area = p.region == null || p.region.isEmpty() ? p.address : p.region;
            h.meta.setText((area == null || area.isEmpty() ? "" : area + " · ") + p.category);
            h.top.getBackground().mutate().setTint(getColor(Ui.categoryBg(p.category)));
            h.icon.setImageResource(Ui.categoryIcon(p.category));
            h.icon.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(Ui.categoryFg(p.category))));
            boolean want = p.wantToGo;
            h.status.setText(want ? "가고 싶은 곳" : p.visited ? "다녀온 곳" : "");
            h.status.setTextColor(getColor(want ? R.color.blue_600 : R.color.text_faint));
            h.itemView.setOnClickListener(v -> startActivity(com.example.androidproject.ui.archive.ArchiveActivity.openPlace(MainActivity.this, p.id)));
            h.itemView.setContentDescription(p.displayName() + ", " + h.meta.getText() + ", " + h.status.getText());
        }
        @Override public int getItemCount() { return items.size(); }
        class Card extends RecyclerView.ViewHolder {
            final TextView name, meta, status; final View top; final android.widget.ImageView icon;
            Card(View v) {
                super(v);
                name = v.findViewById(R.id.home_place_name); meta = v.findViewById(R.id.home_place_meta);
                status = v.findViewById(R.id.home_place_status); top = v.findViewById(R.id.home_place_top);
                icon = v.findViewById(R.id.home_place_icon);
            }
        }
    }
}
