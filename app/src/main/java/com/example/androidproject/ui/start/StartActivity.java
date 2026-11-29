package com.example.androidproject.ui.start;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.common.SimpleTextWatcher;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.main.MainActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** 초기 화면 (이송은): 닉네임 입력·검사·로컬 저장, 최초 실행 구분. */
public class StartActivity extends AppCompatActivity {
    /** 메뉴의 '모아밥 사용법 보기': 안내만 보여 주고 닫는다 */
    public static final String EXTRA_INTRO_ONLY = "intro_only";
    private UserPrefs prefs;
    private TextInputLayout nicknameLayout;
    private TextInputEditText nicknameInput;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new UserPrefs(this);

        if (getIntent().getBooleanExtra(EXTRA_INTRO_ONLY, false)) {
            EdgeToEdge.enable(this);
            showIntro(this::finish, "확인");
            return;
        }
        // 닉네임이 이미 있으면 초기 화면을 보여주지 않고 바로 메인으로
        if (prefs.hasNickname()) {
            goMain();
            return;
        }

        EdgeToEdge.enable(this);
        if (savedInstanceState == null) showIntro(this::showNickname, "시작하기"); else showNickname();
    }

    /** 첫 실행 안내 (시안 V6Intro): 공유 → 모아밥으로 장소를 모으는 법만 보여 주고 닉네임 화면으로 */
    private int introPage = 1;
    private Runnable introDone;
    private String introLastLabel;

    private void showIntro(Runnable done, String lastLabel) {
        introDone = done; introLastLabel = lastLabel;
        showIntroLayout();
        findViewById(R.id.intro_next).setOnClickListener(v -> { if (introPage == 1) showIntroPage(2, true); else introDone.run(); });
        findViewById(R.id.intro_skip).setOnClickListener(v -> introDone.run());
        ((android.widget.TextView) findViewById(R.id.intro_body2)).setText(boldPart("초대 코드로 친구를 부르고, 보관함에 모은 곳 중에서 ", "같이 갈 곳을 투표", "로 정해요"));
        // 옆으로 밀어서 넘기기 (세로 스크롤은 그대로)
        android.view.GestureDetector swipe = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(android.view.MotionEvent a, @androidx.annotation.NonNull android.view.MotionEvent b, float vx, float vy) {
                if (Math.abs(vx) < 600 || Math.abs(vx) < Math.abs(vy)) return false;
                if (vx < 0 && introPage == 1) showIntroPage(2, true);
                else if (vx > 0 && introPage == 2) showIntroPage(1, true);
                return true;
            }
        });
        findViewById(R.id.intro_pages).setOnTouchListener((v, e) -> { swipe.onTouchEvent(e); return true; });
        showIntroPage(1, false);
    }

    private static CharSequence boldPart(String before, String bold, String after) {
        android.text.SpannableStringBuilder t = new android.text.SpannableStringBuilder(before);
        int from = t.length(); t.append(bold);
        t.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, t.length(), 0);
        t.setSpan(new android.text.style.ForegroundColorSpan(0xFF192238), from, t.length(), 0);
        return t.append(after);
    }

    /** 1쪽 공유로 모으기 ↔ 2쪽 약속방. 넘길 때 옆으로 살짝 미끄러진다 */
    private void showIntroPage(int page, boolean animate) {
        View from = findViewById(introPage == 1 ? R.id.intro_page1 : R.id.intro_page2);
        View to = findViewById(page == 1 ? R.id.intro_page1 : R.id.intro_page2);
        boolean forward = page > introPage;
        introPage = page;
        from.setVisibility(View.GONE); to.setVisibility(View.VISIBLE);
        if (animate && from != to) {
            float d = 40 * getResources().getDisplayMetrics().density;
            to.setAlpha(0f); to.setTranslationX(forward ? d : -d);
            to.animate().alpha(1f).translationX(0f).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        findViewById(R.id.intro_dot1).getLayoutParams().width = Math.round((page == 1 ? 18 : 6) * getResources().getDisplayMetrics().density);
        findViewById(R.id.intro_dot2).getLayoutParams().width = Math.round((page == 2 ? 18 : 6) * getResources().getDisplayMetrics().density);
        findViewById(R.id.intro_dot1).setBackgroundResource(page == 1 ? R.drawable.bg_dot_on : R.drawable.bg_check_off);
        findViewById(R.id.intro_dot2).setBackgroundResource(page == 2 ? R.drawable.bg_dot_on : R.drawable.bg_check_off);
        findViewById(R.id.intro_dots).requestLayout();
        findViewById(R.id.intro_dots).setContentDescription("2쪽 중 " + page + "쪽");
        ((android.widget.TextView) findViewById(R.id.intro_next)).setText(page == 1 ? "다음" : introLastLabel);
        findViewById(R.id.intro_skip).setVisibility(page == 1 ? View.VISIBLE : View.INVISIBLE);
    }

    private void showIntroLayout() {
        setContentView(R.layout.activity_intro);
        InsetsHelper.applySystemBars(findViewById(R.id.intro_root));
        android.text.SpannableStringBuilder body = new android.text.SpannableStringBuilder("인스타·네이버지도에서 ");
        int from = body.length();
        body.append("공유 → 모아밥");
        body.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, body.length(), 0);
        body.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.gray_900)), from, body.length(), 0);
        body.append("을 누르면 장소를 찾아 보관함에 넣어 줘요");
        ((android.widget.TextView) findViewById(R.id.intro_body)).setText(body);
    }

    private void showNickname() {
        setContentView(R.layout.activity_start);
        InsetsHelper.applySystemBars(findViewById(R.id.start_root));

        nicknameLayout = findViewById(R.id.nickname_layout);
        nicknameInput = findViewById(R.id.nickname_input);
        MaterialButton start = findViewById(R.id.start_button);

        start.setOnClickListener(v -> submit());
        nicknameInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { submit(); return true; }
            return false;
        });
        nicknameInput.addTextChangedListener(new SimpleTextWatcher(() -> nicknameLayout.setError(null)));
    }

    private void submit() {
        String nickname = UserPrefs.normalize(nicknameInput.getText());
        if (nickname == null) {
            nicknameLayout.setError(getString(R.string.nickname_error_empty));
            return;
        }
        prefs.setNickname(nickname);
        goMain();
    }

    /** 뒤로가기로 초기 화면이 다시 나오지 않도록 작업 스택을 비우고 메인을 연다. */
    private void goMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        openDebugScreen();
        finish();
    }

    /**
     * 디버그 빌드에서만: 화면 검수용으로 특정 화면을 바로 연다.
     * adb shell am start -n com.example.androidproject/.ui.start.StartActivity --es debug_screen room --ei tab 1
     * 값: room, candidate, archive. 릴리스 빌드에서는 무시된다.
     */
    private void openDebugScreen() {
        boolean debuggable = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        String screen = debuggable ? getIntent().getStringExtra("debug_screen") : null;
        if (screen == null) return;
        if (screen.equals("room")) {
            startActivity(new Intent(this, com.example.androidproject.ui.room.RoomActivity.class)
                    .putExtra(com.example.androidproject.ui.room.RoomActivity.EXTRA_TAB, getIntent().getIntExtra("tab", 0)));
        } else if (screen.equals("candidate")) {
            startActivity(new Intent(this, com.example.androidproject.ui.room.CandidateActivity.class));
        } else if (screen.equals("archive")) {
            startActivity(new Intent(this, com.example.androidproject.ui.archive.ArchiveActivity.class));
        }
    }
}
