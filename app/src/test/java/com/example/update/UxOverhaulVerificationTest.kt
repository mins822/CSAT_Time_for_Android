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
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.planner.StudyBlock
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
import com.example.ui.screens.WeeklyApplyConflictMode
import com.example.ui.screens.applyWeeklyRoutinesToDayPlan
import com.example.ui.screens.buildAutoSyncedWeeklyRoutinesFromBlocks
import com.example.ui.screens.extractAutoSyncedYearContent
import com.example.ui.screens.parseAutoSyncedYearSubjects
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
}
