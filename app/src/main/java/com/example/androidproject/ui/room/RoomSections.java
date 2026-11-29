package com.example.androidproject.ui.room;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;
import com.example.androidproject.R;

/** The map is a candidate view, while candidate, course and conversation are sections. */
final class RoomSections {
    private RoomSections() {}

    static void bind(Activity activity,int view,int count,int myVotes) {
        int[] panes={R.id.pane_candidates,R.id.pane_map,R.id.pane_course,R.id.pane_messages};
        for(int i=0;i<panes.length;i++)activity.findViewById(panes[i]).setVisibility(view==i?View.VISIBLE:View.GONE);
        // 시안 V7: 탭은 장소(후보·큰 지도·코스) / 의견. 장소 안에서 후보·코스를 토글로 바꾼다
        select(activity,R.id.tab_candidates,view<3,true);
        select(activity,R.id.tab_messages,view==3,true);
        select(activity,R.id.room_view_list,view==0,false);
        select(activity,R.id.tab_map,view==2,false);
        boolean place=view==0||view==2;
        activity.findViewById(R.id.room_candidate_view_toggle).setVisibility(place?View.VISIBLE:View.GONE);
        activity.findViewById(R.id.place_map_box).setVisibility(place?View.VISIBLE:View.GONE);
        activity.findViewById(R.id.room_candidate_count).setVisibility(view==0?View.VISIBLE:View.INVISIBLE);
        updateCount(activity,count,myVotes);
    }

    /** 의견 탭 빨간 점: 마지막으로 의견 탭을 본 뒤 새 의견이 있으면 켠다 (숫자는 안 보여 줌) */
    static void messageDot(Activity activity,String roomKey,int messageCount,boolean viewing) {
        android.content.SharedPreferences seen=activity.getSharedPreferences("room_seen_messages",Activity.MODE_PRIVATE);
        if(viewing)seen.edit().putInt(roomKey,messageCount).apply();
        boolean fresh=!viewing && messageCount>seen.getInt(roomKey,messageCount);
        activity.findViewById(R.id.tab_messages_dot).setVisibility(fresh?View.VISIBLE:View.GONE);
        activity.findViewById(R.id.tab_messages).setContentDescription("의견"+(fresh?", 새 의견 있음":"")+(viewing?", 선택됨":""));
    }

    static void updateCount(Activity activity,int count,int myVotes) {
        ((TextView)activity.findViewById(R.id.room_candidate_count)).setText(count==0?"":myVotes>0?"내가 "+myVotes+"곳 골랐어요":"가고 싶은 곳을 골라 주세요");
    }

    /** pill=true: 후보·일정·의견 밑줄 탭 (v5, 선택은 진한 글자 + 밑줄). false: 목록/지도 작은 전환. */
    private static void select(Activity activity,int id,boolean selected,boolean pill) {
        TextView item=activity.findViewById(id);
        if(pill){
            item.setBackgroundResource(selected?R.drawable.bg_tab_underline:0);
            item.setTextColor(activity.getColor(selected?R.color.gray_900:R.color.text_faint));
        }else{
            // 후보/코스 토글: 선택은 흰 알약 + 진한 글자
            item.setBackgroundResource(selected?R.drawable.bg_segment_white:0);
            item.setTextColor(activity.getColor(selected?R.color.gray_900:R.color.text_faint));
        }
        item.setSelected(selected);
        item.setContentDescription(item.getText()+(selected?", 선택됨":""));
    }
}
