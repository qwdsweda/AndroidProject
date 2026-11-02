package com.example.androidproject.data;

import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class PlaceSearchResult {
    public final String name, address, category;
    public final double latitude, longitude;
    public PlaceSearchResult(JSONObject item) throws JSONException {
        name=item.getString("name"); address=item.getString("address"); category=item.getString("category");
        latitude=item.getDouble("latitude"); longitude=item.getDouble("longitude");
        if(name.trim().isEmpty() || address.trim().isEmpty() || !(!Double.isNaN(latitude) && !Double.isInfinite(latitude))
                || !(!Double.isNaN(longitude) && !Double.isInfinite(longitude)) || Math.abs(latitude)>90 || Math.abs(longitude)>180)
            throw new JSONException("Invalid place result");
    }
    public JSONObject toJson() throws JSONException {
        return new JSONObject().put("name",name).put("address",address).put("category",category)
                .put("latitude",latitude).put("longitude",longitude);
    }
    public Place toPlace() {
        // Search API has no provider place ID. Keep branches separate by full name + address.
        String identity=name.trim().replaceAll("\\s+"," ")+"\n"+address.trim().replaceAll("\\s+"," ");
        String id="naver-local-"+UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
        String[] parts=address.split("\\s+");
        String region=parts.length>1?parts[0]+" "+parts[1]:parts[0];
        return new Place(id,name,"",region,address,archiveCategory(category),true,false,"네이버 지도","",
                System.currentTimeMillis(),"",latitude,longitude,category);
    }
    public static String archiveCategory(String raw) {
        if(raw.contains("카페") || raw.contains("커피") || raw.contains("디저트")) return "카페";
        if(raw.contains("음식점") || raw.contains("한식") || raw.contains("일식") || raw.contains("중식") || raw.contains("양식")) return "음식점";
        if(raw.contains("미술관") || raw.contains("박물관") || raw.contains("전시") || raw.contains("공연")) return "문화·전시";
        if(raw.contains("쇼핑") || raw.contains("판매") || raw.contains("백화점")) return "쇼핑";
        if(raw.contains("관광") || raw.contains("공원") || raw.contains("등산")) return "야외·관광";
        return "기타";
    }
    public double distanceTo(double lat, double lng) {
        double dLat=Math.toRadians(latitude-lat), dLng=Math.toRadians(longitude-lng);
        double a=Math.sin(dLat/2)*Math.sin(dLat/2)+Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(latitude))*Math.sin(dLng/2)*Math.sin(dLng/2);
        return 6371000*2*Math.atan2(Math.sqrt(a),Math.sqrt(Math.max(0,1-a)));
    }
}
