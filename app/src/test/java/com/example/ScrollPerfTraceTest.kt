package com.example

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.IntSize
import com.example.data.model.SoundSchedule
import com.example.ui.components.ClothLiftAnimatable
import com.example.ui.components.ClothLiftAnimationCoordinator
import com.example.ui.components.buildPreparedGroupBucketsFromGrouped
import com.example.ui.components.groupSchedulesByGroupId
import com.example.ui.utils.CardCoordinateRegistry
import com.example.ui.utils.PerfettoTraceCategories
import com.example.ui.utils.ViscoelasticCardPhysicsManager
import com.example.ui.viewmodel.SoundTabReadyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 커스텀 Perfetto 트레이스 카테고리 무결성 + 사운드 탭 스크롤 최적화 핵심 인프라 검증 유닛 테스트:
 * 1. Perfetto 섹션/카운터 127자 제한 및 접두사 규칙
 * 2. CardCoordinateRegistry O(1) 양방향 등록·재사용 정리·이탈 해제
 * 3. ViscoelasticCardPhysicsManager 지연 생성, 복원 완료 후 자동 풀 반환, 화면 이탈 시 유휴 회수 및 복원 보호
 * 4. ClothLiftAnimationCoordinator 단일 루프 통합 구동, 스크롤 중 비필수 일시 정지, 드래그 필수 우선 처리
 * 5. SoundTabReadyState 세대(dataRevision) 일치 판정
 * 6. 그룹 분류와 매분 요약 계산의 분리 무결성
 */
class ScrollPerfTraceTest {

    @Test
    fun allPerfettoSectionNamesAreWithinSystraceLimitAndUnique() {
        val sections = PerfettoTraceCategories.ALL_SECTIONS
        assertTrue("Perfetto 섹션 목록이 비어 있으면 안 됩니다.", sections.isNotEmpty())
        assertEquals("중복된 Perfetto 섹션 이름이 존재합니다.", sections.size, sections.toSet().size)
        for (name in sections) {
            assertTrue("섹션 '$name' 길이가 127자를 초과합니다.", name.length <= 127)
            assertTrue(
                "섹션 '$name'이 표준 카테고리 접두사를 따르지 않습니다.",
                name.startsWith("CardDraw.") ||
                    name.startsWith("ClothAnim.") ||
                    name.startsWith("LayerBake.") ||
                    name.startsWith("PhysicsBody.") ||
                    name.startsWith("SoundSchedules.")
            )
        }
    }

    @Test
    fun allPerfettoCounterNamesAreWithinSystraceLimitAndUnique() {
        val counters = PerfettoTraceCategories.ALL_COUNTERS
        assertTrue("Perfetto 카운터 목록이 비어 있으면 안 됩니다.", counters.isNotEmpty())
        assertEquals("중복된 Perfetto 카운터 이름이 존재합니다.", counters.size, counters.toSet().size)
        for (name in counters) {
            assertTrue("카운터 '$name' 길이가 127자를 초과합니다.", name.length <= 127)
            assertTrue(
                "카운터 '$name'이 표준 카테고리 접두사를 따르지 않습니다.",
                name.startsWith("CardDraw.") ||
                    name.startsWith("ClothAnim.") ||
                    name.startsWith("LayerBake.") ||
                    name.startsWith("PhysicsBody.") ||
                    name.startsWith("SoundSchedules.")
            )
        }
    }

    @Test
    fun coordinateRegistryHandlesReuseAndDisposeInO1() {
        val registry = CardCoordinateRegistry()
        val coordsA = FakeLayoutCoordinates(IntSize(300, 120), attached = true)
        val coordsB = FakeLayoutCoordinates(IntSize(300, 120), attached = true)

        registry.register(1L, coordsA)
        registry.register(2L, coordsB)
        assertEquals(2, registry.size)
        assertTrue(registry.containsId(1L))
        assertTrue(registry.containsId(2L))

        // LazyColumn 노드 재사용 시뮬레이션: coordsA가 새 카드 ID 3L에 재바인딩되면 1L 매핑은 O(1) 제거되어야 함
        registry.register(3L, coordsA)
        assertEquals(2, registry.size)
        assertFalse(registry.containsId(1L))
        assertTrue(registry.containsId(3L))

        // 이전 컴포지션의 늦은 onDispose(1L, coordsA)가 새 카드 3L의 매핑을 지우지 않아야 함
        registry.unregister(1L, coordsA)
        assertTrue(registry.containsId(3L))
        assertEquals(2, registry.size)

        // 정상 이탈 시 즉시 제거
        registry.unregister(3L, coordsA)
        assertFalse(registry.containsId(3L))
        assertEquals(1, registry.size)

        // detached 상태 좌표는 liveBounds / boundsOf 조회 시 자동 정리
        coordsB.attached = false
        assertNull(registry.boundsOf(2L))
        assertEquals(0, registry.size)
    }

