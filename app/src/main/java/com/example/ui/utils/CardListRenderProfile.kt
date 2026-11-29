package com.example.ui.utils

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 태블릿 모드와 휴대폰 모드의 사운드 일정·그룹 목록 렌더링 및 프리페치(LazyLayoutCacheWindow) 정책을
 * 완전히 분리하여 관리하는 불변 프로파일입니다.
 *
 * 핵심 원칙:
 * 1. 휴대폰 모드([isTabletMode] == false): 기존 동작(1열, 세로 Ahead 200dp / Behind 100dp, 가로 Ahead 240dp / Behind 80dp)을 100% 그대로 유지합니다.
 * 2. 태블릿 모드([isTabletMode] == true): 사이드바를 제외한 실제 콘텐츠 영역의 가용 폭([availableContentWidthDp])과
 *    카드 최소 폭([MIN_SCHEDULE_CARD_WIDTH_DP] = 320dp), 좌우 패딩, 열 간격을 모두 반영해 열 수를 결정하고,
 *    태블릿 전용 캐시 윈도우(세로 Ahead 128dp / Behind 64dp, 가로 그룹 Ahead 200dp / Behind 64dp)를 적용합니다.
 */
@Immutable
data class CardListRenderProfile(
    val isTabletMode: Boolean,
    val columns: Int,
    val aheadDp: Int,
    val behindDp: Int,
    val groupAheadDp: Int,
    val groupBehindDp: Int,
    val availableContentWidthDp: Int
)

object TabletRenderProfileResolver {
    /** 태블릿 판별 기준: 기존 프로젝트 와이드 스크린(사이드바 레이아웃) 진입 기준과 동일하게 600dp 이상 */
    const val TABLET_MODE_MIN_WINDOW_WIDTH_DP = 600

    /** 알람 카드 내부 요소(100dp 데이터 박스 + 16dp 간격 + 시간/스위치/칩 + 좌우 24dp 패딩)가 깨지지 않는 최소 폭 */
    const val MIN_SCHEDULE_CARD_WIDTH_DP = 320

    /** 태블릿 실제 콘텐츠 영역 폭 기반 권장 열 수 임계값 */
    const val TABLET_THREE_COLUMN_MIN_CONTENT_WIDTH_DP = 1050
    const val TABLET_TWO_COLUMN_MIN_CONTENT_WIDTH_DP = 680

    // --- 휴대폰 기존 프리페치 설정 (변경 금지) ---
    const val PHONE_LIST_AHEAD_DP = 200
    const val PHONE_LIST_BEHIND_DP = 100
    const val PHONE_GROUP_AHEAD_DP = 240
    const val PHONE_GROUP_BEHIND_DP = 80

    // --- 태블릿 전용 프리페치 목표 설정 ---
    const val TABLET_LIST_AHEAD_DP = 128
    const val TABLET_LIST_BEHIND_DP = 64
    const val TABLET_GROUP_AHEAD_DP = 200
    const val TABLET_GROUP_BEHIND_DP = 64

    /**
     * 현재 창이 태블릿(와이드 스크린 사이드바) 모드인지 판별합니다.
     * 분할 화면이나 멀티 윈도우에서도 현재 앱 창의 가용 폭(`screenWidthDp >= 600`)을 기준으로 일관되게 판별합니다.
     */
    fun isTabletMode(screenWidthDp: Int): Boolean =
        screenWidthDp >= TABLET_MODE_MIN_WINDOW_WIDTH_DP

