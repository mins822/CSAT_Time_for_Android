package com.example.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.backup.legacy.LegacyBackupReader
import com.example.data.local.AppDatabase
import com.example.data.local.AppStorageManager
import com.google.gson.JsonElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Backup Format v4 복원 엔진.
 *
 * 흐름:
 * 1. `peek`로 `manifest.json` 선확인 (v4 검증 또는 v1~v3 레거시 어댑터 변환)
 * 2. 선택된 도메인·파일 SHA-256 검증
 * 3. 복원 전 전체 v4 안전 백업 생성 (실패 시 복원 즉시 중단)
 * 4. 오디오 파일을 임시 폴더로 압축 해제 및 해시 검증
 * 5. 단일 `db.withTransaction` 안에서 위상 정렬 순으로 도메인 복원 (실패 시 이번에 복사한 오디오 파일만 삭제)
 * 6. DB 커밋 성공 후 SharedPreferences를 저장소당 `edit()` 한 번으로 적용
 * 7. 각 도메인 `afterRestore` 실행 (알람 재등록, 내장 음원 보장, 저장소 리로드)
 */
object BackupRestorer {
    private const val STAGE_DIR_NAME = "backup_stage_tmp"

    suspend fun peek(context: Context, uri: Uri): BackupPreview = withContext(Dispatchers.IO) {
        val handle = BackupZip.ArchiveHandle.open(context, uri)
            ?: return@withContext corruptedPreview("ZIP 백업 파일을 열 수 없거나 손상되었습니다.")
        handle.use { inspectArchive(it) }
    }

    suspend fun peekFile(file: File): BackupPreview = withContext(Dispatchers.IO) {
        val handle = BackupZip.ArchiveHandle.openFile(file)
            ?: return@withContext corruptedPreview("ZIP 백업 파일을 열 수 없거나 손상되었습니다.")
        handle.use { inspectArchive(it) }
    }

    suspend fun restore(
        context: Context,
        db: AppDatabase,
        uri: Uri,
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?> = emptyMap(),
        options: RestoreOptions = RestoreOptions(),
        skipSafetyBackup: Boolean = false,
        onLog: (suspend (String) -> Unit)? = null
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        val handle = BackupZip.ArchiveHandle.open(context, uri)
            ?: return@withContext BackupOperationResult(
                isExport = false,
                status = BackupOperationStatus.FAILED,
                errorMessage = "백업 파일을 열 수 없거나 손상되었습니다."
            )
        handle.use {
            executeRestore(
                context = context,
                db = db,
                handle = it,
                selectedDomains = selectedDomains,
                selectedItemKeysByDomain = selectedItemKeysByDomain,
                options = options,
                skipSafetyBackup = skipSafetyBackup,
                onLog = onLog
            )
        }
    }

    suspend fun restoreFromFile(
        context: Context,
        db: AppDatabase,
        file: File,
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?> = emptyMap(),
        options: RestoreOptions = RestoreOptions(),
        skipSafetyBackup: Boolean = false,
        onLog: (suspend (String) -> Unit)? = null
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        val handle = BackupZip.ArchiveHandle.openFile(file)
            ?: return@withContext BackupOperationResult(
                isExport = false,
                status = BackupOperationStatus.FAILED,
                errorMessage = "백업 파일을 열 수 없거나 손상되었습니다."
            )
        handle.use {
            executeRestore(
                context = context,
                db = db,
                handle = it,
                selectedDomains = selectedDomains,
                selectedItemKeysByDomain = selectedItemKeysByDomain,
                options = options,
                skipSafetyBackup = skipSafetyBackup,
                onLog = onLog
            )
        }
    }