    @Test
    fun physicsManagerAutoRecyclesAfterRestorationAndProtectsActiveDeformation() {
        val manager = ViscoelasticCardPhysicsManager()
        assertEquals(0, manager.activeBodyMapSize)
        assertEquals(0, manager.pooledBodyCount)

        // 1. 유휴 바디는 onDispose(releaseIfIdle) 시 즉시 풀로 반환됨
        val idleBody = manager.getOrCreateBody(10L)
        assertEquals(1, manager.activeBodyMapSize)
        assertTrue(manager.releaseIfIdle(10L))
        assertEquals(0, manager.activeBodyMapSize)
        assertEquals(1, manager.pooledBodyCount)
        assertNull(manager.getBodyOrNull(10L))

        // 2. 풀에 반환된 바디는 새 카드 상호작용 시 객체 재할당 없이 재사용됨
        val reusedBody = manager.getOrCreateBody(20L)
        assertSame(idleBody, reusedBody)
        assertEquals(1, manager.activeBodyMapSize)
        assertEquals(0, manager.pooledBodyCount)

        // 3. 슬롯 이동 복원 변형 중 화면 밖 이탈(releaseIfIdle)되어도 즉시 중단하지 않고 보호함
        reusedBody.triggerSlotShiftTransition(
            fromSlotDeltaPxX = 0f,
            fromSlotDeltaPxY = 120f,
            cardWidthPx = 360f,
            cardHeightPx = 120f,
            context = null,
            cardTag = "test"
        )
        assertTrue(reusedBody.isDeforming)
        assertFalse("복원 변형 중인 바디는 즉시 회수되면 안 됩니다.", manager.releaseIfIdle(20L))
        assertNotNull(manager.getBodyOrNull(20L))

        // 4. 충분한 물리 프레임을 진행해 복원이 끝나면 stepAllActive가 자동으로 풀로 반환함
        var steps = 0
        while (manager.hasActiveDeformations() && steps < 400) {
            manager.stepAllActive(0.016)
            steps++
        }
        assertFalse("복원 시뮬레이션이 유한 프레임 내 종료되어야 합니다.", manager.hasActiveDeformations())
        assertEquals("복원 완료 후 활성 바디 맵은 0으로 자동 반환되어야 합니다.", 0, manager.activeBodyMapSize)
        assertEquals("반환된 바디가 풀에 보관되어야 합니다.", 1, manager.pooledBodyCount)
        assertTrue(manager.totalRecycledToPoolCount >= 2L)
    }

