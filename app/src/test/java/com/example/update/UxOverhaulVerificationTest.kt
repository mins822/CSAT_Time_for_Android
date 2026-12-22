package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupExporter
import com.example.data.backup.BackupRestorer
import com.example.data.backup.RestoreMode
import com.example.data.backup.RestoreOptions
import com.example.data.backup.domains.PlannerWeekDomain
import com.example.data.backup.domains.PlannerYearDomain
import com.example.data.local.AppDatabase
import com.example.data.model.planner.AnnualPlanLevel
import com.example.data.model.planner.AnnualPlanStatus
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.planner.StudyBlock
import com.example.data.model.planner.buildAnnualCalendarDateMarkers
import com.example.data.model.planner.computeAnnualGoalProgress
import com.example.data.model.planner.computeSinglePlanProgress
import com.example.data.model.progress.EpisodeUnitPreset
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.progress.LearningMaterialItem
import com.example.data.model.progress.MaterialKindPreset
import com.example.data.model.progress.MaterialSeriesConfig
import com.example.data.model.progress.MaterialType
import com.example.data.model.progress.SeriesSeasonSpec
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineCompletionEntity
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.LearningMaterialEntityCodec
import com.example.data.model.subject.LearningRecordEntity
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.LearningManagementItemId
import com.example.ui.screens.ScheduleManagementItemId
import com.example.ui.screens.ServiceCategoryId
import com.example.ui.screens.WeeklyApplyConflictMode
import com.example.ui.screens.applyWeeklyRoutinesToDayPlan
import com.example.ui.screens.buildAutoSyncedWeeklyRoutinesFromBlocks
import com.example.ui.screens.computeTodayScrollTargetPx
import com.example.ui.screens.extractAutoSyncedYearContent
import com.example.ui.screens.parseAutoSyncedYearSubjects
import com.example.ui.utils.resolveAdaptiveNavigationState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 수능타임 UX 개편안(Part 1~3) 핵심 도메인·동기화·Room·백업 검증 테스트.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ko")
class UxOverhaulVerificationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun part1_nullableSeasonTotalUnits_excludedFromDenominatorAndRoundTripsWithoutNullString() {
        val blankSeason = SeriesSeasonSpec(id = "s_empty", name = "", totalUnits = null)
        val countedSeason = SeriesSeasonSpec(
            id = "s_counted",
            name = "파이널",
            totalUnits = 8,
            completedUnitIndices = setOf(1, 2)
        )
        val config = MaterialSeriesConfig(
            enabled = true,
            unitPreset = EpisodeUnitPreset.ROUND_STEP,
            seasons = listOf(blankSeason, countedSeason)
        )

        assertEquals(2, config.activeSeasons.size)
        assertEquals(1, config.countedSeasons.size)
        assertEquals(8, config.totalUnitsCount)
        assertEquals(2, config.completedUnitsCount)

        val item = LearningMaterialItem(
            id = "mat_nullable_season",
            materialType = MaterialType.BOOK,
            title = "시즌제 실모",
            seriesConfig = config,
            selectedAreas = setOf(ExamAreaId.MATH),
            selectedSubjectIds = setOf("math_1")
        )
        assertEquals(25, item.headlineProgressPercent)
        val entity = LearningMaterialEntityCodec.toEntity(item)
        assertFalse(entity.seriesConfigJson.orEmpty().contains("\"null\""))

