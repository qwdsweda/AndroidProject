package com.example.androidproject.ui.map;

/**
 * 지도에 찍을 핀 하나. 지도 SDK와 상관없는 공통 모양이라, 가짜 지도(RouteMapView)와
 * 나중에 붙일 실제 지도가 같은 데이터를 받는다.
 * 위도·경도가 있으면 그 위치를 쓰고, 없으면 fallbackX/Y(0~1, 화면 비율)를 쓴다.
 */
public final class MapPin {
    public final String id;
    public final double latitude, longitude;
    public final float fallbackX, fallbackY;
    /** false 면 회색 핀 (표 없음 / 다녀온 곳) */
    public final boolean strong;
    /** 화면이 원래 객체를 다시 찾을 때 쓰는 꼬리표 (후보 등) */
    public final Object tag;

    public MapPin(String id, double latitude, double longitude, float fallbackX, float fallbackY, boolean strong, Object tag) {
        this.id = id; this.latitude = latitude; this.longitude = longitude;
        this.fallbackX = fallbackX; this.fallbackY = fallbackY; this.strong = strong; this.tag = tag;
    }

    public boolean hasLocation() { return !Double.isNaN(latitude) && !Double.isNaN(longitude); }
}
