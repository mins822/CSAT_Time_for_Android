package com.example.data.backup.domains

import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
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
import com.example.data.model.SoundGroup
import com.google.gson.JsonArray
import kotlin.reflect.KClass

class ReservationGroupsDomain : BackupDomain {
    override val id: String = ID
    override val category: BackupCategory = BackupCategory.ALARM
    override val title: LocalizedText = LocalizedText("예약 그룹", "Reservation groups")
    override val schemaVersion: Int = 1
    override val itemSelectable: Boolean = true
    override val entityClasses: List<KClass<*>> = listOf(SoundGroup::class)

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val groups = ctx.soundDao.getAllGroupsSync()
        val items = groups.map { g ->
            DomainItemPreview(
                key = g.id.toString(),
                label = g.name,
                colorHex = g.colorHex
            )
        }
        return DomainSummary(
            domainId = id,
            itemCount = groups.size,
            items = items,
            estimatedBytes = groups.size * 260L
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val groups = ctx.soundDao.getAllGroupsSync()
            .filter { selection.includes(it.id.toString()) }
            // D-6: imageUri는 항상 null로 내보냄
            .map { it.copy(imageUri = null) }

        val arr = JsonArray()
        groups.forEach { arr.add(JsonDataCodec.gson.toJsonTree(it)) }
        out.writeJsonEnvelope(id, schemaVersion, groups.size, arr)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val rows = DomainRowParsers.parseTypedList(reader.rawData, DomainRowParsers::parseSoundGroup)
        return DomainSummary(
            domainId = id,
            itemCount = rows.size,
            items = rows.map { g ->
                DomainItemPreview(
                    key = g.id.toString(),
                    label = g.name,
                    colorHex = g.colorHex
                )
            }
        )
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val selection = ctx.selectionFor(id)
        val incoming = DomainRowParsers.parseTypedList(reader.rawData, DomainRowParsers::parseSoundGroup)
            .filter { selection.includes(it.id.toString()) }

        if (mode == RestoreMode.REPLACE) {
            ctx.soundDao.deleteAllGroups()
            if (incoming.isNotEmpty()) {
                val cleaned = incoming.map { it.copy(imageUri = null) }
                ctx.soundDao.insertGroups(cleaned)
                cleaned.forEach { g ->
                    ctx.groupIdMap[g.id] = g.id
                    ctx.validGroupIds.add(g.id)
                }
            }
        } else {
            ctx.soundDao.getAllGroupsSync().forEach { ctx.validGroupIds.add(it.id) }
            incoming.forEach { g ->
                val newId = ctx.soundDao.insertGroup(g.copy(id = 0L, imageUri = null))
                ctx.groupIdMap[g.id] = newId
                ctx.validGroupIds.add(newId)
            }
        }

        return DomainResult(domainId = id, restoredCount = incoming.size)
    }

    companion object {
        const val ID = "reservation_groups"
    }
}