    private fun inspectArchive(handle: BackupZip.ArchiveHandle): BackupPreview {
        val manifestBytes = handle.readEntryBytes(BackupFormatConstants.MANIFEST_ENTRY)
        val v4Manifest = manifestBytes?.let { JsonDataCodec.decodeManifest(it) }

        if (v4Manifest != null) {
            if (v4Manifest.backupFormatVersion > BackupFormatConstants.BACKUP_FORMAT_VERSION) {
                return BackupPreview(
                    manifest = v4Manifest,
                    integrityStatus = BackupIntegrityStatus.CORRUPTED,
                    integrityIssues = listOf(
                        "현재 앱(${BackupFormatConstants.BACKUP_FORMAT_VERSION})보다 새로운 백업 형식(v${v4Manifest.backupFormatVersion})입니다."
                    ),
                    formatTooNew = true,
                    formatError = "앱을 최신 버전으로 업데이트한 뒤 복원해 주세요."
                )
            }

            val issues = mutableListOf<String>()
            val summaries = linkedMapOf<String, DomainSummary>()
            val unknownDomains = mutableListOf<String>()
            val audioSet = v4Manifest.files.keys.toSet()

            v4Manifest.domains.forEach { (domainId, entry) ->
                val domain = BackupRegistry.find(domainId)
                if (domain == null) {
                    unknownDomains.add(domainId)
                    return@forEach
                }
                if (entry.file.isBlank() || !handle.hasEntry(entry.file)) {
                    issues.add("도메인 파일 누락: $domainId (${entry.file})")
                    return@forEach
                }
                val bytes = handle.readEntryBytes(entry.file)
                if (bytes == null) {
                    issues.add("도메인 파일 읽기 실패: $domainId")
                    return@forEach
                }
                if (entry.sha256.isNotBlank()) {
                    val actual = BackupZip.sha256OfBytes(bytes)
                    if (!actual.equals(entry.sha256, ignoreCase = true)) {
                        issues.add("해시 불일치: $domainId")
                    }
                }
                val envelope = JsonDataCodec.decodeEnvelope(bytes)
                if (envelope == null) {
                    issues.add("도메인 봉투 형식 오류: $domainId")
                    return@forEach
                }
                val migratedData = if (envelope.domainSchema < domain.schemaVersion && envelope.data != null) {
                    domain.migrate(envelope.domainSchema, envelope.data)
                } else {
                    envelope.data
                }
                val reader = SimpleDomainReader(
                    domainId = domainId,
                    schemaVersion = envelope.domainSchema,
                    rawData = migratedData,
                    zipAudioFiles = audioSet,
                    hasFileCheck = { path -> handle.hasEntry(path) }
                )
                summaries[domainId] = runCatching { domain.preview(reader) }.getOrElse {
                    issues.add("미리보기 파싱 오류: $domainId")
                    DomainSummary(domainId = domainId, itemCount = entry.count)
                }
            }

            // 파일 해시 확인 (샘플 검증: 누락 여부만 우선 확인해 preview 속도 확보, 복원 시 전체 SHA-256 검증)
            v4Manifest.files.forEach { (path, _) ->
                if (!handle.hasEntry(path)) {
                    issues.add("첨부 파일 누락: ${path.substringAfterLast('/')}")
                }
            }

            val status = when {
                issues.any { it.contains("형식 오류") || it.contains("읽기 실패") } ->
                    BackupIntegrityStatus.CORRUPTED
                issues.isNotEmpty() -> BackupIntegrityStatus.HASH_MISMATCH_WARNING
                else -> BackupIntegrityStatus.VERIFIED
            }

            return BackupPreview(
                manifest = v4Manifest,
                integrityStatus = status,
                integrityIssues = issues,
                isLegacy = false,
                domainSummaries = summaries,
                unknownDomains = unknownDomains
            )
        }

        // 구버전 v1~v3 백업 호환 읽기 어댑터
        val legacy = LegacyBackupReader.read(handle) ?: return corruptedPreview(
            "지원하지 않는 백업 파일 형식이거나 손상되었습니다."
        )
        val summaries = linkedMapOf<String, DomainSummary>()
        val audioSet = legacy.audioEntryMap.keys.toSet()
        legacy.envelopes.forEach { (domainId, envelope) ->
            val domain = BackupRegistry.find(domainId) ?: return@forEach
            val reader = SimpleDomainReader(
                domainId = domainId,
                schemaVersion = envelope.domainSchema,
                rawData = envelope.data,
                zipAudioFiles = audioSet,
                hasFileCheck = { path -> path in legacy.audioEntryMap || handle.hasEntry(path) }
            )
            summaries[domainId] = runCatching { domain.preview(reader) }.getOrElse {
                DomainSummary(domainId = domainId, itemCount = envelope.count)
            }
        }
        return BackupPreview(
            manifest = legacy.manifest,
            integrityStatus = legacy.integrityStatus,
            integrityIssues = legacy.integrityIssues,
            isLegacy = true,
            domainSummaries = summaries,
            unknownDomains = emptyList()
        )
    }

