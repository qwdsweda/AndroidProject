package com.example.androidproject.data;

import android.net.Uri;
import com.example.androidproject.BuildConfig;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Call only the team's proxy; NAVER Search secrets never enter the app. */
public final class PlaceSearchClient {
    public PlaceSearchResult findLocation(Place place) throws Exception {
        String name = place.displayName().trim();
        if (name.isEmpty() || name.length() > 100 || place.address.trim().isEmpty()) return null;
        String query = (place.region.trim() + " " + name).trim();
        if (query.length() > 100) query = name;
        List<PlaceSearchResult> results = search(query);
        if (results.isEmpty() && !query.equals(name)) results = search(name);
        return PlaceSearchResult.uniqueLocation(place, results);
    }

    public List<PlaceSearchResult> search(String query) throws Exception {
        String base=BuildConfig.PLACE_SEARCH_BASE_URL;
        if(base.isEmpty()) throw new IOException("장소 검색 연결이 아직 준비되지 않았어요.");
        Uri endpoint=Uri.parse(base);
        boolean local=BuildConfig.DEBUG && "http".equals(endpoint.getScheme())
                && ("10.0.2.2".equals(endpoint.getHost()) || "127.0.0.1".equals(endpoint.getHost()) || "localhost".equals(endpoint.getHost()));
        if(!"https".equals(endpoint.getScheme()) && !local) throw new IOException("장소 검색 연결 설정을 확인해 주세요.");
        String url=base.replaceAll("/+$", "")+"/v1/places/search?query="+Uri.encode(query);
        HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
        if (BuildConfig.TEAM_MODE && !BuildConfig.MOA_TEAM_KEY.isEmpty())
            connection.setRequestProperty("X-Moa-Team-Key",BuildConfig.MOA_TEAM_KEY);
        connection.setConnectTimeout(5000); connection.setReadTimeout(BuildConfig.TEAM_MODE ? 60000 : 12000);
        connection.setInstanceFollowRedirects(false); connection.setRequestProperty("Accept","application/json");
        try {
            int code=connection.getResponseCode();
            if(code!=200) {
                if(code==429) throw new IOException("검색 요청이 많아요. 잠시 후 다시 시도해 주세요.");
                if(code==503) throw new IOException("장소 검색 서비스가 아직 준비되지 않았어요.");
                throw new IOException("점포 정보를 가져오지 못했어요. 잠시 후 다시 시도해 주세요.");
            }
            try(InputStream input=connection.getInputStream(); ByteArrayOutputStream output=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[4096]; int n;
                while((n=input.read(buffer))!=-1) {
                    if(Thread.currentThread().isInterrupted()) throw new IOException("검색 취소");
                    output.write(buffer,0,n);
                    if(output.size()>256*1024) throw new IOException("검색 응답이 너무 커요.");
                }
                JSONArray items=new JSONObject(output.toString("UTF-8")).getJSONArray("items");
                List<PlaceSearchResult> results=new ArrayList<>();
                for(int i=0;i<Math.min(items.length(),5);i++) results.add(new PlaceSearchResult(items.getJSONObject(i)));
                return results;
            }
        } finally { connection.disconnect(); }
    }
}
