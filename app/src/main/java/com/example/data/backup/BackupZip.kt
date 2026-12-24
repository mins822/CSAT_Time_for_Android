package com.example.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 백업 ZIP/JSON 압축 입출력, 스트리밍 SHA-256 해시, 다중 인코딩·폴더 래핑·단독 JSON 호환 리더.
 */
object BackupZip {
    private const val BUFFER_SIZE = 16 * 1024
    private const val INCOMING_CACHE_DIR = "backup_incoming"
    private const val READ_TMP_DIR = "backup_read_tmp"
    private const val STALE_CACHE_MAX_AGE_MS = 2L * 60L * 60L * 1000L // 2시간
    const val ARCHIVE_PREFIX = "CSATTime_Backup_"
    const val ARCHIVE_EXT = ".zip"

    private val CANDIDATE_ZIP_CHARSETS: List<Charset> by lazy {
        buildList {
            add(StandardCharsets.UTF_8)
            runCatching { Charset.forName("MS949") }.getOrNull()?.let { add(it) }
            runCatching { Charset.forName("EUC-KR") }.getOrNull()?.let {
                if (it !in this) add(it)
            }
            add(StandardCharsets.ISO_8859_1)
        }
    }

    fun buildArchiveFileName(now: Date = Date()): String =
        "${ARCHIVE_PREFIX}${JsonDataCodec.nowFileTimestampKst(now)}${ARCHIVE_EXT}"

    fun ByteArray.toHexLower(): String {
        val hexChars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }

