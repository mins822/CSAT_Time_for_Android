package com.example.data.backup.domains

import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
import com.example.data.backup.BackupWarning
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
import com.example.data.model.SoundSchedule
import com.google.gson.JsonArray
import java.io.File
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
                val remapSound = ctx.sharedState.exportedSoundDomainIncluded
                val mappedUri = if (remapSound) {
                    remapExportedAudioUri(ctx, sched.soundUri)
                } else {
                    sched.soundUri
                }
                val mappedTracks = if (remapSound) {
                    sched.soundTracks.map { tr ->
                        tr.copy(soundUri = remapExportedAudioUri(ctx, tr.soundUri))
                    }
                } else {
                    sched.soundTracks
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

        val existingUserSounds = ctx.soundDao.getAllCustomSoundsSync()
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
     * 명세서 5.3절: 제목(soundTitle)이 아닌 `uriPath`와 파일명(마지막 경로 조각)만으로 리매핑.
     */
    private fun remapExportedAudioUri(ctx: BackupContext, uri: String): String {
        if (uri.isBlank() || AppStorageManager.isBuiltInOrAssetPath(uri)) return uri
        ctx.sharedState.exportedAudioPathRemap[uri]?.let { return it }
        val lastSeg = uri.substringAfterLast('/').substringAfterLast('\\')
        if (lastSeg.isNotBlank()) {
            ctx.sharedState.exportedAudioFileNameRemap[lastSeg]?.let { return it }
        }
        return uri
    }

    private fun resolveRestoredSound(
        ctx: RestoreContext,
        uri: String,
        title: String,
        existingUserAudioNames: Set<String>,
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
        // 이번 복원에서 매핑된 사용자 음원
        ctx.restoredAudioUriMap[uri]?.let { return Triple(it, title, false) }
        ctx.restoredAudioUriMap[cleanName]?.let { return Triple(it, title, false) }
        if (cleanName in ctx.restoredAudioFileNames) return Triple(cleanName, title, false)

        // 기기에 이미 존재하는 파일 확인
        val localManaged = File(ctx.audioDir, cleanName)
        if (cleanName in existingUserAudioNames || (localManaged.exists() && localManaged.isFile)) {
            return Triple(cleanName, title, false)
        }
        val absoluteExists = uri.startsWith("/") && File(uri).exists()
        if (absoluteExists) return Triple(uri, title, false)

        // 백업 안에 파일이 있지만 sound_library를 선택하지 않은 경우에도 참조 오류가 아니면 유지
        if (!ctx.options.skipBrokenRefs) return Triple(uri, title, false)

        // sound_library가 선택되지 않았는데 zip에 파일이 없고 로컬에도 없는 경우 -> 기본 음원 대체
        if (cleanName !in zipAudioNames) {
            return Triple(DEFAULT_SOUND_URI, DEFAULT_SOUND_TITLE, true)
        }
        // zip에 파일이 있는 상태에서 sound_library를 함께 선택하지 않았으면 기기에 없으므로 기본 음원으로 대체
        return if (!ctx.isDomainSelected(SoundLibraryDomain.ID)) {
            Triple(DEFAULT_SOUND_URI, DEFAULT_SOUND_TITLE, true)
        } else {
            Triple(DEFAULT_SOUND_URI, DEFAULT_SOUND_TITLE, true)
        }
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
