package com.example.androidproject.data;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidproject.R;
import com.example.androidproject.ui.main.MainActivity;
import com.example.androidproject.ui.room.SharedRoomActivity;
import java.util.ArrayList;
import java.util.concurrent.Callable;

import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.example.androidproject.ui.settings.VisitSettingsActivity;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public final class ArchiveRoomSyncTest {
    private final Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    private final Context context = inst.getTargetContext();

    private JSONObject preview(RoomApi client, String id) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<JSONObject> value = new AtomicReference<>();
        client.readCachedRoom(id, TeamCalls.callback(room -> {
            value.set(room);
            done.countDown();
        }, error -> done.countDown()));
        assertTrue(done.await(3, TimeUnit.SECONDS));
        return value.get();
    }

    private JSONObject awaitVersion(RoomApi client, String id, int version) throws Exception {
        long end = SystemClock.elapsedRealtime() + 18000;
        do {
            JSONObject cached = preview(client, id);
            if (cached != null && cached.getInt("version") >= version) return cached;
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < end);
        throw new AssertionError("The archive did not receive the updated room");
    }

    @Test public void existingSessionRetainsV7LobbyAcrossUpgrade() throws Exception {
        android.content.SharedPreferences store = context.getSharedPreferences("v7-migration-test", 0);
        android.content.ContextWrapper isolated = new android.content.ContextWrapper(context) {
            @Override public android.content.SharedPreferences getSharedPreferences(String name, int mode) {
                return store;
            }
        };
        String user = RoomApi.newRequestId(), server = "https://example.invalid";
        org.json.JSONArray old = new org.json.JSONArray().put(TeamCalls.body("id", RoomApi.newRequestId(),
                "name", "이전에 저장한 약속", "version", 1));
        store.edit().clear().putString("rooms", old.toString()).commit();
        try {
            RoomPreviews upgraded = RoomPreviews.forUser(isolated, server, user);
            assertEquals(old.toString(), upgraded.rooms().toString());
            assertNull(RoomPreviews.forUser(isolated, server, RoomApi.newRequestId()).rooms());
            RoomPreviews restored = RoomPreviews.forUser(isolated, server, user);
            assertEquals(old.toString(), restored.rooms().toString());
            restored.invalidate();
            assertFalse(store.contains("rooms"));
        } finally {
            store.edit().clear().commit();
        }
    }

    // Run server/run_test_api.py --port 18793 --fail-first-nickname with an isolated verification APK.
    @Test public void nicknameFailureKeepsRoomsVisibleAndRetryUpdatesSameUser() throws Exception {
        Assume.assumeTrue(context.getPackageName().endsWith(".frontnextverify")
                && BuildConfig.PLACE_SEARCH_BASE_URL.equals("http://10.0.2.2:18793"));
        UserPrefs prefs = new UserPrefs(context);
        String previous = prefs.getNickname();
        String oldName = "이전" + RoomApi.newRequestId().substring(0, 6);
        String newName = "새이름" + RoomApi.newRequestId().substring(0, 6);
        String roomName = "닉네임 확인 " + RoomApi.newRequestId().substring(0, 6);
        Activity home = null;
        try (RoomApi api = new RoomApi(context)) {
            String uid = api.connectBlocking(oldName).getString("id");
            String before = api.requestBlocking("GET", "/v1/me", null, null).getString("nickname");
            api.requestBlocking("POST", "/v1/rooms", TeamCalls.body("name", roomName,
                    "appointmentAtMillis", System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1)), RoomApi.newRequestId());
            prefs.setNickname(newName);
            home = inst.startActivitySync(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity screen = home;
            awaitScreen("Room and independent nickname warning", () -> {
                RecyclerView list = screen.findViewById(R.id.main_rooms);
                ArrayList<View> matches = new ArrayList<>();
                list.findViewsWithText(matches, roomName, View.FIND_VIEWS_WITH_TEXT);
                return list.isShown() && !matches.isEmpty() && screen.findViewById(R.id.main_nickname_retry).isShown()
                        && !screen.findViewById(R.id.main_rooms_retry).isShown();
            });
            assertEquals(before, api.requestBlocking("GET", "/v1/me", null, null).getString("nickname"));
            inst.runOnMainSync(() -> screen.findViewById(R.id.main_nickname_retry).performClick());
            long end = SystemClock.elapsedRealtime() + 5000;
            JSONObject account;
            do {
                account = api.requestBlocking("GET", "/v1/me", null, null);
                if (newName.equals(account.getString("nickname"))) break;
                SystemClock.sleep(80);
            } while (SystemClock.elapsedRealtime() < end);
            assertEquals(newName, account.getString("nickname"));
            assertEquals(uid, account.getString("id"));
            awaitScreen("Room list after saving the nickname", () -> screen.findViewById(R.id.main_rooms).isShown()
                    && !screen.findViewById(R.id.main_nickname_retry).isShown());
        } finally {
            if (home != null) inst.runOnMainSync(home::finish);
            prefs.setNickname(previous);
        }
    }

    private void awaitScreen(String description, Callable<Boolean> check) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 12000;
        do {
            java.util.concurrent.FutureTask<Boolean> task = new java.util.concurrent.FutureTask<>(check);
            inst.runOnMainSync(task);
            if (task.get()) return;
            SystemClock.sleep(80);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail(description);
    }

    @Test public void joinedPastRoomOpensFromHomeWithoutRejoining() throws Exception {
        Assume.assumeTrue(context.getPackageName().endsWith(".frontnextverify")
                && BuildConfig.PLACE_SEARCH_BASE_URL.equals("http://10.0.2.2:18767"));
        String name = "지난 여행 " + RoomApi.newRequestId().substring(0, 6);
        Instrumentation.ActivityMonitor monitor = inst.addMonitor(SharedRoomActivity.class.getName(), null, false);
        Activity home = null, detail = null;
        try (RoomApi me = new RoomApi(context);
             RoomApi host = new RoomApi(context, BuildConfig.PLACE_SEARCH_BASE_URL, RoomApi.newRequestId())) {
            host.connectBlocking("방장");
            me.connectBlocking("참여자");
            JSONObject room = host.requestBlocking("POST", "/v1/rooms", TeamCalls.body("name", name,
                    "appointmentAtMillis", System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)), RoomApi.newRequestId());
            me.requestBlocking("POST", "/v1/rooms/join", TeamCalls.body("code", room.getString("code")), RoomApi.newRequestId());
            home = inst.startActivitySync(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity screen = home;
            awaitScreen("Past membership downloaded", () -> me.cachedRooms() != null && me.cachedRooms().toString().contains(name));
            RecyclerView list = screen.findViewById(R.id.main_rooms);
            ArrayList<View> matches = new ArrayList<>();
            inst.runOnMainSync(() -> {
                list.findViewsWithText(matches, name, View.FIND_VIEWS_WITH_TEXT);
                assertTrue(matches.isEmpty());
                screen.findViewById(R.id.main_rooms_all).performClick();
            });
            awaitScreen("Past room visible after expanding", () -> {
                matches.clear();
                list.findViewsWithText(matches, name, View.FIND_VIEWS_WITH_TEXT);
                return list.isShown() && !matches.isEmpty();
            });
            inst.runOnMainSync(() -> list.findContainingItemView(matches.get(0)).performClick());
            detail = inst.waitForMonitorWithTimeout(monitor, 5000);
            assertNotNull(detail);
            assertEquals(room.getString("id"), detail.getIntent().getStringExtra("room_id"));
        } finally {
            inst.removeMonitor(monitor);
            if (detail != null) inst.runOnMainSync(detail::finish);
            if (home != null) inst.runOnMainSync(home::finish);
        }
    }

    @Test public void peerUpdatesReachArchiveAndPauseWhenItIsHidden() throws Exception {
        Assume.assumeTrue(BuildConfig.TEAM_MODE && context.getPackageName().endsWith(".frontnextverify")
                && BuildConfig.PLACE_SEARCH_BASE_URL.equals("http://10.0.2.2:18767"));
        UserPrefs prefs = new UserPrefs(context);
        String previousNickname = prefs.getNickname();
        prefs.setNickname("보관함 사용자");
        String namespace = "archive-peer-" + RoomApi.newRequestId();
        Activity archive = null, settings = null, home = null, detail = null;
        try (RoomApi app = new RoomApi(context);
             RoomApi peer = new RoomApi(context, BuildConfig.PLACE_SEARCH_BASE_URL, namespace)) {
            app.connectBlocking("보관함 사용자");
            peer.connectBlocking("다른 참여자");
            String roomName = "보관함 동기화 " + RoomApi.newRequestId().substring(0, 8);
            JSONObject room = peer.requestBlocking("POST", "/v1/rooms",
                    TeamCalls.body("name", roomName, "appointmentAtMillis", System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1)), RoomApi.newRequestId());
            String id = room.getString("id"), path = "/v1/rooms/" + id;
            room = app.requestBlocking("POST", "/v1/rooms/join", TeamCalls.body("code", room.getString("code")), RoomApi.newRequestId());
            archive = inst.startActivitySync(new Intent(context, ArchiveActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            room = peer.requestBlocking("POST", path + "/candidates",
                    TeamCalls.body("name","동네 카페","address","서울 중구","category","카페"), RoomApi.newRequestId());
            String candidate = room.getJSONArray("candidates").getJSONObject(0).getString("id");
            peer.requestBlocking("PUT", path + "/candidates/" + candidate + "/vote",
                    TeamCalls.body("selected",true,"round",0), RoomApi.newRequestId());
            room = peer.requestBlocking("POST", path + "/messages", TeamCalls.body("text","보관함에서 받을 채팅"), RoomApi.newRequestId());
            JSONObject cached = awaitVersion(app, id, room.getInt("version"));
            assertEquals("동네 카페", cached.getJSONArray("candidates").getJSONObject(0).getString("name"));
            assertEquals(1, cached.getJSONArray("candidates").getJSONObject(0).getJSONArray("voters").length());
            assertEquals("보관함에서 받을 채팅", cached.getJSONArray("messages").getJSONObject(0).getString("text"));
            assertNotNull(app.cachedRooms());

            settings = inst.startActivitySync(new Intent(context, VisitSettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            room = peer.requestBlocking("POST", path + "/messages", TeamCalls.body("text","복귀 후 갱신"), RoomApi.newRequestId());
            SystemClock.sleep(6500);
            assertEquals(cached.getInt("version"), preview(app, id).getInt("version"));
            inst.runOnMainSync(settings::finish);
            settings = null;
            awaitVersion(app, id, room.getInt("version"));

            home = inst.startActivitySync(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            room = peer.requestBlocking("POST", path + "/messages", TeamCalls.body("text","목록에서 받은 채팅"), RoomApi.newRequestId());
            awaitVersion(app, id, room.getInt("version"));
            Activity lobby = home;
            Instrumentation.ActivityMonitor monitor = inst.addMonitor(SharedRoomActivity.class.getName(), null, false);
            try {
                inst.runOnMainSync(() -> {
                    RecyclerView list = lobby.findViewById(R.id.main_rooms);
                    ArrayList<View> names = new ArrayList<>();
                    list.findViewsWithText(names, roomName, View.FIND_VIEWS_WITH_TEXT);
                    assertFalse(names.isEmpty());
                    assertTrue(list.findContainingItemView(names.get(0)).performClick());
                });
                detail = inst.waitForMonitorWithTimeout(monitor, 5000);
                assertNotNull(detail);
                Activity opened = detail;
                inst.runOnMainSync(() -> opened.findViewById(R.id.tab_messages).performClick());
                long deadline = SystemClock.elapsedRealtime() + 2000;
                ArrayList<View> hits = new ArrayList<>();
                do {
                    inst.runOnMainSync(() -> opened.findViewById(R.id.room_messages)
                            .findViewsWithText(hits, "목록에서 받은 채팅", View.FIND_VIEWS_WITH_TEXT));
                    if (!hits.isEmpty()) break;
                    SystemClock.sleep(50);
                } while (SystemClock.elapsedRealtime() < deadline);
                assertFalse("Cached chat should be visible on entry", hits.isEmpty());
            } finally {
                inst.removeMonitor(monitor);
            }
        } finally {
            if (detail != null) inst.runOnMainSync(detail::finish);
            if (home != null) inst.runOnMainSync(home::finish);
            if (settings != null) inst.runOnMainSync(settings::finish);
            if (archive != null) inst.runOnMainSync(archive::finish);
            prefs.setNickname(previousNickname);
            context.getSharedPreferences(namespace, 0).edit().clear().apply();
        }
    }
}
