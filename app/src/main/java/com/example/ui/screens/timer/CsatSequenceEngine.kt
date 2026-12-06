package com.example.ui.screens.timer

import com.example.utils.AppLocale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

object CsatSequenceEngine {
    const val LATE_GRACE_SEC = 5.0

    /**
     * 구버전(v2: 감독관 입실령 누락 상태)에서 저장된 노드 ID를 현행 v3 공식 37개 타종 ID로 안전하게 변환합니다.
     */
    private val LEGACY_V2_DEFAULT_IDS = listOf(
        "001", "002", "003", "004", "005", "006", "007", "008",
        "009", "010", "011", "012", "013", "014", "ENG_1307", "015",
        "016", "017", "018", "019", "020", "021", "022", "023",
        "024", "025", "026", "027", "028", "029", "030", "031"
    )

    private val LEGACY_V2_TO_V3_NODE_MAP: Map<String, String> = mapOf(
        "001" to "002",
        "002" to "003",
        "003" to "004",
        "004" to "005",
        "005" to "006",
        "006" to "007",
        "007" to "009",
        "008" to "010",
        "009" to "011",
        "010" to "012",
        "011" to "013",
        "012" to "015",
        "013" to "016",
        "014" to "ENG_1307",
        "ENG_1307" to "ENG_1307",
        "015" to "ENG_1307",
        "016" to "017",
        "017" to "018",
        "018" to "020",
        "019" to "021",
        "020" to "022",
        "021" to "023",
        "022" to "024",
        "023" to "025",
        "024" to "025",
        "025" to "026",
        "026" to "027",
        "027" to "028",
        "028" to "029",
        "029" to "030",
        "030" to "031",
        "031" to "031",
        "032" to "033",
        "033" to "034",
        "034" to "035",
        "035" to "036",
        "036" to "037",
        "037" to "037"
    )

    fun migrateLegacyV2Config(oldCfg: CsatSequenceConfig?): CsatSequenceConfig {
        if (oldCfg == null) return CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG
        if (oldCfg.selectedIds == LEGACY_V2_DEFAULT_IDS &&
            oldCfg.intervalSecMap.isEmpty() &&
            oldCfg.mutedIds.isEmpty() &&
            oldCfg.startTimeSec == null
        ) {
            return CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG
        }
        val mappedSelected = oldCfg.selectedIds
            .mapNotNull { LEGACY_V2_TO_V3_NODE_MAP[it] }
            .distinct()
        val mappedMuted = oldCfg.mutedIds
            .mapNotNull { LEGACY_V2_TO_V3_NODE_MAP[it] }
            .distinct()
        val mappedIntervals = mutableMapOf<String, Int>()
        oldCfg.intervalSecMap.forEach { (pairKey, sec) ->
            val parts = pairKey.split("->")
            if (parts.size == 2) {
                val fromV3 = LEGACY_V2_TO_V3_NODE_MAP[parts[0]]
                val toV3 = LEGACY_V2_TO_V3_NODE_MAP[parts[1]]
                if (fromV3 != null && toV3 != null && fromV3 != toV3) {
                    mappedIntervals["$fromV3->$toV3"] = sec
                }
            }
        }
        return validateConfig(
            CsatSequenceConfig(
                selectedIds = mappedSelected,
                intervalSecMap = mappedIntervals,
                mutedIds = mappedMuted,
                startTimeSec = oldCfg.startTimeSec
            )
        )
    }

    fun getBellDurationSec(bellCode: String?): Double {
        if (bellCode == null) return 0.0
        return CsatEmbeddedData.BELL_BY_CODE[bellCode]?.durSec ?: 0.0
    }

    fun normalizeNodeStartTime(startTimeSec: Int?, firstNode: CsatCueNode?): Int {
        val raw = startTimeSec ?: (firstNode?.defaultTimeSec ?: 29100)
        return ((raw % 86400) + 86400) % 86400
    }

    fun validateConfig(cfg: CsatSequenceConfig?): CsatSequenceConfig {
        val validIdSet = CsatEmbeddedData.CUE_NODE_BY_ID.keys
        val rawIds = cfg?.selectedIds.orEmpty().filter { it in validIdSet }.distinct()
        val finalIds = if (rawIds.isEmpty()) CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG.selectedIds else rawIds
        val finalIdSet = finalIds.toHashSet()
        val orderedIds = CsatEmbeddedData.CUE_NODES.mapNotNull { node ->
            if (node.id in finalIdSet) node.id else null
        }
        val orderedIdSet = orderedIds.toHashSet()

        val cleanIntervals = mutableMapOf<String, Int>()
        cfg?.intervalSecMap?.forEach { (k, v) ->
            if (v in 0..86400) {
                cleanIntervals[k] = v
            }
        }

        val cleanMuted = cfg?.mutedIds.orEmpty().filter { it in orderedIdSet }.distinct()
        val cleanStart = cfg?.startTimeSec?.let { ((it % 86400) + 86400) % 86400 }

        return CsatSequenceConfig(
            selectedIds = orderedIds,
            intervalSecMap = cleanIntervals,
            mutedIds = cleanMuted,
            startTimeSec = cleanStart
        )
    }