    /**
     * 태블릿의 실제 콘텐츠 영역 폭([contentWidthDp]), 좌우 패딩([horizontalPaddingDp]), 카드 간격([cardSpacingDp])을
     * 기준으로 각 카드의 실제 폭이 [minCardWidthDp](320dp) 미만이 되지 않도록 열 수를 계산합니다.
     *
     * - 1,050dp 이상 & 3열 배치 시 개별 카드 폭 >= 320dp -> 3열
     * - 680dp 이상 & 2열 배치 시 개별 카드 폭 >= 320dp -> 2열
     * - 그 외(680dp 미만) -> 1열
     */
    fun resolveTabletColumns(
        contentWidthDp: Int,
        horizontalPaddingDp: Int = 20,
        cardSpacingDp: Int = 24,
        minCardWidthDp: Int = MIN_SCHEDULE_CARD_WIDTH_DP
    ): Int {
        val safeContentWidth = contentWidthDp.coerceAtLeast(0)
        val innerAvailableWidth = (safeContentWidth - horizontalPaddingDp * 2).coerceAtLeast(0)

        if (safeContentWidth >= TABLET_THREE_COLUMN_MIN_CONTENT_WIDTH_DP) {
            val singleCardWidthFor3 = (innerAvailableWidth - cardSpacingDp * 2) / 3
            if (singleCardWidthFor3 >= minCardWidthDp) {
                return 3
            }
        }

        if (safeContentWidth >= TABLET_TWO_COLUMN_MIN_CONTENT_WIDTH_DP) {
            val singleCardWidthFor2 = (innerAvailableWidth - cardSpacingDp) / 2
            if (singleCardWidthFor2 >= minCardWidthDp) {
                return 2
            }
        }

        return 1
    }

    /**
     * 태블릿/휴대폰 모드를 완전히 분리하여 [CardListRenderProfile]을 생성합니다.
     */
    fun resolveProfile(
        isTabletMode: Boolean,
        availableContentWidthDp: Int,
        horizontalPaddingDp: Int = if (isTabletMode) 20 else 18,
        cardSpacingDp: Int = when {
            !isTabletMode -> 20
            availableContentWidthDp >= 850 -> 24
            else -> 22
        }
    ): CardListRenderProfile {
        return if (isTabletMode) {
            val columns = resolveTabletColumns(
                contentWidthDp = availableContentWidthDp,
                horizontalPaddingDp = horizontalPaddingDp,
                cardSpacingDp = cardSpacingDp,
                minCardWidthDp = MIN_SCHEDULE_CARD_WIDTH_DP
            )
            CardListRenderProfile(
                isTabletMode = true,
                columns = columns,
                aheadDp = TABLET_LIST_AHEAD_DP,
                behindDp = TABLET_LIST_BEHIND_DP,
                groupAheadDp = TABLET_GROUP_AHEAD_DP,
                groupBehindDp = TABLET_GROUP_BEHIND_DP,
                availableContentWidthDp = availableContentWidthDp
            )
        } else {
            CardListRenderProfile(
                isTabletMode = false,
                columns = 1,
                aheadDp = PHONE_LIST_AHEAD_DP,
                behindDp = PHONE_LIST_BEHIND_DP,
                groupAheadDp = PHONE_GROUP_AHEAD_DP,
                groupBehindDp = PHONE_GROUP_BEHIND_DP,
                availableContentWidthDp = availableContentWidthDp
            )
        }
    }

    /**
     * 태블릿에서 사이드바 확장/축소 또는 화면 회전으로 인해 열 수([oldColumns] -> [newColumns])가 변경될 때,
     * 사용자가 보고 있던 기준 카드의 선형 인덱스([anchorItemLinearIndex])가 새로운 열 배치에서도
     * 동일한 행에 위치하도록 목표 LazyColumn 행 인덱스를 계산합니다.
     *
     * @param headerItemCount 일정 행 이전에 배치된 고정 헤더 아이템 수 (`header_top_fixed`, `groups_row`(선택), `alarm_section_header`, `group_header`)
     * @param anchorItemLinearIndex 첫 번째 가시 일정 카드의 0-기반 선형 인덱스
     * @param newColumns 변경된 열 수 (1..3)
     */
    fun computeRestoredLazyRowIndex(
        headerItemCount: Int,
        anchorItemLinearIndex: Int,
        newColumns: Int
    ): Int {
        val safeCols = newColumns.coerceAtLeast(1)
        val safeLinearIdx = anchorItemLinearIndex.coerceAtLeast(0)
        return headerItemCount.coerceAtLeast(0) + (safeLinearIdx / safeCols)
    }
}

val CardListRenderProfile.ahead: Dp get() = aheadDp.dp
val CardListRenderProfile.behind: Dp get() = behindDp.dp
val CardListRenderProfile.groupAhead: Dp get() = groupAheadDp.dp
val CardListRenderProfile.groupBehind: Dp get() = groupBehindDp.dp
