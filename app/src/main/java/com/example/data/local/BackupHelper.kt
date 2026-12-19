package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.data.model.planner.PlannerDate
import com.example.data.model.planner.PlannerItem
import com.example.data.model.routine.RoutineType
import com.example.data.model.routine.WeeklyRoutineItem
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialEntityCodec
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSourceType
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationQuarantineEntity
import com.example.data.model.subject.StudyPlanEntity
import com.example.data.model.subject.StudyPlanItemEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import com.example.data.model.subject.studyLogToLearningRecordEntity
import com.example.data.repository.ScheduleDraftRepository
import com.example.ui.screens.ServiceCategoryId
import com.example.ui.screens.timer.CsatEmbeddedData
import com.example.ui.screens.timer.CsatSequenceConfig
import com.example.ui.screens.timer.CsatSequenceEngine
import com.example.utils.tr
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.net.URI
import java.security.DigestInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class LearningBackupBundle(
    val subjects: List<UserSubjectEntity> = emptyList(),
    val chapters: List<SubjectChapterEntity> = emptyList(),
    val goals: List<SubjectGoalEntity> = emptyList(),
    val relations: List<LearningMaterialRelationEntity> = emptyList(),
    val chapterProgress: List<SubjectChapterProgressEntity> = emptyList(),
    val materials: List<LearningMaterialEntity> = emptyList(),
    val records: List<LearningRecordEntity> = emptyList(),
    val recordSubjects: List<LearningRecordSubjectEntity> = emptyList(),
    val studyPlans: List<StudyPlanEntity> = emptyList(),
    val studyPlanItems: List<StudyPlanItemEntity> = emptyList(),
    val migrationQuarantines: List<MigrationQuarantineEntity> = emptyList(),
    val plannerItems: List<PlannerItem> = emptyList(),
    val weeklyRoutines: List<WeeklyRoutineItem> = emptyList(),
    @Transient val hasPlannerItemsSection: Boolean = true,
    @Transient val hasWeeklyRoutinesSection: Boolean = true
) {
    val totalItemCount: Int
        get() = subjects.size + materials.size + records.size + studyPlans.size + studyPlanItems.size +
            plannerItems.size + weeklyRoutines.size

    val isEmpty: Boolean
        get() = subjects.isEmpty() &&
            chapters.isEmpty() &&
            goals.isEmpty() &&
            relations.isEmpty() &&
            chapterProgress.isEmpty() &&
            materials.isEmpty() &&
            records.isEmpty() &&
            recordSubjects.isEmpty() &&
            studyPlans.isEmpty() &&
            studyPlanItems.isEmpty() &&
            migrationQuarantines.isEmpty() &&
            plannerItems.isEmpty() &&
            weeklyRoutines.isEmpty()
}

enum class BackupIntegrityStatus {
    VERIFIED,
    NO_MANIFEST,
    HASH_MISMATCH_WARNING,
    CORRUPTED
}

enum class LearningRestoreMode {
    REPLACE,
    MERGE
}

data class BackupManifestFile(
    val sha256: String = "",
    val sizeBytes: Long = 0L
)

data class BackupManifest(
    val schemaVersion: Int = 2,
    val backupFormatVersion: Int = 3,
    val roomDbVersion: Int = 20,
    val createdAtKst: String = "",
    val appVersion: String = "",
    val files: Map<String, BackupManifestFile> = emptyMap()
)

data class BackupData(
    val version: Int = 4,
    val groups: List<SoundGroup> = emptyList(),
    val schedules: List<SoundSchedule> = emptyList(),
    val customSounds: List<CustomSound> = emptyList(),
    val settings: Map<String, Any?>? = null,
    val csatTimerSettings: Map<String, Any?>? = null,
    val learningData: LearningBackupBundle? = null,
    val manifest: BackupManifest? = null,
    @Transient val integrityStatus: BackupIntegrityStatus = BackupIntegrityStatus.NO_MANIFEST,
    @Transient val manifestWarnings: List<String> = emptyList()
)

data class ExportResult(
    val success: Boolean,
    val uriMapping: Map<String, String> = emptyMap()
)

object BackupHelper {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    private val NON_AUDIO_EXTENSIONS = setOf(
        "json", "txt", "csv", "db", "sqlite", "sqlite3", "db-wal", "db-shm", "wal", "shm"
    )

    // 화면 위치/네비게이션 구조 변경 시 충돌이나 잘못된 초기 화면 이동을 유발할 수 있는 비이식성·임시 상태 키 목록
    private val DEPRECATED_OR_TRANSIENT_APP_KEYS = setOf(
        "active_tab_index",
        "last_tab_index",
        "selected_tab",
        "start_tab",
        "settings_selected_category",
        "mobile_settings_detail_category",
        "pending_settings_scroll_index",
        "isSidebarExpanded",
        "last_selected_group_id",
        "last_selected_group_timestamp",
        "google_play_premium_entitled",
        "google_play_premium_purchase_token",
        ScheduleDraftRepository.KEY_SCHEDULE_DRAFT_V1
    )

    private val PORTABLE_CSAT_TIMER_KEYS = setOf(
        "customConfig",
        "bookmarks",
        "bookmarkFolders",
        "activeBookmarkFolderId",
        "themePref",
        "bellVolume",
        "englishVolume",
        "keepScreenOn",
        "mainBellBlurAnim",
        "prepBellBlurAnim",
        "scheduledStartHm",
        "scheduledStartActive",
        "examHallSettings",
        "examHallEnabled"
    )

    private fun kstNowFormatted(pattern: String): String =
        SimpleDateFormat(pattern, Locale.KOREA).apply {
            timeZone = TimeZone.getTimeZone("Asia/Seoul")
        }.format(Date())

    private fun ByteArray.toHexLower(): String {
        val hexChars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }

    private fun sha256Of(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()

    private fun csvCell(value: Any?): String {
        val str = (value?.toString() ?: "").replace("\u0000", "")
        val needsQuotes = str.contains(',') || str.contains('"') || str.contains('\n') || str.contains('\r')
        return if (needsQuotes) {
            "\"${str.replace("\"", "\"\"")}\""
        } else {
            str
        }
    }

    private fun buildCsvBytes(headers: List<String>, rows: List<List<Any?>>): ByteArray {
        val sb = StringBuilder()
        sb.append(headers.joinToString(",") { csvCell(it) }).append("\r\n")
        rows.forEach { row ->
            sb.append(row.joinToString(",") { csvCell(it) }).append("\r\n")
        }
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val content = sb.toString().toByteArray(Charsets.UTF_8)
        return bom + content
    }

    private fun writeHashedZipEntry(
        zos: ZipOutputStream,
        entryName: String,
        bytes: ByteArray,
        manifestFiles: MutableMap<String, BackupManifestFile>
    ) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
        manifestFiles[entryName] = BackupManifestFile(
            sha256 = sha256Of(bytes),
            sizeBytes = bytes.size.toLong()
        )
    }

    private fun streamHashedZipEntry(
        zos: ZipOutputStream,
        entryName: String,
        sourceStream: InputStream,
        manifestFiles: MutableMap<String, BackupManifestFile>
    ) {
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        zos.putNextEntry(ZipEntry(entryName))
        val buffer = ByteArray(16 * 1024)
        BufferedInputStream(sourceStream, 16 * 1024).use { bis ->
            DigestInputStream(bis, digest).use { dis ->
                while (true) {
                    val read = dis.read(buffer)
                    if (read <= 0) break
                    zos.write(buffer, 0, read)
                    totalBytes += read
                }
            }
        }
        zos.closeEntry()
        manifestFiles[entryName] = BackupManifestFile(
            sha256 = digest.digest().toHexLower(),
            sizeBytes = totalBytes
        )
    }

    /**
     * 앱 설정 맵에서 화면 위치·임시 네비게이션에 종속된 키를 제거하고 값 타입/범위를 안전하게 정규화합니다.
     */
    fun normalizeAppSettings(
        raw: Map<String, Any?>?,
        includeDeveloperSettings: Boolean = true
    ): Map<String, Any?>? {
        if (raw == null) return null
        val out = linkedMapOf<String, Any?>()
        raw.forEach { (key, value) ->
            if (value == null) return@forEach
            if (key in DEPRECATED_OR_TRANSIENT_APP_KEYS ||
                key.startsWith("dev_quick_nav_") ||
                key.startsWith("nav_screen_")
            ) {
                return@forEach
            }
            val normalizedValue: Any? = when (key) {
                "themeMode" -> (value as? Number)?.toInt()?.coerceIn(0, 2)
                "defaultVolume" -> (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
                "ambientIntensity" -> (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0.1f, 2.0f)
                "ambientColorPalette" -> (value as? Number)?.toInt()?.coerceIn(0, 12)
                "rememberGroupTimeoutMinutes" -> (value as? Number)?.toInt()?.coerceIn(0, 1440)
                "test_group_position_mode" -> (value as? String)?.uppercase(Locale.ROOT)
                    ?.takeIf { it == "TOP" || it == "BOTTOM" } ?: "BOTTOM"
                "audio_stream_usage_mode" -> (value as? String)?.takeIf { it.isNotBlank() }
                "backupExportPath" -> (value as? String)?.takeIf { it.isNotBlank() }
                "all_services_expanded_categories" -> (value as? String)?.let {
                    ServiceCategoryId.normalizeExpandedEncoded(it)
                }
                else -> value
            }
            if (normalizedValue != null) {
                out[key] = normalizedValue
            }
        }
        if (!includeDeveloperSettings) {
            out["developer_mode_enabled"] = false
            out["test_group_position_mode"] = "BOTTOM"
            out["dev_disable_live_notifications"] = false
            out["playback_logging_active"] = false
        }
        return out
    }

    /**
     * 타종/스톱워치 설정(csat_timer_custom_settings_v2)을 화면 변경 및 기기 이동에 안전하게 정규화합니다.
     */
    fun normalizeCsatTimerSettings(raw: Map<String, Any?>?): Map<String, Any?>? {
        if (raw == null) return null
        val out = linkedMapOf<String, Any?>()
        raw.forEach { (key, value) ->
            if (value == null || key !in PORTABLE_CSAT_TIMER_KEYS) return@forEach
            val normalizedValue: Any? = when (key) {
                "bellVolume", "englishVolume" ->
                    (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
                "keepScreenOn", "mainBellBlurAnim", "prepBellBlurAnim", "scheduledStartActive", "examHallEnabled" ->
                    when (value) {
                        is Boolean -> value
                        is String -> value.toBooleanStrictOrNull()
                        else -> null
                    }
                "themePref" ->
                    (value as? String)?.lowercase(Locale.ROOT)
                        ?.takeIf { it in setOf("auto", "light", "dark", "sepia") } ?: "auto"
                "scheduledStartHm" ->
                    (value as? String)?.takeIf { it.matches(Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")) }
                else -> value as? String
            }
            if (normalizedValue != null) {
                out[key] = normalizedValue
            }
        }

        if (!out.containsKey("examHallEnabled")) {
            val rawEhJson = out["examHallSettings"] as? String
            if (!rawEhJson.isNullOrBlank()) {
                val parsedEnabled = runCatching {
                    JsonParser.parseString(rawEhJson)
                        .asJsonObject
                        .get("enabled")
                        ?.asBoolean
                }.getOrNull()
                if (parsedEnabled != null) {
                    out["examHallEnabled"] = parsedEnabled
                }
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun formatKstDate(timestampMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).apply {
            timeZone = TimeZone.getTimeZone("Asia/Seoul")
        }.format(Date(timestampMs))

    private fun safeNormalizeSoundGroup(group: SoundGroup): SoundGroup {
        val safeName = (group.name as? String)?.trim()?.ifEmpty { "그룹" } ?: "그룹"
        val safeColor = (group.colorHex as? String)?.trim()?.ifEmpty { "#7B61FF" } ?: "#7B61FF"
        val safeDisplayMode = (group.cardDisplayMode as? String)?.trim()?.ifEmpty { "PROGRESS_RING" } ?: "PROGRESS_RING"
        val safeIcon = (group.categoryIcon as? String)?.trim()?.ifEmpty { "BELL" } ?: "BELL"
        return group.copy(
            name = safeName,
            colorHex = safeColor,
            cardDisplayMode = safeDisplayMode,
            categoryIcon = safeIcon
        )
    }

    private fun safeNormalizeCustomSound(sound: CustomSound): CustomSound {
        val safeName = (sound.name as? String)?.trim()?.ifEmpty { "음원" } ?: "음원"
        val safeUri = (sound.uriPath as? String) ?: ""
        val safeCategory = (sound.category as? String)?.trim()?.ifEmpty { "SOUND" } ?: "SOUND"
        return sound.copy(
            name = safeName,
            uriPath = safeUri,
            category = safeCategory
        )
    }

    private fun normalizeScheduleReservationType(sched: SoundSchedule): SoundSchedule {
        val raw = (sched.reservationType as? String)?.trim()?.uppercase(Locale.ROOT)
        val safeType = when {
            raw.isNullOrEmpty() -> "NONE"
            raw == "BELL" || raw == "SOUND" || raw == "NONE" -> raw
            else -> "NONE"
        }
        val rawBellConfigJson = (sched.bellSequenceConfigJson as? String)?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedBellConfigJson = if (rawBellConfigJson != null) {
            runCatching {
                val parsed = gson.fromJson(rawBellConfigJson, CsatSequenceConfig::class.java)
                val valid = CsatSequenceEngine.validateConfig(parsed)
                gson.toJson(valid)
            }.getOrNull() ?: rawBellConfigJson
        } else {
            null
        }
        val normalizedStartNodeId = (sched.bellStartNodeId as? String)?.trim()?.takeIf {
            it.isNotEmpty() && it in CsatEmbeddedData.CUE_NODE_BY_ID
        }
        val safeActiveDays = (sched.activeDays as? List<Int>).orEmpty()
        val safeSoundTracks = (sched.soundTracks as? List<com.example.data.model.SoundTrack>).orEmpty().map { tr ->
            tr.copy(
                soundUri = (tr.soundUri as? String) ?: "",
                soundTitle = (tr.soundTitle as? String) ?: "",
                repeatMode = (tr.repeatMode as? String)?.ifBlank { "COUNT" } ?: "COUNT"
            )
        }
        return sched.copy(
            title = (sched.title as? String) ?: "",
            activeDays = safeActiveDays,
            soundUri = (sched.soundUri as? String) ?: "builtin_chime",
            soundTitle = (sched.soundTitle as? String) ?: "Chime Alert",
            memo = (sched.memo as? String) ?: "",
            audioOutputDevice = (sched.audioOutputDevice as? String)?.ifBlank { "DEFAULT" } ?: "DEFAULT",
            category = (sched.category as? String)?.ifBlank { "SOUND" } ?: "SOUND",
            soundTracks = safeSoundTracks,
            cardDisplayMode = (sched.cardDisplayMode as? String)?.ifBlank { "COUNTDOWN" } ?: "COUNTDOWN",
            badgeText = (sched.badgeText as? String) ?: "",
            reservationType = safeType,
            bellSequenceConfigJson = normalizedBellConfigJson,
            bellStartNodeId = normalizedStartNodeId
        )
    }

    // Gson이 필드 누락 시 Kotlin 기본값을 무시(0 / false / null 대입)하는 문제를 방지하는 DTO 계층
    private data class UserSubjectBackupDto(
        val id: String? = null,
        val curriculumSubjectId: String? = null,
        val areaId: String? = null,
        val name: String? = null,
        val displayName: String? = null,
        val curriculumId: String? = null,
        val sortOrder: Int? = null,
        val isActive: Boolean? = null,
        val createdAt: Long? = null,
        val updatedAt: Long? = null
    ) {
        fun toEntity(now: Long): UserSubjectEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return UserSubjectEntity(
                id = cleanId,
                curriculumSubjectId = curriculumSubjectId?.trim()?.takeIf { it.isNotEmpty() },
                areaId = areaId?.trim()?.ifEmpty { "MATH" } ?: "MATH",
                name = name?.trim()?.ifEmpty { cleanId } ?: cleanId,
                displayName = displayName?.trim()?.takeIf { it.isNotEmpty() },
                curriculumId = curriculumId?.trim()?.takeIf { it.isNotEmpty() },
                sortOrder = sortOrder ?: 0,
                isActive = isActive ?: true,
                createdAt = createdAt ?: now,
                updatedAt = updatedAt ?: now
            )
        }
    }

    private data class SubjectChapterBackupDto(
        val id: String? = null,
        val subjectId: String? = null,
        val curriculumChapterId: String? = null,
        val parentId: String? = null,
        val name: String? = null,
        val level: Int? = null,
        val sortOrder: Int? = null,
        val isActive: Boolean? = null
    ) {
        fun toEntity(): SubjectChapterEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val subjId = subjectId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return SubjectChapterEntity(
                id = cleanId,
                subjectId = subjId,
                curriculumChapterId = curriculumChapterId?.trim()?.takeIf { it.isNotEmpty() },
                parentId = parentId?.trim()?.takeIf { it.isNotEmpty() },
                name = name?.trim()?.ifEmpty { cleanId } ?: cleanId,
                level = (level ?: 1).coerceAtLeast(1),
                sortOrder = sortOrder ?: 0,
                isActive = isActive ?: true
            )
        }
    }

    private data class SubjectGoalBackupDto(
        val id: String? = null,
        val subjectId: String? = null,
        val targetDate: Long? = null,
        val targetDescription: String? = null,
        val isCompleted: Boolean? = null,
        val createdAt: Long? = null,
        val updatedAt: Long? = null
    ) {
        fun toEntity(now: Long): SubjectGoalEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val subjId = subjectId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return SubjectGoalEntity(
                id = cleanId,
                subjectId = subjId,
                targetDate = targetDate,
                targetDescription = targetDescription,
                isCompleted = isCompleted ?: false,
                createdAt = createdAt ?: now,
                updatedAt = updatedAt ?: now
            )
        }
    }

    private data class LearningMaterialRelationBackupDto(
        val id: String? = null,
        val materialId: String? = null,
        val subjectId: String? = null,
        val chapterId: String? = null,
        val relationType: String? = null,
        val createdAt: Long? = null
    ) {
        fun toEntity(now: Long): LearningMaterialRelationEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val matId = materialId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val subjId = subjectId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return LearningMaterialRelationEntity(
                id = cleanId,
                materialId = matId,
                subjectId = subjId,
                chapterId = chapterId?.trim()?.takeIf { it.isNotEmpty() },
                relationType = relationType?.trim()?.ifEmpty { "SUBJECT" } ?: "SUBJECT",
                createdAt = createdAt ?: now
            )
        }
    }

    private data class SubjectChapterProgressBackupDto(
        val id: String? = null,
        val subjectId: String? = null,
        val chapterId: String? = null,
        val status: String? = null,
        val memo: String? = null,
        val updatedAt: Long? = null
    ) {
        fun toEntity(now: Long): SubjectChapterProgressEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val subjId = subjectId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val chId = chapterId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return SubjectChapterProgressEntity(
                id = cleanId,
                subjectId = subjId,
                chapterId = chId,
                status = status?.trim()?.ifEmpty { "NOT_STARTED" } ?: "NOT_STARTED",
                memo = memo,
                updatedAt = updatedAt ?: now
            )
        }
    }

    private data class LearningMaterialBackupDto(
        val id: String? = null,
        val materialType: String? = null,
        val title: String? = null,
        val titleLinkedSourceId: String? = null,
        val institution: String? = null,
        val instructor: String? = null,
        val totalCount: Int? = null,
        val completedCount: Int? = null,
        val problemTotalCount: Int? = null,
        val problemCompletedCount: Int? = null,
        val quickActionTargetsJson: String? = null,
        val seriesConfigJson: String? = null,
        val presetKindsJson: String? = null,
        val customKind: String? = null,
        val selectedAreasJson: String? = null,
        val selectedSubjectIdsJson: String? = null,
        val selectedChapterIdsBySubjectJson: String? = null,
        val linkedMaterialIdsJson: String? = null,
        val studyLogsJson: String? = null,
        val createdAt: Long? = null,
        val updatedAt: Long? = null
    ) {
        fun toEntity(now: Long): LearningMaterialEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return LearningMaterialEntity(
                id = cleanId,
                materialType = materialType?.trim()?.ifEmpty { "COURSE" } ?: "COURSE",
                title = title ?: "",
                titleLinkedSourceId = titleLinkedSourceId?.trim()?.takeIf { it.isNotEmpty() },
                institution = institution ?: "",
                instructor = instructor ?: "",
                totalCount = totalCount ?: 0,
                completedCount = completedCount ?: 0,
                problemTotalCount = problemTotalCount ?: 0,
                problemCompletedCount = problemCompletedCount ?: 0,
                quickActionTargetsJson = quickActionTargetsJson?.ifBlank { "[]" } ?: "[]",
                seriesConfigJson = seriesConfigJson,
                presetKindsJson = presetKindsJson?.ifBlank { "[]" } ?: "[]",
                customKind = customKind ?: "",
                selectedAreasJson = selectedAreasJson?.ifBlank { "[]" } ?: "[]",
                selectedSubjectIdsJson = selectedSubjectIdsJson?.ifBlank { "[]" } ?: "[]",
                selectedChapterIdsBySubjectJson = selectedChapterIdsBySubjectJson?.ifBlank { "{}" } ?: "{}",
                linkedMaterialIdsJson = linkedMaterialIdsJson?.ifBlank { "[]" } ?: "[]",
                studyLogsJson = studyLogsJson?.ifBlank { "[]" } ?: "[]",
                createdAt = createdAt ?: now,
                updatedAt = updatedAt ?: now
            )
        }
    }

    private data class LearningRecordBackupDto(
        val id: String? = null,
        val materialId: String? = null,
        val materialTitleSnapshot: String? = null,
        val subjectId: String? = null,
        val linkedSubjectIdsCsv: String? = null,
        val chapterId: String? = null,
        val startedAt: Long? = null,
        val completedAt: Long? = null,
        val durationSeconds: Long? = null,
        val amountStudied: Int? = null,
        val content: String? = null,
        val createdAt: Long? = null,
        val logDate: String? = null,
        val memo: String? = null,
        val sourceType: String? = null,
        val planId: String? = null,
        val planItemId: String? = null
    ) {
        fun toEntity(now: Long): LearningRecordEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val cleanMatId = materialId?.trim()?.takeIf { it.isNotEmpty() }
            val cleanPlanId = planId?.trim()?.takeIf { it.isNotEmpty() }
            val cleanPlanItemId = planItemId?.trim()?.takeIf { it.isNotEmpty() }
            val resolvedSourceType = sourceType?.trim()?.takeIf { it.isNotEmpty() }
                ?: when {
                    cleanPlanId != null || cleanPlanItemId != null -> LearningRecordSourceType.STUDY_PLAN.name
                    cleanMatId == null -> LearningRecordSourceType.DIRECT.name
                    else -> LearningRecordSourceType.MATERIAL_LOG.name
                }
            return LearningRecordEntity(
                id = cleanId,
                materialId = cleanMatId,
                materialTitleSnapshot = materialTitleSnapshot ?: "",
                subjectId = subjectId?.trim()?.takeIf { it.isNotEmpty() },
                linkedSubjectIdsCsv = linkedSubjectIdsCsv ?: "",
                chapterId = chapterId?.trim()?.takeIf { it.isNotEmpty() },
                startedAt = startedAt,
                completedAt = completedAt,
                durationSeconds = (durationSeconds ?: 0L).coerceAtLeast(0L),
                amountStudied = (amountStudied ?: 0).coerceAtLeast(0),
                content = content,
                createdAt = createdAt ?: now,
                logDate = logDate ?: "",
                memo = memo,
                sourceType = resolvedSourceType,
                planId = cleanPlanId,
                planItemId = cleanPlanItemId
            )
        }
    }

    private data class LearningRecordSubjectBackupDto(
        val recordId: String? = null,
        val subjectId: String? = null
    ) {
        fun toEntity(): LearningRecordSubjectEntity? {
            val recId = recordId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val subjId = subjectId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return LearningRecordSubjectEntity(recordId = recId, subjectId = subjId)
        }
    }

    private data class StudyPlanBackupDto(
        val id: String? = null,
        val title: String? = null,
        val subjectId: String? = null,
        val materialId: String? = null,
        val chapterId: String? = null,
        val targetDate: Long? = null,
        val plannedDurationMinutes: Int? = null,
        val plannedAmount: Int? = null,
        val isCompleted: Boolean? = null,
        val memo: String? = null,
        val createdAt: Long? = null,
        val updatedAt: Long? = null
    ) {
        fun toEntity(now: Long): StudyPlanEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return StudyPlanEntity(
                id = cleanId,
                title = title ?: "",
                subjectId = subjectId?.trim()?.takeIf { it.isNotEmpty() },
                materialId = materialId?.trim()?.takeIf { it.isNotEmpty() },
                chapterId = chapterId?.trim()?.takeIf { it.isNotEmpty() },
                targetDate = targetDate,
                plannedDurationMinutes = (plannedDurationMinutes ?: 30).coerceAtLeast(0),
                plannedAmount = (plannedAmount ?: 0).coerceAtLeast(0),
                isCompleted = isCompleted ?: false,
                memo = memo,
                createdAt = createdAt ?: now,
                updatedAt = updatedAt ?: now
            )
        }
    }

    private data class StudyPlanItemBackupDto(
        val id: String? = null,
        val planId: String? = null,
        val sortOrder: Int? = null,
        val subjectId: String? = null,
        val materialId: String? = null,
        val chapterId: String? = null,
        val targetAmount: Int? = null,
        val targetUnit: String? = null,
        val plannedDurationMinutes: Int? = null,
        val memo: String? = null
    ) {
        fun toEntity(): StudyPlanItemEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val cleanPlanId = planId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return StudyPlanItemEntity(
                id = cleanId,
                planId = cleanPlanId,
                sortOrder = (sortOrder ?: 0).coerceAtLeast(0),
                subjectId = subjectId?.trim()?.takeIf { it.isNotEmpty() },
                materialId = materialId?.trim()?.takeIf { it.isNotEmpty() },
                chapterId = chapterId?.trim()?.takeIf { it.isNotEmpty() },
                targetAmount = (targetAmount ?: 0).coerceAtLeast(0),
                targetUnit = targetUnit?.trim()?.ifEmpty { "COUNT" } ?: "COUNT",
                plannedDurationMinutes = (plannedDurationMinutes ?: 0).coerceAtLeast(0),
                memo = memo
            )
        }
    }

    private data class MigrationQuarantineBackupDto(
        val id: String? = null,
        val migrationKey: String? = null,
        val sourceType: String? = null,
        val sourceId: String? = null,
        val sourcePayload: String? = null,
        val errorCode: String? = null,
        val errorMessage: String? = null,
        val createdAt: Long? = null,
        val resolvedAt: Long? = null
    ) {
        fun toEntity(now: Long): MigrationQuarantineEntity? {
            val cleanId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return MigrationQuarantineEntity(
                id = cleanId,
                migrationKey = migrationKey?.trim()?.ifEmpty { "backup_restore" } ?: "backup_restore",
                sourceType = sourceType?.trim()?.ifEmpty { "UNKNOWN" } ?: "UNKNOWN",
                sourceId = sourceId?.trim().orEmpty(),
                sourcePayload = sourcePayload ?: "",
                errorCode = errorCode?.trim()?.ifEmpty { "UNKNOWN" } ?: "UNKNOWN",
                errorMessage = errorMessage ?: "",
                createdAt = createdAt ?: now,
                resolvedAt = resolvedAt
            )
        }
    }

    private data class PlannerItemBackupDto(
        val id: Long? = null,
        val year: Int? = null,
        val month: Int? = null,
        val day: Int? = null,
        val content: String? = null,
        val isHighlighted: Boolean? = null,
        val colorHex: String? = null
    ) {
        fun toEntity(): PlannerItem? {
            val y = year ?: return null
            val m = month ?: return null
            val d = day ?: return null
            if (y !in 1970..2200 || m !in 1..12) return null
            val maxDay = PlannerDate.daysInMonth(y, m)
            if (d !in 1..maxDay) return null
            val cleanContent = content?.trim().orEmpty()
            return PlannerItem(
                id = (id ?: 0L).coerceAtLeast(0L),
                year = y,
                month = m,
                day = d,
                content = cleanContent,
                isHighlighted = isHighlighted ?: false,
                colorHex = colorHex?.trim().orEmpty()
            )
        }
    }

    private data class WeeklyRoutineBackupDto(
        val id: Long? = null,
        val content: String? = null,
        val type: String? = null,
        val dayOfWeek: Int? = null,
        val startHour: Int? = null,
        val startMinute: Int? = null,
        val endHour: Int? = null,
        val endMinute: Int? = null,
        val colorHex: String? = null
    ) {
        fun toEntity(): WeeklyRoutineItem? {
            val dow = dayOfWeek ?: return null
            if (dow !in 1..7) return null
            val sh = (startHour ?: 0).coerceIn(0, 23)
            val sm = (startMinute ?: 0).coerceIn(0, 59)
            val eh = (endHour ?: sh).coerceIn(0, 23)
            val em = (endMinute ?: sm).coerceIn(0, 59)
            val startTotal = sh * 60 + sm
            val endTotal = eh * 60 + em
            val fixedEndTotal = if (endTotal > startTotal) endTotal else (startTotal + 60).coerceAtMost(23 * 60 + 59)
            return WeeklyRoutineItem(
                id = (id ?: 0L).coerceAtLeast(0L),
                content = content?.trim().orEmpty(),
                type = RoutineType.fromNameOrDefault(type),
                dayOfWeek = dow,
                startHour = sh,
                startMinute = sm,
                endHour = fixedEndTotal / 60,
                endMinute = fixedEndTotal % 60,
                colorHex = colorHex?.trim().orEmpty()
            )
        }
    }

    fun sanitizeLearningBackupBundle(bundle: LearningBackupBundle): LearningBackupBundle {
        val now = System.currentTimeMillis()
        val quarantinesById = linkedMapOf<String, MigrationQuarantineEntity>()
        (bundle.migrationQuarantines as? List<MigrationQuarantineEntity>).orEmpty().forEach { q ->
            val qId = (q.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            quarantinesById[qId] = q.copy(
                id = qId,
                migrationKey = (q.migrationKey as? String)?.trim()?.ifEmpty { "backup_restore" } ?: "backup_restore",
                sourceType = (q.sourceType as? String)?.trim()?.ifEmpty { "UNKNOWN" } ?: "UNKNOWN",
                sourceId = (q.sourceId as? String)?.trim().orEmpty(),
                sourcePayload = (q.sourcePayload as? String) ?: "",
                errorCode = (q.errorCode as? String)?.trim()?.ifEmpty { "UNKNOWN" } ?: "UNKNOWN",
                errorMessage = (q.errorMessage as? String) ?: ""
            )
        }

        val safeSubjects = (bundle.subjects as? List<UserSubjectEntity>).orEmpty().mapNotNull { s ->
            val id = (s.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            s.copy(
                id = id,
                areaId = (s.areaId as? String)?.trim()?.ifEmpty { "MATH" } ?: "MATH",
                name = (s.name as? String)?.ifBlank { id } ?: id
            )
        }
        val safeChapters = (bundle.chapters as? List<SubjectChapterEntity>).orEmpty().mapNotNull { c ->
            val id = (c.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val subjId = (c.subjectId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            c.copy(
                id = id,
                subjectId = subjId,
                name = (c.name as? String)?.ifBlank { id } ?: id
            )
        }
        val safeGoals = (bundle.goals as? List<SubjectGoalEntity>).orEmpty().mapNotNull { g ->
            val id = (g.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val subjId = (g.subjectId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            g.copy(id = id, subjectId = subjId)
        }
        val safeRelations = (bundle.relations as? List<LearningMaterialRelationEntity>).orEmpty().mapNotNull { r ->
            val id = (r.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val matId = (r.materialId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val subjId = (r.subjectId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            r.copy(
                id = id,
                materialId = matId,
                subjectId = subjId,
                relationType = (r.relationType as? String)?.trim()?.ifEmpty { "SUBJECT" } ?: "SUBJECT"
            )
        }
        val safeChapterProgress = (bundle.chapterProgress as? List<SubjectChapterProgressEntity>).orEmpty().mapNotNull { cp ->
            val id = (cp.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val subjId = (cp.subjectId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val chId = (cp.chapterId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            cp.copy(
                id = id,
                subjectId = subjId,
                chapterId = chId,
                status = (cp.status as? String)?.trim()?.ifEmpty { "NOT_STARTED" } ?: "NOT_STARTED"
            )
        }

        val consolidatedRecordsById = linkedMapOf<String, LearningRecordEntity>()
        (bundle.records as? List<LearningRecordEntity>).orEmpty().forEach { rec ->
            val id = (rec.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            val existingDate = (rec.logDate as? String)?.trim().orEmpty()
            val fallbackTs = listOfNotNull(
                rec.createdAt.takeIf { it > 0L },
                rec.completedAt?.takeIf { it > 0L },
                rec.startedAt?.takeIf { it > 0L }
            ).firstOrNull()
            val resolvedLogDate = existingDate.ifEmpty {
                fallbackTs?.let(::formatKstDate) ?: ""
            }
            val cleanMatId = rec.materialId?.trim()?.takeIf { it.isNotEmpty() }
            val cleanPlanId = rec.planId?.trim()?.takeIf { it.isNotEmpty() }
            val cleanPlanItemId = rec.planItemId?.trim()?.takeIf { it.isNotEmpty() }
            val resolvedSourceType = (rec.sourceType as? String)?.trim()?.takeIf { it.isNotEmpty() }
                ?: when {
                    cleanPlanId != null || cleanPlanItemId != null -> LearningRecordSourceType.STUDY_PLAN.name
                    cleanMatId == null -> LearningRecordSourceType.DIRECT.name
                    else -> LearningRecordSourceType.MATERIAL_LOG.name
                }
            consolidatedRecordsById[id] = rec.copy(
                id = id,
                materialId = cleanMatId,
                materialTitleSnapshot = (rec.materialTitleSnapshot as? String) ?: "",
                linkedSubjectIdsCsv = (rec.linkedSubjectIdsCsv as? String) ?: "",
                logDate = resolvedLogDate,
                sourceType = resolvedSourceType,
                planId = cleanPlanId,
                planItemId = cleanPlanItemId
            )
        }

        // v17 이전 백업 JSON의 materials[*].studyLogsJson 잔여 로그를 엄격 파싱해 learning_records에 통합하고,
        // 오류가 없는 자료만 studyLogsJson을 비우며, 파싱 실패/충돌 로그는 격리 테이블에 원본 보존
        val safeMaterials = (bundle.materials as? List<LearningMaterialEntity>).orEmpty().mapNotNull { m ->
            val id = (m.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val normalizedMaterial = m.copy(
                id = id,
                materialType = (m.materialType as? String)?.trim()?.ifEmpty { "COURSE" } ?: "COURSE",
                title = (m.title as? String) ?: "",
                institution = (m.institution as? String) ?: "",
                instructor = (m.instructor as? String) ?: "",
                quickActionTargetsJson = (m.quickActionTargetsJson as? String)?.ifBlank { "[]" } ?: "[]",
                presetKindsJson = (m.presetKindsJson as? String)?.ifBlank { "[]" } ?: "[]",
                customKind = (m.customKind as? String) ?: "",
                selectedAreasJson = (m.selectedAreasJson as? String)?.ifBlank { "[]" } ?: "[]",
                selectedSubjectIdsJson = (m.selectedSubjectIdsJson as? String)?.ifBlank { "[]" } ?: "[]",
                selectedChapterIdsBySubjectJson = (m.selectedChapterIdsBySubjectJson as? String)?.ifBlank { "{}" } ?: "{}",
                linkedMaterialIdsJson = (m.linkedMaterialIdsJson as? String)?.ifBlank { "[]" } ?: "[]",
                studyLogsJson = (m.studyLogsJson as? String)?.ifBlank { "[]" } ?: "[]"
            )
            val parseResult = LegacyStudyLogParser.parse(
                rawStudyLogsJson = normalizedMaterial.studyLogsJson,
                materialId = normalizedMaterial.id,
                fallbackCreatedAt = normalizedMaterial.createdAt
            )
            if (parseResult.valid.isNotEmpty()) {
                val domainMat = LearningMaterialEntityCodec.toDomain(normalizedMaterial)
                parseResult.valid.forEach { parsed ->
                    val log = parsed.entry
                    if (log.id !in consolidatedRecordsById) {
                        consolidatedRecordsById[log.id] = studyLogToLearningRecordEntity(
                            material = domainMat,
                            log = log
                        )
                    }
                }
            }
            if (parseResult.quarantined.isNotEmpty()) {
                parseResult.quarantined.forEach { q ->
                    val qId = "backup_mat_${normalizedMaterial.id}_${q.index}_${q.errorCode}"
                    quarantinesById[qId] = MigrationQuarantineEntity(
                        id = qId,
                        migrationKey = "backup_restore",
                        sourceType = "BACKUP_MATERIAL_STUDY_LOG",
                        sourceId = normalizedMaterial.id,
                        sourcePayload = q.rawPayload,
                        errorCode = q.errorCode,
                        errorMessage = q.errorMessage,
                        createdAt = now
                    )
                }
                normalizedMaterial
            } else {
                normalizedMaterial.copy(studyLogsJson = "[]")
            }
        }

        val safeStudyPlans = (bundle.studyPlans as? List<StudyPlanEntity>).orEmpty().mapNotNull { p ->
            val id = (p.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            p.copy(
                id = id,
                title = (p.title as? String) ?: "",
                subjectId = p.subjectId?.trim()?.takeIf { it.isNotEmpty() },
                materialId = p.materialId?.trim()?.takeIf { it.isNotEmpty() },
                chapterId = p.chapterId?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
        val validPlanIds = safeStudyPlans.mapTo(hashSetOf()) { it.id }

        val rawItems = (bundle.studyPlanItems as? List<StudyPlanItemEntity>).orEmpty().mapNotNull { item ->
            val id = (item.id as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val planId = (item.planId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            item.copy(
                id = id,
                planId = planId,
                subjectId = item.subjectId?.trim()?.takeIf { it.isNotEmpty() },
                materialId = item.materialId?.trim()?.takeIf { it.isNotEmpty() },
                chapterId = item.chapterId?.trim()?.takeIf { it.isNotEmpty() },
                targetUnit = (item.targetUnit as? String)?.trim()?.ifEmpty { "COUNT" } ?: "COUNT"
            )
        }

        // FK(StudyPlanItemEntity -> StudyPlanEntity) 위반 방지를 위해 부모 계획이 없는 고아 항목은 격리 후 제외
        val sanitizedItems = mutableListOf<StudyPlanItemEntity>()
        rawItems.forEach { item ->
            if (item.planId !in validPlanIds) {
                val qId = "backup_orphan_plan_item_${item.id}"
                quarantinesById[qId] = MigrationQuarantineEntity(
                    id = qId,
                    migrationKey = "backup_restore",
                    sourceType = "BACKUP_STUDY_PLAN_ITEM",
                    sourceId = item.id,
                    sourcePayload = gson.toJson(item),
                    errorCode = "ORPHAN_REFERENCE",
                    errorMessage = "StudyPlanItem '${item.id}' references missing planId '${item.planId}'",
                    createdAt = now
                )
            } else {
                sanitizedItems.add(item)
            }
        }

        // 구버전(v18 이하) 백업의 단일 연결 study_plans 를 study_plan_items 기본 항목으로 자동 변환
        val existingItemPlanIds = sanitizedItems.mapTo(hashSetOf()) { it.planId }
        safeStudyPlans.forEach { plan ->
            val hasSingleLink = plan.subjectId != null || plan.materialId != null || plan.chapterId != null
            if (hasSingleLink && plan.id !in existingItemPlanIds) {
                sanitizedItems.add(
                    StudyPlanItemEntity(
                        id = "item_${plan.id}",
                        planId = plan.id,
                        sortOrder = 0,
                        subjectId = plan.subjectId,
                        materialId = plan.materialId,
                        chapterId = plan.chapterId,
                        targetAmount = plan.plannedAmount.coerceAtLeast(0),
                        targetUnit = "COUNT",
                        plannedDurationMinutes = plan.plannedDurationMinutes.coerceAtLeast(0),
                        memo = plan.memo
                    )
                )
            }
        }

        val validPlanItemIds = sanitizedItems.mapTo(hashSetOf()) { it.id }
        val validMaterialIds = safeMaterials.mapTo(hashSetOf()) { it.id }
        val safeRecords = consolidatedRecordsById.values.map { rec ->
            var cleaned = rec
            if (safeStudyPlans.isNotEmpty() && cleaned.planId != null && cleaned.planId !in validPlanIds) {
                val qId = "backup_orphan_record_plan_${cleaned.id}"
                quarantinesById[qId] = MigrationQuarantineEntity(
                    id = qId,
                    migrationKey = "backup_restore",
                    sourceType = "BACKUP_LEARNING_RECORD",
                    sourceId = cleaned.id,
                    sourcePayload = gson.toJson(cleaned),
                    errorCode = "ORPHAN_REFERENCE",
                    errorMessage = "LearningRecord '${cleaned.id}' references missing planId '${cleaned.planId}'",
                    createdAt = now
                )
                cleaned = cleaned.copy(planId = null)
            }
            if ((safeStudyPlans.isNotEmpty() || sanitizedItems.isNotEmpty()) &&
                cleaned.planItemId != null &&
                cleaned.planItemId !in validPlanItemIds
            ) {
                val qId = "backup_orphan_record_item_${cleaned.id}"
                quarantinesById[qId] = MigrationQuarantineEntity(
                    id = qId,
                    migrationKey = "backup_restore",
                    sourceType = "BACKUP_LEARNING_RECORD",
                    sourceId = cleaned.id,
                    sourcePayload = gson.toJson(cleaned),
                    errorCode = "ORPHAN_REFERENCE",
                    errorMessage = "LearningRecord '${cleaned.id}' references missing planItemId '${cleaned.planItemId}'",
                    createdAt = now
                )
                cleaned = cleaned.copy(planItemId = null)
            }
            if (safeMaterials.isNotEmpty() && cleaned.materialId != null && cleaned.materialId !in validMaterialIds) {
                val qId = "backup_orphan_record_mat_${cleaned.id}"
                quarantinesById[qId] = MigrationQuarantineEntity(
                    id = qId,
                    migrationKey = "backup_restore",
                    sourceType = "BACKUP_LEARNING_RECORD",
                    sourceId = cleaned.id,
                    sourcePayload = gson.toJson(cleaned),
                    errorCode = "ORPHAN_REFERENCE",
                    errorMessage = "LearningRecord '${cleaned.id}' references missing materialId '${cleaned.materialId}'",
                    createdAt = now
                )
            }
            cleaned
        }

        val rawRecordSubjects = (bundle.recordSubjects as? List<LearningRecordSubjectEntity>).orEmpty().mapNotNull { rs ->
            val recId = (rs.recordId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val subjId = (rs.subjectId as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            LearningRecordSubjectEntity(recordId = recId, subjectId = subjId)
        }
        val safeRecordSubjects = buildSet {
            addAll(rawRecordSubjects)
            safeRecords.forEach { rec ->
                rec.allSubjectIds.forEach { sid ->
                    add(LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid))
                }
            }
        }.toList()

        val plannerByDate = linkedMapOf<Triple<Int, Int, Int>, PlannerItem>()
        (bundle.plannerItems as? List<PlannerItem>).orEmpty().forEach { item ->
            if (item.year !in 1970..2200 || item.month !in 1..12) return@forEach
            val maxDay = PlannerDate.daysInMonth(item.year, item.month)
            if (item.day !in 1..maxDay) return@forEach
            val key = Triple(item.year, item.month, item.day)
            val clean = item.copy(
                id = item.id.coerceAtLeast(0L),
                content = (item.content as? String)?.trim().orEmpty(),
                colorHex = (item.colorHex as? String)?.trim().orEmpty()
            )
            plannerByDate[key] = clean
        }

        val safeWeeklyRoutines = (bundle.weeklyRoutines as? List<WeeklyRoutineItem>).orEmpty().mapNotNull { item ->
            if (item.dayOfWeek !in 1..7) return@mapNotNull null
            val sh = item.startHour.coerceIn(0, 23)
            val sm = item.startMinute.coerceIn(0, 59)
            val startTotal = sh * 60 + sm
            val rawEndTotal = item.endHour.coerceIn(0, 23) * 60 + item.endMinute.coerceIn(0, 59)
            val fixedEndTotal = if (rawEndTotal > startTotal) rawEndTotal else (startTotal + 60).coerceAtMost(23 * 60 + 59)
            item.copy(
                id = item.id.coerceAtLeast(0L),
                content = (item.content as? String)?.trim().orEmpty(),
                type = item.type ?: RoutineType.BLOCK,
                startHour = sh,
                startMinute = sm,
                endHour = fixedEndTotal / 60,
                endMinute = fixedEndTotal % 60,
                colorHex = (item.colorHex as? String)?.trim().orEmpty()
            )
        }

        return LearningBackupBundle(
            subjects = safeSubjects,
            chapters = safeChapters,
            goals = safeGoals,
            relations = safeRelations,
            chapterProgress = safeChapterProgress,
            materials = safeMaterials,
            records = safeRecords,
            recordSubjects = safeRecordSubjects,
            studyPlans = safeStudyPlans,
            studyPlanItems = sanitizedItems,
            migrationQuarantines = quarantinesById.values.toList(),
            plannerItems = plannerByDate.values.toList(),
            weeklyRoutines = safeWeeklyRoutines,
            hasPlannerItemsSection = bundle.hasPlannerItemsSection,
            hasWeeklyRoutinesSection = bundle.hasWeeklyRoutinesSection
        )
    }

    private fun safeNormalizeBackupData(data: BackupData?): BackupData? {
        if (data == null) return null
        val normalizedGroups = (data.groups as? List<SoundGroup>).orEmpty().map { safeNormalizeSoundGroup(it) }
        val normalizedSchedules = (data.schedules as? List<SoundSchedule>).orEmpty().map { sched ->
            normalizeScheduleReservationType(sched)
        }
        val normalizedSounds = (data.customSounds as? List<CustomSound>).orEmpty().map { safeNormalizeCustomSound(it) }
        return BackupData(
            version = data.version.coerceAtLeast(1),
            groups = normalizedGroups,
            schedules = normalizedSchedules,
            customSounds = normalizedSounds,
            settings = normalizeAppSettings(data.settings, includeDeveloperSettings = true),
            csatTimerSettings = normalizeCsatTimerSettings(data.csatTimerSettings),
            learningData = data.learningData?.let { sanitizeLearningBackupBundle(it) },
            manifest = data.manifest
        )
    }

    private fun isZipFile(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            return uri.path?.lowercase(Locale.getDefault())?.endsWith(".zip") == true
        }
        val mimeType = context.contentResolver.getType(uri)
        if (mimeType == "application/zip" || mimeType == "application/x-zip-compressed") return true

        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        val name = cursor.getString(nameIndex)
                        if (name != null && name.lowercase(Locale.getDefault()).endsWith(".zip")) {
                            return true
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        if (uri.path?.lowercase(Locale.getDefault())?.endsWith(".zip") == true) return true
        return false
    }

    private fun isMediaUri(uriStr: String?): Boolean {
        if (uriStr.isNullOrEmpty()) return false
        return uriStr.startsWith("content:") || uriStr.startsWith("file:") || uriStr.startsWith("/")
    }

    private fun getImageExtension(context: Context, uriStr: String): String {
        try {
            val uri = Uri.parse(uriStr)
            val type = context.contentResolver.getType(uri)
            if (type != null) {
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
                if (!ext.isNullOrEmpty()) return ext.lowercase(Locale.getDefault())
            }
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1) {
                        val displayName = cursor.getString(nameIdx)
                        if (displayName != null && displayName.contains(".")) {
                            return displayName.substringAfterLast(".").lowercase(Locale.getDefault())
                        }
                    }
                }
            }
            val path = uri.path
            if (path != null && path.contains(".")) {
                val ext = path.substringAfterLast(".").lowercase(Locale.getDefault())
                if (ext.length in 2..4) return ext
            }
        } catch (_: Exception) {
        }
        return "jpg"
    }

    suspend fun exportData(
        context: Context,
        groups: List<SoundGroup>,
        schedules: List<SoundSchedule>,
        customSounds: List<CustomSound>,
        customUriStr: String? = null,
        settingsMap: Map<String, *>? = null,
        csatTimerSettingsMap: Map<String, *>? = null,
        includeDeveloperSettings: Boolean = false,
        learningData: LearningBackupBundle? = null,
        writableDatabase: SupportSQLiteDatabase? = null,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): ExportResult {
        return exportBackupSelective(
            context = context,
            groups = groups,
            schedules = schedules,
            customSounds = customSounds,
            customUriStr = customUriStr,
            settingsMap = settingsMap,
            csatTimerSettingsMap = csatTimerSettingsMap,
            includeDeveloperSettings = includeDeveloperSettings,
            learningData = learningData,
            writableDatabase = writableDatabase,
            onProgress = onProgress
        )
    }

    suspend fun exportBackupSelective(
        context: Context,
        groups: List<SoundGroup>,
        schedules: List<SoundSchedule>,
        customSounds: List<CustomSound>,
        customUriStr: String? = null,
        settingsMap: Map<String, *>? = null,
        csatTimerSettingsMap: Map<String, *>? = null,
        includeDeveloperSettings: Boolean = false,
        learningData: LearningBackupBundle? = null,
        writableDatabase: SupportSQLiteDatabase? = null,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): ExportResult = withContext(Dispatchers.IO) {
        val uriMapping = mutableMapOf<String, String>()
        var tempSnapshotFile: File? = null
        try {
            if (groups.isNotEmpty() || schedules.isNotEmpty() || customSounds.isNotEmpty() || learningData != null) {
                onProgress?.invoke(
                    context.tr(
                        "백업 항목 구성 완료 (예약 ${schedules.size}개, 그룹 ${groups.size}개, 음원 ${customSounds.size}개)",
                        "Backup prepared (${schedules.size} schedules, ${groups.size} groups, ${customSounds.size} sounds)"
                    ),
                    0.15f
                )
            }

            val timestamp = kstNowFormatted("yyyyMMdd_HHmmss")

            @Suppress("UNCHECKED_CAST")
            val filteredSettings = normalizeAppSettings(
                raw = settingsMap as? Map<String, Any?>,
                includeDeveloperSettings = includeDeveloperSettings
            )
            @Suppress("UNCHECKED_CAST")
            val normalizedCsatSettings = normalizeCsatTimerSettings(
                raw = csatTimerSettingsMap as? Map<String, Any?>
            )

            val normalizedExportSchedules = schedules.map { normalizeScheduleReservationType(it) }

            val fileName = "SoundAlarmBackup_$timestamp.zip"
            val mimeType = "application/zip"

            var outputStream: OutputStream? = null
            if (!customUriStr.isNullOrEmpty()) {
                try {
                    val treeUri = Uri.parse(customUriStr)
                    if (treeUri.scheme == "file" && treeUri.path != null) {
                        val target = File(treeUri.path!!)
                        val outFile = if (target.isDirectory) File(target, fileName) else target
                        outFile.parentFile?.mkdirs()
                        outputStream = FileOutputStream(outFile)
                    } else {
                        val dir = DocumentFile.fromTreeUri(context, treeUri)
                        val newFile = dir?.createFile(mimeType, fileName)
                        if (newFile != null) {
                            outputStream = context.contentResolver.openOutputStream(newFile.uri)
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            if (outputStream == null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val contentValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }
                    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                        ?: return@withContext ExportResult(false)
                    outputStream = context.contentResolver.openOutputStream(uri)
                        ?: return@withContext ExportResult(false)
                } else {
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (!downloadsDir.exists()) downloadsDir.mkdirs()
                    val file = File(downloadsDir, fileName)
                    try {
                        outputStream = FileOutputStream(file)
                    } catch (_: Exception) {
                        return@withContext ExportResult(false)
                    }
                }
            }

            onProgress?.invoke(context.tr("백업 아카이브 작성 중...", "Creating backup archive..."), 0.45f)
            outputStream.use { os ->
                ZipOutputStream(os).use { zos ->
                    val manifestFiles = linkedMapOf<String, BackupManifestFile>()

                    // 1. Prepare updated custom sounds with deterministic ZIP filenames
                    val usedNames = mutableSetOf<String>()
                    val titleToFilenameMap = mutableMapOf<String, String>()
                    val updatedCustomSounds = customSounds.map { sound ->
                        if (!sound.isBuiltIn) {
                            var cleanName = sound.name
                            if (!cleanName.contains(".")) {
                                val uri = try { Uri.parse(sound.uriPath) } catch (_: Exception) { null }
                                val audioMime = uri?.let { context.contentResolver.getType(it) }
                                val ext = audioMime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                                if (ext != null) cleanName += ".$ext"
                            }
                            cleanName = cleanName.substringAfterLast('/')

                            var finalName = cleanName
                            var count = 1
                            val nameWithoutExt = finalName.substringBeforeLast(".", finalName)
                            val ext = if (finalName.contains(".")) "." + finalName.substringAfterLast(".") else ""
                            while (usedNames.contains(finalName)) {
                                finalName = "${nameWithoutExt}_$count$ext"
                                count++
                            }
                            usedNames.add(finalName)

                            uriMapping[sound.uriPath] = finalName
                            titleToFilenameMap[sound.name] = finalName
                            titleToFilenameMap[sound.uriPath] = finalName
                            titleToFilenameMap[sound.uriPath.substringAfterLast('/')] = finalName
                            sound.copy(uriPath = finalName)
                        } else {
                            sound
                        }
                    }

                    // 2. Prepare Group Images & Schedule Images for ZIP
                    val groupImageFileMap = mutableMapOf<Long, Pair<String, String>>()
                    val updatedGroups = groups.map { group ->
                        if (isMediaUri(group.imageUri)) {
                            val ext = getImageExtension(context, group.imageUri!!)
                            val entryName = "group_img_${group.id}_${System.currentTimeMillis()}.$ext"
                            groupImageFileMap[group.id] = Pair(group.imageUri!!, entryName)
                            group.copy(imageUri = entryName)
                        } else {
                            group
                        }
                    }

                    val scheduleImageFileMap = mutableMapOf<Long, Pair<String, String>>()
                    val updatedSchedules = normalizedExportSchedules.map { sched ->
                        val mappedSoundUri = uriMapping[sched.soundUri]
                            ?: titleToFilenameMap[sched.soundUri]
                            ?: titleToFilenameMap[sched.soundTitle]
                            ?: titleToFilenameMap[sched.soundUri?.substringAfterLast('/')]
                            ?: sched.soundUri
                        val normalizedTracks = sched.soundTracks.map { track ->
                            val trMapped = uriMapping[track.soundUri]
                                ?: titleToFilenameMap[track.soundUri]
                                ?: titleToFilenameMap[track.soundTitle]
                                ?: titleToFilenameMap[track.soundUri.substringAfterLast('/')]
                                ?: track.soundUri
                            track.copy(soundUri = trMapped)
                        }

                        if (isMediaUri(sched.imageUri)) {
                            val ext = getImageExtension(context, sched.imageUri!!)
                            val entryName = "schedule_img_${sched.id}_${System.currentTimeMillis()}.$ext"
                            scheduleImageFileMap[sched.id] = Pair(sched.imageUri!!, entryName)
                            sched.copy(
                                soundUri = mappedSoundUri,
                                soundTracks = normalizedTracks,
                                imageUri = entryName,
                                reservationType = sched.normalizedReservationType()
                            )
                        } else {
                            sched.copy(
                                soundUri = mappedSoundUri,
                                soundTracks = normalizedTracks,
                                reservationType = sched.normalizedReservationType()
                            )
                        }
                    }

                    // 3. Root JSON entries (backward compatible with legacy v1~v3 importers)
                    val alarmsData = BackupData(
                        version = 4,
                        groups = updatedGroups,
                        schedules = updatedSchedules,
                        customSounds = updatedCustomSounds,
                        settings = null
                    )
                    writeHashedZipEntry(
                        zos,
                        "alarms_backup.json",
                        gson.toJson(alarmsData).toByteArray(Charsets.UTF_8),
                        manifestFiles
                    )

                    if (filteredSettings != null || normalizedCsatSettings != null) {
                        val settingsData = BackupData(
                            version = 4,
                            groups = emptyList(),
                            schedules = emptyList(),
                            customSounds = emptyList(),
                            settings = filteredSettings,
                            csatTimerSettings = normalizedCsatSettings
                        )
                        writeHashedZipEntry(
                            zos,
                            "settings_backup.json",
                            gson.toJson(settingsData).toByteArray(Charsets.UTF_8),
                            manifestFiles
                        )
                    }

                    val legacyBackupData = BackupData(
                        version = 4,
                        groups = updatedGroups,
                        schedules = updatedSchedules,
                        customSounds = updatedCustomSounds,
                        settings = filteredSettings,
                        csatTimerSettings = normalizedCsatSettings
                    )
                    writeHashedZipEntry(
                        zos,
                        "backup.json",
                        gson.toJson(legacyBackupData).toByteArray(Charsets.UTF_8),
                        manifestFiles
                    )

                    // 4. Unified Learning Data (data/*.json & UTF-8 BOM csv/*.csv)
                    if (learningData != null) {
                        onProgress?.invoke(
                            context.tr("학습 데이터 JSON/CSV 기록 중...", "Writing learning data JSON & CSV..."),
                            0.55f
                        )
                        writeHashedZipEntry(zos, "data/subjects.json", gson.toJson(learningData.subjects).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/chapters.json", gson.toJson(learningData.chapters).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/goals.json", gson.toJson(learningData.goals).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/chapter_progress.json", gson.toJson(learningData.chapterProgress).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/materials.json", gson.toJson(learningData.materials).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/relations.json", gson.toJson(learningData.relations).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/learning_records.json", gson.toJson(learningData.records).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/record_subjects.json", gson.toJson(learningData.recordSubjects).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/study_plans.json", gson.toJson(learningData.studyPlans).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/study_plan_items.json", gson.toJson(learningData.studyPlanItems).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/migration_quarantines.json", gson.toJson(learningData.migrationQuarantines).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/planner_items.json", gson.toJson(learningData.plannerItems).toByteArray(Charsets.UTF_8), manifestFiles)
                        writeHashedZipEntry(zos, "data/weekly_routine_items.json", gson.toJson(learningData.weeklyRoutines).toByteArray(Charsets.UTF_8), manifestFiles)

                        writeHashedZipEntry(
                            zos,
                            "csv/subjects.csv",
                            buildCsvBytes(
                                listOf("id", "areaId", "name", "displayName", "curriculumId", "sortOrder", "isActive"),
                                learningData.subjects.map {
                                    listOf(it.id, it.areaId, it.name, it.displayName ?: "", it.curriculumId ?: "", it.sortOrder, it.isActive)
                                }
                            ),
                            manifestFiles
                        )
                        writeHashedZipEntry(
                            zos,
                            "csv/materials.csv",
                            buildCsvBytes(
                                listOf("id", "materialType", "title", "institution", "instructor", "totalCount", "completedCount", "problemTotalCount", "problemCompletedCount"),
                                learningData.materials.map {
                                    listOf(it.id, it.materialType, it.title, it.institution, it.instructor, it.totalCount, it.completedCount, it.problemTotalCount, it.problemCompletedCount)
                                }
                            ),
                            manifestFiles
                        )
                        writeHashedZipEntry(
                            zos,
                            "csv/learning_records.csv",
                            buildCsvBytes(
                                listOf("id", "logDate", "subjectId", "linkedSubjectIdsCsv", "materialId", "materialTitleSnapshot", "planId", "planItemId", "durationSeconds", "amountStudied", "content", "memo"),
                                learningData.records.map {
                                    listOf(it.id, it.logDate, it.subjectId ?: "", it.linkedSubjectIdsCsv, it.materialId ?: "", it.materialTitleSnapshot, it.planId ?: "", it.planItemId ?: "", it.durationSeconds, it.amountStudied, it.content ?: "", it.memo ?: "")
                                }
                            ),
                            manifestFiles
                        )
                        writeHashedZipEntry(
                            zos,
                            "csv/study_plans.csv",
                            buildCsvBytes(
                                listOf("id", "title", "subjectId", "materialId", "chapterId", "targetDate", "plannedDurationMinutes", "plannedAmount", "isCompleted", "memo"),
                                learningData.studyPlans.map {
                                    listOf(it.id, it.title, it.subjectId ?: "", it.materialId ?: "", it.chapterId ?: "", it.targetDate ?: "", it.plannedDurationMinutes, it.plannedAmount, it.isCompleted, it.memo ?: "")
                                }
                            ),
                            manifestFiles
                        )
                        writeHashedZipEntry(
                            zos,
                            "csv/study_plan_items.csv",
                            buildCsvBytes(
                                listOf("id", "planId", "sortOrder", "subjectId", "materialId", "chapterId", "targetAmount", "targetUnit", "plannedDurationMinutes", "memo"),
                                learningData.studyPlanItems.map {
                                    listOf(it.id, it.planId, it.sortOrder, it.subjectId ?: "", it.materialId ?: "", it.chapterId ?: "", it.targetAmount, it.targetUnit, it.plannedDurationMinutes, it.memo ?: "")
                                }
                            ),
                            manifestFiles
                        )
                    }

                    // 5. Optional consistent DB snapshot via VACUUM INTO (API 30+ / SQLite 3.27+)
                    if (writableDatabase != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching {
                            val snapFile = File.createTempFile("csat_backup_snap_", ".db", context.cacheDir)
                            if (snapFile.exists()) snapFile.delete()
                            tempSnapshotFile = snapFile
                            val escapedPath = snapFile.absolutePath.replace("'", "''")
                            writableDatabase.query("VACUUM INTO '$escapedPath'").use { cursor ->
                                cursor.moveToFirst()
                            }
                            if (snapFile.exists() && snapFile.length() > 0L) {
                                runCatching {
                                    android.database.sqlite.SQLiteDatabase.openDatabase(
                                        snapFile.absolutePath,
                                        null,
                                        android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
                                    ).use { snapDb ->
                                        snapDb.execSQL("DELETE FROM `timer_sessions`")
                                    }
                                }
                                FileInputStream(snapFile).use { fis ->
                                    streamHashedZipEntry(zos, "snapshot/app.db", fis, manifestFiles)
                                }
                            }
                        }
                    }

                    // 6. Custom audio files
                    val nonBuiltInList = customSounds.filter { !it.isBuiltIn }
                    val totalSounds = nonBuiltInList.size
                    val writtenZipEntries = HashSet<String>()
                    nonBuiltInList.forEachIndexed { index, sound ->
                        onProgress?.invoke(
                            context.tr(
                                "음원 파일 패킹 (${index + 1}/$totalSounds): ${sound.name}",
                                "Packing audio (${index + 1}/$totalSounds): ${sound.name}"
                            ),
                            0.62f + 0.18f * ((index + 1).toFloat() / totalSounds.coerceAtLeast(1))
                        )
                        val updatedSound = updatedCustomSounds.find { it.id == sound.id } ?: sound
                        val entryName = updatedSound.uriPath
                        if (!writtenZipEntries.add(entryName)) return@forEachIndexed

                        val managedFile = AppStorageManager.resolveManagedAudioFile(context, sound.uriPath)
                        val directSourceFile = when {
                            managedFile != null && managedFile.exists() && managedFile.isFile -> managedFile
                            sound.uriPath.startsWith("/") -> File(sound.uriPath).takeIf { it.exists() && it.isFile }
                            sound.uriPath.startsWith("file://") -> runCatching {
                                Uri.parse(sound.uriPath).path?.let { File(it) }
                            }.getOrNull()?.takeIf { it.exists() && it.isFile }
                            else -> null
                        }

                        if (directSourceFile != null) {
                            runCatching {
                                FileInputStream(directSourceFile).use { fis ->
                                    streamHashedZipEntry(zos, entryName, fis, manifestFiles)
                                }
                            }
                        } else {
                            runCatching {
                                val uri = Uri.parse(sound.uriPath)
                                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                                    streamHashedZipEntry(zos, entryName, inputStream, manifestFiles)
                                }
                            }
                        }
                    }

                    // 7. Group and Schedule Image files
                    var imageIndex = 0
                    val totalImages = groupImageFileMap.size + scheduleImageFileMap.size
                    val allImageEntries = groupImageFileMap.values + scheduleImageFileMap.values

                    allImageEntries.forEach { (originalUriStr, zipEntryName) ->
                        imageIndex++
                        onProgress?.invoke(
                            context.tr(
                                "이미지 파일 패킹 ($imageIndex/$totalImages): $zipEntryName",
                                "Packing image ($imageIndex/$totalImages): $zipEntryName"
                            ),
                            0.82f + 0.12f * (imageIndex.toFloat() / totalImages.coerceAtLeast(1))
                        )
                        runCatching {
                            val uri = Uri.parse(originalUriStr)
                            val resolvedStream = context.contentResolver.openInputStream(uri) ?: run {
                                val file = File(originalUriStr)
                                if (file.exists() && file.isFile) FileInputStream(file) else null
                            }
                            resolvedStream?.use { inputStream ->
                                streamHashedZipEntry(zos, zipEntryName, inputStream, manifestFiles)
                            }
                        }
                    }

                    // 8. README.txt & manifest.json (manifest written LAST with complete SHA-256 table)
                    val readmeText = """
                        CSAT Time Backup Archive (Format v3)
                        Created (KST): ${kstNowFormatted("yyyy-MM-dd HH:mm:ss")}
                        
                        - manifest.json        : SHA-256 integrity verification manifest
                        - alarms_backup.json   : Schedules, groups, and audio metadata
                        - settings_backup.json : Portable app & CSAT bell settings (excludes transient drafts)
                        - data/*.json          : Structured learning management JSON (Restore Source, incl. study_plan_items & migration_quarantines)
                        - csv/*.csv            : UTF-8 BOM spreadsheets for external viewing (Excel/Sheets)
                        - snapshot/app.db      : SQLite database snapshot (when available on API 30+)
                    """.trimIndent()
                    writeHashedZipEntry(
                        zos,
                        "README.txt",
                        readmeText.toByteArray(Charsets.UTF_8),
                        manifestFiles
                    )

                    val appVersion = runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
                    }.getOrDefault("")
                    val manifest = BackupManifest(
                        schemaVersion = 2,
                        backupFormatVersion = 3,
                        roomDbVersion = 20,
                        createdAtKst = kstNowFormatted("yyyy-MM-dd HH:mm:ss"),
                        appVersion = appVersion,
                        files = manifestFiles
                    )
                    val manifestBytes = gson.toJson(manifest).toByteArray(Charsets.UTF_8)
                    zos.putNextEntry(ZipEntry("manifest.json"))
                    zos.write(manifestBytes)
                    zos.closeEntry()
                }
            }
            onProgress?.invoke(context.tr("백업 완료!", "Backup complete!"), 1.0f)
            ExportResult(true, uriMapping)
        } catch (e: Exception) {
            e.printStackTrace()
            ExportResult(false)
        } finally {
            runCatching { tempSnapshotFile?.delete() }
        }
    }

    private data class ZipScanResult(
        val backupData: BackupData?,
        val zipEntries: Set<String>
    )

    private fun scanAndVerifyZip(
        context: Context,
        openStream: () -> InputStream?,
        allowManifestMismatch: Boolean = false,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): ZipScanResult {
        var alarmData: BackupData? = null
        var settingsData: BackupData? = null
        var legacyData: BackupData? = null
        var manifest: BackupManifest? = null

        var subjects: List<UserSubjectEntity>? = null
        var chapters: List<SubjectChapterEntity>? = null
        var goals: List<SubjectGoalEntity>? = null
        var chapterProgress: List<SubjectChapterProgressEntity>? = null
        var materials: List<LearningMaterialEntity>? = null
        var relations: List<LearningMaterialRelationEntity>? = null
        var records: List<LearningRecordEntity>? = null
        var recordSubjects: List<LearningRecordSubjectEntity>? = null
        var studyPlans: List<StudyPlanEntity>? = null
        var studyPlanItems: List<StudyPlanItemEntity>? = null
        var migrationQuarantines: List<MigrationQuarantineEntity>? = null
        var plannerItems: List<PlannerItem>? = null
        var weeklyRoutines: List<WeeklyRoutineItem>? = null

        val zipEntries = mutableSetOf<String>()
        val actualHashes = mutableMapOf<String, BackupManifestFile>()
        val now = System.currentTimeMillis()
        var structuralCorruption = false

        val zipReadResult = runCatching {
            openStream()?.use { inputStream ->
                ZipInputStream(inputStream).use { zis ->
                    var entry = zis.nextEntry
                    val buffer = ByteArray(16 * 1024)
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val rawName = entry.name
                            if (!rawName.startsWith("__MACOSX") && !rawName.contains("/.")) {
                                val cleanFileName = File(rawName).name
                                zipEntries.add(cleanFileName)
                                zipEntries.add(rawName)

                                val normalizedPath = rawName.trimStart('/')
                                val shouldBufferUtf8 = normalizedPath == "manifest.json" ||
                                    cleanFileName == "alarms_backup.json" ||
                                    cleanFileName == "alarms.json" ||
                                    cleanFileName == "settings_backup.json" ||
                                    cleanFileName == "settings.json" ||
                                    cleanFileName == "backup.json" ||
                                    (normalizedPath.startsWith("data/") && normalizedPath.endsWith(".json"))

                                val digest = MessageDigest.getInstance("SHA-256")
                                var entrySize = 0L
                                val baos = if (shouldBufferUtf8) ByteArrayOutputStream() else null

                                while (true) {
                                    val read = zis.read(buffer)
                                    if (read <= 0) break
                                    digest.update(buffer, 0, read)
                                    entrySize += read
                                    baos?.write(buffer, 0, read)
                                }
                                actualHashes[normalizedPath] = BackupManifestFile(
                                    sha256 = digest.digest().toHexLower(),
                                    sizeBytes = entrySize
                                )

                                if (baos != null) {
                                    val text = baos.toString("UTF-8")
                                    val backupType = object : TypeToken<BackupData>() {}.type
                                    val parseRes = runCatching {
                                        when {
                                            normalizedPath == "manifest.json" -> {
                                                manifest = gson.fromJson(text, BackupManifest::class.java)
                                            }
                                            cleanFileName == "alarms_backup.json" || cleanFileName == "alarms.json" -> {
                                                alarmData = gson.fromJson<BackupData>(text, backupType)
                                            }
                                            cleanFileName == "settings_backup.json" || cleanFileName == "settings.json" -> {
                                                settingsData = gson.fromJson<BackupData>(text, backupType)
                                            }
                                            cleanFileName == "backup.json" -> {
                                                legacyData = gson.fromJson<BackupData>(text, backupType)
                                            }
                                            normalizedPath == "data/subjects.json" -> {
                                                val dtos: List<UserSubjectBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<UserSubjectBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                subjects = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/chapters.json" -> {
                                                val dtos: List<SubjectChapterBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<SubjectChapterBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                chapters = dtos.mapNotNull { it.toEntity() }
                                            }
                                            normalizedPath == "data/goals.json" -> {
                                                val dtos: List<SubjectGoalBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<SubjectGoalBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                goals = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/chapter_progress.json" -> {
                                                val dtos: List<SubjectChapterProgressBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<SubjectChapterProgressBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                chapterProgress = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/materials.json" -> {
                                                val dtos: List<LearningMaterialBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<LearningMaterialBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                materials = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/relations.json" -> {
                                                val dtos: List<LearningMaterialRelationBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<LearningMaterialRelationBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                relations = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/learning_records.json" -> {
                                                val dtos: List<LearningRecordBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<LearningRecordBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                records = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/record_subjects.json" -> {
                                                val dtos: List<LearningRecordSubjectBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<LearningRecordSubjectBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                recordSubjects = dtos.mapNotNull { it.toEntity() }
                                            }
                                            normalizedPath == "data/study_plans.json" -> {
                                                val dtos: List<StudyPlanBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<StudyPlanBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                studyPlans = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/study_plan_items.json" -> {
                                                val dtos: List<StudyPlanItemBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<StudyPlanItemBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                studyPlanItems = dtos.mapNotNull { it.toEntity() }
                                            }
                                            normalizedPath == "data/migration_quarantines.json" -> {
                                                val dtos: List<MigrationQuarantineBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<MigrationQuarantineBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                migrationQuarantines = dtos.mapNotNull { it.toEntity(now) }
                                            }
                                            normalizedPath == "data/planner_items.json" -> {
                                                val dtos: List<PlannerItemBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<PlannerItemBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                plannerItems = dtos.mapNotNull { it.toEntity() }
                                            }
                                            normalizedPath == "data/weekly_routine_items.json" -> {
                                                val dtos: List<WeeklyRoutineBackupDto> = gson.fromJson(
                                                    text,
                                                    object : TypeToken<List<WeeklyRoutineBackupDto>>() {}.type
                                                ) ?: emptyList()
                                                weeklyRoutines = dtos.mapNotNull { it.toEntity() }
                                            }
                                        }
                                    }
                                    if (parseRes.isFailure) {
                                        structuralCorruption = true
                                    }
                                }
                            }
                        }
                        runCatching { zis.closeEntry() }
                        entry = zis.nextEntry
                    }
                }
            }
        }
        if (zipReadResult.isFailure || structuralCorruption) {
            return ZipScanResult(backupData = null, zipEntries = zipEntries)
        }

        // Verify SHA-256 integrity manifest when present (ZIP v2)
        val manifestMismatches = mutableListOf<String>()
        if ("manifest.json" in actualHashes) {
            val m = manifest
            if (m == null || m.files.isEmpty()) {
                return ZipScanResult(backupData = null, zipEntries = zipEntries)
            }
            for ((path, expected) in m.files) {
                val actual = actualHashes[path] ?: actualHashes[path.trimStart('/')]
                if (actual == null) {
                    manifestMismatches.add("$path (missing)")
                } else if (
                    actual.sizeBytes != expected.sizeBytes ||
                    !actual.sha256.equals(expected.sha256, ignoreCase = true)
                ) {
                    manifestMismatches.add(path)
                }
            }
            if (manifestMismatches.isNotEmpty() && !allowManifestMismatch) {
                return ZipScanResult(backupData = null, zipEntries = zipEntries)
            }
        }

        val hasLearningJson = listOf(
            subjects, chapters, goals, chapterProgress, materials, relations,
            records, recordSubjects, studyPlans, studyPlanItems, migrationQuarantines,
            plannerItems, weeklyRoutines
        ).any { it != null }

        val learningBundle = if (hasLearningJson) {
            sanitizeLearningBackupBundle(
                LearningBackupBundle(
                    subjects = subjects.orEmpty(),
                    chapters = chapters.orEmpty(),
                    goals = goals.orEmpty(),
                    relations = relations.orEmpty(),
                    chapterProgress = chapterProgress.orEmpty(),
                    materials = materials.orEmpty(),
                    records = records.orEmpty(),
                    recordSubjects = recordSubjects.orEmpty(),
                    studyPlans = studyPlans.orEmpty(),
                    studyPlanItems = studyPlanItems.orEmpty(),
                    migrationQuarantines = migrationQuarantines.orEmpty(),
                    plannerItems = plannerItems.orEmpty(),
                    weeklyRoutines = weeklyRoutines.orEmpty(),
                    hasPlannerItemsSection = plannerItems != null,
                    hasWeeklyRoutinesSection = weeklyRoutines != null
                )
            )
        } else {
            null
        }

        val safeAlarm = safeNormalizeBackupData(alarmData)
        val safeSettings = safeNormalizeBackupData(settingsData)
        val safeLegacy = safeNormalizeBackupData(legacyData)
        val mergedGroups = if (!safeAlarm?.groups.isNullOrEmpty()) safeAlarm!!.groups else (safeLegacy?.groups ?: emptyList())
        val mergedSchedules = if (!safeAlarm?.schedules.isNullOrEmpty()) safeAlarm!!.schedules else (safeLegacy?.schedules ?: emptyList())
        val mergedCustomSounds = if (!safeAlarm?.customSounds.isNullOrEmpty()) safeAlarm!!.customSounds else (safeLegacy?.customSounds ?: emptyList())
        val mergedSettings = safeSettings?.settings ?: safeAlarm?.settings ?: safeLegacy?.settings
        val mergedCsatSettings = safeSettings?.csatTimerSettings ?: safeAlarm?.csatTimerSettings ?: safeLegacy?.csatTimerSettings

        val integrityStatus = when {
            manifest == null -> BackupIntegrityStatus.NO_MANIFEST
            manifestMismatches.isNotEmpty() -> BackupIntegrityStatus.HASH_MISMATCH_WARNING
            else -> BackupIntegrityStatus.VERIFIED
        }

        val combined = if (safeAlarm != null || safeSettings != null || safeLegacy != null || learningBundle != null) {
            BackupData(
                version = maxOf(safeAlarm?.version ?: 1, safeSettings?.version ?: 1, safeLegacy?.version ?: 1, if (learningBundle != null) 4 else 1),
                groups = mergedGroups,
                schedules = mergedSchedules,
                customSounds = mergedCustomSounds,
                settings = mergedSettings,
                csatTimerSettings = mergedCsatSettings,
                learningData = learningBundle ?: safeLegacy?.learningData,
                manifest = manifest,
                integrityStatus = integrityStatus,
                manifestWarnings = manifestMismatches.toList()
            )
        } else {
            null
        }

        return ZipScanResult(backupData = combined, zipEntries = zipEntries)
    }

    suspend fun savePreRestoreLearningSnapshot(
        context: Context,
        dao: SubjectManagementDao
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val db = AppDatabase.getDatabase(context.applicationContext)
            val current = LearningBackupBundle(
                subjects = dao.getAllSubjectsOnce(),
                chapters = dao.getAllChaptersOnce(),
                goals = dao.getAllGoalsOnce(),
                relations = dao.getAllRelationsOnce(),
                chapterProgress = dao.getAllChapterProgressOnce(),
                materials = dao.getAllLearningMaterialsOnce(),
                records = dao.getAllLearningRecordsOnce(),
                recordSubjects = dao.getAllRecordSubjectsOnce(),
                studyPlans = dao.getAllStudyPlansOnce(),
                studyPlanItems = dao.getAllStudyPlanItemsOnce(),
                migrationQuarantines = dao.getAllQuarantinesOnce(),
                plannerItems = db.plannerItemDao().getAllItemsOnce(),
                weeklyRoutines = db.weeklyRoutineDao().getAllRoutinesOnce()
            )
            if (current.isEmpty) return@withContext null
            val outFile = File(context.applicationContext.filesDir, "pre_restore_learning_backup.json")
            outFile.writeText(gson.toJson(current), Charsets.UTF_8)
            outFile
        }.getOrNull()
    }

    /**
     * 학습 관리·연간 플래너·주간 루틴 데이터를 단일 Room 트랜잭션으로 원자적 복원합니다.
     * - REPLACE 모드에서 구버전 백업(해당 JSON 엔트리가 없음)인 경우, 기존 플래너/루틴 데이터를 삭제하지 않고 보존합니다.
     * - 중간에 예외가 발생하면 전체 변경 사항이 롤백됩니다.
     */
    suspend fun restoreLearningBundleTransactional(
        appDb: AppDatabase,
        learningBundle: LearningBackupBundle,
        restoreMode: LearningRestoreMode
    ) {
        val dao = appDb.subjectManagementDao()
        val plannerDao = appDb.plannerItemDao()
        val routineDao = appDb.weeklyRoutineDao()
        appDb.withTransaction {
            if (restoreMode == LearningRestoreMode.MERGE) {
                dao.mergeLearningDataTransactional(
                    subjects = learningBundle.subjects,
                    chapters = learningBundle.chapters,
                    goals = learningBundle.goals,
                    relations = learningBundle.relations,
                    chapterProgress = learningBundle.chapterProgress,
                    materials = learningBundle.materials,
                    records = learningBundle.records,
                    recordSubjects = learningBundle.recordSubjects,
                    studyPlans = learningBundle.studyPlans,
                    studyPlanItems = learningBundle.studyPlanItems,
                    quarantines = learningBundle.migrationQuarantines
                )
                learningBundle.plannerItems.forEach { plannerDao.upsertForDate(it.copy(id = 0L)) }
                if (learningBundle.weeklyRoutines.isNotEmpty()) {
                    routineDao.upsertAll(learningBundle.weeklyRoutines)
                }
            } else {
                dao.replaceAllLearningDataTransactional(
                    subjects = learningBundle.subjects,
                    chapters = learningBundle.chapters,
                    goals = learningBundle.goals,
                    relations = learningBundle.relations,
                    chapterProgress = learningBundle.chapterProgress,
                    materials = learningBundle.materials,
                    records = learningBundle.records,
                    recordSubjects = learningBundle.recordSubjects,
                    studyPlans = learningBundle.studyPlans,
                    studyPlanItems = learningBundle.studyPlanItems,
                    quarantines = learningBundle.migrationQuarantines
                )
                if (learningBundle.hasPlannerItemsSection) {
                    plannerDao.deleteAll()
                    learningBundle.plannerItems.forEach { plannerDao.upsertForDate(it) }
                }
                if (learningBundle.hasWeeklyRoutinesSection) {
                    routineDao.deleteAll()
                    if (learningBundle.weeklyRoutines.isNotEmpty()) {
                        routineDao.upsertAll(learningBundle.weeklyRoutines)
                    }
                }
            }
            dao.upsertMigrationState(
                com.example.data.model.subject.MigrationStateEntity(
                    key = LegacyProgressImporter.MIGRATION_KEY_PROGRESS_V2,
                    status = com.example.data.model.subject.MigrationStateStatus.COMPLETED,
                    detailsJson = """{"source":"backup_restore","mode":"$restoreMode"}"""
                )
            )
        }
    }

    suspend fun peekBackupData(
        context: Context,
        uri: Uri,
        allowManifestMismatch: Boolean = false
    ): BackupData? = withContext(Dispatchers.IO) {
        try {
            val openStream: () -> InputStream? = {
                if (uri.scheme == "file") {
                    FileInputStream(File(uri.path!!))
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }
            if (isZipFile(context, uri)) {
                return@withContext scanAndVerifyZip(
                    context = context,
                    openStream = openStream,
                    allowManifestMismatch = allowManifestMismatch
                ).backupData
            } else {
                val type = object : TypeToken<BackupData>() {}.type
                return@withContext openStream()?.use { inputStream ->
                    val baos = ByteArrayOutputStream()
                    inputStream.copyTo(baos)
                    safeNormalizeBackupData(gson.fromJson<BackupData>(baos.toString("UTF-8"), type))
                }
            }
        } catch (_: Exception) {
        }
        null
    }

    suspend fun importData(
        context: Context,
        uri: Uri,
        selectedAlarms: List<SoundSchedule>? = null,
        selectedGroups: List<SoundGroup>? = null,
        selectedSounds: List<CustomSound>? = null,
        skipInvalidReferences: Boolean = true,
        allowManifestMismatch: Boolean = false,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): BackupData? = withContext(Dispatchers.IO) {
        try {
            onProgress?.invoke(context.tr("백업 파일 분석 중...", "Analyzing backup file..."), 0.05f)

            val openStream: () -> InputStream? = {
                if (uri.scheme == "file") {
                    FileInputStream(File(uri.path!!))
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }

            if (isZipFile(context, uri)) {
                onProgress?.invoke(context.tr("1/3 백업 압축 파일 스캔 및 무결성 검증...", "1/3 Scanning archive & verifying integrity..."), 0.12f)
                val scanResult = scanAndVerifyZip(
                    context = context,
                    openStream = openStream,
                    allowManifestMismatch = allowManifestMismatch,
                    onProgress = onProgress
                )
                val rawBackupData = scanResult.backupData
                if (rawBackupData == null) {
                    onProgress?.invoke(
                        context.tr(
                            "[오류] 백업 파일 무결성 검사 실패 또는 손상된 파일입니다.",
                            "[Error] Backup integrity verification failed or file is corrupted."
                        ),
                        0f
                    )
                    return@withContext null
                }

                val zipEntries = scanResult.zipEntries
                val soundTargetDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
                val imageTargetDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SoundAlarmImages")
                if (!soundTargetDir.exists()) soundTargetDir.mkdirs()
                if (!imageTargetDir.exists()) imageTargetDir.mkdirs()

                // 2단계: 사전 참조 무결성 검사
                onProgress?.invoke(
                    context.tr(
                        "2/3 참조 무결성 검사 중 (설정, 예약, 그룹, 음원 데이터)...",
                        "2/3 Validating references (settings, schedules, groups, audio)..."
                    ),
                    0.24f
                )

                val validCustomSounds = mutableListOf<CustomSound>()
                val validSoundFileNames = mutableSetOf<String>()

                rawBackupData.customSounds.forEach { sound ->
                    if (sound.isBuiltIn) {
                        validCustomSounds.add(sound)
                    } else {
                        val cleanName = File(sound.uriPath).name
                        val existsInZip = zipEntries.contains(cleanName) || zipEntries.contains(sound.uriPath)
                        val existsLocally = File(sound.uriPath).exists() || File(soundTargetDir, cleanName).exists()

                        if (existsInZip || existsLocally) {
                            validCustomSounds.add(sound)
                            validSoundFileNames.add(cleanName)
                            validSoundFileNames.add(sound.uriPath)
                        } else {
                            val errorLog = context.tr(
                                "[경고] 유효하지 않은 음원 참조: '${sound.name}' (${cleanName}) 파일을 백업에서 찾을 수 없어 건너뜁니다.",
                                "[Warning] Missing audio file '${sound.name}' ($cleanName) in backup; skipping."
                            )
                            onProgress?.invoke(errorLog, 0.26f)
                            if (!skipInvalidReferences) {
                                validCustomSounds.add(sound)
                            }
                        }
                    }
                }

                val validGroups = rawBackupData.groups.toList()
                val validGroupIds = validGroups.mapTo(hashSetOf()) { it.id }

                val validSchedules = mutableListOf<SoundSchedule>()
                rawBackupData.schedules.forEach { sched ->
                    var updatedSched = normalizeScheduleReservationType(sched)

                    if (sched.groupId != null && !validGroupIds.contains(sched.groupId)) {
                        val logMsg = context.tr(
                            "[경고] 예약 '${sched.title}'의 그룹 참조(ID: ${sched.groupId})가 존재하지 않아 그룹 미소속으로 처리합니다.",
                            "[Warning] Missing group (ID: ${sched.groupId}) for '${sched.title}'; moving to Ungrouped."
                        )
                        onProgress?.invoke(logMsg, 0.28f)
                        if (skipInvalidReferences) {
                            updatedSched = updatedSched.copy(groupId = null)
                        }
                    }

                    if (!sched.soundUri.isNullOrEmpty()) {
                        val soundUri = sched.soundUri
                        val cleanSoundName = File(soundUri).name
                        val isBuiltIn = soundUri.startsWith("android.resource://") ||
                            soundUri.startsWith("content://media/internal/") ||
                            soundUri.startsWith("asset:///") ||
                            soundUri.startsWith("builtin_")
                        val existsInCustomList = validCustomSounds.any { it.uriPath == soundUri || File(it.uriPath).name == cleanSoundName }
                        val existsInZip = zipEntries.contains(cleanSoundName) || zipEntries.contains(soundUri)
                        val existsLocally = File(soundUri).exists() || File(soundTargetDir, cleanSoundName).exists()

                        if (!isBuiltIn && !existsInCustomList && !existsInZip && !existsLocally) {
                            val logMsg = context.tr(
                                "[경고] 예약 '${sched.title}'의 음원 참조 (${cleanSoundName})를 찾을 수 없어 기본 음원으로 대체합니다.",
                                "[Warning] Missing audio (${cleanSoundName}) for '${sched.title}'; falling back to default chime."
                            )
                            onProgress?.invoke(logMsg, 0.30f)
                            if (skipInvalidReferences) {
                                updatedSched = updatedSched.copy(soundUri = "builtin_chime", soundTitle = "기본 알람음")
                            }
                        }
                    }

                    validSchedules.add(updatedSched)
                }

                val validSettings = rawBackupData.settings
                if (validSettings != null) {
                    onProgress?.invoke(
                        context.tr(
                            "설정 데이터 구조 및 참조 무결성 검증 완료 (${validSettings.size}개 항목)",
                            "Validated settings data (${validSettings.size} items)"
                        ),
                        0.32f
                    )
                }

                onProgress?.invoke(
                    context.tr(
                        "사전 검사 완료: 유효 예약 ${validSchedules.size}개, 그룹 ${validGroups.size}개, 음원 ${validCustomSounds.size}개",
                        "Validation complete: ${validSchedules.size} schedules, ${validGroups.size} groups, ${validCustomSounds.size} sounds"
                    ),
                    0.35f
                )

                // 3단계: 미디어 파일 추출 및 복원
                onProgress?.invoke(context.tr("3/3 미디어 파일 추출 및 데이터 적용 중...", "3/3 Extracting media & applying data..."), 0.40f)

                openStream()?.use { inputStream ->
                    ZipInputStream(inputStream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val rawName = entry.name.trimStart('/')
                                val isMetadataOrBundlePath = rawName.startsWith("__MACOSX") ||
                                    rawName.contains("/.") ||
                                    rawName.startsWith("data/") ||
                                    rawName.startsWith("csv/") ||
                                    rawName.startsWith("snapshot/")
                                if (!isMetadataOrBundlePath) {
                                    val cleanFileName = File(rawName).name
                                    val lowerExt = cleanFileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                                    val isImage = cleanFileName.startsWith("group_img_") ||
                                        cleanFileName.startsWith("schedule_img_") ||
                                        lowerExt in setOf("jpg", "png", "jpeg", "webp", "gif")
                                    if (isImage) {
                                        val isSelectedMedia = selectedGroups?.any { it.imageUri == cleanFileName } == true ||
                                            selectedAlarms?.any { it.imageUri == cleanFileName } == true
                                        if ((selectedGroups == null && selectedAlarms == null) || isSelectedMedia) {
                                            runCatching {
                                                val file = File(imageTargetDir, cleanFileName)
                                                BufferedOutputStream(FileOutputStream(file), 16 * 1024).use { bos ->
                                                    zis.copyTo(bos, 16 * 1024)
                                                }
                                            }
                                        }
                                    } else if (cleanFileName.isNotEmpty() && lowerExt !in NON_AUDIO_EXTENSIONS) {
                                        val isSelectedSound = selectedSounds?.any { it.uriPath == cleanFileName || File(it.uriPath).name == cleanFileName } == true ||
                                            selectedAlarms?.any { it.soundUri == cleanFileName || File(it.soundUri ?: "").name == cleanFileName } == true ||
                                            validSoundFileNames.contains(cleanFileName)
                                        if ((selectedSounds == null && selectedAlarms == null) || isSelectedSound) {
                                            runCatching {
                                                val file = File(soundTargetDir, cleanFileName)
                                                BufferedOutputStream(FileOutputStream(file), 16 * 1024).use { bos ->
                                                    zis.copyTo(bos, 16 * 1024)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            runCatching { zis.closeEntry() }
                            entry = zis.nextEntry
                        }
                    }
                }

                // 4단계: URI 경로 매핑 및 최종 BackupData 빌드
                val soundUriMap = mutableMapOf<String, String>()

                val restoredCustomSounds = validCustomSounds.map { sound ->
                    if (!sound.isBuiltIn) {
                        val cleanName = File(sound.uriPath).name
                        val sFile = File(soundTargetDir, cleanName)
                        if (sFile.exists()) {
                            soundUriMap[sound.uriPath] = cleanName
                            soundUriMap[cleanName] = cleanName
                            sound.copy(uriPath = cleanName)
                        } else {
                            sound
                        }
                    } else {
                        sound
                    }
                }

                val restoredGroups = validGroups.map { group ->
                    if (!group.imageUri.isNullOrEmpty()) {
                        val cleanName = File(group.imageUri).name
                        val imgFile = File(imageTargetDir, cleanName)
                        if (imgFile.exists()) {
                            group.copy(imageUri = Uri.fromFile(imgFile).toString())
                        } else {
                            group
                        }
                    } else {
                        group
                    }
                }

                val restoredSchedules = validSchedules.map { sched ->
                    var updatedSoundUri = sched.soundUri
                    if (!sched.soundUri.isNullOrEmpty()) {
                        val cleanSoundName = File(sched.soundUri).name
                        if (soundUriMap.containsKey(sched.soundUri)) {
                            updatedSoundUri = soundUriMap[sched.soundUri]!!
                        } else if (soundUriMap.containsKey(cleanSoundName)) {
                            updatedSoundUri = soundUriMap[cleanSoundName]!!
                        } else {
                            val sFile = File(soundTargetDir, cleanSoundName)
                            if (sFile.exists()) {
                                updatedSoundUri = cleanSoundName
                            }
                        }
                    }

                    val updatedTracks = sched.soundTracks.map { track ->
                        val cleanTrackName = File(track.soundUri).name
                        val mappedTrackUri = soundUriMap[track.soundUri]
                            ?: soundUriMap[cleanTrackName]
                            ?: if (File(soundTargetDir, cleanTrackName).exists()) cleanTrackName else track.soundUri
                        track.copy(soundUri = mappedTrackUri)
                    }

                    var updatedImageUri = sched.imageUri
                    if (!sched.imageUri.isNullOrEmpty()) {
                        val cleanImgName = File(sched.imageUri).name
                        val imgFile = File(imageTargetDir, cleanImgName)
                        if (imgFile.exists()) {
                            updatedImageUri = Uri.fromFile(imgFile).toString()
                        }
                    }

                    sched.copy(
                        soundUri = updatedSoundUri,
                        soundTracks = updatedTracks,
                        imageUri = updatedImageUri
                    )
                }

                BackupData(
                    version = rawBackupData.version,
                    groups = restoredGroups,
                    schedules = restoredSchedules,
                    customSounds = restoredCustomSounds,
                    settings = validSettings,
                    csatTimerSettings = rawBackupData.csatTimerSettings,
                    learningData = rawBackupData.learningData,
                    manifest = rawBackupData.manifest
                )
            } else {
                openStream()?.use { inputStream ->
                    InputStreamReader(inputStream).use { reader ->
                        val type = object : TypeToken<BackupData>() {}.type
                        safeNormalizeBackupData(gson.fromJson<BackupData>(reader, type))
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            onProgress?.invoke(
                context.tr(
                    "[오류] 복원 처리 중 예외 발생: ${e.localizedMessage}",
                    "[Error] Restore exception: ${e.localizedMessage}"
                ),
                0f
            )
            null
        }
    }
}
