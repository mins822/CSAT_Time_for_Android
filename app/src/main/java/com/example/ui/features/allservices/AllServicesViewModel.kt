package com.example.ui.features.allservices

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.data.local.AppContainer
import com.example.ui.screens.ServiceCategoryId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 전체 서비스(AllServicesActivity) 전용 ViewModel.
 *
 * - Application 범위 [AppContainer]를 공유하여 설정·음원·학습 데이터를 단일 소스로 참조합니다.
 * - 스마트폰 단일 화면 및 태블릿 2분할 상세 전환 상태를 관리합니다.
 */
class AllServicesViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val settingsRepository = container.appSettingsRepository
    val soundRepository = container.soundRepository

    private val _destinationKey = MutableStateFlow<String?>(null)
    val destinationKey: StateFlow<String?> = _destinationKey.asStateFlow()

    private val _expandedCategoriesEncoded = MutableStateFlow(
        ServiceCategoryId.encodeExpandedSet(ServiceCategoryId.defaultExpandedIds)
    )
    val expandedCategoriesEncoded: StateFlow<String> = _expandedCategoriesEncoded.asStateFlow()

    private val _selectedSettingsCategoryId = MutableStateFlow<String?>(null)
    val selectedSettingsCategoryId: StateFlow<String?> = _selectedSettingsCategoryId.asStateFlow()

    private val _mobileSettingsDetailCategoryId = MutableStateFlow<String?>(null)
    val mobileSettingsDetailCategoryId: StateFlow<String?> = _mobileSettingsDetailCategoryId.asStateFlow()

    private val _pendingScrollIndex = MutableStateFlow<Int?>(null)
    val pendingScrollIndex: StateFlow<Int?> = _pendingScrollIndex.asStateFlow()

    fun setDestinationKey(key: String?) {
        _destinationKey.value = key
    }

    fun toggleCategoryExpanded(categoryId: String) {
        val current = ServiceCategoryId.decodeExpandedSet(_expandedCategoriesEncoded.value).toMutableSet()
        if (!current.add(categoryId)) {
            current.remove(categoryId)
        }
        _expandedCategoriesEncoded.value = ServiceCategoryId.encodeExpandedSet(current)
    }

    fun setSelectedSettingsCategoryId(categoryId: String?) {
        _selectedSettingsCategoryId.value = categoryId
    }

    fun setMobileSettingsDetailCategoryId(categoryId: String?) {
        _mobileSettingsDetailCategoryId.value = categoryId
    }

    fun setPendingScrollIndex(index: Int?) {
        _pendingScrollIndex.value = index
    }

    /**
     * 내부 하위 화면 스택(모바일 설정 세부 -> 설정 목록 -> 전체 서비스 루트)을 한 단계 뒤로 이동합니다.
     * 루트 상태이면 false를 반환해 Activity를 종료하도록 안내합니다.
     */
    fun consumeBackStep(): Boolean {
        if (_mobileSettingsDetailCategoryId.value != null) {
            _mobileSettingsDetailCategoryId.value = null
            return true
        }
        if (_destinationKey.value != null) {
            _destinationKey.value = null
            _selectedSettingsCategoryId.value = null
            return true
        }
        return false
    }
}
