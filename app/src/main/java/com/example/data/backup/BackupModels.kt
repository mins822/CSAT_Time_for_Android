package com.example.data.backup

import android.content.Context

enum class BackupCategory(
    val titleKo: String,
    val titleEn: String,
    val sortOrder: Int
) {
    ALARM("알람·타종", "Alarms & Bells", 0),
    STUDY("학습", "Study", 1),
    SETTINGS("설정", "Settings", 2);

    fun title(isKorean: Boolean): String = if (isKorean) titleKo else titleEn
}

data class LocalizedText(
    val ko: String,
    val en: String
) {
    fun resolve(isKorean: Boolean): String = if (isKorean) ko else en
    fun resolve(context: Context): String {
        val lang = context.resources.configuration.locales.get(0)?.language ?: "ko"
        return if (lang == "ko") ko else en
    }
}

data class BackupWarning(
    val code: String,
    val domain: String,
    val itemName: String = "",
    val message: String
) {
    companion object {
        const val CODE_AUDIO_FILE_MISSING = "AUDIO_FILE_MISSING"
        const val CODE_AUDIO_COPY_FAILED = "AUDIO_COPY_FAILED"
        const val CODE_GROUP_MISSING = "GROUP_MISSING"
        const val CODE_SOUND_FALLBACK = "SOUND_FALLBACK"
        const val CODE_DOMAIN_SCHEMA_TOO_NEW = "DOMAIN_SCHEMA_TOO_NEW"
        const val CODE_UNKNOWN_DOMAIN = "UNKNOWN_DOMAIN"
        const val CODE_DOMAIN_PARSE_ERROR = "DOMAIN_PARSE_ERROR"
        const val CODE_HASH_MISMATCH = "HASH_MISMATCH"
        const val CODE_SETTING_INVALID = "SETTING_INVALID"
        const val CODE_INVALID_ROW_SKIPPED = "INVALID_ROW_SKIPPED"
    }
}

data class DomainItemPreview(
    val key: String,
    val label: String,
    val subtitle: String = "",
    val meta: String = "",
    val colorHex: String? = null,
    val isUserAddedAudio: Boolean = false
)

data class DomainSummary(
    val domainId: String,
    val itemCount: Int,
    val items: List<DomainItemPreview> = emptyList(),
    val fileCount: Int = 0,
    val estimatedBytes: Long = 0L,
    val isAlwaysVisible: Boolean = false
)

/**
 * 도메인별 선택 범위.
 * [selectedItemKeys]가 null이면 도메인 내 전체 항목을 의미합니다.
 */
data class Selection(
    val selectedItemKeys: Set<String>? = null
) {
    fun includes(itemKey: String): Boolean =
        selectedItemKeys == null || itemKey in selectedItemKeys

    val isEmpty: Boolean
        get() = selectedItemKeys != null && selectedItemKeys.isEmpty()

    companion object {
        val ALL = Selection(null)
    }
}

enum class RestoreMode {
    REPLACE,
    MERGE
}

enum class BackupIntegrityStatus {
    VERIFIED,
    NO_MANIFEST,
    HASH_MISMATCH_WARNING,
    CORRUPTED
}

enum class BackupOperationStatus {
    SUCCESS,
    SUCCESS_WITH_WARNINGS,
    FAILED
}

data class BackupOperationResult(
    val isExport: Boolean,
    val status: BackupOperationStatus,
    val destinationLabel: String? = null,
    val safetyBackupPath: String? = null,
    val exportedDomains: List<String> = emptyList(),
    val restoredDomains: List<String> = emptyList(),
    val skippedCount: Int = 0,
    val warnings: List<BackupWarning> = emptyList(),
    val errorMessage: String? = null,
    val restartRecommended: Boolean = false
) {
    val isSuccess: Boolean
        get() = status == BackupOperationStatus.SUCCESS || status == BackupOperationStatus.SUCCESS_WITH_WARNINGS
}

data class BackupProgress(
    val title: String,
    val statusText: String,
    val progress: Float?,
    val logs: List<String> = emptyList(),
    val currentDomainId: String? = null,
    val isFinished: Boolean = false,
    val result: BackupOperationResult? = null
)

data class DomainResult(
    val domainId: String,
    val restoredCount: Int = 0,
    val skippedCount: Int = 0,
    val warnings: List<BackupWarning> = emptyList(),
    val restartRecommended: Boolean = false
)

data class RestoreOptions(
    val mode: RestoreMode = RestoreMode.REPLACE,
    val skipBrokenRefs: Boolean = true,
    val allowHashMismatch: Boolean = false
)

data class BackupPreview(
    val manifest: BackupManifest,
    val integrityStatus: BackupIntegrityStatus,
    val integrityIssues: List<String> = emptyList(),
    val isLegacy: Boolean = false,
    val domainSummaries: Map<String, DomainSummary> = emptyMap(),
    val unknownDomains: List<String> = emptyList(),
    val formatTooNew: Boolean = false,
    val formatError: String? = null
)