    @Test
    fun clothLiftAnimationCoordinatorPausesNonEssentialOnScrollAndKeepsDragRunning() {
        var scrolling = false
        val coordinator = ClothLiftAnimationCoordinator(isScrollingProvider = { scrolling })

        val nonEssential = FakeAnimatable(isEssentialAnimation = false, remainingSteps = 2)
        val essentialDrag = FakeAnimatable(isEssentialAnimation = true, remainingSteps = 2)

        coordinator.register(nonEssential)
        coordinator.register(essentialDrag)
        assertEquals(2, coordinator.activeNodeCount)

        // 1. 스크롤 중: 비필수는 일시 정지, 필수 드래그는 정상 스텝
        scrolling = true
        assertTrue(coordinator.hasRunnableNodesNow(nowMs = 100L))
        val steppedDuringScroll = coordinator.stepFrame(nowMs = 116L, dtSeconds = 0.016f)
        assertEquals(1, steppedDuringScroll)
        assertEquals(0, nonEssential.stepCount)
        assertTrue(nonEssential.isPaused)
        assertEquals(1, essentialDrag.stepCount)
        assertFalse(essentialDrag.isPaused)
        assertEquals(1, coordinator.pausedNodeCount)

        // 2. 필수 드래그 완료 후 스크롤 중 비필수만 남으면 hasRunnableNodesNow는 false(루프 suspend)
        coordinator.stepFrame(nowMs = 132L, dtSeconds = 0.016f)
        assertTrue(essentialDrag.settled)
        assertEquals(1, coordinator.activeNodeCount)
        assertFalse(coordinator.hasRunnableNodesNow(nowMs = 148L))

        // 3. 스크롤 종료 후 비필수 애니메이션 재개 및 완료 시 자동 해제
        scrolling = false
        assertTrue(coordinator.hasRunnableNodesNow(nowMs = 200L))
        assertEquals(1, coordinator.stepFrame(nowMs = 216L, dtSeconds = 0.016f))
        assertFalse(nonEssential.isPaused)
        assertEquals(1, nonEssential.stepCount)
        assertEquals(1, coordinator.stepFrame(nowMs = 232L, dtSeconds = 0.016f))
        assertTrue(nonEssential.settled)
        assertEquals(0, coordinator.activeNodeCount)
        assertEquals(0, coordinator.pausedNodeCount)
    }

    @Test
    fun soundTabReadyStateRequiresMatchingRevisionAndBothComponentsReady() {
        assertFalse(SoundTabReadyState.INITIAL.isReady)
        assertFalse(SoundTabReadyState.INITIAL.schedulesLoaded)
        assertFalse(
            SoundTabReadyState(
                dataRevision = 1L,
                preparedRevision = 0L,
                snapshotReady = true,
                groupsReady = true,
                schedulesLoaded = true
            ).isReady
        )
        assertFalse(
            SoundTabReadyState(
                dataRevision = 2L,
                preparedRevision = 2L,
                snapshotReady = true,
                groupsReady = false,
                schedulesLoaded = true
            ).isReady
        )
        assertTrue(
            SoundTabReadyState(
                dataRevision = 2L,
                preparedRevision = 2L,
                snapshotReady = true,
                groupsReady = true,
                schedulesLoaded = true
            ).isReady
        )
    }

    @Test
    fun groupedSchedulesDecoupleMinuteTickSummaryCalculation() {
        val schedules = listOf(
            SoundSchedule(id = 1L, title = "국어", hour = 8, minute = 40, isEnabled = true, groupId = 10L),
            SoundSchedule(id = 2L, title = "수학", hour = 10, minute = 30, isEnabled = true, groupId = 10L),
            SoundSchedule(id = 3L, title = "영어", hour = 13, minute = 10, isEnabled = false, groupId = 10L)
        )
        val grouped = groupSchedulesByGroupId(schedules)
        val morningBuckets = buildPreparedGroupBucketsFromGrouped(grouped, nowMinutes = 8 * 60)
        val middayBuckets = buildPreparedGroupBucketsFromGrouped(grouped, nowMinutes = 9 * 60)
        val nightBuckets = buildPreparedGroupBucketsFromGrouped(grouped, nowMinutes = 22 * 60)

        // 동일한 grouped 맵 인스턴스를 재사용하여 매분 시간 경계마다 재그룹화를 회피
        assertSame(grouped, morningBuckets.schedulesByGroup)
        assertSame(grouped, middayBuckets.schedulesByGroup)

        val morningSummary = morningBuckets.groupSummaryMap[10L]!!
        val middaySummary = middayBuckets.groupSummaryMap[10L]!!
        val nightSummary = nightBuckets.groupSummaryMap[10L]!!
        assertEquals(3, morningSummary.totalCount)
        assertEquals(2, morningSummary.enabledCount)
        assertEquals(8 * 60 + 40, morningSummary.nextAlarmMinutes)
        assertEquals(10 * 60 + 30, middaySummary.nextAlarmMinutes)
        // 오늘 남은 활성 알람이 없으면 다음 날 첫 활성 알람(earliestEnabledMinutes)으로 폴백
        assertEquals(8 * 60 + 40, nightSummary.nextAlarmMinutes)

        // SQL 집계 결과(GroupScheduleAggregate)와의 다음 알람 폴백 일관성 검증
        val sqlAggregateNight = com.example.data.local.GroupScheduleAggregate(
            groupId = 10L,
            totalCount = 3,
            enabledCount = 2,
            firstAlarmMinutes = 8 * 60 + 40,
            lastAlarmMinutes = 13 * 60 + 10,
            earliestEnabledMinutes = 8 * 60 + 40,
            nextTodayMinutes = null
        )
        val resolvedNextAlarm = sqlAggregateNight.nextTodayMinutes ?: sqlAggregateNight.earliestEnabledMinutes
        assertEquals(nightSummary.totalCount, sqlAggregateNight.totalCount)
        assertEquals(nightSummary.enabledCount, sqlAggregateNight.enabledCount)
        assertEquals(nightSummary.firstAlarmMinutes, sqlAggregateNight.firstAlarmMinutes)
        assertEquals(nightSummary.lastAlarmMinutes, sqlAggregateNight.lastAlarmMinutes)
        assertEquals(nightSummary.nextAlarmMinutes, resolvedNextAlarm)
    }

