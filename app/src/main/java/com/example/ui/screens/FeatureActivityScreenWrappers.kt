package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.ProgressAllDisplayMode
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.BasePageLayout
import com.example.ui.components.TopSafeZoneSpacer
import com.example.ui.components.fadingVerticalScrollEdges
import com.example.ui.screens.timer.CsatAdaptiveMetrics
import com.example.ui.screens.timer.CsatBuilderModal
import com.example.ui.screens.timer.CsatInfoModal
import com.example.ui.screens.timer.CsatPalettes
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.screens.timer.CsatToastOverlay
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch

@Composable
fun ExamOperationStandaloneScreen(
    initialItem: ExamOperationItemId,
    initialInfoSectionIndex: Int = -1,
    examOperationViewModel: com.example.ui.features.exam.ExamOperationViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenSoundLibrary: () -> Unit,
    onJumpToBellTab: (startNodeId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding

    val soundViewModel: SoundViewModel = viewModel()
    val timerVm: CsatTimerViewModel = viewModel()
    val csatState by timerVm.uiState.collectAsStateWithLifecycle()
    val allCustomSounds by examOperationViewModel.allCustomSounds.collectAsStateWithLifecycle()
    val audioStreamUsageMode by soundViewModel.audioStreamUsageMode.collectAsStateWithLifecycle()
    val defaultVolume by examOperationViewModel.defaultVolume.collectAsStateWithLifecycle()
    val isTestingSound by soundViewModel.isTestingSound.collectAsStateWithLifecycle()
    val developerModeEnabled by examOperationViewModel.developerModeEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(initialItem) {
        examOperationViewModel.setActiveExamItem(initialItem)
        timerVm.setExecutionCapable(initialItem == ExamOperationItemId.EXAM_HALL_MODE)
    }

    LaunchedEffect(allCustomSounds) {
        timerVm.syncCustomSounds(allCustomSounds)
    }

    var infoSectionIndex by remember { mutableIntStateOf(initialInfoSectionIndex.coerceAtLeast(0)) }
    LaunchedEffect(initialInfoSectionIndex) {
        if (initialInfoSectionIndex >= 0) {
            infoSectionIndex = initialInfoSectionIndex
            timerVm.openInfoModal()
        }
    }

    val englishAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            var displayName: String? = null
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && cursor.moveToFirst()) {
                        displayName = cursor.getString(nameIdx)
                    }
                }
            }
            timerVm.setEnglishAudioFile(uri, displayName ?: uri.lastPathSegment ?: "listening_audio")
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val json = timerVm.buildExportJson()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                timerVm.showToast(if (isKo) "타종 설정 JSON 저장 완료" else "Bell settings JSON exported")
            }.onFailure {
                timerVm.showToast(if (isKo) "JSON 저장에 실패했습니다." else "Failed to export JSON.")
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { text ->
                if (!text.isNullOrBlank()) timerVm.importSettingsJson(text)
            }.onFailure {
                timerVm.showToast(if (isKo) "JSON 파일을 읽을 수 없습니다." else "Unable to read JSON file.")
            }
        }
    }

    BackHandler(enabled = csatState.isBuilderOpen || csatState.isInfoModalOpen) {
        when {
            csatState.isBuilderOpen -> timerVm.closeBuilder()
            csatState.isInfoModalOpen -> timerVm.closeInfoModal()
        }
    }

    val isDarkChrome = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val modalPalette = remember(isDarkChrome) {
        CsatPalettes.resolve(
            pref = if (isDarkChrome) CsatThemePref.DARK else CsatThemePref.LIGHT,
            systemIsDark = isDarkChrome
        )
    }
    val modalBlurRadius by animateDpAsState(
        targetValue = if (csatState.isBuilderOpen || csatState.isInfoModalOpen) 18.dp else 0.dp,
        animationSpec = tween(240),
        label = "standaloneExamModalBlurRadius"
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize().testTag("standalone_exam_operation_screen")) {
        val modalMetrics = remember(maxWidth, maxHeight) {
            CsatAdaptiveMetrics.from(maxWidth, maxHeight)
        }

        BasePageLayout(
            horizontalPadding = 0.dp,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && modalBlurRadius > 0.dp) {
                        Modifier.blur(modalBlurRadius)
                    } else {
                        Modifier
                    }
                )
        ) {
            val scrollState = rememberScrollState()
            BindScrollToClothTracker(scrollState.isScrollInProgress)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .fadingVerticalScrollEdges(scrollState)
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPadding, vertical = 12.dp)
            ) {
                TopSafeZoneSpacer()
                AllServicesSubDetailHeader(
                    title = initialItem.localizedTitle(),
                    subtitle = initialItem.localizedShortDescription(),
                    icon = initialItem.icon,
                    showBackButton = true,
                    onBack = onBack
                )
                Spacer(modifier = Modifier.height(18.dp))
                when (initialItem) {
                    ExamOperationItemId.BELL_MANAGEMENT -> ExamOperationBellManagementPane(
                        cardShape = cardShape,
                        csatState = csatState,
                        autoExpandJson = false,
                        autoExpandPresets = false,
                        onOpenBuilder = { timerVm.openBuilder(initialStep = 1) },
                        onExportJson = { exportJsonLauncher.launch("csat_bell_settings.json") },
                        onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        onSelectBookmarkFolder = timerVm::setActiveBookmarkFolder,
                        onCreateFolder = timerVm::createBookmarkFolder,
                        onDeleteFolder = timerVm::deleteBookmarkFolder,
                        onSaveCurrentBookmark = { name, folderId ->
                            timerVm.saveCurrentAsBookmark(name = name, folderId = folderId, useBuilderDraft = false)
                        },
                        onApplyBookmark = { bm -> timerVm.applyBookmark(bm, toDraftOnly = false) },
                        onRenameBookmark = timerVm::renameBookmark,
                        onOverwriteBookmark = timerVm::overwriteBookmarkWithCurrent,
                        onDuplicateBookmark = timerVm::duplicateBookmark,
                        onDeleteBookmark = timerVm::deleteBookmarkWithUndo,
                        onUndoDeleteBookmark = timerVm::restoreDeletedBookmark,
                        onToggleKeepScreenOn = timerVm::setKeepScreenOn
                    )
                    ExamOperationItemId.EXAM_HALL_MODE -> ExamHallModeDetailPane(
                        cardShape = cardShape,
                        csatState = csatState,
                        onToggleExamHallEnabled = timerVm::setExamHallEnabled,
                        onToggleStandalonePreview = timerVm::toggleExamHallStandalone,
                        onTestExamHallSound = timerVm::testExamHallSound,
                        onReseedSchedule = timerVm::reseedExamHallSchedule,
                        onSelectSeat = timerVm::selectExamHallSeat,
                        onVolumeChange = timerVm::setExamHallVolume,
                        onStudentCountChange = timerVm::setExamHallStudentCount,
                        onToggleAmbientAir = timerVm::setExamHallAmbientAir
                    )
                    ExamOperationItemId.BELL_SOUND_MANAGEMENT -> BellSoundManagementDetailPane(
                        cardShape = cardShape,
                        csatState = csatState,
                        onBellVolumeChange = timerVm::setBellVolume,
                        audioStreamUsageMode = audioStreamUsageMode,
                        onAudioStreamUsageModeChange = { soundViewModel.setAudioStreamUsageMode(it) },
                        defaultVolume = defaultVolume,
                        onDefaultVolumeChange = { soundViewModel.setDefaultVolume(it) },
                        isTestingSound = isTestingSound,
                        onTestPlaySound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
                        onStopTestSound = { soundViewModel.stopTestSound() },
                        onPickEnglishAudio = { englishAudioPicker.launch(arrayOf("audio/*")) },
                        onClearEnglishAudio = { timerVm.setEnglishAudioFile(null, null) },
                        onEnglishVolumeChange = timerVm::setEnglishVolume,
                        onOpenSoundLibrary = onOpenSoundLibrary
                    )
                    ExamOperationItemId.EXAM_TIMETABLE -> ExamTimetableDetailPane(
                        cardShape = cardShape,
                        csatState = csatState,
                        onSelectTimetableMode = timerVm::setTimetableMode,
                        onScheduleTimeChange = timerVm::setScheduledStartHm,
                        onToggleScheduleActive = timerVm::toggleScheduledStart,
                        onOpenTimetableInfo = {
                            infoSectionIndex = 0
                            timerVm.openInfoModal()
                        },
                        onOpenBuilder = { timerVm.openBuilder(initialStep = 1) }
                    )
                }
                Spacer(modifier = Modifier.height(36.dp))
            }
        }

        CsatBuilderModal(
            state = csatState,
            palette = modalPalette,
            metrics = modalMetrics,
            previewState = csatState.previewState,
            onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
            onClose = timerVm::closeBuilder,
            onSetStep = timerVm::setBuilderStep,
            onMutateDraft = timerVm::mutateBuilderDraft,
            onUndo = timerVm::undoBuilderDraft,
            onRedo = timerVm::redoBuilderDraft,
            onApplyBookmarkToDraft = { bm -> timerVm.applyBookmark(bm, toDraftOnly = true) },
            onSaveDraftAsBookmark = { name -> timerVm.saveCurrentAsBookmark(name, useBuilderDraft = true) },
            onCreateFolder = timerVm::createBookmarkFolder,
            onSelectBookmarkFolder = timerVm::setActiveBookmarkFolder,
            onRequestSave = timerVm::requestSaveBuilderDraft,
            onDismissRunningConfirm = timerVm::dismissRunningSaveConfirm,
            onConfirmRunningSave = timerVm::confirmRunningSaveAndRestart,
            onDeleteBookmark = timerVm::deleteBookmarkWithUndo,
            onMoveBookmarkToFolder = timerVm::moveBookmarkToFolder,
            onRenameFolder = timerVm::renameBookmarkFolder,
            onDeleteFolder = timerVm::deleteBookmarkFolder,
            onSaveDraftBookmarkToFolder = { name, folderId ->
                timerVm.saveCurrentAsBookmark(name = name, folderId = folderId, useBuilderDraft = true)
            }
        )

        CsatInfoModal(
            isOpen = csatState.isInfoModalOpen,
            previewState = csatState.previewState,
            developerModeEnabled = developerModeEnabled,
            audioController = timerVm.audioController,
            palette = modalPalette,
            metrics = modalMetrics,
            onJumpToNodeId = { nodeId ->
                timerVm.closeInfoModal()
                // 이 화면의 ViewModel은 곧 finish()로 폐기되므로 여기서 타종을 시작하지 않고,
                // 실제 실행 화면(BellActivity)이 해당 단계부터 시작하도록 nodeId만 전달합니다.
                onJumpToBellTab(nodeId)
            },
            onTogglePreviewBell = { code -> timerVm.audioController.togglePreview(code) },
            onClose = timerVm::closeInfoModal,
            activeNodeId = csatState.activePreset.steps.getOrNull(csatState.currentStepIndex)?.nodeId,
            englishAudioName = csatState.englishAudioName,
            initialSectionIndex = infoSectionIndex
        )

        CsatToastOverlay(
            message = csatState.toastMessage,
            palette = modalPalette,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        )
    }
}

