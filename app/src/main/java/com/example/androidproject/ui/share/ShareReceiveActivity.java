package com.example.androidproject.ui.share;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;
import com.example.androidproject.R;
import com.example.androidproject.common.FormActivity;
import com.example.androidproject.data.*;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.place.PlaceEditActivity;
import java.io.*;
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
        super.onCreate(state);screen("공유 자료 확인");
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
    private void render(){
        content.removeAllViews();
        if(sourceId==null){
            text("다른 앱의 공유 메뉴에서 ‘장소 모으기’를 선택하거나, 링크·글을 붙여 넣어 주세요.");
            input=field("공유 링크 또는 글","",R.id.source_text);input.setSingleLine(false);input.setMinLines(3);
            button("원본 저장",R.id.source_submit,v->{try{if(input.getText().toString().trim().isEmpty()){input.setError("링크나 글을 입력해 주세요.");return;}
                if(input.length()>100000){input.setError("100,000자 이내로 입력해 주세요.");return;}ensureSource();render();}catch(Exception e){error(e);}});
            button("캡처 한 장 선택",R.id.source_image,v->pick.launch(new String[]{"image/*"}));return;
        }
        try{
            SourceRepository repo=new SourceRepository(this);SharedSource s=repo.find(sourceId);
            if(s==null){text("저장한 자료를 찾지 못했어요.");return;}
            if(s.status.equals("원본 저장 중")&&!IMPORTING.contains(s.id)){
                s.status="저장 실패";s.error="이미지 저장이 중단됐어요. 캡처를 다시 선택해 주세요.";repo.save(s);
            }
            if(s.status.equals("분석 중") && !SourceAnalysis.busy(s.id)){
                s.status="확인 필요";s.error="분석이 중단됐어요. 다시 시도해 주세요.";repo.save(s);
            }
            rendered=stamp(s);
            text("상태 · "+s.status).setId(R.id.source_status);
            // 서버 없이 쓸 때: 네이버지도·카카오맵 공유 글에서 상호·주소를 바로 읽어 확인 화면에 채운다 (ShareTextParser)
            // 캡처는 서버 없이도 폰에서 OCR로 읽고(state=local), 그 글자로 추정한다
            ShareTextParser.Guess guess=ShareTextParser.parseSource(s.text,s.analysis);
            boolean quick=s.placeId.isEmpty()&&guess.found();
            if(quick){
                boolean fromOcr=s.analysis!=null&&!ShareTextParser.parse(s.text).found();
                title(guess.name.isEmpty()?"주소를 찾았어요":guess.name);
                if(!guess.address.isEmpty())text(guess.address);
                text(fromOcr?"캡처에서 읽은 글자로 찾은 장소예요. 맞는지 확인만 하면 보관돼요."
                        :"공유한 글에서 찾은 장소예요. 맞는지 확인만 하면 보관돼요.");
            }
            if(s.placeId.isEmpty()) text("장소 찾기를 누르면 공유 글과 캡처에서 읽은 글자로 네이버 장소를 검색해요. 이미지는 기기에 보관해요.");
            if(!s.text.isEmpty()){TextView raw=text(s.text);raw.setTextIsSelectable(true);}
            if(!s.error.isEmpty())text(s.error);
            if(!s.placeId.isEmpty() && s.analysis!=null && (!s.analysis.optString("previewText").isEmpty() || !s.analysis.optString("ocrText").isEmpty()))
                evidenceButton(s.analysis);
            if(!s.imageFile.isEmpty()){
                File image=new File(getFilesDir(),"shared/"+s.imageFile);
                if(image.isFile()){
                    BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(image.getPath(),bounds);
                    BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;
                    while(Math.max(bounds.outWidth,bounds.outHeight)/options.inSampleSize>1024)options.inSampleSize*=2;
                    Bitmap bitmap=BitmapFactory.decodeFile(image.getPath(),options);
                    if(bitmap!=null){ImageView preview=new ImageView(this);preview.setAdjustViewBounds(true);preview.setImageBitmap(bitmap);
                        preview.setContentDescription("보관한 공유 이미지");content.addView(preview,new LinearLayout.LayoutParams(-1,-2));}
                    button("원본 이미지 열기",R.id.source_open,v->{
                        try{Uri uri=FileProvider.getUriForFile(this,getPackageName()+".shared-files",image);
                            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}
                        catch(Exception e){error(new Exception("이미지를 열 수 있는 앱이 없어요."));}
                    });
                }else text("원본 이미지 파일이 없어요. 캡처를 다시 선택해 주세요.");
            }
            if(!s.url.isEmpty())button("원본 링크 열기",android.view.View.generateViewId(),v->openUrl(s.url));
            if(!s.status.equals("원본 저장 중") && !s.status.equals("분석 중")){
                if(s.placeId.isEmpty()) recognition(s);
                android.widget.Button confirm=button(quick?"확인하고 보관하기":"장소 직접 확인·연결",R.id.source_confirm,v->startActivity(new Intent(this,PlaceEditActivity.class).putExtra("source_id",sourceId).putExtra("place_id",s.placeId)));
                if(quick)primary((com.google.android.material.button.MaterialButton)confirm);
                button(s.imageFile.isEmpty()?"캡처 다시 선택":"캡처 바꾸기",R.id.source_image,v->pick.launch(new String[]{"image/*"}));
            }
            button("개인 보관함 보기",android.view.View.generateViewId(),v->{startActivity(new Intent(this,ArchiveActivity.class));finish();});
        }catch(Exception e){text("자료를 표시하지 못했어요. 원본은 삭제하지 않았어요.");error(e);}
    }
    private void recognition(SharedSource source) {
        org.json.JSONObject result=source.analysis;
        if(result!=null) {
            String state=result.optString("state");
            if(state.equals("choose_mention")) text("여러 가게가 있어요. 저장할 가게를 골라 주세요.");
            else if(state.equals("matched")) text("상호와 주소가 일치해요. 아래 장소를 눌러 저장해 주세요.");
            else if(state.equals("review")) text("네이버 검색 결과예요. 지점명과 주소를 확인해 주세요.");
            else if(state.equals("local")) text(ShareTextParser.parseSource(source.text,result).found()
                    ?"서버 없이 캡처 글자만 읽었어요. 위 장소가 맞으면 ‘확인하고 보관하기’를 눌러 주세요."
                    :"캡처 글자는 읽었지만 상호·주소를 찾지 못했어요. ‘식별에 사용한 글 보기’로 확인하고 직접 입력해 주세요.");
            else if(result.optBoolean("mapLinkOnly"))
                text("지도 링크에서 가게 이름을 읽지 못했어요. 원본 링크를 열어 네이버지도에서 ‘공유 → 모아밥’을 누르면 상호와 주소가 함께 전달돼요.");
            else text("가게를 특정하지 못했어요. 상호나 주소를 입력하거나 캡처를 추가해 주세요.");
            org.json.JSONArray mentions=result.optJSONArray("mentions"), items=result.optJSONArray("items");
            if(!result.optString("previewText").isEmpty() || !result.optString("ocrText").isEmpty())
                evidenceButton(result);
            if(!result.optString("previewImage").isEmpty())
                button("공개 미리보기 사진에서 글자 읽기",android.view.View.generateViewId(),v->{
                    try{SourceAnalysis.start(this,source,"","","",true);render();}catch(Exception e){error(e);}
                });
            if(state.equals("choose_mention") && mentions!=null) for(int i=0;i<mentions.length();i++) {
                org.json.JSONObject item=mentions.optJSONObject(i);
                button(item.optString("name")+"\n"+item.optString("address"), android.view.View.generateViewId(),
                        v->{try{
                            SourceAnalysis.start(this,source,item.optString("name"),item.optString("address"),
                                    item.optString("region"),false);
                            render();
                        }catch(Exception e){error(e);}});
            }
            if(items!=null) for(int i=0;i<items.length();i++) {
                org.json.JSONObject item=items.optJSONObject(i);
                button(item.optString("name")+"\n"+item.optString("address"),android.view.View.generateViewId(),v->{
                    try {
                        Place place=new PlaceRepository(this).saveSearchResult(new PlaceSearchResult(item).toPlace());
                        source.placeId=place.id;source.status="식별 완료";source.error="";
                        new SourceRepository(this).save(source);render();
                    } catch(Exception e){error(e);}
                });
            }
        }
        if(source.text.trim().equals(source.url) && !source.url.isEmpty()){
            SourceRepository sources = new SourceRepository(this);
            String id = sources.previousMapPlace(source);
            Place saved = id.isEmpty() ? null : new PlaceRepository(this).find(id);
            if(saved != null) button("이 링크로 저장한 장소 연결\n"+saved.name+"\n"+saved.address,
                    android.view.View.generateViewId(),v->{
                        try{source.placeId=saved.id;source.status="식별 완료";sources.save(source);render();}
                        catch(Exception e){error(e);}
                    });
        }
        button(result==null?"공유 자료에서 장소 찾기":"원본으로 다시 찾기",android.view.View.generateViewId(),v->analyze(source,""));
        EditText query=field("상호 또는 주소로 다시 찾기","",android.view.View.generateViewId());
        button("네이버 검색",android.view.View.generateViewId(),v->{
            String q=query.getText().toString().trim();
            if(q.isEmpty()||q.length()>100){query.setError("상호나 주소를 100자 이내로 입력해 주세요.");return;}
            analyze(source,q);
        });
    }
    private void evidenceButton(org.json.JSONObject result) {
        button("식별에 사용한 글 보기",android.view.View.generateViewId(),v->new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("원본에서 읽은 글").setMessage(result.optString("previewText")+"\n"+result.optString("ocrText")).setPositiveButton("닫기",null).show());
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
