package com.example.androidproject.common;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 서버를 기다리는 동안 띄우는 모아밥 로딩 (밥그릇 + 핀 애니메이션 + 짧은 문구) */
public final class MoaLoading {
    private Dialog dialog;

    public void show(Activity a, String text) {
        if (dialog != null || a.isFinishing()) return;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackgroundResource(com.example.androidproject.R.drawable.bg_card_soft_14);
        box.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        int p = Ui.dp(a, 24);
        box.setPadding(p, p, p, Ui.dp(a, 20));
        box.addView(new MoaLoaderView(a), new LinearLayout.LayoutParams(Ui.dp(a, 120), Ui.dp(a, 120)));
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(a.getColor(com.example.androidproject.R.color.gray_700));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(a, 8);
        box.addView(t, lp);
        dialog = new Dialog(a);
        dialog.setContentView(box);
        dialog.setCanceledOnTouchOutside(false);
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.show();
    }

    public void hide() {
        if (dialog == null) return;
        try { dialog.dismiss(); } catch (Exception ignored) { }
        dialog = null;
    }
}
