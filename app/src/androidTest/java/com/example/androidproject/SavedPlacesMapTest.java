package com.example.androidproject;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PointF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.place.PlaceDetailActivity;
import com.example.androidproject.ui.place.PlaceEditActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.CameraUpdate;
import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

/** Isolated UI checks; SDK camera/markers work independently of tile authentication. */
public class SavedPlacesMapTest {
    private Instrumentation instrumentation;
    private Context context;
    private SharedPreferences prefs;
    private String backup;
    private PlaceRepository repo;
    private final List<Activity> activities = new ArrayList<>();

    @Before public void setUp() {
        instrumentation = InstrumentationRegistry.getInstrumentation();
        context = instrumentation.getTargetContext();
        assertTrue("Use -PverificationInstall to keep the user's archive untouched",
                context.getPackageName().endsWith(".frontnextverify"));
        prefs = context.getSharedPreferences("place_front_local", Context.MODE_PRIVATE);
        backup = prefs.getString("places", "[]");
        assertTrue(prefs.edit().putString("places", "[]").commit());
        PlaceRepository.setEmptyForTest(false);
        repo = new PlaceRepository(context);
    }

    @After public void tearDown() {
        for (Activity activity : activities) instrumentation.runOnMainSync(() -> {
            if (!activity.isDestroyed()) activity.finish();
        });
        instrumentation.waitForIdleSync();
        if (backup != null) assertTrue(prefs.edit().putString("places", backup).commit());
        PlaceRepository.setEmptyForTest(false);
    }

    private Place place(String id, double latitude, double longitude, long savedAt) {
        return new Place(id, id, "", "서울", "서울 " + id, "카페", true, false,
                "테스트", "", savedAt, "", latitude, longitude, "");
    }

