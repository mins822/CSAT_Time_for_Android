package com.example.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ClothLiftMeasurement
import com.example.ui.components.ClothLiftMultiScene
import com.example.ui.components.ClothLiftPhysicsMath
import com.example.ui.components.ClothLiftPhysicsStore
import com.example.ui.components.ClothPhysicsConstants
import com.example.ui.components.ClothPlateBody
import com.example.ui.components.ClothQualityPreset
import com.example.ui.components.ClothShapeKind
import com.example.utils.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private data class PlateLiftAnim(
    val bodyId: Int,
    val fromH: Float,
    val targetH: Float,
    val startMs: Long,
    val durationMs: Float,
)

private fun defaultDiagnosticBodies(): List<ClothPlateBody> = listOf(
    ClothPlateBody(
        id = 1,
        kind = ClothShapeKind.RRECT,
        cx = -0.78f,
        cy = 0.0f,
        scale = 0.72f,
        liftH = 1.0f,
        targetH = 1.0f,
        label = ClothShapeKind.RRECT.labelKo
    ),
    ClothPlateBody(
        id = 2,
        kind = ClothShapeKind.CIRCLE,
        cx = 0.72f,
        cy = 0.0f,
        scale = 0.85f,
        liftH = 1.0f,
        targetH = 1.0f,
        label = ClothShapeKind.CIRCLE.labelKo
    )
)

/**
 * 개발자 옵션 내 ClothLift 물리 · 품질 · 융기 폭 진단 UI (HTML 1:1 진단 패널).
 *
 * - 품질 프리셋(높음/보통/낮음) 전환 -> 앱 전역 ClothLiftSurface 및 CsatClockStage 즉시 반영
 * - 5대 물리 파라미터(h, T, ρ, g, D) 슬라이더 및 초기화
 * - 다중 도형 공유 씬(`ClothLiftMultiScene`)에서 드래그로 `smx` + `sag` 연결부 실시간 확인
 * - `ClothLiftMeasurement.formatMeasureReport` 실시간 융기 폭·오차율 리포트
 */
