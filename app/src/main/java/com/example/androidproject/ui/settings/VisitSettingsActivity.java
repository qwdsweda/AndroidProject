package com.example.androidproject.ui.settings;
import android.os.Bundle;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.UserPrefs;

public class VisitSettingsActivity extends FormActivity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);screen("방문 후 보관 설정");
        text("약속 다음 날 앱을 열면 확정 코스에 이 설정을 적용해요.");
        if(com.example.androidproject.BuildConfig.TEAM_MODE) button("내 방문 이력",android.view.View.generateViewId(),v->
                startActivity(new android.content.Intent(this,VisitHistoryActivity.class)));
        RadioGroup group=new RadioGroup(this);group.setId(R.id.visit_modes);
        String[] labels={"매번 묻기","자동 보관","보관하지 않기"};
        int current=new UserPrefs(this).getVisitMode();
        int[] ids={R.id.visit_ask,R.id.visit_auto,R.id.visit_never};
        for(int i=0;i<labels.length;i++){RadioButton b=new RadioButton(this);b.setId(ids[i]);b.setMinHeight(dp(48));b.setText(labels[i]);group.addView(b);}
        group.check(ids[current]);content.addView(group);
        button("설정 저장",R.id.visit_save,v->{try{int checked=group.getCheckedRadioButtonId();
            new UserPrefs(this).setVisitMode(checked==R.id.visit_auto?1:checked==R.id.visit_never?2:0);
            Toast.makeText(this,"보관 설정을 저장했어요.",Toast.LENGTH_SHORT).show();finish();}catch(Exception e){error(e);}});
    }
}
