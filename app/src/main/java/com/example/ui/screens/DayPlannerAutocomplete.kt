package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

internal data class DayPlannerSubjectOption(
    val id: String,
    val name: String
)

internal data class DayPlannerMaterialOption(
    val id: String,
    val title: String,
    val isLecture: Boolean,
    val institution: String,
    val instructor: String,
    val subjectIds: Set<String>
)

internal data class DayPlannerSuggestion(
    val id: String,
    val value: String,
    val badge: String? = null
)

private val CHOSEONG = charArrayOf(
    'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ',
    'ㅅ', 'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
)

private fun normalizeSearchText(raw: String): String =
    raw.trim()
        .lowercase()
        .replace(Regex("[\\s·•.,_/\\-()]+"), "")
        .replace('Ⅰ', '1')
        .replace('ⅰ', '1')
        .replace('Ⅱ', '2')
        .replace('ⅱ', '2')
        .replace('Ⅲ', '3')
        .replace('ⅲ', '3')

private fun extractChoseong(text: String): String {
    val sb = StringBuilder(text.length)
    for (ch in text) {
        when (ch) {
            in '가'..'힣' -> sb.append(CHOSEONG[(ch - '가') / 588])
            in 'ㄱ'..'ㅎ', in '0'..'9', in 'a'..'z', in 'A'..'Z' -> sb.append(ch.lowercaseChar())
            'Ⅰ', 'ⅰ' -> sb.append('1')
            'Ⅱ', 'ⅱ' -> sb.append('2')
            'Ⅲ', 'ⅲ' -> sb.append('3')
        }
    }
    return sb.toString()
}

private fun containsHangulJamo(text: String): Boolean =
    text.any { it in 'ㄱ'..'ㅎ' }

/**
 * 글자 순서가 유지되는 부분 수열 매칭 점수.
 * 매칭되지 않으면 null, 매칭되면 낮은 값일수록 유사도가 높음.
 */
private fun subsequenceRank(query: String, target: String): Int? {
    if (query.length < 2 || query.length > target.length) return null
    var qi = 0
    var firstMatch = -1
    var lastMatch = -1
    for (ti in target.indices) {
        if (target[ti] == query[qi]) {
            if (firstMatch == -1) firstMatch = ti
            lastMatch = ti
            qi++
            if (qi == query.length) break
        }
    }
    if (qi != query.length) return null
    val span = (lastMatch - firstMatch + 1) - query.length
    return firstMatch * 2 + span
}

private fun computeSimilarityScore(
    rawQuery: String,
    normalizedQuery: String,
    choseongQuery: String?,
    candidate: String
): Int? {
    val trimmedCandidate = candidate.trim()
    if (trimmedCandidate.isEmpty()) return null
    if (trimmedCandidate.equals(rawQuery, ignoreCase = true)) return null

    val normCandidate = normalizeSearchText(trimmedCandidate)
    if (normCandidate.isEmpty()) return null

    return when {
        trimmedCandidate.startsWith(rawQuery, ignoreCase = true) -> 10 + trimmedCandidate.length
        normCandidate.startsWith(normalizedQuery) -> 20 + normCandidate.length
        trimmedCandidate.contains(rawQuery, ignoreCase = true) -> {
            val idx = trimmedCandidate.indexOf(rawQuery, ignoreCase = true).coerceAtLeast(0)
            40 + idx
        }
        normCandidate.contains(normalizedQuery) -> {
            val idx = normCandidate.indexOf(normalizedQuery).coerceAtLeast(0)
            50 + idx
        }
        choseongQuery != null -> {
            val candidateChoseong = extractChoseong(trimmedCandidate)
            when {
                candidateChoseong.startsWith(choseongQuery) -> 70 + candidateChoseong.length
                candidateChoseong.contains(choseongQuery) -> {
                    val idx = candidateChoseong.indexOf(choseongQuery).coerceAtLeast(0)
                    80 + idx
                }
                else -> null
            }
        }
        else -> subsequenceRank(normalizedQuery, normCandidate)?.let { 100 + it }
    }
}

