package com.example.androidproject.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

/**
 * 모아밥 로딩 애니메이션: 장소 핀 세 개가 밥그릇에 하나씩 떨어진다 (시안 V6Loader).
 * 그림은 200×200 좌표로 그리고 뷰 크기에 맞춰 줄인다. 글자는 없음 → 어느 화면에서든 그대로 쓴다.
 * 기기 설정에서 애니메이션을 끄면 핀이 다 모인 정지 화면만 그린다.
 */
public class MoaLoaderView extends View {
    private static final long CYCLE = 2400;
    private static final long[] DELAY = {0, 220, 440};
    /** 핀 위치 (머리 중심 x, y, 반지름) — 가운데 핀이 조금 크다 */
    private static final float[][] PINS = {{72, 77, 11}, {100, 71, 12}, {128, 77, 11}};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path rice = new Path(), bowl = new Path(), pin = new Path();
    private final RectF rim = new RectF(26, 98, 174, 110);
    private final int pinMain = Color.parseColor("#002BDE"), pinSoft = Color.parseColor("#7A90FF");
    private final int bowlColor = Color.parseColor("#C3D0FF"), rimColor = Color.parseColor("#A9BBFF");
    private final int riceColor = Color.parseColor("#EAF0FF"), shadowColor = Color.parseColor("#E4E7EF");
    private long start;

    public MoaLoaderView(Context c) { this(c, null); }
    public MoaLoaderView(Context c, AttributeSet a) {
        super(c, a);
        rice.moveTo(44, 104); rice.cubicTo(52, 76, 148, 76, 156, 104); rice.close();
        bowl.moveTo(32, 104); bowl.lineTo(168, 104);
        bowl.cubicTo(168, 146, 138, 170, 100, 170); bowl.cubicTo(62, 170, 32, 146, 32, 104); bowl.close();
        line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeWidth(6); line.setColor(shadowColor);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (getContentDescription() == null) setContentDescription("불러오는 중");
    }

    private boolean motionOn() {
        return Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); start = SystemClock.uptimeMillis(); }

    @Override protected void onMeasure(int w, int h) {
        int size = (int) (120 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(resolveSize(size, w), resolveSize(size, h));
    }

    @Override protected void onDraw(Canvas canvas) {
        boolean moving = motionOn() && isShown();
        long t = SystemClock.uptimeMillis() - start;
        float scale = Math.min(getWidth(), getHeight()) / 200f;
        canvas.save();
        canvas.translate((getWidth() - 200 * scale) / 2f, (getHeight() - 200 * scale) / 2f);
        canvas.scale(scale, scale);

        // 첫 핀이 닿을 때 그릇이 살짝 출렁인다 (바닥 가운데 기준)
        float p = moving ? (t % CYCLE) / (float) CYCLE : 0.5f;
        float sx = 1, sy = 1;
        if (p > .26f && p < .30f) { float k = (p - .26f) / .04f; sx = 1 + .04f * k; sy = 1 - .06f * k; }
        else if (p >= .30f && p < .36f) { float k = (p - .30f) / .06f; sx = 1.04f - .06f * k; sy = .94f + .09f * k; }
        else if (p >= .36f && p < .42f) { float k = (p - .36f) / .06f; sx = .98f + .02f * k; sy = 1.03f - .03f * k; }
        canvas.save();
        canvas.scale(sx, sy, 100, 176);

        fill.setColor(riceColor); canvas.drawPath(rice, fill);
        for (int i = 0; i < PINS.length; i++) drawPin(canvas, i, moving ? t - DELAY[i] : -1);
        fill.setColor(bowlColor); canvas.drawPath(bowl, fill);
        fill.setColor(rimColor); canvas.drawRoundRect(rim, 6, 6, fill);
        canvas.drawLine(70, 176, 130, 176, line);
        canvas.restore();
        canvas.restore();
        if (moving) postInvalidateOnAnimation();
    }

    /** elapsed < 0: 정지 화면(핀이 그릇에 꽂힌 상태) */
    private void drawPin(Canvas canvas, int i, long elapsed) {
        float y = 0, alpha = 1;
        if (elapsed >= 0) {
            float p = (elapsed % CYCLE) / (float) CYCLE;
            if (p < .28f) { float k = p / .28f; k = 1 - (1 - k) * (1 - k) * (1 - k); y = -110 * (1 - k); alpha = Math.min(1, p / .12f); }
            else if (p < .34f) y = -10 * ((p - .28f) / .06f);
            else if (p < .40f) y = -10 * (1 - (p - .34f) / .06f);
            else if (p >= .82f) alpha = Math.max(0, 1 - (p - .82f) / .12f);
        } else if (motionOn() && isShown()) alpha = 0; // 앞 핀이 떨어지기 전 첫 바퀴
        if (alpha <= 0) return;
        float cx = PINS[i][0], cy = PINS[i][1] + y, r = PINS[i][2];
        pin.reset();
        pin.addCircle(cx, cy, r, Path.Direction.CW);
        pin.moveTo(cx - r * .87f, cy + r * .5f); pin.lineTo(cx + r * .87f, cy + r * .5f); pin.lineTo(cx, cy + r * 1.73f); pin.close();
        fill.setColor(i == 1 ? pinMain : pinSoft); fill.setAlpha((int) (alpha * 255));
        canvas.drawPath(pin, fill);
        fill.setColor(Color.WHITE); fill.setAlpha((int) (alpha * 255));
        canvas.drawCircle(cx, cy, r * .36f, fill);
        fill.setAlpha(255);
    }
}
