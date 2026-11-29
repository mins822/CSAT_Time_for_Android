package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.alarm.PlaybackLogger
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.ui.utils.ViscoelasticCardBody
import com.example.ui.utils.ViscoelasticCardPhysicsManager
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberViscoelasticFloatAsState
import com.example.ui.utils.viscoelasticCardMesh
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.text.SimpleDateFormat
import java.util.*

private val GROUP_CARD_OUTER_SHAPE = RoundedCornerShape(36.dp)
private val GROUP_TOP_DATA_SHAPE = RoundedCornerShape(32.dp)
private val GROUP_CATEGORY_CIRCLE_SHAPE = CircleShape
private val DDAY_CACHE = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

/**
 * PHASE 1에서 단일 O(N) 순회로 사전 계산되는 그룹 카드 통계 요약.
 * 그룹 카드 Composition 시점의 정렬(sortedWith) 및 필터 할당을 0건으로 제거합니다.
 */
@Immutable
data class GroupCardSummary(
    val totalCount: Int,
    val enabledCount: Int,
    val firstAlarmMinutes: Int? = null,
    val lastAlarmMinutes: Int? = null,
    val nextAlarmMinutes: Int? = null,
    val nextAlarmIsTomorrow: Boolean = false
)

fun computeGroupCardSummary(
    schedules: List<SoundSchedule>,
    nowMinutes: Int
): GroupCardSummary {
    if (schedules.isEmpty()) {
        return GroupCardSummary(totalCount = 0, enabledCount = 0)
    }
    var enabledCount = 0
    var minAll = Int.MAX_VALUE
    var maxAll = Int.MIN_VALUE
    var nextToday = Int.MAX_VALUE
    var earliestEnabled = Int.MAX_VALUE

    for (i in 0 until schedules.size) {
        val s = schedules[i]
        val m = s.hour * 60 + s.minute
        if (m < minAll) minAll = m
        if (m > maxAll) maxAll = m
        if (s.isEnabled) {
            enabledCount++
            if (m < earliestEnabled) earliestEnabled = m
            if (m > nowMinutes && m < nextToday) nextToday = m
        }
    }

    val nextAlarmMin: Int?
    val isTomorrow: Boolean
    if (enabledCount == 0) {
        nextAlarmMin = null
        isTomorrow = false
    } else if (nextToday != Int.MAX_VALUE) {
        nextAlarmMin = nextToday
        isTomorrow = false
    } else {
        nextAlarmMin = earliestEnabled
        isTomorrow = true
    }

    return GroupCardSummary(
        totalCount = schedules.size,
        enabledCount = enabledCount,
        firstAlarmMinutes = if (minAll != Int.MAX_VALUE) minAll else null,
        lastAlarmMinutes = if (maxAll != Int.MIN_VALUE) maxAll else null,
        nextAlarmMinutes = nextAlarmMin,
        nextAlarmIsTomorrow = isTomorrow
    )
}

/**
 * PHASE 1(ViewModel / Dispatchers.Default)에서 그룹별 일정 분류와 요약 통계를 함께 사전 계산한 불변 컨테이너.
 * Compose UI는 별도의 동기 집계 없이 즉시 참조합니다.
 */
@Immutable
data class PreparedGroupBuckets(
    val schedulesByGroup: Map<Long?, List<SoundSchedule>> = emptyMap(),
    val groupSummaryMap: Map<Long?, GroupCardSummary> = emptyMap()
) {
    companion object {
        val EMPTY = PreparedGroupBuckets()
    }
}

fun groupSchedulesByGroupId(
    schedules: List<SoundSchedule>
): Map<Long?, List<SoundSchedule>> {
    if (schedules.isEmpty()) return emptyMap()
    val byGroup = HashMap<Long?, ArrayList<SoundSchedule>>(16)
    for (i in 0 until schedules.size) {
        val item = schedules[i]
        byGroup.getOrPut(item.groupId) { ArrayList(8) }.add(item)
    }
    return byGroup
}

