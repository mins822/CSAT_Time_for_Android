package com.example.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * 앱 전용 미디어(음원/이미지) 파일 저장소 통합 관리자.
 *
 * 핵심 책임:
 * 1. 사용자가 목록에서 음원을 삭제할 때 앱 관리 저장소의 실제 물리 파일을 즉시 삭제 (다른 항목과 공유 중일 때만 보존).
 * 2. 음원 추가 시 1-pass 스트리밍 SHA-256 해시 중복 검사로 동일 파일의 물리적 중복 복사 방지.
 * 3. 그룹/예약 삭제·이미지 교체 시 참조되지 않는 로컬 이미지 파일 즉시 삭제.
 * 4. 앱 관리 디렉터리 내부 경로인지 canonicalPath로 엄격 검증하여 내장/에셋/외부 공용 파일 오삭제 방지.
 * 5. 미참조 고아 파일·임시 파일 정리 및 저장공간 현황 집계.
 */
object AppStorageManager {
    const val MANAGED_AUDIO_DIR_NAME = "SoundAlarmSounds"
    const val MANAGED_IMAGE_DIR_NAME = "SoundAlarmImages"
    private const val COPY_BUFFER_SIZE = 16 * 1024
    private const val TEMP_FILE_SUFFIX = ".tmp_import"

    data class ImportAudioResult(
        val storedPath: String,
        val file: File?,
        val byteSize: Long,
        val reusedExisting: Boolean
    )

    data class DeleteAudioResult(
        val deletedPhysicalFile: Boolean,
        val freedBytes: Long,
        val keptBecauseShared: Boolean,
        val releasedPersistablePermission: Boolean,
        val resolvedPath: String?
    )

    data class DeleteImageResult(
        val deletedPhysicalFile: Boolean,
        val freedBytes: Long,
        val keptBecauseShared: Boolean,
        val resolvedPath: String?
    )

    data class CleanupResult(
        val deletedFileCount: Int,
        val freedBytes: Long
    )

    data class ManagedStorageSnapshot(
        val audioFileCount: Int = 0,
        val audioBytes: Long = 0L,
        val imageFileCount: Int = 0,
        val imageBytes: Long = 0L,
        val logFileCount: Int = 0,
        val logBytes: Long = 0L,
        val databaseBytes: Long = 0L,
        val orphanedFileCount: Int = 0,
        val orphanedBytes: Long = 0L
    ) {
        val totalManagedBytes: Long
            get() = audioBytes + imageBytes + logBytes + databaseBytes
    }

