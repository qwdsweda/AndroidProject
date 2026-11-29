package com.example.androidproject.data;

import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Run with a disposable API on host port 8766. Does not touch the user's normal session. */
public class RoomApiTest {
    @Test public void twoUsersShareRoomAndReconnect() throws Exception {
        String testBase=InstrumentationRegistry.getArguments().getString("roomApiBaseUrl", "");
        org.junit.Assume.assumeTrue("Start the disposable API and pass roomApiBaseUrl to run integration tests", !testBase.isEmpty());
        String namespace="api-test-"+RoomApi.newRequestId();
        android.content.Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try(RoomApi a=new RoomApi(context,testBase,namespace);
            RoomApi b=new RoomApi(context,testBase,namespace+"-b")) {
            a.connectBlocking("같은 닉네임");b.connectBlocking("같은 닉네임");
            assertNotEquals(a.userId(),b.userId());
            JSONObject room=a.requestBlocking("POST","/v1/rooms",new JSONObject().put("name","Android 연결 검증")
                    .put("appointmentAtMillis",1800000000000L),RoomApi.newRequestId());
            String root="/v1/rooms/"+room.getString("id");
            b.requestBlocking("POST","/v1/rooms/join",new JSONObject().put("code",room.getString("code")),RoomApi.newRequestId());
            Place place=new Place("local-private","테스트 가게","","서울","서울 중구 1","카페",true,false,"네이버 지도","비공개 메모");
            JSONObject body=RoomApi.candidateBody(place);assertFalse(body.has("sourceNote"));
            room=a.requestBlocking("POST",root+"/candidates",body,RoomApi.newRequestId());
            String candidate=room.getJSONArray("candidates").getJSONObject(0).getString("id");
            b.requestBlocking("PUT",root+"/candidates/"+candidate+"/vote",new JSONObject().put("selected",true).put("round",0),RoomApi.newRequestId());
            String key=RoomApi.newRequestId();
            body=new JSONObject().put("text","다른 기기의 의견");
            b.requestBlocking("POST",root+"/messages",body,key);
            b.requestBlocking("POST",root+"/messages",body,key);
            room=a.requestBlocking("GET",root,null,null);
            assertEquals(2,room.getJSONArray("members").length());
            assertEquals(2,room.getJSONArray("messages").length());
            assertEquals("system",room.getJSONArray("messages").getJSONObject(0).getString("type"));
            assertEquals(b.userId(),room.getJSONArray("messages").getJSONObject(1).getString("authorId"));
            assertEquals(1,room.getJSONArray("candidates").getJSONObject(0).getJSONArray("voters").length());
            try(RoomApi again=new RoomApi(context,testBase,namespace)) {
                again.connectBlocking("ignored");assertEquals(a.userId(),again.userId());
                assertEquals(room.getString("id"),again.requestBlocking("GET",root,null,null).getString("id"));
            }
        } finally {
            context.getSharedPreferences(namespace,0).edit().clear().commit();
            context.getSharedPreferences(namespace+"-b",0).edit().clear().commit();
        }
    }
}
