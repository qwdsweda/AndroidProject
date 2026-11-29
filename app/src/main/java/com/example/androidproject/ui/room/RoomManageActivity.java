package com.example.androidproject.ui.room;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import com.example.androidproject.common.AppPickers;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import static com.example.androidproject.data.TeamCalls.body;

public final class RoomManageActivity extends FormActivity {
    private RoomApi api;
    private final TeamCalls edits = new TeamCalls();
    private String path;
    private JSONObject room;
    private boolean owner, open;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        screen("약속 관리");
        String id = getIntent().getStringExtra("room_id");
        if (id == null) { finish(); return; }
        path = "/v1/rooms/" + id;
        api = new RoomApi(this);
        load();
    }
    @Override protected void onDestroy() { if(api!=null) api.close(); super.onDestroy(); }
    private void load() {
        api.request("GET",path,null,null,TeamCalls.callback(this::render,e->{
            content.removeAllViews();text(TeamCalls.message(e));action("다시 불러오기",this::load);
        }));
    }
    private void action(String label,Runnable task) { button(label,View.generateViewId(),v->task.run()); }
    private void ask(String label,Runnable task) {
        new MaterialAlertDialogBuilder(this).setMessage(label).setNegativeButton("닫기",null)
                .setPositiveButton("확인",(d,w)->task.run()).show();
    }
    private void write(String method,String suffix,JSONObject data) {
        edits.write(api,method,path+suffix,data,result->{
            if(result.optBoolean("left")) {setResult(RESULT_OK);finish();} else render(result);
        }, e->{Toast.makeText(this,TeamCalls.message(e),Toast.LENGTH_LONG).show();load();});
    }
    /** 재투표 정보: 서버가 안 보내도 빈 객체로 (null 이면 앱이 멈춤) */
    private org.json.JSONObject revote(){org.json.JSONObject r=room==null?null:room.optJSONObject("revote");return r==null?new org.json.JSONObject():r;}
    private JSONObject version() { return body("version",room.optInt("version")); }
    private void render(JSONObject data) {
        room=data; content.removeAllViews();
        owner=api.userId().equals(room.optString("ownerId"));
        open=!"취소".equals(room.optString("status"));
        title(room.optString("name"));text(RoomStore.formatAppointment(room.optLong("appointmentAtMillis"))+" · "+room.optString("status"));
        if(owner && open) {
            action("약속 날짜·시간 변경",this::schedule);
            action("약속 취소",()->ask("이 방의 약속을 취소할까요?",()->write("POST","/cancel",version())));
            JSONArray members=room.optJSONArray("members");
            for(int i=0;i<members.length();i++) {
                JSONObject m=members.optJSONObject(i);
                if(!api.userId().equals(m.optString("id"))) action(m.optString("nickname")+"에게 방장 위임",()->
                    ask("방장 권한을 넘길까요?",()->write("PUT","/owner",body("userId",m.optString("id"),"version",room.optInt("version")))));
            }
        }
        if(!owner || !open) action("방 나가기",()->ask("참여 목록에서 이 방을 나갈까요?",()->write("POST","/leave",version())));
        JSONArray stops=room.optJSONArray("course"), candidates=room.optJSONArray("candidates");
        title("코스");
        boolean editable=owner && open && revote().length()==0;
        for(int i=0;i<stops.length();i++) {
            int pos=i;JSONObject stop=stops.optJSONObject(i);JSONObject c=candidate(stop.optString("candidateId"));
            String label=(i+1)+". "+c.optString("name")+"  "+stop.optString("time");
            if(editable) action(label,()->editStop(pos)); else text(label);
        }
        if(stops.length()==0)text("등록된 코스가 없어요.");
        if(editable) action("코스에 후보 추가",this::addStop);
        title("후보 장소");
        for(int i=0;i<candidates.length();i++) {
            JSONObject c=candidates.optJSONObject(i);String suffix="/candidates/"+c.optString("id");
            text(c.optString("name")+" · "+c.optString("address"));
            action("내 보관함에 저장",()->{
                try {new PlaceRepository(this).saveRoomCandidate(c);Toast.makeText(this,"보관함에 저장했어요.",Toast.LENGTH_SHORT).show();}
                catch(Exception e){error(e);}
            });
            if(open && revote().length()==0 && (owner || api.userId().equals(c.optString("addedById"))))
                action("후보 삭제",()->ask("코스와 후보 의견에서도 이 장소를 삭제할까요?",()->write("DELETE",suffix,version())));
            if(open && c.optInt("commentCount")>0) action("내 후보 의견 관리",()->api.request("GET",path+suffix+"/comments?latest=true",null,null,
                    TeamCalls.callback(result->deletePicker(suffix+"/comments",result.optJSONArray("items")),e->error(new Exception(TeamCalls.message(e))))));
        }
        if(open) action("내 대화 삭제",()->deletePicker("/messages",room.optJSONArray("messages")));
    }
    private void deletePicker(String suffix,JSONArray messages) {
        List<JSONObject> mine=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(int i=0;i<messages.length();i++) {
            JSONObject m=messages.optJSONObject(i);
            if(api.userId().equals(m.optString("authorId"))) {mine.add(m);labels.add(m.optString("text"));}
        }
        if(mine.isEmpty()){Toast.makeText(this,"최근 대화에 내가 쓴 글이 없어요.",Toast.LENGTH_SHORT).show();return;}
        new MaterialAlertDialogBuilder(this).setTitle("삭제할 내 글").setItems(labels.toArray(new String[0]),(d,i)->
                ask("선택한 글을 삭제할까요?",()->write("DELETE",suffix+"/"+mine.get(i).optLong("seq"),body()))).show();
    }
    private void schedule() {
        int version=room.optInt("version");Calendar date=Calendar.getInstance();
        date.setTimeInMillis(room.optLong("appointmentAtMillis"));
        AppPickers.pickDate(this,"약속 날짜",date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH),
            (year,month,day)->AppPickers.pickTime(this,"약속 시간",date.get(Calendar.HOUR_OF_DAY),date.get(Calendar.MINUTE),(h,m)->{
                date.clear();date.set(year,month,day,h,m);
                write("PUT","/schedule",body("version",version,"appointmentAtMillis",date.getTimeInMillis()));
            }));
    }
    private JSONObject candidate(String id) {
        JSONArray all=room.optJSONArray("candidates");
        for(int i=0;i<all.length();i++) if(all.optJSONObject(i).optString("id").equals(id))return all.optJSONObject(i);
        throw new IllegalStateException("후보를 찾지 못했어요.");
    }
    private ArrayList<JSONObject> stops() {
        JSONArray course=room.optJSONArray("course");ArrayList<JSONObject> stops=new ArrayList<>();
        for(int i=0;i<course.length();i++) stops.add(course.optJSONObject(i));
        return stops;
    }
    private void saveStops(int version,List<JSONObject> stops) {
        write("PUT","/course",body("version",version,"stops",new JSONArray(stops)));
    }
    private void editStop(int index) {
        ArrayList<JSONObject> stops=stops(); int version=room.optInt("version");JSONObject stop=stops.get(index);
        List<String> choices=new ArrayList<>(Arrays.asList("시간 지정","시간 지우기","코스에서 제외"));
        if(index>0)choices.add("한 칸 앞으로");
        if(index+1<stops.size())choices.add("한 칸 뒤로");
        new MaterialAlertDialogBuilder(this).setTitle(candidate(stop.optString("candidateId")).optString("name"))
                .setItems(choices.toArray(new String[0]),(d,i)->{
            String choice=choices.get(i);
            if(choice.equals("시간 지정")){
                String[] at=stop.optString("time").split(":");
                AppPickers.pickTime(this,"방문 시간",at.length==2?Integer.parseInt(at[0]):12,at.length==2?Integer.parseInt(at[1]):0,(h,m)->{
                    stops.set(index,body("candidateId",stop.optString("candidateId"),"time",String.format(Locale.ROOT,"%02d:%02d",h,m)));saveStops(version,stops);
                });return;
            }
            if(choice.equals("코스에서 제외")) stops.remove(index);
            else if(choice.equals("시간 지우기")) stops.set(index,body("candidateId",stop.optString("candidateId"),"time",""));
            else Collections.swap(stops,index,index+(choice.equals("한 칸 앞으로")?-1:1));
            saveStops(version,stops);
        }).show();
    }
    private void addStop() {
        int version=room.optInt("version");ArrayList<JSONObject> stops=stops();
        Set<String> existing=new HashSet<>();for(JSONObject s:stops)existing.add(s.optString("candidateId"));
        List<String> ids=new ArrayList<>(),labels=new ArrayList<>();JSONArray candidates=room.optJSONArray("candidates");
        for(int i=0;i<candidates.length();i++){JSONObject c=candidates.optJSONObject(i);if(existing.contains(c.optString("id")))continue;
            ids.add(c.optString("id"));labels.add(c.optString("name")+" · "+c.optString("address"));}
        if(ids.isEmpty()){Toast.makeText(this,"추가할 후보가 없어요.",Toast.LENGTH_SHORT).show();return;}
        new MaterialAlertDialogBuilder(this).setTitle("코스에 추가할 장소").setItems(labels.toArray(new String[0]),(d,i)->{
            stops.add(body("candidateId",ids.get(i),"time",""));saveStops(version,stops);
        }).show();
    }
}