@Composable
fun DeveloperClothLiftDiagnosticCard(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    remember(context) {
        ClothLiftPhysicsStore.init(context)
        true
    }

    val constants = ClothLiftPhysicsStore.constants
    val quality = ClothLiftPhysicsStore.quality
    val derived = remember(constants) { ClothLiftPhysicsMath.clothP(constants) }
    val perf = ClothLiftPhysicsStore.perfSnapshot

    var bodies by remember { mutableStateOf(defaultDiagnosticBodies()) }
    var nextBodyId by remember { mutableIntStateOf(3) }
    var selectedBodyId by remember { mutableStateOf<Int?>(1) }
    var activeAnims by remember { mutableStateOf<Map<Int, PlateLiftAnim>>(emptyMap()) }
    var sceneFps by remember { mutableFloatStateOf(60f) }
    var sceneFrameMs by remember { mutableFloatStateOf(0f) }
    var measureReport by remember { mutableStateOf("융기 폭 측정 계산 중...") }

    // 5차 스무스스텝(smoother) 기반 다중 도형 들기/내리기 애니메이션 루프 (HTML 1600ms/1200ms 1:1)
    LaunchedEffect(activeAnims.isNotEmpty()) {
        if (activeAnims.isEmpty()) return@LaunchedEffect
        while (activeAnims.isNotEmpty()) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                val nextMap = LinkedHashMap<Int, PlateLiftAnim>()
                val updatedBodies = bodies.map { body ->
                    val anim = activeAnims[body.id] ?: return@map body
                    val p = ((nowMs - anim.startMs).toFloat() / max(anim.durationMs, 1f)).coerceIn(0f, 1f)
                    val newH = if (p < 1f) {
                        nextMap[body.id] = anim
                        anim.fromH + (anim.targetH - anim.fromH) * ClothLiftPhysicsMath.smoother(p)
                    } else {
                        anim.targetH
                    }
                    body.copy(liftH = newH, targetH = anim.targetH)
                }
                bodies = updatedBodies
                activeAnims = nextMap
            }
        }
    }

    // 실시간 융기 폭 측정 (`updateMeasure()`) — 백그라운드 스레드 계산으로 120fps 프레임 유지
    LaunchedEffect(bodies, constants, quality) {
        val snapshotBodies = bodies
        val snapshotCl = constants
        val snapshotQ = quality
        val report = withContext(Dispatchers.Default) {
            ClothLiftMeasurement.formatMeasureReport(snapshotBodies, snapshotCl, snapshotQ)
        }
        measureReport = report
    }

    fun triggerToggleLift(bodyId: Int) {
        val targetBody = bodies.firstOrNull { it.id == bodyId } ?: return
        val nextTarget = if (targetBody.targetH > 0.5f) 0f else 1f
        val dur = ClothLiftPhysicsMath.liftDurationMs(targetBody.liftH, nextTarget)
        val nowMs = SystemClock.uptimeMillis()
        bodies = bodies.map { if (it.id == bodyId) it.copy(targetH = nextTarget) else it }
        activeAnims = activeAnims + (bodyId to PlateLiftAnim(
            bodyId = bodyId,
            fromH = targetBody.liftH,
            targetH = nextTarget,
            startMs = nowMs,
            durationMs = dur
        ))
    }

    fun addBodyOfKind(kind: ClothShapeKind) {
        if (bodies.size >= ClothLiftPhysicsMath.KMAX) return
        val id = nextBodyId++
        val idx = bodies.size
        val col = (idx % 3) - 1
        val row = if (idx < 3) -0.45f else 0.45f
        val newBody = ClothPlateBody(
            id = id,
            kind = kind,
            cx = (col * 1.05f).coerceIn(-1.4f, 1.4f),
            cy = row,
            scale = 0.72f,
            liftH = 0f,
            targetH = 1f,
            label = kind.labelKo
        )
        bodies = bodies + newBody
        selectedBodyId = id
        val nowMs = SystemClock.uptimeMillis()
        activeAnims = activeAnims + (id to PlateLiftAnim(
            bodyId = id,
            fromH = 0f,
            targetH = 1f,
            startMs = nowMs,
            durationMs = ClothLiftPhysicsMath.LIFT_RISE_MS
        ))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dev_cloth_lift_diagnostic_section")
    ) {
        // 헤더
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = tr("ClothLift 물리 진단", "ClothLift Physics Diagnostics"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = tr("ClothLift 물리 · 품질 · 융기 폭 진단", "ClothLift Physics & Quality Diagnostics"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "앱 전역 셰이더 물성(h, T, ρ, g, D), 품질 프리셋, 다중 연결부(sag) 및 융기 폭 측정",
                            "Global shader physics (h, T, ρ, g, D), quality preset, multi-plate sag & ridge width"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 1. 품질 프리셋 선택 (높음 / 보통 / 낮음)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClothQualityPreset.entries.forEach { preset ->
                val selected = preset == quality
                FilterChip(
                    selected = selected,
                    onClick = { ClothLiftPhysicsStore.updateQuality(preset) },
                    label = {
                        Text(
                            text = "${preset.labelKo} (${preset.shadowSteps}s)",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("cloth_quality_${preset.key}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. 실시간 성능 상태 바 (HTML `updatePerf()` 대응)
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "품질 %s (h0=%.2f, rs=%.1f, %d스텝) · 도형 %d/%d · GPU캐시 %d레이어 · %.0ffps (%.1fms)",
                    quality.labelKo,
                    quality.h0,
                    quality.rs,
                    quality.shadowSteps,
                    bodies.size,
                    ClothLiftPhysicsMath.KMAX,
                    perf.bakedLayerCount,
                    sceneFps,
                    sceneFrameMs
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("cloth_perf_status_text")
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. 인터랙티브 다중 도형 공유 천 씬 (드래그 시 smx + sag 연결부 실시간 확인)
        ClothLiftMultiScene(
            bodies = bodies,
            selectedBodyId = selectedBodyId,
            onSelectBody = { selectedBodyId = it },
            onMoveBody = { id, newCx, newCy ->
                bodies = bodies.map { if (it.id == id) it.copy(cx = newCx, cy = newCy) else it }
            },
            onToggleLiftBody = { triggerToggleLift(it) },
            physics = constants,
            quality = quality,
            onFrameMetrics = { fps, frameMs ->
                sceneFps = fps
                sceneFrameMs = frameMs
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 11종 HTML 도형 추가 칩 행
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClothShapeKind.entries.forEach { kind ->
                OutlinedButton(
                    onClick = { addBodyOfKind(kind) },
                    enabled = bodies.size < ClothLiftPhysicsMath.KMAX,
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("cloth_add_shape_${kind.key}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(kind.labelKo, fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 선택 도형 조작 버튼 (들기/내리기, 삭제, 씬 초기화)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { selectedBodyId?.let { triggerToggleLift(it) } },
                enabled = selectedBodyId != null && bodies.any { it.id == selectedBodyId },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("cloth_toggle_lift_button")
            ) {
                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(tr("들기/내리기", "Lift/Drop"), fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = {
                    val sid = selectedBodyId ?: return@OutlinedButton
                    bodies = bodies.filterNot { it.id == sid }
                    activeAnims = activeAnims - sid
                    selectedBodyId = bodies.lastOrNull()?.id
                },
                enabled = selectedBodyId != null && bodies.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cloth_delete_body_button")
            ) {
                Icon(Icons.Default.Delete, contentDescription = tr("도형 삭제", "Delete shape"), modifier = Modifier.size(16.dp))
            }

            OutlinedButton(
                onClick = {
                    bodies = defaultDiagnosticBodies()
                    activeAnims = emptyMap()
                    selectedBodyId = 1
                },
                shape = CircleShape,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cloth_reset_scene_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = tr("씬 초기화", "Reset scene"), modifier = Modifier.size(16.dp))
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. HTML 천 물성 5개 슬라이더 (h, T, ρ, g, D) + 기본값 복원
        ClothPhysicsSliderRow(
            label = tr("물체 높이 h", "Plate height h"),
            valueText = String.format(Locale.US, "%.2f m", constants.heightMax),
            value = constants.heightMax,
            range = ClothPhysicsConstants.H_MIN..ClothPhysicsConstants.H_MAX,
            step = ClothPhysicsConstants.H_STEP,
            testTag = "cloth_slider_h",
            onValueChange = { v ->
                ClothLiftPhysicsStore.updateConstants(constants.copy(heightMax = v))
            }
        )
        ClothPhysicsSliderRow(
            label = tr("천 장력 T", "Cloth tension T"),
            valueText = String.format(Locale.US, "%.2f N/m", constants.tensionT),
            value = constants.tensionT,
            range = ClothPhysicsConstants.T_MIN..ClothPhysicsConstants.T_MAX,
            step = ClothPhysicsConstants.T_STEP,
            testTag = "cloth_slider_t",
            onValueChange = { v ->
                ClothLiftPhysicsStore.updateConstants(constants.copy(tensionT = v))
            }
        )
        ClothPhysicsSliderRow(
            label = tr("천 면밀도 ρ", "Area density ρ"),
            valueText = String.format(Locale.US, "%.2f kg/m²", constants.densityRho),
            value = constants.densityRho,
            range = ClothPhysicsConstants.RHO_MIN..ClothPhysicsConstants.RHO_MAX,
            step = ClothPhysicsConstants.RHO_STEP,
            testTag = "cloth_slider_rho",
            onValueChange = { v ->
                ClothLiftPhysicsStore.updateConstants(constants.copy(densityRho = v))
            }
        )
        ClothPhysicsSliderRow(
            label = tr("중력가속도 g", "Gravity g"),
            valueText = String.format(Locale.US, "%.1f m/s²", constants.gravityG),
            value = constants.gravityG,
            range = ClothPhysicsConstants.G_MIN..ClothPhysicsConstants.G_MAX,
            step = ClothPhysicsConstants.G_STEP,
            testTag = "cloth_slider_g",
            onValueChange = { v ->
                ClothLiftPhysicsStore.updateConstants(constants.copy(gravityG = v))
            }
        )
        val dScaled = (constants.bendingD * 1e4f).coerceIn(1f, 30f)
        ClothPhysicsSliderRow(
            label = tr("굽힘강성 D", "Bending stiffness D"),
            valueText = String.format(Locale.US, "%.0f×10⁻⁴ N·m", dScaled),
            value = dScaled,
            range = 1f..30f,
            step = 1f,
            testTag = "cloth_slider_d",
            onValueChange = { v ->
                ClothLiftPhysicsStore.updateConstants(constants.copy(bendingD = v.roundToInt() * 1e-4f))
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format(
                    Locale.US,
                    "l_g = %.3fm · l_b = %.3fm · c = %.2f/m",
                    derived.lgTarget,
                    derived.lb,
                    derived.c
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.primary
            )
            TextButton(
                onClick = { ClothLiftPhysicsStore.resetDefaults() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cloth_reset_physics_button")
            ) {
                Text(tr("물성 기본값 복원", "Reset Physics"))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 5. 실시간 융기 폭 측정 리포트 (HTML `updateMeasure()` 1:1)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .padding(12.dp)
                .testTag("cloth_measure_report_box")
        ) {
            Text(
                text = tr("실시간 융기 폭 측정 (외곽 · 연결부 · 이론 대비 오차)", "Live Ridge Width Measurement"),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = measureReport,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 18.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
    }
}

@Composable
private fun ClothPhysicsSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    testTag: String,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { raw ->
                val snapped = if (step > 0f) {
                    (raw / step).roundToInt() * step
                } else {
                    raw
                }.coerceIn(range.start, range.endInclusive)
                if (abs(snapped - value) >= step * 0.25f) {
                    onValueChange(snapped)
                }
            },
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}
