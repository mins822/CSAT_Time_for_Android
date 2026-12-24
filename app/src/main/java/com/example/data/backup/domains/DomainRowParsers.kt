package com.example.data.backup.domains

import com.example.data.backup.JsonDataCodec
import com.example.data.backup.arrayOrNull
import com.example.data.backup.booleanOrDefault
import com.example.data.backup.floatOrNull
import com.example.data.backup.intOrDefault
import com.example.data.backup.intOrNull
import com.example.data.backup.longOrDefault
import com.example.data.backup.longOrNull
import com.example.data.backup.stringOrDefault
import com.example.data.backup.stringOrNull
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.data.model.SoundTrack
import com.example.data.model.planner.AnnualPlanLevel
import com.example.data.model.planner.AnnualPlanStatus
import com.example.data.model.planner.AnnualStudyMilestoneEntity
import com.example.data.model.planner.AnnualStudyPlanEntity
import com.example.data.model.planner.DailyPlanEntity
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineCompletionEntity
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationQuarantineEntity
import com.example.data.model.subject.StudyAppEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.ui.screens.timer.CsatEmbeddedData
import com.example.ui.screens.timer.CsatSequenceConfig
import com.example.ui.screens.timer.CsatSequenceEngine
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.util.Locale

/**
 * JSON -> Room 엔티티 null-safe 파서 모음.
 * - 기존 Room 엔티티 필드명을 그대로 유지합니다 (D-7).
 * - 모르는 필드는 무시하고, 누락된 필드는 Kotlin 기본값을 채웁니다.
 */
object DomainRowParsers {

    fun parseList(element: JsonElement?, parser: (JsonObject) -> Any?): List<Any> {
        if (element == null || !element.isJsonArray) return emptyList()
        val out = mutableListOf<Any>()
        element.asJsonArray.forEach { el ->
            if (el.isJsonObject) {
                parser(el.asJsonObject)?.let { out.add(it) }
            }
        }
        return out
    }

    inline fun <T> parseTypedList(element: JsonElement?, crossinline parser: (JsonObject) -> T?): List<T> {
        if (element == null || !element.isJsonArray) return emptyList()
        val out = mutableListOf<T>()
        element.asJsonArray.forEach { el ->
            if (el.isJsonObject) {
                parser(el.asJsonObject)?.let { out.add(it) }
            }
        }
        return out
    }

    fun parseCustomSound(o: JsonObject): CustomSound? {
        val uriPath = o.stringOrDefault("uriPath", "").trim()
        if (uriPath.isEmpty()) return null
        return CustomSound(
            id = o.longOrDefault("id", 0L).coerceAtLeast(0L),
            name = o.stringOrDefault("name", "음원").trim().ifEmpty { "음원" },
            uriPath = uriPath,
            isBuiltIn = o.booleanOrDefault("isBuiltIn", false),
            durationSeconds = o.intOrDefault("durationSeconds", 0).coerceAtLeast(0),
            category = o.stringOrDefault("category", "SOUND").trim().ifEmpty { "SOUND" }
        )
    }

    fun parseSoundGroup(o: JsonObject): SoundGroup? {
        return SoundGroup(
            id = o.longOrDefault("id", 0L).coerceAtLeast(0L),
            name = o.stringOrDefault("name", "그룹").trim().ifEmpty { "그룹" },
            isEnabled = o.booleanOrDefault("isEnabled", true),
            colorHex = o.stringOrDefault("colorHex", "#7B61FF").trim().ifEmpty { "#7B61FF" },
            showGroupCountdown = o.booleanOrDefault("showGroupCountdown", false),
            // D-6: 이미지는 폐기된 기능
            imageUri = null,
            sortOrder = o.intOrDefault("sortOrder", 0),
            cardDisplayMode = o.stringOrDefault("cardDisplayMode", "PROGRESS_RING").trim().ifEmpty { "PROGRESS_RING" },
            targetDate = o.stringOrNull("targetDate")?.trim()?.takeIf { it.isNotEmpty() },
            dDayTitle = o.stringOrNull("dDayTitle")?.trim()?.takeIf { it.isNotEmpty() },
            categoryIcon = o.stringOrDefault("categoryIcon", "BELL").trim().ifEmpty { "BELL" }
        )
    }

