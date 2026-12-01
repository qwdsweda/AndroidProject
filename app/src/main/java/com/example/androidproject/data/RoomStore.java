package com.example.androidproject.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * ⚠ 제안 프로토타입 (나준상 담당 범위: 방 목록·채팅방·후보·코스).
 * 서버 없이 화면 흐름(후보 추가 → 투표 → 코스 확정)을 눌러 보기 위한 메모리 저장소다.
 * 앱 프로세스가 끝나면 초기화된다. 다른 참여자의 투표·의견은 더미 데이터다.
 * TODO(API): 방 생성/참여, 후보 추가, 관심 표시, 의견, 코스 확정 API로 교체.
 */
public final class RoomStore {

    public static final class Comment {
        public final String author, text, time;
        /** 표시 이름과 별개인 로컬 본인 표식. UID/인증을 대신하지 않는다. */
        public final boolean localAuthor;
        public Comment(String author, String text, String time) { this(author, text, time, false); }
        public Comment(String author, String text, String time, boolean localAuthor) {
            this.author = author; this.text = text; this.time = time; this.localAuthor = localAuthor;
        }
    }

    public static final class Candidate {
        public final String id, name, category, area, source, addedBy;
        /** 보관함 장소에서 추가한 경우 그 장소 id와 주소. 더미 후보는 빈 문자열. 원본 열기·중복 판정에 쓴다. */
        public final String placeId, address;
        /** 지도 위 상대 위치 (0~1). 실제 좌표 대신 쓰는 시뮬레이션 값. TODO(지도): 위도·경도 필드로 교체 */
        public final float mapX, mapY;
        /** 실제 위도·경도 (모르면 NaN). 보관함 장소에 좌표가 있으면 같이 가져온다 */
        public double latitude = Double.NaN, longitude = Double.NaN;
        public final Set<String> voters = new LinkedHashSet<>();
        /** 재투표 표. 같은 업종 1위 동점일 때만 쓰고, 첫 투표(voters)는 그대로 둔다 */
        public final Set<String> revoters = new LinkedHashSet<>();
        public final List<Comment> comments = new ArrayList<>();
        public String time = "";
        Candidate(String name, String category, String area, String source, String addedBy, float mapX, float mapY) {
            this(name, category, area, source, addedBy, mapX, mapY, "", "");
        }
        Candidate(String name, String category, String area, String source, String addedBy, float mapX, float mapY,
                  String placeId, String address) {
            this.id = UUID.randomUUID().toString();
            this.name = name; this.category = category; this.area = area; this.source = source; this.addedBy = addedBy;
            this.mapX = mapX; this.mapY = mapY;
            this.placeId = placeId == null ? "" : placeId;
            this.address = address == null ? "" : address;
        }
    }

    public static final class Room {
        public final String id, code;
        public String name;
        /** 기존 화면/코스에서 사용하는 일관된 표시 값. 내부 일시는 별도 보관한다. */
        public final String date;
        public final long appointmentAtMillis;
        public String status = "후보 모으는 중";
        /** 방장 표시 이름 (members 중 하나). 권한 처리는 서버 몫이고 여기선 표시만 한다. */
        public String owner = "나";
        public final List<String> members = new ArrayList<>();
        public final List<Candidate> candidates = new ArrayList<>();
        /** 후보별 comments와 분리된 방 전체 의견. 같은 프로세스에서 재진입해도 유지. */
        public final List<Comment> messages = new ArrayList<>();
        /** 코스에 넣은 후보 id, 방문 순서대로 */
        public final List<String> course = new ArrayList<>();
        /** 재투표 중인 업종 → 동점 후보 id들. 비어 있으면 재투표 아님 */
        public final java.util.Map<String, List<String>> revote = new java.util.LinkedHashMap<>();
        /** 재투표로 정해진 업종 → 후보 id. 코스 초안을 만들면 비운다 */
        final java.util.Map<String, String> revoteWinners = new java.util.LinkedHashMap<>();

