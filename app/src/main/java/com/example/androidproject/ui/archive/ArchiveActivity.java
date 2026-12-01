package com.example.androidproject.ui.archive;

import android.os.Bundle;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.data.RoomPolling;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.content.Intent;
import com.example.androidproject.common.SimpleTextWatcher;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import com.example.androidproject.ui.share.PendingSourcesActivity;
import com.example.androidproject.ui.map.SavedPlacesMap;
import com.example.androidproject.ui.map.MapOverlayInsets;
import com.example.androidproject.common.Ui;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.PlaceSearchClient;
import com.example.androidproject.data.PlaceSearchResult;
import com.example.androidproject.data.SourceRepository;
import com.example.androidproject.data.SharedSource;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.bottomsheet.BottomSheetBehavior;

import java.util.ArrayList;
import java.util.List;

/** 개인 보관함: 저장된 장소의 목록, 필터와 실제 지도 보기. */
public class ArchiveActivity extends AppCompatActivity {
    /** 홈 하단 탭에서 열었을 때: 뒤로가기 화살표 없이 탭처럼 보인다 */
    public static final String EXTRA_FROM_TAB = "from_tab";
    /** 다른 화면에서 저장한 장소를 열 때: 보관함을 열고 시트를 그 장소 상세로 */
    public static final String EXTRA_OPEN_PLACE = "open_place";

    /** 저장한 장소 상세 열기 (예전 PlaceDetailActivity 자리) */
    public static Intent openPlace(android.content.Context context, String placeId) {
        return new Intent(context, ArchiveActivity.class).putExtra(EXTRA_OPEN_PLACE, placeId);
    }

    private final java.util.concurrent.ExecutorService locationWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.Set<java.util.List<String>> locationAttempts = new java.util.HashSet<>();
    private RoomPolling roomPolling;
    private ArchiveDetail detail;
    private String detailPlace;
    private PlaceRepository repository;
    private EditText query;
    private Spinner category, region;
    private String selectedCategory = "전체 업종", selectedRegion = "전체 지역";
    private String restoredQuery = "";
    private ArchiveFilter filter = ArchiveFilter.ALL;
    private List<String> categoryOrder;

    private MaterialToolbar toolbar;
    private ChipGroup filterGroup;
    private RecyclerView list;
    private TextView empty;
    private PlaceAdapter adapter;

