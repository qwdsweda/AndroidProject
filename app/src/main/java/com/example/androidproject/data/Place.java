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
    public final Double latitude;
    public final Double longitude;
    public final String providerCategory;


    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited,
                 String source, String sourceNote) {
        this(id, name, branch, region, address, category, wantToGo, visited, source, sourceNote, 0L, "");
    }

    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited, String source,
                 String sourceNote, long savedAt, String sourceId) {
        this(id, name, branch, region, address, category, wantToGo, visited, source,
                sourceNote, savedAt, sourceId, null, null, "");
    }

    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited, String source,
                 String sourceNote, long savedAt, String sourceId, Double latitude,
                 Double longitude, String providerCategory) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.providerCategory = providerCategory;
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

    /** Compatibility with the room/archive branch; null remains the canonical unknown coordinate. */
    public Place(String id, String name, String branch, String region, String address,
                 String category, boolean wantToGo, boolean visited, String source,
                 String sourceNote, long savedAt, String sourceId, double lat, double lng) {
        this(id, name, branch, region, address, category, wantToGo, visited, source,
                sourceNote, savedAt, sourceId,
                Double.isNaN(lat) || Double.isInfinite(lat) ? null : lat,
                Double.isNaN(lng) || Double.isInfinite(lng) ? null : lng, "");
    }

    public boolean hasLocation() { return hasCoordinates(); }

    /** Change the two independent archive flags while preserving the place and its map metadata. */
    public Place withStatuses(boolean wantToGo, boolean visited) {
        return new Place(id, name, branch, region, address, category, wantToGo, visited,
                source, sourceNote, savedAt, sourceId, latitude, longitude, providerCategory);
    }

    public Place withLocation(double lat, double lng) {
        if (Double.isNaN(lat) || Double.isInfinite(lat) || Math.abs(lat) > 90
                || Double.isNaN(lng) || Double.isInfinite(lng) || Math.abs(lng) > 180)
            throw new IllegalArgumentException("잘못된 좌표예요");
        return new Place(id, name, branch, region, address, category, wantToGo, visited,
                source, sourceNote, savedAt, sourceId, lat, lng, providerCategory);
    }

    public boolean hasCoordinates() {
        return latitude != null && longitude != null && (!Double.isNaN(latitude) && !Double.isInfinite(latitude))
                && (!Double.isNaN(longitude) && !Double.isInfinite(longitude)) && Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }

    /** Preserve verified map metadata only while the manually edited identity is unchanged. */
    public Place retainMapMetadataFrom(Place original) {
        if (original == null || !name.equals(original.name) || !branch.equals(original.branch)
                || !address.equals(original.address)) return this;
        return new Place(id, name, branch, region, address, category, wantToGo, visited, source,
                sourceNote, savedAt, sourceId, original.latitude, original.longitude, original.providerCategory);
    }

    /** "상호 지점명" 형태의 표시 이름 */
    public String displayName() {
        return branch == null || branch.isEmpty() ? name : name + " " + branch;
    }
}