        public boolean inRevote() { return !revote.isEmpty(); }
        public boolean inRevote(Candidate c) {
            List<String> ids = revote.get(c.category);
            return ids != null && ids.contains(c.id);
        }
        Room(String name, long appointmentAtMillis, String code) {
            this.id = UUID.randomUUID().toString(); this.name = name; this.code = code;
            this.appointmentAtMillis = appointmentAtMillis;
            this.date = formatAppointment(appointmentAtMillis);
        }

        public Candidate candidate(String id) { for (Candidate c : candidates) if (c.id.equals(id)) return c; return null; }

        public List<Candidate> courseCandidates() {
            List<Candidate> out = new ArrayList<>();
            for (String id : course) { Candidate c = candidate(id); if (c != null) out.add(c); }
            return out;
        }

        /** 득표 많은 순. 동점은 추가한 순서 유지 */
        public List<Candidate> ranked() {
            List<Candidate> out = new ArrayList<>(candidates);
            Collections.sort(out, (a, b) -> b.voters.size() - a.voters.size());
            return out;
        }
    }

    private static RoomStore instance;
    private final List<Room> rooms = new ArrayList<>();
    private final Set<String> hiddenRoomIds = new LinkedHashSet<>();

    public static synchronized RoomStore get() {
        if (instance == null) instance = new RoomStore();
        return instance;
    }

    private RoomStore() { seed(); }

    /** 테스트 데이터: 인물·가게·주소·약속 모두 가상 자료다. */
    private void seed() {
        Room seongsu = new Room("성수 나들이", appointment(2026, 11, 8, 12, 0), "SS24K");
        seongsu.members.add("나"); seongsu.members.add("준상"); seongsu.members.add("용기"); seongsu.members.add("민지");
        seongsu.owner = "준상";
        seongsu.status = "투표 중";
        Candidate cafe = new Candidate("온새 커피 성수점", "카페", "성수동2가", "인스타그램", "준상", 0.70f, 0.42f);
        cafe.voters.add("준상"); cafe.voters.add("용기"); cafe.voters.add("민지");
        cafe.comments.add(new Comment("준상", "2층 창가 자리가 넓어서 넷이 앉기 좋아요!", "어제"));
        cafe.comments.add(new Comment("민지", "전시 보고 들르면 동선 딱이에요", "3시간 전"));
        Candidate food = new Candidate("한솥 국밥", "식당", "성수동1가", "네이버 지도", "용기", 0.18f, 0.58f);
        food.voters.add("준상"); food.voters.add("용기"); food.voters.add("민지");
        food.comments.add(new Comment("용기", "점심으로 든든하게 시작해요", "어제"));
        Candidate art = new Candidate("여백 갤러리", "전시", "뚝섬역", "인스타그램", "민지", 0.42f, 0.36f);
        art.voters.add("민지");
        Candidate pasta = new Candidate("노을 파스타", "식당", "성수동2가", "카카오맵", "나", 0.84f, 0.70f);
        seongsu.candidates.add(cafe); seongsu.candidates.add(food); seongsu.candidates.add(art); seongsu.candidates.add(pasta);
        seongsu.messages.add(new Comment("준상", "이번 약속은 전시와 카페를 같이 둘러보면 어때요?", "10:00"));
        seongsu.messages.add(new Comment("용기", "좋아요! 먼저 점심을 먹고 움직여요.", "10:02"));
        seongsu.messages.add(new Comment("민지", "가고 싶은 곳을 후보에 올려 두었어요.", "10:05"));
        seongsu.messages.add(new Comment("나 (예시)", "후보를 확인하고 투표할게요!", "10:06", true));
        seongsu.messages.add(new Comment("준상", "이동 시간도 함께 확인해 봐요.\n일정 탭에서 순서를 정할 수 있어요.", "10:08"));
        rooms.add(seongsu);

        Room busan = new Room("부산 여행", appointment(2026, 12, 20, 10, 0), "BS7N2");
        busan.members.add("나"); busan.members.add("민지");
        busan.owner = "민지";
        busan.candidates.add(new Candidate("노을 파스타 해운대점", "식당", "해운대", "인스타그램", "민지", 0.5f, 0.5f));
        rooms.add(busan);

        Room brunch = new Room("연남 브런치", appointment(2026, 11, 2, 11, 0), "YN11B");
        brunch.members.add("나"); brunch.members.add("준상"); brunch.members.add("용기");
        Candidate bakery = new Candidate("소금 베이커리", "카페", "연남동", "네이버 지도", "준상", 0.4f, 0.4f);
        bakery.voters.add("준상"); bakery.voters.add("용기"); bakery.voters.add("나"); bakery.time = "11:00";
        brunch.candidates.add(bakery); brunch.course.add(bakery.id); brunch.status = "확정";
        rooms.add(brunch);

        // 재투표 시연용: 식당 두 곳이 2표 동점 → "투표 완료"를 누르면 재투표가 열린다
        Room hapjeong = new Room("합정 저녁", appointment(2026, 11, 14, 18, 0), "HJ7R3");
        hapjeong.members.add("나"); hapjeong.members.add("준상"); hapjeong.members.add("용기"); hapjeong.members.add("민지");
        hapjeong.owner = "나";
        hapjeong.status = "투표 중";
        Candidate meat = new Candidate("숯불 정육식당", "식당", "합정동", "네이버 지도", "준상", 0.25f, 0.40f);
        meat.voters.add("준상"); meat.voters.add("민지");
        Candidate pasta2 = new Candidate("골목 파스타", "식당", "합정동", "인스타그램", "용기", 0.62f, 0.30f);
        pasta2.voters.add("용기"); pasta2.voters.add("준상");
        Candidate dessert = new Candidate("달빛 디저트", "카페", "망원동", "인스타그램", "민지", 0.78f, 0.55f);
        dessert.voters.add("민지"); dessert.voters.add("용기"); dessert.voters.add("준상");
        Candidate pub = new Candidate("한강 산책길", "야외", "망원한강공원", "카카오맵", "민지", 0.45f, 0.72f);
        pub.voters.add("민지");
        hapjeong.candidates.add(meat); hapjeong.candidates.add(pasta2); hapjeong.candidates.add(dessert); hapjeong.candidates.add(pub);
        hapjeong.messages.add(new Comment("준상", "식당 두 곳이 2표씩이네요 ㅎㅎ", "17:02"));
        hapjeong.messages.add(new Comment("민지", "투표 완료 누르면 재투표로 정해요!", "17:04"));
        rooms.add(hapjeong);
    }

