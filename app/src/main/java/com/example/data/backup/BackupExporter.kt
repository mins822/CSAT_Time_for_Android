package com.example.data.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.google.gson.JsonElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Date
import java.util.Locale
import java.util.zip.ZipOutputStream

/**
 * Backup Format v4 내보내기 엔진 (업그레이드).
 *
 * - 모든 DB 도메인 읽기는 단일 트랜잭션 스냅샷에서 수행하며 DB를 절대 수정하지 않습니다.
 * - `domains/<id>.json` (도메인 데이터), `files/audio/<file>` (사용자 음원 파일), `audio_list.json` (음원 파일 매핑 리스트),
 *   그리고 모든 해시가 확정된 뒤 마지막에 기록하는 `manifest.json`으로 구성됩니다.
 * - 임시 ZIP에 작성 완료 후 목적지(SAF / Downloads / File)로 원자적으로 이동합니다.
 */
object BackupExporter {
    private const val PRE_RESTORE_DIR = "pre_restore"
    private const val MAX_PRE_RESTORE_BACKUPS = 2
    private const val TEMP_DIR = "backup_write_tmp"
    private const val BUFFER_SIZE = 16 * 1024
    private const val MIN_USABLE_SPACE_FOR_AUDIO_SAFETY_BACKUP = 120L * 1024L * 1024L // 120 MB

    suspend fun summarizeAll(
        context: Context,
        db: AppDatabase,
        includeHidden: Boolean = false
    ): List<DomainSummary> = withContext(Dispatchers.IO) {
        val ctx = BackupContext(
            context = context,
            db = db,
            exportedAtIso = JsonDataCodec.nowIsoKst()
        )
        val targets = if (includeHidden) BackupRegistry.domains else BackupRegistry.visibleDomains
        targets.map { domain ->
            runCatching { domain.summarize(ctx) }.getOrElse {
                DomainSummary(domainId = domain.id, itemCount = 0, isAlwaysVisible = domain.isSettingsDomain)
            }
        }
    }

