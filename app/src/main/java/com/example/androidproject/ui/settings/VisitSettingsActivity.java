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
        text("설정은 이 기기에 저장돼요. 약속일 확인과 실제 자동 보관은 서버·코스 연결 후 동작해요. 기존 기록은 바뀌지 않아요.");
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
