package com.example.androidproject.ui.map;

import android.view.View;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.Place;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.geometry.LatLngBounds;
import com.naver.maps.map.CameraUpdate;
import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.NaverMapSdk;
import com.naver.maps.map.overlay.Marker;
import com.naver.maps.map.overlay.PolylineOverlay;
import com.naver.maps.map.util.MarkerIcons;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Real maps for saved places, room candidates and ordered itineraries. */
public final class SavedPlacesMap implements PlaceMapView {
    public interface OnPlaceClick { void onClick(Place place); }

    // The SDK has one authentication listener; both maps in an activity share it.
    private static final Set<SavedPlacesMap> ACTIVE = new LinkedHashSet<>();
    private static final NaverMapSdk.OnAuthFailedListener AUTH_LISTENER = error ->
            new Handler(Looper.getMainLooper()).post(() -> {
                for (SavedPlacesMap controller : new ArrayList<>(ACTIVE)) {
                    if (controller.closed) continue;
                    controller.authError = "지도를 불러오지 못했어요. 지도 인증 설정과 사용 한도를 확인해 주세요.";
                    controller.updateStatus();
                }
            });

    private final AppCompatActivity activity;
    private final View container;
    private final TextView status;
    private final boolean preserveInitialCamera;
    private final OnPlaceClick onPlaceClick;
    private final Map<String, Marker> markers = new LinkedHashMap<>();
    private final List<MapPin> pins = new ArrayList<>();
    private final List<PolylineOverlay> lines = new ArrayList<>();
    private final View.OnLayoutChangeListener layoutListener;
    private OnPinClick onPinClick;
    private NaverMap map;
    private String selectedId, pendingFocusId, locations = "", message = "", authError;
    private boolean hasData, fitPending, resumed, closed, route, numbered;
    private int overlayTop, overlayBottom;
    private MapControls controls;

    public SavedPlacesMap(AppCompatActivity activity, int containerId, TextView status,
                          boolean preserveInitialCamera, OnPlaceClick onPlaceClick) {
        this.activity = activity;
        this.container = activity.findViewById(containerId);
        this.status = status;
        this.preserveInitialCamera = preserveInitialCamera;
        this.onPlaceClick = onPlaceClick;
        layoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> fitCamera();
        container.addOnLayoutChangeListener(layoutListener);
        if (BuildConfig.NAVER_MAP_KEY_ID.trim().isEmpty()) {
            authError = "지도 연결 설정이 필요해요. 설정 후 앱을 다시 실행해 주세요.";
            updateStatus();
            return;
        }
        MapFragment fragment = (MapFragment) activity.getSupportFragmentManager().findFragmentById(containerId);
        if (fragment == null) {
            fragment = MapFragment.newInstance();
            activity.getSupportFragmentManager().beginTransaction().add(containerId, fragment).commitNow();
        }
        fragment.getMapAsync(naverMap -> {
            if (closed || activity.isDestroyed()) return;
            map = naverMap;
            if (controls != null) controls.attach(map);
            map.setContentPadding(0, overlayTop, 0, overlayBottom);
            drawMarkers();
        });
    }

    /** 축척·확대축소·현재 위치를 화면 레이아웃의 컨트롤로 바꾼다 (지도 준비 전후 언제 불러도 됨) */
    public void useControls(MapControls controls) {
        this.controls = controls;
        if (map != null) controls.attach(map);
    }

    public void setOverlayInsets(int top, int bottom) {
        if (closed || overlayTop == top && overlayBottom == bottom) return;
        overlayTop = top; overlayBottom = bottom;
        if (map != null) {
            map.setContentPadding(0, top, 0, bottom);
            fitCamera();
        }
    }

    /** Refresh positions when data changes; selecting a pin leaves the user's camera alone. */
    public void showPlaces(List<Place> shown, String selectedId, String message) {
        List<MapPin> points = new ArrayList<>();
        for (Place place : shown) {
            points.add(new MapPin(place.id, place.latitude == null ? Double.NaN : place.latitude,
                    place.longitude == null ? Double.NaN : place.longitude,
                    place.wantToGo, place.displayName(), place));
        }
        display(points, false, false, selectedId, message);
    }

    @Override public void setOnPinClick(OnPinClick listener) { onPinClick = listener; }

    @Override public void showPins(List<MapPin> shown, boolean route, String selectedId) {
        int located = 0;
        for (MapPin pin : shown) if (pin.hasLocation()) located++;
        String hint = shown.isEmpty() ? (route ? "일정에 장소를 추가하면 지도에 표시돼요." : "후보 장소를 추가하면 지도에 표시돼요.")
                : located == 0 ? "위치가 등록된 장소가 없어요. 목록에서 장소를 확인해 주세요."
                : route ? "숫자는 방문 순서 · 선은 장소 간 직선 연결"
                : "마커를 누르면 후보가 선택돼요. 파란 핀은 표를 받은 장소예요.";
        if (located < shown.size() && located > 0) hint += "\n위치 미등록 " + (shown.size() - located) + "곳은 목록에서 확인해 주세요.";
        display(shown, route, true, selectedId, hint);
    }