@Composable
fun StudyPlanStandaloneScreen(
    onBack: () -> Unit,
    onOpenSubjectManagement: (String?) -> Unit,
    onOpenProgressManagement: () -> Unit,
    onOpenStudyRecords: () -> Unit,
    onOpenYearPlanner: (() -> Unit)? = null,
    onOpenWeeklyRoutine: (() -> Unit)? = null,
    onOpenDayPlanner: ((com.example.data.model.planner.PlannerDate) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_study_plan_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = LearningManagementItemId.STUDY_PLAN.localizedTitle(),
                subtitle = LearningManagementItemId.STUDY_PLAN.localizedShortDescription(),
                icon = LearningManagementItemId.STUDY_PLAN.icon,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            StudyPlanPane(
                cardShape = cardShape,
                contentHorizontalPadding = horizontalPadding,
                onOpenSubjectManagement = onOpenSubjectManagement,
                onOpenProgressManagement = onOpenProgressManagement,
                onOpenStudyRecords = onOpenStudyRecords,
                onOpenYearPlanner = onOpenYearPlanner,
                onOpenWeeklyRoutine = onOpenWeeklyRoutine,
                onOpenDayPlanner = onOpenDayPlanner
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun YearPlannerStandaloneScreen(
    onBack: () -> Unit,
    onOpenDayPlanner: ((com.example.data.model.planner.PlannerDate) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_year_planner_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = tr("연간 플래너", "Year Planner"),
                subtitle = tr("1월 ~ 12월 연간 주요 일정 및 플래너", "Jan–Dec annual plans and milestones"),
                icon = Icons.Default.CalendarMonth,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            YearPlannerPane(
                contentHorizontalPadding = horizontalPadding,
                onOpenDayPlanner = onOpenDayPlanner
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun DayPlannerStandaloneScreen(
    initialEpochDay: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    var epochDay by rememberSaveable { mutableStateOf(initialEpochDay) }
    val date = remember(epochDay) { com.example.data.model.planner.PlannerDate.fromEpochDay(epochDay) }
    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_day_planner_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = tr("일일 플래너", "Day Planner"),
                subtitle = tr("하루 계획과 학습 시간을 한 장에 기록", "Plan the day and log study time on one page"),
                icon = Icons.Default.EditCalendar,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            DayPlannerPane(
                date = date,
                onDateChange = { epochDay = it.epochDay },
                contentHorizontalPadding = horizontalPadding,
                onAddedToYear = onBack,
                onAddedToWeekly = onBack
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun WeeklyRoutineStandaloneScreen(
    onBack: () -> Unit,
    onOpenDayPlanner: ((com.example.data.model.planner.PlannerDate) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_weekly_routine_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = tr("주간 루틴", "Weekly Routine"),
                subtitle = tr("요일별 반복 학습 시간표", "Recurring weekly study blocks"),
                icon = Icons.Default.ViewWeek,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            WeeklyRoutinePane(
                contentHorizontalPadding = horizontalPadding,
                onOpenDayPlanner = onOpenDayPlanner
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun SubjectManagementStandaloneScreen(
    initialSubjectId: String? = null,
    onBack: () -> Unit,
    onOpenProgressMaterial: (String) -> Unit,
    onOpenProgressManagement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    var pendingSubjectId by remember(initialSubjectId) { mutableStateOf(initialSubjectId) }

    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_subject_management_screen")) {
        val scrollState = rememberScrollState()
        val scrollScope = rememberCoroutineScope()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = LearningManagementItemId.SUBJECT_MANAGEMENT.localizedTitle(),
                subtitle = LearningManagementItemId.SUBJECT_MANAGEMENT.localizedShortDescription(),
                icon = LearningManagementItemId.SUBJECT_MANAGEMENT.icon,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            SubjectManagementPane(
                cardShape = cardShape,
                contentHorizontalPadding = horizontalPadding,
                initialSubjectId = pendingSubjectId,
                onConsumedInitialSubjectId = { pendingSubjectId = null },
                onOpenProgressMaterial = onOpenProgressMaterial,
                onOpenProgressManagement = onOpenProgressManagement,
                onRequestScrollToTop = { scrollScope.launch { scrollState.scrollTo(0) } }
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun ProgressManagementStandaloneScreen(
    initialMaterialId: String? = null,
    progressAllDisplayMode: ProgressAllDisplayMode = ProgressAllDisplayMode.SIDE_BY_SIDE,
    progressPrimaryFirstType: MaterialType = MaterialType.COURSE,
    onBack: () -> Unit,
    onOpenSubjectManagement: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    var pendingMaterialId by remember(initialMaterialId) { mutableStateOf(initialMaterialId) }

    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_progress_management_screen")) {
        val scrollState = rememberScrollState()
        val scrollScope = rememberCoroutineScope()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = LearningManagementItemId.PROGRESS_MANAGEMENT.localizedTitle(),
                subtitle = LearningManagementItemId.PROGRESS_MANAGEMENT.localizedShortDescription(),
                icon = LearningManagementItemId.PROGRESS_MANAGEMENT.icon,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            ProgressManagementPane(
                cardShape = cardShape,
                contentHorizontalPadding = horizontalPadding,
                progressAllDisplayMode = progressAllDisplayMode,
                progressPrimaryFirstType = progressPrimaryFirstType,
                initialMaterialId = pendingMaterialId,
                onConsumedInitialMaterialId = { pendingMaterialId = null },
                onOpenSubjectManagement = onOpenSubjectManagement,
                onRequestScrollToTop = { scrollScope.launch { scrollState.scrollTo(0) } }
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun StudyRecordStandaloneScreen(
    onBack: () -> Unit,
    onOpenSubjectManagement: (String?) -> Unit,
    onOpenProgressManagement: () -> Unit,
    onAfterSave: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_study_record_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = LearningManagementItemId.STUDY_RECORD.localizedTitle(),
                subtitle = LearningManagementItemId.STUDY_RECORD.localizedShortDescription(),
                icon = LearningManagementItemId.STUDY_RECORD.icon,
                showBackButton = true,
                onBack = onBack,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
            Spacer(modifier = Modifier.height(18.dp))
            StudyRecordPane(
                cardShape = cardShape,
                contentHorizontalPadding = horizontalPadding,
                onOpenSubjectManagement = onOpenSubjectManagement,
                onOpenProgressManagement = onOpenProgressManagement,
                onAfterSave = onAfterSave
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun StudyAppsStandaloneScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_study_apps_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = horizontalPadding, vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = tr("학습 앱 연결 관리", "Connected Study Apps"),
                subtitle = tr("학습 시작 시 바로 열 앱 등록 및 관리", "Register and manage apps launched for study plans"),
                icon = Icons.Default.Apps,
                showBackButton = true,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(18.dp))
            StudyAppsSettingsDetailPane(cardShape = cardShape)
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
fun ScheduleManagementStandaloneScreen(
    initialItem: ScheduleManagementItemId,
    scheduleViewModel: com.example.ui.features.schedule.ScheduleViewModel = viewModel(),
    onBack: () -> Unit,
    onOpenReservation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = remember { RoundedCornerShape(40.dp) }
    val horizontalPadding = AppDesignDimensions.ScreenHorizontalPadding
    val activeItem by scheduleViewModel.activeScheduleItem.collectAsStateWithLifecycle()

    LaunchedEffect(initialItem) {
        scheduleViewModel.setActiveScheduleItem(initialItem)
    }

    BasePageLayout(horizontalPadding = 0.dp, modifier = modifier.fillMaxSize().testTag("standalone_schedule_management_screen")) {
        val scrollState = rememberScrollState()
        BindScrollToClothTracker(scrollState.isScrollInProgress)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .fadingVerticalScrollEdges(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = horizontalPadding, vertical = 12.dp)
        ) {
            TopSafeZoneSpacer()
            AllServicesSubDetailHeader(
                title = activeItem.localizedTitle(),
                subtitle = activeItem.localizedShortDescription(),
                icon = activeItem.icon,
                showBackButton = true,
                onBack = onBack
            )
            Spacer(modifier = Modifier.height(18.dp))
            ScheduleManagementPlaceholderPane(
                item = activeItem,
                cardShape = cardShape,
                onOpenReservation = onOpenReservation,
                scheduleViewModel = scheduleViewModel
            )
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}
