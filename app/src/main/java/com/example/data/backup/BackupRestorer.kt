package com.example.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.backup.domains.ReservationsDomain
import com.example.data.backup.domains.SoundLibraryDomain
import com.example.data.backup.legacy.LegacyBackupReader
import com.example.data.local.AppDatabase
import com.example.data.local.AppStorageManager
import com.google.gson.JsonElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Backup Format v4 통합 복원 엔진 (업그레이드).
 *
 * 지원 범위:
 * - 표준 v4 백업 ZIP (`manifest.json` + `domains/<id>.json` + `files/audio/<file>` + `audio_list.json`)
 * - `manifest.json`이 누락·편집된 v4 도메인 ZIP (`domains/<id>.json` 자동 스캔 복구)
 * - 폴더째 재압축된 ZIP 및 다중 문자셋(UTF-8/CP949/EUC-KR) 엔트리명 ZIP
 * - 구버전(v1~v3) 백업 ZIP (`alarms_backup.json`, `settings_backup.json`, `backup.json`, `data/<table_name>.json`, 루트 음원 파일)
 * - 단독 `.json` 백업 파일 (단일 v4 도메인, 구버전 통합 JSON, 학습 번들 JSON, 타종 설정 JSON, 예약 배열 JSON)
 */
object BackupRestorer {
    private const val STAGE_DIR_NAME = "backup_stage_tmp"

    private val NON_AUDIO_EXTS = setOf(
        "json", "txt", "csv", "db", "sqlite", "sqlite3", "db-wal", "db-shm", "wal", "shm",
        "png", "jpg", "jpeg", "webp", "gif", "bmp"
    )

    suspend fun peek(context: Context, uri: Uri): BackupPreview = withContext(Dispatchers.IO) {
        val startMs = android.os.SystemClock.elapsedRealtime()
        val handle = BackupZip.ArchiveHandle.open(context, uri)
            ?: return@withContext corruptedPreview("백업 파일(ZIP/JSON)을 열 수 없거나 손상되었습니다.").also {
                com.example.alarm.ActivityLogTracker.logBackup(
                    context,
                    "BACKUP_PEEK_FAILED",
                    "백업 미리보기 실패: 파일 열기 불가 (${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                )
            }
        handle.use { inspectArchive(it) }.also { preview ->
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_PEEK_RESULT",
                "백업 미리보기 완료 (${android.os.SystemClock.elapsedRealtime() - startMs}ms): " +
                    "형식=${if (preview.isLegacy) "legacy" else "v${preview.manifest?.backupFormatVersion ?: "?"}"}, " +
                    "무결성=${preview.integrityStatus}, 도메인=${preview.domainSummaries.size}개" +
                    "(${preview.domainSummaries.entries.joinToString(",") { "${it.key}=${it.value.itemCount}" }}), " +
                    "이슈=${preview.integrityIssues.size}건"
            )
        }
    }

