package com.example.ui.features.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.viewmodel.NavigationViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 검색(SearchActivity) 전용 ViewModel.
 *
 * - Application 범위 [AppContainer]에서 공용 예약·그룹·음원·설정 데이터를 직접 참조합니다.
 */
class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository

    val allSchedules: StateFlow<List<SoundSchedule>> = soundRepository.allSchedules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val allGroups: StateFlow<List<SoundGroup>> = soundRepository.allGroups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val allCustomSounds: StateFlow<List<CustomSound>> = soundRepository.allCustomSounds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val developerModeEnabled: StateFlow<Boolean> = settingsRepository.developerModeEnabled

    private val _selectedTab = MutableStateFlow(NavigationViewModel.BELL_TAB_INDEX)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    fun setSelectedTab(tabIndex: Int) {
        if (tabIndex in 0..5) {
            _selectedTab.value = tabIndex
        }
    }
}