fun buildPreparedGroupBucketsFromGrouped(
    schedulesByGroup: Map<Long?, List<SoundSchedule>>,
    nowMinutes: Int
): PreparedGroupBuckets = com.example.ui.utils.ScrollPerfTrace.section(
    com.example.ui.utils.PerfettoTraceCategories.BUILD_GROUP_SUMMARIES
) {
    if (schedulesByGroup.isEmpty()) return@section PreparedGroupBuckets.EMPTY
    val summaries = HashMap<Long?, GroupCardSummary>(schedulesByGroup.size)
    for ((gId, list) in schedulesByGroup) {
        summaries[gId] = computeGroupCardSummary(list, nowMinutes)
    }
    PreparedGroupBuckets(
        schedulesByGroup = schedulesByGroup,
        groupSummaryMap = summaries
    )
}

fun buildPreparedGroupBuckets(
    schedules: List<SoundSchedule>,
    nowMinutes: Int
): PreparedGroupBuckets {
    if (schedules.isEmpty()) return PreparedGroupBuckets.EMPTY
    val byGroup = groupSchedulesByGroupId(schedules)
    return buildPreparedGroupBucketsFromGrouped(byGroup, nowMinutes)
}

@Stable
private class GroupCardLayoutRef {
    var coords: LayoutCoordinates? = null
    var sizePx: IntSize = IntSize.Zero
    var suppressNextClick: Boolean = false
    var registeredId: Long = Long.MIN_VALUE
}

