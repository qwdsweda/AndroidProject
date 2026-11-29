package com.example.androidproject.ui.main;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.androidproject.R;
import com.example.androidproject.common.SimpleTextWatcher;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.RoomStore;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

/**
 * 코드로 참여 바텀시트 (시안): 다섯 칸에 한 글자씩, 다 차면 방 미리보기, 아래 '참여하기'.
 * 실제 입력은 칸 위에 투명하게 겹친 EditText 하나(join_room_code)가 받아서
 * 붙여넣기·지우기·키보드 이동이 자연스럽고, 테스트도 그대로 쓸 수 있다.
 */
final class JoinSheet {
    interface Preview { String[] find(String code); }
    /** @return 오류 문구, 성공(시트 닫기)이면 null */
    interface Submit { String join(String code); }

    static void show(Activity a, Preview preview, Submit submit) {
        BottomSheetDialog sheet = new BottomSheetDialog(a);
        View root = LayoutInflater.from(a).inflate(R.layout.sheet_join, null);
        sheet.setContentView(root);
        LinearLayout boxes = root.findViewById(R.id.join_boxes);
        EditText input = root.findViewById(R.id.join_room_code);
        TextView error = root.findViewById(R.id.join_error);
        View card = root.findViewById(R.id.join_preview);
        TextView name = root.findViewById(R.id.join_preview_name), meta = root.findViewById(R.id.join_preview_meta);
        MaterialButton go = root.findViewById(android.R.id.button1);

        int n = RoomStore.INVITE_CODE_LENGTH;
        TextView[] cells = new TextView[n];
        for (int i = 0; i < n; i++) {
            TextView c = new TextView(a);
            c.setGravity(Gravity.CENTER);
            c.setTextSize(26);
            c.setTypeface(c.getTypeface(), Typeface.BOLD);
            c.setTextColor(a.getColor(R.color.blue_600));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) lp.setMarginStart(Ui.dp(a, 8));
            boxes.addView(c, lp);
            cells[i] = c;
        }
        input.setFilters(new InputFilter[]{new InputFilter.AllCaps(), new InputFilter.LengthFilter(n),
                (src, s, e, d, ds, de) -> { // 영문·숫자만
                    StringBuilder b = new StringBuilder();
                    for (int k = s; k < e; k++) { char ch = src.charAt(k); if (Character.isLetterOrDigit(ch) && ch < 128) b.append(ch); }
                    return b.length() == e - s ? null : b.toString();
                }});

        Runnable render = () -> {
            String t = input.getText().toString();
            for (int i = 0; i < n; i++) {
                cells[i].setText(i < t.length() ? String.valueOf(t.charAt(i)) : "");
                cells[i].setBackgroundResource(i == Math.min(t.length(), n - 1) && input.hasFocus() ? R.drawable.bg_code_box_on : R.drawable.bg_code_box);
            }
            error.setVisibility(View.GONE);
            boolean full = t.length() == n;
            go.setEnabled(full);
            if (full && RoomStore.isValidCode(t)) {
                String[] p = preview.find(t);
                name.setText(p != null ? p[0] : "코드 " + t + " 약속방");
                meta.setText(p != null ? p[1] : "참여하면 약속 이름과 친구들을 볼 수 있어요");
                card.setVisibility(View.VISIBLE);
            } else {
                card.setVisibility(View.GONE);
                if (full) { error.setText("영문과 숫자를 섞은 5자리 코드예요"); error.setVisibility(View.VISIBLE); }
            }
        };
        input.addTextChangedListener(new SimpleTextWatcher(render));
        input.setOnFocusChangeListener((v, f) -> render.run());
        // 커서는 늘 맨 끝: 칸을 눌러도 다음 빈칸부터 이어서 친다
        input.setOnClickListener(v -> input.setSelection(input.length()));

        Runnable join = () -> {
            String c = input.getText().toString().trim();
            if (!RoomStore.isValidCode(c)) { error.setText("영문과 숫자를 섞은 5자리 코드예요"); error.setVisibility(View.VISIBLE); return; }
            String msg = submit.join(c);
            if (msg == null) { sheet.dismiss(); return; }
            error.setText(msg); error.setVisibility(View.VISIBLE);
        };
        go.setOnClickListener(v -> join.run());
        input.setOnEditorActionListener((v, action, e) -> { if (action == EditorInfo.IME_ACTION_DONE && go.isEnabled()) { join.run(); return true; } return false; });

        if (sheet.getWindow() != null) sheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sheet.setOnShowListener(d -> {
            sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
            sheet.getBehavior().setSkipCollapsed(true);
            input.requestFocus();
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if (im != null) input.postDelayed(() -> im.showSoftInput(input, 0), 150);
        });
        render.run();
        sheet.show();
    }

    private JoinSheet() {}
}