    fun getManagedAudioDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        return File(base, MANAGED_AUDIO_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getManagedImageDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
        return File(base, MANAGED_IMAGE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun isBuiltInOrAssetPath(uriOrPath: String?): Boolean {
        if (uriOrPath.isNullOrBlank()) return true
        val trimmed = uriOrPath.trim()
        return trimmed.startsWith("builtin_") ||
            trimmed.startsWith("asset:///") ||
            trimmed.startsWith("file:///android_asset/") ||
            trimmed.startsWith("android.resource://") ||
            trimmed.startsWith("content://media/internal/") ||
            trimmed == "system_test_group_tag"
    }

    /**
     * 주어진 파일이 [parentDir] 내부에 엄격히 위치하는지 canonicalPath 기반으로 검증합니다.
     * 디렉터리 탈출(`../`) 및 외부 파일 오삭제를 원천 차단합니다.
     */
    fun isStrictlyInsideDir(file: File, parentDir: File): Boolean {
        return try {
            val parentCanonical = parentDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
            val fileCanonical = file.canonicalPath
            fileCanonical.startsWith(parentCanonical)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 음원 경로/URI가 앱 관리 음원 디렉터리(`SoundAlarmSounds`) 내 실제 파일이라면 그 [File]을 반환합니다.
     * 내장/에셋/외부 공용 파일이나 디렉터리 외부 경로는 항상 `null`을 반환합니다.
     */
    fun resolveManagedAudioFile(context: Context, uriOrPath: String?): File? {
        if (uriOrPath.isNullOrBlank() || isBuiltInOrAssetPath(uriOrPath)) return null
        val audioDir = getManagedAudioDir(context)
        return resolveManagedFileInDir(uriOrPath, audioDir)
    }

    /**
     * 이미지 경로/URI가 앱 관리 이미지 디렉터리(`SoundAlarmImages`) 내 실제 파일이라면 그 [File]을 반환합니다.
     */
    fun resolveManagedImageFile(context: Context, uriOrPath: String?): File? {
        if (uriOrPath.isNullOrBlank() || isBuiltInOrAssetPath(uriOrPath)) return null
        val imageDir = getManagedImageDir(context)
        return resolveManagedFileInDir(uriOrPath, imageDir)
    }

    private fun resolveManagedFileInDir(uriOrPath: String, managedDir: File): File? {
        val trimmed = uriOrPath.trim()
        if (trimmed.startsWith("content://") || trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return null
        }

        val candidate: File? = when {
            trimmed.startsWith("file://") -> {
                val parsedPath = runCatching { Uri.parse(trimmed).path }.getOrNull()
                    ?: trimmed.removePrefix("file://")
                if (parsedPath.isNotBlank()) File(parsedPath) else null
            }
            trimmed.startsWith("/") -> File(trimmed)
            else -> File(managedDir, trimmed)
        }

        if (candidate != null && isStrictlyInsideDir(candidate, managedDir)) {
            return candidate
        }

        // 이전 기기/백업 경로가 절대경로였지만 파일명이 현재 앱 관리 디렉터리에 존재하는 경우 대응
        if (candidate != null && (trimmed.contains(managedDir.name))) {
            val fallback = File(managedDir, candidate.name)
            if (isStrictlyInsideDir(fallback, managedDir)) {
                return fallback
            }
        }

        return null
    }

    /**
     * 두 음원 경로 문자열이 동일한 대상(같은 관리 파일 또는 같은 URI)을 가리키는지 비교합니다.
     * 상대경로(`foo.mp3`), `file://.../SoundAlarmSounds/foo.mp3`, 절대경로를 동일 대상으로 정규화합니다.
     */
    fun normalizeAudioIdentity(context: Context, uriOrPath: String?): String? {
        if (uriOrPath.isNullOrBlank()) return null
        val trimmed = uriOrPath.trim()
        val managedFile = resolveManagedAudioFile(context, trimmed)
        if (managedFile != null) {
            return runCatching { "managed_audio:${managedFile.canonicalPath}" }
                .getOrElse { "managed_audio:${managedFile.name}" }
        }
        return trimmed
    }

    fun isSameAudioTarget(context: Context, pathA: String?, pathB: String?): Boolean {
        val normA = normalizeAudioIdentity(context, pathA) ?: return false
        val normB = normalizeAudioIdentity(context, pathB) ?: return false
        return normA == normB
    }

    fun normalizeImageIdentity(context: Context, uriOrPath: String?): String? {
        if (uriOrPath.isNullOrBlank()) return null
        val trimmed = uriOrPath.trim()
        val managedFile = resolveManagedImageFile(context, trimmed)
        if (managedFile != null) {
            return runCatching { "managed_image:${managedFile.canonicalPath}" }
                .getOrElse { "managed_image:${managedFile.name}" }
        }
        return trimmed
    }

    /**
     * 사용자 선택 음원을 앱 관리 디렉터리(`SoundAlarmSounds`)로 안전하게 가져옵니다.
     * - 이미 앱 관리 디렉터리에 존재하는 파일이면 불필요한 재복사를 생략합니다.
     * - 1-pass 스트리밍 복사 + SHA-256 해시 계산으로 동일 바이트 내용의 기존 관리 파일이 있으면 재사용합니다.
     * - 결과 경로는 이식성이 높은 상대 파일명(`example.mp3`)으로 정규화합니다.
     */
    fun importAudioToManagedStorage(
        context: Context,
        displayName: String,
        uriPath: String
    ): ImportAudioResult {
        val startMs = android.os.SystemClock.elapsedRealtime()
        val targetDir = getManagedAudioDir(context)
        if (isBuiltInOrAssetPath(uriPath)) {
            return ImportAudioResult(storedPath = uriPath, file = null, byteSize = 0L, reusedExisting = true)
        }

        // 이미 앱 관리 디렉터리 내부 파일이면 그대로 정규화된 파일명 반환
        val existingManaged = resolveManagedAudioFile(context, uriPath)
        if (existingManaged != null && existingManaged.exists() && existingManaged.isFile) {
            val res = ImportAudioResult(
                storedPath = existingManaged.name,
                file = existingManaged,
                byteSize = existingManaged.length(),
                reusedExisting = true
            )
            com.example.alarm.ActivityLogTracker.logFileIo(
                context,
                "FILE_IO_AUDIO_IMPORT_REUSE",
                "기존 관리 음원 재사용: ${existingManaged.name} (${com.example.alarm.ActivityLogTracker.formatBytes(res.byteSize)}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
            )
            return res
        }

        val sanitizedBaseAndExt = resolveCleanFileName(context, displayName, uriPath)
        val tempFile = File(targetDir, ".import_${System.nanoTime()}$TEMP_FILE_SUFFIX")

        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            var copied = false

            val inputStream = openAudioInputStream(context, uriPath)
            if (inputStream != null) {
                BufferedInputStream(inputStream, COPY_BUFFER_SIZE).use { bis ->
                    BufferedOutputStream(FileOutputStream(tempFile), COPY_BUFFER_SIZE).use { bos ->
                        val buffer = ByteArray(COPY_BUFFER_SIZE)
                        while (true) {
                            val read = bis.read(buffer)
                            if (read <= 0) break
                            digest.update(buffer, 0, read)
                            bos.write(buffer, 0, read)
                            totalBytes += read
                        }
                        bos.flush()
                        copied = totalBytes > 0L
                    }
                }
            }

            if (!copied || !tempFile.exists()) {
                tempFile.delete()
                return ImportAudioResult(storedPath = uriPath, file = null, byteSize = 0L, reusedExisting = false)
            }

            val incomingHash = digest.digest()

            // 동일 크기 + 동일 SHA-256 파일이 이미 관리 폴더에 있으면 중복 저장 방지
            val duplicate = findDuplicateManagedFile(targetDir, tempFile, totalBytes, incomingHash)
            if (duplicate != null) {
                tempFile.delete()
                com.example.alarm.ActivityLogTracker.logFileIo(
                    context,
                    "FILE_IO_AUDIO_IMPORT_DEDUP",
                    "동일 해시 음원 중복 방지 재사용: ${duplicate.name} (${com.example.alarm.ActivityLogTracker.formatBytes(duplicate.length())}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                )
                return ImportAudioResult(
                    storedPath = duplicate.name,
                    file = duplicate,
                    byteSize = duplicate.length(),
                    reusedExisting = true
                )
            }

            val destFile = allocateUniqueFile(targetDir, sanitizedBaseAndExt.first, sanitizedBaseAndExt.second)
            val moved = tempFile.renameTo(destFile) || run {
                FileInputStream(tempFile).use { fis ->
                    FileOutputStream(destFile).use { fos ->
                        fis.copyTo(fos, COPY_BUFFER_SIZE)
                    }
                }
                tempFile.delete()
                destFile.exists()
            }

            if (moved && destFile.exists()) {
                com.example.alarm.ActivityLogTracker.logFileIo(
                    context,
                    "FILE_IO_AUDIO_IMPORT_WRITE",
                    "음원 파일 복사 저장 완료: ${destFile.name} (${com.example.alarm.ActivityLogTracker.formatBytes(destFile.length())}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                )
                ImportAudioResult(
                    storedPath = destFile.name,
                    file = destFile,
                    byteSize = destFile.length(),
                    reusedExisting = false
                )
            } else {
                tempFile.delete()
                com.example.alarm.ActivityLogTracker.logFileIo(
                    context,
                    "FILE_IO_AUDIO_IMPORT_FAILED",
                    "음원 파일 이동/복사 실패: $displayName (${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                )
                ImportAudioResult(storedPath = uriPath, file = null, byteSize = 0L, reusedExisting = false)
            }
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            com.example.alarm.ActivityLogTracker.logFileIo(
                context,
                "FILE_IO_AUDIO_IMPORT_ERROR",
                "음원 파일 가져오기 예외: $displayName (${e.javaClass.simpleName}: ${e.message})"
            )
            ImportAudioResult(storedPath = uriPath, file = null, byteSize = 0L, reusedExisting = false)
        }
    }

    /**
     * 사용자가 음원을 삭제할 때 호출됩니다.
     * 남은 [CustomSound] 레코드 중 동일 물리 파일을 참조하는 항목이 없다면 즉시 디스크에서 삭제합니다.
     */
    fun deleteManagedAudioIfUnreferenced(
        context: Context,
        targetUriPath: String,
        remainingCustomSoundPaths: Collection<String>,
        remainingScheduleAudioPaths: Collection<String> = emptyList()
    ): DeleteAudioResult {
        if (isBuiltInOrAssetPath(targetUriPath)) {
            return DeleteAudioResult(
                deletedPhysicalFile = false,
                freedBytes = 0L,
                keptBecauseShared = false,
                releasedPersistablePermission = false,
                resolvedPath = null
            )
        }

        val targetId = normalizeAudioIdentity(context, targetUriPath)
        val isStillReferencedBySound = targetId != null && remainingCustomSoundPaths.any {
            normalizeAudioIdentity(context, it) == targetId
        }
        if (isStillReferencedBySound) {
            return DeleteAudioResult(
                deletedPhysicalFile = false,
                freedBytes = 0L,
                keptBecauseShared = true,
                releasedPersistablePermission = false,
                resolvedPath = resolveManagedAudioFile(context, targetUriPath)?.absolutePath
            )
        }

        var deleted = false
        var freedBytes = 0L
        var resolvedPath: String? = null

        val managedFile = resolveManagedAudioFile(context, targetUriPath)
        if (managedFile != null) {
            resolvedPath = managedFile.absolutePath
            if (managedFile.exists() && managedFile.isFile) {
                val size = managedFile.length()
                deleted = runCatching { managedFile.delete() }.getOrDefault(false)
                if (deleted) {
                    freedBytes = size
                }
            }
        }

        var releasedPermission = false
        if (targetUriPath.startsWith("content://")) {
            val stillUsedInSchedule = targetId != null && remainingScheduleAudioPaths.any {
                normalizeAudioIdentity(context, it) == targetId
            }
            if (!stillUsedInSchedule) {
                releasedPermission = runCatching {
                    val uri = Uri.parse(targetUriPath)
                    context.contentResolver.releasePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    true
                }.getOrDefault(false)
            }
        }

        return DeleteAudioResult(
            deletedPhysicalFile = deleted,
            freedBytes = freedBytes,
            keptBecauseShared = false,
            releasedPersistablePermission = releasedPermission,
            resolvedPath = resolvedPath
        ).also { res ->
            com.example.alarm.ActivityLogTracker.logFileIo(
                context,
                "FILE_IO_AUDIO_DELETE",
                "음원 파일 삭제 결과: deleted=${res.deletedPhysicalFile}, freed=${com.example.alarm.ActivityLogTracker.formatBytes(res.freedBytes)}, target=${resolvedPath?.substringAfterLast(File.separatorChar) ?: targetUriPath}"
            )
        }
    }

    /**
     * 그룹/예약 삭제 또는 이미지 교체 시 더 이상 참조되지 않는 로컬 이미지를 즉시 삭제합니다.
     */
    fun deleteManagedImageIfUnreferenced(
        context: Context,
        targetImageUri: String?,
        remainingImageUris: Collection<String?>
    ): DeleteImageResult {
        if (targetImageUri.isNullOrBlank() || isBuiltInOrAssetPath(targetImageUri)) {
            return DeleteImageResult(false, 0L, false, null)
        }

        val managedFile = resolveManagedImageFile(context, targetImageUri)
            ?: return DeleteImageResult(false, 0L, false, null)

        val targetId = normalizeImageIdentity(context, targetImageUri)
        val stillReferenced = targetId != null && remainingImageUris.any {
            !it.isNullOrBlank() && normalizeImageIdentity(context, it) == targetId
        }
        if (stillReferenced) {
            return DeleteImageResult(false, 0L, true, managedFile.absolutePath)
        }

        if (!managedFile.exists() || !managedFile.isFile) {
            return DeleteImageResult(false, 0L, false, managedFile.absolutePath)
        }

        val size = managedFile.length()
        val deleted = runCatching { managedFile.delete() }.getOrDefault(false)
        return DeleteImageResult(
            deletedPhysicalFile = deleted,
            freedBytes = if (deleted) size else 0L,
            keptBecauseShared = false,
            resolvedPath = managedFile.absolutePath
        )
    }

    /**
     * 현재 앱이 관리하는 음원·이미지·로그·DB 저장공간 및 정리 가능한 고아 파일 크기를 집계합니다.
     */
    fun inspectManagedStorage(
        context: Context,
        referencedAudioPaths: Collection<String>,
        referencedImagePaths: Collection<String?>
    ): ManagedStorageSnapshot {
        val startMs = android.os.SystemClock.elapsedRealtime()
        val audioDir = getManagedAudioDir(context)
        val imageDir = getManagedImageDir(context)
        val logDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)

        val refAudioCanonicals = referencedAudioPaths
            .mapNotNull { resolveManagedAudioFile(context, it)?.let { f -> runCatching { f.canonicalPath }.getOrNull() } }
            .toHashSet()
        val refImageCanonicals = referencedImagePaths
            .mapNotNull { resolveManagedImageFile(context, it)?.let { f -> runCatching { f.canonicalPath }.getOrNull() } }
            .toHashSet()

        var audioCount = 0
        var audioBytes = 0L
        var orphanCount = 0
        var orphanBytes = 0L

        audioDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val len = file.length()
            val canonical = runCatching { file.canonicalPath }.getOrNull()
            val isTemp = file.name.endsWith(TEMP_FILE_SUFFIX)
            val isOrphan = isTemp || (canonical != null && canonical !in refAudioCanonicals)
            if (isOrphan) {
                orphanCount++
                orphanBytes += len
            } else {
                audioCount++
                audioBytes += len
            }
        }

        var imageCount = 0
        var imageBytes = 0L
        imageDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val len = file.length()
            val canonical = runCatching { file.canonicalPath }.getOrNull()
            val isTemp = file.name.endsWith(TEMP_FILE_SUFFIX)
            val isOrphan = isTemp || (canonical != null && canonical !in refImageCanonicals)
            if (isOrphan) {
                orphanCount++
                orphanBytes += len
            } else {
                imageCount++
                imageBytes += len
            }
        }

        var logCount = 0
        var logBytes = 0L
        logDir?.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("AlarmPlaybackLogs")) {
                logCount++
                logBytes += file.length()
            }
        }

        val dbFile = context.getDatabasePath("media_sound_alarm_db")
        val dbBytes = listOf(
            dbFile,
            File("${dbFile.path}-wal"),
            File("${dbFile.path}-shm")
        ).sumOf { if (it.exists() && it.isFile) it.length() else 0L }

        return ManagedStorageSnapshot(
            audioFileCount = audioCount,
            audioBytes = audioBytes,
            imageFileCount = imageCount,
            imageBytes = imageBytes,
            logFileCount = logCount,
            logBytes = logBytes,
            databaseBytes = dbBytes,
            orphanedFileCount = orphanCount,
            orphanedBytes = orphanBytes
        ).also { snap ->
            com.example.alarm.ActivityLogTracker.logFileIo(
                context,
                "FILE_IO_STORAGE_SCAN",
                "저장공간 스캔 완료 (${android.os.SystemClock.elapsedRealtime() - startMs}ms): " +
                    "음원 ${snap.audioFileCount}개(${com.example.alarm.ActivityLogTracker.formatBytes(snap.audioBytes)}), " +
                    "이미지 ${snap.imageFileCount}개(${com.example.alarm.ActivityLogTracker.formatBytes(snap.imageBytes)}), " +
                    "DB ${com.example.alarm.ActivityLogTracker.formatBytes(snap.databaseBytes)}, " +
                    "로그 ${snap.logFileCount}개(${com.example.alarm.ActivityLogTracker.formatBytes(snap.logBytes)}), " +
                    "고아 ${snap.orphanedFileCount}개(${com.example.alarm.ActivityLogTracker.formatBytes(snap.orphanedBytes)})"
            )
        }
    }

    /**
     * 어떤 DB 레코드(음원·그룹·예약)에서도 참조하지 않는 앱 관리 고아 파일과 임시 파일을 안전하게 삭제합니다.
     * [minAgeMs]가 0보다 크면 방금 생성 중인 파일과의 경합을 피하기 위해 지정 시간 이상 경과한 파일만 삭제합니다.
     */
    fun cleanupOrphanedFiles(
        context: Context,
        referencedAudioPaths: Collection<String>,
        referencedImagePaths: Collection<String?>,
        minAgeMs: Long = 0L
    ): CleanupResult {
        val now = System.currentTimeMillis()
        val audioDir = getManagedAudioDir(context)
        val imageDir = getManagedImageDir(context)

        val refAudioCanonicals = referencedAudioPaths
            .mapNotNull { resolveManagedAudioFile(context, it)?.let { f -> runCatching { f.canonicalPath }.getOrNull() } }
            .toHashSet()
        val refImageCanonicals = referencedImagePaths
            .mapNotNull { resolveManagedImageFile(context, it)?.let { f -> runCatching { f.canonicalPath }.getOrNull() } }
            .toHashSet()

        var deletedCount = 0
        var freedBytes = 0L

        fun sweepDir(dir: File, keepCanonicals: Set<String>) {
            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                if (!isStrictlyInsideDir(file, dir)) return@forEach
                val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
                val isTemp = file.name.endsWith(TEMP_FILE_SUFFIX)
                val isOrphan = isTemp || canonical !in keepCanonicals
                if (!isOrphan) return@forEach
                if (minAgeMs > 0L && (now - file.lastModified()) < minAgeMs) return@forEach

                val len = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    deletedCount++
                    freedBytes += len
                }
            }
        }

