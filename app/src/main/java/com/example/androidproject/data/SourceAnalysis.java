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
        start(context,source,query,false);
    }
    public static void start(Context context, SharedSource source, String query, boolean preview) {
        Context app = context.getApplicationContext();
        SourceRepository repo = new SourceRepository(app);
        if (!running.add(source.id)) return;
        try {
            source.status = "분석 중";
            source.error = "";
            repo.save(source);
        } catch (RuntimeException e) { running.remove(source.id); throw e; }
        IO.execute(() -> {
            try (RoomApi api = new RoomApi(app)) {
                String ocr = "";
                if (query.isEmpty() && (preview || !source.imageFile.isEmpty())) {
                    File file = preview ? PreviewPhoto.read(app,source.analysis.optString("previewImage")) :
                            new File(app.getFilesDir(), "shared/" + source.imageFile);
                    try (TextRecognizer reader = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build())) {
                        InputImage image = InputImage.fromFilePath(app, Uri.fromFile(file));
                        ocr = Tasks.await(reader.process(image)).getText();
                    } catch (Exception e) {
                        if (preview || source.text.trim().isEmpty()) throw new IllegalArgumentException("캡처 글자를 읽지 못했어요. 더 선명한 이미지나 상호를 입력해 주세요.");
                    } finally { if(preview)file.delete(); }
                    if(preview && ocr.trim().isEmpty())throw new IllegalArgumentException("사진에서 글자를 찾지 못했어요. 상호를 입력해 주세요.");
                }
                String name = new UserPrefs(app).getNickname();
                api.connectBlocking(name.isEmpty() ? "사용자" : name);
                String hint="";
                if(!query.isEmpty() && source.analysis!=null && source.analysis.optJSONArray("mentions")!=null){
                    org.json.JSONArray mentions=source.analysis.optJSONArray("mentions");
                    for(int i=0;i<mentions.length();i++){
                        JSONObject mention=mentions.optJSONObject(i);
                        if(query.equals(mention.optString("name"))) {hint=mention.optString("address");break;}
                    }
                }
                JSONObject result = api.requestBlocking("POST", "/v1/places/identify",
                        TeamCalls.body("text", limit(source.text,6000), "url", limit(source.url,2000),
                                "ocr", limit(ocr,6000), "query", query, "hintAddress", hint), null);
                SharedSource latest = repo.find(source.id);
                if (latest != null && latest.status.equals("분석 중")) {
                    if(!query.isEmpty() && latest.analysis!=null){
                        for(String field : new String[]{"previewText","previewImage","ocrText","mentions"})
                            if(latest.analysis.has(field))result.put(field,latest.analysis.get(field));
                    }
                    if(!ocr.isEmpty())result.put("ocrText",limit(ocr,6000));
                    latest.analysis = result;
                    latest.status = "확인 필요";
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

    private static String limit(String text, int length) {
        return text.substring(0, Math.min(text.length(), length));
    }
}