    public synchronized List<Room> rooms() { return new ArrayList<>(rooms); }
    public synchronized List<Room> visibleRooms() {
        List<Room> visible = new ArrayList<>();
        for (Room room : rooms) {
            if (!hiddenRoomIds.contains(room.id)) visible.add(room);
        }
        return visible;
    }

    public synchronized boolean hidePastRoom(String id) {
        Room room = room(id);
        if (room == null || !isPastAppointment(room.appointmentAtMillis)) return false;
        hiddenRoomIds.add(id);
        return true;
    }

    public static boolean isPastAppointment(long appointmentAtMillis) {
        long dayMillis = 86_400_000L;
        long seoulOffsetMillis = 9 * 3_600_000L;
        return appointmentAtMillis > 0
                && (appointmentAtMillis + seoulOffsetMillis) / dayMillis
                   < (System.currentTimeMillis() + seoulOffsetMillis) / dayMillis;
    }

    public synchronized Room room(String id) { for (Room r : rooms) if (r.id.equals(id)) return r; return null; }

    public synchronized Room first() { return rooms.isEmpty() ? null : rooms.get(0); }

    /** Reusable local preview for checking room screens while the team server is unavailable. */
    public synchronized Room previewRoom() {
        String name = "로컬 테스트 방";
        for (Room room : rooms) if (room.name.equals(name)) return room;
        Calendar date = Calendar.getInstance();
        date.add(Calendar.DAY_OF_MONTH, 1);
        date.set(Calendar.HOUR_OF_DAY, 12);
        date.set(Calendar.MINUTE, 0);
        date.set(Calendar.SECOND, 0);
        date.set(Calendar.MILLISECOND, 0);
        Room room = create(name, date.getTimeInMillis());
        Candidate restaurant = new Candidate("테스트 식당 (더미)", "식당", "서울 중구", "시연용 예시 좌표", "나", 0.30f, 0.40f);
        Candidate cafe = new Candidate("테스트 카페 (더미)", "카페", "서울 중구", "시연용 예시 좌표", "나", 0.65f, 0.55f);
        // Illustrative points for the clearly labelled dummy venues, not business geocoding.
        restaurant.latitude = 37.5665; restaurant.longitude = 126.9780;
        cafe.latitude = 37.5700; cafe.longitude = 126.9820;
        restaurant.voters.add("나"); cafe.voters.add("나");
        room.candidates.add(restaurant); room.candidates.add(cafe);
        draftCourse(room);
        // Keep the two archive examples used to inspect card focus and route connections.
        for (String id : new String[]{"p7", "p4"}) for (Place sample : DummyData.places()) if (sample.id.equals(id)) {
            Candidate extra = addFromPlace(room, sample);
            extra.time = id.equals("p7") ? "19:00" : "14:00";
            room.course.add(extra.id);
        }
        return room;
    }

