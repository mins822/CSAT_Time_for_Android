package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.Calendar

enum class SearchCategory(val label: String, val enLabel: String) {
    ALARM("예약", "Schedules"),
    GROUP("그룹", "Groups"),
    SOUND("사운드", "Sounds"),
    SETTING("설정", "Settings");

    fun localizedLabel(isKo: Boolean): String = if (isKo) label else enLabel
}

enum class SearchFilterType(val label: String, val enLabel: String, val category: SearchCategory) {
    NAME("예약명", "Title", SearchCategory.ALARM),
    MEMO("메모", "Memo", SearchCategory.ALARM),
    CARD_OPTION("카드 옵션", "Card Option", SearchCategory.ALARM),
    TIME("시간대", "Time", SearchCategory.ALARM),
    DAYS("반복 요일", "Days", SearchCategory.ALARM),
    DEVICE("출력 기기", "Output Device", SearchCategory.ALARM),
    AUDIO("사운드명", "Audio Name", SearchCategory.ALARM),
    GROUP_NAME("그룹명", "Group Name", SearchCategory.GROUP),
    GROUP_CARD_OPTION("카드 옵션", "Card Option", SearchCategory.GROUP),
    SOUND_FILE_NAME("파일명", "File Name", SearchCategory.SOUND),
    SOUND_EXT("확장자", "Extension", SearchCategory.SOUND),
    SETTING_NAME("설정 항목", "Setting", SearchCategory.SETTING),
    SETTING_DESIGN("디자인 설정", "Design", SearchCategory.SETTING),
    SETTING_AUDIO("오디오 설정", "Audio", SearchCategory.SETTING),
    SETTING_DATA("데이터 관리", "Data", SearchCategory.SETTING),
    SETTING_SEARCH("검색 설정", "Search", SearchCategory.SETTING),
    SETTING_PERMISSION("권한 설정", "Permissions", SearchCategory.SETTING);

    fun localizedLabel(isKo: Boolean): String = if (isKo) label else enLabel
}

data class SettingSearchResult(
    val title: String,
    val description: String,
    val category: String, // e.g. "디자인", "오디오", "데이터", "검색", "권한"
    val tabIndex: Int,
    val action: String, // e.g. "NAVIGATE", "OPEN_BELL_BUILDER", "OPEN_QUICK_DISPLAY_MENU", "OPEN_RESERVATION"
    val scrollIndex: Int = -1,
    val keywords: String = ""
)

private data class DayOfWeekSnapshot(
    val todayDayOfWeek: Int,
    val tomorrowDayOfWeek: Int,
    val dayAfterTomorrowDayOfWeek: Int
)

internal fun normalizeSearchToken(raw: String): String {
    if (raw.isEmpty()) return ""
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            '·', '•', 'ㆍ', '-', '_', '/', '(', ')', '[', ']', '{', '}', '.', ',', ':' -> sb.append(' ')
            else -> sb.append(ch.lowercaseChar())
        }
    }
    return sb.toString().trim()
}

internal fun splitSearchTokens(term: String): List<String> {
    val normalized = normalizeSearchToken(term)
    if (normalized.isEmpty()) return emptyList()
    return normalized.split(Regex("\\s+")).filter { it.isNotEmpty() }
}

