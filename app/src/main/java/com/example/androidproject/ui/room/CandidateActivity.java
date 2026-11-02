package com.example.androidproject.ui.room;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.google.android.material.snackbar.Snackbar;


/**
 * ⚠ 제안 프로토타입 · 후보 장소 상세와 의견 (나준상 담당 범위).
 * 실제로 동작: 나도 갈래요(내 투표), 의견 보내기, 일정에 넣기. 시뮬레이션: 원본 열기, 다른 참여자 의견.
 */
public class CandidateActivity extends AppCompatActivity {
    public static final String EXTRA_CANDIDATE = "candidate_id";

    private RoomStore.Room room;
    private RoomStore.Candidate cand;
    private TextView votes, voteText, courseBtn, saveBtn;
    private ImageView voteCheck;
    private View voteBtn;
    private LinearLayout comments;
    private EditText input;
    private NestedScrollView scroll;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        room = RoomStore.get().room(getIntent().getStringExtra(RoomActivity.EXTRA_ROOM));
        if (room == null) room = RoomStore.get().first();
        cand = room == null ? null : room.candidate(getIntent().getStringExtra(EXTRA_CANDIDATE));
        if (cand == null && room != null && !room.candidates.isEmpty()) cand = room.ranked().get(0);
        if (cand == null) { finish(); return; }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_candidate);
        InsetsHelper.applySystemBars(findViewById(R.id.cand_root));

        ((TextView) findViewById(R.id.detail_meta)).setText(cand.category + " · " + (cand.addedBy.equals("나") ? "내가 추가했어요" : cand.addedBy + "님이 추가했어요"));
        ((TextView) findViewById(R.id.detail_name)).setText(cand.name);
        ((TextView) findViewById(R.id.detail_area)).setText(cand.area + " [주소]");
        ((TextView) findViewById(R.id.detail_source_text)).setText(cand.source + "에서 가져왔어요");
        findViewById(R.id.detail_source).setOnClickListener(v -> snack("원본 열기는 서버 연결 뒤 지원해요 (예시 데이터)"));

        votes = findViewById(R.id.detail_votes);
        voteBtn = findViewById(R.id.detail_vote);
        voteCheck = findViewById(R.id.detail_vote_check);
        voteText = findViewById(R.id.detail_vote_text);
        voteBtn.setOnClickListener(v -> {
            if (!RoomStore.get().toggleVote(room, cand)) { snack("재투표 중에는 동점인 후보만 고를 수 있어요"); return; }
            renderVote();
        });

        comments = findViewById(R.id.detail_comments);
        scroll = findViewById(R.id.cand_scroll);
        input = findViewById(R.id.detail_input);
        findViewById(R.id.detail_send).setOnClickListener(v -> send());
        input.setOnEditorActionListener((v, id, e) -> { if (id == EditorInfo.IME_ACTION_SEND) { send(); return true; } return false; });

        courseBtn = findViewById(R.id.detail_course);
        courseBtn.setOnClickListener(v -> {
            if (room.course.contains(cand.id)) { snack("이미 코스에 있어요"); return; }
            room.course.add(cand.id);
            boolean unconfirmed = RoomStore.get().unconfirm(room);
            renderCourseBtn();
            snack(unconfirmed ? "코스 마지막에 넣고 확정을 풀었어요. 약속방에서 다시 확정해 주세요" : "코스 마지막에 넣었어요!");
        });
        findViewById(R.id.cand_back).setOnClickListener(v -> finish());
        View delete = findViewById(R.id.cand_delete);
        delete.setVisibility(RoomStore.canRemove(room, cand) ? View.VISIBLE : View.GONE);
        delete.setOnClickListener(v -> RoomActivity.confirmRemove(this, room, cand, unconfirmed -> {
            // 약속방으로 돌아가서 결과를 알려 준다
            android.widget.Toast.makeText(this, unconfirmed ? "후보를 삭제하고 확정을 풀었어요" : "후보에서 삭제했어요",
                    android.widget.Toast.LENGTH_SHORT).show();
            finish();
        }, this::snack));

        saveBtn = findViewById(R.id.detail_save);
        saveBtn.setOnClickListener(v -> saveToArchive());

        renderVote();
        renderComments();
        renderCourseBtn();
        renderSaveBtn();
    }

    @Override protected void onResume() { super.onResume(); if (saveBtn != null) renderSaveBtn(); }

    // ---------- 내 보관함에 저장 ----------
    /** 이미 내 보관함에 있는 장소면 그 장소 (보관함에서 올린 후보거나, 이름·주소가 같은 장소) */
    private Place savedPlace() {
        try {
            PlaceRepository repo = new PlaceRepository(this);
            Place p = repo.find(cand.placeId.isEmpty() ? RoomStore.savedPlaceId(cand) : cand.placeId);
            if (p != null) return p;
            // 같은 이름·같은 주소(둘 다 비었으면 이름만)인 장소도 이미 있는 것으로 본다
            for (Place q : repo.getMyPlaces())
                if (q.displayName().equals(cand.name) && q.address.equals(cand.address)) return q;
            return null;
        } catch (Exception e) { return null; }
    }

    private void renderSaveBtn() {
        boolean saved = savedPlace() != null;
        saveBtn.setText(saved ? "내 보관함에 있어요" : "내 보관함에 저장");
        saveBtn.setTextColor(getColor(saved ? R.color.gray_500 : R.color.blue_600));
    }

    private void saveToArchive() {
        Place existing = savedPlace();
        if (existing != null) { openPlace(existing.id, "이미 내 보관함에 있어요"); return; }
        Place place = RoomStore.toPlace(cand, room);
        try { new PlaceRepository(this).save(place); }
        catch (Exception e) { snack("보관함에 저장하지 못했어요. 저장 공간을 확인해 주세요"); return; }
        renderSaveBtn();
        openPlace(place.id, "내 보관함에 '가고 싶은 곳'으로 저장했어요");
    }

    private void openPlace(String placeId, String message) {
        Snackbar.make(findViewById(R.id.cand_root), message, Snackbar.LENGTH_LONG)
                .setAction("보기", v -> startActivity(new android.content.Intent(this,
                        com.example.androidproject.ui.place.PlaceDetailActivity.class).putExtra("place_id", placeId)))
                .show();
    }

    private void renderVote() {
        java.util.Set<String> shown = RoomStore.shownVoters(room, cand);
        boolean mine = shown.contains("나");
        votes.setText(room.inRevote(cand) ? "재투표 중 · " + shown.size() + "명이 다시 골랐어요" : shown.size() + "명이 가고 싶어해요");
        voteCheck.setBackgroundResource(mine ? R.drawable.bg_check_on : R.drawable.bg_check_off);
        voteText.setTextColor(getColor(mine ? R.color.blue_600 : R.color.gray_500));
        voteBtn.setSelected(mine);
        voteBtn.setContentDescription(mine ? "나도 갈래요, 선택됨" : "나도 갈래요");
    }

    private void renderCourseBtn() {
        boolean in = room.course.contains(cand.id);
        courseBtn.setText(in ? "코스에 들어 있어요" : "일정에 넣기");
        courseBtn.setTextColor(getColor(in ? R.color.gray_500 : R.color.blue_600));
    }

    private void renderComments() {
        comments.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);
        for (RoomStore.Comment c : cand.comments) {
            boolean mine = c.localAuthor;
            View row = inf.inflate(mine ? R.layout.item_bubble_mine : R.layout.item_bubble_other, comments, false);
            CommentViews.bind(row, c);
            comments.addView(row);
        }
        if (cand.comments.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("아직 의견이 없어요. 첫 의견을 남겨 주세요");
            none.setTextColor(getColor(R.color.gray_500));
            none.setTextSize(13);
            comments.addView(none);
        }
    }

    private void send() {
        if (!RoomStore.get().addComment(cand, input.getText().toString(), new UserPrefs(this).getNickname())) return;
        input.setText("");
        renderComments();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void snack(String m) { Snackbar.make(findViewById(R.id.cand_root), m, Snackbar.LENGTH_SHORT).show(); }
}
