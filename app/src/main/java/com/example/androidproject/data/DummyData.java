package com.example.androidproject.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ⚠ 테스트 데이터 (1차 검수용). 실제 가게·주소가 아니다.
 * 화면 코드에서 직접 참조하지 말고 PlaceRepository 를 거친다.
 *
 * 포함 조건(1차 요구서): 장소 6개 이상, 다른 업종·다른 지역, 방문 여부가 다른 장소,
 * 이미 방문했고 다시 가고 싶은 장소.
 */
final class DummyData {
    private DummyData() {}

    static List<Place> places() {
        List<Place> list = new ArrayList<>();
        list.add(new Place("p1", "테스트카페 온새", "성수점", "서울 성동구",
                "서울 성동구 성수동 (예시 주소)", "카페", true, false,
                "인스타그램", "디저트 카페 소개 게시물 캡처 (예시)"));
        list.add(new Place("p2", "예시베이커리 소금", "연남점", "서울 마포구",
                "서울 마포구 연남동 (예시 주소)", "카페", true, true,
                "네이버 지도", "장소 공유 링크 (예시) · 다녀왔고 또 가고 싶은 곳"));
        list.add(new Place("p3", "샘플국밥 한솥", "종로점", "서울 종로구",
                "서울 종로구 관철동 (예시 주소)", "음식점", false, true,
                "카카오맵", "장소 공유 링크 (예시)"));
        list.add(new Place("p4", "파스타 노을 (예시)", "해운대점", "부산 해운대구",
                "부산 해운대구 우동 (예시 주소)", "음식점", true, false,
                "인스타그램", "여행 맛집 게시물 캡처 (예시)").withLocation(35.1631, 129.1635));
        list.add(new Place("p5", "전시공간 여백 (예시)", "", "서울 종로구",
                "서울 종로구 삼청동 (예시 주소)", "문화·전시", true, true,
                "인스타그램", "전시 홍보 게시물 캡처 (예시)"));
        list.add(new Place("p6", "강변 피크닉존 (예시)", "", "서울 영등포구",
                "서울 영등포구 여의도동 (예시 주소)", "야외·관광", true, false,
                "네이버 지도", "장소 공유 링크 (예시)"));
        list.add(new Place("p7", "편집숍 모음 (예시)", "망원점", "서울 마포구",
                "서울 마포구 망원동 (예시 주소) — 이름이 아주 긴 경우의 줄바꿈 확인용",
                "쇼핑", false, true,
                "카카오맵", "장소 공유 링크 (예시)").withLocation(37.5563, 126.9014));
        return Collections.unmodifiableList(list);
    }

    /** Illustrative map points for these fictional venues, never a real business lookup. */
    static Place fillSampleCoordinates(Place place) {
        if (place.hasCoordinates()) return place;
        for (Place sample : places()) if (sample.hasCoordinates() && sample.id.equals(place.id)
                && sample.name.equals(place.name) && sample.branch.equals(place.branch)
                && sample.address.equals(place.address) && sample.region.equals(place.region))
            return place.withLocation(sample.latitude, sample.longitude);
        return place;
    }
}
