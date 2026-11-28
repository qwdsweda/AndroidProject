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
        select(activity,R.id.tab_candidates,view==0 || view==1,true);
        select(activity,R.id.tab_course,view==2,true);
        select(activity,R.id.tab_messages,view==3,true);
        select(activity,R.id.room_view_list,view==0,false);
        select(activity,R.id.tab_map,view==1,false);
        activity.findViewById(R.id.room_candidate_view_toggle).setVisibility(view<2?View.VISIBLE:View.GONE);
        updateCount(activity,count,myVotes);
    }

    static void updateCount(Activity activity,int count,int myVotes) {
        ((TextView)activity.findViewById(R.id.room_candidate_count)).setText("후보 "+count+"곳"+(myVotes>0?" · "+myVotes+"곳 투표":""));
    }

    /** pill=true: 후보·일정·의견 밑줄 탭 (v5, 선택은 진한 글자 + 밑줄). false: 목록/지도 작은 전환. */
    private static void select(Activity activity,int id,boolean selected,boolean pill) {
        TextView item=activity.findViewById(id);
        if(pill){
            item.setBackgroundResource(selected?R.drawable.bg_tab_underline:0);
            item.setTextColor(activity.getColor(selected?R.color.gray_900:R.color.text_faint));
        }else{
            item.setBackgroundResource(selected?R.drawable.bg_segment_on:0);
            item.setTextColor(activity.getColor(selected?R.color.blue_600:R.color.gray_500));
        }
        item.setSelected(selected);
        item.setContentDescription(item.getText()+(selected?", 선택됨":""));
    }
}
