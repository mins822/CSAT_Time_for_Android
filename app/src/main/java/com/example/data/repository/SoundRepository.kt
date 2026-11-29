package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.alarm.AlarmScheduler
import com.example.alarm.PlaybackLogger
import com.example.data.local.AppDatabase
import com.example.data.local.AppStorageManager
import com.example.data.local.SoundDao
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import kotlinx.coroutines.flow.Flow

class SoundRepository(
    private val db: AppDatabase,
    private val soundDao: SoundDao,
    private val alarmScheduler: AlarmScheduler,
    private val appContext: Context? = null
) {

    data class CustomSoundDeletionReport(
        val soundName: String,
        val deletedPhysicalFile: Boolean,
        val freedBytes: Long,
        val keptBecauseShared: Boolean,
        val updatedScheduleCount: Int
    )

    val allSchedules: Flow<List<SoundSchedule>> = soundDao.getAllSchedules()
    val allGroups: Flow<List<SoundGroup>> = soundDao.getAllGroups()
    val allCustomSounds: Flow<List<CustomSound>> = soundDao.getAllCustomSounds()

    fun getGroupScheduleAggregates(nowMinutes: Int): Flow<List<com.example.data.local.GroupScheduleAggregate>> =
        soundDao.getGroupScheduleAggregates(nowMinutes)

    fun getFilteredScheduleCount(filterGroupId: Long?): Flow<Int> {
        val filterType = when (filterGroupId) {
            null -> 0
            -1L -> 1
            else -> 2
        }
        return soundDao.getFilteredScheduleCount(filterType, filterGroupId)
    }

    fun getPagedSchedules(
        pageSize: Int,
        filterGroupId: Long?,
        sortOptionName: String = "TIME_ASC"
    ): Flow<androidx.paging.PagingData<SoundSchedule>> {
        val filterType = when (filterGroupId) {
            null -> 0
            -1L -> 1
            else -> 2
        }
        return androidx.paging.Pager(
            config = androidx.paging.PagingConfig(
                pageSize = pageSize,
                prefetchDistance = (pageSize / 3).coerceIn(6, 9),
                enablePlaceholders = false,
                initialLoadSize = if (pageSize == 30) 36 else pageSize + (pageSize / 5).coerceAtLeast(3)
            ),
            pagingSourceFactory = {
                when (sortOptionName) {
                    "TIME_DESC" -> soundDao.getFilteredSchedulesPagingSourceTimeDesc(filterType, filterGroupId)
                    "ENABLED_FIRST" -> soundDao.getFilteredSchedulesPagingSourceEnabledFirst(filterType, filterGroupId)
                    "NAME_ASC" -> soundDao.getFilteredSchedulesPagingSourceNameAsc(filterType, filterGroupId)
                    "NEWEST_FIRST" -> soundDao.getFilteredSchedulesPagingSourceNewestFirst(filterType, filterGroupId)
                    "CUSTOM" -> soundDao.getFilteredSchedulesPagingSourceCustom(filterType, filterGroupId)
                    else -> soundDao.getFilteredSchedulesPagingSource(filterType, filterGroupId)
                }
            }
        ).flow
    }

    private fun sanitizeSchedule(schedule: SoundSchedule): SoundSchedule {
        return if (schedule.relativeHour == null) {
            schedule.copy(
                absoluteHour = schedule.hour,
                absoluteMinute = schedule.minute
            )
        } else {
            if (schedule.absoluteHour == 0 && schedule.absoluteMinute == 0 && (schedule.hour != 0 || schedule.minute != 0)) {
                schedule.copy(
                    absoluteHour = schedule.hour,
                    absoluteMinute = schedule.minute
                )
            } else {
                schedule
            }
        }
    }

    suspend fun insertSchedule(schedule: SoundSchedule): Long {
        val sanitized = sanitizeSchedule(schedule)
        var groupEnabled = isGroupEnabled(sanitized.groupId)
        if (sanitized.isEnabled && sanitized.groupId != null) {
            val parentGroup = soundDao.getGroupById(sanitized.groupId)
            if (parentGroup != null && !parentGroup.isEnabled) {
                soundDao.updateGroupEnabled(parentGroup.id, true)
                groupEnabled = true
            }
        }
        val finalSchedule = if (!groupEnabled) sanitized.copy(isEnabled = false) else sanitized
        val id = soundDao.insertSchedule(finalSchedule)
        val savedSchedule = finalSchedule.copy(id = id)
        
        if (savedSchedule.isEnabled && groupEnabled) {
            alarmScheduler.schedule(savedSchedule)
        }
        return id
    }

    suspend fun insertSchedules(schedules: List<SoundSchedule>): List<Long> {
        if (schedules.isEmpty()) return emptyList()
        val finalSchedules = schedules.map { schedule ->
            val sanitized = sanitizeSchedule(schedule)
            var groupEnabled = isGroupEnabled(sanitized.groupId)
            if (sanitized.isEnabled && sanitized.groupId != null) {
                val parentGroup = soundDao.getGroupById(sanitized.groupId)
                if (parentGroup != null && !parentGroup.isEnabled) {
                    soundDao.updateGroupEnabled(parentGroup.id, true)
                    groupEnabled = true
                }
            }
            if (!groupEnabled) sanitized.copy(isEnabled = false) else sanitized
        }
        val ids = soundDao.insertSchedules(finalSchedules)
        
        finalSchedules.forEachIndexed { index, schedule ->
            val savedSchedule = schedule.copy(id = ids[index])
            val groupEnabled = isGroupEnabled(savedSchedule.groupId)
            if (savedSchedule.isEnabled && groupEnabled) {
                alarmScheduler.schedule(savedSchedule, skipRefreshService = true)
            }
        }
        alarmScheduler.refreshService()
        return ids
    }

    suspend fun updateSchedule(schedule: SoundSchedule) {
        val previousImageUri = soundDao.getScheduleById(schedule.id)?.imageUri
        val sanitized = sanitizeSchedule(schedule)
        var groupEnabled = isGroupEnabled(sanitized.groupId)
        if (sanitized.isEnabled && sanitized.groupId != null) {
            val parentGroup = soundDao.getGroupById(sanitized.groupId)
            if (parentGroup != null && !parentGroup.isEnabled) {
                soundDao.updateGroupEnabled(parentGroup.id, true)
                groupEnabled = true
            }
        }
        
        val finalSchedule = if (!groupEnabled) sanitized.copy(isEnabled = false) else sanitized
        soundDao.updateSchedule(finalSchedule)
        if (finalSchedule.isEnabled && groupEnabled) {
            alarmScheduler.schedule(finalSchedule)
        } else {
            alarmScheduler.cancel(finalSchedule)
        }
        if (!previousImageUri.isNullOrBlank() && previousImageUri != finalSchedule.imageUri) {
            cleanupUnreferencedImages(listOf(previousImageUri))
        }
    }

    suspend fun setScheduleEnabled(schedule: SoundSchedule, isEnabled: Boolean) {
        var updated = sanitizeSchedule(schedule.copy(isEnabled = isEnabled))
        var groupEnabled = isGroupEnabled(updated.groupId)
        if (isEnabled && schedule.groupId != null) {
            val parentGroup = soundDao.getGroupById(schedule.groupId)
            if (parentGroup != null && !parentGroup.isEnabled) {
                soundDao.updateGroupEnabled(parentGroup.id, true)
                groupEnabled = true
            }
        }
        if (!groupEnabled) {
            updated = updated.copy(isEnabled = false)
        }
        soundDao.updateScheduleEnabled(schedule.id, updated.isEnabled)
        
        if (!updated.isEnabled && schedule.groupId != null) {
            val activeCount = soundDao.countEnabledSchedulesInGroup(schedule.groupId, schedule.id)
            if (activeCount == 0) {
                soundDao.updateGroupEnabled(schedule.groupId, false)
            }
        }

        if (updated.isEnabled && groupEnabled) {
            alarmScheduler.schedule(updated)
        } else {
            alarmScheduler.cancel(updated)
        }
    }

    suspend fun resetRelativeTime(schedule: SoundSchedule) {
        val updated = schedule.copy(
            relativeHour = null,
            relativeMinute = null,
            hour = schedule.absoluteHour,
            minute = schedule.absoluteMinute
        )
        soundDao.updateSchedule(updated)
        val groupEnabled = isGroupEnabled(updated.groupId)
        if (updated.isEnabled && groupEnabled) {
            alarmScheduler.schedule(updated)
        } else {
            alarmScheduler.cancel(updated)
        }
    }

    suspend fun updateSchedules(schedules: List<SoundSchedule>) {
        if (schedules.isEmpty()) return
        soundDao.updateSchedules(schedules)
        val groupEnabledCache = HashMap<Long?, Boolean>()
        schedules.forEach { schedule ->
            val groupEnabled = groupEnabledCache.getOrPut(schedule.groupId) {
                isGroupEnabled(schedule.groupId)
            }
            if (schedule.isEnabled && groupEnabled) {
                alarmScheduler.schedule(schedule, skipRefreshService = true)
            } else {
                alarmScheduler.cancel(schedule, skipRefreshService = true)
            }
        }
        alarmScheduler.refreshService()
    }

    suspend fun reorderSchedules(reorderedList: List<SoundSchedule>) {
        val updatedList = reorderedList
            .groupBy { it.groupId }
            .flatMap { (_, groupList) ->
                groupList.mapIndexed { index, schedule ->
                    schedule.copy(sortOrder = index)
                }
            }
        soundDao.updateSchedules(updatedList)
    }

    suspend fun deleteSchedule(schedule: SoundSchedule) {
        alarmScheduler.cancel(schedule)
        soundDao.deleteSchedule(schedule)
        if (!schedule.imageUri.isNullOrBlank()) {
            cleanupUnreferencedImages(listOf(schedule.imageUri))
        }
    }

    suspend fun deleteSchedules(schedules: List<SoundSchedule>) {
        if (schedules.isEmpty()) return
        schedules.forEach { alarmScheduler.cancel(it, skipRefreshService = true) }
        alarmScheduler.refreshService()
        soundDao.deleteSchedules(schedules)
        val removedImages = schedules.mapNotNull { it.imageUri }.distinct()
        if (removedImages.isNotEmpty()) {
            cleanupUnreferencedImages(removedImages)
        }
    }


    // --- Groups ---
    suspend fun insertGroup(group: SoundGroup): Long {
        return soundDao.insertGroup(group)
    }

    suspend fun updateGroupOrder(groups: List<SoundGroup>) {
        val updated = groups.mapIndexed { index, group ->
            group.copy(sortOrder = index)
        }
        soundDao.updateGroups(updated)
    }

    suspend fun updateGroup(group: SoundGroup) {
        val previousImageUri = soundDao.getGroupById(group.id)?.imageUri
        soundDao.updateGroup(group)
        // Sync all schedules in this group according to group.isEnabled
        soundDao.updateSchedulesEnabledByGroup(group.id, group.isEnabled)
        val schedules = soundDao.getSchedulesByGroup(group.id)
        for (s in schedules) {
            val updated = s.copy(isEnabled = group.isEnabled)
            if (group.isEnabled) {
                alarmScheduler.schedule(updated, skipRefreshService = true)
            } else {
                alarmScheduler.cancel(updated, skipRefreshService = true)
            }
        }
        alarmScheduler.refreshService()
        if (!previousImageUri.isNullOrBlank() && previousImageUri != group.imageUri) {
            cleanupUnreferencedImages(listOf(previousImageUri))
        }
    }

    suspend fun setGroupEnabled(group: SoundGroup, isEnabled: Boolean) = db.withTransaction {
        soundDao.updateGroupEnabled(group.id, isEnabled)
        soundDao.updateSchedulesEnabledByGroup(group.id, isEnabled)
        val schedules = soundDao.getSchedulesByGroup(group.id)
        for (s in schedules) {
            val updated = s.copy(isEnabled = isEnabled)
            if (isEnabled) {
                alarmScheduler.schedule(updated, skipRefreshService = true)
            } else {
                alarmScheduler.cancel(updated, skipRefreshService = true)
            }
        }
        alarmScheduler.refreshService()
    }

    suspend fun deleteGroupOnly(group: SoundGroup) {
        db.withTransaction {
            soundDao.ungroupSchedulesByGroup(group.id)
            soundDao.deleteGroup(group)
        }
        if (!group.imageUri.isNullOrBlank()) {
            cleanupUnreferencedImages(listOf(group.imageUri))
        }
    }

    suspend fun deleteGroupAndSchedules(group: SoundGroup) {
        val removedImages = mutableListOf<String>()
        db.withTransaction {
            val schedules = soundDao.getSchedulesByGroup(group.id)
            for (s in schedules) {
                alarmScheduler.cancel(s, skipRefreshService = true)
                s.imageUri?.takeIf { it.isNotBlank() }?.let { removedImages.add(it) }
            }
            soundDao.deleteSchedulesByGroup(group.id)
            soundDao.deleteGroup(group)
            group.imageUri?.takeIf { it.isNotBlank() }?.let { removedImages.add(it) }
        }
        alarmScheduler.refreshService()
        if (removedImages.isNotEmpty()) {
            cleanupUnreferencedImages(removedImages.distinct())
        }
    }

    suspend fun deleteGroup(group: SoundGroup) {
        deleteGroupOnly(group)
    }

    suspend fun shiftGroupAlarms(groupId: Long, offsetMinutes: Int) {
        val schedules = soundDao.getSchedulesByGroup(groupId)
        if (schedules.isEmpty()) return
        val groupEnabled = isGroupEnabled(groupId)
        val updatedList = schedules.map { s ->
            val baseH = s.relativeHour ?: s.hour
            val baseM = s.relativeMinute ?: s.minute
            val currentTotalMinutes = baseH * 60 + baseM
            var newTotalMinutes = (currentTotalMinutes + offsetMinutes) % 1440
            if (newTotalMinutes < 0) {
                newTotalMinutes += 1440
            }
            val newHour = newTotalMinutes / 60
            val newMinute = newTotalMinutes % 60
            s.copy(
                hour = newHour,
                minute = newMinute,
                relativeHour = newHour,
                relativeMinute = newMinute
            )
        }
        soundDao.updateSchedules(updatedList)
        for (updated in updatedList) {
            if (updated.isEnabled && groupEnabled) {
                alarmScheduler.schedule(updated, skipRefreshService = true)
            } else {
                alarmScheduler.cancel(updated, skipRefreshService = true)
            }
        }
        alarmScheduler.refreshService()
    }


    // --- Custom Sounds & Managed Storage ---
    suspend fun insertCustomSound(customSound: CustomSound): Long {
        return soundDao.insertCustomSound(customSound)
    }

    suspend fun insertCustomSounds(customSounds: List<CustomSound>) {
        if (customSounds.isEmpty()) return
        soundDao.insertCustomSounds(customSounds)
    }

    /**
     * 사용자가 목록에서 삭제한 음원을 DB에서 제거하고,
     * 다른 음원 항목과 공유되지 않는 앱 관리 물리 음원 파일을 즉시 디스크에서 삭제합니다.
     * 해당 음원을 참조하던 예약은 안전하게 기본 알람음(`builtin_chime`)으로 자동 전환합니다.
     */
    suspend fun deleteCustomSound(customSound: CustomSound): CustomSoundDeletionReport {
        val ctx = appContext
        var updatedSchedulesCount = 0
        var remainingSoundPaths: List<String> = emptyList()
        var remainingSchedulePaths: List<String> = emptyList()

        db.withTransaction {
            soundDao.deleteCustomSound(customSound)

            val remainingSounds = soundDao.getAllCustomSoundsSync()
            remainingSoundPaths = remainingSounds.map { it.uriPath }

            if (ctx != null && !customSound.isBuiltIn) {
                val stillReferencedByOtherSound = remainingSounds.any {
                    AppStorageManager.isSameAudioTarget(ctx, it.uriPath, customSound.uriPath)
                }

                val allSchedules = soundDao.getAllSchedulesSync()
                if (!stillReferencedByOtherSound) {
                    val toUpdate = mutableListOf<SoundSchedule>()
                    for (schedule in allSchedules) {
                        val primaryMatches = AppStorageManager.isSameAudioTarget(ctx, schedule.soundUri, customSound.uriPath)
                        val hasMatchingTrack = schedule.soundTracks.any {
                            AppStorageManager.isSameAudioTarget(ctx, it.soundUri, customSound.uriPath)
                        }
                        if (primaryMatches || hasMatchingTrack) {
                            val filteredTracks = schedule.soundTracks.filterNot {
                                AppStorageManager.isSameAudioTarget(ctx, it.soundUri, customSound.uriPath)
                            }
                            val fallbackUri = if (primaryMatches) {
                                filteredTracks.firstOrNull()?.soundUri ?: "builtin_chime"
                            } else {
                                schedule.soundUri
                            }
                            val fallbackTitle = if (primaryMatches) {
                                filteredTracks.firstOrNull()?.soundTitle ?: "기본 알람음"
                            } else {
                                schedule.soundTitle
                            }
                            toUpdate.add(
                                schedule.copy(
                                    soundUri = fallbackUri,
                                    soundTitle = fallbackTitle,
                                    soundTracks = filteredTracks
                                )
                            )
                        }
                    }
                    if (toUpdate.isNotEmpty()) {
                        soundDao.updateSchedules(toUpdate)
                        updatedSchedulesCount = toUpdate.size
                    }
                }

                remainingSchedulePaths = soundDao.getAllSchedulesSync().flatMap { s ->
                    buildList {
                        if (s.soundUri.isNotBlank()) add(s.soundUri)
                        s.soundTracks.forEach { if (it.soundUri.isNotBlank()) add(it.soundUri) }
                    }
                }
            }
        }

        if (ctx == null || customSound.isBuiltIn) {
            return CustomSoundDeletionReport(
                soundName = customSound.name,
                deletedPhysicalFile = false,
                freedBytes = 0L,
                keptBecauseShared = false,
                updatedScheduleCount = updatedSchedulesCount
            )
        }

        val deleteResult = AppStorageManager.deleteManagedAudioIfUnreferenced(
            context = ctx,
            targetUriPath = customSound.uriPath,
            remainingCustomSoundPaths = remainingSoundPaths,
            remainingScheduleAudioPaths = remainingSchedulePaths
        )

        PlaybackLogger.logEventIfEnabled(
            ctx,
            "STORAGE_SOUND_DELETE: 음원 '${customSound.name}' 삭제 완료 " +
                "(파일삭제=${deleteResult.deletedPhysicalFile}, 절감=${AppStorageManager.formatBytes(deleteResult.freedBytes)}, " +
                "공유유지=${deleteResult.keptBecauseShared}, 예약정리=${updatedSchedulesCount}건, 권한해제=${deleteResult.releasedPersistablePermission})",
            deleteResult.resolvedPath ?: customSound.uriPath
        )

        return CustomSoundDeletionReport(
            soundName = customSound.name,
            deletedPhysicalFile = deleteResult.deletedPhysicalFile,
            freedBytes = deleteResult.freedBytes,
            keptBecauseShared = deleteResult.keptBecauseShared,
            updatedScheduleCount = updatedSchedulesCount
        )
    }

    suspend fun inspectManagedStorage(): AppStorageManager.ManagedStorageSnapshot {
        val ctx = appContext ?: return AppStorageManager.ManagedStorageSnapshot()
        val (audioRefs, imageRefs) = collectAllReferencedMediaPaths()
        return AppStorageManager.inspectManagedStorage(ctx, audioRefs, imageRefs)
    }

    suspend fun cleanupOrphanedStorageFiles(minAgeMs: Long = 0L): AppStorageManager.CleanupResult {
        val ctx = appContext ?: return AppStorageManager.CleanupResult(0, 0L)
        val (audioRefs, imageRefs) = collectAllReferencedMediaPaths()
        val result = AppStorageManager.cleanupOrphanedFiles(
            context = ctx,
            referencedAudioPaths = audioRefs,
            referencedImagePaths = imageRefs,
            minAgeMs = minAgeMs
        )
        if (result.deletedFileCount > 0) {
            PlaybackLogger.logEventIfEnabled(
                ctx,
                "STORAGE_CLEANUP_ORPHANS: 미참조 고아 파일 ${result.deletedFileCount}개 정리 완료 " +
                    "(절감 용량: ${AppStorageManager.formatBytes(result.freedBytes)})"
            )
        }
        return result
    }

    private suspend fun cleanupUnreferencedImages(candidateImageUris: List<String>) {
        val ctx = appContext ?: return
        val remainingImages = collectAllReferencedImagePaths()
        for (candidate in candidateImageUris) {
            val res = AppStorageManager.deleteManagedImageIfUnreferenced(ctx, candidate, remainingImages)
            if (res.deletedPhysicalFile) {
                PlaybackLogger.logEventIfEnabled(
                    ctx,
                    "STORAGE_IMAGE_DELETE: 미참조 로컬 이미지 삭제 완료 (절감=${AppStorageManager.formatBytes(res.freedBytes)})",
                    res.resolvedPath ?: candidate
                )
            }
        }
    }

    private suspend fun collectAllReferencedMediaPaths(): Pair<List<String>, List<String>> {
        val sounds = soundDao.getAllCustomSoundsSync()
        val schedules = soundDao.getAllSchedulesSync()
        val groups = soundDao.getAllGroupsSync()

        val audioRefs = ArrayList<String>(sounds.size + schedules.size)
        sounds.forEach { if (!it.isBuiltIn && it.uriPath.isNotBlank()) audioRefs.add(it.uriPath) }
        schedules.forEach { sched ->
            if (sched.soundUri.isNotBlank()) audioRefs.add(sched.soundUri)
            sched.soundTracks.forEach { if (it.soundUri.isNotBlank()) audioRefs.add(it.soundUri) }
        }

        val imageRefs = ArrayList<String>(groups.size + schedules.size)
        groups.forEach { g -> g.imageUri?.takeIf { it.isNotBlank() }?.let { imageRefs.add(it) } }
        schedules.forEach { s -> s.imageUri?.takeIf { it.isNotBlank() }?.let { imageRefs.add(it) } }

        return audioRefs to imageRefs
    }

    private suspend fun collectAllReferencedImagePaths(): List<String> {
        val schedules = soundDao.getAllSchedulesSync()
        val groups = soundDao.getAllGroupsSync()
        val imageRefs = ArrayList<String>(groups.size + schedules.size)
        groups.forEach { g -> g.imageUri?.takeIf { it.isNotBlank() }?.let { imageRefs.add(it) } }
        schedules.forEach { s -> s.imageUri?.takeIf { it.isNotBlank() }?.let { imageRefs.add(it) } }
        return imageRefs
    }

    private suspend fun isGroupEnabled(groupId: Long?): Boolean {
        if (groupId == null) return true
        val group = soundDao.getGroupById(groupId)
        return group?.isEnabled ?: true
    }
}