    // 지도 보기
    private String selectedPlace;
    private View mapCard;
    private SavedPlacesMap map;
    private com.example.androidproject.ui.map.MapControls mapControls;
    private TextView mapTag, mapName, mapMeta;
    private final List<Place> mapPlaces = new ArrayList<>();
    private LinearLayout sheet;
    private BottomSheetBehavior<LinearLayout> sheetBehavior;
    private final androidx.activity.OnBackPressedCallback collapseSheet = new androidx.activity.OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (detailPlace != null) { closeDetail(); return; }
            sheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repository = new PlaceRepository(this);
        categoryOrder = java.util.Arrays.asList(
                getResources().getStringArray(R.array.place_categories));
        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getString("category", "전체 업종");
            selectedRegion = savedInstanceState.getString("region", "전체 지역");
            restoredQuery = savedInstanceState.getString("query", "");
            filter = ArchiveFilter.valueOf(savedInstanceState.getString("filter", "ALL"));
            selectedPlace = savedInstanceState.getString("selected_place");
            detailPlace = savedInstanceState.getString("detail_place");
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_archive);
        InsetsHelper.applySystemBars(findViewById(R.id.archive_root));
        sheet=findViewById(R.id.archive_sheet);
        sheetBehavior=BottomSheetBehavior.from(sheet);
        getOnBackPressedDispatcher().addCallback(this,collapseSheet);
        sheetBehavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override public void onStateChanged(View view,int state) {
                boolean collapsed=state==BottomSheetBehavior.STATE_COLLAPSED;
                collapseSheet.setEnabled(!collapsed || detailPlace != null);
                ((TextView)findViewById(R.id.archive_sheet_toggle)).setText(
                        state==BottomSheetBehavior.STATE_EXPANDED?"접기":"펼치기");
                updateMapViewport();
            }
            @Override public void onSlide(View view,float offset) { updateMapViewport(); }
        });
        findViewById(R.id.archive_sheet_toggle).setOnClickListener(v->sheetBehavior.setState(
                sheetBehavior.getState()==BottomSheetBehavior.STATE_EXPANDED
                        ?BottomSheetBehavior.STATE_COLLAPSED:BottomSheetBehavior.STATE_EXPANDED));

        toolbar = findViewById(R.id.archive_toolbar);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        // 아래 탭이 있으니 검색창 안의 ‹ 는 뺀다 (뒤로 가기는 시스템 뒤로)
        toolbar.setNavigationIcon(null);
        findViewById(R.id.archive_nav_rooms).setOnClickListener(v -> openRoomsTab(false));
        findViewById(R.id.archive_nav_my).setOnClickListener(v -> {
            startActivity(new Intent(this, com.example.androidproject.ui.my.MyActivity.class));
            finish(); overridePendingTransition(0, 0);
        });
        toolbar.inflateMenu(R.menu.archive_menu);
        if (com.example.androidproject.BuildConfig.DEBUG) {
            toolbar.getMenu().add(0, 7001, 1, "테스트: 예시 장소 추가");
        }
        toolbar.getMenu().findItem(R.id.action_toggle_empty).setVisible(com.example.androidproject.BuildConfig.DEBUG);
        // 검색창 안의 ⋮ (테스트 메뉴)는 숨기고, 디버그에서만 '저장한 장소 N'을 길게 눌러 연다
        final android.view.Menu debugMenu = toolbar.getMenu();
        for (int i = 0; i < debugMenu.size(); i++) debugMenu.getItem(i).setVisible(false);
        if (com.example.androidproject.BuildConfig.DEBUG) findViewById(R.id.archive_count).setOnLongClickListener(v -> {
            android.widget.PopupMenu pm = new android.widget.PopupMenu(this, v);
            pm.getMenu().add(0, 7001, 0, "테스트: 예시 장소 추가");
            pm.getMenu().add(0, R.id.action_toggle_empty, 1, getString(R.string.archive_test_toggle_empty));
            pm.setOnMenuItemClickListener(this::onToolbarItem);
            pm.show();
            return true;
        });
        toolbar.setOnMenuItemClickListener(this::onToolbarItem);

        filterGroup = findViewById(R.id.archive_filter);
        filterGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.filter_want) filter = ArchiveFilter.WANT;
            else if (id == R.id.filter_visited) filter = ArchiveFilter.VISITED;
            else if (id == R.id.filter_nolocation) filter = ArchiveFilter.NO_LOCATION;
            else filter = ArchiveFilter.ALL;
            render();
        });

        list = findViewById(R.id.archive_list);
        empty = findViewById(R.id.archive_empty);
        adapter = new PlaceAdapter(this::showDetail);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        mapCard = findViewById(R.id.archive_map_card);
        mapTag = findViewById(R.id.archive_map_tag);
        mapName = findViewById(R.id.archive_map_name);
        mapMeta = findViewById(R.id.archive_map_meta);
        map = new SavedPlacesMap(this, R.id.archive_map, findViewById(R.id.archive_map_legend),
                savedInstanceState != null, place -> showDetail(place));
        mapControls = new com.example.androidproject.ui.map.MapControls(this, findViewById(R.id.archive_header));
        map.useControls(mapControls);
        findViewById(R.id.archive_header).addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateMapViewport());
        sheet.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateMapViewport());
        findViewById(R.id.archive_map).addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateMapViewport());
        mapCard.setOnClickListener(v -> { Place p = find(selectedPlace); if (p != null) showDetail(p); });

        query = findViewById(R.id.archive_query);
        query.setText(restoredQuery);
        query.setOnFocusChangeListener((v,focused)->{
            if(focused)sheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        query.addTextChangedListener(new SimpleTextWatcher(this::render));
        category = findViewById(R.id.archive_category);
        region = findViewById(R.id.archive_region);
        View advanced = findViewById(R.id.archive_advanced_filters);
        advanced.setVisibility(savedInstanceState != null && savedInstanceState.getBoolean("filters_expanded")
                ? View.VISIBLE : View.GONE);
        findViewById(R.id.archive_filter_toggle).setOnClickListener(v -> {
            boolean expanded = advanced.getVisibility() != View.VISIBLE;
            advanced.setVisibility(expanded ? View.VISIBLE : View.GONE);
            updateFilterButton(expanded);
            if(expanded)sheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        findViewById(R.id.archive_import).setOnClickListener(v -> startActivity(new Intent(this, ShareReceiveActivity.class)));
        findViewById(R.id.archive_pending).setOnClickListener(v -> startActivity(new Intent(this, PendingSourcesActivity.class)));
        filterGroup.check(filter == ArchiveFilter.WANT ? R.id.filter_want : filter == ArchiveFilter.VISITED ? R.id.filter_visited
                : filter == ArchiveFilter.NO_LOCATION ? R.id.filter_nolocation : R.id.filter_all);

        render();
        if(savedInstanceState!=null)sheet.post(()->sheetBehavior.setState(
                savedInstanceState.getInt("sheet_state",BottomSheetBehavior.STATE_COLLAPSED)));
    }

    private void render() {
        if (adapter == null) return;
        try {
        List<Place> all = repository.getMyPlaces();
        List<Place> shown = new ArrayList<>();
        String search = query == null ? "" : query.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        for (Place place : all) if (filter.matches(place)
                && (selectedCategory.equals("전체 업종") || selectedCategory.equals(place.category))
                && (selectedRegion.equals("전체 지역") || selectedRegion.equals(place.region))
                && (search.isEmpty() || place.displayName().toLowerCase(java.util.Locale.ROOT).contains(search)
                    || place.address.toLowerCase(java.util.Locale.ROOT).contains(search))) shown.add(place);
        List<Place> sortedCards = new ArrayList<>(shown);
        java.util.Collections.sort(sortedCards, (a, b) -> compareCategories(a.category, b.category));
        adapter.submit(sortedCards);
        android.text.SpannableString count = new android.text.SpannableString("저장한 장소 " + shown.size());
        count.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.blue_600)), "저장한 장소 ".length(), count.length(), 0);
        ((TextView) findViewById(R.id.archive_count)).setText(count);
        int noLocation = 0;
        for (Place place : all) if (!place.hasCoordinates()) noLocation++;
        ((TextView) findViewById(R.id.filter_nolocation)).setText("위치 없음 " + noLocation);
        findViewById(R.id.filter_nolocation).setVisibility(noLocation > 0 || filter == ArchiveFilter.NO_LOCATION ? View.VISIBLE : View.GONE);
        if (findViewById(R.id.archive_advanced_filters).getVisibility() != View.VISIBLE)
            updateFilterButton(false);

        // 보관함 자체가 비었을 때와, 선택한 보기에만 결과가 없을 때 안내를 구분한다
        boolean archiveEmpty = all.isEmpty();
        filterGroup.setVisibility(archiveEmpty ? View.GONE : View.VISIBLE);
        if (shown.isEmpty()) {
            if (archiveEmpty) empty.setText(R.string.archive_empty_all);
            else if (!search.isEmpty() || !selectedCategory.equals("전체 업종") || !selectedRegion.equals("전체 지역"))
                empty.setText("검색·필터에 맞는 장소가 없어요. 조건을 바꿔 주세요.");
            else empty.setText(filter.emptyMessage);
            empty.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
        } else {
            empty.setVisibility(View.GONE);
            list.setVisibility(View.VISIBLE);
        }
        renderMap(shown);

        MenuItem toggle = toolbar.getMenu().findItem(R.id.action_toggle_empty);
        toggle.setTitle(PlaceRepository.isEmptyForTest()
                ? R.string.archive_test_toggle_filled : R.string.archive_test_toggle_empty);
        } catch (Exception e) {
            new MaterialAlertDialogBuilder(this).setTitle("보관함을 불러오지 못했어요").setMessage(e.getMessage())
                    .setPositiveButton("다시 시도", (d,w) -> render()).setNegativeButton("닫기", null).show();
        }
    }

    /** 거르기 버튼(아이콘): 업종·지역을 고르고 있으면 파랗게, 설명은 화면 읽기용으로 */
    private void updateFilterButton(boolean expanded) {
        com.google.android.material.button.MaterialButton b = findViewById(R.id.archive_filter_toggle);
        boolean active = !filterLabel().equals("필터");
        b.setIconTint(android.content.res.ColorStateList.valueOf(getColor(active || expanded ? R.color.blue_600 : R.color.gray_900)));
        b.setContentDescription(expanded ? "거르기 접기" : active ? "업종·지역 거르기, " + filterLabel() : "업종·지역으로 거르기");
    }

    private String filterLabel() {
        int count = (selectedCategory.equals("전체 업종") ? 0 : 1) + (selectedRegion.equals("전체 지역") ? 0 : 1);
        return count == 0 ? "필터" : "필터 · " + count;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (mapControls != null && mapControls.onRequestPermissionsResult(requestCode, permissions, results)) return;
        super.onRequestPermissionsResult(requestCode, permissions, results);
    }

    /** 하단 탭 '약속': 홈으로 돌아간다 (홈이 이미 있으면 새로 만들지 않음) */
    private void openRoomsTab(boolean openMenu) {
        startActivity(new Intent(this, com.example.androidproject.ui.main.MainActivity.class)
                .putExtra(com.example.androidproject.ui.main.MainActivity.EXTRA_OPEN_MENU, openMenu)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
        overridePendingTransition(0, 0);
    }

    private void updateMapViewport() {
        if(map==null)return;
        View header=findViewById(R.id.archive_header);
        int offset=header.getBottom()+Ui.dp(this,8);
        sheetBehavior.setExpandedOffset(Math.max(0,offset));
        View root=findViewById(R.id.archive_coordinator);
        int sheetHeight=root.getHeight()-offset;
        if(sheetHeight>0 && sheet.getLayoutParams().height!=sheetHeight) {
            android.view.ViewGroup.LayoutParams layout=sheet.getLayoutParams();
            layout.height=sheetHeight;
            sheet.setLayoutParams(layout);
        }
        int height=findViewById(R.id.archive_map).getHeight();
        if(height>0) {
            float ratio=Math.max(0.1f,Math.min(0.55f,(height-offset)/(float)height));
            if(sheetBehavior.getHalfExpandedRatio()!=ratio)sheetBehavior.setHalfExpandedRatio(ratio);
        }
        int[] inset=MapOverlayInsets.measure(findViewById(R.id.archive_map),header,sheet);
        map.setOverlayInsets(inset[0],inset[1]);
    }

    private boolean onToolbarItem(MenuItem item) {
        if (item.getItemId() == 7001) {
            try { repository.loadSamplePlaces(); updateSpinners(); render(); }
            catch (Exception e) { new MaterialAlertDialogBuilder(this).setMessage(e.getMessage()).setPositiveButton("닫기",null).show(); }
            return true;
        }
        if (item.getItemId() == R.id.action_toggle_empty) {
            PlaceRepository.setEmptyForTest(!PlaceRepository.isEmptyForTest());
            render();
            return true;
        }
        return false;
    }

    // ---------- 지도 보기 ----------
    /** 지금 검색·필터에 걸린 장소만 핀으로 찍는다. 가고 싶은 곳은 파란 핀, 다녀오기만 한 곳은 회색 핀 */
    private void renderMap(List<Place> shown) {
        mapPlaces.clear();
        mapPlaces.addAll(shown);
        if (find(selectedPlace) == null) selectedPlace = null;
        int located = 0;
        for (Place place : shown) if (place.hasCoordinates()) located++;
        String hint = located == 0 ? "위치가 등록된 장소가 없어요. 목록에서 장소를 확인해 주세요."
                : "파란 핀은 가고 싶은 곳이에요."
                    + (located < shown.size() ? "\n위치 미등록 " + (shown.size() - located) + "곳은 목록에서 확인해 주세요." : "");
        map.showPlaces(shown, selectedPlace, hint);
        renderMapCard();
    }

    private void renderMapCard() {
        if (detailPlace != null) { findViewById(R.id.archive_map_info).setVisibility(View.GONE); return; }
        Place p = find(selectedPlace);
        findViewById(R.id.archive_map_info).setVisibility(p==null?View.GONE:View.VISIBLE);
        sheetBehavior.setPeekHeight(Ui.dp(this,p==null?112:248));
        if (p == null) { mapCard.setVisibility(View.GONE); sheet.post(this::updateMapViewport); return; }
        mapCard.setVisibility(View.VISIBLE);
        mapTag.setText(PlaceAdapter.statusText(this, p));
        mapName.setText(p.displayName());
        String where = p.address.isEmpty() ? p.region : p.address;
        mapMeta.setText(p.category + (where.isEmpty() ? "" : " · " + where)
                + (p.hasCoordinates() ? "" : " · 위치 미등록"));
        mapCard.setContentDescription(p.displayName() + ", " + mapTag.getText() + ", 자세히 보기");
        sheet.post(this::updateMapViewport);
    }

    private Place find(String id) {
        if (id == null) return null;
        for (Place p : mapPlaces) if (p.id.equals(id)) return p;
        return null;
    }

    /** Open the saved place and its map in the detail screen. */
    private void showDetail(Place place) {
        if (detail == null) detail = new ArchiveDetail(this, findViewById(R.id.archive_detail), new ArchiveDetail.Host() {
            @Override public void closeDetail() { ArchiveActivity.this.closeDetail(); }
            @Override public void placeChanged() { render(); }
        });
        boolean opening = detailPlace == null;
        detailPlace = place.id;
        selectedPlace = place.id;
        detail.show(place);
        resolveMissingLocation(place);
        setDetailMode(true);
        ((androidx.core.widget.NestedScrollView) findViewById(R.id.archive_detail_scroll)).scrollTo(0, 0);
        map.showPlaces(mapPlaces, selectedPlace, "");
        if (opening || sheetBehavior.getState() == BottomSheetBehavior.STATE_COLLAPSED)
            sheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
        // 목록에서 고른 장소로 지도를 옮긴다. 시트가 올라가 지도 보이는 영역이 바뀐 뒤에 한 번 더 맞춘다
        if (place.hasCoordinates()) {
            if (!map.focusOnPin(place.id)) {
                // 지금 거르기 목록에 없는 장소(예: 다른 화면에서 연 경우)도 핀을 그려서 보여 준다
                List<Place> withIt = new ArrayList<>(mapPlaces);
                withIt.add(place);
                map.showPlaces(withIt, place.id, "");
                map.focusOnPin(place.id);
            }
            String id = place.id;
            sheet.postDelayed(() -> { if (id.equals(detailPlace)) map.focusOnPin(id); }, 350);
        }
        collapseSheet.setEnabled(true);
    }

    private void closeDetail() {
        detailPlace = null;
        selectedPlace = null;
        setDetailMode(false);
        render();
        collapseSheet.setEnabled(sheetBehavior.getState() != BottomSheetBehavior.STATE_COLLAPSED);
    }

    /** 목록 ↔ 상세: 시트 머리·거르기·목록을 숨기고 상세를 보인다 */
    private void setDetailMode(boolean on) {
        int list = on ? View.GONE : View.VISIBLE;
        findViewById(R.id.archive_sheet_head).setVisibility(list);
        findViewById(R.id.archive_filter_block).setVisibility(list);
        findViewById(R.id.archive_list_content).setVisibility(list);
        findViewById(R.id.archive_detail_scroll).setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) findViewById(R.id.archive_map_info).setVisibility(View.GONE);
        sheetBehavior.setPeekHeight(Ui.dp(this, on ? 300 : 112));
        sheet.post(this::updateMapViewport);
    }

    @Override protected void onResume() {
        super.onResume();
        if (BuildConfig.TEAM_MODE) {
            roomPolling = new RoomPolling(this);
            roomPolling.start(() -> {}, ignored -> {});
        }
        if (map != null) map.onResume();
        if (adapter != null) { updateSpinners(); render(); reopenDetail(); }
    }
    private void resolveMissingLocation(Place place) {
        if (place.hasCoordinates() || place.address.isEmpty() || place.name.isEmpty()) return;
        boolean instagram = place.source.startsWith("인스타");
        if (!instagram) {
            for (SharedSource source : new SourceRepository(this).forPlace(place.id)) {
                if (source.isInstagram()) {
                    instagram = true;
                    break;
                }
            }
        }
        java.util.List<String> identity = java.util.Arrays.asList(place.id, place.name, place.branch, place.address);
        if (!instagram || !locationAttempts.add(identity)) return;
        locationWorker.execute(() -> {
            try {
                PlaceSearchResult match = new PlaceSearchClient().findLocation(place);
                if (match == null || !repository.attachMissingLocation(place, match)) return;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !getLifecycle().getCurrentState()
                            .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return;
                    render();
                    if (place.id.equals(detailPlace)) reopenDetail();
                    else if (detailPlace != null) map.focusOnPin(detailPlace);
                });
            } catch (Exception unavailable) {
                runOnUiThread(() -> locationAttempts.remove(identity));
            }
        });
    }

    @Override protected void onPause() {
        if (roomPolling != null) { roomPolling.close(); roomPolling = null; }
        if (map != null) map.onPause();
        super.onPause();
    }
    @Override protected void onDestroy() { locationWorker.shutdownNow(); if (map != null) map.close(); if (detail != null) detail.close(); super.onDestroy(); }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        reopenDetail();
    }

    /** 다시 돌아왔을 때 (정보 수정 뒤 등) 상세를 최신 내용으로. 지워졌으면 목록으로 */
    private void reopenDetail() {
        String open = getIntent().getStringExtra(EXTRA_OPEN_PLACE);
        if (open != null) { getIntent().removeExtra(EXTRA_OPEN_PLACE); detailPlace = open; }
        if (detailPlace == null) return;
        Place p = repository.find(detailPlace);
        if (p == null) { closeDetail(); return; }
        if (find(p.id) == null) {
            // 지금 거르기에 안 걸리는 장소면 거르기를 풀고 연다
            filter = ArchiveFilter.ALL; query.setText(""); selectedCategory = "전체 업종"; selectedRegion = "전체 지역";
            filterGroup.check(R.id.filter_all);
            render();
        }
        showDetail(p);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("category", selectedCategory); state.putString("region", selectedRegion);
        state.putString("query", query.getText().toString()); state.putString("filter", filter.name());
        state.putString("selected_place", selectedPlace);
        state.putString("detail_place", detailPlace);
        state.putBoolean("filters_expanded", findViewById(R.id.archive_advanced_filters).getVisibility() == View.VISIBLE);
        int sheetState=sheetBehavior.getState();
        state.putInt("sheet_state",sheetState==BottomSheetBehavior.STATE_EXPANDED || sheetState==BottomSheetBehavior.STATE_HALF_EXPANDED
                ?sheetState:BottomSheetBehavior.STATE_COLLAPSED);
        super.onSaveInstanceState(state);
    }

    private int compareCategories(String first, String second) {
        int firstIndex = categoryOrder.indexOf(first);
        int secondIndex = categoryOrder.indexOf(second);
        int afterKnown = categoryOrder.size();
        int order = Integer.compare(firstIndex < 0 ? afterKnown : firstIndex,
                secondIndex < 0 ? afterKnown : secondIndex);
        return order != 0 ? order : first.compareTo(second);
    }

    private void updateSpinners() {
        try {
            java.util.Set<String> cats = new java.util.TreeSet<>(this::compareCategories);
            java.util.Set<String> regions = new java.util.TreeSet<>();
            for (Place p : repository.getMyPlaces()) { cats.add(p.category); if (!p.region.isEmpty()) regions.add(p.region); }
            java.util.List<String> cs = new ArrayList<>(), rs = new ArrayList<>();
            cs.add("전체 업종"); cs.addAll(cats); rs.add("전체 지역"); rs.addAll(regions);
            if (!cs.contains(selectedCategory)) selectedCategory = "전체 업종";
            if (!rs.contains(selectedRegion)) selectedRegion = "전체 지역";
            bindSpinner(category, cs, selectedCategory, true); bindSpinner(region, rs, selectedRegion, false);
        } catch (Exception e) { /* render() shows persistent storage errors. */ }
    }
    private void bindSpinner(Spinner spinner, List<String> values, String selected, boolean isCategory) {
        spinner.setOnItemSelectedListener(null);
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, values));
        spinner.setSelection(values.indexOf(selected));
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (isCategory) selectedCategory = values.get(position); else selectedRegion = values.get(position);
                render();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
    }
}
