package com.example.androidproject.ui.main;

import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidproject.R;
import com.example.androidproject.data.RoomApi;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.TeamCalls;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.room.SharedRoomActivity;
import com.google.android.material.snackbar.Snackbar;
import org.json.JSONArray;
import org.json.JSONObject;

final class TeamLobby extends RecyclerView.Adapter<TeamLobby.Card> {
    private final MainActivity home;
    private final RecyclerView list;
    private final TextView status;
    private final RoomApi api;
    private final VisitFlow visits;
    private final TeamCalls edits=new TeamCalls();
    private JSONArray rooms=new JSONArray();
    private boolean ready=false;
    private int generation;

    TeamLobby(MainActivity home,RecyclerView list){
        this.home=home; this.list=list;
        api=new RoomApi(home);visits=new VisitFlow(home,api);
        status=home.findViewById(R.id.main_rooms_empty);
        status.setOnClickListener(v->refresh());
        list.setAdapter(this);
    }
    private void controls(boolean on){
        home.findViewById(R.id.main_create).setEnabled(on);
        home.findViewById(R.id.main_join).setEnabled(on);
    }
    private void status(String message) {
        status.setText(message);status.setVisibility(View.VISIBLE);list.setVisibility(View.GONE);
    }
    void refresh(){
        final int attempt=++generation;
        ready=false;controls(false);status("참여한 약속을 불러오는 중…");
        String name=new UserPrefs(home).getNickname();
        api.connect(name,TeamCalls.callback(me -> {
            if(attempt!=generation)return;
            if(name.equals(me.optString("nickname"))) load(attempt);
            else api.request("PATCH","/v1/me",TeamCalls.body("nickname",name),RoomApi.newRequestId(),
                    TeamCalls.callback(result->load(attempt),e->connectionError(attempt,e)));
        },e->connectionError(attempt,e)));
    }
    private void load(int attempt){
        if(attempt!=generation)return;
        api.request("GET","/v1/rooms",null,null,TeamCalls.callback(result->{
            if(attempt!=generation)return;
            rooms=result.optJSONArray("items"); if(rooms==null)rooms=new JSONArray();
            ready=true;controls(true);notifyDataSetChanged();visits.refresh();
            if(rooms.length()==0)status("참여한 약속이 없어요. 약속을 만들거나 코드로 참여해 보세요.");
            else { status.setVisibility(View.GONE);list.setVisibility(View.VISIBLE); }
        },e->connectionError(attempt,e)));
    }
    private void connectionError(int attempt,Exception e){
        if(attempt==generation){ status(TeamCalls.message(e)+"\n눌러서 다시 연결"); controls(false); }
    }
    void create(String name,long time){ submit("/v1/rooms", TeamCalls.body("name",name,"appointmentAtMillis",time)); }
    void join(String code){ submit("/v1/rooms/join",TeamCalls.body("code",code)); }
    private void submit(String path,JSONObject body){
        if(!ready || edits.writing())return;
        controls(false);
        edits.write(api,"POST",path,body,r->{controls(true);open(r);},e->{
            controls(true); Snackbar.make(list.getRootView(),TeamCalls.message(e),Snackbar.LENGTH_INDEFINITE)
                    .setAction("다시 시도", v->submit(path,body)).show();
        });
    }
    private void open(JSONObject room){
        home.startActivity(new Intent(home,SharedRoomActivity.class).putExtra("room_id",room.optString("id")));
    }
    void close(){api.close();}
    static final class Card extends RecyclerView.ViewHolder {
        Card(View view){super(view);}
    }
    @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent,int type){
        return new Card(LayoutInflater.from(home).inflate(R.layout.item_room,parent,false));
    }
    @Override public void onBindViewHolder(@NonNull Card card,int i){
        JSONObject r=rooms.optJSONObject(i);View v=card.itemView;
        ((TextView)v.findViewById(R.id.room_name)).setText(r.optString("name"));
        ((TextView)v.findViewById(R.id.room_status)).setText(r.optString("status"));
        ((TextView)v.findViewById(R.id.room_meta)).setText(RoomStore.formatAppointment(r.optLong("appointmentAtMillis"))
                +"\n"+r.optInt("memberCount")+"명 참여 · 후보 "+r.optInt("candidateCount")+"곳");
        v.findViewById(R.id.room_members).setVisibility(View.GONE);
        v.setOnClickListener(hit->open(r));
    }
    @Override public int getItemCount(){return rooms.length();}
}