@Stable
private class GroupCardLatest(initialGroup: SoundGroup) {
    var group: SoundGroup = initialGroup
    var enableHaptic: Boolean = true
    var isSelectionMode: Boolean = false
    var onClickGroup: ((SoundGroup) -> Unit)? = null
    var onLongClickGroup: ((SoundGroup) -> Unit)? = null
    var physicsBody: ViscoelasticCardBody? = null
    var physicsManager: ViscoelasticCardPhysicsManager? = null
    var physicsBodyId: Long = Long.MIN_VALUE
    var physicsBodyProvider: (() -> ViscoelasticCardBody)? = null
    var onHoldStage1Start: (() -> Unit)? = null
    var onHoldStage1Release: (() -> Unit)? = null
    var onSweepSelectAtRootPos: ((Offset) -> Unit)? = null
    var onLayoutCoordinates: ((LayoutCoordinates) -> Unit)? = null
    var onUnregisterCoordinates: ((Long, LayoutCoordinates?) -> Unit)? = null
    var onDragStart2D: ((Offset, Offset, IntSize) -> Unit)? = null
    var onDrag2D: ((Offset, Offset, Offset, IntSize) -> Unit)? = null
    var onDragEnd2D: ((Offset, IntSize) -> Unit)? = null
    var onDragCancel2D: (() -> Unit)? = null
    var isReorderEnabled: Boolean = true
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupCard(
    group: SoundGroup,
    totalSchedulesCount: Int,
    enabledSchedulesCount: Int,
    onToggleGroup: (SoundGroup) -> Unit,
    onClickGroup: (SoundGroup) -> Unit,
    onLongClickGroup: ((SoundGroup) -> Unit)? = null,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isMultiSelected: Boolean = false,
    isDragging: Boolean = false,
    physicsBody: ViscoelasticCardBody? = null,
    physicsManager: ViscoelasticCardPhysicsManager? = null,
    physicsBodyId: Long = group.id + 10_000_000L,
    physicsBodyProvider: (() -> ViscoelasticCardBody)? = null,
    onHoldStage1Start: (() -> Unit)? = null,
    onHoldStage1Release: (() -> Unit)? = null,
    onSweepSelectAtRootPos: ((rootPos: Offset) -> Unit)? = null,
    onLayoutCoordinates: ((LayoutCoordinates) -> Unit)? = null,
    onUnregisterCoordinates: ((Long, LayoutCoordinates?) -> Unit)? = null,
    onDragStart2D: ((slotRootPos: Offset, touchRootPos: Offset, cardSizePx: IntSize) -> Unit)? = null,
    onDrag2D: ((desiredSlotRootPos: Offset, deltaRoot: Offset, touchRootPos: Offset, cardSizePx: IntSize) -> Unit)? = null,
    onDragEnd2D: ((desiredSlotRootPos: Offset, cardSizePx: IntSize) -> Unit)? = null,
    onDragCancel2D: (() -> Unit)? = null,
    isReorderEnabled: Boolean = true,
    enableHaptic: Boolean = true,
    groupSchedules: List<SoundSchedule> = emptyList(),
    summary: GroupCardSummary? = null,
    cardWidth: Dp? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val finalCardWidth = cardWidth ?: if (LocalConfiguration.current.screenWidthDp > 600) 220.dp else 160.dp

    val dynamicPrimary = MaterialTheme.colorScheme.primary
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val themeColor = remember(group.colorHex, dynamicPrimary) {
        try {
            if (group.colorHex == "DYNAMIC" || group.colorHex.isNullOrBlank()) dynamicPrimary
            else Color(android.graphics.Color.parseColor(group.colorHex))
        } catch (e: Exception) {
            dynamicPrimary
        }
    }

    val clothLift = when {
        isDragging -> 1.22f
        isSelected -> 1.14f
        group.isEnabled -> 1.0f
        else -> 0.45f
    }
    val cardContainerColor = Color.Transparent

    // 선택·드래그 시 테두리 없이 바깥 천과 자연스럽게 이어지는 무채색 그라데이션만 적용
    val borderStroke = remember(isDragging, isSelected, group.cardDisplayMode, themeColor) {
        if (!isDragging && !isSelected && group.cardDisplayMode == "CATEGORY_ICON") {
            BorderStroke(1.25.dp, themeColor.copy(alpha = 0.45f))
        } else {
            null
        }
    }

    // rememberUpdatedState 다중 슬롯 대신 단일 비스냅샷 홀더를 사용하여 그룹 카드 컴포지션 할당 비용 최소화
    val latest = remember { GroupCardLatest(group) }
    latest.group = group
    latest.enableHaptic = enableHaptic
    latest.isSelectionMode = isSelectionMode
    latest.onClickGroup = onClickGroup
    latest.onLongClickGroup = onLongClickGroup
    latest.physicsBody = physicsBody
    latest.physicsManager = physicsManager
    latest.physicsBodyId = physicsBodyId
    latest.physicsBodyProvider = physicsBodyProvider
    latest.onHoldStage1Start = onHoldStage1Start
    latest.onHoldStage1Release = onHoldStage1Release
    latest.onSweepSelectAtRootPos = onSweepSelectAtRootPos
    latest.onLayoutCoordinates = onLayoutCoordinates
    latest.onUnregisterCoordinates = onUnregisterCoordinates
    latest.onDragStart2D = onDragStart2D
    latest.onDrag2D = onDrag2D
    latest.onDragEnd2D = onDragEnd2D
    latest.onDragCancel2D = onDragCancel2D
    latest.isReorderEnabled = isReorderEnabled

    // 스크롤·레이아웃 콜백에서 SnapshotState 무효화(리컴포지션)가 발생하지 않도록 비스냅샷 레퍼런스 홀더 사용
    val layoutRef = remember { GroupCardLayoutRef() }
    val lastReportedLayout = remember { FloatArray(4) { Float.NaN } }

    // 그룹 카드가 컴포지션에서 이탈할 때 좌표 레지스트리 및 유휴 물리 바디를 O(1) 회수
    DisposableEffect(group.id) {
        val disposedId = group.id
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
    val selectedEmphasisScaleState: State<Float>? = if (isSelectionMode) {
        rememberViscoelasticFloatAsState(
            targetValue = if (isMultiSelected && !isDragging && !isMeshDeforming) 1.01f else 1.0f,
            profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
            visibilityThreshold = 0.0005f,
            label = "groupSelectedEmphasis_${group.id}"
        )
    } else {
        null
    }

    Column(
        modifier = modifier
            .testTag("group_card_${group.id}")
            .width(finalCardWidth)
            .zIndex(
                when {
                    isDragging -> 30f
                    isMeshDeforming -> 10f
                    isSelected -> 2f
                    else -> 0f
                }
            )
            .padding(top = 4.dp, bottom = 2.dp, start = 2.dp, end = 2.dp)
            .onGloballyPositioned { coords ->
                val sz = coords.size
                layoutRef.sizePx = sz

                // 1) 좌표 레지스트리 등록: coords 인스턴스 또는 그룹 id가 바뀐 경우에만 수행
                val id = latest.group.id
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
            .pointerInput(group.id) {
                val touchSlopPx = with(density) { 14.dp.toPx() }
                val sweepSlopPx = with(density) { 16.dp.toPx() }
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
                    val isBottomRightSwitchZone = down.position.x > wPx - with(density) { 64.dp.toPx() } &&
                        down.position.y > hPx - with(density) { 54.dp.toPx() }

                    var stage1Entered = false
                    var stage2ReorderActive = false
                    var isSweepSelecting = false
                    var stage1OriginRootPos = downRootPos
                    var stage2GrabRootPos = downRootPos
                    var stage2MoveStarted = false
                    var stage2EffectiveOriginRoot = downRootPos

                    var stage2Job: Job? = null
                    val holdJob: Job = coroutineScope.launch {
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
                            "GROUP_REORDER_STAGE1_ENTER",
                            "그룹 카드 1단계 다중선택 진입 (ID=${latest.group.id}, 이름='${latest.group.name}')"
                        )
                        latest.onLongClickGroup?.invoke(latest.group)

                        if (latest.isReorderEnabled) {
                            stage2Job = launch {
                                val stage2Delay = if (latest.isSelectionMode) 310L else 420L
                                delay(stage2Delay)
                                if (!isSweepSelecting) {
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
                                        "GROUP_REORDER_STAGE2_ENTER",
                                        "그룹 카드 2단계 옮기기 모드 진입 및 102% 확대 강조 (ID=${latest.group.id}, 이름='${latest.group.name}')"
                                    )
                                    activeBody?.activateReorderHoldEmphasisAndGrab(
                                        touchLocalX = latestLocalPos.x,
                                        touchLocalY = latestLocalPos.y,
                                        initialDesiredRootX = curSlotRoot.x,
                                        initialDesiredRootY = curSlotRoot.y,
                                        cardWidthPx = layoutRef.sizePx.width.toFloat(),
                                        cardHeightPx = layoutRef.sizePx.height.toFloat(),
                                        context = context,
                                        cardTag = "Group(id=${latest.group.id})",
                                        profile = ViscoelasticProfilePresets.CARD_HOLD_EMPHASIS
                                    )
                                    latest.onDragStart2D?.invoke(
                                        curSlotRoot,
                                        latestRootPos,
                                        layoutRef.sizePx
                                    )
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
                                            cardTag = "Group(id=${latest.group.id})",
                                            profile = ViscoelasticProfilePresets.CARD_RELEASE_SETTLE
                                        )
                                    }
                                } else if (isSweepSelecting || stage1Entered) {
                                    change?.consume()
                                    layoutRef.suppressNextClick = true
                                } else if (isBottomRightSwitchZone) {
                                    // 빠른 탭이 우측 하단 스위치 영역에서 발생한 경우 Switch가 처리하도록 통과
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
                                    if (distFromDown > touchSlopPx) {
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
                                                "GROUP_MULTI_SELECT_SWEEP_START",
                                                "그룹 1단계 진입 후 손가락 이동 -> 연속 다중 선택 스윕 시작 (ID=${latest.group.id})"
                                            )
                                            latest.onSweepSelectAtRootPos?.invoke(latestRootPos)
                                        }
                                    } else {
                                        latest.onSweepSelectAtRootPos?.invoke(latestRootPos)
                                    }
                                } else {
                                    change.consume()
                                    if (!stage2MoveStarted) {
                                        val vecFromGrab = latestRootPos - stage2GrabRootPos
                                        val distFromStage2 = vecFromGrab.getDistance()
                                        if (distFromStage2 >= stage2TiltGuardPx) {
                                            stage2MoveStarted = true
                                            stage2EffectiveOriginRoot = stage2GrabRootPos + vecFromGrab * (stage2TiltGuardPx / distFromStage2)
                                            PlaybackLogger.logEventIfEnabled(
                                                context,
                                                "GROUP_REORDER_MOVEMENT_START",
                                                "그룹 카드 2단계 틸트 가드 돌파 -> 즉각 점탄성 이동 시작 (ID=${latest.group.id})"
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
                                cardTag = "Group(id=${latest.group.id})",
                                profile = ViscoelasticProfilePresets.CARD_RELEASE_SETTLE
                            )
                            latest.onDragCancel2D?.invoke()
                        }
                    }
                }
            }
            .clickable(
                interactionSource = null,
                indication = null
            ) {
                if (layoutRef.suppressNextClick) {
                    layoutRef.suppressNextClick = false
                    return@clickable
                }
                latest.onClickGroup?.invoke(latest.group)
            }
    ) {
        // Top Data Area (ClothLift 통합 표면 껍데기 - 불필요한 Surface 래퍼 및 각진 리플 사각형 제거)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clothLiftElement(
                    id = "group_${group.id}",
                    shape = ClothLiftShape.RoundedRect(32.dp),
                    lift = clothLift,
                    isExpandedDrag = isDragging
                )
                .then(
                    if (borderStroke != null) {
                        Modifier.border(borderStroke, GROUP_TOP_DATA_SHAPE)
                    } else {
                        Modifier
                    }
                )
                .clip(GROUP_TOP_DATA_SHAPE)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            when (group.cardDisplayMode) {
                "D_DAY" -> {
                    GroupDDayView(group = group, themeColor = themeColor)
                }
                "TIME_RANGE" -> {
                    GroupTimeRangeView(schedules = groupSchedules, summary = summary, themeColor = themeColor)
                }
                "CATEGORY_ICON" -> {
                    GroupCategoryIconView(group = group, themeColor = themeColor)
                }
                "NEXT_ALARM" -> {
                    GroupNextAlarmView(schedules = groupSchedules, summary = summary, themeColor = themeColor)
                }
                else -> {
                    GroupProgressRingView(
                        total = totalSchedulesCount,
                        enabled = enabledSchedulesCount,
                        themeColor = themeColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val isCompactCard = finalCardWidth < 190.dp
        // Bottom Info Area (모바일 컴팩트 카드에서 축소된 스위치의 여분 레이아웃 폭을 제거하여 제목 가시 영역 확보)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isCompactCard) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (isCompactCard) 6.dp else 10.dp)
            ) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isCompactCard) 15.sp else 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (totalSchedulesCount > 0) tr("${enabledSchedulesCount}개 켜짐", "$enabledSchedulesCount active") else tr("예약 없음", "No schedules"),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(2.dp))
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(32.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Switch(
                    checked = group.isEnabled,
                    onCheckedChange = {
                        if (enableHaptic) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        onToggleGroup(group)
                    },
                    modifier = Modifier
                        .requiredWidth(52.dp)
                        .scale(0.75f)
                )
            }
        }
    }
}

