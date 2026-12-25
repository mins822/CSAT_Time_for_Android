package com.example.ui.components

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.IntOffset
import com.example.alarm.PlaybackLogger
import com.example.ui.utils.PerfettoTraceCategories
import com.example.ui.utils.ScrollPerfTrace
import java.util.ArrayDeque

/**
 * 정적 ClothLift 베이크 결과를 동일 크기·모양·들림 상태의 카드끼리 공유하기 위한 양자화 키.
 * 모든 필드가 원시 타입(Int/Boolean)이므로 equals/hashCode 및 GC 비용이 극도로 낮습니다.
 */
internal data class ClothBakeKey(
    val layerW: Int,
    val layerH: Int,
    val cardWq: Int,
    val cardHq: Int,
    val originX: Int,
    val originY: Int,
    val liftQ: Int,
    val scaleQ: Int,
    val shapeType: Int,
    val shapeParamQ: Int,
    val isDark: Boolean,
    val ambient: Boolean,
    val steps: Int,
    val densityQ: Int,
    val physicsHash: Int = 0
) {
    /** RGBA_8888 기준 오프스크린 레이어 추정 GPU 메모리(Bytes) */
    val estimatedBytes: Long
        get() = layerW.toLong().coerceAtLeast(1L) * layerH.toLong().coerceAtLeast(1L) * 4L
}

/**
 * ClothLiftSurface 단위로 공유되는 GPU 오프스크린 레이어(RenderNode) 풀 및 지연 베이크 큐.
 *
 * - 조회(acquireIfPresent)와 생성(enqueueBake / acquireOrBakeNow)을 엄격히 분리하여
 *   스크롤 중 캐시 미스가 발생하더라도 UI/RenderThread에서 신규 GraphicsLayer.record()를 실행하지 않습니다.
 * - 스크롤 종료 후 프레임 여유 시간에 맞춰 큐에서 프레임당 1개씩 분산 베이크(processNextBakeReturnMs)한 뒤,
 *   해당 키를 대기 중인 카드 노드에만 draw 무효화 콜백을 전달하여 리컴포지션 0건으로 고품질 전환합니다.
 * - 유휴 캐시는 단순 개수([maxIdleEntries])뿐 아니라 추정 GPU 메모리 예산([maxIdleMemoryBytes])을
 *   함께 감시하여 LRU 축출하므로 대형 태블릿 카드에서도 GPU 메모리 무한 증가를 방지합니다.
 * - 모든 베이크/취소/축출 및 풀 메모리 상태는 Perfetto 커스텀 카테고리(`LayerBake.*`)와 카운터 트랙에 기록됩니다.
 */
