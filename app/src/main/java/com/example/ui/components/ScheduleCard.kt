package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.ui.theme.ClothTier
import com.example.ui.theme.GlassTokens
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.alarm.PlaybackLogger
import com.example.data.model.SoundSchedule
import com.example.ui.utils.ViscoelasticCardBody
import com.example.ui.utils.ViscoelasticCardPhysicsManager
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.ViscoelasticRippleIndication
import com.example.ui.utils.rememberViscoelasticFloatAsState
import com.example.ui.utils.viscoelasticCardMesh
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.utils.AppLocale
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

private val SCHEDULE_CARD_SHAPE = RoundedCornerShape(36.dp)
private val SCHEDULE_DATA_BOX_SHAPE = RoundedCornerShape(20.dp)
private val SCHEDULE_BADGE_SHAPE = RoundedCornerShape(14.dp)
private val SCHEDULE_DAY_CHIP_SHAPE = RoundedCornerShape(12.dp)
private val MINI_DAY_CHIP_SHAPE = CircleShape

@Stable
private class ScheduleCardLayoutRef {
    var coords: LayoutCoordinates? = null
    var sizePx: IntSize = IntSize.Zero
    var suppressNextClick: Boolean = false
    var registeredId: Long = Long.MIN_VALUE
    var reportedHeightPx: Int = -1
}

@Stable
private class ScheduleCardLatest(initialSchedule: SoundSchedule) {
    var schedule: SoundSchedule = initialSchedule
    var isSelectionMode: Boolean = false
    var enableHaptic: Boolean = true
    var onClickCard: ((SoundSchedule) -> Unit)? = null
    var onLongClickCard: ((SoundSchedule) -> Unit)? = null
    var onSelectToggle: ((SoundSchedule) -> Unit)? = null
    var physicsBody: ViscoelasticCardBody? = null
    var physicsManager: ViscoelasticCardPhysicsManager? = null
    var physicsBodyId: Long = Long.MIN_VALUE
    var physicsBodyProvider: (() -> ViscoelasticCardBody)? = null
    var onHoldStage1Start: (() -> Unit)? = null
    var onHoldStage1Release: (() -> Unit)? = null
    var onSweepSelectAtRootPos: ((Offset) -> Unit)? = null
    var onLayoutCoordinates: ((LayoutCoordinates) -> Unit)? = null
    var onUnregisterCoordinates: ((Long, LayoutCoordinates?) -> Unit)? = null
    var onMeasuredCardHeightPx: ((Int) -> Unit)? = null
    var onDragStart2D: ((Offset, Offset, IntSize) -> Unit)? = null
    var onDrag2D: ((Offset, Offset, Offset, IntSize) -> Unit)? = null
    var onDragEnd2D: ((Offset, IntSize) -> Unit)? = null
    var onDragCancel2D: (() -> Unit)? = null
    var onDrag: ((Float, Float) -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null
    var onDragCancel: (() -> Unit)? = null
    var isReorderEnabled: Boolean = true
}
private val DAYS_ROW_1_KO = listOf(2 to "월", 3 to "화", 4 to "수", 5 to "목")
private val DAYS_ROW_2_KO = listOf(6 to "금", 7 to "토", 1 to "일")
private val DAYS_ROW_1_EN = listOf(2 to "M", 3 to "T", 4 to "W", 5 to "T")
private val DAYS_ROW_2_EN = listOf(6 to "F", 7 to "S", 1 to "S")
private val WAVE_BAR_RATIOS = floatArrayOf(0.4f, 0.75f, 1.0f, 0.6f, 0.85f, 0.5f)

object TimeCache {
    @Volatile private var cachedMinuteEpoch: Long = -1L
    @Volatile private var cachedDayOfWeek: Int = 1
    @Volatile private var cachedMinutes: Int = 0

