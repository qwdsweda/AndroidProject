package com.example.androidproject.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.androidproject.R;
import com.google.android.material.button.MaterialButton;

import java.util.List;

/** DESIGN.md 패턴을 코드에서 쓸 때 쓰는 작은 도우미 (아바타 스택, 업종 아이콘, 버튼 종류). */
public final class Ui {
    private Ui() {}

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    /** 4.3 아바타: 사람마다 고정 색. 면적이 작도록 옅은 배경 + 진한 글자 */
    public static TextView avatar(Context c, String name, int sizeDp) {
        TextView v = new TextView(c);
        String label = name.equals("나") ? "나" : name.substring(0, 1);
        v.setText(label);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(sizeDp <= 22 ? 9 : 11);
        v.setTypeface(v.getTypeface(), Typeface.BOLD);
        v.setBackgroundResource(R.drawable.bg_avatar);
        int[] pal = palette(name);
        v.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(c, pal[0])));
        v.setTextColor(ContextCompat.getColor(c, pal[1]));
        int s = dp(c, sizeDp);
        v.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        v.setImportantForAccessibility(TextView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    private static int[] palette(String name) {
        switch (Math.abs(name.hashCode()) % 4) {
            case 0: return new int[]{R.color.avatar_orange_bg, R.color.avatar_orange_fg};
            case 1: return new int[]{R.color.avatar_green_bg, R.color.avatar_green_fg};
            case 2: return new int[]{R.color.blue_100, R.color.blue_600};
            default: return new int[]{R.color.gray_50, R.color.gray_700};
        }
    }

    /** 겹친 아바타 스택 (오른쪽이 위) */
    public static void fillStack(LinearLayout parent, List<String> names, int sizeDp, int max) {
        Context c = parent.getContext();
        parent.removeAllViews();
        int n = Math.min(names.size(), max);
        for (int i = 0; i < n; i++) {
            TextView a = avatar(c, names.get(i), sizeDp);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) a.getLayoutParams();
            if (i > 0) lp.leftMargin = -dp(c, sizeDp <= 22 ? 6 : 8);
            a.setElevation(i);
            parent.addView(a, lp);
        }
        parent.setContentDescription(names.size() + "명");
    }

    public static int categoryIcon(String category) {
        String c = category == null ? "" : category;
        if (c.contains("카페")) return R.drawable.ic_cafe;
        if (c.contains("식당") || c.contains("음식")) return R.drawable.ic_food;
        if (c.contains("전시") || c.contains("문화")) return R.drawable.ic_art;
        if (c.contains("야외") || c.contains("관광")) return R.drawable.ic_park;
        return R.drawable.ic_place;
    }

    /** 4.1 Secondary 버튼 모양으로 바꾸기 */
    public static void secondary(MaterialButton b) {
        b.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(b.getContext(), R.color.gray_50)));
        b.setTextColor(ContextCompat.getColor(b.getContext(), R.color.gray_700));
    }

    /** 4.1 Primary 버튼 모양 */
    public static void primary(MaterialButton b) {
        b.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(b.getContext(), R.color.blue_600)));
        b.setTextColor(ContextCompat.getColor(b.getContext(), R.color.white));
    }
}