        val decoded = LearningMaterialEntityCodec.toDomain(entity)
        val decodedSeasons = decoded.seriesConfig?.seasons.orEmpty()
        assertEquals(2, decodedSeasons.size)
        assertEquals("", decodedSeasons[0].name)
        assertNull(decodedSeasons[0].totalUnits)
        assertEquals("파이널", decodedSeasons[1].name)
        assertEquals(8, decodedSeasons[1].totalUnits)
    }

    @Test
    fun part1_kindLabelsAndUnitOptions_adaptToMaterialType() {
        assertEquals("개념서", MaterialKindPreset.CONCEPT_COURSE.localizedTitle(MaterialType.BOOK, isKo = true))
        assertEquals("개념 강좌", MaterialKindPreset.CONCEPT_COURSE.localizedTitle(MaterialType.COURSE, isKo = true))
        assertEquals("EBS 수능 연계 교재", MaterialKindPreset.EBS_LINKED.localizedTitle(MaterialType.BOOK, isKo = true))
        assertEquals("EBS 수능 연계", MaterialKindPreset.EBS_LINKED.localizedTitle(MaterialType.COURSE, isKo = true))

        val mockBookUnits = EpisodeUnitPreset.optionsFor(
            materialType = MaterialType.BOOK,
            selectedKinds = setOf(MaterialKindPreset.MOCK_EXAM)
        )
        assertTrue(EpisodeUnitPreset.ROUND_STEP in mockBookUnits)
        assertTrue(EpisodeUnitPreset.ROUND in mockBookUnits)
        assertTrue(EpisodeUnitPreset.NUMBER_ONLY in mockBookUnits)
        assertTrue(EpisodeUnitPreset.CUSTOM in mockBookUnits)
        assertFalse(EpisodeUnitPreset.PROBLEM in mockBookUnits)

        val preservedLegacyUnits = EpisodeUnitPreset.optionsFor(
            materialType = MaterialType.BOOK,
            selectedKinds = setOf(MaterialKindPreset.MOCK_EXAM),
            currentPreset = EpisodeUnitPreset.ISSUE
        )
        assertTrue(EpisodeUnitPreset.ISSUE in preservedLegacyUnits)

        val nJeBookUnits = EpisodeUnitPreset.optionsFor(
            materialType = MaterialType.BOOK,
            selectedKinds = setOf(MaterialKindPreset.N_JE)
        )
        assertTrue(EpisodeUnitPreset.PROBLEM in nJeBookUnits)
        assertTrue(EpisodeUnitPreset.SET in nJeBookUnits)
    }

    @Test
    fun part3_dayPlanAchievementAndExtendedTaskMetadataRoundTrip() {
        val date = PlannerDate(2026, 12, 22)
        val emptyPlan = DayPlan.blank(date)
        assertNull(emptyPlan.achievementPercent)

        val tasks = emptyPlan.tasks.toMutableList()
        tasks[0] = DayTask(
            id = "t_meta_1",
            category = "수학",
            task = "뉴런 미적분",
            done = true,
            targetAmount = 20,
            targetUnit = "문제",
            targetMinutes = 60,
            memo = "극한 파트 오답 복습",
            linkedRecordId = "rec_42",
            originRoutineId = 99L
        )
        tasks[1] = DayTask(
            id = "t_meta_2",
            category = "국어",
            task = "독서 2지문",
            done = false
        )
        val block = StudyBlock(
            id = "blk_origin",
            taskId = "t_meta_1",
            chipIndex = 0,
            label = "뉴런 미적분",
            categoryName = "수학",
            colorHex = "#34A853",
            startCell = 18,
            lengthCells = 6,
            originRoutineId = 99L
        )
        val plan = emptyPlan.copy(tasks = tasks, blocks = listOf(block))
        assertEquals(50, plan.achievementPercent)

        val restored = DayPlan.fromEntity(plan.toEntity())
        assertEquals(50, restored.achievementPercent)
        val t0 = restored.tasks[0]
        assertEquals(20, t0.targetAmount)
        assertEquals("문제", t0.targetUnit)
        assertEquals(60, t0.targetMinutes)
        assertEquals("극한 파트 오답 복습", t0.memo)
        assertEquals("rec_42", t0.linkedRecordId)
        assertEquals(99L, t0.originRoutineId)
        assertEquals(99L, restored.blocks.single().originRoutineId)
    }

    @Test
    fun part3_autoSyncWeeklyRoutines_usesOnlyNonOriginTimetableBlocksAndNeverTasksFallback() {
        val date = PlannerDate(2026, 12, 21) // Monday (dayOfWeekIso = 1)
        val tasksOnlyPlan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "국어", task = "비문학 독서")
            }
        )
        // 할 일만 있고 시간표 블록이 없으면 자동 주간 루틴은 생성되지 않음
        assertTrue(buildAutoSyncedWeeklyRoutinesFromBlocks(tasksOnlyPlan).isEmpty())

        // 연간 자동 동기화 문자열은 할 일/블록 기반으로 정상 추출
        assertEquals("국어", extractAutoSyncedYearContent(tasksOnlyPlan))
        assertEquals(listOf("국어"), parseAutoSyncedYearSubjects("국어"))

        val mixedBlocksPlan = tasksOnlyPlan.copy(
            blocks = listOf(
                StudyBlock(
                    id = "blk_manual",
                    taskId = "t1",
                    chipIndex = 0,
                    label = "비문학 독서",
                    categoryName = "국어",
                    colorHex = "#F5C443",
                    startCell = 24, // 09:00
                    lengthCells = 6, // 60분 -> 10:00
                    originRoutineId = null
                ),
                StudyBlock(
                    id = "blk_from_routine",
                    taskId = "t2",
                    chipIndex = 0,
                    label = "주간 루틴에서 적용됨",
                    categoryName = "수학",
                    colorHex = "#34A853",
                    startCell = 36,
                    lengthCells = 6,
                    originRoutineId = 77L
                )
            )
        )
        val autoRoutines = buildAutoSyncedWeeklyRoutinesFromBlocks(mixedBlocksPlan)
        assertEquals(1, autoRoutines.size)
        assertTrue(autoRoutines[0].isAutoSynced)
        assertEquals("blk_manual", autoRoutines[0].sourceBlockId)
        assertEquals("2026-12-21", autoRoutines[0].sourceDateKey)
        assertEquals(9, autoRoutines[0].startHour)
        assertEquals(10, autoRoutines[0].endHour)
    }

    @Test
    fun part3_applyWeeklyRoutinesToDayPlan_detectsConflictAndSupportsMergeReplaceWithOriginStamp() {
        val date = PlannerDate(2026, 12, 22)
        val existingBlock = StudyBlock(
            id = "blk_existing",
            taskId = "t_exist",
            chipIndex = 0,
            label = "기존 영어 듣기",
            categoryName = "영어",
            colorHex = "#F28B30",
            startCell = 24, // 09:00~09:30 (cells 24,25,26)
            lengthCells = 3
        )
        val basePlan = DayPlan.blank(date).copy(blocks = listOf(existingBlock))

        val routine = WeeklyRoutineItem(
            id = 55L,
            content = "수학 · 미적분 기출",
            type = RoutineType.BLOCK,
            dayOfWeek = 2,
            startHour = 9,
            startMinute = 0,
            endHour = 10,
            endMinute = 0,
            colorHex = "#34A853"
        )

        // 1) conflictMode == null -> 충돌 감지
        val probe = applyWeeklyRoutinesToDayPlan(basePlan, listOf(routine), conflictMode = null)
        assertTrue(probe.needsConflictChoice)
        assertEquals(1, probe.conflictingLabels.size)

        // 2) MERGE -> 기존 09:00~09:30 유지 + 빈 칸 09:30~10:00에만 루틴 배치 + originRoutineId 기록
        val merged = applyWeeklyRoutinesToDayPlan(basePlan, listOf(routine), WeeklyApplyConflictMode.MERGE)
        assertFalse(merged.needsConflictChoice)
        assertEquals(1, merged.appliedCount)
        assertEquals(2, merged.updatedPlan.blocks.size)
        assertEquals("기존 영어 듣기", merged.updatedPlan.blocks[0].label)
        assertEquals(24, merged.updatedPlan.blocks[0].startCell)
        assertEquals(3, merged.updatedPlan.blocks[0].lengthCells)
        assertEquals("미적분 기출", merged.updatedPlan.blocks[1].label)
        assertEquals(27, merged.updatedPlan.blocks[1].startCell)
        assertEquals(3, merged.updatedPlan.blocks[1].lengthCells)
        assertEquals(55L, merged.updatedPlan.blocks[1].originRoutineId)

        // 3) REPLACE -> 기존 블록 대체하고 09:00~10:00 전체에 루틴 배치
        val replaced = applyWeeklyRoutinesToDayPlan(basePlan, listOf(routine), WeeklyApplyConflictMode.REPLACE)
        assertFalse(replaced.needsConflictChoice)
        assertEquals(1, replaced.updatedPlan.blocks.size)
        assertEquals(24, replaced.updatedPlan.blocks[0].startCell)
        assertEquals(6, replaced.updatedPlan.blocks[0].lengthCells)
        assertEquals(55L, replaced.updatedPlan.blocks[0].originRoutineId)
    }

    @Test
    fun part3_roomSyncContractsAndBackupRoundTrip_preserveManualAndAutoSyncedDataSeparately() = runBlocking {
        // 1) PlannerItemDao: manual content와 autoSyncedContent가 서로 덮어쓰지 않음
        val plannerDao = db.plannerItemDao()
        plannerDao.upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "2027 수능 본시험", isHighlighted = true)
        )
        plannerDao.syncAutoContentForDate(2026, 11, 19, "국어 | 수학")
        val combined = plannerDao.getItemForDate(2026, 11, 19)
        assertNotNull(combined)
        assertEquals("2027 수능 본시험", combined!!.content)
        assertEquals("국어 | 수학", combined.autoSyncedContent)

        // 수동 내용만 삭제해도 autoSyncedContent가 있으면 행 보존
        plannerDao.clearManualContentForDate(2026, 11, 19)
        val autoOnly = plannerDao.getItemForDate(2026, 11, 19)
        assertNotNull(autoOnly)
        assertEquals("", autoOnly!!.content)
        assertEquals("국어 | 수학", autoOnly.autoSyncedContent)

        // autoSyncedContent까지 비워지면 행 정리
        plannerDao.syncAutoContentForDate(2026, 11, 19, "")
        assertNull(plannerDao.getItemForDate(2026, 11, 19))

        // 2) WeeklyRoutineDao: 자동 반영 교체 시 수동 루틴 보존 + 날짜별 완료 영속화 + 백업 왕복
        val routineDao = db.weeklyRoutineDao()
        val manualId = routineDao.upsert(
            WeeklyRoutineItem(
                content = "수동 아침 루틴",
                dayOfWeek = 1,
                startHour = 7,
                startMinute = 0,
                endHour = 8,
                endMinute = 0,
                isAutoSynced = false
            )
        )
        routineDao.replaceAutoSyncedForDayOfWeek(
            dayOfWeek = 1,
            sourceDateKey = "2026-12-21",
            newItems = listOf(
                WeeklyRoutineItem(
                    content = "자동 반영 국어",
                    dayOfWeek = 1,
                    startHour = 9,
                    startMinute = 0,
                    endHour = 10,
                    endMinute = 0,
                    isAutoSynced = true,
                    sourceDateKey = "2026-12-21",
                    sourceBlockId = "blk_1"
                )
            )
        )
        routineDao.replaceAutoSyncedForDayOfWeek(
            dayOfWeek = 1,
            sourceDateKey = "2026-12-21",
            newItems = listOf(
                WeeklyRoutineItem(
                    content = "자동 반영 수학",
                    dayOfWeek = 1,
                    startHour = 10,
                    startMinute = 0,
                    endHour = 11,
                    endMinute = 0,
                    isAutoSynced = true,
                    sourceDateKey = "2026-12-21",
                    sourceBlockId = "blk_2"
                )
            )
        )
        val afterReplace = routineDao.getAllRoutinesOnce()
        assertEquals(2, afterReplace.size)
        assertTrue(afterReplace.any { it.id == manualId && !it.isAutoSynced })
        assertTrue(afterReplace.any { it.content == "자동 반영 수학" && it.isAutoSynced })
        assertFalse(afterReplace.any { it.content == "자동 반영 국어" })

        routineDao.upsertCompletion(
            WeeklyRoutineCompletionEntity(
                routineId = manualId,
                dateKey = "2026-12-21",
                completedAt = 99999L
            )
        )

        // 백업 내보내기 -> DB 초기화 -> 복원 후 autoSyncedContent, isAutoSynced, completion 모두 보존
        plannerDao.upsertForDate(
            PlannerItem(year = 2026, month = 12, day = 21, content = "수동 일정", autoSyncedContent = "수학 | 영어")
        )
        val zipFile = tempFolder.newFile("ux_overhaul_backup.zip")
        val exportResult = BackupExporter.exportToFile(
            context = context,
            db = db,
            outputFile = zipFile,
            selectedDomains = setOf(PlannerYearDomain.ID, PlannerWeekDomain.ID)
        )
        assertTrue(exportResult.isSuccess)

        plannerDao.deleteAll()
        routineDao.deleteAllCompletions()
        routineDao.deleteAll()

        val restoreResult = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = zipFile,
            selectedDomains = setOf(PlannerYearDomain.ID, PlannerWeekDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertTrue(restoreResult.isSuccess)

        val restoredPlan = plannerDao.getItemForDate(2026, 12, 21)
        assertEquals("수동 일정", restoredPlan?.content)
        assertEquals("수학 | 영어", restoredPlan?.autoSyncedContent)

        val restoredRoutines = routineDao.getAllRoutinesOnce()
        assertEquals(2, restoredRoutines.size)
        assertTrue(restoredRoutines.any { it.content == "자동 반영 수학" && it.isAutoSynced })

        val restoredCompletions = routineDao.getAllCompletionsOnce()
        assertEquals(1, restoredCompletions.size)
        assertEquals("2026-12-21", restoredCompletions.first().dateKey)
    }

    @Test
    fun overhaul2_adaptiveNavigationPolicy_distinguishesPhoneFoldableAndTablet() {
        // 스마트폰 (< 600dp): 하단 바
        val phone = resolveAdaptiveNavigationState(windowWidthDp = 412, hasFoldableHardware = false, hasActiveFoldingFeature = false)
        assertFalse(phone.isWideContentLayout)
        assertFalse(phone.useSidebarNavigation)
        assertTrue(phone.useBottomNavigation)

        // 접힌 폴더블 (< 600dp): 하단 바
        val folded = resolveAdaptiveNavigationState(windowWidthDp = 380, hasFoldableHardware = true, hasActiveFoldingFeature = false)
        assertFalse(folded.isWideContentLayout)
        assertFalse(folded.useSidebarNavigation)
        assertTrue(folded.isFoldableDevice)

        // 펼친 폴더블 (>= 600dp, 힌지 하드웨어 또는 FoldingFeature): 넓은 본문 + 하단 바 유지
        val unfoldedHinge = resolveAdaptiveNavigationState(windowWidthDp = 700, hasFoldableHardware = true, hasActiveFoldingFeature = false)
        assertTrue(unfoldedHinge.isWideContentLayout)
        assertFalse(unfoldedHinge.useSidebarNavigation)
        assertTrue(unfoldedHinge.useBottomNavigation)

        val unfoldedFeature = resolveAdaptiveNavigationState(windowWidthDp = 700, hasFoldableHardware = false, hasActiveFoldingFeature = true)
        assertTrue(unfoldedFeature.isWideContentLayout)
        assertFalse(unfoldedFeature.useSidebarNavigation)

        // 태블릿 (>= 600dp, 비폴더블): 사이드바
        val tablet = resolveAdaptiveNavigationState(windowWidthDp = 840, hasFoldableHardware = false, hasActiveFoldingFeature = false)
        assertTrue(tablet.isWideContentLayout)
        assertTrue(tablet.useSidebarNavigation)
        assertFalse(tablet.useBottomNavigation)

        // 태블릿 분할 화면 (< 600dp): 하단 바 폴백
        val tabletSplit = resolveAdaptiveNavigationState(windowWidthDp = 420, hasFoldableHardware = false, hasActiveFoldingFeature = false)
        assertFalse(tabletSplit.isWideContentLayout)
        assertFalse(tabletSplit.useSidebarNavigation)
        assertTrue(tabletSplit.useBottomNavigation)
    }

    @Test
    fun overhaul2_todayScrollTargetPx_clampsAndSkipsWhenFullMonthFits() {
        assertEquals(0, computeTodayScrollTargetPx(todayTopPx = 320, maxScrollPx = 0))
        assertEquals(0, computeTodayScrollTargetPx(todayTopPx = -20, maxScrollPx = 500))
        assertEquals(320, computeTodayScrollTargetPx(todayTopPx = 320, maxScrollPx = 500))
        assertEquals(500, computeTodayScrollTargetPx(todayTopPx = 780, maxScrollPx = 500))
    }

    @Test
    fun overhaul2_allServicesShortDescriptions_areConciseAndNonBlank() {
        assertEquals(3, ServiceCategoryId.entries.size)
        ServiceCategoryId.entries.forEach { cat ->
            assertTrue(cat.shortDescription.isNotBlank())
            assertTrue(cat.enShortDescription.isNotBlank())
            assertTrue(cat.shortDescription.contains("·"))
        }
        val allShortDescs = ExamOperationItemId.entries.map { it.shortDescription } +
            LearningManagementItemId.entries.map { it.shortDescription } +
            ScheduleManagementItemId.entries.map { it.shortDescription }
        assertEquals(13, allShortDescs.size)
        allShortDescs.forEach { desc ->
            assertTrue(desc.isNotBlank())
            assertTrue(desc.length <= 36)
        }
    }

    @Test
    fun overhaul2_dailyImportantStar_roundTripsAndSyncsWithoutOverwritingManualYearHighlight() = runBlocking {
        val date = PlannerDate(2026, 11, 19)
        val plan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t_star", category = "수학", task = "실모 최종 점검", isImportant = true)
            }
        )
        assertTrue(plan.hasImportantTask)
        val restored = DayPlan.fromEntity(plan.toEntity())
        assertTrue(restored.hasImportantTask)
        assertTrue(restored.tasks[0].isImportant)

        val plannerDao = db.plannerItemDao()
        // 수동 중요 일정이 이미 있는 날짜에 일일 별표 동기화 -> 둘 다 보존
        plannerDao.upsertForDate(
            PlannerItem(year = 2026, month = 11, day = 19, content = "수능 본시험", isHighlighted = true)
        )
        plannerDao.syncAutoContentForDate(2026, 11, 19, "수학", isDailyStarHighlighted = true)
        val both = plannerDao.getItemForDate(2026, 11, 19)!!
        assertEquals("수능 본시험", both.content)
        assertTrue(both.isHighlighted)
        assertTrue(both.isDailyStarHighlighted)
        assertTrue(both.isEffectiveHighlighted)

        // 일일 별표만 해제해도 수동 중요 일정(isHighlighted)과 메모는 그대로 유지
        plannerDao.syncAutoContentForDate(2026, 11, 19, "수학", isDailyStarHighlighted = false)
        val manualStillOn = plannerDao.getItemForDate(2026, 11, 19)!!
        assertTrue(manualStillOn.isHighlighted)
        assertFalse(manualStillOn.isDailyStarHighlighted)
        assertTrue(manualStillOn.isEffectiveHighlighted)

        // 수동 내용이 없는 날짜에 일일 별표만 켠 경우 -> 별표 해제 시 자동 행 정리
        plannerDao.syncAutoContentForDate(2026, 11, 20, "", isDailyStarHighlighted = true)
        val dailyOnlyStar = plannerDao.getItemForDate(2026, 11, 20)!!
        assertFalse(dailyOnlyStar.isHighlighted)
        assertTrue(dailyOnlyStar.isDailyStarHighlighted)
        assertTrue(dailyOnlyStar.isEffectiveHighlighted)

        plannerDao.syncAutoContentForDate(2026, 11, 20, "", isDailyStarHighlighted = false)
        assertNull(plannerDao.getItemForDate(2026, 11, 20))
    }

    @Test
    fun overhaul2_annualGoalsMonthlyPlansProgressMarkersRoutineLinkAndBackupV2RoundTrip() = runBlocking {
        // 1) 예정 시간만 있을 때는 가짜 달성률(0% 또는 임의 %)을 만들지 않고 null 반환
        val plannedOnly = AnnualStudyPlanEntity(
            id = "mp_planned_only",
            year = 2026,
            planLevel = AnnualPlanLevel.MONTHLY_PLAN,
            targetMonth = 3,
            title = "3월 개념 복습",
            targetMinutes = 600
        )
        val plannedSummary = computeSinglePlanProgress(plannedOnly, emptyList(), emptyList())
        assertNull(plannedSummary.progressPercent)
        assertEquals(AnnualPlanStatus.PLANNED, plannedSummary.derivedStatus)

        // 2) 마일스톤 기반 & 실제 학습 기록 기반 진행률 계산
        val goal = AnnualStudyPlanEntity(
            id = "goal_2026_1",
            year = 2026,
            planLevel = AnnualPlanLevel.ANNUAL_GOAL,
            title = "수능 수학 1등급",
            startDate = "2026-03-01",
            endDate = "2026-11-19",
            subjectId = "math_1",
            subjectNameSnapshot = "수학"
        )
        val monthPlan = AnnualStudyPlanEntity(
            id = "mp_2026_03",
            year = 2026,
            planLevel = AnnualPlanLevel.MONTHLY_PLAN,
            parentPlanId = goal.id,
            targetMonth = 3,
            title = "수학 기출 1회독",
            startDate = "2026-03-01",
            endDate = "2026-03-31",
            subjectId = "math_1",
            subjectNameSnapshot = "수학",
            targetAmount = 100,
            targetUnit = "문제"
        )
        val ms1 = AnnualStudyMilestoneEntity(
            id = "ms_1",
            planId = monthPlan.id,
            title = "수1 기출 완료",
            targetDate = "2026-03-15",
            isCompleted = true
        )
        val ms2 = AnnualStudyMilestoneEntity(
            id = "ms_2",
            planId = monthPlan.id,
            title = "수2 기출 완료",
            targetDate = "2026-03-30",
            isCompleted = false
        )
        val realRecord = LearningRecordEntity(
            id = "rec_math_1",
            subjectId = "math_1",
            linkedSubjectIdsCsv = "math_1",
            logDate = "2026-03-10",
            durationSeconds = 3600L,
            amountStudied = 50
        )

        val monthSummary = computeSinglePlanProgress(monthPlan, listOf(ms1, ms2), listOf(realRecord))
        assertEquals(50, monthSummary.progressPercent)
        assertEquals(60, monthSummary.recordedMinutes)
        assertEquals(50, monthSummary.recordedAmount)
        assertEquals(AnnualPlanStatus.IN_PROGRESS, monthSummary.derivedStatus)

        val goalSummary = computeAnnualGoalProgress(
            goal = goal,
            ownMilestones = emptyList(),
            childMonthlyPlans = listOf(monthPlan),
            milestonesByPlanId = mapOf(monthPlan.id to listOf(ms1, ms2)),
            learningRecords = listOf(realRecord)
        )
        assertEquals(50, goalSummary.progressPercent)
        assertEquals(1, goalSummary.totalChildPlans)

        // 3) 달력 날짜 마커 추출
        val markers = buildAnnualCalendarDateMarkers(
            year = 2026,
            plans = listOf(goal, monthPlan),
            milestones = listOf(ms1, ms2),
            isKo = true
        )
        assertTrue(markers[3]?.get(1)?.any { it.contains("수능 수학 1등급") } == true)
        assertTrue(markers[3]?.get(15)?.contains("수1 기출 완료") == true)
        assertTrue(markers[11]?.get(19)?.any { it.contains("마감") } == true)

        // 4) Room 저장 + 주간 루틴 연결 + 백업 v2 왕복 복원
        db.annualStudyPlanDao().savePlanWithMilestones(goal, emptyList())
        db.annualStudyPlanDao().savePlanWithMilestones(monthPlan, listOf(ms1, ms2))
        db.plannerItemDao().upsertForDate(
            PlannerItem(
                year = 2026,
                month = 3,
                day = 15,
                content = "중간 점검",
                isHighlighted = false,
                isDailyStarHighlighted = true
            )
        )
        db.weeklyRoutineDao().upsert(
            WeeklyRoutineItem(
                content = "저녁 수학 기출",
                dayOfWeek = 3,
                startHour = 20,
                startMinute = 0,
                endHour = 22,
                endMinute = 0,
                linkedAnnualPlanId = monthPlan.id
            )
        )

        val zipFile = tempFolder.newFile("annual_v2_roundtrip.zip")
        val exportResult = BackupExporter.exportToFile(
            context = context,
            db = db,
            outputFile = zipFile,
            selectedDomains = setOf(PlannerYearDomain.ID, PlannerWeekDomain.ID)
        )
        assertTrue(exportResult.isSuccess)

        db.annualStudyPlanDao().deleteAllMilestones()
        db.annualStudyPlanDao().deleteAllPlans()
        db.plannerItemDao().deleteAll()
        db.weeklyRoutineDao().deleteAll()

        val restoreResult = BackupRestorer.restoreFromFile(
            context = context,
            db = db,
            file = zipFile,
            selectedDomains = setOf(PlannerYearDomain.ID, PlannerWeekDomain.ID),
            options = RestoreOptions(mode = RestoreMode.REPLACE),
            skipSafetyBackup = true
        )
        assertTrue(restoreResult.isSuccess)

        assertEquals(2, db.annualStudyPlanDao().getAllPlansOnce().size)
        assertEquals(2, db.annualStudyPlanDao().getAllMilestonesOnce().size)
        val restoredPlanner = db.plannerItemDao().getItemForDate(2026, 3, 15)
        assertEquals(true, restoredPlanner?.isDailyStarHighlighted)
        val restoredRoutine = db.weeklyRoutineDao().getAllRoutinesOnce().single()
        assertEquals(monthPlan.id, restoredRoutine.linkedAnnualPlanId)
    }
}
