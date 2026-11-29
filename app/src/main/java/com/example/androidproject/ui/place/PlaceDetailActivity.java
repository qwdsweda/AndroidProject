package com.example.androidproject.ui.place;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.common.NaverMapLink;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.map.SavedPlacesMap;
import com.example.androidproject.ui.map.PlaceMapActivity;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.snackbar.Snackbar;

/**
 * 장소 상세 (트리플식): 위에 지도, 아래 업종·지역 → 이름 → 주소, 상태 알약, 정보 표, 메모, 연결한 원본.
 * 보관함 장소(place_id)와 공유 약속방 후보(candidate_json) 둘 다 이 화면을 쓴다.
 */
public class PlaceDetailActivity extends FormActivity {
    public static final String EXTRA_CANDIDATE = "candidate_json";
    public static final String EXTRA_ROOM_NAME = "candidate_room_name";
    public static final String EXTRA_VOTES = "candidate_votes";

    private SavedPlacesMap map;
    private MaterialToolbar toolbar;
    private CheckBox want, visited;
    private Place currentPlace;
    private boolean bindingStatuses;
    private AddToRoomDialog addToRoom;

    /** 공유 약속방 후보를 장소 상세로 보여 줄 때 쓰는 Intent. 후보는 내 보관함에 저장되기 전이라 JSON으로 넘긴다. */
    public static Intent candidateIntent(android.content.Context context, org.json.JSONObject candidate, String roomName, int votes) {
        return new Intent(context, PlaceDetailActivity.class)
                .putExtra(EXTRA_CANDIDATE, candidate.toString())
                .putExtra(EXTRA_ROOM_NAME, roomName == null ? "" : roomName)
                .putExtra(EXTRA_VOTES, votes);
    }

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
                openNaver(currentPlace);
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
    @Override protected void onDestroy(){if(map!=null)map.close();if(addToRoom!=null)addToRoom.close();super.onDestroy();}

