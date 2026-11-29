package com.example.androidproject.ui.menu;

import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.example.androidproject.R;
import com.example.androidproject.common.InsetsHelper;
import com.example.androidproject.common.NicknameDialog;
import com.example.androidproject.data.UserPrefs;
import com.example.androidproject.ui.archive.ArchiveActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * 메뉴 슬라이드바 (이송은).
 * 사용법 (메인 화면에서):
 *   1) 레이아웃 루트를 DrawerLayout 으로 두고 <include layout="@layout/view_menu_drawer"/> 추가
 *   2) menu = new MenuDrawerController(this, drawerLayout, listener);
 *   3) 메뉴 버튼에서 menu.open() 호출
 * 바깥 영역 터치로 닫히는 동작은 DrawerLayout 기본 기능이고,
 * 뒤로가기는 메뉴가 열려 있을 때 화면 종료보다 먼저 메뉴를 닫는다.
 */
public class MenuDrawerController {

    /** 메인 화면이 반응해야 하는 메뉴 동작 */
    public interface Listener {
        /** "내 채팅방": 메인의 방 목록으로 이동 */
        void onMyRoomsSelected();
        /** 닉네임이 바뀌었으니 메인 표시도 갱신 */
        void onNicknameChanged(String nickname);
    }

    private final AppCompatActivity activity;
    private final DrawerLayout drawer;
    private final View panel;
    private final TextView nicknameView;
    private final Listener listener;

    private final OnBackPressedCallback closeOnBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { close(); }
    };

    public MenuDrawerController(AppCompatActivity activity, DrawerLayout drawer, Listener listener) {
        this.activity = activity;
        this.drawer = drawer;
        this.listener = listener;
        this.panel = drawer.findViewById(R.id.menu_drawer);
        this.nicknameView = panel.findViewById(R.id.menu_nickname);

        InsetsHelper.applySystemBars(panel);
        activity.getOnBackPressedDispatcher().addCallback(activity, closeOnBack);
        drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override public void onDrawerOpened(@NonNull View drawerView) { closeOnBack.setEnabled(true); }
            @Override public void onDrawerClosed(@NonNull View drawerView) { closeOnBack.setEnabled(false); }
        });

        panel.findViewById(R.id.menu_archive).setOnClickListener(v -> {
            close();
            activity.startActivity(new Intent(activity, ArchiveActivity.class));
        });
        panel.findViewById(R.id.menu_rooms).setOnClickListener(v -> {
            close();
            listener.onMyRoomsSelected();
        });
        panel.findViewById(R.id.menu_edit_nickname).setOnClickListener(v ->
                NicknameDialog.show(activity, new UserPrefs(activity).getNickname(), nickname -> {
                    refreshNickname();
                    listener.onNicknameChanged(nickname);
                }));
        // 첫 실행 안내를 다시 본다 (닉네임은 그대로, 다음·건너뛰기를 누르면 닫힘)
        panel.findViewById(R.id.menu_intro).setOnClickListener(v -> {
            close();
            activity.startActivity(new Intent(activity, com.example.androidproject.ui.start.StartActivity.class)
                    .putExtra(com.example.androidproject.ui.start.StartActivity.EXTRA_INTRO_ONLY, true));
        });
        panel.findViewById(R.id.menu_visit_setting).setOnClickListener(v -> {
            close();
            activity.startActivity(new Intent(activity, com.example.androidproject.ui.settings.VisitSettingsActivity.class));
        });

        refreshNickname();
    }

    public void open() { drawer.openDrawer(GravityCompat.START); }

    public void close() { drawer.closeDrawer(GravityCompat.START); }

    public boolean isOpen() { return drawer.isDrawerOpen(GravityCompat.START); }

    /** 저장된 닉네임을 메뉴 머리에 다시 표시 */
    public void refreshNickname() {
        nicknameView.setText(new UserPrefs(activity).getNickname());
    }
}
