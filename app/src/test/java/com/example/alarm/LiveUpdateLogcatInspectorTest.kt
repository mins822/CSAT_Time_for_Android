package com.example.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateLogcatInspectorTest {

    @Test
    fun formatOneUiVersion_handlesSamsungPropsSemIntAndNonSamsung() {
        assertEquals(
            "8.0",
            LiveUpdateLogcatInspector.formatOneUiVersion("samsung", "80000", 170000, null)
        )
        assertEquals(
            "6.1.1",
            LiveUpdateLogcatInspector.formatOneUiVersion("samsung", "60101", 150101, null)
        )
        assertEquals(
            "8.5",
            LiveUpdateLogcatInspector.formatOneUiVersion("samsung", null, 170500, null)
        )
        assertEquals(
            "7.0",
            LiveUpdateLogcatInspector.formatOneUiVersion("samsung", null, 160000, null)
        )
        assertEquals(
            "8.0",
            LiveUpdateLogcatInspector.formatOneUiVersion("samsung", null, null, "8.0")
        )
        assertEquals(
            "N/A",
            LiveUpdateLogcatInspector.formatOneUiVersion("Google", null, null, null)
        )
    }

    @Test
    fun formatSdkIntFull_formatsMajorMinorCleanly() {
        assertEquals("3600001 (36.1)", LiveUpdateLogcatInspector.formatSdkIntFull(36, 3600001))
        assertEquals("3600000 (36.0)", LiveUpdateLogcatInspector.formatSdkIntFull(36, 3600000))
        assertEquals("N/A (SDK_INT=35)", LiveUpdateLogcatInspector.formatSdkIntFull(35, null))
    }

    @Test
    fun logcatFilter_selectsAppRelatedNotificationServiceAndSystemUiAndExcludesNoise() {
        val pkg = "com.mins822.csattime"
        val myPid = 12345
        val myUid = 10321
        val notifIds = setOf(1003, 8801)
        val channels = setOf("csat_timer_live_channel_v4", "alarm_playback_channel_v5")

        // 1) NotificationService mentioning our package & FLAG_PROMOTED_ONGOING -> INCLUDE
        val notifServiceLine =
            "11-27 09:50:12.345  1500  1820 I NotificationService: enqueueNotificationInternal pkg=$pkg id=1003 flags=0x8002 FLAG_PROMOTED_ONGOING=true"
        val parsedNotif = LiveUpdateLogcatInspector.parseThreadtimeLine(notifServiceLine)
        assertNotNull(parsedNotif)
        assertEquals("NotificationService", parsedNotif!!.tag)
        assertTrue(
            LiveUpdateLogcatInspector.isRelevantSystemNotificationLog(
                parsedNotif, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 2) SystemUI / NowBar mentioning our package -> INCLUDE
        val systemUiLine =
            "11-27 09:50:12.612  2910  2910 D SystemUI: OngoingActivity promoted chip updated for $pkg channel=csat_timer_live_channel_v4"
        val parsedSysUi = LiveUpdateLogcatInspector.parseThreadtimeLine(systemUiLine)!!
        assertTrue(
            LiveUpdateLogcatInspector.isRelevantSystemNotificationLog(
                parsedSysUi, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 3) SystemUI mentioning our notification ID + promotion keyword -> INCLUDE
        val nowBarLine =
            "11-27 09:50:12.900  2910  2955 W NowBarController: demote id=1003 due to FLAG_PROMOTED_ONGOING policy"
        val parsedNowBar = LiveUpdateLogcatInspector.parseThreadtimeLine(nowBarLine)!!
        assertTrue(
            LiveUpdateLogcatInspector.isRelevantSystemNotificationLog(
                parsedNowBar, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 4) Unrelated app in NotificationService -> EXCLUDE
        val otherAppLine =
            "11-27 09:50:13.100  1500  1820 I NotificationService: enqueueNotificationInternal pkg=com.other.messenger id=99 flags=0x2"
        val parsedOther = LiveUpdateLogcatInspector.parseThreadtimeLine(otherAppLine)!!
        assertFalse(
            LiveUpdateLogcatInspector.isRelevantSystemNotificationLog(
                parsedOther, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 5) PlaybackLogger recursive self-log -> EXCLUDE
        val selfLoggerLine =
            "11-27 09:50:13.200 12345 12399 D PlaybackLogger: [2026-11-27] TIMER_LIVE_UPDATE_CHECK pkg=$pkg"
        val parsedSelf = LiveUpdateLogcatInspector.parseThreadtimeLine(selfLoggerLine)!!
        assertFalse(
            LiveUpdateLogcatInspector.isRelevantSystemNotificationLog(
                parsedSelf, pkg, myPid, myUid, notifIds, channels
            )
        )

        // 6) Our CsatLiveUpdateDiag marker -> INCLUDE
        val diagLine =
            "11-27 09:50:13.900 12345 12410 I CsatLiveUpdateDiag: DELAYED_RECHECK_T+1500ms | FLAG_PROMOTED_ONGOING=true"
        val parsedDiag = LiveUpdateLogcatInspector.parseThreadtimeLine(diagLine)!!
        assertTrue(
            LiveUpdateLogcatInspector.isRelevantSystemNotificationLog(
                parsedDiag, pkg, myPid, myUid, notifIds, channels
            )
        )
    }
}
