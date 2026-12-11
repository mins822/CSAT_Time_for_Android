package com.example.data.local

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Build
import android.provider.MediaStore
import android.content.ContentValues
import java.io.File
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.CustomSound
import com.example.data.model.SoundGroup
import com.example.data.model.SoundSchedule
import com.example.utils.tr
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupData(
    val version: Int = 3,
    val groups: List<SoundGroup> = emptyList(),
    val schedules: List<SoundSchedule> = emptyList(),
    val customSounds: List<CustomSound> = emptyList(),
    val settings: Map<String, Any?>? = null,
    val csatTimerSettings: Map<String, Any?>? = null
)

data class ExportResult(
    val success: Boolean,
    val uriMapping: Map<String, String> = emptyMap()
)

object BackupHelper {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    // 화면 위치/네비게이션 구조 변경 시 충돌이나 잘못된 초기 화면 이동을 유발할 수 있는 비이식성·임시 상태 키 목록
    private val DEPRECATED_OR_TRANSIENT_APP_KEYS = setOf(
        "active_tab_index",
        "last_tab_index",
        "selected_tab",
        "start_tab",
        "settings_selected_category",
        "mobile_settings_detail_category",
        "pending_settings_scroll_index",
        "isSidebarExpanded",
        "last_selected_group_id",
        "last_selected_group_timestamp",
        "google_play_premium_entitled",
        "google_play_premium_purchase_token"
    )

    private val PORTABLE_CSAT_TIMER_KEYS = setOf(
        "customConfig",
        "bookmarks",
        "bookmarkFolders",
        "activeBookmarkFolderId",
        "themePref",
        "bellVolume",
        "englishVolume",
        "keepScreenOn",
        "mainBellBlurAnim",
        "prepBellBlurAnim",
        "scheduledStartHm",
        "scheduledStartActive",
        "examHallSettings",
        "examHallEnabled"
    )

