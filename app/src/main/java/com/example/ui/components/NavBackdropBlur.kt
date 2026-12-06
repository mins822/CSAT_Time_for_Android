package com.example.ui.components

import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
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
 * 플로팅 네비게이션 바(하단 바 / 태블릿 좌측 레일) 뒤의 배경 및 콘텐츠 영역을 실시간으로 번짐(Frosted Blur)
 * 처리하기 위해 캡슐/알약 영역의 루트 좌표, 가시성, 투명도, 소유자 및 프레임 동기화 신호를 추적하는 홀더.
 */
@Stable
class NavBackdropBlurHolder {
    var rootLeft: Float = 0f
        private set
    var rootTop: Float = 0f
        private set
    var rootRight: Float = 0f
        private set
    var rootBottom: Float = 0f
        private set
    var cornerRadiusPx: Float = 0f
        private set
    var alpha: Float = 1f
        private set
    var isVisible: Boolean = false
        private set

    private var activeOwner: String? = null
    @Volatile
    private var syncUntilUptimeMs: Long = 0L

    internal val geometryVersion = mutableIntStateOf(0)
    internal val contentVersion = mutableIntStateOf(0)
    private val syncWakeSignal = mutableIntStateOf(0)

    val width: Float
        get() = (rootRight - rootLeft).coerceAtLeast(0f)

    val height: Float
        get() = (rootBottom - rootTop).coerceAtLeast(0f)

    fun updateBounds(
        boundsInRoot: Rect,
        radiusPx: Float,
        alpha: Float = this.alpha,
        owner: String? = null
    ) {
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        val valid = boundsInRoot.width > 1f && boundsInRoot.height > 1f && clampedAlpha > 0.005f
        val ownerChanged = owner != null && activeOwner != owner
        val changed = ownerChanged ||
            (isVisible != valid) ||
            abs(rootLeft - boundsInRoot.left) > 0.25f ||
            abs(rootTop - boundsInRoot.top) > 0.25f ||
            abs(rootRight - boundsInRoot.right) > 0.25f ||
            abs(rootBottom - boundsInRoot.bottom) > 0.25f ||
            abs(cornerRadiusPx - radiusPx) > 0.25f ||
            abs(this.alpha - clampedAlpha) > 0.01f

        if (changed) {
            if (owner != null) {
                activeOwner = owner
            }
            rootLeft = boundsInRoot.left
            rootTop = boundsInRoot.top
            rootRight = boundsInRoot.right
            rootBottom = boundsInRoot.bottom
            cornerRadiusPx = radiusPx
            this.alpha = clampedAlpha
            isVisible = valid
            geometryVersion.intValue++
            if (valid) pulseSync()
        }
    }

    fun updateAlpha(alpha: Float, owner: String? = null) {
        if (owner != null && activeOwner != null && activeOwner != owner) return
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        val valid = width > 1f && height > 1f && clampedAlpha > 0.005f
        if (abs(this.alpha - clampedAlpha) > 0.01f || isVisible != valid) {
            this.alpha = clampedAlpha
            isVisible = valid
            geometryVersion.intValue++
            if (valid) pulseSync()
        }
    }

    fun invalidateContent() {
        if (isVisible && alpha > 0.005f) {
            contentVersion.intValue++
            pulseSync()
        }
    }

    /**
     * 터치, 전환 애니메이션, 스크롤 등의 화면 변화가 지속되는 동안 매 프레임(vsync) 블러 레이어를 동기화하고
     * 정지 상태에서는 즉시 중단하여 유휴 부하를 0%로 유지합니다.
     */
    fun pulseSync(durationMs: Long = 480L) {
        val target = SystemClock.uptimeMillis() + durationMs.coerceAtLeast(16L)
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
            val active = isVisible && alpha > 0.005f
            val continuous = continuousProvider()
            Triple(wake, active, continuous)
        }.collectLatest { (_, active, _) ->
            if (!active) return@collectLatest
            while (
                isVisible &&
                alpha > 0.005f &&
                (continuousProvider() || SystemClock.uptimeMillis() < syncUntilUptimeMs)
            ) {
                withFrameNanos {
                    contentVersion.intValue++
                }
            }
        }
    }

    fun clear(owner: String? = null) {
        if (owner != null && activeOwner != null && activeOwner != owner) return
        if (isVisible || alpha > 0f || activeOwner != null) {
            activeOwner = null
            isVisible = false
            rootLeft = 0f
            rootTop = 0f
            rootRight = 0f
            rootBottom = 0f
            alpha = 0f
            syncUntilUptimeMs = 0L
            geometryVersion.intValue++
        }
    }
}