    fun parseSoundSchedule(o: JsonObject): SoundSchedule? {
        val activeDays = o.arrayOrNull("activeDays")?.mapNotNull { el ->
            runCatching { el.asInt }.getOrNull()?.takeIf { it in 1..7 }
        } ?: emptyList()

        val tracks = o.arrayOrNull("soundTracks")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val t = el.asJsonObject
            SoundTrack(
                soundUri = t.stringOrDefault("soundUri", ""),
                soundTitle = t.stringOrDefault("soundTitle", ""),
                volume = (t.floatOrNull("volume") ?: 0.8f).takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: 0.8f,
                repeatMode = t.stringOrDefault("repeatMode", "COUNT").ifBlank { "COUNT" },
                repeatValue = t.intOrDefault("repeatValue", 1)
            )
        } ?: emptyList()

        val rawBellConfig = o.stringOrNull("bellSequenceConfigJson")?.trim()?.takeIf { it.isNotEmpty() }
        val bellConfigJson = rawBellConfig?.let { raw ->
            runCatching {
                val parsed = JsonDataCodec.gson.fromJson(raw, CsatSequenceConfig::class.java)
                val valid = CsatSequenceEngine.validateConfig(parsed)
                JsonDataCodec.gson.toJson(valid)
            }.getOrNull() ?: raw
        }

        val rawStartNode = o.stringOrNull("bellStartNodeId")?.trim()?.takeIf {
            it.isNotEmpty() && it in CsatEmbeddedData.CUE_NODE_BY_ID
        }

        val rawType = o.stringOrNull("reservationType")
        val normalizedType = rawType?.trim()?.uppercase(Locale.ROOT)?.let {
            if (it == "BELL" || it == "SOUND" || it == "NONE") it else "NONE"
        } ?: "SOUND"

        val hour = o.intOrDefault("hour", 0).coerceIn(0, 23)
        val minute = o.intOrDefault("minute", 0).coerceIn(0, 59)

