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
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.RoomStore;
import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;

/**
 * ⚠ 제안 프로토타입 · 후보 장소 상세와 의견 (나준상 담당 범위).
 * 실제로 동작: 나도 갈래요(내 투표), 의견 보내기, 일정에 넣기. 시뮬레이션: 원본 열기, 다른 참여자 의견.
 */
public class CandidateActivity extends AppCompatActivity {
    public static final String EXTRA_CANDIDATE = "candidate_id";

    private RoomStore.Room room;
    private RoomStore.Candidate cand;
    private TextView votes, voteText, courseBtn;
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
        voteBtn.setOnClickListener(v -> { RoomStore.get().toggleVote(room, cand); renderVote(); });

        comments = findViewById(R.id.detail_comments);
        scroll = findViewById(R.id.cand_scroll);
        input = findViewById(R.id.detail_input);
        findViewById(R.id.detail_send).setOnClickListener(v -> send());
        input.setOnEditorActionListener((v, id, e) -> { if (id == EditorInfo.IME_ACTION_SEND) { send(); return true; } return false; });

        courseBtn = findViewById(R.id.detail_course);
        courseBtn.setOnClickListener(v -> {
            if (room.course.contains(cand.id)) { snack("이미 코스에 있어요"); return; }
            room.course.add(cand.id);
            renderCourseBtn();
            snack("코스 마지막에 넣었어요!");
        });
        findViewById(R.id.cand_back).setOnClickListener(v -> finish());

        renderVote();
        renderComments();
        renderCourseBtn();
    }

    private void renderVote() {
        boolean mine = cand.voters.contains("나");
        votes.setText(cand.voters.size() + "명이 가고 싶어해요");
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
            boolean mine = c.author.equals("나");
            View row = inf.inflate(mine ? R.layout.item_bubble_mine : R.layout.item_bubble_other, comments, false);
            ((TextView) row.findViewById(R.id.bubble_text)).setText(c.text);
            ((TextView) row.findViewById(R.id.bubble_time)).setText(c.time);
            if (!mine) {
                ((TextView) row.findViewById(R.id.bubble_name)).setText(c.author);
                Ui.fillStack(row.findViewById(R.id.bubble_avatar), Collections.singletonList(c.author), 28, 1);
            }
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
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        RoomStore.get().addComment(cand, text);
        input.setText("");
        renderComments();
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void snack(String m) { Snackbar.make(findViewById(R.id.cand_root), m, Snackbar.LENGTH_SHORT).show(); }
}
