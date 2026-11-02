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
import com.example.androidproject.ui.map.MapPin;
import com.example.androidproject.ui.map.MapProjection;
import com.example.androidproject.ui.map.PlaceMapView;

import java.util.ArrayList;
import java.util.List;

/**
 * ⚠ 시뮬레이션 지도. 지도 SDK 대신 흰 카드 위에 가짜 길·강을 그리고 DESIGN.md 4.12 핀(파란 물방울 + 흰 숫자)을 찍는다.
 * route=true 이면 순서대로 파란 경로선(4dp)을 잇는다. 약속방 후보(show)와 개인 보관함 장소(showPins)가 같이 쓴다.
 * 모든 핀에 위도·경도가 있으면 그 상대 위치로, 아니면 예시 위치(fallback)로 찍는다.
 * 실제 지도로 바꿀 때는 {@link PlaceMapView}를 구현한 지도 뷰로 교체한다.
 */
public class RouteMapView extends View implements PlaceMapView {
    public interface OnCandidateClick { void onPin(RoomStore.Candidate c); }

    private final Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint river = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pinSoft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Path clip = new Path();
    private final List<MapPin> pins = new ArrayList<>();
    private float[][] pos = new float[0][2];
    private boolean route;
    private String selectedId;
    private OnCandidateClick candidateListener;
    private OnPinClick pinListener;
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
        List<MapPin> out = new ArrayList<>();
        for (RoomStore.Candidate c : items)
            out.add(new MapPin(c.id, c.latitude, c.longitude, c.mapX, c.mapY, route || !c.voters.isEmpty(), c));
        showPins(out, route, selectedId);
    }

    @Override public void showPins(List<MapPin> items, boolean route, String selectedId) {
        pins.clear();
        pins.addAll(items);
        pos = MapProjection.fit(pins);
        this.route = route;
        this.selectedId = selectedId;
        invalidate();
    }

    public void setOnCandidateClick(OnCandidateClick l) { candidateListener = l; }
    @Override public void setOnPinClick(OnPinClick l) { pinListener = l; }

    private float px(int i) { return getPaddingLeft() + 16 * d + pos[i][0] * (getWidth() - 32 * d); }
    private float py(int i) { return 24 * d + pos[i][1] * (getHeight() - 40 * d); }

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
                if (i == 0) p.moveTo(px(i), py(i)); else p.lineTo(px(i), py(i));
            }
            canvas.drawPath(p, line);
        }
        // 선택한 핀은 맨 위에 보이도록 마지막에 그린다
        int selected = -1;
        for (int i = 0; i < pins.size(); i++) {
            MapPin p = pins.get(i);
            if (p.id.equals(selectedId)) { selected = i; continue; }
            drawPin(canvas, px(i), py(i), String.valueOf(i + 1), 1f, p.strong ? pin : pinSoft);
        }
        if (selected >= 0) {
            MapPin p = pins.get(selected);
            drawPin(canvas, px(selected), py(selected), String.valueOf(selected + 1), 1.25f, p.strong ? pin : pinSoft);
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
        if (e.getAction() == MotionEvent.ACTION_UP && (candidateListener != null || pinListener != null)) {
            int best = -1;
            float bestDist = 28 * d;
            for (int i = 0; i < pins.size(); i++) {
                float dx = e.getX() - px(i), dy = e.getY() - (py(i) - 17 * d);
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist < bestDist) { bestDist = dist; best = i; }
            }
            if (best >= 0) {
                MapPin p = pins.get(best);
                if (pinListener != null) pinListener.onPin(p);
                if (candidateListener != null && p.tag instanceof RoomStore.Candidate) candidateListener.onPin((RoomStore.Candidate) p.tag);
                performClick();
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { return super.performClick(); }
}