    fun analyzeSequenceConfig(cfgInput: CsatSequenceConfig): CsatSequenceAnalysis {
        val cfg = validateConfig(cfgInput)
        val selectedIdSet = cfg.selectedIds.toHashSet()
        val orderedNodes = CsatEmbeddedData.CUE_NODES.filter { it.id in selectedIdSet }
        val mutedSet = cfg.mutedIds.toSet()
        val rows = mutableListOf<CsatSequenceRow>()
        var relOffset = 0
        val baseStart = normalizeNodeStartTime(cfg.startTimeSec, orderedNodes.firstOrNull())

        for (i in orderedNodes.indices) {
            val node = orderedNodes[i]
            val next = orderedNodes.getOrNull(i + 1)
            val pairKey = next?.let { "${node.id}->${it.id}" }
            val defaultInterval = if (next != null) max(0, next.defaultTimeSec - node.defaultTimeSec) else 0
            val interval = if (next != null && pairKey != null) {
                cfg.intervalSecMap[pairKey]?.coerceIn(0, 86400) ?: defaultInterval
            } else {
                0
            }
            val bellDur = getBellDurationSec(node.bellCode)
            val isMuted = node.id in mutedSet
            val isTruncated = next != null && !isMuted && bellDur > 0.0 && interval > 0 && interval < bellDur

            rows.add(
                CsatSequenceRow(
                    idx = i,
                    id = node.id,
                    node = node,
                    nextId = next?.id,
                    pairKey = pairKey,
                    baseTimeSec = baseStart + relOffset,
                    relOffsetSec = relOffset,
                    intervalSec = interval,
                    defaultIntervalSec = defaultInterval,
                    isMuted = isMuted,
                    bellDurSec = bellDur,
                    isTruncated = isTruncated
                )
            )
            relOffset += interval
        }

        val diagnostics = buildDiagnostics(cfg, orderedNodes, rows)
        val singleFallbackDur = if (rows.size == 1) {
            val ttDur = CsatEmbeddedData.TIMETABLE_BY_NODE_ID[rows.first().id]?.durationSec ?: 180
            max(180, ttDur)
        } else 180
        val totalSec = if (rows.size <= 1) singleFallbackDur else max(1, relOffset)
        return CsatSequenceAnalysis(
            rows = rows,
            totalSec = totalSec,
            startTimeSec = baseStart,
            endTimeSec = baseStart + totalSec,
            mutedCount = rows.count { it.isMuted },
            diagnostics = diagnostics
        )
    }

