package com.example.ui.screens.timer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.clothLiftElement
import com.example.ui.theme.ClothTier

val CsatMontserrat = FontFamily(
    Font(R.font.montserrat, FontWeight.Normal),
    Font(R.font.montserrat, FontWeight.Medium),
    Font(R.font.montserrat, FontWeight.SemiBold),
    Font(R.font.montserrat, FontWeight.Bold)
)

val CsatOutfit = FontFamily(
    Font(R.font.outfit, FontWeight.Light),
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold)
)

val CsatNotoSerifKr = FontFamily(
    Font(R.font.noto_serif_kr, FontWeight.Light),
    Font(R.font.noto_serif_kr, FontWeight.Normal),
    Font(R.font.noto_serif_kr, FontWeight.Medium),
    Font(R.font.noto_serif_kr, FontWeight.SemiBold)
)

/**
 * HTML CSS 반응형 브레이크포인트 1:1 매칭 4단계 폼팩터 분류:
 * - NARROW_PHONE: <=358dp 또는 커버 스크린 세로 비율(<=420dp && aspect <= 0.44)
 * - COMPACT_PHONE: 일반 스마트폰 (<640dp)
 * - FOLDABLE_INNER: 폴더블 내부 펼침 화면 / 소형 태블릿 (640dp..839dp)
 * - TABLET_WIDE: 태블릿 / 가로 폴더블 (>=840dp)
 */
enum class CsatFormFactor {
    NARROW_PHONE,
    COMPACT_PHONE,
    FOLDABLE_INNER,
    TABLET_WIDE
}

data class CsatAdaptiveMetrics(
    val formFactor: CsatFormFactor,
    val maxWidthDp: Dp,
    val maxHeightDp: Dp,
    val useHorizontalListDetailMenu: Boolean, // >640dp (HTML @media (max-width:640px))
    val useRightTimetablePanel: Boolean,      // >=720dp (HTML @media (max-width:719px) & computeTargetLayout w>=720)
    val useHorizontalStepper: Boolean,        // >680dp (HTML @media (max-width:680px))
    val useTwoColAreaGrid: Boolean,           // >760dp (HTML @media (max-width:760px))
    val useWideStep3Cards: Boolean,           // >960dp (HTML @media (max-width:960px))
    val useTopArcRunAux: Boolean,             // <=358dp, <=420dp & ratio<=0.44, 또는 좌우 386dp 미달 시 상단 아치
    val useStackedFooter: Boolean,            // <=400dp 좁은 화면에서 푸터 정렬
    val hideLabDividers: Boolean,             // <=400dp (HTML @media (max-width:400px))
    val topEdgePadDp: Dp,                     // >=720dp: 18dp, <720dp: 14dp (HTML #topLeftMenu/#topRightMenu)
    val sideEdgePadDp: Dp,                    // >=720dp: 18dp, <720dp: 12dp
    val topCircleBtnDp: Dp,                   // >=720dp: 44dp, <720dp: 40dp
    val fullscreenBtnDp: Dp,                  // >=720dp: 38dp, <720dp: 36dp
    val playbackBtnDp: Dp,                    // >=720dp: 44dp, <720dp: 40dp
    val drawerCardWidthDp: Dp,                // HTML .drawer-card-panel width: 280px, max: 100vw-44px
    val timetableWideWidthDp: Dp,             // HTML min(410px, max(320px, 34vw))
    val mobileSheetFraction: Float,
    val mobileSheetHeightDp: Dp               // HTML clamp(round(h * 0.42), 220, 360)
) {
    val isWide: Boolean get() = maxWidthDp >= 720.dp
    val isCompactMobileChrome: Boolean get() = maxWidthDp < 720.dp
    val isCompactBuilder: Boolean get() = maxWidthDp <= 680.dp
    val isTablet: Boolean get() = formFactor == CsatFormFactor.TABLET_WIDE

    companion object {
        fun from(maxWidth: Dp, maxHeight: Dp): CsatAdaptiveMetrics {
            val aspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 0.5f
            val isNarrow = maxWidth <= 358.dp || (maxWidth <= 420.dp && aspect <= 0.44f)
            val formFactor = when {
                maxWidth >= 840.dp -> CsatFormFactor.TABLET_WIDE
                maxWidth >= 640.dp -> CsatFormFactor.FOLDABLE_INNER
                isNarrow -> CsatFormFactor.NARROW_PHONE
                else -> CsatFormFactor.COMPACT_PHONE
            }
            val compactChrome = maxWidth < 720.dp
            val drawerCardW = (maxWidth - 44.dp).coerceIn(220.dp, 280.dp)
            val rightPanelW = (maxWidth * 0.34f).coerceIn(320.dp, 410.dp)
            val sheetH = (maxHeight * 0.42f).coerceIn(220.dp, 360.dp)
            val mobileSheetFrac = if (maxHeight.value > 0f) sheetH.value / maxHeight.value else 0.42f

            return CsatAdaptiveMetrics(
                formFactor = formFactor,
                maxWidthDp = maxWidth,
                maxHeightDp = maxHeight,
                useHorizontalListDetailMenu = maxWidth > 640.dp,
                useRightTimetablePanel = maxWidth >= 720.dp,
                useHorizontalStepper = maxWidth > 680.dp,
                useTwoColAreaGrid = maxWidth > 760.dp,
                useWideStep3Cards = maxWidth > 960.dp,
                useTopArcRunAux = isNarrow || maxWidth < 390.dp,
                useStackedFooter = maxWidth <= 400.dp,
                hideLabDividers = maxWidth <= 400.dp,
                topEdgePadDp = if (compactChrome) 14.dp else 18.dp,
                sideEdgePadDp = if (compactChrome) 12.dp else 18.dp,
                topCircleBtnDp = if (compactChrome) 40.dp else 44.dp,
                fullscreenBtnDp = if (compactChrome) 36.dp else 38.dp,
                playbackBtnDp = if (compactChrome) 40.dp else 44.dp,
                drawerCardWidthDp = drawerCardW,
                timetableWideWidthDp = rightPanelW,
                mobileSheetFraction = mobileSheetFrac,
                mobileSheetHeightDp = sheetH
            )
        }
    }
}

/**
 * HTML CSS 변수(--stage, --ink, --glass-fill, --glass-rim, --toll-*) 1:1 매칭 팔레트.
 * 라이트 / 다크 / 세피아 각각의 투명도·하이라이트·RIM·텍스트 대비를 정확히 분리합니다.
 */
