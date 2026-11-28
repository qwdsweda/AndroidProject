package com.example.androidproject.ui.main;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.androidproject.data.Place;
import com.example.androidproject.data.PlaceRepository;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 약속 날이 지나면 "다녀왔어요?"를 묻고, 코스 장소를 보관함에 '다녀온 곳'으로 남긴다.
 * 방문 후 보관 설정(UserPrefs.visitMode)을 따른다: 0 매번 묻기, 1 자동 보관, 2 보관하지 않기.
 * 한 방은 한 번만 처리한다 ("나중에"를 누르면 앱을 다시 켤 때 다시 묻는다).
 */
final class VisitPrompt {
    /** 약속 시작 뒤 이만큼 지나면 다녀온 것으로 본다 */
    private static final long AFTER_MILLIS = 3L * 60 * 60 * 1000;
    /** "나중에"는 앱이 켜져 있는 동안만 기억 */
    private static final Set<String> SNOOZED = new HashSet<>();

    private final AppCompatActivity activity;
    private final View anchor;
    private final SharedPreferences done;
    private boolean showing;
    /** 처리하고 나면 홈 배너를 다시 그리도록 알린다 */
    Runnable onChange = () -> {};

    VisitPrompt(AppCompatActivity activity, View anchor) {
        this.activity = activity; this.anchor = anchor;
        done = activity.getSharedPreferences("visit_prompt", Context.MODE_PRIVATE);
    }

    /**
     * 자동 보관(설정 1)이면 바로 처리한다. 매번 묻기(설정 0)는 팝업을 띄우지 않고
     * 홈 배너가 pending()으로 보여 준다 (누르면 ask).
     */
    void check() {
        if (showing || new UserPrefs(activity).getVisitMode() != 1) return;
        RoomStore.Room room = pending();
        if (room == null) return;
        List<RoomStore.Candidate> course = room.courseCandidates();
        saveVisited(room, course); markDone(room);
        notice("'" + room.name + "' 코스 " + course.size() + "곳을 다녀온 곳으로 보관했어요");
    }

    /** 다녀왔는지 물어볼 약속 (없으면 null). '보관하지 않기' 설정이면 항상 null */
    RoomStore.Room pending() {
        if (new UserPrefs(activity).getVisitMode() == 2) return null;
        long now = System.currentTimeMillis();
        for (RoomStore.Room room : RoomStore.get().rooms()) {
            if (!"확정".equals(room.status) || room.appointmentAtMillis <= 0
                    || room.appointmentAtMillis + AFTER_MILLIS > now) continue;
            if (room.courseCandidates().isEmpty() || done.getBoolean(room.code, false) || SNOOZED.contains(room.code)) continue;
            return room;
        }
        return null;
    }

    void ask(RoomStore.Room room) { if (!showing) ask(room, room.courseCandidates()); }

    private void ask(RoomStore.Room room, List<RoomStore.Candidate> course) {
        StringBuilder places = new StringBuilder();
        for (RoomStore.Candidate c : course) places.append("\n· ").append(c.name);
        showing = true;
        new MaterialAlertDialogBuilder(activity)
                .setTitle("'" + room.name + "' 다녀왔어요?")
                .setMessage(room.date + " 약속 코스를 보관함에 '다녀온 곳'으로 남겨 둘게요." + places)
                .setPositiveButton("다녀왔어요", (d, w) -> {
                    saveVisited(room, course); markDone(room);
                    notice("코스 " + course.size() + "곳을 다녀온 곳으로 보관했어요");
                })
                .setNegativeButton("안 갔어요", (d, w) -> markDone(room))
                .setNeutralButton("나중에", (d, w) -> SNOOZED.add(room.code))
                .setOnDismissListener(d -> { showing = false; onChange.run(); })
                .show();
    }

    /** 보관함에 있으면 '다녀온 곳'만 켜고, 없으면 새로 '다녀온 곳'으로 저장한다 */
    private void saveVisited(RoomStore.Room room, List<RoomStore.Candidate> course) {
        PlaceRepository repo = new PlaceRepository(activity);
        int failed = 0;
        for (RoomStore.Candidate c : course) {
            try {
                Place existing = c.placeId.isEmpty() ? null : repo.find(c.placeId);
                if (existing == null) existing = repo.find(RoomStore.savedPlaceId(c));
                if (existing == null && !c.address.isEmpty()) existing = repo.findSame(c.name, "", c.address, "");
                if (existing != null) { repo.updateStatuses(existing.id, existing.wantToGo, true); continue; }
                Place base = RoomStore.toPlace(c, room);
                repo.save(new Place(base.id, base.name, base.branch, base.region, base.address, base.category,
                        false, true, base.source, "'" + room.name + "' 약속에서 다녀온 곳 (" + room.date + ")",
                        System.currentTimeMillis(), "", base.latitude, base.longitude, base.providerCategory));
            } catch (Exception e) { failed++; }
        }
        if (failed > 0) notice(failed + "곳은 보관하지 못했어요. 저장 공간을 확인해 주세요.");
    }

    private void markDone(RoomStore.Room room) { done.edit().putBoolean(room.code, true).apply(); }

    private void notice(String message) {
        Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).setAction("보관함", v -> activity.startActivity(
                new Intent(activity, ArchiveActivity.class).putExtra(ArchiveActivity.EXTRA_FROM_TAB, true))).show();
    }
}
