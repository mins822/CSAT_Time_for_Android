package com.example.data.local

import com.example.data.model.progress.StudyLogEntry
import com.example.data.model.subject.formatLearningKstDate
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * 레거시 `learning_materials.studyLogsJson` 공용 엄격 파서.
 *
 * - `AppDatabase.MIGRATION_17_18`, `LegacyProgressImporter`, `LearningMaterialEntityCodec`, `BackupHelper`가
 *   동일한 규칙을 공유합니다.
 * - `id`가 누락된 로그도 버리지 않고 `materialId + createdAt + content + index` 기반 결정적 ID를 생성합니다.
 * - 파싱 오류나 비정상 요소는 예외를 삼키지 않고 `quarantined` 목록으로 분리해 원본을 보존합니다.
 */
object LegacyStudyLogParser {

    data class ParsedLegacyLog(
        val entry: StudyLogEntry,
        val generatedDeterministicId: Boolean
    )

    data class QuarantinedStudyLog(
        val index: Int,
        val errorCode: String,
        val errorMessage: String,
        val rawPayload: String
    )

    data class ParseResult(
        val valid: List<ParsedLegacyLog> = emptyList(),
        val quarantined: List<QuarantinedStudyLog> = emptyList(),
        val isEmptySource: Boolean = false
    ) {
        val hasIssues: Boolean
            get() = quarantined.isNotEmpty()
    }

    fun parse(
        rawStudyLogsJson: String?,
        materialId: String,
        fallbackCreatedAt: Long
    ): ParseResult {
        val raw = rawStudyLogsJson?.trim().orEmpty()
        if (raw.isEmpty() || raw == "[]") {
            return ParseResult(isEmptySource = true)
        }

        val logsArr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            return ParseResult(
                quarantined = listOf(
                    QuarantinedStudyLog(
                        index = -1,
                        errorCode = "INVALID_STUDY_LOGS_JSON_ARRAY",
                        errorMessage = e.message ?: "Malformed JSON array",
                        rawPayload = raw
                    )
                )
            )
        }

        val valid = mutableListOf<ParsedLegacyLog>()
        val quarantined = mutableListOf<QuarantinedStudyLog>()
        val seenIds = hashSetOf<String>()

        for (i in 0 until logsArr.length()) {
            val rawElem = runCatching { logsArr.get(i) }.getOrNull()
            val obj = rawElem as? JSONObject
            if (obj == null) {
                quarantined.add(
                    QuarantinedStudyLog(
                        index = i,
                        errorCode = "STUDY_LOG_NOT_JSON_OBJECT",
                        errorMessage = "Element at index $i is not a JSON object",
                        rawPayload = rawElem?.toString() ?: "null"
                    )
                )
                continue
            }

            val parsedResult = runCatching {
                val createdAtRaw = obj.opt("createdAt")
                if (createdAtRaw != null && createdAtRaw != JSONObject.NULL && createdAtRaw !is Number) {
                    error("invalid_createdAt_type")
                }
                val createdAt = obj.optLong("createdAt", fallbackCreatedAt).let {
                    when {
                        it > 0L -> it
                        fallbackCreatedAt > 0L -> fallbackCreatedAt
                        else -> 0L
                    }
                }

                val amountRaw = obj.opt("amountStudied")
                if (amountRaw != null && amountRaw != JSONObject.NULL && amountRaw !is Number) {
                    error("invalid_amountStudied_type")
                }
                val durationRaw = obj.opt("studyDurationMinutes")
                if (durationRaw != null && durationRaw != JSONObject.NULL && durationRaw !is Number) {
                    error("invalid_studyDurationMinutes_type")
                }

                val rawDate = obj.optString("date", "").trim()
                val resolvedDate = rawDate.ifEmpty {
                    if (createdAt > 0L) formatLearningKstDate(createdAt) else ""
                }
                val content = obj.optString("studyContent", "").trim()
                val memo = obj.optString("memo", "").trim()
                val amountStudied = obj.optInt("amountStudied", 0).coerceAtLeast(0)
                val durationMinutes = obj.optInt("studyDurationMinutes", 0).coerceAtLeast(0)

                val explicitId = obj.optString("id", "").trim()
                val isDeterministicGenerated = explicitId.isEmpty()
                val logId = if (!isDeterministicGenerated) {
                    explicitId
                } else {
                    buildDeterministicLogId(
                        materialId = materialId,
                        createdAt = createdAt,
                        date = resolvedDate,
                        amountStudied = amountStudied,
                        durationMinutes = durationMinutes,
                        content = content,
                        memo = memo,
                        index = i
                    )
                }

                ParsedLegacyLog(
                    entry = StudyLogEntry(
                        id = logId,
                        date = resolvedDate,
                        amountStudied = amountStudied,
                        studyDurationMinutes = durationMinutes,
                        studyContent = content,
                        memo = memo,
                        createdAt = createdAt
                    ),
                    generatedDeterministicId = isDeterministicGenerated
                )
            }

            if (parsedResult.isFailure) {
                quarantined.add(
                    QuarantinedStudyLog(
                        index = i,
                        errorCode = "STUDY_LOG_ELEMENT_PARSE_FAILED",
                        errorMessage = parsedResult.exceptionOrNull()?.message ?: "Parse failure",
                        rawPayload = obj.toString()
                    )
                )
                continue
            }

            val parsed = parsedResult.getOrThrow()
            if (!seenIds.add(parsed.entry.id)) {
                quarantined.add(
                    QuarantinedStudyLog(
                        index = i,
                        errorCode = "DUPLICATE_STUDY_LOG_ID",
                        errorMessage = "Duplicate study log id '${parsed.entry.id}' in material '$materialId'",
                        rawPayload = obj.toString()
                    )
                )
                continue
            }

            valid.add(parsed)
        }

        return ParseResult(
            valid = valid,
            quarantined = quarantined,
            isEmptySource = false
        )
    }

    fun buildDeterministicLogId(
        materialId: String,
        createdAt: Long,
        date: String,
        amountStudied: Int,
        durationMinutes: Int,
        content: String,
        memo: String,
        index: Int
    ): String {
        val seed = listOf(
            materialId.trim(),
            createdAt.toString(),
            date.trim(),
            amountStudied.toString(),
            durationMinutes.toString(),
            content.trim(),
            memo.trim(),
            index.toString()
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "legacy_log_$hex"
    }
}
