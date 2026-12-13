package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.progress.*
import com.example.data.repository.ProgressManagementRepository
import com.example.ui.components.ClothLiftShape
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 학습 관리 > 진도 관리(PROGRESS_MANAGEMENT) 통합 화면:
 * - ① 상위 범주 및 다단계 분류 체계 (독립적 5대 범주 트리 관리)
 * - ② 개별 학습 항목의 9개 데이터 그룹 구조 및 누적 학습 기록 관리
 */
@Composable
internal fun ProgressManagementPane(
    cardShape: Shape,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember { ProgressManagementRepository.getInstance(context) }

    val categories by repository.categories.collectAsState()
    val learningItems by repository.learningItems.collectAsState()

    var activeTabMode by remember { mutableIntStateOf(0) } // 0: 학습 진도 현황, 1: 5대 범주 관리
    var selectedTypeFilter by remember { mutableStateOf<ProgressItemType?>(null) }
    var selectedStatusFilter by remember { mutableStateOf<LearningItemStatus?>(null) }

    // 다이얼로그 상태
    var showEditItemDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<LearningProgressItem?>(null) }

    var showQuickLogDialog by remember { mutableStateOf(false) }
    var quickLogTargetItem by remember { mutableStateOf<LearningProgressItem?>(null) }

    var showCategoryEditDialog by remember { mutableStateOf(false) }
    var categoryDialogRoot by remember { mutableStateOf(RootProgressCategory.EDUCATION_INFO) }
    var categoryDialogParentId by remember { mutableStateOf<String?>(null) }
    var editingCategoryNode by remember { mutableStateOf<ProgressCategoryNode?>(null) }

    val isKo = isKoreanLocale()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. 상단 2계층 뷰 전환 세그먼트 (진도 현황 ↔ 5대 범주 관리)
        SettingsClothCard(
            id = "progress_mgmt_tab_switcher_card",
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            clothShape = ClothLiftShape.Pill,
            lift = 0.98f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tab1Title = tr("학습 진도 현황", "Progress Status")
                val tab2Title = tr("5대 범주 관리 (분류 체계)", "Category System")

                SettingsClothSubTile(
                    id = "progress_tab_btn_0",
                    onClick = { activeTabMode = 0 },
                    isSelected = activeTabMode == 0,
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = if (activeTabMode == 0) 0.68f else 0.44f,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("progress_tab_items_btn")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (activeTabMode == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab1Title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (activeTabMode == 0) FontWeight.ExtraBold else FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }

                SettingsClothSubTile(
                    id = "progress_tab_btn_1",
                    onClick = { activeTabMode = 1 },
                    isSelected = activeTabMode == 1,
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = if (activeTabMode == 1) 0.68f else 0.44f,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("progress_tab_categories_btn")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountTree,
                            contentDescription = null,
                            tint = if (activeTabMode == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab2Title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (activeTabMode == 1) FontWeight.ExtraBold else FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 2. 탭별 메인 뷰 렌더링
        if (activeTabMode == 0) {
            // [학습 진도 현황]
            ProgressItemsSection(
                items = learningItems,
                categories = categories,
                cardShape = cardShape,
                selectedTypeFilter = selectedTypeFilter,
                onSelectTypeFilter = { selectedTypeFilter = it },
                selectedStatusFilter = selectedStatusFilter,
                onSelectStatusFilter = { selectedStatusFilter = it },
                onAddNewItem = {
                    editingItem = null
                    showEditItemDialog = true
                },
                onClickItem = { item ->
                    editingItem = item
                    showEditItemDialog = true
                },
                onQuickIncrement = { itemId ->
                    repository.quickIncrementProgress(itemId, 1.0)
                    Toast.makeText(context, context.tr("진도가 1단위 증가했습니다.", "Progress incremented by 1 unit."), Toast.LENGTH_SHORT).show()
                },
                onOpenQuickLog = { item ->
                    quickLogTargetItem = item
                    showQuickLogDialog = true
                }
            )
        } else {
            // [5대 범주 관리 (분류 체계)]
            ProgressCategoriesSection(
                categories = categories,
                learningItems = learningItems,
                cardShape = cardShape,
                onAddSubCategory = { root, parentId ->
                    categoryDialogRoot = root
                    categoryDialogParentId = parentId
                    editingCategoryNode = null
                    showCategoryEditDialog = true
                },
                onEditCategory = { node ->
                    categoryDialogRoot = node.rootCategory
                    categoryDialogParentId = node.parentId
                    editingCategoryNode = node
                    showCategoryEditDialog = true
                },
                onDeleteCategory = { node ->
                    repository.deleteCategory(node.id)
                    Toast.makeText(context, context.tr("${node.name} 범주가 삭제되었습니다.", "Deleted category ${node.name}."), Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    // 학습 항목 생성 / 수정 다이얼로그 (9개 데이터 그룹)
    if (showEditItemDialog) {
        LearningItemEditDialog(
            item = editingItem,
            categories = categories,
            onDismiss = { showEditItemDialog = false },
            onSave = { savedItem ->
                repository.saveLearningItem(savedItem)
                showEditItemDialog = false
                Toast.makeText(context, context.tr("학습 항목이 저장되었습니다.", "Learning item saved."), Toast.LENGTH_SHORT).show()
            },
            onDelete = { itemId ->
                repository.deleteLearningItem(itemId)
                showEditItemDialog = false
                Toast.makeText(context, context.tr("학습 항목이 삭제되었습니다.", "Learning item deleted."), Toast.LENGTH_SHORT).show()
            }
        )
    }

    // 학습 기록 추가 다이얼로그
    if (showQuickLogDialog && quickLogTargetItem != null) {
        AddStudyLogDialog(
            item = quickLogTargetItem!!,
            onDismiss = { showQuickLogDialog = false },
            onSaveLog = { amount, duration, content, memo, autoApply ->
                repository.addStudyLog(quickLogTargetItem!!.id, amount, duration, content, memo, autoApply)
                showQuickLogDialog = false
                Toast.makeText(context, context.tr("학습 기록이 저장되었습니다.", "Study log added."), Toast.LENGTH_SHORT).show()
            }
        )
    }

    // 범주 노드 추가 / 수정 다이얼로그
    if (showCategoryEditDialog) {
        CategoryNodeEditDialog(
            node = editingCategoryNode,
            defaultRoot = categoryDialogRoot,
            defaultParentId = categoryDialogParentId,
            allCategories = categories,
            onDismiss = { showCategoryEditDialog = false },
            onSave = { name, parentId, root, group, desc ->
                if (editingCategoryNode == null) {
                    repository.addCategory(name, parentId, root, group, desc)
                    Toast.makeText(context, context.tr("새 범주가 추가되었습니다.", "New category added."), Toast.LENGTH_SHORT).show()
                } else {
                    repository.updateCategory(
                        editingCategoryNode!!.copy(
                            name = name,
                            parentId = parentId,
                            rootCategory = root,
                            group = group,
                            description = desc
                        )
                    )
                    Toast.makeText(context, context.tr("범주가 수정되었습니다.", "Category updated."), Toast.LENGTH_SHORT).show()
                }
                showCategoryEditDialog = false
            }
        )
    }
}

/**
 * [학습 진도 현황] 메인 섹션
 */
@Composable
private fun ProgressItemsSection(
    items: List<LearningProgressItem>,
    categories: List<ProgressCategoryNode>,
    cardShape: Shape,
    selectedTypeFilter: ProgressItemType?,
    onSelectTypeFilter: (ProgressItemType?) -> Unit,
    selectedStatusFilter: LearningItemStatus?,
    onSelectStatusFilter: (LearningItemStatus?) -> Unit,
    onAddNewItem: () -> Unit,
    onClickItem: (LearningProgressItem) -> Unit,
    onQuickIncrement: (String) -> Unit,
    onOpenQuickLog: (LearningProgressItem) -> Unit
) {
    val totalCount = items.size
    val inProgressCount = items.count { it.status == LearningItemStatus.IN_PROGRESS }
    val completedCount = items.count { it.isEffectivelyCompleted }
    val avgProgress = if (items.isNotEmpty()) {
        (items.sumOf { it.progressRatePercent }.toDouble() / items.size.toDouble()).roundToInt()
    } else 0

    // 통계 카드
    SettingsClothCard(
        id = "progress_overview_stats_card",
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.TrendingUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("학습 진도 요약", "Progress Overview"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    onClick = onAddNewItem,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.testTag("progress_add_new_item_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("새 항목 추가", "Add Item"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatMetricBox(
                    modifier = Modifier.weight(1f),
                    label = tr("전체 항목", "Total Items"),
                    value = "$totalCount",
                    sub = tr("등록된 학습", "Enrolled")
                )
                StatMetricBox(
                    modifier = Modifier.weight(1f),
                    label = tr("진행 중", "In Progress"),
                    value = "$inProgressCount",
                    sub = tr("학습 수행 중", "Active")
                )
                StatMetricBox(
                    modifier = Modifier.weight(1f),
                    label = tr("평균 진도율", "Avg Rate"),
                    value = "$avgProgress%",
                    sub = tr("완료 ${completedCount}개", "$completedCount Done"),
                    isAccent = true
                )
            }
        }
    }

    // 유형 필터 칩 바
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(
                selected = selectedTypeFilter == null,
                onClick = { onSelectTypeFilter(null) },
                label = { Text(tr("전체 유형", "All Types")) }
            )
        }
        items(ProgressItemType.entries.toTypedArray()) { type ->
            FilterChip(
                selected = selectedTypeFilter == type,
                onClick = { onSelectTypeFilter(if (selectedTypeFilter == type) null else type) },
                label = { Text(type.titleKo) }
            )
        }
    }

    val filteredItems = items.filter { item ->
        val typeMatch = selectedTypeFilter == null || item.itemType == selectedTypeFilter
        val statusMatch = selectedStatusFilter == null || item.status == selectedStatusFilter
        typeMatch && statusMatch
    }

    if (filteredItems.isEmpty()) {
        SettingsClothCard(
            id = "progress_empty_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.58f
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlaylistAddCheck,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = tr("해당 조건의 학습 항목이 없습니다.", "No learning items found for this filter."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onAddNewItem,
                    shape = CircleShape
                ) {
                    Text(tr("첫 학습 항목 등록하기", "Register First Learning Item"))
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            filteredItems.forEach { item ->
                LearningItemProgressCard(
                    item = item,
                    categories = categories,
                    shape = cardShape,
                    onClick = { onClickItem(item) },
                    onQuickIncrement = { onQuickIncrement(item.id) },
                    onOpenQuickLog = { onOpenQuickLog(item) }
                )
            }
        }
    }
}

/**
 * 개별 학습 항목 카드 (9개 데이터 그룹 요약 및 진도 조작)
 */
@Composable
private fun LearningItemProgressCard(
    item: LearningProgressItem,
    categories: List<ProgressCategoryNode>,
    shape: Shape,
    onClick: () -> Unit,
    onQuickIncrement: () -> Unit,
    onOpenQuickLog: () -> Unit
) {
    val rate = item.progressRatePercent
    val isDone = item.isEffectivelyCompleted

    val sourceNames = remember(item.educationSourceIds, categories) {
        categories.filter { item.educationSourceIds.contains(it.id) }.map { it.name }
    }
    val personNames = remember(item.educationPersonIds, categories) {
        categories.filter { item.educationPersonIds.contains(it.id) }.map { it.name }
    }
    val subjectNode = remember(item.subjectId, categories) {
        categories.firstOrNull { it.id == item.subjectId }
    }
    val domainNode = remember(item.domainId, categories) {
        categories.firstOrNull { it.id == item.domainId }
    }

    val eduInfoText = buildString {
        if (sourceNames.isNotEmpty()) append(sourceNames.joinToString(", "))
        if (personNames.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append(personNames.joinToString(", "))
        }
    }

    val taxonomyText = buildString {
        if (subjectNode != null) append(subjectNode.name)
        if (domainNode != null) {
            if (isNotEmpty()) append(" > ")
            append(domainNode.name)
        }
    }

    SettingsClothCard(
        id = "learning_item_card_${item.id}",
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("learning_item_${item.id}"),
        shape = shape,
        clothShape = ClothLiftShape.RoundedRect(36.dp),
        lift = if (isDone) 0.60f else 0.94f
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 상단: 유형 배지, 상태 배지, 숙련도
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ItemBadge(
                        text = item.itemType.titleKo,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    ItemBadge(
                        text = item.status.titleKo,
                        containerColor = if (isDone) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (isDone) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (item.priority == LearningPriority.HIGH) {
                        ItemBadge(
                            text = tr("우선", "High"),
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                if (item.proficiencyLevel != ProficiencyLevel.NOT_SET) {
                    Text(
                        text = "${item.proficiencyLevel.titleKo} ★".repeat(item.proficiencyLevel.stars),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // 제목 및 부제
            Column {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (eduInfoText.isNotEmpty() || taxonomyText.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = listOf(eduInfoText, taxonomyText).filter { it.isNotEmpty() }.joinToString(" | "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 진도 프로그레스 바 및 수치
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (item.progressMode) {
                            ProgressMetricMode.MANUAL -> tr("수동 진도율", "Manual Rate")
                            ProgressMetricMode.SECTION -> tr("단원/구간 기준", "Section Based")
                            ProgressMetricMode.QUANTITY -> "${item.completedAmount.toInt()} / ${item.totalAmount.toInt()} ${item.progressUnit}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$rate%",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                LinearProgressIndicator(
                    progress = { (rate / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            // 하단 조작 버튼 (빠른 +1 진도 추가 / 학습 기록 작성)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onOpenQuickLog,
                    shape = CircleShape
                ) {
                    Icon(imageVector = Icons.Default.EditCalendar, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("기록 추가", "Add Log"))
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalButton(
                    onClick = onQuickIncrement,
                    shape = CircleShape,
                    enabled = !isDone
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("+1 ${item.progressUnit}")
                }
            }
        }
    }
}

/**
 * [5대 범주 관리] 섹션 (독립적인 5대 범주 탭 + 무한 depth 다단계 트리 뷰)
 */
@Composable
private fun ProgressCategoriesSection(
    categories: List<ProgressCategoryNode>,
    learningItems: List<LearningProgressItem>,
    cardShape: Shape,
    onAddSubCategory: (RootProgressCategory, String?) -> Unit,
    onEditCategory: (ProgressCategoryNode) -> Unit,
    onDeleteCategory: (ProgressCategoryNode) -> Unit
) {
    var selectedRoot by remember { mutableStateOf(RootProgressCategory.EDUCATION_INFO) }

    // 5대 최상위 범주 셀렉터
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(RootProgressCategory.entries.toTypedArray()) { root ->
            FilterChip(
                selected = selectedRoot == root,
                onClick = { selectedRoot = root },
                leadingIcon = {
                    Text(
                        text = root.numberRoman,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                },
                label = { Text(root.titleKo) }
            )
        }
    }

    // 설명 배너
    SettingsClothCard(
        id = "category_root_banner_${selectedRoot.name}",
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(36.dp),
        lift = 0.98f
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${selectedRoot.numberRoman}. ${selectedRoot.titleKo}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = selectedRoot.descriptionKo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                onClick = { onAddSubCategory(selectedRoot, null) },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = tr("최상위 추가", "Add Top"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }

    val rootNodes = categories.filter { it.rootCategory == selectedRoot && it.parentId == null }
        .sortedBy { it.sortOrder }

    if (rootNodes.isEmpty()) {
        Text(
            text = tr("등록된 범주가 없습니다. 상단 버튼으로 추가하세요.", "No categories. Tap button to add."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rootNodes.forEach { node ->
                CategoryTreeItemView(
                    node = node,
                    allCategories = categories,
                    learningItems = learningItems,
                    cardShape = cardShape,
                    onAddChild = { onAddSubCategory(selectedRoot, node.id) },
                    onEdit = { onEditCategory(node) },
                    onDelete = { onDeleteCategory(node) }
                )
            }
        }
    }
}

/**
 * 다단계 트리 재귀 렌더러
 */
@Composable
private fun CategoryTreeItemView(
    node: ProgressCategoryNode,
    allCategories: List<ProgressCategoryNode>,
    learningItems: List<LearningProgressItem>,
    cardShape: Shape,
    onAddChild: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val children = remember(node.id, allCategories) {
        allCategories.filter { it.parentId == node.id }.sortedBy { it.sortOrder }
    }
    var isExpanded by remember { mutableStateOf(true) }

    // Notion 스타일 롤업: 이 범주를 참조하는 학습 항목 수
    val relatedCount = remember(node.id, learningItems) {
        learningItems.count { item ->
            item.subjectId == node.id ||
                item.domainId == node.id ||
                item.chapterIds.contains(node.id) ||
                item.educationSourceIds.contains(node.id) ||
                item.educationPersonIds.contains(node.id) ||
                item.learningTypeId == node.id ||
                item.learningStageId == node.id ||
                item.learningPurposeId == node.id ||
                item.relatedExamId == node.id
        }
    }

    val indentDp = (node.depth * 18).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp)
    ) {
        SettingsClothCard(
            id = "cat_node_card_${node.id}",
            shape = RoundedCornerShape(24.dp),
            clothShape = ClothLiftShape.RoundedRect(24.dp),
            lift = 0.52f,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (children.isNotEmpty()) {
                        IconButton(
                            onClick = { isExpanded = !isExpanded },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    } else {
                        Spacer(modifier = Modifier.width(28.dp))
                    }

                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = node.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (node.isUserDefined) {
                                Spacer(modifier = Modifier.width(6.dp))
                                ItemBadge(
                                    text = tr("사용자", "Custom"),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "${node.group.titleKo} · " + tr("연결 ${relatedCount}개", "$relatedCount linked"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onAddChild, modifier = Modifier.size(32.dp)) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = tr("하위 범주 추가", "Add Subcategory"), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(imageVector = Icons.Default.Edit, contentDescription = tr("수정", "Edit"), modifier = Modifier.size(18.dp))
                    }
                    if (node.isUserDefined) {
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = tr("삭제", "Delete"), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (children.isNotEmpty() && isExpanded) {
            Spacer(modifier = Modifier.height(6.dp))
            children.forEach { child ->
                CategoryTreeItemView(
                    node = child,
                    allCategories = allCategories,
                    learningItems = learningItems,
                    cardShape = cardShape,
                    onAddChild = { onAddChild() },
                    onEdit = onEdit,
                    onDelete = onDelete
                )
            }
        }
    }
}

/**
 * 학습 항목 생성 / 수정 다이얼로그 (9개 데이터 그룹 완벽 입력)
 */
@Composable
private fun LearningItemEditDialog(
    item: LearningProgressItem?,
    categories: List<ProgressCategoryNode>,
    onDismiss: () -> Unit,
    onSave: (LearningProgressItem) -> Unit,
    onDelete: (String) -> Unit
) {
    var title by remember { mutableStateOf(item?.title ?: "") }
    var itemType by remember { mutableStateOf(item?.itemType ?: ProgressItemType.COURSE) }
    var description by remember { mutableStateOf(item?.description ?: "") }
    var customIdentifier by remember { mutableStateOf(item?.customIdentifier ?: "") }

    var selectedSourceIds by remember { mutableStateOf(item?.educationSourceIds?.toSet() ?: emptySet()) }
    var selectedPersonIds by remember { mutableStateOf(item?.educationPersonIds?.toSet() ?: emptySet()) }

    var selectedSubjectId by remember { mutableStateOf(item?.subjectId) }
    var selectedDomainId by remember { mutableStateOf(item?.domainId) }

    var progressMode by remember { mutableStateOf(item?.progressMode ?: ProgressMetricMode.QUANTITY) }
    var progressUnit by remember { mutableStateOf(item?.progressUnit ?: itemType.defaultUnitKo) }
    var totalAmountStr by remember { mutableStateOf(item?.totalAmount?.toInt()?.toString() ?: "40") }
    var completedAmountStr by remember { mutableStateOf(item?.completedAmount?.toInt()?.toString() ?: "0") }
    var manualRateStr by remember { mutableStateOf(item?.manualProgressPercent?.toString() ?: "0") }
    var completionCondition by remember { mutableStateOf(item?.completionCondition ?: "") }

    var priority by remember { mutableStateOf(item?.priority ?: LearningPriority.NORMAL) }
    var status by remember { mutableStateOf(item?.status ?: LearningItemStatus.IN_PROGRESS) }
    var proficiency by remember { mutableStateOf(item?.proficiencyLevel ?: ProficiencyLevel.NOT_SET) }
    var weakPoints by remember { mutableStateOf(item?.weakPoints ?: "") }
    var memo by remember { mutableStateOf(item?.memo ?: "") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                // 다이얼로그 헤더
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (item == null) tr("새 학습 항목 등록", "New Learning Item") else tr("학습 항목 편집", "Edit Learning Item"),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = tr("닫기", "Close"))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 스크롤 본문 (9개 그룹 입력)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. 기본 정보
                    Text(
                        text = tr("1. 기본 정보", "1. Basic Info"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(tr("항목명 (필수)", "Title (Required)")) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    // 항목 유형 선택
                    Text(text = tr("항목 유형", "Item Type"), style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ProgressItemType.entries.toTypedArray()) { type ->
                            FilterChip(
                                selected = itemType == type,
                                onClick = {
                                    itemType = type
                                    progressUnit = type.defaultUnitKo
                                },
                                label = { Text(type.titleKo) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text(tr("항목 설명", "Description")) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // 2. 교육 정보 (플랫폼 / 강사 연결)
                    Text(
                        text = tr("2. 교육 정보 연결 (재사용 범주)", "2. Education Info (Reusable)"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    val sources = categories.filter { it.group == ProgressCategoryGroup.EDUCATION_SOURCE }
                    if (sources.isNotEmpty()) {
                        Text(text = tr("교육 출처 (플랫폼/학원)", "Sources"), style = MaterialTheme.typography.labelSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(sources) { src ->
                                FilterChip(
                                    selected = selectedSourceIds.contains(src.id),
                                    onClick = {
                                        selectedSourceIds = if (selectedSourceIds.contains(src.id)) {
                                            selectedSourceIds - src.id
                                        } else {
                                            selectedSourceIds + src.id
                                        }
                                    },
                                    label = { Text(src.name) }
                                )
                            }
                        }
                    }

                    val persons = categories.filter { it.group == ProgressCategoryGroup.EDUCATION_PERSON }
                    if (persons.isNotEmpty()) {
                        Text(text = tr("교육 인력 (강사/저자)", "Personnel"), style = MaterialTheme.typography.labelSmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(persons) { per ->
                                FilterChip(
                                    selected = selectedPersonIds.contains(per.id),
                                    onClick = {
                                        selectedPersonIds = if (selectedPersonIds.contains(per.id)) {
                                            selectedPersonIds - per.id
                                        } else {
                                            selectedPersonIds + per.id
                                        }
                                    },
                                    label = { Text(per.name) }
                                )
                            }
                        }
                    }

                    // 3. 학습 분류 (과목 / 영역)
                    Text(
                        text = tr("3. 학습 분류 (과목 및 영역)", "3. Taxonomy (Subject & Domain)"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    val subjects = categories.filter { it.group == ProgressCategoryGroup.SUBJECT }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(subjects) { subj ->
                            FilterChip(
                                selected = selectedSubjectId == subj.id,
                                onClick = { selectedSubjectId = if (selectedSubjectId == subj.id) null else subj.id },
                                label = { Text(subj.name) }
                            )
                        }
                    }

                    // 5. 진도 정보
                    Text(
                        text = tr("5. 진도 측정 정보", "5. Progress Measurement"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = completedAmountStr,
                            onValueChange = { completedAmountStr = it },
                            label = { Text(tr("완료 분량", "Completed")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = totalAmountStr,
                            onValueChange = { totalAmountStr = it },
                            label = { Text(tr("전체 분량", "Total")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = progressUnit,
                            onValueChange = { progressUnit = it },
                            label = { Text(tr("단위", "Unit")) },
                            modifier = Modifier.width(84.dp)
                        )
                    }

                    // 8. 숙련도 평가
                    Text(
                        text = tr("8. 숙련도 (진도율과 별도 관리)", "8. Proficiency (Separate from Rate)"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ProficiencyLevel.entries.toTypedArray()) { prof ->
                            FilterChip(
                                selected = proficiency == prof,
                                onClick = { proficiency = prof },
                                label = { Text(prof.titleKo) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = weakPoints,
                        onValueChange = { weakPoints = it },
                        label = { Text(tr("취약점 및 보완 사항", "Weak Points")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 하단 저장 / 삭제 버튼
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item != null) {
                        TextButton(
                            onClick = { onDelete(item.id) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(tr("삭제", "Delete"))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, shape = CircleShape) {
                            Text(tr("취소", "Cancel"))
                        }
                        Button(
                            onClick = {
                                if (title.isBlank()) return@Button
                                val total = totalAmountStr.toDoubleOrNull() ?: 40.0
                                val completed = completedAmountStr.toDoubleOrNull() ?: 0.0
                                val manual = manualRateStr.toIntOrNull() ?: 0

                                val newItem = (item ?: LearningProgressItem(
                                    id = "item_" + UUID.randomUUID().toString().take(8),
                                    title = title
                                )).copy(
                                    title = title.trim(),
                                    itemType = itemType,
                                    description = description.trim(),
                                    customIdentifier = customIdentifier.trim(),
                                    educationSourceIds = selectedSourceIds.toList(),
                                    educationPersonIds = selectedPersonIds.toList(),
                                    subjectId = selectedSubjectId,
                                    domainId = selectedDomainId,
                                    progressMode = progressMode,
                                    progressUnit = progressUnit.trim().ifEmpty { itemType.defaultUnitKo },
                                    totalAmount = total,
                                    completedAmount = completed,
                                    manualProgressPercent = manual,
                                    priority = priority,
                                    status = status,
                                    proficiencyLevel = proficiency,
                                    weakPoints = weakPoints.trim(),
                                    memo = memo.trim()
                                )
                                onSave(newItem)
                            },
                            shape = CircleShape,
                            enabled = title.isNotBlank()
                        ) {
                            Text(tr("저장", "Save"))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 학습 기록(로그) 추가 다이얼로그
 */
@Composable
private fun AddStudyLogDialog(
    item: LearningProgressItem,
    onDismiss: () -> Unit,
    onSaveLog: (Double, Int, String, String, Boolean) -> Unit
) {
    var amountStr by remember { mutableStateOf("1") }
    var durationMinutesStr by remember { mutableStateOf("60") }
    var content by remember { mutableStateOf("") }
    var memo by remember { mutableStateOf("") }
    var autoApplyToProgress by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("학습 기록 추가", "Add Study Log")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${item.title} (${item.completedAmount.toInt()} / ${item.totalAmount.toInt()} ${item.progressUnit})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text(tr("학습 분량 (${item.progressUnit})", "Amount (${item.progressUnit})")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = durationMinutesStr,
                        onValueChange = { durationMinutesStr = it },
                        label = { Text(tr("학습 시간(분)", "Duration (min)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(tr("학습 내용 (예: 미분계수 정리)", "Study Content")) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text(tr("메모", "Memo")) },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = autoApplyToProgress,
                        onCheckedChange = { autoApplyToProgress = it }
                    )
                    Text(
                        text = tr("진도 완료 분량에 즉시 반영", "Add to completed amount"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountStr.toDoubleOrNull() ?: 1.0
                    val dur = durationMinutesStr.toIntOrNull() ?: 60
                    onSaveLog(amount, dur, content, memo, autoApplyToProgress)
                },
                shape = CircleShape
            ) {
                Text(tr("기록 저장", "Save Log"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, shape = CircleShape) {
                Text(tr("취소", "Cancel"))
            }
        }
    )
}

/**
 * 범주 노드 추가 / 수정 다이얼로그 (무한 depth 지원)
 */
@Composable
private fun CategoryNodeEditDialog(
    node: ProgressCategoryNode?,
    defaultRoot: RootProgressCategory,
    defaultParentId: String?,
    allCategories: List<ProgressCategoryNode>,
    onDismiss: () -> Unit,
    onSave: (String, String?, RootProgressCategory, ProgressCategoryGroup, String) -> Unit
) {
    var name by remember { mutableStateOf(node?.name ?: "") }
    var selectedRoot by remember { mutableStateOf(node?.rootCategory ?: defaultRoot) }
    var selectedParentId by remember { mutableStateOf(node?.parentId ?: defaultParentId) }
    var description by remember { mutableStateOf(node?.description ?: "") }

    val validGroups = remember(selectedRoot) {
        ProgressCategoryGroup.entries.filter { it.root == selectedRoot }
    }
    var selectedGroup by remember(selectedRoot) {
        mutableStateOf(node?.group ?: validGroups.firstOrNull() ?: ProgressCategoryGroup.EDUCATION_SOURCE)
    }

    val parentCandidates = remember(selectedRoot, allCategories, node) {
        allCategories.filter { it.rootCategory == selectedRoot && it.id != node?.id }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (node == null) tr("새 범주 추가", "New Category") else tr("범주 수정", "Edit Category")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("범주명 (필수)", "Category Name (Required)")) },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(text = tr("상위 범주 그룹", "Category Group"), style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(validGroups) { grp ->
                        FilterChip(
                            selected = selectedGroup == grp,
                            onClick = { selectedGroup = grp },
                            label = { Text(grp.titleKo) }
                        )
                    }
                }

                Text(text = tr("부모 범주 선택 (다단계 계층)", "Parent Category (Hierarchy)"), style = MaterialTheme.typography.labelSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedParentId == null,
                            onClick = { selectedParentId = null },
                            label = { Text(tr("최상위 (부모 없음)", "Root (No Parent)")) }
                        )
                    }
                    items(parentCandidates) { parentNode ->
                        FilterChip(
                            selected = selectedParentId == parentNode.id,
                            onClick = { selectedParentId = parentNode.id },
                            label = { Text("${"> ".repeat(parentNode.depth)}${parentNode.name}") }
                        )
                    }
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(tr("설명", "Description")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(name.trim(), selectedParentId, selectedRoot, selectedGroup, description.trim())
                    }
                },
                shape = CircleShape,
                enabled = name.isNotBlank()
            ) {
                Text(tr("확인", "OK"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, shape = CircleShape) {
                Text(tr("취소", "Cancel"))
            }
        }
    )
}

@Composable
private fun StatMetricBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    sub: String,
    isAccent: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = if (isAccent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = if (isAccent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun ItemBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
