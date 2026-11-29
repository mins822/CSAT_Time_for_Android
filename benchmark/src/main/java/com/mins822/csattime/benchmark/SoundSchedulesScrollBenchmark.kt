package com.mins822.csattime.benchmark

import android.content.Intent
import android.graphics.Point
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * 사운드 탭 최초 스크롤·2차 스크롤·그룹 필터 전환·대량 카드(10/50/100/300/500) 확장성 및
 * 롱프레스/드래그 구간의 P50/P90/P95/P99 프레임 드롭 원인을 정량 분해하기 위한 Jetpack Macrobenchmark 스위트.
 *
 * - [FrameTimingMetric]: 공식 P50/P90/P95/P99 `frameDurationCpuMs` 및 `frameOverrunMs` 기준선
 *   (앱 내부 `FIRST_SCROLL_JANK` 로그는 보조 진단용이며 최종 판정은 본 메트릭을 사용합니다.)
 * - [TraceSectionMetric]: 실제 duration이 존재하는 커스텀 Perfetto 구간(`CardDraw.*`,
 *   `ClothAnim.CoordinatorTick`, `LayerBake.*`, `PhysicsBody.*`, `SoundSchedules.*`)만 합산/측정하며
 *   0-duration instant 마커(`FirstVisible`, `CacheHit`, `CacheMiss` 등)에는 `Mode.Sum`을 적용하지 않습니다.
 * - [StartupTimingMetric]: TTID 및 `ReportDrawnWhen` 기반 세대 일치 TTFD 측정
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalMetricApi::class)
class SoundSchedulesScrollBenchmark {

    companion object {
        private const val TARGET_PACKAGE = "com.mins822.csattime"
        private const val LIST_RES_ID = "sound_schedules_list"
        private const val GROUP_ROW_RES_ID = "sound_groups_row"
        private const val EXTRA_BENCHMARK_SEED_COUNT = "com.mins822.csattime.BENCHMARK_SEED_COUNT"
        private const val UI_WAIT_TIMEOUT_MS = 10_000L

        /** 실제 duration을 측정하는 커스텀 Perfetto 섹션 (PerfettoTraceCategories와 1:1 일치) */
        private const val SEC_CARD_FIRST_DRAW = "CardDraw.FirstDraw"
        private const val SEC_CARD_CLOTH_LIFT_PASS = "CardDraw.ClothLiftPass"
        private const val SEC_CARD_CACHED_BLIT = "CardDraw.CachedBlit"
        private const val SEC_CARD_TEMP_SHADING = "CardDraw.TempShading"
        private const val SEC_CARD_DIRECT_SHADER = "CardDraw.DirectShader"
        private const val SEC_CARD_CLOTH_ANIM_DIRECT_SHADER = "CardDraw.ClothAnimDirectShader"

        private const val SEC_CLOTH_ANIM_COORDINATOR_TICK = "ClothAnim.CoordinatorTick"

        private const val SEC_LAYER_RECORD = "LayerBake.Record"
        private const val SEC_LAYER_PREWARM_SESSION = "LayerBake.PrewarmSession"
        private const val SEC_LAYER_PREWARM_ITEM = "LayerBake.PrewarmItem"
        private const val SEC_LAYER_DEFERRED_DRAIN = "LayerBake.DeferredDrain"
        private const val SEC_LAYER_EVICT_LRU = "LayerBake.EvictLru"

        private const val SEC_PHYSICS_CREATE = "PhysicsBody.Create"
        private const val SEC_PHYSICS_ALLOCATE_MESH = "PhysicsBody.AllocateMesh"
        private const val SEC_PHYSICS_AUTO_RECYCLE = "PhysicsBody.AutoRecycle"
        private const val SEC_PHYSICS_MESH_DRAW = "PhysicsBody.MeshDraw"

        private const val SEC_BUILD_GROUP_SUMMARIES = "SoundSchedules.BuildGroupSummaries"
        private const val SEC_SNAPSHOT_PREPARE = "SoundSchedules.SnapshotPrepare"
    }

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    /**
     * 스크롤 시나리오용 통합 메트릭 세트:
     * FrameTimingMetric(P50/P90/P95/P99) + 실제 duration 섹션별 CPU/렌더링 기여도 분해
     */
    private fun scrollAttributionMetrics(): List<Metric> = listOf(
        FrameTimingMetric(),
        // Card Drawing attribution (duration sections only)
        TraceSectionMetric(SEC_CARD_FIRST_DRAW, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_CARD_CLOTH_LIFT_PASS, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_CARD_CACHED_BLIT, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_CARD_TEMP_SHADING, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_CARD_DIRECT_SHADER, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_CARD_CLOTH_ANIM_DIRECT_SHADER, mode = TraceSectionMetric.Mode.Sum),
        // Shared Animation Coordinator tick attribution
        TraceSectionMetric(SEC_CLOTH_ANIM_COORDINATOR_TICK, mode = TraceSectionMetric.Mode.Sum),
        // Layer Baking attribution (duration sections only)
        TraceSectionMetric(SEC_LAYER_RECORD, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_LAYER_PREWARM_ITEM, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_LAYER_DEFERRED_DRAIN, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_LAYER_EVICT_LRU, mode = TraceSectionMetric.Mode.Sum),
        // Physics Body Creation & Recycling attribution (일반 스크롤에서는 Create=0 이어야 정상)
        TraceSectionMetric(SEC_PHYSICS_CREATE, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_PHYSICS_ALLOCATE_MESH, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_PHYSICS_AUTO_RECYCLE, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_PHYSICS_MESH_DRAW, mode = TraceSectionMetric.Mode.Sum),
        // Data Prep attribution
        TraceSectionMetric(SEC_BUILD_GROUP_SUMMARIES, mode = TraceSectionMetric.Mode.Sum),
        TraceSectionMetric(SEC_SNAPSHOT_PREPARE, mode = TraceSectionMetric.Mode.Sum)
    )