    suspend fun peekFile(file: File): BackupPreview = withContext(Dispatchers.IO) {
        val handle = BackupZip.ArchiveHandle.openFile(file)
            ?: return@withContext corruptedPreview("백업 파일(ZIP/JSON)을 열 수 없거나 손상되었습니다.")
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
        val explicitV4Manifest = manifestBytes?.let { JsonDataCodec.decodeManifest(it) }
        val reconstructedV4Manifest = if (explicitV4Manifest == null) {
            reconstructManifestFromV4Domains(handle)
        } else {
            null
        }
        val v4Manifest = explicitV4Manifest ?: reconstructedV4Manifest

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
            var hasHashMismatch = false
            var hasFatalDomainCorruption = false
            val summaries = linkedMapOf<String, DomainSummary>()
            val unknownDomains = mutableListOf<String>()
            val audioSet = discoverAllAudioPaths(handle, v4Manifest)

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
                    hasFatalDomainCorruption = true
                    return@forEach
                }
                if (entry.sha256.isNotBlank()) {
                    val actual = BackupZip.sha256OfBytes(bytes)
                    if (!actual.equals(entry.sha256, ignoreCase = true)) {
                        issues.add("해시 불일치: $domainId")
                        hasHashMismatch = true
                    }
                }
                val envelope = decodeDomainEnvelopeFlexible(bytes, domainId, entry.schema)
                if (envelope == null) {
                    issues.add("도메인 봉투 형식 오류: $domainId")
                    hasFatalDomainCorruption = true
                    return@forEach
                }
                val migratedData = if (envelope.domainSchema < domain.schemaVersion && envelope.data != null) {
                    runCatching { domain.migrate(envelope.domainSchema, envelope.data) }.getOrDefault(envelope.data)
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

            // 첨부 음원 파일 누락은 경고(issues)로 안내하되, 해시 변조(HASH_MISMATCH_WARNING)로 복원 버튼을 잠그지 않음
            v4Manifest.files.forEach { (path, _) ->
                if (!handle.hasEntry(path)) {
                    val shortName = path.substringAfterLast('/')
                    val hasByName = audioSet.any { it.substringAfterLast('/').equals(shortName, ignoreCase = true) }
                    if (!hasByName) {
                        issues.add("첨부 음원 누락: $shortName (기본 알람음 대체 또는 건너뛰기 적용)")
                    }
                }
            }

            val status = when {
                hasFatalDomainCorruption && summaries.isEmpty() -> BackupIntegrityStatus.CORRUPTED
                hasFatalDomainCorruption -> BackupIntegrityStatus.CORRUPTED
                hasHashMismatch -> BackupIntegrityStatus.HASH_MISMATCH_WARNING
                reconstructedV4Manifest != null -> BackupIntegrityStatus.NO_MANIFEST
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
        val restoreStartMs = android.os.SystemClock.elapsedRealtime()
        com.example.alarm.ActivityLogTracker.logBackup(
            context,
            "BACKUP_RESTORE_START",
            "백업 복원 시작: 선택도메인=${selectedDomains.size}개(${selectedDomains.sorted().joinToString(",")}), " +
                "모드=${options.mode}, 깨진참조건너뛰기=${options.skipBrokenRefs}, 해시불일치허용=${options.allowHashMismatch}, 안전백업생략=$skipSafetyBackup"
        )
        val manifestBytes = handle.readEntryBytes(BackupFormatConstants.MANIFEST_ENTRY)
        val explicitV4Manifest = manifestBytes?.let { JsonDataCodec.decodeManifest(it) }
        val reconstructedV4Manifest = if (explicitV4Manifest == null) {
            reconstructManifestFromV4Domains(handle)
        } else {
            null
        }
        val v4Manifest = explicitV4Manifest ?: reconstructedV4Manifest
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
                    if (options.skipBrokenRefs && targetDomains.size > 1) {
                        warnings.add(
                            BackupWarning(
                                code = BackupWarning.CODE_DOMAIN_PARSE_ERROR,
                                domain = domain.id,
                                message = "도메인 파일(${entry.file})이 누락되어 건너뜁니다."
                            )
                        )
                        continue
                    }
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
                decodeDomainEnvelopeFlexible(bytes, domain.id, entry.schema)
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
                runCatching { domain.migrate(envelope.domainSchema, envelope.data) }.getOrDefault(envelope.data)
            } else {
                envelope.data
            }
            envelopesByDomain[domain.id] = envelope.copy(data = finalData)
        }

        if (envelopesByDomain.isEmpty()) {
            return BackupOperationResult(
                isExport = false,
                status = BackupOperationStatus.FAILED,
                warnings = warnings,
                errorMessage = "복원 가능한 유효 도메인 데이터가 없습니다."
            )
        }

        // 복원 전 안전 백업 (공간 부족 등으로 실패하더라도 경고를 남기고 사용자 복원은 계속 진행)
        var safetyBackupPath: String? = null
        if (!skipSafetyBackup) {
            try {
                val safetyFile = BackupExporter.createPreRestoreSafetyBackup(context, db, onLog)
                safetyBackupPath = safetyFile.absolutePath
            } catch (e: Exception) {
                warnings.add(
                    BackupWarning(
                        code = "SAFETY_BACKUP_SKIPPED",
                        domain = "restore",
                        message = "복원 전 안전 백업을 생략하고 복원을 진행했습니다: ${e.message ?: "저장공간 부족"}"
                    )
                )
            }
        }

        // audio_list.json 읽기 (존재 시 음원 ID / 원래 파일명 / 제목 기반 정밀 매핑에 활용)
        val audioListEntries: List<BackupAudioListEntry> = handle.readEntryBytes(BackupFormatConstants.AUDIO_LIST_ENTRY)
            ?.let { JsonDataCodec.decodeAudioList(it)?.items }
            .orEmpty()

        // 오디오 파일을 임시 스테이징 폴더에 풀고 해시 검증 (sound_library 또는 reservations 복원 시 스테이징)
        val stageDir = File(context.cacheDir, "$STAGE_DIR_NAME/${System.nanoTime()}").apply { mkdirs() }
        val stagedAudioFiles = linkedMapOf<String, File>()
        val stagedAudioHashes = linkedMapOf<String, String>()
        val audioDir = AppStorageManager.getManagedAudioDir(context)
        val restoredDomainIds = mutableListOf<String>()
        var totalSkipped = 0
        var restartRecommended = false

