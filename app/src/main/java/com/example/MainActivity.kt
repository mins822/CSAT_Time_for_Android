package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.alarm.AppExecutionState
import com.example.alarm.AppStateManager
import com.example.alarm.PlaybackLogger
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.MainLayout
import com.example.ui.components.ActivePlaybackDialog
import com.example.ui.components.EditGroupDialog
import com.example.ui.components.EditScheduleDialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.graphics.VulkanFramePacingController
import com.example.ui.graphics.VulkanRenderEngine
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.SoundViewModel
import androidx.lifecycle.lifecycleScope
import com.example.update.PlayAppUpdateController
import com.example.utils.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val viewModel: SoundViewModel by viewModels()
    private var pendingRestoreUri by mutableStateOf<Uri?>(null)
    private var targetRefreshRateHz: Float = 60f
    private lateinit var vulkanFramePacingController: VulkanFramePacingController
    private lateinit var playUpdateController: PlayAppUpdateController

    /** 첫 프레임 이후 업데이트 단계가 시작되기 전에는 Play Core 호출(서비스 바인딩/IPC)을 피합니다. */
    @Volatile
    private var isPlayUpdateStageReady = false

    private val playUpdateFlowLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (::playUpdateController.isInitialized) {
            playUpdateController.onUpdateFlowActivityResult(result.resultCode)
        }
    }

    private val systemPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { resultMap ->
        var extraDiagnosticInfo = ""
        if (com.example.alarm.LiveUpdateSupport.canRequestPromotion) {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            val canPromote = com.example.alarm.LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
            val promotedPermissionGranted = resultMap["android.permission.POST_PROMOTED_NOTIFICATIONS"]

            if (promotedPermissionGranted == false || !canPromote) {
                extraDiagnosticInfo = " | [Android 16 POST_PROMOTED_NOTIFICATIONS 진단] Granted: $promotedPermissionGranted, canPostPromotedNotifications(): $canPromote. 원인 분석: POST_PROMOTED_NOTIFICATIONS는 normal|appops 보호 수준 권한으로 일반 런타임 팝업 승인만으로 바로 유효화되지 않을 수 있으며, 앱 알림 세부 설정('실시간 정보 / Live Update') 스위치가 꺼져있거나 AppOps 정책상 비활성화되어 있을 수 있습니다."
            } else {
                extraDiagnosticInfo = " | [Android 16 POST_PROMOTED_NOTIFICATIONS 진단] Granted: true, canPostPromotedNotifications(): true (정상 승격 가능 상태)"
            }
        }

        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_PERMISSION_RESULT",
            "사용자 권한 요청 처리 결과 (ActivityResult, 결과: $resultMap$extraDiagnosticInfo)"
        )
    }

    private val screenStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    AppStateManager.setScreenInteractive(false)
                    PlaybackLogger.logEventIfEnabled(
                        this@MainActivity,
                        "APP_LIFECYCLE_SCREEN_OFF",
                        "화면 꺼짐 감지 (SCREEN_OFF) - UI 렌더링/애니메이션 정지"
                    )
                }
                Intent.ACTION_SCREEN_ON -> {
                    AppStateManager.setScreenInteractive(true)
                    PlaybackLogger.logEventIfEnabled(
                        this@MainActivity,
                        "APP_LIFECYCLE_SCREEN_ON",
                        "화면 켜짐 감지 (SCREEN_ON)"
                    )
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // DB 파일 열기를 가장 먼저 백그라운드에서 시작해 창 설정·첫 컴포지션과 병렬로 진행
        com.example.data.local.AppContainer.get(applicationContext).warmUpDatabaseAsync()

        val isInitialProcessLaunch = savedInstanceState == null
        val splashScreen = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppStateManager.setForegroundVisible(true)
        playUpdateController = PlayAppUpdateController(applicationContext)
        // 화면 켜짐/꺼짐 리시버 등록(ActivityManager IPC)은 첫 프레임 이후 2단계에서 수행합니다.
        // 1. Log Activity Lifecycle OnCreate
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LIFECYCLE_ON_CREATE",
            "MainActivity onCreate 호출 (앱 최초/재실행 액티비티 생성 시작)"
        )

        // 2. Log Intent Information
        val action = intent?.action
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LAUNCH_INTENT_CHECK",
            "앱 인텐트 확인 (Action: ${action ?: "NONE"}, Data: ${intent?.dataString ?: "NONE"})"
        )

        // 3. Log Device Display Mode (Smartphone vs Tablet / Foldable)
        val config = resources.configuration
        val screenWidthDp = config.screenWidthDp
        val isWideScreen = screenWidthDp >= 600
        val deviceModeStr = if (isWideScreen) {
            "태블릿 혹은 폴더블 모드 (Wide Screen, sw${screenWidthDp}dp)"
        } else {
            "스마트폰 모드 (Compact Screen, sw${screenWidthDp}dp)"
        }
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LAUNCH_DEVICE_MODE",
            "디바이스 화면 모드 감지: $deviceModeStr"
        )

        // 스플래시 화면은 즉시 통과시키고 메인 화면에서 스켈레톤 및 프레임 분산 배치로 부드럽게 전환
        splashScreen.setKeepOnScreenCondition { false }

        // 1단계(첫 프레임 전): 필수 윈도우 설정 및 비차단 캐시 역량(peekCapabilities)만 사용해 첫 프레임 지연 최소화
        val initialVulkanCapabilities = VulkanRenderEngine.peekCapabilities()
        targetRefreshRateHz = VulkanRenderEngine.configureVulkanAcceleratedWindow(this)
        vulkanFramePacingController = VulkanFramePacingController(this)

        setContent {
            var vulkanCapabilities by remember { mutableStateOf(initialVulkanCapabilities) }

            LaunchedEffect(Unit) {
                // 2단계(첫 프레임 표시 직후): 저우선순위 백그라운드에서 Vulkan 역량 확정 및 공용 AGSL 셰이더 준비
                androidx.compose.runtime.withFrameNanos { }
                registerScreenStateReceiverIfNeeded()
                VulkanRenderEngine.warmUpVulkanShaders(
                    this@MainActivity,
                    com.example.ui.components.AMBIENT_VULKAN_SHADER_SOURCE,
                    com.example.ui.components.CLOTH_LIFT_VULKAN_SHADER_SOURCE
                ) { resolvedCaps ->
                    runOnUiThread { vulkanCapabilities = resolvedCaps }
                }
                com.example.ui.components.prewarmClothLiftShaderAsync()
                com.example.ui.components.prewarmAmbientVulkanShaderAsync()
                com.example.ui.screens.timer.prewarmCsatMembraneShaderAsync()
                // 알림 채널 생성은 NotificationManager IPC이므로 메인 스레드 밖에서 수행
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.example.alarm.NotificationChannels.ensureAll(this@MainActivity)
                }
                // 타종/스톱워치 화면이 바로 필요로 하는 활성 세션 복구만 먼저 수행 (학습 초기화는 아래 3단계로 지연)
                com.example.data.local.AppContainer.get(this@MainActivity).ensureAsync(
                    com.example.data.local.AppContainer.Need.TIMER_SESSION
                )

                // 3단계(유휴 시간): 첫 프레임 표시 후 지연 워밍업 및 보조 진단·권한 요청 실행
                // (타종 탭 최초 진입 시 예약 탭 데이터 로드를 기다리며 2초 블로킹하지 않음)
                kotlinx.coroutines.delay(350L)
                viewModel.warmUpAfterFirstFrame()
                kotlinx.coroutines.delay(600)
                // 권한 요청 팝업(PermissionController Activity)은 권한별로 최초 1회만 띄웁니다.
                // 이전에는 거부된 권한이 하나라도 있으면 매 실행마다 시스템 Activity가 떠서 onPause→onResume이 반복되었습니다.
                requestSystemPermissions()
                if (::playUpdateController.isInitialized) {
                    playUpdateController.registerInstallListener()
                    isPlayUpdateStageReady = true
                    playUpdateController.resumeInProgressIfNeeded(playUpdateFlowLauncher)
                    playUpdateController.checkForUpdate(
                        isUserInitiated = false,
                        launcher = playUpdateFlowLauncher
                    )
                }
                // 학습 데이터 초기화(레거시 JSON 이관·동기화)는 초기 조작 구간과 IO 경합하지 않도록 충분히 늦춰 시작합니다.
                // 학습 화면은 진입 시 스스로 Need.LEARNING을 요청하므로(FeatureActivityHost/LearningDataReadinessBanner) 안전합니다.
                kotlinx.coroutines.delay(LEARNING_WARMUP_DELAY_MS)
                com.example.data.local.AppContainer.get(this@MainActivity).ensureAsync(
                    com.example.data.local.AppContainer.Need.LEARNING
                )
            }

            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val dynamicColorEnabled by viewModel.dynamicColorEnabled.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                com.example.ui.graphics.LocalVulkanCapabilities provides vulkanCapabilities,
                com.example.ui.graphics.LocalVulkanFramePacing provides vulkanFramePacingController
            ) {
                MyApplicationTheme(themeMode = themeMode, dynamicColor = dynamicColorEnabled) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                    // Handle Intent data only on fresh launch (not on OS process recreation, so NavigationViewModel's restored tab is preserved)
                    LaunchedEffect(Unit) {
                        if (isInitialProcessLaunch) {
                            val benchSeedCount = intent?.getIntExtra("com.mins822.csattime.BENCHMARK_SEED_COUNT", -1) ?: -1
                            if (benchSeedCount in 10..500) {
                                viewModel.seedBenchmarkDatasetIfRequested(benchSeedCount)
                            }
                            handleInternalTabIntent(intent)
                            dispatchIncomingBackupIntent(intent)
                        }
                    }

                    val playUpdateUiState by playUpdateController.uiState.collectAsStateWithLifecycle()

                    com.example.ui.features.navigation.NavigationShellHost(
                        activity = this@MainActivity,
                        viewModel = viewModel,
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
                            playUpdateController.openPlayStoreListing(this@MainActivity)
                        }
                    )
                }
            }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppStateManager.setForegroundVisible(true)
        if (::vulkanFramePacingController.isInitialized) {
            vulkanFramePacingController.start(targetRefreshRateHz)
        }
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LIFECYCLE_ON_START",
            "MainActivity onStart (화면 포그라운드 준비 완료 - Vulkan/ADPF ${targetRefreshRateHz.toInt()}Hz 렌더링 활성화)"
        )
    }

    override fun onResume() {
        super.onResume()
        AppStateManager.setForegroundVisible(true)
        if (::playUpdateController.isInitialized && isPlayUpdateStageReady) {
            playUpdateController.resumeInProgressIfNeeded(playUpdateFlowLauncher)
        }
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LIFECYCLE_ON_RESUME",
            "MainActivity onResume (사용자 상호작용 가능 상태 활성화)"
        )
    }

    override fun onPause() {
        super.onPause()
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LIFECYCLE_ON_PAUSE",
            "MainActivity onPause (백그라운드 전환 시작)"
        )
    }

    override fun onStop() {
        super.onStop()
        AppStateManager.setForegroundVisible(false)
        if (::vulkanFramePacingController.isInitialized) {
            vulkanFramePacingController.stop()
        }
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LIFECYCLE_ON_STOP",
            "MainActivity onStop (화면 비활성화됨 - UI/ADPF 프레임 페이싱 중단, 알람 실행 계층 유지)"
        )
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        com.example.alarm.ActivityLogTracker.logNewIntent(this, intent)
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_LAUNCH_NEW_INTENT",
            "MainActivity onNewIntent 수신 (Action: ${intent.action})"
        )
        handleInternalTabIntent(intent)
        dispatchIncomingBackupIntent(intent)
    }

    private fun dispatchIncomingBackupIntent(sourceIntent: android.content.Intent?) {
        handleIntent(sourceIntent) { uri ->
            lifecycleScope.launch(Dispatchers.IO) {
                val staged = com.example.data.backup.BackupZip.stageIncomingUri(this@MainActivity, uri)
                withContext(Dispatchers.Main) {
                    pendingRestoreUri = staged
                }
            }
        }
    }

    private fun handleInternalTabIntent(intent: android.content.Intent?) {
        val studyAction = intent?.getStringExtra(com.example.alarm.TimerWakeLockService.EXTRA_STUDY_ACTION)
        if (!studyAction.isNullOrBlank()) {
            intent.removeExtra(com.example.alarm.TimerWakeLockService.EXTRA_STUDY_ACTION)
            lifecycleScope.launch {
                val container = com.example.data.local.AppContainer.get(applicationContext)
                container.ensureAsync(
                    com.example.data.local.AppContainer.Need.LEARNING,
                    com.example.data.local.AppContainer.Need.TIMER_SESSION
                )
                val controller = container.studySessionController
                when (studyAction) {
                    com.example.alarm.TimerWakeLockService.STUDY_ACTION_FINISH -> {
                        controller.finishSessionToPendingResult()
                        com.example.alarm.TimerWakeLockService.syncStudySessionLiveState(
                            applicationContext,
                            controller.state.value
                        )
                    }
                    com.example.alarm.TimerWakeLockService.STUDY_ACTION_CANCEL_PREP -> {
                        controller.cancelPreparedSession()
                        com.example.alarm.TimerWakeLockService.syncStudySessionLiveState(
                            applicationContext,
                            controller.state.value
                        )
                    }
                }
            }
        }
        val destKey = intent?.getStringExtra(com.example.ui.AllServicesActivityLauncher.EXTRA_ALL_SERVICES_DESTINATION)
        if (!destKey.isNullOrBlank()) {
            viewModel.requestAllServicesDestination(destKey)
            return
        }
        val openTab = intent?.getIntExtra(com.example.alarm.TimerWakeLockService.EXTRA_OPEN_TAB, -1) ?: -1
        if (openTab in 0..5) {
            viewModel.selectTab(openTab)
        }
    }

    private fun handleIntent(intent: android.content.Intent?, onUriFound: (Uri) -> Unit) {
        if (intent == null) return
        val action = intent.action
        val data = intent.data
        if (android.content.Intent.ACTION_VIEW == action && data != null) {
            PlaybackLogger.logEventIfEnabled(this, "APP_LAUNCH_FILE_OPEN", "외부 파일 열기 요청 (URI: $data)")
            onUriFound(data)
        } else if (android.content.Intent.ACTION_SEND == action) {
            val uri = IntentCompat.getParcelableExtra(intent, android.content.Intent.EXTRA_STREAM, Uri::class.java)
            if (uri != null) {
                PlaybackLogger.logEventIfEnabled(this, "APP_LAUNCH_FILE_RECEIVE", "외부 파일 공유 요청 (URI: $uri)")
                onUriFound(uri)
            }
        }
    }

    private fun requestSystemPermissions() {
        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            // 참고: POST_PROMOTED_NOTIFICATIONS는 런타임 팝업 요청(dangerous) 권한이 아닌
            // 시스템 설정/AppOps 권한이므로 requestPermissions() 배열에 넣으면
            // 매 실행마다 PermissionController 액티비티가 떴다가 닫히며 onPause->onResume 프리징을 유발합니다.
            // 따라서 아래 NotificationManager.canPostPromotedNotifications()로만 상태를 확인합니다.
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        }

        val permissionStatusMap = permissions.associateWith { perm ->
            ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        }

        val ungrantedPermissions = permissions.filter { permissionStatusMap[it] != true }

        var promotedStatusInfo = ""
        if (com.example.alarm.LiveUpdateSupport.canRequestPromotion) {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            val canPromote = com.example.alarm.LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)
            promotedStatusInfo = ", canPostPromotedNotifications: $canPromote"
        }

        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_PERMISSION_CHECK",
            "앱 퍼미션 동의 상태 검사 (전체: ${permissions.size}개, 미동의: ${ungrantedPermissions.size}개 - $permissionStatusMap$promotedStatusInfo)"
        )

        if (ungrantedPermissions.isNotEmpty()) {
            val prefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            val alreadyPrompted = prefs.getStringSet(PREF_PROMPTED_PERMISSIONS, emptySet()).orEmpty()
            val notYetPrompted = ungrantedPermissions.filterNot { it in alreadyPrompted }
            if (notYetPrompted.isEmpty()) {
                PlaybackLogger.logEventIfEnabled(
                    this,
                    "APP_PERMISSION_PROMPT_SKIPPED",
                    "미동의 권한은 이미 1회 요청됨 → 시스템 권한 Activity 재실행 생략 ($ungrantedPermissions)"
                )
                return
            }
            prefs.edit().putStringSet(PREF_PROMPTED_PERMISSIONS, alreadyPrompted + notYetPrompted).apply()
            systemPermissionsLauncher.launch(notYetPrompted.toTypedArray())
        }
    }

    private var screenReceiverRegistered = false

    private fun registerScreenStateReceiverIfNeeded() {
        if (screenReceiverRegistered || isFinishing || isDestroyed) return
        val screenFilter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(screenStateReceiver, screenFilter)
        screenReceiverRegistered = true
    }

    private companion object {
        const val PREF_PROMPTED_PERMISSIONS = "runtime_permissions_prompted_v1"
        const val LEARNING_WARMUP_DELAY_MS = 5_000L
    }

    fun openPromotedNotificationSettings() {
        val settingsRepo = com.example.data.local.AppContainer.get(this).appSettingsRepository
        val blockRedirect = settingsRepo.blockNotificationSettingsRedirect.value
        if (blockRedirect) {
            PlaybackLogger.logEventIfEnabled(
                this,
                "NOTIFICATION_REDIRECT_BLOCKED",
                "[NOTIFICATION_REDIRECT_BLOCKED] '알림 설정으로의 리디렉션 차단' 옵션이 활성화되어 있어 시스템 알림 설정 화면으로 이동하지 않습니다."
            )
            Toast.makeText(
                this,
                tr("알림 설정 화면 리디렉션이 차단되어 있습니다.", "Redirect to notification settings is blocked."),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val launchResult = com.example.alarm.LiveUpdateSettingsLauncher.openWithResult(this)
        when (launchResult) {
            com.example.alarm.LiveUpdateSettingsLauncher.LaunchTarget.APP_NOTIFICATION_SETTINGS -> {
                if (com.example.alarm.LiveUpdateSupport.canRequestPromotion) {
                    val profile = com.example.alarm.LiveUpdateLogcatInspector.collectDeviceSystemProfile(this)
                    if (com.example.alarm.SamsungLiveUpdateGuide.isSamsung(profile)) {
                        Toast.makeText(
                            this,
                            com.example.alarm.SamsungLiveUpdateGuide.fallbackToastText(this),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            com.example.alarm.LiveUpdateSettingsLauncher.LaunchTarget.FAILED -> {
                Toast.makeText(
                    this,
                    tr("알림 설정 화면을 열 수 없습니다.", "Unable to open notification settings."),
                    Toast.LENGTH_SHORT
                ).show()
            }
            com.example.alarm.LiveUpdateSettingsLauncher.LaunchTarget.PROMOTED_SETTINGS -> Unit
        }
    }

    fun maybePromptPromotedNotificationAccess() {
        val settingsRepo = com.example.data.local.AppContainer.get(this).appSettingsRepository
        val liveNotificationsUserEnabled = settingsRepo.liveNotificationsEnabled.value
        val devDisableLive = settingsRepo.devDisableLiveNotifications.value
        val blockRedirect = settingsRepo.blockNotificationSettingsRedirect.value

        if (!liveNotificationsUserEnabled) {
            PlaybackLogger.logEventIfEnabled(
                this,
                "LIVE_NOTIFICATION_LOG",
                "[LIVE_NOTIFICATION_USER_DISABLED] 사용자가 앱 설정에서 실시간 알림(라이브 액티비티)을 껐습니다."
            )
            return
        }

        if (devDisableLive) {
            PlaybackLogger.logEventIfEnabled(
                this,
                "LIVE_NOTIFICATION_LOG",
                "[LIVE_NOTIFICATION_DEV_DISABLED] 개발자 옵션에서 실시간 알림이 비활성화되어 있습니다."
            )
        }

        val isLiveSupportedOs = com.example.alarm.LiveUpdateSupport.isLiveUpdateSupported
        if (isLiveSupportedOs) {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            val areNotificationsEnabled = androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()
            val canPromote = com.example.alarm.LiveUpdateSupport.canPostPromotedNotificationsSafely(nm)

            if (!areNotificationsEnabled || !canPromote || devDisableLive) {
                val logMsg = if (devDisableLive) {
                    "[LIVE_NOTIFICATION_DISABLED] 개발자 옵션에 의해 실시간 알림이 비활성화 상태입니다. 알림 수신을 원하시면 옵션을 활성화하세요."
                } else {
                    "[LIVE_NOTIFICATION_DISABLED] 실시간 정보 지원 안드로이드 OS 환경이나 실시간 알림 옵션이 비활성화되어 있습니다. 알림을 제대로 받으려면 실시간 알림 옵션을 활성화하세요."
                }
                PlaybackLogger.logEventIfEnabled(this, "LIVE_NOTIFICATION_LOG", logMsg)

                if (blockRedirect) {
                    PlaybackLogger.logEventIfEnabled(
                        this,
                        "NOTIFICATION_REDIRECT_BLOCKED",
                        "[NOTIFICATION_REDIRECT_BLOCKED] '알림 설정으로의 리디렉션 차단' 옵션이 활성화되어 있어 시스템 알림 설정 화면으로 이동하지 않았습니다."
                    )
                } else if (!devDisableLive && (!areNotificationsEnabled || !canPromote)) {
                    openPromotedNotificationSettings()
                }
            }
        }
    }

    private fun getFileNameFromUri(uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex)
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        
        if (result != null && !result!!.contains(".")) {
            val mimeType = contentResolver.getType(uri)
            if (mimeType != null) {
                val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                if (ext != null) {
                    result = "$result.$ext"
                }
            }
        }
        return result
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::playUpdateController.isInitialized) {
            playUpdateController.unregisterInstallListener()
        }
        if (::vulkanFramePacingController.isInitialized) {
            vulkanFramePacingController.stop()
        }
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenStateReceiver)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            screenReceiverRegistered = false
        }
        PlaybackLogger.logEventIfEnabled(
            this,
            "APP_EXIT_LOGGING_PAUSED",
            "MainActivity onDestroy (앱 종료 이벤트 처리 완료)"
        )
    }
}
