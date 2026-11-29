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
import com.example.androidproject.data.RoomPolling;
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
    private String confirmedNickname;
    private RoomPolling polling;
    private boolean checkVisits;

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
        pause();
        final int attempt=generation;
        checkVisits=true;
        JSONArray cached = api.cachedRooms();
        if (cached != null) showRooms(cached);
        else { ready=false;controls(false);status("참여한 약속을 불러오는 중…"); }
        String name=new UserPrefs(home).getNickname();
        if (cached != null && name.equals(confirmedNickname)) {
            load(attempt);
            return;
        }
        api.connect(name,TeamCalls.callback(me -> {
            if(attempt!=generation)return;
            if(name.equals(me.optString("nickname"))) connected(attempt, name);
            else api.request("PATCH","/v1/me",TeamCalls.body("nickname",name),RoomApi.newRequestId(),
                    TeamCalls.callback(result->connected(attempt, name),e->connectionError(attempt,e)));
        },e->connectionError(attempt,e)));
    }
    private void connected(int attempt, String name) {
        if (attempt != generation) return;
        confirmedNickname = name;
        load(attempt);
    }
    private void load(int attempt){
        if(attempt!=generation)return;
        polling = new RoomPolling(home);
        polling.start(() -> {
            if (attempt != generation) return;
            JSONArray latest = api.cachedRooms();
            if (latest == null) return;
            showRooms(latest);
            if (checkVisits) {
                checkVisits = false;
                visits.refresh();
            }
        }, error -> connectionError(attempt, error));
    }
    private void showRooms(JSONArray items) {
        boolean changed = rooms != items;
        rooms = items;
        ready = true;
        controls(!edits.writing());
        if (changed) notifyDataSetChanged();
        if (rooms.length() == 0) status("참여한 약속이 없어요. 약속을 만들거나 코드로 참여해 보세요.");
        else { status.setVisibility(View.GONE); list.setVisibility(View.VISIBLE); }
    }
    private void connectionError(int attempt,Exception e){
        if (attempt != generation) return;
        JSONArray cached = api.cachedRooms();
        if (cached != null && cached.length() > 0) {
            showRooms(cached);
            Snackbar.make(list, TeamCalls.message(e), Snackbar.LENGTH_LONG)
                    .setAction("다시 시도", v -> refresh()).show();
        } else {
            ready = false;
            status(TeamCalls.message(e) + "\n눌러서 다시 연결");
            controls(false);
        }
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
    void pause() {
        generation++;
        if (polling != null) { polling.close(); polling = null; }
    }
    void close(){pause();api.close();}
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
