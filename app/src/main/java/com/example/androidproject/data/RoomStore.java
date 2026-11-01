package com.example.androidproject.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * ⚠ 제안 프로토타입 (나준상 담당 범위: 방 목록·채팅방·후보·코스).
 * 서버 없이 화면 흐름(후보 추가 → 투표 → 코스 확정)을 눌러 보기 위한 메모리 저장소다.
 * 앱 프로세스가 끝나면 초기화된다. 다른 참여자의 투표·의견은 더미 데이터다.
 * TODO(API): 방 생성/참여, 후보 추가, 관심 표시, 의견, 코스 확정 API로 교체.
 */
public final class RoomStore {

    public static final class Comment {
        public final String author, text, time;
        public Comment(String author, String text, String time) { this.author = author; this.text = text; this.time = time; }
    }

    public static final class Candidate {
        public final String id, name, category, area, source, addedBy;
        /** 지도 위 상대 위치 (0~1). 실제 좌표 대신 쓰는 시뮬레이션 값 */
        public final float mapX, mapY;
        public final Set<String> voters = new LinkedHashSet<>();
        public final List<Comment> comments = new ArrayList<>();
        public String time = "";
        Candidate(String name, String category, String area, String source, String addedBy, float mapX, float mapY) {
            this.id = UUID.randomUUID().toString();
            this.name = name; this.category = category; this.area = area; this.source = source; this.addedBy = addedBy;
            this.mapX = mapX; this.mapY = mapY;
        }
    }

    public static final class Room {
        public final String id, code;
        public String name, date;
        public String status = "후보 모으는 중";
        public final List<String> members = new ArrayList<>();
        public final List<Candidate> candidates = new ArrayList<>();
        /** 코스에 넣은 후보 id, 방문 순서대로 */
        public final List<String> course = new ArrayList<>();
        Room(String name, String date, String code) { this.id = UUID.randomUUID().toString(); this.name = name; this.date = date; this.code = code; }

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

    public static synchronized RoomStore get() {
        if (instance == null) instance = new RoomStore();
        return instance;
    }

    private RoomStore() { seed(); }

    /** 테스트 데이터: 실제 가게·주소가 아니다 */
    private void seed() {
        Room seongsu = new Room("성수 나들이", "11월 8일 (토)", "MOA-2024");
        seongsu.members.add("나"); seongsu.members.add("준상"); seongsu.members.add("용기"); seongsu.members.add("민지");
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
        rooms.add(seongsu);

        Room busan = new Room("부산 여행", "12월 20일 – 22일", "MOA-7731");
        busan.members.add("나"); busan.members.add("민지");
        busan.candidates.add(new Candidate("노을 파스타 해운대점", "식당", "해운대", "인스타그램", "민지", 0.5f, 0.5f));
        rooms.add(busan);

        Room brunch = new Room("연남 브런치", "11월 2일 (일)", "MOA-1180");
        brunch.members.add("나"); brunch.members.add("준상"); brunch.members.add("용기");
        Candidate bakery = new Candidate("소금 베이커리", "카페", "연남동", "네이버 지도", "준상", 0.4f, 0.4f);
        bakery.voters.add("준상"); bakery.voters.add("용기"); bakery.voters.add("나"); bakery.time = "11:00";
        brunch.candidates.add(bakery); brunch.course.add(bakery.id); brunch.status = "확정";
        rooms.add(brunch);
    }

    public synchronized List<Room> rooms() { return new ArrayList<>(rooms); }

    public synchronized Room room(String id) { for (Room r : rooms) if (r.id.equals(id)) return r; return null; }

    public synchronized Room first() { return rooms.isEmpty() ? null : rooms.get(0); }

    public synchronized Room create(String name, String date) {
        Room r = new Room(name, date, "MOA-" + (1000 + new java.util.Random().nextInt(9000)));
        r.members.add("나");
        rooms.add(0, r);
        return r;
    }

    /** 준비된 더미 코드만 참여된다 (실제 코드 검증은 서버) */
    public synchronized Room join(String code) {
        for (Room r : rooms) if (r.code.equalsIgnoreCase(code.trim())) return r;
        return null;
    }

    public synchronized void toggleVote(Room room, Candidate c) {
        if (!c.voters.remove("나")) c.voters.add("나");
        if ("후보 모으는 중".equals(room.status)) room.status = "투표 중";
    }

    public synchronized Candidate addFromPlace(Room room, Place place) {
        for (Candidate c : room.candidates) if (c.name.equals(place.displayName())) return null;
        float x = 0.15f + (float) Math.random() * 0.7f, y = 0.2f + (float) Math.random() * 0.55f;
        Candidate c = new Candidate(place.displayName(), shortCategory(place.category),
                place.region.isEmpty() ? place.address : place.region, place.source, "나", x, y);
        room.candidates.add(c);
        return c;
    }

    public synchronized void addComment(Candidate c, String text) { c.comments.add(new Comment("나", text, "방금")); }

    /** 투표 결과로 코스 초안 만들기: 표를 받은 후보를 득표순으로 (최대 4곳) */
    public synchronized void draftCourse(Room room) {
        if (!room.course.isEmpty()) return;
        String[] times = {"12:00", "13:30", "15:30", "18:00"};
        int i = 0;
        for (Candidate c : room.ranked()) {
            if (c.voters.isEmpty() || i >= 4) break;
            room.course.add(c.id);
            if (c.time.isEmpty()) c.time = times[i];
            i++;
        }
    }

    public synchronized void confirm(Room room) { room.status = "확정"; }

    public static String shortCategory(String category) {
        if (category == null) return "기타";
        if (category.contains("음식") || category.contains("식당")) return "식당";
        if (category.contains("카페")) return "카페";
        if (category.contains("전시") || category.contains("문화")) return "전시";
        if (category.contains("야외") || category.contains("관광")) return "야외";
        return category;
    }
}
