package com.example.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogCategoryTest {

    @Test
    fun allCategoriesHaveUniquePrefKeysAndCoverAllGroups() {
        val prefKeys = LogCategory.entries.map { it.prefKey }
        assertEquals("Duplicate prefKey detected", prefKeys.size, prefKeys.toSet().size)

        val grouped = LogCategory.groupedCategories.values.flatten()
        assertEquals(LogCategory.entries.size, grouped.size)
        assertEquals(LogCategory.entries.toSet(), grouped.toSet())
    }

    @Test
    fun legacy19PrefKeysArePreserved() {
        val expectedLegacyKeys = setOf(
            "log_category_realtime",
            "log_category_approach",
            "log_category_snooze",
            "log_category_stop_finish",
            "log_category_playback",
            "log_category_device",
            "log_category_device_mode",
            "log_category_thread_launch",
            "log_category_ram_usage",
            "log_category_data_size",
            "log_category_storage_restore",
            "log_category_sound_tab_load",
            "log_category_image_load",
            "log_category_scroll",
            "log_category_recomposition",
            "log_category_heavy_computation",
            "log_category_alarm_edit",
            "log_category_ui_interaction",
            "log_category_general"
        )
        val actualKeys = LogCategory.entries.map { it.prefKey }.toSet()
        for (legacyKey in expectedLegacyKeys) {
            assertTrue("Missing legacy prefKey: $legacyKey", legacyKey in actualKeys)
        }
    }

    @Test
    fun classifyEvent_routesAllPrefixesWithCorrectPrecedence() {
        // 1. 기기 프로필 & 화면 모드 (APP_LAUNCH_* 보다 우선)
        assertEquals(LogCategory.DEVICE_PROFILE, LogCategory.classifyEvent("DEVICE_SYSTEM_PROFILE"))
        assertEquals(LogCategory.DEVICE_MODE, LogCategory.classifyEvent("APP_LAUNCH_DEVICE_MODE"))
        assertEquals(LogCategory.DEVICE_MODE, LogCategory.classifyEvent("TABLET_RENDER_PROFILE_UPDATE"))

        // 2. 삼성 Now Bar Logcat vs 정책
        assertEquals(
            LogCategory.SYS_LOGCAT_SAMSUNG_NOW_BAR,
            LogCategory.classifyEvent("SAMSUNG_NOW_BAR_LOGCAT_ATTACH")
        )
        assertEquals(
            LogCategory.SAMSUNG_NOW_BAR,
            LogCategory.classifyEvent("SAMSUNG_NOW_BAR_DELAYED_CHECK")
        )

        // 3. 시스템 Logcat vs Android Live Update
        assertEquals(LogCategory.SYS_LOGCAT_LIVE_UPDATE, LogCategory.classifyEvent("SYS_LOGCAT_NOTIF_ATTACH"))
        assertEquals(LogCategory.LIVE_UPDATE, LogCategory.classifyEvent("LIVE_UPDATE_CHECK"))
        assertEquals(LogCategory.LIVE_UPDATE, LogCategory.classifyEvent("TIMER_LIVE_UPDATE_POSTED"))
        assertEquals(LogCategory.LIVE_UPDATE, LogCategory.classifyEvent("NOTIFICATION_REDIRECT_BLOCKED"))

        // 4. 저장공간 정리 vs 복원 vs 용량 vs RAM vs 스레드
        assertEquals(LogCategory.STORAGE_CLEANUP, LogCategory.classifyEvent("STORAGE_SOUND_DELETE"))
        assertEquals(LogCategory.STORAGE_CLEANUP, LogCategory.classifyEvent("STORAGE_IMAGE_DELETE"))
        assertEquals(LogCategory.STORAGE_CLEANUP, LogCategory.classifyEvent("STORAGE_CLEANUP_MANUAL"))
        assertEquals(LogCategory.STORAGE_CLEANUP, LogCategory.classifyEvent("STORAGE_DEDUP_REUSE"))
        assertEquals(LogCategory.STORAGE_RESTORE, LogCategory.classifyEvent("STORAGE_RESTORE_END"))
        assertEquals(LogCategory.DATA_SIZE, LogCategory.classifyEvent("DATA_SIZE_SUMMARY"))
        assertEquals(LogCategory.RAM_USAGE, LogCategory.classifyEvent("RAM_USAGE_SCHEDULES"))
        assertEquals(LogCategory.THREAD_LAUNCH, LogCategory.classifyEvent("THREAD_LAUNCH_INIT"))

        // 5. 앱 생명주기
        assertEquals(LogCategory.APP_LIFECYCLE, LogCategory.classifyEvent("APP_PROCESS_START"))
        assertEquals(LogCategory.APP_LIFECYCLE, LogCategory.classifyEvent("APP_LIFECYCLE_ON_RESUME"))
        assertEquals(LogCategory.APP_LIFECYCLE, LogCategory.classifyEvent("APP_PERMISSION_RESULT"))
        assertEquals(LogCategory.APP_LIFECYCLE, LogCategory.classifyEvent("LOGGING_SESSION_START"))

        // 6. 타이머·스톱워치
        assertEquals(LogCategory.TIMER_STOPWATCH, LogCategory.classifyEvent("REALTIME_TIMER_START"))
        assertEquals(LogCategory.TIMER_STOPWATCH, LogCategory.classifyEvent("REALTIME_STOPWATCH_LAP"))
        assertEquals(LogCategory.TIMER_STOPWATCH, LogCategory.classifyEvent("CSAT_TIMER_COORDINATOR_START"))

        // 7. 알람·오디오
        assertEquals(LogCategory.ALARM_EDIT, LogCategory.classifyEvent("ALARM_EDIT_SAVED"))
        assertEquals(LogCategory.APPROACH, LogCategory.classifyEvent("ALARM_APPROACH_30MIN"))
        assertEquals(LogCategory.SNOOZE, LogCategory.classifyEvent("ALARM_SNOOZE_TRIGGERED"))
        assertEquals(LogCategory.STOP_FINISH, LogCategory.classifyEvent("ALARM_STOP_USER"))
        assertEquals(LogCategory.STOP_FINISH, LogCategory.classifyEvent("ALARM_FINISH_NATURAL"))
        assertEquals(LogCategory.REALTIME, LogCategory.classifyEvent("REAL_ALARM_RECEIVED"))
        assertEquals(LogCategory.REALTIME, LogCategory.classifyEvent("BELL_RESERVATION_AUTO_START"))
        assertEquals(LogCategory.TEST_SOUND, LogCategory.classifyEvent("TEST_SOUND_PLAY_START"))
        assertEquals(LogCategory.DEVICE, LogCategory.classifyEvent("DEVICE_RESOLVER_BLUETOOTH"))
        assertEquals(LogCategory.DEVICE, LogCategory.classifyEvent("AUDIO_STREAM_POLICY_CHANGE"))
        assertEquals(LogCategory.PLAYBACK, LogCategory.classifyEvent("ALARM_PLAY_SUCCESS"))
        assertEquals(LogCategory.PLAYBACK, LogCategory.classifyEvent("AUDIO_FOCUS_GAIN"))
        assertEquals(LogCategory.PLAYBACK, LogCategory.classifyEvent("WAKELOCK_STATUS_ACQUIRED"))

        // 8. 사운드 탭 세부 분류 우선순위
        assertEquals(LogCategory.RECOMPOSITION, LogCategory.classifyEvent("SOUND_TAB_RECOMPOSITION"))
        assertEquals(LogCategory.SCROLL, LogCategory.classifyEvent("SOUND_TAB_SCROLL_END"))
        assertEquals(LogCategory.SCROLL, LogCategory.classifyEvent("FIRST_SCROLL_JANK_FRAME"))
        assertEquals(LogCategory.IMAGE_LOAD, LogCategory.classifyEvent("SOUND_TAB_IMAGE_LOAD"))
        assertEquals(LogCategory.SOUND_TAB_LOAD, LogCategory.classifyEvent("SOUND_TAB_DATA_LOAD"))

        // 10. 렌더링·Cloth·물리·드래그·다중선택
        assertEquals(LogCategory.CLOTH_LAYER, LogCategory.classifyEvent("CLOTH_CACHE_HIT"))
        assertEquals(LogCategory.PHYSICS_MOTION, LogCategory.classifyEvent("PHYSICS_BODY_CREATED"))
        assertEquals(LogCategory.PHYSICS_MOTION, LogCategory.classifyEvent("VISCOELASTIC_SPRING"))
        assertEquals(LogCategory.DRAG_REORDER, LogCategory.classifyEvent("DRAG_REORDER_COMMIT"))
        assertEquals(LogCategory.DRAG_REORDER, LogCategory.classifyEvent("GROUP_REORDER_END"))
        assertEquals(LogCategory.MULTI_SELECT, LogCategory.classifyEvent("MULTI_SELECT_SWEEP"))
        assertEquals(LogCategory.RENDER_LAYOUT, LogCategory.classifyEvent("CARD_FIRST_DRAW"))
        assertEquals(LogCategory.RENDER_LAYOUT, LogCategory.classifyEvent("VULKAN_RENDER_INIT"))

        // 11. 성능·UI·기타
        assertEquals(LogCategory.HEAVY_COMPUTATION, LogCategory.classifyEvent("HEAVY_COMPUTATION_SORT"))
        assertEquals(LogCategory.UI_INTERACTION, LogCategory.classifyEvent("UI_INTERACTION_CLICK"))
        assertEquals(LogCategory.UI_INTERACTION, LogCategory.classifyEvent("SETTINGS_CHANGE_THEME"))
        assertEquals(LogCategory.GENERAL, LogCategory.classifyEvent("SOME_UNMAPPED_CUSTOM_EVENT"))
    }

    @Test
    fun classifySystemLogcatTag_mapsAllStreamsCorrectly() {
        assertEquals(LogCategory.ANDROID_LOGCAT, LogCategory.classifySystemLogcatTag("ANDROID_LOGCAT"))
        assertEquals(
            LogCategory.SYS_LOGCAT_SAMSUNG_NOW_BAR,
            LogCategory.classifySystemLogcatTag("SYS_LOGCAT_SAMSUNG_NOW_BAR")
        )
        assertEquals(
            LogCategory.SYS_LOGCAT_LIVE_UPDATE,
            LogCategory.classifySystemLogcatTag("SYS_LOGCAT_LIVE_UPDATE")
        )
        assertEquals(
            LogCategory.SYS_LOGCAT_LIVE_UPDATE,
            LogCategory.classifySystemLogcatTag("SYS_LOGCAT_NOTIF")
        )
    }
}
