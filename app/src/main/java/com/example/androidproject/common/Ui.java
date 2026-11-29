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

    /**
     * 홈 '다가오는 약속' 한 줄 (item_room.xml): 왼쪽 큰 날짜("6" / "12월 토")와 오른쪽 얇은 D-day.
     * millis가 0 이하이면 날짜를 '미정'으로 둔다. confirmed는 예전 카드 호환용으로 남겨 둔다.
     */
    public static void bindDateBadge(android.view.View card, long millis, boolean confirmed) {
        android.view.View badge = card.findViewById(R.id.room_date_badge);
        if (badge == null) return;
        TextView month = card.findViewById(R.id.room_month), day = card.findViewById(R.id.room_day);
        TextView dday = card.findViewById(R.id.room_dday);
        if (millis <= 0) {
            day.setText("-"); month.setText("미정");
            if (dday != null) dday.setText("");
            return;
        }
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(millis);
        day.setText(String.valueOf(c.get(java.util.Calendar.DAY_OF_MONTH)));
        month.setText((c.get(java.util.Calendar.MONTH) + 1) + "월 "
                + new java.text.SimpleDateFormat("E", java.util.Locale.KOREA).format(c.getTime()));
        if (dday != null) { dday.setText(ddayText(millis)); highlightDday(card, false); }
    }

    /** 오늘 기준 D-day 글자: 미래 D-3, 오늘 D-day, 지난 날 D+2 */
    public static String ddayText(long millis) {
        long days = daysFromToday(millis);
        return days > 0 ? "D-" + days : days == 0 ? "D-day" : "D+" + (-days);
    }

    /** 오늘 0시 기준 며칠 뒤인지 (지난 날은 음수) */
    public static long daysFromToday(long millis) {
        java.util.Calendar today = java.util.Calendar.getInstance();
        today.set(java.util.Calendar.HOUR_OF_DAY, 0); today.set(java.util.Calendar.MINUTE, 0);
        today.set(java.util.Calendar.SECOND, 0); today.set(java.util.Calendar.MILLISECOND, 0);
        java.util.Calendar day = java.util.Calendar.getInstance();
        day.setTimeInMillis(millis);
        day.set(java.util.Calendar.HOUR_OF_DAY, 0); day.set(java.util.Calendar.MINUTE, 0);
        day.set(java.util.Calendar.SECOND, 0); day.set(java.util.Calendar.MILLISECOND, 0);
        return Math.round((day.getTimeInMillis() - today.getTimeInMillis()) / 86400000.0);
    }

    /** 가장 가까운 약속의 D-day만 파랑, 나머지는 옅은 회색 */
    public static void highlightDday(android.view.View card, boolean on) {
        TextView dday = card.findViewById(R.id.room_dday);
        if (dday == null) return;
        dday.setTextColor(ContextCompat.getColor(card.getContext(), on ? R.color.blue_600 : R.color.text_faint));
    }

    /** 같이 가는 사람: 3명까지 이름, 넘으면 "외 N명". "나"는 내 닉네임으로 바꾼다 */
    public static String people(List<String> names, String me) { return people(names, me, 3); }

    /**
     * 동네 이름만 짧게: 주소에 '성수동1가'·'연남동' 같은 동이 있으면 그것,
     * 도로명 주소뿐이면 '마포구 양화로'처럼 구 + 길 이름, 그것도 없으면 지역 마지막 낱말.
     */
    public static String shortArea(String address, String area) {
        String a = address == null ? "" : address.trim();
        String[] t = a.split("\\s+");
        for (String s : t) if (s.matches("[가-힣0-9.]+(동|가|읍|면|리)[0-9]*")) return s;
        String gu = "";
        for (String s : t) {
            if (s.matches("[가-힣]+(구|군)")) gu = s;
            if (s.matches("[가-힣0-9.]+(로|길)") && !gu.isEmpty()) return gu + " " + s;
        }
        if (!gu.isEmpty()) return gu;
        if (area != null && !area.trim().isEmpty()) { String[] r = area.trim().split("\\s+"); return r[r.length - 1]; }
        return "";
    }

    /** 이름을 max 명까지 띄어쓰기로 잇고, 넘으면 "외 N명" */
    public static String people(List<String> names, String me, int max) {
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (String n : names) {
            if (shown == max) break;
            String name = "나".equals(n) && me != null && !me.isEmpty() ? me : n;
            if (shown > 0) out.append(' ');
            out.append(name);
            shown++;
        }
        if (names.size() > max) out.append(" 외 ").append(names.size() - max).append("명");
        return out.toString();
    }

    /** 업종별 파스텔 배경·아이콘 색 (보관함 카드) */
    public static int categoryBg(String category) {
        String c = category == null ? "" : category;
        if (c.contains("카페")) return R.color.cat_cafe_bg;
        if (c.contains("식당") || c.contains("음식")) return R.color.cat_food_bg;
        if (c.contains("전시") || c.contains("문화")) return R.color.cat_culture_bg;
        if (c.contains("야외") || c.contains("관광")) return R.color.cat_out_bg;
        if (c.contains("쇼핑")) return R.color.cat_shop_bg;
        return R.color.cat_etc_bg;
    }
    public static int categoryFg(String category) {
        String c = category == null ? "" : category;
        if (c.contains("카페")) return R.color.cat_cafe_fg;
        if (c.contains("식당") || c.contains("음식")) return R.color.cat_food_fg;
        if (c.contains("전시") || c.contains("문화")) return R.color.cat_culture_fg;
        if (c.contains("야외") || c.contains("관광")) return R.color.cat_out_fg;
        if (c.contains("쇼핑")) return R.color.cat_shop_fg;
        return R.color.cat_etc_fg;
    }
}
