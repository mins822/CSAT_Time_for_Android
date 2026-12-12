package com.example.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.alarm.PlaybackLogger
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallErrorCode
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PlayUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    DOWNLOADED,
    INSTALLING,
    UNAVAILABLE,
    ERROR
}

data class PlayUpdateUiState(
    val status: PlayUpdateStatus = PlayUpdateStatus.IDLE,
    val availableVersionCode: Int? = null,
    val updatePriority: Int = 0,
    val bytesDownloaded: Long = 0L,
    val totalBytesToDownload: Long = 0L,
    val isFlexibleAllowed: Boolean = false,
    val isImmediateAllowed: Boolean = false,
    val lastCheckedAtMillis: Long? = null,
    val errorCode: Int? = null,
    val errorMessage: String? = null
) {
    val downloadProgress: Float?
        get() = if (status == PlayUpdateStatus.DOWNLOADING && totalBytesToDownload > 0L) {
            (bytesDownloaded.toFloat() / totalBytesToDownload.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }

    val isBusy: Boolean
        get() = status == PlayUpdateStatus.CHECKING ||
            status == PlayUpdateStatus.DOWNLOADING ||
            status == PlayUpdateStatus.INSTALLING
}

/**
 * Google Play In-App Updates(AppUpdateManager) 상태 및 실행 제어기.
 * - 앱 시작 시 자동 확인(유연한 업데이트 기본, 우선순위 >= 4 즉시 업데이트)
 * - onResume 시 진행 중이던 즉시 업데이트 재개 및 다운로드 완료 상태 감지
 * - 설정 > 앱 정보 화면에서의 수동 업데이트 확인 및 Play 스토어 이동 지원
 */
class PlayAppUpdateController(
    private val appContext: Context
) {
    private val appUpdateManager: AppUpdateManager by lazy(LazyThreadSafetyMode.NONE) {
        AppUpdateManagerFactory.create(appContext)
    }

    private val _uiState = MutableStateFlow(PlayUpdateUiState())
    val uiState: StateFlow<PlayUpdateUiState> = _uiState.asStateFlow()

    private var latestUpdateInfo: AppUpdateInfo? = null
    private var hasAutoPromptedThisSession: Boolean = false
    private var isListenerRegistered: Boolean = false

    private val installStateListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.PENDING -> {
                _uiState.update {
                    it.copy(
                        status = PlayUpdateStatus.DOWNLOADING,
                        bytesDownloaded = 0L,
                        totalBytesToDownload = state.totalBytesToDownload().coerceAtLeast(0L),
                        errorCode = null,
                        errorMessage = null
                    )
                }
            }
            InstallStatus.DOWNLOADING -> {
                _uiState.update {
                    it.copy(
                        status = PlayUpdateStatus.DOWNLOADING,
                        bytesDownloaded = state.bytesDownloaded().coerceAtLeast(0L),
                        totalBytesToDownload = state.totalBytesToDownload().coerceAtLeast(0L),
                        errorCode = null,
                        errorMessage = null
                    )
                }
            }
            InstallStatus.DOWNLOADED -> {
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "PLAY_UPDATE_DOWNLOADED",
                    "Play Store 업데이트 다운로드 완료 (설치 대기 중)"
                )
                _uiState.update {
                    it.copy(
                        status = PlayUpdateStatus.DOWNLOADED,
                        bytesDownloaded = state.totalBytesToDownload().coerceAtLeast(it.bytesDownloaded),
                        totalBytesToDownload = state.totalBytesToDownload().coerceAtLeast(it.totalBytesToDownload),
                        errorCode = null,
                        errorMessage = null
                    )
                }
            }
            InstallStatus.INSTALLING -> {
                _uiState.update { it.copy(status = PlayUpdateStatus.INSTALLING) }
            }
            InstallStatus.INSTALLED -> {
                _uiState.update {
                    it.copy(
                        status = PlayUpdateStatus.UP_TO_DATE,
                        bytesDownloaded = 0L,
                        totalBytesToDownload = 0L,
                        errorCode = null,
                        errorMessage = null
                    )
                }
            }
            InstallStatus.CANCELED -> {
                _uiState.update {
                    it.copy(
                        status = if (latestUpdateInfo?.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
                            PlayUpdateStatus.UPDATE_AVAILABLE
                        } else {
                            PlayUpdateStatus.IDLE
                        },
                        bytesDownloaded = 0L,
                        totalBytesToDownload = 0L
                    )
                }
            }
            InstallStatus.FAILED -> {
                val errCode = state.installErrorCode()
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "PLAY_UPDATE_INSTALL_FAILED",
                    "Play Store 업데이트 설치 실패 (errorCode=$errCode)"
                )
                _uiState.update {
                    it.copy(
                        status = PlayUpdateStatus.ERROR,
                        errorCode = errCode,
                        errorMessage = "install_failed_$errCode"
                    )
                }
            }
            else -> Unit
        }
    }

    fun registerInstallListener() {
        if (isListenerRegistered) return
        runCatching {
            appUpdateManager.registerListener(installStateListener)
            isListenerRegistered = true
        }
    }

    fun unregisterInstallListener() {
        if (!isListenerRegistered) return
        runCatching {
            appUpdateManager.unregisterListener(installStateListener)
        }
        isListenerRegistered = false
    }

    fun checkForUpdate(
        isUserInitiated: Boolean,
        launcher: ActivityResultLauncher<IntentSenderRequest>?
    ) {
        if (_uiState.value.status == PlayUpdateStatus.CHECKING) return
        if (isUserInitiated) {
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.CHECKING,
                    errorCode = null,
                    errorMessage = null
                )
            }
        }

        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    handleAppUpdateInfo(
                        info = info,
                        isUserInitiated = isUserInitiated,
                        launcher = launcher
                    )
                }
                .addOnFailureListener { exception ->
                    handleUpdateCheckFailure(exception, isUserInitiated)
                }
        }.onFailure { exception ->
            handleUpdateCheckFailure(exception, isUserInitiated)
        }
    }

    fun resumeInProgressIfNeeded(
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        runCatching {
            appUpdateManager.appUpdateInfo
                .addOnSuccessListener { info ->
                    latestUpdateInfo = info
                    when {
                        info.installStatus() == InstallStatus.DOWNLOADED -> {
                            _uiState.update {
                                it.copy(
                                    status = PlayUpdateStatus.DOWNLOADED,
                                    availableVersionCode = info.availableVersionCode(),
                                    lastCheckedAtMillis = System.currentTimeMillis()
                                )
                            }
                        }
                        info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> {
                            startUpdateFlow(info, AppUpdateType.IMMEDIATE, launcher)
                        }
                    }
                }
        }
    }

    fun startAvailableUpdate(
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        val cachedInfo = latestUpdateInfo
        if (cachedInfo != null &&
            cachedInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
        ) {
            val type = selectPreferredUpdateType(cachedInfo)
            if (type != null) {
                startUpdateFlow(cachedInfo, type, launcher)
                return
            }
        }
        checkForUpdate(isUserInitiated = true, launcher = launcher)
    }

    fun completeDownloadedUpdate() {
        runCatching {
            appUpdateManager.completeUpdate()
        }.onFailure { exception ->
            PlaybackLogger.logEventIfEnabled(
                appContext,
                "PLAY_UPDATE_COMPLETE_ERROR",
                "Play Store 업데이트 완료 호출 실패: ${exception.message}"
            )
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.ERROR,
                    errorMessage = exception.localizedMessage
                )
            }
        }
    }

    fun onUpdateFlowActivityResult(resultCode: Int) {
        when (resultCode) {
            Activity.RESULT_OK -> {
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "PLAY_UPDATE_FLOW_RESULT",
                    "Play Store 업데이트 흐름 승인됨 (RESULT_OK)"
                )
            }
            Activity.RESULT_CANCELED -> {
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "PLAY_UPDATE_FLOW_RESULT",
                    "사용자가 Play Store 업데이트를 취소함 (RESULT_CANCELED)"
                )
                _uiState.update {
                    it.copy(
                        status = if (latestUpdateInfo?.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
                            PlayUpdateStatus.UPDATE_AVAILABLE
                        } else {
                            PlayUpdateStatus.IDLE
                        }
                    )
                }
            }
            ActivityResult.RESULT_IN_APP_UPDATE_FAILED -> {
                PlaybackLogger.logEventIfEnabled(
                    appContext,
                    "PLAY_UPDATE_FLOW_RESULT",
                    "Play Store 업데이트 흐름 실패 (RESULT_IN_APP_UPDATE_FAILED)"
                )
                _uiState.update {
                    it.copy(
                        status = PlayUpdateStatus.ERROR,
                        errorMessage = "update_flow_failed"
                    )
                }
            }
        }
    }

    fun openPlayStoreListing(context: Context) {
        val pkg = context.packageName
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(marketIntent)
        } catch (_: ActivityNotFoundException) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
            ).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(webIntent) }
        }
    }

    private fun handleAppUpdateInfo(
        info: AppUpdateInfo,
        isUserInitiated: Boolean,
        launcher: ActivityResultLauncher<IntentSenderRequest>?
    ) {
        latestUpdateInfo = info
        val nowMs = System.currentTimeMillis()
        val flexAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
        val immAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)

        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.DOWNLOADED,
                    availableVersionCode = info.availableVersionCode(),
                    updatePriority = info.updatePriority(),
                    isFlexibleAllowed = flexAllowed,
                    isImmediateAllowed = immAllowed,
                    lastCheckedAtMillis = nowMs,
                    errorCode = null,
                    errorMessage = null
                )
            }
            return
        }

        if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.UPDATE_AVAILABLE,
                    availableVersionCode = info.availableVersionCode(),
                    updatePriority = info.updatePriority(),
                    isFlexibleAllowed = flexAllowed,
                    isImmediateAllowed = immAllowed,
                    lastCheckedAtMillis = nowMs,
                    errorCode = null,
                    errorMessage = null
                )
            }
            if (launcher != null && immAllowed) {
                startUpdateFlow(info, AppUpdateType.IMMEDIATE, launcher)
            }
            return
        }

        if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE) {
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.UPDATE_AVAILABLE,
                    availableVersionCode = info.availableVersionCode(),
                    updatePriority = info.updatePriority(),
                    isFlexibleAllowed = flexAllowed,
                    isImmediateAllowed = immAllowed,
                    lastCheckedAtMillis = nowMs,
                    errorCode = null,
                    errorMessage = null
                )
            }
            PlaybackLogger.logEventIfEnabled(
                appContext,
                "PLAY_UPDATE_AVAILABLE",
                "Play Store 새 업데이트 감지 (versionCode=${info.availableVersionCode()}, priority=${info.updatePriority()}, flex=$flexAllowed, imm=$immAllowed)"
            )
            val chosenType = selectPreferredUpdateType(info)
            if (launcher != null && chosenType != null && (isUserInitiated || !hasAutoPromptedThisSession)) {
                hasAutoPromptedThisSession = true
                startUpdateFlow(info, chosenType, launcher)
            }
            return
        }

        if (info.updateAvailability() == UpdateAvailability.UPDATE_NOT_AVAILABLE) {
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.UP_TO_DATE,
                    availableVersionCode = null,
                    updatePriority = 0,
                    isFlexibleAllowed = false,
                    isImmediateAllowed = false,
                    lastCheckedAtMillis = nowMs,
                    errorCode = null,
                    errorMessage = null
                )
            }
            PlaybackLogger.logEventIfEnabled(
                appContext,
                "PLAY_UPDATE_UP_TO_DATE",
                "Play Store 업데이트 확인 결과: 최신 버전 사용 중"
            )
            return
        }

        _uiState.update {
            it.copy(
                status = PlayUpdateStatus.UNAVAILABLE,
                lastCheckedAtMillis = nowMs,
                errorCode = null,
                errorMessage = null
            )
        }
    }

    private fun selectPreferredUpdateType(info: AppUpdateInfo): Int? {
        val priority = info.updatePriority()
        val immAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
        val flexAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
        return when {
            priority >= HIGH_PRIORITY_THRESHOLD && immAllowed -> AppUpdateType.IMMEDIATE
            flexAllowed -> AppUpdateType.FLEXIBLE
            immAllowed -> AppUpdateType.IMMEDIATE
            else -> null
        }
    }

    private fun startUpdateFlow(
        info: AppUpdateInfo,
        updateType: Int,
        launcher: ActivityResultLauncher<IntentSenderRequest>
    ) {
        val started = runCatching {
            appUpdateManager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.newBuilder(updateType).build()
            )
        }.onFailure { exception ->
            PlaybackLogger.logEventIfEnabled(
                appContext,
                "PLAY_UPDATE_FLOW_ERROR",
                "Play Store 업데이트 창 실행 실패: ${exception.message}"
            )
            _uiState.update {
                it.copy(
                    status = PlayUpdateStatus.ERROR,
                    errorMessage = exception.localizedMessage
                )
            }
        }.getOrDefault(false)

        if (!started && _uiState.value.status == PlayUpdateStatus.CHECKING) {
            _uiState.update { it.copy(status = PlayUpdateStatus.UPDATE_AVAILABLE) }
        }
    }

    private fun handleUpdateCheckFailure(
        exception: Throwable,
        isUserInitiated: Boolean
    ) {
        val nowMs = System.currentTimeMillis()
        val installErrorCode = (exception as? InstallException)?.errorCode
        val isStoreUnavailable = installErrorCode == InstallErrorCode.ERROR_APP_NOT_OWNED ||
            installErrorCode == InstallErrorCode.ERROR_PLAY_STORE_NOT_FOUND ||
            installErrorCode == InstallErrorCode.ERROR_API_NOT_AVAILABLE ||
            installErrorCode == InstallErrorCode.ERROR_INVALID_REQUEST

        PlaybackLogger.logEventIfEnabled(
            appContext,
            "PLAY_UPDATE_CHECK_FAILED",
            "Play Store 업데이트 확인 불가/실패 (userInitiated=$isUserInitiated, errorCode=$installErrorCode, msg=${exception.message})"
        )

        _uiState.update {
            it.copy(
                status = if (isStoreUnavailable) PlayUpdateStatus.UNAVAILABLE else PlayUpdateStatus.ERROR,
                lastCheckedAtMillis = nowMs,
                errorCode = installErrorCode,
                errorMessage = exception.localizedMessage
            )
        }
    }

    companion object {
        private const val HIGH_PRIORITY_THRESHOLD = 4
    }
}