    @Test
    fun tabletRenderProfileIsolatesPhoneModeAndAdaptsToSidebarContentWidth() {
        // 1. 휴대폰 모드(screenWidthDp < 600): 기존 1열 및 기존 프리페치 설정(200/100dp, 그룹 240/80dp) 100% 유지
        val phoneProfile = com.example.ui.utils.TabletRenderProfileResolver.resolveProfile(
            isTabletMode = false,
            availableContentWidthDp = 412
        )
        assertFalse(phoneProfile.isTabletMode)
        assertEquals(1, phoneProfile.columns)
        assertEquals(200, phoneProfile.aheadDp)
        assertEquals(100, phoneProfile.behindDp)
        assertEquals(240, phoneProfile.groupAheadDp)
        assertEquals(80, phoneProfile.groupBehindDp)

        // 2. 태블릿 가로 모드 + 사이드바 축소(전체 1280dp - 사이드바 96dp = 가용 콘텐츠 폭 1184dp >= 1050dp):
        //    3열 배치 및 태블릿 전용 프리페치(128/64dp, 그룹 200/64dp) 적용
        val tabletCollapsedSidebar = com.example.ui.utils.TabletRenderProfileResolver.resolveProfile(
            isTabletMode = true,
            availableContentWidthDp = 1184
        )
        assertTrue(tabletCollapsedSidebar.isTabletMode)
        assertEquals(3, tabletCollapsedSidebar.columns)
        assertEquals(128, tabletCollapsedSidebar.aheadDp)
        assertEquals(64, tabletCollapsedSidebar.behindDp)
        assertEquals(200, tabletCollapsedSidebar.groupAheadDp)
        assertEquals(64, tabletCollapsedSidebar.groupBehindDp)

        // 3. 동일 태블릿(1280dp)에서 사이드바 확장(전체 1280dp - 사이드바 300dp = 가용 콘텐츠 폭 980dp):
        //    전체 화면 폭이 1200dp 이상이더라도 실제 콘텐츠 폭이 1050dp 미만이므로 2열로 자동 전환되어야 함
        val tabletExpandedSidebar = com.example.ui.utils.TabletRenderProfileResolver.resolveProfile(
            isTabletMode = true,
            availableContentWidthDp = 980
        )
        assertEquals(2, tabletExpandedSidebar.columns)

        // 4. 태블릿 세로 모드 + 사이드바 축소(전체 800dp - 사이드바 96dp = 가용 콘텐츠 폭 704dp >= 680dp): 2열
        val tabletPortraitCollapsed = com.example.ui.utils.TabletRenderProfileResolver.resolveProfile(
            isTabletMode = true,
            availableContentWidthDp = 704
        )
        assertEquals(2, tabletPortraitCollapsed.columns)

        // 5. 태블릿 세로 모드 + 사이드바 확장(전체 800dp - 사이드바 300dp = 가용 콘텐츠 폭 500dp < 680dp): 1열
        val tabletPortraitExpanded = com.example.ui.utils.TabletRenderProfileResolver.resolveProfile(
            isTabletMode = true,
            availableContentWidthDp = 500
        )
        assertEquals(1, tabletPortraitExpanded.columns)

        // 6. 경계값 최소 카드 폭(320dp) 검증:
        //    1050dp에서 좌우 패딩 40dp, 간격 48dp 제외 시 (1050-40-48)/3 = 320dp (>= 320dp -> 3열)
        //    680dp에서 좌우 패딩 40dp, 간격 22dp 제외 시 (680-40-22)/2 = 309dp (< 320dp -> 최소 폭 보호로 1열)
        //    702dp에서 좌우 패딩 40dp, 간격 22dp 제외 시 (702-40-22)/2 = 320dp (>= 320dp -> 2열)
        assertEquals(
            3,
            com.example.ui.utils.TabletRenderProfileResolver.resolveTabletColumns(
                contentWidthDp = 1050,
                horizontalPaddingDp = 20,
                cardSpacingDp = 24
            )
        )
        assertEquals(
            2,
            com.example.ui.utils.TabletRenderProfileResolver.resolveTabletColumns(
                contentWidthDp = 702,
                horizontalPaddingDp = 20,
                cardSpacingDp = 22
            )
        )
    }

