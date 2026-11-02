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
