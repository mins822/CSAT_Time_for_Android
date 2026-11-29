package com.example.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min

/**
 * 하단 네비게이션바의 바깥 음영(ClothLift Apron)을 제외한 순수 알약(Pill) 본체의 루트 좌표를
 * 비스냅샷 원시 필드로 보관하는 경량 홀더.
 *
 * - 스크롤이나 탭 전환 중 리컴포지션을 일절 유발하지 않습니다.
 * - 실제 알약 기하 좌표가 0.25px 이상 변동되거나 가시성이 바뀔 때만 [geometryVersion]을 증가시켜
 *   하위 콘텐츠 컨테이너의 Draw 단계만 정밀 갱신합니다.
 */
@Stable
class BottomNavPillCutoutHolder {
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
    var isVisible: Boolean = false
        private set

    internal val geometryVersion = mutableIntStateOf(0)

    val width: Float
        get() = (rootRight - rootLeft).coerceAtLeast(0f)

    val height: Float
        get() = (rootBottom - rootTop).coerceAtLeast(0f)

    fun updatePillBounds(boundsInRoot: Rect, radiusPx: Float) {
        val valid = boundsInRoot.width > 1f && boundsInRoot.height > 1f
        val changed = (isVisible != valid) ||
            abs(rootLeft - boundsInRoot.left) > 0.25f ||
            abs(rootTop - boundsInRoot.top) > 0.25f ||
            abs(rootRight - boundsInRoot.right) > 0.25f ||
            abs(rootBottom - boundsInRoot.bottom) > 0.25f ||
            abs(cornerRadiusPx - radiusPx) > 0.25f

        if (changed) {
            rootLeft = boundsInRoot.left
            rootTop = boundsInRoot.top
            rootRight = boundsInRoot.right
            rootBottom = boundsInRoot.bottom
            cornerRadiusPx = radiusPx
            isVisible = valid
            geometryVersion.intValue++
        }
    }

    fun clear() {
        if (isVisible) {
            isVisible = false
            rootLeft = 0f
            rootTop = 0f
            rootRight = 0f
            rootBottom = 0f
            geometryVersion.intValue++
        }
    }
}

/**
 * 하위 콘텐츠 레이어에서 하단 네비게이션바의 순수 알약(Pill) 영역과 겹치는 픽셀 조각만
 * `ClipOp.Difference`로 차집합 마스킹하는 Zero-Composition DrawModifierNode.
 *
 * - 알약 바깥의 ClothLift 그림자 에이프런 구간은 전혀 클리핑하지 않으므로,
 *   지나가는 요소가 그림자 아래로 자연스럽게 비칩니다.
 * - 알약 본체와 겹치는 전체 오브젝트를 숨기지 않고 오직 알약 윤곽과 교차하는 부분만 도려냅니다.
 * - 최하단 `AmbientBackground`는 이 컨테이너 바깥(하위)에 그려지므로 알약 내부의 앰비언트 질감은 그대로 유지됩니다.
 */
fun Modifier.bottomNavPillCutout(
    holder: BottomNavPillCutoutHolder?
): Modifier = if (holder == null) {
    this
} else {
    this.then(BottomNavPillCutoutElement(holder))
}

private data class BottomNavPillCutoutElement(
    val holder: BottomNavPillCutoutHolder
) : ModifierNodeElement<BottomNavPillCutoutNode>() {
    override fun create(): BottomNavPillCutoutNode = BottomNavPillCutoutNode(holder)

    override fun update(node: BottomNavPillCutoutNode) {
        node.updateHolder(holder)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bottomNavPillCutout"
        properties["holder"] = holder
    }
}

private class BottomNavPillCutoutNode(
    private var holder: BottomNavPillCutoutHolder
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {

    private var containerRootX: Float = 0f
    private var containerRootY: Float = 0f

    private val cutoutPath = Path()
    private var cachedLeft: Float = Float.NaN
    private var cachedTop: Float = Float.NaN
    private var cachedRight: Float = Float.NaN
    private var cachedBottom: Float = Float.NaN
    private var cachedRadius: Float = Float.NaN

    fun updateHolder(newHolder: BottomNavPillCutoutHolder) {
        if (holder !== newHolder) {
            holder = newHolder
            cachedLeft = Float.NaN
            invalidateDraw()
        }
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
        // Draw 단계 전용 스냅샷 구독 (리컴포지션 0건)
        @Suppress("UNUSED_VARIABLE")
        val tick = holder.geometryVersion.intValue

        if (!holder.isVisible || holder.width <= 2f || holder.height <= 2f) {
            drawContent()
            return
        }

        // 가장자리 안티앨리어싱 실금 방지를 위해 0.5px 안쪽으로 알약 마스크 정렬
        val localLeft = holder.rootLeft - containerRootX + 0.5f
        val localTop = holder.rootTop - containerRootY + 0.5f
        val localRight = holder.rootRight - containerRootX - 0.5f
        val localBottom = holder.rootBottom - containerRootY - 0.5f

        val w = localRight - localLeft
        val h = localBottom - localTop
        if (w <= 1f || h <= 1f || localRight <= 0f || localBottom <= 0f || localLeft >= size.width || localTop >= size.height) {
            drawContent()
            return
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
            cutoutPath.reset()
            cutoutPath.addRoundRect(
                RoundRect(
                    left = localLeft,
                    top = localTop,
                    right = localRight,
                    bottom = localBottom,
                    cornerRadius = CornerRadius(effectiveRadius, effectiveRadius)
                )
            )
        }

        clipPath(cutoutPath, ClipOp.Difference) {
            this@draw.drawContent()
        }
    }
}

/**
 * 하위 화면(설정 대분류 목록, 세부 설정 스크롤 등)의 스크롤 진행 여부를 스냅샷 리컴포지션 없이
 * 최상위 [ClothLiftSurface]에 전달하기 위한 비스냅샷 스크롤 활성 추적기.
 */
@Stable
class ClothScrollActivityTracker {
    private val activeScrollers = ConcurrentHashMap<Int, Boolean>(8)

    fun setScrolling(scrollerId: Int, isScrolling: Boolean) {
        if (isScrolling) {
            activeScrollers[scrollerId] = true
        } else {
            activeScrollers.remove(scrollerId)
        }
    }

    fun isAnyScrolling(): Boolean = activeScrollers.isNotEmpty()
}

val LocalClothScrollTracker = staticCompositionLocalOf<ClothScrollActivityTracker?> { null }
