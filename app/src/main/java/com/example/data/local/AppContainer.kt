package com.example.data.local

import android.content.Context
import com.example.alarm.AlarmScheduler
import com.example.data.repository.AnnualStudyPlanRepository
import com.example.data.repository.AppSettingsRepository
import com.example.data.repository.DailyPlanRepository
import com.example.data.repository.PlannerRepository
import com.example.data.repository.ProgressManagementRepository
import com.example.data.repository.ScheduleDraftRepository
import com.example.data.repository.SoundRepository
import com.example.data.repository.StudyAppRepository
import com.example.data.repository.SubjectManagementRepository
import com.example.data.repository.WeeklyRoutineRepository
import com.example.domain.alarm.MockExamBellSessionTracker
import com.example.domain.alarm.StudySessionController
import com.example.domain.alarm.TimerRuntimeController
import com.example.ui.screens.timer.CsatSettingsStore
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
 * 애플리케이션 전역 공용 DI 컨테이너 (설계서 §5 단계별 지연 초기화).
 *
 * - 0단계([get]): 컨테이너 객체만 반환하며 무거운 IO 초기화(학습 마이그레이션·타이머 세션 복구)를
 *   무조건 시작하지 않습니다. 알람 수신/위젯 갱신/일정 화면 진입 시 불필요한 학습 초기화를 방지합니다.
 * - 1단계([ensure] / [ensureAsync]): 진입점이 실제로 요구하는 [Need] 단위만 선택적으로 초기화합니다.
 *   - [Need.LEARNING]: 레거시 JSON 이관(`LegacyProgressImporter`), 진도/과목 동기화
 *   - [Need.TIMER_SESSION]: 활성 스톱워치/타이머 세션 복구(`TimerRuntimeController`)
 */
