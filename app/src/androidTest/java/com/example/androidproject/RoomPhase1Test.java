package com.example.androidproject;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.androidproject.common.AppPickers;
import com.example.androidproject.data.RoomStore;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.main.MainActivity;
import com.example.androidproject.ui.room.CandidateActivity;
import com.example.androidproject.ui.room.RoomActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static org.junit.Assert.*;

/** 검증용 별도 앱(-PverificationInstall)에서 실행. 사용자 자료를 초기화하지 않는다. */
public class RoomPhase1Test {
    private static final String TEST_NICKNAME = "검수 닉네임";

    private Instrumentation instrumentation;
    private Context context;
    private UserPrefs prefs;
    private String nicknameBefore;
    private final List<Activity> activities = new ArrayList<>();

    @Before public void setUp() {
        instrumentation = InstrumentationRegistry.getInstrumentation();
        context = instrumentation.getTargetContext();
        assertTrue("별도 검증 앱에서 실행해 주세요", context.getPackageName().endsWith(".frontnextverify"));
        prefs = new UserPrefs(context);
        nicknameBefore = prefs.getNickname();
        prefs.setNickname(TEST_NICKNAME);
    }

    @After public void tearDown() {
        for (int i = activities.size() - 1; i >= 0; i--) {
            Activity activity = activities.get(i);
            ui(activity::finish);
        }
        prefs.setNickname(nicknameBefore);
    }

