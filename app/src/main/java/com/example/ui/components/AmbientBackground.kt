package com.example.ui.components

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.AppExecutionState
import com.example.alarm.AppStateManager
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

import com.example.utils.tr

data class AmbientPalette(
    val name: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val nameEn: String = name
) {
    @Composable
    fun localizedName(): String = tr(name, nameEn)
}

object AmbientPalettes {
    val PALETTES = listOf(
        AmbientPalette("동적 색상 연동", Color.Transparent, Color.Transparent, Color.Transparent, "Dynamic Color Sync"),
        AmbientPalette("라벤더 & 하늘색", Color(0xFF8B5CF6), Color(0xFF38BDF8), Color(0xFFA78BFA), "Lavender & Sky"),
        AmbientPalette("선셋 파스텔", Color(0xFFFF758C), Color(0xFFFFB199), Color(0xFFFA709A), "Sunset Pastel"),
        AmbientPalette("민트 & 에메랄드", Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF34D399), "Mint & Emerald"),
        AmbientPalette("웜 피치", Color(0xFFF97316), Color(0xFFFBBF24), Color(0xFFFDA4AF), "Warm Peach"),
        AmbientPalette("딥 오로라", Color(0xFF818CF8), Color(0xFFC084FC), Color(0xFF2DD4BF), "Deep Aurora")
    )
}

private const val UNIT_BRUSH_RADIUS = 256f
private const val MAX_INK_DROPS = 12
private const val MAX_SHADER_INK_SLOTS = 9 // 8 touch drops + 1 active touch glow
private const val INK_DROP_DURATION_MS = 2200f

private class InkDropRingBuffer {
    val centerX = FloatArray(MAX_INK_DROPS)
    val centerY = FloatArray(MAX_INK_DROPS)
    val spawnMs = LongArray(MAX_INK_DROPS)
    val colorIdx = IntArray(MAX_INK_DROPS)
    val brushes = arrayOfNulls<Brush>(MAX_INK_DROPS)
    var writeIdx = 0

    fun push(x: Float, y: Float, timeMs: Long, cIdx: Int, brush: Brush?) {
        val idx = writeIdx
        centerX[idx] = x
        centerY[idx] = y
        spawnMs[idx] = timeMs
        colorIdx[idx] = cIdx
        brushes[idx] = brush
        writeIdx = (idx + 1) % MAX_INK_DROPS
    }
}

private fun createUnitInkBrush(
    color: Color,
    baseAlpha: Float,
    isDarkTheme: Boolean
): Brush {
    val a = baseAlpha.coerceIn(0f, 1f)
    return Brush.radialGradient(
        colorStops = if (isDarkTheme) arrayOf(
            0.0f to color.copy(alpha = a),
            0.35f to color.copy(alpha = a * 0.50f),
            0.70f to color.copy(alpha = a * 0.18f),
            1.0f to Color.Transparent
        ) else arrayOf(
            0.0f to color.copy(alpha = a),
            0.35f to color.copy(alpha = a * 0.50f),
            0.70f to color.copy(alpha = a * 0.18f),
            1.0f to Color.White.copy(alpha = 0f)
        ),
        center = Offset.Zero,
        radius = UNIT_BRUSH_RADIUS
    )
}

@Stable
private class AmbientTouchRelay {
    var onDown: ((Offset) -> Unit)? = null
    var onMove: ((Offset) -> Unit)? = null
    var onUp: ((Offset) -> Unit)? = null
}

