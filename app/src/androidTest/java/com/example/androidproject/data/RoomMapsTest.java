package com.example.androidproject.data;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.PointF;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.example.androidproject.ui.map.MapPin;
import com.example.androidproject.ui.room.RoomActivity;
import com.example.androidproject.ui.room.SharedRoomActivity;
import com.naver.maps.geometry.LatLng;
import com.naver.maps.map.CameraUpdate;
import com.naver.maps.map.MapFragment;
import com.naver.maps.map.NaverMap;
import com.naver.maps.map.overlay.Marker;
import com.naver.maps.map.overlay.PolylineOverlay;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

/** Native SDK overlays on local and HTTP-backed room screens; no cloud writes. */
public class RoomMapsTest {
    private final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    private final Context context=inst.getTargetContext();
    private final List<Activity> activities=new ArrayList<>();
    private final LatLng a=new LatLng(37.5665,126.9780), b=new LatLng(37.5700,126.9820);
    private final LatLng midpoint=new LatLng((a.latitude+b.latitude)/2,(a.longitude+b.longitude)/2);
    private RoomStore.Room room;
    private RoomStore.Candidate first,second;

    @Before public void setup(){
        assertTrue(context.getPackageName().endsWith(".frontnextverify"));
        room=RoomStore.get().create("네이버 지도 검증",1800000000000L);
        first=RoomStore.get().addFromPlace(room,place("지도 식당","음식점",a));
        second=RoomStore.get().addFromPlace(room,place("지도 카페","카페",b));
        room.course.add(first.id);room.course.add(second.id);
    }
    @After public void cleanup(){
        for(Activity activity:activities)inst.runOnMainSync(()->{if(!activity.isDestroyed())activity.finish();});
        inst.waitForIdleSync();
    }
    private Place place(String name,String category,LatLng location){
        return new Place(RoomApi.newRequestId(),name,"","서울 중구","서울 "+name,category,true,false,"검증","",1L,"",
                location.latitude,location.longitude,"");
    }
    private <T>T main(Supplier<T> action){AtomicReference<T> result=new AtomicReference<>();inst.runOnMainSync(()->result.set(action.get()));return result.get();}
    private void await(String message,BooleanSupplier condition){
        long end=SystemClock.uptimeMillis()+15000;
        do{if(main(condition::getAsBoolean))return;SystemClock.sleep(100);}while(SystemClock.uptimeMillis()<end);
        fail(message);
    }
    private RoomActivity local(int tab){
        RoomActivity activity=(RoomActivity)inst.startActivitySync(new Intent(context,RoomActivity.class)
                .putExtra(RoomActivity.EXTRA_ROOM,room.id).putExtra(RoomActivity.EXTRA_TAB,tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        activities.add(activity);return activity;
    }
    private NaverMap ready(AppCompatActivity activity,int id)throws Exception{
        AtomicReference<NaverMap> result=new AtomicReference<>();CountDownLatch latch=new CountDownLatch(1);
        inst.runOnMainSync(()->{
            MapFragment fragment=(MapFragment)activity.getSupportFragmentManager().findFragmentById(id);
            assertNotNull("Expected a real Naver MapFragment",fragment);
            fragment.getMapAsync(map->{result.set(map);latch.countDown();});
        });
        assertTrue(latch.await(30,TimeUnit.SECONDS));return result.get();
    }
    private Marker marker(NaverMap map,LatLng location){
        PointF point=map.getProjection().toScreenLocation(location);point.y-=Ui.dp(context,10);
        for(Object overlay:map.pickAll(point,Ui.dp(context,8)))if(overlay instanceof Marker)return (Marker)overlay;
        return null;
    }
    private PolylineOverlay line(NaverMap map){
        for(Object overlay:map.pickAll(map.getProjection().toScreenLocation(midpoint),Ui.dp(context,12)))
            if(overlay instanceof PolylineOverlay)return (PolylineOverlay)overlay;
        return null;
    }
    private boolean at(NaverMap map,LatLng target){return map.getCameraPosition().target.distanceTo(target)<1;}

    private void clickCourse(AppCompatActivity activity,int position){
        RecyclerView list=activity.findViewById(R.id.course_list);
        main(()->{list.scrollToPosition(position);return true;});
        await("Itinerary card must be attached",()->list.findViewHolderForAdapterPosition(position)!=null);
        assertTrue(main(()->list.findViewHolderForAdapterPosition(position).itemView.performClick()));
    }

    @Test public void itineraryCardFocusesAndHighlightsWithoutLosingRouteOrFollowingMissingPosition()throws Exception{
        RoomStore.Candidate missing=RoomStore.get().addFromPlace(room,
                new Place("missing-focus","위치 없는 카드","","서울","주소","기타",true,false,"검증",""));
        room.course.add(missing.id);
        RoomActivity activity=local(2);NaverMap map=ready(activity,R.id.course_map);
        await("Initial route",()->line(map)!=null);
        clickCourse(activity,1);
        await("Card must center and zoom to its own position",()->at(map,b) && map.getCameraPosition().zoom==16);
        await("Focused marker must be highlighted",()->marker(map,b)!=null && marker(map,b).getZIndex()==10);
        assertEquals(Arrays.asList(a,b),main(()->line(map).getCoords()));
        main(()->{activity.findViewById(R.id.tab_course).performClick();return true;});
        await("Rendering must retain card selection",()->marker(map,b)!=null && marker(map,b).getZIndex()==10 && at(map,b));
        clickCourse(activity,2);
        await("Missing position must be explained",()->{
            TextView text=activity.findViewById(com.google.android.material.R.id.snackbar_text);
            return text!=null && text.getText().toString().contains("위치가 등록되지");
        });
        assertTrue(main(()->at(map,b)));
        clickCourse(activity,0);
        await("A different card must select its own point",()->at(map,a) && marker(map,a)!=null && marker(map,a).getZIndex()==10);
    }

    @Test public void sampleMigrationRepairsExistingCandidatesAndPreservesPersonalEdits()throws Exception{
        android.content.SharedPreferences prefs=context.getSharedPreferences("place_front_local",0);
        String backup=prefs.getString("places","[]");
        Place sample=DummyData.places().stream().filter(p->p.id.equals("p7")).findFirst().get();
        Place legacy=new Place(sample.id,sample.name,sample.branch,sample.region,sample.address,sample.category,
                true,false,"개인 출처","보존할 메모",123L,"source-link",null,null,"원본 업종");
        RoomStore.Candidate existing=RoomStore.get().addFromPlace(room,legacy);
        room.course.add(existing.id);
        try{
            PlaceRepository repo=new PlaceRepository(context);
            prefs.edit().putString("places","[]").commit();
            repo.save(legacy);
            RoomActivity activity=local(2);NaverMap map=ready(activity,R.id.course_map);
            await("An already-added candidate must receive the sample position on resume",
                    ()->existing.latitude==sample.latitude && existing.longitude==sample.longitude);
            Place restored=repo.find(sample.id);
            assertTrue(restored.hasCoordinates());assertEquals("보존할 메모",restored.sourceNote);
            assertEquals("개인 출처",restored.source);assertEquals("source-link",restored.sourceId);
            assertEquals(123L,restored.savedAt);assertTrue(restored.wantToGo);assertFalse(restored.visited);
            assertEquals("원본 업종",restored.providerCategory);
            assertTrue(new org.json.JSONArray(prefs.getString("places","[]")).getJSONObject(0).has("latitude"));
            clickCourse(activity,2);
            await("Repaired card must focus the repaired marker",()->at(map,new LatLng(sample.latitude,sample.longitude)));
            repo.save(restored.withLocation(37.51,126.95));
            assertEquals(37.51,repo.find(sample.id).latitude,1e-9);
            Place edited=new Place(sample.id,"내가 바꾼 장소",sample.branch,sample.region,"새 주소",sample.category,true,false,"수동","메모");
            repo.save(edited);
            assertFalse("Changed identities must never inherit example coordinates",repo.find(sample.id).hasCoordinates());
        }finally{prefs.edit().putString("places",backup).commit();}
    }

    @Test public void localCandidateMarkerSelectsCardAndReportsMissingCoordinates()throws Exception{
        RoomStore.get().addFromPlace(room,new Place("unknown", "위치 없는 후보","","서울","미등록 주소","기타",true,false,"검증",""));
        RoomActivity activity=local(1);NaverMap map=ready(activity,R.id.room_map);
        await("Candidate markers must be present at saved coordinates",()->marker(map,b)!=null);
        assertTrue(main(()->((TextView)activity.findViewById(R.id.room_map_status)).getText().toString().contains("미등록 1곳")));
        assertTrue(main(()->marker(map,b).performClick()));
        await("Marker selection must select its card",()->((TextView)activity.findViewById(R.id.map_card_name)).getText().toString().equals(second.name));
        assertEquals(b,main(()->marker(map,b).getPosition()));
    }

    @Test public void itineraryOrderUpdatesNativeLineWithoutResettingCamera()throws Exception{
        RoomActivity activity=local(2);NaverMap map=ready(activity,R.id.course_map);
        await("The itinerary must have a native line",()->line(map)!=null);
        assertEquals(Arrays.asList(a,b),main(()->line(map).getCoords()));
        LatLng userTarget=new LatLng(37.568,126.980);
        inst.runOnMainSync(()->{
            map.moveCamera(CameraUpdate.scrollAndZoomTo(userTarget,14));
            Collections.swap(room.course,0,1);activity.findViewById(R.id.tab_course).performClick();
        });
        await("Reordering must update the line direction",()->line(map)!=null && line(map).getCoords().equals(Arrays.asList(b,a)));
        assertTrue(main(()->at(map,userTarget)));
        await("The first visit number must follow the reordered list",()->marker(map,b)!=null && marker(map,b).getCaptionText().startsWith("1. "));
    }

    @Test public void missingItineraryCoordinatesBreakLineAndKeepVisitNumbers()throws Exception{
        RoomActivity activity=local(2);NaverMap map=ready(activity,R.id.course_map);
        await("Initial connected itinerary",()->line(map)!=null);
        RoomStore.Candidate unknown=RoomStore.get().addFromPlace(room,
                new Place("missing-route","위치 미등록 방문지","","서울","주소","기타",true,false,"검증",""));
        inst.runOnMainSync(()->{room.course.add(1,unknown.id);activity.findViewById(R.id.tab_course).performClick();});
        await("A missing intermediate position must remove the misleading direct line",()->line(map)==null && marker(map,b)!=null && marker(map,b).getCaptionText().startsWith("3. "));
        assertTrue(main(()->((TextView)activity.findViewById(R.id.course_map_status)).getText().toString().contains("미등록 1곳")));
        assertFalse(new MapPin("invalid",Double.POSITIVE_INFINITY,126.98,true,"",null).hasLocation());
    }

    @Test public void recreationKeepsSelectedCandidateCameraAndOnlyTwoMaps()throws Exception{
        RoomActivity activity=local(1);NaverMap map=ready(activity,R.id.room_map);
        await("Candidate marker",()->marker(map,b)!=null);
        main(()->marker(map,b).performClick());
        LatLng userTarget=new LatLng(37.568,126.98);
        inst.runOnMainSync(()->map.moveCamera(CameraUpdate.scrollAndZoomTo(userTarget,14)));
        Instrumentation.ActivityMonitor monitor=inst.addMonitor(RoomActivity.class.getName(),null,false);
        try{
            inst.runOnMainSync(activity::recreate);
            RoomActivity restored=(RoomActivity)monitor.waitForActivityWithTimeout(10000);
            assertNotNull(restored);activities.add(restored);
            NaverMap restoredMap=ready(restored,R.id.room_map);
            await("User camera must be restored",()->at(restoredMap,userTarget));
            assertEquals(second.name,main(()->((TextView)restored.findViewById(R.id.map_card_name)).getText().toString()));
            assertEquals(2L,(long)main(()->restored.getSupportFragmentManager().getFragments().stream().filter(f->f instanceof MapFragment).count()));
            inst.runOnMainSync(()->restored.findViewById(R.id.tab_course).performClick());
            ready(restored,R.id.course_map);
            inst.runOnMainSync(()->restored.findViewById(R.id.map_expand).performClick());
            assertTrue(main(()->at(restoredMap,userTarget)));
        }finally{inst.removeMonitor(monitor);}
    }

    @Test public void sharedRoomUsesRealMapsForServerCandidatesAndDraft()throws Exception{
        assertTrue(BuildConfig.TEAM_MODE);
        assertEquals("http://10.0.2.2:18767",BuildConfig.PLACE_SEARCH_BASE_URL);
        try(RoomApi api=new RoomApi(context)){
            api.connectBlocking("지도 검증 사용자");
            JSONObject snapshot=api.requestBlocking("POST","/v1/rooms",TeamCalls.body("name","공유 지도 검증","appointmentAtMillis",1800000000000L),RoomApi.newRequestId());
            String path="/v1/rooms/"+snapshot.getString("id");
            snapshot=api.requestBlocking("POST",path+"/candidates",RoomApi.candidateBody(place("공유 식당","음식점",a)),RoomApi.newRequestId());
            snapshot=api.requestBlocking("POST",path+"/candidates",RoomApi.candidateBody(place("공유 카페","카페",b)),RoomApi.newRequestId());
            List<String> ids=new ArrayList<>();for(int i=0;i<snapshot.getJSONArray("candidates").length();i++)ids.add(snapshot.getJSONArray("candidates").getJSONObject(i).getString("id"));
            for(String id:ids)snapshot=api.requestBlocking("PUT",path+"/candidates/"+id+"/vote",TeamCalls.body("selected",true,"round",snapshot.getInt("round")),RoomApi.newRequestId());
            snapshot=api.requestBlocking("POST",path+"/draft",TeamCalls.body("version",snapshot.getInt("version")),RoomApi.newRequestId());
            assertEquals(2,snapshot.getJSONArray("course").length());
            SharedRoomActivity activity=(SharedRoomActivity)inst.startActivitySync(new Intent(context,SharedRoomActivity.class)
                    .putExtra("room_id",snapshot.getString("id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            activities.add(activity);
            inst.runOnMainSync(()->activity.findViewById(R.id.map_expand).performClick());
            NaverMap map=ready(activity,R.id.room_map);
            await("Server candidates must become real markers",()->marker(map,b)!=null);
            main(()->marker(map,b).performClick());
            await("Server marker selection must update its card",()->((TextView)activity.findViewById(R.id.map_card_name)).getText().toString().equals("공유 카페"));
            inst.runOnMainSync(()->activity.findViewById(R.id.tab_course).performClick());
            NaverMap course=ready(activity,R.id.course_map);
            await("Server draft must render an ordered native line",()->line(course)!=null);
            assertEquals(Arrays.asList(a,b),main(()->line(course).getCoords()));
            clickCourse(activity,1);
            await("Server itinerary card must focus and highlight its point",()->at(course,b) && marker(course,b)!=null && marker(course,b).getZIndex()==10);
            // The server screen polls periodically; its next render must retain the user's selection.
            main(()->{activity.findViewById(R.id.tab_course).performClick();return true;});
            await("Server refresh must preserve focus",()->at(course,b) && marker(course,b)!=null && marker(course,b).getZIndex()==10);
        }
    }
}
