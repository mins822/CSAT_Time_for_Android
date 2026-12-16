package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.subject.LearningMaterialEntity
import com.example.data.model.subject.LearningMaterialRelationEntity
import com.example.data.model.subject.LearningRecordEntity
import com.example.data.model.subject.LearningRecordSubjectEntity
import com.example.data.model.subject.MigrationStateEntity
import com.example.data.model.subject.StudyPlanEntity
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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSubjectsIgnore(subjects: List<UserSubjectEntity>)

    @Update
    suspend fun updateSubject(subject: UserSubjectEntity)

    @Query("UPDATE user_subjects SET isActive = :isActive, updatedAt = :updatedAt WHERE id = :subjectId")
    suspend fun setSubjectActive(subjectId: String, isActive: Boolean, updatedAt: Long)

    @Query("UPDATE user_subjects SET sortOrder = :sortOrder, updatedAt = :updatedAt WHERE id = :subjectId")
    suspend fun updateSubjectSortOrder(subjectId: String, sortOrder: Int, updatedAt: Long)

    @Query("DELETE FROM user_subjects WHERE id = :subjectId")
    suspend fun deleteSubjectById(subjectId: String)

    @Query("DELETE FROM user_subjects")
    suspend fun deleteAllSubjects()

    // =========================================================================
    // SubjectChapter
    // =========================================================================

    @Query("SELECT * FROM subject_chapters ORDER BY subjectId ASC, level ASC, sortOrder ASC")
    fun observeAllChapters(): Flow<List<SubjectChapterEntity>>

    @Query("SELECT * FROM subject_chapters ORDER BY subjectId ASC, level ASC, sortOrder ASC")
    suspend fun getAllChaptersOnce(): List<SubjectChapterEntity>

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChaptersIgnore(chapters: List<SubjectChapterEntity>)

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

    @Query("DELETE FROM subject_chapters")
    suspend fun deleteAllChapters()

    // =========================================================================
    // SubjectGoal
    // =========================================================================

    @Query("SELECT * FROM subject_goals ORDER BY isCompleted ASC, targetDate ASC, createdAt DESC")
    fun observeAllGoals(): Flow<List<SubjectGoalEntity>>

    @Query("SELECT * FROM subject_goals ORDER BY isCompleted ASC, targetDate ASC, createdAt DESC")
    suspend fun getAllGoalsOnce(): List<SubjectGoalEntity>

    @Query("SELECT * FROM subject_goals WHERE subjectId = :subjectId ORDER BY isCompleted ASC, targetDate ASC, createdAt DESC")
    fun observeGoalsBySubject(subjectId: String): Flow<List<SubjectGoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoal(goal: SubjectGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoals(goals: List<SubjectGoalEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGoalsIgnore(goals: List<SubjectGoalEntity>)

    @Query("UPDATE subject_goals SET isCompleted = :isCompleted, updatedAt = :updatedAt WHERE id = :goalId")
    suspend fun setGoalCompleted(goalId: String, isCompleted: Boolean, updatedAt: Long)

    @Query("DELETE FROM subject_goals WHERE id = :goalId")
    suspend fun deleteGoalById(goalId: String)

    @Query("DELETE FROM subject_goals WHERE subjectId = :subjectId")
    suspend fun deleteGoalsForSubject(subjectId: String)

    @Query("DELETE FROM subject_goals")
    suspend fun deleteAllGoals()

    // =========================================================================
    // LearningMaterialRelation
    // =========================================================================

    @Query("SELECT * FROM learning_material_relations ORDER BY createdAt DESC")
    fun observeAllRelations(): Flow<List<LearningMaterialRelationEntity>>

    @Query("SELECT * FROM learning_material_relations ORDER BY createdAt DESC")
    suspend fun getAllRelationsOnce(): List<LearningMaterialRelationEntity>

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRelationsIgnore(relations: List<LearningMaterialRelationEntity>)

    @Query("DELETE FROM learning_material_relations WHERE materialId = :materialId")
    suspend fun deleteRelationsForMaterial(materialId: String)

    @Query("DELETE FROM learning_material_relations WHERE materialId = :materialId AND subjectId = :subjectId")
    suspend fun deleteRelationsForMaterialAndSubject(materialId: String, subjectId: String)

    @Query("DELETE FROM learning_material_relations WHERE subjectId = :subjectId")
    suspend fun deleteRelationsForSubject(subjectId: String)

    @Query("DELETE FROM learning_material_relations")
    suspend fun deleteAllRelations()

    // =========================================================================
    // SubjectChapterProgress
    // =========================================================================

    @Query("SELECT * FROM subject_chapter_progress")
    fun observeAllChapterProgress(): Flow<List<SubjectChapterProgressEntity>>

    @Query("SELECT * FROM subject_chapter_progress")
    suspend fun getAllChapterProgressOnce(): List<SubjectChapterProgressEntity>

    @Query("SELECT * FROM subject_chapter_progress WHERE subjectId = :subjectId")
    fun observeChapterProgressBySubject(subjectId: String): Flow<List<SubjectChapterProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapterProgress(progress: SubjectChapterProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapterProgressList(progressList: List<SubjectChapterProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChapterProgressIgnore(progressList: List<SubjectChapterProgressEntity>)

    @Query("DELETE FROM subject_chapter_progress WHERE chapterId = :chapterId")
    suspend fun deleteProgressForChapter(chapterId: String)

    @Query("DELETE FROM subject_chapter_progress WHERE subjectId = :subjectId")
    suspend fun deleteProgressForSubject(subjectId: String)

    @Query("DELETE FROM subject_chapter_progress")
    suspend fun deleteAllChapterProgress()

    // =========================================================================
    // LearningRecord & RecordSubjects
    // =========================================================================

    @Query("SELECT * FROM learning_records ORDER BY createdAt DESC")
    fun observeAllLearningRecords(): Flow<List<LearningRecordEntity>>

    @Query("SELECT * FROM learning_records ORDER BY createdAt DESC")
    suspend fun getAllLearningRecordsOnce(): List<LearningRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningRecord(record: LearningRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningRecords(records: List<LearningRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLearningRecordsIgnore(records: List<LearningRecordEntity>)

    @Query("DELETE FROM learning_records")
    suspend fun deleteAllLearningRecords()

    @Query("SELECT * FROM record_subjects")
    fun observeAllRecordSubjects(): Flow<List<LearningRecordSubjectEntity>>

    @Query("SELECT * FROM record_subjects")
    suspend fun getAllRecordSubjectsOnce(): List<LearningRecordSubjectEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun upsertRecordSubjects(entries: List<LearningRecordSubjectEntity>)

    @Query("DELETE FROM record_subjects WHERE recordId = :recordId")
    suspend fun deleteRecordSubjectsForRecord(recordId: String)

    @Query("DELETE FROM record_subjects")
    suspend fun deleteAllRecordSubjects()

    // =========================================================================
    // LearningMaterial (진도 관리 단일 진실 공급원)
    // =========================================================================

    @Query("SELECT * FROM learning_materials ORDER BY updatedAt DESC, createdAt DESC")
    fun observeAllLearningMaterials(): Flow<List<LearningMaterialEntity>>

    @Query("SELECT * FROM learning_materials ORDER BY updatedAt DESC, createdAt DESC")
    suspend fun getAllLearningMaterialsOnce(): List<LearningMaterialEntity>

    @Query("SELECT * FROM learning_materials WHERE id = :materialId LIMIT 1")
    suspend fun getLearningMaterialById(materialId: String): LearningMaterialEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningMaterial(material: LearningMaterialEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearningMaterials(materials: List<LearningMaterialEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLearningMaterialsIgnore(materials: List<LearningMaterialEntity>)

    @Query("DELETE FROM learning_materials WHERE id = :materialId")
    suspend fun deleteLearningMaterialById(materialId: String)

    @Query("DELETE FROM learning_materials")
    suspend fun deleteAllLearningMaterials()

    // =========================================================================
    // StudyPlan (학습 계획)
    // =========================================================================

    @Query("SELECT * FROM study_plans ORDER BY isCompleted ASC, targetDate ASC, updatedAt DESC")
    fun observeAllStudyPlans(): Flow<List<StudyPlanEntity>>

    @Query("SELECT * FROM study_plans ORDER BY isCompleted ASC, targetDate ASC, updatedAt DESC")
    suspend fun getAllStudyPlansOnce(): List<StudyPlanEntity>

    @Query("SELECT * FROM study_plans WHERE id = :planId LIMIT 1")
    suspend fun getStudyPlanById(planId: String): StudyPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyPlan(plan: StudyPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudyPlans(plans: List<StudyPlanEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStudyPlansIgnore(plans: List<StudyPlanEntity>)

    @Query("UPDATE study_plans SET isCompleted = :isCompleted, updatedAt = :updatedAt WHERE id = :planId")
    suspend fun setStudyPlanCompleted(planId: String, isCompleted: Boolean, updatedAt: Long)

    @Query("DELETE FROM study_plans WHERE id = :planId")
    suspend fun deleteStudyPlanById(planId: String)

    @Query("DELETE FROM study_plans")
    suspend fun deleteAllStudyPlans()

    // =========================================================================
    // MigrationState (마이그레이션/이전 상태 추적)
    // =========================================================================

    @Query("SELECT * FROM migration_state WHERE `key` = :key LIMIT 1")
    suspend fun getMigrationState(key: String): MigrationStateEntity?

    @Query("SELECT * FROM migration_state ORDER BY updatedAt DESC")
    suspend fun getAllMigrationStatesOnce(): List<MigrationStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMigrationState(state: MigrationStateEntity)

    @Query("DELETE FROM migration_state")
    suspend fun deleteAllMigrationStates()

    // =========================================================================
    // Atomic Transactions
    // =========================================================================

    @Transaction
    suspend fun upsertLearningRecordWithSubjects(record: LearningRecordEntity) {
        upsertLearningRecord(record)
        deleteRecordSubjectsForRecord(record.id)
        val links = record.allSubjectIds.map { sid ->
            LearningRecordSubjectEntity(recordId = record.id, subjectId = sid)
        }
        if (links.isNotEmpty()) {
            upsertRecordSubjects(links)
        }
    }

    @Transaction
    suspend fun upsertLearningRecordsWithSubjects(records: List<LearningRecordEntity>) {
        if (records.isEmpty()) return
        upsertLearningRecords(records)
        val links = records.flatMap { rec ->
            rec.allSubjectIds.map { sid ->
                LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid)
            }
        }
        if (links.isNotEmpty()) {
            upsertRecordSubjects(links)
        }
    }

    @Transaction
    suspend fun replaceAllLearningMaterials(materials: List<LearningMaterialEntity>) {
        deleteAllLearningMaterials()
        if (materials.isNotEmpty()) {
            upsertLearningMaterials(materials)
        }
    }

    @Transaction
    suspend fun replaceAllLearningDataTransactional(
        subjects: List<UserSubjectEntity>,
        chapters: List<SubjectChapterEntity>,
        goals: List<SubjectGoalEntity>,
        relations: List<LearningMaterialRelationEntity>,
        chapterProgress: List<SubjectChapterProgressEntity>,
        materials: List<LearningMaterialEntity>,
        records: List<LearningRecordEntity>,
        recordSubjects: List<LearningRecordSubjectEntity>,
        studyPlans: List<StudyPlanEntity>
    ) {
        deleteAllRecordSubjects()
        deleteAllLearningRecords()
        deleteAllRelations()
        deleteAllChapterProgress()
        deleteAllGoals()
        deleteAllChapters()
        deleteAllStudyPlans()
        deleteAllLearningMaterials()
        deleteAllSubjects()

        if (subjects.isNotEmpty()) upsertSubjects(subjects)
        if (chapters.isNotEmpty()) upsertChapters(chapters)
        if (goals.isNotEmpty()) upsertGoals(goals)
        if (chapterProgress.isNotEmpty()) upsertChapterProgressList(chapterProgress)
        if (materials.isNotEmpty()) upsertLearningMaterials(materials)
        if (relations.isNotEmpty()) upsertRelations(relations)
        if (records.isNotEmpty()) upsertLearningRecords(records)
        val resolvedRecordSubjects = if (recordSubjects.isNotEmpty()) {
            recordSubjects
        } else {
            records.flatMap { rec ->
                rec.allSubjectIds.map { sid ->
                    LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid)
                }
            }
        }
        if (resolvedRecordSubjects.isNotEmpty()) upsertRecordSubjects(resolvedRecordSubjects)
        if (studyPlans.isNotEmpty()) upsertStudyPlans(studyPlans)
    }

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
    suspend fun upsertMaterialsWithRelationsAtomic(
        materials: List<LearningMaterialEntity>,
        materialIdsToResetRelations: List<String>,
        newRelations: List<LearningMaterialRelationEntity>
    ) {
        if (materials.isNotEmpty()) {
            upsertLearningMaterials(materials)
        }
        materialIdsToResetRelations.forEach { matId ->
            deleteRelationsForMaterial(matId)
        }
        if (newRelations.isNotEmpty()) {
            upsertRelations(newRelations)
        }
    }

    @Transaction
    suspend fun deleteMaterialAtomic(
        materialId: String,
        updatedLinkedMaterials: List<LearningMaterialEntity>
    ) {
        deleteRelationsForMaterial(materialId)
        if (updatedLinkedMaterials.isNotEmpty()) {
            upsertLearningMaterials(updatedLinkedMaterials)
        }
        deleteLearningMaterialById(materialId)
    }

    @Transaction
    suspend fun recordMaterialStudyLogAtomic(
        updatedMaterial: LearningMaterialEntity,
        record: LearningRecordEntity
    ) {
        upsertLearningMaterial(updatedMaterial)
        upsertLearningRecordWithSubjects(record)
    }

    @Transaction
    suspend fun applyLegacyImportAtomic(
        materials: List<LearningMaterialEntity>,
        relations: List<LearningMaterialRelationEntity>,
        records: List<LearningRecordEntity>,
        migrationState: MigrationStateEntity
    ) {
        if (materials.isNotEmpty()) {
            insertLearningMaterialsIgnore(materials)
        }
        if (relations.isNotEmpty()) {
            insertRelationsIgnore(relations)
        }
        if (records.isNotEmpty()) {
            insertLearningRecordsIgnore(records)
            val links = records.flatMap { rec ->
                rec.allSubjectIds.map { sid ->
                    LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid)
                }
            }
            if (links.isNotEmpty()) {
                upsertRecordSubjects(links)
            }
        }
        upsertMigrationState(migrationState)
    }

    @Transaction
    suspend fun mergeLearningDataTransactional(
        subjects: List<UserSubjectEntity>,
        chapters: List<SubjectChapterEntity>,
        goals: List<SubjectGoalEntity>,
        relations: List<LearningMaterialRelationEntity>,
        chapterProgress: List<SubjectChapterProgressEntity>,
        materials: List<LearningMaterialEntity>,
        records: List<LearningRecordEntity>,
        recordSubjects: List<LearningRecordSubjectEntity>,
        studyPlans: List<StudyPlanEntity>
    ) {
        if (subjects.isNotEmpty()) insertSubjectsIgnore(subjects)
        if (chapters.isNotEmpty()) insertChaptersIgnore(chapters)
        if (goals.isNotEmpty()) insertGoalsIgnore(goals)
        if (chapterProgress.isNotEmpty()) insertChapterProgressIgnore(chapterProgress)
        if (materials.isNotEmpty()) insertLearningMaterialsIgnore(materials)
        if (relations.isNotEmpty()) insertRelationsIgnore(relations)
        if (records.isNotEmpty()) insertLearningRecordsIgnore(records)
        val resolvedRecordSubjects = if (recordSubjects.isNotEmpty()) {
            recordSubjects
        } else {
            records.flatMap { rec ->
                rec.allSubjectIds.map { sid ->
                    LearningRecordSubjectEntity(recordId = rec.id, subjectId = sid)
                }
            }
        }
        if (resolvedRecordSubjects.isNotEmpty()) upsertRecordSubjects(resolvedRecordSubjects)
        if (studyPlans.isNotEmpty()) insertStudyPlansIgnore(studyPlans)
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
