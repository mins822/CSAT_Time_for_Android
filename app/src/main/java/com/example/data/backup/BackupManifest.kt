package com.example.data.backup

import com.google.gson.JsonElement

object BackupFormatConstants {
    const val BACKUP_FORMAT = "csat-time.backup"
    const val BACKUP_FORMAT_VERSION = 4
    const val DOMAIN_FORMAT = "csat-time.domain"
    const val AUDIO_LIST_FORMAT = "csat-time.audio-list"
    const val DOMAINS_DIR = "domains/"
    const val FILES_AUDIO_DIR = "files/audio/"
    const val MANIFEST_ENTRY = "manifest.json"
    const val AUDIO_LIST_ENTRY = "audio_list.json"
}

data class BackupManifestDomainEntry(
    val schema: Int = 1,
    val count: Int = 0,
    val file: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L
)

data class BackupManifestFileEntry(
    val ownerDomain: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val originalName: String = "",
    val soundTitle: String = "",
    val durationSeconds: Int = 0
)

data class BackupAudioListEntry(
    val soundId: Long = 0L,
    val name: String = "",
    val fileName: String = "",
    val zipPath: String = "",
    val originalUriPath: String = "",
    val ownerDomain: String = "",
    val category: String = "SOUND",
    val durationSeconds: Int = 0,
    val sizeBytes: Long = 0L,
    val sha256: String = ""
)

data class BackupAudioListDocument(
    val format: String = BackupFormatConstants.AUDIO_LIST_FORMAT,
    val version: Int = 1,
    val exportedAt: String = "",
    val count: Int = 0,
    val items: List<BackupAudioListEntry> = emptyList()
)

data class BackupManifest(
    val format: String = BackupFormatConstants.BACKUP_FORMAT,
    val backupFormatVersion: Int = BackupFormatConstants.BACKUP_FORMAT_VERSION,
    val createdAtKst: String = "",
    val createdAt: String = "",
    val appVersion: String = "",
    val roomDbVersion: Int = 0,
    val domains: Map<String, BackupManifestDomainEntry> = emptyMap(),
    val files: Map<String, BackupManifestFileEntry> = emptyMap(),
    val warnings: List<BackupWarning> = emptyList()
)

data class DomainEnvelope(
    val format: String = BackupFormatConstants.DOMAIN_FORMAT,
    val domain: String = "",
    val domainSchema: Int = 1,
    val exportedAt: String = "",
    val count: Int = 0,
    val data: JsonElement? = null
)
