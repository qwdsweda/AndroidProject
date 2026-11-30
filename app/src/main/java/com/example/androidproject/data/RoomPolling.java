package com.example.androidproject.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Owned by one resumed screen. Only one request chain runs at a time. */
public final class RoomPolling implements AutoCloseable {
    private static final long INTERVAL_MS = 5000;
    private static final long MAX_RETRY_MS = 60000;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private final RoomApi api;
    private long retryMs = INTERVAL_MS;

    public RoomPolling(Context context) { api = new RoomApi(context); }

    public void start(Runnable onList, TeamCalls.Error onError) {
        start(() -> {}, onList, onError);
    }

    public void start(Runnable onRequest, Runnable onList, TeamCalls.Error onError) {
        onRequest.run();
        long nextPollAt = SystemClock.elapsedRealtime() + INTERVAL_MS;
        api.refreshRoomFeed(nextPollAt, onList, TeamCalls.callback(result -> {
            retryMs = INTERVAL_MS;
            clock.postDelayed(() -> start(onRequest, onList, onError), Math.max(0, nextPollAt - SystemClock.elapsedRealtime()));
        }, error -> {
            retryMs = Math.min(MAX_RETRY_MS, retryMs * 2);
            clock.postDelayed(() -> start(onRequest, onList, onError), retryMs);
            onError.accept(error);
        }));
    }

    @Override public void close() {
        clock.removeCallbacksAndMessages(null);
        api.close();
    }
}
