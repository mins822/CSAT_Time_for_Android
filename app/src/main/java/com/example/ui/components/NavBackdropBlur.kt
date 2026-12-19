package com.example.ui.components

import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/**
 * 개별 플로팅 컴포넌트(사이드바 레일, 상단 검색바, 하단 네비게이션 바 등)의 블러 영역 기술자
 */
@Immutable
data class BlurRegion(
    val id: String,
    val rootLeft: Float,
    val rootTop: Float,
    val rootRight: Float,
    val rootBottom: Float,
    val cornerRadiusPx: Float,
    val alpha: Float = 1f
) {
    val width: Float get() = (rootRight - rootLeft).coerceAtLeast(0f)
    val height: Float get() = (rootBottom - rootTop).coerceAtLeast(0f)
    val isValid: Boolean get() = width > 1f && height > 1f && alpha > 0.005f
}

/**
 * 플로팅 컴포넌트(사이드바 레일, 검색바, 하단 바) 뒤의 배경 및 콘텐츠 영역을 실시간으로 번짐(Frosted Blur)
 * 처리하기 위해 여러 영역의 루트 좌표, 투명도 및 프레임 동기화 신호를 추적하는 다중 영역 홀더.
 */
@Stable
class NavBackdropBlurHolder {
    private val regionsMap = mutableMapOf<String, BlurRegion>()

    // 단일 영역 호환성을 위한 대표 프로퍼티
    val rootLeft: Float get() = primaryRegion?.rootLeft ?: 0f
    val rootTop: Float get() = primaryRegion?.rootTop ?: 0f
    val rootRight: Float get() = primaryRegion?.rootRight ?: 0f
    val rootBottom: Float get() = primaryRegion?.rootBottom ?: 0f
    val cornerRadiusPx: Float get() = primaryRegion?.cornerRadiusPx ?: 0f
    val alpha: Float get() = primaryRegion?.alpha ?: 0f
    val isVisible: Boolean get() = regionsMap.values.any { it.isValid }

    val width: Float get() = (rootRight - rootLeft).coerceAtLeast(0f)
    val height: Float get() = (rootBottom - rootTop).coerceAtLeast(0f)

    private val primaryRegion: BlurRegion?
        get() = regionsMap.values.firstOrNull { it.isValid }

    internal val activeRegions: List<BlurRegion>
        get() = regionsMap.values.filter { it.isValid }

    internal val hasActiveRegions: Boolean
        get() = regionsMap.values.any { it.isValid }

    @Volatile
    private var syncUntilUptimeMs: Long = 0L

    internal val geometryVersion = mutableIntStateOf(0)
    internal val contentVersion = mutableIntStateOf(0)
    private val syncWakeSignal = mutableIntStateOf(0)

    fun updateBounds(
        boundsInRoot: Rect,
        radiusPx: Float,
        alpha: Float = 1f,
        owner: String? = null
    ) {
        val regionId = owner ?: "default"
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        val prev = regionsMap[regionId]
        val changed = prev == null ||
            abs(prev.rootLeft - boundsInRoot.left) > 0.25f ||
            abs(prev.rootTop - boundsInRoot.top) > 0.25f ||
            abs(prev.rootRight - boundsInRoot.right) > 0.25f ||
            abs(prev.rootBottom - boundsInRoot.bottom) > 0.25f ||
            abs(prev.cornerRadiusPx - radiusPx) > 0.25f ||
            abs(prev.alpha - clampedAlpha) > 0.01f

        if (changed) {
            val newRegion = BlurRegion(
                id = regionId,
                rootLeft = boundsInRoot.left,
                rootTop = boundsInRoot.top,
                rootRight = boundsInRoot.right,
                rootBottom = boundsInRoot.bottom,
                cornerRadiusPx = radiusPx,
                alpha = clampedAlpha
            )
            regionsMap[regionId] = newRegion
            geometryVersion.intValue++
            if (newRegion.isValid) pulseSync()
        }
    }

    fun updateAlpha(alpha: Float, owner: String? = null) {
        val regionId = owner ?: "default"
        val prev = regionsMap[regionId] ?: return
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        if (abs(prev.alpha - clampedAlpha) > 0.01f) {
            regionsMap[regionId] = prev.copy(alpha = clampedAlpha)
            geometryVersion.intValue++
            if (clampedAlpha > 0.005f) pulseSync()
        }
    }

    fun invalidateContent() {
        if (hasActiveRegions) {
            contentVersion.intValue++
            pulseSync()
        }
    }

