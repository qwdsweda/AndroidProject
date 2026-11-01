package com.example.androidproject.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 닉네임 로컬 저장. 앱을 종료해도 유지된다.
 * TODO(API): 정식 UID·토큰 발급은 후속 단계. 그때 UID도 여기(또는 별도 저장소)에 둔다.
 */
public final class UserPrefs {
    private static final String FILE = "user_prefs";
    private static final String KEY_NICKNAME = "nickname";
    public static final int NICKNAME_MAX = 20;

    private final SharedPreferences prefs;

    public UserPrefs(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public String getNickname() { return prefs.getString(KEY_NICKNAME, ""); }

    public boolean hasNickname() { return !getNickname().isEmpty(); }

    /** 0 ask, 1 auto-save, 2 do not save; applied only to future visit processing. */
    public int getVisitMode() { return Math.max(0, Math.min(2, prefs.getInt("visit_mode", 0))); }
    public void setVisitMode(int mode) {
        if (mode < 0 || mode > 2) throw new IllegalArgumentException("잘못된 보관 설정이에요.");
        if (!prefs.edit().putInt("visit_mode", mode).commit())
            throw new IllegalStateException("설정을 저장하지 못했어요. 다시 시도해 주세요.");
    }

    public void setNickname(String nickname) {
        prefs.edit().putString(KEY_NICKNAME, nickname).apply();
    }

    /** 앞뒤 공백 제거. 공백뿐이면 null (진행 막기용). 같은 닉네임 차단은 하지 않는다. */
    public static String normalize(CharSequence raw) {
        if (raw == null) return null;
        String value = raw.toString().trim();
        return value.isEmpty() ? null : value;
    }
}
