package com.example.ui.utils

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import java.util.IdentityHashMap

/**
 * 카드 ID <-> LayoutCoordinates 양방향 O(1) 레지스트리.
 *
 * - 기존 `HashMap.entries.removeAll { it.value === coords && it.key != id }`의
 *   카드 등록당 O(N) / 누적 O(N^2) 스캔 비용을 제거합니다.
 * - 역인덱스([IdentityHashMap])를 통해 LazyColumn/LazyRow 노드 재사용 시
 *   이전 ID 매핑을 상수 시간 O(1)으로 정리합니다.
 * - 카드가 컴포지션에서 이탈할 때 [unregister]로 즉시 해제하여
 *   장시간 스크롤 후에도 detached LayoutCoordinates가 누적되지 않도록 보장합니다.
 */
class CardCoordinateRegistry(initialCapacity: Int = 32) {
    private val byId = HashMap<Long, LayoutCoordinates>(initialCapacity)
    private val byCoords = IdentityHashMap<LayoutCoordinates, Long>(initialCapacity)

    val size: Int
        get() = byId.size

    fun register(id: Long, coords: LayoutCoordinates) {
        val previousOwner = byCoords[coords]
        if (previousOwner != null && previousOwner != id) {
            if (byId[previousOwner] === coords) {
                byId.remove(previousOwner)
            }
        }
        val previousCoords = byId[id]
        if (previousCoords != null && previousCoords !== coords) {
            if (byCoords[previousCoords] == id) {
                byCoords.remove(previousCoords)
            }
        }
        byId[id] = coords
        byCoords[coords] = id
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_CARD_COORDS_REGISTRY_SIZE,
            byId.size.toLong()
        )
    }

    /**
     * 컴포지션 이탈(DisposableEffect onDispose) 시 호출합니다.
     * [coords]가 제공되면 동일 인스턴스인 경우에만 제거하여
     * 노드 재바인딩 순서 경합(새 컴포지션이 먼저 register된 경우)에서도 안전합니다.
     */
    fun unregister(id: Long, coords: LayoutCoordinates? = null) {
        if (coords != null) {
            if (byId[id] === coords) {
                byId.remove(id)
            }
            if (byCoords[coords] == id) {
                byCoords.remove(coords)
            }
        } else {
            val existing = byId.remove(id)
            if (existing != null && byCoords[existing] == id) {
                byCoords.remove(existing)
            }
        }
        ScrollPerfTrace.counter(
            PerfettoTraceCategories.COUNTER_CARD_COORDS_REGISTRY_SIZE,
            byId.size.toLong()
        )
    }

    /** 현재 트리에 attach된 카드들의 root 좌표 Rect만 드래그/스윕 시점에 지연 계산합니다. */
    fun liveBounds(): Map<Long, Rect> {
        val out = HashMap<Long, Rect>(byId.size)
        val iter = byId.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val coords = entry.value
            if (!coords.isAttached) {
                iter.remove()
                if (byCoords[coords] == entry.key) {
                    byCoords.remove(coords)
                }
                continue
            }
            out[entry.key] = coords.toRootRect()
        }
        return out
    }

    fun boundsOf(id: Long): Rect? {
        val coords = byId[id] ?: return null
        if (!coords.isAttached) {
            byId.remove(id)
            if (byCoords[coords] == id) {
                byCoords.remove(coords)
            }
            return null
        }
        return coords.toRootRect()
    }

    fun containsId(id: Long): Boolean = byId.containsKey(id)

    fun clear() {
        byId.clear()
        byCoords.clear()
        ScrollPerfTrace.counter(PerfettoTraceCategories.COUNTER_CARD_COORDS_REGISTRY_SIZE, 0L)
    }

    private fun LayoutCoordinates.toRootRect(): Rect = Rect(
        positionInRoot(),
        Size(size.width.toFloat(), size.height.toFloat())
    )
}
