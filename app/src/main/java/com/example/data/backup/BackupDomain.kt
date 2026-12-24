package com.example.data.backup

import android.content.Context
import android.content.SharedPreferences
import com.example.data.local.AnnualStudyPlanDao
import com.example.data.local.AppDatabase
import com.example.data.local.DailyPlanDao
import com.example.data.local.PlannerItemDao
import com.example.data.local.SoundDao
import com.example.data.local.SubjectManagementDao
import com.example.data.local.WeeklyRoutineDao
import com.google.gson.JsonElement
import java.io.File
import java.io.InputStream
import kotlin.reflect.KClass

/**
 * 도메인 내보내기 중 공유되는 상태 (읽기 전용 - DB는 변경하지 않음).
 * `sound_library`가 내보내는 오디오 파일의 경로/파일명 충돌 리매핑과 `audio_list.json` 메타데이터를 관리합니다.
 */
class BackupSharedState {
    val exportedSoundLibrary: Boolean
        get() = exportedAudioPathRemap.isNotEmpty() || exportedSoundDomainIncluded

    var exportedSoundDomainIncluded: Boolean = false
    val exportedAudioPathRemap: MutableMap<String, String> = linkedMapOf()
    val exportedAudioFileNameRemap: MutableMap<String, String> = linkedMapOf()
    val exportedAudioMetaByZipPath: MutableMap<String, BackupAudioListEntry> = linkedMapOf()
}

class BackupContext(
    val context: Context,
    val db: AppDatabase,
    val exportedAtIso: String,
    val includeAudioFiles: Boolean = true,
    val sharedState: BackupSharedState = BackupSharedState(),
    val warnings: MutableList<BackupWarning> = mutableListOf(),
    val onLog: (suspend (String) -> Unit)? = null
) {
    val soundDao: SoundDao get() = db.soundDao()
    val subjectDao: SubjectManagementDao get() = db.subjectManagementDao()
    val plannerDao: PlannerItemDao get() = db.plannerItemDao()
    val annualStudyPlanDao: AnnualStudyPlanDao get() = db.annualStudyPlanDao()
    val weeklyRoutineDao: WeeklyRoutineDao get() = db.weeklyRoutineDao()
    val dailyPlanDao: DailyPlanDao get() = db.dailyPlanDao()

    fun addWarning(code: String, domain: String, itemName: String = "", message: String) {
        warnings.add(BackupWarning(code = code, domain = domain, itemName = itemName, message = message))
    }
}

interface DomainWriter {
    fun writeJsonEnvelope(domainId: String, schemaVersion: Int, count: Int, data: JsonElement)
    fun addAudioFile(rawFileName: String, ownerDomain: String, openStream: () -> InputStream?): String?
}

interface DomainReader {
    val domainId: String
    val schemaVersion: Int
    val rawData: JsonElement?
    fun hasZipFile(entryPath: String): Boolean
    fun getStagedFile(entryPath: String): File?
    fun listZipAudioFiles(): Set<String>
    fun getStagedFileHash(entryPath: String): String?
}

data class DeferredPrefsWrite(
    val prefsName: String,
    val applyBlock: (SharedPreferences.Editor) -> Unit
)

class RestoreContext(
    val context: Context,
    val db: AppDatabase,
    val options: RestoreOptions,
    val selectedDomains: Set<String>,
    val selectedItemKeysByDomain: Map<String, Set<String>?>,
    val audioDir: File,
    val stagedAudioFiles: Map<String, File>,
    val stagedAudioHashes: Map<String, String>,
    val audioListEntries: List<BackupAudioListEntry> = emptyList(),
    val warnings: MutableList<BackupWarning> = mutableListOf(),
    val copiedAudioFiles: MutableList<File> = mutableListOf(),
    val groupIdMap: MutableMap<Long, Long> = linkedMapOf(),
    val soundIdMap: MutableMap<Long, Long> = linkedMapOf(),
    val restoredAudioUriMap: MutableMap<String, String> = linkedMapOf(),
    val restoredAudioFileNames: MutableSet<String> = linkedSetOf(),
    val validGroupIds: MutableSet<Long> = linkedSetOf(),
    val deferredPrefsWrites: MutableList<DeferredPrefsWrite> = mutableListOf(),
    val isLegacyArchive: Boolean = false
) {
    val soundDao: SoundDao get() = db.soundDao()
    val subjectDao: SubjectManagementDao get() = db.subjectManagementDao()
    val plannerDao: PlannerItemDao get() = db.plannerItemDao()
    val annualStudyPlanDao: AnnualStudyPlanDao get() = db.annualStudyPlanDao()
    val weeklyRoutineDao: WeeklyRoutineDao get() = db.weeklyRoutineDao()
    val dailyPlanDao: DailyPlanDao get() = db.dailyPlanDao()

    fun selectionFor(domainId: String): Selection =
        Selection(selectedItemKeysByDomain[domainId])

    fun addWarning(code: String, domain: String, itemName: String = "", message: String) {
        warnings.add(BackupWarning(code = code, domain = domain, itemName = itemName, message = message))
    }

    fun isDomainSelected(domainId: String): Boolean = domainId in selectedDomains
}

/**
 * 백업 도메인(태그) 표준 인터페이스.
 * 하나의 도메인은 자신의 요약, 내보내기, 미리보기, 복원, 구 스키마 변환, 복원 후 처리를 스스로 책임집니다.
 */
interface BackupDomain {
    val id: String
    val category: BackupCategory
    val title: LocalizedText
    val schemaVersion: Int
    val dependsOn: List<String> get() = emptyList()
    val visibleInList: Boolean get() = true
    val itemSelectable: Boolean get() = false
    val isSettingsDomain: Boolean get() = false
    val entityClasses: List<KClass<*>> get() = emptyList()

    suspend fun summarize(ctx: BackupContext): DomainSummary
    suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter)
    fun preview(reader: DomainReader): DomainSummary
    suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult
    fun migrate(fromSchema: Int, data: JsonElement): JsonElement = data
    suspend fun afterRestore(ctx: RestoreContext) {}
}
