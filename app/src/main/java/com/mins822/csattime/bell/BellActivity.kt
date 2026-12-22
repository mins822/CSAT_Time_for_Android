package com.mins822.csattime.bell

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    private var pendingStartNodeId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // 회전·프로세스 복원으로 재생성될 때 같은 시작 요청이 다시 실행되어 타종이 초기화되지 않도록
        // 시작 nodeId는 최초 생성(savedInstanceState == null)에서만 반영합니다.
        applyIntentExtras(intent, allowStartNode = savedInstanceState == null)

        setContent {
            LaunchedEffect(pendingStartNodeId) {
                val nodeId = pendingStartNodeId ?: return@LaunchedEffect
                // 첫 프레임 이후 시작해 화면 초기 구성(상태 복원)과 경합하지 않게 합니다.
                androidx.compose.runtime.withFrameNanos { }
                csatTimerViewModel.setStopwatchMode(false)
                csatTimerViewModel.startFromTimetableNodeId(nodeId)
                // 키(pendingStartNodeId)를 바꾸면 이 효과가 취소되므로 시작을 마친 뒤에 비웁니다.
                pendingStartNodeId = null
            }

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
        applyIntentExtras(intent, allowStartNode = true)
    }

    private fun applyIntentExtras(sourceIntent: Intent?, allowStartNode: Boolean) {
        if (sourceIntent == null) return
        val startNodeId = sourceIntent.getStringExtra(AllServicesActivityLauncher.EXTRA_BELL_START_NODE_ID)
        if (!startNodeId.isNullOrBlank()) {
            // 한 번 소비한 요청은 제거해 이후 재생성에서 다시 읽히지 않게 합니다.
            sourceIntent.removeExtra(AllServicesActivityLauncher.EXTRA_BELL_START_NODE_ID)
            if (allowStartNode) pendingStartNodeId = startNodeId
        }
        val infoIdx = sourceIntent.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1)
        if (infoIdx >= 0) {
            pendingInfoSectionIndex.intValue = infoIdx
        }
    }
}
