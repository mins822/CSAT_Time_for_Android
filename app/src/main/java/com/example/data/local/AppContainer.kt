package com.example.data.local

import android.content.Context
import com.example.alarm.AlarmScheduler
import com.example.data.repository.AppSettingsRepository
import com.example.data.repository.ProgressManagementRepository
import com.example.data.repository.ScheduleDraftRepository
import com.example.data.repository.SoundRepository
import com.example.data.repository.SubjectManagementRepository
import com.example.domain.alarm.TimerRuntimeController
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface LearningDataReadiness {
    data object Loading : LearningDataReadiness
    data class Ready(
        val importResult: LegacyImportResult? = null,
        val unresolvedQuarantineCount: Int = importResult?.quarantinedCount ?: 0
    ) : LearningDataReadiness
    data class Failed(val reason: String) : LearningDataReadiness
}

/**
 * 애플리케이션 전역 공용 DI 컨테이너.
 *
 * - MainApplication.onCreate() 또는 최초 접근 시 백그라운드(`Dispatchers.IO`)에서 Room DB 초기화,
 *   레거시 JSON 이관(`LegacyProgressImporter`), 활성 타이머 세션 복구(`TimerRuntimeController`)를 비차단으로 실행합니다.
 * - `soundRepository`, `appSettingsRepository`, `scheduleDraftRepository`, `timerRuntimeController`를
 *   싱글턴으로 보관하여 다중 Activity 환경에서도 모든 기능이 동일한 원본과 실행 상태를 공유합니다.
 */
class AppContainer private constructor(
    context: Context,
    private val db: AppDatabase = AppDatabase.getDatabase(context.applicationContext),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val initMutex = Mutex()

    val database: AppDatabase
        get() = db

    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(appContext)
    }

    // 지연 생성(ensureInitializedAsync 경로에서 즉시 열지 않음)
    val soundRepository: SoundRepository by lazy {
        SoundRepository(
            db = db,
            soundDao = db.soundDao(),
            alarmScheduler = alarmScheduler,
            appContext = appContext
        )
    }

    val appSettingsRepository: AppSettingsRepository by lazy {
        AppSettingsRepository(appContext)
    }

    val scheduleDraftRepository: ScheduleDraftRepository by lazy {
        ScheduleDraftRepository(appSettingsRepository)
    }

    val timerRuntimeController: TimerRuntimeController by lazy {
        TimerRuntimeController(
            context = appContext,
            dao = db.subjectManagementDao(),
            ioDispatcher = ioDispatcher
        )
    }

    val progressRepository: ProgressManagementRepository by lazy {
        ProgressManagementRepository(
            context = appContext,
            overrideDao = db.subjectManagementDao(),
            ioDispatcher = ioDispatcher
        )
    }

    val subjectRepository: SubjectManagementRepository by lazy {
        SubjectManagementRepository(
            dao = db.subjectManagementDao(),
            progressRepository = progressRepository,
            ioDispatcher = ioDispatcher
        )
    }

    private val _learningReadiness = MutableStateFlow<LearningDataReadiness>(LearningDataReadiness.Loading)
    val learningReadiness: StateFlow<LearningDataReadiness> = _learningReadiness.asStateFlow()

    @Volatile
    private var initLaunched = false

    fun ensureInitializedAsync(): AppContainer {
        if (!initLaunched) {
            synchronized(this) {
                if (!initLaunched) {
                    initLaunched = true
                    scope.launch {
                        initializeInternal(ImportMode.NORMAL)
                    }
                }
            }
        }
        return this
    }

    fun retryInitialization(mode: ImportMode = ImportMode.RETRY_FAILED) {
        scope.launch {
            initializeInternal(mode)
        }
    }

    suspend fun initializeBlockingForWork(forceReverify: Boolean): LearningDataReadiness =
        initializeBlockingForWork(mode = if (forceReverify) ImportMode.RETRY_FAILED else ImportMode.NORMAL)

    suspend fun initializeBlockingForWork(mode: ImportMode = ImportMode.NORMAL): LearningDataReadiness {
        initLaunched = true
        return initializeInternal(mode)
    }

    private suspend fun initializeInternal(mode: ImportMode): LearningDataReadiness = initMutex.withLock {
        if (mode == ImportMode.NORMAL && _learningReadiness.value is LearningDataReadiness.Ready) {
            return _learningReadiness.value
        }
        if (mode != ImportMode.VERIFY_ONLY) {
            _learningReadiness.value = LearningDataReadiness.Loading
        }
        return try {
            val importResult = LegacyProgressImporter.importIfNeeded(
                context = appContext,
                db = db,
                mode = mode
            )
            runCatching { timerRuntimeController.restoreActiveSessionFromDb() }
            progressRepository.awaitInitialSync()
            // subjectRepository도 접근하여 Flow 구독 준비
            subjectRepository
            val unresolved = db.subjectManagementDao().getUnresolvedQuarantineCountOnce()
            val ready = LearningDataReadiness.Ready(
                importResult = importResult,
                unresolvedQuarantineCount = unresolved
            )
            _learningReadiness.value = ready
            ready
        } catch (t: Throwable) {
            val failed = LearningDataReadiness.Failed(t.message ?: "Learning data initialization failed")
            _learningReadiness.value = failed
            failed
        }
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun get(context: Context): AppContainer {
            val container = instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
            return container.ensureInitializedAsync()
        }

        fun createForTesting(
            context: Context,
            db: AppDatabase,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): AppContainer = AppContainer(
            context = context.applicationContext,
            db = db,
            ioDispatcher = ioDispatcher
        )
    }
}
