package com.example.androidproject.ui.room;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.google.android.material.card.MaterialCardView;

/**
 * 후보 카드 모양 (v5). 1위(공동 1위·재투표 포함)는 흰 바탕 + 파란 테두리, 나머지는 연회색.
 * '나도 갈래요'는 내가 투표했으면 파랑 채움, 아니면 회색.
 */
final class CandidateCardStyle {
    private CandidateCardStyle() {}

    static void apply(Activity activity,View item,boolean voted,boolean enabled) {
        MaterialCardView card=(MaterialCardView)item;
        TextView rank=item.findViewById(R.id.cand_rank);
        String r=rank.getText()==null?"":rank.getText().toString();
        boolean top=r.startsWith("1위")||r.startsWith("공동 1위")||r.startsWith("재투표");
        card.setCardBackgroundColor(activity.getColor(top?R.color.white:R.color.card_soft));
        card.setStrokeColor(activity.getColor(R.color.blue_600));
        card.setStrokeWidth(top?Ui.dp(activity,1.5f):0);
        card.setCardElevation(0);
        card.setSelected(voted);
        rank.setTextColor(activity.getColor(top?R.color.blue_600:R.color.text_faint));
        View vote=item.findViewById(R.id.cand_check);
        vote.setBackgroundTintList(null);
        vote.setBackgroundResource(voted?R.drawable.bg_vote_on:R.drawable.bg_vote_off);
        vote.setSelected(voted);vote.setEnabled(enabled);vote.setAlpha(enabled?1f:0.45f);
        TextView label=item.findViewById(R.id.cand_vote_label);
        label.setText(voted?"갈래요":"나도 갈래요");
        label.setTextColor(activity.getColor(voted?R.color.white:R.color.gray_900));
        ((ImageView)item.findViewById(R.id.cand_check_icon)).setImageTintList(
                ColorStateList.valueOf(activity.getColor(voted?R.color.white:R.color.text_faint)));
    }
}
