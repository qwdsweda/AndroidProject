package com.example.androidproject;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.example.androidproject.data.Place;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.ui.room.RoomActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

/**
 * 1차 누락·버그 보완 검증: 초대 코드 5자리, 참여자 메뉴, 확정 해제, 후보 중복 판정.
 * 검증용 별도 앱(-PverificationInstall)에서 실행한다.
 */
public class RoomPhase1FixTest {
    private Instrumentation instrumentation;
    private Context context;
    private Activity launched;

    @Before public void setUp() {
        instrumentation = InstrumentationRegistry.getInstrumentation();
        context = instrumentation.getTargetContext();
        assertTrue("별도 검증 앱에서 실행해 주세요", context.getPackageName().endsWith(".frontnextverify"));
    }

    @After public void tearDown() {
        if (launched != null) instrumentation.runOnMainSync(launched::finish);
    }

    private RoomStore.Room newRoom(String name) {
        return RoomStore.get().create(name, System.currentTimeMillis() + 86_400_000L);
    }

    @Test public void inviteCodeIsFiveMixedAlphanumerics() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            RoomStore.Room r = newRoom("코드 검수 " + i);
            assertEquals(5, r.code.length());
            assertTrue(r.code, r.code.matches("[A-Z0-9]{5}"));
            assertTrue(r.code, r.code.matches(".*[A-Z].*"));
            assertTrue(r.code, r.code.matches(".*[0-9].*"));
            assertTrue("중복 코드 " + r.code, seen.add(r.code));
            assertSame(r, RoomStore.get().join(r.code.toLowerCase()));
            assertSame(r, RoomStore.get().join(" " + r.code.substring(0, 2) + "-" + r.code.substring(2) + " "));
        }
        assertFalse(RoomStore.isValidCode("ABCDE"));   // 숫자 없음
        assertFalse(RoomStore.isValidCode("12345"));   // 영문 없음
        assertFalse(RoomStore.isValidCode("AB12"));    // 4자리
        assertFalse(RoomStore.isValidCode("AB12CD"));  // 6자리
        assertFalse(RoomStore.isValidCode("AB1!C"));   // 특수문자
        assertTrue(RoomStore.isValidCode("ss24k"));
        assertNull(RoomStore.get().join("MOA-2024"));
        assertNotNull(RoomStore.get().join("SS24K"));
    }

    @Test public void editingConfirmedCourseUnconfirms() {
        RoomStore store = RoomStore.get();
        RoomStore.Room sample = store.join("SS24K");
        store.draftCourse(sample);
        store.confirm(sample);
        assertEquals("확정", sample.status);
        assertTrue(store.unconfirm(sample));
        assertNotEquals("확정", sample.status);
        assertFalse(store.unconfirm(sample)); // 이미 풀린 상태면 아무것도 안 함
    }

    @Test public void duplicateCandidateUsesPlaceIdAndAddress() {
        RoomStore store = RoomStore.get();
        RoomStore.Room room = newRoom("중복 검수");
        Place a = new Place("dup-a", "테스트 카페", "", "서울 성동구", "성수동 1번지 (예시)", "카페", true, false, "직접 입력", "");
        Place sameAgain = new Place("dup-a", "테스트 카페", "", "서울 성동구", "성수동 1번지 (예시)", "카페", true, false, "직접 입력", "");
        Place otherBranch = new Place("dup-b", "테스트 카페", "", "서울 마포구", "연남동 2번지 (예시)", "카페", true, false, "직접 입력", "");
        Place sameAddressOtherId = new Place("dup-c", "테스트 카페", "", "서울 성동구", "성수동 1번지 (예시)", "카페", true, false, "직접 입력", "");
        assertNotNull(store.addFromPlace(room, a));
        assertNull("같은 보관함 장소는 다시 추가되지 않아요", store.addFromPlace(room, sameAgain));
        assertNotNull("이름이 같아도 주소가 다르면 별도 후보", store.addFromPlace(room, otherBranch));
        assertNull("이름·주소가 같으면 같은 장소", store.addFromPlace(room, sameAddressOtherId));
        assertEquals(2, room.candidates.size());
        assertEquals("dup-a", room.candidates.get(0).placeId);
        assertEquals("연남동 2번지 (예시)", room.candidates.get(1).address);
    }

    @Test public void removingCandidateClearsCourseAndUnconfirms() {
        RoomStore store = RoomStore.get();
        RoomStore.Room room = newRoom("삭제 검수");
        Place a = new Place("rm-a", "삭제 카페", "", "서울", "성수동 9번지 (예시)", "카페", true, false, "직접 입력", "");
        Place b = new Place("rm-b", "삭제 식당", "", "서울", "성수동 10번지 (예시)", "음식점", true, false, "직접 입력", "");
        RoomStore.Candidate ca = store.addFromPlace(room, a), cb = store.addFromPlace(room, b);
        assertTrue(RoomStore.canRemove(room, ca));          // 내가 만든 방, 내가 추가
        room.course.add(ca.id); room.course.add(cb.id);
        store.confirm(room);
        assertTrue("코스에 있던 후보를 지우면 확정이 풀린다", store.removeCandidate(room, ca));
        assertFalse(room.candidates.contains(ca));
        assertFalse(room.course.contains(ca.id));
        assertEquals(1, room.course.size());
        assertNotEquals("확정", room.status);
        assertFalse("이미 지운 후보", store.removeCandidate(room, ca));
        assertNull("지운 장소는 다시 추가할 수 있다", store.findSame(room, a));

        // 남이 만든 방에서 남이 추가한 후보는 지울 수 없다
        RoomStore.Room seongsu = store.join("SS24K");
        assertFalse(RoomStore.canRemove(seongsu, seongsu.candidates.get(0)));
    }

    @Test public void draftCoursePicksOnePerCategory() {
        RoomStore store = RoomStore.get();
        RoomStore.Room room = newRoom("업종별 코스 검수");
        RoomStore.Candidate cafe = store.addFromPlace(room, place("dc-1", "카페 하나", "카페"));
        RoomStore.Candidate foodA = store.addFromPlace(room, place("dc-2", "식당 에이", "음식점"));
        RoomStore.Candidate foodB = store.addFromPlace(room, place("dc-3", "식당 비", "음식점"));
        RoomStore.Candidate foodC = store.addFromPlace(room, place("dc-4", "식당 씨", "음식점"));
        RoomStore.Candidate art = store.addFromPlace(room, place("dc-5", "전시 하나", "문화·전시"));
        cafe.voters.add("민지");
        foodA.voters.add("민지"); foodA.voters.add("준상");
        foodB.voters.add("민지"); foodB.voters.add("준상"); foodB.voters.add("용기");   // 식당 1위
        foodC.voters.add("용기");
        // art 는 표 없음 → 코스에 안 들어감

        java.util.List<RoomStore.Candidate> skipped = store.draftCourse(room).skipped;
        assertEquals("식당 1위 → 카페 순", java.util.Arrays.asList(foodB.id, cafe.id), room.course);
        assertEquals("12:00", foodB.time);
        assertEquals("13:30", cafe.time);
        assertEquals(2, skipped.size());
        assertTrue(skipped.contains(foodA) && skipped.contains(foodC));
        assertFalse(room.course.contains(art.id));
    }

    @Test public void tiedTopInCategoryOpensRevote() throws Exception {
        RoomStore store = RoomStore.get();
        RoomStore.Room room = newRoom("재투표 검수");
        RoomStore.Candidate cafe = store.addFromPlace(room, place("rv-1", "카페 하나", "카페"));
        RoomStore.Candidate foodA = store.addFromPlace(room, place("rv-2", "식당 에이", "음식점"));
        RoomStore.Candidate foodB = store.addFromPlace(room, place("rv-3", "식당 비", "음식점"));
        RoomStore.Candidate foodC = store.addFromPlace(room, place("rv-4", "식당 씨", "음식점"));
        cafe.voters.add("민지");
        foodA.voters.add("민지"); foodA.voters.add("준상");
        foodB.voters.add("용기"); foodB.voters.add("준상");      // 식당 A·B 2표 동점
        foodC.voters.add("용기");

        RoomStore.Draft first = store.draftCourse(room);
        assertTrue("동점이면 코스를 만들지 않는다", room.course.isEmpty());
        assertEquals("재투표 중", room.status);
        assertEquals(java.util.Arrays.asList(foodA, foodB), first.ties.get("식당"));
        assertFalse("동점 아닌 업종은 재투표 안 함", first.ties.containsKey("카페"));
        assertTrue(room.inRevote(foodA) && room.inRevote(foodB));
        assertFalse(room.inRevote(foodC));

        // 재투표: 동점 후보만, 업종마다 한 곳만
        assertFalse(store.toggleVote(room, foodC));
        assertFalse(store.toggleVote(room, cafe));
        assertTrue(store.toggleVote(room, foodA));
        assertTrue(store.toggleVote(room, foodB));               // A → B 로 바꾸기
        assertFalse(foodA.revoters.contains("나"));
        assertTrue(foodB.revoters.contains("나"));
        assertEquals("첫 투표 표는 그대로", 2, foodA.voters.size());
        screenshotRoom(room, "revote");

        // 다른 사람도 다시 골랐다고 치고 또 동점 → 한 번 더
        foodA.revoters.add("민지");
        RoomStore.Draft again = store.draftCourse(room);
        assertTrue(again.tiedAgain);
        assertTrue(room.course.isEmpty());
        assertTrue("재투표 표는 비우고 다시", foodA.revoters.isEmpty() && foodB.revoters.isEmpty());

        // 이번엔 B가 이긴다
        foodB.revoters.add("나"); foodB.revoters.add("민지"); foodA.revoters.add("준상");
        RoomStore.Draft done = store.draftCourse(room);
        assertTrue(done.ties.isEmpty());
        assertFalse(room.inRevote());
        assertEquals("투표 중", room.status);
        assertEquals(java.util.Arrays.asList(foodB.id, cafe.id), room.course);
        assertTrue(done.skipped.contains(foodA) && done.skipped.contains(foodC));
    }

    /** 재투표 화면을 띄워 검증 앱 폴더에 캡처를 남긴다 (adb pull 용) */
    private void screenshotRoom(RoomStore.Room room, String name) throws Exception {
        Intent intent = new Intent(context, RoomActivity.class)
                .putExtra(RoomActivity.EXTRA_ROOM, room.id).putExtra(RoomActivity.EXTRA_TAB, 0)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launched = instrumentation.startActivitySync(intent);
        instrumentation.waitForIdleSync();
        instrumentation.runOnMainSync(() -> {
            assertEquals(View.VISIBLE, launched.findViewById(R.id.room_revote_banner).getVisibility());
            assertEquals("재투표 완료", ((TextView) launched.findViewById(R.id.action_primary)).getText().toString());
        });
        Thread.sleep(400);
        // 테스트 앱은 끝나면 지워지므로 셸 권한으로 /sdcard 에 남긴다
        android.os.ParcelFileDescriptor pfd = instrumentation.getUiAutomation()
                .executeShellCommand("screencap -p /sdcard/verify_" + name + ".png");
        try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)) {
            while (in.read() != -1) { /* 끝날 때까지 기다린다 */ }
        }
        instrumentation.runOnMainSync(launched::finish);
        launched = null;
    }

    @Test public void seededHapjeongRoomOpensRevote() {
        RoomStore.Room room = RoomStore.get().join("HJ7R3");
        assertNotNull("재투표 시연용 예시 방", room);
        assertEquals("나", room.owner);
        RoomStore.Draft draft = RoomStore.get().draftCourse(room);
        assertEquals(2, draft.ties.get("식당").size());
        assertEquals("재투표 중", room.status);
        assertTrue(room.course.isEmpty());
    }

    @Test public void candidateCanBeSavedToMyArchive() {
        com.example.androidproject.data.PlaceRepository repo = new com.example.androidproject.data.PlaceRepository(context);
        RoomStore.Room room = RoomStore.get().join("SS24K");
        RoomStore.Candidate cand = room.candidates.get(1);          // 한솥 국밥 (식당, 용기님이 추가)
        cand.latitude = 37.5446; cand.longitude = 127.0557;
        Place saved = RoomStore.toPlace(cand, room);
        try {
            repo.save(saved);
            Place read = repo.find(RoomStore.savedPlaceId(cand));
            assertNotNull(read);
            assertEquals(cand.name, read.name);
            assertEquals("음식점", read.category);
            assertTrue(read.wantToGo);
            assertFalse(read.visited);
            assertTrue(read.sourceNote.contains("성수 나들이"));
            assertEquals(37.5446, read.latitude, 1e-9);
            assertEquals(127.0557, read.longitude, 1e-9);
            // 같은 후보는 같은 id라 두 번 저장해도 한 장
            repo.save(RoomStore.toPlace(cand, room));
            int same = 0;
            for (Place p : repo.getMyPlaces()) if (p.id.equals(saved.id)) same++;
            assertEquals(1, same);
        } finally {
            repo.delete(saved.id);
            cand.latitude = Double.NaN; cand.longitude = Double.NaN;
        }
    }

    @Test public void placeWithoutLocationStaysWithoutLocation() {
        com.example.androidproject.data.PlaceRepository repo = new com.example.androidproject.data.PlaceRepository(context);
        Place plain = place("loc-none", "좌표 없는 곳", "카페");
        try {
            repo.save(plain);
            assertFalse(repo.find("loc-none").hasLocation());
            repo.save(plain.withLocation(37.55, 126.92));
            assertTrue(repo.find("loc-none").hasLocation());
        } finally { repo.delete("loc-none"); }
    }

    @Test public void mapProjectionKeepsNorthUpAndFallsBack() {
        java.util.List<com.example.androidproject.ui.map.MapPin> pins = new java.util.ArrayList<>();
        pins.add(new com.example.androidproject.ui.map.MapPin("north", 37.56, 126.97, 0.1f, 0.1f, true, null));
        pins.add(new com.example.androidproject.ui.map.MapPin("south-east", 37.50, 127.05, 0.2f, 0.2f, true, null));
        float[][] xy = com.example.androidproject.ui.map.MapProjection.fit(pins);
        assertTrue("북쪽이 위", xy[0][1] < xy[1][1]);
        assertTrue("동쪽이 오른쪽", xy[0][0] < xy[1][0]);
        for (float[] p : xy) { assertTrue(p[0] >= 0.08f - 1e-4 && p[0] <= 0.92f + 1e-4); assertTrue(p[1] >= 0.10f - 1e-4 && p[1] <= 0.76f + 1e-4); }
        // 하나라도 좌표가 없으면 전부 예시 위치
        pins.add(new com.example.androidproject.ui.map.MapPin("none", Double.NaN, Double.NaN, 0.3f, 0.4f, true, null));
        xy = com.example.androidproject.ui.map.MapProjection.fit(pins);
        assertEquals(0.1f, xy[0][0], 1e-6);
        assertEquals(0.4f, xy[2][1], 1e-6);
    }

    private static Place place(String id, String name, String category) {
        return new Place(id, name, "", "서울", name + " 주소 (예시)", category, true, false, "직접 입력", "");
    }

    @Test public void participantMenuIsReachable() {
        RoomStore.Room sample = RoomStore.get().join("SS24K");
        assertEquals("준상", sample.owner);
        Intent intent = new Intent(context, RoomActivity.class)
                .putExtra(RoomActivity.EXTRA_ROOM, sample.id).putExtra(RoomActivity.EXTRA_TAB, 0)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launched = instrumentation.startActivitySync(intent);
        instrumentation.waitForIdleSync();
        instrumentation.runOnMainSync(() -> {
            View button = launched.findViewById(R.id.room_member_button);
            assertTrue(button.isClickable());
            assertTrue(button.getHeight() >= Math.round(44 * context.getResources().getDisplayMetrics().density));
            assertEquals("참여자 4명 보기", button.getContentDescription().toString());
            assertTrue(((TextView) launched.findViewById(R.id.room_invite_text)).getText().toString().endsWith("SS24K"));
            assertTrue(button.performClick()); // 참여자 목록 대화상자
        });
        instrumentation.waitForIdleSync();
    }
}
