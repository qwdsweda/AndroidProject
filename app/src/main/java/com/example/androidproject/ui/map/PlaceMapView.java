package com.example.androidproject.ui.map;

import java.util.List;

/**
 * 화면(보관함·약속방)이 지도에 요구하는 것. 지금은 가짜 지도 RouteMapView가 구현한다.
 *
 * TODO(지도 SDK): 네이버/카카오/구글 지도 중 하나를 고르면, 그 지도 뷰를 감싼 클래스가
 * 이 인터페이스를 구현하게 하고 레이아웃의 RouteMapView만 바꾼다. 화면 코드는 그대로 둔다.
 *  - showPins: 마커 다시 그리기 (strong=false 는 회색 마커), route=true 면 순서대로 선 잇기
 *  - selectedId: 크게 보여 줄 마커, 화면에 다 보이도록 카메라 맞추기
 *  - 마커를 누르면 OnPinClick 으로 id 전달
 */
public interface PlaceMapView {
    interface OnPinClick { void onPin(MapPin pin); }

    void showPins(List<MapPin> pins, boolean route, String selectedId);

    void setOnPinClick(OnPinClick listener);
}