    /**
     * 앱 설정 맵에서 화면 위치·임시 네비게이션에 종속된 키를 제거하고 값 타입/범위를 안전하게 정규화합니다.
     */
    fun normalizeAppSettings(
        raw: Map<String, Any?>?,
        includeDeveloperSettings: Boolean = true
    ): Map<String, Any?>? {
        if (raw == null) return null
        val out = linkedMapOf<String, Any?>()
        raw.forEach { (key, value) ->
            if (value == null) return@forEach
            if (key in DEPRECATED_OR_TRANSIENT_APP_KEYS ||
                key.startsWith("dev_quick_nav_") ||
                key.startsWith("nav_screen_")
            ) {
                return@forEach
            }
            val normalizedValue: Any? = when (key) {
                "themeMode" -> (value as? Number)?.toInt()?.coerceIn(0, 2)
                "defaultVolume" -> (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
                "ambientIntensity" -> (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0.1f, 2.0f)
                "ambientColorPalette" -> (value as? Number)?.toInt()?.coerceIn(0, 12)
                "rememberGroupTimeoutMinutes" -> (value as? Number)?.toInt()?.coerceIn(0, 1440)
                "test_group_position_mode" -> (value as? String)?.uppercase(Locale.ROOT)
                    ?.takeIf { it == "TOP" || it == "BOTTOM" } ?: "BOTTOM"
                "audio_stream_usage_mode" -> (value as? String)?.takeIf { it.isNotBlank() }
                "backupExportPath" -> (value as? String)?.takeIf { it.isNotBlank() }
                "all_services_expanded_categories" -> (value as? String)?.let {
                    com.example.ui.screens.ServiceCategoryId.normalizeExpandedEncoded(it)
                }
                else -> value
            }
            if (normalizedValue != null) {
                out[key] = normalizedValue
            }
        }
        if (!includeDeveloperSettings) {
            out["developer_mode_enabled"] = false
            out["test_group_position_mode"] = "BOTTOM"
            out["dev_disable_live_notifications"] = false
            out["playback_logging_active"] = false
        }
        return out
    }

    /**
     * 타종/스톱워치 설정(csat_timer_custom_settings_v2)을 화면 변경 및 기기 이동에 안전하게 정규화합니다.
     * - 기기별 SAF 퍼미션에 묶인 englishAudioUri/Name은 제외
     * - examHallEnabled boolean 키와 examHallSettings JSON의 enabled 상태를 일관되게 동기화
     */
    fun normalizeCsatTimerSettings(raw: Map<String, Any?>?): Map<String, Any?>? {
        if (raw == null) return null
        val out = linkedMapOf<String, Any?>()
        raw.forEach { (key, value) ->
            if (value == null || key !in PORTABLE_CSAT_TIMER_KEYS) return@forEach
            val normalizedValue: Any? = when (key) {
                "bellVolume", "englishVolume" ->
                    (value as? Number)?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f)
                "keepScreenOn", "mainBellBlurAnim", "prepBellBlurAnim", "scheduledStartActive", "examHallEnabled" ->
                    when (value) {
                        is Boolean -> value
                        is String -> value.toBooleanStrictOrNull()
                        else -> null
                    }
                "themePref" ->
                    (value as? String)?.lowercase(Locale.ROOT)
                        ?.takeIf { it in setOf("auto", "light", "dark", "sepia") } ?: "auto"
                "scheduledStartHm" ->
                    (value as? String)?.takeIf { it.matches(Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$")) }
                else -> value as? String
            }
            if (normalizedValue != null) {
                out[key] = normalizedValue
            }
        }

        // examHallEnabled 키가 누락된 구버전 데이터에서도 examHallSettings JSON의 enabled 값을 복구 동기화
        if (!out.containsKey("examHallEnabled")) {
            val rawEhJson = out["examHallSettings"] as? String
            if (!rawEhJson.isNullOrBlank()) {
                val parsedEnabled = runCatching {
                    com.google.gson.JsonParser.parseString(rawEhJson)
                        .asJsonObject
                        .get("enabled")
                        ?.asBoolean
                }.getOrNull()
                if (parsedEnabled != null) {
                    out["examHallEnabled"] = parsedEnabled
                }
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun normalizeScheduleReservationType(sched: SoundSchedule): SoundSchedule {
        val raw = (sched.reservationType as? String)?.trim()?.uppercase(Locale.ROOT)
        val safeType = when {
            raw.isNullOrEmpty() -> "NONE"
            raw == "BELL" || raw == "SOUND" || raw == "NONE" -> raw
            else -> "NONE"
        }
        val rawBellConfigJson = (sched.bellSequenceConfigJson as? String)?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedBellConfigJson = if (rawBellConfigJson != null) {
            runCatching {
                val parsed = gson.fromJson(
                    rawBellConfigJson,
                    com.example.ui.screens.timer.CsatSequenceConfig::class.java
                )
                val valid = com.example.ui.screens.timer.CsatSequenceEngine.validateConfig(parsed)
                gson.toJson(valid)
            }.getOrNull() ?: rawBellConfigJson
        } else {
            null
        }
        val normalizedStartNodeId = (sched.bellStartNodeId as? String)?.trim()?.takeIf {
            it.isNotEmpty() && it in com.example.ui.screens.timer.CsatEmbeddedData.CUE_NODE_BY_ID
        }
        return sched.copy(
            reservationType = safeType,
            bellSequenceConfigJson = normalizedBellConfigJson,
            bellStartNodeId = normalizedStartNodeId
        )
    }

    private fun safeNormalizeBackupData(data: BackupData?): BackupData? {
        if (data == null) return null
        val normalizedSchedules = data.schedules.orEmpty().map { sched ->
            normalizeScheduleReservationType(sched)
        }
        return BackupData(
            version = data.version.coerceAtLeast(1),
            groups = data.groups.orEmpty(),
            schedules = normalizedSchedules,
            customSounds = data.customSounds.orEmpty(),
            settings = normalizeAppSettings(data.settings, includeDeveloperSettings = true),
            csatTimerSettings = normalizeCsatTimerSettings(data.csatTimerSettings)
        )
    }

    private fun isZipFile(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            return uri.path?.lowercase(Locale.getDefault())?.endsWith(".zip") == true
        }
        
        val mimeType = context.contentResolver.getType(uri)
        if (mimeType == "application/zip" || mimeType == "application/x-zip-compressed") return true
        
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        val name = cursor.getString(nameIndex)
                        if (name != null && name.lowercase(Locale.getDefault()).endsWith(".zip")) {
                            return true
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        
        // Fallback for some content providers that don't give mime or name but path exists
        if (uri.path?.lowercase(Locale.getDefault())?.endsWith(".zip") == true) return true
        
        return false
    }

    private fun isMediaUri(uriStr: String?): Boolean {
        if (uriStr.isNullOrEmpty()) return false
        return uriStr.startsWith("content:") || uriStr.startsWith("file:") || uriStr.startsWith("/")
    }

    private fun getImageExtension(context: Context, uriStr: String): String {
        try {
            val uri = Uri.parse(uriStr)
            val type = context.contentResolver.getType(uri)
            if (type != null) {
                val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
                if (!ext.isNullOrEmpty()) return ext.lowercase(Locale.getDefault())
            }
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1) {
                        val displayName = cursor.getString(nameIdx)
                        if (displayName != null && displayName.contains(".")) {
                            return displayName.substringAfterLast(".").lowercase(Locale.getDefault())
                        }
                    }
                }
            }
            val path = uri.path
            if (path != null && path.contains(".")) {
                val ext = path.substringAfterLast(".").lowercase(Locale.getDefault())
                if (ext.length in 2..4) return ext
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return "jpg"
    }

    suspend fun exportData(
        context: Context,
        groups: List<SoundGroup>,
        schedules: List<SoundSchedule>,
        customSounds: List<CustomSound>,
        customUriStr: String? = null,
        settingsMap: Map<String, *>? = null,
        csatTimerSettingsMap: Map<String, *>? = null,
        includeDeveloperSettings: Boolean = false,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): ExportResult {
        return exportBackupSelective(
            context = context,
            groups = groups,
            schedules = schedules,
            customSounds = customSounds,
            customUriStr = customUriStr,
            settingsMap = settingsMap,
            csatTimerSettingsMap = csatTimerSettingsMap,
            includeDeveloperSettings = includeDeveloperSettings,
            onProgress = onProgress
        )
    }

    suspend fun exportBackupSelective(
        context: Context,
        groups: List<SoundGroup>,
        schedules: List<SoundSchedule>,
        customSounds: List<CustomSound>,
        customUriStr: String? = null,
        settingsMap: Map<String, *>? = null,
        csatTimerSettingsMap: Map<String, *>? = null,
        includeDeveloperSettings: Boolean = false,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): ExportResult = withContext(Dispatchers.IO) {
        val uriMapping = mutableMapOf<String, String>()
        try {
            if (groups.isNotEmpty() || schedules.isNotEmpty() || customSounds.isNotEmpty()) {
                onProgress?.invoke(
                    context.tr(
                        "백업 항목 구성 완료 (예약 ${schedules.size}개, 그룹 ${groups.size}개, 음원 ${customSounds.size}개)",
                        "Backup prepared (${schedules.size} schedules, ${groups.size} groups, ${customSounds.size} sounds)"
                    ),
                    0.15f
                )
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())

            @Suppress("UNCHECKED_CAST")
            val filteredSettings = normalizeAppSettings(
                raw = settingsMap as? Map<String, Any?>,
                includeDeveloperSettings = includeDeveloperSettings
            )
            @Suppress("UNCHECKED_CAST")
            val normalizedCsatSettings = normalizeCsatTimerSettings(
                raw = csatTimerSettingsMap as? Map<String, Any?>
            )

            val normalizedExportSchedules = schedules.map { normalizeScheduleReservationType(it) }
            val backupData = BackupData(
                version = 2,
                groups = groups,
                schedules = normalizedExportSchedules,
                customSounds = customSounds,
                settings = filteredSettings,
                csatTimerSettings = normalizedCsatSettings
            )
            val jsonString = gson.toJson(backupData)

            val hasCustomSoundsToExport = customSounds.any { !it.isBuiltIn }
            val hasImagesToExport = groups.any { isMediaUri(it.imageUri) } || schedules.any { isMediaUri(it.imageUri) }
            val isZipNeeded = true // 백업 파일은 단일 ZIP 파일 형태로 내보냅니다.

            val (fileName, mimeType) = if (isZipNeeded) {
                "SoundAlarmBackup_$timestamp.zip" to "application/zip"
            } else {
                "SoundAlarmBackup_$timestamp.json" to "application/json"
            }

            var outputStream: java.io.OutputStream? = null
            if (!customUriStr.isNullOrEmpty()) {
                try {
                    val treeUri = Uri.parse(customUriStr)
                    val dir = DocumentFile.fromTreeUri(context, treeUri)
                    val newFile = dir?.createFile(mimeType, fileName)
                    if (newFile != null) {
                        outputStream = context.contentResolver.openOutputStream(newFile.uri)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            if (outputStream == null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val contentValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }
                    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                        ?: return@withContext ExportResult(false)
                    outputStream = context.contentResolver.openOutputStream(uri)
                        ?: return@withContext ExportResult(false)
                } else {
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (!downloadsDir.exists()) downloadsDir.mkdirs()
                    val file = File(downloadsDir, fileName)
                    try {
                        outputStream = java.io.FileOutputStream(file)
                    } catch (e: Exception) {
                        return@withContext ExportResult(false)
                    }
                }
            }

            if (isZipNeeded) {
                onProgress?.invoke(context.tr("백업 아카이브 작성 중...", "Creating backup archive..."), 0.55f)
                outputStream?.use { os ->
                    java.util.zip.ZipOutputStream(os).use { zos ->
                        // 1. Prepare updated custom sounds with correct filenames for ZIP
                        val usedNames = mutableSetOf<String>()
                        val titleToFilenameMap = mutableMapOf<String, String>()
                        val updatedCustomSounds = customSounds.map { sound ->
                            if (!sound.isBuiltIn) {
                                var cleanName = sound.name
                                if (!cleanName.contains(".")) {
                                    val uri = try { Uri.parse(sound.uriPath) } catch (e: Exception) { null }
                                    val mimeType = uri?.let { context.contentResolver.getType(it) }
                                    val ext = mimeType?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                                    if (ext != null) cleanName += ".$ext"
                                }
                                cleanName = cleanName.substringAfterLast('/')
                                
                                var finalName = cleanName
                                var count = 1
                                val nameWithoutExt = finalName.substringBeforeLast(".", finalName)
                                val ext = if (finalName.contains(".")) "." + finalName.substringAfterLast(".") else ""
                                while (usedNames.contains(finalName)) {
                                    finalName = "${nameWithoutExt}_$count$ext"
                                    count++
                                }
                                usedNames.add(finalName)
                                
                                uriMapping[sound.uriPath] = finalName
                                titleToFilenameMap[sound.name] = finalName
                                titleToFilenameMap[sound.uriPath] = finalName
                                titleToFilenameMap[sound.uriPath.substringAfterLast('/')] = finalName
                                sound.copy(uriPath = finalName)
                            } else {
                                sound
                            }
                        }

                        // 2. Prepare Group Images & Schedule Images for ZIP
                        val groupImageFileMap = mutableMapOf<Long, Pair<String, String>>() // groupId -> (originalUri, zipEntryName)
                        val updatedGroups = groups.map { group ->
                            if (isMediaUri(group.imageUri)) {
                                val ext = getImageExtension(context, group.imageUri!!)
                                val entryName = "group_img_${group.id}_${System.currentTimeMillis()}.$ext"
                                groupImageFileMap[group.id] = Pair(group.imageUri!!, entryName)
                                group.copy(imageUri = entryName)
                            } else {
                                group
                            }
                        }

                        val scheduleImageFileMap = mutableMapOf<Long, Pair<String, String>>() // scheduleId -> (originalUri, zipEntryName)
                        val updatedSchedules = normalizedExportSchedules.map { sched ->
                            val mappedSoundUri = uriMapping[sched.soundUri]
                                ?: titleToFilenameMap[sched.soundUri]
                                ?: titleToFilenameMap[sched.soundTitle]
                                ?: titleToFilenameMap[sched.soundUri?.substringAfterLast('/')]
                                ?: sched.soundUri
                            val normalizedTracks = sched.soundTracks.map { tr ->
                                val trMapped = uriMapping[tr.soundUri]
                                    ?: titleToFilenameMap[tr.soundUri]
                                    ?: titleToFilenameMap[tr.soundTitle]
                                    ?: titleToFilenameMap[tr.soundUri.substringAfterLast('/')]
                                    ?: tr.soundUri
                                tr.copy(soundUri = trMapped)
                            }

                            if (isMediaUri(sched.imageUri)) {
                                val ext = getImageExtension(context, sched.imageUri!!)
                                val entryName = "schedule_img_${sched.id}_${System.currentTimeMillis()}.$ext"
                                scheduleImageFileMap[sched.id] = Pair(sched.imageUri!!, entryName)
                                sched.copy(
                                    soundUri = mappedSoundUri,
                                    soundTracks = normalizedTracks,
                                    imageUri = entryName,
                                    reservationType = sched.normalizedReservationType()
                                )
                            } else {
                                sched.copy(
                                    soundUri = mappedSoundUri,
                                    soundTracks = normalizedTracks,
                                    reservationType = sched.normalizedReservationType()
                                )
                            }
                        }

                        // 3. Write separate JSON entries inside ZIP: alarms_backup.json, settings_backup.json, and backup.json for backward compatibility
                        val alarmsData = BackupData(
                            groups = updatedGroups,
                            schedules = updatedSchedules,
                            customSounds = updatedCustomSounds,
                            settings = null
                        )
                        val alarmsJsonString = gson.toJson(alarmsData)
                        val alarmsEntry = java.util.zip.ZipEntry("alarms_backup.json")
                        zos.putNextEntry(alarmsEntry)
                        zos.write(alarmsJsonString.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()

                        if (filteredSettings != null || normalizedCsatSettings != null) {
                            val settingsData = BackupData(
                                version = 2,
                                groups = emptyList(),
                                schedules = emptyList(),
                                customSounds = emptyList(),
                                settings = filteredSettings,
                                csatTimerSettings = normalizedCsatSettings
                            )
                            val settingsJsonString = gson.toJson(settingsData)
                            val settingsEntry = java.util.zip.ZipEntry("settings_backup.json")
                            zos.putNextEntry(settingsEntry)
                            zos.write(settingsJsonString.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                        }

                        val legacyBackupData = BackupData(
                            version = 2,
                            groups = updatedGroups,
                            schedules = updatedSchedules,
                            customSounds = updatedCustomSounds,
                            settings = filteredSettings,
                            csatTimerSettings = normalizedCsatSettings
                        )
                        val legacyJsonString = gson.toJson(legacyBackupData)
                        val legacyEntry = java.util.zip.ZipEntry("backup.json")
                        zos.putNextEntry(legacyEntry)
                        zos.write(legacyJsonString.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()

                        // 4. Write custom audio files directly into ZIP without creating duplicate local copies
                        val nonBuiltInList = customSounds.filter { !it.isBuiltIn }
                        val totalSounds = nonBuiltInList.size
                        val writtenZipEntries = HashSet<String>()
                        nonBuiltInList.forEachIndexed { index, sound ->
                            onProgress?.invoke(
                                context.tr(
                                    "음원 파일 패킹 (${index + 1}/$totalSounds): ${sound.name}",
                                    "Packing audio (${index + 1}/$totalSounds): ${sound.name}"
                                ),
                                0.60f + 0.20f * ((index + 1).toFloat() / totalSounds.coerceAtLeast(1))
                            )
                            val updatedSound = updatedCustomSounds.find { it.id == sound.id } ?: sound
                            val entryName = updatedSound.uriPath
                            if (!writtenZipEntries.add(entryName)) return@forEachIndexed

                            val managedFile = AppStorageManager.resolveManagedAudioFile(context, sound.uriPath)
                            val directSourceFile = when {
                                managedFile != null && managedFile.exists() && managedFile.isFile -> managedFile
                                sound.uriPath.startsWith("/") -> File(sound.uriPath).takeIf { it.exists() && it.isFile }
                                sound.uriPath.startsWith("file://") -> runCatching {
                                    Uri.parse(sound.uriPath).path?.let { File(it) }
                                }.getOrNull()?.takeIf { it.exists() && it.isFile }
                                else -> null
                            }

                            if (directSourceFile != null) {
                                try {
                                    val soundEntry = java.util.zip.ZipEntry(entryName)
                                    zos.putNextEntry(soundEntry)
                                    java.io.BufferedInputStream(java.io.FileInputStream(directSourceFile), 16 * 1024).use { bis ->
                                        bis.copyTo(zos, 16 * 1024)
                                    }
                                    zos.closeEntry()
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            } else {
                                try {
                                    val uri = Uri.parse(sound.uriPath)
                                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                                        val soundEntry = java.util.zip.ZipEntry(entryName)
                                        zos.putNextEntry(soundEntry)
                                        java.io.BufferedInputStream(inputStream, 16 * 1024).use { bis ->
                                            bis.copyTo(zos, 16 * 1024)
                                        }
                                        zos.closeEntry()
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                        }

                        // 5. Write Group and Schedule Image files
                        var imageIndex = 0
                        val totalImages = groupImageFileMap.size + scheduleImageFileMap.size
                        val allImageEntries = groupImageFileMap.values + scheduleImageFileMap.values

                        allImageEntries.forEach { (originalUriStr, zipEntryName) ->
                            imageIndex++
                            onProgress?.invoke(
                                context.tr(
                                    "이미지 파일 패킹 ($imageIndex/$totalImages): $zipEntryName",
                                    "Packing image ($imageIndex/$totalImages): $zipEntryName"
                                ),
                                0.80f + 0.15f * (imageIndex.toFloat() / totalImages.coerceAtLeast(1))
                            )
                            try {
                                val uri = Uri.parse(originalUriStr)
                                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                                    val imgEntry = java.util.zip.ZipEntry(zipEntryName)
                                    zos.putNextEntry(imgEntry)
                                    inputStream.copyTo(zos)
                                    zos.closeEntry()
                                } ?: run {
                                    val file = File(originalUriStr)
                                    if (file.exists() && file.isFile) {
                                        val imgEntry = java.util.zip.ZipEntry(zipEntryName)
                                        zos.putNextEntry(imgEntry)
                                        java.io.FileInputStream(file).use { fis -> fis.copyTo(zos) }
                                        zos.closeEntry()
                                    }
                                }
                            } catch (e: Exception) {
                                e.printStackTrace()
                            }
                        }
                    }
                }
            } else {
                outputStream?.use {
                    OutputStreamWriter(it).use { writer ->
                        writer.write(jsonString)
                    }
                }
            }
            onProgress?.invoke(context.tr("백업 완료!", "Backup complete!"), 1.0f)
            ExportResult(true, uriMapping)
        } catch (e: Exception) {
            e.printStackTrace()
            ExportResult(false)
        }
    }

    suspend fun peekBackupData(
        context: Context,
        uri: Uri
    ): BackupData? = withContext(Dispatchers.IO) {
        try {
            val openStream: () -> java.io.InputStream? = {
                if (uri.scheme == "file") {
                    java.io.FileInputStream(java.io.File(uri.path!!))
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }
            if (isZipFile(context, uri)) {
                var alarmData: BackupData? = null
                var settingsData: BackupData? = null
                var legacyData: BackupData? = null

                openStream()?.use { inputStream ->
                    java.util.zip.ZipInputStream(inputStream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val rawName = entry.name
                                if (!rawName.startsWith("__MACOSX") && !rawName.contains("/.")) {
                                    val cleanFileName = File(rawName).name
                                    val type = object : TypeToken<BackupData>() {}.type
                                    if (cleanFileName == "alarms_backup.json" || cleanFileName == "alarms.json") {
                                        try { 
                                            val baos = java.io.ByteArrayOutputStream()
                                            zis.copyTo(baos)
                                            alarmData = gson.fromJson<BackupData>(baos.toString("UTF-8"), type) 
                                        } catch (e: Exception) {}
                                    } else if (cleanFileName == "settings_backup.json" || cleanFileName == "settings.json") {
                                        try { 
                                            val baos = java.io.ByteArrayOutputStream()
                                            zis.copyTo(baos)
                                            settingsData = gson.fromJson<BackupData>(baos.toString("UTF-8"), type) 
                                        } catch (e: Exception) {}
                                    } else if (cleanFileName == "backup.json") {
                                        try { 
                                            val baos = java.io.ByteArrayOutputStream()
                                            zis.copyTo(baos)
                                            legacyData = gson.fromJson<BackupData>(baos.toString("UTF-8"), type) 
                                        } catch (e: Exception) {}
                                    }
                                }
                            }
                            try { zis.closeEntry() } catch (e: Exception) {}
                            entry = zis.nextEntry
                        }
                    }
                }
                val safeAlarm = safeNormalizeBackupData(alarmData)
                val safeSettings = safeNormalizeBackupData(settingsData)
                val safeLegacy = safeNormalizeBackupData(legacyData)
                val mergedGroups = if (!safeAlarm?.groups.isNullOrEmpty()) safeAlarm!!.groups else (safeLegacy?.groups ?: emptyList())
                val mergedSchedules = if (!safeAlarm?.schedules.isNullOrEmpty()) safeAlarm!!.schedules else (safeLegacy?.schedules ?: emptyList())
                val mergedCustomSounds = if (!safeAlarm?.customSounds.isNullOrEmpty()) safeAlarm!!.customSounds else (safeLegacy?.customSounds ?: emptyList())
                val mergedSettings = safeSettings?.settings ?: safeAlarm?.settings ?: safeLegacy?.settings
                val mergedCsatSettings = safeSettings?.csatTimerSettings ?: safeAlarm?.csatTimerSettings ?: safeLegacy?.csatTimerSettings

                if (safeAlarm != null || safeSettings != null || safeLegacy != null) {
                    return@withContext BackupData(
                        version = maxOf(safeAlarm?.version ?: 1, safeSettings?.version ?: 1, safeLegacy?.version ?: 1),
                        groups = mergedGroups,
                        schedules = mergedSchedules,
                        customSounds = mergedCustomSounds,
                        settings = mergedSettings,
                        csatTimerSettings = mergedCsatSettings
                    )
                }
            } else {
                val type = object : TypeToken<BackupData>() {}.type
                return@withContext openStream()?.use { inputStream ->
                    val baos = java.io.ByteArrayOutputStream()
                    inputStream.copyTo(baos)
                    safeNormalizeBackupData(gson.fromJson<BackupData>(baos.toString("UTF-8"), type))
                }
            }
        } catch (e: Exception) {}
        null
    }

    suspend fun importData(
        context: Context,
        uri: Uri,
        selectedAlarms: List<SoundSchedule>? = null,
        selectedGroups: List<SoundGroup>? = null,
        selectedSounds: List<CustomSound>? = null,
        skipInvalidReferences: Boolean = true,
        onProgress: (suspend (statusText: String, progressFraction: Float?) -> Unit)? = null
    ): BackupData? = withContext(Dispatchers.IO) {
        try {
            onProgress?.invoke(context.tr("백업 파일 분석 중...", "Analyzing backup file..."), 0.05f)
            
            val openStream: () -> java.io.InputStream? = {
                if (uri.scheme == "file") {
                    java.io.FileInputStream(java.io.File(uri.path!!))
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }

            if (isZipFile(context, uri)) {
                var alarmData: BackupData? = null
                var settingsData: BackupData? = null
                var legacyData: BackupData? = null

                val zipEntries = mutableSetOf<String>()
                val soundTargetDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "SoundAlarmSounds")
                val imageTargetDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SoundAlarmImages")
                if (!soundTargetDir.exists()) soundTargetDir.mkdirs()
                if (!imageTargetDir.exists()) imageTargetDir.mkdirs()

                // 1단계: Zip 엔트리 스캔 및 JSON 파싱
                onProgress?.invoke(context.tr("1/3 백업 압축 파일 스캔 및 JSON 분석...", "1/3 Scanning backup archive & parsing JSON..."), 0.10f)
                openStream()?.use { inputStream ->
                    java.util.zip.ZipInputStream(inputStream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val rawName = entry.name
                                if (!rawName.startsWith("__MACOSX") && !rawName.contains("/.")) {
                                    val cleanFileName = File(rawName).name
                                    zipEntries.add(cleanFileName)
                                    zipEntries.add(rawName)
                                    val type = object : TypeToken<BackupData>() {}.type
                                    if (cleanFileName == "alarms_backup.json" || cleanFileName == "alarms.json") {
                                        try {
                                            val baos = java.io.ByteArrayOutputStream()
                                            zis.copyTo(baos)
                                            val jsonStr = baos.toString("UTF-8")
                                            alarmData = gson.fromJson<BackupData>(jsonStr, type)
                                        } catch (e: Exception) {
                                            e.printStackTrace()
                                            onProgress?.invoke(
                                                context.tr(
                                                    "[오류] 예약 JSON 데이터 파싱 실패: ${e.localizedMessage}",
                                                    "[Error] Failed to parse schedules JSON: ${e.localizedMessage}"
                                                ),
                                                0.12f
                                            )
                                        }
                                    } else if (cleanFileName == "settings_backup.json" || cleanFileName == "settings.json") {
                                        try {
                                            val baos = java.io.ByteArrayOutputStream()
                                            zis.copyTo(baos)
                                            val jsonStr = baos.toString("UTF-8")
                                            settingsData = gson.fromJson<BackupData>(jsonStr, type)
                                        } catch (e: Exception) {
                                            e.printStackTrace()
                                            onProgress?.invoke(
                                                context.tr(
                                                    "[오류] 설정 JSON 데이터 파싱 실패: ${e.localizedMessage}",
                                                    "[Error] Failed to parse settings JSON: ${e.localizedMessage}"
                                                ),
                                                0.14f
                                            )
                                        }
                                    } else if (cleanFileName == "backup.json") {
                                        try {
                                            val baos = java.io.ByteArrayOutputStream()
                                            zis.copyTo(baos)
                                            val jsonStr = baos.toString("UTF-8")
                                            legacyData = gson.fromJson<BackupData>(jsonStr, type)
                                        } catch (e: Exception) {
                                            e.printStackTrace()
                                        }
                                    }
                                }
                            }
                            try { zis.closeEntry() } catch (e: Exception) {}
                            entry = zis.nextEntry
                        }
                    }
                }

                val safeAlarm = safeNormalizeBackupData(alarmData)
                val safeSettings = safeNormalizeBackupData(settingsData)
                val safeLegacy = safeNormalizeBackupData(legacyData)
                val mergedGroups = if (!safeAlarm?.groups.isNullOrEmpty()) safeAlarm!!.groups else (safeLegacy?.groups ?: emptyList())
                val mergedSchedules = if (!safeAlarm?.schedules.isNullOrEmpty()) safeAlarm!!.schedules else (safeLegacy?.schedules ?: emptyList())
                val mergedCustomSounds = if (!safeAlarm?.customSounds.isNullOrEmpty()) safeAlarm!!.customSounds else (safeLegacy?.customSounds ?: emptyList())
                val mergedSettings = safeSettings?.settings ?: safeAlarm?.settings ?: safeLegacy?.settings
                val mergedCsatSettings = safeSettings?.csatTimerSettings ?: safeAlarm?.csatTimerSettings ?: safeLegacy?.csatTimerSettings

                val rawBackupData = if (safeAlarm != null || safeSettings != null || safeLegacy != null) {
                    BackupData(
                        version = maxOf(safeAlarm?.version ?: 1, safeSettings?.version ?: 1, safeLegacy?.version ?: 1),
                        groups = mergedGroups,
                        schedules = mergedSchedules,
                        customSounds = mergedCustomSounds,
                        settings = mergedSettings,
                        csatTimerSettings = mergedCsatSettings
                    )
                } else null

                if (rawBackupData == null) return@withContext null

                // 2단계: 사전 참조 무결성 검사 (Pre-Validation Phase)
                onProgress?.invoke(
                    context.tr(
                        "2/3 참조 무결성 검사 중 (설정, 예약, 그룹, 음원 데이터)...",
                        "2/3 Validating references (settings, schedules, groups, audio)..."
                    ),
                    0.20f
                )

                // (1) 음원 파일 참조 무결성
                val validCustomSounds = mutableListOf<CustomSound>()
                val validSoundFileNames = mutableSetOf<String>()

                rawBackupData.customSounds.forEach { sound ->
                    if (sound.isBuiltIn) {
                        validCustomSounds.add(sound)
                    } else {
                        val cleanName = File(sound.uriPath).name
                        val existsInZip = zipEntries.contains(cleanName) || zipEntries.contains(sound.uriPath)
                        val existsLocally = File(sound.uriPath).exists() || File(soundTargetDir, cleanName).exists()

                        if (existsInZip || existsLocally) {
                            validCustomSounds.add(sound)
                            validSoundFileNames.add(cleanName)
                            validSoundFileNames.add(sound.uriPath)
                        } else {
                            val errorLog = context.tr(
                                "[경고] 유효하지 않은 음원 참조: '${sound.name}' (${cleanName}) 파일을 백업에서 찾을 수 없어 건너뜁니다.",
                                "[Warning] Missing audio file '${sound.name}' ($cleanName) in backup; skipping."
                            )
                            onProgress?.invoke(errorLog, 0.22f)
                            if (!skipInvalidReferences) {
                                validCustomSounds.add(sound)
                            }
                        }
                    }
                }

                // (2) 그룹 참조 무결성
                val validGroups = mutableListOf<SoundGroup>()
                val validGroupIds = mutableSetOf<Long>()

                rawBackupData.groups.forEach { group ->
                    validGroups.add(group)
                    validGroupIds.add(group.id)
                }

                // (3) 알람 (SoundSchedule) 참조 무결성 및 구버전 백업 reservationType(null/빈값 -> "NONE") 정규화
                val validSchedules = mutableListOf<SoundSchedule>()
                rawBackupData.schedules.forEach { sched ->
                    var updatedSched = normalizeScheduleReservationType(sched)

                    // 그룹 참조 검사
                    if (sched.groupId != null && !validGroupIds.contains(sched.groupId)) {
                        val logMsg = context.tr(
                            "[경고] 예약 '${sched.title}'의 그룹 참조(ID: ${sched.groupId})가 존재하지 않아 그룹 미소속으로 처리합니다.",
                            "[Warning] Missing group (ID: ${sched.groupId}) for '${sched.title}'; moving to Ungrouped."
                        )
                        onProgress?.invoke(logMsg, 0.25f)
                        if (skipInvalidReferences) {
                            updatedSched = updatedSched.copy(groupId = null)
                        }
                    }

                    // 음원 참조 검사
                    if (!sched.soundUri.isNullOrEmpty()) {
                        val soundUri = sched.soundUri!!
                        val cleanSoundName = File(soundUri).name
                        val isBuiltIn = soundUri.startsWith("android.resource://") ||
                            soundUri.startsWith("content://media/internal/") ||
                            soundUri.startsWith("asset:///") ||
                            soundUri.startsWith("builtin_")
                        val existsInCustomList = validCustomSounds.any { it.uriPath == soundUri || File(it.uriPath).name == cleanSoundName }
                        val existsInZip = zipEntries.contains(cleanSoundName) || zipEntries.contains(soundUri)
                        val existsLocally = File(soundUri).exists() || File(soundTargetDir, cleanSoundName).exists()

                        if (!isBuiltIn && !existsInCustomList && !existsInZip && !existsLocally) {
                            val logMsg = context.tr(
                                "[경고] 예약 '${sched.title}'의 음원 참조 (${cleanSoundName})를 찾을 수 없어 기본 음원으로 대체합니다.",
                                "[Warning] Missing audio (${cleanSoundName}) for '${sched.title}'; falling back to default chime."
                            )
                            onProgress?.invoke(logMsg, 0.28f)
                            if (skipInvalidReferences) {
                                updatedSched = updatedSched.copy(soundUri = "builtin_chime", soundTitle = "기본 알람음")
                            }
                        }
                    }

                    validSchedules.add(updatedSched)
                }

                // (4) 설정 (Settings) 검사
                val validSettings = rawBackupData.settings
                if (validSettings != null) {
                    onProgress?.invoke(
                        context.tr(
                            "설정 데이터 구조 및 참조 무결성 검증 완료 (${validSettings.size}개 항목)",
                            "Validated settings data (${validSettings.size} items)"
                        ),
                        0.32f
                    )
                }

                onProgress?.invoke(
                    context.tr(
                        "사전 검사 완료: 유효 예약 ${validSchedules.size}개, 그룹 ${validGroups.size}개, 음원 ${validCustomSounds.size}개",
                        "Validation complete: ${validSchedules.size} schedules, ${validGroups.size} groups, ${validCustomSounds.size} sounds"
                    ),
                    0.35f
                )

                // 3단계: 미디어 파일 추출 및 복원
                onProgress?.invoke(context.tr("3/3 미디어 파일 추출 및 데이터 적용 중...", "3/3 Extracting media & applying data..."), 0.40f)

                val verifiedBackupData = BackupData(
                    version = rawBackupData.version,
                    groups = validGroups,
                    schedules = validSchedules,
                    customSounds = validCustomSounds,
                    settings = validSettings,
                    csatTimerSettings = rawBackupData.csatTimerSettings
                )

                openStream()?.use { inputStream ->
                    java.util.zip.ZipInputStream(inputStream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val rawName = entry.name
                                if (!rawName.startsWith("__MACOSX") && !rawName.contains("/.")) {
                                    val cleanFileName = File(rawName).name
                                    if (cleanFileName.startsWith("group_img_") || cleanFileName.startsWith("schedule_img_") || cleanFileName.endsWith(".jpg") || cleanFileName.endsWith(".png") || cleanFileName.endsWith(".jpeg") || cleanFileName.endsWith(".webp") || cleanFileName.endsWith(".gif")) {
                                        val isSelectedMedia = selectedGroups?.any { it.imageUri == cleanFileName } == true || selectedAlarms?.any { it.imageUri == cleanFileName } == true
                                        if (selectedGroups == null && selectedAlarms == null || isSelectedMedia) {
                                            try {
                                                val file = File(imageTargetDir, cleanFileName)
                                                java.io.BufferedOutputStream(java.io.FileOutputStream(file), 16 * 1024).use { bos ->
                                                    zis.copyTo(bos, 16 * 1024)
                                                }
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                            }
                                        }
                                    } else if (cleanFileName.isNotEmpty() && !cleanFileName.endsWith(".json")) {
                                        val isSelectedSound = selectedSounds?.any { it.uriPath == cleanFileName || File(it.uriPath).name == cleanFileName } == true || selectedAlarms?.any { it.soundUri == cleanFileName || File(it.soundUri ?: "").name == cleanFileName } == true || validSoundFileNames.contains(cleanFileName)
                                        if (selectedSounds == null && selectedAlarms == null || isSelectedSound) {
                                            try {
                                                val file = File(soundTargetDir, cleanFileName)
                                                java.io.BufferedOutputStream(java.io.FileOutputStream(file), 16 * 1024).use { bos ->
                                                    zis.copyTo(bos, 16 * 1024)
                                                }
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                            }
                                        }
                                    }
                                }
                            }
                            try { zis.closeEntry() } catch (e: Exception) {}
                            entry = zis.nextEntry
                        }
                    }
                }

                // 4단계: URI 경로 매핑 및 최종 BackupData 빌드 (관리 음원은 이식성이 높은 상대 파일명으로 정규화)
                val soundUriMap = mutableMapOf<String, String>()

                val restoredCustomSounds = verifiedBackupData.customSounds.map { sound ->
                    if (!sound.isBuiltIn) {
                        val cleanName = File(sound.uriPath).name
                        val sFile = File(soundTargetDir, cleanName)
                        if (sFile.exists()) {
                            soundUriMap[sound.uriPath] = cleanName
                            soundUriMap[cleanName] = cleanName
                            sound.copy(uriPath = cleanName)
                        } else {
                            sound
                        }
                    } else {
                        sound
                    }
                }

                val restoredGroups = verifiedBackupData.groups.map { group ->
                    if (!group.imageUri.isNullOrEmpty()) {
                        val cleanName = File(group.imageUri!!).name
                        val imgFile = File(imageTargetDir, cleanName)
                        if (imgFile.exists()) {
                            group.copy(imageUri = Uri.fromFile(imgFile).toString())
                        } else {
                            group
                        }
                    } else group
                }

                val restoredSchedules = verifiedBackupData.schedules.map { sched ->
                    var updatedSoundUri = sched.soundUri
                    if (!sched.soundUri.isNullOrEmpty()) {
                        val cleanSoundName = File(sched.soundUri).name
                        if (soundUriMap.containsKey(sched.soundUri)) {
                            updatedSoundUri = soundUriMap[sched.soundUri]!!
                        } else if (soundUriMap.containsKey(cleanSoundName)) {
                            updatedSoundUri = soundUriMap[cleanSoundName]!!
                        } else {
                            val sFile = File(soundTargetDir, cleanSoundName)
                            if (sFile.exists()) {
                                updatedSoundUri = cleanSoundName
                            }
                        }
                    }

                    val updatedTracks = sched.soundTracks.map { track ->
                        val cleanTrackName = File(track.soundUri).name
                        val mappedTrackUri = soundUriMap[track.soundUri]
                            ?: soundUriMap[cleanTrackName]
                            ?: if (File(soundTargetDir, cleanTrackName).exists()) cleanTrackName else track.soundUri
                        track.copy(soundUri = mappedTrackUri)
                    }

                    var updatedImageUri = sched.imageUri
                    if (!sched.imageUri.isNullOrEmpty()) {
                        val cleanImgName = File(sched.imageUri!!).name
                        val imgFile = File(imageTargetDir, cleanImgName)
                        if (imgFile.exists()) {
                            updatedImageUri = Uri.fromFile(imgFile).toString()
                        }
                    }

                    sched.copy(
                        soundUri = updatedSoundUri,
                        soundTracks = updatedTracks,
                        imageUri = updatedImageUri
                    )
                }

                BackupData(
                    version = verifiedBackupData.version,
                    groups = restoredGroups,
                    schedules = restoredSchedules,
                    customSounds = restoredCustomSounds,
                    settings = verifiedBackupData.settings,
                    csatTimerSettings = verifiedBackupData.csatTimerSettings
                )
            } else {
                openStream()?.use { inputStream ->
                    InputStreamReader(inputStream).use { reader ->
                        val type = object : TypeToken<BackupData>() {}.type
                        safeNormalizeBackupData(gson.fromJson<BackupData>(reader, type))
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            onProgress?.invoke(
                context.tr(
                    "[오류] 복원 처리 중 예외 발생: ${e.localizedMessage}",
                    "[Error] Restore exception: ${e.localizedMessage}"
                ),
                0f
            )
            null
        }
    }
}