data class CsatVisualPalette(
    val isDark: Boolean,
    val isSepia: Boolean,
    // Stage & Typography (--stage, --ink, --btn, --toll-ink, --toll-ink-2, --toll-muted)
    val stageBg: Color,
    val ink: Color,
    val btnInk: Color,
    val tollInk: Color,
    val tollInk2: Color,
    val tollMuted: Color,
    val divider: Color,
    val dividerSoft: Color,
    // Clock dial (--tick-major, --tick-minor, --min-hand, --sec-hand)
    val tickMajor: Color,
    val tickMinor: Color,
    val minuteHand: Color,
    val secondHand: Color,
    val hourStops: List<Color>,
    val hourInnerShadow: Color,
    // Stage floating Liquid Glass (.lg-btn, .drawer-card-panel, .bookmark-drawer-card, .pill-group-row)
    val glassFill: Color,
    val glassRim: Color,
    val btnRim: Color,
    val btnRimActive: Color,
    val stageGlassTop: Color,
    val stageGlassMid: Color,
    val stageGlassBottom: Color,
    val stageGlassRim: Color,
    val stageGlassTopHighlight: Color,
    val stageGlassBottomLip: Color,
    val stageShadow: Color,
    // Builder Modal (.toll-dialog) & Step 1-3 translucent cards
    val modalBackdrop: Color,
    val infoModalScrim: Color,
    val modalBgTop: Color,
    val modalBgBottom: Color,
    val modalRim: Color,
    val modalShadow: Color,
    val quickLineFill: Color,
    val quickLineRim: Color,
    val modalCardFill: Color,
    val modalCardGradientTop: Color,
    val modalCardGradientBottom: Color,
    val modalNestedBoxFill: Color,
    val modalCardRim: Color,
    val areaCardFill: Color,
    val areaCardRim: Color,
    // Step 2 stage-row pills
    val stageRowFill: Color,
    val stageRowSelectedFill: Color,
    // Step 3 alarm-card & interval-row
    val alarmCardFill: Color,
    val alarmCardRim: Color,
    val intervalRowStart: Color,
    val intervalRowEnd: Color,
    val intervalRowBorder: Color,
    val intervalRowLeftStripe: Color,
    // Builder controls (.chip, .footer-btn, .icon-button, .nudge, .preview-btn, .stage-type-chip, .custom-time-trigger)
    val controlTop: Color,
    val controlBottom: Color,
    val controlInk: Color,
    val controlRim: Color,
    val controlShadow: Color,
    val controlActiveBg: Color,
    val controlActiveInk: Color,
    val controlActiveRim: Color,
    // Builder stepper tabs (.builder-step-tab)
    val stepTabInactiveBg: Color,
    val stepTabInactiveInk: Color,
    val stepTabActiveBg: Color,
    val stepTabActiveInk: Color,
    // Builder Save CTA (.lg-pill-cta-wrap.is-save)
    val ctaSaveBg: Color,
    val ctaSaveInk: Color,
    // Modal inputs (.bookmark-modal-input, .builder-search-input, .builder-select-sm, .time-input, .interval-input)
    val inputFill: Color,
    val inputRim: Color,
    // Badges (stepper numbers, alarm index numbers)
    val badgeActiveBg: Color,
    val badgeActiveFg: Color,
    val badgeInactiveBg: Color,
    val badgeInactiveFg: Color,
    // Step 1 subj checkbox (.subj-check-label input)
    val subjChkUncheckedBg: Color,
    val subjChkUncheckedBorder: Color,
    val subjChkCheckedBg: Color,
    val subjChkCheckedFg: Color,
    // Step 2 area/stage checkbox (.stage-row / .area-check input)
    val checkboxUncheckedBg: Color,
    val checkboxUncheckedBorder: Color,
    val checkboxCheckedBg: Color,
    val checkboxCheckFg: Color,
    // Custom glass slider (.vol-slider-wrap input[type=range])
    val sliderTrackFill: Color,
    val sliderTrackRest: Color,
    val sliderThumbTop: Color,
    val sliderThumbBottom: Color,
    val sliderThumbRim: Color,
    // Timetable active row (.rt-item-btn / .is-current)
    val rtItemFillStart: Color,
    val rtItemFillEnd: Color,
    val rtCurrentStart: Color,
    val rtCurrentMid: Color,
    val rtCurrentEnd: Color,
    val rtCurrentIndexTop: Color,
    val rtCurrentIndexBottom: Color,
    val rtCurrentIndexFg: Color,
    val rtIndexBg: Color,
    val rtIndexFg: Color,
    val timetablePrimaryBtnBg: Color,
    val timetablePrimaryBtnFg: Color,
    // Info modal (#modalCard) & Time Popover
    val infoModalBgTop: Color,
    val infoModalBgBottom: Color,
    val infoModalBorder: Color,
    val infoModalSurface: Color,
    val popoverBg: Color,
    val popoverBorder: Color,
    // Semantic (amber warning & muted coral danger)
    val warnInk: Color,
    val warnBg: Color,
    val warnBorder: Color,
    val dangerInk: Color,
    val mutedPillBg: Color,
    val mutedPillBorder: Color,
    val mutedPillInk: Color
)

