package com.example.androidproject.ui.map;

import java.util.List;

/**
 * 가짜 지도용 좌표 변환: 위도·경도를 0~1 화면 비율로 바꾼다.
 * 모든 핀에 좌표가 있을 때만 쓰고, 하나라도 없으면 fallbackX/Y 를 그대로 쓴다 (두 기준을 섞지 않는다).
 * 실제 지도 SDK를 붙이면 SDK가 직접 위치를 계산하므로 필요 없다.
 */
public final class MapProjection {
    private MapProjection() { }

    /** 핀들이 화면 안에 다 들어오도록 [0.08, 0.92] × [0.10, 0.76] 범위로 맞춘다 */
    public static float[][] fit(List<MapPin> pins) {
        float[][] out = new float[pins.size()][2];
        boolean all = !pins.isEmpty();
        for (MapPin p : pins) if (!p.hasLocation()) { all = false; break; }
        if (!all) {
            for (int i = 0; i < pins.size(); i++) { out[i][0] = pins.get(i).fallbackX; out[i][1] = pins.get(i).fallbackY; }
            return out;
        }
        double minLat = 90, maxLat = -90, minLng = 180, maxLng = -180;
        for (MapPin p : pins) {
            minLat = Math.min(minLat, p.latitude); maxLat = Math.max(maxLat, p.latitude);
            minLng = Math.min(minLng, p.longitude); maxLng = Math.max(maxLng, p.longitude);
        }
        // 한 곳뿐이거나 거의 같은 자리면 가운데에 둔다
        double spanLat = Math.max(maxLat - minLat, 1e-6), spanLng = Math.max(maxLng - minLng, 1e-6);
        // 가로·세로 비율을 같게 해서 거리감이 일그러지지 않게 (위도 1도 ≈ 경도 1/cos(lat)도)
        double cos = Math.cos(Math.toRadians((minLat + maxLat) / 2));
        double span = Math.max(spanLat, spanLng * cos);
        double cLat = (minLat + maxLat) / 2, cLng = (minLng + maxLng) / 2;
        for (int i = 0; i < pins.size(); i++) {
            MapPin p = pins.get(i);
            double nx = 0.5 + (p.longitude - cLng) * cos / span;   // 0~1
            double ny = 0.5 - (p.latitude - cLat) / span;          // 북쪽이 위
            out[i][0] = (float) (0.08 + nx * 0.84);
            out[i][1] = (float) (0.10 + ny * 0.66);
        }
        return out;
    }
}
