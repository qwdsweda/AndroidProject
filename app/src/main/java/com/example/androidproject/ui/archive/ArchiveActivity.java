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
import com.example.androidproject.ui.place.PlaceDetailActivity;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import com.example.androidproject.ui.share.PendingSourcesActivity;
import com.example.androidproject.ui.map.SavedPlacesMap;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

/** 개인 보관함: 저장된 장소의 목록, 필터와 실제 지도 보기. */
public class ArchiveActivity extends AppCompatActivity {
    private RoomPolling roomPolling;
    private PlaceRepository repository;
    private EditText query;
    private Spinner category, region;
    private String selectedCategory = "전체 업종", selectedRegion = "전체 지역";
    private String restoredQuery = "";
    private ArchiveFilter filter = ArchiveFilter.ALL;

    private MaterialToolbar toolbar;
    private ChipGroup filterGroup;
    private RecyclerView list;
    private TextView empty;
    private PlaceAdapter adapter;

    // 지도 보기
    private boolean mapMode;
    private String selectedPlace;
    private View mapPane, mapCard;
    private SavedPlacesMap map;
    private TextView mapTag, mapName, mapMeta;
    private final List<Place> mapPlaces = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repository = new PlaceRepository(this);
        if (savedInstanceState != null) {
            selectedCategory = savedInstanceState.getString("category", "전체 업종");
            selectedRegion = savedInstanceState.getString("region", "전체 지역");
            restoredQuery = savedInstanceState.getString("query", "");
            filter = ArchiveFilter.valueOf(savedInstanceState.getString("filter", "ALL"));
            mapMode = savedInstanceState.getBoolean("map", false);
            selectedPlace = savedInstanceState.getString("selected_place");
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_archive);
        InsetsHelper.applySystemBars(findViewById(R.id.archive_root));

        toolbar = findViewById(R.id.archive_toolbar);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        toolbar.inflateMenu(R.menu.archive_menu);
        toolbar.getMenu().add(0, 7001, 1, "테스트: 예시 장소 추가");
        toolbar.setOnMenuItemClickListener(this::onToolbarItem);

