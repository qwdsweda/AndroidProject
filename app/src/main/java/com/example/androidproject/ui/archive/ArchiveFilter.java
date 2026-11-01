package com.example.androidproject.ui.archive;

import com.example.androidproject.R;
import com.example.androidproject.data.Place;

/** 보관함 보기 선택 */
enum ArchiveFilter {
    ALL(R.string.archive_empty_all),
    WANT(R.string.archive_empty_want),
    VISITED(R.string.archive_empty_visited);

    /** 이 보기에 결과가 없을 때 보여줄 안내 */
    final int emptyMessage;

    ArchiveFilter(int emptyMessage) { this.emptyMessage = emptyMessage; }

    boolean matches(Place place) {
        switch (this) {
            case WANT: return place.wantToGo;
            case VISITED: return place.visited;
            default: return true;
        }
    }
}
