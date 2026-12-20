package com.example.update

import androidx.room.Database
import com.example.data.backup.BackupExclusions
import com.example.data.backup.BackupRegistry
import com.example.data.local.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.reflect.KClass

/**
 * [AppDatabase]에 등록된 모든 Room `@Database(entities = ...)` 엔티티가
 * [BackupRegistry.allEntityClasses] 또는 [BackupExclusions.excludedEntityClasses] 중
 * 정확히 한 곳에 누락 없이 선언되어 있는지 검증합니다.
 */
class BackupRegistryCoverageTest {

    private fun extractDatabaseEntitySimpleNames(): Set<String> {
        val candidates = listOf(
            java.io.File("src/main/java/com/example/data/local/AppDatabase.kt"),
            java.io.File("app/src/main/java/com/example/data/local/AppDatabase.kt")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("AppDatabase.kt not found from cwd=${java.io.File(".").absolutePath}")
        val text = file.readText(Charsets.UTF_8)
        val block = Regex("""entities\s*=\s*\[(.*?)]""", setOf(RegexOption.DOT_MATCHES_ALL))
            .find(text)?.groupValues?.get(1)
            ?: error("@Database(entities = [...]) block not found in AppDatabase.kt")
        return Regex("""([A-Za-z0-9_]+)::class""")
            .findAll(block)
            .map { it.groupValues[1] }
            .toSet()
    }

    private fun extractLatestSchemaTableCount(): Int {
        val schemaDirCandidates = listOf(
            java.io.File("schemas/com.example.data.local.AppDatabase"),
            java.io.File("app/schemas/com.example.data.local.AppDatabase")
        )
        val dir = schemaDirCandidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Room schema directory not found")
        val latest = dir.listFiles { f -> f.isFile && f.extension == "json" }
            ?.maxByOrNull { it.nameWithoutExtension.toIntOrNull() ?: -1 }
            ?: error("No exported Room schema JSON found")
        val json = com.google.gson.JsonParser.parseString(latest.readText(Charsets.UTF_8)).asJsonObject
        return json.getAsJsonObject("database").getAsJsonArray("entities").size()
    }

    @Test
    fun allAppDatabaseEntities_areCoveredByRegistryOrExclusions() {
        val dbEntityNames: Set<String> = extractDatabaseEntitySimpleNames()
        val schemaEntityCount = extractLatestSchemaTableCount()
        assertEquals(
            "AppDatabase.kt entity count must match latest exported Room schema",
            schemaEntityCount,
            dbEntityNames.size
        )

        val registered: Set<KClass<*>> = BackupRegistry.allEntityClasses
        val excluded: Set<KClass<*>> = BackupExclusions.excludedEntityClasses
        val registeredNames = registered.mapNotNull { it.simpleName }.toSet()
        val excludedNames = excluded.mapNotNull { it.simpleName }.toSet()

        val uncovered = dbEntityNames - registeredNames - excludedNames
        assertTrue(
            "백업 도메인이나 제외 목록 어디에도 등록되지 않은 엔티티가 있습니다: $uncovered",
            uncovered.isEmpty()
        )

        val overlap = registeredNames intersect excludedNames
        assertTrue(
            "백업 도메인과 제외 목록에 동시에 등록된 엔티티가 있습니다: $overlap",
            overlap.isEmpty()
        )

        val staleRegistered = registeredNames - dbEntityNames
        assertTrue(
            "AppDatabase에 존재하지 않는 엔티티가 BackupRegistry에 남아 있습니다: $staleRegistered",
            staleRegistered.isEmpty()
        )

        assertEquals(dbEntityNames.size, registered.size + excluded.size)
    }

    @Test
    fun backupRegistry_hasUniqueIdsAndValidDependencies() {
        val ids = BackupRegistry.domains.map { it.id }
        assertEquals("Duplicate domain id found", ids.size, ids.toSet().size)

        BackupRegistry.domains.forEach { domain ->
            domain.dependsOn.forEach { dep ->
                assertTrue(
                    "Domain '${domain.id}' depends on unknown domain '$dep'",
                    dep in BackupRegistry.allIds
                )
            }
        }
    }

    @Test
    fun backupRegistry_topologicalOrderPlacesParentsBeforeChildren() {
        val ordered = BackupRegistry.topologicalOrder(BackupRegistry.allIds).map { it.id }
        assertTrue(ordered.indexOf("reservation_groups") < ordered.indexOf("reservations"))
        assertTrue(ordered.indexOf("sound_library") < ordered.indexOf("reservations"))
        assertTrue(ordered.indexOf("subjects") < ordered.indexOf("materials"))
        assertTrue(ordered.indexOf("materials") < ordered.indexOf("study_plans"))
        assertTrue(ordered.indexOf("study_plans") < ordered.indexOf("study_records"))
    }
}
