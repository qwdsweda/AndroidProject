package com.example.androidproject.common;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.*;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.R;
import com.example.androidproject.data.SourceRepository;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** 코드로 만드는 폼 화면 공통. DESIGN.md: 본문 gray_700, 라벨 굵게, 입력 흰 배경+얇은 테두리, 기본 버튼은 Secondary. */
public abstract class FormActivity extends AppCompatActivity {
    protected LinearLayout content;
    protected int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    protected void screen(String title){
        EdgeToEdge.enable(this);setContentView(R.layout.activity_form);
        InsetsHelper.applySystemBars(findViewById(R.id.form_root));
        MaterialToolbar toolbar=findViewById(R.id.form_toolbar);toolbar.setTitle(title);
        toolbar.setNavigationOnClickListener(v->getOnBackPressedDispatcher().onBackPressed());
        content=findViewById(R.id.form_content);
    }
    protected TextView text(String value){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(14);v.setTextColor(getColor(R.color.gray_700));
        v.setLineSpacing(dp(2),1f);v.setPadding(0,dp(6),0,dp(6));content.addView(v);return v;
    }
    /** 화면 안의 큰 제목 (h2) */
    protected TextView title(String value){
        TextView v=text(value);v.setTextSize(20);v.setTextColor(getColor(R.color.gray_900));
        v.setTypeface(v.getTypeface(),android.graphics.Typeface.BOLD);v.setPadding(0,dp(4),0,dp(2));return v;
    }
    protected EditText field(String label,String value,int id){
        TextView l=text(label);l.setTextSize(13);l.setTextColor(getColor(R.color.gray_900));
        l.setTypeface(l.getTypeface(),android.graphics.Typeface.BOLD);l.setPadding(0,dp(14),0,dp(6));
        EditText v=new EditText(this);v.setId(id);v.setSingleLine(true);v.setText(value);
        content.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
    }
    /** 기본 버튼은 Secondary(회색). 화면의 주 동작 하나만 primary()로 바꾼다 (파란 요소 1~2개 규칙). */
    protected MaterialButton button(String label,int id,View.OnClickListener click){
        MaterialButton b=new MaterialButton(this);b.setId(id);b.setText(label);b.setOnClickListener(click);
        Ui.secondary(b);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
        content.addView(b,lp);return b;
    }
    protected MaterialButton primary(MaterialButton b){Ui.primary(b);return b;}
    protected void error(Exception e){new MaterialAlertDialogBuilder(this).setTitle("처리하지 못했어요")
        .setMessage(e.getMessage()==null?"잠시 뒤 다시 시도해 주세요.":e.getMessage()).setPositiveButton("닫기",null).show();}
    protected void openUrl(String url){
        if(!SourceRepository.isWebUrl(url)){error(new Exception("열 수 있는 웹 주소가 없어요."));return;}
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException e){error(new Exception("링크를 열 수 있는 앱이 없어요."));}
    }
}
