package com.example.androidproject.ui.room;

import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * ⚠ 제안 프로토타입 · 약속방 (나준상 담당 범위).
 * 후보 투표(4.6 랭킹 카드) / 지도(시뮬레이션) / 코스(순서 바꾸기·시간·확정)를 한 화면의 탭으로 보여준다.
 * 실제로 동작: 내 투표, 업종 필터, 보관함 장소를 후보로 추가, 코스 순서·시간 변경, 확정 상태.
 * 시뮬레이션: 다른 참여자의 투표·의견, 지도 위치, 실시간 동기화 없음.
 */
public class RoomActivity extends AppCompatActivity {
    public static final String EXTRA_ROOM = "room_id";
    public static final String EXTRA_TAB = "tab";

    private RoomStore.Room room;
    private int tab = 3;
    private String filter = "전체";
    private String selectedPin;

    private TextView title, sub;
    private LinearLayout members;
    private TextView[] tabs;
    private View[] panes;
    private ChipGroup filterGroup;
    private RecyclerView candidateList, courseList;
    private TextView emptyView, courseHint;
    private RouteMapView map, courseMap;
    private View mapCard;
    private TextView mapRank, mapName, mapMeta;
    private MaterialButton secondaryBtn, primaryBtn;
    private final CandidateAdapter candidates = new CandidateAdapter();
    private final CourseAdapter course = new CourseAdapter();
    private ItemTouchHelper dragHelper;
    private boolean courseMoved;
    private EditText messageInput;
    private RecyclerView messageList;
    private final MessageAdapter messages = new MessageAdapter();
    private View actions;
    private boolean keyboardVisible;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra(EXTRA_ROOM);
        room = id == null ? RoomStore.get().first() : RoomStore.get().room(id);
        if (room == null) { finish(); return; }
        tab = state != null ? state.getInt(EXTRA_TAB, 3) : getIntent().getIntExtra(EXTRA_TAB, 3);
        if (tab < 0 || tab > 3) tab = 3;

