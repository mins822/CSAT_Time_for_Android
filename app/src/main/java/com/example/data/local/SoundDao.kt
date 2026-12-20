package com.example.data.local

import androidx.room.*
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import kotlinx.coroutines.flow.Flow

data class GroupScheduleAggregate(
    val groupId: Long?,
    val totalCount: Int,
    val enabledCount: Int,
    val firstAlarmMinutes: Int?,
    val lastAlarmMinutes: Int?,
    val earliestEnabledMinutes: Int?,
    val nextTodayMinutes: Int?
)

@Dao
interface SoundDao {

    // --- Sound Schedules ---
    @Query("SELECT * FROM sound_schedules ORDER BY hour ASC, minute ASC")
    fun getAllSchedules(): Flow<List<SoundSchedule>>

    @Query("""
        SELECT
            groupId AS groupId,
            COUNT(*) AS totalCount,
            SUM(CASE WHEN isEnabled = 1 THEN 1 ELSE 0 END) AS enabledCount,
            MIN(hour * 60 + minute) AS firstAlarmMinutes,
            MAX(hour * 60 + minute) AS lastAlarmMinutes,
            MIN(CASE WHEN isEnabled = 1 THEN hour * 60 + minute ELSE NULL END) AS earliestEnabledMinutes,
            MIN(CASE WHEN isEnabled = 1 AND (hour * 60 + minute) > :nowMinutes THEN hour * 60 + minute ELSE NULL END) AS nextTodayMinutes
        FROM sound_schedules
        WHERE category = 'SOUND'
        GROUP BY groupId
    """)
    fun getGroupScheduleAggregates(nowMinutes: Int): Flow<List<GroupScheduleAggregate>>

    @Query("SELECT COUNT(*) FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId))")
    fun getFilteredScheduleCount(filterType: Int, groupId: Long?): Flow<Int>

    @Query("SELECT * FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId)) ORDER BY hour ASC, minute ASC, title ASC, id ASC")
    fun getFilteredSchedulesPagingSource(filterType: Int, groupId: Long?): androidx.paging.PagingSource<Int, SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId)) ORDER BY hour DESC, minute DESC, title ASC, id ASC")
    fun getFilteredSchedulesPagingSourceTimeDesc(filterType: Int, groupId: Long?): androidx.paging.PagingSource<Int, SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId)) ORDER BY isEnabled DESC, hour ASC, minute ASC, id ASC")
    fun getFilteredSchedulesPagingSourceEnabledFirst(filterType: Int, groupId: Long?): androidx.paging.PagingSource<Int, SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId)) ORDER BY CASE WHEN TRIM(title) = '' THEN 'zzz' ELSE title END ASC, hour ASC, minute ASC, id ASC")
    fun getFilteredSchedulesPagingSourceNameAsc(filterType: Int, groupId: Long?): androidx.paging.PagingSource<Int, SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId)) ORDER BY id DESC")
    fun getFilteredSchedulesPagingSourceNewestFirst(filterType: Int, groupId: Long?): androidx.paging.PagingSource<Int, SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE category = 'SOUND' AND (((:filterType = 0 OR :filterType = 1) AND groupId IS NULL) OR (:filterType = 2 AND groupId = :groupId)) ORDER BY sortOrder ASC, hour ASC, minute ASC, id ASC")
    fun getFilteredSchedulesPagingSourceCustom(filterType: Int, groupId: Long?): androidx.paging.PagingSource<Int, SoundSchedule>

    @Query("SELECT * FROM sound_schedules ORDER BY hour ASC, minute ASC")
    suspend fun getAllSchedulesSync(): List<SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE id IN (:ids)")
    suspend fun getSchedulesByIds(ids: List<Long>): List<SoundSchedule>

    @Query("SELECT * FROM sound_schedules WHERE id = :id")
    suspend fun getScheduleById(id: Long): SoundSchedule?

    @Query("SELECT * FROM sound_schedules WHERE groupId = :groupId")
    suspend fun getSchedulesByGroup(groupId: Long): List<SoundSchedule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedule(schedule: SoundSchedule): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedules(schedules: List<SoundSchedule>): List<Long>

    @Update
    suspend fun updateSchedule(schedule: SoundSchedule)

    @Update
    suspend fun updateSchedules(schedules: List<SoundSchedule>)

    @Delete
    suspend fun deleteSchedule(schedule: SoundSchedule)

    @Delete
    suspend fun deleteSchedules(schedules: List<SoundSchedule>)

    @Query("UPDATE sound_schedules SET isEnabled = :isEnabled WHERE id = :id")
    suspend fun updateScheduleEnabled(id: Long, isEnabled: Boolean)

    @Query("UPDATE sound_schedules SET isEnabled = :isEnabled WHERE groupId = :groupId")
    suspend fun updateSchedulesEnabledByGroup(groupId: Long, isEnabled: Boolean)

    @Query("UPDATE sound_schedules SET groupId = NULL WHERE groupId = :groupId")
    suspend fun ungroupSchedulesByGroup(groupId: Long)

    @Query("DELETE FROM sound_schedules WHERE groupId = :groupId")
    suspend fun deleteSchedulesByGroup(groupId: Long)

    @Query("DELETE FROM sound_schedules")
    suspend fun deleteAllSchedules()


    // --- Sound Groups ---
    @Query("SELECT * FROM sound_groups ORDER BY sortOrder ASC, name ASC")
    fun getAllGroups(): Flow<List<SoundGroup>>

    @Query("SELECT * FROM sound_groups ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllGroupsSync(): List<SoundGroup>

    @Query("SELECT * FROM sound_groups WHERE id = :id")
    suspend fun getGroupById(id: Long): SoundGroup?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: SoundGroup): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<SoundGroup>): List<Long>

    @Query("DELETE FROM sound_groups")
    suspend fun deleteAllGroups()

    @Update
    suspend fun updateGroup(group: SoundGroup)

    @Update
    suspend fun updateGroups(groups: List<SoundGroup>)

    @Delete
    suspend fun deleteGroup(group: SoundGroup)

    @Query("UPDATE sound_groups SET isEnabled = :isEnabled WHERE id = :id")
    suspend fun updateGroupEnabled(id: Long, isEnabled: Boolean)


    
    @Query("""
        SELECT COUNT(*) FROM sound_schedules
        WHERE groupId = :groupId AND isEnabled = 1 AND id != :excludeId
    """)
    suspend fun countEnabledSchedulesInGroup(groupId: Long, excludeId: Long): Int

    // --- Custom Sounds ---
    @Query("SELECT * FROM custom_sounds ORDER BY isBuiltIn DESC, name ASC")
    fun getAllCustomSounds(): Flow<List<CustomSound>>

    @Query("SELECT * FROM custom_sounds ORDER BY isBuiltIn DESC, name ASC")
    suspend fun getAllCustomSoundsSync(): List<CustomSound>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomSound(sound: CustomSound): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomSounds(sounds: List<CustomSound>)

    @Delete
    suspend fun deleteCustomSound(sound: CustomSound)

    @Query("DELETE FROM custom_sounds WHERE id IN (:ids)")
    suspend fun deleteCustomSoundsByIds(ids: List<Long>)
}
