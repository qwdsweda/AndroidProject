package com.example.androidproject.ui.place;

import android.content.Intent;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import androidx.activity.EdgeToEdge;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.common.NaverMapLink;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.map.SavedPlacesMap;
import com.example.androidproject.ui.map.PlaceMapActivity;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.snackbar.Snackbar;

public class PlaceDetailActivity extends FormActivity {
    private RoomApi api;
    private final TeamCalls edits=new TeamCalls();
    private SavedPlacesMap map;
    private MaterialToolbar toolbar;
    private CheckBox want, visited;
    private Place currentPlace;
    private boolean bindingStatuses;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_place_detail);
        InsetsHelper.applySystemBars(findViewById(R.id.place_detail_root));
        toolbar=findViewById(R.id.place_detail_toolbar);
        toolbar.setNavigationOnClickListener(v->getOnBackPressedDispatcher().onBackPressed());
        toolbar.inflateMenu(R.menu.place_detail_menu);
        toolbar.setOnMenuItemClickListener(item->{
            if(currentPlace==null)return false;
            if(item.getItemId()==R.id.detail_naver_map && currentPlace.hasCoordinates()){
                NaverMapLink.open(this,currentPlace.displayName(),currentPlace.address,currentPlace.latitude,currentPlace.longitude);
                return true;
            }
            if(item.getItemId()!=R.id.detail_edit)return false;
            startActivity(new Intent(this,PlaceEditActivity.class).putExtra("place_id",currentPlace.id));
            return true;
        });
        content=findViewById(R.id.place_detail_content);
        map=new SavedPlacesMap(this,R.id.place_detail_map,findViewById(R.id.place_detail_map_status),
                state!=null,null);
    }
    @Override protected void onResume(){super.onResume();map.onResume();render();}
    @Override protected void onPause(){if(map!=null)map.onPause();super.onPause();}
    @Override protected void onDestroy(){if(map!=null)map.close();if(api!=null)api.close();super.onDestroy();}
    private void render(){
        content.removeAllViews();
        try {
            PlaceRepository repo=new PlaceRepository(this);Place p=repo.find(getIntent().getStringExtra("place_id"));
            currentPlace=p;
            toolbar.getMenu().findItem(R.id.detail_naver_map).setVisible(p!=null && p.hasCoordinates());
            toolbar.getMenu().findItem(R.id.detail_edit).setVisible(p!=null);
            if(p==null){
                map.showPlaces(java.util.Collections.emptyList(),null,"보관함에 없는 장소예요.");
                text("보관함에 없는 장소예요.");return;
            }
            updateMap(p);
            text(p.displayName()).setTextSize(24);text(p.address);text(p.category+" · "+p.region);
            if(!p.providerCategory.isEmpty())text(p.providerCategory);
            statusControls(p);
            if(!p.hasCoordinates()) {
                button("지도에서 장소 찾기",android.view.View.generateViewId(),
                        v->startActivity(new Intent(this,PlaceMapActivity.class)));
            }
            if(!p.sourceNote.isEmpty())text("메모\n"+p.sourceNote);
            text("연결한 원본");
            java.util.List<SharedSource> sources=new SourceRepository(this).forPlace(p.id);
            if(sources.isEmpty())text(p.hasCoordinates()?"지도에서 찾은 장소예요. 상세 정보는 네이버 지도에서 확인할 수 있어요.":"연결된 공유 원본이 없어요.");
            int index=0;for(SharedSource source:sources){final String id=source.id;
                button("원본 "+(++index)+" 확인",android.view.View.generateViewId(),v->startActivity(new Intent(this,ShareReceiveActivity.class).putExtra("source_id",id)));}
            if(com.example.androidproject.BuildConfig.TEAM_MODE) {
                button("약속방에 후보로 추가",android.view.View.generateViewId(),v->chooseRoom(p));
                button("이 장소의 방문 이력",android.view.View.generateViewId(),v->startActivity(new Intent(this,
                        com.example.androidproject.ui.settings.VisitHistoryActivity.class).putExtra("name",p.displayName()).putExtra("address",p.address)));
            }
            button("보관함에서 삭제",R.id.detail_delete,v->new MaterialAlertDialogBuilder(this).setTitle("이 장소를 삭제할까요?")
                .setMessage("공유 원본은 확인 필요 자료로 남겨요. 방에 공유한 후보는 별도로 관리돼요.")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                    try{new SourceRepository(this).detachPlace(p.id);repo.delete(p.id);finish();}catch(Exception e){error(e);}
                }).show());
        }catch(Exception e){error(e);}
    }

    private void chooseRoom(Place place) {
        if(api==null) api=new RoomApi(this);
        String name=new UserPrefs(this).getNickname();
        api.connect(name.isEmpty()?"사용자":name,TeamCalls.callback(me->api.request("GET","/v1/rooms",null,null,TeamCalls.callback(data->{
            java.util.List<String> labels=new java.util.ArrayList<>(),ids=new java.util.ArrayList<>();
            org.json.JSONArray items=data.optJSONArray("items");
            for(int i=0;i<items.length();i++){org.json.JSONObject r=items.optJSONObject(i);if("취소".equals(r.optString("status")))continue;
                labels.add(r.optString("name")+" · "+RoomStore.formatAppointment(r.optLong("appointmentAtMillis")));ids.add(r.optString("id"));}
            if(ids.isEmpty()){Snackbar.make(content,"먼저 메인에서 약속방을 만들거나 참여해 주세요.",Snackbar.LENGTH_LONG).show();return;}
            new MaterialAlertDialogBuilder(this).setTitle("후보를 추가할 약속방").setItems(labels.toArray(new String[0]),(d,i)->{
                try {edits.write(api,"POST","/v1/rooms/"+ids.get(i)+"/candidates",RoomApi.candidateBody(place),
                        r->Snackbar.make(content,"이 방의 후보 목록에 저장했어요.",Snackbar.LENGTH_LONG).show(),this::apiError);}
                catch(Exception e){error(e);}
            }).show();
        },this::apiError)),this::apiError));
    }
    private void apiError(Exception e){error(new Exception(TeamCalls.message(e)));}
    private void updateMap(Place place){
        map.showPlaces(java.util.Collections.singletonList(place),place.id,place.hasCoordinates()
                ? "저장한 장소의 위치예요."
                : "저장된 위치가 없어요. 지도에서 장소를 찾아 저장해 주세요.");
    }

    private void statusControls(Place place){
        LinearLayout row=new LinearLayout(this);
        row.setId(R.id.detail_status_group);
        row.setOrientation(LinearLayout.HORIZONTAL);
        want=new MaterialCheckBox(this);want.setId(R.id.detail_want);want.setText(R.string.status_want);
        visited=new MaterialCheckBox(this);visited.setId(R.id.detail_visited);visited.setText(R.string.status_visited);
        for(CheckBox box:new CheckBox[]{want,visited}){
            box.setTextSize(14);box.setMinHeight(dp(48));
            row.addView(box,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
        }
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(8);params.bottomMargin=dp(8);
        content.addView(row,params);
        bindStatuses(place);
        want.setOnCheckedChangeListener((button,checked)->saveStatuses());
        visited.setOnCheckedChangeListener((button,checked)->saveStatuses());
    }

    private void bindStatuses(Place place){
        bindingStatuses=true;
        try{want.setChecked(place.wantToGo);visited.setChecked(place.visited);}
        finally{bindingStatuses=false;}
    }

    private void saveStatuses(){
        if(bindingStatuses || currentPlace==null)return;
        try{
            currentPlace=new PlaceRepository(this).updateStatuses(currentPlace.id,want.isChecked(),visited.isChecked());
        }catch(Exception e){
            bindStatuses(currentPlace);
            Snackbar.make(content,R.string.detail_status_save_failed,Snackbar.LENGTH_LONG).show();
            return;
        }
        updateMap(currentPlace);
    }
}
