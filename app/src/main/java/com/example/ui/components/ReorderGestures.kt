package com.example.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * 1.5초(1,500ms) 롱프레스 후 실시간 터치 추종 및 순서 재정렬 제스처 감지기
 * - 1.5초 이내 터치 이동이 Touch Slop 초과 시 롱프레스 취소 (일반 리스트 스크롤 양보)
 * - 1.5초 이내 손을 떼면 onTap 호출 (일반 클릭)
 * - 1.5초 유지 성공 시 햅틱 피드백과 함께 onLongPressStart(initialTouchY) 호출
 * - 이후 터치 이동을 PointerEventPass.Initial에서 consume하여 상위 스크롤/사이드바 간섭을 차단하고
 *   실시간 (deltaY, touchY)를 전달하여 인접 카드 50% 교체 판정 지원
 */
suspend fun PointerInputScope.detectCardLongPressAndDrag(
    longPressTimeoutMillis: Long = 1500L,
    enableHaptic: Boolean = true,
    haptic: HapticFeedback? = null,
    onPressStart: (() -> Unit)? = null,
    onPressRelease: (() -> Unit)? = null,
    onTap: () -> Unit = {},
    onLongPressStart: (touchY: Float) -> Unit = {},
    onDrag: (deltaY: Float, touchY: Float) -> Unit = { _, _ -> },
    onDragEnd: () -> Unit = {},
    onDragCancel: () -> Unit = {}
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onPressStart?.invoke()
        var lastPos = down.position
        val initialPos = down.position
        val touchSlop = viewConfiguration.touchSlop
        var isTapConfirmed = false

        val longPressSuccess = try {
            withTimeout(longPressTimeoutMillis) {
                var currentPointer = down
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.find { it.id == currentPointer.id }
                        ?: event.changes.firstOrNull { it.pressed }
                        ?: break
                    if (!change.pressed) {
                        val dist = (change.position - initialPos).getDistance()
                        if (dist <= touchSlop) {
                            isTapConfirmed = true
                        }
                        return@withTimeout false
                    }
                    val dist = (change.position - initialPos).getDistance()
                    if (dist > touchSlop) {
                        return@withTimeout false
                    }
                    currentPointer = change
                    lastPos = change.position
                }
                false
            }
        } catch (e: TimeoutCancellationException) {
            true
        }

        if (isTapConfirmed) {
            onPressRelease?.invoke()
            onTap()
        } else if (longPressSuccess) {
            if (enableHaptic) haptic?.performHapticFeedback(HapticFeedbackType.LongPress)
            down.consume()
            onLongPressStart(initialPos.y)

            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull { it.pressed }
                    if (change != null && change.pressed) {
                        val currentPos = change.position
                        val deltaY = currentPos.y - lastPos.y
                        change.consume()
                        onDrag(deltaY, currentPos.y)
                        lastPos = currentPos
                    }
                } while (event.changes.any { it.pressed })
                onPressRelease?.invoke()
                onDragEnd()
            } catch (e: Exception) {
                onPressRelease?.invoke()
                onDragCancel()
            }
        } else {
            onPressRelease?.invoke()
        }
    }
}
