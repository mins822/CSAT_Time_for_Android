package com.example.ui.screens.timer

import com.example.utils.AppLocale
import com.google.gson.annotations.SerializedName
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class CsatExamHallSettings(
    @SerializedName("enabled")
    val enabled: Boolean = false,
    @SerializedName("mySeatCol")
    val mySeatCol: Int = 1, // 0..3 -> 기본 2열
    @SerializedName("mySeatRow")
    val mySeatRow: Int = 3, // 0..6 -> 기본 4행 (2-4)
    @SerializedName("volume")
    val volume: Int = 70, // 0..100 (%)
    @SerializedName("studentCount")
    val studentCount: Int = 28, // 1..28 (명)
    @SerializedName("skillMean")
    val skillMean: Float = 0.50f, // 0.00..1.00
    @SerializedName("skillStd")
    val skillStd: Float = 0.15f, // 0.00..0.35
    @SerializedName("standaloneSpeed")
    val standaloneSpeed: Int = 1, // 1..30 (배속)
    @SerializedName("ambientAir")
    val ambientAir: Boolean = true,
    @SerializedName("seed")
    val seed: Int = 2027
) {
    fun normalized(): CsatExamHallSettings = CsatExamHallSettings(
        enabled = enabled,
        mySeatCol = mySeatCol.coerceIn(0, 3),
        mySeatRow = mySeatRow.coerceIn(0, 6),
        volume = volume.coerceIn(0, 100),
        studentCount = studentCount.coerceIn(1, 28),
        skillMean = ((skillMean.coerceIn(0f, 1f) * 100f).roundToInt() / 100f),
        skillStd = ((skillStd.coerceIn(0f, 0.35f) * 100f).roundToInt() / 100f),
        standaloneSpeed = standaloneSpeed.coerceIn(1, 30),
        ambientAir = ambientAir,
        seed = abs(seed).coerceIn(1, 9_999_999)
    )
}

enum class CsatExamHallSyncPhase {
    IDLE,
    PREPARE,
    MAIN,
    QUIET
}

data class CsatExamHallSeatFeedback(
    val seatIndex: Int, // 0..27
    val category: String, // "turn" | "write"
    val label: String,
    val triggeredAtMs: Long
)

data class CsatExamHallRuntimeState(
    val subjectKey: String = "kor",
    val syncPhase: CsatExamHallSyncPhase = CsatExamHallSyncPhase.IDLE,
    val syncElapsedSec: Double = 0.0,
    val prepareWindowStartSec: Double = 0.0,
    val prepareWindowEndSec: Double = 0.0,
    val standaloneRunning: Boolean = false,
    val standaloneElapsedSec: Double = 0.0,
    val lastSeatFeedback: CsatExamHallSeatFeedback? = null,
    val activeSeatPulses: Map<Int, String> = emptyMap() // seatIndex -> "turn" | "write"
)

data class CsatExamHallSegment(
    val startQ: Int,
    val endQ: Int,
    val readingMin: Double,
    val solveMedMin: Double,
    val isKiller: Boolean = false,
    val isFixedListening: Boolean = false
)

data class CsatExamHallSubjectMeta(
    val key: String,
    val label: String,
    val shortLabel: String,
    val durationMin: Int,
    val questions: Int,
    val k: Double,
    val wr: Double,
    val ul: Double,
    val er: Double,
    val mk: Double,
    val leaves: Int,
    val bounds: IntArray,
    val segments: List<CsatExamHallSegment>,
    val orders: List<List<IntRange>>,
    val orderWeights: DoubleArray,
    val skimProb: Double = 0.0,
    val fixedListening: Triple<Int, Int, Double>? = null,
    val aheadDuringListening: Boolean = false
)

data class CsatExamHallEvent(
    val timeSec: Double,
    val seatIndex: Int,
    val kind: String, // "turn" | "flip" | "scratch" | "line" | "click" | "mark" | "erase" | "crumb" | "sniff"
    val count: Int = 1,
    val velocity: Float = 1f
)

data class CsatExamHallSchedule(
    val subjectKey: String,
    val durationMin: Int,
    val otherSeats: List<Int>,
    val events: List<CsatExamHallEvent>,
    val turnDensityPerMin: IntArray,
    val writeDensityPerMin: IntArray,
    val totalTurns: Int,
    val turnsPerStudent: Double
) {
    companion object {
        val EMPTY = CsatExamHallSchedule(
            subjectKey = "",
            durationMin = 80,
            otherSeats = emptyList(),
            events = emptyList(),
            turnDensityPerMin = IntArray(0),
            writeDensityPerMin = IntArray(0),
            totalTurns = 0,
            turnsPerStudent = 0.0
        )
    }
}