    /**
     * 1. 콜드 스타트 TTID / TTFD 및 초기 데이터/사전 워밍업 비용 측정
     */
    @Test
    fun coldStartupTtidAndTtfd() {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(
                StartupTimingMetric(),
                TraceSectionMetric(SEC_BUILD_GROUP_SUMMARIES, mode = TraceSectionMetric.Mode.First),
                TraceSectionMetric(SEC_SNAPSHOT_PREPARE, mode = TraceSectionMetric.Mode.First),
                TraceSectionMetric(SEC_LAYER_PREWARM_SESSION, mode = TraceSectionMetric.Mode.First),
                TraceSectionMetric(SEC_LAYER_PREWARM_ITEM, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_LAYER_RECORD, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_CARD_FIRST_DRAW, mode = TraceSectionMetric.Mode.Sum)
            ),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            iterations = 5,
            startupMode = StartupMode.COLD,
            setupBlock = {
                pressHome()
            }
        ) {
            startActivityAndWait()
            waitForSoundSchedulesList(device)
        }
    }

    /**
     * 2. 콜드 스타트 직후 최초 세로 스크롤 (Baseline Profile 적용)
     */
    @Test
    fun coldStartFirstVerticalScrollWithBaselineProfile() = measureFirstVerticalScroll(
        compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
        seedCount = 100
    )

    /**
     * 3. 콜드 스타트 직후 최초 세로 스크롤 (컴파일 없음 대조군)
     */
    @Test
    fun coldStartFirstVerticalScrollNoCompilation() = measureFirstVerticalScroll(
        compilationMode = CompilationMode.None(),
        seedCount = 100
    )

    /**
     * 4. 두 번째 세로 스크롤 (워밍업·캐시 재사용 기준선)
     */
    @Test
    fun warmSecondVerticalScrollCacheReuse() {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = scrollAttributionMetrics(),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            iterations = 5,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                startActivityAndWait(createLaunchIntent(seedCount = 100))
                val list = waitForSoundSchedulesList(device)
                list.setGestureMargin(device.displayWidth / 6)
                // 사전 1회 왕복 스크롤로 캐시 워밍업 후 원위치 복귀
                list.fling(Direction.DOWN)
                device.waitForIdle()
                list.fling(Direction.UP)
                device.waitForIdle()
            }
        ) {
            val list = waitForSoundSchedulesList(device)
            list.setGestureMargin(device.displayWidth / 6)
            repeat(2) {
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
            list.fling(Direction.UP)
            device.waitForIdle()
        }
    }

    /**
     * 5. 상단 그룹 카드 가로 스크롤 및 그룹 필터 전환 + 첫 그리기 측정
     */
    @Test
    fun groupFilterSwitchFirstDraw() {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = scrollAttributionMetrics(),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            iterations = 5,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                startActivityAndWait(createLaunchIntent(seedCount = 100))
                waitForSoundSchedulesList(device)
            }
        ) {
            val groupRow = device.wait(Until.findObject(By.res(GROUP_ROW_RES_ID)), UI_WAIT_TIMEOUT_MS)
                ?: waitForSoundSchedulesList(device)
            groupRow.setGestureMargin(device.displayWidth / 10)
            groupRow.fling(Direction.RIGHT)
            device.waitForIdle()

            val groupCards = device.findObjects(By.res(Pattern.compile("group_card_\\d+")))
            if (groupCards.size >= 2) {
                groupCards[1].click()
                device.waitForIdle()
                groupCards[0].click()
                device.waitForIdle()
            } else if (groupCards.size == 1) {
                groupCards[0].click()
                device.waitForIdle()
            }
        }
    }

    /**
     * 6. 카드 롱프레스 및 점탄성 드래그 상호작용 (필수 드래그 애니메이션 + 21x13 메쉬 유지 검증)
     */
    @Test
    fun cardLongPressAndDragPhysics() {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(
                FrameTimingMetric(),
                TraceSectionMetric(SEC_PHYSICS_CREATE, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_PHYSICS_ALLOCATE_MESH, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_PHYSICS_AUTO_RECYCLE, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_PHYSICS_MESH_DRAW, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_CARD_DIRECT_SHADER, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_CARD_CLOTH_ANIM_DIRECT_SHADER, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_CLOTH_ANIM_COORDINATOR_TICK, mode = TraceSectionMetric.Mode.Sum),
                TraceSectionMetric(SEC_CARD_CLOTH_LIFT_PASS, mode = TraceSectionMetric.Mode.Sum)
            ),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            iterations = 5,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                startActivityAndWait(createLaunchIntent(seedCount = 50))
                waitForSoundSchedulesList(device)
            }
        ) {
            val card = device.wait(
                Until.findObject(By.res(Pattern.compile("schedule_card_\\d+"))),
                UI_WAIT_TIMEOUT_MS
            )
            if (card != null) {
                val bounds = card.visibleBounds
                val targetY = (bounds.centerY() + device.displayHeight / 5)
                    .coerceAtMost(device.displayHeight - 120)
                card.drag(Point(bounds.centerX(), targetY), 900)
                device.waitForIdle()
            }
        }
    }

    /**
     * 7~11. 카드 수(10 / 50 / 100 / 300 / 500) 증가에 따른 장거리 왕복 스크롤 확장성 측정 스위트
     */
    @Test
    fun scalabilityRoundTrip10() = measureDatasetScalabilityRoundTrip(seedCount = 10, flingSteps = 2)

    @Test
    fun scalabilityRoundTrip50() = measureDatasetScalabilityRoundTrip(seedCount = 50, flingSteps = 4)

    @Test
    fun scalabilityRoundTrip100() = measureDatasetScalabilityRoundTrip(seedCount = 100, flingSteps = 6)

    @Test
    fun scalabilityRoundTrip300() = measureDatasetScalabilityRoundTrip(seedCount = 300, flingSteps = 8)

    @Test
    fun scalabilityRoundTrip500() = measureDatasetScalabilityRoundTrip(seedCount = 500, flingSteps = 10)

    /**
     * 12. 태블릿 사이드바 확장/축소(열 수 전환 3열 <-> 2열) 및 스크롤 앵커 보존 시나리오 FrameTimingMetric 측정
     */
    @Test
    fun tabletSidebarToggleAndColumnAdaptation() {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = scrollAttributionMetrics(),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            iterations = 5,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                startActivityAndWait(createLaunchIntent(seedCount = 100))
                val list = waitForSoundSchedulesList(device)
                list.setGestureMargin(device.displayWidth / 6)
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
        ) {
            val sidebarToggle = device.findObject(By.res("sidebar_toggle_button"))
            if (sidebarToggle != null) {
                // 1. 사이드바 확장 (예: 1280dp 가로 태블릿에서 콘텐츠 폭 1184dp -> 980dp, 3열 -> 2열 전환 및 스크롤 위치 보존)
                sidebarToggle.click()
                device.waitForIdle()
                // 2. 열 수 변경 상태에서 스크롤
                val list = waitForSoundSchedulesList(device)
                list.setGestureMargin(device.displayWidth / 6)
                list.fling(Direction.DOWN)
                device.waitForIdle()
                // 3. 사이드바 축소 (콘텐츠 폭 980dp -> 1184dp, 2열 -> 3열 복귀 및 스크롤 위치 보존)
                sidebarToggle.click()
                device.waitForIdle()
            }
        }
    }

    private fun measureFirstVerticalScroll(
        compilationMode: CompilationMode,
        seedCount: Int
    ) {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = scrollAttributionMetrics(),
            compilationMode = compilationMode,
            iterations = 5,
            startupMode = StartupMode.COLD,
            setupBlock = {
                pressHome()
            }
        ) {
            startActivityAndWait(createLaunchIntent(seedCount = seedCount))
            val list = waitForSoundSchedulesList(device)
            list.setGestureMargin(device.displayWidth / 6)
            // 최초 세로 스크롤(아래 방향) + 유휴 분산 베이크 구간 관찰 + 추가 스크롤
            list.fling(Direction.DOWN)
            device.waitForIdle()
            list.fling(Direction.DOWN)
            device.waitForIdle()
        }
    }

    private fun measureDatasetScalabilityRoundTrip(
        seedCount: Int,
        flingSteps: Int
    ) {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = scrollAttributionMetrics(),
            compilationMode = CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require),
            iterations = 5,
            startupMode = StartupMode.WARM,
            setupBlock = {
                pressHome()
                startActivityAndWait(createLaunchIntent(seedCount = seedCount))
                waitForSoundSchedulesList(device)
            }
        ) {
            val list = waitForSoundSchedulesList(device)
            list.setGestureMargin(device.displayWidth / 6)
            repeat(flingSteps) {
                list.fling(Direction.DOWN)
                device.waitForIdle()
            }
            repeat(flingSteps) {
                list.fling(Direction.UP)
                device.waitForIdle()
            }
        }
    }

    private fun createLaunchIntent(seedCount: Int): Intent =
        Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(TARGET_PACKAGE)
            putExtra(EXTRA_BENCHMARK_SEED_COUNT, seedCount)
        }

    private fun waitForSoundSchedulesList(device: UiDevice): UiObject2 {
        val list = device.wait(Until.findObject(By.res(LIST_RES_ID)), UI_WAIT_TIMEOUT_MS)
        checkNotNull(list) {
            "SoundSchedulesScreen LazyColumn(testTag=$LIST_RES_ID)을 ${UI_WAIT_TIMEOUT_MS}ms 내에 찾지 못했습니다."
        }
        return list
    }
}