    fun sha256OfBytes(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()

    fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file), BUFFER_SIZE).use { bis ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = bis.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexLower()
    }

    fun writeHashedEntry(
        zos: ZipOutputStream,
        entryName: String,
        bytes: ByteArray
    ): Pair<String, Long> {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
        return sha256OfBytes(bytes) to bytes.size.toLong()
    }

    fun streamHashedEntry(
        zos: ZipOutputStream,
        entryName: String,
        inputStream: InputStream
    ): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        zos.putNextEntry(ZipEntry(entryName))
        val buffer = ByteArray(BUFFER_SIZE)
        BufferedInputStream(inputStream, BUFFER_SIZE).use { bis ->
            DigestInputStream(bis, digest).use { dis ->
                while (true) {
                    val read = dis.read(buffer)
                    if (read <= 0) break
                    zos.write(buffer, 0, read)
                    total += read
                }
            }
        }
        zos.closeEntry()
        return digest.digest().toHexLower() to total
    }

    fun isSafeEntryName(rawName: String): Boolean {
        val normalized = rawName.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) return false
        if (normalized.startsWith("__MACOSX")) return false
        if (normalized.contains("/.")) return false
        val segments = normalized.split('/')
        return segments.none { it == ".." || it.isEmpty() }
    }

    fun sanitizeFileName(rawName: String, fallback: String = "audio_file"): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.replace(Regex("[/\\\\:*?\"<>|\\x00-\\x1F]"), "_")
        return cleaned.ifBlank { fallback }
    }

    fun splitFileName(fileName: String): Pair<String, String> {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0 && dot < fileName.length - 1) {
            fileName.substring(0, dot) to fileName.substring(dot)
        } else {
            fileName to ""
        }
    }

    fun allocateUniqueEntryFileName(usedNames: MutableSet<String>, rawFileName: String): String {
        val clean = sanitizeFileName(rawFileName)
        val (base, ext) = splitFileName(clean)
        var candidate = clean
        var index = 1
        while (!usedNames.add(candidate.lowercase(Locale.ROOT))) {
            candidate = "${base}_$index$ext"
            index++
        }
        return candidate
    }

    fun allocateUniqueDiskFile(dir: File, rawFileName: String): File {
        val clean = sanitizeFileName(rawFileName)
        val (base, ext) = splitFileName(clean)
        var candidate = File(dir, clean)
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$index$ext")
            index++
        }
        return candidate
    }

    fun isZipMagic(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 4) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                val read = fis.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    (header[2] == 0x03.toByte() || header[2] == 0x05.toByte() || header[2] == 0x07.toByte())
            }
        }.getOrDefault(false)
    }

    /**
     * 외부 파일 선택기 / 카카오톡 / 파일 관리자(`content://`)로부터 전달된 백업 URI를
     * 읽기 권한이 살아 있는 즉시 앱 캐시(`cacheDir/backup_incoming`)로 복사해 안정적인 `file://` URI로 변환합니다.
     * - 미리보기(`peek`)와 실제 복원(`restore`) 사이에 일회성 URI 권한이 만료되는 문제를 원천 방지합니다.
     */
    fun stageIncomingUri(context: Context, uri: Uri): Uri {
        val startMs = android.os.SystemClock.elapsedRealtime()
        if (uri == Uri.EMPTY) return uri
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val f = File(uri.path!!)
            if (f.exists() && f.isFile) {
                com.example.alarm.ActivityLogTracker.logBackup(
                    context,
                    "BACKUP_STAGE_LOCAL_FILE",
                    "로컬 백업 파일 직접 사용: ${f.name} (${com.example.alarm.ActivityLogTracker.formatBytes(f.length())})"
                )
                return uri
            }
        }
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val incomingDir = File(context.cacheDir, INCOMING_CACHE_DIR).apply { mkdirs() }
        pruneStaleCacheFiles(incomingDir)
        pruneStaleCacheFiles(File(context.cacheDir, READ_TMP_DIR))

        val displayName = queryDisplayName(context, uri)
        val safeSuffix = sanitizeFileName(displayName ?: "incoming_backup.bin", fallback = "incoming_backup.bin")
        val targetFile = File(incomingDir, "in_${System.nanoTime()}_$safeSuffix")

        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BufferedOutputStream(FileOutputStream(targetFile), BUFFER_SIZE).use { output ->
                    input.copyTo(output, BUFFER_SIZE)
                    output.flush()
                }
                targetFile.exists() && targetFile.length() > 0L
            } ?: false
        }.getOrDefault(false)

        return if (copied) {
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_STAGE_COPIED",
                "외부 백업 URI 캐시 스테이징 완료: ${displayName ?: safeSuffix} (${com.example.alarm.ActivityLogTracker.formatBytes(targetFile.length())}, scheme=${uri.scheme}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
            )
            Uri.fromFile(targetFile)
        } else {
            runCatching { targetFile.delete() }
            com.example.alarm.ActivityLogTracker.logBackup(
                context,
                "BACKUP_STAGE_FAILED",
                "외부 백업 URI 스테이징 실패(원본 URI 유지): ${displayName ?: uri.lastPathSegment} (scheme=${uri.scheme}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
            )
            uri
        }
    }

    /**
     * 복원 완료/취소 후 `stageIncomingUri`가 생성한 임시 캐시 파일이면 정리합니다.
     */
    fun releaseStagedIncomingUri(context: Context, uri: Uri?) {
        if (uri == null || uri.scheme != "file" || uri.path.isNullOrBlank()) return
        val incomingDir = File(context.cacheDir, INCOMING_CACHE_DIR)
        val target = File(uri.path!!)
        runCatching {
            val dirCanon = incomingDir.canonicalPath.trimEnd(File.separatorChar) + File.separator
            if (target.exists() && target.canonicalPath.startsWith(dirCanon)) {
                target.delete()
            }
        }
    }

    private fun pruneStaleCacheFiles(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - STALE_CACHE_MAX_AGE_MS
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() in 1 until cutoff) {
                runCatching { f.delete() }
            }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            val fromCursor = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                }
            }.getOrNull()
            if (!fromCursor.isNullOrBlank()) return fromCursor
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    /**
     * 중앙 디렉터리 기반 랜덤 액세스 ZIP 핸들.
     * - UTF-8 / MS949(CP949) / EUC-KR / ISO-8859-1 엔트리명 인코딩 자동 폴백
     * - 압축 해제 후 폴더째 재압축된 ZIP의 루트 프리픽스(`folder/manifest.json` 등) 자동 정규화
     * - 단독 `.json` 백업 파일 입력 시 가상 ZIP 핸들로 자동 변환
     */
    class ArchiveHandle private constructor(
        val zipFile: ZipFile,
        private val tempFilesToDelete: List<File>
    ) : Closeable {
        private val rawEntryMap: Map<String, ZipEntry>
        private val logicalToRawNameMap: Map<String, String>
        private val lowerLogicalToLogicalMap: Map<String, String>
        val rootPrefix: String

        init {
            val rawMap = linkedMapOf<String, ZipEntry>()
            val entries = zipFile.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (!e.isDirectory && isSafeEntryName(e.name)) {
                    val norm = e.name.replace('\\', '/').trimStart('/')
                    if (norm !in rawMap) {
                        rawMap[norm] = e
                    }
                }
            }
            rawEntryMap = rawMap
            rootPrefix = detectCommonArchiveRootPrefix(rawMap.keys)

            val logToRaw = linkedMapOf<String, String>()
            val lowerMap = linkedMapOf<String, String>()
            rawMap.keys.forEach { rawNorm ->
                val logical = if (rootPrefix.isNotEmpty() && rawNorm.startsWith(rootPrefix)) {
                    rawNorm.removePrefix(rootPrefix).trimStart('/')
                } else {
                    rawNorm
                }
                if (logical.isNotBlank() && logical !in logToRaw) {
                    logToRaw[logical] = rawNorm
                    val lower = logical.lowercase(Locale.ROOT)
                    if (lower !in lowerMap) {
                        lowerMap[lower] = logical
                    }
                }
            }
            logicalToRawNameMap = logToRaw
            lowerLogicalToLogicalMap = lowerMap
        }

        val entryNames: Set<String>
            get() = logicalToRawNameMap.keys

        private fun resolveZipEntry(path: String): ZipEntry? {
            val norm = path.replace('\\', '/').trimStart('/')
            val rawKey = logicalToRawNameMap[norm]
                ?: lowerLogicalToLogicalMap[norm.lowercase(Locale.ROOT)]?.let { logicalToRawNameMap[it] }
                ?: norm
            return rawEntryMap[rawKey] ?: zipFile.getEntry(rawKey) ?: zipFile.getEntry(path)
        }

        fun hasEntry(path: String): Boolean = resolveZipEntry(path) != null

        fun getEntrySize(path: String): Long =
            runCatching { resolveZipEntry(path)?.size?.coerceAtLeast(0L) ?: 0L }.getOrDefault(0L)

        fun readEntryBytes(path: String): ByteArray? {
            val entry = resolveZipEntry(path) ?: return null
            return runCatching {
                zipFile.getInputStream(entry).use { it.readBytes() }
            }.getOrNull()
        }

        fun copyEntryToFileAndHash(path: String, target: File): Pair<String, Long>? {
            val entry = resolveZipEntry(path) ?: return null
            target.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            return runCatching {
                zipFile.getInputStream(entry).use { input ->
                    BufferedInputStream(input, BUFFER_SIZE).use { bis ->
                        FileOutputStream(target).use { fos ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            while (true) {
                                val read = bis.read(buffer)
                                if (read <= 0) break
                                digest.update(buffer, 0, read)
                                fos.write(buffer, 0, read)
                                total += read
                            }
                            fos.flush()
                        }
                    }
                }
                digest.digest().toHexLower() to total
            }.onFailure {
                runCatching { target.delete() }
            }.getOrNull()
        }

        fun computeEntryHash(path: String): Pair<String, Long>? {
            val entry = resolveZipEntry(path) ?: return null
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            return runCatching {
                zipFile.getInputStream(entry).use { input ->
                    BufferedInputStream(input, BUFFER_SIZE).use { bis ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val read = bis.read(buffer)
                            if (read <= 0) break
                            digest.update(buffer, 0, read)
                            total += read
                        }
                    }
                }
                digest.digest().toHexLower() to total
            }.getOrNull()
        }

        override fun close() {
            runCatching { zipFile.close() }
            tempFilesToDelete.forEach { f ->
                runCatching { if (f.exists()) f.delete() }
            }
        }

        companion object {
            private val ROOT_MARKER_FILES = setOf(
                "manifest.json",
                "audio_list.json",
                "alarms_backup.json",
                "alarms.json",
                "settings_backup.json",
                "settings.json",
                "backup.json"
            )

            internal fun detectCommonArchiveRootPrefix(rawKeys: Set<String>): String {
                if (rawKeys.isEmpty()) return ""
                val hasRootMarker = rawKeys.any { key ->
                    val lower = key.lowercase(Locale.ROOT)
                    lower in ROOT_MARKER_FILES ||
                        lower.startsWith("domains/") ||
                        lower.startsWith("data/") ||
                        lower.startsWith("files/audio/")
                }
                if (hasRootMarker) return ""

                for (key in rawKeys) {
                    val lower = key.lowercase(Locale.ROOT)
                    for (marker in ROOT_MARKER_FILES) {
                        val suffix = "/$marker"
                        if (lower.endsWith(suffix)) {
                            return key.substring(0, key.length - marker.length)
                        }
                    }
                    val domainsIdx = lower.indexOf("/domains/")
                    if (domainsIdx > 0) {
                        return key.substring(0, domainsIdx + 1)
                    }
                    val dataIdx = lower.indexOf("/data/")
                    if (dataIdx > 0 && lower.endsWith(".json")) {
                        return key.substring(0, dataIdx + 1)
                    }
                }
                return ""
            }

            fun open(context: Context, uri: Uri): ArchiveHandle? {
                val startMs = android.os.SystemClock.elapsedRealtime()
                val tempDir = File(context.cacheDir, READ_TMP_DIR).apply { mkdirs() }
                val directFile = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    File(uri.path!!).takeIf { it.exists() && it.isFile }
                } else {
                    null
                }
                if (directFile != null) {
                    val handle = openFromLocalFile(directFile, tempDir, ownSourceFile = false)
                    com.example.alarm.ActivityLogTracker.logBackup(
                        context,
                        if (handle != null) "BACKUP_ARCHIVE_OPEN" else "BACKUP_ARCHIVE_OPEN_FAILED",
                        if (handle != null) {
                            "아카이브 열기 성공: ${directFile.name} (${com.example.alarm.ActivityLogTracker.formatBytes(directFile.length())}, 엔트리 ${handle.entryNames.size}개, rootPrefix='${handle.rootPrefix}', ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                        } else {
                            "아카이브 열기 실패: ${directFile.name} (${com.example.alarm.ActivityLogTracker.formatBytes(directFile.length())}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                        }
                    )
                    return handle
                }

                val tempCopy = File(tempDir, "peek_${System.nanoTime()}.bin")
                val copied = runCatching {
                    val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching false
                    stream.use { input ->
                        FileOutputStream(tempCopy).use { output ->
                            input.copyTo(output, BUFFER_SIZE)
                        }
                    }
                    tempCopy.exists() && tempCopy.length() > 0L
                }.getOrDefault(false)

                if (!copied) {
                    runCatching { tempCopy.delete() }
                    com.example.alarm.ActivityLogTracker.logBackup(
                        context,
                        "BACKUP_ARCHIVE_READ_FAILED",
                        "content URI 스트림 읽기 실패 (scheme=${uri.scheme}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                    )
                    return null
                }

                val handle = openFromLocalFile(tempCopy, tempDir, ownSourceFile = true)
                if (handle == null) {
                    runCatching { tempCopy.delete() }
                }
                com.example.alarm.ActivityLogTracker.logBackup(
                    context,
                    if (handle != null) "BACKUP_ARCHIVE_OPEN" else "BACKUP_ARCHIVE_OPEN_FAILED",
                    if (handle != null) {
                        "아카이브 열기 성공(스트림 복사): ${com.example.alarm.ActivityLogTracker.formatBytes(tempCopy.length())}, 엔트리 ${handle.entryNames.size}개, rootPrefix='${handle.rootPrefix}', ${android.os.SystemClock.elapsedRealtime() - startMs}ms"
                    } else {
                        "아카이브 열기 실패(스트림 복사): ${com.example.alarm.ActivityLogTracker.formatBytes(tempCopy.length())}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms"
                    }
                )
                return handle
            }

            fun openFile(file: File): ArchiveHandle? {
                if (!file.exists() || !file.isFile) return null
                val fallbackTmp = System.getProperty("java.io.tmpdir") ?: "."
                val tempDir = File(file.parentFile ?: File(fallbackTmp), READ_TMP_DIR).apply {
                    mkdirs()
                }
                return openFromLocalFile(file, tempDir, ownSourceFile = false)
            }

            private fun openFromLocalFile(
                sourceFile: File,
                tempDir: File,
                ownSourceFile: Boolean
            ): ArchiveHandle? {
                val cleanupList = mutableListOf<File>()
                if (ownSourceFile) cleanupList.add(sourceFile)

                if (isZipMagic(sourceFile)) {
                    // 1차: 다중 문자셋 ZipFile 직접 오픈 (UTF-8 -> MS949 -> EUC-KR -> ISO-8859-1)
                    openZipFileWithCharsetFallback(sourceFile)?.let { zf ->
                        return ArchiveHandle(zf, cleanupList)
                    }
                    // 2차: 중앙 디렉터리가 손상/비표준인 ZIP을 ZipInputStream으로 재패킹 후 오픈
                    val repacked = repackStreamedZipWithCharsetFallback(sourceFile, tempDir)
                    if (repacked != null) {
                        cleanupList.add(repacked)
                        openZipFileWithCharsetFallback(repacked)?.let { zf ->
                            return ArchiveHandle(zf, cleanupList)
                        }
                        runCatching { repacked.delete() }
                        cleanupList.remove(repacked)
                    }
                    return null
                }

                // 3차: 단독 .json 백업 파일인 경우 가상 ZIP으로 변환해 동일 파이프라인으로 처리
                val convertedZip = StandaloneJsonBackupConverter.tryConvertJsonFileToTempZip(sourceFile, tempDir)
                if (convertedZip != null) {
                    cleanupList.add(convertedZip)
                    openZipFileWithCharsetFallback(convertedZip)?.let { zf ->
                        return ArchiveHandle(zf, cleanupList)
                    }
                    runCatching { convertedZip.delete() }
                }
                return null
            }

            private fun openZipFileWithCharsetFallback(file: File): ZipFile? {
                for (cs in CANDIDATE_ZIP_CHARSETS) {
                    val opened = runCatching {
                        val zf = ZipFile(file, cs)
                        // 엔트리 이름 전체 순회로 MALFORMED 문자셋 오류를 즉시 검출
                        val entries = zf.entries()
                        while (entries.hasMoreElements()) {
                            entries.nextElement().name
                        }
                        zf
                    }.getOrNull()
                    if (opened != null) return opened
                }
                return null
            }

            private fun repackStreamedZipWithCharsetFallback(sourceFile: File, tempDir: File): File? {
                for (cs in CANDIDATE_ZIP_CHARSETS) {
                    val outZip = File(tempDir, "repack_${System.nanoTime()}.zip")
                    val ok = runCatching {
                        var count = 0
                        val writtenNames = hashSetOf<String>()
                        FileInputStream(sourceFile).use { fis ->
                            ZipInputStream(BufferedInputStream(fis, BUFFER_SIZE), cs).use { zis ->
                                ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip), BUFFER_SIZE)).use { zos ->
                                    val buffer = ByteArray(BUFFER_SIZE)
                                    var entry = zis.nextEntry
                                    while (entry != null) {
                                        if (!entry.isDirectory && isSafeEntryName(entry.name)) {
                                            val norm = entry.name.replace('\\', '/').trimStart('/')
                                            if (writtenNames.add(norm)) {
                                                zos.putNextEntry(ZipEntry(norm))
                                                while (true) {
                                                    val r = zis.read(buffer)
                                                    if (r <= 0) break
                                                    zos.write(buffer, 0, r)
                                                }
                                                zos.closeEntry()
                                                count++
                                            }
                                        }
                                        runCatching { zis.closeEntry() }
                                        entry = zis.nextEntry
                                    }
                                }
                            }
                        }
                        count > 0
                    }.getOrDefault(false)
                    if (ok && outZip.exists() && outZip.length() > 0L) {
                        return outZip
                    }
                    runCatching { outZip.delete() }
                }
                return null
            }
        }
    }
}
