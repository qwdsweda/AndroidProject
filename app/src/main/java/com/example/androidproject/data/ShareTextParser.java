package com.example.androidproject.data;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 공유 글에서 상호·주소를 미리 찾아 채운다 (네이버 지도·카카오맵 공유 글, 인스타 캡션의 📍 줄).
 * 서버 분석이 아니라 글자 규칙만 쓰므로, 찾은 값은 사용자가 장소 확인 화면에서 꼭 확인한다.
 * 안드로이드 API를 쓰지 않아 JVM에서 바로 시험할 수 있다.
 */
public final class ShareTextParser {
    private ShareTextParser() {}

    public static final class Guess {
        public String name = "", address = "", region = "", category = "";
        /** 📍 나 따옴표처럼 '이게 상호'라는 표시가 있어서 믿을 만한 이름인지 */
        public boolean sureName;
        public boolean found() { return !name.isEmpty() || !address.isEmpty(); }
    }

    private static final String PROVINCES =
            "서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주"
            + "|서울시|부산시|대구시|인천시|대전시|울산시|세종시|제주도|서울특별시|부산광역시|대구광역시|인천광역시|광주광역시|대전광역시|울산광역시|세종특별자치시"
            + "|경기도|강원도|강원특별자치도|충청북도|충청남도|전라북도|전북특별자치도|전라남도|경상북도|경상남도|제주특별자치도";
    /** 시·도로 시작하거나, '○○구 ○○로 12' 처럼 생긴 줄 */
    private static final Pattern ADDRESS = Pattern.compile(
            "((?:" + PROVINCES + ")\\s+[가-힣0-9]+(?:시|군|구)[^\\n]*)"
            + "|([가-힣]+(?:시|군|구)\\s+[가-힣0-9.]+(?:로|길|동|읍|면)\\s*[0-9][^\\n]*)");
    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final Pattern TAG = Pattern.compile("^\\[[^\\]]{1,20}\\]\\s*");

    public static Guess parse(String text) {
        Guess g = new Guess();
        if (text == null) return g;
        List<String> lines = new ArrayList<>();
        for (String raw : text.replace("\r", "").split("\n")) {
            String line = URL.matcher(raw).replaceAll("").trim();
            if (!line.isEmpty()) lines.add(line);
        }
        // 1) 주소: 처음 나오는 주소 모양의 줄
        int addressLine = -1;
        String beforeAddress = "";
        for (int i = 0; i < lines.size() && addressLine < 0; i++) {
            String line = lines.get(i).replace("📍", " ").trim();
            Matcher m = ADDRESS.matcher(line);
            if (m.find()) {
                g.address = address(m.group()); addressLine = i;
                // 구글 지도: '대림창고 · 대한민국 서울특별시 …' 처럼 한 줄에 상호와 주소가 같이 온다
                beforeAddress = line.substring(0, m.start()).replace("대한민국", "").replaceAll("[\\s·,|\\-]+$", "").trim();
            }
        }
        if (beforeAddress.length() > 0 && beforeAddress.length() <= 30 && !isAppName(beforeAddress)) g.name = cut(clean(beforeAddress));
        // 2) 상호: 📍 뒤의 글자 → 없으면 [네이버 지도] 같은 머리표를 뗀 첫 줄 (주소 줄·해시태그·긴 문장 제외)
        for (String line : lines) {
            int pin = line.indexOf("📍");
            if (pin < 0) continue;
            String after = clean(line.substring(pin + "📍".length()));
            if (!after.isEmpty() && !ADDRESS.matcher(after).lookingAt()) { g.name = cut(after); break; }
        }
        if (g.name.isEmpty()) {
            for (int i = 0; i < lines.size(); i++) {
                if (i == addressLine) continue;
                if (lines.get(i).startsWith("대한민국")) continue;
                String line = clean(TAG.matcher(lines.get(i)).replaceFirst(""));
                if (line.isEmpty() || line.startsWith("#") || isAppName(line)) continue;
                if (line.length() > 30 || line.contains("공유") || ADDRESS.matcher(line).find()) continue;
                g.name = cut(line); break;
            }
        }
        if (!g.address.isEmpty()) {
            String[] parts = g.address.split("\\s+");
            if (parts.length >= 2) g.region = shortProvince(parts[0]) + " " + parts[1];
        }
        // 네이버·구글·다음 검색 결과 링크: 주소창의 검색어가 곧 상호 (예: search.naver.com/…?query=돗가비화로)
        if (g.name.isEmpty()) g.name = cut(searchQuery(text));
        g.category = category(text);
        return g;
    }

