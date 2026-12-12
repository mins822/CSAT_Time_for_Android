package com.example

import androidx.lifecycle.SavedStateHandle
import com.example.data.local.BackupHelper
import com.example.ui.screens.AllServicesDestination
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.LearningManagementItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.screens.ServiceCategoryId
import com.example.ui.screens.SettingsCategoryId
import com.example.ui.viewmodel.NavigationViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 전체 서비스(All Services) 3대 범주(시험 운영·학습 관리·일정 관리) 개편,
 * 기본 펼침 상태, 종속 설정 복원 및 검색/백업 호환성을 오프라인 JVM 단위 테스트로 검증합니다.
 */
class AllServicesNavigationTest {

    @Test
    fun allServices_defaultsToAllThreeSectionsExpanded_andPreservesToggleOrder() {
        val navVm = NavigationViewModel(SavedStateHandle())
        val initialExpanded = ServiceCategoryId.decodeExpandedSet(navVm.expandedServiceCategoriesEncoded.value)
        assertEquals(
            setOf(
                ServiceCategoryId.EXAM_OPERATION.name,
                ServiceCategoryId.LEARNING_MANAGEMENT.name,
                ServiceCategoryId.SCHEDULE_MANAGEMENT.name
            ),
            initialExpanded
        )

        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        assertEquals(
            "EXAM_OPERATION,SCHEDULE_MANAGEMENT",
            navVm.expandedServiceCategoriesEncoded.value
        )

        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        assertEquals(
            "EXAM_OPERATION,LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT",
            navVm.expandedServiceCategoriesEncoded.value
        )
    }

