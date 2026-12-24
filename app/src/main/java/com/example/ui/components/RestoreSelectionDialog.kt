package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupIntegrityStatus
import com.example.data.backup.BackupPreview
import com.example.data.backup.BackupRegistry
import com.example.data.backup.BackupRestorer
import com.example.data.backup.DomainSummary
import com.example.data.backup.RestoreMode
import com.example.data.backup.RestoreOptions
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.utils.isKoreanLocale
import com.example.utils.tr

/**
 * BackupRestorer.peek + manifest.domains 기반 동적 복원 선택 다이얼로그 (Backup Format v4).
 *
 * - v1~v3 구버전 백업도 LegacyBackupReader를 통해 동일한 화면으로 미리보기·복원합니다.
 * - 현재 앱보다 새로운 `backupFormatVersion`이나 손상된 백업은 복원을 차단합니다.
 * - 알 수 없는 도메인은 비활성 항목으로 표시하고 건너뜁니다.
 */
@Composable
fun RestoreSelectionDialog(
    uri: Uri,
    onConfirm: (
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?>,
        options: RestoreOptions
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isKorean = isKoreanLocale()
    var preview by remember(uri) { mutableStateOf<BackupPreview?>(null) }
    var isLoading by remember(uri) { mutableStateOf(true) }

    LaunchedEffect(uri) {
        isLoading = true
        preview = runCatching { BackupRestorer.peek(context, uri) }.getOrNull()
        isLoading = false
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
                    text = tr("백업 파일 분석 중", "Analyzing Backup"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(40.dp))
                    Text(
                        text = tr("백업 매니페스트와 무결성을 확인하는 중입니다...", "Checking backup manifest and integrity..."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(32.dp)
        )
        return
    }

    val loaded = preview
    if (loaded == null || loaded.formatTooNew || loaded.integrityStatus == BackupIntegrityStatus.CORRUPTED) {
        val errorMessage = loaded?.formatError
            ?: loaded?.integrityIssues?.firstOrNull()
            ?: tr("올바른 백업 파일이 아니거나 손상되었습니다.", "This backup file is invalid or corrupted.")
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("restore_error_ok_button")
                ) {
                    Text(tr("확인", "OK"))
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (loaded?.formatTooNew == true) {
                            tr("지원하지 않는 백업 버전", "Unsupported Backup Version")
                        } else {
                            tr("불러오기 오류", "Import Error")
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            text = {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(32.dp)
        )
        return
    }

    val manifest = loaded.manifest
    val knownDomains = remember(manifest) {
        BackupRegistry.visibleDomains.filter { it.id in manifest.domains }
    }
    val hiddenKnownDomainIds = remember(manifest) {
        BackupRegistry.domains.filter { !it.visibleInList && it.id in manifest.domains }.map { it.id }
    }
    val groupedDomains = remember(knownDomains) {
        knownDomains.groupBy { it.category }.toSortedMap(compareBy { it.sortOrder })
    }

    val domainSelected = remember(knownDomains) {
        mutableStateMapOf<String, Boolean>().apply {
            knownDomains.forEach { put(it.id, true) }
        }
    }
    val itemSelectedByDomain = remember(knownDomains, loaded) {
        mutableStateMapOf<String, MutableMap<String, Boolean>>().apply {
            knownDomains.filter { it.itemSelectable }.forEach { domain ->
                val map = mutableStateMapOf<String, Boolean>()
                loaded.domainSummaries[domain.id]?.items.orEmpty().forEach { item ->
                    map[item.key] = true
                }
                put(domain.id, map)
            }
        }
    }
    val expandedDomains = remember { mutableStateMapOf<String, Boolean>() }

    var restoreMode by remember { mutableStateOf(RestoreMode.REPLACE) }
    var skipBrokenRefs by remember { mutableStateOf(true) }
    var allowHashMismatch by remember { mutableStateOf(false) }

    fun domainToggleState(domainId: String): ToggleableState {
        val domain = BackupRegistry.find(domainId) ?: return ToggleableState.Off
        if (!domain.itemSelectable) {
            return if (domainSelected[domainId] == true) ToggleableState.On else ToggleableState.Off
        }
        val items = loaded.domainSummaries[domainId]?.items.orEmpty()
        if (items.isEmpty()) {
            return if (domainSelected[domainId] == true) ToggleableState.On else ToggleableState.Off
        }
        val map = itemSelectedByDomain[domainId].orEmpty()
        val count = items.count { map[it.key] == true }
        return when (count) {
            0 -> ToggleableState.Off
            items.size -> ToggleableState.On
            else -> ToggleableState.Indeterminate
        }
    }

    fun setDomainChecked(domainId: String, checked: Boolean) {
        domainSelected[domainId] = checked
        val domain = BackupRegistry.find(domainId) ?: return
        if (domain.itemSelectable) {
            val map = itemSelectedByDomain[domainId]
            loaded.domainSummaries[domainId]?.items.orEmpty().forEach { item ->
                map?.set(item.key, checked)
            }
        }
    }

    val selectedDomainIds = knownDomains.filter { domainToggleState(it.id) != ToggleableState.Off }
        .mapTo(linkedSetOf()) { it.id }

    val missingDeps = remember(selectedDomainIds, manifest) {
        BackupRegistry.missingDependencies(selectedDomainIds, manifest.domains.keys)
    }

    val hasHashWarning = loaded.integrityStatus == BackupIntegrityStatus.HASH_MISMATCH_WARNING
    val hasAnyRestorableSelection = selectedDomainIds.isNotEmpty() ||
        (knownDomains.isEmpty() && hiddenKnownDomainIds.isNotEmpty())
    val canConfirm = hasAnyRestorableSelection && (!hasHashWarning || allowHashMismatch)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = tr("백업 복원 항목 선택", "Select Items to Restore"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Box(modifier = Modifier.heightIn(max = 500.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 백업 메타 정보 카드
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (loaded.isLegacy) {
                                        tr("구버전 백업 (v${manifest.backupFormatVersion} 호환)", "Legacy Backup (v${manifest.backupFormatVersion})")
                                    } else {
                                        tr("백업 형식 v${manifest.backupFormatVersion}", "Backup Format v${manifest.backupFormatVersion}")
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val badgeText = when (loaded.integrityStatus) {
                                    BackupIntegrityStatus.VERIFIED -> tr("검증됨", "Verified")
                                    BackupIntegrityStatus.NO_MANIFEST -> tr("매니페스트 없음", "No manifest")
                                    BackupIntegrityStatus.HASH_MISMATCH_WARNING -> tr("해시 불일치", "Hash mismatch")
                                    BackupIntegrityStatus.CORRUPTED -> tr("손상됨", "Corrupted")
                                }
                                val badgeColor = when (loaded.integrityStatus) {
                                    BackupIntegrityStatus.VERIFIED -> MaterialTheme.colorScheme.primary
                                    BackupIntegrityStatus.HASH_MISMATCH_WARNING -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor
                                )
                            }
                            if (manifest.createdAtKst.isNotBlank()) {
                                Text(
                                    text = tr("생성: ${manifest.createdAtKst}", "Created: ${manifest.createdAtKst}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (manifest.appVersion.isNotBlank()) {
                                Text(
                                    text = tr("앱 버전: ${manifest.appVersion}", "App version: ${manifest.appVersion}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (manifest.files.isNotEmpty()) {
                                Text(
                                    text = tr(
                                        "포함된 사용자 음원 파일: ${manifest.files.size}개",
                                        "Bundled audio files: ${manifest.files.size}"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // manifest 경고 및 해시 불일치 즉시 승인 스위치 (상단 배치로 스크롤 없이 바로 확인 가능)
                    if (manifest.warnings.isNotEmpty() || loaded.integrityIssues.isNotEmpty() || hasHashWarning) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tr("백업 주의 사항", "Backup Warnings"),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                loaded.integrityIssues.take(4).forEach { issue ->
                                    Text(
                                        text = "• $issue",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                manifest.warnings.take(3).forEach { w ->
                                    Text(
                                        text = "• ${w.itemName.ifBlank { w.domain }}: ${w.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                if (hasHashWarning) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.25f),
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { allowHashMismatch = !allowHashMismatch }
                                            .padding(horizontal = 2.dp)
                                            .testTag("restore_allow_hash_mismatch_row"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = allowHashMismatch,
                                            onCheckedChange = { allowHashMismatch = it }
                                        )
                                        Text(
                                            text = tr(
                                                "해시 불일치를 무시하고 계속 복원",
                                                "Ignore hash mismatch and continue"
                                            ),
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 복원 모드 선택
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = restoreMode == RestoreMode.REPLACE,
                            onClick = { restoreMode = RestoreMode.REPLACE },
                            label = { Text(tr("덮어쓰기", "Replace")) },
                            modifier = Modifier.testTag("restore_mode_replace_chip")
                        )
                        FilterChip(
                            selected = restoreMode == RestoreMode.MERGE,
                            onClick = { restoreMode = RestoreMode.MERGE },
                            label = { Text(tr("병합", "Merge")) },
                            modifier = Modifier.testTag("restore_mode_merge_chip")
                        )
                    }

                    // 의존성 경고
                    if (missingDeps.isNotEmpty()) {
                        val depIds = missingDeps.values.flatten().distinct()
                        val depNames = depIds.mapNotNull { BackupRegistry.find(it)?.title?.resolve(isKorean) }
                            .joinToString(", ")
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "연결된 항목($depNames)이 선택되지 않았습니다.",
                                        "Related items ($depNames) are not selected."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                TextButton(
                                    onClick = { depIds.forEach { setDomainChecked(it, true) } },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(tr("연결 항목 함께 선택", "Include related items"))
                                }
                            }
                        }
                    }

                    // 도메인 목록 (manifest.domains 기반 동적 생성)
                    groupedDomains.forEach { (category, domains) ->
                        Text(
                            text = category.title(isKorean),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp)),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                domains.forEachIndexed { idx, domain ->
                                    val summary = loaded.domainSummaries[domain.id] ?: DomainSummary(domain.id, 0)
                                    val state = domainToggleState(domain.id)
                                    val isExpanded = expandedDomains[domain.id] == true
                                    val items = summary.items
                                    val selCount = if (domain.itemSelectable && items.isNotEmpty()) {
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
                                            "$selCount/${items.size}"
                                        } else {
                                            "${summary.itemCount}"
                                        },
                                        canExpand = domain.itemSelectable && items.isNotEmpty(),
                                        isExpanded = isExpanded,
                                        onExpandToggle = { expandedDomains[domain.id] = !isExpanded },
                                        onToggle = { setDomainChecked(domain.id, state != ToggleableState.On) },
                                        modifier = Modifier.testTag("restore_domain_row_${domain.id}")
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
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                                    }
                                }
                            }
                        }
                    }

                    // 알 수 없는 도메인 비활성 표시
                    if (loaded.unknownDomains.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = tr("현재 앱에서 지원하지 않는 항목 (건너뜀)", "Unsupported items (will be skipped)"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                loaded.unknownDomains.forEach { id ->
                                    Text(
                                        text = "• $id",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                            }
                        }
                    }

                    // 복원 옵션
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { skipBrokenRefs = !skipBrokenRefs }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = skipBrokenRefs,
                                onCheckedChange = { skipBrokenRefs = it }
                            )
                            Text(
                                text = tr("깨진 참조 건너뛰기 및 기본값 대체", "Skip broken references"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val domainsToRestore = linkedSetOf<String>()
                    domainsToRestore.addAll(selectedDomainIds)
                    if (selectedDomainIds.any { BackupRegistry.find(it)?.category == com.example.data.backup.BackupCategory.STUDY } ||
                        (knownDomains.isEmpty() && hiddenKnownDomainIds.isNotEmpty())
                    ) {
                        domainsToRestore.addAll(hiddenKnownDomainIds)
                    }
                    val itemSelections = linkedMapOf<String, Set<String>?>()
                    selectedDomainIds.forEach { domainId ->
                        val domain = BackupRegistry.find(domainId) ?: return@forEach
                        if (domain.itemSelectable) {
                            val items = loaded.domainSummaries[domainId]?.items.orEmpty()
                            val map = itemSelectedByDomain[domainId].orEmpty()
                            val keys = items.filter { map[it.key] == true }.mapTo(linkedSetOf()) { it.key }
                            itemSelections[domainId] = if (keys.size == items.size) null else keys
                        } else {
                            itemSelections[domainId] = null
                        }
                    }
                    onConfirm(
                        domainsToRestore,
                        itemSelections,
                        RestoreOptions(
                            mode = restoreMode,
                            skipBrokenRefs = skipBrokenRefs,
                            allowHashMismatch = allowHashMismatch
                        )
                    )
                },
                enabled = canConfirm,
                shape = CircleShape,
                modifier = Modifier.testTag("restore_backup_confirm_button")
            ) {
                Text(
                    text = tr("복원 시작", "Start Restore"),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier.testTag("restore_backup_cancel_button")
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