    private <T> T main(Supplier<T> read) {
        AtomicReference<T> value = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> value.set(read.get()));
        return value.get();
    }

    private void await(String description, BooleanSupplier condition) {
        long deadline = SystemClock.uptimeMillis() + 15000;
        do {
            if (main(condition::getAsBoolean)) return;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        fail(description);
    }

    private <T extends AppCompatActivity> T launch(Class<T> type, String placeId) {
        Intent intent = new Intent(context, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (placeId != null) intent.putExtra("place_id", placeId);
        T activity = type.cast(instrumentation.startActivitySync(intent));
        activities.add(activity);
        return activity;
    }

    private NaverMap ready(AppCompatActivity activity, int containerId) throws Exception {
        AtomicReference<NaverMap> result = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        instrumentation.runOnMainSync(() -> {
            MapFragment fragment = (MapFragment) activity.getSupportFragmentManager().findFragmentById(containerId);
            assertNotNull("The screen must contain a real MapFragment", fragment);
            fragment.getMapAsync(map -> { result.set(map); latch.countDown(); });
        });
        assertTrue("SDK map did not become ready", latch.await(30, TimeUnit.SECONDS));
        return result.get();
    }

    private boolean at(NaverMap map, double latitude, double longitude) {
        LatLng target = map.getCameraPosition().target;
        return Math.abs(target.latitude - latitude) < 0.00001 && Math.abs(target.longitude - longitude) < 0.00001;
    }

    private void tapMarker(AppCompatActivity activity, int containerId, NaverMap map, LatLng location) {
        PointF point = main(() -> {
            PointF projected = map.getProjection().toScreenLocation(location);
            int[] origin = new int[2];
            activity.findViewById(containerId).getLocationOnScreen(origin);
            return new PointF(origin[0] + projected.x, origin[1] + projected.y - Ui.dp(activity, 10));
        });
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, point.x, point.y, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 80, MotionEvent.ACTION_UP, point.x, point.y, 0);
        try {
            instrumentation.getUiAutomation().injectInputEvent(down, true);
            instrumentation.getUiAutomation().injectInputEvent(up, true);
        } finally { down.recycle(); up.recycle(); }
    }

    @Test public void archiveFiltersRealCoordinatesAndPinClickSelectsItsCard() throws Exception {
        Place a = place("지도 장소 A", 37.5665, 126.9780, 3);
        Place b = place("지도 장소 B", 37.5600, 126.9880, 2);
        repo.save(a); repo.save(b);
        repo.save(new Place("unlocated", "위치 없는 장소", "", "서울", "주소", "기타", true, false, "직접 입력", ""));
        ArchiveActivity archive = launch(ArchiveActivity.class, null);
        instrumentation.runOnMainSync(() -> archive.findViewById(R.id.archive_view_map).performClick());
        NaverMap map = ready(archive, R.id.archive_map);
        EditText query = archive.findViewById(R.id.archive_query);
        instrumentation.runOnMainSync(() -> query.setText(a.name));
        await("Filtering to one place must center its actual coordinate", () -> at(map, a.latitude, a.longitude));
        instrumentation.runOnMainSync(() -> query.setText(""));
        await("Both locations must be framed", () -> !at(map, a.latitude, a.longitude));
        assertTrue(main(() -> ((TextView) archive.findViewById(R.id.archive_map_legend)).getText().toString().contains("미등록 1곳")));
        tapMarker(archive, R.id.archive_map, map, new LatLng(b.latitude, b.longitude));
        await("Tapping the real marker must select its saved card", () ->
                ((TextView) archive.findViewById(R.id.archive_map_name)).getText().toString().equals(b.name));
        instrumentation.runOnMainSync(() -> query.setText("no-matching-place"));
        assertEquals(View.GONE, (int) main(() -> archive.findViewById(R.id.archive_map_pane).getVisibility()));
    }

    @Test public void detailRefreshAfterEditKeepsMapAndUpdatesLocation() throws Exception {
        Place a = place("상세 위치", 37.5665, 126.9780, 1);
        repo.save(a);
        PlaceDetailActivity detail = launch(PlaceDetailActivity.class, a.id);
        NaverMap map = ready(detail, R.id.place_detail_map);
        await("Detail must center the saved coordinate", () -> at(map, a.latitude, a.longitude));
        Object fragment = main(() -> detail.getSupportFragmentManager().findFragmentById(R.id.place_detail_map));
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(PlaceEditActivity.class.getName(), null, false);
        try {
            instrumentation.runOnMainSync(() -> ((MaterialToolbar)detail.findViewById(R.id.place_detail_toolbar))
                    .getMenu().performIdentifierAction(R.id.detail_edit,0));
            Activity edit = monitor.waitForActivityWithTimeout(5000);
            assertNotNull(edit);
            activities.add(edit);
            Place moved = a.withLocation(37.5447, 127.0471);
            repo.save(moved);
            instrumentation.runOnMainSync(edit::finish);
            await("Returning from edit must refresh the map location", () -> at(map, moved.latitude, moved.longitude));
            assertSame(fragment, main(() -> detail.getSupportFragmentManager().findFragmentById(R.id.place_detail_map)));
            assertTrue(main(() -> detail.findViewById(R.id.place_detail_map).isShown()));
        } finally { instrumentation.removeMonitor(monitor); }
    }

    @Test public void detailRecreationPreservesCameraWithoutDuplicateMap() throws Exception {
        Place a = place("지도 복원", 37.5665, 126.9780, 1);
        repo.save(a);
        PlaceDetailActivity detail = launch(PlaceDetailActivity.class, a.id);
        NaverMap map = ready(detail, R.id.place_detail_map);
        await("Initial camera", () -> at(map, a.latitude, a.longitude));
        instrumentation.runOnMainSync(() -> detail.findViewById(R.id.detail_visited).performClick());
        LatLng userTarget = new LatLng(37.55, 127.01);
        instrumentation.runOnMainSync(() -> map.moveCamera(CameraUpdate.scrollAndZoomTo(userTarget, 14)));
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(PlaceDetailActivity.class.getName(), null, false);
        try {
            instrumentation.runOnMainSync(detail::recreate);
            PlaceDetailActivity restored = (PlaceDetailActivity) monitor.waitForActivityWithTimeout(10000);
            assertNotNull("Detail must recreate", restored);
            activities.add(restored);
            NaverMap restoredMap = ready(restored, R.id.place_detail_map);
            await("User camera must survive recreation", () -> at(restoredMap, userTarget.latitude, userTarget.longitude));
            assertTrue(main(() -> ((CheckBox)restored.findViewById(R.id.detail_want)).isChecked()));
            assertTrue(main(() -> ((CheckBox)restored.findViewById(R.id.detail_visited)).isChecked()));
            assertEquals(1L, (long) main(() -> restored.getSupportFragmentManager().getFragments().stream()
                    .filter(fragment -> fragment instanceof MapFragment).count()));
        } finally { instrumentation.removeMonitor(monitor); }
    }

    @Test public void detailWithoutCoordinatesOffersLocationSearch() throws Exception {
        Place legacy = new Place("legacy-map", "위치 없는 장소", "", "서울", "주소", "카페", true, false, "직접 입력", "");
        repo.save(legacy);
        PlaceDetailActivity detail = launch(PlaceDetailActivity.class, legacy.id);
        ready(detail, R.id.place_detail_map);
        assertTrue(main(() -> ((TextView) detail.findViewById(R.id.place_detail_map_status)).getText().toString().contains("저장된 위치가 없어요")));
        assertFalse(main(() -> ((MaterialToolbar) detail.findViewById(R.id.place_detail_toolbar)).getMenu().findItem(R.id.detail_naver_map).isVisible()));
        assertTrue(main(() -> detail.findViewById(R.id.place_detail_map).isShown()));
    }

    @Test public void detailStatusesSaveIndependentlyAndPreserveMetadataAndCamera() throws Exception {
        Place original=new Place("detail-status","상태 확인","본점","서울","서울 주소","카페",true,false,
                "네이버 지도","원래 메모",123L,"saved-source",37.5665,126.9780,"음식점>카페");
        repo.save(original);
        PlaceDetailActivity detail=launch(PlaceDetailActivity.class,original.id);
        NaverMap map=ready(detail,R.id.place_detail_map);
        await("Initial saved coordinate",()->at(map,original.latitude,original.longitude));
        Object fragment=main(()->detail.getSupportFragmentManager().findFragmentById(R.id.place_detail_map));
        assertTrue(main(() -> ((MaterialToolbar) detail.findViewById(R.id.place_detail_toolbar)).getMenu().findItem(R.id.detail_naver_map).isVisible()));
        assertNull("The old edit button must be removed",main(()->detail.findViewById(R.id.detail_edit)));
        assertNotNull(main(()->((MaterialToolbar)detail.findViewById(R.id.place_detail_toolbar)).getMenu().findItem(R.id.detail_edit)));
        CheckBox want=detail.findViewById(R.id.detail_want), visited=detail.findViewById(R.id.detail_visited);
        assertTrue(main(want::isChecked));assertFalse(main(visited::isChecked));
        LatLng userTarget=new LatLng(37.55,127.01);
        instrumentation.runOnMainSync(()->map.moveCamera(CameraUpdate.scrollAndZoomTo(userTarget,14)));
        // A later metadata edit must survive a status change from the already open screen.
        Place latest=new Place(original.id,original.name,original.branch,original.region,original.address,
                original.category,original.wantToGo,original.visited,original.source,"새 메모",original.savedAt,
                original.sourceId,original.latitude,original.longitude,original.providerCategory);
        repo.save(latest);
        instrumentation.runOnMainSync(visited::performClick);
        Place both=new PlaceRepository(context).find(original.id);
        assertTrue(both.wantToGo);assertTrue(both.visited);
        assertEquals("새 메모",both.sourceNote);assertEquals(original.savedAt,both.savedAt);
        assertEquals(original.name,both.name);assertEquals(original.branch,both.branch);
        assertEquals(original.address,both.address);assertEquals(original.region,both.region);
        assertEquals(original.category,both.category);assertEquals(original.source,both.source);
        assertEquals(original.sourceId,both.sourceId);assertEquals(original.latitude,both.latitude);
        assertEquals(original.longitude,both.longitude);assertEquals(original.providerCategory,both.providerCategory);
        instrumentation.runOnMainSync(want::performClick);
        Place visitedOnly=new PlaceRepository(context).find(original.id);
        assertFalse(visitedOnly.wantToGo);assertTrue(visitedOnly.visited);
        instrumentation.runOnMainSync(visited::performClick);
        Place neither=new PlaceRepository(context).find(original.id);
        assertFalse(neither.wantToGo);assertFalse(neither.visited);
        assertSame(fragment,main(()->detail.getSupportFragmentManager().findFragmentById(R.id.place_detail_map)));
        assertTrue("Checkbox changes must preserve the user's map camera",main(()->at(map,userTarget.latitude,userTarget.longitude)));
    }

    @Test public void failedStatusSaveRestoresCheckboxes() throws Exception {
        Place place=place("사라진 장소 상태",37.5665,126.9780,1);
        repo.save(place);
        PlaceDetailActivity detail=launch(PlaceDetailActivity.class,place.id);
        CheckBox want=detail.findViewById(R.id.detail_want), visited=detail.findViewById(R.id.detail_visited);
        repo.delete(place.id);
        instrumentation.runOnMainSync(visited::performClick);
        assertTrue(main(want::isChecked));assertFalse(main(visited::isChecked));
        assertNull("Saving flags must not recreate a deleted place",repo.find(place.id));
    }

    @Test public void returningToArchiveRefreshesStatusFilter() throws Exception {
        Place place=place("관심 해제 확인",37.5665,126.9780,1);
        repo.save(place);
        ArchiveActivity archive=launch(ArchiveActivity.class,null);
        instrumentation.runOnMainSync(()->archive.findViewById(R.id.filter_want).performClick());
        RecyclerView list=archive.findViewById(R.id.archive_list);
        await("The wanted place must be visible",()->list.findViewHolderForAdapterPosition(0)!=null);
        Instrumentation.ActivityMonitor monitor=instrumentation.addMonitor(PlaceDetailActivity.class.getName(),null,false);
        try{
            instrumentation.runOnMainSync(()->list.findViewHolderForAdapterPosition(0).itemView.performClick());
            PlaceDetailActivity detail=(PlaceDetailActivity)monitor.waitForActivityWithTimeout(5000);
            assertNotNull(detail);activities.add(detail);
            instrumentation.runOnMainSync(()->detail.findViewById(R.id.detail_want).performClick());
            assertFalse(repo.find(place.id).wantToGo);
            instrumentation.runOnMainSync(detail::finish);
            await("The archive filter must reflect the changed status",()->
                    archive.findViewById(R.id.archive_list).getVisibility()==View.GONE
                    && ((TextView)archive.findViewById(R.id.archive_empty)).getText().toString()
                        .equals(context.getString(R.string.archive_empty_want)));
        }finally{instrumentation.removeMonitor(monitor);}
    }
}