    @Test public void seedCountsAndCreateValidation() {
        RoomStore store = RoomStore.get();
        int places = 0;
        for (RoomStore.Room room : store.rooms()) places += room.candidates.size();
        assertTrue(store.rooms().size() >= 2);
        assertTrue(places >= 6);
        RoomStore.Room sample = store.join(" ss24k ");
        assertNotNull(sample);
        assertTrue(sample.members.size() >= 3);
        assertTrue(sample.messages.size() >= 5);
        assertNull(store.join(""));
        assertNull(store.join("INVALID"));
        assertNull(store.join(null));
        int before = store.rooms().size();
        try { store.create(" \n\u3000", System.currentTimeMillis()); fail(); } catch (IllegalArgumentException expected) { }
        try { store.create("검수", 0); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(before, store.rooms().size());
        RoomStore.Room created = newRoom("  날짜 검수  ");
        assertEquals("날짜 검수", created.name);
        assertEquals(RoomStore.formatAppointment(created.appointmentAtMillis), created.date);
        assertTrue(created.messages.isEmpty());
        assertSame(created, store.join(created.code));
    }

    @Test public void messagesAreIsolatedAndNicknameIsASnapshot() {
        RoomStore store = RoomStore.get();
        RoomStore.Room a = newRoom("의견 A"), b = newRoom("의견 B");
        for (String empty : new String[]{"", " \t\n", "\u3000\u00a0"}) assertFalse(store.addMessage(a, empty, "이름"));
        assertTrue(a.messages.isEmpty());
        assertTrue(store.addMessage(a, "  첫 의견\n두 번째 줄  ", "준상"));
        assertTrue(a.messages.get(0).localAuthor); // 다른 참여자와 같은 닉네임이어도 본인
        assertEquals("첫 의견\n두 번째 줄", a.messages.get(0).text);
        assertTrue(b.messages.isEmpty());
        assertSame(a, store.room(a.id));
        prefs.setNickname("수정한 닉네임");
        assertTrue(store.addMessage(a, "다음 의견", prefs.getNickname()));
        assertEquals("준상", a.messages.get(0).author);
        assertEquals("수정한 닉네임", a.messages.get(1).author);
        assertFalse(new RoomStore.Comment("준상", "상대", "10:00").localAuthor);
    }

    @Test public void candidateCommentsAndVotesStaySeparate() {
        RoomStore store = RoomStore.get();
        RoomStore.Room sample = store.join("SS24K");
        RoomStore.Candidate candidate = sample.candidates.get(0);
        int comments = candidate.comments.size(), messages = sample.messages.size();
        assertFalse(store.addComment(candidate, " \n", prefs.getNickname()));
        assertTrue(store.addComment(candidate, "후보 의견 검수", prefs.getNickname()));
        assertEquals(comments + 1, candidate.comments.size());
        assertEquals(messages, sample.messages.size());
        assertTrue(candidate.comments.get(comments).localAuthor);
        assertEquals(prefs.getNickname(), candidate.comments.get(comments).author);
        boolean before = candidate.voters.contains("나");
        store.toggleVote(sample, candidate);
        assertEquals(!before, candidate.voters.contains("나"));
        store.toggleVote(sample, candidate);
        assertEquals(before, candidate.voters.contains("나"));
    }

    @Test public void roomUiSendsWithKeyboardAndReopens() throws Exception {
        RoomStore.Room room = newRoom("작은 화면에서도 확인할 아주 긴 약속방 이름 검수");
        RoomActivity activity = launch(RoomActivity.class, new Intent().putExtra(RoomActivity.EXTRA_ROOM, room.id)
                .putExtra(RoomActivity.EXTRA_TAB, 1));
        ui(() -> {
            assertEquals(View.VISIBLE, activity.findViewById(R.id.pane_map).getVisibility());
            activity.findViewById(R.id.tab_messages).performClick();
            assertEquals(room.date, ((TextView) activity.findViewById(R.id.room_sub)).getText().toString());
            assertTrue(((TextView) activity.findViewById(R.id.room_invite_text)).getText().toString().contains(room.code));
            assertEquals("1명 참여", ((TextView) activity.findViewById(R.id.room_member_count)).getText().toString());
            activity.findViewById(R.id.room_code).performClick();
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            assertEquals(room.code, clipboard.getPrimaryClip().getItemAt(0).getText().toString());
            assertEquals(View.VISIBLE, activity.findViewById(R.id.room_messages_empty).getVisibility());
            ((EditText) activity.findViewById(R.id.room_message_input)).setText(" \n\u3000");
            activity.findViewById(R.id.room_message_send).performClick();
            assertTrue(room.messages.isEmpty());
        });
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 12; i++) longText.append("긴 의견은 잘리지 않고 여러 줄로 보여야 해요.\n키보드가 열린 채로 전송합니다. ");
        String body = longText.toString();
        ui(() -> {
            EditText input = activity.findViewById(R.id.room_message_input);
            input.setText(body);
            input.requestFocus();
            ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });
        waitForKeyboard(activity);
        ui(() -> {
            View root = activity.findViewById(R.id.room_root), send = activity.findViewById(R.id.room_message_send);
            Rect visible = new Rect();
            assertTrue(send.getGlobalVisibleRect(visible));
            assertEquals(send.getHeight(), visible.height());
            int[] xy = new int[2]; root.getLocationOnScreen(xy);
            assertTrue(visible.bottom <= xy[1] + root.getHeight() - root.getPaddingBottom());
            send.performClick();
            assertEquals(1, room.messages.size());
            assertEquals(RoomStore.trimWhitespace(body), room.messages.get(0).text);
            assertEquals(prefs.getNickname(), room.messages.get(0).author);
            assertEquals("", ((EditText) activity.findViewById(R.id.room_message_input)).getText().toString());
        });
        screenshot("room-keyboard");
        ui(activity::finish);
        RoomActivity reopened = launch(RoomActivity.class, new Intent().putExtra(RoomActivity.EXTRA_ROOM, room.id));
        ui(() -> assertEquals(1, ((RecyclerView) reopened.findViewById(R.id.room_messages)).getAdapter().getItemCount()));
        // 긴 말풍선의 줄바꿈과 생략 없음은 실제 측정된 텍스트 레이아웃으로 확인한다.
        SystemClock.sleep(300);
        ui(() -> {
            RecyclerView list = reopened.findViewById(R.id.room_messages);
            TextView text = list.getChildAt(0).findViewById(R.id.bubble_text);
            assertTrue(text.getLineCount() > 2);
            for (int line = 0; line < text.getLineCount(); line++) assertEquals(0, text.getLayout().getEllipsisCount(line));
        });
        screenshot("room-long-message");
    }

