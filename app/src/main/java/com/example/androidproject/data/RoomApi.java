package com.example.androidproject.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import com.example.androidproject.BuildConfig;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shared REST boundary. The team build uses this boundary for shared rooms.
 * No NAVER secret or private archive note is sent. Call close() when the owning component ends.
 */
public final class RoomApi implements AutoCloseable {
    public interface Callback {
        void success(JSONObject result);
        void failure(Exception error);
    }
    public static final class ApiException extends IOException {
        public final int status;
        public final String code;
        ApiException(int status, String code, String message) { super(message); this.status=status; this.code=code; }
    }
    private final String base;
    private final Context context;
    private final boolean cacheRooms;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean closed;

    public RoomApi(Context context) {
        this(context, BuildConfig.PLACE_SEARCH_BASE_URL, "room_api_session", true);
    }
    // Package-private for isolated instrumentation sessions. Keep each test separate from user data.
    RoomApi(Context context, String base, String namespace) {
        this(context, base, namespace, false);
    }
    private RoomApi(Context context, String base, String namespace, boolean cacheRooms) {
        this.context = context.getApplicationContext();
        this.cacheRooms = cacheRooms;
        this.base=base.replaceAll("/+$", "");
        this.prefs=context.getApplicationContext().getSharedPreferences(namespace, Context.MODE_PRIVATE);
    }

    /** Call once after nickname entry. A stored session is verified; 401 never silently creates a new UID. */
    public void connect(String nickname, Callback callback) {
        submit(() -> connectBlocking(nickname), callback);
    }
    private static final Object SESSION_LOCK = new Object();
    JSONObject connectBlocking(String nickname) throws Exception {
        synchronized (SESSION_LOCK) {
            if (!base.equals(prefs.getString("base", "")) || prefs.getString("token", "").isEmpty()) {
                JSONObject session = exchange("POST", "/v1/sessions", new JSONObject().put("nickname", nickname), "", null);
                if (cacheRooms) {
                    SharedPreferences lobby = context.getSharedPreferences("team_rooms_cache", Context.MODE_PRIVATE);
                    if (!lobby.contains("scope") && lobby.contains("rooms")) lobby.edit().clear().apply();
                }
                if (!prefs.edit().putString("base",base).putString("token",session.getString("token"))
                        .putString("uid",session.getString("id")).remove("refreshToken").remove("enrollKey")
                        .remove("refreshExpiresAt").remove("enrollRetryAt").commit())
                    throw new IOException("사용자 연결을 기기에 저장하지 못했어요.");
            }
        }
        return requestBlocking("GET", "/v1/me", null, null);
    }

    private void checkIdentity(String uid) throws IOException {
        if (uid.isEmpty() || !uid.equals(userId()) || !base.equals(prefs.getString("base", "")))
            throw new ApiException(401, "UNAUTHORIZED", "사용자 연결을 다시 확인해 주세요.");
    }