object CsatPalettes {
    val Light = CsatVisualPalette(
        isDark = false,
        isSepia = false,
        stageBg = Color(0xFFFFFFFF),
        ink = Color(0xFF1A1A1A),
        btnInk = Color(0xFF252832),
        tollInk = Color(0xFF1C1C1D),
        tollInk2 = Color(0xFF444446),
        tollMuted = Color(0xFF717174),
        divider = Color(0x1A181819),      // --toll-line: rgba(24,24,25,.10)
        dividerSoft = Color(0x12181819),  // --toll-line-soft: rgba(24,24,25,.07)
        tickMajor = Color(0xFF5A5A5A),
        tickMinor = Color(0xFFA9A9A9),
        minuteHand = Color(0xFF171717),
        secondHand = Color(0xFF616161),
        hourStops = listOf(Color(0xFFB3308F), Color(0xFFD9568A), Color(0xFFF6AC5E)),
        hourInnerShadow = Color(0x993A0828),
        // ClothLift stage surfaces (불투명 매트 패브릭 표면, 글래스 테두리·하이라이트 미사용)
        glassFill = Color(0xFFFFFFFF),
        glassRim = Color.Transparent,
        btnRim = Color.Transparent,
        btnRimActive = Color.Transparent,
        stageGlassTop = Color(0xFFFFFFFF),
        stageGlassMid = Color(0xFFFFFFFF),
        stageGlassBottom = Color(0xFFFFFFFF),
        stageGlassRim = Color.Transparent,
        stageGlassTopHighlight = Color.Transparent,
        stageGlassBottomLip = Color.Transparent,
        stageShadow = Color(0x14232B3A),
        // Builder dialog backdrop scrim
        modalBackdrop = Color(0x260F1014),
        infoModalScrim = Color(0x520F0F12),
        // ClothLift Modal shell & inner hierarchy (Light)
        modalBgTop = Color(0xFFF3F4F6),
        modalBgBottom = Color(0xFFF3F4F6),
        modalRim = Color.Transparent,
        modalShadow = Color(0x18232B3A),
        quickLineFill = Color(0xFFFFFFFF),
        quickLineRim = Color.Transparent,
        modalCardFill = Color(0xFFFFFFFF),
        modalCardGradientTop = Color.Transparent,
        modalCardGradientBottom = Color.Transparent,
        modalNestedBoxFill = Color(0xFFEFF0F3),
        modalCardRim = Color.Transparent,
        areaCardFill = Color(0xFFFFFFFF),
        areaCardRim = Color.Transparent,
        // Step 2 .stage-row pills
        stageRowFill = Color(0xFFF1F2F5),
        stageRowSelectedFill = Color(0xFFE0E2E8),
        // Step 3 .alarm-card & .interval-row
        alarmCardFill = Color(0xFFFFFFFF),
        alarmCardRim = Color.Transparent,
        intervalRowStart = Color(0xFFECEEF2),
        intervalRowEnd = Color(0xFFECEEF2),
        intervalRowBorder = Color.Transparent,
        intervalRowLeftStripe = Color(0x57505052),
        // ClothLift controls & pills
        controlTop = Color(0xFFECEEF2),
        controlBottom = Color(0xFFECEEF2),
        controlInk = Color(0xFF1C1D20),
        controlRim = Color.Transparent,
        controlShadow = Color(0x14000000),
        controlActiveBg = Color(0xFF222327),
        controlActiveInk = Color(0xFFFFFFFF),
        controlActiveRim = Color.Transparent,
        // Stepper tabs
        stepTabInactiveBg = Color(0xFFE8EAEE),
        stepTabInactiveInk = Color(0xFF3A3B3F),
        stepTabActiveBg = Color(0xFF222327),
        stepTabActiveInk = Color(0xFFFFFFFF),
        // Save CTA
        ctaSaveBg = Color(0xFF222327),
        ctaSaveInk = Color(0xFFFFFFFF),
        // Inputs (recessed cloth well)
        inputFill = Color(0xFFECEEF2),
        inputRim = Color.Transparent,
        // Badges
        badgeActiveBg = Color(0xFFFFFFFF),
        badgeActiveFg = Color(0xFF1C1D20),
        badgeInactiveBg = Color(0x1F3C3E44),
        badgeInactiveFg = Color(0xE0242529),
        // Step 1 checkboxes
        subjChkUncheckedBg = Color(0xFFE4E6EB),
        subjChkUncheckedBorder = Color(0x668C9099),
        subjChkCheckedBg = Color(0xFF242529),
        subjChkCheckedFg = Color(0xFFFFFFFF),
        // Step 2 checkboxes
        checkboxUncheckedBg = Color(0xFFFFFFFF),
        checkboxUncheckedBorder = Color(0x57444448),
        checkboxCheckedBg = Color(0xFF242529),
        checkboxCheckFg = Color(0xFFFFFFFF),
        // Sliders
        sliderTrackFill = Color(0xFF242529),
        sliderTrackRest = Color(0x291C1C1E),
        sliderThumbTop = Color(0xFFFFFFFF),
        sliderThumbBottom = Color(0xFFF3F4F6),
        sliderThumbRim = Color.Transparent,
        // Timetable
        rtItemFillStart = Color(0xFFFFFFFF),
        rtItemFillEnd = Color(0xFFFFFFFF),
        rtCurrentStart = Color(0xFFECEEF2),
        rtCurrentMid = Color(0xFFECEEF2),
        rtCurrentEnd = Color(0xFFECEEF2),
        rtCurrentIndexTop = Color(0xFF242529),
        rtCurrentIndexBottom = Color(0xFF242529),
        rtCurrentIndexFg = Color(0xFFFFFFFF),
        rtIndexBg = Color(0xFFECEEF2),
        rtIndexFg = Color(0xFF444446),
        timetablePrimaryBtnBg = Color(0xFF242425),
        timetablePrimaryBtnFg = Color(0xFFFFFFFF),
        // Info modal & Popover
        infoModalBgTop = Color(0xFFF5F6F8),
        infoModalBgBottom = Color(0xFFF5F6F8),
        infoModalBorder = Color.Transparent,
        infoModalSurface = Color(0x0E000000),
        popoverBg = Color(0xFFF6F7F9),
        popoverBorder = Color.Transparent,
        // Semantic
        warnInk = Color(0xFF9A5B13),
        warnBg = Color(0x24D6B27E),
        warnBorder = Color.Transparent,
        dangerInk = Color(0xFFCF3434),
        mutedPillBg = Color(0x24D66E6E),
        mutedPillBorder = Color.Transparent,
        mutedPillInk = Color(0xFFB53B3B)
    )

    val Dark = CsatVisualPalette(
        isDark = true,
        isSepia = false,
        stageBg = Color(0xFF121212),
        ink = Color(0xFFF1F1F1),
        btnInk = Color(0xFFF1F1F1),
        tollInk = Color(0xFFF1F1F1),
        tollInk2 = Color(0xFFD2D2D2),
        tollMuted = Color(0xFF9F9F9F),
        divider = Color(0x1CFFFFFF),
        dividerSoft = Color(0x13FFFFFF),
        tickMajor = Color(0xFFD6D6D6),
        tickMinor = Color(0xFF636363),
        minuteHand = Color(0xFFF1F1F1),
        secondHand = Color(0xFF616161),
        hourStops = listOf(Color(0xFF3A4BA8), Color(0xFF583D96), Color(0xFF1F856B)),
        hourInnerShadow = Color(0xA6091026),
        // ClothLift stage surfaces (Dark matte cloth)
        glassFill = Color(0xFF1E1F23),
        glassRim = Color.Transparent,
        btnRim = Color.Transparent,
        btnRimActive = Color.Transparent,
        stageGlassTop = Color(0xFF1E1F23),
        stageGlassMid = Color(0xFF1E1F23),
        stageGlassBottom = Color(0xFF1E1F23),
        stageGlassRim = Color.Transparent,
        stageGlassTopHighlight = Color.Transparent,
        stageGlassBottomLip = Color.Transparent,
        stageShadow = Color(0x3D000000),
        modalBackdrop = Color(0x52000000),
        infoModalScrim = Color(0x66000000),
        // ClothLift Modal shell & inner hierarchy (Dark)
        modalBgTop = Color(0xFF16171A),
        modalBgBottom = Color(0xFF16171A),
        modalRim = Color.Transparent,
        modalShadow = Color(0x66000000),
        quickLineFill = Color(0xFF222328),
        quickLineRim = Color.Transparent,
        modalCardFill = Color(0xFF222328),
        modalCardGradientTop = Color.Transparent,
        modalCardGradientBottom = Color.Transparent,
        modalNestedBoxFill = Color(0xFF1B1C20),
        modalCardRim = Color.Transparent,
        areaCardFill = Color(0xFF222328),
        areaCardRim = Color.Transparent,
        // Dark Step 2 .stage-row
        stageRowFill = Color(0xFF1C1D22),
        stageRowSelectedFill = Color(0xFF32343B),
        // Dark Step 3 .alarm-card & .interval-row
        alarmCardFill = Color(0xFF222328),
        alarmCardRim = Color.Transparent,
        intervalRowStart = Color(0xFF1C1D22),
        intervalRowEnd = Color(0xFF1C1D22),
        intervalRowBorder = Color.Transparent,
        intervalRowLeftStripe = Color(0x52FFFFFF),
        // Dark ClothLift neutral controls (matte charcoal pill + crisp light ink; active inverts to bright cloth)
        controlTop = Color(0xFF2E3036),
        controlBottom = Color(0xFF2E3036),
        controlInk = Color(0xFFF1F2F5),
        controlRim = Color.Transparent,
        controlShadow = Color(0x4D000000),
        controlActiveBg = Color(0xFFE6E8EC),
        controlActiveInk = Color(0xFF141518),
        controlActiveRim = Color.Transparent,
        // Dark stepper tabs
        stepTabInactiveBg = Color(0xFF232429),
        stepTabInactiveInk = Color(0xFFC8CACF),
        stepTabActiveBg = Color(0xFFE6E8EC),
        stepTabActiveInk = Color(0xFF141518),
        ctaSaveBg = Color(0xFFE6E8EC),
        ctaSaveInk = Color(0xFF141518),
        // Dark inputs (recessed cloth well)
        inputFill = Color(0xFF191A1E),
        inputRim = Color.Transparent,
        // Dark badges
        badgeActiveBg = Color(0xFF18191D),
        badgeActiveFg = Color(0xFFF6F7F9),
        badgeInactiveBg = Color(0xFF34363D),
        badgeInactiveFg = Color(0xFFE4E6EB),
        // Dark Step 1 checkboxes
        subjChkUncheckedBg = Color(0xFF2E3036),
        subjChkUncheckedBorder = Color(0x66FFFFFF),
        subjChkCheckedBg = Color(0xFFE6E8EC),
        subjChkCheckedFg = Color(0xFF141518),
        // Dark Step 2 checkboxes
        checkboxUncheckedBg = Color(0xFF2A2C32),
        checkboxUncheckedBorder = Color(0x47FFFFFF),
        checkboxCheckedBg = Color(0xFFEAECEF),
        checkboxCheckFg = Color(0xFF16171A),
        // Sliders
        sliderTrackFill = Color(0xFFEAECEF),
        sliderTrackRest = Color(0x2EFFFFFF),
        sliderThumbTop = Color(0xFFF5F6F8),
        sliderThumbBottom = Color(0xFFE6E8EC),
        sliderThumbRim = Color.Transparent,
        // Timetable
        rtItemFillStart = Color(0xFF222328),
        rtItemFillEnd = Color(0xFF222328),
        rtCurrentStart = Color(0xFF32343B),
        rtCurrentMid = Color(0xFF32343B),
        rtCurrentEnd = Color(0xFF32343B),
        rtCurrentIndexTop = Color(0xFFEAECEF),
        rtCurrentIndexBottom = Color(0xFFEAECEF),
        rtCurrentIndexFg = Color(0xFF151619),
        rtIndexBg = Color(0xFF2E3036),
        rtIndexFg = Color(0xFFD2D2D2),
        timetablePrimaryBtnBg = Color(0xFFF0F0F0),
        timetablePrimaryBtnFg = Color(0xFF171717),
        infoModalBgTop = Color(0xFF18191D),
        infoModalBgBottom = Color(0xFF18191D),
        infoModalBorder = Color.Transparent,
        infoModalSurface = Color(0x14FFFFFF),
        popoverBg = Color(0xFF1E1F24),
        popoverBorder = Color.Transparent,
        warnInk = Color(0xFFD6B27E),
        warnBg = Color(0x24D6B27E),
        warnBorder = Color.Transparent,
        dangerInk = Color(0xFFFF8B8B),
        mutedPillBg = Color(0x29D66E6E),
        mutedPillBorder = Color.Transparent,
        mutedPillInk = Color(0xFFEB9B9B)
    )

