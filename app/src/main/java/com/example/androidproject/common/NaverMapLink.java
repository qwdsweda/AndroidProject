package com.example.androidproject.common;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/** No place ID is supplied by Local Search: open a search, never invent a detail URL. */
public final class NaverMapLink {
    private NaverMapLink() {}
    public static void open(Activity activity, String name, String address, double lat, double lng) {
        // Full street addresses with floor/building suffixes can produce zero search results.
        String[] area = address.trim().split("\\s+");
        String region = area.length > 1 ? area[0] + " " + area[1] : area[0];
        String query = (region + " " + name).trim();
        Uri app = new Uri.Builder().scheme("nmap").authority("search")
                .appendQueryParameter("query", query).appendQueryParameter("lat", Double.toString(lat))
                .appendQueryParameter("lng", Double.toString(lng))
                .appendQueryParameter("appname", activity.getPackageName()).build();
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, app).setPackage("com.nhn.android.nmap"));
        } catch (ActivityNotFoundException e) {
            Uri web = Uri.parse("https://map.naver.com/p/search/" + Uri.encode(query));
            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, web)); }
            catch (ActivityNotFoundException ignored) {
                Toast.makeText(activity,"네이버 지도 또는 웹 브라우저를 설치해 주세요.",Toast.LENGTH_LONG).show();
            }
        }
    }
}
