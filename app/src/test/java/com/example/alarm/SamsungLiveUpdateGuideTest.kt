package com.example.alarm

import com.example.alarm.SamsungLiveUpdateGuide.Tier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SamsungLiveUpdateGuideTest {

    @After
    fun tearDown() {
        SamsungLiveUpdateGuide.clearDelayedVerdictsForTest()
    }

    private fun sampleProfile(
        manufacturer: String = "samsung",
        oneUiVersion: String = "9.0",
        sdkInt: Int = 36,
        sdkIntFull: Int? = 3600001
    ): DeviceSystemProfile = DeviceSystemProfile(
        manufacturer = manufacturer,
        brand = manufacturer,
        model = "SM-S938N",
        device = "pa3q",
        settingsDeviceName = null,
        androidRelease = "16",
        sdkInt = sdkInt,
        sdkIntFull = sdkIntFull,
        sdkIntFullFormatted = LiveUpdateLogcatInspector.formatSdkIntFull(sdkInt, sdkIntFull),
        oneUiVersion = oneUiVersion,
        oneUiRawProp = null,
        semPlatformInt = null,
        settingsOneUiRaw = null,
        securityPatch = "2026-11-01",
        buildDisplay = "TEST"
    )

    @Test
    fun tierOfVersion_mapsOneUiVersions() {
        assertEquals(Tier.BEFORE_8, SamsungLiveUpdateGuide.tierOfVersion("7.0"))
        assertEquals(Tier.BEFORE_8, SamsungLiveUpdateGuide.tierOfVersion("6.1.1"))
        assertEquals(Tier.ONE_UI_8_0, SamsungLiveUpdateGuide.tierOfVersion("8.0"))
        assertEquals(Tier.ONE_UI_8_0, SamsungLiveUpdateGuide.tierOfVersion("8.1"))
        assertEquals(Tier.ONE_UI_8_5, SamsungLiveUpdateGuide.tierOfVersion("8.5"))
        assertEquals(Tier.ONE_UI_8_5, SamsungLiveUpdateGuide.tierOfVersion("8.5.1"))
        assertEquals(Tier.ONE_UI_9_PLUS, SamsungLiveUpdateGuide.tierOfVersion("9.0"))
        assertEquals(Tier.ONE_UI_9_PLUS, SamsungLiveUpdateGuide.tierOfVersion("10.0"))
        assertEquals(Tier.UNKNOWN, SamsungLiveUpdateGuide.tierOfVersion("Unknown (Samsung)"))
        assertEquals(Tier.UNKNOWN, SamsungLiveUpdateGuide.tierOfVersion("N/A"))
    }

    @Test
    fun tierOf_distinguishesSamsungAndStockAndroid() {
        assertEquals(Tier.NOT_SAMSUNG, SamsungLiveUpdateGuide.tierOf(sampleProfile("Google", "N/A")))
        assertEquals(Tier.ONE_UI_8_0, SamsungLiveUpdateGuide.tierOf(sampleProfile("Samsung", "8.0")))
        assertEquals(Tier.ONE_UI_8_5, SamsungLiveUpdateGuide.tierOf(sampleProfile("SAMSUNG", "8.5")))
        assertEquals(Tier.ONE_UI_9_PLUS, SamsungLiveUpdateGuide.tierOf(sampleProfile("samsung", "9.0")))
    }

    @Test
    fun guide_shownOnlyWhenStandardRequirementsMetButNotPromoted() {
        assertTrue(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.ONE_UI_9_PLUS,
                hasPromotableCharacteristics = true,
                canPostPromoted = true,
                delayedFlagPromoted = false
            )
        )
        // 승격 성공 → 안내 불필요
        assertFalse(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.ONE_UI_9_PLUS,
                hasPromotableCharacteristics = true,
                canPostPromoted = true,
                delayedFlagPromoted = true
            )
        )
        // 삼성 아님 → 삼성 안내 불가
        assertFalse(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.NOT_SAMSUNG,
                hasPromotableCharacteristics = true,
                canPostPromoted = true,
                delayedFlagPromoted = false
            )
        )
        // One UI 8 미만 → 안내 불가
        assertFalse(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.BEFORE_8,
                hasPromotableCharacteristics = true,
                canPostPromoted = true,
                delayedFlagPromoted = false
            )
        )
        // 36.0(8.0): canPostPromoted 검사 생략(null)
        assertTrue(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.ONE_UI_8_0,
                hasPromotableCharacteristics = true,
                canPostPromoted = null,
                delayedFlagPromoted = false
            )
        )
        // 36.1+(8.5): 앱 단위 허용(canPostPromoted)이 false이면 앱 설정이 우선이므로 안내 생략
        assertFalse(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.ONE_UI_8_5,
                hasPromotableCharacteristics = true,
                canPostPromoted = false,
                delayedFlagPromoted = false
            )
        )
        // AOSP 요건 미충족 → 안내 생략
        assertFalse(
            SamsungLiveUpdateGuide.shouldShowDevOptionGuide(
                tier = Tier.ONE_UI_9_PLUS,
                hasPromotableCharacteristics = false,
                canPostPromoted = true,
                delayedFlagPromoted = false
            )
        )
    }

    @Test
    fun shouldRunLogOnlyDelayedRecheck_onlyOnApi36SamsungWithoutPromotionApi() {
        val samsung80 = sampleProfile("samsung", "8.0", sdkInt = 36, sdkIntFull = 3600000)
        val pixel360 = sampleProfile("Google", "N/A", sdkInt = 36, sdkIntFull = 3600000)

        assertTrue(
            SamsungLiveUpdateGuide.shouldRunLogOnlyDelayedRecheck(
                profile = samsung80,
                canRequestPromotion = false,
                sdkInt = 36
            )
        )
        assertFalse(
            SamsungLiveUpdateGuide.shouldRunLogOnlyDelayedRecheck(
                profile = pixel360,
                canRequestPromotion = false,
                sdkInt = 36
            )
        )
        assertFalse(
            SamsungLiveUpdateGuide.shouldRunLogOnlyDelayedRecheck(
                profile = samsung80,
                canRequestPromotion = true,
                sdkInt = 36
            )
        )
        assertFalse(
            SamsungLiveUpdateGuide.shouldRunLogOnlyDelayedRecheck(
                profile = samsung80,
                canRequestPromotion = false,
                sdkInt = 35
            )
        )
    }

    @Test
    fun samsungNowBarLogcatFilter_capturesSamsungNowBarAndExcludesNoise() {
        val pkg = "com.mins822.csattime"
        val myPid = 22334
        val myUid = 10412
        val notifIds = setOf(TimerWakeLockService.NOTIFICATION_ID, AlarmExecutionService.NOTIFICATION_ID)
        val channels = setOf(TimerWakeLockService.CHANNEL_ID, AlarmExecutionService.CHANNEL_ID)

        // 1) Samsung NowBarController mentioning our package -> INCLUDE
        val nowBarPkgLine =
            "11-27 11:30:01.123  2910  2955 D NowBarController: updateCapsule pkg=$pkg ongoing_activity=true"
        val parsedNowBar = LiveUpdateLogcatInspector.parseThreadtimeLine(nowBarPkgLine)
        assertNotNull(parsedNowBar)
        assertTrue(
            SamsungNowBarLogcatBridge.isRelevantSamsungNowBarLog(
                parsedNowBar!!, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 2) FaceWidget / OngoingActivity mentioning our notifId + NowBar signal -> INCLUDE
        val faceWidgetLine =
            "11-27 11:30:01.456  2910  2960 I OngoingActivityController: id=${TimerWakeLockService.NOTIFICATION_ID} allowlist check for NowBar"
        val parsedFaceWidget = LiveUpdateLogcatInspector.parseThreadtimeLine(faceWidgetLine)!!
        assertTrue(
            SamsungNowBarLogcatBridge.isRelevantSamsungNowBarLog(
                parsedFaceWidget, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 3) Dedicated CsatSamsungNowBarDiag marker -> INCLUDE
        val diagLine =
            "11-27 11:30:02.000 22334 22400 I CsatSamsungNowBarDiag: NOW_BAR_DELAYED_T+1500ms | tier=ONE_UI_9_PLUS"
        val parsedDiag = LiveUpdateLogcatInspector.parseThreadtimeLine(diagLine)!!
        assertTrue(
            SamsungNowBarLogcatBridge.isRelevantSamsungNowBarLog(
                parsedDiag, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 4) Unrelated app in NowBarController -> EXCLUDE
        val otherAppLine =
            "11-27 11:30:02.200  2910  2955 D NowBarController: updateCapsule pkg=com.other.music id=55"
        val parsedOther = LiveUpdateLogcatInspector.parseThreadtimeLine(otherAppLine)!!
        assertFalse(
            SamsungNowBarLogcatBridge.isRelevantSamsungNowBarLog(
                parsedOther, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 5) PlaybackLogger self-log -> EXCLUDE
        val selfLog =
            "11-27 11:30:02.300 22334 22405 D PlaybackLogger: SAMSUNG_NOW_BAR_CHECK pkg=$pkg"
        val parsedSelf = LiveUpdateLogcatInspector.parseThreadtimeLine(selfLog)!!
        assertFalse(
            SamsungNowBarLogcatBridge.isRelevantSamsungNowBarLog(
                parsedSelf, pkg, myPid, myUid, notifIds, channels
            )
        )
    }

    @Test
    fun delayedVerdictStore_keepsLatestAndPerNotificationVerdict() {
        val verdict = DelayedPromotionVerdict(
            notificationId = TimerWakeLockService.NOTIFICATION_ID,
            sourceTag = "TimerWakeLockService",
            checkedAtEpochMs = 1700000000000L,
            activeFound = true,
            delayedFlagPromoted = false,
            initialFlagPromoted = false,
            hasPromotableCharacteristics = true,
            canPostPromoted = true,
            requestPromotedExtra = true,
            tier = Tier.ONE_UI_9_PLUS,
            oneUiVersion = "9.0",
            sdkInt = 37,
            sdkIntFullFormatted = "3700000 (37.0)",
            developerOptionsEnabled = false,
            nowBarLogcatMatchedCount = 3,
            shouldShowDevOptionGuide = true
        )
        SamsungLiveUpdateGuide.recordDelayedVerdict(verdict)
        assertEquals(verdict, SamsungLiveUpdateGuide.lastDelayedVerdict)
        assertEquals(verdict, SamsungLiveUpdateGuide.getDelayedVerdict(TimerWakeLockService.NOTIFICATION_ID))
    }
}