/**
 * 배경(AmbientBackground + 스크롤 목록/시계 화면 등)을 ContentDrawScope.record로 동일 프레임에서 1회 기록한 뒤,
 * 네비게이션 바 캡슐 영역에 해당하는 조각만 GPU RenderEffect(BlurEffect)로 번짐 처리하여
 * 네비게이션 바 바로 아래 레이어에 합성하는 Zero-Composition DrawModifierNode.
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
    private var blurredLayer: GraphicsLayer? = null
    private var cachedBlurPx: Float = -1f

    private val pillPath = Path()
    private var cachedLeft: Float = Float.NaN
    private var cachedTop: Float = Float.NaN
    private var cachedRight: Float = Float.NaN
    private var cachedBottom: Float = Float.NaN
    private var cachedRadius: Float = Float.NaN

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
            cachedLeft = Float.NaN
            cachedBlurPx = -1f
            if (isAttached) invalidateDraw()
        }
    }

    override fun onDetach() {
        val gc = graphicsContext
        if (gc != null) {
            backdropLayer?.let { gc.releaseGraphicsLayer(it) }
            blurredLayer?.let { gc.releaseGraphicsLayer(it) }
        }
        backdropLayer = null
        blurredLayer = null
        graphicsContext = null
        cachedBlurPx = -1f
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

        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !holder.isVisible ||
            holder.alpha <= 0.005f ||
            holder.width <= 2f ||
            holder.height <= 2f
        ) {
            drawContent()
            return
        }

        val localLeft = holder.rootLeft - containerRootX
        val localTop = holder.rootTop - containerRootY
        val localRight = holder.rootRight - containerRootX
        val localBottom = holder.rootBottom - containerRootY
        val w = localRight - localLeft
        val h = localBottom - localTop
        if (
            w <= 1f ||
            h <= 1f ||
            localRight <= 0f ||
            localBottom <= 0f ||
            localLeft >= size.width ||
            localTop >= size.height
        ) {
            drawContent()
            return
        }

        val gc = graphicsContext ?: currentValueOf(LocalGraphicsContext).also { graphicsContext = it }
        val bLayer = backdropLayer ?: gc.createGraphicsLayer().also { backdropLayer = it }
        val blurLayer = blurredLayer ?: gc.createGraphicsLayer().also { blurredLayer = it }
        // RenderEffect must be composited from an isolated GPU surface before it is drawn
        // over the original, sharp backdrop. Keep this explicit for OEM/API consistency.
        blurLayer.compositingStrategy = CompositingStrategy.Offscreen

        val fullW = ceil(size.width).toInt().coerceAtLeast(1)
        val fullH = ceil(size.height).toInt().coerceAtLeast(1)
        // 반드시 ContentDrawScope.record(size = ...)를 사용해야 drawContent()의 캔버스가 bLayer로 전환됨
        bLayer.record(size = IntSize(fullW, fullH)) {
            this@draw.drawContent()
        }
        drawLayer(bLayer)

        val blurPx = blurRadius.toPx().coerceAtLeast(1f)
        val padPx = ceil(blurPx * 1.25f).coerceAtMost(256f)
        val blurW = ceil(w + padPx * 2f).toInt().coerceAtLeast(2)
        val blurH = ceil(h + padPx * 2f).toInt().coerceAtLeast(2)

        if (abs(cachedBlurPx - blurPx) > 0.25f) {
            cachedBlurPx = blurPx
            blurLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
        }
        blurLayer.clip = true
        blurLayer.alpha = holder.alpha.coerceIn(0f, 1f)

        val sliceOriginX = localLeft - padPx
        val sliceOriginY = localTop - padPx
        blurLayer.record(size = IntSize(blurW, blurH)) {
            drawRect(color = fallbackBgColor)
            translate(left = -sliceOriginX, top = -sliceOriginY) {
                drawLayer(bLayer)
            }
        }

        val effectiveRadius = min(holder.cornerRadiusPx, min(w * 0.5f, h * 0.5f)).coerceAtLeast(0f)
        if (
            abs(localLeft - cachedLeft) > 0.1f ||
            abs(localTop - cachedTop) > 0.1f ||
            abs(localRight - cachedRight) > 0.1f ||
            abs(localBottom - cachedBottom) > 0.1f ||
            abs(effectiveRadius - cachedRadius) > 0.1f
        ) {
            cachedLeft = localLeft
            cachedTop = localTop
            cachedRight = localRight
            cachedBottom = localBottom
            cachedRadius = effectiveRadius
            pillPath.reset()
            pillPath.addRoundRect(
                RoundRect(
                    left = localLeft,
                    top = localTop,
                    right = localRight,
                    bottom = localBottom,
                    cornerRadius = CornerRadius(effectiveRadius, effectiveRadius)
                )
            )
        }

        clipPath(pillPath, ClipOp.Intersect) {
            translate(left = sliceOriginX, top = sliceOriginY) {
                drawLayer(blurLayer)
            }
        }
    }
}
