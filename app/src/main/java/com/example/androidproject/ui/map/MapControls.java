package com.example.androidproject.ui.map;

import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.R;
import com.naver.maps.map.LocationTrackingMode;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.UiSettings;
import com.naver.maps.map.util.FusedLocationSource;
import com.naver.maps.map.widget.LocationButtonView;
import com.naver.maps.map.widget.ScaleBarView;
import com.naver.maps.map.widget.ZoomControlView;

/**
 * 지도 기본 컨트롤 대신 view_map_controls.xml의 축척·확대축소·현재 위치를 쓴다.
 * 기본 컨트롤은 콘텐츠 패딩을 따라 움직여서 위쪽 떠 있는 바와 겹쳤다.
 * 현재 위치 버튼을 처음 누를 때 위치 권한을 묻는다 (Activity가 onRequestPermissionsResult를 넘겨줘야 함).
 */
public final class MapControls {
    public static final int LOCATION_REQUEST = 4101;

    private final AppCompatActivity activity;
    private final View overlay;
    private final View header;
    private FusedLocationSource locationSource;
    private NaverMap map;

    /** @param header 위쪽에 떠 있는 바. 컨트롤은 이 바 바로 아래에 붙는다 */
    public MapControls(AppCompatActivity activity, View header) {
        this.activity = activity;
        this.overlay = activity.findViewById(R.id.map_controls);
        this.header = header;
        header.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> placeBelowHeader());
        overlay.post(this::placeBelowHeader);
    }

    public void attach(NaverMap map) {
        this.map = map;
        UiSettings ui = map.getUiSettings();
        ui.setZoomControlEnabled(false);
        ui.setScaleBarEnabled(false);
        ui.setLocationButtonEnabled(false);
        ui.setCompassEnabled(false);
        if (locationSource == null) locationSource = new FusedLocationSource(activity, LOCATION_REQUEST);
        map.setLocationSource(locationSource);
        ((ZoomControlView) overlay.findViewById(R.id.map_zoom)).setMap(map);
        ((ScaleBarView) overlay.findViewById(R.id.map_scale_bar)).setMap(map);
        ((LocationButtonView) overlay.findViewById(R.id.map_location)).setMap(map);
    }

    /** 권한 창 결과. 거절하면 위치 따라가기를 끈다. 이 요청이 아니면 false */
    public boolean onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (locationSource == null || !locationSource.onRequestPermissionsResult(requestCode, permissions, results)) return false;
        if (!locationSource.isActivated() && map != null) map.setLocationTrackingMode(LocationTrackingMode.None);
        return true;
    }

    private void placeBelowHeader() {
        float density = activity.getResources().getDisplayMetrics().density;
        int top = header.isShown() ? header.getBottom() + Math.round(8 * density) : Math.round(12 * density);
        if (overlay.getPaddingTop() != top)
            overlay.setPadding(overlay.getPaddingLeft(), top, overlay.getPaddingRight(), overlay.getPaddingBottom());
    }
}