    val Sepia = CsatVisualPalette(
        isDark = false,
        isSepia = true,
        stageBg = Color(0xFFE6DCC8),
        ink = Color(0xFF36291E),
        btnInk = Color(0xFF36291E),
        tollInk = Color(0xFF2C2117),
        tollInk2 = Color(0xFF4E3D2E),
        tollMuted = Color(0xFF786452),
        divider = Color(0x1F36291E),
        dividerSoft = Color(0x1436291E),
        tickMajor = Color(0xFF5C4938),
        tickMinor = Color(0xFF9C8873),
        minuteHand = Color(0xFF2B1F16),
        secondHand = Color(0xFF616161),
        hourStops = listOf(Color(0xFFB3308F), Color(0xFFD9568A), Color(0xFFF6AC5E)),
        hourInnerShadow = Color(0x993A0828),
        glassFill = Color(0xFFF5EDE0),
        glassRim = Color.Transparent,
        btnRim = Color.Transparent,
        btnRimActive = Color.Transparent,
        stageGlassTop = Color(0xFFF5EDE0),
        stageGlassMid = Color(0xFFF5EDE0),
        stageGlassBottom = Color(0xFFF5EDE0),
        stageGlassRim = Color.Transparent,
        stageGlassTopHighlight = Color.Transparent,
        stageGlassBottomLip = Color.Transparent,
        stageShadow = Color(0x1736291E),
        modalBackdrop = Color(0x262C2117),
        infoModalScrim = Color(0x521C140C),
        modalBgTop = Color(0xFFEDE4D4),
        modalBgBottom = Color(0xFFEDE4D4),
        modalRim = Color.Transparent,
        modalShadow = Color(0x1F36291E),
        quickLineFill = Color(0xFFF8F1E4),
        quickLineRim = Color.Transparent,
        modalCardFill = Color(0xFFF8F1E4),
        modalCardGradientTop = Color.Transparent,
        modalCardGradientBottom = Color.Transparent,
        modalNestedBoxFill = Color(0xFFE9DFCD),
        modalCardRim = Color.Transparent,
        areaCardFill = Color(0xFFF8F1E4),
        areaCardRim = Color.Transparent,
        stageRowFill = Color(0xFFECE2D0),
        stageRowSelectedFill = Color(0xFFDDD1BC),
        alarmCardFill = Color(0xFFF8F1E4),
        alarmCardRim = Color.Transparent,
        intervalRowStart = Color(0xFFE9DFCE),
        intervalRowEnd = Color(0xFFE9DFCE),
        intervalRowBorder = Color.Transparent,
        intervalRowLeftStripe = Color(0x5736291E),
        controlTop = Color(0xFFE6DAC6),
        controlBottom = Color(0xFFE6DAC6),
        controlInk = Color(0xFF2C2117),
        controlRim = Color.Transparent,
        controlShadow = Color(0x172A1F15),
        controlActiveBg = Color(0xFF36291E),
        controlActiveInk = Color(0xFFFFFBF4),
        controlActiveRim = Color.Transparent,
        stepTabInactiveBg = Color(0xFFE5D9C5),
        stepTabInactiveInk = Color(0xFF4E3D2E),
        stepTabActiveBg = Color(0xFF36291E),
        stepTabActiveInk = Color(0xFFFFFBF4),
        ctaSaveBg = Color(0xFF36291E),
        ctaSaveInk = Color(0xFFFFFBF4),
        inputFill = Color(0xFFE9DFCD),
        inputRim = Color.Transparent,
        badgeActiveBg = Color(0xFFFFFBF4),
        badgeActiveFg = Color(0xFF2C2117),
        badgeInactiveBg = Color(0x2236291E),
        badgeInactiveFg = Color(0xFF36291E),
        subjChkUncheckedBg = Color(0xFFE2D6C1),
        subjChkUncheckedBorder = Color(0x66786452),
        subjChkCheckedBg = Color(0xFF36291E),
        subjChkCheckedFg = Color(0xFFFFFDF9),
        checkboxUncheckedBg = Color(0xFFFAF4E8),
        checkboxUncheckedBorder = Color(0x5736291E),
        checkboxCheckedBg = Color(0xFF36291E),
        checkboxCheckFg = Color(0xFFFFFDF9),
        sliderTrackFill = Color(0xFF36291E),
        sliderTrackRest = Color(0x2936291E),
        sliderThumbTop = Color(0xFFFFFBF4),
        sliderThumbBottom = Color(0xFFF5EDE0),
        sliderThumbRim = Color.Transparent,
        rtItemFillStart = Color(0xFFF8F1E4),
        rtItemFillEnd = Color(0xFFF8F1E4),
        rtCurrentStart = Color(0xFFE4D8C3),
        rtCurrentMid = Color(0xFFE4D8C3),
        rtCurrentEnd = Color(0xFFE4D8C3),
        rtCurrentIndexTop = Color(0xFF36291E),
        rtCurrentIndexBottom = Color(0xFF36291E),
        rtCurrentIndexFg = Color(0xFFFFFBF4),
        rtIndexBg = Color(0xFFE6DAC6),
        rtIndexFg = Color(0xFF4E3D2E),
        timetablePrimaryBtnBg = Color(0xFF36291E),
        timetablePrimaryBtnFg = Color(0xFFFFFBF4),
        infoModalBgTop = Color(0xFFF2E9D9),
        infoModalBgBottom = Color(0xFFF2E9D9),
        infoModalBorder = Color.Transparent,
        infoModalSurface = Color(0x1236291E),
        popoverBg = Color(0xFFF4ECDE),
        popoverBorder = Color.Transparent,
        warnInk = Color(0xFF9A5B13),
        warnBg = Color(0x26D6B27E),
        warnBorder = Color.Transparent,
        dangerInk = Color(0xFFCF3434),
        mutedPillBg = Color(0x24D66E6E),
        mutedPillBorder = Color.Transparent,
        mutedPillInk = Color(0xFFA83333)
    )