class AppContainer private constructor(
    context: Context,
    dbProvider: () -> AppDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    /**
     * 콜드 스타트 최적화: Room 빌더(마이그레이션 24종 + 생성 코드 리플렉션)를 Application.onCreate()
     * 메인 스레드에서 즉시 만들지 않고, 실제 Repository/DAO 최초 접근 시점까지 지연합니다.
     */
    private val dbLazy: Lazy<AppDatabase> = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val startNs = System.nanoTime()
        val created = dbProvider()
        com.example.alarm.ActivityLogTracker.logFileIo(
            context.applicationContext,
            "FILE_IO_DB_INSTANCE_CREATED",
            "Room AppDatabase 인스턴스 지연 생성 완료 (${(System.nanoTime() - startNs) / 1_000_000}ms, thread=${Thread.currentThread().name})"
        )
        created
    }

    private val db: AppDatabase
        get() = dbLazy.value

    /** Room 인스턴스가 이미 생성되었는지 확인합니다(생성을 유발하지 않음). */
    fun isDatabaseCreated(): Boolean = dbLazy.isInitialized()
    enum class Need {
        LEARNING,
        TIMER_SESSION
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val learningMutex = Mutex()
    private val timerSessionMutex = Mutex()

    val database: AppDatabase
        get() = db

    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(appContext)
    }

    // 지연 생성(get() 호출 시 즉시 열지 않음)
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

    val csatSettingsStore: CsatSettingsStore by lazy {
        CsatSettingsStore(appContext)
    }

    val scheduleDraftRepository: ScheduleDraftRepository by lazy {
        ScheduleDraftRepository(appSettingsRepository)
    }

    val timerRuntimeController: TimerRuntimeController by lazy {
        TimerRuntimeController(
            context = appContext,
            daoProvider = { db.subjectManagementDao() },
            ioDispatcher = ioDispatcher
        )
    }

    val studyAppRepository: StudyAppRepository by lazy {
        StudyAppRepository(
            context = appContext,
            dao = db.subjectManagementDao(),
            ioDispatcher = ioDispatcher
        )
    }

    val studySessionController: StudySessionController by lazy {
        StudySessionController(
            context = appContext,
            dao = db.subjectManagementDao(),
            dailyPlanRepository = dailyPlanRepository,
            progressRepository = progressRepository,
            appSettingsRepository = appSettingsRepository,
            ioDispatcher = ioDispatcher
        )
    }

    val mockExamBellSessionTracker: MockExamBellSessionTracker by lazy {
        MockExamBellSessionTracker()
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

    val plannerRepository: PlannerRepository by lazy {
        PlannerRepository(db.plannerItemDao())
    }

    val annualStudyPlanRepository: AnnualStudyPlanRepository by lazy {
        AnnualStudyPlanRepository(db.annualStudyPlanDao())
    }

    val dailyPlanRepository: DailyPlanRepository by lazy {
        DailyPlanRepository(db.dailyPlanDao(), db)
    }

    val weeklyRoutineRepository: WeeklyRoutineRepository by lazy {
        WeeklyRoutineRepository(db.weeklyRoutineDao())
    }

    private val _learningReadiness = MutableStateFlow<LearningDataReadiness>(LearningDataReadiness.Loading)
    val learningReadiness: StateFlow<LearningDataReadiness> = _learningReadiness.asStateFlow()

    private val dbWarmUpLaunched = java.util.concurrent.atomic.AtomicBoolean(false)

    @Volatile
    private var learningInitialized = false

    @Volatile
    private var timerSessionInitialized = false

    fun isNeedInitialized(need: Need): Boolean = when (need) {
        Need.LEARNING -> learningInitialized
        Need.TIMER_SESSION -> timerSessionInitialized
    }

    /**
     * 진입점이 필요로 하는 초기화 단위([Need])만 중복 안전하게 수행합니다.
     * 이미 완료된 단위는 즉시 반환합니다.
     */
    suspend fun ensure(vararg needs: Need) {
        for (need in needs) {
            when (need) {
                Need.TIMER_SESSION -> ensureTimerSessionInternal()
                Need.LEARNING -> initializeLearningInternal(ImportMode.NORMAL)
            }
        }
    }

    /**
     * 비차단 백그라운드에서 요청된 [Need] 단위만 선택 초기화합니다.
     */
    fun ensureAsync(vararg needs: Need): AppContainer {
        val pending = needs.filterNot { isNeedInitialized(it) }
        if (pending.isNotEmpty()) {
            scope.launch {
                ensure(*pending.toTypedArray())
            }
        }
        return this
    }

    /**
     * 첫 쿼리 이전에 Room DB 파일 열기(마이그레이션·스키마 검증 포함)를 IO 스레드에서 미리 시작합니다.
     * 메인 스레드의 창 설정·첫 컴포지션과 병렬로 진행되어 최초 쿼리가 DB 오픈을 기다리는 시간을 줄입니다.
     * 이미 열려 있으면 즉시 반환하며, 실패해도 첫 쿼리에서 동일한 예외 경로로 처리되므로 여기서는 삼킵니다.
     */
    fun warmUpDatabaseAsync(): AppContainer {
        if (dbWarmUpLaunched.compareAndSet(false, true)) {
            scope.launch {
                val startNs = System.nanoTime()
                runCatching { db.openHelper.writableDatabase }
                    .onSuccess {
                        com.example.alarm.ActivityLogTracker.logFileIo(
                            appContext,
                            "FILE_IO_DB_OPEN",
                            "Room DB 파일 열기(마이그레이션·스키마 검증 포함) 완료 ${(System.nanoTime() - startNs) / 1_000_000}ms"
                        )
                    }
                    .onFailure { e ->
                        com.example.alarm.ActivityLogTracker.logFileIo(
                            appContext,
                            "FILE_IO_DB_OPEN_FAILED",
                            "Room DB 열기 실패: ${e.javaClass.simpleName}: ${e.message}"
                        )
                    }
            }
        }
        return this
    }

    /**
     * 기존 호출 호환용 전체 초기화(학습 + 타이머 세션) 비동기 트리거.
     */
    fun ensureInitializedAsync(): AppContainer =
        ensureAsync(Need.TIMER_SESSION, Need.LEARNING)

    fun retryInitialization(mode: ImportMode = ImportMode.RETRY_FAILED) {
        scope.launch {
            initializeLearningInternal(mode)
        }
    }

    suspend fun initializeBlockingForWork(forceReverify: Boolean): LearningDataReadiness =
        initializeBlockingForWork(mode = if (forceReverify) ImportMode.RETRY_FAILED else ImportMode.NORMAL)

    suspend fun initializeBlockingForWork(mode: ImportMode = ImportMode.NORMAL): LearningDataReadiness {
        ensureTimerSessionInternal()
        return initializeLearningInternal(mode)
    }

    private suspend fun ensureTimerSessionInternal() = timerSessionMutex.withLock {
        if (timerSessionInitialized) return@withLock
        runCatching { timerRuntimeController.restoreActiveSessionFromDb() }
        runCatching { studySessionController.restoreActiveSessionFromDb() }
        timerSessionInitialized = true
    }

    private suspend fun initializeLearningInternal(mode: ImportMode): LearningDataReadiness = learningMutex.withLock {
        if (mode == ImportMode.NORMAL && learningInitialized && _learningReadiness.value is LearningDataReadiness.Ready) {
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
            progressRepository.awaitInitialSync()
            // subjectRepository도 접근하여 Flow 구독 준비
            subjectRepository
            val unresolved = db.subjectManagementDao().getUnresolvedQuarantineCountOnce()
            val ready = LearningDataReadiness.Ready(
                importResult = importResult,
                unresolvedQuarantineCount = unresolved
            )
            learningInitialized = true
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

        /**
         * 0단계 진입: 싱글턴 객체만 반환하며 무거운 IO 초기화를 자동 실행하지 않습니다.
         */
        fun get(context: Context): AppContainer {
            return instance ?: synchronized(this) {
                val appContext = context.applicationContext
                instance ?: AppContainer(
                    context = appContext,
                    dbProvider = { AppDatabase.getDatabase(appContext) }
                ).also { instance = it }
            }
        }

        fun createForTesting(
            context: Context,
            db: AppDatabase,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): AppContainer = AppContainer(
            context = context.applicationContext,
            dbProvider = { db },
            ioDispatcher = ioDispatcher
        )

        internal fun createLazyForTesting(
            context: Context,
            dbProvider: () -> AppDatabase,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): AppContainer = AppContainer(
            context = context.applicationContext,
            dbProvider = dbProvider,
            ioDispatcher = ioDispatcher
        )
    }
}
