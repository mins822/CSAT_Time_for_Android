package com.example.data.backup

import com.example.data.model.subject.MigrationStateEntity
import com.example.data.model.subject.TimerSessionEntity
import kotlin.reflect.KClass

/**
 * 백업 대상에서 의도적으로 제외되는 Room 엔티티 및 이유 선언.
 *
 * [BackupRegistryCoverageTest]는 `AppDatabase`의 모든 엔티티가
 * (a) `BackupRegistry.domains`에 등록되어 있거나
 * (b) 이 목록에 이유와 함께 선언되어 있는지 검증합니다.
 */
object BackupExclusions {
    data class ExcludedEntity(
        val entityClass: KClass<*>,
        val reason: String
    )

    val excludedEntities: List<ExcludedEntity> = listOf(
        ExcludedEntity(
            entityClass = TimerSessionEntity::class,
            reason = "진행 중인 타이머·학습 세션은 임시 런타임 상태이므로 백업에서 제외"
        ),
        ExcludedEntity(
            entityClass = MigrationStateEntity::class,
            reason = "마이그레이션 완료 표식은 복원 후 앱이 COMPLETED로 직접 기록"
        )
    )

    val excludedEntityClasses: Set<KClass<*>> =
        excludedEntities.mapTo(linkedSetOf()) { it.entityClass }

    val excludedPrefsFiles: Map<String, String> = mapOf(
        "temporary_alarm_times" to "만료되는 임시 알람 시간 저장소",
        "search_prefs" to "최근 검색어 등 임시 UI 상태",
        "learning_migration_prefs" to "내부 마이그레이션 완료 표식"
    )
}