    /**
     * 터치, 전환 애니메이션, 스크롤 등의 화면 변화가 지속되는 동안 매 프레임(vsync) 블러 레이어를 동기화하고
     * 정지 상태에서는 즉시 중단하여 유휴 부하를 0%로 유지합니다. (안정화 320ms settling)
     */
    fun pulseSync(durationMs: Long = 320L) {
        val target = SystemClock.uptimeMillis() + durationMs.coerceAtLeast(8L)
        if (target > syncUntilUptimeMs) {
            syncUntilUptimeMs = target
        }
        syncWakeSignal.intValue++
    }

    suspend fun runSyncLoop(continuousProvider: () -> Boolean) {
        snapshotFlow {
            @Suppress("UNUSED_VARIABLE")
            val geo = geometryVersion.intValue
            val wake = syncWakeSignal.intValue
            val active = hasActiveRegions
            val continuous = continuousProvider()
            Triple(wake, active, continuous)
        }.collectLatest { (_, active, _) ->
            if (!active) return@collectLatest
            while (
                hasActiveRegions &&
                (continuousProvider() || SystemClock.uptimeMillis() < syncUntilUptimeMs)
            ) {
                withFrameNanos {
                    contentVersion.intValue++
                }
            }
        }
    }

    fun clear(owner: String? = null) {
        if (owner != null) {
            if (regionsMap.remove(owner) != null) {
                geometryVersion.intValue++
            }
        } else {
            if (regionsMap.isNotEmpty()) {
                regionsMap.clear()
                syncUntilUptimeMs = 0L
                geometryVersion.intValue++
            }
        }
    }
}

/**
 * 배경(AmbientBackground + 스크롤 목록/시계 화면 등)을 ContentDrawScope.record로 동일 프레임에서 1회 기록한 뒤,
 * 각 플로팅 컴포넌트(사이드바, 검색바, 하단 바) 영역 조각을 2x 다운스케일 GPU RenderEffect(BlurEffect)로
 * 번짐 처리하여 해당 컴포넌트 바로 아래 레이어에 합성하는 Zero-Composition DrawModifierNode.
 */
fun Modifier.navBackdropBlurCapture(
    holder: NavBackdropBlurHolder?,
    fallbackBgColor: Color,
    blurRadius: Dp = 48.dp
): Modifier = if (holder == null) {
    this
} else {
    this.then(
        NavBackdropBlurElement(
            holder = holder,
            fallbackBgColor = fallbackBgColor,
            blurRadius = blurRadius
        )
    )
}