data class CsatExamHallPrepareSchedule(
    val events: List<CsatExamHallEvent>,
    val windowStartSec: Double,
    val windowEndSec: Double
)

data class CsatExamHallSyncTarget(
    val subjectKey: String,
    val phase: CsatExamHallSyncPhase,
    val blockKey: String,
    val elapsedSec: Double,
    val blockDurSec: Double
)

/**
 * 수능 시험장 백색소음 확률 시뮬레이션 및 타이머 단계 자동 연동 엔진.
 * 웹 레퍼런스(로그정규 풀이시간 × 실력 분포, 준비령 파본검사, 본령·종료전 연속 블록 매칭)와 1:1 동일하게 동작합니다.
 */
object CsatExamHallSimulation {

    // 최상의 상태로 보정된 고정 음향 프리셋 값 (UI 슬라이더 미노출)
    const val OPTIMAL_PAPER_GSM = 70.0
    const val OPTIMAL_PAPER_BODY = 0.0
    const val OPTIMAL_LOW_BOOST = 0.0
    const val OPTIMAL_DIST_ATTEN = 0.6
    const val OPTIMAL_PENCIL_GAIN = 0.075f
    const val OPTIMAL_TURN_LENGTH = 1.0f
    const val OPTIMAL_ERASER_GAIN = 0.08f