    fun resolve(pref: CsatThemePref, systemIsDark: Boolean): CsatVisualPalette {
        return when (pref) {
            CsatThemePref.LIGHT -> Light
            CsatThemePref.DARK -> Dark
            CsatThemePref.SEPIA -> Sepia
            CsatThemePref.AUTO -> if (systemIsDark) Dark else Light
        }
    }

    /**
     * 예약 설정 및 타종 설정 화면 전용 무채색(검은계열, 흰색계열, 회색 계열) ClothLift 팔레트 생성.
     * 앱 설정의 라이트/다크 모드를 따르되 유채색 및 글래스 테두리를 전혀 사용하지 않고 순수 매트 무채색 계조만 사용합니다.
     */
    fun fromAppSettingsColorScheme(colorScheme: androidx.compose.material3.ColorScheme): CsatVisualPalette {
        val lum = (0.2126f * colorScheme.surface.red) + (0.7152f * colorScheme.surface.green) + (0.0722f * colorScheme.surface.blue)
        val isDark = lum < 0.5f
        return if (isDark) {
            Dark.copy(
                stageBg = Color(0xFF1A1A1C),
                tollInk = Color(0xFFF2F2F2),
                tollInk2 = Color(0xFFD4D4D4),
                tollMuted = Color(0xFF9E9E9E),
                divider = Color(0x22FFFFFF),
                dividerSoft = Color(0x14FFFFFF),
                modalBgTop = Color(0xFF1A1A1C),
                modalBgBottom = Color(0xFF1A1A1C),
                quickLineFill = Color(0xFF252528),
                modalCardFill = Color(0xFF252528),
                modalNestedBoxFill = Color(0xFF1E1E21),
                areaCardFill = Color(0xFF252528),
                stageRowFill = Color(0xFF1F1F22),
                stageRowSelectedFill = Color(0xFF38383C),
                alarmCardFill = Color(0xFF252528),
                intervalRowStart = Color(0xFF1F1F22),
                intervalRowEnd = Color(0xFF1F1F22),
                intervalRowLeftStripe = Color(0x80CCCCCC),
                controlTop = Color(0xFF333336),
                controlBottom = Color(0xFF333336),
                controlInk = Color(0xFFF0F0F0),
                controlActiveBg = Color(0xFFE4E4E4),
                controlActiveInk = Color(0xFF141414),
                stepTabInactiveBg = Color(0xFF28282B),
                stepTabInactiveInk = Color(0xFFBDBDBD),
                stepTabActiveBg = Color(0xFFE6E6E6),
                stepTabActiveInk = Color(0xFF141414),
                ctaSaveBg = Color(0xFFEAEAEA),
                ctaSaveInk = Color(0xFF141414),
                inputFill = Color(0xFF1C1C1F),
                badgeActiveBg = Color(0xFF181818),
                badgeActiveFg = Color(0xFFF5F5F5),
                badgeInactiveBg = Color(0xFF3A3A3A),
                badgeInactiveFg = Color(0xFFD8D8D8),
                subjChkUncheckedBg = Color(0xFF333333),
                subjChkUncheckedBorder = Color(0x66FFFFFF),
                subjChkCheckedBg = Color(0xFFE6E6E6),
                subjChkCheckedFg = Color(0xFF141414),
                checkboxUncheckedBg = Color(0xFF2C2C2C),
                checkboxUncheckedBorder = Color(0x55FFFFFF),
                checkboxCheckedBg = Color(0xFFEAEAEA),
                checkboxCheckFg = Color(0xFF141414),
                sliderTrackFill = Color(0xFFE6E6E6),
                sliderTrackRest = Color(0x38FFFFFF),
                popoverBg = Color(0xFF202023),
                warnInk = Color(0xFFD6D6D6),
                warnBg = Color(0x26FFFFFF),
                dangerInk = Color(0xFFD0D0D0),
                mutedPillBg = Color(0x29FFFFFF),
                mutedPillInk = Color(0xFFDADADA)
            )
        } else {
            Light.copy(
                stageBg = Color(0xFFF2F2F4),
                tollInk = Color(0xFF171717),
                tollInk2 = Color(0xFF3D3D3D),
                tollMuted = Color(0xFF707070),
                divider = Color(0x1F000000),
                dividerSoft = Color(0x14000000),
                modalBgTop = Color(0xFFF2F2F4),
                modalBgBottom = Color(0xFFF2F2F4),
                quickLineFill = Color(0xFFFFFFFF),
                modalCardFill = Color(0xFFFFFFFF),
                modalNestedBoxFill = Color(0xFFEFEFF2),
                areaCardFill = Color(0xFFFFFFFF),
                stageRowFill = Color(0xFFF1F1F4),
                stageRowSelectedFill = Color(0xFFDFDFE4),
                alarmCardFill = Color(0xFFFFFFFF),
                intervalRowStart = Color(0xFFECECEF),
                intervalRowEnd = Color(0xFFECECEF),
                intervalRowLeftStripe = Color(0x66333333),
                controlTop = Color(0xFFECECEF),
                controlBottom = Color(0xFFECECEF),
                controlInk = Color(0xFF1C1C1C),
                controlActiveBg = Color(0xFF222222),
                controlActiveInk = Color(0xFFFFFFFF),
                stepTabInactiveBg = Color(0xFFE6E6E9),
                stepTabInactiveInk = Color(0xFF4A4A4A),
                stepTabActiveBg = Color(0xFF222222),
                stepTabActiveInk = Color(0xFFFFFFFF),
                ctaSaveBg = Color(0xFF1F1F1F),
                ctaSaveInk = Color(0xFFFFFFFF),
                inputFill = Color(0xFFECECEF),
                badgeActiveBg = Color(0xFFFFFFFF),
                badgeActiveFg = Color(0xFF171717),
                badgeInactiveBg = Color(0x26000000),
                badgeInactiveFg = Color(0xFF262626),
                subjChkUncheckedBg = Color(0xFFE6E6E6),
                subjChkUncheckedBorder = Color(0x66444444),
                subjChkCheckedBg = Color(0xFF222222),
                subjChkCheckedFg = Color(0xFFFFFFFF),
                checkboxUncheckedBg = Color(0xFFFFFFFF),
                checkboxUncheckedBorder = Color(0x66333333),
                checkboxCheckedBg = Color(0xFF222222),
                checkboxCheckFg = Color(0xFFFFFFFF),
                sliderTrackFill = Color(0xFF222222),
                sliderTrackRest = Color(0x29000000),
                popoverBg = Color(0xFFF7F7F9),
                warnInk = Color(0xFF444444),
                warnBg = Color(0x1F000000),
                dangerInk = Color(0xFF3A3A3A),
                mutedPillBg = Color(0x1F000000),
                mutedPillInk = Color(0xFF333333)
            )
        }
    }
}

