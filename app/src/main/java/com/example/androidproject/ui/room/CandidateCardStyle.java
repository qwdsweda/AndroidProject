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
 * 후보 한 줄 모양 (시안 V7). 순위 글자("1위 · 3표" 등)를 읽어서
 * 1위·공동 1위·재투표만 이름 옆 파란 배지로 보이고, 표 수는 오른쪽 '갈래요 N' 버튼에 넣는다.
 * 업종 아이콘은 업종 색 네모. 내가 골랐으면 버튼이 연파랑+테두리.
 */
final class CandidateCardStyle {
    private CandidateCardStyle() {}

    static void apply(Activity activity,View item,boolean voted,boolean enabled) {
        MaterialCardView card=(MaterialCardView)item;
        card.setCardBackgroundColor(activity.getColor(R.color.white));card.setStrokeWidth(0);card.setCardElevation(0);
        card.setSelected(voted);
        TextView rank=item.findViewById(R.id.cand_rank);
        String r=rank.getText()==null?"":rank.getText().toString();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+)표").matcher(r);
        String votes=m.find()?m.group(1):"0";
        String badge=r.startsWith("재투표")?"재투표":r.startsWith("공동 1위")?"공동 1위":r.startsWith("1위")?"1위":"";
        rank.setVisibility(badge.isEmpty()?View.GONE:View.VISIBLE);
        rank.setText(badge);
        rank.setContentDescription(r);
        // 업종 색 아이콘
        String category=((TextView)item.findViewById(R.id.cand_category)).getText().toString();
        item.findViewById(R.id.cand_icon_box).setBackgroundTintList(ColorStateList.valueOf(activity.getColor(Ui.categoryBg(category))));
        ImageView icon=item.findViewById(R.id.cand_icon);
        icon.setImageResource(Ui.categoryIcon(category));
        icon.setImageTintList(ColorStateList.valueOf(activity.getColor(Ui.categoryFg(category))));
        // 갈래요 N
        View vote=item.findViewById(R.id.cand_check);
        vote.setBackgroundTintList(null);
        vote.setBackgroundResource(voted?R.drawable.bg_pill_on:R.drawable.bg_pill_gray);
        vote.setSelected(voted);vote.setEnabled(enabled);vote.setAlpha(enabled?1f:0.45f);
        TextView label=item.findViewById(R.id.cand_vote_label);
        label.setText("갈래요 "+votes);
        label.setTextColor(activity.getColor(voted?R.color.blue_600:R.color.gray_700));
    }
}