    @Test public void mainCreatesWithRequiredPickersAndShowsEmptyWithoutDeleting() throws Exception {
        MainActivity main = launch(MainActivity.class, new Intent());
        int before = RoomStore.get().rooms().size();
        ui(() -> main.findViewById(R.id.nav_rooms).performLongClick());
        ui(() -> {
            assertEquals(View.VISIBLE, main.findViewById(R.id.main_rooms_empty).getVisibility());
            assertTrue(main.findViewById(R.id.main_create).isShown());
            assertTrue(main.findViewById(R.id.main_join).isShown());
            assertEquals(before, RoomStore.get().rooms().size());
        });
        screenshot("main-empty");
        ui(() -> main.findViewById(R.id.main_create).performClick());
        click("android:id/button1");
        assertEquals(before, RoomStore.get().rooms().size());
        EditText name = (EditText) windowView(resource(R.id.create_room_name));
        assertNotNull(name.getError());
        ui(() -> name.setText("일시 입력 검수"));
        click("android:id/button1");
        assertTrue(((TextView) windowView(resource(R.id.create_room_error))).getText().toString().contains("날짜"));
        // 날짜는 Material 달력(확인 = confirm_button), 시간은 휠 바텀시트(확인 = time_ok)
        click(resource(R.id.create_room_date)); click(resource(com.google.android.material.R.id.confirm_button));
        click("android:id/button1");
        assertTrue(((TextView) windowView(resource(R.id.create_room_error))).getText().toString().contains("시간"));
        click(resource(R.id.create_room_time)); click(resource(R.id.time_ok));
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(RoomActivity.class.getName(), null, false);
        try {
            click("android:id/button1");
            Activity opened = instrumentation.waitForMonitorWithTimeout(monitor, 10000);
            assertNotNull(opened); activities.add(opened);
            RoomStore.Room created = RoomStore.get().first();
            assertEquals("일시 입력 검수", created.name);
            String expectedSubtitle = created.date + " · " + TEST_NICKNAME;
            ui(() -> assertEquals(expectedSubtitle, ((TextView) opened.findViewById(R.id.room_sub)).getText().toString()));
            ui(opened::finish);
            instrumentation.waitForIdleSync();
            ui(() -> main.findViewById(R.id.main_rooms_all).performClick());
            instrumentation.waitForIdleSync();

            Calendar appointment = Calendar.getInstance();
            appointment.setTimeInMillis(created.appointmentAtMillis);
            String expectedMeta = AppPickers.formatKorean(
                    appointment.get(Calendar.HOUR_OF_DAY), appointment.get(Calendar.MINUTE)) + " · " + TEST_NICKNAME;
            ui(() -> {
                RecyclerView list = main.findViewById(R.id.main_rooms);
                assertEquals(before + 1, list.getAdapter().getItemCount());

                TextView createdMeta = roomCardMeta(list, list.getAdapter(), created.name);
                assertNotNull("The newly created room should be visible in the complete list", createdMeta);
                assertEquals(expectedMeta, createdMeta.getText().toString());
            });
            screenshot("main-created");
        } finally { instrumentation.removeMonitor(monitor); }
    }

    private static <VH extends RecyclerView.ViewHolder> TextView roomCardMeta(
            RecyclerView list, RecyclerView.Adapter<VH> adapter, String roomName) {
        for (int position = 0; position < adapter.getItemCount(); position++) {
            VH holder = adapter.createViewHolder(list, adapter.getItemViewType(position));
            adapter.bindViewHolder(holder, position);
            TextView title = holder.itemView.findViewById(R.id.room_name);
            if (roomName.contentEquals(title.getText())) {
                return holder.itemView.findViewById(R.id.room_meta);
            }
        }
        return null;
    }

    @Test public void candidateUiAndOriginalTabsWork() throws Exception {
        RoomStore.Room room = RoomStore.get().join("SS24K");
        RoomStore.Candidate candidate = room.candidates.get(0);
        CandidateActivity detail = launch(CandidateActivity.class, new Intent().putExtra(RoomActivity.EXTRA_ROOM, room.id)
                .putExtra(CandidateActivity.EXTRA_CANDIDATE, candidate.id));
        int count = candidate.comments.size();
        prefs.setNickname("바뀐 후보 닉네임");
        ui(() -> {
            ((EditText) detail.findViewById(R.id.detail_input)).setText("새 후보 댓글");
            detail.findViewById(R.id.detail_send).performClick();
            assertEquals(count + 1, candidate.comments.size());
            assertEquals("바뀐 후보 닉네임", candidate.comments.get(count).author);
            assertTrue(candidate.comments.get(count).localAuthor);
            assertEquals("", ((EditText) detail.findViewById(R.id.detail_input)).getText().toString());
            detail.findViewById(R.id.detail_vote).performClick();
            detail.findViewById(R.id.detail_vote).performClick();
            detail.finish();
        });
        RoomActivity activity = launch(RoomActivity.class, new Intent().putExtra(RoomActivity.EXTRA_ROOM, room.id));
        ui(() -> {
            activity.findViewById(R.id.tab_candidates).performClick();
            assertEquals(View.VISIBLE, activity.findViewById(R.id.pane_candidates).getVisibility());
            activity.findViewById(R.id.map_expand).performClick();
            assertEquals(View.VISIBLE, activity.findViewById(R.id.pane_map).getVisibility());
            activity.findViewById(R.id.tab_course).performClick();
            assertEquals(View.VISIBLE, activity.findViewById(R.id.pane_course).getVisibility());
            activity.findViewById(R.id.tab_candidates).performClick();
            activity.findViewById(R.id.action_primary).performClick();
            assertFalse(room.course.isEmpty());
            assertEquals(View.VISIBLE, activity.findViewById(R.id.pane_course).getVisibility());
        });
        screenshot("original-course");
    }