    val SUBJECTS: Map<String, CsatExamHallSubjectMeta> = mapOf(
        "kor" to CsatExamHallSubjectMeta(
            key = "kor",
            label = "국어 영역 (80분 · 45문항)",
            shortLabel = "국어 · 80분",
            durationMin = 80,
            questions = 45,
            k = 0.55,
            wr = 0.0,
            ul = 2.0,
            er = 0.15,
            mk = 0.85,
            leaves = 15,
            bounds = intArrayOf(3, 6, 9, 12, 17, 21, 25, 29, 32, 34, 37, 40, 42, 44, 45),
            segments = listOf(
                CsatExamHallSegment(1, 3, 2.4, 0.9),
                CsatExamHallSegment(4, 6, 2.6, 0.9),
                CsatExamHallSegment(7, 9, 2.6, 0.95),
                CsatExamHallSegment(10, 13, 2.6, 1.0),
                CsatExamHallSegment(14, 17, 2.6, 1.15, isKiller = true),
                CsatExamHallSegment(18, 21, 2.0, 0.85),
                CsatExamHallSegment(22, 25, 2.2, 0.9),
                CsatExamHallSegment(26, 29, 2.2, 0.9),
                CsatExamHallSegment(30, 34, 2.4, 1.05, isKiller = true),
                CsatExamHallSegment(35, 37, 1.6, 0.85),
                CsatExamHallSegment(38, 40, 1.8, 0.9),
                CsatExamHallSegment(41, 45, 1.8, 0.9)
            ),
            orders = listOf(
                listOf(35..45, 1..17, 18..34),
                listOf(1..17, 18..34, 35..45)
            ),
            orderWeights = doubleArrayOf(0.55, 0.45),
            skimProb = 0.0
        ),
        "math" to CsatExamHallSubjectMeta(
            key = "math",
            label = "수학 영역 (100분 · 30문항)",
            shortLabel = "수학 · 100분",
            durationMin = 100,
            questions = 30,
            k = 1.1,
            wr = 14.0,
            ul = 1.0,
            er = 0.5,
            mk = 0.55,
            leaves = 8,
            bounds = intArrayOf(4, 8, 12, 15, 19, 22, 26, 30),
            segments = listOf(
                CsatExamHallSegment(1, 2, 0.0, 0.5),
                CsatExamHallSegment(3, 8, 0.0, 0.85),
                CsatExamHallSegment(9, 12, 0.0, 1.6),
                CsatExamHallSegment(13, 13, 0.0, 3.0),
                CsatExamHallSegment(14, 14, 0.0, 4.0),
                CsatExamHallSegment(15, 15, 0.0, 6.0, isKiller = true),
                CsatExamHallSegment(16, 18, 0.0, 2.3),
                CsatExamHallSegment(19, 19, 0.0, 3.2),
                CsatExamHallSegment(20, 20, 0.0, 4.2),
                CsatExamHallSegment(21, 21, 0.0, 9.0, isKiller = true),
                CsatExamHallSegment(22, 22, 0.0, 12.0, isKiller = true),
                CsatExamHallSegment(23, 26, 0.0, 2.4),
                CsatExamHallSegment(27, 27, 0.0, 4.2),
                CsatExamHallSegment(28, 28, 0.0, 7.5, isKiller = true),
                CsatExamHallSegment(29, 29, 0.0, 7.0, isKiller = true),
                CsatExamHallSegment(30, 30, 0.0, 9.0, isKiller = true)
            ),
            orders = listOf(listOf(1..30)),
            orderWeights = doubleArrayOf(1.0),
            skimProb = 0.4
        ),
        "eng" to CsatExamHallSubjectMeta(
            key = "eng",
            label = "영어 영역 (70분 · 45문항)",
            shortLabel = "영어 · 70분",
            durationMin = 70,
            questions = 45,
            k = 0.9,
            wr = 3.0,
            ul = 1.3,
            er = 0.1,
            mk = 0.8,
            leaves = 8,
            bounds = intArrayOf(6, 12, 17, 24, 31, 37, 42, 45),
            segments = listOf(
                CsatExamHallSegment(18, 24, 0.0, 0.7),
                CsatExamHallSegment(25, 28, 0.0, 1.3),
                CsatExamHallSegment(29, 30, 0.0, 1.9),
                CsatExamHallSegment(31, 32, 0.0, 2.0),
                CsatExamHallSegment(33, 34, 0.0, 3.0, isKiller = true),
                CsatExamHallSegment(35, 37, 0.0, 1.8),
                CsatExamHallSegment(38, 40, 0.0, 1.7),
                CsatExamHallSegment(41, 42, 0.0, 2.9),
                CsatExamHallSegment(43, 45, 0.0, 1.9)
            ),
            orders = listOf(listOf(1..45)),
            orderWeights = doubleArrayOf(1.0),
            skimProb = 0.0,
            fixedListening = Triple(1, 17, 1.47),
            aheadDuringListening = true
        ),
        "his" to CsatExamHallSubjectMeta(
            key = "his",
            label = "한국사 영역 (30분 · 20문항)",
            shortLabel = "한국사 · 30분",
            durationMin = 30,
            questions = 20,
            k = 0.8,
            wr = 3.0,
            ul = 0.6,
            er = 0.05,
            mk = 0.9,
            leaves = 4,
            bounds = intArrayOf(5, 10, 15, 20),
            segments = listOf(
                CsatExamHallSegment(1, 10, 0.0, 0.35),
                CsatExamHallSegment(11, 20, 0.0, 0.5)
            ),
            orders = listOf(listOf(1..20)),
            orderWeights = doubleArrayOf(1.0),
            skimProb = 0.0
        ),
        "inq" to CsatExamHallSubjectMeta(
            key = "inq",
            label = "탐구 영역 (30분 · 20문항)",
            shortLabel = "탐구 · 30분",
            durationMin = 30,
            questions = 20,
            k = 0.9,
            wr = 8.0,
            ul = 0.8,
            er = 0.25,
            mk = 0.8,
            leaves = 4,
            bounds = intArrayOf(5, 10, 15, 20),
            segments = listOf(
                CsatExamHallSegment(1, 10, 0.0, 0.9),
                CsatExamHallSegment(11, 15, 0.0, 1.5),
                CsatExamHallSegment(16, 18, 0.0, 2.2),
                CsatExamHallSegment(19, 20, 0.0, 3.0, isKiller = true)
            ),
            orders = listOf(listOf(1..20)),
            orderWeights = doubleArrayOf(1.0),
            skimProb = 0.0
        ),
        "lang2" to CsatExamHallSubjectMeta(
            key = "lang2",
            label = "제2외국어/한문 (40분 · 30문항)",
            shortLabel = "제2외국어 · 40분",
            durationMin = 40,
            questions = 30,
            k = 0.85,
            wr = 2.0,
            ul = 0.9,
            er = 0.08,
            mk = 0.88,
            leaves = 4,
            bounds = intArrayOf(8, 16, 24, 30),
            segments = listOf(
                CsatExamHallSegment(1, 10, 0.0, 0.7),
                CsatExamHallSegment(11, 20, 0.0, 1.0),
                CsatExamHallSegment(21, 30, 0.0, 1.25)
            ),
            orders = listOf(listOf(1..30)),
            orderWeights = doubleArrayOf(1.0),
            skimProb = 0.0
        )
    )

    fun formatSkillLabel(v: Float, isKorean: Boolean = AppLocale.isSystemKorean()): String = if (isKorean) {
        when {
            v < 0.20f -> "하"
            v < 0.45f -> "중하"
            v < 0.65f -> "중"
            v < 0.85f -> "상"
            else -> "최상위"
        }
    } else {
        when {
            v < 0.20f -> "Low"
            v < 0.45f -> "Mid-Low"
            v < 0.65f -> "Avg"
            v < 0.85f -> "High"
            else -> "Top"
        }
    }

    fun formatSecClock(sec: Double): String {
        val total = max(0, floor(sec).toInt())
        val mm = total / 60
        val ss = total % 60
        return String.format(Locale.US, "%02d:%02d", mm, ss)
    }

