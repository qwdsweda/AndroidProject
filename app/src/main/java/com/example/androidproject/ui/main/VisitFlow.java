package com.example.androidproject.ui.main;

import android.widget.Toast;
import androidx.lifecycle.Lifecycle;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.settings.VisitChoices;
import org.json.JSONArray;
import org.json.JSONObject;

final class VisitFlow {
    private final MainActivity home;
    private final RoomApi api;
    private final TeamCalls edits=new TeamCalls();
    private boolean busy;
    VisitFlow(MainActivity home,RoomApi api){this.home=home;this.api=api;}
    void refresh(){
        if(busy || !foreground())return;
        busy=true;
        api.request("GET","/v1/visits",null,null,TeamCalls.callback(result->{
            try {
                PlaceRepository repo=new PlaceRepository(home);
                JSONArray history=result.getJSONArray("history");
                for(int i=0;i<history.length();i++)repo.applyVisit(history.getJSONObject(i),api.userId());
                JSONArray pending=result.getJSONArray("pending");busy=false;
                if(pending.length()>0 && foreground())process(pending.getJSONObject(0));
            }catch(Exception e){fail(e);}
        },this::fail));
    }
    private boolean foreground(){return !home.isFinishing() && home.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED);}
    private void process(JSONObject room){
        busy=true;int mode=new UserPrefs(home).getVisitMode();
        if(mode==0){
            VisitChoices.show(home,room,false,(ids,remember,skip)->save(room,ids,skip?"skip":"manual",remember),
                    ()->{if(!edits.writing())busy=false;});
        }else {
            JSONArray ids=new JSONArray(), places=room.optJSONArray("places");
            if(mode==1)for(int i=0;i<places.length();i++)ids.put(places.optJSONObject(i).optString("id"));
            save(room,ids,mode==1?"auto":"skip",false);
        }
    }
    private void save(JSONObject r,JSONArray ids,String mode,boolean remember){
        edits.write(api,"POST","/v1/rooms/"+r.optString("roomId")+"/visits",
            TeamCalls.body("version",r.optInt("version"),"mode",mode,"candidateIds",ids),receipt->{
                try{
                    new PlaceRepository(home).applyVisit(receipt,api.userId());
                    if(remember)new UserPrefs(home).setVisitMode(mode.equals("skip")?2:1);
                    busy=false;refresh();
                }catch(Exception e){fail(e);}
            },this::fail);
    }
    private void fail(Exception e){
        busy=false;
        if(foreground())Toast.makeText(home,"방문 기록 · "+TeamCalls.message(e),Toast.LENGTH_LONG).show();
    }
}