enum class CsatGlassTier {
    STAGE_PILL,      // .lg-btn floating directly on stage
    DRAWER_CARD,     // .drawer-card-panel / .bookmark-drawer-card floating directly on stage
    MODAL_SHELL,     // .toll-dialog / #rightTimetablePanel / #playbackSettingsPanel
    MODAL_QUICKLINE, // .quickbar-step .quick-line (light translucent card inside dialog)
    MODAL_CARD,      // .area-card / .alarm-card / .left-tools-panel / .batch-interval-bar
    MODAL_NESTED,    // .subj-auto-box / inner soft wells
    MODAL_CONTROL,   // .chip / .footer-btn / .icon-button / .builder-step-tab (inactive)
    MODAL_ACTIVE,    // active pill / active stage-row
    MODAL_INPUT      // pill text inputs & selects
}

/**
 * ClothLift 엔진 기반 타종 UI 서피스 모디파이어 (기존 Liquid Glass 전면 폐기):
 * - 스페큘러 하이라이트, 반투명 글래스 그라데이션, 1dp 실선 림, NativePaint 드롭 섀도우를 모두 제거하고
 *   순수 ClothLift 멤브레인 에이프런(`clothLiftElement`)과 불투명 매트 패브릭 서피스만으로 입체 계층을 구성합니다.
 */
fun Modifier.csatClothLift(
    palette: CsatVisualPalette,
    tier: CsatGlassTier,
    cornerRadius: Dp = 999.dp,
    clothId: String = "csat_${tier.name}_${cornerRadius.value.toInt()}",
    surfaceOverride: Color? = null,
    liftOverride: Float? = null,
    surfaceAlpha: Float = 1f,
    directLift: Boolean = false,
    isLiftAnimating: Boolean = false
): Modifier {
    val defaultLift: Float
    val defaultSurface: Color

    when (tier) {
        CsatGlassTier.STAGE_PILL -> {
            defaultLift = 0.78f
            defaultSurface = palette.stageGlassTop
        }
        CsatGlassTier.DRAWER_CARD -> {
            defaultLift = ClothTier.LIFT_CARD
            defaultSurface = palette.stageGlassTop
        }
        CsatGlassTier.MODAL_SHELL -> {
            defaultLift = ClothTier.LIFT_CHROME
            defaultSurface = palette.modalBgTop
        }
        CsatGlassTier.MODAL_QUICKLINE -> {
            defaultLift = 0.56f
            defaultSurface = palette.quickLineFill
        }
        CsatGlassTier.MODAL_CARD -> {
            defaultLift = 0.54f
            defaultSurface = palette.modalCardFill
        }
        CsatGlassTier.MODAL_NESTED -> {
            defaultLift = ClothTier.LIFT_ROW
            defaultSurface = palette.modalNestedBoxFill
        }
        CsatGlassTier.MODAL_CONTROL -> {
            defaultLift = 0.44f
            defaultSurface = palette.controlTop
        }
        CsatGlassTier.MODAL_ACTIVE -> {
            defaultLift = 0.56f
            defaultSurface = palette.controlActiveBg
        }
        CsatGlassTier.MODAL_INPUT -> {
            defaultLift = ClothTier.LIFT_ROW
            defaultSurface = palette.inputFill
        }
    }

    val effectiveLift = (liftOverride ?: defaultLift).coerceAtLeast(0f)
    val clampedAlpha = surfaceAlpha.coerceIn(0f, 1f)
    val surfaceColor = surfaceOverride ?: defaultSurface
    val resolvedSurface = if (clampedAlpha < 0.999f) {
        surfaceColor.copy(alpha = surfaceColor.alpha * clampedAlpha)
    } else {
        surfaceColor
    }
    val clipShape = RoundedCornerShape(cornerRadius)
    val clothShape = if (cornerRadius >= 500.dp) {
        ClothLiftShape.Pill
    } else {
        ClothLiftShape.RoundedRect(cornerRadius)
    }
    val shouldMountClothNode = directLift || effectiveLift > 0.001f

    val withCloth = if (shouldMountClothNode) {
        this
            .graphicsLayer {
                clip = false
                compositingStrategy = CompositingStrategy.Auto
            }
            .clothLiftElement(
                id = clothId,
                shape = clothShape,
                lift = effectiveLift,
                darkThemeOverride = palette.isDark,
                clipOutInterior = clampedAlpha >= 0.99f,
                isSizeAnimating = isLiftAnimating,
                directLift = directLift
            )
            .clip(clipShape)
    } else {
        this.clip(clipShape)
    }

    return if (clampedAlpha > 0.001f) {
        withCloth.background(resolvedSurface)
    } else {
        withCloth
    }
}

/**
 * 기존 호출부 호환용 래퍼 — 내부 구현은 글래스를 완전히 폐기하고 [csatClothLift]로 100% 위임합니다.
 */
fun Modifier.csatLiquidGlass(
    palette: CsatVisualPalette,
    tier: CsatGlassTier,
    cornerRadius: Dp = 999.dp,
    clothId: String = "csat_${tier.name}_${cornerRadius.value.toInt()}"
): Modifier = csatClothLift(
    palette = palette,
    tier = tier,
    cornerRadius = cornerRadius,
    clothId = clothId
)

@Composable
fun CsatGlassSurface(
    palette: CsatVisualPalette,
    tier: CsatGlassTier,
    cornerRadius: Dp = 20.dp,
    modifier: Modifier = Modifier,
    clothId: String = "csat_surface_${tier.name}_${cornerRadius.value.toInt()}",
    liftOverride: Float? = null,
    surfaceAlpha: Float = 1f,
    directLift: Boolean = false,
    isLiftAnimating: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.csatClothLift(
            palette = palette,
            tier = tier,
            cornerRadius = cornerRadius,
            clothId = clothId,
            liftOverride = liftOverride,
            surfaceAlpha = surfaceAlpha,
            directLift = directLift,
            isLiftAnimating = isLiftAnimating
        ),
        content = content
    )
}

