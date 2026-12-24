package com.example.data.backup.domains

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
import com.example.data.local.AppContainer
import com.example.data.local.AppStorageManager
import com.example.data.model.CustomSound
import com.example.data.model.SoundSchedule
import com.google.gson.JsonArray
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.reflect.KClass

class ReservationsDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.ALARM
    override val title: LocalizedText = LocalizedText("예약 (타종 예약·사운드 예약)", "Reservations (Bell & Sound)")
    override val schemaVersion: Int = 1
    override val dependsOn: List<String> = listOf(ReservationGroupsDomain.ID, SoundLibraryDomain.ID)
    override val itemSelectable: Boolean = true
    override val entityClasses: List<KClass<*>> = listOf(SoundSchedule::class)

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val schedules = ctx.soundDao.getAllSchedulesSync()
        return DomainSummary(
            domainId = id,
            itemCount = schedules.size,
            items = schedules.map { s -> toPreview(s) },
            estimatedBytes = schedules.size * 520L
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val schedules = ctx.soundDao.getAllSchedulesSync()
            .filter { selection.includes(it.id.toString()) }
            .map { sched ->
                val mappedUri = remapOrPackScheduleAudioUri(ctx, out, sched.soundUri, sched.soundTitle)
                val mappedTracks = sched.soundTracks.map { tr ->
                    tr.copy(soundUri = remapOrPackScheduleAudioUri(ctx, out, tr.soundUri, tr.soundTitle))
                }
                // D-6: imageUri는 항상 null
                sched.copy(
                    soundUri = mappedUri,
                    soundTracks = mappedTracks,
                    imageUri = null
                )
            }

        val arr = JsonArray()
        schedules.forEach { arr.add(JsonDataCodec.gson.toJsonTree(it)) }
        out.writeJsonEnvelope(id, schemaVersion, schedules.size, arr)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val rows = DomainRowParsers.parseTypedList(reader.rawData, DomainRowParsers::parseSoundSchedule)
        return DomainSummary(
            domainId = id,
            itemCount = rows.size,
            items = rows.map(::toPreview)
        )
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val selection = ctx.selectionFor(id)
        val incoming = DomainRowParsers.parseTypedList(reader.rawData, DomainRowParsers::parseSoundSchedule)
            .filter { selection.includes(it.id.toString()) }

        val warnings = mutableListOf<BackupWarning>()
        val existingGroups = ctx.soundDao.getAllGroupsSync().mapTo(hashSetOf()) { it.id }
        val knownGroupIds = existingGroups + ctx.validGroupIds

        val existingCustomSounds = ctx.soundDao.getAllCustomSoundsSync()
        val existingCustomPaths = existingCustomSounds.mapTo(hashSetOf()) { it.uriPath }
        val existingUserSounds = existingCustomSounds
            .filter(SoundLibraryDomain::isUserAdded)
            .mapNotNull { sound ->
                val cleanName = sound.uriPath.substringAfterLast('/').substringAfterLast('\\')
                val managedFile = File(ctx.audioDir, cleanName)
                val absFile = if (sound.uriPath.startsWith("/")) File(sound.uriPath) else null
                val existsOnDisk = (managedFile.exists() && managedFile.isFile) ||
                    (absFile != null && absFile.exists() && absFile.isFile)
                cleanName.takeIf { it.isNotBlank() && existsOnDisk }
            }
            .toHashSet()
        val zipAudioNames = reader.listZipAudioFiles().mapTo(hashSetOf()) { it.substringAfterLast('/') }

        if (mode == RestoreMode.REPLACE) {
            ctx.soundDao.deleteAllSchedules()
        }

        val toInsert = incoming.map { raw ->
            var sched = raw.copy(
                imageUri = null,
                reservationType = normalizeReservationType(raw.reservationType)
            )

            // groupId 매핑 및 참조 정리
            val oldGroupId = sched.groupId
            if (oldGroupId != null) {
                val mapped = ctx.groupIdMap[oldGroupId]
                if (mapped != null) {
                    sched = sched.copy(groupId = mapped)
                } else if (oldGroupId in knownGroupIds && mode == RestoreMode.MERGE) {
                    sched = sched.copy(groupId = oldGroupId)
                } else if (oldGroupId in existingGroups && !ctx.isDomainSelected(ReservationGroupsDomain.ID)) {
                    sched = sched.copy(groupId = oldGroupId)
                } else if (ctx.options.skipBrokenRefs) {
                    sched = sched.copy(groupId = null)
                    warnings.add(
                        BackupWarning(
                            code = BackupWarning.CODE_GROUP_MISSING,
                            domain = id,
                            itemName = sched.title,
                            message = "그룹 참조(ID: $oldGroupId)를 찾을 수 없어 그룹 미소속으로 복원함"
                        )
                    )
                }
            }

            // 주 음원 참조 정리
            val (resolvedUri, resolvedTitle, fallbackTriggered) = resolveRestoredSound(
                ctx = ctx,
                uri = sched.soundUri,
                title = sched.soundTitle,
                existingUserAudioNames = existingUserSounds,
                existingCustomPaths = existingCustomPaths,
                zipAudioNames = zipAudioNames
            )
            if (fallbackTriggered) {
                warnings.add(
                    BackupWarning(
                        code = BackupWarning.CODE_SOUND_FALLBACK,
                        domain = id,
                        itemName = sched.title,
                        message = "음원 참조(${sched.soundUri})를 찾을 수 없어 기본 알람음으로 대체함"
                    )
                )
            }

            // 다중 트랙 음원 참조 정리
            val resolvedTracks = sched.soundTracks.map { tr ->
                val (trUri, trTitle, trFallback) = resolveRestoredSound(
                    ctx = ctx,
                    uri = tr.soundUri,
                    title = tr.soundTitle,
                    existingUserAudioNames = existingUserSounds,
                    existingCustomPaths = existingCustomPaths,
                    zipAudioNames = zipAudioNames
                )
                if (trFallback) {
                    warnings.add(
                        BackupWarning(
                            code = BackupWarning.CODE_SOUND_FALLBACK,
                            domain = id,
                            itemName = sched.title,
                            message = "트랙 음원 참조(${tr.soundUri})를 찾을 수 없어 기본 알람음으로 대체함"
                        )
                    )
                }
                tr.copy(soundUri = trUri, soundTitle = trTitle)
            }

            sched = sched.copy(
                soundUri = resolvedUri,
                soundTitle = resolvedTitle,
                soundTracks = resolvedTracks
            )

            if (mode == RestoreMode.REPLACE) sched else sched.copy(id = 0L)
        }

        if (toInsert.isNotEmpty()) {
            ctx.soundDao.insertSchedules(toInsert)
        }

        return DomainResult(
            domainId = id,
            restoredCount = toInsert.size,
            warnings = warnings
        )
    }

    override suspend fun afterRestore(ctx: RestoreContext) {
        val scheduler = runCatching { AppContainer.get(ctx.context).alarmScheduler }.getOrNull() ?: return
        val groupsEnabled = ctx.soundDao.getAllGroupsSync().associate { it.id to it.isEnabled }
        val schedules = ctx.soundDao.getAllSchedulesSync()
        schedules.forEach { sched ->
            val groupOn = sched.groupId?.let { groupsEnabled[it] ?: true } ?: true
            if (sched.isEnabled && groupOn) {
                runCatching { scheduler.schedule(sched, skipRefreshService = true) }
            } else {
                runCatching { scheduler.cancel(sched, skipRefreshService = true) }
            }
        }
        runCatching { scheduler.refreshService() }
    }

    /**
     * `sound_library`에서 이미 압축된 음원은 해당 파일명으로 리매핑하고,
     * 단독 예약/그룹 내보내기 등에서 아직 포함되지 않은 로컬 사용자 음원은 자동으로 `files/audio/`에 함께 패킹합니다.
     */
    private fun remapOrPackScheduleAudioUri(
        ctx: BackupContext,
        out: DomainWriter,
        uri: String,
        title: String
    ): String {
        if (uri.isBlank() || AppStorageManager.isBuiltInOrAssetPath(uri) || uri.startsWith("/system/")) {
            return uri
        }
        ctx.sharedState.exportedAudioPathRemap[uri]?.let { return it }
        val lastSeg = uri.substringAfterLast('/').substringAfterLast('\\')
        if (lastSeg.isNotBlank()) {
            ctx.sharedState.exportedAudioFileNameRemap[lastSeg]?.let { return it }
        }

        // sound_library가 함께 선택되지 않은 부분 백업이거나 custom_sounds 미등록 직접 참조 음원인 경우 자동 패킹
        if (!ctx.includeAudioFiles) {
            return lastSeg.ifBlank { uri }
        }
        val directFile = SoundLibraryDomain.resolveExportSourceFile(ctx.context, uri)
        val streamOpener: (() -> InputStream?)? = when {
            directFile != null -> { { runCatching { FileInputStream(directFile) }.getOrNull() } }
            uri.startsWith("content://") -> {
                { runCatching { ctx.context.contentResolver.openInputStream(Uri.parse(uri)) }.getOrNull() }
            }
            else -> null
        }
        if (streamOpener != null) {
            val fallbackRawName = directFile?.name
                ?: lastSeg.takeIf { it.contains('.') }
                ?: "${BackupZip.sanitizeFileName(title, fallback = "schedule_sound")}.mp3"
            val packedName = out.addAudioFile(fallbackRawName, id, streamOpener)
            if (packedName != null) {
                val zipPath = "${BackupFormatConstants.FILES_AUDIO_DIR}$packedName"
                ctx.sharedState.exportedAudioPathRemap[uri] = packedName
                if (lastSeg.isNotBlank()) {
                    ctx.sharedState.exportedAudioFileNameRemap[lastSeg] = packedName
                }
                ctx.sharedState.exportedAudioMetaByZipPath[zipPath] = BackupAudioListEntry(
                    soundId = 0L,
                    name = title.ifBlank { packedName },
                    fileName = packedName,
                    zipPath = zipPath,
                    originalUriPath = uri,
                    ownerDomain = id,
                    category = "SOUND"
                )
                return packedName
            }
        }
        return uri
    }

    private suspend fun resolveRestoredSound(
        ctx: RestoreContext,
        uri: String,
        title: String,
        existingUserAudioNames: Set<String>,
        existingCustomPaths: MutableSet<String>,
        zipAudioNames: Set<String>
    ): Triple<String, String, Boolean> {
        if (uri.isBlank()) {
            return if (ctx.options.skipBrokenRefs) {
                Triple(DEFAULT_SOUND_URI, DEFAULT_SOUND_TITLE, true)
            } else {
                Triple(uri, title, false)
            }
        }
        // 내장 음원 URI는 그대로 유지
        if (AppStorageManager.isBuiltInOrAssetPath(uri)) {
            return Triple(uri, title, false)
        }
        val cleanName = uri.substringAfterLast('/').substringAfterLast('\\')
        val cleanTitle = BackupZip.sanitizeFileName(title, fallback = "")

        // 1. 이번 복원(sound_library)에서 매핑된 사용자 음원
        ctx.restoredAudioUriMap[uri]?.let { return Triple(it, title, false) }
        ctx.restoredAudioUriMap[cleanName]?.let { return Triple(it, title, false) }
        if (cleanTitle.isNotBlank()) {
            ctx.restoredAudioUriMap[cleanTitle]?.let { return Triple(it, title, false) }
        }
        if (cleanName in ctx.restoredAudioFileNames) return Triple(cleanName, title, false)

        // 2. 기기에 이미 존재하는 파일 확인
        val localManaged = File(ctx.audioDir, cleanName)
        if (cleanName in existingUserAudioNames || (localManaged.exists() && localManaged.isFile)) {
            return Triple(cleanName, title, false)
        }
        val absoluteExists = uri.startsWith("/") && File(uri).exists()
        if (absoluteExists) return Triple(uri, title, false)

        // 3. 부분 백업(예약 단독 내보내기) 등으로 ZIP 내 스테이징된 음원이 있지만 sound_library를 거치지 않은 경우 직접 복사 복원
        val stagedMatch = findStagedAudioForSchedule(ctx, uri, cleanName, cleanTitle)
        if (stagedMatch != null) {
            val copiedName = copyStagedAudioIfNeeded(ctx, stagedMatch.first, stagedMatch.second)
            if (copiedName != null) {
                ctx.restoredAudioUriMap[uri] = copiedName
                ctx.restoredAudioUriMap[cleanName] = copiedName
                ctx.restoredAudioFileNames.add(copiedName)
                if (copiedName !in existingCustomPaths) {
                    existingCustomPaths.add(copiedName)
                    ctx.soundDao.insertCustomSound(
                        CustomSound(
                            name = title.ifBlank { BackupZip.splitFileName(copiedName).first },
                            uriPath = copiedName,
                            isBuiltIn = false
                        )
                    )
                }
                return Triple(copiedName, title, false)
            }
        }

        // 4. 깨진 참조 유지 옵션인 경우 원본 유지
        if (!ctx.options.skipBrokenRefs) return Triple(uri, title, false)

        // 5. 백업에도 없고 로컬에도 없는 경우 기본 알람음으로 안전하게 대체
        if (cleanName !in zipAudioNames) {
            return Triple(DEFAULT_SOUND_URI, DEFAULT_SOUND_TITLE, true)
        }
        return Triple(DEFAULT_SOUND_URI, DEFAULT_SOUND_TITLE, true)
    }

    private fun findStagedAudioForSchedule(
        ctx: RestoreContext,
        rawUri: String,
        cleanName: String,
        cleanTitle: String
    ): Pair<String, File>? {
        if (ctx.stagedAudioFiles.isEmpty()) return null
        if (ctx.audioListEntries.isNotEmpty()) {
            val entry = ctx.audioListEntries.firstOrNull {
                (it.originalUriPath.isNotBlank() && it.originalUriPath == rawUri) ||
                    it.fileName.equals(cleanName, ignoreCase = true)
            }
            if (entry != null) {
                ctx.stagedAudioFiles[entry.zipPath]?.let { return entry.zipPath to it }
            }
        }
        val exactKey = "${BackupFormatConstants.FILES_AUDIO_DIR}$cleanName"
        ctx.stagedAudioFiles[exactKey]?.let { return exactKey to it }
        ctx.stagedAudioFiles.entries.firstOrNull { (path, _) ->
            path.substringAfterLast('/').equals(cleanName, ignoreCase = true)
        }?.let { return it.key to it.value }
        if (cleanTitle.isNotBlank()) {
            ctx.stagedAudioFiles.entries.firstOrNull { (path, _) ->
                val fn = path.substringAfterLast('/')
                fn.equals(cleanTitle, ignoreCase = true) ||
                    BackupZip.splitFileName(fn).first.equals(cleanTitle, ignoreCase = true)
            }?.let { return it.key to it.value }
        }
        return null
    }

    private fun copyStagedAudioIfNeeded(
        ctx: RestoreContext,
        virtualPath: String,
        stagedFile: File
    ): String? {
        val targetName = BackupZip.sanitizeFileName(virtualPath.substringAfterLast('/'))
        val stagedHash = ctx.stagedAudioHashes[virtualPath]
        val sameNamedLocal = File(ctx.audioDir, targetName).takeIf { it.exists() && it.isFile }
        val sameNamedHash = sameNamedLocal?.let { runCatching { BackupZip.sha256OfFile(it) }.getOrNull() }
        if (sameNamedLocal != null && stagedHash != null && sameNamedHash == stagedHash) {
            return sameNamedLocal.name
        }
        val destFile = BackupZip.allocateUniqueDiskFile(ctx.audioDir, targetName)
        return runCatching {
            ctx.audioDir.mkdirs()
            FileInputStream(stagedFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, 16 * 1024)
                    output.flush()
                }
            }
            ctx.copiedAudioFiles.add(destFile)
            destFile.name
        }.onFailure {
            runCatching { destFile.delete() }
        }.getOrNull()
    }

    private fun normalizeReservationType(raw: String?): String {
        val clean = raw?.trim()?.uppercase(Locale.ROOT)
        return when (clean) {
            "BELL", "SOUND", "NONE" -> clean
            else -> "NONE"
        }
    }

    private fun toPreview(s: SoundSchedule): DomainItemPreview {
        val timeText = String.format(Locale.US, "%02d:%02d", s.hour, s.minute)
        val typeLabel = when (normalizeReservationType(s.reservationType)) {
            "BELL" -> "타종"
            "SOUND" -> "사운드"
            else -> ""
        }
        return DomainItemPreview(
            key = s.id.toString(),
            label = s.title.ifBlank { "($timeText)" },
            subtitle = timeText,
            meta = typeLabel
        )
    }

    companion object {
        const val ID = "reservations"
        const val DEFAULT_SOUND_URI = "builtin_chime"
        const val DEFAULT_SOUND_TITLE = "기본 알람음"
    }
}
