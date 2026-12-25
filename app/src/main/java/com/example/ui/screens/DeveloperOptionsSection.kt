package com.example.ui.screens

import android.content.Context
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alarm.ActivityLogFeatureGroup
import com.example.alarm.ActivityLogScope
import com.example.alarm.ActivityLogTarget
import com.example.alarm.ActivityLogTracker
import com.example.alarm.LogCategory
import com.example.alarm.LogCategoryGroup
import com.example.data.model.SoundGroup
import com.example.ui.components.ClothLiftShape
import com.example.utils.isKoreanLocale
import com.example.utils.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperOptionsSection(
    modifier: Modifier = Modifier,
    cardShape: Shape = RoundedCornerShape(40.dp),
    developerModeEnabled: Boolean,
    onDeveloperModeToggle: (Boolean) -> Unit,
    devDisableLiveNotifications: Boolean,
    onDevDisableLiveNotificationsToggle: (Boolean) -> Unit,
    playbackLoggingEnabled: Boolean,
    onPlaybackLoggingToggle: (Boolean) -> Unit,
    playbackLoggingAppend: Boolean,
    onPlaybackLoggingAppendToggle: (Boolean) -> Unit,
    isLoggingActive: Boolean,
    onLoggingActiveToggle: (Boolean) -> Unit,
    // Granular log category states & callbacks (all collected events + Logcat streams)
    logCategoryStates: Map<LogCategory, Boolean> = LogCategory.defaultStates(),
    onLogCategoryToggle: (LogCategory, Boolean) -> Unit = { _, _ -> },
    onLogCategoryGroupToggle: (LogCategoryGroup, Boolean) -> Unit = { _, _ -> },
    onAllLogCategoriesToggle: (Boolean) -> Unit = {},
    // Alarm & Editor options
    autoSelectAmPmInEditor: Boolean,
    onAutoSelectAmPmInEditorToggle: (Boolean) -> Unit,
    showBtMacInEditor: Boolean,
    onShowBtMacInEditorToggle: (Boolean) -> Unit,
    // Test Group management
    allGroups: List<SoundGroup>,
    onCreateTestGroup: () -> Unit,
    onDeleteAllTestGroups: () -> Unit,
    onDeleteSelectedTestGroups: (List<SoundGroup>) -> Unit,
    testGroupPositionMode: String,
    onTestGroupPositionModeChange: (String) -> Unit,
    onOpenLiveActivityDiagnostic: () -> Unit = {}
) {
    if (!developerModeEnabled) return

    val localContext = LocalContext.current
    var showPerformanceGuideDialog by remember { mutableStateOf(false) }
    var showAudioDeviceStatusDialog by remember { mutableStateOf(false) }
    var showDeleteSelectDialog by remember { mutableStateOf(false) }
    var selectedGroupsForDelete by remember { mutableStateOf(setOf<SoundGroup>()) }

    val testGroups = remember(allGroups) {
        allGroups.filter { group -> group.imageUri == "system_test_group_tag" }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .size(28.dp)
                        .settingsClothPill(
                            id = "settings_dev_header_icon",
                            lift = 0.50f,
                            shape = ClothLiftShape.Circle
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("개발자 전용 옵션 (DEBUG)", "Developer Options (DEBUG)"),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                modifier = Modifier.settingsClothPill(
                    id = "settings_dev_only_badge",
                    lift = 0.52f
                )
            ) {
                Text(
                    text = "DEVELOPER ONLY",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        // 1계층 ClothLift 외곽 카드 적용
        SettingsClothCard(
            id = "settings_dev_main_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalSplitStretch = true
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                // 0-1. 실시간 알림 비활성화 (개발자 테스트)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = if (devDisableLiveNotifications) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("실시간 알림 비활성화 (개발자 테스트)", "Disable Live Notifications (Dev Test)"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("개발자 테스트용으로 실시간 알림 기능을 강제 비활성화하고 진단 로그를 기록합니다.", "Force-disable live notifications for testing and record diagnostic logs."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = devDisableLiveNotifications,
                        onCheckedChange = onDevDisableLiveNotificationsToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.errorContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.error
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenLiveActivityDiagnostic,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .settingsClothPill(
                            id = "settings_dev_live_diag_btn",
                            lift = 0.58f
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("실시간 알림(Live Activity) 런타임 권한 진단 도구 열기", "Open Live Activity Permission Diagnostic"), fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 1. 재생 문제 추적 로그 기록
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Analytics,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("재생 문제 추적 로그 기록", "Playback Diagnostic Logging"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("오디오 재생 흐름과 기기 정보, 에러 등을 파일에 기록합니다.", "Record audio playback flow, device info, and errors to a log file."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = playbackLoggingEnabled,
                        onCheckedChange = onPlaybackLoggingToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                if (playbackLoggingEnabled) {
                    val isKo = isKoreanLocale()
                    val totalCategoryCount = LogCategory.entries.size
                    val enabledCategoryCount = remember(logCategoryStates) {
                        LogCategory.entries.count { logCategoryStates[it] ?: it.defaultEnabled }
                    }
                    val expandedGroups = remember { mutableStateMapOf<LogCategoryGroup, Boolean>() }

                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tr("기록할 로그 항목 (세분화)", "Log Categories (Granular)"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                            ) {
                                Text(
                                    text = "$enabledCategoryCount/$totalCategoryCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = { onAllLogCategoriesToggle(true) },
                                enabled = enabledCategoryCount < totalCategoryCount,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("dev_log_select_all_btn")
                            ) {
                                Text(
                                    text = tr("전체 선택", "All"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            TextButton(
                                onClick = { onAllLogCategoriesToggle(false) },
                                enabled = enabledCategoryCount > 0,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("dev_log_deselect_all_btn")
                            ) {
                                Text(
                                    text = tr("전체 해제", "None"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                    Text(
                        text = tr(
                            "수집되는 모든 내부 이벤트와 Android·시스템·Now Bar Logcat 스트림을 항목별로 개별 선택할 수 있습니다.",
                            "Toggle every collected app event and Android, System, and Now Bar Logcat stream individually."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    LogCategoryGroup.entries.forEachIndexed { groupIdx, group ->
                        val groupCategories = LogCategory.groupedCategories[group].orEmpty()
                        val groupEnabledCount = groupCategories.count {
                            logCategoryStates[it] ?: it.defaultEnabled
                        }
                        val groupToggleState = when {
                            groupEnabledCount == 0 -> ToggleableState.Off
                            groupEnabledCount == groupCategories.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }
                        val isGroupExpanded = expandedGroups[group] == true

                        if (groupIdx > 0) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        SettingsClothSubTile(
                            id = "settings_dev_log_sec_${group.name.lowercase()}",
                            onClick = { expandedGroups[group] = !isGroupExpanded },
                            shape = RoundedCornerShape(24.dp),
                            clothShape = ClothLiftShape.RoundedRect(24.dp),
                            lift = 0.54f,
                            isSelected = isGroupExpanded,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_log_group_${group.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    TriStateCheckbox(
                                        state = groupToggleState,
                                        onClick = {
                                            val target = groupToggleState != ToggleableState.On
                                            onLogCategoryGroupToggle(group, target)
                                        },
                                        modifier = Modifier.testTag("dev_log_group_checkbox_${group.name.lowercase()}")
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = group.localizedTitle(isKo),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = if (groupEnabledCount > 0) {
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                                }
                                            ) {
                                                Text(
                                                    text = "$groupEnabledCount/${groupCategories.size}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = if (groupEnabledCount > 0) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = group.localizedDescription(isKo),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = if (isGroupExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isGroupExpanded) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        ViscoelasticAnimatedVisibility(visible = isGroupExpanded, expandHeight = true) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                groupCategories.forEach { category ->
                                    val checked = logCategoryStates[category] ?: category.defaultEnabled
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onLogCategoryToggle(category, !checked) }
                                            .padding(horizontal = 4.dp, vertical = 4.dp)
                                            .testTag("log_category_${category.name.lowercase()}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { onLogCategoryToggle(category, it) }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = category.localizedTitle(isKo),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = category.localizedDescription(isKo),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    Spacer(modifier = Modifier.height(14.dp))

                    // 콜드 스타트 구간별 소요 시간 요약 카드
                    val startupReport by ActivityLogTracker.startupReport.collectAsStateWithLifecycle()
                    startupReport?.let { report ->
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_cold_start_report_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tr("최근 콜드 스타트 측정", "Last Cold Start Timing"),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = "${report.totalToFirstFrameMs}ms",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = tr(
                                        "프로세스→App ${report.processToAppCreateMs}ms · App.onCreate ${report.appOnCreateMs}ms · App→Activity ${report.appToActivityCreateMs}ms · 첫 프레임 ${report.activityCreateToFirstFrameMs}ms (${report.firstActivity})",
                                        "Proc→App ${report.processToAppCreateMs}ms · App.onCreate ${report.appOnCreateMs}ms · App→Act ${report.appToActivityCreateMs}ms · FirstFrame ${report.activityCreateToFirstFrameMs}ms (${report.firstActivity})"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // 액티비티별 로그 수집 필터 및 각 액티비티 내부 세부 측정 항목(터치·생명주기·리소스·오디오·파일·백업)
                    val activityFilterState by ActivityLogTracker.filterState.collectAsStateWithLifecycle()
                    val totalActivityCount = ActivityLogTarget.entries.size
                    val enabledActivityCount = remember(activityFilterState) {
                        ActivityLogTarget.entries.count { activityFilterState.enabledByTarget[it] ?: true }
                    }
                    val expandedActivityGroups = remember { mutableStateMapOf<ActivityLogFeatureGroup, Boolean>() }
                    val expandedActivityTargets = remember { mutableStateMapOf<ActivityLogTarget, Boolean>() }

                    LaunchedEffect(isLoggingActive) {
                        ActivityLogTracker.refreshCountsSnapshot()
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tr("액티비티별 로그 수집 및 세부 측정", "Per-Activity Log Collection & Scopes"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                            ) {
                                Text(
                                    text = "$enabledActivityCount/$totalActivityCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { ActivityLogTracker.setAllTargetsEnabled(localContext, true) },
                                enabled = enabledActivityCount < totalActivityCount,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("dev_act_log_select_all_btn")
                            ) {
                                Text(tr("전체 선택", "All"), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                            }
                            TextButton(
                                onClick = { ActivityLogTracker.setAllTargetsEnabled(localContext, false) },
                                enabled = enabledActivityCount > 0,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("dev_act_log_deselect_all_btn")
                            ) {
                                Text(tr("전체 해제", "None"), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                    Text(
                        text = tr(
                            "각 액티비티를 개별 선택하고, 펼쳐서 화면 눌림·생명주기·리소스·오디오 기기·파일 I/O·백업/복원 항목을 액티비티마다 세부 지정할 수 있습니다.",
                            "Enable individual Activities and expand each one to customize touch, lifecycle, resource, audio device, file I/O, and backup/restore scopes."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                ActivityLogTracker.refreshCountsSnapshot()
                                if (isLoggingActive) {
                                    com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                        localContext,
                                        "ACT_RESOURCE_SNAPSHOT_MANUAL: ${ActivityLogTracker.resourceSnapshot(localContext)}"
                                    )
                                    com.example.alarm.PlaybackLogger.logEventIfEnabled(
                                        localContext,
                                        "AUDIO_ROUTE_SNAPSHOT_MANUAL: ${ActivityLogTracker.audioSnapshot(localContext)}"
                                    )
                                    ActivityLogTracker.refreshCountsSnapshot()
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tr("카운트 갱신·스냅샷 기록", "Refresh & Snapshot"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { ActivityLogTracker.resetCounts() },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = tr("카운트 초기화", "Reset Counts"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    ActivityLogFeatureGroup.entries.forEachIndexed { groupIdx, actGroup ->
                        val groupTargets = ActivityLogTarget.grouped[actGroup].orEmpty()
                        val groupEnabledCount = groupTargets.count { activityFilterState.enabledByTarget[it] ?: true }
                        val groupEventCount = groupTargets.sumOf { activityFilterState.countByTarget[it] ?: 0 }
                        val groupState = when {
                            groupEnabledCount == 0 -> ToggleableState.Off
                            groupEnabledCount == groupTargets.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }
                        val isActGroupExpanded = expandedActivityGroups[actGroup] == true

                        if (groupIdx > 0) Spacer(modifier = Modifier.height(8.dp))

                        SettingsClothSubTile(
                            id = "settings_dev_act_grp_${actGroup.name.lowercase()}",
                            onClick = { expandedActivityGroups[actGroup] = !isActGroupExpanded },
                            shape = RoundedCornerShape(24.dp),
                            clothShape = ClothLiftShape.RoundedRect(24.dp),
                            lift = 0.54f,
                            isSelected = isActGroupExpanded,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_act_group_${actGroup.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    TriStateCheckbox(
                                        state = groupState,
                                        onClick = {
                                            ActivityLogTracker.setGroupEnabled(
                                                localContext,
                                                actGroup,
                                                groupState != ToggleableState.On
                                            )
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = actGroup.localizedTitle(isKo),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = if (groupEnabledCount > 0) {
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                                }
                                            ) {
                                                Text(
                                                    text = if (groupEventCount > 0) {
                                                        "$groupEnabledCount/${groupTargets.size} · ${groupEventCount}건"
                                                    } else {
                                                        "$groupEnabledCount/${groupTargets.size}"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = if (groupEnabledCount > 0) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                Icon(
                                    imageVector = if (isActGroupExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        ViscoelasticAnimatedVisibility(visible = isActGroupExpanded, expandHeight = true) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                groupTargets.forEach { target ->
                                    val isActEnabled = activityFilterState.enabledByTarget[target] ?: true
                                    val scopeMask = activityFilterState.scopeMaskByTarget[target] ?: ActivityLogScope.ALL_MASK
                                    val actCount = activityFilterState.countByTarget[target] ?: 0
                                    val enabledScopeCount = ActivityLogScope.entries.count { (scopeMask and it.bit) != 0 }
                                    val isScopeRowExpanded = expandedActivityTargets[target] == true

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { expandedActivityTargets[target] = !isScopeRowExpanded }
                                                .padding(vertical = 2.dp)
                                                .testTag("dev_act_target_${target.id}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isActEnabled,
                                                onCheckedChange = { checked ->
                                                    ActivityLogTracker.setTargetEnabled(localContext, target, checked)
                                                }
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = target.localizedTitle(isKo),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "${target.shortTag} · " + tr(
                                                        "세부 ${enabledScopeCount}/${ActivityLogScope.entries.size}",
                                                        "Scopes ${enabledScopeCount}/${ActivityLogScope.entries.size}"
                                                    ) + if (actCount > 0) " · ${actCount}건" else "",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Icon(
                                                imageVector = if (isScopeRowExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(end = 6.dp)
                                            )
                                        }

                                        if (isScopeRowExpanded) {
                                            FlowRow(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 10.dp, end = 8.dp, top = 2.dp, bottom = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                ActivityLogScope.entries.forEach { scope ->
                                                    val scopeChecked = (scopeMask and scope.bit) != 0
                                                    FilterChip(
                                                        selected = isActEnabled && scopeChecked,
                                                        enabled = isActEnabled,
                                                        onClick = {
                                                            ActivityLogTracker.setTargetScopeEnabled(
                                                                localContext,
                                                                target,
                                                                scope,
                                                                !scopeChecked
                                                            )
                                                        },
                                                        label = {
                                                            Text(
                                                                text = scope.localizedTitle(isKo),
                                                                style = MaterialTheme.typography.labelSmall
                                                            )
                                                        },
                                                        modifier = Modifier.testTag("dev_act_scope_${target.id}_${scope.name.lowercase()}")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = true,
                            onCheckedChange = null,
                            enabled = false
                        )
                        Text(tr("개발자 모드 종료 시 로그 작성 자동 중단", "Automatically stop logging when Developer Mode is turned off"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { onLoggingActiveToggle(!isLoggingActive) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .settingsClothPill(
                                id = "settings_dev_logging_toggle_btn",
                                lift = 0.62f
                            ),
                        shape = CircleShape,
                        colors = if (isLoggingActive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    ) {
                        Icon(
                            imageVector = if (isLoggingActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isLoggingActive) tr("로그 기록 종료", "Stop Logging") else tr("로그 기록 시작", "Start Logging"))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 2. 이전 로그에 이어서 작성
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SettingsSuggest,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("이전 로그에 이어서 작성", "Append to Existing Log"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("기존 파일에 이어서 작성합니다. (꺼진 경우 매번 고유한 타임스탬프 파일 생성)", "Append to the existing log file (when off, creates a new timestamped file each time)."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = playbackLoggingAppend,
                        onCheckedChange = onPlaybackLoggingAppendToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 오디오 출력 기기 및 블루투스 MAC 주소 진단
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAudioDeviceStatusDialog = true }
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("연결된 오디오 기기 및 블루투스 MAC 주소 확인", "Connected Audio Devices & Bluetooth MAC"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("스피커, 헤드셋, 연결된 블루투스 기기명 및 MAC 주소 현황을 확인하고 로그를 남깁니다.", "Inspect connected speakers, headsets, and Bluetooth MAC addresses and log diagnostics."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { showAudioDeviceStatusDialog = true },
                        shape = CircleShape,
                        modifier = Modifier.settingsClothPill(
                            id = "settings_dev_audio_query_btn",
                            lift = 0.58f
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Text(tr("조회", "Inspect"), style = MaterialTheme.typography.labelSmall)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 3. 알람 추가/편집 시 AM/PM 자동 선택
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("예약 추가/편집 시 AM/PM 자동 선택", "Auto-Select AM/PM in Schedule Editor"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("예약을 추가하거나 편집할 때 현재 기기 시간에 맞춰 오전/오후(AM/PM)를 자동으로 선택합니다.", "Automatically set AM/PM based on the current device time when creating or editing a schedule."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = autoSelectAmPmInEditor,
                        onCheckedChange = onAutoSelectAmPmInEditorToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 3-1. 알람 편집창 블루투스 MAC 주소 표시
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bluetooth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("예약 편집창 블루투스 MAC 주소 표시", "Show Bluetooth MAC in Schedule Editor"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("예약 추가/편집 창의 재생 기기 목록에서 블루투스 기기명 하단에 MAC 주소를 활성화 또는 비활성화합니다.", "Show or hide MAC addresses below Bluetooth device names in the schedule editor."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = showBtMacInEditor,
                        onCheckedChange = onShowBtMacInEditorToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 4. Test 그룹 생성 및 배치 설정
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GroupAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("Test 그룹 생성", "Create Test Group"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("테스트용 그룹 및 샘플 예약을 즉시 생성합니다.", "Immediately generate a test group with sample schedules."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val testGroupCreatedMsg = tr("Test 그룹이 생성되었습니다.", "Test group created.")
                    Button(
                        onClick = {
                            onCreateTestGroup()
                            android.widget.Toast.makeText(localContext, testGroupCreatedMsg, android.widget.Toast.LENGTH_SHORT).show()
                        },
                        shape = CircleShape,
                        modifier = Modifier.settingsClothPill(
                            id = "settings_dev_create_test_group_btn",
                            lift = 0.58f
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("생성", "Create"))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = tr("Test 그룹 배치 위치 설정", "Test Group Placement"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tr("Test 그룹의 목록 배치 위치 옵션을 설정합니다.", "Choose where Test groups appear in the list."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val options = listOf(
                            "BOTTOM" to tr("최하단 배치\n(기본)", "Bottom\n(Default)"),
                            "TOP_PINNED" to tr("최상단 고정", "Pin to Top"),
                            "FREE" to tr("자유롭게 배치", "Free Order")
                        )
                        options.forEach { (mode, label) ->
                            val isSelected = testGroupPositionMode == mode
                            FilterChip(
                                selected = isSelected,
                                onClick = { onTestGroupPositionModeChange(mode) },
                                shape = CircleShape,
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .settingsClothPill(
                                        id = "settings_dev_test_pos_$mode",
                                        lift = if (isSelected) 0.64f else 0.52f
                                    ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                                    selectedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f),
                                    borderWidth = 1.dp,
                                    selectedBorderWidth = 1.dp
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.surface,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when (testGroupPositionMode) {
                            "TOP_PINNED" -> tr("📌 Test 그룹이 항상 최상단에 고정됩니다. (옵션 해제 전까지 유지)", "📌 Test groups stay pinned to the top until changed.")
                            "FREE" -> tr("🔓 Test 그룹이 일반 그룹과 동일한 위치에 자유롭게 배치됩니다.", "🔓 Test groups can be freely ordered alongside regular groups.")
                            else -> tr("⬇️ Test 그룹이 목록 최하단에 배치됩니다. (기본 설정)", "⬇️ Test groups are placed at the bottom of the list (Default).")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // Test 그룹 제거 버튼 및 기능
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("테스트 그룹 제거", "Remove Test Groups"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("생성된 Test 그룹과 포함된 모든 예약을 삭제합니다.", "Delete generated Test groups and all their schedules."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    val noTestToDelMsg = tr("삭제할 Test 그룹이 존재하지 않습니다.", "No Test groups to delete.")
                    val allTestDelMsg = tr("모든 Test 그룹이 일괄 삭제되었습니다.", "All Test groups deleted.")
                    val noTestToSelectMsg = tr("선택할 Test 그룹이 존재하지 않습니다.", "No Test groups available to select.")

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (testGroups.isEmpty()) {
                                    android.widget.Toast.makeText(localContext, noTestToDelMsg, android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    onDeleteAllTestGroups()
                                    android.widget.Toast.makeText(localContext, allTestDelMsg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .settingsClothPill(
                                    id = "settings_dev_del_all_test_btn",
                                    lift = 0.58f
                                ),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("일괄 삭제", "Delete All"))
                        }

                        Button(
                            onClick = {
                                if (testGroups.isEmpty()) {
                                    android.widget.Toast.makeText(localContext, noTestToSelectMsg, android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    selectedGroupsForDelete = emptySet()
                                    showDeleteSelectDialog = true
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .settingsClothPill(
                                    id = "settings_dev_del_sel_test_btn",
                                    lift = 0.58f
                                ),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.List,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("선택하여 삭제", "Select & Delete"))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 4. 성능 측정 및 최적화 가이드 (Android Profiler)
                SettingsClothSubTile(
                    id = "settings_dev_perf_guide_tile",
                    onClick = { showPerformanceGuideDialog = true },
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = 0.56f,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = tr("성능 측정 및 최적화 가이드", "Performance & Optimization Guide"),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr("Android Profiler 활용법 및 Lazy Loading 구현 제안 확인", "View Android Profiler tips and Lazy Loading recommendations"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(Icons.Default.ArrowForward, contentDescription = tr("보기", "View"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(16.dp))

                // 4.5. ClothLift 물리 · 품질 · 융기 폭 진단
                DeveloperClothLiftDiagnosticCard()

                Spacer(modifier = Modifier.height(16.dp))

                // 5. 개발자 모드 비활성화
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("개발자 모드 비활성화", "Disable Developer Mode"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr("개발자 전용 설정을 끄고 카테고리를 숨깁니다.", "Turn off developer options and hide this section."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onDeveloperModeToggle(false) },
                        shape = CircleShape,
                        modifier = Modifier.settingsClothPill(
                            id = "settings_dev_disable_btn",
                            lift = 0.58f
                        ),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
                    ) {
                        Text(tr("끄기", "Turn Off"))
                    }
                }
            }
        }
    }

    // 선택하여 삭제 다이얼로그
    if (showDeleteSelectDialog) {
        val deletedTestCountMsg = tr(
            "${selectedGroupsForDelete.size}개의 Test 그룹이 삭제되었습니다.",
            "Deleted ${selectedGroupsForDelete.size} Test group(s)."
        )
        val selectToDeleteMsg = tr("삭제할 그룹을 선택해 주세요.", "Please select a group to delete.")
        AlertDialog(
            onDismissRequest = { showDeleteSelectDialog = false },
            title = {
                Text(
                    text = tr("삭제할 Test 그룹 선택", "Select Test Groups to Delete"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    testGroups.forEach { group ->
                        val isSelected = group in selectedGroupsForDelete
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedGroupsForDelete = if (isSelected) {
                                        selectedGroupsForDelete - group
                                    } else {
                                        selectedGroupsForDelete + group
                                    }
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { checked ->
                                    selectedGroupsForDelete = if (checked == true) {
                                        selectedGroupsForDelete + group
                                    } else {
                                        selectedGroupsForDelete - group
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val isDarkDev = MaterialTheme.colorScheme.background.red < 0.5f
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        com.example.ui.theme.resolveAchromaticGroupColor(
                                            colorHex = group.colorHex,
                                            isDark = isDarkDev,
                                            defaultColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (selectedGroupsForDelete.isNotEmpty()) {
                            onDeleteSelectedTestGroups(selectedGroupsForDelete.toList())
                            android.widget.Toast.makeText(
                                localContext,
                                deletedTestCountMsg,
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                            showDeleteSelectDialog = false
                        } else {
                            android.widget.Toast.makeText(localContext, selectToDeleteMsg, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(tr("삭제", "Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectDialog = false }) {
                    Text(tr("취소", "Cancel"))
                }
            }
        )
    }

    if (showPerformanceGuideDialog) {
        com.example.ui.components.PerformanceGuideDialog(
            onDismiss = {
                showPerformanceGuideDialog = false
                com.example.alarm.PlaybackLogger.logEventIfEnabled(localContext, "PERF_GUIDE", "성능 측정 가이드 (Android Profiler) 및 Lazy Loading 제안 다이얼로그 확인 완료")
            }
        )
    }

    if (showAudioDeviceStatusDialog) {
        AudioDeviceStatusDialog(
            context = localContext,
            onDismiss = { showAudioDeviceStatusDialog = false }
        )
    }
}

@Composable
fun AudioDeviceStatusDialog(
    context: Context,
    onDismiss: () -> Unit
) {
    val devicesInfo = remember {
        com.example.alarm.AudioDeviceResolver.getConnectedOutputDevicesInfo(context)
    }
    val audioLoggedToast = tr("오디오 기기 상태 정보가 로그 파일에 기록되었습니다.", "Audio device status written to log file.")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.VolumeUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("오디오 출력 기기 및 MAC 주소 현황", "Audio Output Devices & MAC Status"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr(
                        "현재 연결되어 있는 오디오 출력 기기 목록입니다. (블루투스 기기인 경우 제품명과 MAC 주소 표기)",
                        "List of currently connected audio output devices (Bluetooth devices show name and MAC address)."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (devicesInfo.isEmpty()) {
                    Text(
                        text = tr(
                            "연결된 오디오 출력 기기 정보를 불러올 수 없거나 권한이 필요합니다.",
                            "Unable to read connected audio output devices or permission is required."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(devicesInfo) { info ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .settingsClothRounded(
                                        id = "settings_dev_audio_item_${info.hashCode()}",
                                        cornerRadius = 24.dp,
                                        lift = 0.52f
                                    ),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                ),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Text(
                                    text = info,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    com.example.alarm.PlaybackLogger.logEventIfEnabled(
                        context,
                        "AUDIO_DEVICE_DIAGNOSTIC",
                        "수동 진단 - 현재 연결 기기(${devicesInfo.size}개): [${devicesInfo.joinToString("; ")}]"
                    )
                    android.widget.Toast.makeText(context, audioLoggedToast, android.widget.Toast.LENGTH_SHORT).show()
                }
            ) {
                Text(tr("로그 파일에 기록", "Write to Log"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("닫기", "Close"))
            }
        }
    )
}