    private void display(List<MapPin> shown, boolean route, boolean numbered, String selectedId, String message) {
        List<String> locations = new ArrayList<>();
        pins.clear();
        pins.addAll(shown);
        for (MapPin pin : shown) if (pin.hasLocation())
            locations.add(pin.id + ':' + pin.latitude + ',' + pin.longitude);
        // Votes and itinerary reordering must not reset a manually moved camera.
        Collections.sort(locations);
        String nextLocations = locations.toString();
        if ((!hasData && !preserveInitialCamera) || (hasData && !this.locations.equals(nextLocations)))
            fitPending = true;
        this.locations = nextLocations;
        hasData = true;
        this.route = route;
        this.numbered = numbered;
        this.selectedId = selectedId;
        this.message = message;
        updateStatus();
        drawMarkers();
    }

    private void drawMarkers() {
        if (map == null || closed) return;
        clearMarkers();
        for (int i = 0; i < pins.size(); i++) {
            MapPin pin = pins.get(i);
            if (!pin.hasLocation()) continue;
            Marker marker = new Marker(new LatLng(pin.latitude, pin.longitude));
            marker.setIcon(MarkerIcons.BLACK);
            marker.setIconTintColor(activity.getColor(route || pin.strong ? R.color.blue_600 : R.color.gray_500));
            marker.setCaptionText((numbered ? (i + 1) + ". " : "") + pin.caption);
            marker.setTag(pin);
            marker.setOnClickListener(overlay -> {
                if (closed) return false;
                select(pin.id);
                if (onPinClick != null) onPinClick.onPin(pin);
                else if (onPlaceClick != null && pin.tag instanceof Place) onPlaceClick.onClick((Place)pin.tag);
                return true;
            });
            marker.setMap(map);
            markers.put(pin.id, marker);
        }
        drawRoute();
        select(selectedId);
        container.post(this::fitCamera);
    }

    private void drawRoute() {
        for (PolylineOverlay line : lines) line.setMap(null);
        lines.clear();
        if (!route) return;
        List<LatLng> segment = new ArrayList<>();
        for (MapPin pin : pins) {
            if (pin.hasLocation()) segment.add(new LatLng(pin.latitude, pin.longitude));
            else { addSegment(segment); segment = new ArrayList<>(); }
        }
        addSegment(segment);
    }

    private void addSegment(List<LatLng> points) {
        if (points.size() < 2) return;
        PolylineOverlay line = new PolylineOverlay(points);
        line.setColor(activity.getColor(R.color.blue_600));
        line.setWidth(Ui.dp(activity, 4));
        line.setMap(map);
        lines.add(line);
    }

    public void select(String selectedId) {
        this.selectedId = selectedId;
        for (Map.Entry<String, Marker> entry : markers.entrySet()) {
            boolean selected = entry.getKey().equals(selectedId);
            entry.getValue().setWidth(Ui.dp(activity, selected ? 32 : 26));
            entry.getValue().setHeight(Ui.dp(activity, selected ? 44 : 36));
            entry.getValue().setZIndex(selected ? 10 : 0);
        }
    }

    /** A card explicitly requests a close view; retain it if the SDK/layout is not ready yet. */
    public boolean focusOnPin(String id) {
        if (closed) return false;
        for (MapPin pin : pins) if (pin.id.equals(id) && pin.hasLocation()) {
            select(id);
            pendingFocusId = id;
            fitPending = false;
            fitCamera();
            return true;
        }
        return false;
    }

    private void fitCamera() {
        if (closed || map == null || !container.isShown()
                || container.getWidth() == 0 || container.getHeight() == 0) return;
        if (pendingFocusId != null) {
            String id = pendingFocusId;
            pendingFocusId = null;
            for (MapPin pin : pins) if (pin.id.equals(id) && pin.hasLocation()) {
                fitPending = false;
                map.moveCamera(CameraUpdate.scrollAndZoomTo(new LatLng(pin.latitude, pin.longitude), 16));
                return;
            }
        }
        if (!fitPending) return;
        fitPending = false;
        List<LatLng> located = new ArrayList<>();
        for (MapPin pin : pins) if (pin.hasLocation()) located.add(new LatLng(pin.latitude, pin.longitude));
        if (located.isEmpty()) {
            map.moveCamera(CameraUpdate.scrollAndZoomTo(new LatLng(37.5665, 126.9780), 12));
            return;
        }
        LatLng first = located.get(0);
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        boolean samePosition = true;
        for (LatLng location : located) {
            bounds.include(location);
            if (!first.equals(location)) samePosition = false;
        }
        map.moveCamera(samePosition ? CameraUpdate.scrollAndZoomTo(first, 16)
                : CameraUpdate.fitBounds(bounds.build(), Ui.dp(activity, 48)));
    }

    private void updateStatus() {
        status.setText(authError == null ? message : message + (message.isEmpty() ? "" : "\n") + authError);
    }

    public void onResume() {
        if (closed) return;
        resumed = true;
        if (!BuildConfig.NAVER_MAP_KEY_ID.trim().isEmpty()) {
            ACTIVE.add(this);
            NaverMapSdk.getInstance(activity).setOnAuthFailedListener(AUTH_LISTENER);
        }
    }

    public void onPause() {
        if (resumed && ACTIVE.remove(this))
            NaverMapSdk.getInstance(activity).setOnAuthFailedListener(ACTIVE.isEmpty() ? null : AUTH_LISTENER);
        resumed = false;
    }

    private void clearMarkers() {
        for (Marker marker : markers.values()) { marker.setOnClickListener(null); marker.setMap(null); }
        markers.clear();
    }

    public void close() {
        onPause();
        closed = true;
        container.removeOnLayoutChangeListener(layoutListener);
        clearMarkers();
        for (PolylineOverlay line : lines) line.setMap(null);
        lines.clear();
        map = null;
    }
}