/**
 * 앰비언트 배경 래퍼:
 * - 비활성 상태(앰비언트 OFF 또는 백그라운드/화면 꺼짐)에서는 무한 애니메이션·중력 센서·GPU 셰이더를
 *   컴포지션에서 완전히 제외하여 0% CPU/GPU 오버헤드로 단색 바탕만 렌더링합니다.
 * - 단일 부모 Box 내에서 content()의 컴포지션 위치를 고정 유지하여,
 *   타종/스톱워치 ↔ 전체 서비스 등 enabled 전환 시에도 탭 슬라이드 애니메이션(ViscoelasticTabTransition)이 끊기지 않습니다.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    intensity: Float = 1.0f,
    colorPaletteIndex: Int = 0,
    content: @Composable () -> Unit = {}
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val appState by AppStateManager.executionState.collectAsStateWithLifecycle()
    val isAmbientActive = enabled && appState == AppExecutionState.FOREGROUND
    val touchRelay = remember { AmbientTouchRelay() }
    val glassBackdrop = LocalGlassBackdrop.current

    LaunchedEffect(isAmbientActive, glassBackdrop) {
        if (!isAmbientActive) {
            glassBackdrop?.clearAmbient()
        }
    }

    val gestureModifier = if (isAmbientActive) {
        Modifier.pointerInput(touchRelay) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var lastPos = down.position
                touchRelay.onDown?.invoke(lastPos)

                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.pressed }
                    if (change != null) {
                        val currentPos = change.position
                        lastPos = currentPos
                        touchRelay.onMove?.invoke(currentPos)
                    }
                } while (event.changes.any { it.pressed })

                touchRelay.onUp?.invoke(lastPos)
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .then(gestureModifier)
    ) {
        if (isAmbientActive) {
            ActiveAmbientBackdrop(
                backgroundColor = backgroundColor,
                intensity = intensity,
                colorPaletteIndex = colorPaletteIndex,
                touchRelay = touchRelay
            )
        }
        // Foreground content stays mounted in a stable composition slot across ambient toggles
        content()
    }
}

@Composable
private fun ActiveAmbientBackdrop(
    backgroundColor: Color,
    intensity: Float,
    colorPaletteIndex: Int,
    touchRelay: AmbientTouchRelay
) {
    val vulkanCaps = com.example.ui.graphics.LocalVulkanCapabilities.current

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val isDarkTheme = backgroundColor.luminance() < 0.5f

    fun blendColor(base: Color, target: Color, ratio: Float): Color {
        val r = base.red + (target.red - base.red) * ratio
        val g = base.green + (target.green - base.green) * ratio
        val b = base.blue + (target.blue - base.blue) * ratio
        val a = base.alpha + (target.alpha - base.alpha) * ratio
        return Color(r, g, b, a)
    }

    val selectedPalette = AmbientPalettes.PALETTES.getOrElse(colorPaletteIndex) { AmbientPalettes.PALETTES[0] }

    val ambientPrimary = remember(primaryColor, colorPaletteIndex, isDarkTheme) {
        if (colorPaletteIndex == 0) {
            if (isDarkTheme) blendColor(primaryColor, Color.Black, 0.55f) else Color(0xFFD5D6EA)
        } else {
            if (isDarkTheme) blendColor(selectedPalette.primary, Color.Black, 0.40f) else selectedPalette.primary.copy(alpha = 0.35f)
        }
    }

    val ambientSecondary = remember(secondaryColor, colorPaletteIndex, isDarkTheme) {
        if (colorPaletteIndex == 0) {
            if (isDarkTheme) blendColor(secondaryColor, Color.Black, 0.55f) else Color(0xFFECC5C0)
        } else {
            if (isDarkTheme) blendColor(selectedPalette.secondary, Color.Black, 0.40f) else selectedPalette.secondary.copy(alpha = 0.35f)
        }
    }

    val ambientTertiary = remember(tertiaryColor, colorPaletteIndex, isDarkTheme) {
        if (colorPaletteIndex == 0) {
            if (isDarkTheme) blendColor(tertiaryColor, Color.Black, 0.55f) else Color(0xFFFFF0F5)
        } else {
            if (isDarkTheme) blendColor(selectedPalette.tertiary, Color.Black, 0.40f) else selectedPalette.tertiary.copy(alpha = 0.35f)
        }
    }

    val alphaScale = intensity.coerceIn(0.1f, 2.0f)
    val blob1Alpha = ((if (isDarkTheme) 0.65f else 0.45f) * alphaScale).coerceIn(0f, 1f)
    val blob2Alpha = ((if (isDarkTheme) 0.55f else 0.35f) * alphaScale).coerceIn(0f, 1f)
    val blob3Alpha = ((if (isDarkTheme) 0.45f else 0.25f) * alphaScale).coerceIn(0f, 1f)
    val baseInkAlpha = ((if (isDarkTheme) 0.385f else 0.315f) * alphaScale).coerceIn(0f, 1f)

    val touchPaletteColors = remember(ambientPrimary, ambientSecondary, ambientTertiary, isDarkTheme) {
        if (!isDarkTheme) {
            arrayOf(
                Color(0xFFD5D6EA),
                Color(0xFFECC5C0),
                Color(0xFFFFF0F5),
                Color(0xFFBCC6CC),
                Color(0xFFE3F2FD),
                Color(0xFFEDE7F6)
            )
        } else {
            arrayOf(ambientPrimary, ambientTertiary, ambientSecondary)
        }
    }

    // API 33+ Skia-Vulkan 단일 패스 SPIR-V 셰이더 홀더 (비동기 백그라운드 컴파일로 첫 프레임 지연 제거)
    val shaderReadyTick = ambientShaderReadySignal.intValue
    val vulkanShaderHolder = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        vulkanCaps.useSinglePassSpirvShaders &&
        shaderReadyTick >= 0
    ) {
        AmbientVulkanAgslHolder.peekShared()
    } else {
        null
    }
    LaunchedEffect(vulkanCaps.useSinglePassSpirvShaders) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && vulkanCaps.useSinglePassSpirvShaders) {
            prewarmAmbientVulkanShaderAsync()
        }
    }
    val useVulkanSinglePass = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && vulkanShaderHolder != null

    // API 24~32 폴백 전용 브러시 캐시 (단일 패스 Vulkan 셰이더 사용 시 불필요한 RadialGradient 할당 생략)
    val blob1Brush = remember(useVulkanSinglePass, ambientPrimary, ambientSecondary, isDarkTheme, blob1Alpha) {
        if (useVulkanSinglePass) null else Brush.radialGradient(
            colorStops = if (isDarkTheme) arrayOf(
                0.0f to ambientPrimary.copy(alpha = blob1Alpha),
                0.4f to ambientPrimary.copy(alpha = blob1Alpha * 0.5f),
                0.75f to ambientSecondary.copy(alpha = blob1Alpha * 0.15f),
                1.0f to Color.Transparent
            ) else arrayOf(
                0.0f to ambientPrimary.copy(alpha = blob1Alpha),
                0.45f to ambientPrimary.copy(alpha = blob1Alpha * 0.45f),
                0.80f to ambientSecondary.copy(alpha = blob1Alpha * 0.12f),
                1.0f to Color.White.copy(alpha = 0f)
            ),
            center = Offset.Zero,
            radius = UNIT_BRUSH_RADIUS
        )
    }

    val blob2Brush = remember(useVulkanSinglePass, ambientTertiary, ambientSecondary, isDarkTheme, blob2Alpha) {
        if (useVulkanSinglePass) null else Brush.radialGradient(
            colorStops = if (isDarkTheme) arrayOf(
                0.0f to ambientTertiary.copy(alpha = blob2Alpha),
                0.5f to ambientSecondary.copy(alpha = blob2Alpha * 0.4f),
                1.0f to Color.Transparent
            ) else arrayOf(
                0.0f to ambientTertiary.copy(alpha = blob2Alpha),
                0.5f to ambientSecondary.copy(alpha = blob2Alpha * 0.35f),
                1.0f to Color.White.copy(alpha = 0f)
            ),
            center = Offset.Zero,
            radius = UNIT_BRUSH_RADIUS
        )
    }

    val blob3Brush = remember(useVulkanSinglePass, ambientSecondary, ambientPrimary, isDarkTheme, blob3Alpha) {
        if (useVulkanSinglePass) null else Brush.radialGradient(
            colorStops = if (isDarkTheme) arrayOf(
                0.0f to ambientSecondary.copy(alpha = blob3Alpha),
                0.6f to ambientPrimary.copy(alpha = blob3Alpha * 0.3f),
                1.0f to Color.Transparent
            ) else arrayOf(
                0.0f to ambientSecondary.copy(alpha = blob3Alpha),
                0.6f to ambientPrimary.copy(alpha = blob3Alpha * 0.25f),
                1.0f to Color.White.copy(alpha = 0f)
            ),
            center = Offset.Zero,
            radius = UNIT_BRUSH_RADIUS
        )
    }

    val vignetteBrush = remember(useVulkanSinglePass) {
        if (useVulkanSinglePass) null else Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to Color.Transparent,
                0.4f to Color.Transparent,
                0.75f to Color.Black.copy(alpha = 0.30f),
                1.0f to Color.Black.copy(alpha = 0.65f)
            ),
            center = Offset.Zero,
            radius = UNIT_BRUSH_RADIUS
        )
    }

    val cachedTouchBrushes = remember(useVulkanSinglePass, touchPaletteColors, baseInkAlpha, isDarkTheme) {
        if (useVulkanSinglePass) null else Array(touchPaletteColors.size) { idx ->
            createUnitInkBrush(touchPaletteColors[idx], baseInkAlpha, isDarkTheme)
        }
    }

    // Infinite transition for fluid organic movement ("꿀렁꿀렁") — 활성 상태에서만 구동
    val infiniteTransition = rememberInfiniteTransition(label = "AmbientLiquidMotion")

    val phase1State = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(28000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase1"
    )

    val phase2State = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(38000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase2"
    )

    val phase3State = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(48000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase3"
    )

    val pulseScaleState = infiniteTransition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.10f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    // Zero-Allocation Touch Ink Diffusion Ring Buffer & 사전 할당 유니폼 버퍼
    val inkDropRing = remember { InkDropRingBuffer() }
    val inkGeomBuf = remember { FloatArray(MAX_SHADER_INK_SLOTS * 4) }
    val inkColBuf = remember { FloatArray(MAX_SHADER_INK_SLOTS * 4) }

    var activeTouchPos by remember { mutableStateOf(Offset.Unspecified) }
    var activeTouchDownMs by remember { mutableLongStateOf(0L) }
    var activeTouchColorIdx by remember { mutableIntStateOf(0) }
    var nextDropCounter by remember { mutableIntStateOf(0) }

    val density = LocalDensity.current
    val minDragDistPx = with(density) { 16.dp.toPx() }
    val minDragDistSq = minDragDistPx * minDragDistPx

    // Hardware Sensor (Gravity) — 활성 상태에서만 리스너 등록
    val gravityOffset = rememberGravityOffset()

    val smoothGravityXState = com.example.ui.utils.rememberViscoelasticFloatAsState(
        targetValue = gravityOffset.x,
        profile = com.example.ui.utils.ViscoelasticProfilePresets.SMOOTH_PROGRESS,
        visibilityThreshold = 0.004f,
        label = "GravityX"
    )
    val smoothGravityYState = com.example.ui.utils.rememberViscoelasticFloatAsState(
        targetValue = gravityOffset.y,
        profile = com.example.ui.utils.ViscoelasticProfilePresets.SMOOTH_PROGRESS,
        visibilityThreshold = 0.004f,
        label = "GravityY"
    )

    val currentTouchColors by rememberUpdatedState(touchPaletteColors)
    val currentCachedTouchBrushes by rememberUpdatedState(cachedTouchBrushes)
    val maxInkDropsToRender = vulkanCaps.maxAmbientInkDrops

    DisposableEffect(touchRelay, minDragDistSq) {
        var gestureActiveColorIdx = 0
        var gestureLastPos = Offset.Zero
        var gestureChosenBrush: Brush? = null

        touchRelay.onDown = { downPos ->
            gestureLastPos = downPos
            val paletteSize = currentTouchColors.size.coerceAtLeast(1)
            val chosenIdx = (++nextDropCounter and 0x7FFFFFFF) % paletteSize
            gestureActiveColorIdx = chosenIdx
            gestureChosenBrush = currentCachedTouchBrushes?.getOrNull(chosenIdx)
            activeTouchColorIdx = chosenIdx
            activeTouchDownMs = SystemClock.uptimeMillis()
            activeTouchPos = downPos
        }

        touchRelay.onMove = { currentPos ->
            activeTouchPos = currentPos
            val dx = currentPos.x - gestureLastPos.x
            val dy = currentPos.y - gestureLastPos.y
            if (dx * dx + dy * dy >= minDragDistSq) {
                inkDropRing.push(
                    x = gestureLastPos.x,
                    y = gestureLastPos.y,
                    timeMs = SystemClock.uptimeMillis(),
                    cIdx = gestureActiveColorIdx,
                    brush = gestureChosenBrush
                )
                gestureLastPos = currentPos
            }
        }

        touchRelay.onUp = { lastPointerPos ->
            val releasePos = if (activeTouchPos != Offset.Unspecified) activeTouchPos else lastPointerPos
            inkDropRing.push(
                x = releasePos.x,
                y = releasePos.y,
                timeMs = SystemClock.uptimeMillis(),
                cIdx = gestureActiveColorIdx,
                brush = gestureChosenBrush
            )
            activeTouchPos = Offset.Unspecified
        }

        onDispose {
            touchRelay.onDown = null
            touchRelay.onMove = null
            touchRelay.onUp = null
        }
    }

    val baseCanvasColor = backgroundColor
    val frostedVeilAlpha = if (isDarkTheme) 0.16f else 0.10f
    val frostedVeilColor = backgroundColor.copy(alpha = frostedVeilAlpha)
    val glassBackdrop = LocalGlassBackdrop.current
    val scrollTracker = LocalClothScrollTracker.current
    val lastGravitySnap = remember { FloatArray(2) { Float.NaN } }

    Canvas(
        modifier = Modifier.fillMaxSize()
    ) {
            val width = size.width
            val height = size.height
            if (width <= 0f || height <= 0f) return@Canvas

            val phase1 = phase1State.value
            val phase2 = phase2State.value
            val phase3 = phase3State.value
            val pulseScale = pulseScaleState.value
            val smoothGravityX = smoothGravityXState.value
            val smoothGravityY = smoothGravityYState.value
            val nowMs = SystemClock.uptimeMillis()

            val screenDiagonal = maxOf(1f, hypot(width, height))
            val minSide = min(width, height)
            val baseRadius = maxOf(1f, minSide * 0.42f * pulseScale)

            val gravityOffsetX = smoothGravityX * width * 0.10f
            val gravityOffsetY = smoothGravityY * height * 0.10f

            val offsetX1 = (sin(phase1) * 0.14f + sin(phase1 * 2f) * 0.03f) * width + gravityOffsetX * 1.2f
            val offsetY1 = (cos(phase1) * 0.10f + cos(phase1 * 2f) * 0.02f) * height + gravityOffsetY * 1.2f
            val center1X = width * 0.25f + offsetX1
            val center1Y = height * 0.35f + offsetY1
            val radius1 = maxOf(1f, baseRadius * 1.1f)

            val offsetX2 = (cos(phase2) * 0.12f + cos(phase2 * 2f) * 0.03f) * width + gravityOffsetX * 0.8f
            val offsetY2 = (sin(phase2) * 0.10f + sin(phase2 * 2f) * 0.02f) * height + gravityOffsetY * 0.8f
            val center2X = width * 0.75f + offsetX2
            val center2Y = height * 0.45f + offsetY2
            val radius2 = maxOf(1f, baseRadius * 0.95f)

            val offsetX3 = (sin(phase3) * 0.09f + sin(phase3 * 2f) * 0.02f) * width + gravityOffsetX * 1.5f
            val offsetY3 = (cos(phase3) * 0.08f + cos(phase3 * 2f) * 0.02f) * height + gravityOffsetY * 1.5f
            val center3X = width * 0.45f + offsetX3
            val center3Y = height * 0.70f + offsetY3
            val radius3 = maxOf(1f, baseRadius * 0.75f)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && vulkanShaderHolder != null) {
                // =========================================================================
                // 단일 패스 Skia-Vulkan SPIR-V AGSL 파이프라인 (오버드로우 18x -> 1.0x 불투명)
                // =========================================================================
                var inkCount = 0
                val colorsArr = touchPaletteColors
                val colorsLen = colorsArr.size.coerceAtLeast(1)

                for (i in 0 until MAX_INK_DROPS) {
                    if (inkCount >= maxInkDropsToRender) break
                    val spawnTime = inkDropRing.spawnMs[i]
                    if (spawnTime <= 0L) continue
                    val elapsed = (nowMs - spawnTime).toFloat()
                    if (elapsed < 0f || elapsed >= INK_DROP_DURATION_MS) continue

                    val linearP = (elapsed / INK_DROP_DURATION_MS).coerceIn(0f, 1f)
                    val inv = 1f - linearP
                    val progress = 1f - (inv * inv)
                    val fadeAlpha = (1f - progress).coerceIn(0f, 1f)
                    if (fadeAlpha > 0.02f) {
                        val dropRadius = maxOf(1f, (0.10f + progress * 0.90f) * minSide * 0.45f)
                        val c = colorsArr[inkDropRing.colorIdx[i] % colorsLen]
                        val slot = inkCount * 4
                        inkGeomBuf[slot] = inkDropRing.centerX[i]
                        inkGeomBuf[slot + 1] = inkDropRing.centerY[i]
                        inkGeomBuf[slot + 2] = 1f / dropRadius
                        inkGeomBuf[slot + 3] = fadeAlpha * baseInkAlpha
                        inkColBuf[slot] = c.red
                        inkColBuf[slot + 1] = c.green
                        inkColBuf[slot + 2] = c.blue
                        inkColBuf[slot + 3] = 1f
                        inkCount++
                    }
                }

                val curTouchPos = activeTouchPos
                if (curTouchPos != Offset.Unspecified && inkCount < MAX_SHADER_INK_SLOTS) {
                    val touchElapsed = (nowMs - activeTouchDownMs).toFloat().coerceAtLeast(0f)
                    val touchFade = (0.30f + 0.70f * (touchElapsed / 150f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
                    if (touchFade > 0.02f) {
                        val activeRadius = maxOf(1f, minSide * 0.35f * pulseScale)
                        val c = colorsArr[activeTouchColorIdx % colorsLen]
                        val slot = inkCount * 4
                        inkGeomBuf[slot] = curTouchPos.x
                        inkGeomBuf[slot + 1] = curTouchPos.y
                        inkGeomBuf[slot + 2] = 1f / activeRadius
                        inkGeomBuf[slot + 3] = touchFade * baseInkAlpha
                        inkColBuf[slot] = c.red
                        inkColBuf[slot + 1] = c.green
                        inkColBuf[slot + 2] = c.blue
                        inkColBuf[slot + 3] = 1f
                        inkCount++
                    }
                }

                vulkanShaderHolder.draw(
                    canvas = drawContext.canvas.nativeCanvas,
                    width = width,
                    height = height,
                    baseColor = baseCanvasColor,
                    primaryColor = ambientPrimary,
                    secondaryColor = ambientSecondary,
                    tertiaryColor = ambientTertiary,
                    c1x = center1X, c1y = center1Y, r1 = radius1, a1 = blob1Alpha,
                    c2x = center2X, c2y = center2Y, r2 = radius2, a2 = blob2Alpha,
                    c3x = center3X, c3y = center3Y, r3 = radius3, a3 = blob3Alpha,
                    isDarkTheme = isDarkTheme,
                    veilAlpha = frostedVeilAlpha,
                    vignetteRadius = maxOf(1f, screenDiagonal * 0.65f),
                    inkCount = inkCount,
                    inkGeomBuf = inkGeomBuf,
                    inkColBuf = inkColBuf
                )

                if (glassBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val isScrolling = scrollTracker?.isAnyScrolling() == true
                    val gravityMoved = lastGravitySnap[0].isNaN() ||
                        abs(smoothGravityX - lastGravitySnap[0]) > 0.008f ||
                        abs(smoothGravityY - lastGravitySnap[1]) > 0.008f
                    val hasDynamicMotion = activeTouchPos != Offset.Unspecified || inkCount > 0 || gravityMoved
                    if (glassBackdrop.shouldUpdateAmbient(nowMs, isScrolling, hasDynamicMotion)) {
                        lastGravitySnap[0] = smoothGravityX
                        lastGravitySnap[1] = smoothGravityY
                        val vignetteR = maxOf(1f, screenDiagonal * 0.65f)
                        glassBackdrop.recordAmbient(
                            widthPx = width,
                            heightPx = height,
                            density = this,
                            layoutDirection = layoutDirection,
                            nowMs = nowMs
                        ) { _, _, scaleFactor ->
                            scale(scale = scaleFactor, pivot = Offset.Zero) {
                                vulkanShaderHolder.draw(
                                    canvas = drawContext.canvas.nativeCanvas,
                                    width = width,
                                    height = height,
                                    baseColor = baseCanvasColor,
                                    primaryColor = ambientPrimary,
                                    secondaryColor = ambientSecondary,
                                    tertiaryColor = ambientTertiary,
                                    c1x = center1X, c1y = center1Y, r1 = radius1, a1 = blob1Alpha,
                                    c2x = center2X, c2y = center2Y, r2 = radius2, a2 = blob2Alpha,
                                    c3x = center3X, c3y = center3Y, r3 = radius3, a3 = blob3Alpha,
                                    isDarkTheme = isDarkTheme,
                                    veilAlpha = frostedVeilAlpha,
                                    vignetteRadius = vignetteR,
                                    inkCount = inkCount,
                                    inkGeomBuf = inkGeomBuf,
                                    inkColBuf = inkColBuf
                                )
                            }
                        }
                    }
                }
            } else {
                // =========================================================================
                // API 24~32 레거시 Canvas 폴백 경로
                // =========================================================================
                val drawLegacyAmbient: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
                    drawRect(color = baseCanvasColor)

                    val b1 = blob1Brush
                    if (b1 != null) {
                        val scale1 = radius1 / UNIT_BRUSH_RADIUS
                        drawContext.transform.apply {
                            translate(center1X, center1Y)
                            scale(scale1, scale1, Offset.Zero)
                        }
                        drawCircle(brush = b1, radius = UNIT_BRUSH_RADIUS, center = Offset.Zero)
                        drawContext.transform.apply {
                            scale(1f / scale1, 1f / scale1, Offset.Zero)
                            translate(-center1X, -center1Y)
                        }
                    }

                    val b2 = blob2Brush
                    if (b2 != null) {
                        val scale2 = radius2 / UNIT_BRUSH_RADIUS
                        drawContext.transform.apply {
                            translate(center2X, center2Y)
                            scale(scale2, scale2, Offset.Zero)
                        }
                        drawCircle(brush = b2, radius = UNIT_BRUSH_RADIUS, center = Offset.Zero)
                        drawContext.transform.apply {
                            scale(1f / scale2, 1f / scale2, Offset.Zero)
                            translate(-center2X, -center2Y)
                        }
                    }

                    val b3 = blob3Brush
                    if (b3 != null) {
                        val scale3 = radius3 / UNIT_BRUSH_RADIUS
                        drawContext.transform.apply {
                            translate(center3X, center3Y)
                            scale(scale3, scale3, Offset.Zero)
                        }
                        drawCircle(brush = b3, radius = UNIT_BRUSH_RADIUS, center = Offset.Zero)
                        drawContext.transform.apply {
                            scale(1f / scale3, 1f / scale3, Offset.Zero)
                            translate(-center3X, -center3Y)
                        }
                    }

                    for (i in 0 until MAX_INK_DROPS) {
                        val spawnTime = inkDropRing.spawnMs[i]
                        if (spawnTime <= 0L) continue
                        val elapsed = (nowMs - spawnTime).toFloat()
                        if (elapsed < 0f || elapsed >= INK_DROP_DURATION_MS) continue
                        val dropBrush = inkDropRing.brushes[i] ?: continue

                        val linearP = (elapsed / INK_DROP_DURATION_MS).coerceIn(0f, 1f)
                        val inv = 1f - linearP
                        val progress = 1f - (inv * inv)
                        val fadeAlpha = (1f - progress).coerceIn(0f, 1f)
                        if (fadeAlpha > 0.02f) {
                            val dx = inkDropRing.centerX[i]
                            val dy = inkDropRing.centerY[i]
                            val dropRadius = maxOf(1f, (0.10f + progress * 0.90f) * minSide * 0.45f)
                            val dropScale = dropRadius / UNIT_BRUSH_RADIUS
                            drawContext.transform.apply {
                                translate(dx, dy)
                                scale(dropScale, dropScale, Offset.Zero)
                            }
                            drawCircle(
                                brush = dropBrush,
                                radius = UNIT_BRUSH_RADIUS,
                                center = Offset.Zero,
                                alpha = fadeAlpha
                            )
                            drawContext.transform.apply {
                                scale(1f / dropScale, 1f / dropScale, Offset.Zero)
                                translate(-dx, -dy)
                            }
                        }
                    }

                    val curTouchPos = activeTouchPos
                    val activeBrush = cachedTouchBrushes?.getOrNull(activeTouchColorIdx % (cachedTouchBrushes.size.coerceAtLeast(1)))
                    if (curTouchPos != Offset.Unspecified && activeBrush != null) {
                        val touchElapsed = (nowMs - activeTouchDownMs).toFloat().coerceAtLeast(0f)
                        val touchFade = (0.30f + 0.70f * (touchElapsed / 150f).coerceIn(0f, 1f)).coerceIn(0f, 1f)
                        if (touchFade > 0.02f) {
                            val activeRadius = maxOf(1f, minSide * 0.35f * pulseScale)
                            val activeScale = activeRadius / UNIT_BRUSH_RADIUS
                            drawContext.transform.apply {
                                translate(curTouchPos.x, curTouchPos.y)
                                scale(activeScale, activeScale, Offset.Zero)
                            }
                            drawCircle(
                                brush = activeBrush,
                                radius = UNIT_BRUSH_RADIUS,
                                center = Offset.Zero,
                                alpha = touchFade
                            )
                            drawContext.transform.apply {
                                scale(1f / activeScale, 1f / activeScale, Offset.Zero)
                                translate(-curTouchPos.x, -curTouchPos.y)
                            }
                        }
                    }

                    drawRect(color = frostedVeilColor)

                    val vig = vignetteBrush
                    if (isDarkTheme && vig != null) {
                        val vignetteScale = maxOf(1f, screenDiagonal * 0.65f) / UNIT_BRUSH_RADIUS
                        val vx = width * 0.5f
                        val vy = height * 0.5f
                        drawContext.transform.apply {
                            translate(vx, vy)
                            scale(vignetteScale, vignetteScale, Offset.Zero)
                        }
                        drawCircle(brush = vig, radius = UNIT_BRUSH_RADIUS, center = Offset.Zero)
                        drawContext.transform.apply {
                            scale(1f / vignetteScale, 1f / vignetteScale, Offset.Zero)
                            translate(-vx, -vy)
                        }
                    }
                }
                drawLegacyAmbient()
                if (glassBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val isScrolling = scrollTracker?.isAnyScrolling() == true
                    val gravityMoved = lastGravitySnap[0].isNaN() ||
                        abs(smoothGravityX - lastGravitySnap[0]) > 0.008f ||
                        abs(smoothGravityY - lastGravitySnap[1]) > 0.008f
                    val hasDynamicMotion = activeTouchPos != Offset.Unspecified || gravityMoved
                    if (glassBackdrop.shouldUpdateAmbient(nowMs, isScrolling, hasDynamicMotion)) {
                        lastGravitySnap[0] = smoothGravityX
                        lastGravitySnap[1] = smoothGravityY
                        glassBackdrop.recordAmbient(
                            widthPx = width,
                            heightPx = height,
                            density = this,
                            layoutDirection = layoutDirection,
                            nowMs = nowMs
                        ) { _, _, scaleFactor ->
                            scale(scale = scaleFactor, pivot = Offset.Zero) {
                                drawLegacyAmbient()
                            }
                        }
                    }
                }
            }
        }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AmbientVulkanAgslHolder(
    private val shader: RuntimeShader
) {
    private val paint = Paint(Paint.DITHER_FLAG).apply {
        this.shader = this@AmbientVulkanAgslHolder.shader
        // 완전 불투명 단일 패스 -> Vulkan 타일 메모리 프레임버퍼 블렌드 읽기 생략
        this.isAntiAlias = false
    }

    fun draw(
        canvas: android.graphics.Canvas,
        width: Float,
        height: Float,
        baseColor: Color,
        primaryColor: Color,
        secondaryColor: Color,
        tertiaryColor: Color,
        c1x: Float, c1y: Float, r1: Float, a1: Float,
        c2x: Float, c2y: Float, r2: Float, a2: Float,
        c3x: Float, c3y: Float, r3: Float, a3: Float,
        isDarkTheme: Boolean,
        veilAlpha: Float,
        vignetteRadius: Float,
        inkCount: Int,
        inkGeomBuf: FloatArray,
        inkColBuf: FloatArray
    ) {
        shader.setFloatUniform("uRes", width, height)
        shader.setFloatUniform("uBase", baseColor.red, baseColor.green, baseColor.blue, veilAlpha)
        shader.setFloatUniform("uCol1", primaryColor.red, primaryColor.green, primaryColor.blue, a1)
        shader.setFloatUniform("uCol2", secondaryColor.red, secondaryColor.green, secondaryColor.blue, a2)
        shader.setFloatUniform("uCol3", tertiaryColor.red, tertiaryColor.green, tertiaryColor.blue, a3)
        shader.setFloatUniform("uBlob1", c1x, c1y, 1f / r1, if (isDarkTheme) 1f else 0f)
        shader.setFloatUniform("uBlob2", c2x, c2y, 1f / r2, 1f / vignetteRadius)
        shader.setFloatUniform("uBlob3", c3x, c3y, 1f / r3, 0f)
        shader.setIntUniform("uInkCount", inkCount)
        shader.setFloatUniform("uInkGeom", inkGeomBuf)
        shader.setFloatUniform("uInkCol", inkColBuf)
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    companion object {
        @Volatile
        private var shared: AmbientVulkanAgslHolder? = null

        @Volatile
        private var failed: Boolean = false

        private val asyncStarted = java.util.concurrent.atomic.AtomicBoolean(false)

        fun peekShared(): AmbientVulkanAgslHolder? = shared

        fun obtainShared(): AmbientVulkanAgslHolder? {
            shared?.let { return it }
            if (failed) return null
            synchronized(this) {
                shared?.let { return it }
                if (failed) return null
                return runCatching {
                    AmbientVulkanAgslHolder(RuntimeShader(AMBIENT_VULKAN_SHADER_SOURCE))
                }.onSuccess {
                    shared = it
                }.onFailure {
                    failed = true
                }.getOrNull()
            }
        }

        fun prewarmAsync(onReady: (() -> Unit)? = null) {
            if (shared != null || failed) {
                onReady?.invoke()
                return
            }
            if (!asyncStarted.compareAndSet(false, true)) return
            val worker = Thread({
                runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
                obtainShared()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    ambientShaderReadySignal.intValue++
                    onReady?.invoke()
                }
            }, "AmbientShaderWarmup").apply {
                priority = Thread.MIN_PRIORITY + 1
                isDaemon = true
            }
            worker.start()
        }

        fun createOrNull(): AmbientVulkanAgslHolder? = obtainShared()
    }
}

internal val ambientShaderReadySignal = mutableIntStateOf(0)

fun prewarmAmbientVulkanShaderAsync(onReady: (() -> Unit)? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AmbientVulkanAgslHolder.prewarmAsync(onReady)
    } else {
        onReady?.invoke()
    }
}

/**
 * Skia-Vulkan SPIR-V 단일 패스 앰비언트 배경 셰이더:
 * - 기존 최대 18겹 알파 블렌드 풀스크린 오버드로우를 1.0x 불투명 단일 패스로 통합
 * - 3개 유기적 블롭 + 최대 9개 터치 잉크 확산 + 프로스트 베일 + 다크 비네팅 + 안티밴딩 디더링 일괄 연산
 */
