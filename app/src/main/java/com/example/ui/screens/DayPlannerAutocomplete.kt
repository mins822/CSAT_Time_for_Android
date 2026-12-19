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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * 입력창 바로 아래에 포커스를 빼앗지 않는 팝업 알약 추천 바를 띄우는 용지 입력 필드.
 *
 * - 쉼표(`,`)로 여러 항목을 구분해 입력할 수 있으며, 마지막 쉼표 뒤의 활성 토큰을 기준으로 추천을 띄웁니다.
 * - 추천 선택 시 커서를 자연스럽게 입력 끝으로 이동시켜 이어서 `, `를 입력해 항목을 추가할 수 있습니다.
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
    onSuggestionSelected: ((DayPlannerSuggestion) -> String)? = null,
    onCommit: (() -> Unit)? = null,
    onFocusStateChange: (Boolean) -> Unit = {}
) {
    val colors = LocalPaperPalette.current
    val density = LocalDensity.current
    val gapPx = remember(density) { with(density) { 4.dp.roundToPx() } }

    var isFocused by remember { mutableStateOf(false) }
    var suppressedValue by remember { mutableStateOf<String?>(null) }
    var fieldHeightPx by remember { mutableIntStateOf(0) }
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    if (textFieldValue.text != value) {
        textFieldValue = TextFieldValue(text = value, selection = TextRange(value.length))
        if (suppressedValue != value) {
            suppressedValue = null
        }
    }

    val activeToken = remember(value) { splitCommaInput(value).activeToken }
    val shouldShowPopup = enabled &&
        isFocused &&
        suggestions.isNotEmpty() &&
        activeToken.isNotEmpty() &&
        value != suppressedValue

    Box(
        modifier = modifier
            .fillMaxHeight()
            .onSizeChanged { fieldHeightPx = it.height },
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = textFieldValue,
            onValueChange = { nextTfv ->
                textFieldValue = nextTfv
                val nextText = nextTfv.text
                if (suppressedValue != null && nextText != suppressedValue) {
                    suppressedValue = null
                }
                if (nextText != value) {
                    onValueChange(nextText)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Tab, Key.Enter, Key.NumPadEnter -> {
                            onCommit?.invoke()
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
                    val wasFocused = isFocused
                    isFocused = focusState.isFocused
                    if (wasFocused && !focusState.isFocused) {
                        suppressedValue = null
                        onCommit?.invoke()
                    }
                    onFocusStateChange(focusState.isFocused)
                }
                .testTag("${popupTagPrefix}_input"),
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(
                onNext = {
                    onCommit?.invoke()
                    onMoveNext?.invoke()
                },
                onDone = {
                    onCommit?.invoke()
                    onMoveNext?.invoke()
                }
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
                        Text(
                            text = placeholder,
                            fontSize = fontSize,
                            color = colors.hint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
                        val nextText = if (onSuggestionSelected != null) {
                            onSuggestionSelected(suggestion)
                        } else {
                            val parts = splitCommaInput(value)
                            val updated = (parts.completedTokens + suggestion.value).joinToString(", ")
                            onValueChange(updated)
                            updated
                        }
                        suppressedValue = nextText
                        textFieldValue = TextFieldValue(
                            text = nextText,
                            selection = TextRange(nextText.length)
                        )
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
    val tertiary = MaterialTheme.colorScheme.tertiary
    val onSurface = if (isDark) Color(0xFFF0F2F5) else Color(0xFF222422)

    Surface(
        shape = CircleShape,
        color = containerColor,
        shadowElevation = if (isDark) 10.dp else 8.dp,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .widthIn(max = 360.dp)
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
                    tertiary = tertiary,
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
    tertiary: Color,
    onSurface: Color,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = primary.copy(alpha = if (isDark) 0.22f else 0.11f)
    val badgeBg = primary.copy(alpha = if (isDark) 0.30f else 0.16f)
    val seasonBg = tertiary.copy(alpha = if (isDark) 0.34f else 0.18f)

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
            if (!suggestion.seasonBadge.isNullOrBlank()) {
                Text(
                    text = suggestion.seasonBadge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = tertiary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(seasonBg)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
            Text(
                text = suggestion.displayLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp)
            )
        }
    }
}
