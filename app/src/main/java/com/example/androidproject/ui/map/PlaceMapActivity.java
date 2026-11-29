package com.example.androidproject.ui.map;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.common.NaverMapLink;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.PlaceSearchClient;
import com.example.androidproject.data.PlaceSearchResult;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.CameraUpdate;
import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.NaverMapSdk;
import com.naver.maps.map.overlay.Marker;
import org.json.JSONObject;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class PlaceMapActivity extends AppCompatActivity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private int requestVersion;
    private EditText query;
    private TextView mapStatus;
    private LinearLayout panel;
    private NaverMap map;
    private MapControls mapControls;
    private final Marker selectionMarker=new Marker();
    private PlaceSearchResult selected;
    private LatLng tapped;
    private NaverMapSdk.OnAuthFailedListener authListener;
    private NestedScrollView sheet;
    private BottomSheetBehavior<NestedScrollView> sheetBehavior;
    private int overlayTop = -1, overlayBottom = -1;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this); setContentView(R.layout.activity_place_map);
        InsetsHelper.applySystemBars(findViewById(R.id.place_map_root));
        ((MaterialToolbar)findViewById(R.id.place_map_toolbar)).setNavigationOnClickListener(v->finish());
        panel=findViewById(R.id.place_map_panel); query=findViewById(R.id.place_map_query);
        mapStatus=findViewById(R.id.place_map_auth);
        sheet=findViewById(R.id.place_map_sheet);
        sheetBehavior=BottomSheetBehavior.from(sheet);
        sheetBehavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override public void onStateChanged(View view, int state) {
                ((TextView)findViewById(R.id.place_map_sheet_toggle)).setText(state==BottomSheetBehavior.STATE_COLLAPSED?"펼치기":"접기");
                updateMapViewport();
            }
            @Override public void onSlide(View view, float offset) { updateMapViewport(); }
        });
        findViewById(R.id.place_map_sheet_toggle).setOnClickListener(v->sheetBehavior.setState(
                sheetBehavior.getState()==BottomSheetBehavior.STATE_COLLAPSED
                        ?BottomSheetBehavior.STATE_HALF_EXPANDED:BottomSheetBehavior.STATE_COLLAPSED));
        findViewById(R.id.place_map_controls).addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateMapViewport());
        sheet.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateMapViewport());
        findViewById(R.id.place_map_search).setOnClickListener(v->search(false));
        query.setOnEditorActionListener((v,id,event)->{
            if(id==EditorInfo.IME_ACTION_SEARCH){search(false);return true;}return false;
        });
        message("가고 싶은 장소를 찾아보세요",22);
        message("장소를 누르면 실제 검색 결과의 상호·주소·업종을 확인하고 보관할 수 있어요.",14);
        if(state!=null) {
            query.setText(state.getString("query",""));
            if(state.containsKey("tapLat")) tapped=new LatLng(state.getDouble("tapLat"),state.getDouble("tapLng"));
            try { if(state.containsKey("selected")) showPlace(new PlaceSearchResult(new JSONObject(state.getString("selected")))); }
            catch(Exception ignored) { selected=null; }
        }
        if(BuildConfig.NAVER_MAP_KEY_ID.trim().isEmpty()) {
            mapStatus.setText("지도 연결 설정이 필요해요. 설정 후 앱을 다시 실행해 주세요.");
        } else {
            authListener=error->runOnUiThread(()->{
                if(!isDestroyed() && !isFinishing()) mapStatus.setText("지도를 불러오지 못했어요. 지도 인증 설정과 사용 한도를 확인해 주세요.");
            });
            NaverMapSdk.getInstance(this).setOnAuthFailedListener(authListener);
            MapFragment fragment=(MapFragment)getSupportFragmentManager().findFragmentById(R.id.place_map_container);
            if(fragment==null) {
                fragment=MapFragment.newInstance();
                getSupportFragmentManager().beginTransaction().add(R.id.place_map_container,fragment).commitNow();
            }
            mapControls=new MapControls(this,findViewById(R.id.place_map_controls));
            fragment.getMapAsync(naverMap->{
                if(isDestroyed() || isFinishing()) return;
                map=naverMap;
                mapControls.attach(map);
                updateMapViewport();
                if(state==null) map.moveCamera(CameraUpdate.scrollAndZoomTo(new LatLng(37.5665,126.9780),15));
                map.setOnSymbolClickListener(symbol->{
                    tapped=symbol.getPosition();
                    String name=symbol.getCaption().trim();
                    if(name.isEmpty()) {
                        cancelSearch(); preparePanel(156,BottomSheetBehavior.STATE_COLLAPSED);
                        message("이 아이콘에는 이름이 없어요. 검색창에 장소 이름을 입력해 주세요.",16);
                    } else { query.setText(name); search(true); }
                    return true;
                });
                if(selected!=null) moveToSelected();
            });
        }
        if(state!=null && selected==null && !query.getText().toString().trim().isEmpty()) search(tapped!=null);
        if(state!=null) sheet.post(()->sheetBehavior.setState(state.getInt("sheet_state",BottomSheetBehavior.STATE_COLLAPSED)));
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (mapControls != null && mapControls.onRequestPermissionsResult(requestCode, permissions, results)) return;
        super.onRequestPermissionsResult(requestCode, permissions, results);
    }

    private void preparePanel(int peek, int state) {
        panel.removeAllViews(); sheet.scrollTo(0,0);
        sheetBehavior.setPeekHeight(Ui.dp(this,peek));
        sheetBehavior.setState(state);
        sheet.post(this::updateMapViewport);
    }

    private void updateMapViewport() {
        View controls=findViewById(R.id.place_map_controls);
        View root=findViewById(R.id.place_map_root);
        int offset=Math.min(Math.max(0,root.getHeight()-Ui.dp(this,80)),controls.getBottom()+Ui.dp(this,80));
        sheetBehavior.setExpandedOffset(offset);
        int[] inset=MapOverlayInsets.measure(findViewById(R.id.place_map_container),controls,sheet);
        if(map!=null && (overlayTop!=inset[0] || overlayBottom!=inset[1])) {
            overlayTop=inset[0]; overlayBottom=inset[1];
            map.setContentPadding(0,overlayTop,0,overlayBottom);
        }
    }

    private void cancelSearch() {
        requestVersion++; selected=null; selectionMarker.setMap(null);
        if(pending!=null) pending.cancel(true);
    }
    private void search(boolean fromSymbol) {
        String text=query.getText().toString().trim();
        if(text.isEmpty()) { query.setError("장소 이름이나 지역을 입력해 주세요.");return; }
        if(!fromSymbol) tapped=null;
        cancelSearch(); final int version=requestVersion;
        final LatLng reference=tapped;
        preparePanel(132,BottomSheetBehavior.STATE_COLLAPSED); message("점포 정보를 찾고 있어요…",18);
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);
        pending=worker.submit(()->{
            try {
                List<PlaceSearchResult> results=new PlaceSearchClient().search(text);
                if(reference!=null) java.util.Collections.sort(results,(a,b)->Double.compare(a.distanceTo(reference.latitude,reference.longitude),b.distanceTo(reference.latitude,reference.longitude)));
                runOnUiThread(()->{
                    if(!active(version)) return;
                    showResults(results,reference);
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    if(!active(version))return;
                    preparePanel(188,BottomSheetBehavior.STATE_COLLAPSED);
                    String explanation=e instanceof java.io.IOException ? e.getMessage() : "검색 결과를 읽지 못했어요.";
                    if(e instanceof java.net.ConnectException || e instanceof java.net.SocketTimeoutException || e instanceof java.net.UnknownHostException)
                        explanation="검색 서비스에 연결하지 못했어요. 인터넷과 검색 서버 실행 상태를 확인해 주세요.";
                    message(explanation==null?"검색하지 못했어요. 다시 시도해 주세요.":explanation,16);
                    action("다시 시도",false,()->search(reference!=null));
                });
            }
        });
    }
    private boolean active(int version) {return version==requestVersion && !isDestroyed() && !isFinishing();}
    private void showResults(List<PlaceSearchResult> results,LatLng reference) {
        preparePanel(156,BottomSheetBehavior.STATE_HALF_EXPANDED);
        if(results.isEmpty()) {
            message("일치하는 점포를 찾지 못했어요",20);
            message("검색창에 동네나 지점명을 함께 입력해 보세요. 예: 성수동 카페 이름",14);return;
        }
        message("주소를 확인하고 선택해 주세요",20);
        message(reference==null?"같은 이름의 다른 지점일 수 있어요.":"누른 위치에서 가까운 순서예요. 거리만으로 같은 장소라고 확정하지 않아요.",14);
        for(PlaceSearchResult place:results) {
            String distance=reference==null?"":String.format(Locale.KOREA," · %.0fm",place.distanceTo(reference.latitude,reference.longitude));
            action(place.name+"\n"+place.address+"\n"+place.category+distance,false,()->showPlace(place));
        }
    }
    private void showPlace(PlaceSearchResult place) {
        selected=place; preparePanel(252,BottomSheetBehavior.STATE_COLLAPSED);
        message(place.name,22); message(place.address,15); message(place.category,14);
        if(tapped!=null && place.distanceTo(tapped.latitude,tapped.longitude)>500)
            message("누른 위치와 500m 이상 떨어져 있어요. 원하는 지점인지 주소를 확인해 주세요.",14);
        action("내 보관함에 저장",true,()->save(place));
        action("네이버 지도에서 더 보기",false,()->NaverMapLink.open(this,place.name,place.address,place.latitude,place.longitude));
        action("검색 결과 다시 보기",false,()->search(tapped!=null));
        moveToSelected();
    }
    private void moveToSelected() {
        if(map==null || selected==null)return;
        LatLng location=new LatLng(selected.latitude,selected.longitude);
        selectionMarker.setPosition(location); selectionMarker.setCaptionText(selected.name); selectionMarker.setMap(map);
        selectionMarker.setOnClickListener(overlay->{if(selected!=null)showPlace(selected);return true;});
        map.moveCamera(CameraUpdate.scrollTo(location));
    }
    private void save(PlaceSearchResult place) {
        try {
            new PlaceRepository(this).saveSearchResult(place.toPlace());
            Toast.makeText(this,"보관함에 저장했어요.",Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this,ArchiveActivity.class));
        } catch(Exception e) {Toast.makeText(this,"저장하지 못했어요. 저장 공간을 확인하고 다시 시도해 주세요.",Toast.LENGTH_LONG).show();}
    }
    private void message(String text,int size) {
        TextView view=new TextView(this);view.setText(text);view.setTextSize(size);
        view.setTextColor(getColor(R.color.gray_900));view.setPadding(0,0,0,Ui.dp(this,10));panel.addView(view);
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }
    private void action(String text,boolean primary,Runnable action) {
        MaterialButton button=new MaterialButton(this);button.setText(text);button.setAllCaps(false);
        button.setMaxLines(6);button.setSingleLine(false);
        if(primary) Ui.primary(button);else Ui.secondary(button);
        button.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.bottomMargin=Ui.dp(this,6);
        panel.addView(button,params);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        int sheetState=sheetBehavior.getState();
        state.putInt("sheet_state",sheetState==BottomSheetBehavior.STATE_DRAGGING || sheetState==BottomSheetBehavior.STATE_SETTLING
                ?BottomSheetBehavior.STATE_COLLAPSED:sheetState);
        state.putString("query",query.getText().toString());
        if(tapped!=null){state.putDouble("tapLat",tapped.latitude);state.putDouble("tapLng",tapped.longitude);}
        try {if(selected!=null)state.putString("selected",selected.toJson().toString());}catch(Exception ignored){}
        super.onSaveInstanceState(state);
    }
    @Override protected void onResume() {
        super.onResume();
        if(authListener!=null) NaverMapSdk.getInstance(this).setOnAuthFailedListener(authListener);
    }
    @Override protected void onPause() {
        if(authListener!=null) NaverMapSdk.getInstance(this).setOnAuthFailedListener(null);
        super.onPause();
    }
    @Override protected void onDestroy() {
        requestVersion++; if(pending!=null)pending.cancel(true);worker.shutdownNow();
        selectionMarker.setMap(null);
        super.onDestroy();
    }
}
