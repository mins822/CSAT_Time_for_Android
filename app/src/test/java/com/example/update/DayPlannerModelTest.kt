package com.example.update

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.planner.DayPlan
import com.example.data.model.planner.DayTask
import com.example.data.model.planner.PlannerDate
import com.example.data.repository.DailyPlanRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        repository = DailyPlanRepository(db.dailyPlanDao())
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
    fun blankPlan_isBlank_andPaintingChangesStudyMinutes() {
        val blank = DayPlan.blank(date)
        assertTrue(blank.isBlank)
        assertEquals(0, blank.studyMinutes)

        val painted = blank
            .withCells(listOf(0, 1, 2), DayPlan.subjectChar(1))
            .withCells(listOf(6), DayPlan.subjectChar(0))
        assertFalse(painted.isBlank)
        assertEquals(40, painted.studyMinutes)
        assertEquals(30, painted.minutesForSubject(1))
        assertEquals(10, painted.minutesForSubject(0))

        val erased = painted.withCells(listOf(0, 1, 2, 6), DayPlan.EMPTY_CELL)
        assertTrue(erased.isBlank)
    }

    @Test
    fun withCells_ignoresOutOfRangeIndices() {
        val plan = DayPlan.blank(date)
        assertEquals(plan, plan.withCells(listOf(-1, DayPlan.GRID_SIZE, 999), DayPlan.subjectChar(0)))
    }

    @Test
    fun entityRoundTrip_preservesAllFields() {
        val original = DayPlan.blank(date).copy(
            ddayText = "D-330",
            playlist = "lofi",
            memo = "오늘의 목표",
            tasks = DayPlan.blank(date).tasks.toMutableList().also {
                it[0] = DayTask(category = "국어", task = "문학 3지문", done = true)
                it[14] = DayTask(category = "수학", task = "기출 20문항")
            }
        ).withCells(listOf(10, 11), DayPlan.subjectChar(2))

        val restored = DayPlan.fromEntity(original.toEntity())
        assertEquals(original, restored)
    }

    @Test
    fun decode_padsBrokenInput_andPreservesAddedTaskRows() {
        assertEquals(DayPlan.TASK_ROWS, DayPlan.decodeTasks("not json").size)
        assertEquals(DayPlan.RESOLUTION_ROWS, DayPlan.decodeResolutions("[]").size)
        val many = DayPlan.encodeTasks(List(40) { DayTask(task = "t$it") })
        assertEquals(40, DayPlan.decodeTasks(many).size)
        assertEquals('5', DayPlan.subjectChar(5))
        assertEquals(DayPlan.GRID_SIZE, DayPlan.normalizeGrid("").length)
        assertEquals(DayPlan.GRID_SIZE, DayPlan.normalizeGrid("1".repeat(500)).length)
    }

    @Test
    fun repository_savesLoadsAndDeletesBlankDays() = runBlocking {
        assertTrue(repository.load(date).isBlank)

        val plan = DayPlan.blank(date).copy(memo = "메모").withCells(listOf(3), DayPlan.subjectChar(4))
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
}
