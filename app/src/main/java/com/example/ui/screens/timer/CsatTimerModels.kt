package com.example.ui.screens.timer

import com.google.gson.annotations.SerializedName

enum class CsatThemePref(val key: String, val label: String) {
    AUTO("auto", "자동"),
    LIGHT("light", "라이트"),
    DARK("dark", "다크"),
    SEPIA("sepia", "세피아");

    companion object {
        fun fromKey(key: String?): CsatThemePref =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class CsatTimerPhase {
    IDLE,
    RISE,
    HOLD,
    DROP
}

enum class CsatTimetableMode(val key: String, val label: String) {
    ALL("all", "모든 시간표"),
    SELECTED("selected", "선택된 영역 시간표");

    companion object {
        fun fromKey(key: String?): CsatTimetableMode =
            entries.firstOrNull { it.key == key } ?: ALL
    }
}

data class CsatTimetableRow(
    val id: String,
    val period: String,
    val subject: String,
    val event: String,
    val description: String,
    val start: String,
    val end: String,
    val dur: String,
    val bell: String?,
    val startNodeId: String
) {
    val durationSec: Int
        get() {
            val sParts = start.split(":")
            val eParts = end.split(":")
            if (sParts.size == 2 && eParts.size == 2) {
                val sMin = (sParts[0].toIntOrNull() ?: 0) * 60 + (sParts[1].toIntOrNull() ?: 0)
                val eMin = (eParts[0].toIntOrNull() ?: 0) * 60 + (eParts[1].toIntOrNull() ?: 0)
                if (eMin > sMin) return (eMin - sMin) * 60
            }
            return 300
        }
}

data class CsatBellFile(
    val code: String,
    val time: String,
    val label: String,
    val file: String,
    val durSec: Double
)

data class CsatSubjectGroup(
    val id: String,
    val label: String,
    val period: String,
    val coreStageTypes: List<String>
)

data class CsatStageTypeMeta(
    val id: String,
    val label: String
)

data class CsatCueNode(
    val id: String,
    val groupId: String,
    val period: String,
    val subject: String,
    val stageType: String,
    val stageLabel: String,
    val title: String,
    val bellCode: String?,
    val isListening: Boolean = false,
    val defaultTimeSec: Int,
    val isCoreExamStage: Boolean = false,
    val isEndBell: Boolean = false
) {
    val timeStr: String
        get() = CsatSequenceEngine.format24hTime(defaultTimeSec.toDouble())
    val groupLabel: String
        get() = subject.ifBlank { period }
}

data class CsatSequenceConfig(
    @SerializedName("selectedIds")
    val selectedIds: List<String>,
    @SerializedName("intervalSecMap")
    val intervalSecMap: Map<String, Int> = emptyMap(),
    @SerializedName("mutedIds")
    val mutedIds: List<String> = emptyList(),
    @SerializedName("startTimeSec")
    val startTimeSec: Int? = null
)

data class CsatBookmarkFolder(
    val id: String,
    val name: String,
    val createdAt: String = ""
)

data class CsatBookmark(
    val id: String,
    val name: String,
    val folderId: String? = null,
    val createdAt: String = "",
    val config: CsatSequenceConfig
)

data class CsatDiagnostic(
    val level: String, // "warn" | "info"
    val code: String,
    val message: String,
    val actionLabel: String? = null,
    val addIds: List<String> = emptyList()
)

data class CsatSequenceRow(
    val idx: Int,
    val id: String,
    val node: CsatCueNode,
    val nextId: String?,
    val pairKey: String?,
    val baseTimeSec: Int,
    val relOffsetSec: Int,
    val intervalSec: Int,
    val defaultIntervalSec: Int,
    val isMuted: Boolean,
    val bellDurSec: Double,
    val isTruncated: Boolean
) {
    val plannedTimeStr: String
        get() = CsatSequenceEngine.format24hTime((baseTimeSec + relOffsetSec).toDouble())
    val muted: Boolean
        get() = isMuted
}

data class CsatSequenceAnalysis(
    val rows: List<CsatSequenceRow>,
    val totalSec: Int,
    val startTimeSec: Int,
    val endTimeSec: Int,
    val mutedCount: Int,
    val diagnostics: List<CsatDiagnostic>
)

data class CsatPresetStep(
    val name: String,
    val offsetSec: Double,
    val clockSec: Double,
    val stage: String,
    val bellCode: String?,
    val isListening: Boolean,
    val isMuted: Boolean,
    val nodeId: String,
    val subject: String,
    val period: String,
    val stageType: String,
    val durSec: Double
)

data class CsatPreset(
    val name: String,
    val period: String,
    val subject: String,
    val startSec: Int,
    val endSec: Int,
    val totalSec: Int,
    val isCustomSequence: Boolean,
    val steps: List<CsatPresetStep>
)

data class CsatExportSettingsPayload(
    val app: String = "CSAT_BELL_TIMER",
    val version: Int = 3,
    val exportedAt: String = "",
    val customConfig: CsatSequenceConfig,
    val bookmarks: List<CsatBookmark> = emptyList(),
    val bookmarkFolders: List<CsatBookmarkFolder> = emptyList(),
    val themePref: String = "auto",
    val bellVolume: Float = 1f,
    val englishVolume: Float = 1f,
    val keepScreenOn: Boolean = false,
    val mainBellBlurAnim: Boolean = true,
    val prepBellBlurAnim: Boolean = true,
    val examHallSettings: CsatExamHallSettings? = null
)

object CsatEmbeddedData {
    val DEFAULT_SEQUENCE_CONFIG = CsatSequenceConfig(
        selectedIds = listOf(
            "001", "002", "003", "004", "005", "006", "007",
            "008", "009", "010", "011", "012", "013",
            "014", "015", "016", "ENG_1307", "017", "018",
            "019", "020", "021", "022", "023", "024",
            "025", "026", "027", "028",
            "029", "030", "031",
            "032", "033", "034", "035", "036", "037"
        ),
        intervalSecMap = emptyMap(),
        mutedIds = emptyList(),
        startTimeSec = null
    )

    val SUBJECT_GROUPS: List<CsatSubjectGroup> = listOf(
        CsatSubjectGroup("kor", "1교시 국어 영역", "1교시", listOf("prep", "main", "warn", "end")),
        CsatSubjectGroup("math", "2교시 수학 영역", "2교시", listOf("prep", "main", "warn", "end")),
        CsatSubjectGroup("eng", "3교시 영어 영역", "3교시", listOf("prep", "listen", "main", "warn", "end")),
        CsatSubjectGroup("hist", "4교시 한국사 영역", "4교시", listOf("prep", "main", "warn", "end")),
        CsatSubjectGroup("inq1", "4교시 탐구 제1선택", "4교시", listOf("prep", "main", "warn", "end")),
        CsatSubjectGroup("inq2", "4교시 탐구 제2선택", "4교시", listOf("main", "warn", "end")),
        CsatSubjectGroup("lang", "5교시 제2외국어 / 한문", "5교시", listOf("prep", "main", "warn", "end"))
    )

    val STAGE_TYPE_META: List<CsatStageTypeMeta> = listOf(
        CsatStageTypeMeta("entry", "입실 · 감독관"),
        CsatStageTypeMeta("prelim", "예비령"),
        CsatStageTypeMeta("prep", "준비령"),
        CsatStageTypeMeta("listen", "영어 듣기 · 본령"),
        CsatStageTypeMeta("main", "본령"),
        CsatStageTypeMeta("warn", "종료 전 안내"),
        CsatStageTypeMeta("end", "종료령")
    )

    /**
     * 수능 공식 37개 타종 음원 명세 (001 ~ 037)
     * 각 교시 감독관 입실령(001, 008, 014, 019, 032)이 포함되어 번호 밀림 없이 1:1 매칭됩니다.
     */
    val BELLS: List<CsatBellFile> = listOf(
        CsatBellFile("001", "08:05", "1교시 국어 감독관 입실 (입실준비)", "001 0805 1교시 입실준비.m4a", 9.7),
        CsatBellFile("002", "08:10", "1교시 국어 입실 완료 (입실 마감)", "002 0810 1교시 입실완료.m4a", 301.6),
        CsatBellFile("003", "08:25", "1교시 국어 예비령", "003 0825 1교시 예비령.m4a", 52.1),
        CsatBellFile("004", "08:35", "1교시 국어 준비령", "004 0835 1교시 준비령.m4a", 56.7),
        CsatBellFile("005", "08:40", "1교시 국어 본령", "005 0840 1교시 본령.m4a", 7.7),
        CsatBellFile("006", "09:50", "1교시 국어 종료 10분 전", "006 0950 1교시 종료10분전.m4a", 3.9),
        CsatBellFile("007", "10:00", "1교시 국어 종료령", "007 1000 1교시 종료령.m4a", 49.0),

        CsatBellFile("008", "10:15", "2교시 수학 감독관 입실", "008 1015 2교시 입실.m4a", 11.2),
        CsatBellFile("009", "10:20", "2교시 수학 예비령", "009 1020 2교시 예비령.m4a", 61.8),
        CsatBellFile("010", "10:25", "2교시 수학 준비령", "010 1025 2교시 준비령.m4a", 59.6),
        CsatBellFile("011", "10:30", "2교시 수학 본령", "011 1030 2교시 본령.m4a", 7.6),
        CsatBellFile("012", "12:00", "2교시 수학 종료 10분 전", "012 1200 2교시 종료10분전.m4a", 4.0),
        CsatBellFile("013", "12:10", "2교시 수학 종료령", "013 1210 2교시 종료령.m4a", 58.5),

        CsatBellFile("014", "12:55", "3교시 영어 감독관 입실", "014 1255 3교시 입실.m4a", 11.4),
        CsatBellFile("015", "13:00", "3교시 영어 예비령", "015 1300 3교시 예비령.m4a", 69.9),
        CsatBellFile("016", "13:05", "3교시 영어 준비령", "016 1305 3교시 준비령.m4a", 71.8),
        CsatBellFile("017", "14:10", "3교시 영어 종료 10분 전", "017 1410 3교시 종료10분전.m4a", 3.9),
        CsatBellFile("018", "14:20", "3교시 영어 종료령", "018 1420 3교시 종료령.m4a", 49.1),

        CsatBellFile("019", "14:35", "4교시 한국사 감독관 입실", "019 1435 4교시 입실.m4a", 11.5),
        CsatBellFile("020", "14:40", "4교시 한국사 예비령", "020 1440 4교시 한국사 예비령.m4a", 85.4),
        CsatBellFile("021", "14:45", "4교시 한국사 준비령", "021 1445 4교시 한국사 준비령.m4a", 58.7),
        CsatBellFile("022", "14:50", "4교시 한국사 본령", "022 1450 4교시 한국사 본령.m4a", 8.9),
        CsatBellFile("023", "15:15", "4교시 한국사 종료 5분 전", "023 1515 4교시 한국사 종료5분전.m4a", 5.5),
        CsatBellFile("024", "15:20", "4교시 한국사 종료령", "024 1520 4교시 한국사 종료령.m4a", 64.7),

        CsatBellFile("025", "15:30", "4교시 탐구 준비령", "025 1530 4교시 탐구 준비령.m4a", 175.5),
        CsatBellFile("026", "15:35", "4교시 탐구 제1선택 본령", "026 1535 4교시 탐구 첫째본령.m4a", 21.6),
        CsatBellFile("027", "16:00", "4교시 탐구 제1선택 종료 5분 전", "027 1600 4교시 탐구 첫째종료5분전.m4a", 6.1),
        CsatBellFile("028", "16:05", "4교시 탐구 제1선택 종료령", "028 1605 4교시 탐구 첫째종료령.m4a", 101.9),

        CsatBellFile("029", "16:07", "4교시 탐구 제2선택 시작 (본령)", "029 1607 4교시 탐구 둘째본령.m4a", 9.1),
        CsatBellFile("030", "16:32", "4교시 탐구 제2선택 종료 5분 전", "030 1632 4교시 탐구 둘째종료5분전.m4a", 6.1),
        CsatBellFile("031", "16:37", "4교시 탐구 영역 종료령", "031 1637 4교시 탐구 둘째종료령 시험장종료.m4a", 61.7),

        CsatBellFile("032", "16:50", "5교시 제2외국어/한문 감독관 입실", "032 1650 5교시 입실.m4a", 11.2),
        CsatBellFile("033", "16:55", "5교시 제2외국어/한문 예비령", "033 1655 5교시 예비령.m4a", 68.7),
        CsatBellFile("034", "17:00", "5교시 제2외국어/한문 준비령", "034 1700 5교시 준비령.m4a", 46.0),
        CsatBellFile("035", "17:05", "5교시 제2외국어/한문 본령", "035 1705 5교시 본령.m4a", 7.7),
        CsatBellFile("036", "17:35", "5교시 제2외국어/한문 종료 10분 전", "036 1735 5교시 종료10분전.m4a", 3.8),
        CsatBellFile("037", "17:45", "5교시 제2외국어/한문 종료령", "037 1745 5교시 종료령 시험장종료.m4a", 61.6)
    )

    val BELL_BY_CODE: Map<String, CsatBellFile> = BELLS.associateBy { it.code }

    /**
     * 선택 가능한 전체 38개 시점 노드 (37개 타종 + 13:07 영어 듣기평가 시작 시점)
     */
    val CUE_NODES: List<CsatCueNode> = listOf(
        CsatCueNode("001", "kor", "1교시", "감독관 입실", "entry", "감독관 입실", "1교시 국어 감독관 입실 (입실준비)", "001", false, 29100, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("002", "kor", "1교시", "입실 완료", "entry", "입실 완료", "1교시 국어 입실 완료 (입실 마감)", "002", false, 29400, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("003", "kor", "1교시", "국어 영역", "prelim", "예비령", "1교시 국어 예비령", "003", false, 30300, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("004", "kor", "1교시", "국어 영역", "prep", "준비령", "1교시 국어 준비령", "004", false, 30900, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("005", "kor", "1교시", "국어 영역", "main", "본령", "1교시 국어 본령", "005", false, 31200, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("006", "kor", "1교시", "국어 영역", "warn", "종료 10분 전", "1교시 국어 종료 10분 전", "006", false, 35400, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("007", "kor", "1교시", "국어 영역", "end", "종료령", "1교시 국어 종료령", "007", false, 36000, isCoreExamStage = true, isEndBell = true),

        CsatCueNode("008", "math", "2교시", "수학 영역", "entry", "감독관 입실", "2교시 수학 감독관 입실", "008", false, 36900, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("009", "math", "2교시", "수학 영역", "prelim", "예비령", "2교시 수학 예비령", "009", false, 37200, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("010", "math", "2교시", "수학 영역", "prep", "준비령", "2교시 수학 준비령", "010", false, 37500, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("011", "math", "2교시", "수학 영역", "main", "본령", "2교시 수학 본령", "011", false, 37800, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("012", "math", "2교시", "수학 영역", "warn", "종료 10분 전", "2교시 수학 종료 10분 전", "012", false, 43200, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("013", "math", "2교시", "수학 영역", "end", "종료령", "2교시 수학 종료령", "013", false, 43800, isCoreExamStage = true, isEndBell = true),

        CsatCueNode("014", "eng", "3교시", "영어 영역", "entry", "감독관 입실", "3교시 영어 감독관 입실", "014", false, 46500, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("015", "eng", "3교시", "영어 영역", "prelim", "예비령", "3교시 영어 예비령", "015", false, 46800, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("016", "eng", "3교시", "영어 영역", "prep", "준비령", "3교시 영어 준비령", "016", false, 47100, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("ENG_1307", "eng", "3교시", "영어 영역", "listen", "듣기평가 안내방송 및 본령", "3교시 영어 듣기평가 안내방송 및 본령 (13:07 시작 · 별도 타종 없음)", null, true, 47220, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("017", "eng", "3교시", "영어 영역", "warn", "종료 10분 전", "3교시 영어 종료 10분 전", "017", false, 51000, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("018", "eng", "3교시", "영어 영역", "end", "종료령", "3교시 영어 종료령", "018", false, 51600, isCoreExamStage = true, isEndBell = true),

        CsatCueNode("019", "hist", "4교시", "한국사 영역", "entry", "감독관 입실", "4교시 한국사 감독관 입실", "019", false, 52500, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("020", "hist", "4교시", "한국사 영역", "prelim", "예비령", "4교시 한국사 예비령", "020", false, 52800, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("021", "hist", "4교시", "한국사 영역", "prep", "준비령", "4교시 한국사 준비령", "021", false, 53100, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("022", "hist", "4교시", "한국사 영역", "main", "본령", "4교시 한국사 본령", "022", false, 53400, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("023", "hist", "4교시", "한국사 영역", "warn", "종료 5분 전", "4교시 한국사 종료 5분 전", "023", false, 54900, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("024", "hist", "4교시", "한국사 영역", "end", "종료령", "4교시 한국사 종료령", "024", false, 55200, isCoreExamStage = true, isEndBell = true),

        CsatCueNode("025", "inq1", "4교시", "탐구 제1선택", "prep", "탐구 준비령", "4교시 탐구 준비령", "025", false, 55800, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("026", "inq1", "4교시", "탐구 제1선택", "main", "본령 (제1선택)", "4교시 탐구 제1선택 본령", "026", false, 56100, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("027", "inq1", "4교시", "탐구 제1선택", "warn", "종료 5분 전", "4교시 탐구 제1선택 종료 5분 전", "027", false, 57600, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("028", "inq1", "4교시", "탐구 제1선택", "end", "종료령 (제1선택)", "4교시 탐구 제1선택 종료령", "028", false, 57900, isCoreExamStage = true, isEndBell = true),

        CsatCueNode("029", "inq2", "4교시", "탐구 제2선택", "main", "제2선택 시작", "4교시 탐구 제2선택 시작 (본령)", "029", false, 58020, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("030", "inq2", "4교시", "탐구 제2선택", "warn", "종료 5분 전", "4교시 탐구 제2선택 종료 5분 전", "030", false, 59520, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("031", "inq2", "4교시", "탐구 제2선택", "end", "종료령", "4교시 탐구 영역 종료령", "031", false, 59820, isCoreExamStage = true, isEndBell = true),

        CsatCueNode("032", "lang", "5교시", "제2외국어 / 한문", "entry", "감독관 입실", "5교시 제2외국어/한문 감독관 입실", "032", false, 60600, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("033", "lang", "5교시", "제2외국어 / 한문", "prelim", "예비령", "5교시 제2외국어/한문 예비령", "033", false, 60900, isCoreExamStage = false, isEndBell = false),
        CsatCueNode("034", "lang", "5교시", "제2외국어 / 한문", "prep", "준비령", "5교시 제2외국어/한문 준비령", "034", false, 61200, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("035", "lang", "5교시", "제2외국어 / 한문", "main", "본령", "5교시 제2외국어/한문 본령", "035", false, 61500, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("036", "lang", "5교시", "제2외국어 / 한문", "warn", "종료 10분 전", "5교시 제2외국어/한문 종료 10분 전", "036", false, 63300, isCoreExamStage = true, isEndBell = false),
        CsatCueNode("037", "lang", "5교시", "제2외국어 / 한문", "end", "종료령", "5교시 제2외국어/한문 종료령", "037", false, 63900, isCoreExamStage = true, isEndBell = true)
    )

    val CUE_NODE_BY_ID: Map<String, CsatCueNode> = CUE_NODES.associateBy { it.id }

    /**
     * 대학수학능력시험 전체 시간표 (38구간 — 모든 구간이 CUE_NODES의 startNodeId와 정확히 1:1 대응)
     */
    val FULL_TIMETABLE: List<CsatTimetableRow> = listOf(
        CsatTimetableRow("entry_1", "-", "감독관 입실", "감독관 입실", "감독관 입실 및 시험실 준비 (001 타종)", "08:05", "08:10", "5분", "001", "001"),
        CsatTimetableRow("proctor_1", "-", "입실 완료", "입실 완료", "수험생 입실 마감 (002 타종)", "08:10", "08:25", "15분", "002", "002"),
        CsatTimetableRow("p1_prelim", "1교시", "국어 영역", "예비령", "답안지 배부 및 인적 사항 기재 (003 타종)", "08:25", "08:35", "10분", "003", "003"),
        CsatTimetableRow("p1_prep", "1교시", "국어 영역", "준비령", "국어 문제지 배부 및 확인 (004 타종)", "08:35", "08:40", "5분", "004", "004"),
        CsatTimetableRow("p1_main", "1교시", "국어 영역", "본령", "국어 시험 시작 (005 타종)", "08:40", "09:50", "70분", "005", "005"),
        CsatTimetableRow("p1_warn10", "1교시", "국어 영역", "종료 10분 전", "국어 종료 10분 전 안내 (006 타종)", "09:50", "10:00", "10분", "006", "006"),
        CsatTimetableRow("p1_end", "1교시", "국어 영역", "종료령", "국어 시험 종료 및 휴식 (007 타종)", "10:00", "10:15", "15분", "007", "007"),

        CsatTimetableRow("p2_proctor", "2교시", "수학 영역", "감독관 입실", "감독관 입실 및 시험 준비 (008 타종)", "10:15", "10:20", "5분", "008", "008"),
        CsatTimetableRow("p2_prelim", "2교시", "수학 영역", "예비령", "답안지 배부 및 인적 사항 기재 (009 타종)", "10:20", "10:25", "5분", "009", "009"),
        CsatTimetableRow("p2_prep", "2교시", "수학 영역", "준비령", "수학 문제지 배부 및 확인 (010 타종)", "10:25", "10:30", "5분", "010", "010"),
        CsatTimetableRow("p2_main", "2교시", "수학 영역", "본령", "수학 시험 시작 (011 타종)", "10:30", "12:00", "90분", "011", "011"),
        CsatTimetableRow("p2_warn10", "2교시", "수학 영역", "종료 10분 전", "수학 종료 10분 전 안내 (012 타종)", "12:00", "12:10", "10분", "012", "012"),
        CsatTimetableRow("p2_end", "2교시", "수학 영역", "종료령", "수학 시험 종료 및 점심시간 (013 타종)", "12:10", "12:55", "45분", "013", "013"),

        CsatTimetableRow("p3_proctor", "3교시", "영어 영역", "감독관 입실", "감독관 입실 및 시험 준비 (014 타종)", "12:55", "13:00", "5분", "014", "014"),
        CsatTimetableRow("p3_prelim", "3교시", "영어 영역", "예비령", "답안지 배부 및 인적 사항 기재 (015 타종)", "13:00", "13:05", "5분", "015", "015"),
        CsatTimetableRow("p3_prep", "3교시", "영어 영역", "준비령", "영어 문제지 배부 및 확인 (016 타종)", "13:05", "13:07", "2분", "016", "016"),
        CsatTimetableRow("p3_main", "3교시", "영어 영역", "듣기평가 안내방송 및 본령", "영어 듣기평가 안내방송 및 본령 (별도 타종 없음)", "13:07", "14:10", "63분", null, "ENG_1307"),
        CsatTimetableRow("p3_warn10", "3교시", "영어 영역", "종료 10분 전", "영어 종료 10분 전 안내 (017 타종)", "14:10", "14:20", "10분", "017", "017"),
        CsatTimetableRow("p3_end", "3교시", "영어 영역", "종료령", "영어 시험 종료 및 휴식 (018 타종)", "14:20", "14:35", "15분", "018", "018"),

        CsatTimetableRow("p4_proctor", "4교시", "한국사 영역", "감독관 입실", "감독관 입실 및 시험 준비 (019 타종)", "14:35", "14:40", "5분", "019", "019"),
        CsatTimetableRow("p4_hist_prelim", "4교시", "한국사 영역", "예비령", "한국사 답안지 배부 및 인적 사항 기재 (020 타종)", "14:40", "14:45", "5분", "020", "020"),
        CsatTimetableRow("p4_hist_prep", "4교시", "한국사 영역", "준비령", "한국사 문제지 배부 및 확인 (021 타종)", "14:45", "14:50", "5분", "021", "021"),
        CsatTimetableRow("p4_hist_main", "4교시", "한국사 영역", "본령", "한국사 시험 시작 (022 타종)", "14:50", "15:15", "25분", "022", "022"),
        CsatTimetableRow("p4_hist_warn5", "4교시", "한국사 영역", "종료 5분 전", "한국사 종료 5분 전 안내 (023 타종)", "15:15", "15:20", "5분", "023", "023"),
        CsatTimetableRow("p4_hist_end", "4교시", "한국사 영역", "종료령", "한국사 시험 종료 및 문답지 교체 (024 타종)", "15:20", "15:30", "10분", "024", "024"),

        CsatTimetableRow("p4_inq_prep", "4교시", "탐구 제1선택", "탐구 준비령", "탐구 문제지 확인 및 시험 준비 (025 타종)", "15:30", "15:35", "5분", "025", "025"),
        CsatTimetableRow("p4_inq1_main", "4교시", "탐구 제1선택", "본령 (제1선택)", "탐구 제1선택 과목 시험 시작 (026 타종)", "15:35", "16:00", "25분", "026", "026"),
        CsatTimetableRow("p4_inq1_warn5", "4교시", "탐구 제1선택", "종료 5분 전", "탐구 제1선택 종료 5분 전 안내 (027 타종)", "16:00", "16:05", "5분", "027", "027"),
        CsatTimetableRow("p4_inq1_end", "4교시", "탐구 제1선택", "종료령 (제1선택)", "탐구 제1선택 종료 및 문제지 회수 (028 타종)", "16:05", "16:07", "2분", "028", "028"),

        CsatTimetableRow("p4_inq2_main", "4교시", "탐구 제2선택", "제2선택 시작", "탐구 제2선택 과목 시험 시작 (029 타종)", "16:07", "16:32", "25분", "029", "029"),
        CsatTimetableRow("p4_inq2_warn5", "4교시", "탐구 제2선택", "종료 5분 전", "탐구 제2선택 종료 5분 전 안내 (030 타종)", "16:32", "16:37", "5분", "030", "030"),
        CsatTimetableRow("p4_inq2_end", "4교시", "탐구 제2선택", "종료령", "탐구 영역 시험 종료 및 휴식 (031 타종)", "16:37", "16:50", "13분", "031", "031"),

        CsatTimetableRow("p5_proctor", "5교시", "제2외국어 / 한문", "감독관 입실", "감독관 입실 및 시험 준비 (032 타종)", "16:50", "16:55", "5분", "032", "032"),
        CsatTimetableRow("p5_prelim", "5교시", "제2외국어 / 한문", "예비령", "답안지 배부 및 인적 사항 기재 (033 타종)", "16:55", "17:00", "5분", "033", "033"),
        CsatTimetableRow("p5_prep", "5교시", "제2외국어 / 한문", "준비령", "제2외국어/한문 문제지 배부 및 확인 (034 타종)", "17:00", "17:05", "5분", "034", "034"),
        CsatTimetableRow("p5_main", "5교시", "제2외국어 / 한문", "본령", "제2외국어/한문 시험 시작 (035 타종)", "17:05", "17:35", "30분", "035", "035"),
        CsatTimetableRow("p5_warn10", "5교시", "제2외국어 / 한문", "종료 10분 전", "제2외국어/한문 종료 10분 전 안내 (036 타종)", "17:35", "17:45", "10분", "036", "036"),
        CsatTimetableRow("p5_end", "5교시", "제2외국어 / 한문", "종료령", "제2외국어/한문 및 전체 시험 종료 (037 타종)", "17:45", "17:50", "5분", "037", "037")
    )

    val TIMETABLE_BY_NODE_ID: Map<String, CsatTimetableRow> = FULL_TIMETABLE.associateBy { it.startNodeId }
}

object CsatPrefsStorage {
    private val gson = com.google.gson.Gson()

    fun loadCustomConfig(context: android.content.Context): CsatSequenceConfig {
        val prefs = context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString("customConfig", null)
        val parsed = runCatching {
            if (!raw.isNullOrBlank()) gson.fromJson(raw, CsatSequenceConfig::class.java) else null
        }.getOrNull()
        return CsatSequenceEngine.validateConfig(parsed ?: CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)
    }

    fun loadBookmarks(context: android.content.Context): List<CsatBookmark> {
        val prefs = context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString("bookmarks", null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val type = object : com.google.gson.reflect.TypeToken<List<CsatBookmark>>() {}.type
            val list = gson.fromJson<List<CsatBookmark>>(raw, type) ?: emptyList()
            list.filterNotNull().map { bm -> bm.copy(config = CsatSequenceEngine.validateConfig(bm.config)) }
        }.getOrDefault(emptyList())
    }

    fun saveBookmarks(context: android.content.Context, bookmarks: List<CsatBookmark>) {
        val prefs = context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("bookmarks", gson.toJson(bookmarks)).apply()
    }

    fun loadBookmarkFolders(context: android.content.Context): List<CsatBookmarkFolder> {
        val prefs = context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString("bookmarkFolders", null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val type = object : com.google.gson.reflect.TypeToken<List<CsatBookmarkFolder>>() {}.type
            val list = gson.fromJson<List<CsatBookmarkFolder>>(raw, type) ?: emptyList()
            list.filterNotNull()
        }.getOrDefault(emptyList())
    }

    fun saveBookmarkFolders(context: android.content.Context, folders: List<CsatBookmarkFolder>) {
        val prefs = context.getSharedPreferences(CsatTimerViewModel.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("bookmarkFolders", gson.toJson(folders)).apply()
    }
}

