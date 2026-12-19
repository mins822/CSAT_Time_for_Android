package com.example.ui.screens

import com.example.data.model.planner.DayTaskEntry
import com.example.data.model.progress.MaterialType

internal data class DayPlannerSubjectOption(
    val id: String,
    val name: String
)

internal data class DayPlannerSeasonOption(
    val id: String,
    val name: String,
    val totalUnits: Int = 1
)

internal data class DayPlannerMaterialOption(
    val id: String,
    val title: String,
    val materialType: MaterialType,
    val institution: String,
    val instructor: String,
    val subjectIds: Set<String>,
    val linkedMaterialIds: List<String> = emptyList(),
    val titleLinkedSourceId: String? = null,
    val seasons: List<DayPlannerSeasonOption> = emptyList()
)

/**
 * 일일 플랜 전용 데이터 레벨 분리 단위.
 *
 * 진도 관리의 시리즈/시즌 묶음 구조는 변경하지 않고,
 * 일일 플랜 추천·저장 차원에서만 각 시즌과 연계 강좌·교재를 개별 단위로 분리해 표현합니다.
 */
internal data class DayPlannerMaterialUnit(
    val unitId: String,
    val primaryMaterialId: String,
    val linkedMaterialId: String? = null,
    val allMaterialIds: Set<String>,
    val isCombinedCourseBook: Boolean,
    val baseTitle: String,
    val seasonId: String? = null,
    val seasonName: String = "",
    val seasonOrder: Int = 0,
    val displayValue: String,
    val chipLabel: String,
    val badge: String? = null,
    val seasonBadge: String? = null,
    val searchTerms: List<String>,
    val institution: String,
    val instructor: String,
    val subjectIds: Set<String>,
    val entry: DayTaskEntry
)

internal data class DayPlannerSuggestion(
    val id: String,
    val value: String,
    val displayLabel: String = value,
    val badge: String? = null,
    val seasonBadge: String? = null,
    val entry: DayTaskEntry? = null
)

internal data class CommaFieldParts(
    val completedTokens: List<String>,
    val activeToken: String,
    val hasComma: Boolean
)

internal data class TaskCellUpdate(
    val text: String,
    val entries: List<DayTaskEntry>
)

private val CHOSEONG = charArrayOf(
    'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ',
    'ㅅ', 'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
)

internal fun splitCommaInput(raw: String): CommaFieldParts {
    val lastCommaIdx = raw.lastIndexOf(',')
    if (lastCommaIdx < 0) {
        return CommaFieldParts(
            completedTokens = emptyList(),
            activeToken = raw.trim(),
            hasComma = false
        )
    }
    val prefix = raw.substring(0, lastCommaIdx)
    val completed = prefix
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val active = raw.substring(lastCommaIdx + 1).trim()
    return CommaFieldParts(
        completedTokens = completed,
        activeToken = active,
        hasComma = true
    )
}

internal fun splitCommaTokens(raw: String): List<String> =
    raw.split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

