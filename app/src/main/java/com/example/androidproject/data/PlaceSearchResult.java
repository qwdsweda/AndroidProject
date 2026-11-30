package com.example.androidproject.data;

import org.json.JSONException;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PlaceSearchResult {
    public final String name, address, lotAddress, category;
    public final double latitude, longitude;
    public PlaceSearchResult(JSONObject item) throws JSONException {
        name=item.getString("name"); address=item.getString("address"); category=item.getString("category");
        lotAddress=item.optString("lotAddress");
        latitude=item.getDouble("latitude"); longitude=item.getDouble("longitude");
        if(name.trim().isEmpty() || address.trim().isEmpty() || !(!Double.isNaN(latitude) && !Double.isInfinite(latitude))
                || !(!Double.isNaN(longitude) && !Double.isInfinite(longitude)) || Math.abs(latitude)>90 || Math.abs(longitude)>180)
            throw new JSONException("Invalid place result");
    }
    public JSONObject toJson() throws JSONException {
        return new JSONObject().put("name",name).put("address",address).put("lotAddress",lotAddress).put("category",category)
                .put("latitude",latitude).put("longitude",longitude);
    }
    public Place toPlace() { return toPlace("네이버 지도", ""); }

    public Place toPlace(String source, String sourceId) {
        // Search API has no provider place ID. Keep branches separate by full name + address.
        String identity=name.trim().replaceAll("\\s+"," ")+"\n"+address.trim().replaceAll("\\s+"," ");
        String id="naver-local-"+UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
        String[] parts=address.split("\\s+");
        String region=parts.length>1?parts[0]+" "+parts[1]:parts[0];
        return new Place(id,name,"",region,address,archiveCategory(category),true,false,source,"",
                System.currentTimeMillis(),sourceId,latitude,longitude,category);
    }
    public static String archiveCategory(String raw) {
        if(raw.contains("카페") || raw.contains("커피") || raw.contains("디저트")) return "카페";
        if(raw.contains("음식점") || raw.contains("한식") || raw.contains("일식") || raw.contains("중식") || raw.contains("양식")) return "음식점";
        if(raw.contains("미술관") || raw.contains("박물관") || raw.contains("전시") || raw.contains("공연")) return "문화·전시";
        if(raw.contains("쇼핑") || raw.contains("판매") || raw.contains("백화점")) return "쇼핑";
        if(raw.contains("관광") || raw.contains("공원") || raw.contains("등산")) return "야외·관광";
        return "기타";
    }
    // Include the locality, street (or lot) and complete building number. Floor and unit are display details.
    private static final Pattern BUILDING = Pattern.compile(
            "^((?:[^\\s,()]+\\s+)+?[^\\s,()]+(?:로|길|동|리|가)\\s+(?:산\\s*)?[0-9]+(?:-[0-9]+)?)(?=\\s|[,()]|$)");

    private static String building(String address) {
        String value = address.trim().replaceAll("\\s+", " ").replaceFirst("^대한민국 ", "");
        Matcher m = BUILDING.matcher(value);
        if (!m.find()) return "";
        String key = m.group(1);
        int space = key.indexOf(' ');
        return ShareTextParser.normalizeProvince(key.substring(0, space)) + key.substring(space);
    }

    private static boolean sameBuilding(String target, String provider) {
        String address = building(provider);
        if (target.equals(address)) return true;
        // Captions often omit the province but retain the municipality and full street number.
        int space = address.indexOf(' ');
        return space > 0 && ShareTextParser.isProvince(address.substring(0, space))
                && address.substring(space + 1).equals(target);
    }

    boolean atAddress(String observed) {
        String target = building(observed);
        return !target.isEmpty() && (sameBuilding(target, address) || sameBuilding(target, lotAddress));
    }

    public static PlaceSearchResult uniqueLocation(Place place, List<PlaceSearchResult> results) {
        String target = building(place.address);
        if (target.isEmpty()) return null;
        String province = place.region.trim().split(" ", 2)[0];
        if (ShareTextParser.isProvince(province) && !ShareTextParser.isProvince(target.split(" ", 2)[0]))
            target = ShareTextParser.normalizeProvince(province) + " " + target;
        String name = place.displayName().replaceAll("\\s+", "");
        PlaceSearchResult match = null;
        for (PlaceSearchResult result : results) {
            if (!name.equalsIgnoreCase(result.name.replaceAll("\\s+", ""))) continue;
            if (!sameBuilding(target, result.address) && !sameBuilding(target, result.lotAddress)) continue;
            if (match != null) return null;
            match = result;
        }
        return match;
    }

    public double distanceTo(double lat, double lng) {
        double dLat=Math.toRadians(latitude-lat), dLng=Math.toRadians(longitude-lng);
        double a=Math.sin(dLat/2)*Math.sin(dLat/2)+Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(latitude))*Math.sin(dLng/2)*Math.sin(dLng/2);
        return 6371000*2*Math.atan2(Math.sqrt(a),Math.sqrt(Math.max(0,1-a)));
    }
}
