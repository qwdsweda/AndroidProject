package com.example.androidproject.ui.share;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.common.Ui;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.place.PlaceEditActivity;
import com.google.android.material.button.MaterialButton;
import java.io.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Preserve the original share until the user confirms a specific place. */
public class ShareReceiveActivity extends FormActivity {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final Set<String> IMPORTING=java.util.Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    private static final long MAX_IMAGE=16L*1024*1024;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private String sourceId;
    private String rendered="";
    private EditText input;
    private final ActivityResultLauncher<String[]> pick=registerForActivityResult(new ActivityResultContracts.OpenDocument(),uri->{
        if(uri==null)return;
        try{ensureSource();importImage(uri);render();}catch(Exception e){error(e);}
    });
    private final Runnable refresh=new Runnable(){@Override public void run(){
        try{if(sourceId!=null){SharedSource s=new SourceRepository(ShareReceiveActivity.this).find(sourceId);
            if(s!=null&&!stamp(s).equals(rendered))render();}}catch(Exception e){error(e);return;}
        handler.postDelayed(this,700);
    }};
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);screen("");
        // 시안 V6: 흰 바탕, 제목은 화면 안의 큰 글씨로
        findViewById(R.id.form_root).setBackgroundColor(getColor(R.color.white));
        findViewById(R.id.form_toolbar).setBackgroundColor(getColor(R.color.white));
        try{
            sourceId=state==null?getIntent().getStringExtra("source_id"):state.getString("source_id");
            if(sourceId==null&&Intent.ACTION_SEND.equals(getIntent().getAction())){
                CharSequence raw=getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);
                String text=raw==null?"":raw.toString();
                if(text.length()>100000)throw new IllegalArgumentException("공유 글이 너무 길어요. 링크나 캡처 한 장으로 보내 주세요.");
                SharedSource s=new SourceRepository(this).create(text);sourceId=s.id;
                @SuppressWarnings("deprecation") Uri stream=getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
                if(stream==null&&getIntent().getClipData()!=null&&getIntent().getClipData().getItemCount()>0)
                    stream=getIntent().getClipData().getItemAt(0).getUri();
                if(stream!=null)importImage(stream);
                else if(text.trim().isEmpty()){s.status="저장 실패";s.error="전달된 글이나 이미지가 없어요. 다시 공유해 주세요.";new SourceRepository(this).save(s);}
            }
            render();
        }catch(Exception e){error(e);render();}
    }
    @Override protected void onStart(){super.onStart();handler.post(refresh);}
    @Override protected void onStop(){handler.removeCallbacks(refresh);super.onStop();}
    @Override protected void onSaveInstanceState(Bundle state){state.putString("source_id",sourceId);super.onSaveInstanceState(state);}
    private void ensureSource(){if(sourceId==null){SharedSource s=new SourceRepository(this).create(input==null?"":input.getText().toString());sourceId=s.id;}}
    private String stamp(SharedSource s){return s.status+s.error+s.imageFile+s.placeId+String.valueOf(s.analysis);}
    // ================= 화면 (시안 V6: 시작 · 읽는 중 · 찾은 장소 · 고르기 · 못 찾음) =================
    /** 자동으로 한 번 찾아본 원본 (같은 자료를 열 때마다 서버에 다시 묻지 않게) */
    private static final Set<String> AUTO=java.util.Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    /** "아니에요, 다른 곳이에요"를 눌러 고르기 화면을 보는 중 */
    private boolean pickingOther;
    /** 고르기 화면에서 고른 후보 번호 */
    private int chosen=0;
    /** 찾은 장소 화면의 '다녀온 곳' 선택 */
    private boolean visitedChoice;

    private void render(){
        content.removeAllViews();
        if(sourceId==null){renderStart();return;}
        try{
            SourceRepository repo=new SourceRepository(this);SharedSource s=repo.find(sourceId);
            if(s==null){h1("자료를 찾지 못했어요");sub("이미 지운 자료일 수 있어요.");return;}
            if(s.status.equals("원본 저장 중")&&!IMPORTING.contains(s.id)){
                s.status="저장 실패";s.error="캡처를 저장하다 멈췄어요. 캡처를 다시 골라 주세요.";repo.save(s);
            }
            if(s.status.equals("분석 중") && !SourceAnalysis.busy(s.id)){
                s.status="확인 필요";s.error="찾다가 멈췄어요. 다시 찾아볼게요.";repo.save(s);
            }
            // 처음 연 자료는 바로 찾아본다 (서버가 꺼져 있으면 공유 글·캡처 글자로 추정)
            if(s.placeId.isEmpty()&&s.analysis==null&&s.status.equals("확인 필요")
                    &&(!s.text.trim().isEmpty()||!s.imageFile.isEmpty())&&AUTO.add(s.id)){
                // 검색 결과 링크면 그 검색어로 바로 장소 검색 (링크 페이지는 서버가 못 읽는 경우가 많아서)
                SourceAnalysis.start(this,s,ShareTextParser.searchQuery(s.text));s=repo.find(sourceId);
            }
            rendered=stamp(s);
            if(!s.placeId.isEmpty()){renderLinked(s);return;}
            if(s.status.equals("원본 저장 중")||s.status.equals("분석 중")){renderReading(s);return;}
            JSONObject a=s.analysis;
            JSONArray items=a==null?null:a.optJSONArray("items");
            if("분석 실패".equals(s.status) && a!=null){renderNotFound(s,a);deleteLink(s);return;}
            if(pickingOther){renderChoose(s,items);deleteLink(s);return;}
            JSONArray mentions = ShareTextParser.mentionChoices(s);
            if(mentions!=null){renderMentions(s,mentions);deleteLink(s);return;}
            if(items!=null&&items.length()>1){renderChoose(s,items);deleteLink(s);return;}
            if(items!=null&&items.length()==1){renderFound(s,items.optJSONObject(0),null);deleteLink(s);return;}
            ShareTextParser.Guess guess=ShareTextParser.parseSource(s.text,a);
            if(guess.found())renderFound(s,null,guess);else renderNotFound(s,a);
            deleteLink(s);
        }catch(Exception e){h1("자료를 보여 주지 못했어요");sub("원본은 그대로 있어요. 잠시 뒤 다시 열어 주세요.");error(e);}
    }

    // ---------- 시작: 붙여 넣기 / 캡처 / 확인할 장소 ----------
    private void renderStart(){
        h1("어디서 본 곳인가요?");
        sub("링크나 캡처만 주세요. 장소는 저희가 찾아 드릴게요!");
        label("링크·글 붙여 넣기",26);
        String typed=input==null?"":input.getText().toString();
        input=new EditText(this);input.setId(R.id.source_text);input.setText(typed);
        input.setHint("인스타 게시물, 네이버지도 공유 글을 붙여 넣어 주세요");
        input.setHintTextColor(getColor(R.color.text_faint));input.setTextColor(getColor(R.color.gray_900));input.setTextSize(15);
        input.setBackgroundResource(R.drawable.bg_field);input.setGravity(android.view.Gravity.TOP);
        input.setMinLines(3);input.setMaxLines(6);input.setPadding(dp(16),dp(14),dp(16),dp(14));
        add(input,8);
        LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        MaterialButton paste=new MaterialButton(this);paste.setText("붙여넣기");Ui.secondary(paste);paste.setMinHeight(dp(44));
        paste.setIconResource(R.drawable.ic_link2);paste.setIconSize(dp(16));paste.setIconTint(android.content.res.ColorStateList.valueOf(getColor(R.color.gray_700)));
        paste.setOnClickListener(v->{
            android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            CharSequence clip=cm!=null&&cm.hasPrimaryClip()&&cm.getPrimaryClip().getItemCount()>0?cm.getPrimaryClip().getItemAt(0).coerceToText(this):null;
            if(clip==null||clip.toString().trim().isEmpty()){toast("복사한 글이 없어요.");return;}
            input.setText(clip);input.setSelection(input.length());
        });
        row.addView(paste,new LinearLayout.LayoutParams(-2,-2));
        View gap=new View(this);row.addView(gap,new LinearLayout.LayoutParams(0,1,1f));
        MaterialButton submit=new MaterialButton(this);submit.setId(R.id.source_submit);submit.setText("장소 찾기");Ui.primary(submit);submit.setMinHeight(dp(44));
        submit.setOnClickListener(v->{try{
            if(input.getText().toString().trim().isEmpty()){input.setError("링크나 글을 붙여 넣어 주세요.");return;}
            if(input.length()>100000){input.setError("100,000자 이내로 붙여 넣어 주세요.");return;}
            ensureSource();render();
        }catch(Exception e){error(e);}});
        row.addView(submit,new LinearLayout.LayoutParams(-2,-2));
        add(row,10);

        LinearLayout or=new LinearLayout(this);or.setGravity(android.view.Gravity.CENTER_VERTICAL);
        or.addView(hairline(),new LinearLayout.LayoutParams(0,dp(1),1f));
        TextView orText=small("또는",R.color.text_faint);orText.setPadding(dp(10),0,dp(10),0);or.addView(orText);
        or.addView(hairline(),new LinearLayout.LayoutParams(0,dp(1),1f));
        add(or,20);

        LinearLayout capture=card(R.drawable.bg_card_tint_14);capture.setId(R.id.source_image);
        capture.setPadding(dp(16),dp(18),dp(16),dp(18));capture.setOnClickListener(v->pick.launch(new String[]{"image/*"}));
        FrameLayout iconBox=new FrameLayout(this);iconBox.setBackgroundResource(R.drawable.bg_white_14);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_image);icon.setColorFilter(getColor(R.color.blue_600));
        iconBox.addView(icon,new FrameLayout.LayoutParams(dp(24),dp(24),android.view.Gravity.CENTER));
        capture.addView(iconBox,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout texts=column();
        TextView ct=small("캡처에서 찾기",R.color.gray_900);ct.setTextSize(16);bold(ct);texts.addView(ct);
        TextView cs=small("장소 이름만 보이면 충분해요",R.color.gray_500);cs.setPadding(0,dp(3),0,0);texts.addView(cs);
        LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(0,-2,1f);tl.leftMargin=dp(14);capture.addView(texts,tl);
        capture.addView(chevron());
        capture.setContentDescription("캡처에서 찾기, 장소 이름만 보이면 충분해요");
        add(capture,18);

        try{
            java.util.List<SharedSource> pending=new java.util.ArrayList<>();
            for(SharedSource s:new SourceRepository(this).all())if(s.placeId.isEmpty())pending.add(s);
            java.util.Collections.sort(pending,(x,y)->Long.compare(y.createdAt,x.createdAt));
            if(!pending.isEmpty()){
                LinearLayout head=new LinearLayout(this);head.setGravity(android.view.Gravity.BOTTOM);
                TextView h=small("",R.color.gray_900);h.setTextSize(16);bold(h);
                android.text.SpannableString t=new android.text.SpannableString("확인할 장소 "+pending.size());
                t.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.blue_600)),"확인할 장소 ".length(),t.length(),0);
                h.setText(t);androidx.core.view.ViewCompat.setAccessibilityHeading(h,true);
                head.addView(h,new LinearLayout.LayoutParams(0,-2,1f));
                TextView clear=link("모두 지우기",R.color.gray_500);clear.setTextSize(13);clear.setMinHeight(0);clear.setPadding(dp(8),dp(6),0,dp(6));
                final java.util.List<SharedSource> all=pending;
                clear.setOnClickListener(v->confirmDelete(all,"확인할 장소 "+all.size()+"곳을 모두 지울까요?",false));
                head.addView(clear);
                add(head,30);
                int shown=0;
                for(SharedSource s:pending){if(++shown>10)break;add(pendingRow(s),shown==1?8:0);}
                TextView tip=small("길게 누르면 하나씩 지울 수 있어요",R.color.text_faint);tip.setTextSize(12);add(tip,4);
            }
        }catch(Exception ignored){/* 목록을 못 읽어도 시작 화면은 보여 준다 */}

        TextView map=link("지도에서 직접 찾기",R.color.gray_500);
        map.setOnClickListener(v->startActivity(new Intent(this,com.example.androidproject.ui.map.PlaceMapActivity.class)));
        add(map,24);
    }

    private View pendingRow(SharedSource s){
        LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0,dp(10),0,dp(10));row.setMinimumHeight(dp(64));row.setBackgroundResource(ripple());
        ImageView thumb=new ImageView(this);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.setBackgroundResource(R.drawable.bg_field);
        thumb.setClipToOutline(true);
        File image=s.imageFile.isEmpty()?null:new File(getFilesDir(),"shared/"+s.imageFile);
        if(image!=null&&image.isFile()){
            BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=8;Bitmap b=BitmapFactory.decodeFile(image.getPath(),o);
            if(b!=null)thumb.setImageBitmap(b);
        }else{thumb.setImageResource(R.drawable.ic_link2);thumb.setScaleType(ImageView.ScaleType.CENTER);thumb.setColorFilter(getColor(R.color.gray_500));}
        row.addView(thumb,new LinearLayout.LayoutParams(dp(44),dp(44)));
        boolean failed=s.status.equals("저장 실패")||s.status.equals("분석 실패");
        ShareTextParser.Guess g=ShareTextParser.parseSource(s.text,s.analysis);
        String title=g.found()&&!g.name.isEmpty()?g.name:failed?"장소를 못 찾았어요":!s.imageFile.isEmpty()?"공유한 캡처":snippet(s.text);
        LinearLayout texts=column();
        TextView t=small(title,failed?R.color.gray_500:R.color.gray_900);t.setTextSize(15);bold(t);t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);texts.addView(t);
        TextView m=small(kind(s)+" · "+ago(s.createdAt),R.color.gray_500);m.setPadding(0,dp(2),0,0);texts.addView(m);
        LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(0,-2,1f);tl.leftMargin=dp(12);tl.rightMargin=dp(8);row.addView(texts,tl);
        TextView action=small(failed?"직접 찾기":"확인하기",failed?R.color.gray_500:R.color.blue_600);bold(action);row.addView(action);
        row.setContentDescription(title+", "+kind(s)+", "+(failed?"직접 찾기":"확인하기"));
        row.setOnClickListener(v->startActivity(new Intent(this,ShareReceiveActivity.class).putExtra("source_id",s.id)));
        row.setOnLongClickListener(v->{confirmDelete(java.util.Collections.singletonList(s),"이 자료를 지울까요?",false);return true;});
        return row;
    }

    /** 공유 자료와 보관해 둔 캡처 파일을 지운다. 보관함에 저장한 장소는 그대로 둔다 */
    private void confirmDelete(java.util.List<SharedSource> targets,String title,boolean closeAfter){
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle(title)
            .setMessage("공유한 링크·캡처가 지워져요. 보관함에 저장한 장소는 남아 있어요.")
            .setNegativeButton("취소",null).setPositiveButton("지우기",(d,w)->{
                try{
                    SourceRepository repo=new SourceRepository(this);
                    for(SharedSource t:targets){
                        if(!t.imageFile.isEmpty())new File(getFilesDir(),"shared/"+t.imageFile).delete();
                        repo.delete(t.id);
                    }
                    toast(targets.size()>1?targets.size()+"개를 지웠어요":"지웠어요");
                    if(closeAfter)finish();else render();
                }catch(Exception e){error(e);}
            }).show();
    }

    // ---------- 읽는 중 ----------
    private void renderReading(SharedSource s){
        boolean capture=!s.imageFile.isEmpty()||s.status.equals("원본 저장 중");
        h1("장소를 찾고 있어요").setId(R.id.source_status);
        sub(capture?"보여 주신 캡처, 꼼꼼히 보고 있어요":"보내 주신 글, 꼼꼼히 보고 있어요");
        View art=capture?scanPreview(s):null;
        if(art==null){
            com.example.androidproject.common.MoaLoaderView loader=new com.example.androidproject.common.MoaLoaderView(this);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(120),dp(120));lp.gravity=android.view.Gravity.CENTER_HORIZONTAL;lp.topMargin=dp(36);
            content.addView(loader,lp);
        }else{
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(200),dp(280));lp.gravity=android.view.Gravity.CENTER_HORIZONTAL;lp.topMargin=dp(24);
            content.addView(art,lp);
        }
        boolean saving=s.status.equals("원본 저장 중");
        add(step(saving?1:2,saving?(capture?"보여 주신 캡처 확인 중…":"보내 주신 글 확인 중…"):"장소 파악 완료!"),36);
        add(step(saving?0:1,saving?"맛집 레이더 돌리기":"맛집 레이더 돌려보는 중…"),16);
        add(step(0,"보관함에 쏙 넣기"),16);
        TextView note=small("페이지를 벗어나도 장소는 계속 찾아요!",R.color.text_faint);note.setGravity(android.view.Gravity.CENTER);
        add(note,40);
        bigButton("나중에 확인할게요",android.view.View.generateViewId(),false,v->finish());
    }

    /** 캡처 미리보기 위로 파란 선이 오르내린다 (시안 V6Reading). 캡처가 아직 저장 전이면 null → 밥그릇 애니메이션 */
    private View scanPreview(SharedSource s){
        if(s.imageFile.isEmpty())return null;
        File image=new File(getFilesDir(),"shared/"+s.imageFile);
        if(!image.isFile())return null;
        BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=4;
        Bitmap b=BitmapFactory.decodeFile(image.getPath(),o);if(b==null)return null;
        FrameLayout box=new FrameLayout(this);
        box.setBackgroundResource(R.drawable.bg_card_soft_14);box.setClipToOutline(true);
        box.setContentDescription("보여 주신 캡처");
        ImageView pic=new ImageView(this);pic.setImageBitmap(b);pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(pic,new FrameLayout.LayoutParams(-1,-1));
        View line=new View(this);line.setBackgroundResource(R.drawable.bg_scan_line);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(line,new FrameLayout.LayoutParams(-1,dp(36)));
        // 화면 애니메이션을 끈 기기에서는 선을 가운데에 멈춰 둔다
        float scale=android.provider.Settings.Global.getFloat(getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f);
        if(scale>0f){
            android.animation.ObjectAnimator move=android.animation.ObjectAnimator.ofFloat(line,"translationY",-dp(18),dp(280-18));
            move.setDuration(1800);move.setRepeatCount(android.animation.ValueAnimator.INFINITE);move.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            move.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            line.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                @Override public void onViewAttachedToWindow(View v){move.start();}
                @Override public void onViewDetachedFromWindow(View v){move.cancel();}
            });
        }else line.setTranslationY(dp(140-18));
        return box;
    }

    /** state 2 끝남(파란 체크) · 1 진행 중(파란 글씨) · 0 아직(회색) */
    private View step(int state,String text){
        LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView dot=new ImageView(this);
        if(state==2){dot.setBackgroundResource(R.drawable.bg_check_on);dot.setImageResource(R.drawable.ic_check);dot.setColorFilter(getColor(R.color.white));dot.setPadding(dp(6),dp(6),dp(6),dp(6));}
        else if(state==1)dot.setBackgroundResource(R.drawable.bg_step_now);
        else dot.setBackgroundResource(R.drawable.bg_field_round);
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(state==1){
            // 진행 중인 단계: 빈 동그라미 대신 도는 스피너
            com.google.android.material.progressindicator.CircularProgressIndicator spin=
                    new com.google.android.material.progressindicator.CircularProgressIndicator(this);
            spin.setIndeterminate(true);spin.setIndicatorSize(dp(22));spin.setTrackThickness(dp(3));
            spin.setIndicatorColor(getColor(R.color.blue_600));spin.setTrackColor(getColor(R.color.tint_blue));
            spin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout box=new FrameLayout(this);
            box.addView(spin,new FrameLayout.LayoutParams(-2,-2,android.view.Gravity.CENTER));
            row.addView(box,new LinearLayout.LayoutParams(dp(24),dp(24)));
        }else row.addView(dot,new LinearLayout.LayoutParams(dp(24),dp(24)));
        TextView t=small(text,state==0?R.color.text_faint:state==1?R.color.blue_600:R.color.gray_900);t.setTextSize(15);if(state>0)bold(t);
        LinearLayout.LayoutParams tl=new LinearLayout.LayoutParams(-2,-2);tl.leftMargin=dp(12);row.addView(t,tl);
        if(state==1)waveText(t);
        return row;
    }

    /** 진행 중인 단계 글자 위로 밝은 띠가 왼쪽 → 오른쪽으로 흘러가는 물결 */
    private void waveText(TextView t){
        int base=getColor(R.color.blue_600),light=0xFFA9B8FF;
        android.animation.ValueAnimator wave=android.animation.ValueAnimator.ofFloat(0f,1f);
        wave.setDuration(1400);wave.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        wave.setInterpolator(new android.view.animation.LinearInterpolator());
        wave.addUpdateListener(an->{
            float w=t.getWidth();if(w<=0)return;
            float band=w*0.35f,x=-band+(w+2*band)*(float)an.getAnimatedValue();
            t.getPaint().setShader(new android.graphics.LinearGradient(x-band,0,x+band,0,
                    new int[]{base,light,base},new float[]{0f,0.5f,1f},android.graphics.Shader.TileMode.CLAMP));
            t.invalidate();
        });
        t.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){wave.start();}
            @Override public void onViewDetachedFromWindow(View v){wave.cancel();t.getPaint().setShader(null);}
        });
    }

    // ---------- 찾은 장소 확인 ----------
    private void renderFound(SharedSource s,JSONObject item,ShareTextParser.Guess guess){
        String name=item!=null?item.optString("name"):guess.name;
        String address=item!=null?item.optString("address"):guess.address;
        String category=item!=null?PlaceSearchResult.archiveCategory(item.optString("category")):guess.category;
        String photoAddress = s.analysis == null ? "" : s.analysis.optString("ocrAddress");
        h1(name.isEmpty() && !photoAddress.isEmpty() ? "사진에서 주소를 찾았어요" : "찾았다! 여기 맞죠?").setId(R.id.source_status);
        sub(item != null && !photoAddress.isEmpty() ? "사진에서 읽은 주소 · " + photoAddress : kind(s)+"에서 찾았어요");
        LinearLayout box=card(R.drawable.bg_card_soft_14);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(16),dp(18),dp(18));
        if(category!=null&&!category.isEmpty()&&!category.equals("기타")){
            TextView chip=small(category,Ui.categoryFg(category));bold(chip);chip.setTextSize(12);
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setCornerRadius(dp(6));bg.setColor(getColor(Ui.categoryBg(category)));
            chip.setBackground(bg);chip.setPadding(dp(9),dp(3),dp(9),dp(3));
            box.addView(chip,new LinearLayout.LayoutParams(-2,-2));
        }
        TextView n=small(name.isEmpty()?"이름을 찾지 못했어요":name,name.isEmpty()?R.color.text_faint:R.color.gray_900);n.setTextSize(22);bold(n);n.setPadding(0,dp(8),0,0);box.addView(n);
        TextView ad=small(address.isEmpty()?"주소를 찾지 못했어요":address,address.isEmpty()?R.color.text_faint:R.color.gray_700);ad.setTextSize(14);ad.setPadding(0,dp(4),0,0);box.addView(ad);
        TextView fix=link("이름·주소 고치기 ›",R.color.gray_500);fix.setGravity(android.view.Gravity.START);fix.setPadding(0,dp(12),0,dp(4));
        fix.setOnClickListener(v->startActivity(new Intent(this,PlaceEditActivity.class).putExtra("source_id",sourceId)));
        box.addView(fix);
        add(box,22);

        label("어떤 곳인가요?",24);
        LinearLayout pills=new LinearLayout(this);
        TextView want=pill("가고 싶은 곳",!visitedChoice),went=pill("다녀온 곳",visitedChoice);
        want.setOnClickListener(v->{visitedChoice=false;render();});went.setOnClickListener(v->{visitedChoice=true;render();});
        LinearLayout.LayoutParams pl=new LinearLayout.LayoutParams(0,dp(44),1f);pills.addView(want,pl);
        LinearLayout.LayoutParams pr=new LinearLayout.LayoutParams(0,dp(44),1f);pr.leftMargin=dp(8);pills.addView(went,pr);
        add(pills,10);
        evidenceLink(s.analysis);

        boolean ready=!name.isEmpty()&&!address.isEmpty();
        MaterialButton save=bigButton(ready?"보관함에 저장":"빈칸 채우고 저장",R.id.source_confirm,true,v->{
            if(!ready){startActivity(new Intent(this,PlaceEditActivity.class).putExtra("source_id",sourceId));return;}
            saveFound(s,item,name,address,category,guess);
        });
        ((LinearLayout.LayoutParams)save.getLayoutParams()).topMargin=dp(28);
        TextView other=link("아니에요, 다른 곳이에요",R.color.gray_500);
        other.setOnClickListener(v->{pickingOther=true;chosen=-1;render();});
        add(other,4);
    }

    private Place placeFromSearch(SharedSource source, PlaceSearchResult result) {
        return source.isInstagram() ? result.toPlace(kind(source), source.id) : result.toPlace();
    }

    private void saveFound(SharedSource s,JSONObject item,String name,String address,String category,ShareTextParser.Guess guess){
        try {
            PlaceRepository places = new PlaceRepository(this);
            if (item != null) {
                finishSave(s, places.saveSearchResult(placeFromSearch(s, new PlaceSearchResult(item))));
                return;
            }
            Place existing = places.findSame(name, "", address, "");
            if (existing != null && existing.hasCoordinates()) {
                finishSave(s, existing);
                return;
            }
            Place caption = new Place(java.util.UUID.randomUUID().toString(), name, "", guess.region, address,
                    category == null || category.isEmpty() ? "기타" : category, true, false, kind(s), "", System.currentTimeMillis(), s.id);
            if (s.isInstagram()) locateBeforeSave(s, caption);
            else saveCaption(s, caption);
        } catch (Exception e) { error(e); }
    }

    private androidx.appcompat.app.AlertDialog locationDialog;

    private void locateBeforeSave(SharedSource source, Place caption) {
        if (locationDialog != null && locationDialog.isShowing()) return;
        androidx.appcompat.app.AlertDialog progress = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setMessage("네이버 지도에서 위치를 확인하고 있어요.").setNegativeButton("취소", null).show();
        locationDialog = progress;
        IO.execute(() -> {
            PlaceSearchResult result = null;
            String message = "상호와 주소가 일치하는 위치를 하나로 확인할 수 없어요.";
            try { result = new PlaceSearchClient().findLocation(caption); }
            catch (Exception e) { message = "지금은 지도 검색에 연결할 수 없어요. 잠시 후 다시 시도해 주세요."; }
            PlaceSearchResult match = result;
            String reason = message;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !progress.isShowing()) return;
                progress.dismiss();
                if (match != null) {
                    saveCaption(source, caption.withLocation(match.latitude, match.longitude));
                    return;
                }
                locationDialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("지도 위치 확인").setMessage(reason)
                        .setPositiveButton("장소 직접 찾기", (d,w) -> { pickingOther = true; render(); })
                        .setNegativeButton("닫기", null).show();
            });
        });
    }

    private void saveCaption(SharedSource source, Place caption) {
        try {
            PlaceRepository places = new PlaceRepository(this);
            Place stored;
            if (caption.hasCoordinates()) {
                stored = places.saveSearchResult(caption);
            } else {
                stored = places.findSame(caption.name, caption.branch, caption.address, "");
                if (stored == null) { places.save(caption); stored = caption; }
            }
            finishSave(source, stored);
        } catch (Exception e) { error(e); }
    }

    private void finishSave(SharedSource source, Place place) {
        new PlaceRepository(this).updateStatuses(place.id, !visitedChoice, visitedChoice);
        link(source, place);
        toast("보관함에 쏙!");
        startActivity(ArchiveActivity.openPlace(this, place.id));
        finish();
    }

    @Override protected void onDestroy() {
        if (locationDialog != null) locationDialog.dismiss();
        super.onDestroy();
    }

    private void link(SharedSource s,Place p){
        SourceRepository repo=new SourceRepository(this);SharedSource latest=repo.find(s.id);if(latest==null)latest=s;
        latest.placeId=p.id;latest.status="식별 완료";latest.error="";repo.save(latest);
    }

    // ---------- 여러 곳 중 고르기 ----------
    private void renderChoose(SharedSource s,JSONArray items){
        int count=items==null?0:items.length();
        h1(count>0?"찾는 장소가 있나요?":"어떤 장소를 찾을까요?").setId(R.id.source_status);
        sub(count>1?"검색된 "+count+"곳의 상호와 주소를 확인해 주세요":count==1?"이 장소가 아니라면 다시 찾아봐요":"장소 이름이나 주소로 찾아봐요");
        if (s.analysis != null && !s.analysis.optString("ocrAddress").isEmpty())
            sub("사진에서 읽은 주소 · " + s.analysis.optString("ocrAddress"));
        staleOnSearch.clear();
        searchRow(s);
        if(count>0){
            if(chosen>=count)chosen=0;
            for(int i=0;i<count;i++){
                JSONObject item=items.optJSONObject(i);final int index=i;
                View c=choice(item.optString("name"),item.optString("address")+categorySuffix(item.optString("category")),i==chosen,v->{chosen=index;render();});
                add(c,i==0?18:10);staleOnSearch.add(c);
            }
        }
        previousLink(s);
        previewRetry(s,s.analysis);
        LinearLayout foot=new LinearLayout(this);foot.setGravity(android.view.Gravity.CENTER_VERTICAL);foot.setPadding(0,dp(6),0,0);
        TextView q=small("찾는 곳이 없나요?",R.color.gray_500);q.setTextSize(14);foot.addView(q,new LinearLayout.LayoutParams(0,-2,1f));
        TextView manual=link("직접 입력하기",R.color.blue_600);bold(manual);
        manual.setOnClickListener(v->startActivity(new Intent(this,PlaceEditActivity.class).putExtra("source_id",sourceId)));
        foot.addView(manual);
        View line=hairline();line.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(1)));
        add(line,22);add(foot,0);
        if(count>0&&chosen>=0){
            MaterialButton save=bigButton("이 곳으로 저장",R.id.source_confirm,true,v->{
                JSONObject item=items.optJSONObject(chosen);if(item==null)return;
                saveFound(s,item,item.optString("name"),item.optString("address"),PlaceSearchResult.archiveCategory(item.optString("category")),null);
            });
            ((LinearLayout.LayoutParams)save.getLayoutParams()).topMargin=dp(20);
            staleOnSearch.add(save);
        }
    }
    /** 인스타 미리보기(카드뉴스 첫 장)를 폰 OCR로 읽어 다시 찾기 */
    private void previewRetry(SharedSource s,JSONObject a){
        if(a==null||a.optString("previewImage").isEmpty())return;
        TextView retry=link("미리보기 사진에서 다시 찾기",R.color.blue_600);bold(retry);retry.setGravity(android.view.Gravity.START);
        retry.setOnClickListener(v->{try{SourceAnalysis.start(this,s,"","","",true);render();}catch(Exception e){error(e);}});
        add(retry,14);
    }

    /** 다시 검색하면 숨길 예전 후보 줄·저장 버튼 (새 결과만 보이게) */
    private final java.util.List<View> staleOnSearch=new java.util.ArrayList<>();

    /** 글에 장소가 여러 개 나온 경우: 하나를 고르면 그 장소로 다시 찾는다 */
    private void renderMentions(SharedSource s,JSONArray mentions){
        h1("어떤 장소를 저장할까요?").setId(R.id.source_status);
        sub("장소를 누르면 검색어를 확인하고 수정할 수 있어요.");
        for (int i = 0; i < mentions.length(); i++) {
            JSONObject mention = mentions.optJSONObject(i);
            if (mention == null) continue;
            String name = ShareTextParser.suggestedName(mention.optString("name"));
            add(choice(name.isEmpty() ? "장소 이름 입력" : name, mention.optString("address"), false,
                    v -> editMention(s, mention, name)), i == 0 ? 20 : 10);
        }
        evidenceLink(s.analysis);
    }

    private void editMention(SharedSource source, JSONObject mention, String name) {
        EditText query = new EditText(this);
        query.setId(R.id.source_query);
        query.setSingleLine(true);
        query.setHint("장소 이름이나 주소");
        query.setText(name);
        query.setSelection(query.length());
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        FrameLayout field = new FrameLayout(this);
        field.setPadding(dp(24), dp(8), dp(24), 0);
        field.addView(query);
        androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("장소 검색어 수정").setView(field)
                .setNegativeButton("취소", null).setPositiveButton("검색하기", null).show();
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String term = query.getText().toString().trim();
            if (term.isEmpty() || term.length() > 100) {
                query.setError("검색어를 1~100자로 입력해 주세요.");
                return;
            }
            try {
                SourceAnalysis.start(this, source, term, mention.optString("address"), mention.optString("region"), false);
                dialog.dismiss();
                render();
            } catch (Exception e) { error(e); }
        });
        query.setOnEditorActionListener((v, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            return true;
        });
    }

    // ---------- 못 찾음 ----------
    private void renderNotFound(SharedSource s,JSONObject a){
        h1("장소를 못 찾았어요").setId(R.id.source_status);
        String why;
        if(s.status.equals("저장 실패"))why=s.error.isEmpty()?"캡처를 저장하지 못했어요. 다시 골라 주세요.":s.error;
        else if(s.status.equals("분석 실패"))why=s.error.isEmpty()?"자동 분석을 마치지 못했어요. 다시 찾아보거나 장소 이름을 입력해 주세요.":s.error;
        else if(a!=null&&a.optBoolean("mapLinkOnly"))why="지도 링크만으로는 장소 이름을 알 수 없어요. 네이버지도에서 ‘공유 → 모아밥’으로 보내면 이름과 주소가 같이 와요.";
        else if(a!=null && a.optBoolean("previewAvailable") && "needs_input".equals(a.optString("state")))
            why="게시물 미리보기를 읽었지만 일치하는 장소를 찾지 못했어요. 상호나 주소로 다시 찾아보세요.";
        else why="장소 이름이나 주소로 찾아보거나 직접 입력해 주세요.";
        sub(why);
        previousLink(s);
        searchRow(s);
        previewRetry(s,a);
        if(!s.status.equals("저장 실패")&&(a==null||s.status.equals("분석 실패"))&&(!s.text.trim().isEmpty()||!s.imageFile.isEmpty()))
            bigButton("다시 찾아보기",android.view.View.generateViewId(),false,v->analyze(s,""));
        bigButton(s.imageFile.isEmpty()?"캡처로 찾기":"캡처 다시 고르기",R.id.source_image,false,v->pick.launch(new String[]{"image/*"}));
        if(!s.url.isEmpty()){TextView open=link("원본 링크 열기",R.color.gray_500);open.setOnClickListener(v->openUrl(s.url));add(open,8);}
        evidenceLink(a);
        MaterialButton manual=bigButton("직접 입력하기",R.id.source_confirm,true,
                v->startActivity(new Intent(this,PlaceEditActivity.class).putExtra("source_id",sourceId)));
        ((LinearLayout.LayoutParams)manual.getLayoutParams()).topMargin=dp(24);
    }

    // ---------- 이미 보관함에 연결된 자료 ----------
    private void renderLinked(SharedSource s){
        Place p=null;try{p=new PlaceRepository(this).find(s.placeId);}catch(Exception ignored){}
        h1("보관함에 있는 장소예요").setId(R.id.source_status);
        sub(kind(s)+"에서 저장했어요");
        if(p!=null){
            LinearLayout box=card(R.drawable.bg_card_soft_14);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(18),dp(16),dp(18),dp(18));
            TextView n=small(p.displayName(),R.color.gray_900);n.setTextSize(20);bold(n);box.addView(n);
            TextView ad=small(p.address,R.color.gray_700);ad.setTextSize(14);ad.setPadding(0,dp(4),0,0);box.addView(ad);
            add(box,22);
            final String id=p.id;
            MaterialButton open=bigButton("장소 보기",android.view.View.generateViewId(),true,
                    v->startActivity(com.example.androidproject.ui.archive.ArchiveActivity.openPlace(this, id)));
            ((LinearLayout.LayoutParams)open.getLayoutParams()).topMargin=dp(24);
        }
        bigButton("다른 장소로 바꾸기",R.id.source_confirm,false,
                v->startActivity(new Intent(this,PlaceEditActivity.class).putExtra("source_id",sourceId).putExtra("place_id",s.placeId)));
    }

    private void deleteLink(SharedSource s){
        if (s.placeId.isEmpty() && !s.imageFile.isEmpty() && s.analysis != null) {
            TextView reread = link("이 캡처 다시 읽기", R.color.blue_600);
            reread.setOnClickListener(v -> { pickingOther = false; analyze(s, ""); });
            add(reread, 12);
        }
        TextView del=link("이 자료 지우기",R.color.text_faint);del.setTextSize(13);
        del.setOnClickListener(v->confirmDelete(java.util.Collections.singletonList(s),"이 자료를 지울까요?",true));
        add(del,16);
    }

    // ---------- 공통 조각 ----------
    private void searchRow(SharedSource s){
        LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_field);row.setPadding(dp(14),0,dp(6),0);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_search);icon.setColorFilter(getColor(R.color.text_faint));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(icon,new LinearLayout.LayoutParams(dp(18),dp(18)));
        EditText q=new EditText(this);q.setSingleLine(true);q.setBackground(null);q.setTextSize(16);q.setTextColor(getColor(R.color.gray_900));
        q.setHint("장소 이름이나 주소");q.setHintTextColor(getColor(R.color.text_faint));q.setContentDescription("장소 이름이나 주소로 다시 찾기");
        String term = s.searchQuery;
        if (term.isEmpty()) {
            JSONArray queries = s.analysis == null ? null : s.analysis.optJSONArray("queries");
            String guess = queries == null ? "" : queries.optString(0);
            if (guess.isEmpty()) {
                ShareTextParser.Guess read = ShareTextParser.parseSource(s.text, s.analysis);
                guess = read.name.isEmpty() ? read.address : read.name;
            }
            term = ShareTextParser.suggestedName(guess);
        }
        q.setId(R.id.source_query);
        q.setText(term);
        q.setSelection(q.length());
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams ql=new LinearLayout.LayoutParams(0,-2,1f);ql.leftMargin=dp(8);row.addView(q,ql);
        MaterialButton go=new MaterialButton(this);go.setText("찾기");go.setMinHeight(dp(40));go.setMinimumHeight(dp(40));
        go.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.white)));go.setTextColor(getColor(R.color.gray_700));
        // 결과는 화면을 바꾸지 않고 검색창 바로 아래에 (그냥 지도 검색이라 '찾는 중' 화면까지 갈 필요 없음)
        LinearLayout results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);
        View.OnClickListener search=v->{
            String text=q.getText().toString().trim();
            if(text.isEmpty()||text.length()>100){q.setError("장소 이름이나 주소를 100자 이내로 적어 주세요.");return;}
            hideKeyboard(q);
            inlineSearch(s,text,results);
        };
        go.setOnClickListener(search);
        q.setOnEditorActionListener((v,action,e)->{if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;search.onClick(v);return true;});
        row.addView(go,new LinearLayout.LayoutParams(-2,-2));
        row.setMinimumHeight(dp(52));
        add(row,20);
        add(results,4);
    }

    private int searchGeneration;
    /** 검색창 아래에 지도 검색 결과를 바로 보여 주고, 고르면 보관함에 저장 + 이 자료와 연결 */
    private void inlineSearch(SharedSource s,String text,LinearLayout results){
        int generation=++searchGeneration;
        for(View old:staleOnSearch)old.setVisibility(View.GONE);
        results.removeAllViews();
        com.example.androidproject.common.Skeleton.show(results,3);
        new Thread(()->{
            java.util.List<com.example.androidproject.data.PlaceSearchResult> found=null;String failure=null;
            try{found=new com.example.androidproject.data.PlaceSearchClient().search(text);}
            catch(Exception e){failure=e.getMessage()==null?"검색하지 못했어요. 잠시 후 다시 시도해 주세요.":e.getMessage();}
            final java.util.List<com.example.androidproject.data.PlaceSearchResult> list=found;final String error=failure;
            runOnUiThread(()->{
                if(isFinishing()||generation!=searchGeneration)return;
                results.removeAllViews();
                if(error!=null||list==null||list.isEmpty()){
                    TextView none=small(error!=null?error:"‘"+text+"’로 찾은 장소가 없어요. 다른 이름이나 주소로 찾아보세요.",R.color.gray_500);
                    none.setPadding(dp(4),dp(10),0,dp(4));results.addView(none);return;
                }
                for(int i=0;i<Math.min(5,list.size());i++){
                    com.example.androidproject.data.PlaceSearchResult r=list.get(i);
                    View c=choice(r.name,(r.category.isEmpty()?"":com.example.androidproject.data.ShareTextParser.shortCategory(r.category)+" · ")+r.address,false,v->{
                        try{Place saved=new PlaceRepository(this).saveSearchResult(placeFromSearch(s, r));link(s,saved);render();}
                        catch(Exception e){error(e);}
                    });
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);
                    results.addView(c,lp);
                }
            });
        }).start();
    }

    private void hideKeyboard(View v){
        android.view.inputmethod.InputMethodManager im=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        if(im!=null)im.hideSoftInputFromWindow(v.getWindowToken(),0);
    }

    /** 이 지도 링크로 전에 저장한 장소가 있으면 바로 연결 */
    private void previousLink(SharedSource s){
        if(s.url.isEmpty()||!s.text.trim().equals(s.url))return;
        try{
            SourceRepository sources=new SourceRepository(this);String id=sources.previousMapPlace(s);
            Place saved=id.isEmpty()?null:new PlaceRepository(this).find(id);if(saved==null)return;
            add(choice("이 링크로 저장한 장소 연결",saved.name+" · "+saved.address,false,v->{
                try{link(s,saved);render();}catch(Exception e){error(e);}}),18);
        }catch(Exception ignored){}
    }

    private void evidenceLink(JSONObject a){
        if(a==null||(a.optString("previewText").isEmpty()&&a.optString("ocrText").isEmpty()))return;
        TextView ev=link("어디서 찾았는지 보기",R.color.gray_500);ev.setGravity(android.view.Gravity.START);
        ev.setOnClickListener(v->new com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("원본에서 읽은 글")
                .setMessage((a.optString("previewText")+"\n"+a.optString("ocrText")).trim()).setPositiveButton("닫기",null).show());
        add(ev,14);
    }

    /** 라디오 카드: 고르면 파란 테두리 + 체크 */
    private View choice(String title,String meta,boolean on,View.OnClickListener click){
        LinearLayout row=card(on?R.drawable.bg_card_outline_blue:R.drawable.bg_card_soft_14);
        row.setPadding(dp(16),dp(14),dp(16),dp(14));row.setMinimumHeight(dp(64));row.setOnClickListener(click);
        LinearLayout texts=column();
        TextView t=small(title,R.color.gray_900);t.setTextSize(16);bold(t);texts.addView(t);
        if(!meta.isEmpty()){TextView m=small(meta,R.color.gray_500);m.setPadding(0,dp(3),0,0);texts.addView(m);}
        row.addView(texts,new LinearLayout.LayoutParams(0,-2,1f));
        ImageView mark=new ImageView(this);mark.setBackgroundResource(on?R.drawable.bg_check_on:R.drawable.bg_check_off);
        if(on){mark.setImageResource(R.drawable.ic_check);mark.setColorFilter(getColor(R.color.white));mark.setPadding(dp(5),dp(5),dp(5),dp(5));}
        LinearLayout.LayoutParams ml=new LinearLayout.LayoutParams(dp(22),dp(22));ml.leftMargin=dp(12);row.addView(mark,ml);
        row.setContentDescription(title+", "+meta+(on?", 선택됨":""));
        return row;
    }

    private String categorySuffix(String raw){String c=PlaceSearchResult.archiveCategory(raw);return c==null||c.isEmpty()||c.equals("기타")?"":" · "+c;}

    private TextView pill(String label,boolean on){
        TextView v=small(label,on?R.color.blue_600:R.color.gray_700);bold(v);v.setTextSize(14);v.setGravity(android.view.Gravity.CENTER);
        v.setBackgroundResource(on?R.drawable.bg_pill_on:R.drawable.bg_pill_gray);
        v.setContentDescription(label+(on?", 선택됨":""));
        return v;
    }

    private TextView h1(String value){
        TextView v=small(value,R.color.gray_900);v.setTextSize(24);bold(v);v.setLetterSpacing(-0.02f);v.setLineSpacing(0,1.2f);
        androidx.core.view.ViewCompat.setAccessibilityHeading(v,true);add(v,8);return v;
    }
    private TextView sub(String value){TextView v=small(value,R.color.gray_500);v.setLineSpacing(dp(2),1f);add(v,6);return v;}
    private TextView label(String value,int top){TextView v=small(value,R.color.gray_700);bold(v);add(v,top);return v;}
    private TextView small(String value,int color){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(13);v.setTextColor(getColor(color));return v;
    }
    private void bold(TextView v){v.setTypeface(v.getTypeface(),android.graphics.Typeface.BOLD);}
    private TextView link(String value,int color){
        TextView v=small(value,color);v.setTextSize(14);v.setGravity(android.view.Gravity.CENTER);
        v.setMinHeight(dp(44));v.setPadding(dp(4),dp(12),dp(4),dp(12));v.setBackgroundResource(ripple());return v;
    }
    private MaterialButton bigButton(String label,int id,boolean primary,View.OnClickListener click){
        MaterialButton b=new MaterialButton(this);b.setId(id);b.setText(label);b.setOnClickListener(click);
        if(primary)Ui.primary(b);else Ui.secondary(b);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(52));lp.topMargin=dp(10);content.addView(b,lp);return b;
    }
    private LinearLayout card(int background){
        LinearLayout v=new LinearLayout(this);v.setGravity(android.view.Gravity.CENTER_VERTICAL);v.setBackgroundResource(background);
        v.setClickable(true);v.setFocusable(true);return v;
    }
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private View hairline(){View v=new View(this);v.setBackgroundColor(getColor(R.color.gray_100));v.setMinimumHeight(dp(1));return v;}
    private ImageView chevron(){
        ImageView v=new ImageView(this);v.setImageResource(R.drawable.ic_right);v.setColorFilter(getColor(R.color.text_faint));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);v.setLayoutParams(new LinearLayout.LayoutParams(dp(18),dp(18)));return v;
    }
    private int ripple(){
        android.util.TypedValue tv=new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground,tv,true);return tv.resourceId;
    }
    private void add(View v,int top){
        LinearLayout.LayoutParams lp=v.getLayoutParams() instanceof LinearLayout.LayoutParams?(LinearLayout.LayoutParams)v.getLayoutParams()
                :new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(top);content.addView(v,lp);
    }
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}
    private static String kind(SharedSource s){
        String u=s.url==null?"":s.url;
        if(s.isInstagram())return !s.imageFile.isEmpty()?"인스타 캡처":"인스타 게시물";
        if(u.contains("naver"))return "네이버지도 링크";
        if(u.contains("kakao"))return "카카오맵 링크";
        if(!s.imageFile.isEmpty())return "캡처";
        return u.isEmpty()?"공유한 글":"공유한 링크";
    }
    private static String snippet(String text){String t=text.replace('\n',' ').trim();return t.length()>30?t.substring(0,30)+"…":t.isEmpty()?"공유한 자료":t;}
    private static String ago(long at){
        long m=(System.currentTimeMillis()-at)/60000;
        if(m<1)return "방금";if(m<60)return m+"분 전";long h=m/60;if(h<24)return h+"시간 전";long d=h/24;return d==1?"어제":d+"일 전";
    }

    private void analyze(SharedSource source,String query) {
        try {SourceAnalysis.start(this,source,query);render();} catch(Exception e){error(e);}
    }
    private void importImage(Uri uri){
        if(!"content".equals(uri.getScheme()))throw new IllegalArgumentException("앱에서 공유한 이미지나 파일 선택기를 이용해 주세요.");
        String mime=getContentResolver().getType(uri);
        if(mime==null||!mime.startsWith("image/"))throw new IllegalArgumentException("이미지 파일 한 장만 지원해요.");
        final String id=sourceId;final android.content.Context app=getApplicationContext();
        SourceRepository repo=new SourceRepository(app);SharedSource s=repo.find(id);s.status="원본 저장 중";s.error="";repo.save(s);
        IMPORTING.add(id);
        IO.execute(()->{
            File dir=new File(app.getFilesDir(),"shared");File temporary=new File(dir,id+".part");File target=new File(dir,id+"-"+System.nanoTime()+".img");
            try{
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("저장 폴더를 만들지 못했어요.");
                try(InputStream in=app.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temporary)){
                    if(in==null)throw new IOException("이미지를 읽지 못했어요.");byte[] buffer=new byte[8192];long size=0;int read;
                    while((read=in.read(buffer))!=-1){size+=read;if(size>MAX_IMAGE)throw new IOException("16MB 이하의 이미지로 다시 선택해 주세요.");out.write(buffer,0,read);}
                }
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(temporary.getPath(),bounds);
                if(bounds.outWidth<1||bounds.outHeight<1)throw new IOException("지원하는 이미지 파일이 아니에요. PNG 또는 JPG로 다시 공유해 주세요.");
                if(!temporary.renameTo(target))throw new IOException("이미지를 저장하지 못했어요.");
                SharedSource latest=repo.find(id);String previous=latest.imageFile;latest.imageFile=target.getName();latest.error="";latest.analysis=null;
                latest.status=latest.placeId.isEmpty()?"확인 필요":"직접 확인 완료";repo.save(latest);
                if(!previous.isEmpty())new File(dir,previous).delete();
                // 캡처를 고르면 바로 폰에서 글자를 읽는다 (서버가 켜져 있으면 네이버 후보까지, 꺼져 있으면 OCR 추정만)
                if(latest.placeId.isEmpty())SourceAnalysis.start(app,latest,"");
            }catch(Exception e){
                temporary.delete();target.delete();
                try{SharedSource latest=repo.find(id);latest.status="저장 실패";latest.error=e.getMessage()==null?"이미지를 읽지 못했어요. 다시 선택해 주세요.":e.getMessage();repo.save(latest);}catch(Exception ignored){/* UI also shows read failures without dropping raw text. */}
            }finally{IMPORTING.remove(id);}
        });
    }
}
