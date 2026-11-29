package com.example.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateSupportAndMetricStyleTest {

    @Test
    fun sdk36And37_unifyPromotionAndProgressStyle() {
        // Android 15 (SDK 35) 이하만 일반 알림으로 분류
        assertFalse(LiveUpdateSupport.supportsLiveUpdate(34))
        assertFalse(LiveUpdateSupport.supportsProgressStyle(34))
        assertFalse(LiveUpdateSupport.supportsPromotion(34))
        assertFalse(LiveUpdateSupport.supportsLiveUpdate(35))
        assertFalse(LiveUpdateSupport.supportsProgressStyle(35))
        assertFalse(LiveUpdateSupport.supportsPromotion(35))

        // Android 16 (SDK 36.0 및 36.1 완전 통일): Live Update + ProgressStyle + 승격 요청 활성
        assertTrue(LiveUpdateSupport.supportsLiveUpdate(36))
        assertTrue(LiveUpdateSupport.supportsProgressStyle(36))
        assertTrue(LiveUpdateSupport.supportsPromotion(36))

        // Android 17 (SDK 37+): ProgressStyle 프로그레스 바 + 승격 요청 통일 유지
        assertTrue(LiveUpdateSupport.supportsLiveUpdate(37))
        assertTrue(LiveUpdateSupport.supportsProgressStyle(37))
        assertTrue(LiveUpdateSupport.supportsPromotion(37))
        assertTrue(LiveUpdateSupport.supportsLiveUpdate(38))
        assertTrue(LiveUpdateSupport.supportsProgressStyle(38))
        assertTrue(LiveUpdateSupport.supportsPromotion(38))
    }
}