internal fun filterSubjectSuggestions(
    query: String,
    subjects: List<DayPlannerSubjectOption>,
    maxCount: Int = 6
): List<DayPlannerSuggestion> {
    val rawQuery = query.trim()
    if (rawQuery.isEmpty() || subjects.isEmpty()) return emptyList()

    val normQuery = normalizeSearchText(rawQuery)
    if (normQuery.isEmpty()) return emptyList()
    val choseongQuery = if (containsHangulJamo(rawQuery)) extractChoseong(rawQuery) else null

    val seenNames = HashSet<String>()
    return subjects
        .asSequence()
        .mapNotNull { subject ->
            val score = computeSimilarityScore(rawQuery, normQuery, choseongQuery, subject.name)
                ?: return@mapNotNull null
            Triple(score, subject.name.length, subject)
        }
        .sortedWith(compareBy<Triple<Int, Int, DayPlannerSubjectOption>> { it.first }.thenBy { it.second }.thenBy { it.third.name })
        .filter { seenNames.add(it.third.name.trim().lowercase()) }
        .take(maxCount)
        .map { (_, _, subject) ->
            DayPlannerSuggestion(
                id = subject.id,
                value = subject.name.trim()
            )
        }
        .toList()
}

internal fun filterMaterialSuggestions(
    query: String,
    categoryText: String,
    subjects: List<DayPlannerSubjectOption>,
    materials: List<DayPlannerMaterialOption>,
    lectureLabel: String,
    bookLabel: String,
    maxCount: Int = 6
): List<DayPlannerSuggestion> {
    val rawQuery = query.trim()
    if (rawQuery.isEmpty() || materials.isEmpty()) return emptyList()

    val normQuery = normalizeSearchText(rawQuery)
    if (normQuery.isEmpty()) return emptyList()
    val choseongQuery = if (containsHangulJamo(rawQuery)) extractChoseong(rawQuery) else null

    val normCategory = normalizeSearchText(categoryText)
    val matchingSubjectIds = if (normCategory.isNotEmpty()) {
        subjects
            .filter { normalizeSearchText(it.name) == normCategory }
            .map { it.id }
            .toSet()
    } else {
        emptySet()
    }

    val seenTitles = HashSet<String>()
    return materials
        .asSequence()
        .mapNotNull { material ->
            val title = material.title.trim()
            if (title.isEmpty() || title.equals(rawQuery, ignoreCase = true)) return@mapNotNull null

            val titleScore = computeSimilarityScore(rawQuery, normQuery, choseongQuery, title)
            val metaScore = if (titleScore == null) {
                val instScore = computeSimilarityScore(rawQuery, normQuery, choseongQuery, material.institution)
                val teacherScore = computeSimilarityScore(rawQuery, normQuery, choseongQuery, material.instructor)
                listOfNotNull(instScore, teacherScore).minOrNull()?.plus(60)
            } else {
                null
            }
            val baseScore = titleScore ?: metaScore ?: return@mapNotNull null
            val subjectBoost = if (matchingSubjectIds.isNotEmpty() && material.subjectIds.any { it in matchingSubjectIds }) {
                -35
            } else {
                0
            }
            Triple(baseScore + subjectBoost, title.length, material)
        }
        .sortedWith(compareBy<Triple<Int, Int, DayPlannerMaterialOption>> { it.first }.thenBy { it.second }.thenBy { it.third.title })
        .filter { seenTitles.add(it.third.title.trim().lowercase()) }
        .take(maxCount)
        .map { (_, _, material) ->
            DayPlannerSuggestion(
                id = material.id,
                value = material.title.trim(),
                badge = if (material.isLecture) lectureLabel else bookLabel
            )
        }
        .toList()
}

/**
 * 입력창 바로 아래에 포커스를 빼앗지 않는 팝업 알약 추천 바를 띄우는 용지 입력 필드.
 */