    private static final Pattern SEARCH_URL = Pattern.compile(
            "https?://(?:m\\.)?(?:search\\.naver\\.com|(?:www\\.)?google\\.[a-z.]+/search|m?\\.?search\\.daum\\.net)\\S*?[?&](?:query|q)=([^&\\s#]+)");

    /** 공유 글 안의 검색 결과 링크에서 검색어를 꺼낸다. 없으면 빈 문자열 */
    public static String searchQuery(String text) {
        if (text == null) return "";
        Matcher m = SEARCH_URL.matcher(text);
        if (!m.find()) return "";
        try {
            String q = java.net.URLDecoder.decode(m.group(1), "UTF-8").trim();
            return q.length() > 40 ? "" : q;
        } catch (Exception e) { return ""; }
    }

    public static Guess parseSource(String text, org.json.JSONObject analysis) {
        // 서버가 후보를 준 경우만 서버 결과를 쓴다. 서버가 '못 찾음'이면 공유 글·캡처 글자로라도 추정한다
        // (네이버 지도 공유 글에는 상호·주소가 들어 있는데, 서버가 못 찾으면 버려지던 문제)
        if (analysis != null) {
            org.json.JSONArray items = analysis.optJSONArray("items");
            if (items != null && items.length() > 0) return new Guess();
            if (!analysis.optString("ocrAddress").isEmpty()) {
                Guess photo = new Guess();
                photo.name = analysis.optString("ocrName");
                photo.address = analysis.optString("ocrAddress");
                photo.category = category(analysis.optString("ocrText"));
                return photo;
            }
        }
        Guess shared = parse(text);
        if (analysis == null || !shared.address.isEmpty()) return shared;
        Guess fallback = shared.found() ? shared : parseOcr(analysis.optString("ocrText"));
        org.json.JSONArray mentions = analysis.optJSONArray("mentions");
        if (!fallback.address.isEmpty() || (mentions != null && mentions.length() > 1)) return fallback;
        Guess caption = parseCaption(analysis.optString("previewText"));
        if (!fallback.found() || (caption.sureName && caption.name.equals(fallback.name))) return caption;
        return fallback;
    }

    // 미리보기 제목과 설명에 같은 캡션이 반복돼도 주소 하나로 취급한다.
    private static final Pattern CAPTION_ADDRESS = Pattern.compile(
            "^(?:📍\\s*)?(?:(?:주소|위치)\\s*[:：]\\s*)?[(（]?\\s*"
            + "((?:(?:" + PROVINCES + ")\\s+)?(?:[가-힣0-9·.]+(?:시|군|구|읍|면|동)\\s+)*"
            + "[가-힣A-Za-z0-9·.]+(?:대로|로|길|동|리)\\s+(?:산\\s*)?[0-9]+(?:-[0-9]+)?"
            + "(?:\\s+(?:지하\\s*[0-9]+층?|[Bb][0-9]+층?|[0-9]+[층호]|[A-Za-z0-9]+동))*)"
            + "(?=\\s|[)）'’\"”.,]|$)");
    private static final Pattern CAPTION_ALIAS = Pattern.compile(
            "(?<=[가-힣0-9)])\\s+[l|｜]\\s+[A-Za-z][A-Za-z0-9 .&'’-]*?(?:\\s+[l|｜])?$");

    private static Guess parseCaption(String caption) {
        Guess result = new Guess();
        String previous = "";
        for (String raw : caption.split("\\r?\\n")) {
            String line = suggestedName(raw.trim());
            if (line.isEmpty()) continue;
            Matcher location = CAPTION_ADDRESS.matcher(line);
            if (location.find()) {
                String found = location.group(1).replaceAll("\\s+", " ");
                boolean pinnedShop = previous.startsWith("📍") && !CAPTION_ADDRESS.matcher(previous).find();
                // '선착순으로 10명' 같은 본문 문장을 주소로 채우지 않는다.
                if (pinnedShop || line.startsWith("📍") || line.startsWith("주소")
                        || line.startsWith("위치") || ADDRESS.matcher(found).lookingAt()) {
                    if (!result.address.isEmpty() && !result.address.equals(found)) return new Guess();
                    result.address = found;
                    if (pinnedShop) {
                        String name = suggestedName(CAPTION_ALIAS.matcher(clean(previous.substring("📍".length()))).replaceFirst(""));
                        if (!result.name.isEmpty() && !result.name.equals(name)) return new Guess();
                        result.name = name;
                    }
                }
            }
            previous = line;
        }
        if (result.address.isEmpty()) return result;
        result.sureName = !result.name.isEmpty();
        String[] parts = result.address.split(" ");
        if (parts.length >= 2 && parts[0].matches(PROVINCES)) result.region = shortProvince(parts[0]) + " " + parts[1];
        result.category = category(caption);
        return result;
    }