    private void render(){
        content.removeAllViews();
        if(getIntent().hasExtra(EXTRA_CANDIDATE)){renderCandidate();return;}
        try {
            PlaceRepository repo=new PlaceRepository(this);Place p=repo.find(getIntent().getStringExtra("place_id"));
            currentPlace=p;
            toolbar.getMenu().findItem(R.id.detail_naver_map).setVisible(p!=null && p.hasCoordinates());
            toolbar.getMenu().findItem(R.id.detail_edit).setVisible(p!=null);
            if(p==null){
                map.showPlaces(java.util.Collections.emptyList(),null,"보관함에 없는 장소예요.");
                body("보관함에 없는 장소예요.");return;
            }
            updateMap(p);
            header(p.category,p.region,p.displayName(),p.address);
            statusControls(p);
            // 모은 장소를 바로 약속으로: 확정 전인 약속방을 골라 후보로 넣는다
            primary(button("약속방 후보로 넣기",View.generateViewId(),v->{
                if(addToRoom==null)addToRoom=new AddToRoomDialog(this,content);
                addToRoom.show(p);
            }));
            if(!p.hasCoordinates()) {
                button("지도에서 장소 찾기",View.generateViewId(),
                        v->startActivity(new Intent(this,PlaceMapActivity.class)));
            }else{
                button("네이버 지도에서 보기",View.generateViewId(),v->openNaver(p));
            }

            if(!p.sourceNote.isEmpty())memo(p.sourceNote);

            section("연결한 원본");
            java.util.List<SharedSource> sources=new SourceRepository(this).forPlace(p.id);
            if(sources.isEmpty())body(p.hasCoordinates()?"지도에서 찾은 장소예요. 상세 정보는 네이버 지도에서 확인할 수 있어요.":"연결된 공유 원본이 없어요.");
            int index=0;for(SharedSource source:sources){final String id=source.id;
                linkRow(sourceLabel(source,++index),v->startActivity(new Intent(this,ShareReceiveActivity.class).putExtra("source_id",id)));}
            // 서버 모드: 이 장소를 어느 약속에서 다녀왔는지 (VisitHistoryActivity, 팀 인수인계 기능)
            if(com.example.androidproject.BuildConfig.TEAM_MODE)
                linkRow("이 장소의 방문 이력",v->startActivity(new Intent(this,com.example.androidproject.ui.settings.VisitHistoryActivity.class)
                        .putExtra("name",p.displayName()).putExtra("address",p.address)));

            MaterialButton delete=button("보관함에서 삭제",R.id.detail_delete,v->new MaterialAlertDialogBuilder(this).setTitle("이 장소를 삭제할까요?")
                .setMessage("공유 원본은 확인 필요 자료로 남겨요. 방에 공유한 후보는 별도로 관리돼요.")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                    try{new SourceRepository(this).detachPlace(p.id);repo.delete(p.id);finish();}catch(Exception e){error(e);}
                }).show());
            delete.setBackgroundTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
            delete.setTextColor(getColor(R.color.error_red));
            ((LinearLayout.LayoutParams)delete.getLayoutParams()).topMargin=dp(24);
        }catch(Exception e){error(e);}
    }

    /** 후보 상세: 작은 지도 + 업종·지역, 이름, 주소, 정보 표, 내 보관함 저장 */
    private void renderCandidate(){
        try{
            org.json.JSONObject c=new org.json.JSONObject(getIntent().getStringExtra(EXTRA_CANDIDATE));
            String room=getIntent().getStringExtra(EXTRA_ROOM_NAME);
            int votes=getIntent().getIntExtra(EXTRA_VOTES,0);
            double lat=c.optDouble("latitude",Double.NaN), lng=c.optDouble("longitude",Double.NaN);
            String addedBy=c.optString("addedBy");
            Place p=new Place("cand-"+c.optString("id"),c.optString("name"),"",c.optString("region"),c.optString("address"),
                    c.optString("category","기타"),true,false,c.optString("source","약속방"),
                    "'"+(room==null?"":room)+"' 약속방 후보에서 저장"+(addedBy.isEmpty()?"":" ("+addedBy+"님이 추가)"),
                    System.currentTimeMillis(),"",Double.isNaN(lat)?null:lat,Double.isNaN(lng)?null:lng,c.optString("providerCategory"));
            currentPlace=p;
            toolbar.setTitle("후보 상세");
            toolbar.getMenu().findItem(R.id.detail_naver_map).setVisible(p.hasCoordinates());
            toolbar.getMenu().findItem(R.id.detail_edit).setVisible(false);
            map.showPlaces(java.util.Collections.singletonList(p),p.id,p.hasCoordinates()
                    ? "후보 장소의 위치예요." : "위치가 등록되지 않은 후보예요.");
            header(p.category,p.region,p.name,p.address);
            body((addedBy.isEmpty()?"":addedBy+"님이 추가했어요 · ")+votes+"명이 투표했어요");

            PlaceRepository repo=new PlaceRepository(this);
            boolean saved=repo.find(p.id)!=null || (!p.address.isEmpty() && repo.findSame(p.name,"",p.address,"")!=null);
            MaterialButton save=primary(button(saved?"내 보관함에 있어요":"내 보관함에 저장",View.generateViewId(),v->{
                try{
                    new PlaceRepository(this).save(p);
                    Snackbar.make(content,"내 보관함에 '가고 싶은 곳'으로 저장했어요",Snackbar.LENGTH_LONG).show();
                    v.setEnabled(false);((MaterialButton)v).setText("내 보관함에 있어요");
                }catch(Exception e){error(e);}
            }));
            save.setEnabled(!saved);
            if(p.hasCoordinates())button("네이버 지도에서 보기",View.generateViewId(),v->openNaver(p));

        }catch(Exception e){error(e);}
    }

    private void openNaver(Place p){NaverMapLink.open(this,p.displayName(),p.address,p.latitude,p.longitude);}

    // ---------- 화면 조각 ----------
    /** 업종 · 지역(파란 작은 글씨) → 이름(크게) → 주소(회색) */
    private void header(String category,String region,String name,String address){
        TextView eyebrow=add(category+(region==null||region.isEmpty()?"":" · "+region),13,R.color.blue_600,true);
        eyebrow.setPadding(0,0,0,0);
        TextView title=add(name,26,R.color.gray_900,true);
        title.setLetterSpacing(-0.02f);title.setPadding(0,dp(4),0,0);
        if(address!=null && !address.isEmpty()){TextView a=add(address,14,R.color.gray_500,false);a.setPadding(0,dp(6),0,0);}
    }
    private TextView add(String value,int sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(sp);v.setTextColor(getColor(color));
        if(bold)v.setTypeface(v.getTypeface(),Typeface.BOLD);
        content.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    private void body(String value){TextView v=add(value,14,R.color.gray_700,false);v.setPadding(0,dp(10),0,0);v.setLineSpacing(dp(2),1f);}
    private void section(String value){
        View line=new View(this);line.setBackgroundColor(getColor(R.color.gray_100));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=dp(24);
        content.addView(line,lp);
        TextView t=add(value,17,R.color.gray_900,true);t.setPadding(0,dp(20),0,dp(4));
    }
    /** 메모: 옅은 파란 상자 */
    private void memo(String value){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(14);v.setTextColor(getColor(R.color.gray_900));
        v.setLineSpacing(dp(3),1f);v.setBackgroundResource(R.drawable.bg_memo);v.setPadding(dp(16),dp(14),dp(16),dp(14));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
        content.addView(v,lp);
    }
    /** 원본 한 줄: 글자 + 오른쪽 화살표, 줄 전체가 눌림 */
    private void linkRow(String label,View.OnClickListener click){
        TextView v=new TextView(this);v.setText(label);v.setTextSize(15);v.setTextColor(getColor(R.color.gray_900));
        v.setMaxLines(1);v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight(dp(52));
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,R.drawable.ic_right,0);
        v.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.gray_300)));
        android.util.TypedValue tv=new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground,tv,true);v.setBackgroundResource(tv.resourceId);
        v.setOnClickListener(click);
        content.addView(v,new LinearLayout.LayoutParams(-1,-2));
    }
    private String sourceLabel(SharedSource s,int index){
        if(s.url!=null && !s.url.isEmpty()){
            String u=s.url.contains("instagram.com")?"인스타그램 링크":s.url.contains("naver")?"네이버 지도 링크":s.url.contains("kakao")?"카카오맵 링크":"공유 링크";
            return "원본 "+index+" · "+u;
        }
        if(s.imageFile!=null && !s.imageFile.isEmpty())return "원본 "+index+" · 공유한 사진";
        String t=s.text==null?"":s.text.trim().replace('\n',' ');
        return "원본 "+index+(t.isEmpty()?"":" · "+t);
    }

    private void updateMap(Place place){
        map.showPlaces(java.util.Collections.singletonList(place),place.id,place.hasCoordinates()
                ? "저장한 장소의 위치예요."
                : "저장된 위치가 없어요. 지도에서 장소를 찾아 저장해 주세요.");
    }

    /** 가고 싶은 곳 / 다녀온 곳: 알약 모양 토글 (각각 따로 켜고 끈다, 바로 저장) */
    private void statusControls(Place place){
        LinearLayout row=new LinearLayout(this);
        row.setId(R.id.detail_status_group);
        row.setOrientation(LinearLayout.HORIZONTAL);
        want=pill(R.id.detail_want,R.string.status_want);
        visited=pill(R.id.detail_visited,R.string.status_visited);
        LinearLayout.LayoutParams first=new LinearLayout.LayoutParams(-2,dp(44));first.rightMargin=dp(8);
        row.addView(want,first);
        row.addView(visited,new LinearLayout.LayoutParams(-2,dp(44)));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(16);params.bottomMargin=dp(8);
        content.addView(row,params);
        bindStatuses(place);
        want.setOnCheckedChangeListener((button,checked)->saveStatuses());
        visited.setOnCheckedChangeListener((button,checked)->saveStatuses());
    }
    private CheckBox pill(int id,int text){
        CheckBox box=new CheckBox(this);box.setId(id);box.setText(text);
        box.setButtonDrawable((android.graphics.drawable.Drawable)null);
        box.setBackgroundResource(R.drawable.bg_toggle_pill);
        box.setTextColor(getColorStateList(R.color.toggle_text));
        box.setTextSize(14);box.setTypeface(box.getTypeface(),Typeface.BOLD);
        box.setGravity(Gravity.CENTER);box.setPadding(dp(18),0,dp(18),0);box.setMinHeight(dp(44));
        return box;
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
