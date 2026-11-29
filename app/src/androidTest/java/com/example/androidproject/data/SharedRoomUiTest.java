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