internal fun scoreSettingMatch(setting: SettingSearchResult, term: String): Int {
    val rawTrimmed = term.trim()
    if (rawTrimmed.isEmpty()) return 0
    val tokens = splitSearchTokens(rawTrimmed)
    if (tokens.isEmpty()) return 0

    val normTitle = normalizeSearchToken(setting.title)
    val normDesc = normalizeSearchToken(setting.description)
    val normCat = normalizeSearchToken(setting.category)
    val normKeywords = normalizeSearchToken(setting.keywords)
    val combined = "$normTitle $normDesc $normCat $normKeywords"
    val compactCombined = combined.replace(" ", "")
    val compactTitle = normTitle.replace(" ", "")

    // 모든 하위 토큰이 제목·설명·카테고리·키워드 중 하나 이상에 포함되어야 매칭 성공
    val allTokensMatched = tokens.all { token ->
        combined.contains(token) || compactCombined.contains(token)
    }
    if (!allTokensMatched) return 0

    val fullNormQuery = tokens.joinToString(" ")
    val compactQuery = tokens.joinToString("")
    var score = 10
    if (normTitle == fullNormQuery || compactTitle == compactQuery) score += 100
    else if (normTitle.startsWith(fullNormQuery) || compactTitle.startsWith(compactQuery)) score += 70
    else if (normTitle.contains(fullNormQuery) || compactTitle.contains(compactQuery)) score += 50

    for (token in tokens) {
        if (normTitle.contains(token) || compactTitle.contains(token)) score += 15
        if (normKeywords.contains(token)) score += 10
        if (normDesc.contains(token)) score += 5
    }
    if (setting.action != "NAVIGATE") score += 4 // 즉시 실행 바로가기 항목 미세 우선순위 부여
    return score
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchOverlay(
    isSearchActive: Boolean,
    onClose: () -> Unit,
    viewModel: com.example.ui.viewmodel.SoundViewModel,
    selectedTab: Int = 0,
    globalSearchEnabled: Boolean = false,
    onClickSchedule: (SoundSchedule) -> Unit,
    onClickGroup: (SoundGroup) -> Unit,
    onClickCustomSound: (CustomSound) -> Unit = {},
    onSelectSetting: (SettingSearchResult) -> Unit = {},
    onDeveloperModeToggle: (Boolean) -> Unit = {},
    onActivationFailure: (String?) -> Unit = {},
    pillWidth: Dp? = null,
    wideStartOffset: Dp? = null,
    isWideScreen: Boolean = false,
    forceDarkTheme: Boolean? = null,
    isBarWidthAnimating: Boolean = false,
    isPreviewPulling: Boolean = false,
    pullOffsetPx: Float = 0f,
    pullThresholdPx: Float = 0f,
    showBackdrop: Boolean = true
) {
    val density = LocalDensity.current
    val effectivePullThresholdPx = if (pullThresholdPx > 1f) {
        pullThresholdPx
    } else {
        with(density) { 144.dp.toPx() }
    }
    val targetProgress = when {
        isSearchActive -> 1f
        isPreviewPulling -> (pullOffsetPx / effectivePullThresholdPx).coerceIn(0f, 1f)
        else -> 0f
    }
    val progress by com.example.ui.utils.rememberViscoelasticFloatAsState(
        targetValue = targetProgress,
        profile = com.example.ui.utils.ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
        impulseVelocity = 0f,
        label = "progress"
    )
    val clampedProgress = progress.coerceIn(0f, 1f)

    if (clampedProgress <= 0.005f && !isSearchActive && !isPreviewPulling) return

    SearchOverlayContent(
        isSearchActive = isSearchActive,
        clampedProgress = clampedProgress,
        onClose = onClose,
        viewModel = viewModel,
        selectedTab = selectedTab,
        globalSearchEnabled = globalSearchEnabled,
        onClickSchedule = onClickSchedule,
        onClickGroup = onClickGroup,
        onClickCustomSound = onClickCustomSound,
        onSelectSetting = onSelectSetting,
        onDeveloperModeToggle = onDeveloperModeToggle,
        onActivationFailure = onActivationFailure,
        pillWidth = pillWidth,
        wideStartOffset = wideStartOffset,
        isWideScreen = isWideScreen,
        forceDarkTheme = forceDarkTheme,
        isBarWidthAnimating = isBarWidthAnimating,
        isPreviewPulling = isPreviewPulling,
        showBackdrop = showBackdrop
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchOverlayContent(
    isSearchActive: Boolean,
    clampedProgress: Float,
    onClose: () -> Unit,
    viewModel: com.example.ui.viewmodel.SoundViewModel,
    selectedTab: Int,
    globalSearchEnabled: Boolean,
    onClickSchedule: (SoundSchedule) -> Unit,
    onClickGroup: (SoundGroup) -> Unit,
    onClickCustomSound: (CustomSound) -> Unit,
    onSelectSetting: (SettingSearchResult) -> Unit,
    onDeveloperModeToggle: (Boolean) -> Unit,
    onActivationFailure: (String?) -> Unit,
    pillWidth: Dp?,
    wideStartOffset: Dp?,
    isWideScreen: Boolean,
    forceDarkTheme: Boolean?,
    isBarWidthAnimating: Boolean,
    isPreviewPulling: Boolean,
    showBackdrop: Boolean
) {
    val context = LocalContext.current

    val schedules by if (isSearchActive) viewModel.allSchedules.collectAsState() else remember { mutableStateOf(emptyList()) }
    val groups by if (isSearchActive) viewModel.allGroups.collectAsState() else remember { mutableStateOf(emptyList()) }
    val customSounds by if (isSearchActive) viewModel.allCustomSounds.collectAsState() else remember { mutableStateOf(emptyList()) }
    val developerModeEnabled by viewModel.developerModeEnabled.collectAsState()

    val sharedPrefs = remember { context.getSharedPreferences("search_prefs", Context.MODE_PRIVATE) }
    var searchHistory by remember { 
        mutableStateOf(
            sharedPrefs.getStringSet("history", emptySet())?.toList() ?: emptyList()
        )
    }
    var selectedFilters by remember { mutableStateOf(SearchFilterType.values().toSet()) }

    val isKo = isKoreanLocale()
    val allSettings = remember(isKo, developerModeEnabled) {
        if (isKo) {
            buildList {
                // 즉시 실행 바로가기 (타종 햄버거 메뉴 · 예약 · 타종 빌더 · 시간표)
                add(
                    SettingSearchResult(
                        title = "타종 선택 (바로가기)",
                        description = "응시 과목 조합, 진행할 타종 단계 및 시간 간격 빌더 팝업을 즉시 엽니다",
                        category = "오디오",
                        tabIndex = 1,
                        action = "OPEN_BELL_BUILDER",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG,
                        keywords = "영역 타종 선택 구성 타종설정 빌더 과목 국어 수학 영어 한국사 탐구 제2외국어 간격 음소거 바로가기 햄버거"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "빠른 화면 설정 (타종 좌측 상단 메뉴)",
                        description = "전체화면, 타종 테마(자동/라이트/다크/세피아), 화면 켜짐 유지, 시계 블러 효과를 시계 화면에서 즉시 전환",
                        category = "디자인",
                        tabIndex = 1,
                        action = "OPEN_QUICK_DISPLAY_MENU",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_BELL_THEME,
                        keywords = "빠른 화면 설정 햄버거 메뉴 좌측 상단 전체화면 테마 세피아 라이트 다크 화면 켜짐 유지 블러 시계 전용"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "예약 관리 (별도 화면)",
                        description = "시간별 사운드 · 타종 자동 시작 예약 및 그룹 관리 화면으로 이동",
                        category = "오디오",
                        tabIndex = 0,
                        action = "OPEN_RESERVATION",
                        scrollIndex = -1,
                        keywords = "예약 관리 스케줄 알람 타종 예약 그룹 별도 화면 바로가기"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "전체 시간표 · 37개 타종 목록 (바로가기)",
                        description = "수능 전체 시간표와 37개 타종 음원 미리듣기 및 타종·버전 정보 팝업을 즉시 엽니다",
                        category = "데이터",
                        tabIndex = 1,
                        action = "OPEN_CSAT_INFO",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_APP_INFO_CSAT,
                        keywords = "전체 시간표 37개 타종 목록 수능 타종 정보 미리듣기 본령 준비령 예비령 종료령"
                    )
                )
                // 화면 · 테마 (설정)
                add(
                    SettingSearchResult(
                        title = "앱 테마 모드 (화면 · 테마)",
                        description = "일반 앱 화면 라이트/다크 모드 및 시스템 설정 따름",
                        category = "디자인",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME,
                        keywords = "앱 테마 모드 라이트 다크 시스템 화면 테마 일반 설정"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "동적 색상 (Dynamic Color)",
                        description = "배경화면 컬러 팔레트를 UI에 실시간 적용",
                        category = "디자인",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME,
                        keywords = "동적 색상 다이내믹 컬러 dynamic color 팔레트"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "앰비언트 배경 효과 (화면 · 테마)",
                        description = "애니메이션 배경 활성화, 강도 및 색상 설정",
                        category = "디자인",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME,
                        keywords = "앰비언트 배경 효과 애니메이션 강도"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "앰비언트 단독 모드 진입",
                        description = "네비게이션 바 등 모든 요소를 숨기고 앰비언트만 표시",
                        category = "디자인",
                        tabIndex = 5,
                        action = "OPEN_AMBIENT",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME,
                        keywords = "앰비언트 단독 모드 전체화면 배경"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "타종 화면 테마 (화면 · 테마)",
                        description = "자동 · 라이트 · 다크 · 세피아 타종 전용 테마 선택",
                        category = "디자인",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_BELL_THEME,
                        keywords = "타종 화면 테마 자동 라이트 다크 세피아 시계 테마"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "본령·준비령 종료 전 블러 애니메이션",
                        description = "타종 화면 시계 블러 애니메이션 및 바늘 조작 안내",
                        category = "디자인",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_BLUR,
                        keywords = "본령 준비령 종료 전 블러 애니메이션 번짐 효과 시침 분침 초침"
                    )
                )
                // 시험 운영 (전체 서비스)
                add(
                    SettingSearchResult(
                        title = "타종 관리 · 타종 구성 (시험 운영)",
                        description = "시험 영역 및 개별 타종·음소거 구성 편집 및 전체 활성 초기화",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG,
                        keywords = "시험 운영 타종 관리 타종 구성 영역 타종 선택 구성 음소거 전체 활성"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "시험장 모드 (시험 운영)",
                        description = "시험장 좌석 배치, 응시 인원, 주변 소음 연동 및 미리듣기",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_EXAM_HALL,
                        keywords = "시험 운영 시험장 모드 고사실 좌석 소음 공기음 응시 인원"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "저장된 타종 구성 (시험 운영)",
                        description = "저장된 타종 프리셋 빠른 적용, 저장, 폴더·항목 관리",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS,
                        keywords = "시험 운영 타종 관리 저장된 타종 구성 프리셋 북마크 폴더"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "타종 음원 관리 · 영어 듣기 (시험 운영)",
                        description = "3교시 13:07 영어 듣기 자동 재생 음원 선택·해제 및 듣기 음량 설정",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_ENGLISH_AUDIO,
                        keywords = "시험 운영 타종 음원 관리 영어 듣기 음원 3교시 13:07 듣기평가 mp3 wav"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "타종 음량 · 듣기 음량 (시험 운영)",
                        description = "수능 타종 소리와 영어 듣기 음원의 개별 음량 조절",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_VOLUME,
                        keywords = "시험 운영 타종 음원 관리 타종 음량 타이머 음량 듣기 음량 볼륨"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "일반 알람 오디오 · 출력 스트림 (시험 운영)",
                        description = "알람/미디어 오디오 스트림 선택 및 기본 음량 미리듣기",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_GENERAL_AUDIO,
                        keywords = "시험 운영 타종 음원 관리 일반 알람 오디오 스트림 미디어 기본 음량 미리듣기"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "시험 진행 시간표 · 시작 예약 (시험 운영)",
                        description = "시간표 타종 기준 선택, 전체 시간표 보기 및 자동 시작 시각(HH:mm:ss) 예약",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_EXAM_TIMETABLE,
                        keywords = "시험 운영 시험 진행 시간표 시작 예약 자동 시작 타종 예약 시각"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "화면 켜짐 유지 (시험 운영)",
                        description = "타종 진행 중 화면이 자동으로 꺼지지 않도록 유지",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_KEEP_SCREEN_ON,
                        keywords = "시험 운영 타종 관리 실행 중 동작 화면 켜짐 유지 슬립 방지"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "타종 설정 파일 (JSON 저장 · 불러오기)",
                        description = "타종 구성과 프리셋을 JSON 파일로 내보내기·가져오기",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_JSON,
                        keywords = "시험 운영 타종 관리 설정 파일 json 저장 불러오기 백업 내보내기 가져오기"
                    )
                )
                // 진동
                add(
                    SettingSearchResult(
                        title = "진동 (설정)",
                        description = "알람 동시 진동 및 내비게이션·터치 햅틱 세부 선택",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_VIBRATION,
                        keywords = "진동 햅틱 터치 피드백"
                    )
                )
                // 편의 기능
                add(
                    SettingSearchResult(
                        title = "전체 검색 · 제스처 검색 (편의 기능)",
                        description = "예약, 그룹, 사운드 통합 검색 및 당겨서 검색 설정",
                        category = "검색",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_SEARCH,
                        keywords = "전체 검색 통합 검색 제스처 검색 당겨서 검색 편의 기능"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "최근 사용 설정 기억 (편의 기능)",
                        description = "새 예약 추가 시 이전 설정 자동 로드 및 유지 시간",
                        category = "검색",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_REMEMBER,
                        keywords = "최근 사용 설정 기억 자동 로드 유지 시간 편의 기능"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "진도 관리 전체 보기 방식 · 편의 기능",
                        description = "강좌와 교재를 같이 보기, 상하 분리 또는 좌우 병렬로 배치",
                        category = "검색",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_PROGRESS_LAYOUT,
                        keywords = "진도 관리 전체 보기 강좌 교재 분리 상하 분리 좌우 병렬 순서 편의 기능"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "학습 목표 시간 도달 시 알림 (편의 기능)",
                        description = "학습 목표 시간 초과 시 소리·진동 알림 1회 안내 설정",
                        category = "오디오",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_GOAL_ALERT,
                        keywords = "학습 기록 목표 시간 도달 알림 초과 진동 소리 편의 기능"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "모의고사 학습 기록 시간 범위 (편의 기능)",
                        description = "예비령·준비령~종료령, 본령~종료령 또는 세션 시작~종료령 선택",
                        category = "데이터",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_MOCK_EXAM_LOG_RANGE,
                        keywords = "모의고사 학습 기록 시간 범위 예비령 준비령 본령 종료령 타종 편의 기능"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "학습 앱 연결 관리 (설정)",
                        description = "학습 시작 시 바로 열 외부 인강·학습 앱 등록 및 해제",
                        category = "데이터",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_STUDY_APPS,
                        keywords = "학습 앱 연결 관리 앱 열기 인강 외부 앱 등록"
                    )
                )
                // 데이터 관리
                add(
                    SettingSearchResult(
                        title = "사운드 목록 (데이터 관리)",
                        description = "내 기기의 .mp3, .wav 파일 및 기본 프리셋 음원 관리",
                        category = "데이터",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DATA_MANAGEMENT,
                        keywords = "사운드 목록 보관함 커스텀 음원 mp3 wav 데이터 관리"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "데이터 백업 및 복구 (데이터 관리)",
                        description = "백업 폴더 지정, 앱 데이터 JSON 내보내기·복원 및 저장공간 정리",
                        category = "데이터",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DATA_MANAGEMENT,
                        keywords = "데이터 백업 복구 복원 내보내기 가져오기 json 캐시 정리 초기화"
                    )
                )
                // 권한
                add(
                    SettingSearchResult(
                        title = "정확한 시각 예약 권한 (권한)",
                        description = "정확한 시각 재생을 위한 시스템 권한 관리",
                        category = "권한",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_PERMISSIONS,
                        keywords = "정확한 시각 예약 권한 알람 권한 exact alarm"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "앱 알림 · Android 16 실시간 정보 (권한)",
                        description = "시스템 알림 허용 및 Live Update 실시간 알림 관리",
                        category = "권한",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_PERMISSIONS,
                        keywords = "앱 알림 실시간 정보 라이브 업데이트 live update 권한"
                    )
                )
                // 앱 정보
                add(
                    SettingSearchResult(
                        title = "수능 타종 정보 (앱 정보)",
                        description = "전체 시간표, 37개 타종 목록 및 타종·버전 정보 보기",
                        category = "데이터",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_APP_INFO_CSAT,
                        keywords = "수능 타종 정보 전체 시간표 37개 타종 앱 정보"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "앱 정보 · 버전 및 업데이트 확인",
                        description = "수능타임 앱 버전, Play 스토어 업데이트 확인 및 개발자 연락처",
                        category = "데이터",
                        tabIndex = 5,
                        action = "NAVIGATE",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_APP_INFO_VERSION,
                        keywords = "앱 정보 버전 업데이트 확인 플레이 스토어 play store update 연락처 이메일 오디오 엔진"
                    )
                )
                if (developerModeEnabled) {
                    add(
                        SettingSearchResult(
                            title = "개발자 옵션 (진단 및 로그)",
                            description = "실시간 알림 강제 제어, 10초 테스트 예약 및 시스템 로그 진단",
                            category = "데이터",
                            tabIndex = 5,
                            action = "NAVIGATE",
                            scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DEVELOPER,
                            keywords = "개발자 옵션 진단 로그 빌드 타임스탬프 테스트"
                        )
                    )
                }
            }
        } else {
            buildList {
                add(
                    SettingSearchResult(
                        title = "Bell Selection (Shortcut)",
                        description = "Open the 3-step exam subject, bell step, and interval builder modal directly",
                        category = "오디오",
                        tabIndex = 1,
                        action = "OPEN_BELL_BUILDER",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG,
                        keywords = "area bell selection configuration builder subjects steps intervals shortcut"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "Quick Display Settings (Top-Left Bell Menu)",
                        description = "Toggle fullscreen, bell theme, keep screen on, and clock blur directly on the clock view",
                        category = "디자인",
                        tabIndex = 1,
                        action = "OPEN_QUICK_DISPLAY_MENU",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_BELL_THEME,
                        keywords = "quick display settings hamburger menu fullscreen theme sepia keep screen on blur"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "Schedule Manager (Separate Screen)",
                        description = "Open dedicated sound schedule and group manager",
                        category = "오디오",
                        tabIndex = 0,
                        action = "OPEN_RESERVATION",
                        scrollIndex = -1,
                        keywords = "schedule manager reservation alarm bell trigger group"
                    )
                )
                add(
                    SettingSearchResult(
                        title = "Full Timetable & 37 Bells (Shortcut)",
                        description = "Open full CSAT timetable and 37 bell audio preview modal directly",
                        category = "데이터",
                        tabIndex = 1,
                        action = "OPEN_CSAT_INFO",
                        scrollIndex = com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_APP_INFO_CSAT,
                        keywords = "full timetable 37 bells csat info preview"
                    )
                )
                add(SettingSearchResult("App Theme Mode (Display & Theme)", "Light/Dark mode and system default", "디자인", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME, "app theme mode light dark system"))
                add(SettingSearchResult("Dynamic Color", "Apply wallpaper color palette in real time", "디자인", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME, "dynamic color wallpaper palette"))
                add(SettingSearchResult("Ambient Backdrop (Display & Theme)", "Animated pastel backdrop toggle, intensity, and palette", "디자인", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME, "ambient backdrop background animation"))
                add(SettingSearchResult("Ambient Only Mode", "Hide navigation chrome and show ambient backdrop only", "디자인", 5, "OPEN_AMBIENT", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_APP_THEME, "ambient only mode fullscreen"))
                add(SettingSearchResult("Bell Screen Theme (Display & Theme)", "Auto, Light, Dark, or Sepia bell screen theme", "디자인", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_BELL_THEME, "bell screen theme auto light dark sepia"))
                add(SettingSearchResult("Bell Blur Animations", "Main/prep bell countdown blur animations and clock tip", "디자인", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DISPLAY_BLUR, "bell blur animation main prep clock hands"))
                add(SettingSearchResult("Bell Management & Configuration (Exam Operation)", "Configure exam subjects, bells, and muted cues", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_CONFIG, "exam operation bell management sequence areas bells mute timer playback configuration"))
                add(SettingSearchResult("Exam Hall Mode (Exam Operation)", "Exam hall seating, ambient sound, and synchronized playback", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_EXAM_HALL, "exam operation exam hall mode seat ambient noise preview"))
                add(SettingSearchResult("Saved Bell Presets (Exam Operation)", "Quickly apply, save, and manage bell preset folders", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_PRESETS, "exam operation bell management saved bell presets bookmarks folders"))
                add(SettingSearchResult("Bell Sound Management & Listening Audio (Exam Operation)", "Select or clear Period 3 13:07 listening audio and volume", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_ENGLISH_AUDIO, "exam operation bell sound management english listening audio period 3 13:07"))
                add(SettingSearchResult("Bell & Listening Volume (Exam Operation)", "Adjust independent volume for bells and listening audio", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_VOLUME, "exam operation bell sound timer listening volume"))
                add(SettingSearchResult("Audio Stream & Alarm Audio (Exam Operation)", "Alarm/media stream selection and default volume preview", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_GENERAL_AUDIO, "exam operation bell sound general alarm audio stream media volume"))
                add(SettingSearchResult("Exam Timetable & Scheduled Start (Exam Operation)", "Timetable scope, schedule preview, and auto-start time (HH:mm:ss)", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_EXAM_TIMETABLE, "exam operation exam timetable scheduled start auto start bell time"))
                add(SettingSearchResult("Keep Screen On (Exam Operation)", "Prevent screen sleep while bell sequence is active", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_KEEP_SCREEN_ON, "exam operation bell management keep screen on awake running"))
                add(SettingSearchResult("Bell Settings File (JSON Export/Import)", "Save or load bell configuration as JSON", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_BELL_JSON, "exam operation bell timer settings file json export import"))
                add(SettingSearchResult("Vibration & Haptics", "Configure schedule vibration and touch haptics", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_VIBRATION, "vibration haptics touch feedback"))
                add(SettingSearchResult("Global & Gesture Search (Convenience)", "Search schedules, groups, and sounds together", "검색", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_SEARCH, "global gesture search pull convenience"))
                add(SettingSearchResult("Remember Last Settings", "Auto-load previous settings when adding a schedule", "검색", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_REMEMBER, "remember last settings duration"))
                add(SettingSearchResult("Progress All View Layout", "Show courses and textbooks combined, stacked, or side by side", "검색", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_PROGRESS_LAYOUT, "progress layout combined stacked side by side order course textbook convenience"))
                add(SettingSearchResult("Alert on Study Goal Reached (Convenience)", "Notify once when reaching your planned study duration", "오디오", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_GOAL_ALERT, "study record goal reached alert notification"))
                add(SettingSearchResult("Mock Exam Record Time Range (Convenience)", "Choose prelim-to-end, main-to-end, or start-to-end logging", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_CONVENIENCE_MOCK_EXAM_LOG_RANGE, "mock exam study record range prelim main bell"))
                add(SettingSearchResult("Connected Study Apps (Settings)", "Register and manage external study apps for launch", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_STUDY_APPS, "connected study apps launch external app"))
                add(SettingSearchResult("Sound Library (Data Management)", "Manage device .mp3/.wav files and presets", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DATA_MANAGEMENT, "sound library custom audio mp3 wav"))
                add(SettingSearchResult("Backup & Restore (Data Management)", "Backup folder, selective export, restore, and storage cleanup", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DATA_MANAGEMENT, "backup restore json export import cache"))
                add(SettingSearchResult("Exact Alarm Permission", "Manage exact timing system permission", "권한", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_PERMISSIONS, "exact alarm permission"))
                add(SettingSearchResult("Notifications & Live Updates", "Manage notifications and Android 16/17 Live Updates", "권한", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_PERMISSIONS, "notifications live updates android 16"))
                add(SettingSearchResult("CSAT Bell Info (Timetable & 37 Bells)", "View full timetable, 37 bell specs, and bell version", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_APP_INFO_CSAT, "csat bell info timetable 37 bells"))
                add(SettingSearchResult("App Info, Version & Updates", "CSAT Time version, Play Store update check, and contact", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_APP_INFO_VERSION, "app info version play store update check latest contact email"))
                if (developerModeEnabled) {
                    add(SettingSearchResult("Developer Options (Diagnostics)", "Live update controls, 10s test alarm, and system logs", "데이터", 5, "NAVIGATE", com.example.ui.screens.SettingsCategoryId.SEARCH_INDEX_DEVELOPER, "developer options diagnostics logs build timestamp"))
                }
            }
        }
    }
    
    fun saveHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val newHistory = (listOf(trimmed) + searchHistory.filter { it != trimmed }).take(5)
        searchHistory = newHistory
        sharedPrefs.edit().putStringSet("history", newHistory.toSet()).apply()
    }

    fun removeHistoryItem(item: String) {
        val newHistory = searchHistory.filter { it != item }
        searchHistory = newHistory
        sharedPrefs.edit().putStringSet("history", newHistory.toSet()).apply()
    }

    var searchQuery by remember { mutableStateOf("") }
    var showDeveloperActivationDialog by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    // 🔙 뒤로가기 누를 때 검색어 초기화 또는 검색창 닫기 (검색 활성 상태일 때만 동작하여 편집 모드/드로어 뒤로가기 방해 방지)
    BackHandler(enabled = isSearchActive || isPreviewPulling) {
        if (searchQuery.isNotEmpty()) {
            searchQuery = ""
        } else {
            focusManager.clearFocus()
            onClose()
        }
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed == "1985020520080202") {
            onDeveloperModeToggle(true)
            Toast.makeText(
                context,
                if (isKo) "개발자 모드가 즉시 활성화되었습니다." else "Developer mode activated immediately.",
                Toast.LENGTH_SHORT
            ).show()
            searchQuery = ""
            focusManager.clearFocus()
            onClose()
        }
    }

    val isDarkCloth = forceDarkTheme ?: (MaterialTheme.colorScheme.background.luminance() < 0.5f)
    val barHeight = if (isWideScreen) 72.dp else 68.dp
    val barRadius = if (isWideScreen) 36.dp else 34.dp
    val barShape = RoundedCornerShape(barRadius)
    val isNarrowSearchBar = pillWidth != null && pillWidth < 300.dp

    // Outer backdrop dimming area
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (showBackdrop) {
                    Modifier
                        .background(Color.Black.copy(alpha = (if (isDarkCloth) 0.65f else 0.45f) * clampedProgress))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            onClose()
                        }
                } else Modifier
            ),
        contentAlignment = when {
            isWideScreen && wideStartOffset != null -> Alignment.TopStart
            isWideScreen -> Alignment.TopEnd
            else -> Alignment.TopCenter
        }
    ) {
        val containerPositionModifier = when {
            isWideScreen && wideStartOffset != null && pillWidth != null -> {
                Modifier
                    .statusBarsPadding()
                    .padding(start = wideStartOffset, top = 12.dp, bottom = 12.dp)
                    .width(pillWidth)
            }
            pillWidth != null -> {
                Modifier
                    .statusBarsPadding()
                    .padding(vertical = 12.dp)
                    .width(pillWidth)
            }
            else -> {
                Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
            }
        }

        Column(
            modifier = Modifier
                .then(containerPositionModifier)
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    // Prevent dismiss when clicking inside search container
                }
        ) {
            if (isSearchActive) {
                val barSurfaceBg = com.example.ui.theme.GlassTokens.surface(isDarkCloth, hasBackdropBlur = false)
                val primaryContentColor = if (forceDarkTheme != null) {
                    if (isDarkCloth) Color(0xFFF2F0EC) else Color(0xFF1A1A1A)
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                val secondaryContentColor = if (forceDarkTheme != null) {
                    if (isDarkCloth) Color(0xB8E6E2DC) else Color(0xA6333333)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

                // Highlighted Search Bar (상단 검색 바와 동일한 크기·테마·표면 연동)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .clothLiftElement(
                            id = if (isWideScreen) "search_overlay_input_bar_wide" else "search_overlay_input_bar_mobile",
                            shape = ClothLiftShape.RoundedRect(barRadius),
                            lift = 1.14f,
                            isExpandedDrag = false,
                            darkThemeOverride = forceDarkTheme,
                            clipOutInterior = true,
                            isSizeAnimating = isBarWidthAnimating
                        )
                        .clip(barShape)
                        .background(barSurfaceBg)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = if (isNarrowSearchBar) 18.dp else 24.dp,
                                end = if (isNarrowSearchBar) 6.dp else 10.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val inputCd = tr("검색어 입력창", "Search input")
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = if (it.length <= 200) it else it.take(200)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester)
                                .testTag("search_overlay_input")
                                .semantics { contentDescription = inputCd },
                            textStyle = TextStyle(
                                color = primaryContentColor,
                                fontSize = if (isNarrowSearchBar) 16.sp else 18.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            singleLine = true,
                            cursorBrush = SolidColor(primaryContentColor),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (searchQuery.isNotBlank()) {
                                        saveHistory(searchQuery)
                                        focusManager.clearFocus()
                                    }
                                }
                            ),
                            decorationBox = { innerTextField ->
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = if (isNarrowSearchBar) {
                                            tr("검색", "Search")
                                        } else {
                                            tr("예약, 그룹, 사운드, 설정 검색", "Search schedules, groups, sounds, settings")
                                        },
                                        color = secondaryContentColor.copy(alpha = 0.72f),
                                        fontSize = if (isNarrowSearchBar) 14.sp else 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        )
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = tr("지우기", "Clear"),
                                    tint = secondaryContentColor
                                )
                            }
                        } else {
                            IconButton(onClick = { onClose() }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = tr("닫기", "Close"),
                                    tint = secondaryContentColor
                                )
                            }
                        }
                    }
                }
            } else {
                // 제스처 프리뷰 당김 중에는 상단 "Search" 바가 그대로 보이도록 동일한 높이 공간 확보
                Spacer(modifier = Modifier.height(barHeight))
            }

            // Custom Animated Dropdown Container for Filter Chips and Search History/Results
            // 검색 바 클릭 시(isSearchActive == true) 또는 제스처 당김 시 즉시 표시
            if (isSearchActive || clampedProgress > 0.005f) {
                val effectiveAlpha = if (isSearchActive) clampedProgress.coerceAtLeast(0.15f) else clampedProgress
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = effectiveAlpha
                            translationY = (1f - clampedProgress) * -80f // Slides down smoothly
                        }
                ) {
                    // 🎯 Categorized Category Filter Chips
    val visibleCategories = remember(globalSearchEnabled, selectedTab) {
        if (globalSearchEnabled) {
            SearchCategory.values().toList()
        } else {
            when (selectedTab) {
                0, 3 -> listOf(SearchCategory.ALARM, SearchCategory.GROUP)
                1, 2 -> listOf(SearchCategory.ALARM, SearchCategory.GROUP, SearchCategory.SETTING)
                4 -> listOf(SearchCategory.SOUND)
                5 -> listOf(SearchCategory.SETTING)
                else -> listOf(SearchCategory.ALARM, SearchCategory.GROUP, SearchCategory.SETTING)
            }
        }
    }

    // Initialize/Update filters based on visible categories when globalSearchEnabled or selectedTab changes
    LaunchedEffect(visibleCategories) {
        selectedFilters = SearchFilterType.values().filter { it.category in visibleCategories }.toSet()
    }

                    if (visibleCategories.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            visibleCategories.forEach { category ->
                                val categoryFilters = SearchFilterType.values().filter { it.category == category }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(36.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(36.dp))
                                        .clickable {
                                            val allInCategorySelected = categoryFilters.all { selectedFilters.contains(it) }
                                            selectedFilters = if (allInCategorySelected) {
                                                val newFilters = selectedFilters - categoryFilters.toSet()
                                                if (newFilters.isEmpty()) selectedFilters else newFilters
                                            } else {
                                                selectedFilters + categoryFilters
                                            }
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            val icon = when(category) {
                                                SearchCategory.ALARM -> Icons.Default.MusicNote
                                                SearchCategory.GROUP -> Icons.Default.Folder
                                                SearchCategory.SOUND -> Icons.Default.LibraryMusic
                                                SearchCategory.SETTING -> Icons.Default.Settings
                                            }
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = category.localizedLabel(isKo),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            
                                            val categoryFilters = SearchFilterType.values().filter { it.category == category }
                                            val allSelected = categoryFilters.all { selectedFilters.contains(it) }
                                            
                                            Text(
                                                text = if (allSelected) tr("전체 해제", "Deselect All") else tr("전체 선택", "Select All"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                                fontSize = 10.sp
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            categoryFilters.forEach { filter ->
                                                val isSelected = selectedFilters.contains(filter)
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = {
                                                        selectedFilters = if (isSelected) {
                                                            if (selectedFilters.size > 1) selectedFilters - filter else selectedFilters
                                                        } else {
                                                            selectedFilters + filter
                                                        }
                                                    },
                                                    label = {
                                                        Text(
                                                            text = filter.localizedLabel(isKo),
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                            )
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(36.dp),
                                                    leadingIcon = if (isSelected) {
                                                        {
                                                            Icon(
                                                                imageVector = Icons.Default.Check,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    } else null,
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                    ),
                                                    modifier = Modifier.height(30.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // 🔍 검색 필터링 및 랭킹 결과를 remember로 메모이제이션하여 애니메이션 프레임마다 불필요한 재연산 방지
                    val queryTerms = remember(searchQuery) {
                        searchQuery.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    }
                    val daySnapshot = remember(searchQuery) {
                        val cal = Calendar.getInstance()
                        val today = cal.get(Calendar.DAY_OF_WEEK)
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        val tomorrow = cal.get(Calendar.DAY_OF_WEEK)
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        val dayAfter = cal.get(Calendar.DAY_OF_WEEK)
                        DayOfWeekSnapshot(today, tomorrow, dayAfter)
                    }

                    val includeAlarmsAndGroups = globalSearchEnabled || (selectedTab != 4 && selectedTab != 5)
                    val includeSoundFiles = globalSearchEnabled || selectedTab == 4
                    val includeSettings = globalSearchEnabled || selectedTab == 5 || selectedTab == 1 || selectedTab == 2

                    val matchingSchedules = remember(
                        schedules,
                        queryTerms,
                        selectedFilters,
                        includeAlarmsAndGroups,
                        daySnapshot
                    ) {
                        if (!includeAlarmsAndGroups || queryTerms.isEmpty()) {
                            emptyList()
                        } else {
                            schedules.filter { schedule ->
                                queryTerms.any { term ->
                                    matchesAlarmSearch(schedule, term, selectedFilters, daySnapshot)
                                }
                            }
                        }
                    }

                    val matchingGroups = remember(
                        groups,
                        queryTerms,
                        selectedFilters,
                        includeAlarmsAndGroups
                    ) {
                        if (!includeAlarmsAndGroups || queryTerms.isEmpty()) {
                            emptyList()
                        } else {
                            groups.filter { group ->
                                queryTerms.any { term ->
                                    matchesGroupSearch(group, term, selectedFilters)
                                }
                            }
                        }
                    }

                    val matchingSounds = remember(
                        customSounds,
                        queryTerms,
                        selectedFilters,
                        includeSoundFiles
                    ) {
                        if (!includeSoundFiles || queryTerms.isEmpty()) {
                            emptyList()
                        } else {
                            val checkFileName = selectedFilters.contains(SearchFilterType.SOUND_FILE_NAME)
                            val checkExt = selectedFilters.contains(SearchFilterType.SOUND_EXT)
                            if (!checkFileName && !checkExt) {
                                emptyList()
                            } else {
                                customSounds.filter { sound ->
                                    val normName = normalizeSearchToken(sound.name)
                                    val ext = sound.uriPath.substringAfterLast(".").lowercase()
                                    queryTerms.any { term ->
                                        val tokens = splitSearchTokens(term)
                                        (checkFileName && (sound.name.contains(term, ignoreCase = true) || (tokens.isNotEmpty() && tokens.all { normName.contains(it) }))) ||
                                            (checkExt && ext.contains(term.trim().removePrefix("."), ignoreCase = true))
                                    }
                                }
                            }
                        }
                    }

                    val matchingSettings = remember(
                        allSettings,
                        queryTerms,
                        selectedFilters,
                        includeSettings
                    ) {
                        if (!includeSettings || queryTerms.isEmpty()) {
                            emptyList()
                        } else {
                            val catFilterActive = selectedFilters.any { it.category == SearchCategory.SETTING }
                            if (!catFilterActive) {
                                emptyList()
                            } else {
                                allSettings.mapNotNull { setting ->
                                    val matchesCategory = when (setting.category) {
                                        "디자인" -> selectedFilters.contains(SearchFilterType.SETTING_DESIGN) || selectedFilters.contains(SearchFilterType.SETTING_NAME)
                                        "오디오" -> selectedFilters.contains(SearchFilterType.SETTING_AUDIO) || selectedFilters.contains(SearchFilterType.SETTING_NAME)
                                        "데이터" -> selectedFilters.contains(SearchFilterType.SETTING_DATA) || selectedFilters.contains(SearchFilterType.SETTING_NAME)
                                        "검색" -> selectedFilters.contains(SearchFilterType.SETTING_SEARCH) || selectedFilters.contains(SearchFilterType.SETTING_NAME)
                                        "권한" -> selectedFilters.contains(SearchFilterType.SETTING_PERMISSION) || selectedFilters.contains(SearchFilterType.SETTING_NAME)
                                        else -> selectedFilters.contains(SearchFilterType.SETTING_NAME)
                                    }
                                    if (!matchesCategory) {
                                        null
                                    } else {
                                        val bestScore = queryTerms.maxOfOrNull { term -> scoreSettingMatch(setting, term) } ?: 0
                                        if (bestScore > 0) setting to bestScore else null
                                    }
                                }
                                    .sortedByDescending { it.second }
                                    .map { it.first }
                            }
                        }
                    }

                    // Search History or Search Results Panel
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                        shape = RoundedCornerShape(36.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 6.dp
                    ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (searchQuery.isBlank()) {
                        // History View
                        item {
                            Text(
                                text = tr("최근 검색어", "Recent Searches"),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        if (searchHistory.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tr("검색 이력이 없습니다", "No recent searches"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(searchHistory) { historyItem ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { searchQuery = historyItem },
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = historyItem,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        IconButton(
                                            onClick = { removeHistoryItem(historyItem) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = tr("삭제", "Delete"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Results View
                        val trimmedQuery = searchQuery.trim()
                        val isDeveloperModeQuery = trimmedQuery == "20080202" || trimmedQuery == "1985020520080202"

                        if (isDeveloperModeQuery) {
                            item {
                                Text(
                                    text = "System Utilities",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 2.dp)
                                )
                            }
                            item {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (trimmedQuery == "1985020520080202") {
                                                onDeveloperModeToggle(true)
                                                Toast.makeText(
                                                    context,
                                                    if (isKo) "개발자 모드가 즉시 활성화되었습니다." else "Developer mode activated immediately.",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                searchQuery = ""
                                                onClose()
                                            } else {
                                                showDeveloperActivationDialog = true
                                            }
                                        },
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Settings,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (trimmedQuery == "1985020520080202") "Direct Activate Developer Mode" else "Activate BuildProp Modifier (Reboot Effect)",
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (trimmedQuery == "1985020520080202") tr("애니메이션/키 입력 없이 즉시 개발자 모드 활성화", "Activate developer mode immediately without prompt") else "Run simulated system patch & modification sequence",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (matchingSchedules.isEmpty() && matchingGroups.isEmpty() && matchingSounds.isEmpty() && matchingSettings.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tr("검색 결과가 없습니다", "No search results found"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            // Section 1: Matching Alarms
                            if (matchingSchedules.isNotEmpty()) {
                                item {
                                    Text(
                                        text = if (isKo) "예약 (${matchingSchedules.size})" else "Schedules (${matchingSchedules.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                                items(matchingSchedules) { schedule ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                saveHistory(searchQuery)
                                                onClickSchedule(schedule)
                                                onClose()
                                            },
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MusicNote,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = schedule.title.ifEmpty { tr("제목 없음", "Untitled") },
                                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                val optionLabel = when (schedule.cardDisplayMode) {
                                                    "SOUND_VISUAL" -> tr("사운드 비주얼", "Sound Visual")
                                                    "STATUS_BADGE" -> if (isKo) "뱃지: ${schedule.badgeText?.ifBlank { "01" } ?: "01"}" else "Badge: ${schedule.badgeText?.ifBlank { "01" } ?: "01"}"
                                                    "DAY_CHIPS" -> tr("요일 칩", "Day Chips")
                                                    else -> tr("남은 시간", "Countdown")
                                                }
                                                Text(
                                                    text = if (schedule.memo.isNotEmpty()) "${schedule.memo} · $optionLabel" else optionLabel,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = "%02d:%02d".format(schedule.hour, schedule.minute),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.secondary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // Section 2: Matching Groups
                            if (matchingGroups.isNotEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isKo) "그룹 (${matchingGroups.size})" else "Groups (${matchingGroups.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                                items(matchingGroups) { group ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                saveHistory(searchQuery)
                                                onClickGroup(group)
                                                onClose()
                                            },
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = group.name,
                                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                val unsetLabel = tr("미설정", "Unset")
                                                val groupOptionLabel = when (group.cardDisplayMode) {
                                                    "D_DAY", "DDAY" -> {
                                                        if (!group.dDayTitle.isNullOrBlank()) "${group.dDayTitle} (${group.targetDate ?: unsetLabel})" else "D-Day: ${group.targetDate ?: unsetLabel}"
                                                    }
                                                    "TIME_RANGE" -> tr("시간 범위", "Time Range")
                                                    "CATEGORY_ICON" -> tr("카테고리 아이콘", "Category Icon")
                                                    "NEXT_ALARM" -> tr("다음 예약", "Next Schedule")
                                                    else -> tr("진행률 링", "Progress Ring")
                                                }
                                                Text(
                                                    text = groupOptionLabel,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Section 3: Matching Sound Files
                            if (matchingSounds.isNotEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isKo) "사운드 파일 (${matchingSounds.size})" else "Sound Files (${matchingSounds.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                                items(matchingSounds) { sound ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                saveHistory(searchQuery)
                                                onClickCustomSound(sound)
                                                onClose()
                                            },
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.LibraryMusic,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = sound.name,
                                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (sound.durationSeconds > 0) {
                                                    Text(
                                                        text = if (isKo) "${sound.durationSeconds}초" else "${sound.durationSeconds}s",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Section 4: Matching Settings
                            if (matchingSettings.isNotEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (isKo) "설정 (${matchingSettings.size})" else "Settings (${matchingSettings.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                                items(matchingSettings) { setting ->
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                saveHistory(searchQuery)
                                                onSelectSetting(setting)
                                                onClose()
                                            },
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Settings,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.outline,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = setting.title,
                                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = setting.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Default.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

    if (showDeveloperActivationDialog) {
        DeveloperActivationDialog(
            onDismiss = { showDeveloperActivationDialog = false },
            onActivated = {
                onDeveloperModeToggle(true)
                showDeveloperActivationDialog = false
                onClose()
            },
            onActivationFailure = onActivationFailure
        )
    }
}

@Composable
fun DeveloperActivationDialog(
    onDismiss: () -> Unit,
    onActivated: () -> Unit,
    onActivationFailure: (String?) -> Unit
) {
    val context = LocalContext.current
    var currentStep by remember { mutableStateOf(1) } // 1: Step 1 Simulation, 2: Key Input, 3: Step 3 Simulation, 4: Done
    var terminalText by remember { mutableStateOf("") }
    var confirmationInput by remember { mutableStateOf("") }
    var isSimulating by remember { mutableStateOf(false) }
    
    var failureCount by remember { mutableStateOf(0) }
    var currentQuestion by remember { mutableStateOf("서명 키 입력") }
    var errorMessage by remember { mutableStateOf("") }
    
    val scrollState = rememberScrollState()

    val questions = listOf(
        "Android MCP 보안 무결성 검증 (Level 4): %d차 보안 알고리즘 키 입력",
        "BuildPropModifier_Enabled_Reboot 보안 정책에 따른 %d차 키 입력",
        "Kernel Boot-Loop Protection Key 입력 (Phase %d)",
        "Encrypted System Partition Access Key 입력 (Iteration %d)",
        "Security Policy Algorithm Verification Code (%d)",
        "DEX OS Integrity Checksum (%d) 입력",
        "ARMv9-A Realm Management Extension Key (%d)",
        "TEE (Trusted Execution Environment) Sync Key (%d)",
        "Zygote Process Security Token (%d) 입력",
        "SELinux Enforcing Mode Override Key (%d)"
    )

    // Trigger simulation automatically when starting Step 1 or Step 3
    LaunchedEffect(currentStep) {
        if (currentStep == 1 || currentStep == 3) {
            isSimulating = true
            val hexBlocks = listOf(
                "0x89AF21", "0x44B100", "0x00FF12", "0x90C8B1",
                "0x1102A9", "0x7F0001", "0xEEDDF2", "0x000000"
            ).joinToString("\n") { "HEX MEMORY BLOCK: $it" }
            terminalText = "Loading sys_patch.bin from /system/etc/security...\n$hexBlocks\n" +
                "[REMOVE] /system/build.prop.bak\n[REMOVE] /dev/block/by-name/fake_partition\n\nWriting code...\n\n"

            try {
                val totalTicks = kotlin.random.Random.nextLong(64_000L, 81_001L) / 100L
                for (i in 0 until totalTicks) {
                    val rv = kotlin.random.Random.nextInt(0, 101)
                    val value = if (rv == 100) "null" else String.format(java.util.Locale.US, "%02d", rv)
                    terminalText += "$value "
                    kotlinx.coroutines.delay(100L)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            
            isSimulating = false
            if (currentStep == 1) {
                currentStep = 2
            } else if (currentStep == 3) {
                currentStep = 4
                onActivated() // Trigger activation
                val hex = Integer.toHexString(java.util.Random().nextInt())
                android.widget.Toast.makeText(context, "FATAL: KERNEL EXCEPTION AT 0x$hex - BuildPropModifier_Enabled_Reboot:True", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    // Auto-scroll the terminal text
    LaunchedEffect(terminalText) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    AlertDialog(
        onDismissRequest = { /* 외부 터치로 인한 닫기 방지 */ },
        properties = DialogProperties(
            securePolicy = SecureFlagPolicy.SecureOn
        ),
        title = {
            Text(
                text = when (currentStep) {
                    1 -> "System Patch Execution (Step 1/2)"
                    2 -> "Developer Signature Verification"
                    3 -> "Finalizing System Patch (Step 2/2)"
                    else -> "Developer Mode Activated"
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                if (currentStep == 1 || currentStep == 3) {
                    // Terminal Screen
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black)
                            .border(1.dp, Color.Green.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                        ) {
                            Text(
                                text = terminalText,
                                color = Color.Green,
                                style = TextStyle(
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = tr("이 작업은 수십 초 이상 소요될 수 있습니다. 창을 닫지 마세요.", "This operation may take several seconds. Do not close this dialog."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (currentStep == 2) {
                    Text(
                        text = if (failureCount == 0)
                            tr(
                                "1차 패치가 정상적으로 로드되었습니다. 최종 활성화를 위한 개발자 서명 키(Signature Key)를 입력하십시오.",
                                "Phase 1 patch loaded. Enter the Developer Signature Key for final activation."
                            )
                        else
                            currentQuestion,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    if (errorMessage.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            style = TextStyle(
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedTextField(
                        value = confirmationInput,
                        onValueChange = { input ->
                            // 🚫 클립보드/이모지 등 특수 입력 원천 차단 (단순 텍스트/숫자/기호만 허용)
                            val filtered = input.filter { it.isLetter() || it.isDigit() }
                            confirmationInput = filtered
                        },
                        label = { Text("System Verification Code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrect = false
                        ),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (currentStep == 2) {
                Button(
                    onClick = {
                        if (confirmationInput.trim() == "CristianoRonaldoDosSantosAveiro") {
                            currentStep = 3
                        } else {
                            failureCount++
                            val hex = Integer.toHexString(java.util.Random().nextInt())
                            val error = "FATAL: KERNEL EXCEPTION AT 0x$hex - BuildPropModifier_Enabled_Reboot:False"
                            errorMessage = error
                            onActivationFailure(error)
                            
                            if (failureCount >= 20) {
                                (context as? Activity)?.finish()
                            } else {
                                currentQuestion = questions.random().format(failureCount)
                                confirmationInput = ""
                            }
                        }
                    },
                    enabled = confirmationInput.isNotBlank()
                ) {
                    Text("ACTIVATE")
                }
            }
        },
        dismissButton = {
            if (!isSimulating) {
                TextButton(onClick = onDismiss) {
                    Text(tr("취소", "Cancel"))
                }
            }
        }
    )
}

private val DAY_NAMES_SHORT = mapOf(1 to "일", 2 to "월", 3 to "화", 4 to "수", 5 to "목", 6 to "금", 7 to "토")
private val DAY_NAMES_FULL = mapOf(1 to "일요일", 2 to "월요일", 3 to "화요일", 4 to "수요일", 5 to "목요일", 6 to "금요일", 7 to "토요일")
private val DAY_NAMES_EN = mapOf(1 to "sunday", 2 to "monday", 3 to "tuesday", 4 to "wednesday", 5 to "thursday", 6 to "friday", 7 to "saturday")

private fun matchesAlarmSearch(
    schedule: SoundSchedule,
    query: String,
    selectedFilters: Set<SearchFilterType>,
    daySnapshot: DayOfWeekSnapshot
): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return false
    val tokens = splitSearchTokens(q)

    // 1. Title / Name + 타종(BELL) 예약 유형 및 시작 노드 매칭
    if (selectedFilters.contains(SearchFilterType.NAME)) {
        if (schedule.title.contains(q, ignoreCase = true)) return true
        val normTitle = normalizeSearchToken(schedule.title)
        if (tokens.isNotEmpty() && tokens.all { normTitle.contains(it) }) return true
        if (schedule.normalizedReservationType() == "BELL") {
            val bellActionKeywords = "타종 수능타종 시뮬레이션 bell csat ${schedule.bellStartNodeId.orEmpty()}"
            if (bellActionKeywords.contains(q, ignoreCase = true)) return true
        }
    }

    // 2. Memo
    if (selectedFilters.contains(SearchFilterType.MEMO)) {
        if (schedule.memo.contains(q, ignoreCase = true)) return true
        val normMemo = normalizeSearchToken(schedule.memo)
        if (tokens.isNotEmpty() && tokens.all { normMemo.contains(it) }) return true
    }

    // 3. Audio Title / File Name
    if (selectedFilters.contains(SearchFilterType.AUDIO)) {
        if (schedule.soundTitle.contains(q, ignoreCase = true)) return true
        val normSound = normalizeSearchToken(schedule.soundTitle)
        if (tokens.isNotEmpty() && tokens.all { normSound.contains(it) }) return true
    }

    // 4. Alarm Time (Hour & Minute)
    if (selectedFilters.contains(SearchFilterType.TIME)) {
        val hourStr = schedule.hour.toString()
        val hour02 = "%02d".format(schedule.hour)
        val minuteStr = schedule.minute.toString()
        val minute02 = "%02d".format(schedule.minute)
        val timeFormatted = "%02d:%02d".format(schedule.hour, schedule.minute)
        val hourKorean = "${schedule.hour}시"
        val minuteKorean = "${schedule.minute}분"
        val amPmKorean = if (schedule.hour < 12) "오전" else "오후"
        val amPmEn = if (schedule.hour < 12) "am" else "pm"
        val hour12 = if (schedule.hour % 12 == 0) 12 else schedule.hour % 12
        val time12Korean = "$amPmKorean ${hour12}시"
        val time12En = "$hour12 $amPmEn"

        if (hourStr == q || hour02 == q || hourKorean.contains(q) || time12Korean.contains(q) || time12En.contains(q, ignoreCase = true) || amPmEn.equals(q, ignoreCase = true)) return true
        if (minuteStr == q || minute02 == q || minuteKorean.contains(q)) return true
        if (timeFormatted.contains(q)) return true
    }

    // 5. Ringing Days (사전 계산된 요일 스냅샷 사용으로 Calendar.getInstance 반복 생성 제거)
    if (selectedFilters.contains(SearchFilterType.DAYS)) {
        val qLower = q.lowercase()
        val activeDaysList = schedule.activeDays

        val isEveryday = activeDaysList.size == 7 || activeDaysList.isEmpty()
        val isWeekday = activeDaysList.containsAll(listOf(2, 3, 4, 5, 6)) && activeDaysList.size == 5
        val isWeekend = activeDaysList.containsAll(listOf(1, 7)) && activeDaysList.size == 2

        if (q == "매일" || q == "하루" || q == "항상" || qLower == "daily" || qLower == "everyday") {
            if (isEveryday) return true
        }
        if (q == "평일" || q == "주중" || qLower == "weekdays" || qLower == "weekday") {
            if (isWeekday || isEveryday) return true
        }
        if (q == "주말" || q == "휴일" || qLower == "weekends" || qLower == "weekend") {
            if (isWeekend || isEveryday) return true
        }
        if (q == "오늘" || qLower == "today") {
            if (isEveryday || activeDaysList.contains(daySnapshot.todayDayOfWeek)) return true
        }
        if (q == "내일" || qLower == "tomorrow") {
            if (isEveryday || activeDaysList.contains(daySnapshot.tomorrowDayOfWeek)) return true
        }
        if (q == "모레") {
            if (isEveryday || activeDaysList.contains(daySnapshot.dayAfterTomorrowDayOfWeek)) return true
        }

        for (dayInt in activeDaysList) {
            val shortName = DAY_NAMES_SHORT[dayInt] ?: ""
            val fullName = DAY_NAMES_FULL[dayInt] ?: ""
            val enName = DAY_NAMES_EN[dayInt] ?: ""
            if (shortName == q || fullName == q || fullName.contains(q) || (qLower.length >= 2 && enName.startsWith(qLower))) {
                return true
            }
        }

        if (isEveryday) {
            if (DAY_NAMES_SHORT.values.any { it == q } || DAY_NAMES_FULL.values.any { it == q || it.contains(q) } || (qLower.length >= 2 && DAY_NAMES_EN.values.any { it.startsWith(qLower) })) {
                return true
            }
        }
    }

    // 6. Audio Playback Device
    if (selectedFilters.contains(SearchFilterType.DEVICE)) {
        val device = schedule.audioOutputDevice
        val deviceKeywords = when {
            device == "SPEAKER" || device == "BUILTIN_SPEAKER" -> "스피커 speaker"
            device == "HEADSET" -> "헤드셋 이어폰 headset earphones"
            device.startsWith("BT_") -> "블루투스 bluetooth"
            else -> "기본 디바이스 default device"
        }
        if (device.contains(q, ignoreCase = true) || deviceKeywords.contains(q, ignoreCase = true)) return true
    }

    // 7. Card Display Mode / Badge Text
    if (selectedFilters.contains(SearchFilterType.CARD_OPTION)) {
        val mode = schedule.cardDisplayMode ?: "COUNTDOWN"
        val modeKorean = when (mode) {
            "COUNTDOWN" -> "남은 시간 카운트다운 남은시간 countdown timer"
            "SOUND_VISUAL" -> "사운드 비주얼 사운드비주얼 음파 비주얼 sound_visual visual sound"
            "STATUS_BADGE" -> "순번 뱃지 단계 뱃지 순번/단계 뱃지 뱃지 badge status_badge ${schedule.badgeText ?: ""}"
            "DAY_CHIPS" -> "요일 칩 요일칩 day_chips chips"
            else -> mode
        }
        if (mode.contains(q, ignoreCase = true) || modeKorean.contains(q, ignoreCase = true)) return true
        if (!schedule.badgeText.isNullOrBlank() && schedule.badgeText.contains(q, ignoreCase = true)) return true
    }

    return false
}

private fun matchesGroupSearch(
    group: SoundGroup,
    query: String,
    selectedFilters: Set<SearchFilterType>
): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return false
    val tokens = splitSearchTokens(q)

    // 1. Group Name
    if (selectedFilters.contains(SearchFilterType.GROUP_NAME)) {
        if (group.name.contains(q, ignoreCase = true)) return true
        val normName = normalizeSearchToken(group.name)
        if (tokens.isNotEmpty() && tokens.all { normName.contains(it) }) return true
    }

    // 2. Group Card Option (D-Day, Time Range, Progress Ring, Category Icon, Next Alarm)
    if (selectedFilters.contains(SearchFilterType.GROUP_CARD_OPTION)) {
        val mode = group.cardDisplayMode ?: "PROGRESS_RING"
        val modeKorean = when (mode) {
            "D_DAY", "DDAY" -> "d-day dday 디데이 카운트다운 타이머 d_day ${group.targetDate ?: ""} ${group.dDayTitle ?: ""}"
            "TIME_RANGE" -> "시간 범위 시간범위 time_range range"
            "PROGRESS_RING" -> "진행률 프로그레스 링 진행률 링 달성률 progress_ring ring"
            "CATEGORY_ICON" -> "카테고리 아이콘 아이콘 category_icon icon"
            "NEXT_ALARM" -> "다음 알람 다음알람 다음 예약 next_alarm"
            else -> mode
        }
        if (mode.contains(q, ignoreCase = true) || modeKorean.contains(q, ignoreCase = true)) return true
        if (!group.targetDate.isNullOrBlank() && group.targetDate.contains(q, ignoreCase = true)) return true
        if (!group.dDayTitle.isNullOrBlank() && group.dDayTitle.contains(q, ignoreCase = true)) return true
    }

    return false
}
