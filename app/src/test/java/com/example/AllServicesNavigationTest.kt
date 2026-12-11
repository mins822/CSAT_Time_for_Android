package com.example

import androidx.lifecycle.SavedStateHandle
import com.example.ui.screens.AllServicesDestination
import com.example.ui.screens.BellManagementItemId
import com.example.ui.screens.LearningManagementItemId
import com.example.ui.screens.ServiceCategoryId
import com.example.ui.screens.SettingsCategoryId
import com.example.ui.viewmodel.NavigationViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 전체 서비스(All Services) 구조 개편, 기본 펼침 상태, 종속 설정 복원 및
 * 타종 관리 분리 호환성을 오프라인 JVM 단위 테스트로 검증합니다.
 */
class AllServicesNavigationTest {

    @Test
    fun allServices_defaultsToBothSectionsExpanded_andPreservesToggleOrder() {
        val navVm = NavigationViewModel(SavedStateHandle())
        val initialExpanded = ServiceCategoryId.decodeExpandedSet(navVm.expandedServiceCategoriesEncoded.value)
        assertEquals(
            setOf(
                ServiceCategoryId.BELL_MANAGEMENT.name,
                ServiceCategoryId.LEARNING_MANAGEMENT.name
            ),
            initialExpanded
        )

        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        assertEquals(
            "BELL_MANAGEMENT",
            navVm.expandedServiceCategoriesEncoded.value
        )

        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        assertEquals(
            "BELL_MANAGEMENT,LEARNING_MANAGEMENT",
            navVm.expandedServiceCategoriesEncoded.value
        )
    }

    @Test
    fun allServicesDestination_roundTripsAndFallsBackSafely() {
        assertEquals(AllServicesDestination.Hub, AllServicesDestination.deserialize(AllServicesDestination.Hub.serialize()))
        assertEquals(
            AllServicesDestination.Bell(BellManagementItemId.BELL_SETTINGS),
            AllServicesDestination.deserialize(AllServicesDestination.Bell(BellManagementItemId.BELL_SETTINGS).serialize())
        )
        assertEquals(
            AllServicesDestination.Learning(LearningManagementItemId.TEXTBOOK),
            AllServicesDestination.deserialize(AllServicesDestination.Learning(LearningManagementItemId.TEXTBOOK).serialize())
        )
        assertEquals(
            AllServicesDestination.Settings,
            AllServicesDestination.deserialize(AllServicesDestination.Settings.serialize())
        )
        assertEquals(
            AllServicesDestination.Hub,
            AllServicesDestination.deserialize(AllServicesDestination.Learning(LearningManagementItemId.RESERVATION).serialize())
        )
        assertEquals(
            LearningManagementItemId.RESERVATION,
            LearningManagementItemId.entries.last()
        )
        assertEquals(
            listOf(
                BellManagementItemId.BELL_SETTINGS,
                BellManagementItemId.BELL_CONFIGURATION,
                BellManagementItemId.ENGLISH_LISTENING,
                BellManagementItemId.SAVED_BELL_CONFIGURATIONS
            ),
            BellManagementItemId.entries
        )
        assertEquals(AllServicesDestination.Hub, AllServicesDestination.deserialize("UNKNOWN_KEY"))
    }