    private suspend fun executeRestore(
        context: Context,
        db: AppDatabase,
        handle: BackupZip.ArchiveHandle,
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?>,
        options: RestoreOptions,
        skipSafetyBackup: Boolean,
        onLog: (suspend (String) -> Unit)?
    ): BackupOperationResult {
        val manifestBytes = handle.readEntryBytes(BackupFormatConstants.MANIFEST_ENTRY)
        val v4Manifest = manifestBytes?.let { JsonDataCodec.decodeManifest(it) }
        val legacyArchive = if (v4Manifest == null) LegacyBackupReader.read(handle) else null

        if (v4Manifest == null && legacyArchive == null) {
            return BackupOperationResult(
                isExport = false,
                status = BackupOperationStatus.FAILED,
                errorMessage = "지원하지 않는 백업 파일 형식이거나 손상되었습니다."
            )
        }

        if (v4Manifest != null && v4Manifest.backupFormatVersion > BackupFormatConstants.BACKUP_FORMAT_VERSION) {
            return BackupOperationResult(
                isExport = false,
                status = BackupOperationStatus.FAILED,
                errorMessage = "현재 앱보다 새로운 백업 형식(v${v4Manifest.backupFormatVersion})은 복원할 수 없습니다."
            )
        }

        val effectiveManifest = v4Manifest ?: legacyArchive!!.manifest
        val isLegacy = legacyArchive != null
        val warnings = mutableListOf<BackupWarning>()
        val targetDomains = BackupRegistry.topologicalOrder(
            selectedDomains.filter { it in effectiveManifest.domains }
        )
        if (targetDomains.isEmpty()) {
            return BackupOperationResult(
                isExport = false,
                status = BackupOperationStatus.FAILED,
                errorMessage = "복원할 수 있는 항목이 선택되지 않았습니다."
            )
        }

        // 알 수 없는 도메인 경고 기록
        effectiveManifest.domains.keys.forEach { id ->
            if (BackupRegistry.find(id) == null) {
                warnings.add(
                    BackupWarning(
                        code = BackupWarning.CODE_UNKNOWN_DOMAIN,
                        domain = id,
                        message = "알 수 없는 도메인($id)은 건너뜁니다."
                    )
                )
            }
        }

        // 선택된 도메인 JSON 읽기 + 해시 검증
        onLog?.invoke("백업 데이터 무결성 확인 중...")
        val envelopesByDomain = linkedMapOf<String, DomainEnvelope>()
        for (domain in targetDomains) {
            val entry = effectiveManifest.domains[domain.id] ?: continue
            val envelope = if (isLegacy) {
                legacyArchive!!.envelopes[domain.id]
            } else {
                val bytes = handle.readEntryBytes(entry.file)
                if (bytes == null) {
                    return BackupOperationResult(
                        isExport = false,
                        status = BackupOperationStatus.FAILED,
                        errorMessage = "도메인 파일(${entry.file})을 읽을 수 없습니다."
                    )
                }
                if (entry.sha256.isNotBlank()) {
                    val actual = BackupZip.sha256OfBytes(bytes)
                    if (!actual.equals(entry.sha256, ignoreCase = true)) {
                        if (!options.allowHashMismatch) {
                            return BackupOperationResult(
                                isExport = false,
                                status = BackupOperationStatus.FAILED,
                                errorMessage = "해시 불일치가 감지되었습니다(${domain.title.resolve(context)})."
                            )
                        }
                        warnings.add(
                            BackupWarning(
                                code = BackupWarning.CODE_HASH_MISMATCH,
                                domain = domain.id,
                                message = "해시 불일치를 무시하고 계속 복원함"
                            )
                        )
                    }
                }
                JsonDataCodec.decodeEnvelope(bytes)
            }

            if (envelope == null) {
                return BackupOperationResult(
                    isExport = false,
                    status = BackupOperationStatus.FAILED,
                    errorMessage = "도메인 데이터 형식이 올바르지 않습니다(${domain.title.resolve(context)})."
                )
            }

            if (envelope.domainSchema > domain.schemaVersion) {
                warnings.add(
                    BackupWarning(
                        code = BackupWarning.CODE_DOMAIN_SCHEMA_TOO_NEW,
                        domain = domain.id,
                        message = "현재 앱보다 새로운 스키마(v${envelope.domainSchema})이므로 건너뜁니다."
                    )
                )
                continue
            }

            val finalData = if (envelope.domainSchema < domain.schemaVersion && envelope.data != null) {
                domain.migrate(envelope.domainSchema, envelope.data)
            } else {
                envelope.data
            }
            envelopesByDomain[domain.id] = envelope.copy(data = finalData)
        }

        // 복원 전 안전 백업 (실패 시 복원 중단)
        var safetyBackupPath: String? = null
        if (!skipSafetyBackup) {
            try {
                val safetyFile = BackupExporter.createPreRestoreSafetyBackup(context, db, onLog)
                safetyBackupPath = safetyFile.absolutePath
            } catch (e: Exception) {
                return BackupOperationResult(
                    isExport = false,
                    status = BackupOperationStatus.FAILED,
                    errorMessage = "복원 전 안전 백업 생성에 실패하여 복원을 중단했습니다: ${e.message ?: "오류"}"
                )
            }
        }

        // 오디오 파일을 임시 스테이징 폴더에 풀고 해시 검증
        val stageDir = File(context.cacheDir, "$STAGE_DIR_NAME/${System.nanoTime()}").apply { mkdirs() }
        val stagedAudioFiles = linkedMapOf<String, File>()
        val stagedAudioHashes = linkedMapOf<String, String>()
        val audioDir = AppStorageManager.getManagedAudioDir(context)
        val restoredDomainIds = mutableListOf<String>()
        var totalSkipped = 0
        var restartRecommended = false

        try {
            val needAudio = targetDomains.any { it.id == "sound_library" }
            if (needAudio) {
                onLog?.invoke("사용자 추가 음원 파일 확인 중...")
                val audioSources: Map<String, String> = if (isLegacy) {
                    legacyArchive!!.audioEntryMap
                } else {
                    effectiveManifest.files.keys
                        .filter { it.startsWith(BackupFormatConstants.FILES_AUDIO_DIR) }
                        .associateWith { it }
                }

                for ((virtualPath, realEntryPath) in audioSources) {
                    val fileName = BackupZip.sanitizeFileName(virtualPath.substringAfterLast('/'))
                    val destStage = File(stageDir, fileName)
                    val pair = handle.copyEntryToFileAndHash(realEntryPath, destStage) ?: continue
                    val (actualHash, _) = pair
                    val expectedHash = effectiveManifest.files[virtualPath]?.sha256.orEmpty()
                    if (!isLegacy && expectedHash.isNotBlank() && !actualHash.equals(expectedHash, ignoreCase = true)) {
                        if (!options.allowHashMismatch) {
                            return BackupOperationResult(
                                isExport = false,
                                status = BackupOperationStatus.FAILED,
                                safetyBackupPath = safetyBackupPath,
                                errorMessage = "음원 파일 해시 불일치: $fileName"
                            )
                        }
                        warnings.add(
                            BackupWarning(
                                code = BackupWarning.CODE_HASH_MISMATCH,
                                domain = "sound_library",
                                itemName = fileName,
                                message = "음원 파일 해시 불일치를 무시하고 복원함"
                            )
                        )
                    }
                    stagedAudioFiles[virtualPath] = destStage
                    stagedAudioHashes[virtualPath] = actualHash
                }
            }

            val restoreCtx = RestoreContext(
                context = context,
                db = db,
                options = options,
                selectedDomains = envelopesByDomain.keys.toSet(),
                selectedItemKeysByDomain = selectedItemKeysByDomain,
                audioDir = audioDir,
                stagedAudioFiles = stagedAudioFiles,
                stagedAudioHashes = stagedAudioHashes,
                warnings = warnings,
                isLegacyArchive = isLegacy
            )

            // 단일 DB 트랜잭션 안에서 위상 정렬 순으로 복원 실행
            try {
                db.withTransaction {
                    for (domain in targetDomains) {
                        val envelope = envelopesByDomain[domain.id] ?: continue
                        onLog?.invoke("${domain.title.resolve(context)} 복원 중...")
                        val reader = SimpleDomainReader(
                            domainId = domain.id,
                            schemaVersion = envelope.domainSchema,
                            rawData = envelope.data,
                            zipAudioFiles = stagedAudioFiles.keys.ifEmpty { effectiveManifest.files.keys.toSet() },
                            stagedFiles = stagedAudioFiles,
                            stagedHashes = stagedAudioHashes,
                            hasFileCheck = { path ->
                                path in stagedAudioFiles || handle.hasEntry(path)
                            }
                        )
                        val result = domain.restore(restoreCtx, reader, options.mode)
                        restoredDomainIds.add(domain.id)
                        totalSkipped += result.skippedCount
                        warnings.addAll(result.warnings)
                        if (result.restartRecommended) restartRecommended = true
                    }
                }
            } catch (e: Exception) {
                // DB 트랜잭션 롤백됨: 이번에 새로 복사한 오디오 파일만 삭제 (기존 파일은 보호)
                restoreCtx.copiedAudioFiles.forEach { f ->
                    runCatching { if (f.exists()) f.delete() }
                }
                return BackupOperationResult(
                    isExport = false,
                    status = BackupOperationStatus.FAILED,
                    safetyBackupPath = safetyBackupPath,
                    warnings = warnings,
                    errorMessage = "복원 중 오류가 발생하여 변경 사항을 되돌렸습니다: ${e.message ?: "오류"}"
                )
            }

            // DB 커밋 성공 후 SharedPreferences 저장소당 edit() 한 번으로 일괄 적용
            if (restoreCtx.deferredPrefsWrites.isNotEmpty()) {
                val grouped = restoreCtx.deferredPrefsWrites.groupBy { it.prefsName }
                grouped.forEach { (prefsName, writes) ->
                    val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    val editor = prefs.edit()
                    writes.forEach { it.applyBlock(editor) }
                    editor.commit()
                }
            }

            // 복원 후 훅 실행 (알람 재등록, 내장 음원 보장, 저장소 리로드)
            onLog?.invoke("복원 후 마무리 작업 중...")
            for (domain in targetDomains) {
                if (domain.id in restoredDomainIds) {
                    runCatching { domain.afterRestore(restoreCtx) }
                }
            }

            val finalStatus = if (warnings.isEmpty()) {
                BackupOperationStatus.SUCCESS
            } else {
                BackupOperationStatus.SUCCESS_WITH_WARNINGS
            }
            return BackupOperationResult(
                isExport = false,
                status = finalStatus,
                safetyBackupPath = safetyBackupPath,
                restoredDomains = restoredDomainIds,
                skippedCount = totalSkipped,
                warnings = warnings,
                restartRecommended = restartRecommended
            )
        } finally {
            runCatching { stageDir.deleteRecursively() }
        }
    }

    private fun corruptedPreview(message: String): BackupPreview = BackupPreview(
        manifest = BackupManifest(),
        integrityStatus = BackupIntegrityStatus.CORRUPTED,
        integrityIssues = listOf(message),
        formatError = message
    )

    private class SimpleDomainReader(
        override val domainId: String,
        override val schemaVersion: Int,
        override val rawData: JsonElement?,
        private val zipAudioFiles: Set<String>,
        private val stagedFiles: Map<String, File> = emptyMap(),
        private val stagedHashes: Map<String, String> = emptyMap(),
        private val hasFileCheck: (String) -> Boolean
    ) : DomainReader {
        override fun hasZipFile(entryPath: String): Boolean = hasFileCheck(entryPath)
        override fun getStagedFile(entryPath: String): File? = stagedFiles[entryPath]
        override fun listZipAudioFiles(): Set<String> = zipAudioFiles
        override fun getStagedFileHash(entryPath: String): String? = stagedHashes[entryPath]
    }
}