    @Test
    fun columnTransitionPreservesScrollAnchorIndex() {
        val headerCount = 4 // header_top_fixed + groups_row + alarm_section_header + group_header
        // 3열 상태에서 10번째 일정 행(rowIdx=10)을 보고 있었다면 기준 선형 카드 인덱스는 10 * 3 = 30번 카드
        val anchorLinearIdx = 10 * 3

        // 사이드바 확장으로 3열 -> 2열 전환 시 30번 카드는 2열 기준 rowIdx = 30 / 2 = 15행 (LazyColumn index = 4 + 15 = 19)
        val restored2ColLazyIdx = com.example.ui.utils.TabletRenderProfileResolver.computeRestoredLazyRowIndex(
            headerItemCount = headerCount,
            anchorItemLinearIndex = anchorLinearIdx,
            newColumns = 2
        )
        assertEquals(19, restored2ColLazyIdx)

        // 다시 사이드바 축소로 2열 -> 3열 복귀 시 30번 카드는 3열 기준 rowIdx = 30 / 3 = 10행 (LazyColumn index = 4 + 10 = 14)
        val restored3ColLazyIdx = com.example.ui.utils.TabletRenderProfileResolver.computeRestoredLazyRowIndex(
            headerItemCount = headerCount,
            anchorItemLinearIndex = anchorLinearIdx,
            newColumns = 3
        )
        assertEquals(14, restored3ColLazyIdx)
    }

    private class FakeAnimatable(
        override val isEssentialAnimation: Boolean,
        private var remainingSteps: Int
    ) : ClothLiftAnimatable {
        override var isAnimAttached: Boolean = true
        var stepCount: Int = 0
        var isPaused: Boolean = false
        var settled: Boolean = false

        override fun hasPendingAnimationWork(): Boolean = remainingSteps > 0

        override fun stepCoordinatedAnimation(nowMs: Long, dtSeconds: Float): Boolean {
            if (remainingSteps > 0) {
                remainingSteps--
                stepCount++
                return true
            }
            return false
        }

        override fun onCoordinatedScrollPauseChanged(paused: Boolean, nowMs: Long) {
            isPaused = paused
        }

        override fun onCoordinatedAnimationSettled() {
            settled = true
        }
    }

    private class FakeLayoutCoordinates(
        override val size: IntSize,
        var attached: Boolean
    ) : LayoutCoordinates {
        override val providedAlignmentLines: Set<AlignmentLine> = emptySet()
        override val parentLayoutCoordinates: LayoutCoordinates? = null
        override val parentCoordinates: LayoutCoordinates? = null
        override val isAttached: Boolean get() = attached
        override fun windowToLocal(relativeToWindow: Offset): Offset = Offset.Zero
        override fun localToWindow(relativeToLocal: Offset): Offset = Offset.Zero
        override fun localToRoot(relativeToLocal: Offset): Offset = relativeToLocal
        override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset): Offset = Offset.Zero
        override fun localBoundingBoxOf(sourceCoordinates: LayoutCoordinates, clipBounds: Boolean): Rect = Rect.Zero
        override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified
    }
}