    private static final Pattern UI_WORDS = Pattern.compile(
            ".*(팔로우|팔로잉|좋아요|댓글|공유|저장|리뷰|길찾기|출발|도착|전화|영업|메뉴|사진|더보기|광고|게시물|검색|홈|알림|방문자|휴무|요약|대기|거리뷰|내비게이션|예약|쿠폰|주문|배달|포장|지도).*");
    private static final Pattern NOT_A_NAME = Pattern.compile("^[0-9:.,%\\s\\-/()]+$|^[0-9]{1,2}:[0-9]{2}.*");

    /**
     * 캡처 OCR 글자는 상태바·버튼 글씨가 섞여 있어서, 상호는 📍 줄이나 주소 바로 위쪽의 짧은 줄에서만 고른다.
     * 주소도 📍도 없으면 상호를 추측하지 않는다 (엉뚱한 글자를 채우는 것보다 비워 두는 게 낫다).
     */
    public static Guess parseOcr(String ocr) {
        Guess g = new Guess();
        if (ocr == null || ocr.trim().isEmpty()) return g;
        List<String> lines = new ArrayList<>();
        for (String raw : ocr.replace("\r", "").split("\n")) {
            String line = URL.matcher(raw).replaceAll("").trim();
            if (!line.isEmpty()) lines.add(line);
        }
        int addressLine = -1;
        for (int i = 0; i < lines.size() && addressLine < 0; i++) {
            Matcher m = ADDRESS.matcher(lines.get(i).replace("📍", " ").trim());
            if (m.find()) { g.address = address(m.group()); addressLine = i; }
        }
        for (String line : lines) {
            int pin = line.indexOf("📍");
            if (pin < 0) continue;
            String after = clean(line.substring(pin + "📍".length()));
            if (!after.isEmpty() && !ADDRESS.matcher(after).lookingAt()) { g.name = cut(after); g.sureName = true; break; }
        }
        // 카드뉴스는 상호를 따옴표로 감싸는 경우가 많다: 연남 '동명 양과자점'
        if (g.name.isEmpty()) {
            for (String line : lines) {
                Matcher q = QUOTED.matcher(line);
                if (q.find() && !HANDLE.matcher(q.group(1)).matches() && !ADDRESS.matcher(q.group(1)).find()) { g.name = q.group(1).trim(); g.sureName = true; break; }
            }
        }
        // 주소 위쪽 → 아래쪽 순서로 가까운 짧은 줄 (OCR은 큰 글씨·작은 글씨 순서를 바꿔 읽기도 한다)
        if (g.name.isEmpty() && addressLine >= 0) {
            for (int d = 1; d <= 4 && g.name.isEmpty(); d++) {
                for (int i : new int[]{addressLine - d, addressLine + d}) {
                    if (i < 0 || i >= lines.size()) continue;
                    String line = clean(TAG.matcher(lines.get(i)).replaceFirst(""));
                    // '연남' '성수' 처럼 동네 이름만 있는 두 글자 줄은 상호로 안 고른다
                    if (line.replace(" ", "").length() < 3 || line.length() > 20 || line.startsWith("#") || isAppName(line)) continue;
                    if (NOT_A_NAME.matcher(line).matches() || UI_WORDS.matcher(line).matches()) continue;
                    if (HANDLE.matcher(line).matches() || DOMAIN.matcher(line).find() || ADDRESS.matcher(line).find()) continue;
                    g.name = cut(line); break;
                }
            }
        }
        // 그래도 없으면 위에서부터 상호처럼 생긴 첫 줄 (검색창·제목: '군산 순돌이곱창')
        if (g.name.isEmpty()) {
            for (int i = 0; i < lines.size() && (addressLine < 0 || i < addressLine); i++) {
                String line = clean(TAG.matcher(lines.get(i)).replaceFirst(""));
                if (line.replace(" ", "").length() < 3 || line.length() > 20 || line.startsWith("#") || isAppName(line)) continue;
                if (NOT_A_NAME.matcher(line).matches() || UI_WORDS.matcher(line).matches()) continue;
                if (HANDLE.matcher(line).matches() || DOMAIN.matcher(line).find() || !line.matches(".*[가-힣A-Za-z].*")) continue;
                g.name = cut(line); break;
            }
        }
        if (!g.address.isEmpty()) {
            String[] parts = g.address.split("\\s+");
            if (parts.length >= 2) g.region = shortProvince(parts[0]) + " " + parts[1];
        }
        g.category = category(ocr);
        return g;
    }