private data class NavBackdropBlurElement(
    val holder: NavBackdropBlurHolder,
    val fallbackBgColor: Color,
    val blurRadius: Dp
) : ModifierNodeElement<NavBackdropBlurNode>() {
    override fun create(): NavBackdropBlurNode = NavBackdropBlurNode(
        holder = holder,
        fallbackBgColor = fallbackBgColor,
        blurRadius = blurRadius
    )

    override fun update(node: NavBackdropBlurNode) {
        node.updateParams(
            newHolder = holder,
            newFallbackBgColor = fallbackBgColor,
            newBlurRadius = blurRadius
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "navBackdropBlurCapture"
        properties["holder"] = holder
        properties["blurRadius"] = blurRadius
    }
}

private class NavBackdropBlurNode(
    private var holder: NavBackdropBlurHolder,
    private var fallbackBgColor: Color,
    private var blurRadius: Dp
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var containerRootX: Float = 0f
    private var containerRootY: Float = 0f

    private var graphicsContext: GraphicsContext? = null
    private var backdropLayer: GraphicsLayer? = null
    private val regionBlurLayers = mutableMapOf<String, GraphicsLayer>()
    private val regionPaths = mutableMapOf<String, Path>()
    private var cachedBlurPx: Float = -1f
    private var cachedBlurEffect: BlurEffect? = null

    fun updateParams(
        newHolder: NavBackdropBlurHolder,
        newFallbackBgColor: Color,
        newBlurRadius: Dp
    ) {
        val changed = holder !== newHolder ||
            fallbackBgColor != newFallbackBgColor ||
            blurRadius != newBlurRadius
        holder = newHolder
        fallbackBgColor = newFallbackBgColor
        blurRadius = newBlurRadius
        if (changed) {
            cachedBlurPx = -1f
            cachedBlurEffect = null
            if (isAttached) invalidateDraw()
        }
    }

    override fun onDetach() {
        val gc = graphicsContext
        if (gc != null) {
            backdropLayer?.let { gc.releaseGraphicsLayer(it) }
            for (layer in regionBlurLayers.values) {
                gc.releaseGraphicsLayer(layer)
            }
        }
        backdropLayer = null
        regionBlurLayers.clear()
        regionPaths.clear()
        graphicsContext = null
        cachedBlurPx = -1f
        cachedBlurEffect = null
        super.onDetach()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val pos = coordinates.positionInRoot()
        if (abs(containerRootX - pos.x) > 0.25f || abs(containerRootY - pos.y) > 0.25f) {
            containerRootX = pos.x
            containerRootY = pos.y
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        @Suppress("UNUSED_VARIABLE")
        val tick = holder.geometryVersion.intValue
        @Suppress("UNUSED_VARIABLE")
        val contentTick = holder.contentVersion.intValue

        val activeRegions = holder.activeRegions
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            activeRegions.isEmpty()
        ) {
            drawContent()
            return
        }

        val gc = graphicsContext ?: currentValueOf(LocalGraphicsContext).also { graphicsContext = it }
        val bLayer = backdropLayer ?: gc.createGraphicsLayer().also { backdropLayer = it }

        val fullW = ceil(size.width).toInt().coerceAtLeast(1)
        val fullH = ceil(size.height).toInt().coerceAtLeast(1)
        // ContentDrawScope.record(size = ...)로 drawContent()를 bLayer로 1회 캡처
        bLayer.record(size = IntSize(fullW, fullH)) {
            this@draw.drawContent()
        }
        drawLayer(bLayer)

        // 네이티브 해상도 1.0x 블러 렌더링 적용 (120Hz 고해상도 선명도 극대화)
        val scale = 1.0f
        val invScale = 1.0f
        val baseBlurPx = blurRadius.toPx()
        val scaledBlurPx = (baseBlurPx * scale).coerceAtLeast(1f)
        val padLocal = ceil(baseBlurPx * 0.75f).coerceAtMost(96f)

        // 미사용 영역 레이어 정리
        val activeIds = activeRegions.map { it.id }.toSet()
        val removeIds = regionBlurLayers.keys.filter { it !in activeIds }
        for (id in removeIds) {
            regionBlurLayers.remove(id)?.let { gc.releaseGraphicsLayer(it) }
            regionPaths.remove(id)
        }

        for (region in activeRegions) {
            val localLeft = region.rootLeft - containerRootX
            val localTop = region.rootTop - containerRootY
            val localRight = region.rootRight - containerRootX
            val localBottom = region.rootBottom - containerRootY
            val w = localRight - localLeft
            val h = localBottom - localTop

            if (
                w <= 1f || h <= 1f ||
                localRight <= 0f || localBottom <= 0f ||
                localLeft >= size.width || localTop >= size.height
            ) {
                continue
            }

            val blurLayer = regionBlurLayers.getOrPut(region.id) {
                gc.createGraphicsLayer()
            }

            val sliceLeft = localLeft - padLocal
            val sliceTop = localTop - padLocal
            val sliceW = w + padLocal * 2f
            val sliceH = h + padLocal * 2f
            val bufferW = ceil(sliceW * scale).toInt().coerceAtLeast(2)
            val bufferH = ceil(sliceH * scale).toInt().coerceAtLeast(2)

            val blurEffect = if (abs(cachedBlurPx - scaledBlurPx) > 0.25f || cachedBlurEffect == null) {
                cachedBlurPx = scaledBlurPx
                BlurEffect(scaledBlurPx, scaledBlurPx, TileMode.Clamp).also { cachedBlurEffect = it }
            } else {
                cachedBlurEffect!!
            }
            blurLayer.renderEffect = blurEffect
            blurLayer.clip = true
            blurLayer.alpha = region.alpha.coerceIn(0f, 1f)

            blurLayer.record(size = IntSize(bufferW, bufferH)) {
                drawRect(color = fallbackBgColor)
                scale(
                    scale = scale,
                    pivot = Offset.Zero
                ) {
                    translate(left = -sliceLeft, top = -sliceTop) {
                        drawLayer(bLayer)
                    }
                }
            }

            val effectiveRadius = min(region.cornerRadiusPx, min(w * 0.5f, h * 0.5f)).coerceAtLeast(0f)
            val path = regionPaths.getOrPut(region.id) { Path() }
            path.reset()
            path.addRoundRect(
                RoundRect(
                    left = localLeft,
                    top = localTop,
                    right = localRight,
                    bottom = localBottom,
                    cornerRadius = CornerRadius(effectiveRadius, effectiveRadius)
                )
            )

            clipPath(path, ClipOp.Intersect) {
                translate(left = sliceLeft, top = sliceTop) {
                    scale(
                        scale = invScale,
                        pivot = Offset.Zero
                    ) {
                        drawLayer(blurLayer)
                    }
                }
            }
        }
    }
}
