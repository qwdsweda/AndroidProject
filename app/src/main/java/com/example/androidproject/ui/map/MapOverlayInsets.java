package com.example.androidproject.ui.map;

import android.view.View;

/** Insets the SDK's usable viewport while its map continues behind floating controls. */
public final class MapOverlayInsets {
    private MapOverlayInsets() {}

    public static int[] measure(View map, View top, View bottom) {
        if (map.getHeight() == 0) return new int[]{0, 0};
        int[] origin = new int[2], position = new int[2];
        map.getLocationOnScreen(origin);
        int upper = 0, lower = 0;
        if (top.isShown()) {
            top.getLocationOnScreen(position);
            upper = Math.max(0, position[1] + top.getHeight() - origin[1]);
        }
        if (bottom.isShown()) {
            bottom.getLocationOnScreen(position);
            lower = Math.max(0, origin[1] + map.getHeight() - position[1]);
        }
        int room = Math.max(0, map.getHeight() - Math.round(80 * map.getResources().getDisplayMetrics().density));
        upper = Math.min(upper, room);
        lower = Math.min(lower, room - upper);
        return new int[]{upper, lower};
    }
}
