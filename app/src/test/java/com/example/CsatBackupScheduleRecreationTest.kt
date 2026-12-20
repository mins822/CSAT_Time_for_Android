package com.example

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.settings.SettingsKeyRegistry
import com.example.data.repository.AppSettingsRepository
import com.example.data.model.SoundSchedule
import com.example.domain.alarm.BackgroundBellRuntimeSnapshot
import com.example.domain.alarm.BellReservationTrigger
import com.example.domain.alarm.TimerCoordinator
import com.example.ui.components.SettingSearchResult
import com.example.ui.components.normalizeSearchToken
import com.example.ui.components.scoreSettingMatch
import com.example.ui.components.splitSearchTokens
import com.example.ui.screens.AllServicesDestination
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.LearningManagementItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.screens.ServiceCategoryId
import com.example.ui.screens.SettingsCategoryId
import com.example.ui.screens.timer.CsatSequenceConfig
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.screens.timer.CsatTimerPhase
import com.example.ui.screens.timer.CsatTimerViewModel
import com.example.ui.viewmodel.NavigationViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CsatBackupScheduleRecreationTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        TimerCoordinator.resetCoordinatorStateForTesting()
    }

    @Test
    fun jsonBackup_preservesBellConfigBookmarksDisplayAndVolumesOnImportAndRecreation() {
        val vm = CsatTimerViewModel(app)

        // 기본 화면 켜짐 유지(keepScreenOn) 초기 활성화 확인
        assertTrue(vm.uiState.value.keepScreenOn)

        // 사용자 정의 타종 구성(003~007 1교시 국어 단계), 북마크, 폴더, 테마, 블러, 음량, 시험장 설정 변경
        val customConfig = CsatSequenceConfig(
            selectedIds = listOf("003", "004", "005", "006", "007"),
            intervalSecMap = mapOf(
                "003->004" to 600,
                "004->005" to 300,
                "005->006" to 4200,
                "006->007" to 600
            ),
            mutedIds = listOf("003")
        )
        vm.openBuilder(initialStep = 1)
        vm.mutateBuilderDraft { customConfig }
        vm.requestSaveBuilderDraft()
        vm.setThemePref(CsatThemePref.SEPIA)
        vm.setKeepScreenOn(true)
        vm.setMainBellBlurAnim(false)
        vm.setPrepBellBlurAnim(true)
        vm.setBellVolume(0.75f)
        vm.setEnglishVolume(0.65f)
        vm.setExamHallVolume(55)
        vm.setExamHallStudentCount(28)
        vm.createBookmarkFolder("1교시 국어 집중")
        val folderId = vm.uiState.value.bookmarkFolders.first().id
        vm.saveCurrentAsBookmark(name = "국어 실전 타종", folderId = folderId)

        val exportedJson = vm.buildExportJson()
        assertTrue(exportedJson.contains("국어 실전 타종"))
        assertTrue(exportedJson.contains("003"))

        // 상태를 임의로 초기화한 뒤 JSON 백업 복원
        vm.setThemePref(CsatThemePref.DARK)
        vm.setKeepScreenOn(false)
        vm.setMainBellBlurAnim(true)
        vm.setPrepBellBlurAnim(false)
        vm.setBellVolume(0.2f)
        vm.setEnglishVolume(0.2f)
        vm.openBuilder(initialStep = 1)
        vm.mutateBuilderDraft {
            CsatSequenceConfig(
                selectedIds = listOf("005", "007"),
                intervalSecMap = emptyMap(),
                mutedIds = emptyList()
            )
        }
        vm.requestSaveBuilderDraft()

        val importSuccess = vm.importSettingsJson(exportedJson)
        assertTrue(importSuccess)

        val restored = vm.uiState.value
        assertEquals(listOf("003", "004", "005", "006", "007"), restored.customConfig.selectedIds)
        assertTrue(restored.customConfig.mutedIds.contains("003"))
        assertEquals(CsatThemePref.SEPIA, restored.themePref)
        assertTrue(restored.keepScreenOn)
        assertFalse(restored.mainBellBlurAnim)
        assertTrue(restored.prepBellBlurAnim)
        assertEquals(0.75f, restored.bellVolume, 0.01f)
        assertEquals(0.65f, restored.englishVolume, 0.01f)
        assertEquals(55, restored.examHallSettings.volume)
        assertEquals(28, restored.examHallSettings.studentCount)
        assertTrue(restored.bookmarks.any { it.name == "국어 실전 타종" })
        assertTrue(restored.bookmarkFolders.any { it.name == "1교시 국어 집중" })

        // 프로세스 재생성(ViewModel 재생성) 시에도 SharedPreferences로부터 동일하게 복원되는지 검증
        val recreatedVm = CsatTimerViewModel(app)
        val recreatedState = recreatedVm.uiState.value
        assertEquals(listOf("003", "004", "005", "006", "007"), recreatedState.customConfig.selectedIds)
        assertEquals(CsatThemePref.SEPIA, recreatedState.themePref)
        assertTrue(recreatedState.keepScreenOn)
        assertFalse(recreatedState.mainBellBlurAnim)
        assertTrue(recreatedState.prepBellBlurAnim)
        assertEquals(0.75f, recreatedState.bellVolume, 0.01f)
        assertEquals(0.65f, recreatedState.englishVolume, 0.01f)
        assertEquals(55, recreatedState.examHallSettings.volume)
        assertTrue(recreatedState.bookmarks.any { it.name == "국어 실전 타종" })
    }

    @Test
    fun backupHelper_normalizesAppAndCsatSettingsWhileStrippingTransientNavigationKeys() {
        val rawAppSettings = mapOf<String, Any?>(
            "themeMode" to 2,
            "defaultVolume" to 0.85f,
            "active_tab_index" to 5,
            "mobile_settings_detail_category" to "BELL_PLAYBACK",
            "developer_mode_enabled" to true
        )
        val normalizedApp = SettingsKeyRegistry.normalizeForTest(AppSettingsRepository.PREFS_NAME, rawAppSettings)
        assertEquals(2, normalizedApp["themeMode"])
        assertEquals(0.85f, normalizedApp["defaultVolume"] as Float, 0.001f)
        assertFalse(normalizedApp.containsKey("active_tab_index"))
        assertFalse(normalizedApp.containsKey("mobile_settings_detail_category"))
        assertFalse(normalizedApp.containsKey("developer_mode_enabled"))

        val rawCsatSettings = mapOf<String, Any?>(
            "themePref" to "sepia",
            "bellVolume" to 0.9f,
            "keepScreenOn" to true,
            "englishAudioUri" to "content://local/non_portable.mp3",
            "isBuilderOpen" to true
        )
        val normalizedCsat = SettingsKeyRegistry.normalizeForTest(CsatTimerViewModel.PREFS_NAME, rawCsatSettings)
        assertEquals("sepia", normalizedCsat["themePref"])
        assertEquals(true, normalizedCsat["keepScreenOn"])
        assertFalse(normalizedCsat.containsKey("englishAudioUri"))
        assertFalse(normalizedCsat.containsKey("isBuilderOpen"))

        val schedule = SoundSchedule(
            id = 10L,
            title = "1교시 국어 본령 자동 타종",
            hour = 8,
            minute = 40,
            reservationType = "bell",
            bellStartNodeId = "005"
        )
        assertEquals("BELL", schedule.normalizedReservationType())
        assertEquals("005", schedule.bellStartNodeId)
    }

    @Test
    fun scheduledBellAutoStart_triggersAndAdoptsBackgroundSnapshotOnRecreation() {
        val vm = CsatTimerViewModel(app)

        // 1. 예약 시각 설정 및 활성화 상태 보존 검증
        vm.setScheduledStartHm("08:10:00")
        vm.toggleScheduledStart(true)
        assertEquals("08:10:00", vm.uiState.value.scheduledStartHm)
        assertTrue(vm.uiState.value.scheduledStartActive)

        // 2. 예약 트리거(BellReservationTrigger)에 의한 자동 타종 시작 검증
        val customJson = """
            {
              "selectedIds": ["004", "005", "006", "007"],
              "intervalSecMap": {},
              "mutedIds": []
            }
        """.trimIndent()
        val trigger = BellReservationTrigger(
            scheduleId = 77L,
            title = "국어 영역 자동 시작",
            sequenceConfigJson = customJson,
            startNodeId = "005",
            volume = 0.9f
        )
        vm.startBellReservation(trigger)

        val runningState = vm.uiState.value
        assertFalse(runningState.isStopwatchMode)
        assertTrue(runningState.phase == CsatTimerPhase.RISE || runningState.phase == CsatTimerPhase.HOLD)
        assertEquals(0.9f, runningState.bellVolume, 0.01f)
        val activeNodeId = runningState.activePreset.steps.getOrNull(runningState.currentStepIndex)?.nodeId
        assertEquals("005", activeNodeId)

        vm.cancelTimer()
        assertTrue(
            "cancelTimer() should transition to DROP or IDLE, was ${vm.uiState.value.phase}",
            vm.uiState.value.phase == CsatTimerPhase.IDLE || vm.uiState.value.phase == CsatTimerPhase.DROP
        )

        // 3. 백그라운드 서비스에서 진행 중인 타종 세션 스냅샷 인수(프로세스 재생성 후 ViewModel 초기화 시 자동 인수) 검증
        val bgTrigger = BellReservationTrigger(
            scheduleId = 88L,
            title = "수학 영역 백그라운드 타종",
            sequenceConfigJson = null,
            startNodeId = "010",
            volume = 0.8f
        )
        TimerCoordinator.updateBackgroundBellSnapshot(
            BackgroundBellRuntimeSnapshot(
                trigger = bgTrigger,
                initialElapsedSec = 0.0,
                initialStepIndex = 0,
                startedAtRealtimeMs = SystemClock.elapsedRealtime() - 120_000L,
                firedStepIndices = setOf(0),
                isPaused = false,
                pausedElapsedSec = 0.0
            )
        )

        val recreatedVmWithBg = CsatTimerViewModel(app)
        val adoptedState = recreatedVmWithBg.uiState.value
        assertEquals(CsatTimerPhase.HOLD, adoptedState.phase)
        assertTrue(adoptedState.elapsedSec >= 115.0)
        recreatedVmWithBg.cancelTimer()
    }

    @Test
    fun navigationViewModel_restoresOriginTabAndSettingsStateAcrossProcessRecreation() {
        // 1. 타종 탭(1)에서 예약 창(0) 진입 -> 프로세스 재생성 -> 나가기 시 타종 탭(1)으로 복귀
        val handle1 = SavedStateHandle()
        val navVm1 = NavigationViewModel(handle1)
        assertEquals(NavigationViewModel.BELL_TAB_INDEX, navVm1.activeTabIndex.value)

        navVm1.openReservationFromBell(NavigationViewModel.BELL_TAB_INDEX)
        assertEquals(NavigationViewModel.RESERVATION_TAB_INDEX, navVm1.activeTabIndex.value)
        assertEquals(NavigationViewModel.BELL_TAB_INDEX, navVm1.parentBellTabIndex.value)

        // 프로세스 재생성 시뮬레이션 (동일 SavedState 상태로부터 새 NavigationViewModel 생성)
        val restoredHandle1 = SavedStateHandle(
            mapOf(
                "nav_active_tab_index" to navVm1.activeTabIndex.value,
                "nav_parent_bell_tab_index" to navVm1.parentBellTabIndex.value
            )
        )
        val recreatedNavVm1 = NavigationViewModel(restoredHandle1)
        assertEquals(NavigationViewModel.RESERVATION_TAB_INDEX, recreatedNavVm1.activeTabIndex.value)
        val targetAfterExit1 = recreatedNavVm1.exitReservationToBell()
        assertEquals(NavigationViewModel.BELL_TAB_INDEX, targetAfterExit1)
        assertEquals(NavigationViewModel.BELL_TAB_INDEX, recreatedNavVm1.activeTabIndex.value)

        // 2. 전체 서비스(5) 내 종속 설정 화면에서 예약 창(0) 진입 -> 프로세스 재생성 -> 복귀 시 전체 서비스(5) 허브로 복귀(하위 옵션 비복원, 펼침 상태만 복원)
        val handle2 = SavedStateHandle()
        val navVm2 = NavigationViewModel(handle2)
        navVm2.selectTab(NavigationViewModel.ALL_SERVICES_TAB_INDEX)
        navVm2.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        navVm2.openSubordinateSettings(categoryId = "DISPLAY", openMobileDetail = true)
        navVm2.openReservationFromBell(NavigationViewModel.ALL_SERVICES_TAB_INDEX)

        val restoredHandle2 = SavedStateHandle(
            mapOf(
                "nav_active_tab_index" to navVm2.activeTabIndex.value,
                "nav_parent_bell_tab_index" to navVm2.parentBellTabIndex.value,
                "nav_settings_category_id" to "DISPLAY",
                "nav_mobile_settings_detail_id" to "DISPLAY",
                "nav_all_services_destination" to "SETTINGS",
                "nav_expanded_service_categories" to navVm2.expandedServiceCategoriesEncoded.value
            )
        )
        val recreatedNavVm2 = NavigationViewModel(restoredHandle2)
        assertEquals(NavigationViewModel.RESERVATION_TAB_INDEX, recreatedNavVm2.activeTabIndex.value)
        assertNull(recreatedNavVm2.selectedSettingsCategoryId.value)
        assertNull(recreatedNavVm2.mobileSettingsDetailCategoryId.value)
        assertNull(recreatedNavVm2.allServicesDestinationKey.value)
        assertEquals("EXAM_OPERATION,SCHEDULE_MANAGEMENT", recreatedNavVm2.expandedServiceCategoriesEncoded.value)

        val targetAfterExit2 = recreatedNavVm2.exitReservationToBell()
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, targetAfterExit2)
        assertEquals(NavigationViewModel.ALL_SERVICES_TAB_INDEX, recreatedNavVm2.activeTabIndex.value)
        recreatedNavVm2.openAllServicesHub()
        assertNull(recreatedNavVm2.allServicesDestinationKey.value)
        assertNull(recreatedNavVm2.mobileSettingsDetailCategoryId.value)
    }

    @Test
    fun allServices_defaultsToAllThreeSectionsExpanded_andRoundTripsDestinations() {
        val navVm = NavigationViewModel(SavedStateHandle())
        val initialExpanded = ServiceCategoryId.decodeExpandedSet(navVm.expandedServiceCategoriesEncoded.value)
        assertEquals(
            setOf(
                ServiceCategoryId.EXAM_OPERATION.name,
                ServiceCategoryId.LEARNING_MANAGEMENT.name,
                ServiceCategoryId.SCHEDULE_MANAGEMENT.name
            ),
            initialExpanded
        )

        // 펼침 상태 토글 시 순서 보존 및 나머지 영역 유지
        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        val afterCollapse = ServiceCategoryId.decodeExpandedSet(navVm.expandedServiceCategoriesEncoded.value)
        assertEquals(
            setOf(
                ServiceCategoryId.EXAM_OPERATION.name,
                ServiceCategoryId.SCHEDULE_MANAGEMENT.name
            ),
            afterCollapse
        )
        navVm.toggleServiceCategoryExpanded(ServiceCategoryId.LEARNING_MANAGEMENT.name)
        assertEquals(initialExpanded, ServiceCategoryId.decodeExpandedSet(navVm.expandedServiceCategoriesEncoded.value))

        // Destination 직렬화/역직렬화 라운드트립 검증
        assertEquals(AllServicesDestination.Hub, AllServicesDestination.deserialize(AllServicesDestination.Hub.serialize()))
        assertEquals(
            AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_SOUND_MANAGEMENT),
            AllServicesDestination.deserialize(AllServicesDestination.ExamOperation(ExamOperationItemId.BELL_SOUND_MANAGEMENT).serialize())
        )
        assertEquals(
            AllServicesDestination.Learning(LearningManagementItemId.STUDY_PLAN),
            AllServicesDestination.deserialize(AllServicesDestination.Learning(LearningManagementItemId.STUDY_PLAN).serialize())
        )
        assertEquals(
            AllServicesDestination.Schedule(ScheduleManagementItemId.D_DAY),
            AllServicesDestination.deserialize(AllServicesDestination.Schedule(ScheduleManagementItemId.D_DAY).serialize())
        )
        assertEquals(
            AllServicesDestination.Settings,
            AllServicesDestination.deserialize(AllServicesDestination.Settings.serialize())
        )
    }

    @Test
    fun settingsCategoryModel_excludesBellPlaybackFromSettingsAndMapsLegacyAndSearchIndices() {
        val visibleAll = SettingsCategoryId.visibleCategories(developerModeEnabled = true)
        assertEquals(8, visibleAll.size)
        assertEquals(
            listOf(
                SettingsCategoryId.DISPLAY,
                SettingsCategoryId.VIBRATION,
                SettingsCategoryId.CONVENIENCE,
                SettingsCategoryId.STUDY_APPS,
                SettingsCategoryId.DATA_MANAGEMENT,
                SettingsCategoryId.PERMISSIONS,
                SettingsCategoryId.APP_INFO,
                SettingsCategoryId.DEVELOPER
            ),
            visibleAll
        )
        assertEquals(7, SettingsCategoryId.visibleCategories(developerModeEnabled = false).size)

        // 기존 AUDIO / BELL_PLAYBACK은 설정 카테고리에서 제외되고 시험 운영 호환 매핑으로 변환
        assertNull(SettingsCategoryId.fromNullableId("BELL_PLAYBACK", developerModeEnabled = true))
        assertNull(SettingsCategoryId.fromNullableId("AUDIO", developerModeEnabled = true))
        assertEquals(ExamOperationItemId.BELL_MANAGEMENT, SettingsCategoryId.legacyExamOperationItemForCategoryId("BELL_PLAYBACK"))
        assertEquals(ExamOperationItemId.BELL_MANAGEMENT, SettingsCategoryId.legacyExamOperationItemForCategoryId("AUDIO"))

        // 시험 운영 검색 인덱스 라우팅 검증
        assertTrue(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG))
        assertTrue(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_HALL))
        assertTrue(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_ENGLISH_AUDIO))
        assertFalse(SettingsCategoryId.isExamOperationSearchIndex(SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME))

        assertEquals(
            ExamOperationItemId.BELL_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG)
        )
        assertEquals(
            ExamOperationItemId.BELL_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_JSON)
        )
        assertEquals(
            ExamOperationItemId.BELL_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS)
        )
        assertEquals(
            ExamOperationItemId.EXAM_HALL_MODE,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_HALL)
        )
        assertEquals(
            ExamOperationItemId.BELL_SOUND_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_ENGLISH_AUDIO)
        )
        assertEquals(
            ExamOperationItemId.BELL_SOUND_MANAGEMENT,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_BELL_VOLUME)
        )
        assertEquals(
            ExamOperationItemId.EXAM_TIMETABLE,
            SettingsCategoryId.examOperationItemForSearchIndex(SettingsCategoryId.SEARCH_INDEX_EXAM_TIMETABLE)
        )
    }

    @Test
    fun searchLogic_matchesMultiTokenNormalizedQueriesAndPrioritizesShortcuts() {
        val builderShortcut = SettingSearchResult(
            title = "영역 · 타종 선택 구성 (바로가기)",
            description = "응시 과목 조합, 진행할 타종 단계 및 시간 간격 빌더 팝업을 즉시 엽니다",
            category = "오디오",
            tabIndex = 1,
            action = "OPEN_BELL_BUILDER",
            scrollIndex = 200,
            keywords = "영역 타종 선택 구성 타종설정 빌더 과목 국어 수학 영어 한국사 탐구 바로가기 햄버거"
        )
        val quickDisplayShortcut = SettingSearchResult(
            title = "빠른 화면 설정 (타종 좌측 상단 메뉴)",
            description = "전체화면, 타종 테마, 화면 켜짐 유지, 시계 블러 효과를 시계 화면에서 즉시 전환",
            category = "디자인",
            tabIndex = 1,
            action = "OPEN_QUICK_DISPLAY_MENU",
            scrollIndex = 101,
            keywords = "빠른 화면 설정 햄버거 메뉴 좌측 상단 전체화면 테마 세피아 화면 켜짐 유지 블러"
        )

        assertEquals(listOf("영역", "타종", "선택", "구성", "바로가기"), splitSearchTokens("영역 · 타종 선택 구성 (바로가기)"))
        assertEquals(listOf("영역", "타종", "선택"), splitSearchTokens("영역·타종-선택"))

        // 구두점(·) 유무나 띄어쓰기 조합과 무관하게 정확히 높은 점수로 매칭
        val builderScore1 = scoreSettingMatch(builderShortcut, "영역 타종 선택 구성")
        val builderScore2 = scoreSettingMatch(builderShortcut, "영역타종")
        val quickDisplayScore = scoreSettingMatch(quickDisplayShortcut, "빠른 화면 설정")
        assertTrue(builderScore1 > 50)
        assertTrue(builderScore2 > 0)
        assertTrue(quickDisplayScore > 50)
        assertEquals(0, scoreSettingMatch(builderShortcut, "존재하지않는검색어키워드"))
    }
}