        EdgeToEdge.enable(this);
        // 공통 Manifest를 바꾸지 않고 이 화면에서만 키보드 리사이즈를 적용한다.
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setContentView(R.layout.activity_room);
        View root = findViewById(R.id.room_root);
        actions = findViewById(R.id.room_actions);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
            actions.setVisibility(tab == 3 || keyboardVisible ? View.GONE : View.VISIBLE);
            // 작은 화면에서 긴 방 이름과 여러 줄 입력도 전송 버튼을 밀어내지 않게 헤더를 접는다.
            findViewById(R.id.room_summary).setVisibility(keyboardVisible ? View.GONE : View.VISIBLE);
            findViewById(R.id.room_invite_text).setVisibility(keyboardVisible ? View.GONE : View.VISIBLE);
            findViewById(R.id.room_compact_title).setVisibility(keyboardVisible ? View.VISIBLE : View.INVISIBLE);
            return insets;
        });

        title = findViewById(R.id.room_title);
        sub = findViewById(R.id.room_sub);
        members = findViewById(R.id.room_members);
        tabs = new TextView[]{findViewById(R.id.tab_candidates), findViewById(R.id.tab_map), findViewById(R.id.tab_course), findViewById(R.id.tab_messages)};
        panes = new View[]{findViewById(R.id.pane_candidates), findViewById(R.id.pane_map), findViewById(R.id.pane_course), findViewById(R.id.pane_messages)};
        for (int i = 0; i < tabs.length; i++) { final int t = i; tabs[i].setOnClickListener(v -> selectTab(t)); }

        filterGroup = findViewById(R.id.room_filter);
        candidateList = findViewById(R.id.room_candidates);
        candidateList.setLayoutManager(new LinearLayoutManager(this));
        candidateList.setAdapter(candidates);
        emptyView = findViewById(R.id.room_empty);

        map = findViewById(R.id.room_map);
        map.setOnPinClick(c -> { selectedPin = c.id; renderMap(); });
        mapCard = findViewById(R.id.map_card);
        mapRank = findViewById(R.id.map_card_rank);
        mapName = findViewById(R.id.map_card_name);
        mapMeta = findViewById(R.id.map_card_meta);
        mapCard.setOnClickListener(v -> { if (selectedPin != null) openCandidate(selectedPin); });

        courseMap = findViewById(R.id.course_map);
        courseHint = findViewById(R.id.course_hint);
        courseList = findViewById(R.id.course_list);
        courseList.setLayoutManager(new LinearLayoutManager(this));
        courseList.setAdapter(course);
        dragHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
                int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                Collections.swap(room.course, a, b);
                course.notifyItemMoved(a, b);
                courseMoved = true;
                return true;
            }
            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int dir) { }
            @Override public boolean isLongPressDragEnabled() { return false; }
            @Override public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                if (courseMoved) { courseMoved = false; courseEdited(); }
                else { course.notifyDataSetChanged(); renderCourseMap(); }
            }
        });
        dragHelper.attachToRecyclerView(courseList);

        secondaryBtn = findViewById(R.id.action_secondary);
        primaryBtn = findViewById(R.id.action_primary);
        findViewById(R.id.room_back).setOnClickListener(v -> finish());
        findViewById(R.id.room_code).setOnClickListener(v -> copyCode());
        findViewById(R.id.room_member_button).setOnClickListener(v -> showMembers());
        messageList = findViewById(R.id.room_messages);
        messageList.setLayoutManager(new LinearLayoutManager(this));
        messageList.setAdapter(messages);
        messageInput = findViewById(R.id.room_message_input);
        messageInput.setOnFocusChangeListener((v, focused) -> { if (focused) selectTab(3); });
        findViewById(R.id.room_message_send).setOnClickListener(v -> sendMessage());
        messageInput.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) { sendMessage(); return true; }
            return false;
        });
    }

    @Override protected void onResume() { super.onResume(); render(); }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) { out.putInt(EXTRA_TAB, tab); super.onSaveInstanceState(out); }

    private void render() {
        title.setText(room.name);
        ((TextView) findViewById(R.id.room_compact_title)).setText(room.name);
        ((TextView) findViewById(R.id.room_invite_text)).setText("초대 코드 " + room.code);
        ((TextView) findViewById(R.id.room_member_count)).setText(room.members.size() + "명 참여");
        findViewById(R.id.room_member_button).setContentDescription("참여자 " + room.members.size() + "명 보기");
        Ui.fillStack(members, room.members, 28, 4);
        selectTab(tab);
    }

    private void selectTab(int t) {
        tab = t;
        findViewById(R.id.room_composer).setVisibility(t == 3 ? View.VISIBLE : View.GONE);
        if (t != 3 && messageInput != null && messageInput.hasFocus()) {
            android.view.inputmethod.InputMethodManager keyboard =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(messageInput.getWindowToken(), 0);
            messageInput.clearFocus();
            findViewById(R.id.room_root).requestFocus();
        }
        actions.setVisibility(t == 3 || keyboardVisible ? View.GONE : View.VISIBLE);
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == t;
            TextView v = tabs[i];
            v.setBackgroundResource(on ? R.drawable.bg_tab_on : 0);
            v.setElevation(on ? Ui.dp(this, 1) : 0);
            int color = ContextCompat.getColor(this, on ? R.color.blue_600 : R.color.gray_500);
            v.setTextColor(color);
            Drawable check = ContextCompat.getDrawable(this, R.drawable.ic_check);
            if (check != null) {
                check = check.mutate();
                check.setTint(ContextCompat.getColor(this, on ? R.color.blue_600 : R.color.gray_300));
                int s = Ui.dp(this, 14);
                check.setBounds(0, 0, s, s);
            }
            v.setCompoundDrawablesRelative(check, null, null, null);
            v.setSelected(on);
            panes[i].setVisibility(on ? View.VISIBLE : View.GONE);
        }
        boolean done = "확정".equals(room.status);
        if (t == 3) {
            renderMessages();
        } else if (t == 2) {
            secondaryBtn.setText("후보 더 넣기");
            secondaryBtn.setOnClickListener(v -> addToCourse());
            primaryBtn.setText(done ? "다시 확정" : "이 코스로 확정");
            primaryBtn.setOnClickListener(v -> confirmCourse());
            renderCourse();
        } else {
            secondaryBtn.setText("장소 추가");
            secondaryBtn.setOnClickListener(v -> addPlace());
            primaryBtn.setText("투표 완료");
            primaryBtn.setOnClickListener(v -> finishVote());
            if (t == 0) renderCandidates(); else renderMap();
        }
        sub.setText(room.date);
    }

    private void renderMessages() {
        messages.notifyDataSetChanged();
        findViewById(R.id.room_messages_empty).setVisibility(room.messages.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void sendMessage() {
        if (!RoomStore.get().addMessage(room, messageInput.getText().toString(), new UserPrefs(this).getNickname())) return;
        messageInput.setText("");
        selectTab(3);
        messageList.post(() -> messageList.smoothScrollToPosition(room.messages.size() - 1));
    }

    // ---------- 후보 ----------
    private void renderCandidates() {
        Set<String> cats = new LinkedHashSet<>();
        cats.add("전체");
        for (RoomStore.Candidate c : room.candidates) cats.add(c.category);
        if (!cats.contains(filter)) filter = "전체";
        filterGroup.setOnCheckedStateChangeListener(null);
        filterGroup.removeAllViews();
        for (String cat : cats) {
            Chip chip = new Chip(this);
            chip.setText(cat);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setId(View.generateViewId());
            chip.setChecked(cat.equals(filter));
            filterGroup.addView(chip);
        }
        filterGroup.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            Chip c = g.findViewById(ids.get(0));
            filter = c.getText().toString();
            renderCandidates();
        });

        List<RoomStore.Candidate> shown = new ArrayList<>();
        for (RoomStore.Candidate c : room.ranked()) if (filter.equals("전체") || filter.equals(c.category)) shown.add(c);
        candidates.submit(shown, room.ranked());
        boolean empty = room.candidates.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        candidateList.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    /** "공동 1위 (3표)" 형식. 표가 없으면 안내 */
    static String rankLabel(RoomStore.Candidate c, List<RoomStore.Candidate> ranked) {
        int v = c.voters.size();
        if (v == 0) return "아직 표가 없어요";
        int rank = 1, same = 0;
        for (RoomStore.Candidate o : ranked) {
            if (o.voters.size() > v) rank++;
            if (o.voters.size() == v) same++;
        }
        return (same > 1 ? "공동 " : "") + rank + "위 (" + v + "표)";
    }

    private void toggleVote(RoomStore.Candidate c) {
        RoomStore.get().toggleVote(room, c);
        if (tab == 0) renderCandidates(); else renderMap();
    }

    private void openCandidate(String candidateId) {
        startActivity(new Intent(this, CandidateActivity.class)
                .putExtra(EXTRA_ROOM, room.id).putExtra(CandidateActivity.EXTRA_CANDIDATE, candidateId));
    }

    private void addPlace() {
        List<Place> places;
        try { places = new PlaceRepository(this).getMyPlaces(); }
        catch (Exception e) { places = new ArrayList<>(); }
        if (places.isEmpty()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("보관함이 비어 있어요")
                    .setMessage("후보는 개인 보관함의 장소에서 골라요. 예시 장소를 넣어 볼까요?")
                    .setPositiveButton("예시 장소 넣기", (d, w) -> {
                        try { new PlaceRepository(this).loadSamplePlaces(); addPlace(); }
                        catch (Exception e) { snack("보관함에 저장하지 못했어요"); }
                    })
                    .setNegativeButton("닫기", null).show();
            return;
        }
        final List<Place> list = places;
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) names[i] = list.get(i).displayName() + " · " + RoomStore.shortCategory(list.get(i).category);
        new MaterialAlertDialogBuilder(this)
                .setTitle("보관함에서 후보 추가")
                .setItems(names, (d, which) -> {
                    RoomStore.Candidate same = RoomStore.get().findSame(room, list.get(which));
                    RoomStore.Candidate added = same == null ? RoomStore.get().addFromPlace(room, list.get(which)) : null;
                    snack(added != null ? "후보에 추가했어요!"
                            : "이미 후보에 있어요 · " + same.name + " (" + same.voters.size() + "표)");
                    selectTab(0);
                })
                .setNegativeButton("닫기", null).show();
    }

    private void finishVote() {
        RoomStore.get().draftCourse(room);
        if (room.course.isEmpty()) { snack("표를 받은 후보가 아직 없어요. 가고 싶은 곳을 골라주세요"); return; }
        selectTab(2);
        snack("투표를 마쳤어요! 표를 많이 받은 곳으로 코스를 만들었어요");
    }

    // ---------- 지도 ----------
    private void renderMap() {
        List<RoomStore.Candidate> ranked = room.ranked();
        if (ranked.isEmpty()) { map.show(ranked, false, null); mapCard.setVisibility(View.GONE); return; }
        if (selectedPin == null || room.candidate(selectedPin) == null) selectedPin = ranked.get(0).id;
        map.show(ranked, false, selectedPin);
        RoomStore.Candidate c = room.candidate(selectedPin);
        mapCard.setVisibility(View.VISIBLE);
        mapRank.setText(rankLabel(c, ranked));
        mapName.setText(c.name);
        mapMeta.setText(c.category + " · " + c.area + " · " + c.voters.size() + "명이 골랐어요");
        mapCard.setContentDescription(c.name + ", " + mapRank.getText() + ", 자세히 보기");
    }

    // ---------- 코스 ----------
    private void renderCourse() {
        course.notifyDataSetChanged();
        boolean done = "확정".equals(room.status);
        courseHint.setText(room.course.isEmpty() ? "아직 코스가 없어요. 후보 탭에서 투표를 마치거나 후보를 더 넣어 주세요"
                : done ? "확정된 코스예요. 순서를 바꾸면 다시 확정해 주세요" : "손잡이를 끌어 순서를 바꾸고, 시간을 눌러 바꿔요");
        renderCourseMap();
    }

    private void renderCourseMap() { courseMap.show(room.courseCandidates(), true, null); }

    private void addToCourse() {
        List<RoomStore.Candidate> rest = new ArrayList<>();
        for (RoomStore.Candidate c : room.ranked()) if (!room.course.contains(c.id)) rest.add(c);
        if (rest.isEmpty()) { snack("모든 후보가 이미 코스에 있어요"); return; }
        String[] names = new String[rest.size()];
        boolean[] checked = new boolean[rest.size()];
        for (int i = 0; i < rest.size(); i++) names[i] = rest.get(i).name + " (" + rest.get(i).voters.size() + "표)";
        new MaterialAlertDialogBuilder(this)
                .setTitle("코스에 넣을 후보")
                .setMultiChoiceItems(names, checked, (d, i, on) -> checked[i] = on)
                .setPositiveButton("넣기", (d, w) -> {
                    boolean any = false;
                    for (int i = 0; i < rest.size(); i++) if (checked[i]) { room.course.add(rest.get(i).id); any = true; }
                    if (any) courseEdited(); else render();
                })
                .setNegativeButton("취소", null).show();
    }

    private void confirmCourse() {
        if (room.course.isEmpty()) { snack("코스에 넣은 장소가 없어요"); return; }
        RoomStore.get().confirm(room);
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (RoomStore.Candidate c : room.courseCandidates())
            sb.append(i++).append(". ").append(c.time.isEmpty() ? "" : c.time + "  ").append(c.name).append('\n');
        new MaterialAlertDialogBuilder(this)
                .setTitle("우리의 코스가 정해졌어요!")
                .setMessage(room.date + "\n\n" + sb.toString().trim())
                .setPositiveButton("확인", null).show();
        render();
    }

    private void editTime(RoomStore.Candidate c) {
        int h = 12, m = 0;
        if (c.time.matches("\\d{1,2}:\\d{2}")) { String[] p = c.time.split(":"); h = Integer.parseInt(p[0]); m = Integer.parseInt(p[1]); }
        new TimePickerDialog(this, (tp, hh, mm) -> {
            String next = String.format(Locale.KOREA, "%02d:%02d", hh, mm);
            if (next.equals(c.time)) return;
            c.time = next;
            courseEdited();
        }, h, m, true).show();
    }

    /** 코스(순서·시간·장소)가 바뀌면 호출. 확정 상태였다면 풀고 알려준다. */
    private void courseEdited() {
        boolean wasConfirmed = RoomStore.get().unconfirm(room);
        render();
        if (wasConfirmed) snack("코스가 바뀌어서 확정을 풀었어요. 다시 확정해 주세요");
    }

    /** 1차 요구: 참여자 메뉴 (더미 목록). 방장 이전·내보내기는 서버 권한이 필요해 후속. */
    private void showMembers() {
        String nickname = new UserPrefs(this).getNickname();
        String[] rows = new String[room.members.size()];
        for (int i = 0; i < rows.length; i++) {
            String m = room.members.get(i);
            String label = m.equals("나") ? (nickname.isEmpty() ? "나" : nickname) + " (나)" : m;
            if (m.equals(room.owner)) label += " · 방장";
            rows[i] = label;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("참여자 " + room.members.size() + "명")
                .setItems(rows, null)
                .setPositiveButton("초대 코드 복사", (d, w) -> copyCode())
                .setNegativeButton("닫기", null)
                .show();
    }

    private void copyCode() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("초대 코드", room.code));
        snack("초대 코드 " + room.code + "를 복사했어요");
    }

    private void snack(String msg) {
        Snackbar.make(findViewById(R.id.room_root), msg, Snackbar.LENGTH_SHORT)
                .setAnchorView(primaryBtn.isShown() ? primaryBtn : findViewById(R.id.room_composer)).show();
    }

    // ---------- 어댑터 ----------
    private class MessageAdapter extends RecyclerView.Adapter<MessageAdapter.H> {
        @Override public int getItemViewType(int position) { return room.messages.get(position).localAuthor ? 1 : 0; }
        @NonNull @Override public H onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new H(LayoutInflater.from(parent.getContext()).inflate(
                    type == 1 ? R.layout.item_bubble_mine : R.layout.item_bubble_other, parent, false));
        }
        @Override public void onBindViewHolder(@NonNull H holder, int position) { CommentViews.bind(holder.itemView, room.messages.get(position)); }
        @Override public int getItemCount() { return room.messages.size(); }
        class H extends RecyclerView.ViewHolder { H(View view) { super(view); } }
    }

    private class CandidateAdapter extends RecyclerView.Adapter<CandidateAdapter.H> {
        private final List<RoomStore.Candidate> items = new ArrayList<>();
        private List<RoomStore.Candidate> ranked = new ArrayList<>();

        void submit(List<RoomStore.Candidate> shown, List<RoomStore.Candidate> all) {
            items.clear(); items.addAll(shown); ranked = all; notifyDataSetChanged();
        }

        @NonNull @Override public H onCreateViewHolder(@NonNull ViewGroup p, int t) {
            return new H(LayoutInflater.from(p.getContext()).inflate(R.layout.item_candidate, p, false));
        }

        @Override public void onBindViewHolder(@NonNull H h, int pos) {
            RoomStore.Candidate c = items.get(pos);
            boolean mine = c.voters.contains("나");
            h.icon.setImageResource(Ui.categoryIcon(c.category));
            h.rank.setText(rankLabel(c, ranked));
            h.name.setText(c.name);
            h.meta.setText(c.category + " · " + c.area);
            h.who.setText(c.voters.isEmpty() ? (c.addedBy.equals("나") ? "내가 추가했어요" : c.addedBy + "님이 추가했어요") : c.voters.size() + "명이 골랐어요");
            List<String> voters = new ArrayList<>(c.voters);
            Ui.fillStack(h.voters, voters, 20, 4);
            h.checkIcon.setBackgroundResource(mine ? R.drawable.bg_check_on : R.drawable.bg_check_off);
            h.check.setContentDescription(c.name + (mine ? " 투표 취소" : "에 투표"));
            h.check.setSelected(mine);
            h.check.setOnClickListener(v -> toggleVote(c));
            h.card.setCardElevation(Ui.dp(RoomActivity.this, mine ? 4 : 1));
            h.itemView.setOnClickListener(v -> openCandidate(c.id));
        }

        @Override public int getItemCount() { return items.size(); }

        class H extends RecyclerView.ViewHolder {
            final com.google.android.material.card.MaterialCardView card;
            final ImageView icon, checkIcon;
            final TextView rank, name, meta, who;
            final LinearLayout voters;
            final View check;
            H(View v) {
                super(v);
                card = (com.google.android.material.card.MaterialCardView) v;
                icon = v.findViewById(R.id.cand_icon);
                rank = v.findViewById(R.id.cand_rank);
                name = v.findViewById(R.id.cand_name);
                meta = v.findViewById(R.id.cand_meta);
                who = v.findViewById(R.id.cand_who);
                voters = v.findViewById(R.id.cand_voters);
                check = v.findViewById(R.id.cand_check);
                checkIcon = v.findViewById(R.id.cand_check_icon);
            }
        }
    }

    private class CourseAdapter extends RecyclerView.Adapter<CourseAdapter.H> {
        @NonNull @Override public H onCreateViewHolder(@NonNull ViewGroup p, int t) {
            return new H(LayoutInflater.from(p.getContext()).inflate(R.layout.item_course, p, false));
        }

        @Override public void onBindViewHolder(@NonNull H h, int pos) {
            RoomStore.Candidate c = room.candidate(room.course.get(pos));
            if (c == null) return;
            h.no.setText(String.valueOf(pos + 1));
            h.name.setText(c.name);
            h.meta.setText(c.category + " · " + c.area);
            h.time.setText(c.time.isEmpty() ? "시간" : c.time.replace(":", " : "));
            h.time.setContentDescription(c.name + " 방문 시간 " + (c.time.isEmpty() ? "정하기" : c.time));
            h.time.setOnClickListener(v -> editTime(c));
            h.grip.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) dragHelper.startDrag(h);
                return false;
            });
            h.itemView.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(RoomActivity.this)
                        .setTitle(c.name)
                        .setMessage("코스에서 뺄까요? 후보 목록에는 그대로 남아요")
                        .setPositiveButton("빼기", (d, w) -> { room.course.remove(c.id); courseEdited(); })
                        .setNegativeButton("취소", null).show();
                return true;
            });
        }

        @Override public int getItemCount() { return room.course.size(); }

        class H extends RecyclerView.ViewHolder {
            final TextView no, name, meta, time;
            final View grip;
            H(View v) {
                super(v);
                no = v.findViewById(R.id.course_no);
                name = v.findViewById(R.id.course_name);
                meta = v.findViewById(R.id.course_meta);
                time = v.findViewById(R.id.course_time);
                grip = v.findViewById(R.id.course_grip);
            }
        }
    }
}
