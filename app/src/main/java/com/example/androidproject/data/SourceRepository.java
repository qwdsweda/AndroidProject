package com.example.androidproject.data;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Patterns;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;

public final class SourceRepository {
    private final SharedPreferences prefs;
    private static final Object LOCK = new Object();
    public SourceRepository(Context c) { prefs=c.getApplicationContext().getSharedPreferences("share_front_local",Context.MODE_PRIVATE); }
    public List<SharedSource> all() {
        synchronized (LOCK) {
            List<SharedSource> result=new ArrayList<>();
            try { JSONArray a=new JSONArray(prefs.getString("sources","[]"));
                for(int i=0;i<a.length();i++) result.add(SharedSource.fromJson(a.getJSONObject(i)));
            } catch(JSONException e) { throw new IllegalStateException("공유 자료를 읽지 못했어요.",e); }
            java.util.Collections.sort(result,(a,b)->Long.compare(b.createdAt,a.createdAt)); return result;
        }
    }
    public SharedSource find(String id) { for(SharedSource s:all()) if(s.id.equals(id))return s; return null; }
    /** Only reuse a confirmed native Maps share with the exact same URL on this device. */
    public String previousMapPlace(SharedSource link) {
        if (link.url.isEmpty() || !link.text.trim().equals(link.url)) return "";
        String placeId = "";
        for (SharedSource s : all()) {
            if (!link.url.equals(s.url) || s.placeId.isEmpty() || !"식별 완료".equals(s.status)
                    || !s.text.trim().matches("(?s)^\\[네이버\\s*지도\\].*")) continue;
            if (!placeId.isEmpty() && !placeId.equals(s.placeId)) return "";
            placeId = s.placeId;
        }
        return placeId;
    }
    public SharedSource create(String text) {
        SharedSource s=new SharedSource(); s.id=UUID.randomUUID().toString(); s.text=text==null?"":text;
        Matcher m=Patterns.WEB_URL.matcher(s.text);
        while(m.find()) { String value=m.group(); if(isWebUrl(value)){s.url=value;break;} }
        save(s); return s;
    }
    public static boolean isWebUrl(String value) {
        Uri u=Uri.parse(value); return ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))
                &&u.getHost()!=null&&!u.getHost().isEmpty();
    }
    public void save(SharedSource source) {
        synchronized(LOCK) {
            List<SharedSource> items=all();
            for(int i=items.size()-1;i>=0;i--)if(items.get(i).id.equals(source.id))items.remove(i);
            items.add(source);
            JSONArray a=new JSONArray();
            try { for(SharedSource s:items)a.put(s.toJson()); }
            catch(JSONException e){throw new IllegalStateException("공유 자료를 저장하지 못했어요.",e);}
            if(!prefs.edit().putString("sources",a.toString()).commit())
                throw new IllegalStateException("공유 자료 저장에 실패했어요. 저장 공간을 확인해 주세요.");
        }
    }
    /** 공유 자료 하나를 목록에서 지운다 (캡처 파일은 화면 쪽에서 지운다) */
    public void delete(String id) {
        synchronized(LOCK) {
            List<SharedSource> items=all();
            for(int i=items.size()-1;i>=0;i--)if(items.get(i).id.equals(id))items.remove(i);
            JSONArray a=new JSONArray();
            try { for(SharedSource s:items)a.put(s.toJson()); }
            catch(JSONException e){throw new IllegalStateException("공유 자료를 지우지 못했어요.",e);}
            if(!prefs.edit().putString("sources",a.toString()).commit())
                throw new IllegalStateException("공유 자료를 지우지 못했어요. 저장 공간을 확인해 주세요.");
        }
    }
    public List<SharedSource> forPlace(String id) { List<SharedSource> r=new ArrayList<>(); for(SharedSource s:all())if(s.placeId.equals(id))r.add(s);return r; }
    public void detachPlace(String id) {for(SharedSource s:forPlace(id)){s.placeId="";s.status="확인 필요";save(s);}}
}
