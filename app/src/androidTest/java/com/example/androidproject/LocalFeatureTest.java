package com.example.androidproject;

import android.content.Context;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.data.*;
import java.util.UUID;

/** Real-device persistence and identity checks; no mocked Android preferences or JSON. */
@SuppressWarnings("deprecation")
public class LocalFeatureTest {
    private Context context;
    @Before public void setUp() throws Exception {
        context=InstrumentationRegistry.getInstrumentation().getTargetContext();PlaceRepository.setEmptyForTest(false);
    }
    @Test public void readsSingleAddressFromSavedCaptionWithoutSearchResults() throws Exception {
        String link = "https://www.instagram.com/p/Dc2pL8VCRXU/";
        String footer = "📍 옥돈 홍대점 l Okdon hongdae l \n서울 마포구 양화로 99 1층 102호";
        org.json.JSONObject saved = new org.json.JSONObject()
                .put("state", "needs_input").put("items", new org.json.JSONArray())
                .put("previewText", "예약 안내\n" + footer + "\n다른 미리보기 설명\n" + footer);
        ShareTextParser.Guess guess = ShareTextParser.parseSource(link, saved);
        assertEquals("옥돈 홍대점", guess.name);
        assertEquals("서울 마포구 양화로 99 1층 102호", guess.address);
        assertEquals("서울 마포구", guess.region);

        saved.put("previewText", footer + "\n📍 다른 지점\n서울 마포구 양화로 98");
        assertFalse(ShareTextParser.parseSource(link, saved).found());
        saved.put("previewText", "공유 이벤트\n선착순으로 10명에게 드려요");
        assertFalse(ShareTextParser.parseSource(link, saved).found());
    }

    @Test public void testPlacePersistsAndKeepsBothStatuses() {
        String id="verify-"+UUID.randomUUID();PlaceRepository repo=new PlaceRepository(context);
        try{
            repo.save(new Place(id,"Persistence test","A","Seoul","address A","카페",true,true,"test","private",123L,""));
            Place p=new PlaceRepository(context).find(id);
            assertNotNull(p);assertTrue(p.visited);assertTrue(p.wantToGo);assertEquals("private",p.sourceNote);
            repo.save(new Place(id,p.name,p.branch,p.region,p.address,p.category,false,true,p.source,p.sourceNote,p.savedAt,""));
            assertFalse(new PlaceRepository(context).find(id).wantToGo);
            assertTrue(new PlaceRepository(context).find(id).visited);
        }finally{repo.delete(id);}
    }
    @Test public void testRawInputSurvivesAndBranchesStaySeparate() {
        String id="verify-"+UUID.randomUUID();PlaceRepository places=new PlaceRepository(context);SourceRepository raw=new SourceRepository(context);
        SharedSource source=raw.create("verification https://www.instagram.com/p/example/");
        try{
            places.save(new Place(id,"Identity test","A","Seoul","A street","카페",true,false,"test","",1L,source.id));
            assertNotNull(places.findSame("Identity test","A","A street",""));
            assertNull(places.findSame("Identity test","B","B street",""));
            source.placeId=id;source.status="직접 확인 완료";raw.save(source);
            assertEquals(1,new SourceRepository(context).forPlace(id).size());
            raw.detachPlace(id);places.delete(id);
            SharedSource preserved=new SourceRepository(context).find(source.id);
            assertNotNull(preserved);assertEquals("",preserved.placeId);assertEquals("확인 필요",preserved.status);
            assertEquals("https://www.instagram.com/p/example/",preserved.url);
            assertFalse(SourceRepository.isWebUrl("javascript:alert(1)"));
            assertFalse(SourceRepository.isWebUrl("file:///sdcard/private"));
        }finally{places.delete(id);}
    }
    @Test public void testVisitSettingPersistsWithoutChangingPlaces(){
        UserPrefs prefs=new UserPrefs(context);int before=prefs.getVisitMode();int count=new PlaceRepository(context).getMyPlaces().size();
        try{prefs.setVisitMode(2);assertEquals(2,new UserPrefs(context).getVisitMode());
            assertEquals(count,new PlaceRepository(context).getMyPlaces().size());
        }finally{prefs.setVisitMode(before);}
    }
    @Test public void testImageShareIsCopiedIntoPrivateStorage() throws Exception {
        java.io.File directory=new java.io.File(context.getFilesDir(),"shared");directory.mkdirs();
        java.io.File fixture=new java.io.File(directory,"verification-input.png");
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888);
        try(java.io.FileOutputStream out=new java.io.FileOutputStream(fixture)){
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
        }finally{bitmap.recycle();}
        String token="image-test-"+UUID.randomUUID();
        android.net.Uri uri=androidx.core.content.FileProvider.getUriForFile(context,context.getPackageName()+".shared-files",fixture);
        android.content.Intent intent=new android.content.Intent(context,com.example.androidproject.ui.share.ShareReceiveActivity.class)
            .setAction(android.content.Intent.ACTION_SEND).setType("image/png")
            .putExtra(android.content.Intent.EXTRA_TEXT,token).putExtra(android.content.Intent.EXTRA_STREAM,uri)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        android.app.Activity activity=InstrumentationRegistry.getInstrumentation().startActivitySync(intent);
        try{
            SharedSource copied=null;
            for(int i=0;i<60;i++){
                for(SharedSource s:new SourceRepository(context).all())if(s.text.equals(token)&&!s.imageFile.isEmpty())copied=s;
                if(copied!=null)break;
                android.os.SystemClock.sleep(100);
            }
            assertNotNull("Image share did not finish copying",copied);
            // 캡처를 받으면 바로 장소 찾기(OCR)가 시작되므로 '분석 중/실패'도 정상
            assertTrue(copied.status,java.util.Arrays.asList("확인 필요","분석 중","분석 실패").contains(copied.status));
            assertTrue(new java.io.File(directory,copied.imageFile).isFile());
            assertFalse(copied.imageFile.equals(fixture.getName()));
        }finally{
            InstrumentationRegistry.getInstrumentation().runOnMainSync(activity::finish);fixture.delete();
        }
    }
}
