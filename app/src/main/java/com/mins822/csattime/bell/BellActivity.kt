package com.mins822.csattime.bell

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.features.bell.BellScreen
import com.example.ui.features.bell.BellViewModel
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.viewmodel.SoundViewModel

/**
 * 수능 타종(CSAT Bell) 실제 실행 화면을 독립 실행하는 Activity.
 *
 * - 패키지 규격: `com.mins822.csattime.bell`
 * - 시험 운영 설정용 [com.mins822.csattime.bellmanagement.BellManagementActivity]와
 *   구분되는 실제 타종 실행 진입점입니다.
 */
class BellActivity : ComponentActivity() {
    private val bellViewModel: BellViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()
    private val csatTimerViewModel: CsatTimerViewModel by viewModels()

    private val pendingInfoSectionIndex = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            LaunchedEffect(pendingInfoSectionIndex.intValue) {
                if (pendingInfoSectionIndex.intValue >= 0) {
                    csatTimerViewModel.openInfoModal()
                    pendingInfoSectionIndex.intValue = -1
                }
            }

            FeatureActivityHost(
                activity = this,
                requires = setOf(com.example.data.local.AppContainer.Need.TIMER_SESSION),
                shaders = setOf(
                    com.example.ui.ShaderKind.AMBIENT,
                    com.example.ui.ShaderKind.CLOTH_LIFT,
                    com.example.ui.ShaderKind.CSAT_MEMBRANE
                )
            ) {
                BellScreen(
                    onPlayAlarmSound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
                    viewModel = soundViewModel,
                    bellViewModel = bellViewModel,
                    csatTimerVm = csatTimerViewModel,
                    isActiveTab = true,
                    onNavigateToReservationTab = {
                        AllServicesActivityLauncher.launchReservation(this)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(sourceIntent: Intent?) {
        if (sourceIntent == null) return
        val infoIdx = sourceIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1)
        if (infoIdx >= 0) {
            pendingInfoSectionIndex.intValue = infoIdx
        }
    }
}
