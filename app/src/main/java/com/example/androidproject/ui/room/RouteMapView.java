package com.example.androidproject.ui.room;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.androidproject.R;
import com.example.androidproject.data.RoomStore;

import java.util.ArrayList;
import java.util.List;

/**
 * ⚠ 시뮬레이션 지도. 지도 SDK 대신 흰 카드 위에 가짜 길·강을 그리고, 상대 위치(0~1)에
 * DESIGN.md 4.12 핀(파란 물방울 + 흰 숫자)을 찍는다. route=true 이면 순서대로 파란 경로선(4dp)을 잇는다.
 * 약속방 후보(show)와 개인 보관함 장소(showPins)가 같이 쓴다.
 */
public class RouteMapView extends View {
    public interface OnPinClick { void onPin(RoomStore.Candidate c); }
    public interface OnPinIdClick { void onPin(String id); }

    /** 지도에 찍을 점 하나. strong=false 면 회색 핀 */
    public static final class Pin {
        public final String id;
        public final float x, y;
        public final boolean strong;
        final RoomStore.Candidate candidate;
        public Pin(String id, float x, float y, boolean strong) { this(id, x, y, strong, null); }
        Pin(String id, float x, float y, boolean strong, RoomStore.Candidate candidate) {
            this.id = id; this.x = x; this.y = y; this.strong = strong; this.candidate = candidate;
        }
    }

    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint river = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pinSoft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Path clip = new Path();
    private final List<Pin> pins = new ArrayList<>();
    private boolean route;
    private String selectedId;
    private OnPinClick listener;
    private OnPinIdClick idListener;
    private final float d;

    public RouteMapView(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        card.setColor(ContextCompat.getColor(c, R.color.white));
        road.setColor(ContextCompat.getColor(c, R.color.gray_50));
        road.setStrokeWidth(9 * d);
        road.setStrokeCap(Paint.Cap.ROUND);
        river.setColor(ContextCompat.getColor(c, R.color.blue_50));
        pin.setColor(ContextCompat.getColor(c, R.color.blue_600));
        pinSoft.setColor(ContextCompat.getColor(c, R.color.gray_300));
        label.setColor(ContextCompat.getColor(c, R.color.white));
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(11 * d);
        label.setFakeBoldText(true);
        try { label.setTypeface(ResourcesCompat.getFont(c, R.font.pretendard)); } catch (Exception ignored) { }
        line.setColor(ContextCompat.getColor(c, R.color.blue_600));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(4 * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setClickable(true);
    }

    /** 약속방 후보: 표가 있거나 코스면 파란 핀 */
    public void show(List<RoomStore.Candidate> items, boolean route, String selectedId) {
        List<Pin> out = new ArrayList<>();
        for (RoomStore.Candidate c : items) out.add(new Pin(c.id, c.mapX, c.mapY, route || !c.voters.isEmpty(), c));
        showPins(out, route, selectedId);
    }

    public void showPins(List<Pin> items, boolean route, String selectedId) {
        pins.clear();
        pins.addAll(items);
        this.route = route;
        this.selectedId = selectedId;
        invalidate();
    }

    public void setOnPinClick(OnPinClick l) { listener = l; }
    public void setOnPinIdClick(OnPinIdClick l) { idListener = l; }

    private float px(Pin p) { return getPaddingLeft() + 16 * d + p.x * (getWidth() - 32 * d); }
    private float py(Pin p) { return 24 * d + p.y * (getHeight() - 40 * d); }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), r = 16 * d;
        bounds.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(bounds, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawRect(bounds, card);
        // 가짜 강과 길
        Path water = new Path();
        water.moveTo(0, h * 0.80f); water.lineTo(w, h * 0.66f); water.lineTo(w, h * 0.80f); water.lineTo(0, h * 0.95f); water.close();
        canvas.drawPath(water, river);
        canvas.drawLine(-10, h * 0.28f, w + 10, h * 0.22f, road);
        canvas.drawLine(-10, h * 0.58f, w + 10, h * 0.64f, road);
        canvas.drawLine(w * 0.30f, -10, w * 0.34f, h + 10, road);
        canvas.drawLine(w * 0.68f, -10, w * 0.64f, h + 10, road);

        if (route && pins.size() > 1) {
            Path p = new Path();
            for (int i = 0; i < pins.size(); i++) {
                float x = px(pins.get(i)), y = py(pins.get(i));
                if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
            }
            canvas.drawPath(p, line);
        }
        // 선택한 핀은 맨 위에 보이도록 마지막에 그린다
        int selected = -1;
        for (int i = 0; i < pins.size(); i++) {
            Pin p = pins.get(i);
            if (p.id.equals(selectedId)) { selected = i; continue; }
            drawPin(canvas, px(p), py(p), String.valueOf(i + 1), 1f, p.strong ? pin : pinSoft);
        }
        if (selected >= 0) {
            Pin p = pins.get(selected);
            drawPin(canvas, px(p), py(p), String.valueOf(selected + 1), 1.25f, p.strong ? pin : pinSoft);
        }
        canvas.restore();
    }

    /** 물방울 핀: 꼭짓점이 (x,y)에 오도록 */
    private void drawPin(Canvas canvas, float x, float y, String n, float scale, Paint paint) {
        float rad = 12 * d * scale;
        float cy = y - rad * 1.45f;
        Path drop = new Path();
        drop.addCircle(x, cy, rad, Path.Direction.CW);
        drop.moveTo(x - rad * 0.7f, cy + rad * 0.7f);
        drop.lineTo(x, y);
        drop.lineTo(x + rad * 0.7f, cy + rad * 0.7f);
        drop.close();
        canvas.drawPath(drop, paint);
        canvas.drawText(n, x, cy + label.getTextSize() * 0.36f, label);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && (listener != null || idListener != null)) {
            Pin best = null;
            float bestDist = 28 * d;
            for (Pin p : pins) {
                float dx = e.getX() - px(p), dy = e.getY() - (py(p) - 17 * d);
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist < bestDist) { bestDist = dist; best = p; }
            }
            if (best != null) {
                if (idListener != null) idListener.onPin(best.id);
                if (listener != null && best.candidate != null) listener.onPin(best.candidate);
                performClick();
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { return super.performClick(); }
}
