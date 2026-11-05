package com.example.androidproject;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.PlaceSearchResult;
import org.json.JSONObject;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class MapPlaceTest {
    private PlaceSearchResult result(String name,String address) throws Exception {
        return new PlaceSearchResult(new JSONObject().put("name",name).put("address",address)
                .put("category","음식점>카페,디저트").put("latitude",37.5447).put("longitude",127.0471));
    }
    @Test public void coordinatesSurviveReloadAndDuplicatePreservesPersonalFields() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        PlaceRepository repo=new PlaceRepository(context);
        Place place=result("test-"+UUID.randomUUID(),"서울특별시 성동구 성수로 1").toPlace();
        try {
            repo.saveSearchResult(place);
            Place loaded=new PlaceRepository(context).find(place.id);
            assertTrue(loaded.hasCoordinates());assertEquals(37.5447,loaded.latitude,0.000001);
            assertEquals("카페",loaded.category);assertEquals("서울특별시 성동구",loaded.region);
            repo.save(new Place(loaded.id,loaded.name,loaded.branch,loaded.region,loaded.address,loaded.category,
                    false,true,loaded.source,"keep my note",100L,"source-id").retainMapMetadataFrom(loaded));
            repo.saveSearchResult(place);
            Place again=new PlaceRepository(context).find(place.id);
            assertFalse(again.wantToGo);assertTrue(again.visited);assertEquals("keep my note",again.sourceNote);
            assertEquals(100L,again.savedAt);assertEquals("source-id",again.sourceId);assertTrue(again.hasCoordinates());
        }finally {repo.delete(place.id);}
    }
    @Test public void nameAddressIdentitySeparatesBranchesAndIgnoresCoordinateDrift() throws Exception {
        Place first=result("가게 성수점","서울 성동구 주소 A").toPlace();
        Place second=result("가게 성수점","서울 성동구 주소 B").toPlace();
        assertNotEquals(first.id,second.id);
        JSONObject drift=result(first.name,first.address).toJson().put("latitude",37.5448);
        assertEquals(first.id,new PlaceSearchResult(drift).toPlace().id);
        assertTrue(result(first.name,first.address).distanceTo(37.5447,127.0471)<1);
    }
    @Test public void manualIdentityEditClearsStaleCoordinatesButNotesKeepThem() throws Exception {
        Place original=result("가게","서울 주소 A").toPlace();
        Place noteEdit=new Place(original.id,original.name,"",original.region,original.address,original.category,
                true,true,original.source,"new note",1L,"").retainMapMetadataFrom(original);
        assertTrue(noteEdit.hasCoordinates());assertEquals(original.providerCategory,noteEdit.providerCategory);
        Place move=new Place(original.id,original.name,"",original.region,"서울 주소 B",original.category,
                true,true,original.source,"new note",1L,"").retainMapMetadataFrom(original);
        assertFalse(move.hasCoordinates());
    }
    @Test public void legacyPlaceWithoutCoordinatesStillLoads() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        PlaceRepository repo=new PlaceRepository(context);String id="legacy-"+UUID.randomUUID();
        try {
            repo.save(new Place(id,"수동 장소","","서울","주소","기타",true,false,"직접 입력",""));
            Place loaded=new PlaceRepository(context).find(id);
            assertNotNull(loaded);assertFalse(loaded.hasCoordinates());assertEquals("",loaded.providerCategory);
        }finally {repo.delete(id);}
    }
    @Test public void reimportDoesNotAttachOldLocationToManuallyMovedCard() throws Exception {
        PlaceRepository repo=new PlaceRepository(InstrumentationRegistry.getInstrumentation().getTargetContext());
        Place incoming=result("reimport-"+UUID.randomUUID(),"서울 주소 A").toPlace();
        String newId=null;
        try {
            repo.saveSearchResult(incoming);
            repo.save(new Place(incoming.id,incoming.name,"",incoming.region,"서울 주소 B",incoming.category,
                    true,false,incoming.source,"keep moved card",1L,""));
            Place imported=repo.saveSearchResult(incoming);newId=imported.id;
            assertNotEquals(incoming.id,imported.id);
            assertEquals("서울 주소 B",repo.find(incoming.id).address);
            assertFalse(repo.find(incoming.id).hasCoordinates());
            assertEquals(imported.id,repo.saveSearchResult(incoming).id);
        } finally {repo.delete(incoming.id);if(newId!=null)repo.delete(newId);}
    }

    @Test public void mainButtonOpensMapScreen() throws Exception {
        android.app.Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
        Context context=instrumentation.getTargetContext();
        android.app.Instrumentation.ActivityMonitor monitor=instrumentation.addMonitor(
                "com.example.androidproject.ui.map.PlaceMapActivity",null,false);
        android.app.Activity main=instrumentation.startActivitySync(new android.content.Intent(context,
                com.example.androidproject.ui.main.MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        android.app.Activity map=null;
        try {
            instrumentation.runOnMainSync(()->main.findViewById(R.id.main_find_places).performClick());
            map=monitor.waitForActivityWithTimeout(5000);
            assertNotNull("Main map button must navigate",map);
            assertNotNull(map.findViewById(R.id.place_map_query));
            assertNotNull(map.findViewById(R.id.place_map_search));
            android.graphics.Bitmap screenshot=instrumentation.getUiAutomation().takeScreenshot();
            if(screenshot!=null) {
                try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(context.getFilesDir(),"map-screen-test.png"))) {
                    screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
                } finally {screenshot.recycle();}
            }
        } finally {
            if(map!=null){android.app.Activity opened=map;instrumentation.runOnMainSync(opened::finish);}
            instrumentation.runOnMainSync(main::finish);instrumentation.removeMonitor(monitor);
        }
    }

    @org.junit.Test public void legacyBranchCoordinatesMigrateWithoutLosingMainMetadata() throws Exception {
        android.content.Context context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
        android.content.SharedPreferences prefs=context.getSharedPreferences("place_front_local",0);
        String backup=prefs.getString("places","[]");
        try {
            org.json.JSONObject old=new org.json.JSONObject().put("id","legacy-branch").put("name","가게")
                    .put("lat",37.55).put("lng",126.92).put("note","개인 메모");
            prefs.edit().putString("places",new org.json.JSONArray().put(old).toString()).commit();
            PlaceRepository repo=new PlaceRepository(context);
            Place loaded=repo.find("legacy-branch");
            assertTrue(loaded.hasCoordinates());assertEquals(37.55,loaded.latitude,1e-9);
            repo.save(loaded);
            org.json.JSONObject saved=new org.json.JSONArray(prefs.getString("places","[]")).getJSONObject(0);
            assertTrue(saved.has("latitude"));assertFalse(saved.has("lat"));
            assertEquals("개인 메모",repo.find("legacy-branch").sourceNote);
        } finally { prefs.edit().putString("places",backup).commit(); }
    }
}
