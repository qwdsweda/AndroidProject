package com.example.androidproject.ui.map;

/**
 * Shared map point. Real maps only use valid geographic coordinates.
 * fallbackX/Y remain available for legacy preview projections.
 */
public final class MapPin {
    public final String id;
    public final double latitude, longitude;
    public final float fallbackX, fallbackY;
    /** false 면 회색 핀 (표 없음 / 다녀온 곳) */
    public final boolean strong;
    /** 화면이 원래 객체를 다시 찾을 때 쓰는 꼬리표 (후보 등) */
    public final Object tag;
    public final String caption;

    public MapPin(String id, double latitude, double longitude, float fallbackX, float fallbackY, boolean strong, Object tag) {
        this(id, latitude, longitude, fallbackX, fallbackY, strong, tag, "");
    }

    public MapPin(String id, double latitude, double longitude, boolean strong, String caption, Object tag) {
        this(id, latitude, longitude, Float.NaN, Float.NaN, strong, tag, caption);
    }

    private MapPin(String id, double latitude, double longitude, float fallbackX, float fallbackY, boolean strong, Object tag, String caption) {
        this.id = id; this.latitude = latitude; this.longitude = longitude;
        this.fallbackX = fallbackX; this.fallbackY = fallbackY; this.strong = strong; this.tag = tag;
        this.caption = caption;
    }

    public boolean hasLocation() {
        return !Double.isNaN(latitude) && !Double.isInfinite(latitude) && Math.abs(latitude) <= 90
                && !Double.isNaN(longitude) && !Double.isInfinite(longitude) && Math.abs(longitude) <= 180;
    }
}