    private static boolean isAppName(String line) {
        String l = line.replace(" ", "");
        return l.equals("네이버지도") || l.equals("카카오맵") || l.equals("NAVERMap") || l.equals("Instagram") || l.equals("인스타그램") || l.equals("구글지도") || l.equals("Google지도") || l.equals("GoogleMaps");
    }
    private static final String MONTH = "(?:0?[1-9]|1[0-2])";
    private static final String DAY = "(?:0?[1-9]|[12][0-9]|3[01])";
    private static final String MONTH_DAY = MONTH + "\\s*[./-]\\s*" + DAY;
    private static final String KOREAN_DATE = MONTH + "\\s*월\\s*" + DAY + "\\s*일";
    private static final String FULL_DATE = "(?:19|20)[0-9]{2}\\s*(?:[./-]\\s*" + MONTH_DAY + "|년\\s*" + KOREAN_DATE + ")";
    private static final String DATE = "(?:" + FULL_DATE + "|" + KOREAN_DATE + "|" + MONTH_DAY
            + ")(?:\\s*\\([월화수목금토일](?:요일)?\\))?";
    private static final String DATE_LABEL = "(?:행사\\s*기간|운영\\s*기간|팝업\\s*기간|기간|일정)\\s*[:：]?\\s*";
    private static final String SCHEDULE = "(?:(?:" + DATE_LABEL + ")?" + DATE + "\\s*(?:부터|[-~～〜–—])\\s*(?:"
            + DATE + "|" + DAY + "\\s*일)(?:\\s*까지)?|" + DATE_LABEL + DATE + "|" + DATE + "\\s*까지|" + FULL_DATE + "|" + KOREAN_DATE + ")";
    private static final Pattern CAPTION_SCHEDULE = Pattern.compile(
            "(?:^|\\s+|(?=[(（\\[]))[(（\\[]?\\s*" + SCHEDULE + "(?:\\s*[)）\\]])?(?=\\s|$)");

    /** Remove event dates from a suggested name, preserving numbers that can be part of the shop name. */
    public static String suggestedName(String name) {
        return CAPTION_SCHEDULE.matcher(name).replaceAll(" ").trim().replaceAll("\\s+", " ");
    }

    /** Recover dated pins missing from an older preview, including shops ending in 리 misread as addresses. */
    public static org.json.JSONArray mentionChoices(SharedSource source) throws org.json.JSONException {
        org.json.JSONObject analysis = source.analysis;
        if (analysis == null) return null;
        boolean choosing = "choose_mention".equals(analysis.optString("state"));
        org.json.JSONArray server = analysis.optJSONArray("mentions");
        if (!choosing && (!source.searchQuery.isEmpty() || server != null)) return null;
        org.json.JSONArray choices = new org.json.JSONArray();
        java.util.Set<String> names = new java.util.HashSet<>();
        if (choosing && server != null) {
            for (int i = 0; i < server.length(); i++) {
                org.json.JSONObject mention = server.optJSONObject(i);
                if (mention != null) {
                    choices.put(mention);
                    names.add(suggestedName(mention.optString("name")));
                }
            }
        }
        org.json.JSONArray queries = analysis.optJSONArray("queries");
        String searched = queries == null ? "" : queries.optString(0);
        String caption = source.text + "\n" + analysis.optString("previewText");
        for (String raw : caption.split("\n")) {
            String line = raw.trim();
            if (!line.startsWith("📍") || choices.length() >= 20) continue;
            String pinned = line.substring("📍".length()).trim();
            if (!CAPTION_SCHEDULE.matcher(pinned).find()) continue;
            String name = suggestedName(pinned);
            if (name.isEmpty() || name.length() > 100 || CAPTION_ADDRESS.matcher(name).find() || !names.add(name)) continue;
            if (!choosing && (searched.equals(name) || searched.endsWith(" " + name))) continue;
            choices.put(new org.json.JSONObject().put("name", name));
        }
        return choices.length() == 0 ? null : choices;
    }