    /** 선택된 일시만 전달한다. API 연결 시 이 경계에서 서버 요청으로 교체한다. */
    public synchronized Room create(String name, long appointmentAtMillis) {
        String normalized = trimWhitespace(name);
        if (normalized.isEmpty()) throw new IllegalArgumentException("약속 이름을 입력해 주세요");
        if (appointmentAtMillis <= 0) throw new IllegalArgumentException("약속 날짜와 시간을 선택해 주세요");
        String code;
        do { code = newInviteCode(); } while (join(code) != null);
        Room r = new Room(normalized, appointmentAtMillis, code);
        r.members.add("나");
        r.owner = "나";
        rooms.add(0, r);
        return r;
    }

    // ---------- 초대 코드: 영문 대문자 + 숫자 5자리, 둘 다 1개 이상 섞는다 ----------
    public static final int INVITE_CODE_LENGTH = 5;
    /** 헷갈리기 쉬운 O/0, I/1/L 은 뺀다 */
    private static final String CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ", CODE_DIGITS = "23456789";
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    static String newInviteCode() {
        String all = CODE_LETTERS + CODE_DIGITS;
        char[] c = new char[INVITE_CODE_LENGTH];
        for (int i = 0; i < c.length; i++) c[i] = all.charAt(RANDOM.nextInt(all.length()));
        // 영문·숫자가 모두 들어가도록 임의 위치 두 곳을 보정
        int a = RANDOM.nextInt(c.length), b = (a + 1 + RANDOM.nextInt(c.length - 1)) % c.length;
        c[a] = CODE_LETTERS.charAt(RANDOM.nextInt(CODE_LETTERS.length()));
        c[b] = CODE_DIGITS.charAt(RANDOM.nextInt(CODE_DIGITS.length()));
        return new String(c);
    }

    /** 입력값 정리: 앞뒤·중간 공백과 하이픈 제거, 대문자 */
    public static String normalizeCode(String code) {
        return code == null ? "" : code.replaceAll("[\\s\\-]", "").toUpperCase(Locale.ROOT);
    }

    /** 영문+숫자 5자리이고 영문과 숫자가 모두 들어 있으면 형식이 맞다 */
    public static boolean isValidCode(String code) {
        String c = normalizeCode(code);
        return c.matches("[A-Z0-9]{" + INVITE_CODE_LENGTH + "}") && c.matches(".*[A-Z].*") && c.matches(".*[0-9].*");
    }

    /** 준비된 더미 코드만 참여된다 (실제 코드 검증은 서버) */
    public synchronized Room join(String code) {
        if (!isValidCode(code)) return null;
        String c = normalizeCode(code);
        for (Room r : rooms) if (r.code.equals(c)) return r;
        return null;
    }

    /**
     * 내 투표 켜기/끄기. 재투표 중에는 동점 후보만, 업종마다 한 곳만 고를 수 있다.
     * @return 반영했으면 true (재투표 중 동점이 아닌 후보를 누르면 false)
     */
    public synchronized boolean toggleVote(Room room, Candidate c) {
        if (room.inRevote()) {
            if (!room.inRevote(c)) return false;
            if (c.revoters.remove("나")) return true;
            for (String id : room.revote.get(c.category)) { Candidate o = room.candidate(id); if (o != null) o.revoters.remove("나"); }
            c.revoters.add("나");
            return true;
        }
        if (!c.voters.remove("나")) c.voters.add("나");
        if ("후보 모으는 중".equals(room.status)) room.status = "투표 중";
        return true;
    }