@Composable
fun CsatGlassCircleButton(
    palette: CsatVisualPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 44.dp,
    tier: CsatGlassTier = CsatGlassTier.STAGE_PILL,
    enabled: Boolean = true,
    clothId: String = "csat_circle_${tier.name}_${sizeDp.value.toInt()}",
    liftOverride: Float? = null,
    surfaceAlpha: Float = 1f,
    directLift: Boolean = false,
    isLiftAnimating: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .size(sizeDp)
            .csatClothLift(
                palette = palette,
                tier = tier,
                cornerRadius = 999.dp,
                clothId = clothId,
                liftOverride = liftOverride,
                surfaceAlpha = surfaceAlpha,
                directLift = directLift,
                isLiftAnimating = isLiftAnimating
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun CsatGlassPillButton(
    palette: CsatVisualPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tier: CsatGlassTier = CsatGlassTier.STAGE_PILL,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 15.dp, vertical = 9.dp),
    clothId: String = "csat_pill_${tier.name}",
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .csatClothLift(
                palette = palette,
                tier = tier,
                cornerRadius = 999.dp,
                clothId = clothId
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * ClothLift 스타일 매트 알약 슬라이더:
 * - 글래스 림·네이티브 드롭 섀도우를 제거하고 매트 패브릭 트랙 + 22dp × 14dp 입체 캡슐 썸으로 구성합니다.
 */
@Composable
fun CsatGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier
) {
    val clamped = value.coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.09f else 1f,
        animationSpec = tween(140),
        label = "sliderThumbScale"
    )

    Box(
        modifier = modifier
            .height(24.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val thumbHalf = 11.dp.toPx()
                    val usable = (widthPx - thumbHalf * 2f).coerceAtLeast(1f)
                    val next = ((offset.x - thumbHalf) / usable).coerceIn(0f, 1f)
                    onValueChange(next)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val thumbHalf = 11.dp.toPx()
                        val usable = (widthPx - thumbHalf * 2f).coerceAtLeast(1f)
                        onValueChange(((offset.x - thumbHalf) / usable).coerceIn(0f, 1f))
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val thumbHalf = 11.dp.toPx()
                        val usable = (widthPx - thumbHalf * 2f).coerceAtLeast(1f)
                        onValueChange(((change.position.x - thumbHalf) / usable).coerceIn(0f, 1f))
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val trackH = 6.dp.toPx()
            val trackR = trackH * 0.5f
            val cy = size.height * 0.5f
            val thumbW = 22.dp.toPx() * thumbScale
            val thumbH = 14.dp.toPx() * thumbScale
            val thumbHalfW = 11.dp.toPx()
            val usableW = (size.width - thumbHalfW * 2f).coerceAtLeast(1f)
            val thumbCx = thumbHalfW + usableW * clamped

            drawRoundRect(
                color = palette.sliderTrackRest,
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(trackR, trackR)
            )
            val fillW = thumbCx.coerceIn(trackH, size.width)
            drawRoundRect(
                color = palette.sliderTrackFill,
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(fillW, trackH),
                cornerRadius = CornerRadius(trackR, trackR)
            )

            val tl = Offset(thumbCx - thumbW * 0.5f, cy - thumbH * 0.5f)
            val tr = thumbH * 0.5f
            // 미세 패브릭 접촉 음영 (글래스 림·블러 그림자 미사용)
            drawRoundRect(
                color = Color.Black.copy(alpha = if (palette.isDark) 0.28f else 0.12f),
                topLeft = Offset(tl.x, tl.y + 1.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(tr, tr)
            )
            drawRoundRect(
                color = palette.sliderThumbTop,
                topLeft = tl,
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(tr, tr)
            )
        }
    }
}

/**
 * ClothLift 매트 체크박스:
 * - isStep1Variant = true: 1단계 과목 선택 체크박스 (17dp, 5.5dp radius)
 * - isStep1Variant = false: 2단계 영역/단계 선택 체크박스 (18~19dp, 6dp radius)
 */
@Composable
fun CsatGlassCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 18.dp,
    indeterminate: Boolean = false,
    isStep1Variant: Boolean = false
) {
    val uncheckedBg = if (isStep1Variant) palette.subjChkUncheckedBg else palette.checkboxUncheckedBg
    val uncheckedRim = if (isStep1Variant) palette.subjChkUncheckedBorder else palette.checkboxUncheckedBorder
    val checkedBg = if (isStep1Variant) palette.subjChkCheckedBg else palette.checkboxCheckedBg
    val checkFg = if (isStep1Variant) palette.subjChkCheckedFg else palette.checkboxCheckFg
    val cornerDp = if (isStep1Variant) 5.5.dp else 6.dp

    val bgColor by animateColorAsState(
        targetValue = if (checked || indeterminate) checkedBg else uncheckedBg,
        animationSpec = tween(150),
        label = "chkBg"
    )
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(cornerDp))
            .background(bgColor)
            .then(
                if (checked || indeterminate) {
                    Modifier
                } else {
                    Modifier.border(
                        width = 1.dp,
                        color = uncheckedRim,
                        shape = RoundedCornerShape(cornerDp)
                    )
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        if (checked || indeterminate) {
            Canvas(modifier = Modifier.size(sizeDp * 0.64f)) {
                val stroke = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                if (indeterminate && !checked) {
                    drawLine(
                        color = checkFg,
                        start = Offset(size.width * 0.14f, size.height * 0.5f),
                        end = Offset(size.width * 0.86f, size.height * 0.5f),
                        strokeWidth = 1.9.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                } else {
                    val path = Path().apply {
                        moveTo(size.width * 0.12f, size.height * 0.52f)
                        lineTo(size.width * 0.40f, size.height * 0.80f)
                        lineTo(size.width * 0.88f, size.height * 0.22f)
                    }
                    drawPath(path = path, color = checkFg, style = stroke)
                }
            }
        }
    }
}

/**
 * 둥근 알약 텍스트 입력 필드 (HTML .bookmark-modal-input / .builder-search-input).
 */
@Composable
fun CsatGlassPillTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier,
    heightDp: Dp = 35.dp
) {
    Box(
        modifier = modifier
            .height(heightDp)
            .csatLiquidGlass(palette, CsatGlassTier.MODAL_INPUT, cornerRadius = 999.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.tollMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.tollInk
            ),
            cursorBrush = SolidColor(palette.tollInk),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * HTML .builder-select-sm 드롭다운 알약 ('1과목 ⌄', '전체 타종 ⌄', '오전 8:25:00 ⌄').
 */
@Composable
fun <T> CsatGlassDropdownPill(
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier,
    heightDp: Dp = 30.dp
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .height(heightDp)
                .csatLiquidGlass(palette, CsatGlassTier.MODAL_INPUT, cornerRadius = 999.dp)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = selectedLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.tollInk,
                    maxLines = 1
                )
                CsatChevronIcon(
                    direction = ChevronDir.DOWN,
                    color = palette.tollInk2,
                    sizeDp = 10.dp
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = palette.popoverBg
        ) {
            options.forEach { (key, label) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.tollInk
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(key)
                    }
                )
            }
        }
    }
}

enum class ChevronDir { LEFT, RIGHT, UP, DOWN }