    fun eventCategoryAndLabel(kind: String, isKorean: Boolean = AppLocale.isSystemKorean()): Pair<String, String> = if (isKorean) {
        when (kind) {
            "turn" -> "turn" to "시험지 넘김"
            "flip" -> "turn" to "시험지 훑기"
            "scratch" -> "write" to "샤프 필기"
            "line" -> "write" to "밑줄 긋기"
            "click" -> "write" to "샤프 노크"
            "mark" -> "write" to "답안 마킹"
            "erase" -> "write" to "지우개 사용"
            "crumb" -> "write" to "지우개 정리"
            else -> "write" to "숨소리"
        }
    } else {
        when (kind) {
            "turn" -> "turn" to "Page turn"
            "flip" -> "turn" to "Page flip"
            "scratch" -> "write" to "Writing"
            "line" -> "write" to "Underlining"
            "click" -> "write" to "Pencil click"
            "mark" -> "write" to "OMR marking"
            "erase" -> "write" to "Erasing"
            "crumb" -> "write" to "Brushing desk"
            else -> "write" to "Breathing"
        }
    }

    internal fun mulberry32(seed: Int): () -> Double {
        var st = seed
        return {
            st += 0x6D2B79F5
            var t = (st xor (st ushr 15)) * (1 or st)
            t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
            ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
        }
    }

