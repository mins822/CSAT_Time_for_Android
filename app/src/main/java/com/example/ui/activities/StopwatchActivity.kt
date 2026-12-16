package com.example.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.TimerScreen
import com.example.ui.viewmodel.SoundViewModel

class StopwatchActivity : ComponentActivity() {
    private val soundViewModel: SoundViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FeatureActivityHost(activity = this) {
                TimerScreen(
                    onPlayAlarmSound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
                    viewModel = soundViewModel,
                    isStopwatchMode = true,
                    isActiveTab = true,
                    onNavigateToReservationTab = {
                        AllServicesActivityLauncher.launchMainReservationTab(this)
                    },
                    onSwitchToBellMode = {
                        AllServicesActivityLauncher.launchMainBellTab(this)
                        finish()
                    }
                )
            }
        }
    }
}
