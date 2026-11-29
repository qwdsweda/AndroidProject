package com.example.androidproject.ui.place;

import android.os.Bundle;
import android.widget.*;
import android.text.InputFilter;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Arrays;
import java.util.UUID;

/** Manual confirmation; actual identification and search results must come from the server. */
public class PlaceEditActivity extends FormActivity {
    private static final String[] CATEGORIES={"음식점","카페","문화·전시","쇼핑","야외·관광","기타"};
    private EditText name,branch,address,region,note;
    private CheckBox want,visited;
    private Spinner category;
    private Place original;
    private String sourceId;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);screen("장소 확인·수정");
        try {
            original=new PlaceRepository(this).find(getIntent().getStringExtra("place_id"));
            sourceId=getIntent().getStringExtra("source_id");
            // 새 장소 + 공유 원본이 있으면: 공유 글에서 찾은 상호·주소를 먼저 채워 두고 확인만 받는다
            ShareTextParser.Guess guess=new ShareTextParser.Guess();
            if(original==null&&sourceId!=null){SharedSource raw=new SourceRepository(this).find(sourceId);if(raw!=null)guess=ShareTextParser.parseSource(raw.text,raw.analysis);}
            text(guess.found()?"공유 글·캡처에서 상호·주소를 미리 채웠어요. 맞는지 확인만 해 주세요."
                    :"상호·지점·주소를 확인해 주세요.");
            name=field("상호 (필수)",original==null?guess.name:original.name,R.id.edit_name);
            name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
            branch=field("지점명",original==null?"":original.branch,R.id.edit_branch);
            address=field("주소 (필수)",original==null?guess.address:original.address,R.id.edit_address);
            region=field("지역",original==null?guess.region:original.region,R.id.edit_region);
            text("업종");category=new Spinner(this);category.setId(R.id.edit_category);
            category.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,CATEGORIES));
            if(original!=null)category.setSelection(Math.max(0,Arrays.asList(CATEGORIES).indexOf(original.category)));
            else if(!guess.category.isEmpty())category.setSelection(Math.max(0,Arrays.asList(CATEGORIES).indexOf(guess.category)));
            content.addView(category);
            note=field("나만의 메모",original==null?"":original.sourceNote,R.id.edit_note);
            want=new CheckBox(this);want.setId(R.id.edit_want);want.setText("가고 싶은 곳");want.setChecked(original==null||original.wantToGo);content.addView(want);
            visited=new CheckBox(this);visited.setId(R.id.edit_visited);visited.setText("다녀온 곳");visited.setChecked(original!=null&&original.visited);content.addView(visited);
            text("두 상태를 함께 선택할 수 있어요. 실제 방문 날짜 기록은 서버 연결 뒤 지원해요.");
            primary(button("확인하고 보관하기",R.id.save_place,v->save()));
        } catch(Exception e){error(e);}
    }
    private String value(EditText e){return e.getText().toString().trim();}
    private void save(){
        if(value(name).isEmpty()){name.setError("상호를 입력해 주세요.");name.requestFocus();return;}
        if(value(address).isEmpty()){address.setError("지점 구분을 위해 주소를 입력해 주세요.");address.requestFocus();return;}
        try {
            PlaceRepository repo=new PlaceRepository(this);
            Place duplicate=repo.findSame(value(name),value(branch),value(address),original==null?"":original.id);
            if(duplicate!=null){
                if(original!=null){error(new Exception("같은 상호·지점·주소가 이미 있어요. 기존 장소를 확인해 주세요."));return;}
                new MaterialAlertDialogBuilder(this).setTitle("이미 보관한 장소예요")
                    .setMessage("새 카드를 만들지 않고 기존 장소에 원본을 연결할까요? 기존 메모와 상태는 유지돼요.")
                    .setNegativeButton("취소",null).setPositiveButton("기존 장소에 연결",(d,w)->linkAndFinish(duplicate)).show();return;
            }
            String source=original==null?"직접 입력":original.source;
            if(sourceId!=null){SharedSource raw=new SourceRepository(this).find(sourceId);if(raw!=null)source=raw.url.contains("instagram.com")?"인스타그램":raw.url.contains("naver")?"네이버 지도":raw.url.contains("kakao")?"카카오맵":"공유 자료";}
            Place place=new Place(original==null?UUID.randomUUID().toString():original.id,value(name),value(branch),value(region),value(address),
                category.getSelectedItem().toString(),want.isChecked(),visited.isChecked(),source,value(note),
                original==null?System.currentTimeMillis():original.savedAt,sourceId==null?(original==null?"":original.sourceId):sourceId);
            place=place.retainMapMetadataFrom(original);
            repo.save(place);linkAndFinish(place);
        }catch(Exception e){error(e);}
    }
    private void linkAndFinish(Place p){
        try {
            if(sourceId!=null){SourceRepository repo=new SourceRepository(this);SharedSource s=repo.find(sourceId);
                if(s!=null){s.placeId=p.id;s.status="직접 확인 완료";repo.save(s);}}
            Toast.makeText(this,"보관함에 저장했어요.",Toast.LENGTH_SHORT).show();setResult(RESULT_OK);finish();
        }catch(Exception e){error(e);}
    }
}