    private fun randn(r: () -> Double): Double {
        val u1 = (1.0 - r()).coerceAtLeast(1e-12)
        val u2 = r()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    private fun lognorm(r: () -> Double, med: Double, s: Double): Double =
        med * exp(s * randn(r))

    private fun expo(r: () -> Double, rate: Double): Double =
        -ln((1.0 - r()).coerceAtLeast(1e-12)) / rate

    fun getOtherSeats(count: Int, mySeatCol: Int, mySeatRow: Int, seed: Int): List<Int> {
        val myIdx = mySeatRow.coerceIn(0, 6) * 4 + mySeatCol.coerceIn(0, 3)
        val all = MutableList(27) { idx -> if (idx < myIdx) idx else idx + 1 }
        val r = mulberry32(seed + 99)
        for (i in all.lastIndex downTo 1) {
            val j = floor(r() * (i + 1)).toInt().coerceIn(0, i)
            val tmp = all[i]
            all[i] = all[j]
            all[j] = tmp
        }
        val targetOthers = (count.coerceIn(1, 28) - 1).coerceAtLeast(0)
        return all.take(targetOthers)
    }

    private fun simulateStudent(
        subj: CsatExamHallSubjectMeta,
        skillL: Double,
        r: () -> Double,
        seatIdx: Int,
        outEvents: MutableList<CsatExamHallEvent>,
        usesUnderline: Boolean
    ) {
        val hab = lognorm(r, 1.0, 0.15)
        val wh = lognorm(r, 1.0, 0.3)
        val tEnd = subj.durationMin - 2.2

        fun leafOf(qNum: Int): Int {
            val idx = subj.bounds.indexOfFirst { qNum <= it }
            return if (idx >= 0) idx + 1 else subj.bounds.size
        }

        fun add(tMin: Double, kind: String, count: Int = 1, vel: Double = 1.0) {
            outEvents.add(
                CsatExamHallEvent(
                    timeSec = tMin * 60.0,
                    seatIndex = seatIdx,
                    kind = kind,
                    count = count,
                    velocity = vel.toFloat()
                )
            )
        }

        if ((subj.er > 0.0 || subj.wr > 0.0) && r() < (subj.er * 0.65).coerceIn(0.04, 0.35)) {
            val x = subj.durationMin * 0.10 + r() * (subj.durationMin - 2.2 - subj.durationMin * 0.10)
            add(x, "erase", 1 + floor(r() * 2.0).toInt(), 0.8 + 0.4 * r())
            if (r() < 0.65) {
                add(x + (2.2 + r() * 1.6) / 60.0, "crumb", 1, 0.8 + 0.4 * r())
            }
        }

        var curLeaf = 0
        var t = (0.3 + 3.7 * r()) / 60.0
        var first = true

        if (subj.skimProb > 0.0 && r() < subj.skimProb * (0.4 + 0.6 * skillL)) {
            val n = 2 + floor(r() * 3.0).toInt()
            val d = 0.15 + r() * 0.3
            add(t, "turn")
            curLeaf = 1
            first = false
            add(t + 0.04 + r() * 0.06, "flip", n)
            add(t + d * 0.6, "flip", n)
            t += d
        }

        val f = exp(-subj.k * (skillL - 0.5))
        val sd = 0.28 + 0.22 * (1.0 - skillL)
        val items = mutableListOf<CsatExamHallSegment>()
        val chosenOrder = if (r() < subj.orderWeights[0]) {
            subj.orders[0]
        } else {
            subj.orders.getOrElse(1) { subj.orders[0] }
        }
        for (range in chosenOrder) {
            for (sg in subj.segments) {
                if (sg.startQ >= range.first && sg.endQ <= range.last) {
                    items.add(sg)
                }
            }
        }
        subj.fixedListening?.let { (fqStart, fqEnd, fqMed) ->
            items.add(
                0,
                CsatExamHallSegment(
                    startQ = fqStart,
                    endQ = fqEnd,
                    readingMin = 0.0,
                    solveMedMin = fqMed,
                    isKiller = false,
                    isFixedListening = true
                )
            )
        }

        var rush = false
        for (sg in items) {
            for (n in sg.startQ..sg.endQ) {
                val lf = leafOf(n)
                var d = if (sg.isFixedListening) {
                    lognorm(r, sg.solveMedMin, 0.04)
                } else {
                    var base = lognorm(
                        r,
                        sg.solveMedMin * hab * exp(-subj.k * (skillL - 0.5) * (if (sg.isKiller) 0.5 else 1.0)),
                        sd
                    )
                    if (sg.isKiller && r() < max(0.0, (0.5 - skillL) * 1.6)) {
                        base = 0.15 + 0.3 * r()
                    }
                    if (n == sg.startQ && sg.readingMin > 0.0) {
                        base += sg.readingMin * f * lognorm(r, 1.0, 0.2)
                    }
                    base
                }
                if (!sg.isFixedListening && (rush || t + d > tEnd)) {
                    rush = true
                    d = 0.1 + 0.25 * r()
                }
                if (lf != curLeaf) {
                    val dl = abs(lf - curLeaf)
                    add(if (first) t else max(0.0, t - 0.02), if (dl > 1) "flip" else "turn", dl)
                    curLeaf = lf
                }
                first = false
                val e = t + d
                val rw = when {
                    sg.isFixedListening -> 0.0
                    n == sg.startQ && sg.readingMin > 0.0 -> min(d * 0.8, sg.readingMin * f + 0.3)
                    else -> min(d * (if (subj.fixedListening != null) 0.5 else 0.4), 0.5)
                }
                if (usesUnderline && subj.ul > 0.0) {
                    var x = t + 0.03 + expo(r, subj.ul * wh)
                    while (x < t + rw) {
                        add(x, "line", 1 + floor(r() * 3.0).toInt(), 0.7 + 0.6 * r())
                        x += expo(r, subj.ul * wh)
                    }
                }
                val rate = (subj.wr * wh * (if (sg.isKiller) 1.4 else 1.0)) /
                    (if (subj.fixedListening != null && sg.isFixedListening) 3.0 else 1.0)
                if (rate > 0.0) {
                    var x = t + 0.05 + expo(r, rate)
                    while (x < e - 0.05) {
                        add(x, "scratch", 0, 0.6 + 0.8 * r())
                        x += expo(r, rate)
                    }
                }
                if (!sg.isFixedListening && subj.er > 0.0 && d >= 0.45) {
                    val eraseProb = (subj.er * (if (sg.isKiller) 0.22 else 0.09)).coerceIn(0.0, 0.18)
                    if (r() < eraseProb) {
                        val eraseTime = (t + d * (0.35 + 0.45 * r())).coerceAtMost(e - 0.04)
                        add(eraseTime, "erase", 1 + if (sg.isKiller && r() < 0.45) 1 else 0, 0.8 + 0.35 * r())
                        if (r() < 0.55) {
                            add((eraseTime + (2.0 + r() * 1.5) / 60.0).coerceAtMost(e - 0.01), "crumb", 1, 0.75 + 0.35 * r())
                        }
                    }
                }
                run {
                    var x = t + expo(r, 0.5)
                    while (x < e) {
                        add(x, "click")
                        x += expo(r, 0.5)
                    }
                }
                run {
                    var x = t + expo(r, 0.12)
                    while (x < e) {
                        add(x, "sniff")
                        x += expo(r, 0.12)
                    }
                }
                if (r() < subj.mk) {
                    add(max(0.0, e - 0.03), "mark")
                }
                t = e
            }
        }

        if (subj.aheadDuringListening && r() < 0.15 + 0.3 * skillL) {
            val x = 3.0 + r() * 17.0
            val n = 2 + floor(r() * 2.0).toInt()
            add(x, "flip", n)
            add(x + 0.3 + r() * 1.2, "flip", n)
        }
        if (t < tEnd && r() < (0.1 + 0.4 * skillL).coerceIn(0.0, 0.5)) {
            val q = max(1, (0.6 + 1.4 * skillL + 0.5 * randn(r)).roundToInt())
            for (i in 0 until q) {
                val x = t + r() * (tEnd - t)
                add(x, "flip", 1 + floor(r() * 3.0).toInt())
                if (subj.wr > 0.0) {
                    add(x + 0.1 + r() * 0.4, "scratch", 0, 1.0)
                }
            }
        }
        val q = floor(4.0 + r() * 7.0).toInt()
        for (i in 0 until q) {
            add(tEnd + 0.05 + r() * (subj.durationMin - tEnd - 0.3), "mark")
        }
    }

    fun buildMainSchedule(subjKey: String, rawSettings: CsatExamHallSettings): CsatExamHallSchedule {
        val settings = rawSettings.normalized()
        val subj = SUBJECTS[subjKey] ?: SUBJECTS.getValue("kor")
        val otherSeats = getOtherSeats(settings.studentCount, settings.mySeatCol, settings.mySeatRow, settings.seed)
        val mCount = otherSeats.size
        val r = mulberry32(settings.seed)
        val events = ArrayList<CsatExamHallEvent>(mCount * 140)

        if (mCount > 0) {
            val nu = ((2.0 / 3.0 + r() / 12.0) * mCount).roundToInt()
            val ids = IntArray(mCount) { it }
            for (i in mCount - 1 downTo 1) {
                val j = floor(r() * (i + 1)).toInt().coerceIn(0, i)
                val tmp = ids[i]
                ids[i] = ids[j]
                ids[j] = tmp
            }
            val ulSet = HashSet<Int>(nu)
            for (i in 0 until min(nu, mCount)) {
                ulSet.add(ids[i])
            }
            for (i in 0 until mCount) {
                val skillL = (settings.skillMean + settings.skillStd * randn(r)).coerceIn(0.0, 1.0)
                simulateStudent(subj, skillL, r, otherSeats[i], events, i in ulSet)
            }
        }

        val durationMin = subj.durationMin
        // 종료 10분 전~종료 5분 전(5분간) 시험지 검토 구간: 전체 기준 빈도의 약 1.5~2배(목표 1.75배)로 시험지 넘김 빈도 상승
        val reviewStartMin = max(0, durationMin - 10)
        val reviewEndMin = max(reviewStartMin, durationMin - 5)
        val reviewWindowMin = reviewEndMin - reviewStartMin
        if (mCount > 0 && reviewWindowMin > 0) {
            val reviewStartSec = reviewStartMin * 60.0
            val reviewEndSec = reviewEndMin * 60.0
            var baseTurnCount = 0
            var windowTurnsBefore = 0
            for (ev in events) {
                if (ev.kind == "turn" || ev.kind == "flip") {
                    baseTurnCount++
                    if (ev.timeSec >= reviewStartSec && ev.timeSec < reviewEndSec) {
                        windowTurnsBefore++
                    }
                }
            }
            val nonWindowMin = (durationMin - reviewWindowMin).coerceAtLeast(1)
            val nonWindowTurns = (baseTurnCount - windowTurnsBefore).coerceAtLeast(0)
            val baselineRatePerMin = if (nonWindowTurns > 0) {
                nonWindowTurns.toDouble() / nonWindowMin.toDouble()
            } else {
                baseTurnCount.toDouble() / durationMin.toDouble()
            }
            val targetWindowTurns = (baselineRatePerMin * 1.75 * reviewWindowMin.toDouble()).roundToInt()
            val extraTurns = (targetWindowTurns - windowTurnsBefore).coerceAtLeast(0)
            if (extraTurns > 0) {
                val safeStartSec = reviewStartSec + 1.5
                val safeSpanSec = max(1.0, (reviewEndSec - 1.5) - safeStartSec)
                for (k in 0 until extraTurns) {
                    val u = if (r() < 0.6) (r() + r()) * 0.5 else r()
                    val tSec = (safeStartSec + u * safeSpanSec).coerceIn(reviewStartSec, reviewEndSec - 0.1)
                    val seatIdx = otherSeats[floor(r() * mCount).toInt().coerceIn(0, mCount - 1)]
                    val isFlip = r() < 0.38
                    val pageCount = if (isFlip) 2 + floor(r() * 2.0).toInt() else 1
                    events.add(
                        CsatExamHallEvent(
                            timeSec = tSec,
                            seatIndex = seatIdx,
                            kind = if (isFlip) "flip" else "turn",
                            count = pageCount,
                            velocity = (0.72 + 0.46 * r()).toFloat()
                        )
                    )
                }
            }
        }

        events.sortBy { it.timeSec }
        val turnD = IntArray(durationMin)
        val writeD = IntArray(durationMin)
        var totalTurns = 0

        for (ev in events) {
            val isTurn = ev.kind == "turn" || ev.kind == "flip"
            if (isTurn) totalTurns++
            val minuteIdx = floor(ev.timeSec / 60.0).toInt()
            if (minuteIdx in 0 until durationMin) {
                if (isTurn) turnD[minuteIdx]++ else writeD[minuteIdx]++
            }
        }

        return CsatExamHallSchedule(
            subjectKey = subj.key,
            durationMin = durationMin,
            otherSeats = otherSeats,
            events = events,
            turnDensityPerMin = turnD,
            writeDensityPerMin = writeD,
            totalTurns = totalTurns,
            turnsPerStudent = if (mCount > 0) totalTurns.toDouble() / mCount.toDouble() else 0.0
        )
    }

    /**
     * 준비령 구간 파본검사 시뮬레이션:
     * 실제 시험장에서 시험지 배부 직후 수험생들이 매수·인쇄 상태를 확인하며 넘기는 소리를 생성한 뒤 본령까지 정숙을 유지합니다.
     */
    fun buildPrepareSchedule(prepareDurationSec: Double, rawSettings: CsatExamHallSettings): CsatExamHallPrepareSchedule {
        val settings = rawSettings.normalized()
        val otherSeats = getOtherSeats(settings.studentCount, settings.mySeatCol, settings.mySeatRow, settings.seed)
        val r = mulberry32(settings.seed + 7717 + prepareDurationSec.roundToInt())
        val events = mutableListOf<CsatExamHallEvent>()

        var burstDur = 10.0 + r() * 5.0
        val burstStart: Double
        if (prepareDurationSec >= 195.0) {
            val maxStart = min(180.0, prepareDurationSec - 15.0) - burstDur
            burstStart = 120.0 + r() * max(0.5, maxStart - 120.0)
        } else if (prepareDurationSec >= 45.0) {
            burstDur = (prepareDurationSec * (0.09 + 0.03 * r())).coerceIn(8.0, 15.0)
            val minStart = min(prepareDurationSec * 0.56, prepareDurationSec - burstDur - 14.0)
            val maxStart = max(minStart + 1.0, prepareDurationSec * 0.74 - burstDur)
            burstStart = max(6.0, minStart + r() * max(0.5, maxStart - minStart))
        } else {
            burstDur = (prepareDurationSec * 0.28).coerceIn(3.0, 8.0)
            burstStart = max(1.5, prepareDurationSec * 0.30)
        }

        val windowStartSec = burstStart
        val windowEndSec = min(prepareDurationSec - 2.0, burstStart + burstDur)
        if (otherSeats.isNotEmpty() && windowEndSec > windowStartSec + 1.0) {
            val activeCount = min(
                otherSeats.size,
                max(1, (otherSeats.size * (0.38 + 0.22 * r())).roundToInt())
            )
            val span = windowEndSec - windowStartSec
            for (i in 0 until activeCount) {
                val seatIdx = otherSeats[i]
                val checks = 1 + if (r() < 0.55) 1 else 0
                var tCur = windowStartSec + r() * max(0.4, span * 0.65)
                for (c in 0 until checks) {
                    if (tCur > windowEndSec - 0.3) break
                    val isFlip = r() < 0.22
                    events.add(
                        CsatExamHallEvent(
                            timeSec = tCur,
                            seatIndex = seatIdx,
                            kind = if (isFlip) "flip" else "turn",
                            count = if (isFlip) 2 else 1,
                            velocity = (0.55 + 0.28 * r()).toFloat()
                        )
                    )
                    tCur += 1.8 + r() * 3.2
                }
            }
        }
        events.sortBy { it.timeSec }
        return CsatExamHallPrepareSchedule(
            events = events,
            windowStartSec = windowStartSec,
            windowEndSec = windowEndSec
        )
    }

    fun resolveSubjectKey(step: CsatPresetStep?, preset: CsatPreset?): String {
        val targetStep = step ?: preset?.steps?.firstOrNull()
        if (targetStep != null) {
            val node = CsatEmbeddedData.CUE_NODE_BY_ID[targetStep.nodeId]
            when (node?.groupId) {
                "kor" -> return "kor"
                "math" -> return "math"
                "eng" -> return "eng"
                "hist" -> return "his"
                "inq1", "inq2" -> return "inq"
                "lang" -> return "lang2"
            }
        }
        val txt = buildString {
            append(targetStep?.name.orEmpty()).append(' ')
            append(targetStep?.subject.orEmpty()).append(' ')
            append(targetStep?.period.orEmpty()).append(' ')
            append(preset?.subject.orEmpty()).append(' ')
            append(preset?.name.orEmpty())
        }
        return when {
            "한국사" in txt -> "his"
            "탐구" in txt -> "inq"
            "제2외국어" in txt || "한문" in txt || "5교시" in txt -> "lang2"
            "수학" in txt || "2교시" in txt -> "math"
            "영어" in txt || "듣기" in txt || "3교시" in txt -> "eng"
            "4교시" in txt -> "inq"
            else -> "kor"
        }
    }

    private fun classifyStepKind(step: CsatPresetStep): String {
        return when (step.stageType) {
            "prep" -> "prepare"
            "warn" -> "warn"
            "main", "listen" -> "main"
            else -> "other"
        }
    }

    private fun stepGroupTag(step: CsatPresetStep): String {
        val node = CsatEmbeddedData.CUE_NODE_BY_ID[step.nodeId]
        return node?.groupId ?: "${step.period}:${step.subject}"
    }

    /**
     * 현재 실행 중인 타이머 프리셋과 경과 시간(elapsedSec)을 분석하여
     * 준비령 파본검사(PREPARE), 본령/종료전 연속 풀이(MAIN), 또는 정숙 구간(QUIET)을 판정합니다.
     */
    fun resolveRunningSyncTarget(preset: CsatPreset, timerElapsedSec: Double): CsatExamHallSyncTarget {
        val steps = preset.steps
        if (steps.isEmpty()) {
            return CsatExamHallSyncTarget(
                subjectKey = resolveSubjectKey(null, preset),
                phase = CsatExamHallSyncPhase.QUIET,
                blockKey = "empty",
                elapsedSec = 0.0,
                blockDurSec = 0.0
            )
        }
        val activeIdx = CsatSequenceEngine.findActiveStepIndex(preset, timerElapsedSec)
        val activeStep = steps[activeIdx]
        val subjKey = resolveSubjectKey(activeStep, preset)
        val kind = classifyStepKind(activeStep)

        if (kind == "prepare") {
            val blockDurSec = max(10.0, activeStep.durSec)
            val stepElapsed = (timerElapsedSec - activeStep.offsetSec).coerceIn(0.0, blockDurSec)
            return CsatExamHallSyncTarget(
                subjectKey = subjKey,
                phase = CsatExamHallSyncPhase.PREPARE,
                blockKey = String.format(Locale.US, "prep_%s_%d_%.1f", preset.name, activeIdx, blockDurSec),
                elapsedSec = stepElapsed,
                blockDurSec = blockDurSec
            )
        }

        if (kind == "main" || kind == "warn") {
            val curGroup = stepGroupTag(activeStep)
            var sIdx = activeIdx
            var eIdx = activeIdx

            while (sIdx > 0) {
                val prev = steps[sIdx - 1]
                val pk = classifyStepKind(prev)
                val prevEnd = prev.offsetSec + prev.durSec
                if ((pk == "main" || pk == "warn") &&
                    stepGroupTag(prev) == curGroup &&
                    abs(prevEnd - steps[sIdx].offsetSec) < 1.0
                ) {
                    sIdx--
                } else {
                    break
                }
            }
            while (eIdx + 1 < steps.size) {
                val nxt = steps[eIdx + 1]
                val curEnd = steps[eIdx].offsetSec + steps[eIdx].durSec
                if (classifyStepKind(nxt) == "warn" &&
                    stepGroupTag(nxt) == curGroup &&
                    abs(nxt.offsetSec - curEnd) < 1.0
                ) {
                    eIdx++
                } else {
                    break
                }
            }

            val firstS = steps[sIdx]
            val lastS = steps[eIdx]
            val blockEndOffset = lastS.offsetSec + lastS.durSec
            val blockDurSec = max(10.0, blockEndOffset - firstS.offsetSec)
            var blockElapsed = max(0.0, timerElapsedSec - firstS.offsetSec)
            if (classifyStepKind(firstS) == "warn") {
                val subjTotalSec = (SUBJECTS[subjKey]?.durationMin ?: 80) * 60.0
                blockElapsed = max(0.0, subjTotalSec - max(0.0, blockEndOffset - timerElapsedSec))
            }

            return CsatExamHallSyncTarget(
                subjectKey = subjKey,
                phase = CsatExamHallSyncPhase.MAIN,
                blockKey = "main_${preset.name}_${curGroup}_$sIdx",
                elapsedSec = blockElapsed,
                blockDurSec = blockDurSec
            )
        }

        return CsatExamHallSyncTarget(
            subjectKey = subjKey,
            phase = CsatExamHallSyncPhase.QUIET,
            blockKey = "quiet_$activeIdx",
            elapsedSec = 0.0,
            blockDurSec = 0.0
        )
    }
}
