package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupDomain
import com.example.data.backup.BackupExporter
import com.example.data.backup.BackupRegistry
import com.example.data.backup.DomainItemPreview
import com.example.data.backup.DomainSummary
import com.example.data.local.AppDatabase
import com.example.data.local.AppStorageManager
import com.example.ui.theme.resolveAchromaticGroupColor
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticProfilePresets
import com.example.ui.utils.rememberViscoelasticFloatAsState
import com.example.utils.isKoreanLocale
import com.example.utils.localizeCsat
import com.example.utils.tr

/**
 * BackupRegistry 기반 동적 내보내기 선택 다이얼로그 (Backup Format v4).
 *
 * - 하드코딩 목록이나 "개발자 설정 포함" 토글이 없습니다.
 * - 항목이 없는 비설정 도메인은 자동으로 숨깁니다.
 * - 사용자가 추가한 음원만 집계·표시합니다.
 */
@Composable
fun ExportDataDialog(
    preloadedSummaries: List<DomainSummary>? = null,
    onConfirm: (
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?>
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isKorean = isKoreanLocale()
    var summaries by remember(preloadedSummaries) { mutableStateOf(preloadedSummaries) }
    var isLoading by remember(preloadedSummaries) { mutableStateOf(preloadedSummaries == null) }

    LaunchedEffect(preloadedSummaries) {
        if (preloadedSummaries == null) {
            isLoading = true
            val db = AppDatabase.getDatabase(context)
            summaries = runCatching { BackupExporter.summarizeAll(context, db) }.getOrDefault(emptyList())
            isLoading = false
        }
    }

    if (isLoading) {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(tr("취소", "Cancel"))
                }
            },
            title = {
                Text(
                    text = tr("내보낼 항목 불러오는 중", "Preparing Export"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(40.dp))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(32.dp)
        )
        return
    }

    val summaryById = remember(summaries) { summaries.orEmpty().associateBy { it.domainId } }
    val visibleDomains = remember(summaryById) {
        BackupRegistry.visibleDomains.filter { domain ->
            val s = summaryById[domain.id]
            domain.isSettingsDomain || (s != null && s.itemCount > 0)
        }
    }
    val groupedDomains = remember(visibleDomains) {
        visibleDomains.groupBy { it.category }.toSortedMap(compareBy { it.sortOrder })
    }

    val domainSelected = remember(visibleDomains) {
        mutableStateMapOf<String, Boolean>().apply {
            visibleDomains.forEach { put(it.id, true) }
        }
    }
    val itemSelectedByDomain = remember(visibleDomains, summaryById) {
        mutableStateMapOf<String, MutableMap<String, Boolean>>().apply {
            visibleDomains.filter { it.itemSelectable }.forEach { domain ->
                val map = mutableStateMapOf<String, Boolean>()
                summaryById[domain.id]?.items.orEmpty().forEach { item ->
                    map[item.key] = true
                }
                put(domain.id, map)
            }
        }
    }
    val expandedDomains = remember { mutableStateMapOf<String, Boolean>() }

    fun domainToggleState(domain: BackupDomain): ToggleableState {
        if (!domain.itemSelectable) {
            return if (domainSelected[domain.id] == true) ToggleableState.On else ToggleableState.Off
        }
        val items = summaryById[domain.id]?.items.orEmpty()
        if (items.isEmpty()) {
            return if (domainSelected[domain.id] == true) ToggleableState.On else ToggleableState.Off
        }
        val map = itemSelectedByDomain[domain.id].orEmpty()
        val count = items.count { map[it.key] == true }
        return when (count) {
            0 -> ToggleableState.Off
            items.size -> ToggleableState.On
            else -> ToggleableState.Indeterminate
        }
    }

    fun setDomainChecked(domain: BackupDomain, checked: Boolean) {
        domainSelected[domain.id] = checked
        if (domain.itemSelectable) {
            val map = itemSelectedByDomain[domain.id]
            summaryById[domain.id]?.items.orEmpty().forEach { item ->
                map?.set(item.key, checked)
            }
        }
    }

    fun applyQuickFilter(predicate: (BackupDomain) -> Boolean) {
        visibleDomains.forEach { domain ->
            setDomainChecked(domain, predicate(domain))
        }
    }

    val selectedDomainIds = visibleDomains.filter { domain ->
        domainToggleState(domain) != ToggleableState.Off
    }.mapTo(linkedSetOf()) { it.id }

    val allSelected = visibleDomains.isNotEmpty() && visibleDomains.all {
        domainToggleState(it) == ToggleableState.On
    }

    val estimatedBytes = remember(selectedDomainIds, summaryById, itemSelectedByDomain.toMap()) {
        var total = 0L
        visibleDomains.forEach { domain ->
            if (domain.id !in selectedDomainIds) return@forEach
            val s = summaryById[domain.id] ?: return@forEach
            if (!domain.itemSelectable || s.items.isEmpty()) {
                total += s.estimatedBytes
            } else {
                val map = itemSelectedByDomain[domain.id].orEmpty()
                val selCount = s.items.count { map[it.key] == true }
                if (selCount > 0) {
                    total += (s.estimatedBytes * selCount) / s.items.size
                }
            }
        }
        total
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Upload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = tr("백업 데이터 선택 내보내기", "Export Backup Data"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Box(modifier = Modifier.heightIn(max = 480.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = tr(
                            "내보낼 항목을 선택하세요. 백업 파일은 v4 JSON 형식으로 안전하게 저장됩니다.",
                            "Select items to export. Backups are saved in v4 JSON format."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = allSelected,
                            onClick = { applyQuickFilter { !allSelected } },
                            label = { Text(tr("전체", "All"), style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = {
                                Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        if (groupedDomains.containsKey(BackupCategory.ALARM)) {
                            FilterChip(
                                selected = selectedDomainIds.isNotEmpty() && selectedDomainIds.all { BackupRegistry.find(it)?.category == BackupCategory.ALARM },
                                onClick = { applyQuickFilter { it.category == BackupCategory.ALARM } },
                                label = { Text(BackupCategory.ALARM.title(isKorean), style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                        if (groupedDomains.containsKey(BackupCategory.STUDY)) {
                            FilterChip(
                                selected = selectedDomainIds.isNotEmpty() && selectedDomainIds.all { BackupRegistry.find(it)?.category == BackupCategory.STUDY },
                                onClick = { applyQuickFilter { it.category == BackupCategory.STUDY } },
                                label = { Text(BackupCategory.STUDY.title(isKorean), style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                        if (groupedDomains.containsKey(BackupCategory.SETTINGS)) {
                            FilterChip(
                                selected = selectedDomainIds.isNotEmpty() && selectedDomainIds.all { BackupRegistry.find(it)?.category == BackupCategory.SETTINGS },
                                onClick = { applyQuickFilter { it.category == BackupCategory.SETTINGS } },
                                label = { Text(BackupCategory.SETTINGS.title(isKorean), style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }

                    if (visibleDomains.isEmpty()) {
                        Text(
                            text = tr("내보낼 데이터가 없습니다.", "No data available to export."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        groupedDomains.forEach { (category, domains) ->
                            val categorySelectedCount = domains.count { domainToggleState(it) != ToggleableState.Off }
                            val categoryState = when (categorySelectedCount) {
                                0 -> ToggleableState.Off
                                domains.size -> if (domains.all { domainToggleState(it) == ToggleableState.On }) {
                                    ToggleableState.On
                                } else {
                                    ToggleableState.Indeterminate
                                }
                                else -> ToggleableState.Indeterminate
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        val next = categoryState != ToggleableState.On
                                        domains.forEach { setDomainChecked(it, next) }
                                    }
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TriStateCheckbox(
                                    state = categoryState,
                                    onClick = {
                                        val next = categoryState != ToggleableState.On
                                        domains.forEach { setDomainChecked(it, next) }
                                    }
                                )
                                Text(
                                    text = category.title(isKorean),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp)),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    domains.forEachIndexed { idx, domain ->
                                        val summary = summaryById[domain.id] ?: DomainSummary(domain.id, 0)
                                        val state = domainToggleState(domain)
                                        val isExpanded = expandedDomains[domain.id] == true
                                        val items = summary.items
                                        val selectedItemCount = if (domain.itemSelectable && items.isNotEmpty()) {
                                            val map = itemSelectedByDomain[domain.id].orEmpty()
                                            items.count { map[it.key] == true }
                                        } else {
                                            if (state == ToggleableState.On) summary.itemCount else 0
                                        }

                                        BackupDomainHeaderRow(
                                            title = domain.title.resolve(isKorean),
                                            icon = iconForDomain(domain.id),
                                            toggleState = state,
                                            countLabel = if (domain.itemSelectable && items.isNotEmpty()) {
                                                "$selectedItemCount/${items.size}"
                                            } else {
                                                "${summary.itemCount}"
                                            },
                                            canExpand = domain.itemSelectable && items.isNotEmpty(),
                                            isExpanded = isExpanded,
                                            onExpandToggle = {
                                                expandedDomains[domain.id] = !isExpanded
                                            },
                                            onToggle = {
                                                setDomainChecked(domain, state != ToggleableState.On)
                                            },
                                            modifier = Modifier.testTag("export_domain_row_${domain.id}")
                                        )

                                        if (domain.itemSelectable && items.isNotEmpty()) {
                                            ViscoelasticAnimatedVisibility(visible = isExpanded, expandHeight = true) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                                                        .padding(horizontal = 20.dp, vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    items.forEach { item ->
                                                        val map = itemSelectedByDomain.getOrPut(domain.id) { mutableStateMapOf() }
                                                        val checked = map[item.key] == true
                                                        BackupSelectableItemRow(
                                                            item = item,
                                                            checked = checked,
                                                            onToggle = { next ->
                                                                map[item.key] = next
                                                                domainSelected[domain.id] = items.any { map[it.key] == true }
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (idx < domains.lastIndex) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 하단 요약
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "선택 항목 ${selectedDomainIds.size}개",
                                    "${selectedDomainIds.size} selected"
                                ),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = tr(
                                    "예상 ${AppStorageManager.formatBytes(estimatedBytes)}",
                                    "Est. ${AppStorageManager.formatBytes(estimatedBytes)}"
                                ),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val itemSelections = linkedMapOf<String, Set<String>?>()
                    selectedDomainIds.forEach { domainId ->
                        val domain = BackupRegistry.find(domainId) ?: return@forEach
                        if (domain.itemSelectable) {
                            val items = summaryById[domainId]?.items.orEmpty()
                            val map = itemSelectedByDomain[domainId].orEmpty()
                            val selectedKeys = items.filter { map[it.key] == true }.mapTo(linkedSetOf()) { it.key }
                            itemSelections[domainId] = if (selectedKeys.size == items.size) null else selectedKeys
                        } else {
                            itemSelections[domainId] = null
                        }
                    }
                    onConfirm(selectedDomainIds, itemSelections)
                },
                enabled = selectedDomainIds.isNotEmpty(),
                shape = CircleShape,
                modifier = Modifier.testTag("export_backup_confirm_button")
            ) {
                Text(
                    text = tr("백업 내보내기", "Export Backup"),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.testTag("export_backup_cancel_button")
            ) {
                Text(
                    text = tr("취소", "Cancel"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(32.dp)
    )
}

@Composable
internal fun BackupDomainHeaderRow(
    title: String,
    icon: ImageVector,
    toggleState: ToggleableState,
    countLabel: String,
    canExpand: Boolean,
    isExpanded: Boolean,
    enabled: Boolean = true,
    onExpandToggle: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotationState by rememberViscoelasticFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
        label = "domain_expand_rotation"
    )
    val isActive = enabled && toggleState != ToggleableState.Off
    val contentAlpha = if (!enabled) 0.38f else if (isActive) 1f else 0.55f

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TriStateCheckbox(
            state = toggleState,
            enabled = enabled,
            onClick = if (enabled) onToggle else null
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        if (canExpand) {
            IconButton(
                onClick = onExpandToggle,
                enabled = enabled
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = tr("항목 펼치기", "Expand items"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(rotationState)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(8.dp))
        }
    }
}

@Composable
internal fun BackupSelectableItemRow(
    item: DomainItemPreview,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.5f
    val defaultPrimary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onToggle(!checked) }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle
        )
        if (!item.colorHex.isNullOrBlank()) {
            val dotColor = remember(item.colorHex, isDark, defaultPrimary) {
                resolveAchromaticGroupColor(
                    colorHex = item.colorHex,
                    isDark = isDark,
                    defaultColor = defaultPrimary
                )
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = localizeCsat(item.label),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = listOf(item.subtitle, item.meta).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

internal fun iconForDomain(domainId: String): ImageVector = when (domainId) {
    "sound_library" -> Icons.Default.MusicNote
    "reservation_groups" -> Icons.Default.Folder
    "reservations" -> Icons.Default.Alarm
    "subjects" -> Icons.Default.MenuBook
    "materials" -> Icons.Default.LibraryBooks
    "study_plans" -> Icons.Default.EventNote
    "study_records" -> Icons.Default.HistoryEdu
    "planner_year" -> Icons.Default.CalendarMonth
    "planner_week" -> Icons.Default.ViewWeek
    "planner_day" -> Icons.Default.Today
    "study_apps" -> Icons.Default.Apps
    "app_settings" -> Icons.Default.Settings
    "timer_settings" -> Icons.Default.Timer
    else -> Icons.Default.Inventory2
}
