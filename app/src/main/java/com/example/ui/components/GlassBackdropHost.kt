package com.example.ui.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.ceil

/**
 * 1계층(Tier-1) 글래스 카드(설정, 전체 서비스, 사운드/그룹 카드 등)가 단일 1/8 해상도
 * GPU 블러 앰비언트 레이어를 공유하여 제로-오버헤드 Frosted Glass 효과를 구현하는 호스트.
 *
 * - 유휴 드리프트: 10Hz (100ms)
 * - 터치 잉크 / 중력 기울기 활성: 30Hz (33ms)
 * - 스크롤/드래그 중: 0Hz (직전 블러 프레임 재사용 -> 120fps 스크롤 무간섭)
 * - 앰비언트 비활성: 0Hz (즉시 폴백 틴트)
 */
@Stable
class GlassBackdropHost(
    private val graphicsContext: GraphicsContext
) {
    internal var ambientBlurLayer: GraphicsLayer? = null
        private set
    internal var sourceWidthPx: Float = 0f
        private set
    internal var sourceHeightPx: Float = 0f
        private set
    internal var bufferWidthPx: Int = 0
        private set
    internal var bufferHeightPx: Int = 0
        private set
    internal var isReady: Boolean = false
        private set

    internal val ambientVersion = mutableIntStateOf(0)

    private var lastUpdateMs: Long = 0L
    private var cachedBlurPx: Float = -1f
    private var cachedBlurEffect: BlurEffect? = null

    fun shouldUpdateAmbient(
        nowMs: Long,
        isScrolling: Boolean,
        isDynamicMotion: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (!isReady) return true
        if (isScrolling) return false
        val intervalMs = if (isDynamicMotion) 33L else 100L
        return (nowMs - lastUpdateMs) >= intervalMs
    }

    fun recordAmbient(
        widthPx: Float,
        heightPx: Float,
        density: Density,
        layoutDirection: LayoutDirection,
        nowMs: Long,
        drawAtSize: DrawScope.(scaledW: Float, scaledH: Float, scaleFactor: Float) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (widthPx <= 1f || heightPx <= 1f) return

        val scaleFactor = AMBIENT_DOWNSCALE
        val bufW = ceil(widthPx * scaleFactor).toInt().coerceIn(8, 512)
        val bufH = ceil(heightPx * scaleFactor).toInt().coerceIn(8, 512)
        val layer = ambientBlurLayer ?: graphicsContext.createGraphicsLayer().also {
            ambientBlurLayer = it
        }

        val blurPx = (AMBIENT_BLUR_RADIUS_DP * density.density * scaleFactor).coerceAtLeast(1.5f)
        val blurEffect = if (abs(cachedBlurPx - blurPx) > 0.2f || cachedBlurEffect == null) {
            cachedBlurPx = blurPx
            BlurEffect(blurPx, blurPx, TileMode.Clamp).also { cachedBlurEffect = it }
        } else {
            cachedBlurEffect!!
        }

        layer.renderEffect = blurEffect
        layer.clip = true
        layer.record(
            density = density,
            layoutDirection = layoutDirection,
            size = IntSize(bufW, bufH)
        ) {
            drawAtSize(bufW.toFloat(), bufH.toFloat(), scaleFactor)
        }

        sourceWidthPx = widthPx
        sourceHeightPx = heightPx
        bufferWidthPx = bufW
        bufferHeightPx = bufH
        isReady = true
        lastUpdateMs = nowMs
        ambientVersion.intValue++
    }

    fun clearAmbient() {
        if (isReady) {
            isReady = false
            lastUpdateMs = 0L
            ambientVersion.intValue++
        }
    }

    fun release() {
        ambientBlurLayer?.let { graphicsContext.releaseGraphicsLayer(it) }
        ambientBlurLayer = null
        cachedBlurEffect = null
        cachedBlurPx = -1f
        isReady = false
        lastUpdateMs = 0L
    }

    companion object {
        private const val AMBIENT_DOWNSCALE = 0.125f
        private const val AMBIENT_BLUR_RADIUS_DP = 44f
    }
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdropHost?> { null }

@Composable
fun rememberGlassBackdropHost(): GlassBackdropHost {
    val graphicsContext = LocalGraphicsContext.current
    val host = remember(graphicsContext) { GlassBackdropHost(graphicsContext) }
    DisposableEffect(host) {
        onDispose { host.release() }
    }
    return host
}

/**
 * 1계층 카드가 공유 1/8 해상도 블러 앰비언트 레이어를 자신의 화면 위치(rootX, rootY)에 맞춰
 * 1회 텍스처 블릿(drawLayer)하고 그 위에 반투명 글래스 틴트를 합성하는 Zero-Composition Modifier.
 */
fun Modifier.glassAmbientBackdrop(
    shape: Shape,
    tintColor: Color,
    fallbackTintColor: Color = tintColor
): Modifier = this.then(
    GlassAmbientBackdropElement(
        shape = shape,
        tintColor = tintColor,
        fallbackTintColor = fallbackTintColor
    )
)

private data class GlassAmbientBackdropElement(
    val shape: Shape,
    val tintColor: Color,
    val fallbackTintColor: Color
) : ModifierNodeElement<GlassAmbientBackdropNode>() {
    override fun create(): GlassAmbientBackdropNode = GlassAmbientBackdropNode(
        shape = shape,
        tintColor = tintColor,
        fallbackTintColor = fallbackTintColor
    )

    override fun update(node: GlassAmbientBackdropNode) {
        node.updateParams(shape, tintColor, fallbackTintColor)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "glassAmbientBackdrop"
        properties["shape"] = shape
        properties["tintColor"] = tintColor
    }
}

private class GlassAmbientBackdropNode(
    private var shape: Shape,
    private var tintColor: Color,
    private var fallbackTintColor: Color
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var rootX: Float = 0f
    private var rootY: Float = 0f
    private var hasRootPos: Boolean = false

    private var cachedOutline: Outline? = null
    private var cachedSize: Size = Size.Unspecified
    private var cachedLayoutDir: LayoutDirection? = null
    private var cachedShape: Shape? = null
    private val clipPathBuffer = Path()

    fun updateParams(
        newShape: Shape,
        newTintColor: Color,
        newFallbackTintColor: Color
    ) {
        val changed = shape != newShape ||
            tintColor != newTintColor ||
            fallbackTintColor != newFallbackTintColor
        shape = newShape
        tintColor = newTintColor
        fallbackTintColor = newFallbackTintColor
        if (changed) {
            cachedOutline = null
            if (isAttached) invalidateDraw()
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val pos = coordinates.positionInRoot()
        if (!hasRootPos || abs(rootX - pos.x) > 0.5f || abs(rootY - pos.y) > 0.5f) {
            rootX = pos.x
            rootY = pos.y
            hasRootPos = true
            invalidateDraw()
        }
    }

    private fun DrawScope.resolveOutline(): Outline {
        val current = cachedOutline
        if (current != null &&
            cachedSize == size &&
            cachedLayoutDir == layoutDirection &&
            cachedShape == shape
        ) {
            return current
        }
        return shape.createOutline(size, layoutDirection, this).also {
            cachedOutline = it
            cachedSize = size
            cachedLayoutDir = layoutDirection
            cachedShape = shape
        }
    }

    override fun ContentDrawScope.draw() {
        val host = currentValueOf(LocalGlassBackdrop)
        @Suppress("UNUSED_VARIABLE")
        val tick = host?.ambientVersion?.intValue ?: 0

        val outline = resolveOutline()
        val blurLayer = host?.ambientBlurLayer
        val canUseBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            hasRootPos &&
            host != null &&
            host.isReady &&
            blurLayer != null &&
            host.bufferWidthPx > 0 &&
            host.bufferHeightPx > 0 &&
            host.sourceWidthPx > 1f &&
            host.sourceHeightPx > 1f

        if (canUseBlur && blurLayer != null && host != null) {
            val scaleX = host.sourceWidthPx / host.bufferWidthPx.toFloat()
            val scaleY = host.sourceHeightPx / host.bufferHeightPx.toFloat()

            val drawFrosted: DrawScope.() -> Unit = {
                translate(left = -rootX, top = -rootY) {
                    scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero) {
                        drawLayer(blurLayer)
                    }
                }
                drawRect(color = tintColor)
            }

            when (outline) {
                is Outline.Rectangle -> clipRect(clipOp = ClipOp.Intersect) { drawFrosted() }
                is Outline.Rounded -> {
                    clipPathBuffer.reset()
                    clipPathBuffer.addRoundRect(outline.roundRect)
                    clipPath(clipPathBuffer, ClipOp.Intersect) { drawFrosted() }
                }
                is Outline.Generic -> clipPath(outline.path, ClipOp.Intersect) { drawFrosted() }
            }
        } else {
            drawOutline(outline = outline, color = fallbackTintColor)
        }

        drawContent()
    }
}
