package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.alarm.PlaybackLogger
import com.example.data.model.SoundGroup
import com.example.ui.utils.rememberViscoelasticCardPhysicsManager
import com.example.ui.utils.viscoelasticCardMesh
import com.example.utils.localizeCsat
import com.example.utils.tr
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ReorderGroupsDialog(
    groups: List<SoundGroup>,
    onDismiss: () -> Unit,
    onConfirm: (List<SoundGroup>) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val physicsManager = rememberViscoelasticCardPhysicsManager()

    var groupList by remember { mutableStateOf(groups.toList()) }
    var draggingGroupId by remember { mutableStateOf<Long?>(null) }
    var listRootOffset by remember { mutableStateOf(Offset.Zero) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SwapVert,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = tr("그룹 순서 변경", "Reorder Groups"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                Text(
                    text = tr(
                        "항목을 길게 눌러 드래그하거나 화살표 버튼으로 그룹 순서를 변경하세요.",
                        "Long-press and drag items, or use the arrows to reorder groups."
                    ),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                if (groupList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("등록된 그룹이 없습니다.", "No groups yet."),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                listRootOffset = coords.positionInRoot()
                            }
                    ) {
                        itemsIndexed(groupList, key = { _, item -> item.id }) { index, group ->
                            val defaultPrimary = MaterialTheme.colorScheme.primary
                            val color = try {
                                if (group.colorHex == "DYNAMIC" || group.colorHex.isNullOrBlank()) {
                                    defaultPrimary
                                } else {
                                    Color(android.graphics.Color.parseColor(group.colorHex))
                                }
                            } catch (e: Exception) {
                                defaultPrimary
                            }

                            val itemPhysicsBody = remember(group.id) {
                                physicsManager.getOrCreateBody(group.id)
                            }
                            val isDragging = draggingGroupId == group.id
                            val isDeforming = itemPhysicsBody.isDeforming
                            var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                            var rowSizePx by remember { mutableStateOf(IntSize.Zero) }

                            fun evaluateVerticalGroupOverlapReorder(
                                draggedId: Long,
                                desiredSlotRootPos: Offset,
                                cardSizePx: IntSize,
                                isFinalRelease: Boolean
                            ): Int? {
                                val visibleInfos = listState.layoutInfo.visibleItemsInfo.filter { it.key is Long }
                                if (visibleInfos.isEmpty()) return null

                                val dragTop = desiredSlotRootPos.y - listRootOffset.y
                                val cardH = cardSizePx.height.toFloat().coerceAtLeast(1f)
                                val dragBottom = dragTop + cardH
                                val dragCenterY = dragTop + cardH * 0.5f

                                var bestTargetId = draggedId
                                var maxOverlapH = -1f
                                var currentSlotOverlapH = 0f

                                for (info in visibleInfos) {
                                    val id = info.key as Long
                                    val sTop = info.offset.toFloat()
                                    val sBottom = sTop + info.size.toFloat()
                                    val overlapH = (kotlin.math.min(dragBottom, sBottom) - kotlin.math.max(dragTop, sTop)).coerceAtLeast(0f)
                                    if (id == draggedId) {
                                        currentSlotOverlapH = overlapH
                                    }
                                    if (overlapH > maxOverlapH) {
                                        maxOverlapH = overlapH
                                        bestTargetId = id
                                    }
                                }

                                if (maxOverlapH <= 0f) {
                                    var minDist = Float.MAX_VALUE
                                    for (info in visibleInfos) {
                                        val id = info.key as Long
                                        val cy = info.offset + info.size * 0.5f
                                        val dist = kotlin.math.abs(dragCenterY - cy)
                                        if (dist < minDist) {
                                            minDist = dist
                                            bestTargetId = id
                                        }
                                    }
                                }

                                val shouldSwap = if (bestTargetId == draggedId) {
                                    false
                                } else if (isFinalRelease) {
                                    maxOverlapH >= currentSlotOverlapH
                                } else {
                                    maxOverlapH > currentSlotOverlapH + cardH * 0.03f && maxOverlapH >= cardH * 0.14f
                                }

                                val oldOffsetsMap = visibleInfos.associate { (it.key as Long) to it.offset }

                                if (shouldSwap) {
                                    val currentList = groupList.toMutableList()
                                    val fromIdx = currentList.indexOfFirst { it.id == draggedId }
                                    val toIdx = currentList.indexOfFirst { it.id == bestTargetId }
                                    if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                        val visibleOrderedSlots = currentList.mapNotNull { oldOffsetsMap[it.id] }
                                        val moved = currentList.removeAt(fromIdx)
                                        currentList.add(toIdx, moved)

                                        val visibleAfter = currentList.filter { oldOffsetsMap.containsKey(it.id) }
                                        var newDraggedSlotY: Int? = null
                                        val w = cardSizePx.width.toFloat().coerceAtLeast(1f)

                                        for (rank in visibleAfter.indices) {
                                            val gId = visibleAfter[rank].id
                                            val newSlotY = visibleOrderedSlots.getOrNull(rank) ?: continue
                                            val oldSlotY = oldOffsetsMap[gId] ?: continue
                                            if (gId == draggedId) {
                                                newDraggedSlotY = newSlotY
                                            } else if (newSlotY != oldSlotY) {
                                                physicsManager.getOrCreateBody(gId).triggerSlotShiftTransition(
                                                    fromSlotDeltaPxX = 0f,
                                                    fromSlotDeltaPxY = (oldSlotY - newSlotY).toFloat(),
                                                    cardWidthPx = w,
                                                    cardHeightPx = cardH,
                                                    context = context,
                                                    cardTag = "DialogGroup(id=$gId)"
                                                )
                                            }
                                        }

                                        groupList = currentList
                                        PlaybackLogger.logEventIfEnabled(
                                            context,
                                            "GROUP_DIALOG_REORDER_SWAP",
                                            "그룹 순서 변경 창 드래그 스왑 (그룹 ID=$draggedId: $fromIdx -> $toIdx)"
                                        )
                                        return newDraggedSlotY ?: oldOffsetsMap[bestTargetId]
                                    }
                                }

                                return oldOffsetsMap[draggedId]
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(
                                        when {
                                            isDragging -> 30f
                                            isDeforming -> 10f
                                            else -> 0f
                                        }
                                    )
                                    .onGloballyPositioned { coords ->
                                        rowCoords = coords
                                        rowSizePx = coords.size
                                        val rootPos = coords.positionInRoot()
                                        itemPhysicsBody.updateLayoutSlotRoot(
                                            rootX = rootPos.x,
                                            rootY = rootPos.y,
                                            widthPx = coords.size.width.toFloat(),
                                            heightPx = coords.size.height.toFloat()
                                        )
                                    }
                                    .viscoelasticCardMesh(itemPhysicsBody)
                                    .pointerInput(group.id) {
                                        val touchSlopPx = with(density) { 14.dp.toPx() }
                                        val moveDeadzonePx = with(density) { 4.dp.toPx() }

                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val initialLocalPos = down.position
                                            var latestLocalPos = down.position
                                            val initialSlotRoot = rowCoords?.positionInRoot() ?: Offset.Zero
                                            val downRootPos = initialSlotRoot + down.position
                                            var latestRootPos = downRootPos

                                            val wPx = rowSizePx.width.toFloat().coerceAtLeast(1f)
                                            val isDragHandleTouch = down.position.x > wPx - with(density) { 48.dp.toPx() }
                                            val holdDelayMs = if (isDragHandleTouch) 70L else 240L

                                            var stage2Active = false
                                            var stage2GrabRootPos = downRootPos
                                            var stage2MoveStarted = false
                                            var stage2EffectiveOriginRoot = downRootPos

                                            fun activateRowGrabNow() {
                                                if (stage2Active) return
                                                stage2Active = true
                                                stage2GrabRootPos = latestRootPos
                                                stage2EffectiveOriginRoot = latestRootPos
                                                stage2MoveStarted = false
                                                draggingGroupId = group.id

                                                val curSlotRoot = rowCoords?.positionInRoot() ?: initialSlotRoot
                                                itemPhysicsBody.updateLayoutSlotRoot(
                                                    rootX = curSlotRoot.x,
                                                    rootY = curSlotRoot.y,
                                                    widthPx = rowSizePx.width.toFloat(),
                                                    heightPx = rowSizePx.height.toFloat()
                                                )
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                itemPhysicsBody.activateReorderHoldEmphasisAndGrab(
                                                    touchLocalX = latestLocalPos.x,
                                                    touchLocalY = latestLocalPos.y,
                                                    initialDesiredRootX = curSlotRoot.x,
                                                    initialDesiredRootY = curSlotRoot.y,
                                                    cardWidthPx = rowSizePx.width.toFloat(),
                                                    cardHeightPx = rowSizePx.height.toFloat(),
                                                    context = context,
                                                    cardTag = "DialogGroup(id=${group.id})"
                                                )
                                            }

                                            val holdJob: Job = scope.launch {
                                                delay(holdDelayMs)
                                                activateRowGrabNow()
                                            }

                                            try {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                                    if (change == null || !change.pressed) {
                                                        holdJob.cancel()
                                                        if (stage2Active) {
                                                            change?.consume()
                                                            val curSlotRoot = rowCoords?.positionInRoot() ?: initialSlotRoot
                                                            val desiredSlotRoot = if (stage2MoveStarted) {
                                                                Offset(curSlotRoot.x, initialSlotRoot.y + (latestRootPos.y - stage2EffectiveOriginRoot.y))
                                                            } else {
                                                                curSlotRoot
                                                            }
                                                            val finalSlotY = evaluateVerticalGroupOverlapReorder(
                                                                draggedId = group.id,
                                                                desiredSlotRootPos = desiredSlotRoot,
                                                                cardSizePx = rowSizePx,
                                                                isFinalRelease = true
                                                            )
                                                            val dragTop = desiredSlotRoot.y - listRootOffset.y
                                                            val remY = if (finalSlotY != null) dragTop - finalSlotY.toFloat() else itemPhysicsBody.slotOffsetY
                                                            itemPhysicsBody.releaseGrabToTargetSlot(
                                                                remainingOffsetPxX = 0f,
                                                                remainingOffsetPxY = remY,
                                                                cardWidthPx = rowSizePx.width.toFloat(),
                                                                cardHeightPx = rowSizePx.height.toFloat(),
                                                                context = context,
                                                                cardTag = "DialogGroup(id=${group.id})"
                                                            )
                                                            draggingGroupId = null
                                                        }
                                                        break
                                                    } else {
                                                        latestLocalPos = change.position
                                                        val currentSlotRoot = rowCoords?.positionInRoot() ?: initialSlotRoot
                                                        val newRootPos = currentSlotRoot + change.position
                                                        val deltaRoot = newRootPos - latestRootPos
                                                        latestRootPos = newRootPos

                                                        if (!stage2Active) {
                                                            val dist = (change.position - initialLocalPos).getDistance()
                                                            if (isDragHandleTouch && dist >= moveDeadzonePx) {
                                                                holdJob.cancel()
                                                                activateRowGrabNow()
                                                                change.consume()
                                                            } else if (dist > touchSlopPx) {
                                                                holdJob.cancel()
                                                                break
                                                            }
                                                        } else {
                                                            change.consume()
                                                            if (!stage2MoveStarted) {
                                                                val vecFromGrab = latestRootPos - stage2GrabRootPos
                                                                val distFromStage2 = vecFromGrab.getDistance()
                                                                if (distFromStage2 >= moveDeadzonePx) {
                                                                    stage2MoveStarted = true
                                                                    stage2EffectiveOriginRoot = stage2GrabRootPos + vecFromGrab * (moveDeadzonePx / distFromStage2)
                                                                }
                                                            }
                                                            if (stage2MoveStarted) {
                                                                val desiredSlotRoot = Offset(
                                                                    currentSlotRoot.x,
                                                                    initialSlotRoot.y + (latestRootPos.y - stage2EffectiveOriginRoot.y)
                                                                )
                                                                itemPhysicsBody.updateDragDisplacement(
                                                                    newDesiredRootX = desiredSlotRoot.x,
                                                                    newDesiredRootY = desiredSlotRoot.y,
                                                                    deltaX = 0f,
                                                                    deltaY = deltaRoot.y,
                                                                    cardWidthPx = rowSizePx.width.toFloat(),
                                                                    cardHeightPx = rowSizePx.height.toFloat()
                                                                )
                                                                evaluateVerticalGroupOverlapReorder(
                                                                    draggedId = group.id,
                                                                    desiredSlotRootPos = desiredSlotRoot,
                                                                    cardSizePx = rowSizePx,
                                                                    isFinalRelease = false
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            } catch (e: Exception) {
                                                holdJob.cancel()
                                                if (stage2Active) {
                                                    itemPhysicsBody.releaseGrabToTargetSlot(
                                                        remainingOffsetPxX = 0f,
                                                        remainingOffsetPxY = itemPhysicsBody.slotOffsetY,
                                                        cardWidthPx = rowSizePx.width.toFloat(),
                                                        cardHeightPx = rowSizePx.height.toFloat(),
                                                        context = context,
                                                        cardTag = "DialogGroup(id=${group.id})"
                                                    )
                                                    draggingGroupId = null
                                                }
                                            }
                                        }
                                    }
                                    .clip(RoundedCornerShape(12.dp)),
                                color = if (isDragging) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = if (isDragging) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(24.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            color = color
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Folder,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = "${index + 1}. ${localizeCsat(group.name)}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            enabled = index > 0,
                                            modifier = Modifier.size(32.dp),
                                            onClick = {
                                                val prevGroup = groupList[index - 1]
                                                val h = rowSizePx.height.toFloat().coerceAtLeast(48f)
                                                val w = rowSizePx.width.toFloat().coerceAtLeast(200f)
                                                physicsManager.getOrCreateBody(group.id).triggerSlotShiftTransition(0f, h, w, h, context, "DialogGroup(${group.id})")
                                                physicsManager.getOrCreateBody(prevGroup.id).triggerSlotShiftTransition(0f, -h, w, h, context, "DialogGroup(${prevGroup.id})")
                                                val mutable = groupList.toMutableList()
                                                val temp = mutable[index]
                                                mutable[index] = mutable[index - 1]
                                                mutable[index - 1] = temp
                                                groupList = mutable
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowUpward,
                                                contentDescription = tr("위로 이동", "Move up"),
                                                tint = if (index > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        IconButton(
                                            enabled = index < groupList.size - 1,
                                            modifier = Modifier.size(32.dp),
                                            onClick = {
                                                val nextGroup = groupList[index + 1]
                                                val h = rowSizePx.height.toFloat().coerceAtLeast(48f)
                                                val w = rowSizePx.width.toFloat().coerceAtLeast(200f)
                                                physicsManager.getOrCreateBody(group.id).triggerSlotShiftTransition(0f, -h, w, h, context, "DialogGroup(${group.id})")
                                                physicsManager.getOrCreateBody(nextGroup.id).triggerSlotShiftTransition(0f, h, w, h, context, "DialogGroup(${nextGroup.id})")
                                                val mutable = groupList.toMutableList()
                                                val temp = mutable[index]
                                                mutable[index] = mutable[index + 1]
                                                mutable[index + 1] = temp
                                                groupList = mutable
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ArrowDownward,
                                                contentDescription = tr("아래로 이동", "Move down"),
                                                tint = if (index < groupList.size - 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        Icon(
                                            imageVector = Icons.Default.DragHandle,
                                            contentDescription = tr("드래그하여 순서 변경", "Drag to reorder"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(start = 2.dp)
                                                .size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = groupList.isNotEmpty(),
                onClick = {
                    onConfirm(groupList)
                }
            ) {
                Text(tr("순서 저장", "Save Order"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("취소", "Cancel"))
            }
        }
    )
}
