package com.example.data.backup.domains

import android.content.Context
import com.example.data.backup.BackupCategory
import com.example.data.backup.BackupContext
import com.example.data.backup.BackupDomain
import com.example.data.backup.DeferredPrefsWrite
import com.example.data.backup.DomainReader
import com.example.data.backup.DomainResult
import com.example.data.backup.DomainSummary
import com.example.data.backup.DomainWriter
import com.example.data.backup.LocalizedText
import com.example.data.backup.RestoreContext
import com.example.data.backup.RestoreMode
import com.example.data.backup.Selection
import com.example.data.backup.settings.SettingsKeyRegistry
import com.example.data.repository.AppSettingsRepository
import com.example.ui.screens.timer.CsatTimerViewModel

/**
 * SharedPreferences 기반 설정 도메인 공통 기반 클래스.
 * - 값 종류(`int`, `long`, `float`, `boolean`, `string`, `stringSet`)를 명시적으로 직렬화합니다.
 * - DB 트랜잭션 성공 뒤 저장소당 `edit()` 한 번으로 적용하도록 [RestoreContext.deferredPrefsWrites]에 적재합니다.
 */
abstract class SharedPrefsDomain(
    override val id: String,
    override val title: LocalizedText,
    val prefsName: String,
    override val schemaVersion: Int = 1
) : BackupDomain {
    override val category: BackupCategory = BackupCategory.SETTINGS
    override val isSettingsDomain: Boolean = true

    override suspend fun summarize(ctx: BackupContext): DomainSummary {
        val prefs = ctx.context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val entries = SettingsKeyRegistry.exportPortableEntries(prefsName, prefs)
        return DomainSummary(
            domainId = id,
            itemCount = entries.size,
            estimatedBytes = (entries.size * 120L).coerceAtLeast(128L),
            isAlwaysVisible = true
        )
    }

    override suspend fun export(ctx: BackupContext, selection: Selection, out: DomainWriter) {
        val prefs = ctx.context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val entries = SettingsKeyRegistry.exportPortableEntries(prefsName, prefs)
        val arr = SettingsKeyRegistry.encodeEntries(entries)
        out.writeJsonEnvelope(id, schemaVersion, entries.size, arr)
    }

    override fun preview(reader: DomainReader): DomainSummary {
        val entries = SettingsKeyRegistry.decodeEntries(reader.rawData)
            .filter { SettingsKeyRegistry.isPortable(prefsName, it.key) }
        return DomainSummary(
            domainId = id,
            itemCount = entries.size,
            isAlwaysVisible = true
        )
    }

    override suspend fun restore(ctx: RestoreContext, reader: DomainReader, mode: RestoreMode): DomainResult {
        val entries = SettingsKeyRegistry.decodeEntries(reader.rawData)
        var appliedCount = 0
        var skippedCount = 0
        val accepted = entries.filter { entry ->
            if (SettingsKeyRegistry.isPortable(prefsName, entry.key)) {
                true
            } else {
                skippedCount++
                false
            }
        }
        ctx.deferredPrefsWrites.add(
            DeferredPrefsWrite(prefsName) { editor ->
                accepted.forEach { entry ->
                    if (SettingsKeyRegistry.applyEntry(prefsName, entry, editor)) {
                        appliedCount++
                    }
                }
            }
        )
        return DomainResult(
            domainId = id,
            restoredCount = accepted.size,
            skippedCount = skippedCount,
            restartRecommended = accepted.isNotEmpty()
        )
    }
}

class AppSettingsDomain : SharedPrefsDomain(
    id = ID,
    title = LocalizedText("앱 설정", "App settings"),
    prefsName = AppSettingsRepository.PREFS_NAME
) {
    companion object {
        const val ID = "app_settings"
    }
}

class TimerSettingsDomain : SharedPrefsDomain(
    id = ID,
    title = LocalizedText("타종 타이머 설정", "Bell timer settings"),
    prefsName = CsatTimerViewModel.PREFS_NAME
) {
    companion object {
        const val ID = "timer_settings"
    }
}