    /** 화면에 보여 줄 표: 재투표 중인 후보는 재투표 표, 아니면 첫 투표 표 */
    public static Set<String> shownVoters(Room room, Candidate c) {
        return room.inRevote(c) ? c.revoters : c.voters;
    }

    /** 이미 같은 장소가 후보에 있으면 그 후보, 없으면 null */
    public synchronized Candidate findSame(Room room, Place place) {
        String name = trimWhitespace(place.displayName()), address = trimWhitespace(place.address);
        for (Candidate c : room.candidates) {
            if (!c.placeId.isEmpty() && c.placeId.equals(place.id)) return c;
            // 기획서 원칙: 이름이 같아도 주소가 다르면 다른 지점 → 별도 후보
            boolean sameName = trimWhitespace(c.name).equals(name);
            boolean sameAddress = !address.isEmpty() && trimWhitespace(c.address).equals(address);
            if (sameName && (sameAddress || (address.isEmpty() && c.address.isEmpty()))) return c;
        }
        return null;
    }

    /** 같은 장소가 있으면 추가하지 않고 null. 위치는 지도 연결 전까지 임의 값 */
    public synchronized Candidate addFromPlace(Room room, Place place) {
        if (findSame(room, place) != null) return null;
        float x = 0.15f + (float) Math.random() * 0.7f, y = 0.2f + (float) Math.random() * 0.55f;
        Candidate c = new Candidate(place.displayName(), shortCategory(place.category),
                place.region.isEmpty() ? place.address : place.region, place.source, "나", x, y,
                place.id, place.address);
        c.latitude = place.hasCoordinates() ? place.latitude : Double.NaN;
        c.longitude = place.hasCoordinates() ? place.longitude : Double.NaN;
        room.candidates.add(c);
        return c;
    }

    /** Fill missing positions on existing candidates only while the linked place identity matches. */
    public synchronized void refreshCandidateLocations(Room room, List<Place> places) {
        for (Candidate candidate : room.candidates) {
            if (toPlace(candidate, room).hasCoordinates()) continue;
            for (Place place : places) if (place.hasCoordinates() && place.id.equals(candidate.placeId)
                    && place.displayName().equals(candidate.name) && place.address.equals(candidate.address)) {
                candidate.latitude = place.latitude;
                candidate.longitude = place.longitude;
                break;
            }
        }
    }

    /** 후보를 내 보관함에 저장할 때 쓰는 장소 id. 같은 후보를 두 번 저장하지 않게 고정 값 */
    public static String savedPlaceId(Candidate c) { return "cand-" + c.id; }

    /**
     * 후보 → 내 보관함 장소 ('가고 싶은 곳'). 후보에는 지점명이 따로 없어 이름 전체를 상호로 둔다.
     * TODO(API): 서버 연결 뒤에는 후보의 장소 id로 보관함 저장 API를 부른다.
     */
    public static Place toPlace(Candidate c, Room room) {
        return new Place(savedPlaceId(c), c.name, "", c.area, c.address, longCategory(c.category),
                true, false, c.source.isEmpty() ? "약속방" : c.source,
                "'" + room.name + "' 약속방 후보에서 저장 (" + c.addedBy + "님이 추가)",
                System.currentTimeMillis(), "", c.latitude, c.longitude);
    }

    /** 약속방 짧은 업종 → 보관함 업종 이름 */
    static String longCategory(String shortName) {
        switch (shortName) {
            case "식당": return "음식점";
            case "전시": return "문화·전시";
            case "야외": return "야외·관광";
            default: return shortName;
        }
    }

    /** 후보 삭제는 추가한 사람이나 방장만 (표시용 판단, 실제 권한 검사는 서버) */
    public static boolean canRemove(Room room, Candidate c) {
        return "나".equals(c.addedBy) || "나".equals(room.owner);
    }

