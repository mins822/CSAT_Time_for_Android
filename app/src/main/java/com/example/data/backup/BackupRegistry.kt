package com.example.data.backup

import com.example.data.backup.domains.AppSettingsDomain
import com.example.data.backup.domains.MaterialsDomain
import com.example.data.backup.domains.MigrationQuarantineDomain
import com.example.data.backup.domains.PlannerDayDomain
import com.example.data.backup.domains.PlannerWeekDomain
import com.example.data.backup.domains.PlannerYearDomain
import com.example.data.backup.domains.ReservationGroupsDomain
import com.example.data.backup.domains.ReservationsDomain
import com.example.data.backup.domains.SoundLibraryDomain
import com.example.data.backup.domains.StudyAppsDomain
import com.example.data.backup.domains.StudyPlansDomain
import com.example.data.backup.domains.StudyRecordsDomain
import com.example.data.backup.domains.SubjectsDomain
import com.example.data.backup.domains.TimerSettingsDomain
import kotlin.reflect.KClass

/**
 * 백업 도메인(태그)의 단일 등록소.
 *
 * - 내보내기·복원 다이얼로그와 엔진은 모두 이 레지스트리를 읽어 동적으로 동작합니다.
 * - 새 Room 엔티티/데이터를 추가하면 도메인을 여기에 등록하거나 [BackupExclusions]에 사유를 선언해야 합니다.
 */
object BackupRegistry {
    val domains: List<BackupDomain> = listOf(
        // 알람·타종
        SoundLibraryDomain(),
        ReservationGroupsDomain(),
        ReservationsDomain(),
        // 학습
        SubjectsDomain(),
        MaterialsDomain(),
        StudyPlansDomain(),
        StudyRecordsDomain(),
        PlannerYearDomain(),
        PlannerWeekDomain(),
        PlannerDayDomain(),
        StudyAppsDomain(),
        MigrationQuarantineDomain(),
        // 설정
        AppSettingsDomain(),
        TimerSettingsDomain()
    )

    private val byId: Map<String, BackupDomain> = domains.associateBy { it.id }

    val allIds: Set<String> = byId.keys

    val visibleDomains: List<BackupDomain> = domains.filter { it.visibleInList }

    val allEntityClasses: Set<KClass<*>> = domains.flatMapTo(linkedSetOf()) { it.entityClasses }

    fun find(id: String): BackupDomain? = byId[id]

    /**
     * 선택된 도메인 ID 목록을 `dependsOn` 의존 순서(부모 -> 자식)로 위상 정렬해 반환합니다.
     * 알 수 없는 도메인 ID는 제외됩니다.
     */
    fun topologicalOrder(selectedIds: Collection<String>): List<BackupDomain> {
        val selectedSet = selectedIds.filter { it in byId }.toSet()
        val ordered = mutableListOf<BackupDomain>()
        val visiting = hashSetOf<String>()
        val visited = hashSetOf<String>()

        fun visit(id: String) {
            if (id in visited || id !in selectedSet) return
            if (!visiting.add(id)) return // 순환 방어
            val domain = byId[id] ?: return
            domain.dependsOn.forEach { dep ->
                if (dep in selectedSet) visit(dep)
            }
            visiting.remove(id)
            visited.add(id)
            ordered.add(domain)
        }

        // 등록 순서를 최대한 유지하며 방문
        domains.forEach { d ->
            if (d.id in selectedSet) visit(d.id)
        }
        return ordered
    }

    /**
     * 선택된 도메인 집합 중 누락된 의존 도메인 ID 목록을 반환합니다.
     */
    fun missingDependencies(selectedIds: Set<String>, availableIds: Set<String>): Map<String, List<String>> {
        val result = linkedMapOf<String, List<String>>()
        selectedIds.forEach { id ->
            val domain = byId[id] ?: return@forEach
            val missing = domain.dependsOn.filter { dep -> dep in availableIds && dep !in selectedIds }
            if (missing.isNotEmpty()) {
                result[id] = missing
            }
        }
        return result
    }
}
