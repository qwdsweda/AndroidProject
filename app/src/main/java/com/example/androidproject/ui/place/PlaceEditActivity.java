package com.example.androidproject.ui.place;

import android.os.Bundle;
import android.view.View;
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
    private String[] categories;
    private EditText name,branch,address,region,note;
    /** 시안 V6Edit: 업종은 칩 하나, 상태는 알약 두 개(함께 고를 수 있음) */
    private String categoryValue="기타";
    private boolean wantValue=true,visitedValue=false;
    private Place original;
    private String sourceId;
    /** '주소 찾기'로 고른 검색 결과 (좌표를 같이 저장하려고 기억) */
    private Place picked;
    private LinearLayout chips,pills;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);screen("");
        categories = getResources().getStringArray(R.array.place_categories);
        findViewById(R.id.form_root).setBackgroundColor(getColor(R.color.white));
        findViewById(R.id.form_toolbar).setBackgroundColor(getColor(R.color.white));
        try {
            original=new PlaceRepository(this).find(getIntent().getStringExtra("place_id"));
            sourceId=getIntent().getStringExtra("source_id");
            // 새 장소 + 공유 원본이 있으면: 공유 글에서 찾은 상호·주소를 먼저 채워 두고 확인만 받는다
            ShareTextParser.Guess guess=new ShareTextParser.Guess();
            if(original==null&&sourceId!=null){SharedSource raw=new SourceRepository(this).find(sourceId);if(raw!=null)guess=ShareTextParser.parseSource(raw.text,raw.analysis);}
            heading(original != null ? getString(R.string.detail_edit_info)
                    : guess.found() ? "빈칸만 채워 주세요" : "장소를 직접 적어 주세요");
            caption(original!=null?"바꾼 내용은 이 기기 보관함에만 저장돼요":guess.found()?"공유 글에서 찾은 내용은 미리 넣어 뒀어요":"이름과 주소만 있으면 저장할 수 있어요",6);

            label("장소 이름",null,24);
            name=box(original==null?guess.name:original.name,"예: 소문난 국밥집",R.id.edit_name);
            name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});

            label("주소","같은 이름의 다른 지점과 구분해요",18);
            LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            address=new EditText(this);address.setId(R.id.edit_address);
            styleBox(address,original==null?guess.address:original.address,"예: 서울 마포구 양화로 12");
            row.addView(address,new LinearLayout.LayoutParams(0,dp(52),1f));
            com.google.android.material.button.MaterialButton find=new com.google.android.material.button.MaterialButton(this);
            find.setText("주소 찾기");find.setMinHeight(dp(52));find.setInsetTop(0);find.setInsetBottom(0);
            find.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.tint_blue)));
            find.setTextColor(getColor(R.color.blue_600));find.setCornerRadius(dp(10));
            find.setOnClickListener(v->searchAddress());
            LinearLayout.LayoutParams fl=new LinearLayout.LayoutParams(-2,dp(52));fl.leftMargin=dp(8);row.addView(find,fl);
            add(row,8);
            // 주소 찾기 결과: 팝업 대신 바로 아래에 (찾는 동안은 스켈레톤)
            results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);
            add(results,0);

            // 지점명·지역은 거의 안 쓰므로 접어 둔다 (값이 있으면 펼친 채로)
            LinearLayout more=new LinearLayout(this);more.setOrientation(LinearLayout.VERTICAL);
            String b0=original==null?"":original.branch, r0=original==null?guess.region:original.region;
            TextView toggle=small("지점명·지역도 적기 ›",R.color.gray_500);toggle.setTextSize(13);
            toggle.setMinHeight(dp(44));toggle.setGravity(android.view.Gravity.CENTER_VERTICAL);
            add(toggle,6);
            content.addView(more,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout saved=content;content=more;
            label("지점명",null,4);branch=box(b0,"예: 합정점",R.id.edit_branch);
            label("지역",null,14);region=box(r0,"예: 서울 마포구",R.id.edit_region);
            content=saved;
            boolean open=!b0.isEmpty();
            more.setVisibility(open?View.VISIBLE:View.GONE);toggle.setVisibility(open?View.GONE:View.VISIBLE);
            toggle.setOnClickListener(v->{more.setVisibility(View.VISIBLE);toggle.setVisibility(View.GONE);});

            label("업종",null,22);
            categoryValue=original!=null?original.category:!guess.category.isEmpty()?guess.category:"기타";
            if(!Arrays.asList(categories).contains(categoryValue))categoryValue="기타";
            chips=new LinearLayout(this);chips.setOrientation(LinearLayout.VERTICAL);chips.setId(R.id.edit_category);
            add(chips,10);renderChips();

            label("어떤 곳인가요?","둘 다 고를 수 있어요",22);
            wantValue=original==null||original.wantToGo;visitedValue=original!=null&&original.visited;
            pills=new LinearLayout(this);add(pills,10);renderPills();

            label("메모","나만 봐요",22);
            note=box(original==null?"":original.sourceNote,"예: 웨이팅 길어요, 2층 창가 자리",R.id.edit_note);

            com.google.android.material.button.MaterialButton save=primary(button("보관함에 저장",R.id.save_place,v->save()));
            save.setMinHeight(dp(52));((LinearLayout.LayoutParams)save.getLayoutParams()).topMargin=dp(28);
            if(name.getText().length()>0&&address.getText().length()==0)address.requestFocus();
        } catch(Exception e){error(e);}
    }

    // ---------- 화면 조각 ----------
    private void add(View v,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);content.addView(v,lp);}
    private TextView small(String value,int color){TextView v=new TextView(this);v.setText(value);v.setTextSize(13);v.setTextColor(getColor(color));return v;}
    private void heading(String value){
        TextView v=small(value,R.color.gray_900);v.setTextSize(24);v.setTypeface(v.getTypeface(),android.graphics.Typeface.BOLD);
        v.setLetterSpacing(-0.02f);androidx.core.view.ViewCompat.setAccessibilityHeading(v,true);add(v,8);
    }
    private void caption(String value,int top){add(small(value,R.color.gray_500),top);}
    private void label(String value,String hint,int top){
        TextView v=small(value,R.color.gray_700);v.setTypeface(v.getTypeface(),android.graphics.Typeface.BOLD);
        if(hint!=null){
            android.text.SpannableStringBuilder t=new android.text.SpannableStringBuilder(value+"  · "+hint);
            t.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.text_faint)),value.length(),t.length(),0);
            t.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.NORMAL),value.length(),t.length(),0);
            v.setText(t);
        }
        add(v,top);
    }
    private void styleBox(EditText e,String value,String hint){
        e.setSingleLine(true);e.setText(value);e.setHint(hint);e.setTextSize(16);
        e.setTextColor(getColor(R.color.gray_900));e.setHintTextColor(getColor(R.color.text_faint));
        e.setBackgroundResource(R.drawable.bg_field);e.setPadding(dp(16),0,dp(16),0);e.setMinHeight(dp(52));
    }
    private EditText box(String value,String hint,int id){
        EditText e=new EditText(this);e.setId(id);styleBox(e,value,hint);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(52));lp.topMargin=dp(8);content.addView(e,lp);return e;
    }
    private TextView pill(String label,boolean on,int radius){
        TextView v=small(label,on?R.color.blue_600:R.color.gray_700);v.setTextSize(14);v.setGravity(android.view.Gravity.CENTER);
        v.setTypeface(v.getTypeface(),android.graphics.Typeface.BOLD);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setCornerRadius(dp(radius));
        bg.setColor(getColor(on?R.color.tint_blue:R.color.gray_50));if(on)bg.setStroke(Math.round(1.5f*getResources().getDisplayMetrics().density),getColor(R.color.blue_600));
        v.setBackground(bg);v.setContentDescription(label+(on?", 선택됨":""));return v;
    }
    /** 업종 칩: 한 줄에 세 개씩 */
    private void renderChips(){
        chips.removeAllViews();LinearLayout line=null;
        for(int i=0;i<categories.length;i++){
            if(i%3==0){line=new LinearLayout(this);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=i==0?0:dp(8);chips.addView(line,lp);}
            String c=categories[i];TextView chip=pill(c,c.equals(categoryValue),18);
            chip.setOnClickListener(v->{categoryValue=c;renderChips();});
            LinearLayout.LayoutParams cl=new LinearLayout.LayoutParams(0,dp(40),1f);if(i%3!=0)cl.leftMargin=dp(8);line.addView(chip,cl);
        }
    }
    private void renderPills(){
        pills.removeAllViews();
        TextView w=pill("가고 싶은 곳",wantValue,22),v=pill("다녀온 곳",visitedValue,22);
        w.setId(R.id.edit_want);v.setId(R.id.edit_visited);
        w.setOnClickListener(x->{wantValue=!wantValue;renderPills();});v.setOnClickListener(x->{visitedValue=!visitedValue;renderPills();});
        pills.addView(w,new LinearLayout.LayoutParams(0,dp(44),1f));
        LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(0,dp(44),1f);r.leftMargin=dp(8);pills.addView(v,r);
    }

    /** 이름(+지역)으로 네이버 장소 검색 → 고르면 이름·주소·업종을 채우고 좌표도 같이 저장한다 */
    private void searchAddress(){
        String q=(value(name)+" "+(region==null?"":value(region))).trim();
        if(q.isEmpty()){name.setError("장소 이름을 먼저 적어 주세요.");name.requestFocus();return;}
        android.view.inputmethod.InputMethodManager im=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if(im!=null)im.hideSoftInputFromWindow(name.getWindowToken(),0);
        int generation=++searchGeneration;
        com.example.androidproject.common.Skeleton.show(results,3);
        new Thread(()->{
            java.util.List<PlaceSearchResult> found=null;
            try{found=new PlaceSearchClient().search(q);}catch(Exception ignored){}
            final java.util.List<PlaceSearchResult> list=found;
            runOnUiThread(()->{
                if(isFinishing()||generation!=searchGeneration)return;
                results.removeAllViews();
                if(list==null||list.isEmpty()){
                    TextView none=small(list==null?"지금은 주소를 찾을 수 없어요. 직접 적어 주세요.":"‘"+q+"’로 찾은 장소가 없어요. 주소를 직접 적어 주세요.",R.color.gray_500);
                    none.setTextSize(13);none.setPadding(dp(4),dp(10),0,dp(4));
                    results.removeAllViews();results.addView(none);return;
                }
                for(int i=0;i<Math.min(list.size(),5);i++)results.addView(resultRow(list.get(i)),resultParams());
            });
        }).start();
    }
    private int searchGeneration;
    private LinearLayout results;
    private LinearLayout.LayoutParams resultParams(){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);return lp;}
    /** 결과 한 줄: 이름(굵게) + 업종 · 주소. 누르면 칸을 채우고 목록을 닫는다 */
    private View resultRow(PlaceSearchResult r){
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card_soft_14);row.setPadding(dp(16),dp(12),dp(16),dp(12));
        row.setClickable(true);row.setFocusable(true);
        android.util.TypedValue tv=new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground,tv,true);row.setForeground(getDrawable(tv.resourceId));
        TextView n=new TextView(this);n.setText(r.name);n.setTextSize(15);n.setTextColor(getColor(R.color.gray_900));
        n.setTypeface(n.getTypeface(),android.graphics.Typeface.BOLD);n.setSingleLine(true);n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(n);
        TextView m=new TextView(this);m.setText((r.category.isEmpty()?"":com.example.androidproject.data.ShareTextParser.shortCategory(r.category)+" · ")+r.address);m.setTextSize(13);
        m.setTextColor(getColor(R.color.gray_500));m.setMaxLines(2);m.setPadding(0,dp(2),0,0);row.addView(m);
        row.setContentDescription(r.name+", "+m.getText());
        row.setOnClickListener(v->{
            picked=r.toPlace();
            name.setText(picked.name);branch.setText("");address.setText(picked.address);address.setError(null);
            if(region!=null&&value(region).isEmpty())region.setText(picked.region);
            if(Arrays.asList(categories).contains(picked.category)){categoryValue=picked.category;renderChips();}
            results.removeAllViews();
        });
        return row;
    }
    private String value(EditText e){return e.getText().toString().trim();}
    private void save(){
        if(value(name).isEmpty()){name.setError("장소 이름을 적어 주세요.");name.requestFocus();return;}
        if(value(address).isEmpty()){address.setError("주소를 적어 주세요. 같은 이름의 다른 지점과 구분해요.");address.requestFocus();return;}
        try {
            PlaceRepository repo=new PlaceRepository(this);
            Place duplicate=repo.findSame(value(name),value(branch),value(address),original==null?"":original.id);
            if(duplicate!=null){
                if(original!=null){error(new Exception("같은 상호·지점·주소가 이미 있어요. 기존 장소를 확인해 주세요."));return;}
                new MaterialAlertDialogBuilder(this).setTitle("이미 보관한 장소예요")
                    .setMessage("새 카드를 만들지 않고 기존 장소에 원본을 연결할까요? 기존 메모와 상태는 유지돼요.")
                    .setNegativeButton("취소",null).setPositiveButton("기존 장소에 연결",(d,w)->{
                        try {
                            Place located = duplicate.retainMapMetadataFrom(picked);
                            if (!duplicate.hasCoordinates() && located.hasCoordinates()) repo.saveSearchResult(located);
                            linkAndFinish(duplicate);
                        } catch (Exception e) { error(e); }
                    }).show();return;
            }
            String source=original==null?"직접 입력":original.source;
            if(sourceId!=null){SharedSource raw=new SourceRepository(this).find(sourceId);if(raw!=null)source=raw.isInstagram()?"인스타그램":raw.url.contains("naver")?"네이버 지도":raw.url.contains("kakao")?"카카오맵":"공유 자료";}
            Place place=new Place(original==null?UUID.randomUUID().toString():original.id,value(name),value(branch),value(region),value(address),
                categoryValue,wantValue,visitedValue,source,value(note),
                original==null?System.currentTimeMillis():original.savedAt,sourceId==null?(original==null?"":original.sourceId):sourceId);
            place=place.retainMapMetadataFrom(picked);
            if (!place.hasCoordinates()) place=place.retainMapMetadataFrom(original);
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
