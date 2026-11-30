package com.example.androidproject.data;
import org.json.JSONException;
import org.json.JSONObject;

/** Raw input remains separate from the manually confirmed place. */
public class SharedSource {
    public String id, text = "", url = "", imageFile = "", status = "확인 필요", error = "", placeId = "";
    public String searchQuery = "";
    public JSONObject analysis;
    public long createdAt = System.currentTimeMillis();
    public boolean isInstagram() {
        String host = android.net.Uri.parse(url).getHost();
        if (host == null) return false;
        host = host.toLowerCase(java.util.Locale.ROOT);
        return host.equals("instagram.com") || host.endsWith(".instagram.com");
    }

    public JSONObject toJson() throws JSONException {
        return new JSONObject().put("id",id).put("text",text).put("url",url).put("imageFile",imageFile)
                .put("status",status).put("error",error).put("placeId",placeId).put("createdAt",createdAt).put("analysis",analysis).put("searchQuery", searchQuery);
    }
    public static SharedSource fromJson(JSONObject o) throws JSONException {
        SharedSource s = new SharedSource(); s.id=o.getString("id"); s.searchQuery=o.optString("searchQuery"); s.analysis=o.optJSONObject("analysis"); s.text=o.optString("text");
        s.url=o.optString("url"); s.imageFile=o.optString("imageFile"); s.status=o.optString("status","확인 필요");
        s.error=o.optString("error"); s.placeId=o.optString("placeId"); s.createdAt=o.optLong("createdAt"); return s;
    }
}