    private void enrollRecovery(String uid) throws Exception {
        long now = System.currentTimeMillis();
        synchronized (SESSION_LOCK) {
            checkIdentity(uid);
            if (prefs.getLong("refreshExpiresAt", 0) > now || prefs.getLong("enrollRetryAt", 0) > now) return;
            String secret = prefs.getString("refreshToken", "");
            if (secret.isEmpty()) {
                byte[] random = new byte[32];
                new SecureRandom().nextBytes(random);
                secret = "rf_" + Base64.encodeToString(random, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            }
            String key = prefs.getString("enrollKey", "");
            if (key.isEmpty()) key = newRequestId();
            // Persist both before sending so a lost response or process restart can be retried.
            if (!prefs.edit().putString("refreshToken", secret).putString("enrollKey", key).commit())
                throw new IOException("기기 복구 정보를 저장하지 못했어요.");
            try {
                JSONObject reg = exchange("PUT", "/v1/session", new JSONObject().put("refreshToken", secret),
                        prefs.getString("token", ""), key);
                if (!prefs.edit().putLong("refreshExpiresAt",reg.getLong("refreshExpiresAt"))
                        .remove("enrollKey").remove("enrollRetryAt").commit())
                    throw new IOException("기기 등록 결과를 저장하지 못했어요.");
            } catch (ApiException e) {
                if (BuildConfig.DEBUG) Log.d("RoomSession", "Recovery enrollment: HTTP " + e.status + " " + e.code);
                if (e.status == 409 && "RECOVERY_CONFLICT".equals(e.code)) {
                    // The server rejected this recovery secret. Keep using the current access token and UID.
                    prefs.edit().remove("refreshToken").remove("enrollKey")
                            .putLong("enrollRetryAt", now + java.util.concurrent.TimeUnit.DAYS.toMillis(1)).apply();
                } else if (e.status == 409 && "IDEMPOTENCY_CONFLICT".equals(e.code)) {
                    // Retry enrollment with the same secret and a fresh request ID on a later request.
                    prefs.edit().remove("enrollKey").putLong("enrollRetryAt", now + 60000L).apply();
                } else if (e.status == 404 || e.status == 405) {
                    // Older workers can still serve normal requests during a rolling deployment.
                    prefs.edit().putLong("enrollRetryAt", now + 60000L).apply();
                } else {
                    throw e;
                }
            }
        }
    }

    private String recover(String uid, String failedToken) throws Exception {
        synchronized (SESSION_LOCK) {
            checkIdentity(uid);
            String current = prefs.getString("token", "");
            if (!current.equals(failedToken)) return current;
            String secret = prefs.getString("refreshToken", "");
            if (secret.isEmpty()) throw new ApiException(401,"REFRESH_UNAUTHORIZED","이 기기의 인증을 복구하지 못했어요.");
            JSONObject session = exchange("POST", "/v1/session", null, secret, null);
            if (!uid.equals(session.getString("id"))) throw new IOException("복구한 사용자 정보를 확인하지 못했어요.");
            String token = session.getString("token");
            if (!prefs.edit().putString("token", token).commit()) throw new IOException("사용자 연결을 저장하지 못했어요.");
            return token;
        }
    }
    public String userId() { return prefs.getString("uid", ""); }
    private RoomPreviews previews() {
        String user = userId();
        if (!cacheRooms || user.isEmpty() || !base.equals(prefs.getString("base", ""))) return null;
        return RoomPreviews.forUser(context, base, user);
    }
    public JSONArray cachedRooms() {
        RoomPreviews cache = previews();
        return cache == null ? null : cache.rooms();
    }
    public void readCachedRoom(String id, Callback callback) {
        submit(() -> {
            RoomPreviews cache = previews();
            return cache == null ? null : cache.read(id);
        }, callback);
    }

    /** A single sequential pass. Pausing the archive prevents the next room request. */
    void refreshRoomFeed(long nextPollAt, Runnable onList, Callback callback) {
        submit(() -> {
            JSONObject result = requestBlocking("GET", "/v1/rooms", null, null);
            JSONArray rooms = result.getJSONArray("items");
            main.post(() -> { if (!closed) onList.run(); });
            RoomPreviews cache = previews();
            if (cache == null) return result;
            for (String id : cache.pendingRooms(rooms)) {
                if (closed) break;
                try {
                    requestBlocking("GET", "/v1/rooms/" + id, null, null);
                } catch (ApiException error) {
                    if (error.status != 404) throw error;
                }
                if (SystemClock.elapsedRealtime() >= nextPollAt) break;
            }
            return result;
        }, callback);
    }

    public static String newRequestId() { return UUID.randomUUID().toString(); }

    /** Keep requestId and body unchanged when retrying a mutation after timeout. GET needs neither. */
    public void request(String method, String path, JSONObject body, String requestId, Callback callback) {
        final JSONObject copy;
        try { copy=body==null?null:new JSONObject(body.toString()); }
        catch(Exception e) { callback.failure(e); return; }
        submit(() -> requestBlocking(method,path,copy,requestId), callback);
    }
    synchronized JSONObject requestBlocking(String method,String path,JSONObject body,String requestId) throws Exception {
        if (!base.equals(prefs.getString("base", "")) || prefs.getString("token", "").isEmpty())
            throw new ApiException(401,"UNAUTHORIZED","먼저 사용자 연결을 완료해 주세요.");
        RoomPreviews cache = previews();
        boolean list = cache != null && method.equals("GET") && path.equals("/v1/rooms");
        long request = list ? cache.beginList() : 0;
        long access = cache == null ? 0 : cache.accessGeneration();
        String roomPrefix = "/v1/rooms/";
        try {
            String uid = userId();
            String token = prefs.getString("token", "");
            JSONObject result;
            try {
                enrollRecovery(uid);
                result = exchange(method, path, body, token, requestId);
            } catch (ApiException e) {
                if (e.status != 401) throw e;
                result = exchange(method, path, body, recover(uid, token), requestId);
            }
            if (result.optBoolean("revoked")) {
                synchronized (SESSION_LOCK) {
                    if (uid.equals(userId()) && base.equals(prefs.getString("base","")))
                        prefs.edit().remove("refreshToken").remove("enrollKey").remove("refreshExpiresAt").remove("enrollRetryAt").apply();
                }
            }
            if (cache != null) {
                if (list) cache.updateRooms(request, result.optJSONArray("items"));
                else if (result.optBoolean("revoked")) cache.invalidate();
                else if (result.has("candidates") && result.has("messages") && result.has("members"))
                    cache.save(access, result);
                else if (result.optBoolean("left") && path.endsWith("/leave"))
                    cache.forget(path.substring(roomPrefix.length(), path.length() - "/leave".length()));
            }
            return result;
        } catch (ApiException error) {
            if (cache != null) {
                if (error.status == 401 || error.code.equals("TEAM_ONLY")) cache.invalidate();
                else if (method.equals("GET") && path.startsWith(roomPrefix) && (error.status == 404 || error.status == 403)) {
                    Uri endpoint = Uri.parse(path);
                    if (endpoint.getPathSegments().size() == 3) cache.forget(endpoint.getLastPathSegment());
                }
            }
            throw error;
        }
    }
    private interface Task { JSONObject run() throws Exception; }
    private void submit(Task task,Callback callback) {
        if(closed) throw new IllegalStateException("Client closed");
        worker.execute(() -> {
            try { JSONObject result=task.run();main.post(() -> { if(!closed) callback.success(result); }); }
            catch(Exception error) { main.post(() -> { if(!closed) callback.failure(error); }); }
        });
    }
    private JSONObject exchange(String method,String path,JSONObject body,String token,String requestId) throws Exception {
        if(Looper.myLooper()==Looper.getMainLooper()) throw new IllegalStateException("Use asynchronous request on the UI thread");
        Uri endpoint=Uri.parse(base);
        boolean local=BuildConfig.DEBUG && "http".equals(endpoint.getScheme()) &&
                ("10.0.2.2".equals(endpoint.getHost()) || "127.0.0.1".equals(endpoint.getHost()) || "localhost".equals(endpoint.getHost()));
        if(!"https".equals(endpoint.getScheme()) && !local) throw new IOException("서버 주소를 확인해 주세요.");
        if(!path.startsWith("/v1/") || path.contains("..") || path.contains("#")) throw new IOException("잘못된 API 경로예요.");
        HttpURLConnection conn=(HttpURLConnection)new URL(base+path).openConnection();
        conn.setRequestMethod(method);conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(5000);conn.setReadTimeout(BuildConfig.TEAM_MODE ? 60000 : 15000);
        conn.setRequestProperty("Accept","application/json");
        if (BuildConfig.TEAM_MODE && base.equals(BuildConfig.PLACE_SEARCH_BASE_URL) && !BuildConfig.MOA_TEAM_KEY.isEmpty())
            conn.setRequestProperty("X-Moa-Team-Key", BuildConfig.MOA_TEAM_KEY);
        if(!token.isEmpty()) conn.setRequestProperty("Authorization","Bearer "+token);
        if(requestId!=null) conn.setRequestProperty("Idempotency-Key",requestId);
        try {
            if(body!=null) {
                byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
                if(bytes.length>65536) throw new IOException("요청 내용이 너무 길어요.");
                conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(bytes.length);
                try(java.io.OutputStream out=conn.getOutputStream()){out.write(bytes);}
            }
            int status=conn.getResponseCode();
            JSONObject result;
            try(InputStream in=status<400?conn.getInputStream():conn.getErrorStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                if(in==null) throw new IOException("서버 응답을 받지 못했어요.");
                byte[] buf=new byte[4096];int count;
                while((count=in.read(buf))!=-1) {
                    out.write(buf,0,count);
                    if(out.size()>2*1024*1024) throw new IOException("서버 응답이 너무 커요.");
                }
                result=new JSONObject(out.toString("UTF-8"));
            }
            if(status>=400) {
                JSONObject error=result.optJSONObject("error");
                String code=error==null?"SERVER_ERROR":error.optString("code","SERVER_ERROR");
                String message=status==401?"사용자 인증이 만료됐어요. 연결 상태를 확인해 주세요.":
                        status==403?"이 작업을 할 권한이 없어요.":status==429?"잠시 후 다시 시도해 주세요.":"요청을 처리하지 못했어요. 입력과 연결을 확인해 주세요.";
                throw new ApiException(status,code,message);
            }
            return result;
        } finally {conn.disconnect();}
    }
    /** Public place fields only; intentionally excludes sourceNote, sourceId, wantToGo and visited. */
    public static JSONObject candidateBody(Place place) throws Exception {
        JSONObject body=new JSONObject().put("name",place.displayName()).put("address",place.address)
                .put("category",place.category).put("region",place.region).put("source",place.source)
                .put("providerCategory",place.providerCategory);
        if(place.hasCoordinates()) body.put("latitude",place.latitude).put("longitude",place.longitude);
        return body;
    }
    @Override public void close(){closed=true;worker.shutdownNow();}
}
