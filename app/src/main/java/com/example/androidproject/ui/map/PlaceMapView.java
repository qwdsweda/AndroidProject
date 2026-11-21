package com.example.androidproject.ui.map;

import java.util.List;

/**
 * Shared marker/itinerary contract implemented by SavedPlacesMap using the Naver SDK.
 * RouteMapView remains available only as a legacy simulation.
 *  - showPins: 마커 다시 그리기 (strong=false 는 회색 마커), route=true 면 순서대로 선 잇기
 *  - selectedId: 크게 보여 줄 마커, 화면에 다 보이도록 카메라 맞추기
 *  - 마커를 누르면 OnPinClick 으로 id 전달
 */
public interface PlaceMapView {
    interface OnPinClick { void onPin(MapPin pin); }

    void showPins(List<MapPin> pins, boolean route, String selectedId);

    void setOnPinClick(OnPinClick listener);
}
