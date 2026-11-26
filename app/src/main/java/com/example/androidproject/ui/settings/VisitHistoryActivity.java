package com.example.androidproject.ui.settings;

import android.os.Bundle;
import android.view.View;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.*;
import org.json.JSONArray;
import org.json.JSONObject;

public final class VisitHistoryActivity extends FormActivity {
    private RoomApi api;
    private final TeamCalls edits=new TeamCalls();
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);screen("내 방문 이력");api=new RoomApi(this);load();
    }
    private void load(){
        content.removeAllViews();text("방문 기록을 불러오고 있어요.");
        String name=new UserPrefs(this).getNickname();
        api.connect(name.isEmpty()?"사용자":name,TeamCalls.callback(me->api.request("GET","/v1/visits",null,null,
                TeamCalls.callback(this::render,this::fail)),this::fail));
    }
    private void fail(Exception e){
        content.removeAllViews();text(TeamCalls.message(e));button("다시 시도",View.generateViewId(),v->load());
    }
    private void render(JSONObject result){
        content.removeAllViews();int count=0;
        String filter=getIntent().getStringExtra("name"), address=getIntent().getStringExtra("address");
        JSONArray history=result.optJSONArray("history");
        for(int i=0;i<history.length();i++){
            JSONObject record=history.optJSONObject(i);
            try {new PlaceRepository(this).applyVisit(record,api.userId());}catch(Exception e){fail(e);return;}
            JSONArray places=record.optJSONArray("places");StringBuilder names=new StringBuilder();
            for(int k=0;k<places.length();k++){
                JSONObject p=places.optJSONObject(k);
                if(filter!=null && !(filter.equals(p.optString("name")) && p.optString("address").equals(address)))continue;
                if(names.length()>0)names.append("\n");names.append(p.optString("name"));
            }
            if(names.length()==0)continue;
            count++;title(record.optString("name"));text(RoomStore.formatAppointment(record.optLong("appointmentAtMillis"))+
                    (record.optString("mode").equals("auto")?" · 자동 보관":" · 직접 보관")+"\n"+names);
            button("방문 기록 수정·삭제",View.generateViewId(),v->VisitChoices.show(this,record,true,(ids,remember,skip)->
                edits.write(api,"PUT","/v1/visits/"+record.optString("roomId"),TeamCalls.body("revision",record.optInt("revision"),"candidateIds",ids),
                    updated->load(),this::fail),()->{}));
        }
        if(count==0)text("남긴 방문 기록이 없어요.");
    }
    @Override protected void onDestroy(){if(api!=null)api.close();super.onDestroy();}
}