    fun getDayOfWeekAndMinutes(): Pair<Int, Int> {
        val nowMillis = System.currentTimeMillis()
        val currentMinuteEpoch = nowMillis / 60000L
        if (currentMinuteEpoch != cachedMinuteEpoch) {
            val cal = Calendar.getInstance()
            cachedMinuteEpoch = currentMinuteEpoch
            cachedDayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            cachedMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        }
        return cachedDayOfWeek to cachedMinutes
    }
}

private val ADAPTIVE_DAYS_CACHE = ConcurrentHashMap<Pair<Boolean, List<Int>>, List<String>>()

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ScheduleCard(
    schedule: SoundSchedule,
    groupName: String?,
    onToggle: (SoundSchedule) -> Unit,
    onClickCard: (SoundSchedule) -> Unit,
    onLongClickCard: ((SoundSchedule) -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onSelectToggle: ((SoundSchedule) -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    enableHaptic: Boolean = true,
    isDragging: Boolean = false,
    dragOffsetY: Float = 0f,
    onDragStart: ((touchY: Float) -> Unit)? = null,
    onDrag: ((deltaY: Float, touchY: Float) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
    onDragCancel: (() -> Unit)? = null,
    physicsBody: ViscoelasticCardBody? = null,
    physicsManager: ViscoelasticCardPhysicsManager? = null,
    physicsBodyId: Long = schedule.id,
    physicsBodyProvider: (() -> ViscoelasticCardBody)? = null,
    onHoldStage1Start: (() -> Unit)? = null,
    onHoldStage1Release: (() -> Unit)? = null,
    onSweepSelectAtRootPos: ((rootPos: Offset) -> Unit)? = null,
    onLayoutCoordinates: ((LayoutCoordinates) -> Unit)? = null,
    onUnregisterCoordinates: ((Long, LayoutCoordinates?) -> Unit)? = null,
    onMeasuredCardHeightPx: ((Int) -> Unit)? = null,
    onDragStart2D: ((slotRootPos: Offset, touchRootPos: Offset, cardSizePx: IntSize) -> Unit)? = null,
    onDrag2D: ((desiredSlotRootPos: Offset, deltaRoot: Offset, touchRootPos: Offset, cardSizePx: IntSize) -> Unit)? = null,
    onDragEnd2D: ((desiredSlotRootPos: Offset, cardSizePx: IntSize) -> Unit)? = null,
    onDragCancel2D: (() -> Unit)? = null,
    isReorderEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val isKo = isKoreanLocale()
    val formatAmPm = AppLocale.formatAmPm(schedule.hour >= 12, isKo)
    val displayHour12 = when (val h = schedule.hour % 12) {
        0 -> 12
        else -> h
    }
    val displayMinute = if (schedule.minute < 10) "0${schedule.minute}" else "${schedule.minute}"
    val timeText = if (isKo) "$formatAmPm $displayHour12:$displayMinute" else "$displayHour12:$displayMinute $formatAmPm"
    val isRelative = schedule.relativeHour != null
    val cardAlpha = if (schedule.isEnabled) 1.0f else 0.6f

    val isDarkCloth = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val clothLift = when {
        isDragging -> 1.22f
        isSelected -> 1.14f
        schedule.isEnabled -> ClothTier.LIFT_CARD
        else -> 0.45f
    }
    val cardContainerColor = GlassTokens.surface(isDarkCloth, hasBackdropBlur = true)
    val cardFallbackColor = GlassTokens.surface(isDarkCloth, hasBackdropBlur = false)
    val cardElevation = 0.dp

    // rememberUpdatedState 약 20개 슬롯 대신 단일 비스냅샷 홀더를 사용하여 카드 진입 시 컴포지션 할당 비용 최소화
    val latest = remember { ScheduleCardLatest(schedule) }
    latest.schedule = schedule
    latest.isSelectionMode = isSelectionMode
    latest.enableHaptic = enableHaptic
    latest.onClickCard = onClickCard
    latest.onLongClickCard = onLongClickCard
    latest.onSelectToggle = onSelectToggle
    latest.physicsBody = physicsBody
    latest.physicsManager = physicsManager
    latest.physicsBodyId = physicsBodyId
    latest.physicsBodyProvider = physicsBodyProvider
    latest.onHoldStage1Start = onHoldStage1Start
    latest.onHoldStage1Release = onHoldStage1Release
    latest.onSweepSelectAtRootPos = onSweepSelectAtRootPos
    latest.onLayoutCoordinates = onLayoutCoordinates
    latest.onUnregisterCoordinates = onUnregisterCoordinates
    latest.onMeasuredCardHeightPx = onMeasuredCardHeightPx
    latest.onDragStart2D = onDragStart2D
    latest.onDrag2D = onDrag2D
    latest.onDragEnd2D = onDragEnd2D
    latest.onDragCancel2D = onDragCancel2D
    latest.onDrag = onDrag
    latest.onDragEnd = onDragEnd
    latest.onDragCancel = onDragCancel
    latest.isReorderEnabled = isReorderEnabled

    // 스크롤·레이아웃 콜백에서 SnapshotState 무효화(리컴포지션)가 발생하지 않도록 비스냅샷 레퍼런스 홀더 사용
    val layoutRef = remember { ScheduleCardLayoutRef() }
    val lastReportedLayout = remember { FloatArray(4) { Float.NaN } }

    // 카드가 화면 밖으로 이탈(컴포지션 해제)할 때 좌표 레지스트리 및 유휴 물리 바디를 O(1) 즉시 회수
    DisposableEffect(schedule.id) {
        val disposedId = schedule.id
        onDispose {
            latest.onUnregisterCoordinates?.invoke(disposedId, layoutRef.coords)
            if (latest.physicsBody == null) {
                latest.physicsManager?.releaseIfIdle(latest.physicsBodyId)
            }
        }
    }

    // 지연 생성된 물리 바디가 존재할 때만 변형 상태를 조회 (일반 스크롤 중 객체 생성 0건)
    val resolvedBody = physicsBody ?: physicsManager?.let { mgr ->
        mgr.bodyRegistryVersion
        mgr.getBodyOrNull(physicsBodyId)
    }
    val isMeshDeforming = resolvedBody?.isDeforming == true

    // 다중 선택 모드일 때만 점탄성 1D 채널을 구독하되, .value 읽기는 graphicsLayer Draw 페이즈로 지연하여 리컴포지션 0건 보장
    val selectedEmphasisScaleState: State<Float>? = if (isSelectionMode) {
        rememberViscoelasticFloatAsState(
            targetValue = if (isSelected && !isDragging && !isMeshDeforming) 1.01f else 1.0f,
            profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
            visibilityThreshold = 0.0005f,
            label = "scheduleSelectedEmphasis_${schedule.id}"
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .testTag("schedule_card_${schedule.id}")
            .fillMaxWidth()
            .zIndex(
                when {
                    isDragging -> 30f
                    isMeshDeforming -> 10f
                    isSelected -> 2f
                    else -> 0f
                }
            )
            .onGloballyPositioned { coords ->
                val sz = coords.size
                layoutRef.sizePx = sz

                if (sz.height > 0 && layoutRef.reportedHeightPx != sz.height) {
                    layoutRef.reportedHeightPx = sz.height
                    latest.onMeasuredCardHeightPx?.invoke(sz.height)
                }

                // 1) 좌표 레지스트리 등록: coords 인스턴스 또는 카드 id가 바뀐 경우에만 수행 (일반 스크롤 중 0회 실행)
                val id = latest.schedule.id
                if (layoutRef.coords !== coords || layoutRef.registeredId != id) {
                    layoutRef.coords = coords
                    layoutRef.registeredId = id
                    latest.onLayoutCoordinates?.invoke(coords)
                }

                // 2) 물리 엔진 슬롯 위치: 물리 객체가 지연 생성된 이후에만 root 좌표 조회 (일반 스크롤 중 0회)
                val body = latest.physicsBody ?: latest.physicsManager?.getBodyOrNull(latest.physicsBodyId)
                if (body != null) {
                    val wF = sz.width.toFloat()
                    val hF = sz.height.toFloat()
                    val sizeChanged = wF != lastReportedLayout[2] || hF != lastReportedLayout[3]
                    if (sizeChanged || body.isDeforming || body.isDraggingFollowActive) {
                        val rootPos = coords.positionInRoot()
                        lastReportedLayout[2] = wF
                        lastReportedLayout[3] = hF
                        body.updateLayoutSlotRoot(
                            rootX = rootPos.x,
                            rootY = rootPos.y,
                            widthPx = wF,
                            heightPx = hF
                        )
                    }
                }
            }
            .viscoelasticCardMesh(
                physicsBody = physicsBody,
                physicsManager = physicsManager,
                bodyId = physicsBodyId
            )
            .pointerInput(schedule.id) {
                val touchSlopPx = with(density) { 14.dp.toPx() }
                val sweepSlopPx = with(density) { 16.dp.toPx() }
                // 손가락 미세 기울임은 막되, 요소를 집고 끌 때 즉각 딸려나오도록 틸트 가드를 4.5dp로 단축
                val stage2TiltGuardPx = with(density) { 4.5.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initialLocalPos = down.position
                    var latestLocalPos = down.position
                    val initialSlotRoot = layoutRef.coords?.positionInRoot() ?: Offset.Zero
                    val downRootPos = initialSlotRoot + down.position
                    var latestRootPos = downRootPos

                    val wPx = layoutRef.sizePx.width.toFloat().coerceAtLeast(1f)
                    val hPx = layoutRef.sizePx.height.toFloat().coerceAtLeast(1f)
                    val isRightControlZone = down.position.x > wPx - with(density) { 68.dp.toPx() } &&
                        (down.position.y < with(density) { 52.dp.toPx() } || down.position.y > hPx - with(density) { 48.dp.toPx() })
                    // 다중 선택 모드에서 우측 하단 드래그 핸들(≡) 영역 터치 시 초고속으로 옮기기 모드 진입
                    val isDragHandleGrab = latest.isSelectionMode &&
                        down.position.x > wPx - with(density) { 44.dp.toPx() } &&
                        down.position.y > hPx - with(density) { 52.dp.toPx() }

                    var stage1Entered = false
                    var stage2ReorderActive = false
                    var isSweepSelecting = false
                    var stage1OriginRootPos = downRootPos
                    var stage2GrabRootPos = downRootPos
                    var stage2MoveStarted = false
                    var stage2EffectiveOriginRoot = downRootPos

                    fun enterStage2Now() {
                        if (stage2ReorderActive || isSweepSelecting || !latest.isReorderEnabled) return
                        stage2ReorderActive = true
                        stage2GrabRootPos = latestRootPos
                        stage2EffectiveOriginRoot = latestRootPos
                        stage2MoveStarted = false

                        val curSlotRoot = layoutRef.coords?.positionInRoot() ?: initialSlotRoot
                        val activeBody = latest.physicsBody
                            ?: latest.physicsBodyProvider?.invoke()
                            ?: latest.physicsManager?.getOrCreateBody(latest.physicsBodyId, context)
                        activeBody?.updateLayoutSlotRoot(
                            rootX = curSlotRoot.x,
                            rootY = curSlotRoot.y,
                            widthPx = layoutRef.sizePx.width.toFloat(),
                            heightPx = layoutRef.sizePx.height.toFloat()
                        )
                        if (latest.enableHaptic) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        PlaybackLogger.logEventIfEnabled(
                            context,
                            "DRAG_REORDER_STAGE2_ENTER",
                            "알람 카드 2단계 옮기기 모드 진입 및 102% 확대 강조 (ID=${latest.schedule.id}, 슬롯=(${curSlotRoot.x.toInt()}, ${curSlotRoot.y.toInt()}))"
                        )
                        activeBody?.activateReorderHoldEmphasisAndGrab(
                            touchLocalX = latestLocalPos.x,
                            touchLocalY = latestLocalPos.y,
                            initialDesiredRootX = curSlotRoot.x,
                            initialDesiredRootY = curSlotRoot.y,
                            cardWidthPx = layoutRef.sizePx.width.toFloat(),
                            cardHeightPx = layoutRef.sizePx.height.toFloat(),
                            context = context,
                            cardTag = "Schedule(id=${latest.schedule.id})",
                            profile = ViscoelasticProfilePresets.CARD_HOLD_EMPHASIS
                        )
                        latest.onDragStart2D?.invoke(
                            curSlotRoot,
                            latestRootPos,
                            layoutRef.sizePx
                        )
                        latest.onDrag?.invoke(0f, latestRootPos.y)
                    }

                    var stage2Job: Job? = null
                    val holdJob: Job = coroutineScope.launch {
                        if (isDragHandleGrab) {
                            // 드래그 핸들 직접 파지 시 85ms 만에 즉시 2단계 옮기기 모드 진입
                            delay(85L)
                            stage1Entered = true
                            stage1OriginRootPos = latestRootPos
                            latest.onHoldStage1Start?.invoke()
                            enterStage2Now()
                        } else {
                            // 일반 모드: 300ms 후 1단계 진입 / 이미 다중선택 모드일 때: 180ms 후 1단계 진입
                            val stage1Delay = if (latest.isSelectionMode) 180L else 300L
                            delay(stage1Delay)
                            stage1Entered = true
                            stage1OriginRootPos = latestRootPos
                            latest.onHoldStage1Start?.invoke()
                            if (latest.enableHaptic) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            PlaybackLogger.logEventIfEnabled(
                                context,
                                "DRAG_REORDER_STAGE1_ENTER",
                                "알람 카드 1단계 다중선택 진입 (ID=${latest.schedule.id}, 제목='${latest.schedule.title}', 좌표=(${latestRootPos.x.toInt()}, ${latestRootPos.y.toInt()}))"
                            )
                            val onLongClick = latest.onLongClickCard
                            val onSelect = latest.onSelectToggle
                            if (onLongClick != null) {
                                onLongClick(latest.schedule)
                            } else if (onSelect != null) {
                                onSelect(latest.schedule)
                            }

                            // 2단계 대기 시간 대폭 단축 (다중 선택 중 310ms, 일반 화면 420ms) -> 빠르게 집고 끌 때 반응성 극대화
                            if (latest.isReorderEnabled) {
                                stage2Job = launch {
                                    val stage2Delay = if (latest.isSelectionMode) 310L else 420L
                                    delay(stage2Delay)
                                    enterStage2Now()
                                }
                            }
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                holdJob.cancel()
                                stage2Job?.cancel()
                                latest.onHoldStage1Release?.invoke()
                                if (stage2ReorderActive) {
                                    change?.consume()
                                    layoutRef.suppressNextClick = true
                                    val curSlotRoot = layoutRef.coords?.positionInRoot() ?: initialSlotRoot
                                    val desiredSlotRoot = if (stage2MoveStarted) {
                                        initialSlotRoot + (latestRootPos - stage2EffectiveOriginRoot)
                                    } else {
                                        curSlotRoot
                                    }
                                    PlaybackLogger.logEventIfEnabled(
                                        context,
                                        "DRAG_REORDER_STAGE2_RELEASE",
                                        "알람 카드 옮기기 종료 및 100% 복귀 (ID=${latest.schedule.id}, 이동여부=$stage2MoveStarted, 목표슬롯=(${desiredSlotRoot.x.toInt()}, ${desiredSlotRoot.y.toInt()}))"
                                    )
                                    val onDragEnd2DCallback = latest.onDragEnd2D
                                    if (onDragEnd2DCallback != null) {
                                        onDragEnd2DCallback(desiredSlotRoot, layoutRef.sizePx)
                                    } else {
                                        val remainingOffset = desiredSlotRoot - curSlotRoot
                                        val activeBody = latest.physicsBody ?: latest.physicsManager?.getBodyOrNull(latest.physicsBodyId)
                                        activeBody?.releaseGrabToTargetSlot(
                                            remainingOffsetPxX = remainingOffset.x,
                                            remainingOffsetPxY = remainingOffset.y,
                                            cardWidthPx = layoutRef.sizePx.width.toFloat(),
                                            cardHeightPx = layoutRef.sizePx.height.toFloat(),
                                            context = context,
                                            cardTag = "Schedule(id=${latest.schedule.id})",
                                            profile = ViscoelasticProfilePresets.CARD_RELEASE_SETTLE
                                        )
                                    }
                                    latest.onDragEnd?.invoke()
                                } else if (isSweepSelecting || stage1Entered) {
                                    change?.consume()
                                    layoutRef.suppressNextClick = true
                                    if (isSweepSelecting) {
                                        PlaybackLogger.logEventIfEnabled(
                                            context,
                                            "MULTI_SELECT_SWEEP_END",
                                            "연속 드래그 다중 선택 종료 (시작 카드 ID=${latest.schedule.id})"
                                        )
                                    }
                                } else if (isRightControlZone) {
                                    // 빠른 탭이 우측 컨트롤 영역에서 발생한 경우 하위 Switch/Checkbox가 처리하도록 통과
                                }
                                break
                            } else {
                                latestLocalPos = change.position
                                val currentSlotRoot = layoutRef.coords?.positionInRoot() ?: initialSlotRoot
                                val newRootPos = currentSlotRoot + change.position
                                val deltaRoot = newRootPos - latestRootPos
                                latestRootPos = newRootPos

                                if (!stage1Entered) {
                                    val distFromDown = (change.position - initialLocalPos).getDistance()
                                    if (isDragHandleGrab && distFromDown >= stage2TiltGuardPx) {
                                        // 드래그 핸들을 잡고 빠르게 당기면 딜레이 대기 없이 그 즉시 2단계 끌기 진입!
                                        holdJob.cancel()
                                        stage2Job?.cancel()
                                        stage1Entered = true
                                        latest.onHoldStage1Start?.invoke()
                                        enterStage2Now()
                                        change.consume()
                                    } else if (distFromDown > touchSlopPx) {
                                        holdJob.cancel()
                                        stage2Job?.cancel()
                                        break
                                    }
                                } else if (!stage2ReorderActive) {
                                    change.consume()
                                    if (!isSweepSelecting) {
                                        val distFromStage1 = (latestRootPos - stage1OriginRootPos).getDistance()
                                        if (distFromStage1 > sweepSlopPx) {
                                            stage2Job?.cancel()
                                            isSweepSelecting = true
                                            PlaybackLogger.logEventIfEnabled(
                                                context,
                                                "MULTI_SELECT_SWEEP_START",
                                                "1단계 진입 후 손가락 이동 감지 -> 연속 다중 선택 모드 전환 (시작 ID=${latest.schedule.id}, 이동거리=${distFromStage1.toInt()}px)"
                                            )
                                            latest.onSweepSelectAtRootPos?.invoke(latestRootPos)
                                        }
                                    } else {
                                        latest.onSweepSelectAtRootPos?.invoke(latestRootPos)
                                    }
                                } else {
                                    // 2단계(102% 확대 강조 및 드래그 재정렬 활성) 중:
                                    // 4.5dp 틸트 가드를 넘는 즉시 지연 없이 부드럽게 카드가 손가락에 딸려나옴
                                    change.consume()
                                    if (!stage2MoveStarted) {
                                        val vecFromGrab = latestRootPos - stage2GrabRootPos
                                        val distFromStage2 = vecFromGrab.getDistance()
                                        if (distFromStage2 >= stage2TiltGuardPx) {
                                            stage2MoveStarted = true
                                            stage2EffectiveOriginRoot = stage2GrabRootPos + vecFromGrab * (stage2TiltGuardPx / distFromStage2)
                                            PlaybackLogger.logEventIfEnabled(
                                                context,
                                                "DRAG_REORDER_MOVEMENT_START",
                                                "2단계 틸트 가드 돌파 -> 즉각 카드 끌기 및 고강성 점탄성 변형 시작 (ID=${latest.schedule.id}, 변위=${distFromStage2.toInt()}px)"
                                            )
                                        }
                                    }

                                    if (stage2MoveStarted) {
                                        val desiredSlotRoot = initialSlotRoot + (latestRootPos - stage2EffectiveOriginRoot)
                                        val activeBody = latest.physicsBody ?: latest.physicsManager?.getOrCreateBody(latest.physicsBodyId, context)
                                        activeBody?.updateDragDisplacement(
                                            newDesiredRootX = desiredSlotRoot.x,
                                            newDesiredRootY = desiredSlotRoot.y,
                                            deltaX = deltaRoot.x,
                                            deltaY = deltaRoot.y,
                                            cardWidthPx = layoutRef.sizePx.width.toFloat(),
                                            cardHeightPx = layoutRef.sizePx.height.toFloat(),
                                            profile = ViscoelasticProfilePresets.CARD_FAST_DRAG_PULL
                                        )
                                        latest.onDrag2D?.invoke(
                                            desiredSlotRoot,
                                            deltaRoot,
                                            latestRootPos,
                                            layoutRef.sizePx
                                        )
                                        latest.onDrag?.invoke(deltaRoot.y, latestRootPos.y)
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        holdJob.cancel()
                        stage2Job?.cancel()
                        latest.onHoldStage1Release?.invoke()
                        if (stage2ReorderActive) {
                            val currentSlotRoot = layoutRef.coords?.positionInRoot() ?: initialSlotRoot
                            val desiredSlotRoot = if (stage2MoveStarted) {
                                initialSlotRoot + (latestRootPos - stage2EffectiveOriginRoot)
                            } else {
                                currentSlotRoot
                            }
                            val remainingOffset = desiredSlotRoot - currentSlotRoot
                            val activeBody = latest.physicsBody ?: latest.physicsManager?.getBodyOrNull(latest.physicsBodyId)
                            activeBody?.releaseGrabToTargetSlot(
                                remainingOffsetPxX = remainingOffset.x,
                                remainingOffsetPxY = remainingOffset.y,
                                cardWidthPx = layoutRef.sizePx.width.toFloat(),
                                cardHeightPx = layoutRef.sizePx.height.toFloat(),
                                context = context,
                                cardTag = "Schedule(id=${latest.schedule.id})",
                                profile = ViscoelasticProfilePresets.CARD_RELEASE_SETTLE
                            )
                            latest.onDragCancel2D?.invoke()
                            latest.onDragCancel?.invoke()
                        }
                    }
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (selectedEmphasisScaleState != null) {
                        Modifier.graphicsLayer {
                            val s = selectedEmphasisScaleState.value
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin.Center
                            clip = false
                            compositingStrategy = CompositingStrategy.Auto
                        }
                    } else {
                        Modifier
                    }
                )
                .clothLiftElement(
                    id = "schedule_${schedule.id}",
                    shape = ClothLiftShape.RoundedRect(36.dp),
                    lift = clothLift,
                    isExpandedDrag = isDragging,
                    clipOutInterior = true
                )
                .glassAmbientBackdrop(
                    shape = SCHEDULE_CARD_SHAPE,
                    tintColor = cardContainerColor,
                    fallbackTintColor = cardFallbackColor
                )
                .clip(SCHEDULE_CARD_SHAPE)
                .clickable(
                    interactionSource = null,
                    indication = null
                ) {
                    if (layoutRef.suppressNextClick) {
                        layoutRef.suppressNextClick = false
                        return@clickable
                    }
                    if (latest.isSelectionMode) {
                        latest.onSelectToggle?.invoke(latest.schedule)
                    } else {
                        latest.onClickCard?.invoke(latest.schedule)
                    }
                }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
                    val dataBoxBg = GlassTokens.subTile(isDarkCloth, isSelected = false)
                    // Left Data Box (100dp x 100dp)
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .clip(SCHEDULE_DATA_BOX_SHAPE)
                            .background(dataBoxBg)
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (schedule.cardDisplayMode) {
                            "SOUND_VISUAL" -> {
                                AlarmSoundVisualView(schedule = schedule)
                            }
                            "STATUS_BADGE" -> {
                                AlarmStatusBadgeView(schedule = schedule)
                            }
                            "DAY_CHIPS" -> {
                                AlarmDayChipsGridView(schedule = schedule)
                            }
                            else -> {
                                AlarmCountdownView(schedule = schedule)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    // Right Content (고정 높이 컨테이너를 사용하여 다중 선택 모드 전환 시 비선택 카드 크기가 1px도 변하지 않도록 보장)
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        // Title & Switch/Checkbox Row (높이 28.dp로 엄격 고정)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = schedule.title.ifEmpty { tr("예약", "Schedule") },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = cardAlpha),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                                Box(
                                    modifier = Modifier.size(width = 44.dp, height = 28.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    if (isSelectionMode) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { onSelectToggle?.invoke(schedule) },
                                            modifier = Modifier.size(24.dp)
                                        )
                                    } else {
                                        Switch(
                                            checked = schedule.isEnabled,
                                            onCheckedChange = {
                                                if (enableHaptic) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                                onToggle(schedule)
                                            },
                                            modifier = Modifier.scale(0.8f)
                                        )
                                    }
                                }
                            }
                        }

                        // Time Display & Reservation Type Badge
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.5.sp
                                ),
                                color = if (isRelative) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = cardAlpha)
                            )
                            val resType = schedule.normalizedReservationType()
                            if (resType == "BELL" || resType == "SOUND") {
                                Spacer(modifier = Modifier.width(8.dp))
                                val isBellType = resType == "BELL"
                                Surface(
                                    color = if (isBellType) {
                                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (schedule.isEnabled) 0.9f else 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (schedule.isEnabled) 0.85f else 0.55f)
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = if (isBellType) tr("타종", "Bell") else tr("사운드", "Sound"),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        color = if (isBellType) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (isRelative) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = tr("미뤄짐", "Delayed"),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Days Chips & Expand Arrow / Reorder Bar Row (높이 28.dp로 엄격 고정)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val dayLabels = remember(schedule.activeDays, isKo) { getAdaptiveDayLabels(schedule.activeDays, isKo) }
                            AdaptiveChipsRow(
                                labels = dayLabels,
                                isEnabled = schedule.isEnabled,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                                if (isSelectionMode) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .padding(horizontal = 6.dp)
                                        ) {
                                            if (onMoveUp != null) {
                                                IconButton(
                                                    onClick = { onMoveUp() },
                                                    enabled = canMoveUp,
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.KeyboardArrowUp,
                                                        contentDescription = tr("위로 이동", "Move up"),
                                                        tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            if (onMoveDown != null) {
                                                IconButton(
                                                    onClick = { onMoveDown() },
                                                    enabled = canMoveDown,
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.KeyboardArrowDown,
                                                        contentDescription = tr("아래로 이동", "Move down"),
                                                        tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Icon(
                                                imageVector = Icons.Default.DragHandle,
                                                contentDescription = tr("드래그하여 순서 변경", "Drag to reorder"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .padding(end = 2.dp)
                                                    .size(20.dp)
                                            )
                                        }
                                    }
                                } else {
                                    IconButton(
                                        onClick = { onClickCard(schedule) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = tr("펼치기", "Expand"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                    }
                }
            }
        }
    }
}

/**
 * [안 1] 남은 시간 카운트다운 (Countdown)
 */
@Composable
private fun AlarmCountdownView(schedule: SoundSchedule) {
    val isKo = isKoreanLocale()
    val countdownText = remember(schedule.hour, schedule.minute, schedule.isEnabled, schedule.activeDays, isKo) {
        calculateRemainingTime(schedule, isKo)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.HourglassEmpty,
                contentDescription = null,
                tint = if (schedule.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (schedule.isEnabled) tr("남은 시간", "Time Left") else tr("예약 꺼짐", "Off"),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                color = if (schedule.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = countdownText.first,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (countdownText.first.length > 6) 13.sp else 15.sp,
                letterSpacing = (-0.3).sp
            ),
            color = if (schedule.isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (countdownText.second.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = countdownText.second,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * [안 2] 알람 속성 & 사운드 비주얼 (Type & Sound)
 */
@Composable
private fun AlarmSoundVisualView(schedule: SoundSchedule) {
    val defaultSoundLabel = tr("기본 예약음", "Default Sound")
    val soundName = remember(schedule.soundTitle, schedule.soundTracks, defaultSoundLabel) {
        val tracks = schedule.getEffectiveSoundTracks()
        if (tracks.isNotEmpty()) {
            tracks.first().soundTitle.ifBlank { defaultSoundLabel }
        } else {
            schedule.soundTitle.ifBlank { defaultSoundLabel }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Sound",
                tint = if (schedule.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(15.dp)
            )
            if (schedule.vibrate) {
                Icon(
                    imageVector = Icons.Default.Vibration,
                    contentDescription = "Vibrate",
                    tint = if (schedule.isEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        val primaryColor = MaterialTheme.colorScheme.primary
        val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
        val waveColor = remember(schedule.isEnabled, primaryColor, onSurfaceVariant) {
            if (schedule.isEnabled) primaryColor else onSurfaceVariant.copy(alpha = 0.35f)
        }

        Spacer(
            modifier = Modifier
                .size(width = 42.dp, height = 26.dp)
                .drawWithCache {
                    val barWidth = 4.dp.toPx()
                    val spacing = 3.dp.toPx()
                    val cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    onDrawBehind {
                        var currentX = 0f
                        for (ratio in WAVE_BAR_RATIOS) {
                            val h = size.height * ratio
                            val top = (size.height - h) / 2f
                            drawRoundRect(
                                color = waveColor,
                                topLeft = Offset(currentX, top),
                                size = Size(barWidth, h),
                                cornerRadius = cornerRadius
                            )
                            currentX += barWidth + spacing
                        }
                    }
                }
        )

        Text(
            text = soundName,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * [안 3] 단계/순번 뱃지 (Status Badge)
 */
@Composable
private fun AlarmStatusBadgeView(schedule: SoundSchedule) {
    val badgeLabel = remember(schedule.badgeText, schedule.sortOrder) {
        if (schedule.badgeText.isNotBlank()) {
            schedule.badgeText
        } else {
            String.format("%02d", (schedule.sortOrder % 100).coerceAtLeast(1))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = if (schedule.isEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = SCHEDULE_BADGE_SHAPE,
            border = BorderStroke(
                1.dp,
                if (schedule.isEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
            ),
            modifier = Modifier.size(width = 72.dp, height = 48.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Black,
                        fontSize = if (badgeLabel.length <= 2) 22.sp else if (badgeLabel.length <= 4) 15.sp else 12.sp,
                        letterSpacing = (-0.3).sp
                    ),
                    color = if (schedule.isEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = tr("STEP / 순번", "STEP"),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * [안 4] 요일별 활성화 칩 (Day Chips)
 */
@Composable
private fun AlarmDayChipsGridView(schedule: SoundSchedule) {
    val isKo = isKoreanLocale()
    val daysRow1 = if (isKo) DAYS_ROW_1_KO else DAYS_ROW_1_EN
    val daysRow2 = if (isKo) DAYS_ROW_2_KO else DAYS_ROW_2_EN
    val activeDaysSet = remember(schedule.activeDays) { schedule.activeDays.toSet() }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            daysRow1.forEach { (dayInt, label) ->
                MiniDayChip(
                    label = label,
                    isActive = activeDaysSet.contains(dayInt),
                    isEnabled = schedule.isEnabled
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            daysRow2.forEach { (dayInt, label) ->
                MiniDayChip(
                    label = label,
                    isActive = activeDaysSet.contains(dayInt),
                    isEnabled = schedule.isEnabled,
                    isWeekend = (dayInt == 7 || dayInt == 1)
                )
            }
        }
    }
}

@Composable
private fun MiniDayChip(
    label: String,
    isActive: Boolean,
    isEnabled: Boolean,
    isWeekend: Boolean = false
) {
    val bgColor = when {
        !isActive -> Color.Transparent
        !isEnabled -> MaterialTheme.colorScheme.surfaceContainerHighest
        isWeekend -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }

    val textColor = when {
        !isActive -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        !isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isWeekend -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Box(
        modifier = Modifier
            .size(19.dp)
            .clip(MINI_DAY_CHIP_SHAPE)
            .background(bgColor)
            .border(
                0.5.dp,
                if (isActive) Color.Transparent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                MINI_DAY_CHIP_SHAPE
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Normal,
            color = textColor,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DayChip(text: String, isEnabled: Boolean) {
    Surface(
        color = if (isEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        shape = SCHEDULE_DAY_CHIP_SHAPE
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
            color = if (isEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AdaptiveChipsRow(
    labels: List<String>,
    isEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (labels.size <= 2) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            labels.forEach { label ->
                DayChip(text = label, isEnabled = isEnabled)
            }
        }
        return
    }

    androidx.compose.ui.layout.Layout(
        content = {
            labels.forEach { label ->
                DayChip(text = label, isEnabled = isEnabled)
            }
            DayChip(text = "...", isEnabled = isEnabled)
        },
        modifier = modifier
    ) { measurables, constraints ->
        val spacing = 4.dp.roundToPx()
        val maxAvailableWidth = constraints.maxWidth

        val ellipsisMeasurable = measurables.last()
        val ellipsisPlaceable = ellipsisMeasurable.measure(constraints.copy(minWidth = 0))
        val ellipsisWidth = ellipsisPlaceable.width

        val itemMeasurables = measurables.dropLast(1)
        val itemPlaceables = itemMeasurables.map { itemMeasurable ->
            itemMeasurable.measure(constraints.copy(minWidth = 0))
        }

        val totalWidthAllItems = if (itemPlaceables.isEmpty()) 0 else {
            itemPlaceables.sumOf { it.width } + (itemPlaceables.size - 1) * spacing
        }

        val fitsAll = totalWidthAllItems <= maxAvailableWidth

        val finalPlaceables = mutableListOf<androidx.compose.ui.layout.Placeable>()
        if (fitsAll) {
            finalPlaceables.addAll(itemPlaceables)
        } else {
            var currentWidth = 0
            var i = 0
            while (i < itemPlaceables.size) {
                val itemWidth = itemPlaceables[i].width
                val totalWidthWithThisAndEllipsis = currentWidth + (if (i > 0) spacing else 0) + itemWidth + spacing + ellipsisWidth

                if (totalWidthWithThisAndEllipsis <= maxAvailableWidth) {
                    if (i > 0) {
                        currentWidth += spacing
                    }
                    currentWidth += itemWidth
                    finalPlaceables.add(itemPlaceables[i])
                    i++
                } else {
                    break
                }
            }
            finalPlaceables.add(ellipsisPlaceable)
        }

        val layoutHeight = if (finalPlaceables.isEmpty()) 0 else finalPlaceables.maxOf { it.height }
        val layoutWidth = if (finalPlaceables.isEmpty()) 0 else {
            finalPlaceables.sumOf { it.width } + (finalPlaceables.size - 1) * spacing
        }

        layout(layoutWidth, layoutHeight) {
            var xPosition = 0
            finalPlaceables.forEach { placeable ->
                placeable.placeRelative(x = xPosition, y = (layoutHeight - placeable.height) / 2)
                xPosition += placeable.width + spacing
            }
        }
    }
}

fun getAdaptiveDayLabels(
    activeDays: List<Int>,
    isKorean: Boolean = com.example.utils.isSystemKoreanLocale()
): List<String> {
    return ADAPTIVE_DAYS_CACHE.computeIfAbsent(isKorean to activeDays) { computeAdaptiveDayLabels(it.second, it.first) }
}

private fun computeAdaptiveDayLabels(activeDays: List<Int>, isKorean: Boolean): List<String> {
    if (activeDays.isEmpty()) return listOf(if (isKorean) "1회성" else "Once")

    val activeSet = activeDays.toSet()
    val weekdays = setOf(2, 3, 4, 5, 6)
    val weekend = setOf(7, 1)

    val hasWeekdays = activeSet.containsAll(weekdays)
    val hasWeekend = activeSet.containsAll(weekend)

    if (hasWeekdays && hasWeekend) {
        return listOf(if (isKorean) "매일" else "Daily")
    }

    val labels = mutableListOf<String>()

    if (hasWeekdays) {
        labels.add(if (isKorean) "평일" else "Weekdays")
    } else {
        val weekdayPairs = if (isKorean) {
            listOf(2 to "월", 3 to "화", 4 to "수", 5 to "목", 6 to "금")
        } else {
            listOf(2 to "Mon", 3 to "Tue", 4 to "Wed", 5 to "Thu", 6 to "Fri")
        }
        weekdayPairs.forEach { (day, label) ->
            if (activeSet.contains(day)) {
                labels.add(label)
            }
        }
    }

    if (hasWeekend) {
        labels.add(if (isKorean) "주말" else "Weekends")
    } else {
        val weekendPairs = if (isKorean) {
            listOf(7 to "토", 1 to "일")
        } else {
            listOf(7 to "Sat", 1 to "Sun")
        }
        weekendPairs.forEach { (day, label) ->
            if (activeSet.contains(day)) {
                labels.add(label)
            }
        }
    }

    return labels
}

private fun calculateRemainingTime(schedule: SoundSchedule, isKorean: Boolean): Pair<String, String> {
    if (!schedule.isEnabled) {
        return (if (isKorean) "꺼짐" else "Off") to ""
    }

    val (currentDayOfWeek, currentMinutes) = TimeCache.getDayOfWeekAndMinutes()
    val targetMinutes = schedule.hour * 60 + schedule.minute

    val activeDays = if (schedule.activeDays.isEmpty()) listOf(currentDayOfWeek) else schedule.activeDays

    var minDiffMinutes = Long.MAX_VALUE
    var foundDaysAway = 0

    for (dayOffset in 0..7) {
        val checkDayOfWeek = ((currentDayOfWeek - 1 + dayOffset) % 7) + 1
        if (activeDays.contains(checkDayOfWeek)) {
            val totalTargetMinutes = (dayOffset * 24 * 60) + targetMinutes
            val diff = totalTargetMinutes - currentMinutes
            if (diff > 0 && diff < minDiffMinutes) {
                minDiffMinutes = diff.toLong()
                foundDaysAway = dayOffset
                break
            }
        }
    }

    if (minDiffMinutes == Long.MAX_VALUE) {
        minDiffMinutes = (7 * 24 * 60) + (targetMinutes - currentMinutes).toLong()
        foundDaysAway = 7
    }

    val totalHours = minDiffMinutes / 60
    val remainderMins = minDiffMinutes % 60
    val days = totalHours / 24
    val hoursInDay = totalHours % 24

    val primaryText = if (isKorean) {
        when {
            days > 0 -> "${days}일 ${hoursInDay}시간"
            hoursInDay > 0 -> "${hoursInDay}시간 ${remainderMins}분"
            else -> "${remainderMins}분"
        }
    } else {
        when {
            days > 0 -> "${days}d ${hoursInDay}h"
            hoursInDay > 0 -> "${hoursInDay}h ${remainderMins}m"
            else -> "${remainderMins}m"
        }
    }

    val secondaryText = if (isKorean) {
        when {
            foundDaysAway == 0 -> "후 울림"
            foundDaysAway == 1 -> "내일 울림"
            else -> "${foundDaysAway}일 후"
        }
    } else {
        when {
            foundDaysAway == 0 -> "left"
            foundDaysAway == 1 -> "tomorrow"
            else -> "in ${foundDaysAway}d"
        }
    }

    return primaryText to secondaryText
}
