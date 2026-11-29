package com.example.ui.components

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.ui.utils.PerfettoTraceCategories
import com.example.ui.utils.ScrollPerfTrace

/**
 * ClothLiftAnimationCoordinator가 단일 프레임 루프에서 통합 구동하는 애니메이션 노드 계약.
 * 카드마다 독립적인 코루틴과 withFrameNanos를 생성하는 대신,
 * 실제 애니메이션이 필요한 노드만 코디네이터 활성 집합에 등록합니다.
 */
internal interface ClothLiftAnimatable {
    /** 현재 컴포지션 트리에 attach되어 있는지 여부 */
    val isAnimAttached: Boolean

    /**
     * 드래그 중 강조·확대 등 사용자 직접 조작 애니메이션 여부.
     * true이면 스크롤 중에도 일시 정지하지 않고 즉시 프레임을 갱신합니다.
     * false(선택 강조, 초기 들림, 레이어 크로스페이드 등 비필수 애니메이션)는
     * 스크롤 중 일시 정지되었다가 스크롤 종료 후 매끄럽게 재개됩니다.
     */
    val isEssentialAnimation: Boolean

    /** 진행 중인 들림·스케일·크로스페이드 애니메이션 작업 존재 여부 */
    fun hasPendingAnimationWork(): Boolean

    /** 1프레임 스텝 진행. draw 무효화가 필요하면 true 반환 */
    fun stepCoordinatedAnimation(nowMs: Long, dtSeconds: Float): Boolean

    /** 스크롤 중 비필수 애니메이션 일시 정지/재개 상태 통지 */
    fun onCoordinatedScrollPauseChanged(paused: Boolean, nowMs: Long)

    /** 모든 애니메이션이 정착 완료된 직후 호출 (공유 레이어 풀 경로 복귀를 위해 1회 draw 무효화) */
    fun onCoordinatedAnimationSettled()
}

/**
 * 화면(ClothLiftSurface) 단위 공유 ClothLift 애니메이션 코디네이터.
 *
 * - 카드별 개별 Animation Job / Crossfade Job을 제거하고 단일 `withFrameNanos` 루프로 통합합니다.
 * - 활성 노드가 0개이면 루프를 즉시 종료(유휴 CPU 0%)합니다.
 * - 스크롤 중에는 비필수 애니메이션을 일시 정지해 프레임당 직접 셰이더 실행과 Animation 구간 부하를 줄이며,
 *   스크롤 종료 시 남은 애니메이션을 끊김 없이 재개합니다.
 * - 드래그 중인 카드(`isEssentialAnimation == true`)는 스크롤 여부와 무관하게 항상 정상 구동됩니다.
 */
internal class ClothLiftAnimationCoordinator(
    private val isScrollingProvider: () -> Boolean
) {
    private val activeNodes = ArrayList<ClothLiftAnimatable>(16)

    /** 새 노드가 등록되거나 재개 신호가 필요할 때만 증가하여 단일 프레임 루프를 깨우는 신호 */
    val wakeSignal = mutableIntStateOf(0)

    val activeNodeCount: Int
        get() = activeNodes.size

    var pausedNodeCount: Int = 0
        private set

    fun register(node: ClothLiftAnimatable) {
        if (!node.isAnimAttached || !node.hasPendingAnimationWork()) return
        for (i in 0 until activeNodes.size) {
            if (activeNodes[i] === node) {
                wakeSignal.intValue++
                return
            }
        }
        activeNodes.add(node)
        reportCounters()
        wakeSignal.intValue++
    }

    fun unregister(node: ClothLiftAnimatable) {
        for (i in activeNodes.size - 1 downTo 0) {
            if (activeNodes[i] === node) {
                val lastIdx = activeNodes.size - 1
                val last = activeNodes.removeAt(lastIdx)
                if (i < lastIdx) {
                    activeNodes[i] = last
                }
                reportCounters()
                return
            }
        }
    }

    fun hasActiveNodes(): Boolean = activeNodes.isNotEmpty()

    /**
     * 현재 스크롤 상태에서도 즉시 프레임을 진행해야 하는 노드가 있는지 판별합니다.
     * - 비스크롤 상태: 활성 노드가 1개라도 있으면 true
     * - 스크롤 상태: 드래그 등 필수 애니메이션 노드가 1개라도 있으면 true,
     *   비필수 애니메이션만 남아 있으면 false(스크롤 종료까지 루프 suspend)
     */
    fun hasRunnableNodesNow(nowMs: Long): Boolean {
        if (activeNodes.isEmpty()) return false
        val scrolling = isScrollingProvider()
        if (!scrolling) return true
        var hasEssential = false
        var paused = 0
        for (i in activeNodes.size - 1 downTo 0) {
            val node = activeNodes[i]
            if (!node.isAnimAttached || !node.hasPendingAnimationWork()) {
                removeAtSwap(i)
                continue
            }
            if (node.isEssentialAnimation) {
                hasEssential = true
            } else {
                node.onCoordinatedScrollPauseChanged(paused = true, nowMs = nowMs)
                paused++
            }
        }
        pausedNodeCount = paused
        reportCounters()
        return hasEssential
    }

    /**
     * 단일 프레임에서 모든 활성 노드를 O(활성노드수)로 일괄 스텝합니다.
     * 반환값: 현재 프레임에서 실제로 스텝된 노드 수.
     */
    fun stepFrame(nowMs: Long, dtSeconds: Float): Int {
        if (activeNodes.isEmpty()) {
            pausedNodeCount = 0
            reportCounters()
            return 0
        }
        return ScrollPerfTrace.section(PerfettoTraceCategories.CLOTH_ANIM_COORDINATOR_TICK) {
            val scrolling = isScrollingProvider()
            var steppedCount = 0
            var pausedCount = 0

            for (i in activeNodes.size - 1 downTo 0) {
                val node = activeNodes[i]
                if (!node.isAnimAttached || !node.hasPendingAnimationWork()) {
                    removeAtSwap(i)
                    if (node.isAnimAttached) {
                        node.onCoordinatedScrollPauseChanged(paused = false, nowMs = nowMs)
                        node.onCoordinatedAnimationSettled()
                    }
                    continue
                }

                if (scrolling && !node.isEssentialAnimation) {
                    node.onCoordinatedScrollPauseChanged(paused = true, nowMs = nowMs)
                    pausedCount++
                    continue
                }

                node.onCoordinatedScrollPauseChanged(paused = false, nowMs = nowMs)
                node.stepCoordinatedAnimation(nowMs, dtSeconds)
                steppedCount++

                if (!node.isAnimAttached || !node.hasPendingAnimationWork()) {
                    removeAtSwap(i)
                    if (node.isAnimAttached) {
                        node.onCoordinatedAnimationSettled()
                    }
                }
            }

            pausedNodeCount = pausedCount
            reportCounters()
            steppedCount
        }
    }

    fun clear() {
        activeNodes.clear()
        pausedNodeCount = 0
        reportCounters()
    }

    private fun removeAtSwap(index: Int) {
        val lastIdx = activeNodes.size - 1
        val last = activeNodes.removeAt(lastIdx)
        if (index < lastIdx) {
            activeNodes[index] = last
        }
    }

    private fun reportCounters() {
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_CLOTH_ANIM_ACTIVE_NODES,
            activeNodes.size.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_CLOTH_ANIM_PAUSED_NODES,
            pausedNodeCount.toLong()
        )
    }
}

internal val LocalClothLiftAnimationCoordinator =
    staticCompositionLocalOf<ClothLiftAnimationCoordinator?> { null }
