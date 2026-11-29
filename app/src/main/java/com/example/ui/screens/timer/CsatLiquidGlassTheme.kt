package com.example.ui.screens.timer

import android.graphics.Paint as NativePaint
import android.graphics.RectF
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
        // Floating glass directly over #ecebe9 (--glass-fill: rgba(246,246,248,.16), --glass-rim: rgba(255,255,255,.28))
        glassFill = Color(0x29F6F6F8),
        glassRim = Color(0x47FFFFFF),
        btnRim = Color(0x38FFFFFF),       // --btn-rim: rgba(255,255,255,.22)
        btnRimActive = Color(0x4DFFFFFF), // --btn-rim-active: rgba(255,255,255,.30)
        stageGlassTop = Color(0x42F8F8FA),
        stageGlassMid = Color(0x2EF6F6F8),
        stageGlassBottom = Color(0x38F0F1F4),
        stageGlassRim = Color(0x52FFFFFF),
        stageGlassTopHighlight = Color(0x4DFFFFFF),
        stageGlassBottomLip = Color(0x0A28303E),
        stageShadow = Color(0x14232B3A),   // rgba(35,43,58,.08)
        // Builder dialog: #builderModalBackdrop has background: transparent!
        modalBackdrop = Color(0x00000000),
        infoModalScrim = Color(0x730F0F12),
        // .toll-dialog background (--glass-fill over blurred stage; translucent frosted porcelain)
        modalBgTop = Color(0x88F6F6F8),
        modalBgBottom = Color(0x7DF2F3F6),
        modalRim = Color(0x5CEEEFF2),
        modalShadow = Color(0x18232B3A),
        // Step 1 .quick-line: rgba(255,255,255,.14) + border var(--glass-rim)
        quickLineFill = Color(0x24FFFFFF),
        quickLineRim = Color(0x47FFFFFF),
        // .left-tools-panel / .batch-interval-bar: rgba(244,245,247,.68)
        modalCardFill = Color(0xADF4F5F7),
        modalCardGradientTop = Color(0x26FFFFFF),
        modalCardGradientBottom = Color(0x14DADCDE),
        modalNestedBoxFill = Color(0xBDF4F5F7), // .subj-auto-box: rgba(244,245,247,.74)
        modalCardRim = Color(0x12181819),
        // .area-card: rgba(244,245,247,.66) + border rgba(255,255,255,.48)
        areaCardFill = Color(0xA8F4F5F7),
        areaCardRim = Color(0x7AFFFFFF),
        // Step 2 .stage-row: rgba(244,245,247,.72) -> .selected: rgba(228,230,235,.90)
        stageRowFill = Color(0xB8F4F5F7),
        stageRowSelectedFill = Color(0xE6E4E6EB),
        // Step 3 .alarm-card: rgba(244,245,247,.72) + border rgba(255,255,255,.76)
        alarmCardFill = Color(0xB8F4F5F7),
        alarmCardRim = Color(0xC2FFFFFF),
        // Step 3 .interval-row: rgba(242,243,246,.62) + left border 2px rgba(80,80,82,.34)
        intervalRowStart = Color(0x9EEAEBEF),
        intervalRowEnd = Color(0xA8F2F3F6),
        intervalRowBorder = Color(0x99FFFFFF),
        intervalRowLeftStripe = Color(0x57505052),
        // .chip / .footer-btn / .icon-button / .nudge: rgba(244,245,247,.80)
        controlTop = Color(0xCCF7F8FA),
        controlBottom = Color(0xCCF4F5F7),
        controlInk = Color(0xF0202124),
        controlRim = Color(0x38FFFFFF),
        controlShadow = Color(0x17000000),  // 0 3px 10px -2px rgba(0,0,0,.09)
        controlActiveBg = Color(0xE3E4E6EB),
        controlActiveInk = Color(0xF518191C),
        controlActiveRim = Color(0x2E2D2E32),
        // Stepper tabs
        stepTabInactiveBg = Color(0xB8F6F7F9),
        stepTabInactiveInk = Color(0xE6202124),
        stepTabActiveBg = Color(0xFFE2E4E8),
        stepTabActiveInk = Color(0xF518191C),
        // Save CTA
        ctaSaveBg = Color(0xDBE8EAEE),
        ctaSaveInk = Color(0xF51C1D20),
        // Inputs: rgba(247,248,250,.84) + border rgba(255,255,255,.68)
        inputFill = Color(0xD6F7F8FA),
        inputRim = Color(0xADFFFFFF),
        // Badges
        badgeActiveBg = Color(0xEB222327),
        badgeActiveFg = Color(0xFFFFFFFF),
        badgeInactiveBg = Color(0x1F3C3E44),
        badgeInactiveFg = Color(0xE0242529),
        // Step 1 checkboxes (.subj-check-label input)
        subjChkUncheckedBg = Color(0xDBE8EAEE),
        subjChkUncheckedBorder = Color(0x7ABEC2CA),
        subjChkCheckedBg = Color(0xE03A3C41),
        subjChkCheckedFg = Color(0xF5FFFFFF),
        // Step 2 checkboxes (.stage-row / .area-check input)
        checkboxUncheckedBg = Color(0x73FFFFFF),
        checkboxUncheckedBorder = Color(0x57444448),
        checkboxCheckedBg = Color(0xDE363639),
        checkboxCheckFg = Color(0xFAFFFFFF),
        // Sliders
        sliderTrackFill = Color(0xC71C1C1E),
        sliderTrackRest = Color(0x291C1C1E),
        sliderThumbTop = Color(0xFAFFFFFF),
        sliderThumbBottom = Color(0xEBF2F3F7),
        sliderThumbRim = Color(0xF5FFFFFF),
        // Timetable
        rtItemFillStart = Color(0x4DFFFFFF),
        rtItemFillEnd = Color(0x17FFFFFF),
        rtCurrentStart = Color(0x3874767E),
        rtCurrentMid = Color(0x24A4A6AE),
        rtCurrentEnd = Color(0x61FFFFFF),
        rtCurrentIndexTop = Color(0xFF3A3C42),
        rtCurrentIndexBottom = Color(0xFF1F2024),
        rtCurrentIndexFg = Color(0xFFFFFFFF),
        rtIndexBg = Color(0x78FFFFFF),
        rtIndexFg = Color(0xFF444446),
        timetablePrimaryBtnBg = Color(0xFF242425),
        timetablePrimaryBtnFg = Color(0xFFFFFFFF),
        // Info modal & Popover
        infoModalBgTop = Color(0xE0FFFFFF),
        infoModalBgBottom = Color(0xD1F4F4F6),
        infoModalBorder = Color(0x52FFFFFF),
        infoModalSurface = Color(0x0C000000),
        popoverBg = Color(0xFFFFFFFF),
        popoverBorder = Color(0x241C1C1E),
        // Semantic
        warnInk = Color(0xFF9A5B13),
        warnBg = Color(0x29D6B27E),
        warnBorder = Color(0x479A5B13),
        dangerInk = Color(0xFFCF3434),
        mutedPillBg = Color(0x24D66E6E),
        mutedPillBorder = Color(0x61D66E6E),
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
        divider = Color(0x1CFFFFFF),      // rgba(255,255,255,.11)
        dividerSoft = Color(0x13FFFFFF),  // rgba(255,255,255,.075)
        tickMajor = Color(0xFFD6D6D6),
        tickMinor = Color(0xFF636363),
        minuteHand = Color(0xFFF1F1F1),
        secondHand = Color(0xFF616161),
        hourStops = listOf(Color(0xFF3A4BA8), Color(0xFF583D96), Color(0xFF1F856B)),
        hourInnerShadow = Color(0xA6091026),
        // Floating glass over #121212 (--glass-fill: rgba(28,28,30,.52), --glass-rim: rgba(255,255,255,.075))
        glassFill = Color(0x851C1C1E),
        glassRim = Color(0x13FFFFFF),
        btnRim = Color(0x0FFFFFFF),
        btnRimActive = Color(0x17FFFFFF),
        stageGlassTop = Color(0x96232326),
        stageGlassMid = Color(0x851C1C1E),
        stageGlassBottom = Color(0x8E161618),
        stageGlassRim = Color(0x1AFFFFFF),
        stageGlassTopHighlight = Color(0x1AFFFFFF),
        stageGlassBottomLip = Color(0x28000000),
        stageShadow = Color(0x3D000000),   // rgba(0,0,0,.24)
        modalBackdrop = Color(0x00000000),
        infoModalScrim = Color(0x730F0F12),
        modalBgTop = Color(0xC81C1C1E),
        modalBgBottom = Color(0xBD161618),
        modalRim = Color(0x1AFFFFFF),
        modalShadow = Color(0x66000000),
        // Dark Step 1 .quick-line: rgba(28,28,32,.24) + border var(--glass-rim)
        quickLineFill = Color(0x451C1C20),
        quickLineRim = Color(0x1AFFFFFF),
        modalCardFill = Color(0x3D2E2F34),
        modalCardGradientTop = Color(0x14FFFFFF),
        modalCardGradientBottom = Color(0x05FFFFFF),
        modalNestedBoxFill = Color(0x0AFFFFFF), // .subj-auto-box dark: rgba(255,255,255,.04)
        modalCardRim = Color(0x0FFFFFFF),
        areaCardFill = Color(0x2E2E2F34),
        areaCardRim = Color(0x12FFFFFF),
        // Dark Step 2 .stage-row: rgba(255,255,255,.06) -> selected: rgba(255,255,255,.14)
        stageRowFill = Color(0x0FFFFFFF),
        stageRowSelectedFill = Color(0x26FFFFFF),
        // Dark Step 3 .alarm-card & .interval-row
        alarmCardFill = Color(0x17FFFFFF),
        alarmCardRim = Color(0x12FFFFFF),
        intervalRowStart = Color(0x12FFFFFF),
        intervalRowEnd = Color(0x06FFFFFF),
        intervalRowBorder = Color(0x12FFFFFF),
        intervalRowLeftStripe = Color(0x52FFFFFF),
        // CRITICAL HTML PARITY: Inside .toll-dialog in DARK mode, pills & buttons use bright silver porcelain (#eaecef @ .80) with dark ink (#1c1d21)!
        controlTop = Color(0xCCF2F4F7),
        controlBottom = Color(0xCCEAECEF),
        controlInk = Color(0xFF1C1D21),
        controlRim = Color(0x1AFFFFFF),
        controlShadow = Color(0x4D000000),
        controlActiveBg = Color(0xE6DEE0E5),
        controlActiveInk = Color(0xFF141518),
        controlActiveRim = Color(0x3DFFFFFF),
        // Dark stepper tabs: inactive is dark glass, active is bright #E0E2E7 pill!
        stepTabInactiveBg = Color(0x22FFFFFF),
        stepTabInactiveInk = Color(0xE6EBEDF2),
        stepTabActiveBg = Color(0xFFE0E2E7),
        stepTabActiveInk = Color(0xFF16171A),
        ctaSaveBg = Color(0xD9E2E4E8),
        ctaSaveInk = Color(0xFF16171A),
        // Dark inputs: rgba(42,43,46,.84), border rgba(255,255,255,.22), text #f1f1f1
        inputFill = Color(0xD62A2B2E),
        inputRim = Color(0x38FFFFFF),
        // Dark badges
        badgeActiveBg = Color(0xFF1B1C20),
        badgeActiveFg = Color(0xFFF6F7F9),
        badgeInactiveBg = Color(0x24FFFFFF),
        badgeInactiveFg = Color(0xFFF2F3F6),
        // Dark Step 1 checkboxes (.subj-check-label input): bright unchecked -> dark charcoal checked
        subjChkUncheckedBg = Color(0xD9E2E4E8),
        subjChkUncheckedBorder = Color(0x80FFFFFF),
        subjChkCheckedBg = Color(0xE042444A),
        subjChkCheckedFg = Color(0xF5FFFFFF),
        // Dark Step 2 checkboxes: dark glass unchecked -> bright white checked with #1c1c1c check!
        checkboxUncheckedBg = Color(0x18FFFFFF),
        checkboxUncheckedBorder = Color(0x47FFFFFF),
        checkboxCheckedBg = Color(0xEBEDEDED),
        checkboxCheckFg = Color(0xFF1C1C1C),
        // Sliders
        sliderTrackFill = Color(0xE0FFFFFF),
        sliderTrackRest = Color(0x2EFFFFFF),
        sliderThumbTop = Color(0xFAFFFFFF),
        sliderThumbBottom = Color(0xEBF2F3F7),
        sliderThumbRim = Color(0xF5FFFFFF),
        // Timetable
        rtItemFillStart = Color(0x13FFFFFF),
        rtItemFillEnd = Color(0x06FFFFFF),
        rtCurrentStart = Color(0x3D9CA0AC),
        rtCurrentMid = Color(0x26686C76),
        rtCurrentEnd = Color(0x14FFFFFF),
        rtCurrentIndexTop = Color(0xFFFFFFFF),
        rtCurrentIndexBottom = Color(0xFFD8DBE2),
        rtCurrentIndexFg = Color(0xFF151619),
        rtIndexBg = Color(0xB82E2E2E),
        rtIndexFg = Color(0xFFD2D2D2),
        timetablePrimaryBtnBg = Color(0xFFF0F0F0),
        timetablePrimaryBtnFg = Color(0xFF171717),
        infoModalBgTop = Color(0xF01A1A1C),
        infoModalBgBottom = Color(0xEB161618),
        infoModalBorder = Color(0x14FFFFFF),
        infoModalSurface = Color(0x13FFFFFF),
        popoverBg = Color(0xFF1F1F22),
        popoverBorder = Color(0x2EFFFFFF),
        warnInk = Color(0xFFD6B27E),
        warnBg = Color(0x1AD6B27E),
        warnBorder = Color(0x47D6B27E),
        dangerInk = Color(0xFFFF8B8B),
        mutedPillBg = Color(0x24D66E6E),
        mutedPillBorder = Color(0x61D66E6E),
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
        glassFill = Color(0x47F6EEE0),     // rgba(246,238,224,.28)
        glassRim = Color(0xA3FFF8EB),      // rgba(255,248,235,.64)
        btnRim = Color(0xA3FFF8EB),
        btnRimActive = Color(0xA8FFF8EB),
        stageGlassTop = Color(0x6EF7F1E5),
        stageGlassMid = Color(0x52F6EEE0),
        stageGlassBottom = Color(0x61ECE2CE),
        stageGlassRim = Color(0xA8FFF8EB),
        stageGlassTopHighlight = Color(0x80FFFDF7),
        stageGlassBottomLip = Color(0x1436291E),
        stageShadow = Color(0x1736291E),
        modalBackdrop = Color(0x00000000),
        infoModalScrim = Color(0x730F0F12),
        modalBgTop = Color(0x9EF6EEE0),
        modalBgBottom = Color(0x94EDE2CE),
        modalRim = Color(0xADFFF8EB),
        modalShadow = Color(0x1F36291E),
        quickLineFill = Color(0x29FFF8EB),
        quickLineRim = Color(0xA3FFF8EB),
        modalCardFill = Color(0xB3F4EFE6),
        modalCardGradientTop = Color(0x29FFFFFF),
        modalCardGradientBottom = Color(0x14D6D4CF),
        modalNestedBoxFill = Color(0xBDF2EBE0),
        modalCardRim = Color(0xADFFFAF2),
        areaCardFill = Color(0xADF2ECE1),
        areaCardRim = Color(0x99FFF8EB),
        stageRowFill = Color(0xBDF3F2F0),
        stageRowSelectedFill = Color(0xE6E8E5E0),
        alarmCardFill = Color(0xBDF3F1EC),
        alarmCardRim = Color(0xCCFFFAF2),
        intervalRowStart = Color(0x9EECE8E0),
        intervalRowEnd = Color(0xA8F3EFE7),
        intervalRowBorder = Color(0xADFFFAF2),
        intervalRowLeftStripe = Color(0x5736291E),
        controlTop = Color(0xD9F7F6F3),
        controlBottom = Color(0xCCF3F2EF),
        controlInk = Color(0xFF26221E),
        controlRim = Color(0x9EFFFFFF),
        controlShadow = Color(0x172A1F15),
        controlActiveBg = Color(0xE3E2E1DE),
        controlActiveInk = Color(0xF21E1D1C),
        controlActiveRim = Color(0xB8FFFFFF),
        stepTabInactiveBg = Color(0xBDF6F5F3),
        stepTabInactiveInk = Color(0xFF26221E),
        stepTabActiveBg = Color(0xFFE2E1DE),
        stepTabActiveInk = Color(0xF21E1D1C),
        ctaSaveBg = Color(0xDEE8E7E5),
        ctaSaveInk = Color(0xF21E1D1C),
        inputFill = Color(0xE0F8F5EE),
        inputRim = Color(0xADFFFFFF),
        badgeActiveBg = Color(0xEB222327),
        badgeActiveFg = Color(0xFFFFFFFF),
        badgeInactiveBg = Color(0x1F3C3E44),
        badgeInactiveFg = Color(0xFF26221E),
        subjChkUncheckedBg = Color(0xDEE8E7E5),
        subjChkUncheckedBorder = Color(0x75B6B2AA),
        subjChkCheckedBg = Color(0xE03E3C3A),
        subjChkCheckedFg = Color(0xF5FFFDF9),
        checkboxUncheckedBg = Color(0x73FFFFFF),
        checkboxUncheckedBorder = Color(0x5736291E),
        checkboxCheckedBg = Color(0xDE36291E),
        checkboxCheckFg = Color(0xFFFFFDF9),
        sliderTrackFill = Color(0xC736291E),
        sliderTrackRest = Color(0x2936291E),
        sliderThumbTop = Color(0xFAFFFFFF),
        sliderThumbBottom = Color(0xEBFAF5EC),
        sliderThumbRim = Color(0xF5FFFFFF),
        rtItemFillStart = Color(0x52FFFAF0),
        rtItemFillEnd = Color(0x1FF6EEE0),
        rtCurrentStart = Color(0x38786452),
        rtCurrentMid = Color(0x24A6927E),
        rtCurrentEnd = Color(0x61FFFBF2),
        rtCurrentIndexTop = Color(0xFF4E3D2E),
        rtCurrentIndexBottom = Color(0xFF2C2117),
        rtCurrentIndexFg = Color(0xFFFFFBF4),
        rtIndexBg = Color(0x88FFFAF0),
        rtIndexFg = Color(0xFF4E3D2E),
        timetablePrimaryBtnBg = Color(0xFF36291E),
        timetablePrimaryBtnFg = Color(0xFFFFFBF4),
        infoModalBgTop = Color(0xF2F8F0E1),
        infoModalBgBottom = Color(0xE6EEE4D0),
        infoModalBorder = Color(0xCCFFF8EB),
        infoModalSurface = Color(0x0F36291E),
        popoverBg = Color(0xFFF7EFE0),
        popoverBorder = Color(0x3836291E),
        warnInk = Color(0xFF9A5B13),
        warnBg = Color(0x29D6B27E),
        warnBorder = Color(0x479A5B13),
        dangerInk = Color(0xFFCF3434),
        mutedPillBg = Color(0x24D66E6E),
        mutedPillBorder = Color(0x61D66E6E),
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
     * 예약 설정 및 타종 설정 화면 전용 무채색(검은계열, 흰색계열, 회색 계열) 팔레트 생성.
     * 앱 설정의 라이트/다크 모드를 따르되 유채색(파란색 등)을 전혀 사용하지 않고 순수 무채색 계조만 사용합니다.
     */
    fun fromAppSettingsColorScheme(colorScheme: androidx.compose.material3.ColorScheme): CsatVisualPalette {
        val lum = (0.2126f * colorScheme.surface.red) + (0.7152f * colorScheme.surface.green) + (0.0722f * colorScheme.surface.blue)
        val isDark = lum < 0.5f
        return if (isDark) {
            Dark.copy(
                stageBg = Color(0xFF222222),
                tollInk = Color(0xFFF2F2F2),
                tollInk2 = Color(0xFFD4D4D4),
                tollMuted = Color(0xFF9E9E9E),
                divider = Color(0x24FFFFFF),
                dividerSoft = Color(0x16FFFFFF),
                modalBgTop = Color(0xF5222222),
                modalBgBottom = Color(0xFA1C1C1C),
                modalRim = Color(0x22FFFFFF),
                quickLineFill = Color(0x662C2C2C),
                quickLineRim = Color(0x1FFFFFFF),
                modalCardFill = Color(0x802E2E2E),
                modalNestedBoxFill = Color(0x99242424),
                modalCardRim = Color(0x1FFFFFFF),
                areaCardFill = Color(0x802C2C2C),
                areaCardRim = Color(0x22FFFFFF),
                stageRowFill = Color(0x99242424),
                stageRowSelectedFill = Color(0xFF3E3E3E),
                alarmCardFill = Color(0x8C2C2C2C),
                alarmCardRim = Color(0x24FFFFFF),
                intervalRowStart = Color(0x80242424),
                intervalRowEnd = Color(0x8C2A2A2A),
                intervalRowBorder = Color(0x22FFFFFF),
                intervalRowLeftStripe = Color(0x80CCCCCC),
                controlTop = Color(0xFF383838),
                controlBottom = Color(0xFF303030),
                controlInk = Color(0xFFF0F0F0),
                controlRim = Color(0x26FFFFFF),
                controlActiveBg = Color(0xFFE4E4E4),
                controlActiveInk = Color(0xFF141414),
                controlActiveRim = Color(0x59FFFFFF),
                stepTabInactiveBg = Color(0xFF2A2A2A),
                stepTabInactiveInk = Color(0xFFBDBDBD),
                stepTabActiveBg = Color(0xFFE6E6E6),
                stepTabActiveInk = Color(0xFF141414),
                ctaSaveBg = Color(0xFFEAEAEA),
                ctaSaveInk = Color(0xFF141414),
                inputFill = Color(0xFF262626),
                inputRim = Color(0x33FFFFFF),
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
                popoverBg = Color(0xFF222222),
                popoverBorder = Color(0x33FFFFFF),
                warnInk = Color(0xFFD6D6D6),
                warnBg = Color(0x26FFFFFF),
                warnBorder = Color(0x47FFFFFF),
                dangerInk = Color(0xFFD0D0D0),
                mutedPillBg = Color(0x29FFFFFF),
                mutedPillBorder = Color(0x52FFFFFF),
                mutedPillInk = Color(0xFFDADADA)
            )
        } else {
            Light.copy(
                stageBg = Color(0xFFF2F2F2),
                tollInk = Color(0xFF171717),
                tollInk2 = Color(0xFF3D3D3D),
                tollMuted = Color(0xFF707070),
                divider = Color(0x1F000000),
                dividerSoft = Color(0x14000000),
                modalBgTop = Color(0xF7F5F5F5),
                modalBgBottom = Color(0xFAEBEBEB),
                modalRim = Color(0x22000000),
                quickLineFill = Color(0xB3FFFFFF),
                quickLineRim = Color(0x1F000000),
                modalCardFill = Color(0xCCFFFFFF),
                modalNestedBoxFill = Color(0xE6F2F2F2),
                modalCardRim = Color(0x1A000000),
                areaCardFill = Color(0xCCFFFFFF),
                areaCardRim = Color(0x22000000),
                stageRowFill = Color(0xE6F4F4F4),
                stageRowSelectedFill = Color(0xFFD8D8D8),
                alarmCardFill = Color(0xD9FFFFFF),
                alarmCardRim = Color(0x24000000),
                intervalRowStart = Color(0xCCE8E8E8),
                intervalRowEnd = Color(0xD9F0F0F0),
                intervalRowBorder = Color(0x22000000),
                intervalRowLeftStripe = Color(0x66333333),
                controlTop = Color(0xFFFFFFFF),
                controlBottom = Color(0xFFF2F2F2),
                controlInk = Color(0xFF1C1C1C),
                controlRim = Color(0x24000000),
                controlActiveBg = Color(0xFF242424),
                controlActiveInk = Color(0xFFFFFFFF),
                controlActiveRim = Color(0xFF171717),
                stepTabInactiveBg = Color(0xFFE4E4E4),
                stepTabInactiveInk = Color(0xFF4A4A4A),
                stepTabActiveBg = Color(0xFF222222),
                stepTabActiveInk = Color(0xFFFFFFFF),
                ctaSaveBg = Color(0xFF1F1F1F),
                ctaSaveInk = Color(0xFFFFFFFF),
                inputFill = Color(0xFFFFFFFF),
                inputRim = Color(0x29000000),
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
                popoverBg = Color(0xFFFFFFFF),
                popoverBorder = Color(0x29000000),
                warnInk = Color(0xFF444444),
                warnBg = Color(0x1F000000),
                warnBorder = Color(0x38000000),
                dangerInk = Color(0xFF3A3A3A),
                mutedPillBg = Color(0x1F000000),
                mutedPillBorder = Color(0x47000000),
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
 * HTML CSS box-shadow(negative spread + soft bottom offset) + 다층 inset specular highlight + 1px rim을
 * 네이티브 그림자 번짐 없이 정밀하게 구현하는 Liquid Glass 모디파이어.
 */
fun Modifier.csatLiquidGlass(
    palette: CsatVisualPalette,
    tier: CsatGlassTier,
    cornerRadius: Dp = 999.dp
): Modifier {
    val shadowBlurDp: Dp
    val shadowDyDp: Dp
    val shadowSpreadInsetDp: Dp
    val shadowColor: Color
    val fillBrush: Brush
    val rimColor: Color
    val topSpecColor: Color
    val bottomLipColor: Color

    when (tier) {
        CsatGlassTier.STAGE_PILL -> {
            shadowBlurDp = 8.dp
            shadowDyDp = 3.5.dp
            shadowSpreadInsetDp = 1.5.dp
            shadowColor = palette.stageShadow
            fillBrush = Brush.verticalGradient(
                listOf(palette.stageGlassTop, palette.stageGlassMid, palette.stageGlassBottom)
            )
            rimColor = palette.btnRim
            topSpecColor = palette.stageGlassTopHighlight
            bottomLipColor = palette.stageGlassBottomLip
        }

        CsatGlassTier.DRAWER_CARD -> {
            shadowBlurDp = 9.dp
            shadowDyDp = 4.dp
            shadowSpreadInsetDp = 1.5.dp
            shadowColor = palette.stageShadow
            fillBrush = Brush.verticalGradient(
                listOf(palette.stageGlassTop, palette.stageGlassMid, palette.stageGlassBottom)
            )
            rimColor = palette.stageGlassRim
            topSpecColor = palette.stageGlassTopHighlight
            bottomLipColor = palette.stageGlassBottomLip
        }

        CsatGlassTier.MODAL_SHELL -> {
            shadowBlurDp = 12.dp
            shadowDyDp = 5.dp
            shadowSpreadInsetDp = 2.dp
            shadowColor = palette.modalShadow
            fillBrush = Brush.verticalGradient(listOf(palette.modalBgTop, palette.modalBgBottom))
            rimColor = palette.modalRim
            topSpecColor = palette.stageGlassTopHighlight
            bottomLipColor = palette.stageGlassBottomLip
        }

        CsatGlassTier.MODAL_QUICKLINE -> {
            shadowBlurDp = 7.dp
            shadowDyDp = 3.dp
            shadowSpreadInsetDp = 1.5.dp
            shadowColor = palette.stageShadow
            fillBrush = SolidColor(palette.quickLineFill)
            rimColor = palette.quickLineRim
            topSpecColor = palette.stageGlassTopHighlight.copy(alpha = 0.65f)
            bottomLipColor = palette.stageGlassBottomLip
        }

        CsatGlassTier.MODAL_CARD -> {
            shadowBlurDp = 5.5.dp
            shadowDyDp = 2.5.dp
            shadowSpreadInsetDp = 2.dp
            shadowColor = palette.stageShadow
            fillBrush = SolidColor(palette.modalCardFill)
            rimColor = palette.modalCardRim
            topSpecColor = palette.stageGlassTopHighlight.copy(alpha = 0.55f)
            bottomLipColor = palette.stageGlassBottomLip
        }

        CsatGlassTier.MODAL_NESTED -> {
            shadowBlurDp = 0.dp
            shadowDyDp = 0.dp
            shadowSpreadInsetDp = 0.dp
            shadowColor = Color.Transparent
            fillBrush = SolidColor(palette.modalNestedBoxFill)
            rimColor = palette.dividerSoft
            topSpecColor = Color.White.copy(alpha = if (palette.isDark) 0.10f else 0.45f)
            bottomLipColor = Color.Transparent
        }

        CsatGlassTier.MODAL_CONTROL -> {
            shadowBlurDp = 4.5.dp
            shadowDyDp = 2.dp
            shadowSpreadInsetDp = 2.dp
            shadowColor = palette.controlShadow
            fillBrush = Brush.verticalGradient(listOf(palette.controlTop, palette.controlBottom))
            rimColor = palette.controlRim
            topSpecColor = Color.White.copy(alpha = 0.24f)
            bottomLipColor = Color.Black.copy(alpha = 0.04f)
        }

        CsatGlassTier.MODAL_ACTIVE -> {
            shadowBlurDp = 4.5.dp
            shadowDyDp = 2.dp
            shadowSpreadInsetDp = 2.dp
            shadowColor = palette.controlShadow
            fillBrush = SolidColor(palette.controlActiveBg)
            rimColor = palette.controlActiveRim
            topSpecColor = Color.White.copy(alpha = 0.28f)
            bottomLipColor = Color.Black.copy(alpha = 0.06f)
        }

        CsatGlassTier.MODAL_INPUT -> {
            shadowBlurDp = 3.5.dp
            shadowDyDp = 1.5.dp
            shadowSpreadInsetDp = 1.5.dp
            shadowColor = palette.controlShadow.copy(alpha = palette.controlShadow.alpha * 0.65f)
            fillBrush = SolidColor(palette.inputFill)
            rimColor = palette.inputRim
            topSpecColor = Color.White.copy(alpha = if (palette.isDark) 0.14f else 0.52f)
            bottomLipColor = Color.Black.copy(alpha = 0.04f)
        }
    }

    return this
        .drawBehind {
            val radiusPx = if (cornerRadius >= 500.dp) size.minDimension * 0.5f else cornerRadius.toPx().coerceAtMost(size.minDimension * 0.5f)
            val blurPx = shadowBlurDp.toPx()
            val dyPx = shadowDyDp.toPx()
            val insetPx = shadowSpreadInsetDp.toPx().coerceAtMost(size.minDimension * 0.25f)
            if (blurPx > 0.5f && shadowColor.alpha > 0.005f && size.width > insetPx * 2f && size.height > insetPx * 2f) {
                drawIntoCanvas { canvas ->
                    val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.TRANSPARENT
                        setShadowLayer(blurPx, 0f, dyPx, shadowColor.toArgb())
                    }
                    canvas.nativeCanvas.drawRoundRect(
                        RectF(insetPx, insetPx, size.width - insetPx, size.height - insetPx),
                        (radiusPx - insetPx).coerceAtLeast(0f),
                        (radiusPx - insetPx).coerceAtLeast(0f),
                        paint
                    )
                }
            }
            // Base glass fill
            drawRoundRect(
                brush = fillBrush,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
            // Subtle top specular highlight + bottom lip
            if (topSpecColor.alpha > 0.01f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0.0f to topSpecColor,
                        0.18f to Color.Transparent,
                        0.88f to Color.Transparent,
                        1.0f to bottomLipColor
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
            // Crisp 1dp glass border rim
            if (rimColor.alpha > 0.01f) {
                drawRoundRect(
                    color = rimColor,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size((size.width - 1f).coerceAtLeast(0f), (size.height - 1f).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
        .clip(RoundedCornerShape(cornerRadius))
}

@Composable
fun CsatGlassSurface(
    palette: CsatVisualPalette,
    tier: CsatGlassTier,
    cornerRadius: Dp = 20.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.csatLiquidGlass(palette, tier, cornerRadius),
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
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .size(sizeDp)
            .csatLiquidGlass(palette, tier, cornerRadius = 999.dp)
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
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .csatLiquidGlass(palette, tier, cornerRadius = 999.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * HTML .vol-slider-wrap 커스텀 글래스 슬라이더 1:1 구현:
 * - 트랙 높이: 6dp, 채워진 구간 dark/charcoal 또는 white
 * - 썸: 22dp × 14dp 흰색 알약 (border 1dp #fff + 미세 드롭 섀도우)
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
            drawIntoCanvas { canvas ->
                val p = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.TRANSPARENT
                    setShadowLayer(
                        3.5.dp.toPx(),
                        0f,
                        1.5.dp.toPx(),
                        Color.Black.copy(alpha = if (palette.isDark) 0.42f else 0.20f).toArgb()
                    )
                }
                canvas.nativeCanvas.drawRoundRect(
                    RectF(tl.x + 1f, tl.y + 1f, tl.x + thumbW - 1f, tl.y + thumbH - 1f),
                    tr,
                    tr,
                    p
                )
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.sliderThumbTop, palette.sliderThumbBottom),
                    startY = tl.y,
                    endY = tl.y + thumbH
                ),
                topLeft = tl,
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(tr, tr)
            )
            drawRoundRect(
                color = palette.sliderThumbRim,
                topLeft = tl,
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(tr, tr),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

/**
 * HTML 커스텀 글래스 체크박스:
 * - isStep1Variant = true: .subj-check-label input (17dp, 5.5dp radius, 다크모드에서도 흰 체크)
 * - isStep1Variant = false: .stage-row / .area-check input (18~19dp, 6dp radius, 다크모드 시 밝은 박스 + 검정 체크)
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
            .border(
                width = 1.dp,
                color = if (checked || indeterminate) {
                    if (isStep1Variant) Color.White.copy(alpha = 0.34f) else Color.Transparent
                } else uncheckedRim,
                shape = RoundedCornerShape(cornerDp)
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
