package com.example.data.backup.domains

import android.content.Context
import android.net.Uri
import com.example.data.backup.BackupAudioListEntry
import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
import com.example.data.backup.BackupFormatConstants
import com.example.data.backup.BackupWarning
import com.example.data.backup.BackupZip
import com.example.data.backup.DomainItemPreview
import com.example.data.backup.DomainReader
import com.example.data.backup.DomainResult
import com.example.data.backup.DomainSummary
import com.example.data.backup.DomainWriter
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.LocalizedText
import com.example.data.backup.RestoreContext
import com.example.data.backup.RestoreMode
import com.example.data.backup.Selection
import com.example.data.local.AppStorageManager
import com.example.data.model.CustomSound
import com.google.gson.JsonArray
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.reflect.KClass

/**
 * 사용자가 추가한 음원 도메인 (`sound_library`).
 *
 * - 내장 음원(`isBuiltIn = true`, `builtin_*`, `asset:///`, `android.resource://`, `/system/`)은
 *   요약/목록/내보내기/복원/로그 어디에도 포함하지 않습니다 (D-5).
 * - 내보내기는 읽기 전용이며 DB의 `uriPath`를 수정하지 않습니다 (P-7).
 * - `audio_list.json` 메타데이터와 다단계 매칭(파일명, 음원 ID, 원본 경로, 구버전 표시 이름)으로 복원 호환성을 보장합니다.
 */
class SoundLibraryDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.ALARM
    override val title: LocalizedText = LocalizedText("사용자가 추가한 음원", "User-added sounds")
    override val schemaVersion: Int = 1
    override val itemSelectable: Boolean = true
    override val entityClasses: List<KClass<*>> = listOf(CustomSound::class)

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val userSounds = ctx.soundDao.getAllCustomSoundsSync().filter(::isUserAdded)
        var fileCount = 0
        var totalBytes = 0L
        val items = userSounds.map { sound ->
            val resolved = resolveExportSourceFile(ctx.context, sound.uriPath)
            val size = resolved?.length() ?: 0L
            if (resolved != null || canOpenContentUri(ctx.context, sound.uriPath)) {
                fileCount++
                totalBytes += size
            }
            DomainItemPreview(
                key = sound.id.toString(),
                label = sound.name,
                subtitle = if (size > 0L) AppStorageManager.formatBytes(size) else "",
                isUserAddedAudio = true
            )
        }
        return DomainSummary(
            domainId = id,
            itemCount = userSounds.size,
            items = items,
            fileCount = fileCount,
            estimatedBytes = totalBytes + (userSounds.size * 200L)
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val userSounds = ctx.soundDao.getAllCustomSoundsSync()
            .filter(::isUserAdded)
            .filter { selection.includes(it.id.toString()) }

        ctx.sharedState.exportedSoundDomainIncluded = true
        val exportedRows = mutableListOf<CustomSound>()

        userSounds.forEach { sound ->
            val rawFileName = resolvePortableExportFileName(ctx.context, sound)
            val directFile = resolveExportSourceFile(ctx.context, sound.uriPath)
            val streamOpener: (() -> InputStream?)? = when {
                !ctx.includeAudioFiles -> null
                directFile != null -> { { runCatching { FileInputStream(directFile) }.getOrNull() } }
                sound.uriPath.startsWith("content://") -> {
                    {
                        runCatching {
                            ctx.context.contentResolver.openInputStream(Uri.parse(sound.uriPath))
                        }.getOrNull()
                    }
                }
                else -> null
            }

            val entryFileName = if (streamOpener != null) {
                out.addAudioFile(rawFileName, id, streamOpener)
            } else {
                null
            }

            if (entryFileName != null) {
                val entryZipPath = "${BackupFormatConstants.FILES_AUDIO_DIR}$entryFileName"
                ctx.sharedState.exportedAudioPathRemap[sound.uriPath] = entryFileName
                val lastSeg = sound.uriPath.substringAfterLast('/').substringAfterLast('\\')
                if (lastSeg.isNotBlank()) {
                    ctx.sharedState.exportedAudioFileNameRemap[lastSeg] = entryFileName
                }
                ctx.sharedState.exportedAudioMetaByZipPath[entryZipPath] = BackupAudioListEntry(
                    soundId = sound.id,
                    name = sound.name,
                    fileName = entryFileName,
                    zipPath = entryZipPath,
                    originalUriPath = sound.uriPath,
                    ownerDomain = id,
                    category = sound.category,
                    durationSeconds = sound.durationSeconds
                )
                // 내보내는 JSON에서만 이식 가능한 파일명으로 기록 (DB는 건드리지 않음)
                exportedRows.add(sound.copy(uriPath = entryFileName))
            } else if (!ctx.includeAudioFiles) {
                // JSON 전용 경량 안전 백업 모드: 경고 없이 파일명만 기록
                ctx.sharedState.exportedAudioPathRemap[sound.uriPath] = rawFileName
                val lastSeg = sound.uriPath.substringAfterLast('/').substringAfterLast('\\')
                if (lastSeg.isNotBlank()) {
                    ctx.sharedState.exportedAudioFileNameRemap[lastSeg] = rawFileName
                }
                exportedRows.add(sound.copy(uriPath = rawFileName))
            } else {
                // P-6: 원본 파일이 없어도 행은 유지하고 경고를 manifest에 기록
                ctx.addWarning(
                    code = BackupWarning.CODE_AUDIO_FILE_MISSING,
                    domain = id,
                    itemName = sound.name,
                    message = "원본 음원 파일을 찾을 수 없어 포함하지 못함"
                )
                exportedRows.add(sound.copy(uriPath = rawFileName))
            }
        }

        val arr = JsonArray()
        exportedRows.forEach { arr.add(JsonDataCodec.gson.toJsonTree(it)) }
        out.writeJsonEnvelope(id, schemaVersion, exportedRows.size, arr)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val rows = DomainRowParsers.parseTypedList(reader.rawData, DomainRowParsers::parseCustomSound)
            .filter(::isUserAdded)
        val zipAudio = reader.listZipAudioFiles()
        var fileCount = 0
        val items = rows.map { sound ->
            val fileName = BackupZip.sanitizeFileName(sound.uriPath)
            val cleanTitle = BackupZip.sanitizeFileName(sound.name, fallback = "")
            val hasFile = zipAudio.any { path ->
                val fn = path.substringAfterLast('/')
                fn.equals(fileName, ignoreCase = true) ||
                    (cleanTitle.isNotEmpty() && (
                        fn.equals(cleanTitle, ignoreCase = true) ||
                            BackupZip.splitFileName(fn).first.equals(cleanTitle, ignoreCase = true)
                        ))
            }
            if (hasFile) fileCount++
            DomainItemPreview(
                key = sound.id.toString(),
                label = sound.name,
                subtitle = if (hasFile) fileName else "",
                isUserAddedAudio = true
            )
        }
        return DomainSummary(
            domainId = id,
            itemCount = rows.size,
            items = items,
            fileCount = fileCount
        )
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val selection = ctx.selectionFor(id)
        val incoming = DomainRowParsers.parseTypedList(reader.rawData, DomainRowParsers::parseCustomSound)
            .filter(::isUserAdded)
            .filter { selection.includes(it.id.toString()) }

        val warnings = mutableListOf<BackupWarning>()
        var restored = 0
        var skipped = 0

        // REPLACE: 사용자 추가 음원 행만 제거 (내장 음원 행은 그대로 보존)
        val existingSounds = ctx.soundDao.getAllCustomSoundsSync()
        val existingUserSounds = existingSounds.filter(::isUserAdded)
        if (mode == RestoreMode.REPLACE) {
            val idsToDelete = existingUserSounds.map { it.id }
            if (idsToDelete.isNotEmpty()) {
                ctx.soundDao.deleteCustomSoundsByIds(idsToDelete)
            }
        }

        // MERGE 시 해시 중복 재사용을 위한 기존 사용자 음원 파일 해시 맵 구축
        val existingHashToSound = linkedMapOf<String, CustomSound>()
        if (mode == RestoreMode.MERGE) {
            existingUserSounds.forEach { existing ->
                val f = AppStorageManager.resolveManagedAudioFile(ctx.context, existing.uriPath)
                if (f != null && f.exists() && f.isFile) {
                    val hash = runCatching { BackupZip.sha256OfFile(f) }.getOrNull()
                    if (hash != null && hash !in existingHashToSound) {
                        existingHashToSound[hash] = existing
                    }
                }
            }
        }

        incoming.forEach { sound ->
            val oldId = sound.id
            val cleanName = BackupZip.sanitizeFileName(sound.uriPath, fallback = "sound_$oldId")
            val stagedPair = findStagedAudioForSound(ctx, sound, cleanName)
            val resolvedLookupName = stagedPair?.first?.substringAfterLast('/') ?: cleanName
            val existingLocalFile = AppStorageManager.resolveManagedAudioFile(ctx.context, sound.uriPath)
                ?.takeIf { it.exists() && it.isFile }
                ?: AppStorageManager.resolveManagedAudioFile(ctx.context, resolvedLookupName)
                    ?.takeIf { it.exists() && it.isFile }
                ?: File(ctx.audioDir, resolvedLookupName).takeIf { it.exists() && it.isFile }

            val hasAudioSource = stagedPair != null || existingLocalFile != null
            if (!hasAudioSource && ctx.options.skipBrokenRefs) {
                skipped++
                warnings.add(
                    BackupWarning(
                        code = BackupWarning.CODE_AUDIO_FILE_MISSING,
                        domain = id,
                        itemName = sound.name,
                        message = "음원 파일($cleanName)을 백업 및 기기에서 찾을 수 없어 건너뜀"
                    )
                )
                return@forEach
            }

            // MERGE: 파일 해시가 같은 음원이 이미 있으면 새 행을 만들지 않고 기존 행 재사용
            if (mode == RestoreMode.MERGE) {
                val incomingHash = stagedPair?.let { ctx.stagedAudioHashes[it.first] }
                    ?: existingLocalFile?.let { runCatching { BackupZip.sha256OfFile(it) }.getOrNull() }
                val matchedExisting = incomingHash?.let { existingHashToSound[it] }
                if (matchedExisting != null) {
                    ctx.soundIdMap[oldId] = matchedExisting.id
                    registerRestoredAudioMappings(ctx, sound, cleanName, resolvedLookupName, matchedExisting.uriPath)
                    restored++
                    return@forEach
                }
            }

            // 임시 폴더에서 앱 관리 폴더로 충돌 없이 복사 (DB 실패 시 Rollback을 위해 copiedAudioFiles 기록)
            val finalFileName = if (stagedPair != null) {
                val stagedFile = stagedPair.second
                val stagedHash = ctx.stagedAudioHashes[stagedPair.first]
                val targetName = stagedPair.first.substringAfterLast('/').ifBlank { cleanName }
                val sameNamedLocal = File(ctx.audioDir, targetName).takeIf { it.exists() && it.isFile }
                val sameNamedHash = sameNamedLocal?.let { runCatching { BackupZip.sha256OfFile(it) }.getOrNull() }

                if (sameNamedLocal != null && stagedHash != null && sameNamedHash == stagedHash) {
                    sameNamedLocal.name
                } else {
                    val destFile = BackupZip.allocateUniqueDiskFile(ctx.audioDir, targetName)
                    try {
                        ctx.audioDir.mkdirs()
                        FileInputStream(stagedFile).use { input ->
                            FileOutputStream(destFile).use { output ->
                                input.copyTo(output, 16 * 1024)
                                output.flush()
                            }
                        }
                        ctx.copiedAudioFiles.add(destFile)
                        destFile.name
                    } catch (e: Exception) {
                        runCatching { destFile.delete() }
                        if (ctx.options.skipBrokenRefs) {
                            skipped++
                            warnings.add(
                                BackupWarning(
                                    code = BackupWarning.CODE_AUDIO_COPY_FAILED,
                                    domain = id,
                                    itemName = sound.name,
                                    message = "음원 파일 복사 실패: ${e.message ?: "IO error"}"
                                )
                            )
                            return@forEach
                        }
                        throw e
                    }
                }
            } else {
                existingLocalFile?.name ?: cleanName
            }

            val rowToInsert = if (mode == RestoreMode.REPLACE) {
                sound.copy(uriPath = finalFileName, isBuiltIn = false)
            } else {
                sound.copy(id = 0L, uriPath = finalFileName, isBuiltIn = false)
            }
            val newId = ctx.soundDao.insertCustomSound(rowToInsert)
            ctx.soundIdMap[oldId] = newId
            registerRestoredAudioMappings(ctx, sound, cleanName, resolvedLookupName, finalFileName)
            restored++
        }

        return DomainResult(
            domainId = id,
            restoredCount = restored,
            skippedCount = skipped,
            warnings = warnings
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        ensureBuiltInSounds(ctx.soundDao)
    }

    private fun registerRestoredAudioMappings(
        ctx: RestoreContext,
        sound: CustomSound,
        cleanName: String,
        resolvedLookupName: String,
        finalFileName: String
    ) {
        ctx.restoredAudioUriMap[sound.uriPath] = finalFileName
        ctx.restoredAudioUriMap[cleanName] = finalFileName
        ctx.restoredAudioUriMap[resolvedLookupName] = finalFileName
        val rawLast = sound.uriPath.substringAfterLast('/').substringAfterLast('\\')
        if (rawLast.isNotBlank()) {
            ctx.restoredAudioUriMap[rawLast] = finalFileName
        }
        val cleanTitle = BackupZip.sanitizeFileName(sound.name, fallback = "")
        if (cleanTitle.isNotBlank() && cleanTitle !in ctx.restoredAudioUriMap) {
            ctx.restoredAudioUriMap[cleanTitle] = finalFileName
        }
        ctx.restoredAudioFileNames.add(finalFileName)
    }

    private fun findStagedAudioForSound(
        ctx: RestoreContext,
        sound: CustomSound,
        cleanName: String
    ): Pair<String, File>? {
        // 1. audio_list.json 정밀 매칭 (soundId / originalUriPath / fileName)
        if (ctx.audioListEntries.isNotEmpty()) {
            val matchedEntry = ctx.audioListEntries.firstOrNull {
                (sound.id > 0L && it.soundId == sound.id) ||
                    (it.originalUriPath.isNotBlank() && it.originalUriPath == sound.uriPath) ||
                    it.fileName.equals(cleanName, ignoreCase = true)
            }
            if (matchedEntry != null) {
                ctx.stagedAudioFiles[matchedEntry.zipPath]?.let { return matchedEntry.zipPath to it }
                ctx.stagedAudioFiles.entries.firstOrNull { (path, _) ->
                    path.substringAfterLast('/').equals(matchedEntry.fileName, ignoreCase = true)
                }?.let { return it.key to it.value }
            }
        }

        // 2. 정확한 files/audio/<cleanName> 매칭
        val exactKey = "${BackupFormatConstants.FILES_AUDIO_DIR}$cleanName"
        ctx.stagedAudioFiles[exactKey]?.let { return exactKey to it }

        // 3. 대소문자 무시 파일명 매칭
        ctx.stagedAudioFiles.entries.firstOrNull { (path, _) ->
            path.substringAfterLast('/').equals(cleanName, ignoreCase = true)
        }?.let { return it.key to it.value }

        // 4. 구버전(v1~v3 BackupHelper) 호환: sound.name 기준으로 저장된 오디오 엔트리 매칭
        val cleanTitle = BackupZip.sanitizeFileName(sound.name, fallback = "")
        if (cleanTitle.isNotBlank()) {
            ctx.stagedAudioFiles.entries.firstOrNull { (path, _) ->
                val fn = path.substringAfterLast('/')
                fn.equals(cleanTitle, ignoreCase = true) ||
                    BackupZip.splitFileName(fn).first.equals(cleanTitle, ignoreCase = true)
            }?.let { return it.key to it.value }
        }

        return null
    }

    companion object {
        const val ID = "sound_library"

        /**
         * 명세서 5.3절: 사용자가 추가한 음원 판정.
         * 내장 음원(`isBuiltIn = true`), `builtin_*`, `asset:///`, `android.resource://`,
         * 시스템 알람 폴더(`/system/`) 스캔분은 모두 false.
         */
        fun isUserAdded(sound: CustomSound): Boolean {
            if (sound.isBuiltIn) return false
            val path = sound.uriPath.trim()
            if (path.isEmpty()) return false
            if (AppStorageManager.isBuiltInOrAssetPath(path)) return false
            if (path.startsWith("/system/")) return false
            return true
        }

        fun resolvePortableExportFileName(context: Context, sound: CustomSound): String {
            val direct = resolveExportSourceFile(context, sound.uriPath)
            if (direct != null) {
                return BackupZip.sanitizeFileName(direct.name, fallback = "sound_${sound.id}")
            }
            if (sound.uriPath.startsWith("content://")) {
                val uri = runCatching { Uri.parse(sound.uriPath) }.getOrNull()
                val mimeExt = uri?.let { runCatching { context.contentResolver.getType(it) }.getOrNull() }
                    ?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                val baseFromName = BackupZip.sanitizeFileName(sound.name, fallback = "sound_${sound.id}")
                return if (!baseFromName.contains('.') && !mimeExt.isNullOrBlank()) {
                    "$baseFromName.$mimeExt"
                } else {
                    baseFromName
                }
            }
            return BackupZip.sanitizeFileName(sound.uriPath, fallback = "sound_${sound.id}")
        }

        fun resolveExportSourceFile(context: Context, uriPath: String): File? {
            if (uriPath.isBlank()) return null
            // 1. 앱 관리 폴더 우선
            val managed = AppStorageManager.resolveManagedAudioFile(context, uriPath)
            if (managed != null && managed.exists() && managed.isFile) return managed
            // 2. 절대 경로 / file://
            return when {
                uriPath.startsWith("/") -> File(uriPath).takeIf { it.exists() && it.isFile }
                uriPath.startsWith("file://") -> runCatching {
                    Uri.parse(uriPath).path?.let { File(it) }
                }.getOrNull()?.takeIf { it.exists() && it.isFile }
                else -> null
            }
        }

        private fun canOpenContentUri(context: Context, uriPath: String): Boolean {
            if (!uriPath.startsWith("content://")) return false
            return runCatching {
                context.contentResolver.openInputStream(Uri.parse(uriPath))?.use { true } ?: false
            }.getOrDefault(false)
        }

        val BUILT_IN_SOUNDS = listOf(
            CustomSound(name = "디지털 챠임 (Chime)", uriPath = "builtin_chime", isBuiltIn = true, durationSeconds = 5),
            CustomSound(name = "클래식 벨 (Bell)", uriPath = "builtin_bell", isBuiltIn = true, durationSeconds = 8),
            CustomSound(name = "부드러운 피아노 (Piano)", uriPath = "builtin_piano", isBuiltIn = true, durationSeconds = 10),
            CustomSound(name = "새소리 (Nature Birds)", uriPath = "builtin_birds", isBuiltIn = true, durationSeconds = 12),
            CustomSound(name = "어쿠스틱 기타 (Guitar)", uriPath = "builtin_guitar", isBuiltIn = true, durationSeconds = 8)
        )

        suspend fun ensureBuiltInSounds(soundDao: com.example.data.local.SoundDao) {
            val existingPaths = soundDao.getAllCustomSoundsSync().mapTo(hashSetOf()) { it.uriPath }
            val missing = BUILT_IN_SOUNDS.filter { it.uriPath !in existingPaths }
            if (missing.isNotEmpty()) {
                soundDao.insertCustomSounds(missing)
            }
        }
    }
}
