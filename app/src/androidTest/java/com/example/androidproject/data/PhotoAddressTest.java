package com.example.androidproject.data;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoAddressTest {
    @Test public void keepsDistrictStreetAndFullBuildingNumber() throws Exception {
        PhotoAddress shop = PhotoAddress.parse("성북구성북로10가길21책보냥 /MON TUE THU OFF");
        assertEquals("성북구 성북로10가길 21", shop.address);
        assertEquals("책보냥", shop.name);
        assertEquals("마포구 성미산로17길 3", PhotoAddress.parse("마포구 성미산로17길 3/매장은 휴무").address);
        PhotoAddress sign = PhotoAddress.parse("전북 군산시우체통거리2길 43-9");
        assertEquals("전북 군산시 우체통거리2길 43-9", sign.address);
        assertEquals("", sign.name);
        assertNull(PhotoAddress.parse("마포구 성미산로00길3/대장은 휴무"));
        assertNull(PhotoAddress.parse("월-토 16:00-24:00"));
        assertNull(PhotoAddress.parse("445-5395"));

        JSONObject local = new JSONObject().put("ocrAddress", sign.address)
                .put("ocrText","월-토 16:00-24:00\n445-5395");
        ShareTextParser.Guess offline = ShareTextParser.parseSource("", local);
        assertEquals("", offline.name);
        assertEquals(sign.address, offline.address);
        PlaceSearchResult shopAtAddress = new PlaceSearchResult(TeamCalls.body("name","순돌이곱창",
                "address","전북특별자치도 군산시 우체통거리2길 43-9","latitude",35.98,"longitude",126.71,"category","음식점"));
        assertTrue(shopAtAddress.atAddress(sign.address));
        assertFalse(shopAtAddress.atAddress("전북 군산시 우체통거리2길 43"));
        assertFalse(shopAtAddress.atAddress("전북 군산시 우체통거리2길 43-8"));
    }
}
