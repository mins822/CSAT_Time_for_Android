package com.mins822.csattime.navigation

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.alarm.AppStateManager
import com.example.alarm.TimerWakeLockService
import com.example.data.backup.BackupZip
import com.example.ui.FeatureActivityHost
import com.example.ui.features.navigation.NavigationShellHost
import com.example.ui.viewmodel.SoundViewModel
import com.example.update.PlayAppUpdateController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 공통 네비게이션(하단 바 / 사이드바 / 모바일 드로어 / 탭 호스트) 독립 실행 Activity.
 *
 * - 패키지 규격: `com.mins822.csattime.navigation`
 * - [NavigationShellHost]를 통해 기존 [com.example.ui.MainLayout] UI를 100% 동일하게 유지하면서
 *   특정 탭 진입([TimerWakeLockService.EXTRA_OPEN_TAB]) 및 백업 파일 복원 흐름을 독립 처리합니다.
 */
class NavigationActivity : ComponentActivity() {
    private val soundViewModel: SoundViewModel by viewModels()
    private lateinit var playUpdateController: PlayAppUpdateController
    private var pendingRestoreUri by mutableStateOf<Uri?>(null)

    private val playUpdateFlowLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (::playUpdateController.isInitialized) {
            playUpdateController.onUpdateFlowActivityResult(result.resultCode)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val isInitialLaunch = savedInstanceState == null
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppStateManager.setForegroundVisible(true)
        playUpdateController = PlayAppUpdateController(applicationContext)
        playUpdateController.registerInstallListener()

        if (isInitialLaunch) {
            applyNavigationIntent(intent)
        }

        setContent {
            val playUpdateUiState by playUpdateController.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                soundViewModel.warmUpAfterFirstFrame()
            }

            FeatureActivityHost(activity = this) {
                NavigationShellHost(
                    activity = this,
                    viewModel = soundViewModel,
                    pendingRestoreUri = pendingRestoreUri,
                    onClearPendingRestoreUri = { pendingRestoreUri = null },
                    playUpdateUiState = playUpdateUiState,
                    onCheckForPlayUpdate = {
                        playUpdateController.checkForUpdate(
                            isUserInitiated = true,
                            launcher = playUpdateFlowLauncher
                        )
                    },
                    onStartPlayUpdate = {
                        playUpdateController.startAvailableUpdate(playUpdateFlowLauncher)
                    },
                    onCompletePlayUpdate = {
                        playUpdateController.completeDownloadedUpdate()
                    },
                    onOpenPlayStoreListing = {
                        playUpdateController.openPlayStoreListing(this)
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppStateManager.setForegroundVisible(true)
        if (::playUpdateController.isInitialized) {
            playUpdateController.resumeInProgressIfNeeded(playUpdateFlowLauncher)
        }
    }

    override fun onStop() {
        super.onStop()
        AppStateManager.setForegroundVisible(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyNavigationIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::playUpdateController.isInitialized) {
            playUpdateController.unregisterInstallListener()
        }
    }

    private fun applyNavigationIntent(sourceIntent: Intent?) {
        if (sourceIntent == null) return
        val openTab = sourceIntent.getIntExtra(TimerWakeLockService.EXTRA_OPEN_TAB, -1)
        if (openTab in 0..5) {
            soundViewModel.selectTab(openTab)
        }
        val action = sourceIntent.action
        val data = sourceIntent.data
        val incomingUri: Uri? = when {
            Intent.ACTION_VIEW == action && data != null -> data
            Intent.ACTION_SEND == action ->
                IntentCompat.getParcelableExtra(sourceIntent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (incomingUri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val staged = BackupZip.stageIncomingUri(this@NavigationActivity, incomingUri)
                withContext(Dispatchers.Main) {
                    pendingRestoreUri = staged
                }
            }
        }
    }
}
