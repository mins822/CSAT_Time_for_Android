package com.example.alarm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateSupportAndMetricStyleTest {

    @Test
    fun sdk36And37_unifyPromotionAndProgressStyle() {
        // Android 15 (SDK 35) 이하: 승격·ProgressStyle 비활성
        assertFalse(LiveUpdateSupport.supportsProgressStyle(35))
        assertFalse(LiveUpdateSupport.supportsPromotion(35))

        // Android 16 (SDK 36.0 및 36.1 통일): ProgressStyle + 승격 요청 활성
        assertTrue(LiveUpdateSupport.supportsProgressStyle(36))
        assertTrue(LiveUpdateSupport.supportsPromotion(36))

        // Android 17 (SDK 37+): MetricStyle 대신 ProgressStyle 프로그레스 바 + 승격 요청 통일 유지
        assertTrue(LiveUpdateSupport.supportsProgressStyle(37))
        assertTrue(LiveUpdateSupport.supportsPromotion(37))
        assertTrue(LiveUpdateSupport.supportsProgressStyle(38))
        assertTrue(LiveUpdateSupport.supportsPromotion(38))
    }
}
