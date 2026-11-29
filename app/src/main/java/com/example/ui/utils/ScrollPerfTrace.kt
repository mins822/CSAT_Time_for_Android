package com.example.ui.utils

import android.os.Build
import android.os.Trace

/**
 * 사운드 탭 P95/P99 프레임 드롭 원인(카드 Draw · GPU 레이어 베이크 · 물리 객체 생성 · 데이터 집계)을
 * Perfetto 및 Macrobenchmark TraceSectionMetric에서 일관된 카테고리로 식별하기 위한 표준 섹션/카운터 정의.
 *
 * 모든 섹션 이름은 Android Systrace/Perfetto 127자 제한 이내의 정적 상수로 유지하여
 * 핫 패스 문자열 할당을 0건으로 유지합니다.
 */
object PerfettoTraceCategories {
    // 1. 카드 그리기 (Card Drawing)
    const val CARD_FIRST_DRAW = "CardDraw.FirstDraw"
    const val CARD_CLOTH_LIFT_PASS = "CardDraw.ClothLiftPass"
    const val CARD_CACHED_BLIT = "CardDraw.CachedBlit"
    const val CARD_TEMP_SHADING = "CardDraw.TempShading"
    const val CARD_DIRECT_SHADER = "CardDraw.DirectShader"
    const val CARD_CLOTH_ANIM_DIRECT_SHADER = "CardDraw.ClothAnimDirectShader"
    const val CARD_COMPOSITION_COMMITTED = "CardDraw.CompositionCommitted"
    const val CARD_FIRST_LAYOUT = "CardDraw.FirstLayout"
    const val CARD_FIRST_VISIBLE = "CardDraw.FirstVisible"
    const val CARD_PREFETCH_COMPLETE = "CardDraw.PrefetchComplete"
    const val COUNTER_CARD_TEMP_FALLBACK = "CardDraw.TempFallbackCount"

    // 2. GPU 레이어 베이크 및 풀 관리 (Layer Baking)
    const val LAYER_RECORD = "LayerBake.Record"
    const val LAYER_CACHE_HIT = "LayerBake.CacheHit"
    const val LAYER_CACHE_MISS = "LayerBake.CacheMiss"
    const val LAYER_PREWARM_SESSION = "LayerBake.PrewarmSession"
    const val LAYER_PREWARM_ITEM = "LayerBake.PrewarmItem"
    const val LAYER_PREWARM_COMPLETE = "LayerBake.PrewarmComplete"
    const val LAYER_DEFERRED_DRAIN = "LayerBake.DeferredDrain"
    const val LAYER_CONFIG_CANCEL = "LayerBake.ConfigCancel"
    const val LAYER_EVICT_LRU = "LayerBake.EvictLru"
    const val COUNTER_LAYER_POOL_MEMORY_KB = "LayerBake.PoolMemoryKB"
    const val COUNTER_LAYER_POOL_ENTRIES = "LayerBake.PoolEntries"
    const val COUNTER_LAYER_PENDING_QUEUE = "LayerBake.PendingQueueSize"
    const val COUNTER_LAYER_CACHE_MISS_TOTAL = "LayerBake.CacheMissTotal"
    const val COUNTER_LAYER_UNIQUE_KEYS = "LayerBake.UniqueKeys"
    const val COUNTER_LAYER_CACHE_HIT_RATE_PCT = "LayerBake.CacheHitRatePct"
    const val COUNTER_LAYER_IDLE_EVICTION_COUNT = "LayerBake.IdleEvictionCount"
    const val COUNTER_LAYER_ACTIVE_COUNT = "LayerBake.ActiveLayerCount"

    // 3. ClothLift 공유 애니메이션 코디네이터 (ClothAnim)
    const val CLOTH_ANIM_COORDINATOR_TICK = "ClothAnim.CoordinatorTick"
    const val COUNTER_CLOTH_ANIM_ACTIVE_NODES = "ClothAnim.ActiveNodes"
    const val COUNTER_CLOTH_ANIM_PAUSED_NODES = "ClothAnim.PausedNodes"

    // 4. 점탄성 물리 객체 생성 및 변형 (Physics Body Creation & Simulation)
    const val PHYSICS_BODY_CREATE = "PhysicsBody.Create"
    const val PHYSICS_BODY_ALLOCATE_MESH = "PhysicsBody.AllocateMesh"
    const val PHYSICS_BODY_RECLAIM_IDLE = "PhysicsBody.ReclaimIdle"
    const val PHYSICS_BODY_AUTO_RECYCLE = "PhysicsBody.AutoRecycle"
    const val PHYSICS_BODY_MESH_DRAW = "PhysicsBody.MeshDraw"
    const val COUNTER_PHYSICS_ACTIVE_MAP_SIZE = "PhysicsBody.ActiveMapSize"
    const val COUNTER_PHYSICS_POOL_SIZE = "PhysicsBody.PoolSize"
    const val COUNTER_PHYSICS_POOL_RECYCLE_COUNT = "PhysicsBody.PoolRecycleCount"