    private static String clean(String s) {
        return s.replace("📍", "").replaceAll("^[\\s:·|>\\-]+", "").replaceAll("[\\s|]+$", "").trim();
    }
    /** 상호 뒤의 '· 카페' '| 성수' 같은 꼬리는 자른다 */
    private static String cut(String s) {
        s = suggestedName(s);
        // 카드뉴스: 연남 '동명 양과자점' → 따옴표 안이 상호
        Matcher q = QUOTED.matcher(s);
        if (q.find() && q.group(1).trim().length() >= 2) return q.group(1).trim();
        String[] parts = s.split("\\s[|·]\\s");
        return parts[0].trim();
    }
    /** 계정 이름·워터마크처럼 영문·숫자·밑줄만 있는 줄 (dm_sweetshop, MIMI, blog dm_sweetshop) */
    // 영어 상호(BLUE BOTTLE, Cafe Onion)는 살리고, 밑줄·@·blog 가 붙었거나 소문자 한 단어인 계정 이름만
    /** 브라우저 주소창 글자: m.search.naver.com/search */
    private static final Pattern DOMAIN = Pattern.compile("[A-Za-z0-9-]+\\.(com|net|kr|co|me|io)\\b");
    private static final Pattern HANDLE = Pattern.compile("^(?:blog\\s+)?@?(?:[A-Za-z0-9.]*_[A-Za-z0-9_.]*|@[A-Za-z0-9_.]+|[a-z0-9.]+)$");

    /** 서버에 보낼 OCR 글: 계정 이름·워터마크 줄을 뺀다 (서버가 맨 위 줄을 상호로 잡아서 엉뚱한 가게가 나오던 문제) */
    public static String cleanOcr(String ocr) {
        if (ocr == null) return "";
        StringBuilder out = new StringBuilder();
        for (String raw : ocr.replace("\r", "").split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || HANDLE.matcher(line).matches() || DOMAIN.matcher(line).find()) continue;
            // 지도 앱 버튼·안내 줄(전화, 길찾기, 공유, 오늘 휴무…)은 빼되, 주소 줄은 남긴다
            if (UI_WORDS.matcher(line).matches() && !ADDRESS.matcher(line).find()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    /** 네이버 업종 '카페,디저트>베이커리' → '베이커리' */
    public static String shortCategory(String category) {
        if (category == null) return "";
        String c = category.trim();
        int gt = c.lastIndexOf('>');
        return gt >= 0 ? c.substring(gt + 1).trim() : c;
    }

    private static final Pattern QUOTED = Pattern.compile("['‘’\"“”「『]([^'‘’\"“”」』]{2,30})['‘’\"“”」』]");
    /** 주소 뒤의 '/ 매장은 5월까지 휴무' 같은 꼬리는 자른다 */
    private static String address(String s) {
        String a = clean(s).split("\\s*[/|·∨⌄]\\s*")[0].trim();
        // 지도 앱 캡처: '전북 군산시 우체통거리2길 43-9 지도 내비게이션' 의 버튼 글자 떼기
        return a.replaceAll("(\\s+(지도|내비게이션|거리뷰|길찾기|주소복사|복사|공유|더보기))+$", "").trim();
    }
    static boolean isProvince(String token) { return token.matches(PROVINCES); }

    static String normalizeProvince(String token) {
        return isProvince(token) ? shortProvince(token) : token;
    }
    private static String shortProvince(String p) {
        if (p.length() <= 2) return p;
        if (p.startsWith("충청북")) return "충북"; if (p.startsWith("충청남")) return "충남";
        if (p.startsWith("전라북") || p.startsWith("전북")) return "전북"; if (p.startsWith("전라남")) return "전남";
        if (p.startsWith("경상북")) return "경북"; if (p.startsWith("경상남")) return "경남";
        return p.substring(0, 2);
    }
    /** 보관함 업종 이름: 음식점, 카페, 문화·전시, 쇼핑, 야외·관광 (모르면 빈 값) */
    public static String category(String text) {
        if (text == null) return "";
        String t = text;
        if (has(t, "카페", "커피", "베이커리", "디저트", "빵집", "티룸")) return "카페";
        if (has(t, "갤러리", "전시", "미술관", "박물관", "팝업")) return "문화·전시";
        if (has(t, "공원", "산책", "한강", "해변", "전망대")) return "야외·관광";
        if (has(t, "소품", "편집숍", "쇼핑", "서점", "마켓")) return "쇼핑";
        if (has(t, "식당", "맛집", "국밥", "파스타", "고기", "정육", "라멘", "분식", "요리", "횟집", "포차", "술집", "음식점")) return "음식점";
        return "";
    }
    private static boolean has(String t, String... words) { for (String w : words) if (t.contains(w)) return true; return false; }
}
