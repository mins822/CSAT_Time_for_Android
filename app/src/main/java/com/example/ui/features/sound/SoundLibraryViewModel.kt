package com.example.ui.features.sound

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppContainer
import com.example.data.model.CustomSound
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 사운드 보관함(사용자 음원 라이브러리) 기능 전용 ViewModel.
 *
 * - [AppContainer.soundRepository]를 통해 커스텀 음원 목록 조회, 추가, 삭제를 관리합니다.
 */
class SoundLibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.get(application)
    val soundRepository = container.soundRepository
    val settingsRepository = container.appSettingsRepository

    val customSounds: StateFlow<List<CustomSound>> = soundRepository.allCustomSounds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val defaultVolume: StateFlow<Float> = settingsRepository.defaultVolume

    fun addCustomSound(name: String, uriPath: String) {
        viewModelScope.launch {
            soundRepository.insertCustomSound(
                CustomSound(name = name, uriPath = uriPath)
            )
        }
    }

    fun deleteCustomSound(customSound: CustomSound) {
        viewModelScope.launch {
            soundRepository.deleteCustomSound(customSound)
        }
    }
}