    private fun buildDiagnostics(
        cfg: CsatSequenceConfig,
        orderedNodes: List<CsatCueNode>,
        rows: List<CsatSequenceRow>
    ): List<CsatDiagnostic> {
        val isKo = AppLocale.isSystemKorean()
        val list = mutableListOf<CsatDiagnostic>()
        val selSet = cfg.selectedIds.toSet()

        if (orderedNodes.size == 1) {
            val singleMin = (CsatEmbeddedData.TIMETABLE_BY_NODE_ID[orderedNodes.first().id]?.durationSec ?: 180).coerceAtLeast(180) / 60
            list.add(
                CsatDiagnostic(
                    level = "info",
                    code = "SINGLE_NODE",
                    message = if (isKo) {
                        "타종이 1개만 선택되어 시작 시 즉시 울린 뒤 ${singleMin}분 카운트다운으로 동작합니다."
                    } else {
                        "Only 1 bell selected; it rings immediately on start, followed by a ${singleMin}m countdown."
                    }
                )
            )
        }

        // Check per subject group for missing end bell or main/listening bell
        for (group in CsatEmbeddedData.SUBJECT_GROUPS) {
            val groupNodes = CsatEmbeddedData.CUE_NODES.filter { it.groupId == group.id }
            val chosen = groupNodes.filter { it.id in selSet }
            if (chosen.isEmpty()) continue

            val groupLabelLoc = AppLocale.localizeCsatText(group.label, isKo)
            val hasMainOrListen = chosen.any { it.stageType == "main" || it.stageType == "listen" }
            val hasPrepOrPrelim = chosen.any { it.stageType == "prep" || it.stageType == "prelim" }
            val hasEnd = chosen.any { it.stageType == "end" }

            if (hasPrepOrPrelim && !hasMainOrListen) {
                val mainNode = groupNodes.firstOrNull { it.stageType == "main" || it.stageType == "listen" }
                if (mainNode != null) {
                    val actionText = if (mainNode.isListening) {
                        if (isKo) "+ 듣기·본령 추가" else "+ Add Listening"
                    } else {
                        if (isKo) "+ 본령 추가" else "+ Add Main Bell"
                    }
                    list.add(
                        CsatDiagnostic(
                            level = "warn",
                            code = "MISSING_MAIN_${group.id}",
                            message = if (isKo) {
                                "${group.label}에 준비·예비령은 있으나 본령 시점이 빠져 있습니다."
                            } else {
                                "$groupLabelLoc has prep/prelim bells without a Main Bell."
                            },
                            actionLabel = actionText,
                            addIds = listOf(mainNode.id)
                        )
                    )
                }
            }
            if (hasMainOrListen && !hasEnd) {
                val endNode = groupNodes.firstOrNull { it.isEndBell }
                    ?: groupNodes.firstOrNull { it.stageType == "end" }
                if (endNode != null) {
                    list.add(
                        CsatDiagnostic(
                            level = "warn",
                            code = "MISSING_END_${group.id}",
                            message = if (isKo) {
                                "${group.label}에 본령은 있으나 종료령이 선택되지 않았습니다."
                            } else {
                                "$groupLabelLoc has a Main Bell without an End Bell."
                            },
                            actionLabel = if (isKo) "+ 종료령 추가" else "+ Add End Bell",
                            addIds = listOf(endNode.id)
                        )
                    )
                }
            }
        }

        // Check English 13:07 listening cue when 3교시 영어 준비령(016) or 종료 10분 전(017)/종료령(018) is chosen
        val hasEngWithoutListen = ("016" in selSet || "017" in selSet || "018" in selSet) &&
            "ENG_1307" !in selSet &&
            list.none { it.code == "MISSING_MAIN_eng" }
        if (hasEngWithoutListen) {
            list.add(
                CsatDiagnostic(
                    level = "info",
                    code = "MISSING_ENG_LISTEN",
                    message = if (isKo) {
                        "3교시 영어에 듣기평가 안내방송 및 본령(13:07) 시점이 빠져 있습니다."
                    } else {
                        "P3 English is missing the 13:07 Listening & Main Bell cue."
                    },
                    actionLabel = if (isKo) "+ 듣기 시작 추가" else "+ Add Listening",
                    addIds = listOf("ENG_1307")
                )
            )
        }

        // Truncated bell warning
        val truncatedCount = rows.count { it.isTruncated }
        if (truncatedCount > 0) {
            list.add(
                CsatDiagnostic(
                    level = "warn",
                    code = "BELL_TRUNCATED",
                    message = if (isKo) {
                        "타종 음원 길이보다 짧은 간격이 ${truncatedCount}곳 있어 다음 타종 시 방송이 끊길 수 있습니다."
                    } else {
                        "$truncatedCount interval(s) are shorter than the bell audio and may cut off playback."
                    }
                )
            )
        }

        return list
    }

    fun buildCustomSequencePreset(cfgInput: CsatSequenceConfig): CsatPreset {
        val analysis = analyzeSequenceConfig(cfgInput)
        val rows = analysis.rows
        val first = rows.firstOrNull()
        val last = rows.lastOrNull()
        val startSec = analysis.startTimeSec
        val totalSec = analysis.totalSec
        val endSec = startSec + totalSec

        val steps = rows.mapIndexed { index, row ->
            val nextRow = rows.getOrNull(index + 1)
            val dur = if (nextRow != null) {
                (nextRow.relOffsetSec - row.relOffsetSec).toDouble()
            } else {
                if (rows.size == 1) totalSec.toDouble() else 0.0
            }
            CsatPresetStep(
                name = row.node.title,
                offsetSec = row.relOffsetSec.toDouble(),
                clockSec = (startSec + row.relOffsetSec).toDouble(),
                stage = row.node.stageLabel,
                bellCode = row.node.bellCode,
                isListening = row.node.isListening,
                isMuted = row.isMuted,
                nodeId = row.id,
                subject = row.node.subject,
                period = row.node.period,
                stageType = row.node.stageType,
                durSec = dur
            )
        }

        val groupSubjects = rows.map { row ->
            when (row.node.groupId) {
                "kor" -> "국어 영역"
                "math" -> "수학 영역"
                "eng" -> "영어 영역"
                "hist" -> "한국사 영역"
                "inq1" -> "탐구 제1선택"
                "inq2" -> "탐구 제2선택"
                "lang" -> "제2외국어 / 한문"
                else -> row.node.subject
            }
        }.distinct()
        val titleSubject = when {
            groupSubjects.isEmpty() -> "수능 타종 타이머"
            groupSubjects.size == 1 -> if (rows.size == 1) rows.first().node.subject else groupSubjects.first()
            else -> "${groupSubjects.first()} 외 ${groupSubjects.size - 1}개 영역"
        }
        val periodLabel = when {
            first == null -> "맞춤 구성"
            first.node.period == last?.node?.period -> first.node.period
            else -> "${first.node.period} ~ ${last?.node?.period ?: ""}"
        }

        return CsatPreset(
            name = "맞춤 타종 구성 (${rows.size}단계)",
            period = periodLabel,
            subject = titleSubject,
            startSec = startSec,
            endSec = endSec,
            totalSec = totalSec,
            isCustomSequence = true,
            steps = steps
        )
    }

