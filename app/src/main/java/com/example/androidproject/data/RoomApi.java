package com.example.androidproject.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import com.example.androidproject.BuildConfig;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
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
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean closed;

    public RoomApi(Context context) {
        this(context, BuildConfig.PLACE_SEARCH_BASE_URL, "room_api_session");
    }
    // Package-private for isolated instrumentation sessions. Keep each test separate from user data.
    RoomApi(Context context, String base, String namespace) {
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
            if (base.equals(prefs.getString("base", "")) && !prefs.getString("token", "").isEmpty())
                return requestBlocking("GET", "/v1/me", null, null);
            JSONObject session=exchange("POST", "/v1/sessions", new JSONObject().put("nickname",nickname), "", null);
            if (!prefs.edit().putString("base",base).putString("token",session.getString("token"))
                    .putString("uid",session.getString("id")).commit())
                throw new IOException("사용자 연결을 기기에 저장하지 못했어요.");
            session.remove("token");
            return session;
        }
    }
    public String userId() { return prefs.getString("uid", ""); }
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
        return exchange(method,path,body,prefs.getString("token",""),requestId);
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
                        status==409?"방 내용이 바뀌었어요. 새로 불러온 뒤 다시 시도해 주세요.":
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