/**
 * [안 1] D-Day 및 카운트다운 타이머
 */
@Composable
private fun GroupDDayView(group: SoundGroup, themeColor: Color) {
    val isKo = isKoreanLocale()
    val dDayInfo = remember(group.targetDate, isKo) {
        calculateDDay(group.targetDate, isKo)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val defaultTitle = tr("목표 D-Day", "Target D-Day")
        val titleText = group.dDayTitle?.ifBlank { defaultTitle } ?: defaultTitle
        Text(
            text = titleText,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
            color = themeColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dDayInfo.first,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (dDayInfo.first.length > 5) 24.sp else 28.sp,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = dDayInfo.second,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * [안 2] 그룹 시간 범위 (Time Range)
 */
@Composable
private fun GroupTimeRangeView(
    schedules: List<SoundSchedule>,
    summary: GroupCardSummary?,
    themeColor: Color
) {
    val isKo = isKoreanLocale()
    val rangeText = remember(summary, schedules, isKo) {
        val resolved = summary ?: computeGroupCardSummary(schedules, TimeCache.getDayOfWeekAndMinutes().second)
        val firstMin = resolved.firstAlarmMinutes
        val lastMin = resolved.lastAlarmMinutes
        if (resolved.totalCount == 0 || firstMin == null || lastMin == null) {
            Triple(if (isKo) "예약 없음" else "No schedules", "--:-- ~ --:--", "")
        } else {
            val startStr = String.format("%02d:%02d", firstMin / 60, firstMin % 60)
            val endStr = String.format("%02d:%02d", lastMin / 60, lastMin % 60)
            val diffMin = if (lastMin >= firstMin) lastMin - firstMin else (24 * 60 - firstMin + lastMin)
            val diffHours = diffMin / 60
            val diffRemainderMin = diffMin % 60
            val subText = if (isKo) {
                if (diffHours > 0) "${diffHours}시간 ${diffRemainderMin}분 커버" else "${diffRemainderMin}분 커버"
            } else {
                if (diffHours > 0) "${diffHours}h ${diffRemainderMin}m span" else "${diffRemainderMin}m span"
            }
            val countLabel = if (isKo) "${resolved.totalCount}개 예약" else "${resolved.totalCount} schedules"
            Triple(countLabel, "$startStr ~ $endStr", subText)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                tint = themeColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = rangeText.first,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = themeColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = rangeText.second,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                letterSpacing = (-0.3).sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        if (rangeText.third.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = rangeText.third,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * [안 3] 알람 활성화 프로그래스 링 (Progress Ring) - drawWithCache 최적화
 */
@Composable
private fun GroupProgressRingView(total: Int, enabled: Int, themeColor: Color) {
    val progress = if (total > 0) enabled.toFloat() / total.toFloat() else 0f
    val percentage = (progress * 100).toInt()
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    val density = LocalDensity.current

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .size(90.dp)
                .drawWithCache {
                    val strokeWidthPx = with(density) { 7.dp.toPx() }
                    val stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    onDrawBehind {
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = stroke
                        )
                        if (progress > 0f) {
                            drawArc(
                                color = themeColor,
                                startAngle = -90f,
                                sweepAngle = 360f * progress,
                                useCenter = false,
                                style = stroke
                            )
                        }
                    }
                }
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "$enabled / $total",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$percentage% ON",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                ),
                color = themeColor
            )
        }
    }
}

/**
 * [안 4] 카테고리 벡터 아이콘 & 테두리 컬러
 */
@Composable
private fun GroupCategoryIconView(group: SoundGroup, themeColor: Color) {
    val isKo = isKoreanLocale()
    val iconAndLabel = remember(group.categoryIcon, isKo) { getCategoryIconAndLabel(group.categoryIcon, isKo) }
    val iconBgColor = remember(themeColor) { themeColor.copy(alpha = 0.16f) }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(GROUP_CATEGORY_CIRCLE_SHAPE)
                .background(iconBgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = iconAndLabel.first,
                contentDescription = iconAndLabel.second,
                tint = themeColor,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = iconAndLabel.second,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * [안 5] 다음 알람 브리핑 (Next Alarm)
 */
@Composable
private fun GroupNextAlarmView(
    schedules: List<SoundSchedule>,
    summary: GroupCardSummary?,
    themeColor: Color
) {
    val isKo = isKoreanLocale()
    val nextAlarmInfo = remember(summary, schedules, isKo) {
        if (summary != null) {
            formatNextAlarmFromSummary(summary, isKo)
        } else {
            findNextAlarm(schedules, isKo)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Alarm,
                contentDescription = null,
                tint = themeColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = tr("다음 예약", "Next"),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = themeColor
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = nextAlarmInfo.first,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (nextAlarmInfo.first.length > 5) 20.sp else 24.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = nextAlarmInfo.second,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun getCategoryIconAndLabel(
    key: String,
    isKorean: Boolean = com.example.utils.isSystemKoreanLocale()
): Pair<ImageVector, String> {
    return if (isKorean) {
        when (key) {
            "STUDY" -> Icons.Default.School to "공부 / 수험"
            "WORKOUT" -> Icons.Default.FitnessCenter to "운동 / 헬스"
            "MEDICINE" -> Icons.Default.Medication to "약 복용"
            "WAKEUP" -> Icons.Default.WbSunny to "기상 / 모닝"
            "WORK" -> Icons.Default.Work to "업무 / 회사"
            "REST" -> Icons.Default.Coffee to "휴식 / 티타임"
            "READING" -> Icons.Default.MenuBook to "독서 / 자기계발"
            else -> Icons.Default.Notifications to "일반 예약"
        }
    } else {
        when (key) {
            "STUDY" -> Icons.Default.School to "Study / Exam"
            "WORKOUT" -> Icons.Default.FitnessCenter to "Workout"
            "MEDICINE" -> Icons.Default.Medication to "Medication"
            "WAKEUP" -> Icons.Default.WbSunny to "Morning"
            "WORK" -> Icons.Default.Work to "Work"
            "REST" -> Icons.Default.Coffee to "Break / Tea"
            "READING" -> Icons.Default.MenuBook to "Reading"
            else -> Icons.Default.Notifications to "General"
        }
    }
}

private fun calculateDDay(targetDateStr: String?, isKorean: Boolean): Pair<String, String> {
    if (targetDateStr.isNullOrBlank()) {
        return "D-DAY" to (if (isKorean) "날짜를 설정하세요" else "Set target date")
    }
    return DDAY_CACHE.computeIfAbsent(targetDateStr) { computeDDay(it) }
}

private fun computeDDay(targetDateStr: String): Pair<String, String> {
    try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        sdf.isLenient = false
        val targetDate = sdf.parse(targetDateStr) ?: return "D-DAY" to targetDateStr

        val todayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val targetCal = Calendar.getInstance().apply {
            time = targetDate
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val diffMillis = targetCal.timeInMillis - todayCal.timeInMillis
        val diffDays = (diffMillis / (1000 * 60 * 60 * 24)).toInt()

        val dDayText = when {
            diffDays == 0 -> "D-DAY"
            diffDays > 0 -> "D-$diffDays"
            else -> "D+${-diffDays}"
        }
        val formattedTarget = SimpleDateFormat("yyyy.MM.dd", Locale.getDefault()).format(targetDate)
        return dDayText to formattedTarget
    } catch (e: Exception) {
        return "D-DAY" to targetDateStr
    }
}

private fun formatNextAlarmFromSummary(summary: GroupCardSummary, isKorean: Boolean): Pair<String, String> {
    val nextMin = summary.nextAlarmMinutes ?: return "--:--" to (if (isKorean) "켜진 예약 없음" else "No active schedule")
    val timeStr = String.format("%02d:%02d", nextMin / 60, nextMin % 60)
    if (summary.nextAlarmIsTomorrow) {
        return timeStr to (if (isKorean) "내일 $timeStr" else "Tomorrow $timeStr")
    }
    val nowMinutes = TimeCache.getDayOfWeekAndMinutes().second
    val diff = (nextMin - nowMinutes).coerceAtLeast(0)
    val h = diff / 60
    val m = diff % 60
    val relativeText = if (isKorean) {
        if (h > 0) "${h}시간 ${m}분 후" else "${m}분 후"
    } else {
        if (h > 0) "in ${h}h ${m}m" else "in ${m}m"
    }
    return timeStr to relativeText
}

private fun findNextAlarm(schedules: List<SoundSchedule>, isKorean: Boolean): Pair<String, String> {
    val nowMinutes = TimeCache.getDayOfWeekAndMinutes().second
    return formatNextAlarmFromSummary(computeGroupCardSummary(schedules, nowMinutes), isKorean)
}
