package com.example.androidproject.common;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.LinearLayout;

import com.example.androidproject.R;

/** 검색 결과 자리 스켈레톤: 결과 줄과 같은 크기의 연회색 카드에 막대 두 줄, 위에서부터 차례로 깜빡임 */
public final class Skeleton {
    private Skeleton() {}

    /** container 를 비우고 스켈레톤 줄 count 개를 넣는다 */
    public static void show(LinearLayout container, int count) {
        container.removeAllViews();
        for (int i = 0; i < count; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(container.getContext(), 8);
            container.addView(row(container.getContext(), i), lp);
        }
        container.setContentDescription("장소를 찾는 중이에요");
    }

    public static View row(Context c, int index) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card_soft_14);
        int p = Ui.dp(c, 16), pv = Ui.dp(c, 14);
        row.setPadding(p, pv, p, pv);
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(bar(c, index == 1 ? 0.42f : 0.55f, 14), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = Ui.dp(c, 8);
        row.addView(bar(c, index == 2 ? 0.62f : 0.78f, 11), ml);
        ObjectAnimator pulse = ObjectAnimator.ofFloat(row, "alpha", 1f, 0.45f);
        pulse.setDuration(700);
        pulse.setStartDelay(index * 120L);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { pulse.start(); }
            @Override public void onViewDetachedFromWindow(View v) { pulse.cancel(); }
        });
        return row;
    }

    private static View bar(Context c, float widthRatio, int heightDp) {
        LinearLayout holder = new LinearLayout(c);
        View b = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setColor(c.getColor(R.color.gray_100));
        d.setCornerRadius(Ui.dp(c, 6));
        b.setBackground(d);
        holder.addView(b, new LinearLayout.LayoutParams(0, Ui.dp(c, heightDp), widthRatio));
        holder.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f - widthRatio));
        return holder;
    }
}
