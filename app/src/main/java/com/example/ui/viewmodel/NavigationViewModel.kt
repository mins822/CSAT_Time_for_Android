package com.example.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 내비게이션 컴포넌트(NavHost / NavBackStackEntry)에 스코프되어
 * 앱 프로세스 종료 및 재생성(Process Recreation) 시 활성 탭과 전체 서비스 영역 펼침 상태만 복원하고,
 * 전체 서비스 내 열었던 하위 옵션 및 종속 설정 선택 상태는 메모리에만 유지하는 ViewModel입니다.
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

    /** 태블릿 2분할 및 공통 설정 대분류 선택 식별자 (메모리 전용, 앱 재시작 시 null 초기화) */
    private val _selectedSettingsCategoryId = MutableStateFlow<String?>(null)
    val selectedSettingsCategoryId: StateFlow<String?> = _selectedSettingsCategoryId.asStateFlow()

    /** 스마트폰 단일 영역 설정 화면에서 현재 열려 있는 세부정보 대분류 식별자 (메모리 전용, 앱 재시작 시 null 초기화) */
    private val _mobileSettingsDetailCategoryId = MutableStateFlow<String?>(null)
    val mobileSettingsDetailCategoryId: StateFlow<String?> = _mobileSettingsDetailCategoryId.asStateFlow()

    /** 전체 서비스(5) 내 현재 활성화된 하위 화면 경로 (메모리 전용, null = 전체 서비스 허브 루트) */
    private val _allServicesDestinationKey = MutableStateFlow<String?>(null)
    val allServicesDestinationKey: StateFlow<String?> = _allServicesDestinationKey.asStateFlow()

    /** 전체 서비스 3개 영역의 펼침 상태 (기본값: 시험 운영·학습 관리·일정 관리 모두 펼침) */
    val expandedServiceCategoriesEncoded: StateFlow<String> = savedStateHandle.getStateFlow(
        KEY_EXPANDED_SERVICES,
        DEFAULT_EXPANDED_SERVICES
    )

    fun selectTab(tabIndex: Int) {
        val sanitized = if (tabIndex in 0..5) tabIndex else DEFAULT_TAB_INDEX
        if (sanitized == BELL_TAB_INDEX || sanitized == STOPWATCH_TAB_INDEX || sanitized == ALL_SERVICES_TAB_INDEX) {
            savedStateHandle[KEY_PARENT_BELL_TAB_INDEX] = sanitized
        }
        if (sanitized != ALL_SERVICES_TAB_INDEX &&
            sanitized != RESERVATION_TAB_INDEX &&
            sanitized != GROUP_MANAGEMENT_TAB_INDEX &&
            sanitized != SOUND_LIBRARY_TAB_INDEX
        ) {
            openAllServicesHub()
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
        _selectedSettingsCategoryId.value = categoryId
    }

    fun setMobileSettingsDetailCategory(categoryId: String?) {
        _mobileSettingsDetailCategoryId.value = categoryId
        if (categoryId != null) {
            _selectedSettingsCategoryId.value = categoryId
        }
    }

    fun setAllServicesDestination(destinationKey: String?) {
        _allServicesDestinationKey.value = destinationKey
        if (destinationKey != DEST_SETTINGS_KEY) {
            _mobileSettingsDetailCategoryId.value = null
            _selectedSettingsCategoryId.value = null
        }
    }

    fun openAllServicesHub() {
        _allServicesDestinationKey.value = null
        _mobileSettingsDetailCategoryId.value = null
        _selectedSettingsCategoryId.value = null
    }

    fun openSubordinateSettings(categoryId: String? = null, openMobileDetail: Boolean = false) {
        _allServicesDestinationKey.value = DEST_SETTINGS_KEY
        if (categoryId != null) {
            _selectedSettingsCategoryId.value = categoryId
            if (openMobileDetail) {
                _mobileSettingsDetailCategoryId.value = categoryId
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
        const val GROUP_MANAGEMENT_TAB_INDEX = 3
        const val SOUND_LIBRARY_TAB_INDEX = 4
        const val ALL_SERVICES_TAB_INDEX = 5
        const val SETTINGS_TAB_INDEX = ALL_SERVICES_TAB_INDEX
        const val DEFAULT_TAB_INDEX = BELL_TAB_INDEX

        fun isBellOwnedTab(tabIndex: Int): Boolean =
            tabIndex == RESERVATION_TAB_INDEX ||
                tabIndex == BELL_TAB_INDEX ||
                tabIndex == STOPWATCH_TAB_INDEX

        private const val DEST_SETTINGS_KEY = "SETTINGS"
        private val DEFAULT_EXPANDED_SERVICES =
            com.example.ui.screens.ServiceCategoryId.defaultExpandedEncoded()

        private const val KEY_ACTIVE_TAB_INDEX = "nav_active_tab_index"
        private const val KEY_PARENT_BELL_TAB_INDEX = "nav_parent_bell_tab_index"
        private const val KEY_EXPANDED_SERVICES = "nav_expanded_service_categories"
    }
}
