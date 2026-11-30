package com.example.androidproject.data;

import android.content.Context;
import android.net.Uri;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import org.json.JSONObject;
import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SourceAnalysis {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Set<String> running = java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    public static boolean busy(String id) { return running.contains(id); }

    public static void start(Context context, SharedSource source, String query) {
        start(context,source,query,"","",false);
    }
    public static void start(Context context, SharedSource source, String query, String address,
                             String region, boolean preview) {
        Context app = context.getApplicationContext();
        SourceRepository repo = new SourceRepository(app);
        if (!running.add(source.id)) return;
        try {
            source.searchQuery = query;
            source.status = "분석 중";
            source.error = "";
            repo.save(source);
        } catch (RuntimeException e) { running.remove(source.id); throw e; }
        IO.execute(() -> {
            try (RoomApi api = new RoomApi(app)) {
                String ocr = "";
                PhotoAddress photo = null;
                if (query.isEmpty() && (preview || !source.imageFile.isEmpty())) {
                    File file = preview ? PreviewPhoto.read(app,source.analysis.optString("previewImage")) :
                            new File(app.getFilesDir(), "shared/" + source.imageFile);
                    try (TextRecognizer reader = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build())) {
                        InputImage image = InputImage.fromFilePath(app, Uri.fromFile(file));
                        com.google.mlkit.vision.text.Text full = Tasks.await(reader.process(image));
                        ocr = full.getText();
                        if (preview || source.text.trim().isEmpty() || source.text.trim().equals(source.url))
                            photo = PhotoAddress.read(reader, image, full);
                    } catch (Exception e) {
                        if (ocr.trim().isEmpty() && (preview || source.text.trim().isEmpty())) throw new IllegalArgumentException("캡처 글자를 읽지 못했어요. 더 선명한 이미지나 상호를 입력해 주세요.");
                    } finally { if(preview)file.delete(); }
                    if(preview && ocr.trim().isEmpty())throw new IllegalArgumentException("사진에서 글자를 찾지 못했어요. 상호를 입력해 주세요.");
                }
                // 캡처·카드뉴스에서 상호와 주소를 둘 다 또렷하게 읽었으면 그걸로 콕 집어 검색한다
                // (OCR 전체를 넘기면 서버가 엉뚱한 글자로 검색해 다른 가게가 나오는 경우가 있었음: 동명 양과자점 → 샤통에플레르)
                String sendQuery = query, sendAddress = address;
                if (query.isEmpty() && !ocr.trim().isEmpty()) {
                    ShareTextParser.Guess read = ShareTextParser.parseOcr(ocr);
                    // 📍·따옴표처럼 상호 표시가 있을 때만 콕 집어 검색. 아니면 서버가 글 전체로 판단 (주소 힌트만 보탬)
                    if (read.sureName && !read.address.isEmpty()) { sendQuery = read.name; sendAddress = read.address; }
                }
                JSONObject result;
                String offline = "";
                try {
                    if (photo != null) {
                        result = photo.lookup(ocr, new PlaceSearchClient());
                    } else {
                        String name = new UserPrefs(app).getNickname();
                        api.connectBlocking(name.isEmpty() ? "사용자" : name);
                        result = api.requestBlocking("POST", "/v1/places/identify",
                                TeamCalls.body("text", limit(source.text,6000), "url", limit(instagramPost(source.url),2000),
                                        "ocr", limit(ShareTextParser.cleanOcr(ocr),6000), "query", sendQuery, "hintAddress", sendAddress,
                                        "hintRegion", region), null);
                    }
                } catch (Exception serverDown) {
                    // 서버가 꺼져 있어도 폰에서 읽은 캡처 글자는 버리지 않는다 → 화면에서 상호·주소를 추정해 채운다
                    if (ocr.trim().isEmpty()) throw serverDown;
                    result = new JSONObject().put("state", "local");
                    offline = "서버에 연결하지 못해서 캡처 글자만 읽었어요. 찾은 상호·주소가 맞는지 확인해 주세요.";
                }
                SharedSource latest = repo.find(source.id);
                if (latest != null && latest.status.equals("분석 중")) {
                    // 콕 집어 검색(query)이면 서버가 미리보기를 다시 안 받아서, 전에 받은 미리보기 글·사진을 그대로 남긴다
                    // (안 그러면 '미리보기 사진에서 다시 찾기' 버튼이 사라짐)
                    if(latest.analysis!=null){
                        for(String field : new String[]{"previewText","previewImage","ocrText","mentions"})
                            if(latest.analysis.has(field) && result.optString(field).isEmpty() && result.optJSONArray(field)==null)
                                result.put(field,latest.analysis.get(field));
                    }
                    if (ocr.isEmpty() && !query.isEmpty() && latest.analysis != null && latest.analysis.has("ocrAddress"))
                        result.put("ocrAddress", latest.analysis.optString("ocrAddress")).put("ocrName", latest.analysis.optString("ocrName"));
                    if (photo != null) result.put("ocrAddress", photo.address).put("ocrName", photo.name);
                    if(!ocr.isEmpty())result.put("ocrText",limit(ocr,6000));
                    latest.analysis = result;
                    latest.status = "확인 필요";
                    latest.error = offline;
                    repo.save(latest);
                }
            } catch (Exception e) {
                SharedSource latest = repo.find(source.id);
                if (latest != null && latest.status.equals("분석 중")) {
                    latest.status = "분석 실패";
                    latest.error = e instanceof IllegalArgumentException ? e.getMessage() : TeamCalls.message(e);
                    repo.save(latest);
                }
            } finally { running.remove(source.id); }
        });
    }

    private static final java.util.regex.Pattern IG_POST = java.util.regex.Pattern.compile(
            "https?://(?:www\\.)?instagram\\.com/(?:[A-Za-z0-9._]{1,30}/)?(?:p|reel|reels)/([A-Za-z0-9_-]{5,32})");

    /**
     * 서버는 instagram.com/p/ID/ 모양만 받는다. 계정 이름이 낀 링크(/seoulhotple/p/ID/?img_index=1)나
     * 릴스(/reel/ID/)는 서버가 열어 보지도 않고 버려서, 보내기 전에 /p/ID/ 로 바꾼다.
     */
    static String instagramPost(String url) {
        if (url == null) return "";
        java.util.regex.Matcher m = IG_POST.matcher(url);
        return m.find() ? "https://www.instagram.com/p/" + m.group(1) + "/" : url;
    }

    private static String limit(String text, int length) {
        return text.substring(0, Math.min(text.length(), length));
    }
}