internal fun normalizeSearchText(raw: String): String =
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
    candidate: String,
    allowExactMatch: Boolean = false
): Int? {
    val trimmedCandidate = candidate.trim()
    if (trimmedCandidate.isEmpty()) return null
    if (!allowExactMatch && trimmedCandidate.equals(rawQuery, ignoreCase = true)) return null

    val normCandidate = normalizeSearchText(trimmedCandidate)
    if (normCandidate.isEmpty()) return null

    return when {
        trimmedCandidate.equals(rawQuery, ignoreCase = true) -> 5 + trimmedCandidate.length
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

internal fun areLinkedMaterials(a: DayPlannerMaterialOption, b: DayPlannerMaterialOption): Boolean =
    a.id != b.id && (
        b.id in a.linkedMaterialIds ||
            a.id in b.linkedMaterialIds ||
            a.titleLinkedSourceId == b.id ||
            b.titleLinkedSourceId == a.id
        )

internal fun formatMaterialTitleWithSeason(baseTitle: String, seasonName: String): String {
    val cleanTitle = baseTitle.trim()
    val cleanSeason = seasonName.trim()
    if (cleanSeason.isEmpty()) return cleanTitle
    if (cleanTitle.contains(cleanSeason, ignoreCase = true)) return cleanTitle
    return "$cleanTitle $cleanSeason"
}

private fun resolveSeasonLabel(season: DayPlannerSeasonOption, index: Int, isKo: Boolean): String =
    season.name.trim().ifBlank { if (isKo) "시즌 ${index + 1}" else "Season ${index + 1}" }

private data class MergedLinkedSeason(
    val primarySeasonId: String,
    val linkedSeasonId: String?,
    val label: String
)

private fun mergeSeasonsForLinkedPair(
    courseSeasons: List<DayPlannerSeasonOption>,
    bookSeasons: List<DayPlannerSeasonOption>,
    isKo: Boolean
): List<MergedLinkedSeason> {
    val bookByKey = LinkedHashMap<String, Pair<DayPlannerSeasonOption, String>>()
    bookSeasons.forEachIndexed { index, season ->
        val label = resolveSeasonLabel(season, index, isKo)
        val key = normalizeSearchText(label).ifEmpty { season.id }
        bookByKey.putIfAbsent(key, season to label)
    }

    val merged = mutableListOf<MergedLinkedSeason>()
    val seenKeys = hashSetOf<String>()

    courseSeasons.forEachIndexed { index, season ->
        val label = resolveSeasonLabel(season, index, isKo)
        val key = normalizeSearchText(label).ifEmpty { season.id }
        if (seenKeys.add(key)) {
            val matchingBookSeason = bookByKey[key]?.first
            merged.add(
                MergedLinkedSeason(
                    primarySeasonId = season.id,
                    linkedSeasonId = matchingBookSeason?.id,
                    label = label
                )
            )
        }
    }
    bookSeasons.forEachIndexed { index, season ->
        val label = resolveSeasonLabel(season, index, isKo)
        val key = normalizeSearchText(label).ifEmpty { season.id }
        if (seenKeys.add(key)) {
            merged.add(
                MergedLinkedSeason(
                    primarySeasonId = season.id,
                    linkedSeasonId = season.id,
                    label = label
                )
            )
        }
    }
    return merged
}

private fun disambiguateCollidingUnits(
    units: List<DayPlannerMaterialUnit>,
    combinedSuffix: String
): List<DayPlannerMaterialUnit> {
    val countsByDisplay = units.groupingBy { it.displayValue.trim().lowercase() }.eachCount()
    if (countsByDisplay.values.all { it <= 1 }) return units

    return units.map { unit ->
        val key = unit.displayValue.trim().lowercase()
        if ((countsByDisplay[key] ?: 0) <= 1) return@map unit
        val qualifier = unit.instructor.trim().ifBlank { unit.institution.trim() }
        if (qualifier.isEmpty()) return@map unit

        val qualifiedBase = "${unit.baseTitle} ($qualifier)"
        val qualifiedWithSeason = formatMaterialTitleWithSeason(qualifiedBase, unit.seasonName)
        val newDisplayValue = if (unit.isCombinedCourseBook) {
            "$qualifiedWithSeason·$combinedSuffix"
        } else {
            qualifiedWithSeason
        }
        val newChipLabel = if (unit.isCombinedCourseBook) {
            "$qualifiedBase·$combinedSuffix"
        } else {
            qualifiedBase
        }
        unit.copy(
            displayValue = newDisplayValue,
            chipLabel = newChipLabel,
            searchTerms = (listOf(newDisplayValue, qualifiedBase) + unit.searchTerms).distinct(),
            entry = unit.entry.copy(displayTitle = newDisplayValue)
        )
    }
}

/**
 * 진도 관리 자료 목록을 일일 플랜 전용 데이터 단위([DayPlannerMaterialUnit])로 전개합니다.
 * - 강좌와 교재가 연계된 경우 따로 노출하지 않고 `{강의명}·강좌·교재` 형태로 묶습니다.
 * - 시즌이 설정된 자료는 각 시즌을 개별 단위(`seasonId`, `seasonName`)로 분리합니다.
 */
internal fun buildDayPlannerMaterialUnits(
    materials: List<DayPlannerMaterialOption>,
    lectureLabel: String,
    bookLabel: String,
    selfStudyLabel: String,
    isKo: Boolean = true
): List<DayPlannerMaterialUnit> {
    if (materials.isEmpty()) return emptyList()

    val courses = materials.filter { it.materialType == MaterialType.COURSE }
    val books = materials.filter { it.materialType == MaterialType.BOOK }
    val consumedBookIds = hashSetOf<String>()
    val units = mutableListOf<DayPlannerMaterialUnit>()
    val combinedSuffix = "$lectureLabel·$bookLabel"

    // 1) 연계된 강좌+교재 그룹 먼저 묶어서 생성 (강좌 제목 기준 "{강의명}·강좌·교재")
    courses.forEach { course ->
        val courseTitle = course.title.trim()
        if (courseTitle.isEmpty()) return@forEach

        val linkedBooks = books.filter { book -> areLinkedMaterials(course, book) }
        if (linkedBooks.isNotEmpty()) {
            linkedBooks.forEach { consumedBookIds.add(it.id) }
            val primaryBook = linkedBooks.first()
            val linkedBookIds = linkedBooks.map { it.id }
            val allIds = buildSet {
                add(course.id)
                linkedBooks.forEach { add(it.id) }
            }
            val mergedSubjectIds = buildSet {
                addAll(course.subjectIds)
                linkedBooks.forEach { addAll(it.subjectIds) }
            }
            val institution = course.institution.ifBlank { linkedBooks.firstNotNullOfOrNull { it.institution.takeIf(String::isNotBlank) }.orEmpty() }
            val instructor = course.instructor.ifBlank { linkedBooks.firstNotNullOfOrNull { it.instructor.takeIf(String::isNotBlank) }.orEmpty() }
            val bookSeasons = linkedBooks.flatMap { it.seasons }
            val mergedSeasons = mergeSeasonsForLinkedPair(course.seasons, bookSeasons, isKo)

            if (mergedSeasons.isNotEmpty()) {
                mergedSeasons.forEachIndexed { idx, mergedSeason ->
                    val seasonLabel = mergedSeason.label
                    val titleWithSeason = formatMaterialTitleWithSeason(courseTitle, seasonLabel)
                    val displayValue = "$titleWithSeason·$combinedSuffix"
                    val chipLabel = "$courseTitle·$combinedSuffix"
                    val searchTerms = buildList {
                        add(displayValue)
                        add(titleWithSeason)
                        add(courseTitle)
                        add(chipLabel)
                        linkedBooks.forEach { b ->
                            val bt = b.title.trim()
                            if (bt.isNotEmpty()) {
                                add(bt)
                                add(formatMaterialTitleWithSeason(bt, seasonLabel))
                            }
                        }
                    }.distinct()
                    units.add(
                        DayPlannerMaterialUnit(
                            unitId = "pair_${course.id}_${primaryBook.id}_s_${mergedSeason.primarySeasonId}",
                            primaryMaterialId = course.id,
                            linkedMaterialId = primaryBook.id,
                            allMaterialIds = allIds,
                            isCombinedCourseBook = true,
                            baseTitle = courseTitle,
                            seasonId = mergedSeason.primarySeasonId,
                            seasonName = seasonLabel,
                            seasonOrder = idx,
                            displayValue = displayValue,
                            chipLabel = chipLabel,
                            badge = null,
                            seasonBadge = seasonLabel,
                            searchTerms = searchTerms,
                            institution = institution,
                            instructor = instructor,
                            subjectIds = mergedSubjectIds,
                            entry = DayTaskEntry(
                                materialId = course.id,
                                linkedMaterialId = primaryBook.id,
                                linkedMaterialIds = linkedBookIds,
                                seasonId = mergedSeason.primarySeasonId,
                                linkedSeasonId = mergedSeason.linkedSeasonId,
                                seasonName = seasonLabel,
                                displayTitle = displayValue,
                                materialType = "COURSE_BOOK",
                                isCombinedCourseBook = true
                            )
                        )
                    )
                }
            } else {
                val displayValue = "$courseTitle·$combinedSuffix"
                val searchTerms = buildList {
                    add(displayValue)
                    add(courseTitle)
                    linkedBooks.forEach { b ->
                        val bt = b.title.trim()
                        if (bt.isNotEmpty()) add(bt)
                    }
                }.distinct()
                units.add(
                    DayPlannerMaterialUnit(
                        unitId = "pair_${course.id}_${primaryBook.id}",
                        primaryMaterialId = course.id,
                        linkedMaterialId = primaryBook.id,
                        allMaterialIds = allIds,
                        isCombinedCourseBook = true,
                        baseTitle = courseTitle,
                        seasonId = null,
                        seasonName = "",
                        seasonOrder = 0,
                        displayValue = displayValue,
                        chipLabel = displayValue,
                        badge = null,
                        seasonBadge = null,
                        searchTerms = searchTerms,
                        institution = institution,
                        instructor = instructor,
                        subjectIds = mergedSubjectIds,
                        entry = DayTaskEntry(
                            materialId = course.id,
                            linkedMaterialId = primaryBook.id,
                            linkedMaterialIds = linkedBookIds,
                            seasonId = null,
                            linkedSeasonId = null,
                            seasonName = "",
                            displayTitle = displayValue,
                            materialType = "COURSE_BOOK",
                            isCombinedCourseBook = true
                        )
                    )
                )
            }
        }
    }

    // 2) 연계되지 않은 단독 자료(강좌 / 교재 / 자율 학습) 전개
    materials.forEach { material ->
        val title = material.title.trim()
        if (title.isEmpty()) return@forEach
        if (material.materialType == MaterialType.BOOK && material.id in consumedBookIds) return@forEach
        if (material.materialType == MaterialType.COURSE && books.any { areLinkedMaterials(material, it) }) return@forEach

        val typeBadge = when (material.materialType) {
            MaterialType.COURSE -> lectureLabel
            MaterialType.BOOK -> bookLabel
            MaterialType.SELF_STUDY -> selfStudyLabel
        }

        if (material.seasons.isNotEmpty()) {
            material.seasons.forEachIndexed { idx, season ->
                val seasonLabel = resolveSeasonLabel(season, idx, isKo)
                val displayValue = formatMaterialTitleWithSeason(title, seasonLabel)
                val searchTerms = listOf(displayValue, title, "$title $seasonLabel").distinct()
                units.add(
                    DayPlannerMaterialUnit(
                        unitId = "mat_${material.id}_s_${season.id}",
                        primaryMaterialId = material.id,
                        linkedMaterialId = null,
                        allMaterialIds = setOf(material.id),
                        isCombinedCourseBook = false,
                        baseTitle = title,
                        seasonId = season.id,
                        seasonName = seasonLabel,
                        seasonOrder = idx,
                        displayValue = displayValue,
                        chipLabel = title,
                        badge = typeBadge,
                        seasonBadge = seasonLabel,
                        searchTerms = searchTerms,
                        institution = material.institution,
                        instructor = material.instructor,
                        subjectIds = material.subjectIds,
                        entry = DayTaskEntry(
                            materialId = material.id,
                            linkedMaterialId = null,
                            seasonId = season.id,
                            seasonName = seasonLabel,
                            displayTitle = displayValue,
                            materialType = material.materialType.name,
                            isCombinedCourseBook = false
                        )
                    )
                )
            }
        } else {
            units.add(
                DayPlannerMaterialUnit(
                    unitId = "mat_${material.id}",
                    primaryMaterialId = material.id,
                    linkedMaterialId = null,
                    allMaterialIds = setOf(material.id),
                    isCombinedCourseBook = false,
                    baseTitle = title,
                    seasonId = null,
                    seasonName = "",
                    seasonOrder = 0,
                    displayValue = title,
                    chipLabel = title,
                    badge = typeBadge,
                    seasonBadge = null,
                    searchTerms = listOf(title),
                    institution = material.institution,
                    instructor = material.instructor,
                    subjectIds = material.subjectIds,
                    entry = DayTaskEntry(
                        materialId = material.id,
                        linkedMaterialId = null,
                        seasonId = null,
                        seasonName = "",
                        displayTitle = title,
                        materialType = material.materialType.name,
                        isCombinedCourseBook = false
                    )
                )
            )
        }
    }

    return disambiguateCollidingUnits(units, combinedSuffix)
}

internal fun filterSubjectSuggestions(
    query: String,
    subjects: List<DayPlannerSubjectOption>,
    maxCount: Int = 6
): List<DayPlannerSuggestion> {
    val parts = splitCommaInput(query)
    val rawQuery = parts.activeToken
    if (rawQuery.isEmpty() || subjects.isEmpty()) return emptyList()

    val normQuery = normalizeSearchText(rawQuery)
    if (normQuery.isEmpty()) return emptyList()
    val choseongQuery = if (containsHangulJamo(rawQuery)) extractChoseong(rawQuery) else null
    val alreadySelected = parts.completedTokens.mapTo(hashSetOf()) { normalizeSearchText(it) }

    val seenNames = HashSet<String>()
    return subjects
        .asSequence()
        .filter { normalizeSearchText(it.name) !in alreadySelected }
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
    selfStudyLabel: String = "자율 학습",
    isKo: Boolean = true,
    maxCount: Int = 10
): List<DayPlannerSuggestion> {
    val parts = splitCommaInput(query)
    val rawQuery = parts.activeToken
    if (rawQuery.isEmpty() || materials.isEmpty()) return emptyList()

    val normQuery = normalizeSearchText(rawQuery)
    if (normQuery.isEmpty()) return emptyList()
    val choseongQuery = if (containsHangulJamo(rawQuery)) extractChoseong(rawQuery) else null

    val categoryNorms = splitCommaTokens(categoryText)
        .map { normalizeSearchText(it) }
        .filter { it.isNotEmpty() }
        .toSet()
    val matchingSubjectIds = if (categoryNorms.isNotEmpty()) {
        subjects
            .filter { normalizeSearchText(it.name) in categoryNorms }
            .map { it.id }
            .toSet()
    } else {
        emptySet()
    }

    val units = buildDayPlannerMaterialUnits(
        materials = materials,
        lectureLabel = lectureLabel,
        bookLabel = bookLabel,
        selfStudyLabel = selfStudyLabel,
        isKo = isKo
    )

    val alreadyCompletedNorms = parts.completedTokens.mapTo(hashSetOf()) { normalizeSearchText(it) }
    val seenUnitIds = HashSet<String>()
    return units
        .asSequence()
        .mapNotNull { unit ->
            if (unit.displayValue.equals(rawQuery, ignoreCase = true)) return@mapNotNull null

            val termScore = unit.searchTerms.mapNotNull { term ->
                computeSimilarityScore(
                    rawQuery = rawQuery,
                    normalizedQuery = normQuery,
                    choseongQuery = choseongQuery,
                    candidate = term,
                    allowExactMatch = !unit.displayValue.equals(rawQuery, ignoreCase = true)
                )
            }.minOrNull()

            val metaScore = if (termScore == null) {
                val instScore = computeSimilarityScore(rawQuery, normQuery, choseongQuery, unit.institution, allowExactMatch = true)
                val teacherScore = computeSimilarityScore(rawQuery, normQuery, choseongQuery, unit.instructor, allowExactMatch = true)
                listOfNotNull(instScore, teacherScore).minOrNull()?.plus(60)
            } else {
                null
            }

            val baseScore = termScore ?: metaScore ?: return@mapNotNull null
            val subjectBoost = if (matchingSubjectIds.isNotEmpty() && unit.subjectIds.any { it in matchingSubjectIds }) {
                -35
            } else {
                0
            }
            // 이미 같은 칸에 들어있는 항목도 재선택 가능하게 유지하되, 아직 넣지 않은 시즌/항목을 먼저 노출
            val alreadyEnteredPenalty = if (normalizeSearchText(unit.displayValue) in alreadyCompletedNorms) 15 else 0
            Pair(baseScore + subjectBoost + alreadyEnteredPenalty, unit)
        }
        .sortedWith(
            compareBy<Pair<Int, DayPlannerMaterialUnit>> { it.first }
                .thenBy { it.second.baseTitle }
                .thenBy { it.second.seasonOrder }
                .thenBy { it.second.displayValue.length }
        )
        .filter { seenUnitIds.add(it.second.unitId) }
        .take(maxCount)
        .map { (_, unit) ->
            DayPlannerSuggestion(
                id = unit.unitId,
                value = unit.displayValue,
                displayLabel = unit.chipLabel,
                badge = unit.badge,
                seasonBadge = unit.seasonBadge,
                entry = unit.entry
            )
        }
        .toList()
}

internal fun applyCategorySuggestion(currentText: String, suggestion: DayPlannerSuggestion): String {
    val parts = splitCommaInput(currentText)
    return (parts.completedTokens + suggestion.value).joinToString(", ")
}

internal fun syncTaskEntriesWithText(
    newText: String,
    previousEntries: List<DayTaskEntry>
): List<DayTaskEntry> {
    val tokens = splitCommaTokens(newText)
    if (tokens.isEmpty() || previousEntries.isEmpty()) return emptyList()
    val remaining = previousEntries.toMutableList()
    val kept = mutableListOf<DayTaskEntry>()
    tokens.forEach { token ->
        val norm = normalizeSearchText(token)
        val idx = remaining.indexOfFirst {
            it.displayTitle.equals(token, ignoreCase = true) ||
                normalizeSearchText(it.displayTitle) == norm
        }
        if (idx >= 0) {
            kept.add(remaining.removeAt(idx))
        }
    }
    return kept
}

private data class ResolvedTokenItem(
    val token: String,
    val entry: DayTaskEntry?,
    val matchedSingleMaterial: DayPlannerMaterialOption?,
    val matchedSeasonId: String?,
    val matchedSeasonName: String
)

private fun resolveTokenAgainstMaterials(
    token: String,
    existingEntry: DayTaskEntry?,
    materials: List<DayPlannerMaterialOption>,
    units: List<DayPlannerMaterialUnit>,
    lectureLabel: String,
    bookLabel: String,
    isKo: Boolean
): ResolvedTokenItem {
    val trimmed = token.trim()
    val normToken = normalizeSearchText(trimmed)

    // 이미 구조화된 엔트리가 있으면 그대로 우선 활용
    if (existingEntry != null) {
        val mat = if (!existingEntry.isCombinedCourseBook) {
            materials.firstOrNull { it.id == existingEntry.materialId }
        } else {
            null
        }
        return ResolvedTokenItem(
            token = trimmed,
            entry = existingEntry,
            matchedSingleMaterial = mat,
            matchedSeasonId = existingEntry.seasonId,
            matchedSeasonName = existingEntry.seasonName
        )
    }

    // 1) 이미 전개된 단위(예: "드릴·강좌·교재", "드릴 시즌 1·강좌·교재", "수분감 시즌 1")와 정확히 일치하는지 확인
    val exactUnit = units.firstOrNull {
        it.displayValue.equals(trimmed, ignoreCase = true) ||
            normalizeSearchText(it.displayValue) == normToken
    }
    if (exactUnit != null) {
        val singleMat = if (!exactUnit.isCombinedCourseBook) {
            materials.firstOrNull { it.id == exactUnit.primaryMaterialId }
        } else {
            null
        }
        return ResolvedTokenItem(
            token = exactUnit.displayValue,
            entry = exactUnit.entry,
            matchedSingleMaterial = singleMat,
            matchedSeasonId = exactUnit.seasonId,
            matchedSeasonName = exactUnit.seasonName
        )
    }

    // 2) 수동 입력된 단독 자료 매칭: 제목 자체에 '강의/교재'가 포함된 자료(예: '강의노트')를 오분류하지 않도록
    //    먼저 원본 텍스트 그대로 전체 자료와 정확히 비교한 뒤, 끝 꼬리표(·교재/·강좌 등)를 해석합니다.
    fun matchDirectMaterial(
        normTarget: String,
        candidates: List<DayPlannerMaterialOption>
    ): ResolvedTokenItem? {
        for (mat in candidates) {
            val matTitle = mat.title.trim()
            mat.seasons.forEachIndexed { idx, season ->
                val seasonLabel = resolveSeasonLabel(season, idx, isKo)
                val withSeason = formatMaterialTitleWithSeason(matTitle, seasonLabel)
                if (normalizeSearchText(withSeason) == normTarget) {
                    return ResolvedTokenItem(
                        token = trimmed,
                        entry = DayTaskEntry(
                            materialId = mat.id,
                            linkedMaterialId = null,
                            seasonId = season.id,
                            seasonName = seasonLabel,
                            displayTitle = trimmed,
                            materialType = mat.materialType.name,
                            isCombinedCourseBook = false
                        ),
                        matchedSingleMaterial = mat,
                        matchedSeasonId = season.id,
                        matchedSeasonName = seasonLabel
                    )
                }
            }
        }
        val directMatch = candidates.firstOrNull { normalizeSearchText(it.title) == normTarget }
        if (directMatch != null) {
            return ResolvedTokenItem(
                token = trimmed,
                entry = DayTaskEntry(
                    materialId = directMatch.id,
                    linkedMaterialId = null,
                    seasonId = null,
                    seasonName = "",
                    displayTitle = trimmed,
                    materialType = directMatch.materialType.name,
                    isCombinedCourseBook = false
                ),
                matchedSingleMaterial = directMatch,
                matchedSeasonId = null,
                matchedSeasonName = ""
            )
        }
        return null
    }

    val courseFirstAll = materials.sortedBy { if (it.materialType == MaterialType.COURSE) 0 else 1 }
    matchDirectMaterial(normToken, courseFirstAll)?.let { return it }

    // 3) 끝 꼬리표(·교재, 교재, (교재), ·강좌, 강좌, ·강의 등) 기반 단독 강좌/교재 판별
    val bookSuffixes = listOf("·$bookLabel", " $bookLabel", "($bookLabel)", "·교재", " 교재", "(교재)").distinct()
    val courseSuffixes = listOf("·$lectureLabel", " $lectureLabel", "($lectureLabel)", "·강좌", " 강좌", "(강좌)", "·강의", " 강의", "(강의)").distinct()

    val matchedBookSuffix = bookSuffixes.firstOrNull { trimmed.endsWith(it, ignoreCase = true) }
    val matchedCourseSuffix = if (matchedBookSuffix == null) {
        courseSuffixes.firstOrNull { trimmed.endsWith(it, ignoreCase = true) }
    } else {
        null
    }

    if (matchedBookSuffix != null) {
        val stripped = trimmed.dropLast(matchedBookSuffix.length).trim()
        matchDirectMaterial(
            normalizeSearchText(stripped),
            materials.filter { it.materialType == MaterialType.BOOK }
        )?.let { return it }
    } else if (matchedCourseSuffix != null) {
        val stripped = trimmed.dropLast(matchedCourseSuffix.length).trim()
        matchDirectMaterial(
            normalizeSearchText(stripped),
            materials.filter { it.materialType == MaterialType.COURSE }
        )?.let { return it }
    }

    return ResolvedTokenItem(
        token = trimmed,
        entry = null,
        matchedSingleMaterial = null,
        matchedSeasonId = null,
        matchedSeasonName = ""
    )
}

private fun seasonsMatchForConsolidation(a: ResolvedTokenItem, b: ResolvedTokenItem): Boolean {
    if (a.matchedSeasonId == null && b.matchedSeasonId == null) return true
    if (a.matchedSeasonId != null && b.matchedSeasonId != null && a.matchedSeasonId == b.matchedSeasonId) return true
    if (a.matchedSeasonName.isNotBlank() && b.matchedSeasonName.isNotBlank()) {
        return normalizeSearchText(a.matchedSeasonName) == normalizeSearchText(b.matchedSeasonName)
    }
    return false
}

private fun consolidateResolvedItems(
    items: List<ResolvedTokenItem>,
    materials: List<DayPlannerMaterialOption>,
    units: List<DayPlannerMaterialUnit>,
    lectureLabel: String,
    bookLabel: String
): TaskCellUpdate {
    if (items.isEmpty()) return TaskCellUpdate(text = "", entries = emptyList())

    val combinedSuffix = "$lectureLabel·$bookLabel"
    val consumed = BooleanArray(items.size)
    val resultTokens = mutableListOf<String>()
    val resultEntries = mutableListOf<DayTaskEntry>()

    for (i in items.indices) {
        if (consumed[i]) continue
        val current = items[i]
        val currentMat = current.matchedSingleMaterial

        // 연계된 단독 강좌와 단독 교재가 같은 칸에 따로 존재하면 "{강의명}·강좌·교재"로 병합
        if (currentMat != null && current.entry?.isCombinedCourseBook != true &&
            (currentMat.materialType == MaterialType.COURSE || currentMat.materialType == MaterialType.BOOK)
        ) {
            val partnerIdx = (i + 1 until items.size).firstOrNull { j ->
                if (consumed[j]) return@firstOrNull false
                val other = items[j]
                val otherMat = other.matchedSingleMaterial ?: return@firstOrNull false
                if (other.entry?.isCombinedCourseBook == true) return@firstOrNull false
                otherMat.materialType != currentMat.materialType &&
                    (otherMat.materialType == MaterialType.COURSE || otherMat.materialType == MaterialType.BOOK) &&
                    areLinkedMaterials(currentMat, otherMat) &&
                    seasonsMatchForConsolidation(current, other)
            }
            if (partnerIdx != null) {
                consumed[i] = true
                consumed[partnerIdx] = true
                val partner = items[partnerIdx]
                val courseItem = if (currentMat.materialType == MaterialType.COURSE) current else partner
                val bookItem = if (currentMat.materialType == MaterialType.BOOK) current else partner
                val course = courseItem.matchedSingleMaterial!!
                val book = bookItem.matchedSingleMaterial!!
                val seasonId = courseItem.matchedSeasonId ?: bookItem.matchedSeasonId
                val linkedSeasonId = bookItem.matchedSeasonId
                val seasonName = courseItem.matchedSeasonName.ifBlank { bookItem.matchedSeasonName }

                val matchingUnit = units.firstOrNull { u ->
                    u.isCombinedCourseBook &&
                        course.id in u.allMaterialIds &&
                        book.id in u.allMaterialIds &&
                        ((seasonId == null && u.seasonId == null) ||
                            (seasonId != null && u.seasonId == seasonId) ||
                            (seasonName.isNotBlank() && normalizeSearchText(u.seasonName) == normalizeSearchText(seasonName)))
                }
                val combinedDisplay = matchingUnit?.displayValue ?: run {
                    val titleWithSeason = formatMaterialTitleWithSeason(course.title.trim(), seasonName)
                    "$titleWithSeason·$combinedSuffix"
                }
                val combinedEntry = matchingUnit?.entry ?: DayTaskEntry(
                    materialId = course.id,
                    linkedMaterialId = book.id,
                    linkedMaterialIds = listOf(book.id),
                    seasonId = seasonId,
                    linkedSeasonId = linkedSeasonId,
                    seasonName = seasonName,
                    displayTitle = combinedDisplay,
                    materialType = "COURSE_BOOK",
                    isCombinedCourseBook = true
                )
                resultTokens.add(combinedDisplay)
                resultEntries.add(combinedEntry)
                continue
            }
        }

        consumed[i] = true
        resultTokens.add(current.token)
        current.entry?.let { resultEntries.add(it) }
    }

    return TaskCellUpdate(
        text = resultTokens.joinToString(", "),
        entries = resultEntries
    )
}

/**
 * Task 추천 알약을 선택했을 때 현재 쉼표 구간만 교체하고,
 * 연계된 강좌·교재가 따로 분리돼 있으면 `{강의명}·강좌·교재`로 묶어 반환합니다.
 * 이미 추가된 자료라도 같은 칸에서 쉼표 뒤에 하나 더 추가할 수 있습니다.
 */
internal fun applyTaskSuggestion(
    currentText: String,
    currentEntries: List<DayTaskEntry>,
    suggestion: DayPlannerSuggestion,
    materials: List<DayPlannerMaterialOption>,
    lectureLabel: String,
    bookLabel: String,
    selfStudyLabel: String = "자율 학습",
    isKo: Boolean = true
): TaskCellUpdate {
    val parts = splitCommaInput(currentText)
    val units = buildDayPlannerMaterialUnits(
        materials = materials,
        lectureLabel = lectureLabel,
        bookLabel = bookLabel,
        selfStudyLabel = selfStudyLabel,
        isKo = isKo
    )
    val remainingEntries = currentEntries.toMutableList()
    val resolvedCompleted = parts.completedTokens.map { token ->
        val norm = normalizeSearchText(token)
        val matchedEntryIdx = remainingEntries.indexOfFirst {
            it.displayTitle.equals(token, ignoreCase = true) ||
                normalizeSearchText(it.displayTitle) == norm
        }
        val existingEntry = if (matchedEntryIdx >= 0) remainingEntries.removeAt(matchedEntryIdx) else null
        resolveTokenAgainstMaterials(
            token = token,
            existingEntry = existingEntry,
            materials = materials,
            units = units,
            lectureLabel = lectureLabel,
            bookLabel = bookLabel,
            isKo = isKo
        )
    }
    val newResolved = resolveTokenAgainstMaterials(
        token = suggestion.value,
        existingEntry = suggestion.entry,
        materials = materials,
        units = units,
        lectureLabel = lectureLabel,
        bookLabel = bookLabel,
        isKo = isKo
    )
    return consolidateResolvedItems(
        items = resolvedCompleted + newResolved,
        materials = materials,
        units = units,
        lectureLabel = lectureLabel,
        bookLabel = bookLabel
    )
}

/**
 * Task 입력이 완료되었을 때(포커스 해제/엔터/탭) 같은 칸 내의 쉼표 항목들을 정리하고
 * 연계된 강좌·교재가 따로 입력되어 있으면 `{강의명}·강좌·교재`로 묶어 반환합니다.
 */
internal fun consolidateTaskCellFromText(
    currentText: String,
    currentEntries: List<DayTaskEntry>,
    materials: List<DayPlannerMaterialOption>,
    lectureLabel: String,
    bookLabel: String,
    selfStudyLabel: String = "자율 학습",
    isKo: Boolean = true
): TaskCellUpdate {
    val tokens = splitCommaTokens(currentText)
    if (tokens.isEmpty()) return TaskCellUpdate(text = "", entries = emptyList())

    val units = buildDayPlannerMaterialUnits(
        materials = materials,
        lectureLabel = lectureLabel,
        bookLabel = bookLabel,
        selfStudyLabel = selfStudyLabel,
        isKo = isKo
    )
    val remainingEntries = currentEntries.toMutableList()
    val resolved = tokens.map { token ->
        val norm = normalizeSearchText(token)
        val matchedEntryIdx = remainingEntries.indexOfFirst {
            it.displayTitle.equals(token, ignoreCase = true) ||
                normalizeSearchText(it.displayTitle) == norm
        }
        val existingEntry = if (matchedEntryIdx >= 0) remainingEntries.removeAt(matchedEntryIdx) else null
        resolveTokenAgainstMaterials(
            token = token,
            existingEntry = existingEntry,
            materials = materials,
            units = units,
            lectureLabel = lectureLabel,
            bookLabel = bookLabel,
            isKo = isKo
        )
    }
    return consolidateResolvedItems(
        items = resolved,
        materials = materials,
        units = units,
        lectureLabel = lectureLabel,
        bookLabel = bookLabel
    )
}