    @Test
    fun allServicesDestination_roundTripsAndMigratesLegacyKeysSafely() {
        assertEquals(AllServicesDestination.Hub, AllServicesDestination.deserialize(AllServicesDestination.Hub.serialize()))
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_MANAGEMENT),
            AllServicesDestination.deserialize(AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_MANAGEMENT).serialize())
        )
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.EXAM_HALL_MODE),
            AllServicesDestination.deserialize(AllServicesDestination.ExamOperation(ExamOperationItemId.EXAM_HALL_MODE).serialize())
        )
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_SOUND_MANAGEMENT),
            AllServicesDestination.deserialize(AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_SOUND_MANAGEMENT).serialize())
        )
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.EXAM_TIMETABLE),
            AllServicesDestination.deserialize(AllServicesDestination.ExamOperation(ExamOperationItemId.EXAM_TIMETABLE).serialize())
        )
        assertEquals(
            AllServicesDestination.Learning(LearningManagementItemId.STUDY_PLAN),
            AllServicesDestination.deserialize(AllServicesDestination.Learning(LearningManagementItemId.STUDY_PLAN).serialize())
        )
        assertEquals(
            AllServicesDestination.Schedule(ScheduleManagementItemId.SCHEDULE_ALERTS),
            AllServicesDestination.deserialize(AllServicesDestination.Schedule(ScheduleManagementItemId.SCHEDULE_ALERTS).serialize())
        )
        assertEquals(
            AllServicesDestination.Settings,
            AllServicesDestination.deserialize(AllServicesDestination.Settings.serialize())
        )

        // 구버전 BELL: 키 호환성 확인
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_SOUND_MANAGEMENT),
            AllServicesDestination.deserialize("BELL:ENGLISH_LISTENING")
        )
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_MANAGEMENT),
            AllServicesDestination.deserialize("BELL:BELL_SETTINGS")
        )

        assertEquals(
            listOf(
                ExamOperationItemId.BELL_MANAGEMENT,
                ExamOperationItemId.EXAM_HALL_MODE,
                ExamOperationItemId.BELL_SOUND_MANAGEMENT,
                ExamOperationItemId.EXAM_TIMETABLE
            ),
            ExamOperationItemId.entries
        )
        assertEquals(
            listOf(
                LearningManagementItemId.STUDY_PLAN,
                LearningManagementItemId.SUBJECT_MANAGEMENT,
                LearningManagementItemId.PROGRESS_MANAGEMENT,
                LearningManagementItemId.STUDY_RECORD
            ),
            LearningManagementItemId.entries
        )
        assertEquals(
            listOf(
                ScheduleManagementItemId.EXAM_MOCK_SCHEDULE,
                ScheduleManagementItemId.CLASS_ACADEMY_SCHEDULE,
                ScheduleManagementItemId.PERSONAL_SCHEDULE,
                ScheduleManagementItemId.D_DAY,
                ScheduleManagementItemId.SCHEDULE_ALERTS
            ),
            ScheduleManagementItemId.entries
        )
        assertEquals(AllServicesDestination.Hub, AllServicesDestination.deserialize("UNKNOWN_KEY"))
    }

    @Test
    fun navigationViewModel_resetsOpenedAllServicesOptionsAcrossRecreation_whilePreservingExpandState() {
        val navVm = NavigationViewModel(SavedStateHandle())
        navVm.selectTab(NavigationViewModel.ALL_SERVICES_TAB_INDEX)
        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        navVm.openSubordinateSettings(categoryId = "DISPLAY", openMobileDetail = true)
        navVm.openReservationFromBell(NavigationViewModel.ALL_SERVICES_TAB_INDEX)

        val recreated = NavigationViewModel(
            SavedStateHandle(
                mapOf(
                    "nav_active_tab_index" to navVm.activeTabIndex.value,
                    "nav_parent_bell_tab_index" to navVm.parentBellTabIndex.value,
                    "nav_settings_category_id" to "DISPLAY",
                    "nav_mobile_settings_detail_id" to "DISPLAY",
                    "nav_all_services_destination" to "SETTINGS",
                    "nav_expanded_service_categories" to navVm.expandedServiceCategoriesEncoded.value
                )
            )
        )

        assertEquals(NavigationViewModel.RESERVATION_TAB_INDEX, recreated.activeTabIndex.value)
        assertNull(recreated.allServicesDestinationKey.value)
        assertNull(recreated.selectedSettingsCategoryId.value)
        assertNull(recreated.mobileSettingsDetailCategoryId.value)
        assertEquals("EXAM_OPERATION,SCHEDULE_MANAGEMENT", recreated.expandedServiceCategoriesEncoded.value)

        val returnTab = recreated.exitReservationToBell()
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, returnTab)
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, recreated.activeTabIndex.value)
        assertNull(recreated.allServicesDestinationKey.value)

        recreated.setAllServicesDestination("EXAM:BELL_SOUND_MANAGEMENT")
        assertEquals("EXAM:BELL_SOUND_MANAGEMENT", recreated.allServicesDestinationKey.value)
        recreated.selectTab(NavigationViewModel.SOUND_LIBRARY_TAB_INDEX)
        assertEquals("EXAM:BELL_SOUND_MANAGEMENT", recreated.allServicesDestinationKey.value)
        recreated.selectTab(NavigationViewModel.ALL_SERVICES_TAB_INDEX)
        assertEquals("EXAM:BELL_SOUND_MANAGEMENT", recreated.allServicesDestinationKey.value)

        recreated.selectTab(NavigationViewModel.BELL_TAB_INDEX)
        assertNull(recreated.allServicesDestinationKey.value)
        assertNull(recreated.selectedSettingsCategoryId.value)
        assertNull(recreated.mobileSettingsDetailCategoryId.value)
    }

    @Test
    fun settingsCategoryModel_hasSevenCategoriesAndMapsLegacyAndSearchIndices() {
        val allVisible = SettingsCategoryId.visibleCategories(developerModeEnabled = true)
        assertEquals(7, allVisible.size)
        assertEquals(6, SettingsCategoryId.visibleCategories(developerModeEnabled = false).size)

        assertNull(SettingsCategoryId.fromNullableId("BELL_PLAYBACK", developerModeEnabled = true))
        assertNull(SettingsCategoryId.fromNullableId("AUDIO", developerModeEnabled = true))
        assertEquals(ExamOperationItemId.BELL_MANAGEMENT, SettingsCategoryId.legacyExamOperationItemForCategoryId("BELL_PLAYBACK"))
        assertEquals(ExamOperationItemId.BELL_MANAGEMENT, SettingsCategoryId.legacyExamOperationItemForCategoryId("AUDIO"))

        assertTrue(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG))
        assertTrue(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_HALL))
        assertTrue(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_TIMETABLE))
        assertFalse(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME))

        assertEquals(
            ExamOperationItemId.BELL_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG)
        )
        assertEquals(
            ExamOperationItemId.BELL_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS)
        )
        assertEquals(
            ExamOperationItemId.EXAM_HALL_MODE,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_HALL)
        )
        assertEquals(
            ExamOperationItemId.BELL_SOUND_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_ENGLISH_AUDIO)
        )
        assertEquals(
            ExamOperationItemId.BELL_SOUND_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_VOLUME)
        )
        assertEquals(
            ExamOperationItemId.EXAM_TIMETABLE,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_SCHEDULE)
        )
        assertEquals(
            ExamOperationItemId.EXAM_TIMETABLE,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_TIMETABLE)
        )
    }

    @Test
    fun serviceCategoryExpandedPersistence_defaultsExpandedAndMigratesLegacyStates() {
        // 1. 저장된 사용자 변경 이력이 없을 때(null) 기본값은 3개 영역 모두 펼침
        val defaultEncoded = ServiceCategoryId.normalizeExpandedEncoded(null)
        assertEquals("EXAM_OPERATION,LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT", defaultEncoded)

        // 2. 구버전 기본값(BELL_MANAGEMENT,LEARNING_MANAGEMENT)은 3대 범주 기본 펼침으로 자동 승격
        assertEquals(
            "EXAM_OPERATION,LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT",
            ServiceCategoryId.normalizeExpandedEncoded("BELL_MANAGEMENT,LEARNING_MANAGEMENT")
        )

        // 3. 사용자가 일부 영역을 접으면 순서를 보존한 상태로 기록 및 복원
        val afterCollapseOne = ServiceCategoryId.toggleExpandedEncoded(
            currentEncoded = defaultEncoded,
            categoryName = ServiceCategoryId.EXAM_OPERATION.name
        )
        assertEquals("LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT", afterCollapseOne)
        assertEquals("LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT", ServiceCategoryId.normalizeExpandedEncoded(afterCollapseOne))

        val afterCollapseTwo = ServiceCategoryId.toggleExpandedEncoded(
            currentEncoded = afterCollapseOne,
            categoryName = ServiceCategoryId.LEARNING_MANAGEMENT.name
        )
        assertEquals("SCHEDULE_MANAGEMENT", afterCollapseTwo)

        // 4. 사용자가 모든 영역을 접더라도("") 빈 문자열로 유지되어야 하며 기본 펼침으로 덮어쓰지 않음
        val afterCollapseAll = ServiceCategoryId.toggleExpandedEncoded(
            currentEncoded = afterCollapseTwo,
            categoryName = ServiceCategoryId.SCHEDULE_MANAGEMENT.name
        )
        assertEquals("", afterCollapseAll)
        assertEquals("", ServiceCategoryId.normalizeExpandedEncoded(afterCollapseAll))
        assertEquals(emptySet<String>(), ServiceCategoryId.decodeExpandedSet(afterCollapseAll))

        // 5. 구버전 BELL_MANAGEMENT 단독 토큰 매핑 및 알 수 없는 식별자 제거
        assertEquals(
            "EXAM_OPERATION,LEARNING_MANAGEMENT",
            ServiceCategoryId.normalizeExpandedEncoded("LEARNING_MANAGEMENT,SETTINGS,UNKNOWN,BELL_MANAGEMENT")
        )
    }

    @Test
    fun backupHelper_preservesAllServicesExpandedStateAcrossSettingsRestore() {
        val partialRestored = BackupHelper.normalizeAppSettings(
            mapOf("all_services_expanded_categories" to "LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT")
        )
        assertEquals(
            "LEARNING_MANAGEMENT,SCHEDULE_MANAGEMENT",
            partialRestored?.get("all_services_expanded_categories")
        )

        val legacyRestored = BackupHelper.normalizeAppSettings(
            mapOf("all_services_expanded_categories" to "SETTINGS,BELL_MANAGEMENT")
        )
        assertEquals(
            "EXAM_OPERATION",
            legacyRestored?.get("all_services_expanded_categories")
        )

        val allCollapsedRestored = BackupHelper.normalizeAppSettings(
            mapOf("all_services_expanded_categories" to "")
        )
        assertEquals("", allCollapsedRestored?.get("all_services_expanded_categories"))
    }
}