    fun applyQuickTemplate(templateId: String, current: CsatSequenceConfig): CsatSequenceConfig {
        return when (templateId) {
            "all", "all_with_lang" -> CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG
            "core_kmi" -> CsatSequenceConfig(
                selectedIds = listOf(
                    "004", "005", "006", "007",
                    "010", "011", "012", "013",
                    "025", "026", "027", "028"
                )
            )
            "kor_4" -> CsatSequenceConfig(
                selectedIds = listOf("004", "005", "006", "007")
            )
            "eng_listen" -> CsatSequenceConfig(
                selectedIds = listOf("016", "ENG_1307", "017", "018")
            )
            "all_core" -> CsatSequenceConfig(
                selectedIds = CsatEmbeddedData.CUE_NODES
                    .filter { it.isCoreExamStage }
                    .map { it.id }
            )
            "reset_intervals" -> current.copy(intervalSecMap = emptyMap(), startTimeSec = null)
            else -> current
        }
    }

    fun buildComboConfig(
        selectedGroups: Set<String>,
        inquiryCount: Int, // 1 or 2
        density: String, // "all", "core", "min"
        keepIntervalsFrom: CsatSequenceConfig?
    ): CsatSequenceConfig {
        val activeGroups = mutableSetOf<String>()
        if ("kor" in selectedGroups) activeGroups.add("kor")
        if ("math" in selectedGroups) activeGroups.add("math")
        if ("eng" in selectedGroups) activeGroups.add("eng")
        if ("hist" in selectedGroups) activeGroups.add("hist")
        if ("inq" in selectedGroups) {
            activeGroups.add("inq1")
            if (inquiryCount >= 2) activeGroups.add("inq2")
        }
        if ("lang" in selectedGroups) activeGroups.add("lang")

        val ids = CsatEmbeddedData.CUE_NODES.filter { node ->
            if (node.groupId !in activeGroups) return@filter false
            when (density) {
                "all" -> true
                "core" -> node.isCoreExamStage
                "min" -> node.stageType in setOf("main", "listen", "warn", "end")
                else -> true
            }
        }.map { it.id }

        val safeIds = if (ids.isEmpty()) CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG.selectedIds else ids
        return CsatSequenceConfig(
            selectedIds = safeIds,
            intervalSecMap = keepIntervalsFrom?.intervalSecMap.orEmpty(),
            mutedIds = keepIntervalsFrom?.mutedIds.orEmpty().filter { it in safeIds },
            startTimeSec = keepIntervalsFrom?.startTimeSec
        )
    }

    fun format24hTime(secInput: Double, includeSec: Boolean = false): String {
        val total = floor(secInput).toInt()
        val dayOff = Math.floorDiv(total, 86400)
        val norm = ((total % 86400) + 86400) % 86400
        val h = norm / 3600
        val m = (norm % 3600) / 60
        val s = norm % 60
        val base = if (includeSec || s != 0) {
            String.format("%02d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", h, m)
        }
        val daySuffix = if (AppLocale.isSystemKorean()) " (+${dayOff}일)" else " (+${dayOff}d)"
        return if (dayOff > 0) "$base$daySuffix" else base
    }

    fun formatAmPm(secInput: Double): Pair<String, String> {
        val total = floor(secInput).toInt()
        val dayOff = Math.floorDiv(total, 86400)
        val norm = ((total % 86400) + 86400) % 86400
        val h24 = norm / 3600
        val m = (norm % 3600) / 60
        val h12 = when {
            h24 == 0 -> 12
            h24 > 12 -> h24 - 12
            else -> h24
        }
        val ampm = if (h24 >= 12) "PM" else "AM"
        val daySuffix = if (dayOff > 0) {
            if (AppLocale.isSystemKorean()) " (+${dayOff}일)" else " (+${dayOff}d)"
        } else ""
        return Pair(String.format("%02d:%02d", h12, m), "$ampm$daySuffix")
    }

    fun formatDurationClock(secInput: Double): String {
        val total = max(0, kotlin.math.ceil(secInput).toInt())
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }

    fun formatElapsedClock(secInput: Double): String {
        val total = max(0, kotlin.math.floor(secInput).toInt())
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) {
            String.format("%d:%02d:%02d", h, m, s)
        } else {
            String.format("%02d:%02d", m, s)
        }
    }

    fun formatSplitClock(secInput: Double): String {
        val safeSec = secInput.coerceAtLeast(0.0)
        val totalCentis = kotlin.math.round(safeSec * 100.0).toLong().coerceAtLeast(0L)
        val centis = (totalCentis % 100L).toInt()
        val totalSec = (totalCentis / 100L).toInt()
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d.%02d", h, m, s, centis)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d.%02d", m, s, centis)
        }
    }

    fun formatWallClockHms(epochMs: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
        return String.format(
            java.util.Locale.US,
            "%02d:%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
            cal.get(java.util.Calendar.SECOND)
        )
    }

    fun buildStopwatchSplitsExportFileName(nowEpochMs: Long = System.currentTimeMillis()): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = nowEpochMs }
        return String.format(
            java.util.Locale.US,
            "csat_split_times_%04d%02d%02d_%02d%02d%02d.txt",
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
            cal.get(java.util.Calendar.SECOND)
        )
    }

    fun buildStopwatchSplitsExportText(
        splits: List<CsatStopwatchSplit>,
        startEpochMs: Long?,
        endEpochMs: Long?,
        currentElapsedSec: Double,
        exportedAtLabel: String,
        isKorean: Boolean = AppLocale.isSystemKorean()
    ): String {
        val startText = startEpochMs?.let { formatWallClockHms(it) } ?: "-"
        val endText = endEpochMs?.let { formatWallClockHms(it) } ?: if (startEpochMs != null) {
            if (isKorean) "진행 중" else "Running"
        } else "-"
        val totalElapsedText = formatSplitClock(
            max(currentElapsedSec, splits.lastOrNull()?.totalElapsedSec ?: 0.0)
        )
        return buildString {
            appendLine("========================================")
            appendLine(if (isKorean) "수능타임 스톱워치 구간 기록 (Split times)" else "CSAT Time Stopwatch Split Times")
            appendLine("========================================")
            if (isKorean) {
                appendLine("내보낸 시각: $exportedAtLabel")
                appendLine("시작 시각: $startText")
                appendLine("종료/일시정지 시각: $endText")
                appendLine("총 경과 시간: $totalElapsedText")
                appendLine("기록 개수: ${splits.size}개")
                appendLine("----------------------------------------")
                appendLine("[구간 기록]")
                if (splits.isEmpty()) {
                    appendLine("(저장된 구간 기록이 없습니다)")
                } else {
                    splits.forEach { split ->
                        val num = String.format(java.util.Locale.US, "#%02d", split.index)
                        val lap = "+${formatSplitClock(split.splitElapsedSec)}"
                        val total = formatSplitClock(split.totalElapsedSec)
                        val wall = formatWallClockHms(split.recordedEpochMs)
                        appendLine("$num | 구간 $lap | 누적 $total | 기록 시각 $wall")
                    }
                }
            } else {
                appendLine("Exported at: $exportedAtLabel")
                appendLine("Started at: $startText")
                appendLine("Stopped/Paused at: $endText")
                appendLine("Total elapsed: $totalElapsedText")
                appendLine("Total splits: ${splits.size}")
                appendLine("----------------------------------------")
                appendLine("[Split Records]")
                if (splits.isEmpty()) {
                    appendLine("(No recorded split times)")
                } else {
                    splits.forEach { split ->
                        val num = String.format(java.util.Locale.US, "#%02d", split.index)
                        val lap = "+${formatSplitClock(split.splitElapsedSec)}"
                        val total = formatSplitClock(split.totalElapsedSec)
                        val wall = formatWallClockHms(split.recordedEpochMs)
                        appendLine("$num | Split $lap | Total $total | Recorded $wall")
                    }
                }
            }
        }
    }

    fun formatDurationReadable(totalSec: Int, isKorean: Boolean = AppLocale.isSystemKorean()): String {
        val safe = max(0, totalSec)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val s = safe % 60
        return if (isKorean) {
            buildString {
                if (h > 0) append("${h}시간 ")
                if (m > 0 || (h == 0 && s == 0)) append("${m}분")
                if (s > 0) {
                    if (isNotEmpty()) append(" ")
                    append("${s}초")
                }
            }.trim()
        } else {
            buildString {
                if (h > 0) append("${h}h ")
                if (m > 0 || (h == 0 && s == 0)) append("${m}m")
                if (s > 0) {
                    if (isNotEmpty()) append(" ")
                    append("${s}s")
                }
            }.trim()
        }
    }

    fun formatIntervalShort(sec: Int, isKorean: Boolean = AppLocale.isSystemKorean()): String {
        val safe = max(0, sec)
        val m = safe / 60
        val s = safe % 60
        return if (s == 0) {
            if (isKorean) "${m}분" else "${m}m"
        } else {
            String.format("%d:%02d", m, s)
        }
    }

    fun parseIntervalText(text: String): Int? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        if (":" in trimmed) {
            val parts = trimmed.split(":")
            if (parts.size == 2) {
                val m = parts[0].trim().toIntOrNull() ?: return null
                val s = parts[1].trim().toIntOrNull() ?: return null
                if (m < 0 || s < 0 || s >= 60) return null
                return (m * 60 + s).coerceIn(0, 86400)
            }
            return null
        }
        val num = trimmed.replace("분", "").replace("m", "", ignoreCase = true).trim().toDoubleOrNull() ?: return null
        if (num < 0) return null
        return (num * 60.0).roundToInt().coerceIn(0, 86400)
    }

    /**
     * Pre-bell blur/glow boost curve matching the HTML spec:
     * - Main exam bell (본령/종료 전/듣기): 10m..1m -> 0.10, 1m..10s -> 0.40, 10s..0s -> 0.90
     * - Prepare bell (준비령/예비령/입실): 1m..10s -> 0.10, 10s..0s -> 0.40
     */
    fun computePreBellBoost(
        remToNextSec: Double,
        currentStageType: String,
        mainBellBlurAnim: Boolean,
        prepBellBlurAnim: Boolean
    ): Float {
        if (remToNextSec <= 0.0) return 0f
        val isMain = currentStageType in setOf("main", "warn", "listen")
        val isPrep = currentStageType in setOf("prep", "prelim", "entry")
        if (isMain && !mainBellBlurAnim) return 0f
        if (isPrep && !prepBellBlurAnim) return 0f
        if (!isMain && !isPrep) return 0f

        fun smoothstep(edge0: Double, edge1: Double, x: Double): Double {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
            return t * t * (3.0 - 2.0 * t)
        }

        return if (isMain) {
            when {
                remToNextSec > 600.0 -> 0f
                remToNextSec > 60.0 -> (0.10 * smoothstep(600.0, 60.0, remToNextSec)).toFloat()
                remToNextSec > 10.0 -> (0.10 + 0.30 * smoothstep(60.0, 10.0, remToNextSec)).toFloat()
                else -> (0.40 + 0.50 * smoothstep(10.0, 0.0, remToNextSec)).toFloat()
            }
        } else {
            when {
                remToNextSec > 60.0 -> 0f
                remToNextSec > 10.0 -> (0.10 * smoothstep(60.0, 10.0, remToNextSec)).toFloat()
                else -> (0.10 + 0.30 * smoothstep(10.0, 0.0, remToNextSec)).toFloat()
            }
        }
    }

    /**
     * Smooth 3400ms relaxation after bell triggers: dips smoothly from peak to -0.24 then settles to 0.
     */
    fun computePreBellRelease(elapsedMsSinceBell: Long, peakBoost: Float): Float {
        if (elapsedMsSinceBell < 0L || elapsedMsSinceBell >= 3400L) return 0f
        val p = elapsedMsSinceBell / 3400.0
        return if (p < 0.42) {
            val t = p / 0.42
            val ease = 1.0 - (1.0 - t) * (1.0 - t) * (1.0 - t)
            (peakBoost + (-0.24 - peakBoost) * ease).toFloat()
        } else {
            val t = (p - 0.42) / 0.58
            val ease = t * t * (3.0 - 2.0 * t)
            (-0.24 * (1.0 - ease)).toFloat()
        }
    }

    data class CsatStartPlan(
        val preset: CsatPreset,
        val stepIndex: Int,
        val elapsedSec: Double,
        val startFromRowIndex: Int?,
        val isTemporaryStartPoint: Boolean
    )

    data class CsatDueCueDecision(
        val chosenStepIndex: Int,
        val chosenStep: CsatPresetStep,
        val dueListeningStep: CsatPresetStep?,
        val shouldStopEnglish: Boolean,
        val bellCodeToPlay: String?
    )

    data class CsatRemainingDisplayWindow(
        val activeStep: CsatPresetStep?,
        val targetNextStep: CsatPresetStep?,
        val startClockSec: Double,
        val endClockSec: Double
    )

    /**
     * 남은 시간 표시용 시작·종료 구간을 계산합니다.
     * - 종료 전 안내(`stageType == "warn"`, 종료 10분/5분 전 벨)는 남은 시간 표시 대상(타겟)에서 제외합니다.
     * - 본령(`main` / `listen`) 이후에는 `warn`을 건너뛰고 종료령(`end`, 또는 사용자가 설정한 다음 비-warn 종)까지 남은 시간을 표시합니다.
     * - `warn` 벨이 울린 뒤에도 같은 영역의 직전 본령 시작 시각과 종료령 종료 시각을 유지해 남은 시간이 끊김 없이 이어지도록 합니다.
     * - 종료령 이후 및 나머지 단계(입실·예비령·준비령 등)는 기존과 동일하게 다음으로 울리는 종(비-warn)까지 남은 시간을 표시합니다.
     */
    fun resolveRemainingDisplayWindow(
        steps: List<CsatPresetStep>,
        currentStepIndex: Int,
        presetStartSec: Int,
        presetEndSec: Int
    ): CsatRemainingDisplayWindow {
        val activeStep = steps.getOrNull(currentStepIndex)
            ?: return CsatRemainingDisplayWindow(
                activeStep = null,
                targetNextStep = null,
                startClockSec = presetStartSec.toDouble(),
                endClockSec = presetEndSec.toDouble()
            )

        // 다음 남은 시간 목표 단계: 종료 전 안내(warn) 벨은 남은 시간 표시 대상에서 제외하고 다음 종을 찾음
        var targetNextStep: CsatPresetStep? = null
        for (i in (currentStepIndex + 1) until steps.size) {
            val candidate = steps[i]
            if (candidate.stageType != "warn") {
                targetNextStep = candidate
                break
            }
        }

        // 현재 활성 단계가 warn(종료 10분/5분 전)이면 같은 영역의 직전 본령(main/listen)을 START TIME으로 유지
        var anchorStartStep: CsatPresetStep = activeStep
        if (activeStep.stageType == "warn") {
            for (i in (currentStepIndex - 1) downTo 0) {
                val prev = steps[i]
                if (prev.period != activeStep.period || prev.subject != activeStep.subject || prev.stageType == "end") {
                    break
                }
                if (prev.stageType == "main" || prev.stageType == "listen") {
                    anchorStartStep = prev
                    break
                }
            }
        }

        val startClockSec = anchorStartStep.clockSec
        val endClockSec = targetNextStep?.clockSec ?: presetEndSec.toDouble()
        return CsatRemainingDisplayWindow(
            activeStep = activeStep,
            targetNextStep = targetNextStep,
            startClockSec = startClockSec,
            endClockSec = endClockSec
        )
    }

    fun findActiveStepIndex(preset: CsatPreset, elapsedSec: Double): Int {
        var active = 0
        for (i in preset.steps.indices) {
            if (preset.steps[i].offsetSec <= elapsedSec + 0.05) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    /**
     * '선택된 영역 시간표'의 특정 행(rowIndex)에서 시작할 때의 프리셋과 시작 오프셋을 계산합니다.
     * 마지막 단계(종료령 등 durSec == 0 구간)에서 시작하는 경우 즉시 0초 종료되지 않도록 단독 카운트다운 프리셋을 구성합니다.
     */
    fun resolveSequenceRowStartPlan(customConfig: CsatSequenceConfig, rowIndex: Int): CsatStartPlan? {
        val validCfg = validateConfig(customConfig)
        val basePreset = buildCustomSequencePreset(validCfg)
        if (rowIndex !in basePreset.steps.indices) return null
        val targetStep = basePreset.steps[rowIndex]

        if (rowIndex == basePreset.steps.lastIndex && basePreset.steps.size > 1) {
            val singleCfg = CsatSequenceConfig(
                selectedIds = listOf(targetStep.nodeId),
                mutedIds = validCfg.mutedIds.filter { it == targetStep.nodeId },
                startTimeSec = targetStep.clockSec.toInt()
            )
            val tempPreset = buildCustomSequencePreset(singleCfg)
            return CsatStartPlan(
                preset = tempPreset,
                stepIndex = 0,
                elapsedSec = 0.0,
                startFromRowIndex = null,
                isTemporaryStartPoint = true
            )
        }

        return CsatStartPlan(
            preset = basePreset,
            stepIndex = rowIndex,
            elapsedSec = targetStep.offsetSec,
            startFromRowIndex = if (rowIndex == 0) null else rowIndex,
            isTemporaryStartPoint = false
        )
    }

    /**
     * '모든 시간표' 또는 '전체 시간표 모달'에서 특정 시점(nodeId: "001"~"037" 또는 "ENG_1307")을 선택했을 때의
     * 정확한 시작 프리셋과 단계 인덱스를 계산합니다.
     * 사용자의 customConfig 원본은 절대 변형하지 않습니다.
     */
    fun resolveTimetableStartPlan(customConfig: CsatSequenceConfig, nodeId: String): CsatStartPlan? {
        if (nodeId !in CsatEmbeddedData.CUE_NODE_BY_ID) return null
        val validCfg = validateConfig(customConfig)
        val basePreset = buildCustomSequencePreset(validCfg)
        val existingIdx = basePreset.steps.indexOfFirst { it.nodeId == nodeId }

        if (existingIdx >= 0 && (existingIdx < basePreset.steps.lastIndex || basePreset.steps.size == 1)) {
            return resolveSequenceRowStartPlan(validCfg, existingIdx)
        }

        val nodeIdx = CsatEmbeddedData.CUE_NODES.indexOfFirst { it.id == nodeId }
        if (nodeIdx < 0) return null

        val newIds = if (existingIdx == basePreset.steps.lastIndex && basePreset.steps.size > 1) {
            listOf(nodeId)
        } else {
            CsatEmbeddedData.CUE_NODES.drop(nodeIdx).map { it.id }
        }
        val startOverride = if (existingIdx == basePreset.steps.lastIndex && basePreset.steps.size > 1) {
            basePreset.steps[existingIdx].clockSec.toInt()
        } else {
            null
        }
        val tempCfg = CsatSequenceConfig(
            selectedIds = newIds,
            intervalSecMap = validCfg.intervalSecMap,
            mutedIds = validCfg.mutedIds.filter { it in newIds },
            startTimeSec = startOverride
        )
        val tempPreset = buildCustomSequencePreset(tempCfg)
        return CsatStartPlan(
            preset = tempPreset,
            stepIndex = 0,
            elapsedSec = 0.0,
            startFromRowIndex = null,
            isTemporaryStartPoint = true
        )
    }

    /**
     * 시작/탐색 시 목표 단계(stepIndex) 이전의 모든 단계들을 발화 완료 처리하여 이전 교시/단계의 타종이 절대 오발화되지 않도록 합니다.
     */
    fun markPriorStepsFired(
        preset: CsatPreset,
        targetElapsedSec: Double,
        targetStepIndex: Int,
        includeTargetStep: Boolean,
        firedStepIndices: MutableSet<Int>
    ) {
        firedStepIndices.clear()
        preset.steps.forEachIndexed { idx, step ->
            if (includeTargetStep) {
                if (idx <= targetStepIndex || step.offsetSec <= targetElapsedSec + 0.05) {
                    firedStepIndices.add(idx)
                }
            } else {
                if (idx < targetStepIndex || step.offsetSec < targetElapsedSec - 0.5) {
                    firedStepIndices.add(idx)
                }
            }
        }
    }

    /**
     * 현재 경과 시간(elapsedSec)에서 울려야 할 타종 및 영어 듣기 제어 명령을 산출합니다.
     */
    fun evaluateDueCues(
        preset: CsatPreset,
        elapsedSec: Double,
        firedStepIndices: MutableSet<Int>,
        preferredStepIndex: Int? = null
    ): CsatDueCueDecision? {
        val dueIndices = mutableListOf<Int>()

        preset.steps.forEachIndexed { idx, step ->
            if (idx in firedStepIndices) return@forEachIndexed
            val delta = elapsedSec - step.offsetSec
            if (delta >= 0.0 && delta <= LATE_GRACE_SEC) {
                if (preferredStepIndex != null && idx > preferredStepIndex && step.offsetSec > preset.steps[preferredStepIndex].offsetSec) {
                    return@forEachIndexed
                }
                firedStepIndices.add(idx)
                dueIndices.add(idx)
            } else if (delta > LATE_GRACE_SEC) {
                firedStepIndices.add(idx)
            }
        }

        if (dueIndices.isEmpty()) return null

        val chosenIdx = if (preferredStepIndex != null && preferredStepIndex in dueIndices) {
            preferredStepIndex
        } else {
            dueIndices.last()
        }
        val chosenStep = preset.steps[chosenIdx]
        val shouldStopEnglish = chosenStep.period != "3교시" || chosenStep.stageType == "end"
        val dueListeningStep = dueIndices.map { preset.steps[it] }
            .firstOrNull { it.isListening && !it.isMuted }
            ?.takeIf { !shouldStopEnglish }
        val bellCodeToPlay = if (!chosenStep.isMuted && !chosenStep.isListening) {
            chosenStep.bellCode
        } else {
            null
        }

        return CsatDueCueDecision(
            chosenStepIndex = chosenIdx,
            chosenStep = chosenStep,
            dueListeningStep = dueListeningStep,
            shouldStopEnglish = shouldStopEnglish,
            bellCodeToPlay = bellCodeToPlay
        )
    }

    fun resolveChimeNotesForBell(code: String): DoubleArray {
        val stageType = CsatEmbeddedData.CUE_NODES.firstOrNull { it.bellCode == code }?.stageType
        return when (stageType) {
            "main" -> doubleArrayOf(523.25, 659.25, 783.99, 1046.50) // 본령(005,011,022,026,029,035): 상승 4화음
            "end" -> doubleArrayOf(783.99, 659.25, 587.33, 523.25)  // 종료령(007,013,018,024,028,031,037): 하강 4화음
            else -> doubleArrayOf(659.25, 523.25, 587.33, 392.00)   // 입실/예비/준비/종료전 안내: 웨스트민스터 4음
        }
    }
}