    /**
     * 후보를 지운다. 받은 표·의견도 함께 사라지고 코스에서도 빠진다.
     * @return 코스에 있던 후보라서 확정이 풀렸으면 true
     */
    public synchronized boolean removeCandidate(Room room, Candidate c) {
        if (!room.candidates.remove(c)) return false;
        boolean inCourse = room.course.remove(c.id);
        // 재투표 후보였다면 빼고, 한 곳만 남으면 그곳으로 정한다
        List<String> tied = room.revote.get(c.category);
        if (tied != null && tied.remove(c.id) && tied.size() <= 1) {
            if (tied.size() == 1) room.revoteWinners.put(c.category, tied.get(0));
            room.revote.remove(c.category);
            if (!room.inRevote()) room.status = "투표 중";
        }
        if (room.candidates.isEmpty() && "투표 중".equals(room.status)) room.status = "후보 모으는 중";
        return inCourse && unconfirm(room);
    }

    public synchronized boolean addComment(Candidate c, String text, String nickname) {
        return appendComment(c.comments, text, nickname);
    }

    public synchronized boolean addMessage(Room room, String text, String nickname) {
        return appendComment(room.messages, text, nickname);
    }

    /** 과거 작성자 이름은 작성 시점의 스냅샷으로 유지한다. */
    private boolean appendComment(List<Comment> destination, String text, String nickname) {
        String body = trimWhitespace(text), author = trimWhitespace(nickname);
        if (body.isEmpty() || author.isEmpty()) return false;
        destination.add(new Comment(author, body,
                new SimpleDateFormat("HH:mm", Locale.KOREA).format(new Date()), true));
        return true;
    }

