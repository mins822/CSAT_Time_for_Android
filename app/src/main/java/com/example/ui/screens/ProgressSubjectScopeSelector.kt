package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.progress.CurriculumCatalog
import com.example.data.model.progress.ExamAreaId
import com.example.data.model.subject.ExtendedCurriculumCatalog
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterTreeNode
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.model.subject.buildChapterTree
import com.example.data.model.subject.collectDescendantChapterIds
import com.example.ui.components.ClothLiftShape
import com.example.utils.tr

/**
 * 과목 ID에 대한 최신 표시명 조회:
 * 1) 과목 관리(UserSubjectEntity)의 현재 이름/별칭 우선 반영
 * 2) 2015/2022 표준 교육과정 카탈로그 폴백
 */
internal fun resolveSubjectDisplayInfo(
    subjectId: String,
    userSubjectsById: Map<String, UserSubjectEntity>,
    isKo: Boolean
): ResolvedSubjectDisplay {
    val userSubject = userSubjectsById[subjectId]
    if (userSubject != null) {
        val areaLabel = userSubject.examArea?.let { if (isKo) it.shortTitleKo else it.titleEn }.orEmpty()
        return ResolvedSubjectDisplay(
            id = subjectId,
            title = userSubject.effectiveName,
            areaLabel = areaLabel,
            isActive = userSubject.isActive,
            isRegisteredInSubjectMgmt = true
        )
    }
    val template = ExtendedCurriculumCatalog.findSubject(subjectId)
    if (template != null) {
        return ResolvedSubjectDisplay(
            id = subjectId,
            title = if (isKo) template.titleKo else template.titleEn,
            areaLabel = if (isKo) template.area.shortTitleKo else template.area.titleEn,
            isActive = true,
            isRegisteredInSubjectMgmt = false
        )
    }
    return ResolvedSubjectDisplay(
        id = subjectId,
        title = subjectId,
        areaLabel = "",
        isActive = false,
        isRegisteredInSubjectMgmt = false
    )
}

internal data class ResolvedSubjectDisplay(
    val id: String,
    val title: String,
    val areaLabel: String,
    val isActive: Boolean,
    val isRegisteredInSubjectMgmt: Boolean
)

/**
 * 단원 ID에 대한 최신 표시명 조회 (삭제된 단원은 missing 플래그로 표시)
 */
internal fun resolveChapterDisplayInfo(
    subjectId: String,
    chapterId: String,
    chaptersById: Map<String, SubjectChapterEntity>,
    isKo: Boolean
): Pair<String, Boolean> {
    val userCh = chaptersById[chapterId]
    if (userCh != null) {
        return userCh.name to !userCh.isActive
    }
    val std = CurriculumCatalog.findChapter(subjectId, chapterId)
    if (std != null) {
        return (if (isKo) std.titleKo else std.titleEn) to false
    }
    val ext = ExtendedCurriculumCatalog.findSubject(subjectId)?.chapters?.firstOrNull { it.id == chapterId }
    if (ext != null) {
        return (if (isKo) ext.nameKo else ext.nameEn) to false
    }
    return (if (isKo) "연결 오류 (삭제된 단원)" else "Missing chapter") to true
}