    // 5. 데이터 사전 준비, 세대 전환, 좌표 레지스트리 및 최초 스크롤 쟁크 구간 (Sound Schedules)
    const val BUILD_GROUP_SUMMARIES = "SoundSchedules.BuildGroupSummaries"
    const val SNAPSHOT_PREPARE = "SoundSchedules.SnapshotPrepare"
    const val SOUND_TAB_READY_TRANSITION = "SoundSchedules.ReadyTransition"
    const val FIRST_SCROLL_JANK = "SoundSchedules.FirstScrollJank"
    const val COUNTER_CARD_COORDS_REGISTRY_SIZE = "SoundSchedules.CoordsRegistrySize"

    val ALL_SECTIONS: List<String> = listOf(
        CARD_FIRST_DRAW,
        CARD_CLOTH_LIFT_PASS,
        CARD_CACHED_BLIT,
        CARD_TEMP_SHADING,
        CARD_DIRECT_SHADER,
        CARD_CLOTH_ANIM_DIRECT_SHADER,
        CARD_COMPOSITION_COMMITTED,
        CARD_FIRST_LAYOUT,
        CARD_FIRST_VISIBLE,
        CARD_PREFETCH_COMPLETE,
        LAYER_RECORD,
        LAYER_CACHE_HIT,
        LAYER_CACHE_MISS,
        LAYER_PREWARM_SESSION,
        LAYER_PREWARM_ITEM,
        LAYER_PREWARM_COMPLETE,
        LAYER_DEFERRED_DRAIN,
        LAYER_CONFIG_CANCEL,
        LAYER_EVICT_LRU,
        CLOTH_ANIM_COORDINATOR_TICK,
        PHYSICS_BODY_CREATE,
        PHYSICS_BODY_ALLOCATE_MESH,
        PHYSICS_BODY_RECLAIM_IDLE,
        PHYSICS_BODY_AUTO_RECYCLE,
        PHYSICS_BODY_MESH_DRAW,
        BUILD_GROUP_SUMMARIES,
        SNAPSHOT_PREPARE,
        SOUND_TAB_READY_TRANSITION,
        FIRST_SCROLL_JANK
    )

    val ALL_COUNTERS: List<String> = listOf(
        COUNTER_CARD_TEMP_FALLBACK,
        COUNTER_LAYER_POOL_MEMORY_KB,
        COUNTER_LAYER_POOL_ENTRIES,
        COUNTER_LAYER_PENDING_QUEUE,
        COUNTER_LAYER_CACHE_MISS_TOTAL,
        COUNTER_LAYER_UNIQUE_KEYS,
        COUNTER_LAYER_CACHE_HIT_RATE_PCT,
        COUNTER_LAYER_IDLE_EVICTION_COUNT,
        COUNTER_LAYER_ACTIVE_COUNT,
        COUNTER_CLOTH_ANIM_ACTIVE_NODES,
        COUNTER_CLOTH_ANIM_PAUSED_NODES,
        COUNTER_PHYSICS_ACTIVE_MAP_SIZE,
        COUNTER_PHYSICS_POOL_SIZE,
        COUNTER_PHYSICS_POOL_RECYCLE_COUNT,
        COUNTER_CARD_COORDS_REGISTRY_SIZE
    )
}

/**
 * Perfetto(Systrace) 커스텀 섹션, 비동기 구간 및 숫자 카운터 트랙을 오버헤드 없이 기록하는 유틸리티.
 */
object ScrollPerfTrace {

    inline fun <T> section(name: String, block: () -> T): T {
        if (Build.VERSION.SDK_INT == 0) return block()
        val safeName = if (name.length <= 127) name else name.substring(0, 127)
        Trace.beginSection(safeName)
        return try {
            block()
        } finally {
            Trace.endSection()
        }
    }

    fun instant(name: String) {
        if (Build.VERSION.SDK_INT == 0) return
        val safeName = if (name.length <= 127) name else name.substring(0, 127)
        Trace.beginSection(safeName)
        Trace.endSection()
    }

    fun beginAsync(name: String, cookie: Int) {
        if (Build.VERSION.SDK_INT == 0) return
        val safeName = if (name.length <= 127) name else name.substring(0, 127)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Trace.beginAsyncSection(safeName, cookie)
        } else {
            Trace.beginSection(safeName)
            Trace.endSection()
        }
    }

    fun endAsync(name: String, cookie: Int) {
        if (Build.VERSION.SDK_INT == 0) return
        val safeName = if (name.length <= 127) name else name.substring(0, 127)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Trace.endAsyncSection(safeName, cookie)
        } else {
            Trace.beginSection(safeName)
            Trace.endSection()
        }
    }

    fun counter(name: String, value: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val safeName = if (name.length <= 127) name else name.substring(0, 127)
            Trace.setCounter(safeName, value)
        }
    }
}
