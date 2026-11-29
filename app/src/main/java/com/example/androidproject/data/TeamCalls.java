package com.example.androidproject.data;

import org.json.JSONException;
import org.json.JSONObject;

/** API helpers for foreground team screens. Keep the same key on ambiguous transport failures. */
public final class TeamCalls {
    public interface Result { void accept(JSONObject value); }
    public interface Error { void accept(Exception error); }
    public static RoomApi.Callback callback(Result result, Error error) {
        return new RoomApi.Callback() {
            public void success(JSONObject value) { result.accept(value); }
            public void failure(Exception e) { error.accept(e); }
        };
    }
    public static JSONObject body(Object... pairs) {
        JSONObject b=new JSONObject();
        try { for(int i=0;i<pairs.length;i+=2) b.put((String)pairs[i],pairs[i+1]); }
        catch(JSONException e) { throw new IllegalArgumentException(e); }
        return b;
    }
    private String signature="", key="";
    private boolean pending;
    public boolean writing(){return pending;}
    public void write(RoomApi api,String method,String path,JSONObject body,Result success,Error failure) {
        if(pending) return;
        String next=method+path+body.toString();
        if(!next.equals(signature)){ signature=next; key=RoomApi.newRequestId(); }
        pending=true;
        api.request(method,path,body,key,callback(value -> {
            pending=false; signature=""; success.accept(value);
        }, e -> {
            pending=false;
            if(e instanceof RoomApi.ApiException && ((RoomApi.ApiException)e).status<500) signature="";
            failure.accept(e);
        }));
    }
    public static String message(Exception e) {
        if(e instanceof RoomApi.ApiException){
            RoomApi.ApiException api=(RoomApi.ApiException)e;
            if(api.code.equals("WORKER_UNAVAILABLE"))return "서버를 시작하고 있어요. 잠시 후 다시 시도해 주세요.";
            if(api.code.equals("VERSION_CONFLICT") || api.code.equals("ROUND_CONFLICT"))return "다른 참여자가 먼저 변경했어요. 최신 내용을 확인한 뒤 다시 시도해 주세요.";
            if(api.code.equals("NO_VOTES"))return "아직 투표한 후보가 없어요. 후보 옆 ‘갈래요’를 누른 뒤 투표를 마쳐 주세요.";
            if(api.code.equals("COURSE_NOT_READY"))return "투표와 재투표를 마쳐 코스를 만든 뒤 확정해 주세요.";
            if(api.code.equals("COURSE_EXISTS"))return "이미 코스가 만들어졌어요. 일정에서 확인해 주세요.";
            if(api.code.equals("ROOM_CANCELLED"))return "취소한 약속이에요.";
            if(api.code.equals("REVOTE_ACTIVE"))return "재투표를 마친 뒤 변경해 주세요.";
            if(api.code.equals("VISIT_NOT_DUE"))return "약속 다음 날부터 방문 여부를 남길 수 있어요.";
            if(api.code.equals("SEARCH_UNAVAILABLE"))return "장소 검색에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.";
            if(api.status==404)return "해당 방이나 초대 코드를 찾지 못했어요.";
            if(api.code.equals("TEAM_ONLY"))return "팀 접속 키를 확인해 주세요.";
            return api.getMessage();
        }
        return "서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.";
    }
}