        try {
            val needAudio = targetDomains.any {
                it.id == SoundLibraryDomain.ID || it.id == ReservationsDomain.ID
            }
            if (needAudio) {
                onLog?.invoke("사용자 추가 음원 파일 확인 중...")
                val audioSources: Map<String, String> = if (isLegacy) {
                    legacyArchive!!.audioEntryMap
                } else {
                    collectV4AudioSourceMap(handle, effectiveManifest, audioListEntries)
                }

                var stageIdx = 0
                for ((virtualPath, realEntryPath) in audioSources) {
                    val fileName = BackupZip.sanitizeFileName(virtualPath.substringAfterLast('/'))
                    val destStage = File(stageDir, "${stageIdx}_$fileName")
                    stageIdx++
                    val pair = handle.copyEntryToFileAndHash(realEntryPath, destStage) ?: continue
                    val (actualHash, _) = pair
                    val expectedHash = effectiveManifest.files[virtualPath]?.sha256
                        ?.ifBlank {
                            audioListEntries.firstOrNull { it.zipPath == virtualPath }?.sha256.orEmpty()
                        }.orEmpty()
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
                                domain = SoundLibraryDomain.ID,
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
                audioListEntries = audioListEntries,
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
                com.example.alarm.ActivityLogTracker.logBackup(
                    context,
                    "BACKUP_RESTORE_TX_ERROR",
                    "백업 복원 DB 트랜잭션 롤백 (${android.os.SystemClock.elapsedRealtime() - restoreStartMs}ms): ${e.javaClass.simpleName}: ${e.message}"
                )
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

            // 복원 후 훅 실행 (알람 재등록, 내장 음원 보장, 마이그레이션 완료 표식, 저장소 리로드)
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
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_RESTORE_COMPLETE",
                "백업 복원 완료 (${android.os.SystemClock.elapsedRealtime() - restoreStartMs}ms): " +
                    "상태=$finalStatus, 복원도메인=${restoredDomainIds.size}개(${restoredDomainIds.joinToString(",")}), " +
                    "audio_list=${audioListEntries.size}건, 스테이징음원=${stagedAudioFiles.size}개, " +
                    "건너뜀=${totalSkipped}건, 경고=${warnings.size}건, 안전백업=${safetyBackupPath != null}"
            )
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

    /**
     * `domains/<id>.json` 파일에서 표준 봉투(`csat-time.domain`)는 물론,
     * 사용자가 직접 편집해 배열/객체만 남긴 순수 JSON 파일도 유연하게 디코딩합니다.
     */
    private fun decodeDomainEnvelopeFlexible(
        bytes: ByteArray,
        fallbackDomainId: String,
        fallbackSchema: Int
    ): DomainEnvelope? {
        JsonDataCodec.decodeEnvelope(bytes)?.let { return it }
        return runCatching {
            val parsed = JsonDataCodec.parseUtf8(bytes)
            if (parsed.isJsonArray) {
                DomainEnvelope(
                    format = BackupFormatConstants.DOMAIN_FORMAT,
                    domain = fallbackDomainId,
                    domainSchema = fallbackSchema,
                    count = parsed.asJsonArray.size(),
                    data = parsed
                )
            } else if (parsed.isJsonObject) {
                val obj = parsed.asJsonObject
                // format 필드가 누락되었지만 data 필드가 있는 반-봉투 JSON
                val payload = if (obj.has("data") && (obj.has("domain") || obj.has("domainSchema"))) {
                    obj.get("data")
                } else {
                    obj
                }
                DomainEnvelope(
                    format = BackupFormatConstants.DOMAIN_FORMAT,
                    domain = obj.stringOrDefault("domain", fallbackDomainId),
                    domainSchema = obj.intOrDefault("domainSchema", fallbackSchema),
                    exportedAt = obj.stringOrDefault("exportedAt", ""),
                    count = obj.intOrDefault("count", 0),
                    data = payload
                )
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * `manifest.json`이 누락되거나 손상된 v4 구조 ZIP(`domains/<id>.json`)에서 가상 매니페스트를 자동 재구성합니다.
     */
    private fun reconstructManifestFromV4Domains(handle: BackupZip.ArchiveHandle): BackupManifest? {
        val domainEntries = handle.entryNames.filter { path ->
            val lower = path.lowercase(Locale.ROOT)
            lower.startsWith(BackupFormatConstants.DOMAINS_DIR) && lower.endsWith(".json")
        }
        if (domainEntries.isEmpty()) return null

        val domainsMap = linkedMapOf<String, BackupManifestDomainEntry>()
        var exportedAt = ""
        domainEntries.forEach { entryPath ->
            val fileNameNoExt = entryPath.substringAfterLast('/').removeSuffix(".json").removeSuffix(".JSON")
            val bytes = handle.readEntryBytes(entryPath) ?: return@forEach
            val env = decodeDomainEnvelopeFlexible(bytes, fileNameNoExt, 1) ?: return@forEach
            val domainId = env.domain.ifBlank { fileNameNoExt }
            if (exportedAt.isBlank() && env.exportedAt.isNotBlank()) {
                exportedAt = env.exportedAt
            }
            domainsMap[domainId] = BackupManifestDomainEntry(
                schema = env.domainSchema,
                count = env.count,
                file = entryPath,
                sha256 = "",
                sizeBytes = bytes.size.toLong()
            )
        }
        if (domainsMap.isEmpty()) return null

        val audioListItems = handle.readEntryBytes(BackupFormatConstants.AUDIO_LIST_ENTRY)
            ?.let { JsonDataCodec.decodeAudioList(it)?.items }
            .orEmpty()
            .associateBy { it.zipPath }

        val filesMap = linkedMapOf<String, BackupManifestFileEntry>()
        handle.entryNames.forEach { path ->
            if (isAudioArchiveEntry(path)) {
                val virtualPath = if (path.startsWith(BackupFormatConstants.FILES_AUDIO_DIR)) {
                    path
                } else {
                    "${BackupFormatConstants.FILES_AUDIO_DIR}${BackupZip.sanitizeFileName(path.substringAfterLast('/'))}"
                }
                val meta = audioListItems[path] ?: audioListItems[virtualPath]
                filesMap[virtualPath] = BackupManifestFileEntry(
                    ownerDomain = meta?.ownerDomain?.ifBlank { SoundLibraryDomain.ID } ?: SoundLibraryDomain.ID,
                    sha256 = "",
                    sizeBytes = handle.getEntrySize(path),
                    originalName = meta?.originalUriPath.orEmpty(),
                    soundTitle = meta?.name.orEmpty(),
                    durationSeconds = meta?.durationSeconds ?: 0
                )
            }
        }

        return BackupManifest(
            format = BackupFormatConstants.BACKUP_FORMAT,
            backupFormatVersion = BackupFormatConstants.BACKUP_FORMAT_VERSION,
            createdAtKst = exportedAt,
            createdAt = exportedAt,
            domains = domainsMap,
            files = filesMap
        )
    }

    private fun discoverAllAudioPaths(
        handle: BackupZip.ArchiveHandle,
        manifest: BackupManifest
    ): Set<String> {
        val result = linkedSetOf<String>()
        result.addAll(manifest.files.keys)
        handle.entryNames.forEach { path ->
            if (isAudioArchiveEntry(path)) {
                if (path.startsWith(BackupFormatConstants.FILES_AUDIO_DIR)) {
                    result.add(path)
                } else {
                    result.add("${BackupFormatConstants.FILES_AUDIO_DIR}${path.substringAfterLast('/')}")
                }
            }
        }
        return result
    }

    private fun collectV4AudioSourceMap(
        handle: BackupZip.ArchiveHandle,
        manifest: BackupManifest,
        audioListEntries: List<BackupAudioListEntry>
    ): Map<String, String> {
        val map = linkedMapOf<String, String>()
        manifest.files.keys
            .filter { it.startsWith(BackupFormatConstants.FILES_AUDIO_DIR) }
            .forEach { path ->
                if (handle.hasEntry(path)) {
                    map[path] = path
                }
            }
        audioListEntries.forEach { item ->
            val zp = item.zipPath.ifBlank { "${BackupFormatConstants.FILES_AUDIO_DIR}${item.fileName}" }
            if (zp !in map && handle.hasEntry(zp)) {
                map[zp] = zp
            }
        }
        // ZIP 내부에 직접 들어있는 추가 음원 파일(`files/audio/*` 또는 루트 오디오 파일)도 누락 없이 수집
        handle.entryNames.forEach { entryPath ->
            if (!isAudioArchiveEntry(entryPath)) return@forEach
            val virtualPath = if (entryPath.startsWith(BackupFormatConstants.FILES_AUDIO_DIR)) {
                entryPath
            } else {
                "${BackupFormatConstants.FILES_AUDIO_DIR}${BackupZip.sanitizeFileName(entryPath.substringAfterLast('/'))}"
            }
            if (virtualPath !in map) {
                map[virtualPath] = entryPath
            }
        }
        return map
    }

    private fun isAudioArchiveEntry(entryPath: String): Boolean {
        val lower = entryPath.lowercase(Locale.ROOT)
        if (lower.startsWith(BackupFormatConstants.DOMAINS_DIR) ||
            lower.startsWith("data/") ||
            lower.startsWith("csv/") ||
            lower.startsWith("snapshot/") ||
            lower.startsWith("images/")
        ) {
            return false
        }
        if (lower.startsWith(BackupFormatConstants.FILES_AUDIO_DIR)) {
            val fn = lower.substringAfterLast('/')
            return fn.isNotBlank() && !fn.endsWith(".json")
        }
        val fileName = lower.substringAfterLast('/')
        val ext = fileName.substringAfterLast('.', "")
        return ext.isNotBlank() && ext !in NON_AUDIO_EXTS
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