    @Test
    fun navigationViewModel_restoresAllServicesAndSubordinateSettingsAcrossRecreation() {
        val navVm = NavigationViewModel(SavedStateHandle())
        navVm.selectTab(NavigationViewModel.ALL_SERVICES_TAB_INDEX)
        navVm.openSubordinateSettings(categoryId = "DISPLAY", openMobileDetail = true)
        navVm.openReservationFromBell(NavigationViewModel.ALL_SERVICES_TAB_INDEX)

        val recreated = NavigationViewModel(
            SavedStateHandle(
                mapOf(
                    "nav_active_tab_index" to navVm.activeTabIndex.value,
                    "nav_parent_bell_tab_index" to navVm.parentBellTabIndex.value,
                    "nav_settings_category_id" to navVm.selectedSettingsCategoryId.value,
                    "nav_mobile_settings_detail_id" to navVm.mobileSettingsDetailCategoryId.value,
                    "nav_all_services_destination" to navVm.allServicesDestinationKey.value,
                    "nav_expanded_service_categories" to navVm.expandedServiceCategoriesEncoded.value
                )
            )
        )

        assertEquals(NavigationViewModel.RESERVATION_TAB_INDEX, recreated.activeTabIndex.value)
        assertEquals("SETTINGS", recreated.allServicesDestinationKey.value)
        assertEquals("DISPLAY", recreated.selectedSettingsCategoryId.value)
        assertEquals("DISPLAY", recreated.mobileSettingsDetailCategoryId.value)

        val returnTab = recreated.exitReservationToBell()
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, returnTab)
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, recreated.activeTabIndex.value)

        recreated.openAllServicesHub()
        assertNull(recreated.allServicesDestinationKey.value)
        assertNull(recreated.mobileSettingsDetailCategoryId.value)
    }

    @Test
    fun settingsCategoryModel_hasSevenCategoriesAndMapsLegacyAndSearchIndices() {
        val allVisible = SettingsCategoryId.visibleCategories(developerModeEnabled = true)
        assertEquals(7, allVisible.size)
        assertEquals(6, SettingsCategoryId.visibleCategories(developerModeEnabled = false).size)

        assertNull(SettingsCategoryId.fromNullableId("BELL_PLAYBACK", developerModeEnabled = true))
        assertNull(SettingsCategoryId.fromNullableId("AUDIO", developerModeEnabled = true))
        assertEquals(BellManagementItemId.BELL_SETTINGS, SettingsCategoryId.legacyBellItemForCategoryId("BELL_PLAYBACK"))
        assertEquals(BellManagementItemId.BELL_SETTINGS, SettingsCategoryId.legacyBellItemForCategoryId("AUDIO"))

        assertTrue(SettingsCategoryId.isBellManagementSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG))
        assertTrue(SettingsCategoryId.isBellManagementSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_VOLUME))
        assertFalse(SettingsCategoryId.isBellManagementSearchIndex(SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME))

        assertEquals(
            BellManagementItemId.BELL_CONFIGURATION,
            SettingsCategoryId.bellManagementItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG)
        )
        assertEquals(
            BellManagementItemId.SAVED_BELL_CONFIGURATIONS,
            SettingsCategoryId.bellManagementItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS)
        )
        assertEquals(
            BellManagementItemId.ENGLISH_LISTENING,
            SettingsCategoryId.bellManagementItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_ENGLISH_AUDIO)
        )
        assertEquals(
            BellManagementItemId.BELL_SETTINGS,
            SettingsCategoryId.bellManagementItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_SCHEDULE)
        )
    }

    @Test
    fun serviceCategoryExpandedPersistence_defaultsExpandedAndPreservesUserCollapseIncludingAllCollapsed() {
        // 1. 저장된 사용자 변경 이력이 없을 때(null) 기본값은 2개 영역 모두 펼침
        val defaultEncoded = ServiceCategoryId.normalizeExpandedEncoded(null)
        assertEquals("BELL_MANAGEMENT,LEARNING_MANAGEMENT", defaultEncoded)

        // 2. 사용자가 일부 영역을 접으면 순서를 보존한 상태로 기록 및 복원
        val afterCollapseOne = ServiceCategoryId.toggleExpandedEncoded(
            currentEncoded = defaultEncoded,
            categoryName = ServiceCategoryId.BELL_MANAGEMENT.name
        )
        assertEquals("LEARNING_MANAGEMENT", afterCollapseOne)
        assertEquals("LEARNING_MANAGEMENT", ServiceCategoryId.normalizeExpandedEncoded(afterCollapseOne))

        // 3. 사용자가 모든 영역을 접더라도("") 빈 문자열로 유지되어야 하며 기본 펼침으로 덮어쓰지 않음
        val afterCollapseAll = ServiceCategoryId.toggleExpandedEncoded(
            currentEncoded = afterCollapseOne,
            categoryName = ServiceCategoryId.LEARNING_MANAGEMENT.name
        )
        assertEquals("", afterCollapseAll)
        assertEquals("", ServiceCategoryId.normalizeExpandedEncoded(afterCollapseAll))
        assertEquals(emptySet<String>(), ServiceCategoryId.decodeExpandedSet(afterCollapseAll))

        // 4. 제거된 SETTINGS 및 알 수 없는 식별자 무시·정규화
        assertEquals(
            "BELL_MANAGEMENT,LEARNING_MANAGEMENT",
            ServiceCategoryId.normalizeExpandedEncoded("LEARNING_MANAGEMENT,SETTINGS,UNKNOWN,BELL_MANAGEMENT")
        )
    }

    @Test
    fun backupHelper_preservesAllServicesExpandedStateAcrossSettingsRestore() {
        val partialRestored = com.example.data.local.BackupHelper.normalizeAppSettings(
            mapOf("all_services_expanded_categories" to "LEARNING_MANAGEMENT")
        )
        assertEquals(
            "LEARNING_MANAGEMENT",
            partialRestored?.get("all_services_expanded_categories")
        )

        val legacyRestored = com.example.data.local.BackupHelper.normalizeAppSettings(
            mapOf("all_services_expanded_categories" to "SETTINGS,LEARNING_MANAGEMENT")
        )
        assertEquals(
            "LEARNING_MANAGEMENT",
            legacyRestored?.get("all_services_expanded_categories")
        )

        val allCollapsedRestored = com.example.data.local.BackupHelper.normalizeAppSettings(
            mapOf("all_services_expanded_categories" to "")
        )
        assertEquals("", allCollapsedRestored?.get("all_services_expanded_categories"))
    }
}
