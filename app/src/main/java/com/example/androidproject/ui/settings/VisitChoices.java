package com.example.androidproject.ui.settings;

import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

public final class VisitChoices {
    public interface Answer { void save(JSONArray ids, boolean remember, boolean skip); }
    public static void show(AppCompatActivity a, JSONObject room, boolean editing, Answer answer, Runnable dismiss) {
        JSONArray places=room.optJSONArray(editing?"options":"places");
        JSONArray saved=room.optJSONArray("places");
        ScrollView scroll=new ScrollView(a);LinearLayout list=new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);
        List<CheckBox> boxes=new ArrayList<>();
        for(int i=0;i<places.length();i++){
            JSONObject p=places.optJSONObject(i);CheckBox box=new CheckBox(a);
            box.setText(p.optString("name")+"\n"+p.optString("address"));
            boolean checked=!editing;
            for(int k=0;editing && k<saved.length();k++)if(saved.optJSONObject(k).optString("id").equals(p.optString("id"))) checked=true;
            box.setChecked(checked);list.addView(box);boxes.add(box);
        }
        CheckBox remember=new CheckBox(a);remember.setText("앞으로도 같은 선택 적용");if(!editing)list.addView(remember);
        new MaterialAlertDialogBuilder(a).setTitle(room.optString("name"))
            .setMessage(editing?"방문한 장소를 선택해 주세요. 모두 해제하면 이 약속의 방문 기록을 지워요.":"이번 약속에서 다녀온 장소를 보관함에 남길까요?")
            .setView(scroll).setPositiveButton(editing?"수정 저장":"보관하기",(d,w)->{
                JSONArray ids=new JSONArray();for(int i=0;i<boxes.size();i++)if(boxes.get(i).isChecked())ids.put(places.optJSONObject(i).optString("id"));
                answer.save(ids,remember.isChecked(),ids.length()==0);
            }).setNegativeButton(editing?"닫기":"남기지 않기",(d,w)->{if(!editing)answer.save(new JSONArray(),remember.isChecked(),true);})
            .setNeutralButton(editing?null:"나중에",null).setOnDismissListener(d->dismiss.run()).show();
    }
}