        filterGroup = findViewById(R.id.archive_filter);
        filterGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.filter_want) filter = ArchiveFilter.WANT;
            else if (id == R.id.filter_visited) filter = ArchiveFilter.VISITED;
            else filter = ArchiveFilter.ALL;
            render();
        });

        list = findViewById(R.id.archive_list);
        empty = findViewById(R.id.archive_empty);
        adapter = new PlaceAdapter(this::showDetail);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        mapPane = findViewById(R.id.archive_map_pane);
        mapCard = findViewById(R.id.archive_map_card);
        mapTag = findViewById(R.id.archive_map_tag);
        mapName = findViewById(R.id.archive_map_name);
        mapMeta = findViewById(R.id.archive_map_meta);
        map = new SavedPlacesMap(this, R.id.archive_map, findViewById(R.id.archive_map_legend),
                savedInstanceState != null && mapMode, place -> {
                    selectedPlace = place.id;
                    renderMapCard();
                });
        mapCard.setOnClickListener(v -> { Place p = find(selectedPlace); if (p != null) showDetail(p); });
        findViewById(R.id.archive_view_list).setOnClickListener(v -> { mapMode = false; render(); });
        findViewById(R.id.archive_view_map).setOnClickListener(v -> { mapMode = true; render(); });

        query = findViewById(R.id.archive_query);
        query.setText(restoredQuery);
        query.addTextChangedListener(new SimpleTextWatcher(this::render));
        category = findViewById(R.id.archive_category);
        region = findViewById(R.id.archive_region);
        findViewById(R.id.archive_import).setOnClickListener(v -> startActivity(new Intent(this, ShareReceiveActivity.class)));
        findViewById(R.id.archive_pending).setOnClickListener(v -> startActivity(new Intent(this, PendingSourcesActivity.class)));
        filterGroup.check(filter == ArchiveFilter.WANT ? R.id.filter_want : filter == ArchiveFilter.VISITED ? R.id.filter_visited : R.id.filter_all);

        render();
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
        adapter.submit(shown);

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
            mapPane.setVisibility(View.GONE);
        } else {
            empty.setVisibility(View.GONE);
            list.setVisibility(mapMode ? View.GONE : View.VISIBLE);
            mapPane.setVisibility(mapMode ? View.VISIBLE : View.GONE);
        }
        findViewById(R.id.archive_view_toggle).setVisibility(archiveEmpty ? View.GONE : View.VISIBLE);
        renderViewToggle();
        if (mapMode) renderMap(shown);

        MenuItem toggle = toolbar.getMenu().findItem(R.id.action_toggle_empty);
        toggle.setTitle(PlaceRepository.isEmptyForTest()
                ? R.string.archive_test_toggle_filled : R.string.archive_test_toggle_empty);
        } catch (Exception e) {
            new MaterialAlertDialogBuilder(this).setTitle("보관함을 불러오지 못했어요").setMessage(e.getMessage())
                    .setPositiveButton("다시 시도", (d,w) -> render()).setNegativeButton("닫기", null).show();
        }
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
        if (find(selectedPlace) == null && !shown.isEmpty()) {
            selectedPlace = shown.get(0).id;
            for (Place place : shown) if (place.hasCoordinates()) { selectedPlace = place.id; break; }
        }
        int located = 0;
        for (Place place : shown) if (place.hasCoordinates()) located++;
        String hint = located == 0 ? "위치가 등록된 장소가 없어요. 목록에서 장소를 확인해 주세요."
                : "파란 핀은 가고 싶은 곳이에요."
                    + (located < shown.size() ? "\n위치 미등록 " + (shown.size() - located) + "곳은 목록에서 확인해 주세요." : "");
        map.showPlaces(shown, selectedPlace, hint);
        renderMapCard();
    }

    private void renderMapCard() {
        Place p = find(selectedPlace);
        if (p == null) { mapCard.setVisibility(View.GONE); return; }
        mapCard.setVisibility(View.VISIBLE);
        mapTag.setText(PlaceAdapter.statusText(this, p));
        mapName.setText(p.displayName());
        String where = p.address.isEmpty() ? p.region : p.address;
        mapMeta.setText(p.category + (where.isEmpty() ? "" : " · " + where)
                + (p.hasCoordinates() ? "" : " · 위치 미등록"));
        mapCard.setContentDescription(p.displayName() + ", " + mapTag.getText() + ", 자세히 보기");
    }

    private Place find(String id) {
        if (id == null) return null;
        for (Place p : mapPlaces) if (p.id.equals(id)) return p;
        return null;
    }

    private void renderViewToggle() {
        TextView listTab = findViewById(R.id.archive_view_list), mapTab = findViewById(R.id.archive_view_map);
        for (TextView v : new TextView[]{listTab, mapTab}) {
            boolean on = (v == mapTab) == mapMode;
            v.setBackgroundResource(on ? R.drawable.bg_tab_on : 0);
            v.setTextColor(androidx.core.content.ContextCompat.getColor(this, on ? R.color.blue_600 : R.color.gray_500));
            v.setSelected(on);
            v.setContentDescription(v.getText() + "로 보기" + (on ? ", 선택됨" : ""));
        }
    }

    /** Open the saved place and its map in the detail screen. */
    private void showDetail(Place place) {
        startActivity(new Intent(this, PlaceDetailActivity.class).putExtra("place_id", place.id));
    }

    @Override protected void onResume() {
        super.onResume();
        if (BuildConfig.TEAM_MODE) {
            roomPolling = new RoomPolling(this);
            roomPolling.start(() -> {}, ignored -> {});
        }
        if (map != null) map.onResume();
        if (adapter != null) { updateSpinners(); render(); }
    }
    @Override protected void onPause() {
        if (roomPolling != null) roomPolling.close();
        if (map != null) map.onPause();
        super.onPause();
    }
    @Override protected void onDestroy() { if (map != null) map.close(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("category", selectedCategory); state.putString("region", selectedRegion);
        state.putString("query", query.getText().toString()); state.putString("filter", filter.name());
        state.putBoolean("map", mapMode); state.putString("selected_place", selectedPlace);
        super.onSaveInstanceState(state);
    }
    private void updateSpinners() {
        try {
            java.util.Set<String> cats = new java.util.TreeSet<>(), regions = new java.util.TreeSet<>();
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
