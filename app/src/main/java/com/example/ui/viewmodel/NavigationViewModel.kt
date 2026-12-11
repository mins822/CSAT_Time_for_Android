package com.example.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow

/**
 * 내비게이션 컴포넌트(NavHost / NavBackStackEntry)에 스코프되어
 * 앱 프로세스 종료 및 재생성(Process Recreation) 이후에도 활성 탭 인덱스와
 * 설정 목록-세부정보 선택 상태를 안전하게 복원하는 ViewModel입니다.
 */
class NavigationViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    /** 현재 활성화된 탭 인덱스 (기본값: 1 = '타종') */
    val activeTabIndex: StateFlow<Int> = savedStateHandle.getStateFlow(
        KEY_ACTIVE_TAB_INDEX,
        DEFAULT_TAB_INDEX
    )

    /**
     * 예약(0) 화면이 종속되는 상위 타종/스톱워치 탭 인덱스 (1 = 타종, 2 = 스톱워치).
     * 예약 화면은 파일상 분리되어 있으나 내비게이션·복귀 로직은 항상 타종 계열에 종속됩니다.
     */
    val parentBellTabIndex: StateFlow<Int> = savedStateHandle.getStateFlow(
        KEY_PARENT_BELL_TAB_INDEX,
        BELL_TAB_INDEX
    )

    /** 태블릿 2분할 및 공통 설정 대분류 선택 식별자 (초기값: null = 미선택 상태) */
    val selectedSettingsCategoryId: StateFlow<String?> = savedStateHandle.getStateFlow(
        KEY_SETTINGS_CATEGORY_ID,
        null
    )

    /** 스마트폰 단일 영역 설정 화면에서 현재 열려 있는 세부정보 대분류 식별자 (null이면 대분류 목록 표시) */
    val mobileSettingsDetailCategoryId: StateFlow<String?> = savedStateHandle.getStateFlow(
        KEY_MOBILE_SETTINGS_DETAIL_ID,
        null
    )

    /** 전체 서비스(5) 내 현재 활성화된 하위 화면 경로 (null = 전체 서비스 허브 루트) */
    val allServicesDestinationKey: StateFlow<String?> = savedStateHandle.getStateFlow(
        KEY_ALL_SERVICES_DESTINATION,
        null
    )

    /** 전체 서비스 2개 영역의 펼침 상태 (기본값: 타종 관리·학습 관리 모두 펼침) */
    val expandedServiceCategoriesEncoded: StateFlow<String> = savedStateHandle.getStateFlow(
        KEY_EXPANDED_SERVICES,
        DEFAULT_EXPANDED_SERVICES
    )

    fun selectTab(tabIndex: Int) {
        val sanitized = if (tabIndex in 0..5) tabIndex else DEFAULT_TAB_INDEX
        if (sanitized == BELL_TAB_INDEX || sanitized == STOPWATCH_TAB_INDEX || sanitized == ALL_SERVICES_TAB_INDEX) {
            savedStateHandle[KEY_PARENT_BELL_TAB_INDEX] = sanitized
        }
        savedStateHandle[KEY_ACTIVE_TAB_INDEX] = sanitized
    }

    /** 타종(1), 스톱워치(2), 또는 전체 서비스(5)에서 예약 관리(0) 화면으로 진입하며 호출 화면을 기록 */
    fun openReservationFromBell(fromTabIndex: Int = parentBellTabIndex.value) {
        val ownerTab = when (fromTabIndex) {
            STOPWATCH_TAB_INDEX -> STOPWATCH_TAB_INDEX
            ALL_SERVICES_TAB_INDEX -> ALL_SERVICES_TAB_INDEX
            else -> BELL_TAB_INDEX
        }
        savedStateHandle[KEY_PARENT_BELL_TAB_INDEX] = ownerTab
        savedStateHandle[KEY_ACTIVE_TAB_INDEX] = RESERVATION_TAB_INDEX
    }

    /** 예약 관리(0) 화면을 종료하고 진입했던 이전 상위 화면(타종/스톱워치/전체 서비스)으로 복귀 */
    fun exitReservationToBell(): Int {
        val targetTab = when (parentBellTabIndex.value) {
            STOPWATCH_TAB_INDEX -> STOPWATCH_TAB_INDEX
            ALL_SERVICES_TAB_INDEX -> ALL_SERVICES_TAB_INDEX
            else -> BELL_TAB_INDEX
        }
        savedStateHandle[KEY_ACTIVE_TAB_INDEX] = targetTab
        return targetTab
    }

    fun selectSettingsCategory(categoryId: String?) {
        savedStateHandle[KEY_SETTINGS_CATEGORY_ID] = categoryId
    }

    fun setMobileSettingsDetailCategory(categoryId: String?) {
        savedStateHandle[KEY_MOBILE_SETTINGS_DETAIL_ID] = categoryId
        if (categoryId != null) {
            savedStateHandle[KEY_SETTINGS_CATEGORY_ID] = categoryId
        }
    }

    fun setAllServicesDestination(destinationKey: String?) {
        savedStateHandle[KEY_ALL_SERVICES_DESTINATION] = destinationKey
        if (destinationKey != DEST_SETTINGS_KEY) {
            savedStateHandle[KEY_MOBILE_SETTINGS_DETAIL_ID] = null
        }
    }

    fun openAllServicesHub() {
        savedStateHandle[KEY_ALL_SERVICES_DESTINATION] = null
        savedStateHandle[KEY_MOBILE_SETTINGS_DETAIL_ID] = null
    }

    fun openSubordinateSettings(categoryId: String? = null, openMobileDetail: Boolean = false) {
        savedStateHandle[KEY_ALL_SERVICES_DESTINATION] = DEST_SETTINGS_KEY
        if (categoryId != null) {
            savedStateHandle[KEY_SETTINGS_CATEGORY_ID] = categoryId
            if (openMobileDetail) {
                savedStateHandle[KEY_MOBILE_SETTINGS_DETAIL_ID] = categoryId
            }
        }
    }

    fun toggleServiceCategoryExpanded(categoryName: String) {
        savedStateHandle[KEY_EXPANDED_SERVICES] =
            com.example.ui.screens.ServiceCategoryId.toggleExpandedEncoded(
                currentEncoded = expandedServiceCategoriesEncoded.value,
                categoryName = categoryName
            )
    }

    companion object {
        const val ROUTE_MAIN_NAVIGATION = "main_navigation_shell"
        const val RESERVATION_TAB_INDEX = 0
        const val BELL_TAB_INDEX = 1
        const val STOPWATCH_TAB_INDEX = 2
        const val ALL_SERVICES_TAB_INDEX = 5
        const val SETTINGS_TAB_INDEX = ALL_SERVICES_TAB_INDEX
        const val DEFAULT_TAB_INDEX = BELL_TAB_INDEX

        fun isBellOwnedTab(tabIndex: Int): Boolean =
            tabIndex == RESERVATION_TAB_INDEX ||
                tabIndex == BELL_TAB_INDEX ||
                tabIndex == STOPWATCH_TAB_INDEX

        private const val DEST_SETTINGS_KEY = "SETTINGS"
        private const val DEFAULT_EXPANDED_SERVICES = "BELL_MANAGEMENT,LEARNING_MANAGEMENT"

        private const val KEY_ACTIVE_TAB_INDEX = "nav_active_tab_index"
        private const val KEY_PARENT_BELL_TAB_INDEX = "nav_parent_bell_tab_index"
        private const val KEY_SETTINGS_CATEGORY_ID = "nav_settings_category_id"
        private const val KEY_MOBILE_SETTINGS_DETAIL_ID = "nav_mobile_settings_detail_id"
        private const val KEY_ALL_SERVICES_DESTINATION = "nav_all_services_destination"
        private const val KEY_EXPANDED_SERVICES = "nav_expanded_service_categories"
    }
}