@Composable
internal fun AutocompletePaperField(
    value: String,
    onValueChange: (String) -> Unit,
    suggestions: List<DayPlannerSuggestion>,
    modifier: Modifier = Modifier,
    popupTagPrefix: String = "day_planner_autocomplete",
    placeholder: String = "",
    fontSize: TextUnit = 14.sp,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Next,
    onMoveNext: (() -> Unit)? = null,
    onMovePrevious: (() -> Unit)? = null,
    onFocusStateChange: (Boolean) -> Unit = {}
) {
    val colors = LocalPaperPalette.current
    val density = LocalDensity.current
    val gapPx = remember(density) { with(density) { 4.dp.roundToPx() } }

    var isFocused by remember { mutableStateOf(false) }
    var suppressedQuery by remember { mutableStateOf<String?>(null) }
    var fieldHeightPx by remember { mutableIntStateOf(0) }

    val shouldShowPopup = enabled &&
        isFocused &&
        suggestions.isNotEmpty() &&
        value.trim().isNotEmpty() &&
        value != suppressedQuery

    Box(
        modifier = modifier
            .fillMaxHeight()
            .onSizeChanged { fieldHeightPx = it.height },
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = { next ->
                if (suppressedQuery != null && next != suppressedQuery) {
                    suppressedQuery = null
                }
                onValueChange(next)
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Tab, Key.Enter, Key.NumPadEnter -> {
                            val handler = if (event.isShiftPressed) onMovePrevious else onMoveNext
                            if (handler != null) {
                                handler()
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }
                .onFocusChanged { focusState ->
                    isFocused = focusState.isFocused
                    if (!focusState.isFocused) {
                        suppressedQuery = null
                    }
                    onFocusStateChange(focusState.isFocused)
                }
                .testTag("${popupTagPrefix}_input"),
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onNext = { onMoveNext?.invoke() },
                onDone = { onMoveNext?.invoke() }
            ),
            textStyle = TextStyle(
                color = colors.text,
                fontSize = fontSize,
                lineHeight = fontSize * 1.5f
            ),
            cursorBrush = SolidColor(colors.text),
            decorationBox = { inner ->
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(text = placeholder, fontSize = fontSize, color = colors.hint, maxLines = 1)
                    }
                    inner()
                }
            }
        )

        if (shouldShowPopup) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, fieldHeightPx + gapPx),
                properties = PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    clippingEnabled = true
                )
            ) {
                SuggestionPillPopupBar(
                    suggestions = suggestions,
                    popupTagPrefix = popupTagPrefix,
                    onSelect = { suggestion ->
                        suppressedQuery = suggestion.value
                        onValueChange(suggestion.value)
                    }
                )
            }
        }
    }
}

@Composable
private fun SuggestionPillPopupBar(
    suggestions: List<DayPlannerSuggestion>,
    popupTagPrefix: String,
    onSelect: (DayPlannerSuggestion) -> Unit
) {
    val isDark = LocalPaperPalette.current.isDark
    val containerColor = if (isDark) Color(0xFF262930) else Color(0xFFFFFFFF)
    val borderColor = if (isDark) Color(0xFF3E434E) else Color(0xFFDADCD8)
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = if (isDark) Color(0xFFF0F2F5) else Color(0xFF222422)

    Surface(
        shape = CircleShape,
        color = containerColor,
        shadowElevation = if (isDark) 10.dp else 8.dp,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .widthIn(max = 328.dp)
            .testTag("${popupTagPrefix}_popup")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            suggestions.forEachIndexed { idx, suggestion ->
                SuggestionPillChip(
                    suggestion = suggestion,
                    primary = primary,
                    onSurface = onSurface,
                    isDark = isDark,
                    onClick = { onSelect(suggestion) },
                    modifier = Modifier.testTag("${popupTagPrefix}_suggestion_$idx")
                )
            }
        }
    }
}

@Composable
private fun SuggestionPillChip(
    suggestion: DayPlannerSuggestion,
    primary: Color,
    onSurface: Color,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = primary.copy(alpha = if (isDark) 0.22f else 0.11f)
    val badgeBg = primary.copy(alpha = if (isDark) 0.30f else 0.16f)

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillBg)
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (!suggestion.badge.isNullOrBlank()) {
                Text(
                    text = suggestion.badge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeBg)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            Text(
                text = suggestion.value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 190.dp)
            )
        }
    }
}
