package com.example.androidproject;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.PlaceSearchResult;
import com.example.androidproject.data.SharedSource;
import com.example.androidproject.data.SourceRepository;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.share.ShareReceiveActivity;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class InstagramPlaceSaveTest {
    private static final String NAME = "옥돈 홍대점";
    private static final String ADDRESS = "서울 마포구 양화로 99 1층 102호";

    @Test public void autoMatchRequiresOneShopAtTheSameBuilding() throws Exception {
        PlaceSearchResult right = new PlaceSearchResult(new JSONObject().put("name", NAME)
                .put("address", "서울특별시 마포구 양화로 99")
                .put("lotAddress", "서울특별시 마포구 서교동 374-10")
                .put("category", "음식점").put("latitude", 37.5530974).put("longitude", 126.9183495));
        PlaceSearchResult other = new PlaceSearchResult(right.toJson().put("address", "서울 마포구 양화로 99-1")
                .put("lotAddress", "서울특별시 마포구 서교동 374-11"));
        Place caption = caption(ADDRESS);
        assertSame(right, PlaceSearchResult.uniqueLocation(caption, Arrays.asList(other, right)));
        assertSame(right, PlaceSearchResult.uniqueLocation(caption("마포구 서교동 374-10"), Collections.singletonList(right)));
        assertNull(PlaceSearchResult.uniqueLocation(caption, Collections.singletonList(other)));
        assertNull(PlaceSearchResult.uniqueLocation(caption, Arrays.asList(right, right)));
        PlaceSearchResult otherName = new PlaceSearchResult(right.toJson().put("name", "옥돈 합정점"));
        assertNull(PlaceSearchResult.uniqueLocation(caption, Collections.singletonList(otherName)));
    }

    private static Place caption(String address) {
        return new Place("caption", NAME, "", "서울 마포구", address, "음식점", true, false, "인스타 게시물", "");
    }

    /** Opt-in against an isolated install and the configured Naver search endpoint. */
    @Test public void instagramCaptionStoresCoordinatesBeforeOpeningArchive() throws Exception {
        Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        Context ctx = inst.getTargetContext();
        Assume.assumeTrue(ctx.getPackageName().endsWith(".frontnextverify")
                && "true".equals(InstrumentationRegistry.getArguments().getString("liveShare")));
        PlaceRepository places = new PlaceRepository(ctx);
        assertNull("Use an empty verification install", places.findSame(NAME, "", ADDRESS, ""));
        SourceRepository sources = new SourceRepository(ctx);
        SharedSource source = sources.create("https://www.instagram.com/p/Dc2pL8VCRXU/");
        source.analysis = new JSONObject().put("state", "needs_input").put("items", new JSONArray())
                .put("previewText", "📍 옥돈 홍대점 l Okdon Hongdae l\n" + ADDRESS);
        sources.save(source);
        // Block the destination so archive-side recovery cannot make this test pass.
        Instrumentation.ActivityMonitor archive = inst.addMonitor(ArchiveActivity.class.getName(),
                new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true);
        Activity share = null;
        try {
            share = inst.startActivitySync(new Intent(ctx, ShareReceiveActivity.class)
                    .putExtra("source_id", source.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity screen = share;
            inst.runOnMainSync(() -> screen.findViewById(R.id.source_confirm).performClick());
            long deadline = SystemClock.elapsedRealtime() + 90000;
            while (archive.getHits() == 0 && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100);
            assertEquals("The new card must be ready before entering the archive", 1, archive.getHits());
            String id = sources.find(source.id).placeId;
            Place saved = new PlaceRepository(ctx).find(id);
            assertNotNull(saved);
            assertEquals(source.id, saved.sourceId);
            assertEquals(NAME, saved.name);
            assertEquals(ADDRESS, saved.address);
            assertTrue(saved.wantToGo);
            assertTrue(saved.hasCoordinates());
            assertEquals(37.5530974, saved.latitude, 0.0005);
            assertEquals(126.9183495, saved.longitude, 0.0005);
        } finally {
            inst.removeMonitor(archive);
            if (share != null) inst.runOnMainSync(share::finish);
            for (Place p : places.getMyPlaces()) if (source.id.equals(p.sourceId)) places.delete(p.id);
            sources.delete(source.id);
        }
    }
}