    @Test public void initialNicknameArchiveMenuAndNicknameRelaunch() throws Exception {
        prefs.setNickname("");
        com.example.androidproject.ui.start.StartActivity start = launch(
                com.example.androidproject.ui.start.StartActivity.class, new Intent());
        ui(() -> { start.findViewById(R.id.intro_next).performClick(); start.findViewById(R.id.intro_next).performClick(); }); // 안내 1쪽 → 2쪽 → 닉네임
        ui(() -> {
            ((EditText) start.findViewById(R.id.nickname_input)).setText("   ");
            start.findViewById(R.id.start_button).performClick();
            assertFalse(prefs.hasNickname());
            assertNotNull(((com.google.android.material.textfield.TextInputLayout) start.findViewById(R.id.nickname_layout)).getError());
        });
        Instrumentation.ActivityMonitor mainMonitor = instrumentation.addMonitor(MainActivity.class.getName(), null, false);
        MainActivity main;
        try {
            ui(() -> {
                ((EditText) start.findViewById(R.id.nickname_input)).setText("초기 검수");
                start.findViewById(R.id.start_button).performClick();
            });
            main = (MainActivity) instrumentation.waitForMonitorWithTimeout(mainMonitor, 10000);
            assertNotNull(main); activities.add(main);
        } finally { instrumentation.removeMonitor(mainMonitor); }
        int placesBefore = new com.example.androidproject.data.PlaceRepository(context).getMyPlaces().size();
        Instrumentation.ActivityMonitor archiveMonitor = instrumentation.addMonitor(
                com.example.androidproject.ui.archive.ArchiveActivity.class.getName(), null, false);
        try {
            ui(() -> main.findViewById(R.id.main_open_archive).performClick());
            com.example.androidproject.ui.archive.ArchiveActivity archive =
                    (com.example.androidproject.ui.archive.ArchiveActivity) instrumentation.waitForMonitorWithTimeout(archiveMonitor, 10000);
            assertNotNull(archive); activities.add(archive);
            ui(() -> {
                archive.findViewById(R.id.filter_want).performClick();
                archive.findViewById(R.id.filter_visited).performClick();
                archive.findViewById(R.id.filter_all).performClick();
                assertEquals(placesBefore, new com.example.androidproject.data.PlaceRepository(context).getMyPlaces().size());
                archive.getOnBackPressedDispatcher().onBackPressed();
            });
        } finally { instrumentation.removeMonitor(archiveMonitor); }
        ui(() -> main.findViewById(R.id.main_menu).performClick());
        SystemClock.sleep(400);
        ui(() -> {
            androidx.drawerlayout.widget.DrawerLayout drawer = main.findViewById(R.id.drawer_layout);
            assertTrue(drawer.isDrawerOpen(androidx.core.view.GravityCompat.START));
            main.getOnBackPressedDispatcher().onBackPressed();
        });
        SystemClock.sleep(400);
        ui(() -> {
            androidx.drawerlayout.widget.DrawerLayout drawer = main.findViewById(R.id.drawer_layout);
            assertFalse(drawer.isDrawerOpen(androidx.core.view.GravityCompat.START));
            assertFalse(main.isFinishing());
            main.findViewById(R.id.main_menu).performClick();
        });
        SystemClock.sleep(400);
        // DrawerLayout의 바깥 영역을 실제 터치해 닫는 동작도 확인한다.
        Rect screen = new Rect();
        ui(() -> main.getWindow().getDecorView().getGlobalVisibleRect(screen));
        long now = SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN,
                screen.right - 12, screen.top + 150, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50, android.view.MotionEvent.ACTION_UP,
                screen.right - 12, screen.top + 150, 0);
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try {
            assertTrue(instrumentation.getUiAutomation().injectInputEvent(down, true));
            assertTrue(instrumentation.getUiAutomation().injectInputEvent(up, true));
        } finally { down.recycle(); up.recycle(); }
        SystemClock.sleep(400);
        ui(() -> {
            assertFalse(((androidx.drawerlayout.widget.DrawerLayout) main.findViewById(R.id.drawer_layout)).isDrawerOpen(androidx.core.view.GravityCompat.START));
            main.findViewById(R.id.main_menu).performClick();
        });
        SystemClock.sleep(400);
        ui(() -> main.findViewById(R.id.menu_edit_nickname).performClick());
        EditText nickname = (EditText) windowView(resource(R.id.dialog_nickname_input));
        ui(() -> nickname.setText("재실행 닉네임"));
        click("android:id/button1");
        assertEquals("재실행 닉네임", new UserPrefs(context).getNickname());
        ui(() -> assertTrue(((TextView) main.findViewById(R.id.main_nickname)).getText().toString().contains("재실행 닉네임")));
        // 저장된 닉네임이 있으면 StartActivity를 다시 열어도 메인으로 건너뛴다.
        mainMonitor = instrumentation.addMonitor(MainActivity.class.getName(), null, false);
        try {
            context.startActivity(new Intent(context, com.example.androidproject.ui.start.StartActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            MainActivity relaunched = (MainActivity) instrumentation.waitForMonitorWithTimeout(mainMonitor, 10000);
            assertNotNull(relaunched); activities.add(relaunched);
            ui(() -> assertTrue(((TextView) relaunched.findViewById(R.id.main_nickname)).getText().toString().contains("재실행 닉네임")));
        } finally { instrumentation.removeMonitor(mainMonitor); }
        screenshot("nickname-relaunch");
    }

    private RoomStore.Room newRoom(String name) {
        Calendar date = Calendar.getInstance(); date.clear(); date.set(2026, Calendar.NOVEMBER, 8, 14, 30);
        return RoomStore.get().create(name, date.getTimeInMillis());
    }
    private <T extends Activity> T launch(Class<T> type, Intent intent) {
        intent.setClass(context, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        T activity = type.cast(instrumentation.startActivitySync(intent));
        activities.add(activity);
        for (int i = 0; i < 100; i++) {
            boolean[] focused = {false};
            ui(() -> focused[0] = activity.hasWindowFocus());
            if (focused[0]) return activity;
            SystemClock.sleep(100);
        }
        throw new AssertionError("화면 포커스 대기 실패: " + type.getSimpleName());
    }
    private void ui(Runnable action) { instrumentation.runOnMainSync(action); instrumentation.waitForIdleSync(); }
    private String resource(int id) { return context.getResources().getResourceName(id); }
    private View windowView(String name) {
        int id = context.getResources().getIdentifier(name, null, null);
        for (int attempt = 0; attempt < 60; attempt++) {
            View[] result = {null};
            ui(() -> {
                List<View> windows = android.view.inspector.WindowInspector.getGlobalWindowViews();
                for (int i = windows.size() - 1; i >= 0; i--) {
                    View found = windows.get(i).findViewById(id);
                    if (found != null && found.isShown()) { result[0] = found; return; }
                }
            });
            if (result[0] != null) return result[0];
            SystemClock.sleep(100);
        }
        throw new AssertionError("화면 요소를 찾지 못함: " + name);
    }
    private void click(String id) {
        View target = windowView(id);
        ui(() -> assertTrue("클릭 실패: " + id, target.performClick()));
        instrumentation.waitForIdleSync(); SystemClock.sleep(200);
    }
    private void waitForKeyboard(Activity activity) {
        for (int i = 0; i < 60; i++) {
            boolean[] visible = {false};
            ui(() -> {
                WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(activity.findViewById(R.id.room_root));
                visible[0] = insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
            });
            if (visible[0]) return;
            SystemClock.sleep(100);
        }
        fail("소프트 키보드가 표시되지 않았어요");
    }
    private void screenshot(String name) throws Exception {
        Bitmap bitmap = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(bitmap);
        try (FileOutputStream out = new FileOutputStream(new File(context.getExternalFilesDir(null), "phase1-" + name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally { bitmap.recycle(); }
    }
}
