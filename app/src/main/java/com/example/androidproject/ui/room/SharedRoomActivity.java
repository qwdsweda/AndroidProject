package com.example.androidproject.ui.room;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.R;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.map.MapPin;
import com.example.androidproject.ui.map.SavedPlacesMap;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;
import static com.example.androidproject.data.TeamCalls.body;

/** Shared-room UI: only confirmed server snapshots change the displayed room state. */
public final class SharedRoomActivity extends AppCompatActivity {
    private final androidx.activity.result.ActivityResultLauncher<android.content.Intent> manage=registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),result->{if(result.getResultCode()==RESULT_OK)finish();});
    private final Handler clock=new Handler(Looper.getMainLooper());
    private final TeamCalls edits=new TeamCalls();
    /** 방을 처음 열 때만 모아밥 로딩 (다시 불러올 때는 조용히) */
    private final com.example.androidproject.common.MoaLoading loader=new com.example.androidproject.common.MoaLoading();
    private final int[] tabs={R.id.tab_candidates,R.id.tab_map,R.id.tab_course,R.id.tab_messages};
    private int tab=0;
    private boolean candidateMap;
    private JSONObject room;
    private RoomApi api;
    private String path, selected="", selectedCourse="";
    private boolean active, reading, offline, previewReady, refreshingAction;
    private EditText input;
    private RecyclerView messages;
    private SavedPlacesMap map, courseMap;
    private final Rows chat=new Rows(3), candidates=new Rows(0), course=new Rows(2);
    private final SimpleDateFormat time=new SimpleDateFormat("HH:mm",Locale.KOREA);

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        String id=getIntent().getStringExtra("room_id");
        if(!BuildConfig.TEAM_MODE || id==null || !id.matches("[a-f0-9-]{36}")){finish();return;}
        path="/v1/rooms/"+id;api=new RoomApi(this);
        EdgeToEdge.enable(this);setContentView(R.layout.activity_room);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.room_root),(v,insets)->{
            androidx.core.graphics.Insets p=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.ime());
            v.setPadding(p.left,p.top,p.right,p.bottom);
            boolean ime=insets.isVisible(WindowInsetsCompat.Type.ime());
            visible(R.id.room_summary,!ime);
            visible(R.id.room_meta_row,!ime && offline);visible(R.id.room_compact_title,ime);
            return insets;
        });
        messages=rows(R.id.room_messages,chat);rows(R.id.room_candidates,candidates);rows(R.id.course_list,course);
        map=new SavedPlacesMap(this,R.id.room_map,findViewById(R.id.room_map_status),saved!=null && saved.getInt("tab",3)==1,null);
        courseMap=new SavedPlacesMap(this,R.id.course_map,findViewById(R.id.course_map_status),saved!=null && saved.getInt("tab",3)==2,null);
        map.setOnPinClick(pin->{selected=pin.id;render();});
        courseMap.setOnPinClick(pin->{selectedCourse=pin.id;JSONObject candidate=findCandidate(pin.id);if(candidate!=null)options(candidate);});
        visible(R.id.room_manage,true);
        findViewById(R.id.room_manage).setOnClickListener(v->manage.launch(new android.content.Intent(this,RoomManageActivity.class).putExtra("room_id",id)));
        input=findViewById(R.id.room_message_input);
        findViewById(R.id.room_message_send).setOnClickListener(v->sendMessage());
        input.setOnEditorActionListener((v,action,e)->{if(action!=EditorInfo.IME_ACTION_SEND)return false;sendMessage();return true;});
        findViewById(R.id.room_back).setOnClickListener(v->finish());
        findViewById(R.id.room_code).setOnClickListener(v->{if(room==null)return;
            ClipboardManager clipboard=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("초대 코드",room.optString("code")));notice("초대 코드를 복사했어요.");});
        findViewById(R.id.room_member_button).setOnClickListener(v->{if(room!=null)
            new MaterialAlertDialogBuilder(this).setTitle("참여자").setItems(names().toArray(new String[0]),null).setPositiveButton("닫기",null).show();});
        for(int i=0;i<tabs.length;i++){final int target=i;findViewById(tabs[i]).setOnClickListener(v->selectTab(target));}
        findViewById(R.id.tab_candidates).setOnClickListener(v->selectTab(candidateMap?1:0));
        findViewById(R.id.room_view_list).setOnClickListener(v->selectTab(0));
        // v7: '장소' 탭은 늘 후보부터, 토글 '코스'는 일정, 지도 '크게'는 큰 후보 지도, 날짜 줄을 누르면 참여자
        findViewById(R.id.tab_candidates).setOnClickListener(v->selectTab(0));
        findViewById(R.id.tab_map).setOnClickListener(v->selectTab(2));
        findViewById(R.id.map_expand).setOnClickListener(v->selectTab(1));
        findViewById(R.id.room_sub).setOnClickListener(v->findViewById(R.id.room_member_button).performClick());
        findViewById(R.id.action_secondary).setOnClickListener(v->{if(room==null)return;
            if(tab==2)selectTab(candidateMap?1:0);else addPlace();});
        findViewById(R.id.action_primary).setOnClickListener(v->{if(room==null)return;
            if(tab!=2 && array("course").length()>0){tab=2;render();return;}
            if (!busy()) finishVotingOrCourse(tab == 2, room, true);
        });
        findViewById(R.id.map_card).setOnClickListener(v->{JSONObject c=findCandidate(selected);if(c!=null)options(c);});
        findViewById(R.id.room_invite_text).setOnClickListener(v->{if(offline)fetch();});
        if(saved!=null) {tab=saved.getInt("tab",0);candidateMap=saved.getBoolean("candidate_map",tab==1);
            selected=saved.getString("selected","");selectedCourse=saved.getString("selected_course","");}
        render();
        api.readCachedRoom(id, TeamCalls.callback(cached -> {
            if (cached != null && room == null) apply(cached);
            startLiveUpdates();
        }, ignored -> startLiveUpdates()));
    }
    private void startLiveUpdates() {
        previewReady = true;
        if (active) fetch();
    }
    @Override protected void onSaveInstanceState(@NonNull Bundle state){super.onSaveInstanceState(state);state.putInt("tab",tab);
        state.putBoolean("candidate_map",candidateMap);state.putString("selected",selected);state.putString("selected_course",selectedCourse);}
    @Override protected void onResume(){super.onResume();active=true;idle=0;if(map!=null)map.onResume();if(courseMap!=null)courseMap.onResume();if(api!=null && previewReady)fetch();}
    @Override protected void onPause(){active=false;clock.removeCallbacksAndMessages(null);if(map!=null)map.onPause();if(courseMap!=null)courseMap.onPause();super.onPause();}
    @Override protected void onDestroy(){loader.hide();if(api!=null)api.close();if(map!=null)map.close();if(courseMap!=null)courseMap.close();super.onDestroy();}
    /**
     * 다시 불러오기 간격: 바뀐 게 없을수록 천천히 (3.5초 → 7초 → 15초 → 30초),
     * 연결이 끊기면 8초부터 두 배씩 최대 1분. 무언가 바뀌거나 내가 고치면 다시 빠르게.
     */
    private int idle, failures;
    private boolean stopped;
    private long nextDelay(){
        if(offline)return Math.min(60000L,8000L<<Math.min(failures-1,3));
        return idle<3?3500:idle<8?7000:idle<20?15000:30000;
    }
    private void schedule(){clock.removeCallbacksAndMessages(null);if(active && !stopped)clock.postDelayed(this::fetch,nextDelay());}
    /** 방이 지워졌거나(404) 나갔거나(403) 하면 계속 묻지 않고 알려 준 뒤 닫는다 */
    private boolean gone(Exception e){
        if(!(e instanceof com.example.androidproject.data.RoomApi.ApiException))return false;
        int s=((com.example.androidproject.data.RoomApi.ApiException)e).status;
        if(s!=404 && s!=403 && s!=401)return false;
        stopped=true;clock.removeCallbacksAndMessages(null);
        android.widget.Toast.makeText(this,TeamCalls.message(e),android.widget.Toast.LENGTH_LONG).show();
        setResult(RESULT_OK);finish();
        return true;
    }
    private org.json.JSONObject revote(){org.json.JSONObject r=room==null?null:room.optJSONObject("revote");return r==null?new org.json.JSONObject():r;}
    private void fetch(){
        if(!active || reading || stopped)return;
        if(busy()){schedule();return;}
        reading=true;
        if(room==null)loader.show(this,"약속방을 여는 중이에요");
        String pollPath = room == null ? path : path + "?since=" + room.optLong("version");
        api.request("GET",pollPath,null,null,TeamCalls.callback(data->{
            reading=false;
            loader.hide();
            boolean wasOffline = offline;
            boolean changed = !data.optBoolean("unchanged") && (room == null || data.optLong("version") > room.optLong("version"));
            offline = false;
            failures = 0;
            idle = changed || wasOffline ? 0 : Math.min(idle + 1, 20);
            if (changed) apply(data);
            else if (wasOffline) render();
            schedule();
        },e->{reading=false;loader.hide();if(gone(e))return;offline=true;failures++;render();schedule();}));
    }
    private void apply(JSONObject data){
        if(room!=null && data.optInt("version")<room.optInt("version"))return;
        room=data;render();
    }
    private void write(String method,String suffix,JSONObject data,Runnable success){
        if(busy() || room==null)return;
        edits.write(api,method,path+suffix,data,r->{offline=false;idle=0;failures=0;apply(r); if(success!=null)success.run();schedule();},
            e->{notice(TeamCalls.message(e));render();fetch();});
    }
    private boolean busy() {
        return refreshingAction || edits.writing();
    }

    private void finishVotingOrCourse(boolean confirming, JSONObject displayed, boolean allowRetry) {
        String suffix = confirming ? "/confirm" : "/draft";
        edits.write(api, "POST", path + suffix, body("version", displayed.optInt("version")), updated -> {
            offline = false;
            idle = failures = 0;
            apply(updated);
            tab = revote().length() > 0 ? 0 : 2;
            render();
            if (active && confirming) showDone();
            schedule();
        }, error -> {
            if (active && allowRetry && error instanceof RoomApi.ApiException
                    && "VERSION_CONFLICT".equals(((RoomApi.ApiException) error).code)) {
                refreshForAction(confirming, displayed);
                return;
            }
            notice(TeamCalls.message(error));
            render();
            fetch();
        });
        findViewById(R.id.action_primary).setEnabled(false);
    }

    private void refreshForAction(boolean confirming, JSONObject displayed) {
        refreshingAction = true;
        api.request("GET", path, null, null, TeamCalls.callback(latest -> {
            refreshingAction = false;
            offline = false;
            apply(latest);
            if (!active) return;
            if (owner() && sameDecision(displayed, room, confirming)) {
                finishVotingOrCourse(confirming, room, false);
            } else {
                if (array("course").length() > 0) selectTab(2);
                notice(confirming ? "현재 코스와 약속 상태를 다시 확인해 주세요." : "투표 상태가 바뀌었어요. 최신 결과를 확인해 주세요.");
                schedule();
            }
        }, error -> {
            refreshingAction = false;
            notice(TeamCalls.message(error));
            render();
            fetch();
        }));
    }

    // Chat and newly cast votes may arrive while the owner is closing the current round.
    // A different round, candidate list, appointment, or itinerary requires a new decision.
    private static boolean sameDecision(JSONObject before, JSONObject after, boolean confirming) {
        String status = after.optString("status");
        if ("취소".equals(status) || "확정".equals(status)
                || before.optInt("round") != after.optInt("round")
                || before.optLong("appointmentAtMillis") != after.optLong("appointmentAtMillis")) return false;
        JSONArray stops = after.optJSONArray("course");
        if (stops == null || (confirming ? stops.length() == 0 || (after.optJSONObject("revote") != null && after.optJSONObject("revote").length() > 0) : stops.length() > 0)) return false;
        String key = confirming ? "course" : "candidates";
        JSONArray oldItems = before.optJSONArray(key), items = after.optJSONArray(key);
        if (oldItems == null || items == null || oldItems.length() != items.length()) return false;
        String id = confirming ? "candidateId" : "id";
        for (int i = 0; i < items.length(); i++) {
            JSONObject oldItem = oldItems.optJSONObject(i), item = items.optJSONObject(i);
            if (!oldItem.optString(id).equals(item.optString(id))
                    || (confirming && !oldItem.optString("time").equals(item.optString("time")))) return false;
        }
        return true;
    }

    private void sendMessage(){
        String draft=input.getText().toString();if(RoomStore.trimWhitespace(draft).isEmpty())return;
        write("POST","/messages",body("text",draft),()->{
            if(input.getText().toString().equals(draft))input.setText("");
            if(chat.getItemCount()>0)messages.scrollToPosition(chat.getItemCount()-1);
        });
    }
    private RecyclerView rows(int id,Rows adapter){
        RecyclerView list=findViewById(id);list.setLayoutManager(new LinearLayoutManager(this));list.setAdapter(adapter);return list;
    }
    private void label(int id,String s){((TextView)findViewById(id)).setText(s);}
    private void visible(int id,boolean show){findViewById(id).setVisibility(show?View.VISIBLE:View.GONE);}
    private void notice(String msg){Snackbar.make(findViewById(R.id.room_root),msg,Snackbar.LENGTH_LONG).show();}
    private JSONArray array(String key){return room!=null && room.optJSONArray(key)!=null?room.optJSONArray(key):new JSONArray();}
    private List<String> names(){
        List<String> names=new ArrayList<>();JSONArray a=array("members");
        for(int i=0;i<a.length();i++){JSONObject m=a.optJSONObject(i);String uid=m.optString("id");
            names.add(m.optString("nickname")+(uid.equals(api.userId())?" (나)":"")+(uid.equals(room.optString("ownerId"))?" · 방장":""));}
        return names;
    }
    private JSONObject findCandidate(String id){
        JSONArray a=array("candidates");
        for(int i=0;i<a.length();i++){JSONObject c=a.optJSONObject(i);if(id.equals(c.optString("id")))return c;}
        return null;
    }
    private boolean owner(){return room!=null && api.userId().equals(room.optString("ownerId"));}
    private JSONArray votes(JSONObject c){
        JSONArray tie=revote().optJSONArray(c.optString("category"));
        return c.optJSONArray(contains(tie,c.optString("id"))?"revoters":"voters");
    }
    private static boolean contains(JSONArray a,String id){if(a!=null)for(int i=0;i<a.length();i++)if(id.equals(a.optString(i)))return true;return false;}
    private void selectTab(int target) {
        if(target!=3 && input.hasFocus()) {
            ((android.view.inputmethod.InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(input.getWindowToken(),0);
            input.clearFocus();findViewById(R.id.room_root).requestFocus();
        }
        tab=target;render();
    }
    private void render(){
        if(tab<2)candidateMap=tab==1;
        int myVotes=0;
        if(room!=null)for(int i=0;i<array("candidates").length();i++)
            if(contains(votes(array("candidates").optJSONObject(i)),api.userId()))myVotes++;
        RoomSections.bind(this,tab,array("candidates").length(),myVotes);
        boolean open=room==null || !"취소".equals(room.optString("status"));
        visible(R.id.room_composer,tab==3 && open);visible(R.id.room_actions,tab!=3 && room!=null && open);
        visible(R.id.room_filter,false);
        label(R.id.room_invite_text,offline?"연결이 끊겼어요 · 눌러서 다시 연결":room==null?"방을 불러오는 중…":"초대 코드 "+room.optString("code"));
        // 초대 코드 줄은 연결이 끊겼을 때만 (다시 연결 버튼 역할)
        visible(R.id.room_meta_row,offline);
        findViewById(R.id.room_message_send).setEnabled(room!=null && !offline);
        if(room==null){label(R.id.room_title,"공유 약속방");return;}
        label(R.id.room_title,room.optString("name")); label(R.id.room_compact_title,room.optString("name"));
        List<String> members=names();
        List<String> plain=new ArrayList<>();JSONArray ms=array("members");
        for(int i=0;i<ms.length();i++)plain.add(ms.optJSONObject(i).optString("nickname"));
        // 인원 수 대신 이름으로 (네 명까지, 넘으면 '외 N명')
        label(R.id.room_sub,RoomStore.formatAppointment(room.optLong("appointmentAtMillis"))+" · "+Ui.people(plain,null,4));
        RoomSections.messageDot(this,"team:"+path,array("messages").length(),tab==3);label(R.id.room_member_count,members.size()+"명 참여");Ui.fillStack(findViewById(R.id.room_members),members,22,3);
        visible(R.id.room_messages_empty,array("messages").length()==0);visible(R.id.room_empty,array("candidates").length()==0);
        label(R.id.action_secondary,tab==2?"후보 보기":"장소 추가");
        boolean confirmed="확정".equals(room.optString("status"));
        boolean hasCourse=array("course").length()>0;
        label(R.id.action_primary,tab==2?(confirmed?"확정 완료":"코스 확정"):hasCourse?"일정 확인":"투표 완료");
        findViewById(R.id.action_primary).setEnabled(!offline && !busy() && (tab!=2 && hasCourse || owner() &&
                (tab==2?hasCourse && !confirmed:array("candidates").length()>0)));
        findViewById(R.id.action_secondary).setEnabled(!offline);
        visible(R.id.action_primary,!(tab==2 && !hasCourse));
        boolean tie=revote().length()>0;
        visible(R.id.room_revote_banner,tie);if(tie)label(R.id.room_revote_banner,"동점인 후보끼리 다시 투표해 주세요.");
        if(tab==2)CourseEmpty.show(this,array("course").length()==0,()->{tab=0;render();});
        visible(R.id.course_hint,false);
        if(tab==2 && array("course").length()>0)label(R.id.room_candidate_count,confirmed?"확정된 코스예요":"방장이 확정하면 알려 드려요");
        List<MapPin> pins=new ArrayList<>(),route=new ArrayList<>();
        JSONArray a=array("candidates");
        for(int i=0;i<a.length();i++){JSONObject c=a.optJSONObject(i);
            pins.add(new MapPin(c.optString("id"),c.optDouble("latitude",Double.NaN),c.optDouble("longitude",Double.NaN),
                    votes(c).length()>0,c.optString("name"),c));}
        if(findCandidate(selected)==null){selected=pins.isEmpty()?"":pins.get(0).id;for(MapPin pin:pins)if(pin.hasLocation()){selected=pin.id;break;}}
        map.showPins(pins,false,selected);
        for(int i=0;i<array("course").length();i++)for(MapPin p:pins)
            if(p.id.equals(array("course").optJSONObject(i).optString("candidateId")))route.add(p);
        // 위쪽 고정 지도: 후보 보기면 후보 핀, 코스 보기면 번호 핀
        if(tab==0)courseMap.showPins(pins,false,selected);else courseMap.showPins(route,true,selectedCourse);
        JSONObject pin=findCandidate(selected);visible(R.id.map_card,pin!=null);
        if(pin!=null){label(R.id.map_card_name,pin.optString("name"));label(R.id.map_card_meta,pin.optString("address")
                +(new MapPin(selected,pin.optDouble("latitude",Double.NaN),pin.optDouble("longitude",Double.NaN),true,"",pin).hasLocation()?"":" · 위치 미등록"));label(R.id.map_card_rank,votes(pin).length()+"표");}
        chat.notifyDataSetChanged();candidates.notifyDataSetChanged();course.notifyDataSetChanged();
    }
    /** 확정 직후 시트: 서버 코스(candidateId·time)를 이름으로 바꿔 보여 준다 */
    private void showDone(){
        List<String[]> stops=new ArrayList<>();
        JSONArray course=array("course");
        for(int i=0;i<course.length();i++){JSONObject s=course.optJSONObject(i);JSONObject c=findCandidate(s.optString("candidateId"));
            if(c!=null)stops.add(new String[]{s.optString("time"),c.optString("name")});}
        CourseDoneSheet.show(this,room.optString("name"),RoomStore.formatAppointment(room.optLong("appointmentAtMillis")),stops);
    }
    private void addPlace(){
        try {
            List<Place> places=new PlaceRepository(this).getMyPlaces();
            ArchiveCandidatePicker.show(this,places,this::alreadyCandidate,(chosen,completion)->{
                if(offline || busy()) {
                    completion.finish(Collections.emptyList(),offline?"연결을 확인한 뒤 다시 추가해 주세요.":"다른 작업을 저장 중이에요. 잠시 후 다시 시도해 주세요.");
                    return;
                }
                addPlaces(chosen,0,new ArrayList<>(),completion);
            });
        } catch(Exception e){notice("보관함을 불러오지 못했어요.");}
    }

    private boolean alreadyCandidate(Place place) {
        for(int i=0;i<array("candidates").length();i++) {
            JSONObject candidate=array("candidates").optJSONObject(i);
            if(RoomStore.trimWhitespace(candidate.optString("name")).equals(RoomStore.trimWhitespace(place.displayName())) &&
                    RoomStore.trimWhitespace(candidate.optString("address")).equals(RoomStore.trimWhitespace(place.address)))return true;
        }
        return false;
    }

    private void addPlaces(List<Place> places,int index,List<String> added,ArchiveCandidatePicker.Completion completion) {
        if(index==places.size()) {
            tab=0;render();schedule();completion.finish(added,null);
            notice(added.size()+"곳을 후보에 추가했어요.");return;
        }
        Place place=places.get(index);
        if(alreadyCandidate(place)) {
            added.add(place.id);addPlaces(places,index+1,added,completion);return;
        }
        try {
            edits.write(api,"POST",path+"/candidates",RoomApi.candidateBody(place),snapshot->{
                apply(snapshot);added.add(place.id);addPlaces(places,index+1,added,completion);
            },error->{
                completion.finish(added,(added.isEmpty()?"":added.size()+"곳은 추가했어요. ")+TeamCalls.message(error));
                fetch();
            });
        } catch(Exception error) {
            completion.finish(added,(added.isEmpty()?"":added.size()+"곳은 추가했어요. ")+"이 장소의 정보를 읽지 못했어요.");
        }
    }
    private void options(JSONObject c){
        String prefix="/candidates/"+c.optString("id");
        boolean selectedVote=contains(votes(c),api.userId());
        int round=room.optInt("round");
        androidx.appcompat.app.AlertDialog dialog=new MaterialAlertDialogBuilder(this).setTitle(c.optString("name")).setMessage(c.optString("address")+"\n"+c.optString("category")+" · "+votes(c).length()+"표")
            .setPositiveButton(selectedVote?"투표 취소":"투표",(d,w)->write("PUT",prefix+"/vote",body("selected",!selectedVote,"round",round),null))
            .setNeutralButton("후보 의견",(d,w)->comments(c,prefix)).setNegativeButton("닫기",null).show();
        dialog.getButton(-1).setEnabled(!"취소".equals(room.optString("status")) && eligible(c));
    }
    private boolean eligible(JSONObject c){
        JSONObject tie=revote();
        return tie.length()==0 || contains(tie.optJSONArray(c.optString("category")),c.optString("id"));
    }

    private void bindCandidate(View item,JSONObject c) {
        JSONArray voters=votes(c);
        boolean mine=contains(voters,api.userId());
        JSONArray tie=revote().optJSONArray(c.optString("category"));
        boolean eligible=revote().length()==0 || contains(tie,c.optString("id"));
        ((android.widget.ImageView)item.findViewById(R.id.cand_icon)).setImageResource(Ui.categoryIcon(c.optString("category")));
        ((TextView)item.findViewById(R.id.cand_category)).setText(c.optString("category"));
        ((TextView)item.findViewById(R.id.cand_name)).setText(c.optString("name"));
        boolean located=!Double.isNaN(c.optDouble("latitude",Double.NaN));
        ((TextView)item.findViewById(R.id.cand_meta)).setText(c.optString("category")
                +(c.optString("addedBy").isEmpty()?"":" · "+c.optString("addedBy")+"님이 추가")+(located?"":" · 위치 없음"));
        int rank=1,same=0;
        JSONArray candidates=array("candidates");
        for(int i=0;i<candidates.length();i++) {
            int count=votes(candidates.optJSONObject(i)).length();
            if(count>voters.length())rank++;if(count==voters.length())same++;
        }
        ((TextView)item.findViewById(R.id.cand_rank)).setText(voters.length()==0?"0표":
                (tie!=null?"재투표 · ":same>1?"공동 ":"")+rank+"위 · "+voters.length()+"표");
        ((TextView)item.findViewById(R.id.cand_who)).setText(mine?"내가 투표했어요":voters.length()>0?
                voters.length()+"명이 갈래요":"");
        List<String> people=new ArrayList<>();
        JSONArray members=array("members");
        for(int i=0;i<members.length();i++)if(contains(voters,members.optJSONObject(i).optString("id")))people.add(members.optJSONObject(i).optString("nickname"));
        Ui.fillStack(item.findViewById(R.id.cand_voters),people,20,3);
        CandidateCardStyle.apply(this,item,mine,eligible && !offline && !busy());
        View button=item.findViewById(R.id.cand_check);
        button.setContentDescription(c.optString("name")+(mine?" 투표 취소":"에 투표"));
        button.setOnClickListener(v->{
            write("PUT","/candidates/"+c.optString("id")+"/vote",body("selected",!mine,"round",room.optInt("round")),null);
            this.candidates.notifyDataSetChanged();
        });
        item.setContentDescription(c.optString("name")+", "+c.optString("address")+", "+voters.length()+"표"+(mine?", 내가 투표함":""));
        // 카드를 누르면 장소 상세(작은 지도·주소·출처), 길게 누르면 투표·후보 의견 메뉴
        item.setOnClickListener(v->startActivity(com.example.androidproject.ui.place.PlaceDetailActivity
                .candidateIntent(this,c,room.optString("name"),voters.length())));
        item.setOnLongClickListener(v->{options(c);return true;});
    }
    private void comments(JSONObject c,String prefix){
        api.request("GET",path+prefix+"/comments?latest=true",null,null,TeamCalls.callback(r->{
            if(!active)return;
            StringBuilder history=new StringBuilder();JSONArray a=r.optJSONArray("items");
            for(int i=0;i<a.length();i++){JSONObject m=a.optJSONObject(i);history.append(m.optString("author")).append(": ").append(m.optString("text")).append('\n');}
            if("취소".equals(room.optString("status"))){new MaterialAlertDialogBuilder(this).setTitle("후보 의견").setMessage(history).setPositiveButton("닫기",null).show();return;}
            EditText field=new EditText(this);field.setHint("후보에 대한 의견");
            new MaterialAlertDialogBuilder(this).setTitle(c.optString("name")).setMessage(history.length()==0?"첫 의견을 남겨 보세요.":history)
                    .setView(field).setPositiveButton("보내기",(d,w)->{String value=field.getText().toString();if(!RoomStore.trimWhitespace(value).isEmpty())
                        write("POST",prefix+"/comments",body("text",value),()->notice("의견을 저장했어요."));}).setNegativeButton("닫기",null).show();
        },e->notice(TeamCalls.message(e))));
    }
    private final class Rows extends RecyclerView.Adapter<Rows.Holder>{
        final int type;Rows(int type){this.type=type;}
        JSONArray items(){
            JSONArray a=array(type==3?"messages":type==2?"course":"candidates");
            if(type!=0 || room==null || revote().length()==0)return a;
            JSONArray tied=new JSONArray();for(int i=0;i<a.length();i++)if(eligible(a.optJSONObject(i)))tied.put(a.optJSONObject(i));
            return tied;
        }
        public int getItemCount(){return items().length();}
        public int getItemViewType(int pos){
            if (type != 3) return 0;
            JSONObject message = items().optJSONObject(pos);
            if ("system".equals(message.optString("type"))) return 2;
            return api.userId().equals(message.optString("authorId")) ? 1 : 0;
        }
        @NonNull public Holder onCreateViewHolder(@NonNull ViewGroup group,int mine){
            if (type == 3 && mine == 2)
                return new Holder(LayoutInflater.from(group.getContext()).inflate(R.layout.item_room_notice,group,false));
            int layout=type==3?(mine==1?R.layout.item_bubble_mine:R.layout.item_bubble_other):type==0?R.layout.item_candidate:R.layout.item_shared_place;
            return new Holder(LayoutInflater.from(SharedRoomActivity.this).inflate(layout,group,false));
        }
        /** 서버 의견 → 말풍선용 */
        private RoomStore.Comment comment(JSONObject o,int pos){
            return new RoomStore.Comment(o.optString("author"),o.optString("text"),time.format(new Date(o.optLong("createdAt"))),getItemViewType(pos)==1);
        }
        public void onBindViewHolder(@NonNull Holder h,int pos){
            JSONObject obj=items().optJSONObject(pos);
            if(type==3){
                if (h.getItemViewType() == 2) {
                    ((TextView) h.itemView).setText(obj.optString("text"));
                    return;
                }
                JSONObject before=pos>0 && getItemViewType(pos-1)!=2 ? items().optJSONObject(pos-1) : null;
                CommentViews.bind(h.itemView,comment(obj,pos),before==null?null:comment(before,pos-1));return;}
            JSONObject c=type==2?findCandidate(obj.optString("candidateId")):obj;if(c==null)return;
            if(type==0){bindCandidate(h.itemView,c);return;}
            ((TextView)h.itemView.findViewById(R.id.shared_place_badge)).setText(type==2?String.format(Locale.KOREA,"%02d",pos+1):votes(c).length()+"표");
            ((TextView)h.itemView.findViewById(R.id.shared_place_eyebrow)).setText(type==2?
                    obj.optString("time"):c.optString("category"));
            ((TextView)h.itemView.findViewById(R.id.shared_place_name)).setText(c.optString("name"));
            ((TextView)h.itemView.findViewById(R.id.shared_place_meta)).setText(c.optString("category")+" · "+Ui.shortArea(c.optString("address"),c.optString("region"))
                    +(type==2?"":" · "+votes(c).length()+"표"+(contains(votes(c),api.userId())?" · 내 투표":"")));
            h.itemView.setOnClickListener(v->{
                if(type!=2){options(c);return;}
                if(courseMap.focusOnPin(c.optString("id")))selectedCourse=c.optString("id");
                else notice("위치가 등록되지 않은 장소예요.");
            });
        }
        final class Holder extends RecyclerView.ViewHolder{Holder(View view){super(view);}}
    }
}