internal class ClothLiftLayerPool(
    private val graphicsContext: GraphicsContext,
    private val maxIdleEntries: Int = 48,
    private val maxIdleMemoryBytes: Long = 32L * 1024L * 1024L
) {
    private class Entry(
        val layer: GraphicsLayer,
        val estimatedBytes: Long,
        var refs: Int = 0
    )

    private class PendingBakeTask(
        val key: ClothBakeKey,
        val context: Context?,
        val label: String,
        val bake: (GraphicsLayer) -> Unit
    )

    // accessOrder = true: 최근 사용된 항목이 뒤로 이동하여 LRU 유휴 축출이 O(1)에 가깝게 동작
    private val entries = LinkedHashMap<ClothBakeKey, Entry>(64, 0.75f, true)
    private val bakeQueue = ArrayDeque<PendingBakeTask>(24)
    private val pendingKeys = HashSet<ClothBakeKey>(24)
    private val waiters = HashMap<ClothBakeKey, MutableList<() -> Unit>>(24)

    private var idleCount: Int = 0
    private var idleEstimatedBytes: Long = 0L
    private var totalEstimatedBytes: Long = 0L
    private var cacheHitCount: Long = 0L
    private var cacheMissCount: Long = 0L
    private var idleEvictionCount: Long = 0L
    private var disposed: Boolean = false

    /** 작업 큐에 새 항목이 등록될 때마다 증가하여 워커 코루틴을 깨우는 경량 신호 */
    val pendingQueueSignal = mutableIntStateOf(0)

    val currentTotalEstimatedBytes: Long get() = totalEstimatedBytes
    val currentIdleEstimatedBytes: Long get() = idleEstimatedBytes
    val currentEntryCount: Int get() = entries.size
    val currentActiveLayerCount: Int get() = (entries.size - idleCount).coerceAtLeast(0)
    val currentCacheHitCount: Long get() = cacheHitCount
    val currentCacheMissCount: Long get() = cacheMissCount
    val currentIdleEvictionCount: Long get() = idleEvictionCount
    val currentCacheHitRatePercent: Int
        get() {
            val total = cacheHitCount + cacheMissCount
            return if (total == 0L) 100 else ((cacheHitCount * 100L) / total).toInt().coerceIn(0, 100)
        }
    val currentCacheMissRatePercent: Int
        get() {
            val total = cacheHitCount + cacheMissCount
            return if (total == 0L) 0 else (100 - currentCacheHitRatePercent).coerceIn(0, 100)
        }

    fun hasKey(key: ClothBakeKey): Boolean = !disposed && entries.containsKey(key)

    fun hasPendingBakes(): Boolean = !disposed && bakeQueue.isNotEmpty()

    private fun reportPoolCounters() {
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_POOL_MEMORY_KB,
            totalEstimatedBytes / 1024L
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_POOL_ENTRIES,
            entries.size.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_UNIQUE_KEYS,
            entries.size.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_ACTIVE_COUNT,
            currentActiveLayerCount.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_PENDING_QUEUE,
            bakeQueue.size.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_CACHE_HIT_RATE_PCT,
            currentCacheHitRatePercent.toLong()
        )
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_IDLE_EVICTION_COUNT,
            idleEvictionCount
        )
    }

    /**
     * ClothLift 캐시 다양성·효율 지표를 로그로 출력합니다.
     * (CLOTH_UNIQUE_CACHE_KEYS / CLOTH_CACHE_HIT_RATE / CLOTH_CACHE_MISS_RATE /
     *  CLOTH_IDLE_EVICTION_COUNT / CLOTH_ACTIVE_LAYER_COUNT / CLOTH_ESTIMATED_MEMORY)
     */
    fun logCacheTelemetry(context: Context?, trigger: String) {
        if (context == null) return
        val estMb = totalEstimatedBytes / (1024.0 * 1024.0)
        val idleMb = idleEstimatedBytes / (1024.0 * 1024.0)
        PlaybackLogger.logEventIfEnabled(
            context,
            "CLOTH_CACHE_TELEMETRY",
            "ClothLift GPU 캐시 계측($trigger) | CLOTH_UNIQUE_CACHE_KEYS=${entries.size}, CLOTH_ACTIVE_LAYER_COUNT=$currentActiveLayerCount, CLOTH_CACHE_HIT_RATE=${currentCacheHitRatePercent}%($cacheHitCount), CLOTH_CACHE_MISS_RATE=${currentCacheMissRatePercent}%($cacheMissCount), CLOTH_IDLE_EVICTION_COUNT=$idleEvictionCount, CLOTH_ESTIMATED_MEMORY=${String.format("%.2f", estMb)}MB(유휴=${String.format("%.2f", idleMb)}MB)"
        )
    }

    /**
     * 기존 캐시에 존재하는 레이어만 즉시 반환하며, 캐시 미스 시 절대 새 레이어를 생성하지 않습니다.
     */
    fun acquireIfPresent(key: ClothBakeKey): GraphicsLayer? {
        if (disposed) return null
        val existing = entries[key]
        if (existing == null) {
            cacheMissCount++
            ScrollPerfTrace.counter(
                PerfettoTraceCategories.COUNTER_LAYER_CACHE_HIT_RATE_PCT,
                currentCacheHitRatePercent.toLong()
            )
            return null
        }
        cacheHitCount++
        if (existing.refs == 0) {
            if (idleCount > 0) idleCount--
            idleEstimatedBytes = (idleEstimatedBytes - existing.estimatedBytes).coerceAtLeast(0L)
        }
        existing.refs++
        reportPoolCounters()
        return existing.layer
    }

    /**
     * 비스크롤 안정 상태에서 즉시 캐시를 조회하거나, 미스 시 1회 기록 후 참조를 반환합니다.
     */
    fun acquireOrBakeNow(
        key: ClothBakeKey,
        context: Context? = null,
        label: String = "",
        bake: (GraphicsLayer) -> Unit
    ): GraphicsLayer? {
        acquireIfPresent(key)?.let { return it }
        if (disposed) return null

        val layer = createAndRecordLayer(key, context, label, bake) ?: return null
        val bytes = key.estimatedBytes
        entries[key] = Entry(layer = layer, estimatedBytes = bytes, refs = 1)
        totalEstimatedBytes += bytes
        pendingKeys.remove(key)
        trimIdleIfNeeded(context)
        reportPoolCounters()
        notifyWaiters(key)
        return layer
    }

    /**
     * 스크롤 중 캐시 미스된 키를 지연 베이크 작업 큐에 등록합니다.
     * 이미 캐시에 있거나 큐에 대기 중인 키는 하나의 작업으로 통합(중복 등록 방지)합니다.
     */
    fun enqueueBake(
        key: ClothBakeKey,
        context: Context? = null,
        label: String = "",
        bake: (GraphicsLayer) -> Unit
    ) {
        if (disposed) return
        if (entries.containsKey(key) || !pendingKeys.add(key)) return
        bakeQueue.addLast(PendingBakeTask(key = key, context = context, label = label, bake = bake))
        pendingQueueSignal.intValue++
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_LAYER_PENDING_QUEUE,
            bakeQueue.size.toLong()
        )
    }

    /**
     * 화면 구성·밀도·테마·앰비언트 설정이 변경되면 이전 설정 기준의 대기 베이크 작업을 취소하고
     * 더 이상 사용되지 않을 구 설정 유휴 레이어를 메모리에서 회수합니다.
     */
    fun cancelStaleWorkForConfigChange(
        currentDensityQ: Int,
        isDark: Boolean,
        ambient: Boolean,
        physicsHash: Int = 0
    ): Int {
        if (disposed) return 0
        return ScrollPerfTrace.section(PerfettoTraceCategories.LAYER_CONFIG_CANCEL) {
            var cancelledTasks = 0
            if (bakeQueue.isNotEmpty()) {
                val retained = ArrayDeque<PendingBakeTask>(bakeQueue.size)
                while (bakeQueue.isNotEmpty()) {
                    val task = bakeQueue.pollFirst() ?: break
                    val k = task.key
                    if (k.densityQ == currentDensityQ && k.isDark == isDark && k.ambient == ambient && k.physicsHash == physicsHash) {
                        retained.addLast(task)
                    } else {
                        pendingKeys.remove(k)
                        waiters.remove(k)
                        cancelledTasks++
                    }
                }
                while (retained.isNotEmpty()) {
                    bakeQueue.addLast(retained.pollFirst())
                }
            }

            val iter = entries.entries.iterator()
            while (iter.hasNext()) {
                val (k, entry) = iter.next()
                if (entry.refs <= 0 && (k.densityQ != currentDensityQ || k.isDark != isDark || k.ambient != ambient || k.physicsHash != physicsHash)) {
                    iter.remove()
                    if (idleCount > 0) idleCount--
                    idleEvictionCount++
                    idleEstimatedBytes = (idleEstimatedBytes - entry.estimatedBytes).coerceAtLeast(0L)
                    totalEstimatedBytes = (totalEstimatedBytes - entry.estimatedBytes).coerceAtLeast(0L)
                    runCatching { graphicsContext.releaseGraphicsLayer(entry.layer) }
                }
            }
            reportPoolCounters()
            cancelledTasks
        }
    }

    /**
     * 초기 화면 워밍업(PHASE 3)용: 키가 없을 때만 레이어를 베이크하고 refs=0(유휴 캐시)로 등록합니다.
     * 실제로 새 레이어를 기록한 경우 소요 시간(ms)을 반환하고, 이미 캐시에 있었으면 null을 반환합니다.
     */
    fun prewarmIfAbsent(
        key: ClothBakeKey,
        context: Context? = null,
        label: String = "",
        bake: (GraphicsLayer) -> Unit
    ): Double? {
        if (disposed || entries.containsKey(key)) return null
        return ScrollPerfTrace.section(PerfettoTraceCategories.LAYER_PREWARM_ITEM) {
            val startNs = System.nanoTime()
            val layer = createAndRecordLayer(key, context, label, bake) ?: return@section null
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            val bytes = key.estimatedBytes
            entries[key] = Entry(layer = layer, estimatedBytes = bytes, refs = 0)
            idleCount++
            idleEstimatedBytes += bytes
            totalEstimatedBytes += bytes
            pendingKeys.remove(key)
            trimIdleIfNeeded(context)
            reportPoolCounters()
            notifyWaiters(key)
            elapsedMs
        }
    }

    /**
     * 지연 베이크 큐에서 항목 1개만 꺼내 베이크합니다. (프레임당 1레이어 분산 처리)
     * 실제로 작업을 수행했으면 소요 시간(ms)을 반환하고, 큐가 비었으면 null을 반환합니다.
     */
    fun processNextBakeReturnMs(): Double? {
        if (disposed) return null
        while (bakeQueue.isNotEmpty()) {
            val task = bakeQueue.pollFirst() ?: return null
            pendingKeys.remove(task.key)
            if (entries.containsKey(task.key)) {
                reportPoolCounters()
                notifyWaiters(task.key)
                continue
            }
            return ScrollPerfTrace.section(PerfettoTraceCategories.LAYER_DEFERRED_DRAIN) {
                val startNs = System.nanoTime()
                val layer = createAndRecordLayer(task.key, task.context, task.label, task.bake)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                if (layer != null) {
                    val bytes = task.key.estimatedBytes
                    entries[task.key] = Entry(layer = layer, estimatedBytes = bytes, refs = 0)
                    idleCount++
                    idleEstimatedBytes += bytes
                    totalEstimatedBytes += bytes
                    trimIdleIfNeeded(task.context)
                    reportPoolCounters()
                    notifyWaiters(task.key)
                } else {
                    reportPoolCounters()
                }
                elapsedMs
            }
        }
        return null
    }

    fun addWaiter(key: ClothBakeKey, callback: () -> Unit) {
        if (disposed) return
        val list = waiters.getOrPut(key) { ArrayList(4) }
        if (!list.contains(callback)) {
            list.add(callback)
        }
    }

    fun removeWaiter(key: ClothBakeKey, callback: () -> Unit) {
        val list = waiters[key] ?: return
        list.remove(callback)
        if (list.isEmpty()) {
            waiters.remove(key)
        }
    }

    private fun notifyWaiters(key: ClothBakeKey) {
        val list = waiters.remove(key) ?: return
        for (i in 0 until list.size) {
            list[i].invoke()
        }
    }

    private fun createAndRecordLayer(
        key: ClothBakeKey,
        context: Context?,
        label: String,
        bake: (GraphicsLayer) -> Unit
    ): GraphicsLayer? {
        val startNs = System.nanoTime()
        val layer = ScrollPerfTrace.section(PerfettoTraceCategories.LAYER_RECORD) {
            val created = runCatching {
                graphicsContext.createGraphicsLayer().apply {
                    compositingStrategy = CompositingStrategy.Auto
                    clip = false
                    topLeft = IntOffset.Zero
                    alpha = 1f
                    shadowElevation = 0f
                }
            }.getOrNull() ?: return@section null
            bake(created)
            created
        } ?: return null

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        if (context != null) {
            val estKb = key.estimatedBytes / 1024L
            val poolMb = (totalEstimatedBytes + key.estimatedBytes) / (1024.0 * 1024.0)
            PlaybackLogger.logEventIfEnabled(
                context,
                "CLOTH_LAYER_RECORD_TIME",
                "ClothLift 레이어 명령 기록 완료 (${if (label.isNotEmpty()) "$label, " else ""}크기=${key.layerW}x${key.layerH}px, lift=${key.liftQ / 1000f}, 추정=${estKb}KB, 풀누적=${String.format("%.2f", poolMb)}MB, CPU기록=${String.format("%.3f", elapsedMs)} ms)"
            )
        }
        return layer
    }

    fun release(key: ClothBakeKey) {
        if (disposed) return
        val entry = entries[key] ?: return
        if (entry.refs > 0) {
            entry.refs--
            if (entry.refs == 0) {
                idleCount++
                idleEstimatedBytes += entry.estimatedBytes
                trimIdleIfNeeded()
                reportPoolCounters()
            }
        }
    }

    private fun trimIdleIfNeeded(context: Context? = null) {
        if (idleCount <= maxIdleEntries && idleEstimatedBytes <= maxIdleMemoryBytes) return
        var evictedNow = 0
        ScrollPerfTrace.section(PerfettoTraceCategories.LAYER_EVICT_LRU) {
            val iter = entries.entries.iterator()
            while (iter.hasNext() && (idleCount > maxIdleEntries || idleEstimatedBytes > maxIdleMemoryBytes)) {
                val (_, entry) = iter.next()
                if (entry.refs <= 0) {
                    iter.remove()
                    if (idleCount > 0) idleCount--
                    idleEvictionCount++
                    evictedNow++
                    idleEstimatedBytes = (idleEstimatedBytes - entry.estimatedBytes).coerceAtLeast(0L)
                    totalEstimatedBytes = (totalEstimatedBytes - entry.estimatedBytes).coerceAtLeast(0L)
                    runCatching { graphicsContext.releaseGraphicsLayer(entry.layer) }
                }
            }
        }
        if (evictedNow > 0) {
            logCacheTelemetry(context, "lru_evict_$evictedNow")
        }
    }

    fun releaseAll() {
        if (disposed) return
        disposed = true
        bakeQueue.clear()
        pendingKeys.clear()
        waiters.clear()
        for (entry in entries.values) {
            runCatching { graphicsContext.releaseGraphicsLayer(entry.layer) }
        }
        entries.clear()
        idleCount = 0
        idleEstimatedBytes = 0L
        totalEstimatedBytes = 0L
        reportPoolCounters()
    }
}

internal val LocalClothLiftPool = staticCompositionLocalOf<ClothLiftLayerPool?> { null }
