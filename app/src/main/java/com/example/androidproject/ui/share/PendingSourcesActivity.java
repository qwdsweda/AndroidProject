package com.example.androidproject.ui.share;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.*;

public class PendingSourcesActivity extends FormActivity {
    @Override protected void onCreate(Bundle state){super.onCreate(state);screen("확인이 필요한 자료");}
    @Override protected void onResume(){super.onResume();content.removeAllViews();
        try{int count=0;for(SharedSource s:new SourceRepository(this).all())if(s.placeId.isEmpty()||s.status.equals("저장 실패")){
            count++;String title=s.text.isEmpty()?"공유한 이미지":s.text.substring(0,Math.min(60,s.text.length()));
            button(s.status+" · "+title,View.generateViewId(),v->startActivity(new Intent(this,ShareReceiveActivity.class).putExtra("source_id",s.id)));}
            if(count==0)text("확인할 공유 자료가 없어요.");
        }catch(Exception e){error(e);}
    }
}