internal const val AMBIENT_VULKAN_SHADER_SOURCE = """
uniform float2 uRes;
uniform float4 uBase;   // rgb = base background, a = frosted veil alpha
uniform float4 uCol1;   // rgb = ambientPrimary, a = blob1Alpha
uniform float4 uCol2;   // rgb = ambientSecondary, a = blob2Alpha
uniform float4 uCol3;   // rgb = ambientTertiary, a = blob3Alpha
uniform float4 uBlob1;  // xy = center1, z = invR1, w = isDark (1.0 dark / 0.0 light)
uniform float4 uBlob2;  // xy = center2, z = invR2, w = invVignetteR
uniform float4 uBlob3;  // xy = center3, z = invR3, w = unused
uniform int uInkCount;
uniform float4 uInkGeom[9]; // xy = center, z = invRadius, w = effectiveAlpha
uniform float4 uInkCol[9];  // rgb = tint

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

half4 main(float2 fragCoord) {
    float3 rgb = uBase.rgb;
    float isDark = uBlob1.w;

    // 1. Blob 1 (ambientPrimary -> ambientSecondary)
    float d1 = length(fragCoord - uBlob1.xy) * uBlob1.z;
    if (d1 < 1.0) {
        float s1 = mix(0.45, 0.40, isDark);
        float s2 = mix(0.80, 0.75, isDark);
        float aMid = mix(0.45, 0.50, isDark);
        float aOut = mix(0.12, 0.15, isDark);
        float a;
        float3 col;
        if (d1 < s1) {
            float t = d1 / s1;
            a = mix(1.0, aMid, t);
            col = uCol1.rgb;
        } else if (d1 < s2) {
            float t = (d1 - s1) / (s2 - s1);
            a = mix(aMid, aOut, t);
            col = mix(uCol1.rgb, uCol2.rgb, t);
        } else {
            float t = (d1 - s2) / (1.0 - s2);
            a = mix(aOut, 0.0, t);
            col = uCol2.rgb;
        }
        rgb = mix(rgb, col, clamp(a * uCol1.a, 0.0, 1.0));
    }

    // 2. Blob 2 (ambientTertiary -> ambientSecondary)
    float d2 = length(fragCoord - uBlob2.xy) * uBlob2.z;
    if (d2 < 1.0) {
        float aMid = mix(0.35, 0.40, isDark);
        float a;
        float3 col;
        if (d2 < 0.5) {
            float t = d2 * 2.0;
            a = mix(1.0, aMid, t);
            col = mix(uCol3.rgb, uCol2.rgb, t);
        } else {
            float t = (d2 - 0.5) * 2.0;
            a = mix(aMid, 0.0, t);
            col = uCol2.rgb;
        }
        rgb = mix(rgb, col, clamp(a * uCol2.a, 0.0, 1.0));
    }

    // 3. Blob 3 (ambientSecondary -> ambientPrimary)
    float d3 = length(fragCoord - uBlob3.xy) * uBlob3.z;
    if (d3 < 1.0) {
        float aMid = mix(0.25, 0.30, isDark);
        float a;
        float3 col;
        if (d3 < 0.6) {
            float t = d3 / 0.6;
            a = mix(1.0, aMid, t);
            col = mix(uCol2.rgb, uCol1.rgb, t);
        } else {
            float t = (d3 - 0.6) / 0.4;
            a = mix(aMid, 0.0, t);
            col = uCol1.rgb;
        }
        rgb = mix(rgb, col, clamp(a * uCol3.a, 0.0, 1.0));
    }

    // 4. Touch Ink Diffusion Ripples & Active Touch Point Glow
    for (int i = 0; i < 9; i++) {
        if (i >= uInkCount) break;
        float4 g = uInkGeom[i];
        float d = length(fragCoord - g.xy) * g.z;
        if (d < 1.0) {
            float k;
            if (d < 0.35) {
                k = mix(1.0, 0.50, d / 0.35);
            } else if (d < 0.70) {
                k = mix(0.50, 0.18, (d - 0.35) / 0.35);
            } else {
                k = mix(0.18, 0.0, (d - 0.70) / 0.30);
            }
            rgb = mix(rgb, uInkCol[i].rgb, clamp(k * g.w, 0.0, 1.0));
        }
    }

    // 5. Soft Frosted Veil Overlay
    rgb = mix(rgb, uBase.rgb, uBase.a);

    // 6. Dark Theme Vignette
    if (isDark > 0.5) {
        float dv = length(fragCoord - uRes * 0.5) * uBlob2.w;
        if (dv > 0.4) {
            float va = dv < 0.75
                ? mix(0.0, 0.30, (dv - 0.4) / 0.35)
                : mix(0.30, 0.65, clamp((dv - 0.75) / 0.25, 0.0, 1.0));
            rgb *= (1.0 - va);
        }
    }

    // 7. OLED 안티밴딩 삼각 디더링
    rgb += (hash12(fragCoord) - 0.5) / 255.0;
    return half4(clamp(rgb, 0.0, 1.0), 1.0);
}
"""
