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
    private final com.example.androidproject.common.MoaLoading loader = new com.example.androidproject.common.MoaLoading();
    private final RecyclerView list;
    private final TextView status;
    private final RoomApi api;
    private final RoomApi profileApi;
    private final TeamCalls nicknameEdits = new TeamCalls();
    private final View nicknameRetry;
    private final VisitFlow visits;
    private final TeamCalls edits=new TeamCalls();
    private JSONArray rooms=new JSONArray();
    private boolean ready=false;
    private boolean refreshing;
    private int generation;
    private String confirmedNickname;
    private RoomPolling polling;
    private JSONArray lastList;
    private long lastDay;
    private boolean lastShowAll;
    private boolean awaitingFirstList;

    TeamLobby(MainActivity home,RecyclerView list){
        this.home=home; this.list=list;
        api=new RoomApi(home);visits=new VisitFlow(home,api);
        // Profile writes share a queue with identity checks, independent of room actions and polling.
        profileApi = new RoomApi(home);
        nicknameRetry = home.findViewById(R.id.main_nickname_retry);
        status=home.findViewById(R.id.main_rooms_empty);
        home.findViewById(R.id.main_rooms_retry).setOnClickListener(v->refresh(true));
        list.setAdapter(this);
    }
    private void showList(){
        home.findViewById(R.id.main_rooms_state).setVisibility(View.GONE);status.setVisibility(View.GONE);
        list.setVisibility(View.VISIBLE);
    }
    /** 서버 응답 전엔 타일을 흐리게만 하고 눌리게 둔다 → 누르면 blockedReason() 안내 (막힌 이유를 모른 채 안 눌리는 것 방지) */
    private void controls(boolean on){
        home.findViewById(R.id.main_create).setAlpha(on?1f:0.45f);
        home.findViewById(R.id.main_join).setAlpha(on?1f:0.45f);
    }
    static final String OFFLINE="서버에 연결되지 않았어요.";
    /** 약속 만들기·참여를 지금 못 하는 이유. 할 수 있으면 null */
    String blockedReason(){
        if(edits.writing())return "처리 중이에요. 잠시만 기다려 주세요.";
        // 목록을 불러오는 중이어도 막지 않는다: 이미 연결돼 있으면 바로, 연결 중이면 연결되는 대로 이어서 처리
        if(!ready && !refreshing)return OFFLINE;
        return null;
    }
    private void status(String title,String message,boolean loading,boolean retry) {
        ((TextView)home.findViewById(R.id.main_rooms_state_title)).setText(title);
        status.setText(message);status.setVisibility(View.VISIBLE);
        home.findViewById(R.id.main_rooms_state).setVisibility(View.VISIBLE);
        home.findViewById(R.id.main_rooms_loading).setVisibility(loading?View.VISIBLE:View.GONE);
        home.findViewById(R.id.main_rooms_retry).setVisibility(retry?View.VISIBLE:View.GONE);
        list.setVisibility(View.GONE);
    }
    void refresh(){refresh(false);}
    void refresh(boolean force){
        if (!force && (refreshing || polling != null)) return;
        pause();
        final int attempt = generation;
        awaitingFirstList = true;
        JSONArray cached = api.cachedRooms();
        updateRooms(cached);
        String name = new UserPrefs(home).getNickname();
        ready = cached != null && name.equals(confirmedNickname);
        controls(ready);
        if (rooms.length() == 0) {
            list.postDelayed(() -> {
                if (attempt == generation && awaitingFirstList && refreshing && rooms.length() == 0)
                    status("약속을 불러오는 중이에요.","서버 응답을 기다리고 있어요.",true,false);
            }, 8000);
        }
        if (ready) { load(attempt, null); return; }
        listLoading();
        profileApi.connect(name, TeamCalls.callback(me -> {
            if (attempt != generation) return;
            confirmedNickname = me.optString("nickname");
            ready = true;
            controls(!edits.writing());
            load(attempt, name.equals(confirmedNickname) ? null : name);
            runPending();
        }, e -> connectionError(attempt,e)));
    }

    private void saveNickname(int attempt, String name) {
        if (attempt != generation || nicknameEdits.writing()) return;
        nicknameRetry.setVisibility(View.GONE);
        confirmedNickname = null; // A timed-out write may still have reached the server.
        nicknameEdits.write(profileApi, "PATCH", "/v1/me", TeamCalls.body("nickname", name), result -> {
            if (attempt == generation) confirmedNickname = result.optString("nickname");
        }, error -> {
            if (attempt != generation) return;
            nicknameRetry.setOnClickListener(v -> saveNickname(attempt, name));
            nicknameRetry.setVisibility(View.VISIBLE);
        });
    }

    private void runPending() {
        if (pending != null) {
            Runnable action = pending;
            pending = null;
            loader.hide();
            action.run();
        }
    }
    private void load(int attempt, String nicknameToSave) {
        polling = new RoomPolling(home);
        polling.start(this::listLoading, () -> {
            if (attempt != generation) return;
            JSONArray items = api.cachedRooms();
            if (items == null) return;
            refreshing = false;
            ready = true;
            controls(!edits.writing());
            updateRooms(items);
            showRoomsOrEmpty(items);
            runPending();
            if (awaitingFirstList) {
                awaitingFirstList = false;
                visits.refresh();
                if (nicknameToSave != null) saveNickname(attempt, nicknameToSave);
            }
        }, e -> connectionError(attempt,e));
    }
    private void listLoading() {
        refreshing = true;
        if (rooms.length() > 0) showList();
        else status("약속을 불러오는 중이에요.","잠시만 기다려 주세요.",true,false);
    }

    void onRoomFilterChanged() {
        JSONArray items = api.cachedRooms();
        if (items == null) return;
        updateRooms(items);
        if (refreshing) listLoading();
        else if (ready || items.length() > 0) showRoomsOrEmpty(items);
    }

    private void showRoomsOrEmpty(JSONArray items) {
        if (rooms.length() > 0) {
            showList();
        } else if (items.length() > 0) {
            status("다가오는 약속이 없어요.", "전체보기에서 지난 약속방에 다시 들어갈 수 있어요.", false, false);
        } else {
            status("참여한 약속이 없어요.", "약속을 만들거나 코드로 참여해 보세요.", false, false);
        }
    }

    private void updateRooms(JSONArray items) {
        long today = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR);
        boolean showAll = home.showsAllRooms();
        if (lastList == items && lastDay == today && lastShowAll == showAll) return;
        lastList = items;
        lastDay = today;
        lastShowAll = showAll;
        rooms = sortByDate(items, showAll);
        notifyDataSetChanged();
    }

    /** 다가오는 약속은 가까운 순, 전체보기에서는 그 뒤에 지난 약속을 최근 순으로 표시한다. */
    private static JSONArray sortByDate(JSONArray items, boolean showAll) {
        java.util.List<JSONObject> upcoming = new java.util.ArrayList<>(), past = new java.util.ArrayList<>();
        if (items != null) for (int i = 0; i < items.length(); i++) {
            JSONObject room = items.optJSONObject(i);
            if (room == null) continue;
            long time = room.optLong("appointmentAtMillis");
            if (time <= 0 || com.example.androidproject.common.Ui.daysFromToday(time) >= 0) upcoming.add(room);
            else if (showAll) past.add(room);
        }
        java.util.Collections.sort(upcoming, (a,b) -> Long.compare(a.optLong("appointmentAtMillis"), b.optLong("appointmentAtMillis")));
        java.util.Collections.sort(past, (a,b) -> Long.compare(b.optLong("appointmentAtMillis"), a.optLong("appointmentAtMillis")));
        JSONArray out = new JSONArray();
        for (JSONObject room : upcoming) out.put(room);
        for (JSONObject room : past) out.put(room);
        return out;
    }
    private void connectionError(int attempt,Exception e){
        if (attempt != generation) return;
        boolean waitingForList = refreshing;
        refreshing = false;
        if (pending != null) {
            pending = null;
            loader.hide();
            Snackbar.make(list.getRootView(), TeamCalls.message(e), Snackbar.LENGTH_LONG).show();
        }
        JSONArray cached = api.cachedRooms();
        updateRooms(cached);
        // A later room-detail fetch can fail after the list already reached the screen.
        if (rooms.length() > 0) {
            showList();
            return;
        }
        if (cached != null && !waitingForList) return;
        ready = false;
        confirmedNickname = null;
        controls(false);
        status("약속을 불러오지 못했어요",TeamCalls.message(e),false,true);
    }
    void create(String name,long time){ submit("/v1/rooms", TeamCalls.body("name",name,"appointmentAtMillis",time)); }
    void join(String code){ submit("/v1/rooms/join",TeamCalls.body("code",code)); }
    /** 서버 연결 중에 누른 약속 만들기·참여: 연결되면 이어서 보낸다 */
    private Runnable pending;
    private void submit(String path,JSONObject body){
        if(edits.writing())return;
        if(!ready){
            if(!refreshing)return;
            pending=()->submit(path,body);
            loader.show(home,"서버를 깨우는 중이에요");
            return;
        }
        controls(false);
        loader.show(home, path.endsWith("join") ? "약속방에 들어가는 중이에요" : "약속방을 만드는 중이에요");
        edits.write(api,"POST",path,body,r->{loader.hide();controls(true);open(r);},e->{
            loader.hide(); controls(true); Snackbar.make(list.getRootView(),TeamCalls.message(e),Snackbar.LENGTH_INDEFINITE)
                    .setAction("다시 시도", v->submit(path,body)).show();
        });
    }
    private void open(JSONObject room){
        home.startActivity(new Intent(home,SharedRoomActivity.class).putExtra("room_id",room.optString("id")));
    }
    void pause() {
        generation++;
        nicknameRetry.setVisibility(View.GONE);
        nicknameRetry.setOnClickListener(null);
        if (pending != null) { pending = null; loader.hide(); }
        refreshing = false;
        if (polling != null) { polling.close(); polling = null; }
    }
    void close(){pause();loader.hide();profileApi.close();api.close();}
    static final class Card extends RecyclerView.ViewHolder {
        Card(View view){super(view);}
    }
    @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent,int type){
        return new Card(LayoutInflater.from(home).inflate(R.layout.item_room,parent,false));
    }
    @Override public void onBindViewHolder(@NonNull Card card,int i){
        JSONObject r=rooms.optJSONObject(i);View v=card.itemView;
        long when=r.optLong("appointmentAtMillis");
        ((TextView)v.findViewById(R.id.room_name)).setText(r.optString("name"));
        boolean confirmed="확정".equals(r.optString("status"));
        java.util.Calendar c=java.util.Calendar.getInstance();c.setTimeInMillis(when);
        String time=when>0?com.example.androidproject.common.AppPickers.formatKorean(c.get(java.util.Calendar.HOUR_OF_DAY),c.get(java.util.Calendar.MINUTE)):"시간 미정";
        ((TextView)v.findViewById(R.id.room_meta)).setText(time+" · "+r.optInt("memberCount")+"명 · 후보 "+r.optInt("candidateCount")+"곳");
        com.example.androidproject.common.Ui.bindDateBadge(v,when,confirmed);
        boolean upcoming=when>0&&com.example.androidproject.common.Ui.daysFromToday(when)>=0;
        com.example.androidproject.common.Ui.highlightDday(v,i==0&&upcoming);
        // 서버 목록에는 내 투표 여부가 없어서, 재투표만 할 일로 보여 준다
        TextView action=v.findViewById(R.id.room_action);
        boolean revote=upcoming&&"재투표 중".equals(r.optString("status"));
        action.setText(revote?"재투표해 주세요":"");action.setVisibility(revote?View.VISIBLE:View.GONE);
        v.findViewById(R.id.room_divider).setVisibility(i==rooms.length()-1?View.INVISIBLE:View.VISIBLE);
        v.setOnClickListener(hit->open(r));
    }
    @Override public int getItemCount(){return rooms.length();}
}