    suspend fun exportToFile(
        context: Context,
        db: AppDatabase,
        outputFile: File,
        selectedDomains: Set<String> = BackupRegistry.allIds,
        selectedItemKeysByDomain: Map<String, Set<String>?> = emptyMap(),
        includeAudioFiles: Boolean = true,
        onLog: (suspend (String) -> Unit)? = null
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, TEMP_DIR).apply { mkdirs() }
        val tempZip = File(tempDir, "exp_${System.nanoTime()}.zip")
        try {
            val buildResult = buildArchive(
                context = context,
                db = db,
                tempZip = tempZip,
                selectedDomains = selectedDomains,
                selectedItemKeysByDomain = selectedItemKeysByDomain,
                includeAudioFiles = includeAudioFiles,
                onLog = onLog
            )
            if (!buildResult.isSuccess) return@withContext buildResult
            outputFile.parentFile?.mkdirs()
            moveOrCopyAtomically(tempZip, outputFile)
            buildResult.copy(destinationLabel = outputFile.absolutePath)
        } catch (e: Exception) {
            runCatching { tempZip.delete() }
            BackupOperationResult(
                isExport = true,
                status = BackupOperationStatus.FAILED,
                errorMessage = e.message ?: "백업 파일 생성에 실패했습니다."
            )
        } finally {
            runCatching { if (tempZip.exists()) tempZip.delete() }
        }
    }

    suspend fun exportToDestination(
        context: Context,
        db: AppDatabase,
        customTreeUriStr: String? = null,
        selectedDomains: Set<String> = BackupRegistry.allIds,
        selectedItemKeysByDomain: Map<String, Set<String>?> = emptyMap(),
        archiveFileName: String = BackupZip.buildArchiveFileName(),
        includeAudioFiles: Boolean = true,
        onLog: (suspend (String) -> Unit)? = null
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        val startMs = android.os.SystemClock.elapsedRealtime()
        val tempDir = File(context.cacheDir, TEMP_DIR).apply { mkdirs() }
        val tempZip = File(tempDir, "exp_${System.nanoTime()}.zip")
        com.example.alarm.ActivityLogTracker.logBackup(
            context,
            "BACKUP_EXPORT_START",
            "백업 내보내기 시작: 대상파일=$archiveFileName, 선택도메인=${selectedDomains.size}개(${selectedDomains.sorted().joinToString(",")}), 음원포함=$includeAudioFiles, 사용자폴더=${!customTreeUriStr.isNullOrBlank()}"
        )
        try {
            val buildResult = buildArchive(
                context = context,
                db = db,
                tempZip = tempZip,
                selectedDomains = selectedDomains,
                selectedItemKeysByDomain = selectedItemKeysByDomain,
                includeAudioFiles = includeAudioFiles,
                onLog = onLog
            )
            if (!buildResult.isSuccess) {
                com.example.alarm.ActivityLogTracker.logBackup(
                    context,
                    "BACKUP_EXPORT_FAILED",
                    "백업 아카이브 빌드 실패 (${android.os.SystemClock.elapsedRealtime() - startMs}ms): ${buildResult.errorMessage}"
                )
                return@withContext buildResult
            }

            onLog?.invoke("백업 파일을 저장하는 중...")
            val extraWarnings = mutableListOf<BackupWarning>()
            val savedLabel = writeTempZipToDestination(
                context = context,
                tempZip = tempZip,
                customTreeUriStr = customTreeUriStr,
                archiveFileName = archiveFileName,
                onFallbackWarning = { msg ->
                    extraWarnings.add(
                        BackupWarning(
                            code = "EXPORT_FOLDER_FALLBACK",
                            domain = "export",
                            message = msg
                        )
                    )
                }
            ) ?: run {
                com.example.alarm.ActivityLogTracker.logBackup(
                    context,
                    "BACKUP_EXPORT_WRITE_FAILED",
                    "백업 파일 목적지 저장 실패 (${android.os.SystemClock.elapsedRealtime() - startMs}ms, ZIP크기=${com.example.alarm.ActivityLogTracker.formatBytes(tempZip.length())})"
                )
                return@withContext BackupOperationResult(
                    isExport = true,
                    status = BackupOperationStatus.FAILED,
                    exportedDomains = buildResult.exportedDomains,
                    warnings = buildResult.warnings + extraWarnings,
                    errorMessage = "저장 위치에 파일을 기록할 수 없습니다."
                )
            }

            val allWarnings = buildResult.warnings + extraWarnings
            val finalStatus = if (allWarnings.isEmpty()) {
                BackupOperationStatus.SUCCESS
            } else {
                BackupOperationStatus.SUCCESS_WITH_WARNINGS
            }
            onLog?.invoke("백업 저장 완료: $savedLabel")
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_EXPORT_COMPLETE",
                "백업 내보내기 완료 (${android.os.SystemClock.elapsedRealtime() - startMs}ms): 상태=$finalStatus, 크기=${com.example.alarm.ActivityLogTracker.formatBytes(tempZip.length())}, 도메인=${buildResult.exportedDomains.size}개, 경고=${allWarnings.size}건, 경로=$savedLabel"
            )
            buildResult.copy(
                status = finalStatus,
                warnings = allWarnings,
                destinationLabel = savedLabel
            )
        } catch (e: Exception) {
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_EXPORT_ERROR",
                "백업 내보내기 예외 (${android.os.SystemClock.elapsedRealtime() - startMs}ms): ${e.javaClass.simpleName}: ${e.message}"
            )
            BackupOperationResult(
                isExport = true,
                status = BackupOperationStatus.FAILED,
                errorMessage = e.message ?: "백업 내보내기 중 오류가 발생했습니다."
            )
        } finally {
            runCatching { if (tempZip.exists()) tempZip.delete() }
        }
    }

    /**
     * 복원 직전 v4 안전 백업을 `filesDir/pre_restore/`에 생성하고 최신 2개만 유지합니다.
     * - 내부 저장소 여유 공간이 부족하거나 음원 포함 백업이 실패하면 자동으로 JSON 전용 경량 안전 백업으로 폴백합니다.
     */
    suspend fun createPreRestoreSafetyBackup(
        context: Context,
        db: AppDatabase,
        onLog: (suspend (String) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, PRE_RESTORE_DIR).apply { mkdirs() }
        val fileName = "CSATTime_PreRestore_${JsonDataCodec.nowFileTimestampKst()}.zip"
        val outFile = BackupZip.allocateUniqueDiskFile(dir, fileName)
        onLog?.invoke("복원 전 안전 백업 생성 중...")

        val usableBytes = runCatching { dir.usableSpace }.getOrDefault(Long.MAX_VALUE)
        val tryWithAudioFirst = usableBytes >= MIN_USABLE_SPACE_FOR_AUDIO_SAFETY_BACKUP

        var result = exportToFile(
            context = context,
            db = db,
            outputFile = outFile,
            selectedDomains = BackupRegistry.allIds,
            selectedItemKeysByDomain = emptyMap(),
            includeAudioFiles = tryWithAudioFirst,
            onLog = null
        )

        if ((!result.isSuccess || !outFile.exists() || outFile.length() == 0L) && tryWithAudioFirst) {
            runCatching { outFile.delete() }
            result = exportToFile(
                context = context,
                db = db,
                outputFile = outFile,
                selectedDomains = BackupRegistry.allIds,
                selectedItemKeysByDomain = emptyMap(),
                includeAudioFiles = false,
                onLog = null
            )
        }

        if (!result.isSuccess || !outFile.exists() || outFile.length() == 0L) {
            runCatching { outFile.delete() }
            throw IllegalStateException(result.errorMessage ?: "복원 전 안전 백업 생성 실패")
        }
        pruneOldSafetyBackups(dir)
        onLog?.invoke("복원 전 안전 백업 완료: ${outFile.name}")
        outFile
    }

    private fun pruneOldSafetyBackups(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(MAX_PRE_RESTORE_BACKUPS).forEach { old ->
            runCatching { old.delete() }
        }
    }

    private suspend fun buildArchive(
        context: Context,
        db: AppDatabase,
        tempZip: File,
        selectedDomains: Set<String>,
        selectedItemKeysByDomain: Map<String, Set<String>?>,
        includeAudioFiles: Boolean,
        onLog: (suspend (String) -> Unit)?
    ): BackupOperationResult {
        val now = Date()
        val exportedAtIso = JsonDataCodec.nowIsoKst(now)
        val createdAtKst = JsonDataCodec.nowDisplayKst(now)
        val orderedDomains = BackupRegistry.topologicalOrder(selectedDomains)
        if (orderedDomains.isEmpty()) {
            return BackupOperationResult(
                isExport = true,
                status = BackupOperationStatus.FAILED,
                errorMessage = "내보낼 데이터 항목이 선택되지 않았습니다."
            )
        }

        val ctx = BackupContext(
            context = context,
            db = db,
            exportedAtIso = exportedAtIso,
            includeAudioFiles = includeAudioFiles,
            onLog = onLog
        )

        val manifestDomains = linkedMapOf<String, BackupManifestDomainEntry>()
        val rawWrittenFiles = linkedMapOf<String, Triple<String, String, Long>>() // entryPath -> (ownerDomain, sha256, size)
        val usedAudioNames = linkedSetOf<String>()
        val exportedDomainIds = mutableListOf<String>()

        val roomDbVersion = runCatching {
            db.openHelper.readableDatabase.version
        }.getOrDefault(0)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip), BUFFER_SIZE)).use { zos ->
            val writer = object : DomainWriter {
                override fun writeJsonEnvelope(
                    domainId: String,
                    schemaVersion: Int,
                    count: Int,
                    data: JsonElement
                ) {
                    val entryPath = "${BackupFormatConstants.DOMAINS_DIR}$domainId.json"
                    val bytes = JsonDataCodec.encodeEnvelopeBytes(
                        domainId = domainId,
                        schemaVersion = schemaVersion,
                        exportedAt = exportedAtIso,
                        count = count,
                        data = data
                    )
                    val (hash, size) = BackupZip.writeHashedEntry(zos, entryPath, bytes)
                    manifestDomains[domainId] = BackupManifestDomainEntry(
                        schema = schemaVersion,
                        count = count,
                        file = entryPath,
                        sha256 = hash,
                        sizeBytes = size
                    )
                }

                override fun addAudioFile(
                    rawFileName: String,
                    ownerDomain: String,
                    openStream: () -> InputStream?
                ): String? {
                    if (!ctx.includeAudioFiles) return null
                    val stream = openStream() ?: return null
                    val uniqueName = BackupZip.allocateUniqueEntryFileName(usedAudioNames, rawFileName)
                    val entryPath = "${BackupFormatConstants.FILES_AUDIO_DIR}$uniqueName"
                    return try {
                        val (hash, size) = BackupZip.streamHashedEntry(zos, entryPath, stream)
                        rawWrittenFiles[entryPath] = Triple(ownerDomain, hash, size)
                        uniqueName
                    } catch (e: Exception) {
                        usedAudioNames.remove(uniqueName.lowercase(Locale.ROOT))
                        ctx.addWarning(
                            code = BackupWarning.CODE_AUDIO_COPY_FAILED,
                            domain = ownerDomain,
                            itemName = rawFileName,
                            message = "음원 파일 압축 실패: ${e.message ?: "IO error"}"
                        )
                        null
                    }
                }
            }

            // 단일 읽기 스냅샷 트랜잭션 안에서 모든 도메인 내보내기 실행 (DB 변경 없음)
            db.withTransaction {
                orderedDomains.forEach { domain ->
                    val selection = Selection(selectedItemKeysByDomain[domain.id])
                    if (domain.itemSelectable && selection.isEmpty) {
                        return@forEach
                    }
                    onLog?.invoke("${domain.title.resolve(context)} 내보내는 중...")
                    domain.export(ctx, selection, writer)
                    exportedDomainIds.add(domain.id)
                }
            }

            // manifest.files 및 audio_list.json 구성 (모든 오디오 파일과 메타데이터 리스트 결합)
            val manifestFiles = linkedMapOf<String, BackupManifestFileEntry>()
            val audioListItems = mutableListOf<BackupAudioListEntry>()

            rawWrittenFiles.forEach { (entryPath, triple) ->
                val (ownerDomain, hash, size) = triple
                val meta = ctx.sharedState.exportedAudioMetaByZipPath[entryPath]
                val fileName = entryPath.substringAfterLast('/')
                manifestFiles[entryPath] = BackupManifestFileEntry(
                    ownerDomain = ownerDomain,
                    sha256 = hash,
                    sizeBytes = size,
                    originalName = meta?.originalUriPath?.substringAfterLast('/')?.substringAfterLast('\\')
                        ?.ifBlank { fileName } ?: fileName,
                    soundTitle = meta?.name.orEmpty(),
                    durationSeconds = meta?.durationSeconds ?: 0
                )
                audioListItems.add(
                    BackupAudioListEntry(
                        soundId = meta?.soundId ?: 0L,
                        name = meta?.name?.ifBlank { fileName } ?: fileName,
                        fileName = fileName,
                        zipPath = entryPath,
                        originalUriPath = meta?.originalUriPath?.ifBlank { fileName } ?: fileName,
                        ownerDomain = ownerDomain,
                        category = meta?.category?.ifBlank { "SOUND" } ?: "SOUND",
                        durationSeconds = meta?.durationSeconds ?: 0,
                        sizeBytes = size,
                        sha256 = hash
                    )
                )
            }

            // 오디오 파일 또는 음원 도메인이 포함된 경우 명시적 오디오 리스트(audio_list.json) 기록
            if (audioListItems.isNotEmpty() || ctx.sharedState.exportedSoundDomainIncluded) {
                val audioListDoc = BackupAudioListDocument(
                    format = BackupFormatConstants.AUDIO_LIST_FORMAT,
                    version = 1,
                    exportedAt = exportedAtIso,
                    count = audioListItems.size,
                    items = audioListItems
                )
                val audioListBytes = JsonDataCodec.toPrettyJsonBytes(audioListDoc)
                BackupZip.writeHashedEntry(zos, BackupFormatConstants.AUDIO_LIST_ENTRY, audioListBytes)
            }

            // manifest.json은 모든 해시와 크기가 확정된 마지막에 기록
            val manifest = BackupManifest(
                format = BackupFormatConstants.BACKUP_FORMAT,
                backupFormatVersion = BackupFormatConstants.BACKUP_FORMAT_VERSION,
                createdAtKst = createdAtKst,
                createdAt = exportedAtIso,
                appVersion = BuildConfig.VERSION_NAME,
                roomDbVersion = roomDbVersion,
                domains = manifestDomains,
                files = manifestFiles,
                warnings = ctx.warnings.toList()
            )
            val manifestBytes = JsonDataCodec.toPrettyJsonBytes(manifest)
            BackupZip.writeHashedEntry(zos, BackupFormatConstants.MANIFEST_ENTRY, manifestBytes)
            zos.flush()

            val totalAudioBytes = manifestFiles.values.sumOf { it.sizeBytes }
            val domainSummary = manifestDomains.entries.joinToString(", ") { (id, e) ->
                "$id=${e.count}건(${com.example.alarm.ActivityLogTracker.formatBytes(e.sizeBytes)})"
            }
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_EXPORT_ARCHIVE_BUILT",
                "v4 아카이브 구성 완료: ZIP=${com.example.alarm.ActivityLogTracker.formatBytes(tempZip.length())}, " +
                    "도메인=[$domainSummary], audio_list=${audioListItems.size}건(${com.example.alarm.ActivityLogTracker.formatBytes(totalAudioBytes)}), " +
                    "경고=${ctx.warnings.size}건"
            )
        }

        val status = if (ctx.warnings.isEmpty()) {
            BackupOperationStatus.SUCCESS
        } else {
            BackupOperationStatus.SUCCESS_WITH_WARNINGS
        }
        return BackupOperationResult(
            isExport = true,
            status = status,
            exportedDomains = exportedDomainIds,
            warnings = ctx.warnings.toList()
        )
    }

    private fun writeTempZipToDestination(
        context: Context,
        tempZip: File,
        customTreeUriStr: String?,
        archiveFileName: String,
        onFallbackWarning: ((String) -> Unit)? = null
    ): String? {
        val cleanZipName = if (archiveFileName.lowercase(Locale.ROOT).endsWith(".zip")) {
            archiveFileName
        } else {
            "$archiveFileName.zip"
        }

        // 1. 사용자 지정 SAF 폴더 우선 (file:// 및 content:// tree URI 모두 지원)
        if (!customTreeUriStr.isNullOrBlank()) {
            val saved = runCatching {
                val parsed = Uri.parse(customTreeUriStr)
                if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                    val f = File(parsed.path!!)
                    val destFile = if (f.exists() && f.isDirectory || !f.name.contains(".")) {
                        f.mkdirs()
                        BackupZip.allocateUniqueDiskFile(f, cleanZipName)
                    } else {
                        f.parentFile?.mkdirs()
                        f
                    }
                    moveOrCopyAtomically(tempZip, destFile)
                    return@runCatching destFile.absolutePath
                }

                val dir = DocumentFile.fromTreeUri(context, parsed)
                    ?.takeIf { it.exists() && it.canWrite() }
                    ?: return@runCatching null

                // SAF ExternalStorageProvider가 application/zip에 .zip 확장자를 중복 부여하지 않도록 기존 이름 확인
                var candidateName = cleanZipName
                val baseNoExt = cleanZipName.removeSuffix(".zip").removeSuffix(".ZIP")
                var idx = 1
                while (dir.findFile(candidateName) != null) {
                    candidateName = "${baseNoExt}_$idx.zip"
                    idx++
                }

                val target = dir.createFile("application/zip", candidateName)
                    ?: dir.createFile("application/octet-stream", candidateName)
                    ?: return@runCatching null

                var written = 0L
                context.contentResolver.openOutputStream(target.uri)?.use { out ->
                    FileInputStream(tempZip).use { input ->
                        written = input.copyTo(out, BUFFER_SIZE)
                    }
                    out.flush()
                } ?: return@runCatching null

                if (written <= 0L) {
                    runCatching { target.delete() }
                    return@runCatching null
                }
                target.name ?: candidateName
            }.getOrNull()

            if (saved != null) return saved
            onFallbackWarning?.invoke("지정한 백업 폴더에 접근할 수 없어 기본 Downloads 폴더에 저장했습니다.")
        }

        // 2. Downloads 폴더 (Android 10+ MediaStore - 동시간대 중복 이름 자동 회피)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val baseNoExt = cleanZipName.removeSuffix(".zip").removeSuffix(".ZIP")
            for (attempt in 0..5) {
                val candidateName = if (attempt == 0) cleanZipName else "${baseNoExt}_$attempt.zip"
                val saved = runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, candidateName)
                        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching null
                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            FileInputStream(tempZip).use { input ->
                                input.copyTo(out, BUFFER_SIZE)
                            }
                            out.flush()
                        } ?: error("출력 스트림을 열 수 없습니다.")
                        val complete = ContentValues().apply {
                            put(MediaStore.Downloads.IS_PENDING, 0)
                        }
                        resolver.update(uri, complete, null, null)
                        "Downloads/$candidateName"
                    } catch (e: Exception) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw e
                    }
                }.getOrNull()
                if (saved != null) return saved
            }
        }

        // 3. Android 9 이하 공용 Downloads
        return runCatching {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                .apply { mkdirs() }
            val dest = BackupZip.allocateUniqueDiskFile(downloadsDir, cleanZipName)
            moveOrCopyAtomically(tempZip, dest)
            "Downloads/${dest.name}"
        }.getOrNull()
    }

    private fun moveOrCopyAtomically(source: File, target: File) {
        if (source.renameTo(target)) return
        val tmpSibling = File(target.parentFile, ".${target.name}.tmp")
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(tmpSibling).use { output ->
                    input.copyTo(output, BUFFER_SIZE)
                    output.flush()
                }
            }
            if (target.exists()) target.delete()
            if (!tmpSibling.renameTo(target)) {
                tmpSibling.copyTo(target, overwrite = true)
                tmpSibling.delete()
            }
        } catch (e: Exception) {
            runCatching { tmpSibling.delete() }
            throw e
        }
    }
}
