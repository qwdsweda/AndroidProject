package com.example.androidproject.data;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognizer;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A photographed street address is evidence even when a sign or shop name is illegible. */
final class PhotoAddress {
    private static final String AREA = "(?:(서울(?:특별시)?|부산(?:광역시)?|대구(?:광역시)?|인천(?:광역시)?|광주(?:광역시)?|대전(?:광역시)?|울산(?:광역시)?|경기도?|전북(?:특별자치도)?|전남|경북|경남|충북|충남|강원(?:특별자치도)?|제주(?:특별자치도)?|경상[남북]도|전라[남북]도|충청[남북]도)\\s*)?"
            + "([가-힣]{1,8}?(?:시|군|구))\\s*";
    private static final Pattern LOCALITY = Pattern.compile("^(?:📍\\s*|주소\\s*[:：]\\s*)?" + AREA);
    private static final Pattern STREET = Pattern.compile("^([가-힣0-9·]+(?:대로|로|길))\\s*([1-9][0-9]*(?:-[0-9]+)?)(?![0-9-])");
    private static final Pattern PHONE = Pattern.compile("(?<![0-9-])(?:0[0-9]{1,2}-)?[2-9][0-9]{2,3}-[0-9]{4}(?![0-9-])");
    private static final Pattern INFO = Pattern.compile(".*(?:주차|매장|매주|영업|휴무|요일|길찾기|거리뷰|내비|리뷰|공유|주소|[0-9]\\s*:\\s*[0-9]).*");

    final String address;
    final String district;
    String name;
    private PhotoAddress(String address, String district, String name) {
        this.address = address;
        this.district = district;
        this.name = name;
    }

    static PhotoAddress parse(String line) {
        String prefix = line.split("[/|]", 2)[0].trim();
        Matcher area = LOCALITY.matcher(prefix);
        if (!area.find()) return null;
        String rest = prefix.substring(area.end()).trim();
        Matcher street = STREET.matcher(rest);
        if (!street.find()) return null;
        // An OCR error such as 로0일8 or 로00길 must not turn into a plausible building number.
        if (street.group(1).matches(".*(?:로|길)0[0-9]+.*")) return null;
        String province = area.group(1) == null ? "" : area.group(1) + " ";
        String address = province + area.group(2) + " " + street.group(1) + " " + street.group(2);
        String tail = rest.substring(street.end()).trim();
        String name = tail.matches("[가-힣][가-힣A-Za-z0-9 ]{1,19}") && !INFO.matcher(tail).matches()
                && !tail.matches("^(?:층|호|번지|지하|지도|복사|상세|보기|전화|영업).*") ? tail : "";
        return new PhotoAddress(address, area.group(2), name);
    }

    static PhotoAddress read(TextRecognizer reader, InputImage image, Text full) throws Exception {
        Text.Line row = null;
        String previous = "", heading = "";
        for (Text.TextBlock block : full.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                String value = line.getText().trim();
                if (LOCALITY.matcher(value).find() && value.matches(".*(?:로|길).*?[0-9].*")) {
                    if (row != null) return null; // Let the existing multi-place analysis handle lists.
                    row = line;
                    heading = previous;
                }
                previous = value;
            }
        }
        if (row == null) return null;
        PhotoAddress original = parse(row.getText());
        PhotoAddress best = original;
        Bitmap bitmap = image.getBitmapInternal();
        Rect box = row.getBoundingBox();
        if (bitmap != null && image.getRotationDegrees() == 0 && box != null) {
            int top = bitmap.getHeight() * 2 / 3;
            if (box.top >= top && (long) bitmap.getWidth() * (bitmap.getHeight() - top) <= 4000000L) {
                Bitmap bottom = Bitmap.createBitmap(bitmap, 0, top, bitmap.getWidth(), bitmap.getHeight() - top);
                try {
                    Text footer = Tasks.await(reader.process(InputImage.fromBitmap(bottom, 0)));
                    for (Text.TextBlock block : footer.getTextBlocks()) for (Text.Line line : block.getLines()) {
                        Rect bounds = line.getBoundingBox();
                        if (bounds == null || Math.abs(bounds.centerY() + top - box.centerY()) > box.height()) continue;
                        PhotoAddress candidate = parse(line.getText());
                        if (candidate != null) best = candidate;
                    }
                } finally { bottom.recycle(); }
            }
            if (best == null) {
                Rect crop = new Rect(box);
                int pad = box.height() / 2;
                crop.inset(-pad, -pad);
                if (crop.intersect(0, 0, bitmap.getWidth(), bitmap.getHeight()) && (long) crop.width() * crop.height() <= 1000000L) {
                    // Small white outlined lettering on photos becomes dark text on plain paper.
                    int w = crop.width(), h = crop.height();
                    int[] pixels = new int[w * h];
                    bitmap.getPixels(pixels, 0, w, crop.left, crop.top, w, h);
                    for (int i = 0; i < pixels.length; i++) {
                        int p = pixels[i];
                        pixels[i] = Math.min(Color.red(p), Math.min(Color.green(p), Color.blue(p))) >= 220 ? Color.BLACK : Color.WHITE;
                    }
                    Bitmap mask = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
                    try {
                        Text label = Tasks.await(reader.process(InputImage.fromBitmap(mask, 0)));
                        for (String line : label.getText().split("\\n")) {
                            best = parse(line);
                            if (best != null) break;
                        }
                    } finally { mask.recycle(); }
                }
            }
        }
        if (best != null && best.name.isEmpty()) {
            ShareTextParser.Guess guess = ShareTextParser.parseOcr(full.getText());
            if (original != null && !original.name.isEmpty()) best.name = original.name;
            else if (guess.sureName) best.name = guess.name;
            else if (heading.matches("[가-힣A-Za-z0-9 '’‘“”\\\"-]{2,35}") && heading.matches(".*[가-힣].*")
                    && !INFO.matcher(heading).matches() && !LOCALITY.matcher(heading).find()) {
                best.name = heading.replaceAll("['’‘“”\\\"]", " ").replaceAll("\\s+", " ").trim();
            }
        }
        return best;
    }

    JSONObject lookup(String raw, PlaceSearchClient search) throws Exception {
        Map<String, JSONObject> matches = new LinkedHashMap<>();
        String term = name.isEmpty() ? address : district + " " + name;
        collect(search, term, matches);
        if (matches.isEmpty() && name.isEmpty()) {
            // Several signs can appear in the same photo. Only businesses at the printed address qualify.
            Set<String> numbers = new LinkedHashSet<>();
            Matcher phone = PHONE.matcher(raw);
            while (phone.find() && numbers.size() < 3) numbers.add(phone.group());
            for (String number : numbers) collect(search, district + " " + number, matches);
        }
        JSONArray items = new JSONArray();
        for (JSONObject match : matches.values()) items.put(match);
        return new JSONObject().put("state", items.length() == 0 ? "local" : "review")
                .put("items", items).put("queries", new JSONArray().put(term));
    }

    private void collect(PlaceSearchClient search, String term, Map<String, JSONObject> matches) throws Exception {
        for (PlaceSearchResult item : search.search(term)) {
            if (item.atAddress(address)) matches.put(item.name + "\n" + item.address, item.toJson());
        }
    }
}
