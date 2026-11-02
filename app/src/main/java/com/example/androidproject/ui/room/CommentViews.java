package com.example.androidproject.ui.room;

import android.view.View;
import android.widget.TextView;

import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.RoomStore;

import java.util.Collections;

/** 방 의견과 후보 댓글은 데이터를 분리하고, 말풍선 표시만 공유한다. */
final class CommentViews {
    static void bind(View row, RoomStore.Comment comment) {
        ((TextView) row.findViewById(R.id.bubble_text)).setText(comment.text);
        ((TextView) row.findViewById(R.id.bubble_name)).setText(comment.author);
        ((TextView) row.findViewById(R.id.bubble_time)).setText(comment.time);
        if (!comment.localAuthor) {
            Ui.fillStack(row.findViewById(R.id.bubble_avatar), Collections.singletonList(comment.author), 28, 1);
        }
    }
}
