package com.example.data.local

import android.content.Context
import com.example.data.repository.ProgressManagementRepository
import com.example.data.repository.SubjectManagementRepository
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
    data class Ready(val importResult: LegacyImportResult? = null) : LearningDataReadiness
    data class Failed(val reason: String) : LearningDataReadiness
}

/**
 * 학습 관리 계층 공용 비동기 DI 컨테이너.
 *
 * - MainApplication.onCreate() 또는 최초 접근 시 백그라운드(`Dispatchers.IO`)에서 Room DB 초기화 및
 *   레거시 JSON 이관(`LegacyProgressImporter`)을 비차단으로 실행합니다.
 * - Repository 생성자는 UI/메인 스레드를 블로킹하지 않습니다(`runBlocking` 제거).
 * - 모든 Activity/Pane/ViewModel은 단일 `AppContainer` 인스턴스를 공유합니다.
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
                        initializeInternal(forceReverify = false)
                    }
                }
            }
        }
        return this
    }

    fun retryInitialization() {
        scope.launch {
            initializeInternal(forceReverify = true)
        }
    }

    suspend fun initializeBlockingForWork(forceReverify: Boolean = false): LearningDataReadiness {
        initLaunched = true
        return initializeInternal(forceReverify = forceReverify)
    }

    private suspend fun initializeInternal(forceReverify: Boolean): LearningDataReadiness = initMutex.withLock {
        if (!forceReverify && _learningReadiness.value is LearningDataReadiness.Ready) {
            return _learningReadiness.value
        }
        _learningReadiness.value = LearningDataReadiness.Loading
        return try {
            val importResult = LegacyProgressImporter.importIfNeeded(
                context = appContext,
                db = db,
                forceReverify = forceReverify
            )
            progressRepository.awaitInitialSync()
            // subjectRepository도 접근하여 Flow 구독 준비
            subjectRepository
            val ready = LearningDataReadiness.Ready(importResult)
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
