package com.example.androidproject.ui.room;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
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
import com.example.androidproject.ui.map.MapPin;
import com.example.androidproject.ui.map.SavedPlacesMap;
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
 * 후보 투표 / 실제 네이버 지도 / 일정(순서 바꾸기·시간·확정)을 한 화면의 탭으로 보여준다.
 * 실제로 동작: 내 투표, 업종 필터, 보관함 장소를 후보로 추가, 코스 순서·시간 변경, 확정 상태.
 * 다른 참여자의 투표·의견은 로컬 시연용 데이터다.
 */
public class RoomActivity extends AppCompatActivity {
    public static final String EXTRA_ROOM = "room_id";
    public static final String EXTRA_TAB = "tab";

    private RoomStore.Room room;
    private int tab = 0;
    private boolean candidateMap;
    private String filter = "전체";
    private String selectedPin, selectedCoursePin;

    private TextView title, sub;
    private LinearLayout members;
    private TextView[] tabs;
    private ChipGroup filterGroup;
    private RecyclerView candidateList, courseList;
    private TextView emptyView, courseHint;
    private SavedPlacesMap map, courseMap;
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
        tab = state != null ? state.getInt(EXTRA_TAB, 0) : getIntent().getIntExtra(EXTRA_TAB, 0);
        if (tab < 0 || tab > 3) tab = 0;
        candidateMap=state!=null?state.getBoolean("candidate_map",tab==1):tab==1;
        if (state != null) {
            selectedPin = state.getString("selected_pin");
            selectedCoursePin = state.getString("selected_course_pin");
            filter = state.getString("filter", "전체");
        }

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
            // 초대 코드·멤버 줄은 v7에서 숨김 (친구 초대 버튼·날짜 줄의 인원으로 대신)
            findViewById(R.id.room_compact_title).setVisibility(keyboardVisible ? View.VISIBLE : View.GONE);
            return insets;
        });

        title = findViewById(R.id.room_title);
        sub = findViewById(R.id.room_sub);
        members = findViewById(R.id.room_members);
        tabs = new TextView[]{findViewById(R.id.tab_candidates), findViewById(R.id.tab_map), findViewById(R.id.tab_course), findViewById(R.id.tab_messages)};
        for (int i = 0; i < tabs.length; i++) { final int t = i; tabs[i].setOnClickListener(v -> selectTab(t)); }
        tabs[0].setOnClickListener(v -> selectTab(candidateMap?1:0));
        findViewById(R.id.room_view_list).setOnClickListener(v -> selectTab(0));
        // v7: '장소' 탭은 늘 후보부터, 토글 '코스'는 일정, 지도 '크게'는 큰 후보 지도
        tabs[0].setOnClickListener(v -> selectTab(0));
        findViewById(R.id.tab_map).setOnClickListener(v -> selectTab(2));
        findViewById(R.id.map_expand).setOnClickListener(v -> selectTab(1));
        findViewById(R.id.room_sub).setOnClickListener(v -> showMembers());

        filterGroup = findViewById(R.id.room_filter);
        candidateList = findViewById(R.id.room_candidates);
        candidateList.setLayoutManager(new LinearLayoutManager(this));
        candidateList.setAdapter(candidates);
        emptyView = findViewById(R.id.room_empty);

        map = new SavedPlacesMap(this, R.id.room_map, findViewById(R.id.room_map_status),
                state != null && tab == 1, null);
        map.setOnPinClick(pin -> { selectedPin = pin.id; renderSelectedMapCard(room.ranked()); });
        mapCard = findViewById(R.id.map_card);
        mapRank = findViewById(R.id.map_card_rank);
        mapName = findViewById(R.id.map_card_name);
        mapMeta = findViewById(R.id.map_card_meta);
        mapCard.setOnClickListener(v -> { if (selectedPin != null) openCandidate(selectedPin); });
        mapCard.setOnLongClickListener(v -> {
            RoomStore.Candidate c = selectedPin == null ? null : room.candidate(selectedPin);
            if (c != null) removeCandidate(c);
            return c != null;
        });

        courseMap = new SavedPlacesMap(this, R.id.course_map, findViewById(R.id.course_map_status),
                state != null && tab == 2, null);
        courseMap.setOnPinClick(pin -> { selectedCoursePin = pin.id; openCandidate(pin.id); });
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

    @Override protected void onResume() {
        super.onResume();
        if (map != null) map.onResume();
        if (courseMap != null) courseMap.onResume();
        if (room != null) {
            try { RoomStore.get().refreshCandidateLocations(room, new PlaceRepository(this).getMyPlaces()); }
            catch (IllegalStateException e) { snack(e.getMessage()); }
            render();
        }
    }
    @Override protected void onPause() {
        if (map != null) map.onPause();
        if (courseMap != null) courseMap.onPause();
        super.onPause();
    }
    @Override protected void onDestroy() {
        if (map != null) map.close();
        if (courseMap != null) courseMap.close();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        out.putInt(EXTRA_TAB, tab); out.putString("selected_pin", selectedPin); out.putString("filter", filter);
        out.putString("selected_course_pin", selectedCoursePin);
        out.putBoolean("candidate_map",candidateMap);
        super.onSaveInstanceState(out);
    }

    private void render() {
        title.setText(room.name);
        ((TextView) findViewById(R.id.room_compact_title)).setText(room.name);
        ((TextView) findViewById(R.id.room_invite_text)).setText("초대 코드 " + room.code);
        ((TextView) findViewById(R.id.room_member_count)).setText(room.members.size() + "명 참여");
        findViewById(R.id.room_member_button).setContentDescription("참여자 " + room.members.size() + "명 보기");
        Ui.fillStack(members, room.members, 22, 3);
        selectTab(tab);
    }

    private void selectTab(int t) {
        tab = t;
        if(t<2)candidateMap=t==1;
        findViewById(R.id.room_composer).setVisibility(t == 3 ? View.VISIBLE : View.GONE);
        if (t != 3 && messageInput != null && messageInput.hasFocus()) {
            android.view.inputmethod.InputMethodManager keyboard =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(messageInput.getWindowToken(), 0);
            messageInput.clearFocus();
            findViewById(R.id.room_root).requestFocus();
        }
        actions.setVisibility(t == 3 || keyboardVisible ? View.GONE : View.VISIBLE);
        RoomSections.bind(this,t,room.candidates.size(),myVoteCount());
        boolean done = "확정".equals(room.status);
        if (t == 3) {
            renderMessages();
        } else if (t == 2) {
            secondaryBtn.setText("후보 더 넣기");
            secondaryBtn.setOnClickListener(v -> addToCourse());
            primaryBtn.setText(done ? "확정 완료" : "이 코스로 확정");
            primaryBtn.setEnabled(!room.course.isEmpty() && !done);
            // 코스가 비었으면 확정 버튼은 숨긴다 (가운데 안내가 '후보 보러 가기'를 대신함)
            primaryBtn.setVisibility(room.course.isEmpty() ? View.GONE : View.VISIBLE);
            primaryBtn.setOnClickListener(v -> confirmCourse());
            renderCourse();
        } else {
            primaryBtn.setVisibility(View.VISIBLE);
            secondaryBtn.setText("장소 추가");
            secondaryBtn.setOnClickListener(v -> addPlace());
            boolean hasCourse=!room.course.isEmpty() && !room.inRevote();
            primaryBtn.setText(hasCourse?"일정 확인":room.inRevote()?"재투표 완료":"투표 완료");
            primaryBtn.setEnabled(hasCourse || !room.candidates.isEmpty());
            primaryBtn.setOnClickListener(v -> {if(hasCourse)selectTab(2);else finishVote();});
            if (t == 0) renderCandidates(); else renderMap();
        }
        // 인원 수 대신 이름으로 (네 명까지, 넘으면 '외 N명')
        sub.setText(room.date + " · " + Ui.people(room.members, new UserPrefs(this).getNickname(), 4));
        sub.setContentDescription(room.date + ", 참여자 " + room.members.size() + "명, 눌러서 보기");
        RoomSections.messageDot(this, "local:" + room.code, room.messages.size(), t == 3);
        // 후보 보기일 때 위쪽 고정 지도에는 후보 핀 (코스 보기는 renderCourse 가 번호 핀으로 바꾼다)
        if (t == 0) courseMap.showPins(mapPins(room.ranked()), false, selectedPin);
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
        boolean revote = room.inRevote();
        TextView banner = findViewById(R.id.room_revote_banner);
        banner.setVisibility(revote ? View.VISIBLE : View.GONE);
        if (revote) banner.setText(android.text.TextUtils.join("·", room.revote.keySet())
                + " 1위가 동점이에요. 동점인 곳 중 한 곳만 골라 다시 투표해 주세요");
        Set<String> cats = new LinkedHashSet<>();
        cats.add("전체");
        for (RoomStore.Candidate c : room.candidates) if (!revote || room.inRevote(c)) cats.add(c.category);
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
        for (RoomStore.Candidate c : room.ranked())
            if ((filter.equals("전체") || filter.equals(c.category)) && (!revote || room.inRevote(c))) shown.add(c);
        candidates.submit(shown, room.ranked());
        boolean empty = room.candidates.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        candidateList.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    /** "공동 1위 · 3표" 형식. 표가 없으면 '0표' */
    static String rankLabel(RoomStore.Candidate c, List<RoomStore.Candidate> ranked) {
        int v = c.voters.size();
        if (v == 0) return "0표";
        int rank = 1, same = 0;
        for (RoomStore.Candidate o : ranked) {
            if (o.voters.size() > v) rank++;
            if (o.voters.size() == v) same++;
        }
        return (same > 1 ? "공동 " : "") + rank + "위 · " + v + "표";
    }

    private int myVoteCount() {
        int count=0;
        for(RoomStore.Candidate candidate:room.candidates)if(RoomStore.shownVoters(room,candidate).contains("나"))count++;
        return count;
    }

    private void toggleVote(RoomStore.Candidate c) {
        if (!RoomStore.get().toggleVote(room, c)) { snack("재투표 중에는 동점인 후보만 고를 수 있어요"); return; }
        RoomSections.updateCount(this,room.candidates.size(),myVoteCount());
        if (tab == 0) renderCandidates(); else renderMap();
    }

    private void openCandidate(String candidateId) {
        startActivity(new Intent(this, CandidateActivity.class)
                .putExtra(EXTRA_ROOM, room.id).putExtra(CandidateActivity.EXTRA_CANDIDATE, candidateId));
    }

    private void addPlace() {
        List<Place> places;
        try { places = new PlaceRepository(this).getMyPlaces(); }
        catch (Exception e) { snack("보관함을 불러오지 못했어요. 다시 시도해 주세요."); return; }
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
        ArchiveCandidatePicker.show(this,places,p->RoomStore.get().findSame(room,p)!=null,(chosen,completion)->{
            List<String> added=new ArrayList<>();
            for(Place place:chosen) {
                if(RoomStore.get().addFromPlace(room,place)!=null)added.add(place.id);
            }
            selectTab(0);
            completion.finish(added,null);
            snack(added.size()+"곳을 후보에 추가했어요.");
        });
    }

    /** 후보 카드를 길게 누르면 삭제 (추가한 사람·방장만) */
    private void removeCandidate(RoomStore.Candidate c) {
        confirmRemove(this, room, c, unconfirmed -> {
            if (c.id.equals(selectedPin)) selectedPin = null;
            render();
            snack(unconfirmed ? "후보를 삭제하고 확정을 풀었어요. 코스를 다시 확정해 주세요" : "후보에서 삭제했어요");
        }, this::snack);
    }

    interface OnRemoved { void done(boolean unconfirmed); }
    interface OnMessage { void show(String message); }

    /** 약속방·후보 상세가 같이 쓰는 삭제 확인 */
    static void confirmRemove(android.content.Context ctx, RoomStore.Room room, RoomStore.Candidate c,
                              OnRemoved onRemoved, OnMessage onDenied) {
        if (!RoomStore.canRemove(room, c)) {
            onDenied.show("후보는 추가한 사람이나 방장만 삭제할 수 있어요");
            return;
        }
        StringBuilder msg = new StringBuilder();
        if (!c.voters.isEmpty() || !c.comments.isEmpty())
            msg.append("받은 표 ").append(c.voters.size()).append("개와 의견 ").append(c.comments.size()).append("개도 함께 사라져요.");
        else msg.append("보관함에 있는 장소는 그대로 남아요.");
        if (room.course.contains(c.id)) msg.append("\n일정(코스)에서도 빠져요.");
        new MaterialAlertDialogBuilder(ctx)
                .setTitle("'" + c.name + "'을(를) 후보에서 삭제할까요?")
                .setMessage(msg.toString())
                .setPositiveButton("삭제", (d, w) -> onRemoved.done(RoomStore.get().removeCandidate(room, c)))
                .setNegativeButton("취소", null).show();
    }

    private void finishVote() {
        RoomStore.Draft draft = RoomStore.get().draftCourse(room);
        if (!draft.ties.isEmpty()) {
            filter = "전체";
            selectTab(0);
            String cats = android.text.TextUtils.join("·", draft.ties.keySet());
            snack(draft.tiedAgain ? cats + "이(가) 또 동점이에요. 한 번 더 골라 주세요"
                    : cats + " 1위가 동점이라 재투표해요");
            return;
        }
        List<RoomStore.Candidate> skipped = draft.skipped;
        if (room.course.isEmpty()) { snack("표를 받은 후보가 아직 없어요. 가고 싶은 곳을 골라주세요"); return; }
        selectTab(2);
        if (skipped.isEmpty()) { snack("투표를 마쳤어요! 업종마다 표를 가장 많이 받은 곳으로 코스를 만들었어요"); return; }
        // 같은 업종이라 빠진 후보가 있으면 어떤 업종인지 알려 준다
        Set<String> cats = new LinkedHashSet<>();
        for (RoomStore.Candidate c : skipped) cats.add(c.category);
        snack(android.text.TextUtils.join("·", cats) + "은(는) 1위 한 곳만 넣었어요. 더 가려면 '후보 더 넣기'를 눌러 주세요");
    }

    // ---------- 지도 ----------
    private void renderMap() {
        List<RoomStore.Candidate> ranked = room.ranked();
        if (ranked.isEmpty()) { map.showPins(new ArrayList<>(), false, null); mapCard.setVisibility(View.GONE); return; }
        if (selectedPin == null || room.candidate(selectedPin) == null) {
            selectedPin = ranked.get(0).id;
            for (RoomStore.Candidate candidate : ranked) if (hasLocation(candidate)) { selectedPin = candidate.id; break; }
        }
        map.showPins(mapPins(ranked), false, selectedPin);
        renderSelectedMapCard(ranked);
    }

    private void renderSelectedMapCard(List<RoomStore.Candidate> ranked) {
        RoomStore.Candidate c = room.candidate(selectedPin);
        if (c == null) { mapCard.setVisibility(View.GONE); return; }
        mapCard.setVisibility(View.VISIBLE);
        mapRank.setText(rankLabel(c, ranked));
        mapName.setText(c.name);
        mapMeta.setText(c.category + " · " + c.area + " · " + c.voters.size() + "명이 골랐어요"
                + (hasLocation(c) ? "" : " · 위치 미등록"));
        mapCard.setContentDescription(c.name + ", " + mapRank.getText() + ", 자세히 보기");
    }

    // ---------- 코스 ----------
    private void renderCourse() {
        course.notifyDataSetChanged();
        CourseEmpty.show(this, room.course.isEmpty(), () -> selectTab(0));
        boolean done = "확정".equals(room.status);
        // 긴 안내문 대신 토글 오른쪽에 한 줄 상태 (카드를 누르면 지도가 그 장소로 가는 건 따로 안내하지 않음)
        courseHint.setVisibility(View.GONE);
        if (!room.course.isEmpty()) ((TextView) findViewById(R.id.room_candidate_count)).setText(done ? "확정된 코스예요" : "끌어서 순서 · 눌러서 시간");
        renderCourseMap();
    }

    private void renderCourseMap() { courseMap.showPins(mapPins(room.courseCandidates()), true, selectedCoursePin); }

    private void focusCourseCandidate(RoomStore.Candidate candidate) {
        if (courseMap.focusOnPin(candidate.id)) selectedCoursePin = candidate.id;
        else snack("위치가 등록되지 않은 장소예요.");
    }

    private static List<MapPin> mapPins(List<RoomStore.Candidate> candidates) {
        List<MapPin> pins = new ArrayList<>();
        for (RoomStore.Candidate candidate : candidates)
            pins.add(new MapPin(candidate.id, candidate.latitude, candidate.longitude,
                    !candidate.voters.isEmpty(), candidate.name, candidate));
        return pins;
    }

    private static boolean hasLocation(RoomStore.Candidate candidate) {
        return new MapPin(candidate.id, candidate.latitude, candidate.longitude, true, candidate.name, candidate).hasLocation();
    }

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
        List<String[]> stops = new ArrayList<>();
        for (RoomStore.Candidate c : room.courseCandidates()) stops.add(new String[]{c.time, c.name});
        render();
        CourseDoneSheet.show(this, room.name, room.date, stops);
    }

    private void editTime(RoomStore.Candidate c) {
        int h = 12, m = 0;
        if (c.time.matches("\\d{1,2}:\\d{2}")) { String[] p = c.time.split(":"); h = Integer.parseInt(p[0]); m = Integer.parseInt(p[1]); }
        com.example.androidproject.common.AppPickers.pickTime(this, c.name + " 방문 시간", h, m, (hh, mm) -> {
            String next = String.format(Locale.KOREA, "%02d:%02d", hh, mm);
            if (next.equals(c.time)) return;
            c.time = next;
            // 시간을 바꾸면 코스 순서도 시간순으로 맞춘다 (시간 없는 곳은 뒤로, 서로는 원래 순서)
            java.util.Collections.sort(room.course, (a, b) -> {
                RoomStore.Candidate x = room.candidate(a), y = room.candidate(b);
                String tx = x == null || x.time.isEmpty() ? "99:99" : x.time, ty = y == null || y.time.isEmpty() ? "99:99" : y.time;
                return tx.compareTo(ty);
            });
            courseEdited();
        });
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
        @Override public void onBindViewHolder(@NonNull H holder, int position) {
            CommentViews.bind(holder.itemView, room.messages.get(position), position > 0 ? room.messages.get(position - 1) : null);
        }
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
            boolean revote = room.inRevote(c);
            Set<String> shownVoters = RoomStore.shownVoters(room, c);
            boolean mine = shownVoters.contains("나");
            h.icon.setImageResource(Ui.categoryIcon(c.category));
            h.rank.setText(revote ? "재투표 · "+shownVoters.size()+"표" : rankLabel(c, ranked));
            h.name.setText(c.name);
            h.category.setText(c.category);
            // 시안 V7: 업종 · 추가한 사람 (위치가 없으면 표시)
            h.meta.setText(c.category+" · "+(c.addedBy.equals("나")?"내가 추가":c.addedBy+"님이 추가")+(hasLocation(c)?"":" · 위치 없음"));
            h.who.setText(mine?"내가 투표했어요":shownVoters.isEmpty()?"":shownVoters.size()+"명이 갈래요");
            List<String> voters = new ArrayList<>(shownVoters);
            Ui.fillStack(h.voters, voters, 20, 3);
            CandidateCardStyle.apply(RoomActivity.this,h.itemView,mine,true);
            h.check.setContentDescription(c.name + (mine ? " 투표 취소" : "에 투표"));
            h.check.setSelected(mine);
            h.check.setOnClickListener(v -> toggleVote(c));
            h.card.setContentDescription(c.name+", "+h.meta.getText()+", "+h.rank.getText()+(mine?", 내가 투표함":""));
            h.itemView.setOnClickListener(v -> openCandidate(c.id));
            h.itemView.setOnLongClickListener(v -> { removeCandidate(c); return true; });
        }

        @Override public int getItemCount() { return items.size(); }

        class H extends RecyclerView.ViewHolder {
            final com.google.android.material.card.MaterialCardView card;
            final ImageView icon, checkIcon;
            final TextView rank, name, meta, who, category;
            final LinearLayout voters;
            final View check;
            H(View v) {
                super(v);
                card = (com.google.android.material.card.MaterialCardView) v;
                icon = v.findViewById(R.id.cand_icon);
                rank = v.findViewById(R.id.cand_rank);
                category = v.findViewById(R.id.cand_category);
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
            h.thumb.setImageResource(Ui.categoryIcon(c.category));
            // 타임라인 세로선: 첫 줄은 위 조각, 마지막 줄은 아래 조각을 숨긴다
            h.lineTop.setVisibility(pos == 0 ? View.INVISIBLE : View.VISIBLE);
            h.lineBottom.setVisibility(pos == getItemCount() - 1 ? View.INVISIBLE : View.VISIBLE);
            h.name.setText(c.name);
            h.meta.setText(c.category + " · " + Ui.shortArea(c.address, c.area));
            h.time.setText(c.time.isEmpty() ? "시간" : c.time.replace(":", " : "));
            h.time.setContentDescription(c.name + " 방문 시간 " + (c.time.isEmpty() ? "정하기" : c.time));
            h.time.setOnClickListener(v -> editTime(c));
            h.itemView.setOnClickListener(v -> focusCourseCandidate(c));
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
            final View grip, lineTop, lineBottom;
            final ImageView thumb;
            H(View v) {
                super(v);
                no = v.findViewById(R.id.course_no);
                name = v.findViewById(R.id.course_name);
                meta = v.findViewById(R.id.course_meta);
                time = v.findViewById(R.id.course_time);
                grip = v.findViewById(R.id.course_grip);
                lineTop = v.findViewById(R.id.course_line_top);
                lineBottom = v.findViewById(R.id.course_line_bottom);
                thumb = v.findViewById(R.id.course_thumb);
            }
        }
    }
}