        sweepDir(audioDir, refAudioCanonicals)
        sweepDir(imageDir, refImageCanonicals)

        return CleanupResult(deletedFileCount = deletedCount, freedBytes = freedBytes)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.2f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    private fun openAudioInputStream(context: Context, uriPath: String) = when {
        uriPath.startsWith("content://") || uriPath.startsWith("file://") ->
            context.contentResolver.openInputStream(Uri.parse(uriPath))
        uriPath.startsWith("/") -> {
            val f = File(uriPath)
            if (f.exists() && f.isFile) FileInputStream(f) else null
        }
        else -> null
    }

    private fun resolveCleanFileName(context: Context, displayName: String, uriPath: String): Pair<String, String> {
        val rawName = displayName.trim().ifBlank { "sound_${System.currentTimeMillis()}" }
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
        val dotIndex = rawName.lastIndexOf('.')
        var baseName = if (dotIndex > 0) rawName.substring(0, dotIndex) else rawName
        var extension = if (dotIndex > 0 && dotIndex < rawName.length - 1) rawName.substring(dotIndex) else ""

        if (extension.isEmpty() || extension.length < 2) {
            val mimeType = if (uriPath.startsWith("content://")) {
                runCatching { context.contentResolver.getType(Uri.parse(uriPath)) }.getOrNull()
            } else null
            if (mimeType != null) {
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                if (!ext.isNullOrBlank()) {
                    extension = ".$ext"
                }
            }
        }

        if (baseName.isBlank()) {
            baseName = "sound_${System.currentTimeMillis()}"
        }
        return baseName to extension
    }

    private fun allocateUniqueFile(dir: File, baseName: String, extension: String): File {
        var candidate = File(dir, "$baseName$extension")
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "${baseName}_$index$extension")
            index++
        }
        return candidate
    }

    private fun findDuplicateManagedFile(
        dir: File,
        excludeFile: File,
        targetSize: Long,
        targetSha256: ByteArray
    ): File? {
        val excludeCanonical = runCatching { excludeFile.canonicalPath }.getOrNull()
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            if (file.name.endsWith(TEMP_FILE_SUFFIX)) return@forEach
            if (file.length() != targetSize) return@forEach
            val canonical = runCatching { file.canonicalPath }.getOrNull()
            if (canonical != null && canonical == excludeCanonical) return@forEach

            val fileHash = computeSha256(file) ?: return@forEach
            if (fileHash.contentEquals(targetSha256)) {
                return file
            }
        }
        return null
    }

    private fun computeSha256(file: File): ByteArray? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            BufferedInputStream(FileInputStream(file), COPY_BUFFER_SIZE).use { bis ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val read = bis.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest()
        } catch (_: Exception) {
            null
        }
    }
}
