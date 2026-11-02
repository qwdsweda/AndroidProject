package com.example.androidproject.data;

/**
 * 보관함 장소 한 건. 화면용 필드만 담은 초안이며, 백엔드 응답 형식이 정해지면 맞춘다.
 * 전체 기획서 기준으로 "가고 싶은 곳"과 "다녀온 곳"은 동시에 참일 수 있다.
 */
public class Place {
    public final String id;
    public final String name;        // 상호
    public final String branch;      // 지점명 (없으면 빈 문자열)
    public final String region;      // 지역 (예: 서울 성동구)
    public final String address;     // 주소
    public final String category;    // 업종: 음식점, 카페, 문화·전시, 쇼핑, 야외·관광, 기타
    public final boolean wantToGo;
    public final boolean visited;
    public final String source;      // 원본 출처 (인스타그램, 네이버 지도 등)
    public final String sourceNote;  // 원본 내용 요약
    public final long savedAt;
    public final String sourceId;
    /** 위도·경도. 모르면 NaN. 장소 검색 API(서버) 결과로 채운다. 지도 SDK 핀 위치에 쓴다 */
    public final double latitude, longitude;

    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited,
                 String source, String sourceNote) {
        this(id, name, branch, region, address, category, wantToGo, visited, source, sourceNote, 0L, "");
    }

    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited, String source,
                 String sourceNote, long savedAt, String sourceId) {
        this(id, name, branch, region, address, category, wantToGo, visited, source, sourceNote, savedAt, sourceId,
                Double.NaN, Double.NaN);
    }

    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited, String source,
                 String sourceNote, long savedAt, String sourceId, double latitude, double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.id = id;
        this.name = name;
        this.branch = branch;
        this.region = region;
        this.address = address;
        this.category = category;
        this.wantToGo = wantToGo;
        this.visited = visited;
        this.source = source;
        this.sourceNote = sourceNote;
        this.savedAt = savedAt;
        this.sourceId = sourceId;
    }

    public boolean hasLocation() { return !Double.isNaN(latitude) && !Double.isNaN(longitude); }

    /** 좌표만 바꾼 복사본 */
    public Place withLocation(double lat, double lng) {
        return new Place(id, name, branch, region, address, category, wantToGo, visited, source, sourceNote,
                savedAt, sourceId, lat, lng);
    }

    /** "상호 지점명" 형태의 표시 이름 */
    public String displayName() {
        return branch == null || branch.isEmpty() ? name : name + " " + branch;
    }
}
