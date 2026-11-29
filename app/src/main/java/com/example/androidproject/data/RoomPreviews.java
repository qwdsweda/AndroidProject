package com.example.androidproject.data;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Last server-confirmed lobby and room snapshots. File operations run on API workers. */
final class RoomPreviews {
    private static RoomPreviews current;

    static synchronized RoomPreviews forUser(Context context, String base, String user) {
        String scope = base + "\n" + user;
        if (current == null || !scope.equals(current.scope)) {
            current = new RoomPreviews(context, scope);
        }
        return current;
    }

    private final String scope;
    private final File directory;
    private volatile JSONArray rooms;
    private long accessGeneration;
    private final HashMap<String, Integer> versions = new HashMap<>();
    private long listRequest;
    private String lastOpened;

    private RoomPreviews(Context context, String scope) {
        this.scope = scope;
        String key = UUID.nameUUIDFromBytes(scope.getBytes(StandardCharsets.UTF_8)).toString();
        directory = new File(context.getCacheDir(), "room-previews/" + key);
    }

    JSONArray rooms() { return rooms; }
    synchronized long accessGeneration() { return accessGeneration; }
    synchronized long beginList() { return ++listRequest; }

    synchronized void updateRooms(long request, JSONArray items) {
        if (request != listRequest || items == null) return;
        if (sameVersions(rooms, items)) return;
        JSONArray previous = rooms;
        rooms = items;
        Set<String> members = new HashSet<>();
        for (int i = 0; i < items.length(); i++) members.add(items.optJSONObject(i).optString("id"));
        if (previous != null) for (int i = 0; i < previous.length(); i++) {
            if (!members.contains(previous.optJSONObject(i).optString("id"))) {
                accessGeneration++;
                break;
            }
        }
        versions.keySet().retainAll(members);
        String[] files = directory.list();
        if (files != null) for (String name : files) {
            if (!members.contains(name)) new File(directory, name).delete();
        }
    }

    private boolean sameVersions(JSONArray previous, JSONArray next) {
        if (previous == null || previous.length() != next.length()) return false;
        for (int i = 0; i < next.length(); i++) {
            JSONObject a = previous.optJSONObject(i), b = next.optJSONObject(i);
            if (!a.optString("id").equals(b.optString("id")) || a.optInt("version") != b.optInt("version"))
                return false;
        }
        return true;
    }

    synchronized void invalidate() {
        ++listRequest;
        ++accessGeneration;
        rooms = null;
        versions.clear();
        String[] files = directory.list();
        if (files != null) for (String name : files) new File(directory, name).delete();
    }

    private static boolean valid(String id) { return id != null && id.matches("[a-f0-9-]{36}"); }

    private boolean needs(JSONObject summary) {
        String id = summary.optString("id");
        Integer version = versions.get(id);
        return valid(id) && (version == null || version < summary.optInt("version") || !new File(directory, id).exists());
    }

    synchronized List<String> pendingRooms(JSONArray summaries) {
        List<String> pending = new ArrayList<>();
        for (int i = 0; i < summaries.length(); i++) {
            JSONObject summary = summaries.optJSONObject(i);
            if (!needs(summary)) continue;
            String id = summary.optString("id");
            if (id.equals(lastOpened)) pending.add(0, id);
            else pending.add(id);
        }
        return pending;
    }

    synchronized JSONObject read(String id) {
        if (!valid(id)) return null;
        lastOpened = id;
        if (!versions.containsKey(id)) return null;
        try {
            byte[] data = new AtomicFile(new File(directory, id)).readFully();
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            versions.remove(id);
            return null;
        }
    }

    synchronized void save(long access, JSONObject room) {
        if (access != accessGeneration) return;
        String id = room.optString("id");
        if (!valid(id) || !needs(room)) return;
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        AtomicFile file = new AtomicFile(new File(directory, id));
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(room.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
            versions.put(id, room.optInt("version"));
        } catch (IOException e) {
            if (out != null) file.failWrite(out);
        }
    }

    synchronized void forget(String id) {
        if (!valid(id)) return;
        ++listRequest;
        ++accessGeneration;
        versions.remove(id);
        new AtomicFile(new File(directory, id)).delete();
        if (rooms != null) {
            JSONArray remaining = new JSONArray();
            for (int i = 0; i < rooms.length(); i++) {
                JSONObject item = rooms.optJSONObject(i);
                if (!id.equals(item.optString("id"))) remaining.put(item);
            }
            rooms = remaining;
        }
    }
}
