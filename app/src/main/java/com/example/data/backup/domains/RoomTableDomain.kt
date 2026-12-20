package com.example.data.backup.domains

import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
import com.example.data.backup.DomainReader
import com.example.data.backup.DomainResult
import com.example.data.backup.DomainSummary
import com.example.data.backup.DomainWriter
import com.example.data.backup.JsonDataCodec
import com.example.data.backup.LocalizedText
import com.example.data.backup.RestoreContext
import com.example.data.backup.RestoreMode
import com.example.data.backup.Selection
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlin.reflect.KClass

/**
 * 단일 Room 테이블 기반 도메인을 위한 경량 공통 기반 클래스.
 * 새 테이블을 백업 대상으로 추가할 때 상속받아 `BackupRegistry`에 한 줄 등록하면 됩니다.
 */
abstract class RoomTableDomain<T : Any>(
    override val id: String,
    override val category: BackupCategory,
    override val title: LocalizedText,
    entityClass: KClass<T>,
    override val schemaVersion: Int = 1,
    override val dependsOn: List<String> = emptyList(),
    override val visibleInList: Boolean = true
) : BackupDomain {
    override val entityClasses: List<KClass<*>> = listOf(entityClass)

    protected abstract suspend fun readAll(ctx: BackupContext): List<T>
    protected abstract fun parseRow(obj: JsonObject, now: Long): T?
    protected abstract suspend fun clearAll(ctx: RestoreContext)
    protected abstract suspend fun writeRows(ctx: RestoreContext, rows: List<T>, mode: RestoreMode)

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val rows = readAll(ctx)
        return DomainSummary(
            domainId = id,
            itemCount = rows.size,
            estimatedBytes = rows.size * 320L
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val rows = readAll(ctx)
        val arr = JsonArray()
        rows.forEach { arr.add(JsonDataCodec.gson.toJsonTree(it)) }
        out.writeJsonEnvelope(id, schemaVersion, rows.size, arr)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val now = System.currentTimeMillis()
        val rows = DomainRowParsers.parseTypedList(reader.rawData) { parseRow(it, now) }
        return DomainSummary(domainId = id, itemCount = rows.size)
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val now = System.currentTimeMillis()
        val rows = DomainRowParsers.parseTypedList(reader.rawData) { parseRow(it, now) }
        if (mode == RestoreMode.REPLACE) {
            clearAll(ctx)
        }
        if (rows.isNotEmpty()) {
            writeRows(ctx, rows, mode)
        }
        return DomainResult(domainId = id, restoredCount = rows.size)
    }
}
