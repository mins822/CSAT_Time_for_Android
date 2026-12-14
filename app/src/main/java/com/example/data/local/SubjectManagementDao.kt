package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.SubjectChapterEntity
import com.example.data.model.subject.SubjectChapterProgressEntity
import com.example.data.model.subject.SubjectGoalEntity
import com.example.data.model.subject.UserSubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectManagementDao {

    // =========================================================================
    // UserSubject
    // =========================================================================

    @Query("SELECT * FROM user_subjects ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAllSubjects(): Flow<List<UserSubjectEntity>>

    @Query("SELECT * FROM user_subjects WHERE isActive = 1 ORDER BY sortOrder ASC, createdAt ASC")
    fun observeActiveSubjects(): Flow<List<UserSubjectEntity>>

    @Query("SELECT * FROM user_subjects ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllSubjectsOnce(): List<UserSubjectEntity>

    @Query("SELECT * FROM user_subjects WHERE id = :subjectId LIMIT 1")
    suspend fun getSubjectById(subjectId: String): UserSubjectEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM user_subjects")
    suspend fun getMaxSubjectSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(subject: UserSubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(subjects: List<UserSubjectEntity>)

    @Update
    suspend fun updateSubject(subject: UserSubjectEntity)

    @Query("UPDATE user_subjects SET isActive = :isActive, updatedAt = :updatedAt WHERE id = :subjectId")
    suspend fun setSubjectActive(subjectId: String, isActive: Boolean, updatedAt: Long)

    @Query("UPDATE user_subjects SET sortOrder = :sortOrder, updatedAt = :updatedAt WHERE id = :subjectId")
    suspend fun updateSubjectSortOrder(subjectId: String, sortOrder: Int, updatedAt: Long)

    @Query("DELETE FROM user_subjects WHERE id = :subjectId")
    suspend fun deleteSubjectById(subjectId: String)

    // =========================================================================
    // SubjectChapter
    // =========================================================================

    @Query("SELECT * FROM subject_chapters ORDER BY subjectId ASC, level ASC, sortOrder ASC")
    fun observeAllChapters(): Flow<List<SubjectChapterEntity>>

    @Query("SELECT * FROM subject_chapters WHERE subjectId = :subjectId ORDER BY level ASC, sortOrder ASC")
    fun observeChaptersBySubject(subjectId: String): Flow<List<SubjectChapterEntity>>

    @Query("SELECT * FROM subject_chapters WHERE subjectId = :subjectId ORDER BY level ASC, sortOrder ASC")
    suspend fun getChaptersBySubjectOnce(subjectId: String): List<SubjectChapterEntity>

    @Query("SELECT * FROM subject_chapters WHERE id = :chapterId LIMIT 1")
    suspend fun getChapterById(chapterId: String): SubjectChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: SubjectChapterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<SubjectChapterEntity>)

    @Query("UPDATE subject_chapters SET isActive = :isActive WHERE id = :chapterId")
    suspend fun setChapterActive(chapterId: String, isActive: Boolean)

    @Query("UPDATE subject_chapters SET sortOrder = :sortOrder WHERE id = :chapterId")
    suspend fun updateChapterSortOrder(chapterId: String, sortOrder: Int)

    @Query("UPDATE subject_chapters SET parentId = :newParentId, level = :newLevel WHERE parentId = :oldParentId")
    suspend fun reparentChildren(oldParentId: String, newParentId: String?, newLevel: Int)

    @Query("DELETE FROM subject_chapters WHERE id = :chapterId")
    suspend fun deleteChapterById(chapterId: String)

    @Query("DELETE FROM subject_chapters WHERE subjectId = :subjectId")
    suspend fun deleteChaptersForSubject(subjectId: String)

    // =========================================================================
    // SubjectGoal
    // =========================================================================

    @Query("SELECT * FROM subject_goals ORDER BY isCompleted ASC, targetDate ASC, createdAt DESC")
    fun observeAllGoals(): Flow<List<SubjectGoalEntity>>

    @Query("SELECT * FROM subject_goals WHERE subjectId = :subjectId ORDER BY isCompleted ASC, targetDate ASC, createdAt DESC")
    fun observeGoalsBySubject(subjectId: String): Flow<List<SubjectGoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoal(goal: SubjectGoalEntity)

    @Query("UPDATE subject_goals SET isCompleted = :isCompleted, updatedAt = :updatedAt WHERE id = :goalId")
    suspend fun setGoalCompleted(goalId: String, isCompleted: Boolean, updatedAt: Long)

    @Query("DELETE FROM subject_goals WHERE id = :goalId")
    suspend fun deleteGoalById(goalId: String)

    @Query("DELETE FROM subject_goals WHERE subjectId = :subjectId")
    suspend fun deleteGoalsForSubject(subjectId: String)

    // =========================================================================
    // LearningMaterialRelation
    // =========================================================================

    @Query("SELECT * FROM learning_material_relations ORDER BY createdAt DESC")
    fun observeAllRelations(): Flow<List<LearningMaterialRelationEntity>>

    @Query("SELECT * FROM learning_material_relations WHERE subjectId = :subjectId ORDER BY createdAt DESC")
    fun observeRelationsBySubject(subjectId: String): Flow<List<LearningMaterialRelationEntity>>

    @Query("SELECT * FROM learning_material_relations WHERE materialId = :materialId ORDER BY createdAt DESC")
    fun observeRelationsByMaterial(materialId: String): Flow<List<LearningMaterialRelationEntity>>

    @Query("SELECT * FROM learning_material_relations WHERE subjectId = :subjectId")
    suspend fun getRelationsBySubjectOnce(subjectId: String): List<LearningMaterialRelationEntity>

    @Query("SELECT * FROM learning_material_relations WHERE materialId = :materialId")
    suspend fun getRelationsByMaterialOnce(materialId: String): List<LearningMaterialRelationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelations(relations: List<LearningMaterialRelationEntity>)

    @Query("DELETE FROM learning_material_relations WHERE materialId = :materialId")
    suspend fun deleteRelationsForMaterial(materialId: String)

    @Query("DELETE FROM learning_material_relations WHERE materialId = :materialId AND subjectId = :subjectId")
    suspend fun deleteRelationsForMaterialAndSubject(materialId: String, subjectId: String)

    @Query("DELETE FROM learning_material_relations WHERE subjectId = :subjectId")
    suspend fun deleteRelationsForSubject(subjectId: String)

    // =========================================================================
    // SubjectChapterProgress
    // =========================================================================

    @Query("SELECT * FROM subject_chapter_progress")
    fun observeAllChapterProgress(): Flow<List<SubjectChapterProgressEntity>>

    @Query("SELECT * FROM subject_chapter_progress WHERE subjectId = :subjectId")
    fun observeChapterProgressBySubject(subjectId: String): Flow<List<SubjectChapterProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapterProgress(progress: SubjectChapterProgressEntity)

    @Query("DELETE FROM subject_chapter_progress WHERE chapterId = :chapterId")
    suspend fun deleteProgressForChapter(chapterId: String)

    @Query("DELETE FROM subject_chapter_progress WHERE subjectId = :subjectId")
    suspend fun deleteProgressForSubject(subjectId: String)

    // =========================================================================
    // LearningRecord
    // =========================================================================

    @Query("SELECT * FROM learning_records ORDER BY createdAt DESC")
    fun observeAllLearningRecords(): Flow<List<LearningRecordEntity>>

    @Query("SELECT * FROM learning_records ORDER BY createdAt DESC")
    suspend fun getAllLearningRecordsOnce(): List<LearningRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningRecord(record: LearningRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningRecords(records: List<LearningRecordEntity>)

    // =========================================================================
    // Atomic Transactions
    // =========================================================================

    @Transaction
    suspend fun insertSubjectWithChapters(
        subject: UserSubjectEntity,
        chapters: List<SubjectChapterEntity>
    ) {
        upsertSubject(subject)
        if (chapters.isNotEmpty()) {
            upsertChapters(chapters)
        }
    }

    @Transaction
    suspend fun replaceMaterialRelations(
        materialId: String,
        newRelations: List<LearningMaterialRelationEntity>
    ) {
        deleteRelationsForMaterial(materialId)
        if (newRelations.isNotEmpty()) {
            upsertRelations(newRelations)
        }
    }

    @Transaction
    suspend fun reorderSubjectsAtomic(orderedSubjectIds: List<String>, updatedAt: Long) {
        orderedSubjectIds.forEachIndexed { index, id ->
            updateSubjectSortOrder(id, index, updatedAt)
        }
    }

    @Transaction
    suspend fun deleteUnlinkedSubjectCascade(subjectId: String) {
        deleteGoalsForSubject(subjectId)
        deleteProgressForSubject(subjectId)
        deleteChaptersForSubject(subjectId)
        deleteRelationsForSubject(subjectId)
        deleteSubjectById(subjectId)
    }
}
