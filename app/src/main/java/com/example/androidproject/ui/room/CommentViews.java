package com.example.androidproject.ui.room;

import android.view.View;
import android.widget.TextView;

import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.RoomStore;

import java.util.Collections;

/** 방 의견과 후보 댓글은 데이터를 분리하고, 말풍선 표시만 공유한다. */
final class CommentViews {
    static void bind(View row, RoomStore.Comment comment) { bind(row, comment, null); }

    /**
     * 시안 V7RoomChat: 같은 사람이 이어 쓰면 프로필·이름을 숨기고 간격을 좁힌다.
     * @param previous 바로 위 의견 (없으면 null)
     */
    static void bind(View row, RoomStore.Comment comment, RoomStore.Comment previous) {
        ((TextView) row.findViewById(R.id.bubble_text)).setText(comment.text);
        TextView name = row.findViewById(R.id.bubble_name);
        name.setText(comment.author);
        ((TextView) row.findViewById(R.id.bubble_time)).setText(comment.time);
        boolean continued = previous != null && previous.localAuthor == comment.localAuthor
                && previous.author.equals(comment.author);
        row.setPadding(row.getPaddingLeft(), Ui.dp(row.getContext(), continued ? 4 : 12), row.getPaddingRight(), row.getPaddingBottom());
        row.setContentDescription((comment.localAuthor ? "나" : comment.author) + ", " + comment.text + ", " + comment.time);
        if (comment.localAuthor) return;
        name.setVisibility(continued ? View.GONE : View.VISIBLE);
        android.widget.LinearLayout avatar = row.findViewById(R.id.bubble_avatar);
        if (continued) avatar.removeAllViews();
        else Ui.fillStack(avatar, Collections.singletonList(comment.author), 32, 1);
    }
}