    /** 일반 공백 외 줄바꿈·전각 공백·NBSP만 있는 입력도 비어 있다고 판단한다. */
    public static String trimWhitespace(String value) {
        if (value == null) return "";
        int start = 0, end = value.length();
        while (start < end && isSpace(value.charAt(start))) start++;
        while (end > start && isSpace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }

    private static boolean isSpace(char c) { return Character.isWhitespace(c) || Character.isSpaceChar(c); }

    public static String formatAppointment(long millis) {
        return new SimpleDateFormat("yyyy.MM.dd (E) HH:mm", Locale.KOREA).format(new Date(millis));
    }

    private static long appointment(int year, int month, int day, int hour, int minute) {
        Calendar value = Calendar.getInstance();
        value.clear();
        value.set(year, month - 1, day, hour, minute);
        return value.getTimeInMillis();
    }

    /** 코스 초안 시간 칸. 업종 순서대로 앞에서부터 채운다 */
    private static final String[] COURSE_TIMES = {"12:00", "13:30", "15:00", "16:30", "18:00", "19:30"};

    /** 투표 마감 결과 */
    public static final class Draft {
        /** 1위가 동점이라 재투표할 업종 → 동점 후보. 비어 있지 않으면 코스를 만들지 않았다 */
        public final java.util.Map<String, List<Candidate>> ties = new java.util.LinkedHashMap<>();
        /** 같은 업종이라 코스에서 빠진, 표를 받은 후보 (안내용) */
        public final List<Candidate> skipped = new ArrayList<>();
        /** 재투표를 했는데 또 동점이면 true */
        public boolean tiedAgain;
    }

    /**
     * 투표를 마감하고 코스 초안을 만든다: <b>업종별로 표를 가장 많이 받은 한 곳씩</b>.
     * 같은 업종 1위가 동점이면 코스를 만들지 않고 그 후보들만 놓고 <b>재투표</b>를 연다.
     * 재투표 중에 부르면 재투표 표를 세어 1위를 정하고, 또 동점이면 남은 후보로 다시 재투표한다.
     * 순서는 식당 → 전시·야외·쇼핑·기타 → 카페 (밥 먹고 둘러본 뒤 카페).
     */
    public synchronized Draft draftCourse(Room room) {
        Draft out = new Draft();
        if (!room.course.isEmpty()) return out;

        if (room.inRevote()) {
            for (String cat : new ArrayList<>(room.revote.keySet())) {
                List<Candidate> tied = new ArrayList<>();
                for (String id : room.revote.get(cat)) { Candidate c = room.candidate(id); if (c != null) tied.add(c); }
                List<Candidate> top = topBy(tied, true);
                if (top.size() == 1) { room.revoteWinners.put(cat, top.get(0).id); room.revote.remove(cat); continue; }
                // 아무도 안 골랐으면 그대로, 일부만 동점이면 그 후보들로 좁혀 다시
                List<Candidate> next = top.isEmpty() ? tied : top;
                List<String> ids = new ArrayList<>();
                for (Candidate c : next) { ids.add(c.id); c.revoters.clear(); }
                room.revote.put(cat, ids);
                out.ties.put(cat, next);
                out.tiedAgain = true;
            }
            if (!out.ties.isEmpty()) return out;
            room.status = "투표 중";
        }

        // 업종별 1위 찾기 (재투표로 정해진 업종은 그 결과)
        java.util.Map<String, List<Candidate>> byCat = new java.util.LinkedHashMap<>();
        for (Candidate c : room.candidates) {
            List<Candidate> l = byCat.get(c.category);
            if (l == null) { l = new ArrayList<>(); byCat.put(c.category, l); }
            l.add(c);
        }
        List<Candidate> picks = new ArrayList<>();
        for (java.util.Map.Entry<String, List<Candidate>> e : byCat.entrySet()) {
            String winnerId = room.revoteWinners.get(e.getKey());
            Candidate winner = winnerId == null ? null : room.candidate(winnerId);
            if (winner == null) {
                List<Candidate> top = topBy(e.getValue(), false);
                if (top.isEmpty()) continue;                         // 이 업종은 표가 없다
                if (top.size() > 1) { out.ties.put(e.getKey(), top); continue; }
                winner = top.get(0);
            }
            picks.add(winner);
            for (Candidate c : e.getValue()) if (c != winner && !c.voters.isEmpty()) out.skipped.add(c);
        }
        if (!out.ties.isEmpty()) {
            for (java.util.Map.Entry<String, List<Candidate>> e : out.ties.entrySet()) {
                List<String> ids = new ArrayList<>();
                for (Candidate c : e.getValue()) { ids.add(c.id); c.revoters.clear(); }
                room.revote.put(e.getKey(), ids);
            }
            room.status = "재투표 중";
            out.skipped.clear();
            return out;
        }
        room.revoteWinners.clear();
        Collections.sort(picks, (a, b) -> courseOrder(a.category) - courseOrder(b.category));
        for (int i = 0; i < picks.size() && i < COURSE_TIMES.length; i++) {
            Candidate c = picks.get(i);
            room.course.add(c.id);
            if (c.time.isEmpty()) c.time = COURSE_TIMES[i];
        }
        return out;
    }

    /** 표가 가장 많은 후보들 (표가 0이면 빈 목록). revote=true 면 재투표 표로 센다 */
    private static List<Candidate> topBy(List<Candidate> list, boolean revote) {
        int max = 0;
        for (Candidate c : list) max = Math.max(max, (revote ? c.revoters : c.voters).size());
        List<Candidate> top = new ArrayList<>();
        if (max == 0) return top;
        for (Candidate c : list) if ((revote ? c.revoters : c.voters).size() == max) top.add(c);
        return top;
    }

    private static int courseOrder(String category) {
        switch (shortCategory(category)) {
            case "식당": return 0;
            case "카페": return 2;
            default: return 1;
        }
    }

    public synchronized void confirm(Room room) { room.status = "확정"; }

    /**
     * 확정된 코스를 바꾸면 확정을 푼다 (기획서: 확정 후 편집은 계획 중으로 되돌린 뒤 다시 확정).
     * @return 확정 상태였다가 풀렸으면 true
     */
    public synchronized boolean unconfirm(Room room) {
        if (!"확정".equals(room.status)) return false;
        room.status = "투표 중";
        return true;
    }

    public static String shortCategory(String category) {
        if (category == null) return "기타";
        if (category.contains("음식") || category.contains("식당")) return "식당";
        if (category.contains("카페")) return "카페";
        if (category.contains("전시") || category.contains("문화")) return "전시";
        if (category.contains("야외") || category.contains("관광")) return "야외";
        return category;
    }
}
