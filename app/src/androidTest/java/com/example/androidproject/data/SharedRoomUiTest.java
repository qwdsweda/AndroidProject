package com.example.androidproject.data;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.ui.main.MainActivity;
import com.example.androidproject.ui.room.SharedRoomActivity;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.Assume;
import java.util.List;
import static org.junit.Assert.*;

/** Real app buttons -> gateway -> RunPod worker image -> disposable PostgreSQL. */
public final class SharedRoomUiTest {
    final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    final Context ctx=inst.getTargetContext();
    private View awaitView(int id,String text,boolean enabled){
        for(int i=0;i<160;i++){
            final View[] found={null};
            inst.runOnMainSync(()->{
                List<View> all=WindowInspector.getGlobalWindowViews();
                for(int j=all.size()-1;j>=0;j--){
                    View v=all.get(j).findViewById(id);
                    if(v!=null && v.isShown() && (!enabled || (v.isEnabled() && v.getAlpha() >= 0.99f)) &&
                        (text==null || (v instanceof TextView && ((TextView)v).getText().toString().contains(text)))){found[0]=v;break;}
                }
            });
            if(found[0]!=null)return found[0];
            SystemClock.sleep(100);
        }
        throw new AssertionError("UI not ready: "+ctx.getResources().getResourceEntryName(id));
    }
    private void click(int id){View v=awaitView(id,null,true);inst.runOnMainSync(v::performClick);inst.waitForIdleSync();}
    private void type(int id,String value){EditText v=(EditText)awaitView(id,null,true);inst.runOnMainSync(()->v.setText(value));}
    private SharedRoomActivity enter(Runnable action){
        Instrumentation.ActivityMonitor m=inst.addMonitor(SharedRoomActivity.class.getName(),null,false);
        try {action.run();SharedRoomActivity r=(SharedRoomActivity)inst.waitForMonitorWithTimeout(m,15000);assertNotNull(r);return r;}
        finally{inst.removeMonitor(m);}
    }
    @Test public void closeVoteAndConfirmWithConcurrentRoomUpdates() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 29 && BuildConfig.TEAM_MODE &&
                BuildConfig.PLACE_SEARCH_BASE_URL.equals("http://10.0.2.2:18767"));
        assertTrue(ctx.getPackageName().endsWith(".frontnextverify"));
        String peerPrefs = "test-peer-" + RoomApi.newRequestId();
        Activity screen = null;
        try (RoomApi host = new RoomApi(ctx); RoomApi peer = new RoomApi(ctx, BuildConfig.PLACE_SEARCH_BASE_URL, peerPrefs)) {
            host.connectBlocking("방장");
            peer.connectBlocking("팀원");
            JSONObject created = host.requestBlocking("POST", "/v1/rooms",
                    TeamCalls.body("name", "투표 마감 검증", "appointmentAtMillis", 1800000000000L), RoomApi.newRequestId());
            String path = "/v1/rooms/" + created.getString("id");
            peer.requestBlocking("POST", "/v1/rooms/join", TeamCalls.body("code", created.getString("code")), RoomApi.newRequestId());
            JSONObject added = peer.requestBlocking("POST", path + "/candidates",
                    TeamCalls.body("name", "테스트 식당", "address", "서울", "category", "식당"), RoomApi.newRequestId());
            String candidate = added.getJSONArray("candidates").getJSONObject(0).getString("id");
            screen = inst.startActivitySync(new Intent(ctx, SharedRoomActivity.class)
                    .putExtra("room_id", created.getString("id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            click(R.id.action_primary);
            awaitView(com.google.android.material.R.id.snackbar_text, "아직 투표한 후보가 없어요", false);
            click(R.id.cand_check);
            awaitView(R.id.cand_vote_label, "갈래요 1", false);
            peer.requestBlocking("PUT", path + "/candidates/" + candidate + "/vote",
                    TeamCalls.body("round", added.getInt("round"), "selected", true), RoomApi.newRequestId());
            click(R.id.action_primary);
            awaitView(R.id.action_primary, "코스 확정", true);
            JSONObject drafted = peer.requestBlocking("GET", path, null, null);
            assertEquals(2, drafted.getJSONArray("candidates").getJSONObject(0).getJSONArray("voters").length());
            assertEquals(candidate, drafted.getJSONArray("course").getJSONObject(0).getString("candidateId"));

            // A different stop time must be shown to the host before the app may confirm it.
            org.json.JSONArray stops = new org.json.JSONArray().put(TeamCalls.body("candidateId", candidate, "time", "14:00"));
            host.requestBlocking("PUT", path + "/course", TeamCalls.body("version", drafted.getInt("version"), "stops", stops), RoomApi.newRequestId());
            click(R.id.action_primary);
            awaitView(com.google.android.material.R.id.snackbar_text, "현재 코스", false);
            assertNotEquals("확정", peer.requestBlocking("GET", path, null, null).getString("status"));
            awaitView(R.id.shared_place_eyebrow, "14:00", false);
            peer.requestBlocking("POST", path + "/messages", TeamCalls.body("text", "시간 확인했어요"), RoomApi.newRequestId());
            click(R.id.action_primary);
            awaitView(R.id.action_primary, "확정 완료", false);
            JSONObject confirmed = peer.requestBlocking("GET", path, null, null);
            assertEquals("확정", confirmed.getString("status"));
            assertEquals("14:00", confirmed.getJSONArray("course").getJSONObject(0).getString("time"));
        } finally {
            Activity current = screen;
            inst.runOnMainSync(() -> { if (current != null) current.finish(); });
            ctx.getSharedPreferences(peerPrefs, 0).edit().clear().commit();
        }
    }

    @Test public void createInviteExchangeReturnAndJoinAnotherRoom() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT>=29 && BuildConfig.TEAM_MODE &&
                BuildConfig.PLACE_SEARCH_BASE_URL.equals("http://10.0.2.2:18767"));
        assertTrue(ctx.getPackageName().endsWith(".frontnextverify"));
        UserPrefs prefs=new UserPrefs(ctx);String old=prefs.getNickname();prefs.setNickname("UI 방문자");
        String namespace="test-peer-"+RoomApi.newRequestId();
        Activity main=null, room=null;
        try(RoomApi peer=new RoomApi(ctx,BuildConfig.PLACE_SEARCH_BASE_URL,namespace)){
            peer.connectBlocking("별도 사용자");
            main=inst.startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            click(R.id.main_create);type(R.id.create_room_name,"클라우드 방 생성 검증");
            click(R.id.create_room_date);click(com.google.android.material.R.id.confirm_button);
            click(R.id.create_room_time);click(R.id.time_ok);
            room=enter(()->click(android.R.id.button1));
            awaitView(R.id.room_title,"클라우드 방 생성 검증",true);
            click(R.id.room_code);
            final String[] code={""};
            inst.runOnMainSync(() -> {
                android.content.ClipboardManager clipboard = ctx.getSystemService(android.content.ClipboardManager.class);
                android.content.ClipData clip = clipboard.getPrimaryClip();
                assertNotNull(clip);
                assertEquals("초대 코드", clip.getDescription().getLabel().toString());
                code[0] = clip.getItemAt(0).getText().toString();
            });
            JSONObject joined=peer.requestBlocking("POST","/v1/rooms/join",TeamCalls.body("code",code[0]),RoomApi.newRequestId());
            String root="/v1/rooms/"+joined.getString("id");
            assertEquals(room.getIntent().getStringExtra("room_id"),joined.getString("id"));
            awaitView(R.id.room_sub,"별도 사용자",true);
            click(R.id.tab_messages);
            type(R.id.room_message_input,"UI에서 보낸 의견");click(R.id.room_message_send);
            boolean received=false;
            for(int i=0;i<30;i++){JSONObject snap=peer.requestBlocking("GET",root,null,null);
                if(snap.getJSONArray("messages").length()>0){assertEquals("UI에서 보낸 의견",snap.getJSONArray("messages").getJSONObject(0).getString("text"));received=true;break;}SystemClock.sleep(100);}
            assertTrue(received);
            peer.requestBlocking("POST",root+"/messages",TeamCalls.body("text","다른 기기에서 답장"),RoomApi.newRequestId());
            // MessageAdapter renders independent server UID as the other participant.
            for(int i=0;i<100;i++){
                final boolean[] visible={false};Activity current=room;
                inst.runOnMainSync(()->{
                    java.util.ArrayList<View> hits=new java.util.ArrayList<>();
                    current.findViewById(R.id.room_messages).findViewsWithText(hits,"다른 기기에서 답장",View.FIND_VIEWS_WITH_TEXT);
                    visible[0]=!hits.isEmpty();
                });
                if(visible[0])break;
                if(i==99)fail("Peer message never reached the room UI");
                SystemClock.sleep(100);
            }
            click(R.id.room_back);room=null;
            JSONObject second=peer.requestBlocking("POST","/v1/rooms",TeamCalls.body("name","동료가 만든 약속","appointmentAtMillis",1800000000000L),RoomApi.newRequestId());
            click(R.id.main_join);type(R.id.join_room_code,second.getString("code"));
            room=enter(()->click(android.R.id.button1));awaitView(R.id.room_title,"동료가 만든 약속",true);
            assertEquals(second.getString("id"),room.getIntent().getStringExtra("room_id"));
        } finally {
            Activity a=room,b=main;inst.runOnMainSync(()->{if(a!=null)a.finish();if(b!=null)b.finish();});
            prefs.setNickname(old);ctx.getSharedPreferences(namespace,0).edit().clear().commit();
        }
    }
}
