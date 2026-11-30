package com.example.androidproject.data;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 보관함 데이터 출입구. 화면은 여기만 부른다.
 * TODO(API): 백엔드 보관함 조회 API가 준비되면 getMyPlaces() 내부를 서버 호출로 교체한다.
 */
public class PlaceRepository {
    /** 첫 실행처럼 데이터가 없는 상태를 시험하기 위한 스위치 (1차 검수용, 프로세스 동안만 유지) */
    private static boolean emptyForTest = false;
    private static final Object LOCK = new Object();
    private final SharedPreferences prefs;

    public PlaceRepository(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("place_front_local", Context.MODE_PRIVATE);
    }

    public List<Place> getMyPlaces() {
        synchronized (LOCK) { return emptyForTest ? Collections.emptyList() : readPlaces(); }
    }

    private List<Place> readPlaces() {
        List<Place> result = new ArrayList<>();
        boolean migrated = false;
        try {
            JSONArray array = new JSONArray(prefs.getString("places", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject p = array.getJSONObject(i);
                Place original = new Place(p.getString("id"), p.getString("name"), p.optString("branch"),
                        p.optString("region"), p.optString("address"), p.optString("category", "기타"),
                        p.optBoolean("want"), p.optBoolean("visited"), p.optString("source"),
                        p.optString("note"), p.optLong("savedAt"), p.optString("sourceId"),
                        readCoordinate(p, "latitude", "lat"),
                        readCoordinate(p, "longitude", "lng"), p.optString("providerCategory"));
                Place located = DummyData.fillSampleCoordinates(original);
                migrated |= located != original;
                result.add(located);
            }
        } catch (JSONException e) { throw new IllegalStateException("보관함을 읽지 못했어요. 저장된 자료는 유지돼요.", e); }
        if (migrated) writePlaces(result);
        Collections.sort(result, (a,b) -> Long.compare(b.savedAt, a.savedAt));
        return result;
    }

    public void save(Place place) {
        synchronized (LOCK) {
            List<Place> places = readPlaces();
            for (int i = places.size()-1; i >= 0; i--) if (places.get(i).id.equals(place.id)) places.remove(i);
            places.add(place); writePlaces(places); emptyForTest = false;
        }
    }
    /** Update only status flags on the latest stored record, preserving edits from other screens. */
    public Place updateStatuses(String id, boolean wantToGo, boolean visited) {
        synchronized (LOCK) {
            List<Place> places = readPlaces();
            for (int i = 0; i < places.size(); i++) if (places.get(i).id.equals(id)) {
                boolean previouslyVisited = places.get(i).visited;
                Place updated = places.get(i).withStatuses(wantToGo, visited);
                places.set(i, updated);
                SharedPreferences.Editor editor = prefs.edit();
                if (visited != previouslyVisited) editor.remove("auto-visited:" + id);
                writePlaces(places, editor);
                emptyForTest = false;
                return updated;
            }
            throw new IllegalStateException("보관함에 없는 장소예요.");
        }
    }

    /** A delayed lookup may only fill the same, still-unlocated card. Preserve concurrent edits to personal fields. */
    public boolean attachMissingLocation(Place requested, PlaceSearchResult match) {
        synchronized (LOCK) {
            Place current = find(requested.id);
            if (current == null || current.hasCoordinates() || !current.name.equals(requested.name)
                    || !current.branch.equals(requested.branch) || !current.address.equals(requested.address)) return false;
            save(current.withLocation(match.latitude, match.longitude));
            return true;
        }
    }

    /** Re-saving a search result preserves personal fields and existing source links. */
    public Place saveSearchResult(Place incoming) {
        synchronized (LOCK) {
            Place old = findSame(incoming.name, incoming.branch, incoming.address, "");
            Place saved = incoming;
            // A user may have edited the name/address of the card originally given this ID.
            // Never attach the old location to that edited card on a subsequent import.
            if (old == null && find(incoming.id) != null) saved = new Place(
                    java.util.UUID.randomUUID().toString(), incoming.name, incoming.branch,
                    incoming.region, incoming.address, incoming.category, incoming.wantToGo,
                    incoming.visited, incoming.source, incoming.sourceNote, incoming.savedAt,
                    incoming.sourceId, incoming.latitude, incoming.longitude, incoming.providerCategory);
            if (old != null) saved = new Place(old.id, old.name, old.branch, old.region, old.address,
                    old.category, old.wantToGo, old.visited, old.source, old.sourceNote, old.savedAt,
                    old.sourceId, incoming.latitude, incoming.longitude, incoming.providerCategory);
            save(saved);
            return saved;
        }
    }

    /** Keep personal edits and alternate sources when importing a room candidate. */
    public Place saveRoomCandidate(JSONObject candidate) {
        synchronized (LOCK) {
            List<Place> places = readPlaces();
            Place place = importCandidate(places, candidate, false);
            writePlaces(places);
            return place;
        }
    }

    public void applyVisit(JSONObject receipt, String userId) {
        synchronized (LOCK) {
            String key = "visit:" + userId + ":" + receipt.optString("roomId");
            int revision = receipt.optInt("revision", 1);
            if (prefs.getInt(key, 0) >= revision) return;
            List<Place> places = readPlaces();
            SharedPreferences.Editor editor = prefs.edit();
            // Keep the exact card linked at first import, even if the user later renames it.
            java.util.Set<String> linked = new java.util.HashSet<>();
            try {
                JSONObject previous = new JSONObject(prefs.getString(key + ":cards", "{}"));
                JSONObject next = new JSONObject();
                JSONArray selected = receipt.getJSONArray("places");
                for (int i = 0; i < selected.length(); i++) {
                    JSONObject item = selected.getJSONObject(i);
                    String candidate = item.getString("id");
                    String card = previous.optString(candidate);
                    if (card.isEmpty()) {
                        Place place = importCandidate(places, item, true);
                        card = place.id;
                        if (!place.visited) {
                            places.set(places.indexOf(place), place.withStatuses(place.wantToGo, true));
                            editor.putBoolean("auto-visited:" + card, true);
                        }
                    }
                    next.put(candidate, card);
                    linked.add(card);
                    java.util.Set<String> rooms = new java.util.HashSet<>(prefs.getStringSet("visited-in:" + card, Collections.emptySet()));
                    rooms.add(key); editor.putStringSet("visited-in:" + card, rooms);
                }
                for (java.util.Iterator<String> it = previous.keys(); it.hasNext();) {
                    String card = previous.getString(it.next());
                    if (linked.contains(card)) continue;
                    java.util.Set<String> rooms = new java.util.HashSet<>(prefs.getStringSet("visited-in:" + card, Collections.emptySet()));
                    rooms.remove(key); editor.putStringSet("visited-in:" + card, rooms);
                    if (rooms.isEmpty() && prefs.getBoolean("auto-visited:" + card, false)) {
                        for (int i=0; i<places.size(); i++) if (places.get(i).id.equals(card))
                            places.set(i, places.get(i).withStatuses(places.get(i).wantToGo, false));
                        editor.remove("auto-visited:" + card);
                    }
                }
                editor.putString(key + ":cards", next.toString());
            } catch (JSONException e) { throw new IllegalStateException("방문 기록을 읽지 못했어요.", e); }
            writePlaces(places, editor.putInt(key, revision));
        }
    }

    private Place importCandidate(List<Place> places, JSONObject c, boolean visit) {
        String name = c.optString("name"), address = c.optString("address");
        for (int i = 0; i < places.size(); i++) {
            Place existing = places.get(i);
            if (existing.displayName().equals(name) && existing.address.equals(address)) {
                return existing;
            }
        }
        String category = c.optString("category");
        String provider = c.optString("providerCategory");
        if (category.equals("식당")) category = "음식점";
        if (category.equals("전시")) category = "문화·전시";
        if (category.equals("야외")) category = "야외·관광";
        Place place = new Place(java.util.UUID.randomUUID().toString(), name, "", c.optString("region"), address,
                category, !visit, false, "공유 약속방", "", System.currentTimeMillis(), "",
                c.isNull("latitude") ? null : Double.valueOf(c.optDouble("latitude")),
                c.isNull("longitude") ? null : Double.valueOf(c.optDouble("longitude")), provider);
        places.add(place);
        return place;
    }

    public void delete(String id) {
        synchronized (LOCK) { List<Place> items = readPlaces();
            for (int i = items.size()-1; i >= 0; i--) if (items.get(i).id.equals(id)) items.remove(i);
            writePlaces(items); }
    }
    public Place find(String id) {
        synchronized (LOCK) { for (Place p : readPlaces()) if (p.id.equals(id)) return p; return null; }
    }
    /** Exact manually confirmed identity only; different branch/address stays separate. */
    public Place findSame(String name, String branch, String address, String exceptId) {
        synchronized (LOCK) {
            for (Place p : readPlaces()) if (!p.id.equals(exceptId) && p.name.equals(name)
                    && p.branch.equals(branch) && !address.isEmpty() && p.address.equals(address)) return p;
            return null;
        }
    }
    public void loadSamplePlaces() {
        synchronized (LOCK) {
            List<Place> items = readPlaces();
            for (Place sample : DummyData.places()) {
                boolean exists = false; for (Place p : items) if (p.id.equals(sample.id)) exists = true;
                if (!exists) items.add(sample);
            }
            writePlaces(items); emptyForTest = false;
        }
    }
    private static Double readCoordinate(JSONObject place, String key, String legacyKey) throws JSONException {
        if (!place.isNull(key)) return place.getDouble(key);
        if (!place.isNull(legacyKey)) return place.getDouble(legacyKey);
        return null;
    }

    private void writePlaces(List<Place> places) { writePlaces(places, prefs.edit()); }

    private void writePlaces(List<Place> places, SharedPreferences.Editor editor) {
        JSONArray array = new JSONArray();
        try {
            for (Place p : places) array.put(new JSONObject().put("id", p.id).put("name", p.name)
                    .put("branch", p.branch).put("region", p.region).put("address", p.address)
                    .put("category", p.category).put("want", p.wantToGo).put("visited", p.visited)
                    .put("source", p.source).put("note", p.sourceNote).put("savedAt", p.savedAt).put("sourceId", p.sourceId).put("latitude", p.latitude).put("longitude", p.longitude)
                    .put("providerCategory", p.providerCategory));
        } catch (JSONException e) { throw new IllegalStateException("장소 정보를 저장하지 못했어요.", e); }
        if (!editor.putString("places", array.toString()).commit())
            throw new IllegalStateException("저장 공간을 확인한 뒤 다시 시도해 주세요.");
    }

    public static boolean isEmptyForTest() { return emptyForTest; }

    public static void setEmptyForTest(boolean value) { emptyForTest = value; }
}
