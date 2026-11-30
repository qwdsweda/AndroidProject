package com.example.androidproject.data;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.TextView;
import android.widget.EditText;
import com.example.androidproject.R;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.ui.main.MainActivity;
import com.example.androidproject.ui.room.RoomManageActivity;
import com.example.androidproject.ui.settings.VisitHistoryActivity;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import org.json.*;
import org.junit.*;
import java.io.*;
import java.util.List;
import static org.junit.Assert.*;
import static com.example.androidproject.data.TeamCalls.body;

public class HandoffFlowTest {
    final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    final Context ctx=inst.getTargetContext();
    @Before public void isolated(){
        Assume.assumeTrue(android.os.Build.VERSION.SDK_INT>=29 && ctx.getPackageName().endsWith(".frontnextverify")
                && BuildConfig.PLACE_SEARCH_BASE_URL.equals("http://10.0.2.2:18767"));
    }
    View find(View v,String s){
        if(v instanceof TextView && ((TextView)v).getText().toString().contains(s))return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View hit=find(g.getChildAt(i),s);if(hit!=null)return hit;}}
        return null;
    }
    void tap(String text){
        for(int n=0;n<450;n++){
            boolean[] done={false};
            inst.runOnMainSync(()->{
                List<View> windows=WindowInspector.getGlobalWindowViews();
                for(int k=windows.size()-1;k>=0;k--){
                    View v=find(windows.get(k),text);
                    if(v==null || !v.isEnabled())continue;
                    if(v.isClickable()){
                        // CompoundButton toggles even when no OnClickListener consumes the click.
                        v.performClick();done[0]=true;break;
                    }
                    for(View row=v;row.getParent() instanceof View;row=(View)row.getParent()){
                        if(row.getParent() instanceof android.widget.ListView){
                            android.widget.ListView list=(android.widget.ListView)row.getParent();
                            int pos=list.getPositionForView(row);
                            if(pos>=0)done[0]=list.performItemClick(row,pos,list.getItemIdAtPosition(pos));
                            break;
                        }
                    }
                    if(done[0])break;
                }
            });
            if(done[0])return;
            SystemClock.sleep(100);
        }
        StringBuilder screen=new StringBuilder();
        inst.runOnMainSync(()->{for(View window:WindowInspector.getGlobalWindowViews()) describe(window,screen);});
        fail("버튼을 찾지 못함: "+text+" / "+screen);
    }
    private void describe(View v,StringBuilder labels){
        if(v instanceof TextView){String label=((TextView)v).getText().toString();labels.append("[").append(label.substring(0,Math.min(80,label.length()))).append("]");}
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)describe(((ViewGroup)v).getChildAt(i),labels);
    }
    Activity open(Intent intent){return inst.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
    void finish(Activity a){inst.runOnMainSync(a::finish);inst.waitForIdleSync();}
    JSONObject write(RoomApi api,String method,String path,JSONObject data) throws Exception {
        return api.requestBlocking(method,path,data,RoomApi.newRequestId());
    }

    @Test public void roomCandidateVisitAndCorrection() throws Exception {
        String tag=RoomApi.newRequestId().substring(0,8), name="방문검증"+tag;
        UserPrefs prefs=new UserPrefs(ctx);int mode=prefs.getVisitMode();String oldName=prefs.getNickname();prefs.setNickname("인수검증");prefs.setVisitMode(1);
        try(RoomApi api=new RoomApi(ctx)){
            api.connectBlocking("인수검증");
            JSONObject room=write(api,"POST","/v1/rooms",body("name",name,"appointmentAtMillis",1L));
            String root="/v1/rooms/"+room.getString("id");
            room=write(api,"POST",root+"/candidates",body("name",name,"address","서울 중구 검증로 15","category","카페"));
            String cid=room.getJSONArray("candidates").getJSONObject(0).getString("id");
            Activity manage=open(new Intent(ctx,RoomManageActivity.class).putExtra("room_id",room.getString("id")));
            try {tap("내 보관함에 저장");tap("코스에 후보 추가");tap(name+" · 서울");
                for(int i=0;i<50 && api.requestBlocking("GET",root,null,null).getJSONArray("course").length()==0;i++)SystemClock.sleep(100);
            }finally{finish(manage);}
            room=api.requestBlocking("GET",root,null,null);
            assertEquals(cid,room.getJSONArray("course").getJSONObject(0).getString("candidateId"));
            write(api,"POST",root+"/confirm",body("version",room.getInt("version")));
            Activity home=open(new Intent(ctx,MainActivity.class));
            PlaceRepository repo=new PlaceRepository(ctx);
            try{
                for(int i=0;i<150;i++){
                    Place p=repo.findSame(name,"","서울 중구 검증로 15","");
                    if(p!=null && p.visited)break;
                    if(i==149)fail("방문 반영 시간 초과");SystemClock.sleep(100);
                }
            }finally{finish(home);}
            Activity history=open(new Intent(ctx,VisitHistoryActivity.class).putExtra("name",name).putExtra("address","서울 중구 검증로 15"));
            try{tap("방문 기록 수정·삭제");tap(name+"\n서울");tap("수정 저장");
                for(int i=0;i<100 && repo.findSame(name,"","서울 중구 검증로 15","").visited;i++)SystemClock.sleep(100);
                assertFalse(repo.findSame(name,"","서울 중구 검증로 15","").visited);
            }finally{finish(history);}
        }finally{prefs.setVisitMode(mode);prefs.setNickname(oldName);}
    }

    @Test public void receiptRetriesAndRevisitsPreservePersonalCard() throws Exception {
        String name="재방문"+RoomApi.newRequestId(), address="서울 성동구 검증로 2";
        PlaceRepository repo=new PlaceRepository(ctx);
        JSONObject place=body("id","sample-candidate","name",name,"address",address,"category","카페");
        JSONArray picked=new JSONArray().put(place);
        JSONObject a=body("roomId","a"+name,"revision",1,"places",picked);
        JSONObject b=body("roomId","b"+name,"revision",1,"places",picked);
        repo.applyVisit(a,"user");repo.applyVisit(b,"user");
        Place first=repo.findSame(name,"",address,"");assertTrue(first.visited);assertFalse(first.wantToGo);
        repo.applyVisit(a.put("revision",2).put("places",new JSONArray()),"user");
        assertTrue(repo.find(first.id).visited);
        repo.applyVisit(b.put("revision",2).put("places",new JSONArray()),"user");
        assertFalse(repo.find(first.id).visited);
        repo.delete(first.id);repo.applyVisit(b,"user");assertNull(repo.find(first.id));
    }

    @Test public void datedMentionCanBeEditedBeforeSearch() throws Exception {
        String caption = "📍더베이베이커리 11.27-12.3\n📍123젤라또 11.3~11.16";
        SourceRepository repo = new SourceRepository(ctx);
        SharedSource source = repo.create("https://www.instagram.com/p/DfZVX7jmgyh/");
        source.analysis = body("state", "choose_mention", "previewText", caption, "mentions",
                new JSONArray().put(body("name","123젤라또 11.3~11.16")));
        repo.save(source);
        Activity screen = open(new Intent(ctx, ShareReceiveActivity.class).putExtra("source_id",source.id));
        try {
            inst.runOnMainSync(() -> {
                View root = screen.getWindow().getDecorView();
                assertNotNull(find(root, "123젤라또"));
                assertNull(find(root, "11.3~11.16"));
                View shop = find(root, "더베이베이커리");
                assertNotNull(shop);
                while (!shop.isClickable()) shop = (View) shop.getParent();
                shop.performClick();
            });
            inst.runOnMainSync(() -> {
                EditText field = null;
                for (View window : WindowInspector.getGlobalWindowViews()) {
                    field = window.findViewById(R.id.source_query);
                    if (field != null) break;
                }
                assertNotNull(field);
                assertEquals("더베이베이커리", field.getText().toString());
                field.setText("더 베이 베이커리");
                field.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            });
            assertEquals("더 베이 베이커리", repo.find(source.id).searchQuery);
            assertEquals(caption, repo.find(source.id).analysis.getString("previewText"));
            assertEquals("카페 3.14", ShareTextParser.suggestedName("카페 3.14"));
            assertEquals("무교로 12-3", ShareTextParser.suggestedName("무교로 12-3"));
        } finally { finish(screen); }
    }

    @Test public void publicShareChooseOneAndSave() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveShare")));
        SourceRepository sources=new SourceRepository(ctx);
        SharedSource source=sources.create("https://www.instagram.com/p/Df9Z60pEvQS/");
        Activity a=open(new Intent(ctx,ShareReceiveActivity.class).putExtra("source_id",source.id));
        try{
            tap("공유 자료에서 장소 찾기");tap("꼬치주간\n서울 마포구");tap("검색하기");tap("꼬치주간\n서울특별시");
            SharedSource saved=sources.find(source.id);assertEquals("식별 완료",saved.status);
            Place p=new PlaceRepository(ctx).find(saved.placeId);assertEquals("꼬치주간",p.name);assertTrue(p.hasCoordinates());
        }finally{finish(a);}
    }

    @Test public void koreanScreenshotRecognizesStoreText() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveShare")));
        SourceRepository sources=new SourceRepository(ctx);SharedSource source=sources.create("");
        File directory=new File(ctx.getFilesDir(),"shared");directory.mkdirs();
        File file=new File(directory,source.id+".png");Bitmap b=Bitmap.createBitmap(1000,360,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);canvas.drawColor(Color.WHITE);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTextSize(58);
        canvas.drawText("상호: 꼬치주간",35,110,paint);canvas.drawText("서울 마포구 포은로 70-1",35,230,paint);
        try(OutputStream out=new FileOutputStream(file)){b.compress(Bitmap.CompressFormat.PNG,100,out);} finally{b.recycle();}
        source.imageFile=file.getName();sources.save(source);SourceAnalysis.start(ctx,source,"");
        for(int i=0;i<450 && SourceAnalysis.busy(source.id);i++)SystemClock.sleep(100);
        SharedSource processed=sources.find(source.id);assertNotNull(processed.status+" "+processed.error,processed.analysis);
        assertTrue(processed.analysis.getBoolean("ocrUsed"));
        assertTrue(processed.analysis.getString("ocrText").contains("포은로"));
        assertTrue(processed.analysis.getJSONArray("items").length()>0);
    }

    @Test public void sameNameSecondButtonUsesItsOwnAddress() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveShare")));
        SourceRepository repo = new SourceRepository(ctx);
        SharedSource source = repo.create("");
        source.analysis = body("state","choose_mention","mentions",new JSONArray()
                .put(body("name","마구마구상점","address","서울 중구 무교로 1"))
                .put(body("name","마구마구상점","address","서울 마포구 동교로 266-11")));
        repo.save(source);
        Activity activity = open(new Intent(ctx,ShareReceiveActivity.class).putExtra("source_id",source.id));
        try {
            tap("마구마구상점\n서울 마포구"); tap("검색하기");
            tap("마구마구상점\n서울특별시 마포구");
            SharedSource saved = repo.find(source.id);
            assertEquals("동교로 266-11",saved.analysis.getJSONArray("addressEvidence").getString(0));
            assertEquals("마포구 마구마구상점",saved.analysis.getJSONArray("queries").getString(0));
        } finally { finish(activity); }
    }

    @Test public void instagramRegionReachesSearchAndArchive() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveShare")));
        SourceRepository repo = new SourceRepository(ctx);
        SharedSource source = repo.create("https://www.instagram.com/p/DcukxrhCaI6/");
        Activity activity = open(new Intent(ctx,ShareReceiveActivity.class).putExtra("source_id", source.id));
        try {
            tap("공유 자료에서 장소 찾기"); tap("헤이데이\n"); tap("검색하기"); tap("헤이데이 연남\n서울특별시 마포구");
            SharedSource saved = repo.find(source.id);
            assertEquals("홍대 헤이데이", saved.analysis.getJSONArray("queries").getString(0));
            assertTrue(new PlaceRepository(ctx).find(saved.placeId).address.contains("동교로46길 23"));
        } finally { finish(activity); }
    }

    @Test public void mapShareAndSameShortLinkReachOneArchiveCard() throws Exception {
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("liveShare")));
        String url = "https://naver.me/5JqrDrVz";
        String shared = "[네이버지도]\n마구마구상점\n서울 마포구 동교로 266-11 2층 201호\n" + url;
        SourceRepository sources = new SourceRepository(ctx);
        Activity activity = open(new Intent(Intent.ACTION_SEND).setClass(ctx,ShareReceiveActivity.class)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT,shared));
        String placeId;
        try {
            tap("공유 자료에서 장소 찾기"); tap("마구마구상점\n서울특별시 마포구");
            SharedSource saved = sources.all().get(0);
            assertEquals(url, saved.url); assertEquals("식별 완료", saved.status);
            placeId = saved.placeId;
            Place place = new PlaceRepository(ctx).find(placeId);
            assertTrue(place.hasCoordinates()); assertTrue(place.address.contains("동교로 266-11"));
        } finally { finish(activity); }
        Activity link = open(new Intent(Intent.ACTION_SEND).setClass(ctx,ShareReceiveActivity.class)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT,url));
        try {
            tap("이 링크로 저장한 장소 연결");
            SharedSource saved = sources.all().get(0);
            assertEquals(url, saved.text); assertEquals(placeId, saved.placeId);
        } finally { finish(link); }
    }
}
