package com.example.androidproject.ui.place;

import android.content.Intent;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.BuildConfig;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.RoomApi;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.TeamCalls;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.room.RoomActivity;
import com.example.androidproject.ui.room.SharedRoomActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 장소 상세의 '약속방 후보로 넣기': 확정되지 않은 약속방을 고르면 그 방의 후보로 추가한다.
 * 서버 모드(TEAM_MODE)면 서버 방 목록, 아니면 기기 안의 방(RoomStore)을 쓴다.
 */
public final class AddToRoomDialog {
    private final AppCompatActivity activity;
    private final View anchor;
    private final TeamCalls edits = new TeamCalls();
    private RoomApi api;
    private boolean loading;
    private final com.example.androidproject.common.MoaLoading loader = new com.example.androidproject.common.MoaLoading();

    public AddToRoomDialog(AppCompatActivity activity, View anchor) { this.activity = activity; this.anchor = anchor; }

    public void show(Place place) {
        if (BuildConfig.TEAM_MODE) showTeam(place); else showLocal(place);
    }

    public void close() { if (api != null) api.close(); }

    // ---------- 기기 안의 방 ----------
    private void showLocal(Place place) {
        RoomStore store = RoomStore.get();
        List<RoomStore.Room> rooms = new ArrayList<>();
        for (RoomStore.Room r : store.rooms()) if (!"확정".equals(r.status)) rooms.add(r);
        if (rooms.isEmpty()) { noRooms(); return; }
        String[] labels = new String[rooms.size()];
        for (int i = 0; i < rooms.size(); i++) {
            RoomStore.Room r = rooms.get(i);
            labels[i] = r.name + "  ·  " + r.date + (store.findSame(r, place) != null ? "  (이미 후보)" : "");
        }
        new MaterialAlertDialogBuilder(activity).setTitle("어느 약속방에 넣을까요?")
                .setItems(labels, (d, which) -> {
                    RoomStore.Room room = rooms.get(which);
                    RoomStore.Candidate added = store.addFromPlace(room, place);
                    Runnable open = () -> activity.startActivity(new Intent(activity, RoomActivity.class)
                            .putExtra(RoomActivity.EXTRA_ROOM, room.id).putExtra(RoomActivity.EXTRA_TAB, 0));
                    done(added == null ? "이미 '" + room.name + "'의 후보예요" : "'" + room.name + "' 후보에 넣었어요", open);
                })
                .setNegativeButton("취소", null).show();
    }

    // ---------- 서버 방 ----------
    private void showTeam(Place place) {
        if (loading) return;
        loading = true;
        if (api == null) api = new RoomApi(activity);
        loader.show(activity, "약속방을 불러오는 중이에요");
        api.connect(new UserPrefs(activity).getNickname(), TeamCalls.callback(me ->
                api.request("GET", "/v1/rooms", null, null, TeamCalls.callback(result -> {
                    loading = false;
                    loader.hide();
                    JSONArray items = result.optJSONArray("items");
                    List<JSONObject> rooms = new ArrayList<>();
                    if (items != null) for (int i = 0; i < items.length(); i++) {
                        JSONObject r = items.optJSONObject(i);
                        if (r != null && !"확정".equals(r.optString("status"))) rooms.add(r);
                    }
                    if (rooms.isEmpty()) { noRooms(); return; }
                    String[] labels = new String[rooms.size()];
                    for (int i = 0; i < rooms.size(); i++) {
                        JSONObject r = rooms.get(i);
                        labels[i] = r.optString("name") + "  ·  " + RoomStore.formatAppointment(r.optLong("appointmentAtMillis"));
                    }
                    new MaterialAlertDialogBuilder(activity).setTitle("어느 약속방에 넣을까요?")
                            .setItems(labels, (d, which) -> addToTeamRoom(rooms.get(which), place))
                            .setNegativeButton("취소", null).show();
                }, this::failed)), this::failed));
    }

    private void addToTeamRoom(JSONObject room, Place place) {
        String id = room.optString("id"), name = room.optString("name");
        try {
            edits.write(api, "POST", "/v1/rooms/" + id + "/candidates", RoomApi.candidateBody(place),
                    snapshot -> done("'" + name + "' 후보에 넣었어요", () -> activity.startActivity(
                            new Intent(activity, SharedRoomActivity.class).putExtra("room_id", id))),
                    this::failed);
        } catch (Exception e) {
            Snackbar.make(anchor, "이 장소의 정보를 읽지 못했어요.", Snackbar.LENGTH_LONG).show();
        }
    }

    // ---------- 공통 ----------
    private void done(String message, Runnable open) {
        Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).setAction("방 보기", v -> open.run()).show();
    }

    private void failed(Exception e) {
        loading = false;
        loader.hide();
        Snackbar.make(anchor, TeamCalls.message(e), Snackbar.LENGTH_LONG).show();
    }

    private void noRooms() {
        new MaterialAlertDialogBuilder(activity).setTitle("후보를 넣을 약속방이 없어요")
                .setMessage("홈에서 약속을 만들거나 초대 코드로 참여한 뒤 다시 넣어 주세요.")
                .setPositiveButton("확인", null).show();
    }
}
