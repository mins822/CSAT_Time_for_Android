package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.planner.BlockConflictResolution
import com.example.data.model.planner.BlockPlacementMode
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.DayTaskEntry
import com.example.data.model.planner.GoalOverlapAction
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.StudyBlock
import com.example.data.model.planner.deriveStudyChips
import com.example.data.model.planner.eraseCells
import com.example.data.model.planner.evaluateGoalEdit
import com.example.data.model.planner.executeCrossDateBlockTransfer
import com.example.data.model.planner.paintCellsWithChip
import com.example.data.repository.DailyPlanRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ko")
class DayPlannerModelTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: DailyPlanRepository
    private val date = PlannerDate(2026, 12, 19)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DailyPlanRepository(db.dailyPlanDao(), db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun hourLabels_followTemplate_5to12_then_1to12_then_1to4() {
        val labels = (0 until DayPlan.GRID_HOURS).map { DayPlan.hourLabel(it) }
        assertEquals(listOf(5, 6, 7, 8, 9, 10, 11, 12), labels.subList(0, 8))
        assertEquals((1..12).toList(), labels.subList(8, 20))
        assertEquals(listOf(1, 2, 3, 4), labels.subList(20, 24))
    }

    @Test
    fun blankPlan_isBlank_andPaintingBlocksChangesStudyMinutesAndSplitsMerges() {
        val blank = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t_kor", category = "국어", task = "비문학 독서")
                it[1] = DayTask(id = "t_math", category = "수학", task = "뉴런 미적분")
            }
        )
        assertEquals(0, blank.studyMinutes)
        val chips = blank.deriveStudyChips()
        assertEquals(2, chips.size)

        val korChip = chips[0]
        val mathChip = chips[1]

        val painted = blank
            .paintCellsWithChip(mathChip, listOf(0, 1, 2))
            .paintCellsWithChip(korChip, listOf(6))
        assertFalse(painted.isBlank)
        assertEquals(40, painted.studyMinutes)
        assertEquals(30, painted.minutesForChip(mathChip.chipKey))
        assertEquals(10, painted.minutesForChip(korChip.chipKey))
        assertEquals(30, painted.minutesForCategory("수학"))
        assertEquals(10, painted.minutesForCategory("국어"))

        // 가운데 칸(1)을 지우면 블록이 2개([0], [2])로 분리됨
        val split = painted.eraseCells(listOf(1))
        val mathBlocksAfterSplit = split.blocks.filter { it.chipKey == mathChip.chipKey }
        assertEquals(2, mathBlocksAfterSplit.size)
        assertEquals(0, mathBlocksAfterSplit[0].startCell)
        assertEquals(1, mathBlocksAfterSplit[0].lengthCells)
        assertEquals(2, mathBlocksAfterSplit[1].startCell)
        assertEquals(1, mathBlocksAfterSplit[1].lengthCells)
        assertNotEquals(mathBlocksAfterSplit[0].id, mathBlocksAfterSplit[1].id)

        // 다시 칸(1)을 칠하면 1개 블록([0..2])으로 병합되며 앞 블록 ID 유지
        val merged = split.paintCellsWithChip(mathChip, listOf(1))
        val mergedMathBlocks = merged.blocks.filter { it.chipKey == mathChip.chipKey }
        assertEquals(1, mergedMathBlocks.size)
        assertEquals(mathBlocksAfterSplit[0].id, mergedMathBlocks[0].id)
        assertEquals(3, mergedMathBlocks[0].lengthCells)

        val allErased = merged.eraseCells(listOf(0, 1, 2, 6))
        assertTrue(allErased.blocks.isEmpty())
        assertEquals(0, allErased.studyMinutes)
    }

    @Test
    fun paintCellsWithChip_ignoresOutOfRangeIndices() {
        val plan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "국어", task = "기출")
            }
        )
        val chip = plan.deriveStudyChips().single()
        assertEquals(plan, plan.paintCellsWithChip(chip, listOf(-1, DayPlan.GRID_SIZE, 999)))
    }

    @Test
    fun entityRoundTrip_preservesAllFieldsAndBlocks() {
        val base = DayPlan.blank(date).copy(
            ddayText = "D-330",
            playlist = "lofi",
            memo = "오늘의 목표",
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "국어", task = "문학 3지문", done = true)
                it[14] = DayTask(id = "t2", category = "수학", task = "기출 20문항")
            }
        )
        val chip = base.deriveStudyChips()[1]
        val original = base.paintCellsWithChip(chip, listOf(10, 11))

        val entity = original.toEntity()
        assertEquals("", entity.timeGrid)
        val restored = DayPlan.fromEntity(entity)
        assertEquals(original, restored)
        assertEquals(1, restored.blocks.size)
        assertEquals(20, restored.blocks.single().targetMinutes)
    }

    @Test
    fun decode_padsBrokenInput_andPreservesAddedTaskRowsAndValidBlocks() {
        assertEquals(DayPlan.TASK_ROWS, DayPlan.decodeTasks("not json").size)
        assertEquals(DayPlan.RESOLUTION_ROWS, DayPlan.decodeResolutions("[]").size)
        val many = DayPlan.encodeTasks(List(40) { DayTask(task = "t$it") })
        assertEquals(40, DayPlan.decodeTasks(many).size)
        assertTrue(DayPlan.decodeBlocks("broken").isEmpty())
    }

    @Test
    fun repository_savesLoadsAndDeletesBlankDays() = runBlocking {
        assertTrue(repository.load(date).isBlank)

        val base = DayPlan.blank(date).copy(
            memo = "메모",
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "영어", task = "단어 암기")
            }
        )
        val chip = base.deriveStudyChips().single()
        val plan = base.paintCellsWithChip(chip, listOf(3))
        repository.save(plan)
        assertEquals(plan, repository.load(date))
        assertEquals(1, db.dailyPlanDao().getAllOnce().size)

        // 같은 날짜 재저장은 행을 늘리지 않고 id를 유지한 채 갱신
        val firstId = db.dailyPlanDao().getAllOnce().single().id
        repository.save(plan.copy(memo = "수정"))
        val rows = db.dailyPlanDao().getAllOnce()
        assertEquals(1, rows.size)
        assertEquals(firstId, rows.single().id)
        assertEquals("수정", repository.load(date).memo)

        // 내용을 모두 비우면 행 삭제
        repository.save(DayPlan.blank(date))
        assertNull(db.dailyPlanDao().getForDate(date.year, date.month, date.day))
    }

    @Test
    fun repository_supportsMultiplePlansPerDate() = runBlocking {
        val first = DayPlan.blank(date, planIndex = 0).copy(memo = "오전 플랜")
        val second = DayPlan.blank(date, planIndex = 1).copy(memo = "오후 플랜")
        repository.save(first)
        repository.save(second)

        val loaded = repository.loadAll(date)
        assertEquals(2, loaded.size)
        assertEquals(listOf(0, 1), loaded.map { it.planIndex })
        assertEquals(listOf("오전 플랜", "오후 플랜"), loaded.map { it.memo })

        repository.delete(date, 0)
        val afterDelete = repository.loadAll(date)
        assertEquals(1, afterDelete.size)
        assertEquals(1, afterDelete.single().planIndex)
        assertEquals("오후 플랜", afterDelete.single().memo)
    }

    @Test
    fun epochDay_roundTripAndShift() {
        val next = PlannerDate.fromEpochDay(date.epochDay + 1)
        assertEquals(PlannerDate(2026, 12, 20), next)
        val prevMonth = PlannerDate.fromEpochDay(PlannerDate(2027, 1, 1).epochDay - 1)
        assertEquals(PlannerDate(2026, 12, 31), prevMonth)
    }

    @Test
    fun taskEntries_roundTripPreservesSeasonAndLinkedMetadata() {
        val entry1 = com.example.data.model.planner.DayTaskEntry(
            materialId = "course_drill",
            linkedMaterialId = "book_drill_1",
            linkedMaterialIds = listOf("book_drill_1", "book_drill_2"),
            seasonId = "s1",
            linkedSeasonId = "bs1",
            seasonName = "시즌 1",
            displayTitle = "드릴 시즌 1·강좌·교재",
            materialType = "COURSE_BOOK",
            isCombinedCourseBook = true
        )
        val entry2 = com.example.data.model.planner.DayTaskEntry(
            materialId = "course_drill",
            linkedMaterialId = "book_drill_1",
            linkedMaterialIds = listOf("book_drill_1"),
            seasonId = "s2",
            linkedSeasonId = "bs2",
            seasonName = "시즌 2",
            displayTitle = "드릴 시즌 2·강좌·교재",
            materialType = "COURSE_BOOK",
            isCombinedCourseBook = true
        )
        val original = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(
                    category = "수학, 미적분",
                    task = "드릴 시즌 1·강좌·교재, 드릴 시즌 2·강좌·교재",
                    done = false,
                    entries = listOf(entry1, entry2)
                )
            }
        )

        val restored = DayPlan.fromEntity(original.toEntity())
        assertEquals(original, restored)
        assertEquals(listOf(entry1, entry2), restored.tasks[0].entries)
        assertEquals(listOf("book_drill_1", "book_drill_2"), restored.tasks[0].entries[0].allLinkedMaterialIds)
        assertEquals("s1", restored.tasks[0].entries[0].seasonId)
        assertEquals("bs1", restored.tasks[0].entries[0].linkedSeasonId)
        assertEquals("s2", restored.tasks[0].entries[1].seasonId)
        assertTrue(restored.tasks[0].entries[0].isCombinedCourseBook)
    }

    @Test
    fun decodeTasks_readsLegacyJsonWithoutEntriesField() {
        val legacyJson = """[{"c":"국어","t":"수능특강 문학","d":true}]"""
        val decoded = DayPlan.decodeTasks(legacyJson)
        assertEquals(DayPlan.TASK_ROWS, decoded.size)
        assertEquals("국어", decoded[0].category)
        assertEquals("수능특강 문학", decoded[0].task)
        assertTrue(decoded[0].done)
        assertTrue(decoded[0].entries.isEmpty())
    }

    @Test
    fun deriveStudyChips_u1_createsOneChipPerTaskToken_andOneForLinkedCourseBook() {
        val linkedEntry = DayTaskEntry(
            materialId = "course_drill",
            linkedMaterialId = "book_drill",
            linkedMaterialIds = listOf("book_drill"),
            displayTitle = "드릴·강좌·교재",
            materialType = "COURSE_BOOK",
            isCombinedCourseBook = true
        )
        val plan = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(
                    id = "row_linked",
                    category = "수학, 수학",
                    task = "드릴·강좌·교재, 시발점 기출",
                    entries = listOf(linkedEntry)
                )
                it[1] = DayTask(
                    id = "row_cat_only",
                    category = "영어, 한국사",
                    task = ""
                )
            }
        )

        val chips = plan.deriveStudyChips()
        assertEquals(4, chips.size)
        assertEquals("드릴·강좌·교재", chips[0].label)
        assertTrue(chips[0].entry?.isCombinedCourseBook == true)
        assertEquals("시발점 기출", chips[1].label)
        assertNull(chips[1].entry)
        assertEquals("영어", chips[2].label)
        assertEquals("한국사", chips[3].label)
    }

    @Test
    fun crossDateBlockTransfer_u6_moveAndCopyAndConflictResolution() = runBlocking {
        val sourceDate = PlannerDate(2026, 12, 18)
        val targetDate = PlannerDate(2026, 12, 19)

        val srcBase = DayPlan.blank(sourceDate).copy(
            tasks = DayPlan.blank(sourceDate).tasks.toMutableList().also {
                it[0] = DayTask(
                    id = "src_t0",
                    category = "국어, 수학",
                    task = "문학 기출, 미적분 N제",
                    done = true
                )
            }
        )
        val srcChips = srcBase.deriveStudyChips()
        val srcPlan = srcBase
            .paintCellsWithChip(srcChips[0], listOf(0, 1)) // 05:00~05:20
            .paintCellsWithChip(srcChips[1], listOf(4, 5)) // 05:40~06:00
            .copy(
                blocks = srcBase.paintCellsWithChip(srcChips[0], listOf(0, 1))
                    .paintCellsWithChip(srcChips[1], listOf(4, 5)).blocks.map { it.copy(done = true) }
            )

        val tgtBase = DayPlan.blank(targetDate).copy(
            tasks = DayPlan.blank(targetDate).tasks.toMutableList().also {
                it[0] = DayTask(id = "tgt_t0", category = "영어", task = "단어")
            }
        )
        val tgtChip = tgtBase.deriveStudyChips().single()
        val tgtPlan = tgtBase.paintCellsWithChip(tgtChip, listOf(0, 1)) // 05:00~05:20 충돌

        // 1) 원래 시간 유지 + 충돌 시 선택 필요 플래그 반환
        val conflictProbe = executeCrossDateBlockTransfer(
            sourcePlan = srcPlan,
            targetPlan = tgtPlan,
            selectedBlockIds = srcPlan.blocks.map { it.id }.toSet(),
            isMove = false,
            placementMode = BlockPlacementMode.KEEP_ORIGINAL_TIME,
            conflictResolution = null
        )
        assertTrue(conflictProbe.needsConflictChoice)
        assertEquals(setOf(srcPlan.blocks[0].id), conflictProbe.conflictingBlockIds)

        // 2) 복사 + 빈 칸 이동: 대상에 미완수 상태로 복사되며 원본은 100% 유지
        val copied = executeCrossDateBlockTransfer(
            sourcePlan = srcPlan,
            targetPlan = tgtPlan,
            selectedBlockIds = srcPlan.blocks.map { it.id }.toSet(),
            isMove = false,
            placementMode = BlockPlacementMode.KEEP_ORIGINAL_TIME,
            conflictResolution = BlockConflictResolution.MOVE_TO_EMPTY
        )
        assertFalse(copied.needsConflictChoice)
        assertEquals(2, copied.importedCount)
        assertEquals(3, copied.updatedTargetPlan.blocks.size)
        assertTrue(copied.updatedTargetPlan.blocks.all { !it.done })
        assertEquals(srcPlan.blocks.size, copied.updatedSourcePlan.blocks.size)

        // 3) 이관(isMove = true): 블록과 해당 원본 할 일 항목까지 삭제됨
        repository.save(srcPlan)
        repository.save(tgtPlan)
        val moved = repository.executeImportBlocks(
            sourceDate = sourceDate,
            targetDate = targetDate,
            selectedBlockIds = setOf(srcPlan.blocks[0].id),
            isMove = true,
            placementMode = BlockPlacementMode.AUTO_EMPTY_SLOTS
        )
        assertEquals(1, moved.importedCount)
        val reloadedSource = repository.load(sourceDate)
        assertEquals(1, reloadedSource.blocks.size)
        assertEquals("미적분 N제", reloadedSource.tasks[0].task)
        assertEquals("수학", reloadedSource.tasks[0].category)
    }

    @Test
    fun evaluateGoalEdit_u8_shrinkExtendPushAllAndRollover() {
        val tomorrowDate = PlannerDate(2026, 12, 20)
        val base = DayPlan.blank(date).copy(
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(id = "t1", category = "국어", task = "독서")
                it[1] = DayTask(id = "t2", category = "수학", task = "미적분")
            }
        )
        val chips = base.deriveStudyChips()
        val plan = base
            .paintCellsWithChip(chips[0], listOf(0, 1)) // 0..1 (20m)
            .paintCellsWithChip(chips[1], listOf(2, 3)) // 2..3 (20m)

        val firstBlockId = plan.blocks[0].id

        // 1) 단축: 즉시 적용, 뒤 블록은 당기지 않음
        val shrink = plan.evaluateGoalEdit(firstBlockId, newTargetMinutes = 10)
        assertTrue(shrink.appliedImmediately)
        assertEquals(1, shrink.updatedTodayPlan.blocks[0].lengthCells)
        assertEquals(2, shrink.updatedTodayPlan.blocks[1].startCell)

        // 2) 연장 시 뒤 블록과 겹침 -> PUSH_ALL / TRUNCATE / CANCEL 가능 (TRUNCATE 불가: 바로 붙어있음)
        val push = plan.evaluateGoalEdit(firstBlockId, newTargetMinutes = 40)
        assertFalse(push.appliedImmediately)
        assertTrue(push.hasConflict)
        assertTrue(push.canPushAllInDay)
        assertTrue(GoalOverlapAction.PUSH_ALL in push.availableActions)
        assertEquals(4, push.updatedTodayPlan.blocks[0].lengthCells)
        assertEquals(4, push.updatedTodayPlan.blocks[1].startCell)

        // 3) 하루 끝 넘김 -> 내일로 이월(PUSH_AND_ROLLOVER) 제안
        val latePlan = base
            .paintCellsWithChip(chips[0], listOf(138, 139)) // 138..139
            .paintCellsWithChip(chips[1], listOf(140, 141, 142, 143)) // 140..143 (끝까지 참)
        val lateFirstId = latePlan.blocks[0].id
        val rollover = latePlan.evaluateGoalEdit(
            blockId = lateFirstId,
            newTargetMinutes = 40, // +2칸 -> 뒤 블록 142..145가 144 초과
            tomorrowPlan = DayPlan.blank(tomorrowDate)
        )
        assertFalse(rollover.appliedImmediately)
        assertTrue(rollover.canPushAndRollover)
        assertTrue(GoalOverlapAction.PUSH_AND_ROLLOVER in rollover.availableActions)
        assertEquals(1, rollover.rolloverBlocks.size)
    }
}