/**
 * 진도 관리 자료 등록 / 수정 화면에서 사용하는 과목 · 계층형 단원 연결 선택기.
 * - 과목 관리에 등록된 활성 과목과 대·중·소단원 계층을 실시간 연동
 * - 상위 단원 선택 시 하위 단원 함께 선택 지원
 * - 과목 관리에 과목이 없어도 표준 교육과정에서 선택하거나 과목 연결 없이 저장 가능
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressSubjectScopeSelector(
    idPrefix: String,
    userSubjects: List<UserSubjectEntity>,
    allChapters: List<SubjectChapterEntity>,
    selectedAreas: Set<ExamAreaId>,
    selectedSubjectIds: Set<String>,
    selectedChaptersBySubject: Map<String, List<String>>,
    onSelectionChange: (
        areas: Set<ExamAreaId>,
        subjectIds: Set<String>,
        chaptersBySubject: Map<String, List<String>>
    ) -> Unit,
    onOpenSubjectManagement: (() -> Unit)? = null,
    isKo: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val activeUserSubjects = remember(userSubjects) { userSubjects.filter { it.isActive } }
    val userSubjectsById = remember(userSubjects) { userSubjects.associateBy { it.id } }
    val chaptersBySubjectId = remember(allChapters) { allChapters.groupBy { it.subjectId } }

    // 0 = 과목 관리의 내 과목 우선, 1 = 표준 교육과정 카탈로그
    var sourceTab by remember(activeUserSubjects.isNotEmpty()) {
        mutableIntStateOf(if (activeUserSubjects.isNotEmpty()) 0 else 1)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("과목 및 학습 범위", "Subjects & Scope"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colorScheme.onSurface
            )
            if (onOpenSubjectManagement != null) {
                TextButton(
                    onClick = onOpenSubjectManagement,
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${idPrefix}_open_subject_mgmt_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("과목 관리", "Subjects"))
                }
            }
        }

        if (activeUserSubjects.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClothPillChip(
                    id = "${idPrefix}_scope_src_mine",
                    text = tr("내 과목 (${activeUserSubjects.size})", "My Subjects (${activeUserSubjects.size})"),
                    selected = sourceTab == 0,
                    showCheckIcon = false,
                    onClick = { sourceTab = 0 },
                    modifier = Modifier.testTag("${idPrefix}_scope_src_mine")
                )
                ClothPillChip(
                    id = "${idPrefix}_scope_src_catalog",
                    text = tr("교육과정 카탈로그", "Catalog"),
                    selected = sourceTab == 1,
                    showCheckIcon = false,
                    onClick = { sourceTab = 1 },
                    modifier = Modifier.testTag("${idPrefix}_scope_src_catalog")
                )
            }
        } else if (onOpenSubjectManagement != null) {
            SettingsClothSubTile(
                id = "${idPrefix}_empty_subjects_banner",
                onClick = onOpenSubjectManagement,
                shape = RoundedCornerShape(20.dp),
                clothShape = ClothLiftShape.RoundedRect(20.dp),
                lift = 0.48f,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tr(
                            "과목 관리에 과목을 등록하면 내 과목·단원 구조가 자동 연동됩니다.",
                            "Register subjects in Subject Management to sync chapters automatically."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 기존에 연결된 비활성 과목이 있으면 안내 배지와 함께 연결 유지/해제 가능하도록 표시
        val linkedInactiveSubjects = remember(selectedSubjectIds, userSubjectsById) {
            selectedSubjectIds.mapNotNull { id -> userSubjectsById[id]?.takeIf { !it.isActive } }
        }
        if (linkedInactiveSubjects.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                linkedInactiveSubjects.forEach { inactiveSubj ->
                    ClothPillChip(
                        id = "${idPrefix}_inactive_subj_${inactiveSubj.id}",
                        text = "${inactiveSubj.effectiveName} (${tr("비활성", "Inactive")})",
                        selected = true,
                        onClick = {
                            val nextSubjs = selectedSubjectIds - inactiveSubj.id
                            val nextChapters = selectedChaptersBySubject - inactiveSubj.id
                            onSelectionChange(selectedAreas, nextSubjs, nextChapters)
                        }
                    )
                }
            }
        }

        if (sourceTab == 0 && activeUserSubjects.isNotEmpty()) {
            // 과목 관리에 등록된 내 과목 영역별 계층 선택
            val groupedByArea = remember(activeUserSubjects) {
                activeUserSubjects.groupBy { it.examArea }
            }
            groupedByArea.forEach { (area, subjectsInArea) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = area?.let { if (isKo) it.titleKo else it.titleEn } ?: tr("기타", "Other"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.primary
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        subjectsInArea.forEach { subj ->
                            val isSelected = subj.id in selectedSubjectIds
                            ClothPillChip(
                                id = "${idPrefix}_user_subj_${subj.id}",
                                text = subj.effectiveName,
                                selected = isSelected,
                                onClick = {
                                    val nextSubjs = if (isSelected) selectedSubjectIds - subj.id else selectedSubjectIds + subj.id
                                    val nextAreas = buildSet {
                                        addAll(selectedAreas)
                                        if (!isSelected) subj.examArea?.let(::add)
                                    }
                                    val nextChapters = selectedChaptersBySubject.filterKeys { it in nextSubjs }
                                    onSelectionChange(nextAreas, nextSubjs, nextChapters)
                                },
                                modifier = Modifier.testTag("${idPrefix}_user_subject_chip_${subj.id}")
                            )
                        }
                    }
                }
            }
        } else {
            // 표준 교육과정 영역 -> 과목 선택
            Text(
                text = tr("영역", "Areas"),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExamAreaId.entries.forEach { area ->
                    val selected = area in selectedAreas
                    ClothPillChip(
                        id = "${idPrefix}_area_pill_${area.name}",
                        text = if (isKo) area.titleKo else area.titleEn,
                        selected = selected,
                        onClick = {
                            val nextAreas = if (selected) selectedAreas - area else selectedAreas + area
                            val allowedCatalogIds = CurriculumCatalog.subjectsForAreas(nextAreas).map { it.id }.toSet()
                            val nextSubjs = selectedSubjectIds.filterTo(linkedSetOf()) { id ->
                                id in allowedCatalogIds || userSubjectsById[id]?.examArea in nextAreas
                            }
                            val nextChapters = selectedChaptersBySubject.filterKeys { it in nextSubjs }
                            onSelectionChange(nextAreas, nextSubjs, nextChapters)
                        },
                        modifier = Modifier.testTag("${idPrefix}_area_chip_${area.name.lowercase()}")
                    )
                }
            }

            AnimatedVisibility(
                visible = selectedAreas.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Text(
                        text = tr("과목", "Subjects"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurfaceVariant
                    )
                    ExamAreaId.entries
                        .filter { it in selectedAreas }
                        .forEach { area ->
                            val areaSubjects = CurriculumCatalog.subjectsForAreas(setOf(area))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (isKo) area.titleKo else area.titleEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colorScheme.primary
                                )
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    areaSubjects.forEach { subject ->
                                        val isSubjSelected = subject.id in selectedSubjectIds
                                        val liveTitle = userSubjectsById[subject.id]?.effectiveName
                                            ?: if (isKo) subject.titleKo else subject.titleEn
                                        ClothPillChip(
                                            id = "${idPrefix}_subj_pill_${subject.id}",
                                            text = liveTitle,
                                            selected = isSubjSelected,
                                            onClick = {
                                                val nextSubjs = if (isSubjSelected) {
                                                    selectedSubjectIds - subject.id
                                                } else {
                                                    selectedSubjectIds + subject.id
                                                }
                                                val nextChapters = selectedChaptersBySubject.filterKeys { it in nextSubjs }
                                                onSelectionChange(selectedAreas, nextSubjs, nextChapters)
                                            },
                                            modifier = Modifier.testTag("${idPrefix}_subject_chip_${subject.id}")
                                        )
                                    }
                                }
                            }
                        }
                }
            }
        }

        // 선택된 과목별 계층형 단원 선택 영역
        AnimatedVisibility(
            visible = selectedSubjectIds.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                Text(
                    text = tr("단원 연결", "Chapters"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurfaceVariant
                )

                selectedSubjectIds.forEach { subjectId ->
                    val display = resolveSubjectDisplayInfo(subjectId, userSubjectsById, isKo)
                    val userChapters = chaptersBySubjectId[subjectId].orEmpty().filter { it.isActive }
                    val chosenIds = selectedChaptersBySubject[subjectId].orEmpty()

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colorScheme.surface.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val totalCount = if (userChapters.isNotEmpty()) {
                                userChapters.size
                            } else {
                                CurriculumCatalog.findSubject(subjectId)?.chapters?.size ?: 0
                            }
                            val allSelected = totalCount > 0 && chosenIds.size >= totalCount

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = display.title,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (chosenIds.isEmpty()) {
                                            tr("과목 전체 연결", "Whole subject")
                                        } else {
                                            tr("${chosenIds.size}개 단원 선택", "${chosenIds.size} chapters selected")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (chosenIds.isEmpty()) colorScheme.primary else colorScheme.onSurfaceVariant
                                    )
                                }
                                if (totalCount > 0) {
                                    TextButton(
                                        onClick = {
                                            val nextMap = selectedChaptersBySubject.toMutableMap()
                                            if (allSelected) {
                                                nextMap.remove(subjectId)
                                            } else {
                                                val allIds = if (userChapters.isNotEmpty()) {
                                                    userChapters.map { it.id }
                                                } else {
                                                    CurriculumCatalog.findSubject(subjectId)?.chapters?.map { it.id }.orEmpty()
                                                }
                                                nextMap[subjectId] = allIds
                                            }
                                            onSelectionChange(selectedAreas, selectedSubjectIds, nextMap)
                                        },
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            if (allSelected) tr("전체 해제", "Clear") else tr("전체 선택", "Select All")
                                        )
                                    }
                                }
                            }

                            if (userChapters.isNotEmpty()) {
                                val treeNodes = remember(userChapters) {
                                    buildChapterTree(
                                        chapters = userChapters,
                                        progressByChapterId = emptyMap(),
                                        materialCountByChapterId = emptyMap(),
                                        includeInactive = false
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    treeNodes.forEach { rootNode ->
                                        ChapterSelectionTreeItem(
                                            idPrefix = idPrefix,
                                            node = rootNode,
                                            depth = 0,
                                            chosenIds = chosenIds,
                                            allSubjectChapters = userChapters,
                                            onToggleChapter = { chapterId, descendants ->
                                                val currentSet = chosenIds.toMutableSet()
                                                val isCurrentlySelected = chapterId in currentSet
                                                if (isCurrentlySelected) {
                                                    currentSet.remove(chapterId)
                                                    currentSet.removeAll(descendants)
                                                } else {
                                                    currentSet.add(chapterId)
                                                    currentSet.addAll(descendants)
                                                }
                                                val nextMap = selectedChaptersBySubject.toMutableMap()
                                                if (currentSet.isEmpty()) {
                                                    nextMap.remove(subjectId)
                                                } else {
                                                    nextMap[subjectId] = currentSet.toList()
                                                }
                                                onSelectionChange(selectedAreas, selectedSubjectIds, nextMap)
                                            }
                                        )
                                    }
                                }
                            } else {
                                val stdChapters = CurriculumCatalog.findSubject(subjectId)?.chapters.orEmpty()
                                if (stdChapters.isEmpty()) {
                                    Text(
                                        text = tr("등록된 단원이 없습니다. 과목 전체로 연결됩니다.", "No chapters yet; linked to whole subject."),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        stdChapters.forEach { chapter ->
                                            val chSelected = chapter.id in chosenIds
                                            ClothPillChip(
                                                id = "${idPrefix}_ch_pill_${chapter.id}",
                                                text = if (isKo) chapter.titleKo else chapter.titleEn,
                                                selected = chSelected,
                                                onClick = {
                                                    val cur = selectedChaptersBySubject[subjectId].orEmpty()
                                                    val next = if (chSelected) cur - chapter.id else cur + chapter.id
                                                    val nextMap = selectedChaptersBySubject.toMutableMap()
                                                    if (next.isEmpty()) nextMap.remove(subjectId) else nextMap[subjectId] = next
                                                    onSelectionChange(selectedAreas, selectedSubjectIds, nextMap)
                                                }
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

@Composable
private fun ChapterSelectionTreeItem(
    idPrefix: String,
    node: SubjectChapterTreeNode,
    depth: Int,
    chosenIds: List<String>,
    allSubjectChapters: List<SubjectChapterEntity>,
    onToggleChapter: (chapterId: String, descendants: Set<String>) -> Unit
) {
    val ch = node.chapter
    val isSelected = ch.id in chosenIds
    val descendants = remember(ch.id, allSubjectChapters) {
        collectDescendantChapterIds(ch.id, allSubjectChapters)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 14).dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ClothPillChip(
            id = "${idPrefix}_tree_ch_${ch.id}",
            text = ch.name,
            selected = isSelected,
            onClick = { onToggleChapter(ch.id, descendants) },
            modifier = Modifier.testTag("${idPrefix}_chapter_chip_${ch.id}")
        )
        node.children.forEach { child ->
            ChapterSelectionTreeItem(
                idPrefix = idPrefix,
                node = child,
                depth = depth + 1,
                chosenIds = chosenIds,
                allSubjectChapters = allSubjectChapters,
                onToggleChapter = onToggleChapter
            )
        }
    }
}
