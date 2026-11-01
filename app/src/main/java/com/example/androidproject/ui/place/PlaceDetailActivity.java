package com.example.androidproject.ui.place;

import android.content.Intent;
import android.os.Bundle;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class PlaceDetailActivity extends FormActivity {
    @Override protected void onCreate(Bundle state){super.onCreate(state);screen("장소 상세");}
    @Override protected void onResume(){super.onResume();render();}
    private void render(){
        content.removeAllViews();
        try {
            PlaceRepository repo=new PlaceRepository(this);Place p=repo.find(getIntent().getStringExtra("place_id"));
            if(p==null){text("보관함에 없는 장소예요.");return;}
            text(p.displayName()).setTextSize(24);text(p.address);text(p.category+" · "+p.region);
            text((p.wantToGo?"가고 싶은 곳  ":"")+(p.visited?"다녀온 곳":""));
            if(!p.sourceNote.isEmpty())text("메모\n"+p.sourceNote);
            button("장소 정보·상태 수정",R.id.detail_edit,v->startActivity(new Intent(this,PlaceEditActivity.class).putExtra("place_id",p.id)));
            text("연결한 원본");
            java.util.List<SharedSource> sources=new SourceRepository(this).forPlace(p.id);
            if(sources.isEmpty())text("연결된 원본이 없어요. 예시 장소의 링크는 실제 링크가 아니에요.");
            int index=0;for(SharedSource source:sources){final String id=source.id;
                button("원본 "+(++index)+" 확인",android.view.View.generateViewId(),v->startActivity(new Intent(this,ShareReceiveActivity.class).putExtra("source_id",id)));}
            text("약속 후보 등록은 방 목록 API 및 나준상 담당 화면의 연결 규격이 준비되면 연결해요. 개인 메모는 전달하지 않아요.");
            button("보관함에서 삭제",R.id.detail_delete,v->new MaterialAlertDialogBuilder(this).setTitle("이 장소를 삭제할까요?")
                .setMessage("공유 원본은 확인 필요 자료로 남겨요. 방에 공유한 후보는 별도로 관리돼요.")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,w)->{
                    try{new SourceRepository(this).detachPlace(p.id);repo.delete(p.id);finish();}catch(Exception e){error(e);}
                }).show());
        }catch(Exception e){error(e);}
    }
}