@Composable
fun CsatChevronIcon(
    direction: ChevronDir,
    color: Color,
    sizeDp: Dp = 12.dp,
    strokeWidthDp: Dp = 1.7.dp
) {
    Canvas(modifier = Modifier.size(sizeDp)) {
        val sw = strokeWidthDp.toPx()
        val p = Path()
        when (direction) {
            ChevronDir.LEFT -> {
                p.moveTo(size.width * 0.66f, size.height * 0.18f)
                p.lineTo(size.width * 0.30f, size.height * 0.50f)
                p.lineTo(size.width * 0.66f, size.height * 0.82f)
            }
            ChevronDir.RIGHT -> {
                p.moveTo(size.width * 0.34f, size.height * 0.18f)
                p.lineTo(size.width * 0.70f, size.height * 0.50f)
                p.lineTo(size.width * 0.34f, size.height * 0.82f)
            }
            ChevronDir.UP -> {
                p.moveTo(size.width * 0.18f, size.height * 0.66f)
                p.lineTo(size.width * 0.50f, size.height * 0.30f)
                p.lineTo(size.width * 0.82f, size.height * 0.66f)
            }
            ChevronDir.DOWN -> {
                p.moveTo(size.width * 0.18f, size.height * 0.34f)
                p.lineTo(size.width * 0.50f, size.height * 0.70f)
                p.lineTo(size.width * 0.82f, size.height * 0.34f)
            }
        }
        drawPath(p, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CsatHamburgerOrCloseIcon(
    isOpen: Boolean,
    color: Color,
    sizeDp: Dp = 18.dp
) {
    Canvas(modifier = Modifier.size(sizeDp)) {
        val sw = 2.0.dp.toPx()
        if (isOpen) {
            val pad = size.width * 0.18f
            drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), sw, StrokeCap.Round)
            drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), sw, StrokeCap.Round)
        } else {
            val x1 = size.width * 0.16f
            val x2 = size.width * 0.84f
            drawLine(color, Offset(x1, size.height * 0.29f), Offset(x2, size.height * 0.29f), sw, StrokeCap.Round)
            drawLine(color, Offset(x1, size.height * 0.50f), Offset(x2, size.height * 0.50f), sw, StrokeCap.Round)
            drawLine(color, Offset(x1, size.height * 0.71f), Offset(x2, size.height * 0.71f), sw, StrokeCap.Round)
        }
    }
}

@Composable
fun CsatFullscreenArrowsIcon(
    isFullscreen: Boolean,
    color: Color,
    sizeDp: Dp = 15.dp
) {
    Canvas(modifier = Modifier.size(sizeDp)) {
        val sw = 1.85.dp.toPx()
        val w = size.width
        val h = size.height
        val s = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (!isFullscreen) {
            drawLine(color, Offset(w * 0.16f, h * 0.84f), Offset(w * 0.42f, h * 0.58f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.84f, h * 0.16f), Offset(w * 0.58f, h * 0.42f), sw, StrokeCap.Round)
            drawPath(Path().apply {
                moveTo(w * 0.62f, h * 0.16f); lineTo(w * 0.84f, h * 0.16f); lineTo(w * 0.84f, h * 0.38f)
            }, color, style = s)
            drawPath(Path().apply {
                moveTo(w * 0.38f, h * 0.84f); lineTo(w * 0.16f, h * 0.84f); lineTo(w * 0.16f, h * 0.62f)
            }, color, style = s)
        } else {
            drawLine(color, Offset(w * 0.16f, h * 0.84f), Offset(w * 0.42f, h * 0.58f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.84f, h * 0.16f), Offset(w * 0.58f, h * 0.42f), sw, StrokeCap.Round)
            drawPath(Path().apply {
                moveTo(w * 0.58f, h * 0.16f); lineTo(w * 0.58f, h * 0.42f); lineTo(w * 0.84f, h * 0.42f)
            }, color, style = s)
            drawPath(Path().apply {
                moveTo(w * 0.42f, h * 0.84f); lineTo(w * 0.42f, h * 0.58f); lineTo(w * 0.16f, h * 0.58f)
            }, color, style = s)
        }
    }
}

@Composable
fun CsatTimetableListIcon(
    color: Color,
    sizeDp: Dp = 18.dp
) {
    Canvas(modifier = Modifier.size(sizeDp)) {
        val sw = 2.0.dp.toPx()
        val ys = listOf(size.height * 0.25f, size.height * 0.50f, size.height * 0.75f)
        ys.forEach { y ->
            drawCircle(color = color, radius = 1.2.dp.toPx(), center = Offset(size.width * 0.17f, y))
            drawLine(
                color = color,
                start = Offset(size.width * 0.34f, y),
                end = Offset(size.width * 0.88f, y),
                strokeWidth = sw,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun CsatSlidersIcon(
    color: Color,
    sizeDp: Dp = 18.dp
) {
    Canvas(modifier = Modifier.size(sizeDp)) {
        val sw = 1.85.dp.toPx()
        val r = 2.1.dp.toPx()
        val rows = listOf(
            size.height * 0.25f to size.width * 0.46f,
            size.height * 0.50f to size.width * 0.64f,
            size.height * 0.75f to size.width * 0.34f
        )
        rows.forEach { (y, cx) ->
            drawLine(color, Offset(size.width * 0.12f, y), Offset((cx - r - 1.5f).coerceAtLeast(size.width * 0.12f), y), sw, StrokeCap.Round)
            drawLine(color, Offset((cx + r + 1.5f).coerceAtMost(size.width * 0.88f), y), Offset(size.width * 0.88f, y), sw, StrokeCap.Round)
            drawCircle(color, radius = r, center = Offset(cx, y), style = Stroke(width = sw))
        }
    }
}

@Composable
fun CsatUndoRedoIcon(
    isRedo: Boolean,
    color: Color,
    sizeDp: Dp = 15.dp
) {
    Canvas(modifier = Modifier.size(sizeDp)) {
        val sw = 1.75.dp.toPx()
        val s = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val path = Path()
        if (!isRedo) {
            path.moveTo(w * 0.38f, h * 0.58f)
            path.lineTo(w * 0.17f, h * 0.37f)
            path.lineTo(w * 0.38f, h * 0.16f)
            drawPath(path, color, style = s)
            val arc = Path().apply {
                moveTo(w * 0.18f, h * 0.37f)
                lineTo(w * 0.60f, h * 0.37f)
                cubicTo(w * 0.88f, h * 0.37f, w * 0.88f, h * 0.84f, w * 0.60f, h * 0.84f)
                lineTo(w * 0.46f, h * 0.84f)
            }
            drawPath(arc, color, style = s)
        } else {
            path.moveTo(w * 0.62f, h * 0.58f)
            path.lineTo(w * 0.83f, h * 0.37f)
            path.lineTo(w * 0.62f, h * 0.16f)
            drawPath(path, color, style = s)
            val arc = Path().apply {
                moveTo(w * 0.82f, h * 0.37f)
                lineTo(w * 0.40f, h * 0.37f)
                cubicTo(w * 0.12f, h * 0.37f, w * 0.12f, h * 0.84f, w * 0.40f, h * 0.84f)
                lineTo(w * 0.54f, h * 0.84f)
            }
            drawPath(arc, color, style = s)
        }
    }
}

@Composable
fun PreviewProgressButton(
    isPlaying: Boolean,
    progress: Float,
    palette: CsatVisualPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(35.dp)
            .csatLiquidGlass(
                palette = palette,
                tier = if (isPlaying) CsatGlassTier.MODAL_ACTIVE else CsatGlassTier.MODAL_CONTROL,
                cornerRadius = 999.dp
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isPlaying && progress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(35.dp)
                    .align(Alignment.CenterStart)
                    .background(palette.controlInk.copy(alpha = 0.14f))
            )
        }
        Text(
            text = if (isPlaying) "■ 정지" else "▶ 미리듣기",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (isPlaying) palette.controlActiveInk else palette.controlInk,
            modifier = Modifier.padding(horizontal = 13.dp),
            maxLines = 1
        )
    }
}

@Composable
fun CsatToastOverlay(
    message: String?,
    palette: CsatVisualPalette,
    modifier: Modifier = Modifier
) {
    if (message.isNullOrBlank()) return
    Box(
        modifier = modifier
            .widthIn(max = 360.dp)
            .csatLiquidGlass(palette, CsatGlassTier.MODAL_SHELL, cornerRadius = 999.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            text = message,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.tollInk,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