        return SoundSchedule(
            id = o.longOrDefault("id", 0L).coerceAtLeast(0L),
            groupId = o.longOrNull("groupId"),
            title = o.stringOrDefault("title", ""),
            hour = hour,
            minute = minute,
            absoluteHour = o.intOrDefault("absoluteHour", hour).coerceIn(0, 23),
            absoluteMinute = o.intOrDefault("absoluteMinute", minute).coerceIn(0, 59),
            relativeHour = o.intOrNull("relativeHour")?.coerceIn(0, 23),
            relativeMinute = o.intOrNull("relativeMinute")?.coerceIn(0, 59),
            activeDays = activeDays,
            isEnabled = o.booleanOrDefault("isEnabled", true),
            soundUri = o.stringOrDefault("soundUri", "builtin_chime").ifBlank { "builtin_chime" },
            soundTitle = o.stringOrDefault("soundTitle", "Chime Alert").ifBlank { "Chime Alert" },
            volume = (o.floatOrNull("volume") ?: 0.8f).takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: 0.8f,
            vibrate = o.booleanOrDefault("vibrate", true),
            memo = o.stringOrDefault("memo", ""),
            audioOutputDevice = o.stringOrDefault("audioOutputDevice", "DEFAULT").ifBlank { "DEFAULT" },
            repeatCount = o.intOrDefault("repeatCount", 1),
            sortOrder = o.intOrDefault("sortOrder", Int.MAX_VALUE),
            // D-6: 이미지는 폐기된 기능
            imageUri = null,
            category = o.stringOrDefault("category", "SOUND").ifBlank { "SOUND" },
            soundTracks = tracks,
            cardDisplayMode = o.stringOrDefault("cardDisplayMode", "COUNTDOWN").ifBlank { "COUNTDOWN" },
            badgeText = o.stringOrDefault("badgeText", ""),
            oneTimeDate = o.stringOrNull("oneTimeDate")?.trim()?.takeIf { it.isNotEmpty() },
            reservationType = normalizedType,
            bellSequenceConfigJson = bellConfigJson,
            bellStartNodeId = rawStartNode
        )
    }

    fun parseUserSubject(o: JsonObject, now: Long): UserSubjectEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return UserSubjectEntity(
            id = id,
            curriculumSubjectId = o.stringOrNull("curriculumSubjectId")?.trim()?.takeIf { it.isNotEmpty() },
            areaId = o.stringOrDefault("areaId", "MATH").trim().ifEmpty { "MATH" },
            name = o.stringOrDefault("name", id).trim().ifEmpty { id },
            displayName = o.stringOrNull("displayName")?.trim()?.takeIf { it.isNotEmpty() },
            curriculumId = o.stringOrNull("curriculumId")?.trim()?.takeIf { it.isNotEmpty() },
            sortOrder = o.intOrDefault("sortOrder", 0),
            isActive = o.booleanOrDefault("isActive", true),
            createdAt = o.longOrDefault("createdAt", now),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseSubjectChapter(o: JsonObject): SubjectChapterEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SubjectChapterEntity(
            id = id,
            subjectId = subjectId,
            curriculumChapterId = o.stringOrNull("curriculumChapterId")?.trim()?.takeIf { it.isNotEmpty() },
            parentId = o.stringOrNull("parentId")?.trim()?.takeIf { it.isNotEmpty() },
            name = o.stringOrDefault("name", id).trim().ifEmpty { id },
            level = o.intOrDefault("level", 1).coerceAtLeast(1),
            sortOrder = o.intOrDefault("sortOrder", 0),
            isActive = o.booleanOrDefault("isActive", true)
        )
    }

    fun parseSubjectGoal(o: JsonObject, now: Long): SubjectGoalEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SubjectGoalEntity(
            id = id,
            subjectId = subjectId,
            targetDate = o.longOrNull("targetDate"),
            targetDescription = o.stringOrNull("targetDescription"),
            isCompleted = o.booleanOrDefault("isCompleted", false),
            createdAt = o.longOrDefault("createdAt", now),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseChapterProgress(o: JsonObject, now: Long): SubjectChapterProgressEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val chapterId = o.stringOrNull("chapterId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SubjectChapterProgressEntity(
            id = id,
            subjectId = subjectId,
            chapterId = chapterId,
            status = o.stringOrDefault("status", "NOT_STARTED").trim().ifEmpty { "NOT_STARTED" },
            memo = o.stringOrNull("memo"),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseLearningMaterial(o: JsonObject, now: Long): LearningMaterialEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return LearningMaterialEntity(
            id = id,
            materialType = o.stringOrDefault("materialType", "COURSE").trim().ifEmpty { "COURSE" },
            title = o.stringOrDefault("title", ""),
            titleLinkedSourceId = o.stringOrNull("titleLinkedSourceId")?.trim()?.takeIf { it.isNotEmpty() },
            institution = o.stringOrDefault("institution", ""),
            instructor = o.stringOrDefault("instructor", ""),
            totalCount = o.intOrDefault("totalCount", 0),
            completedCount = o.intOrDefault("completedCount", 0),
            problemTotalCount = o.intOrDefault("problemTotalCount", 0),
            problemCompletedCount = o.intOrDefault("problemCompletedCount", 0),
            quickActionTargetsJson = o.stringOrDefault("quickActionTargetsJson", "[]").ifBlank { "[]" },
            seriesConfigJson = o.stringOrNull("seriesConfigJson"),
            presetKindsJson = o.stringOrDefault("presetKindsJson", "[]").ifBlank { "[]" },
            customKind = o.stringOrDefault("customKind", ""),
            selectedAreasJson = o.stringOrDefault("selectedAreasJson", "[]").ifBlank { "[]" },
            selectedSubjectIdsJson = o.stringOrDefault("selectedSubjectIdsJson", "[]").ifBlank { "[]" },
            selectedChapterIdsBySubjectJson = o.stringOrDefault("selectedChapterIdsBySubjectJson", "{}").ifBlank { "{}" },
            linkedMaterialIdsJson = o.stringOrDefault("linkedMaterialIdsJson", "[]").ifBlank { "[]" },
            studyLogsJson = o.stringOrDefault("studyLogsJson", "[]").ifBlank { "[]" },
            createdAt = o.longOrDefault("createdAt", now),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseMaterialRelation(o: JsonObject, now: Long): LearningMaterialRelationEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val materialId = o.stringOrNull("materialId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return LearningMaterialRelationEntity(
            id = id,
            materialId = materialId,
            subjectId = subjectId,
            chapterId = o.stringOrNull("chapterId")?.trim()?.takeIf { it.isNotEmpty() },
            relationType = o.stringOrDefault("relationType", "SUBJECT").trim().ifEmpty { "SUBJECT" },
            createdAt = o.longOrDefault("createdAt", now)
        )
    }

    fun parseStudyPlan(o: JsonObject, now: Long): StudyPlanEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return StudyPlanEntity(
            id = id,
            title = o.stringOrDefault("title", ""),
            subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() },
            materialId = o.stringOrNull("materialId")?.trim()?.takeIf { it.isNotEmpty() },
            chapterId = o.stringOrNull("chapterId")?.trim()?.takeIf { it.isNotEmpty() },
            targetDate = o.longOrNull("targetDate"),
            plannedDurationMinutes = o.intOrDefault("plannedDurationMinutes", 30).coerceAtLeast(0),
            plannedAmount = o.intOrDefault("plannedAmount", 0).coerceAtLeast(0),
            isCompleted = o.booleanOrDefault("isCompleted", false),
            memo = o.stringOrNull("memo"),
            createdAt = o.longOrDefault("createdAt", now),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseStudyPlanItem(o: JsonObject): StudyPlanItemEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val planId = o.stringOrNull("planId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return StudyPlanItemEntity(
            id = id,
            planId = planId,
            sortOrder = o.intOrDefault("sortOrder", 0).coerceAtLeast(0),
            subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() },
            materialId = o.stringOrNull("materialId")?.trim()?.takeIf { it.isNotEmpty() },
            chapterId = o.stringOrNull("chapterId")?.trim()?.takeIf { it.isNotEmpty() },
            targetAmount = o.intOrDefault("targetAmount", 0).coerceAtLeast(0),
            targetUnit = o.stringOrDefault("targetUnit", "COUNT").trim().ifEmpty { "COUNT" },
            plannedDurationMinutes = o.intOrDefault("plannedDurationMinutes", 0).coerceAtLeast(0),
            memo = o.stringOrNull("memo")
        )
    }

    fun parseLearningRecord(o: JsonObject, now: Long): LearningRecordEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanMatId = o.stringOrNull("materialId")?.trim()?.takeIf { it.isNotEmpty() }
        val cleanPlanId = o.stringOrNull("planId")?.trim()?.takeIf { it.isNotEmpty() }
        val cleanPlanItemId = o.stringOrNull("planItemId")?.trim()?.takeIf { it.isNotEmpty() }
        val sourceType = o.stringOrNull("sourceType")?.trim()?.takeIf { it.isNotEmpty() }
            ?: when {
                cleanPlanId != null || cleanPlanItemId != null -> LearningRecordSourceType.STUDY_PLAN.name
                cleanMatId == null -> LearningRecordSourceType.DIRECT.name
                else -> LearningRecordSourceType.MATERIAL_LOG.name
            }
        val startedAt = o.longOrNull("startedAt")
        val completedAt = o.longOrNull("completedAt")
        val createdAt = o.longOrDefault("createdAt", now)
        val rawLogDate = o.stringOrDefault("logDate", "").trim()
        val resolvedLogDate = rawLogDate.ifEmpty {
            val fallbackTs = listOfNotNull(
                createdAt.takeIf { it > 0L },
                completedAt?.takeIf { it > 0L },
                startedAt?.takeIf { it > 0L }
            ).firstOrNull()
            if (fallbackTs != null) {
                java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("Asia/Seoul")
                }.format(java.util.Date(fallbackTs))
            } else {
                ""
            }
        }
        return LearningRecordEntity(
            id = id,
            materialId = cleanMatId,
            materialTitleSnapshot = o.stringOrDefault("materialTitleSnapshot", ""),
            subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() },
            linkedSubjectIdsCsv = o.stringOrDefault("linkedSubjectIdsCsv", ""),
            linkedMaterialIdsCsv = o.stringOrDefault("linkedMaterialIdsCsv", ""),
            chapterId = o.stringOrNull("chapterId")?.trim()?.takeIf { it.isNotEmpty() },
            startedAt = startedAt,
            completedAt = completedAt,
            durationSeconds = o.longOrDefault("durationSeconds", 0L).coerceAtLeast(0L),
            amountStudied = o.intOrDefault("amountStudied", 0).coerceAtLeast(0),
            content = o.stringOrNull("content"),
            createdAt = createdAt,
            logDate = resolvedLogDate,
            memo = o.stringOrNull("memo"),
            sourceType = sourceType,
            planId = cleanPlanId,
            planItemId = cleanPlanItemId
        )
    }

    fun parseRecordSubject(o: JsonObject): LearningRecordSubjectEntity? {
        val recId = o.stringOrNull("recordId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val subjId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return LearningRecordSubjectEntity(recordId = recId, subjectId = subjId)
    }

    fun parsePlannerItem(o: JsonObject): PlannerItem? {
        val y = o.intOrNull("year") ?: return null
        val m = o.intOrNull("month") ?: return null
        val d = o.intOrNull("day") ?: return null
        if (y !in 1970..2200 || m !in 1..12) return null
        val maxDay = PlannerDate.daysInMonth(y, m)
        if (d !in 1..maxDay) return null
        return PlannerItem(
            id = o.longOrDefault("id", 0L).coerceAtLeast(0L),
            year = y,
            month = m,
            day = d,
            content = o.stringOrDefault("content", "").trim(),
            isHighlighted = o.booleanOrDefault("isHighlighted", false),
            colorHex = o.stringOrDefault("colorHex", "").trim(),
            autoSyncedContent = o.stringOrDefault("autoSyncedContent", "").trim(),
            isDailyStarHighlighted = o.booleanOrDefault("isDailyStarHighlighted", false)
        )
    }

    fun parseAnnualStudyPlan(o: JsonObject, now: Long): AnnualStudyPlanEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val year = o.intOrNull("year")?.takeIf { it in 1970..2200 } ?: return null
        val title = o.stringOrDefault("title", "").trim()
        if (title.isEmpty()) return null
        val level = AnnualPlanLevel.normalize(o.stringOrNull("planLevel"))
        val targetMonth = o.intOrNull("targetMonth")?.takeIf { it in 1..12 }
        return AnnualStudyPlanEntity(
            id = id,
            year = year,
            planLevel = level,
            parentPlanId = o.stringOrNull("parentPlanId")?.trim()?.takeIf { it.isNotEmpty() },
            targetMonth = if (level == AnnualPlanLevel.MONTHLY_PLAN) targetMonth ?: 1 else targetMonth,
            title = title,
            description = o.stringOrDefault("description", "").trim(),
            startDate = o.stringOrDefault("startDate", "").trim(),
            endDate = o.stringOrDefault("endDate", "").trim(),
            subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() },
            subjectNameSnapshot = o.stringOrDefault("subjectNameSnapshot", "").trim(),
            materialId = o.stringOrNull("materialId")?.trim()?.takeIf { it.isNotEmpty() },
            materialTitleSnapshot = o.stringOrDefault("materialTitleSnapshot", "").trim(),
            targetAmount = o.intOrDefault("targetAmount", 0).coerceAtLeast(0),
            targetUnit = o.stringOrDefault("targetUnit", "").trim(),
            targetMinutes = o.intOrDefault("targetMinutes", 0).coerceAtLeast(0),
            status = AnnualPlanStatus.normalize(o.stringOrNull("status")),
            memo = o.stringOrDefault("memo", "").trim(),
            sortOrder = o.intOrDefault("sortOrder", 0),
            createdAt = o.longOrDefault("createdAt", now),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseAnnualStudyMilestone(o: JsonObject, now: Long): AnnualStudyMilestoneEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val planId = o.stringOrNull("planId")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val title = o.stringOrDefault("title", "").trim()
        if (title.isEmpty()) return null
        return AnnualStudyMilestoneEntity(
            id = id,
            planId = planId,
            title = title,
            targetDate = o.stringOrNull("targetDate")?.trim()?.takeIf { it.isNotEmpty() },
            targetAmount = o.intOrDefault("targetAmount", 0).coerceAtLeast(0),
            targetUnit = o.stringOrDefault("targetUnit", "").trim(),
            targetMinutes = o.intOrDefault("targetMinutes", 0).coerceAtLeast(0),
            isCompleted = o.booleanOrDefault("isCompleted", false),
            subjectId = o.stringOrNull("subjectId")?.trim()?.takeIf { it.isNotEmpty() },
            materialId = o.stringOrNull("materialId")?.trim()?.takeIf { it.isNotEmpty() },
            chapterId = o.stringOrNull("chapterId")?.trim()?.takeIf { it.isNotEmpty() },
            memo = o.stringOrDefault("memo", "").trim(),
            sortOrder = o.intOrDefault("sortOrder", 0),
            createdAt = o.longOrDefault("createdAt", now),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseWeeklyRoutine(o: JsonObject): WeeklyRoutineItem? {
        val dow = o.intOrNull("dayOfWeek") ?: return null
        if (dow !in 1..7) return null
        val sh = o.intOrDefault("startHour", 0).coerceIn(0, 23)
        val sm = o.intOrDefault("startMinute", 0).coerceIn(0, 59)
        val eh = o.intOrDefault("endHour", sh).coerceIn(0, 23)
        val em = o.intOrDefault("endMinute", sm).coerceIn(0, 59)
        val startTotal = sh * 60 + sm
        val endTotal = eh * 60 + em
        val fixedEndTotal = if (endTotal > startTotal) endTotal else (startTotal + 60).coerceAtMost(23 * 60 + 59)
        return WeeklyRoutineItem(
            id = o.longOrDefault("id", 0L).coerceAtLeast(0L),
            content = o.stringOrDefault("content", "").trim(),
            type = RoutineType.fromNameOrDefault(o.stringOrNull("type")),
            dayOfWeek = dow,
            startHour = sh,
            startMinute = sm,
            endHour = fixedEndTotal / 60,
            endMinute = fixedEndTotal % 60,
            colorHex = o.stringOrDefault("colorHex", "").trim(),
            isAutoSynced = o.booleanOrDefault("isAutoSynced", false),
            sourceDateKey = o.stringOrNull("sourceDateKey")?.trim()?.takeIf { it.isNotEmpty() },
            sourceBlockId = o.stringOrNull("sourceBlockId")?.trim()?.takeIf { it.isNotEmpty() },
            linkedAnnualPlanId = o.stringOrNull("linkedAnnualPlanId")?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    fun parseWeeklyRoutineCompletion(o: JsonObject, now: Long): WeeklyRoutineCompletionEntity? {
        val routineId = o.longOrNull("routineId")?.takeIf { it > 0L } ?: return null
        val dateKey = o.stringOrNull("dateKey")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return WeeklyRoutineCompletionEntity(
            routineId = routineId,
            dateKey = dateKey,
            completedAt = o.longOrDefault("completedAt", now).coerceAtLeast(0L)
        )
    }

    fun parseDailyPlan(o: JsonObject, now: Long): DailyPlanEntity? {
        val y = o.intOrNull("year") ?: return null
        val m = o.intOrNull("month") ?: return null
        val d = o.intOrNull("day") ?: return null
        if (y !in 1970..2200 || m !in 1..12) return null
        val maxDay = PlannerDate.daysInMonth(y, m)
        if (d !in 1..maxDay) return null
        return DailyPlanEntity(
            id = o.longOrDefault("id", 0L).coerceAtLeast(0L),
            year = y,
            month = m,
            day = d,
            planIndex = o.intOrDefault("planIndex", 0).coerceAtLeast(0),
            ddayText = o.stringOrDefault("ddayText", ""),
            playlist = o.stringOrDefault("playlist", ""),
            tasksJson = o.stringOrDefault("tasksJson", "[]").ifBlank { "[]" },
            timeGrid = o.stringOrDefault("timeGrid", ""),
            timeBlocksJson = o.stringOrDefault("timeBlocksJson", "[]").ifBlank { "[]" },
            resolutionsJson = o.stringOrDefault("resolutionsJson", "[]").ifBlank { "[]" },
            memo = o.stringOrDefault("memo", ""),
            updatedAt = o.longOrDefault("updatedAt", now)
        )
    }

    fun parseStudyApp(o: JsonObject, now: Long): StudyAppEntity? {
        val pkg = o.stringOrNull("packageName")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return StudyAppEntity(
            packageName = pkg,
            labelSnapshot = o.stringOrDefault("labelSnapshot", pkg),
            sortOrder = o.intOrDefault("sortOrder", 0),
            registeredAt = o.longOrDefault("registeredAt", now)
        )
    }

    fun parseQuarantine(o: JsonObject, now: Long): MigrationQuarantineEntity? {
        val id = o.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return MigrationQuarantineEntity(
            id = id,
            migrationKey = o.stringOrDefault("migrationKey", "backup_restore").trim().ifEmpty { "backup_restore" },
            sourceType = o.stringOrDefault("sourceType", "UNKNOWN").trim().ifEmpty { "UNKNOWN" },
            sourceId = o.stringOrDefault("sourceId", "").trim(),
            sourcePayload = o.stringOrDefault("sourcePayload", ""),
            errorCode = o.stringOrDefault("errorCode", "UNKNOWN").trim().ifEmpty { "UNKNOWN" },
            errorMessage = o.stringOrDefault("errorMessage", ""),
            createdAt = o.longOrDefault("createdAt", now),
            resolvedAt = o.longOrNull("resolvedAt")
        )
    }
}
