package com.example.data.backup

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * 백업 ZIP 압축 입출력, 스트리밍 SHA-256 해시, 안전한 중앙 디렉터리(ZipFile) 리더.
 */
object BackupZip {
    private const val BUFFER_SIZE = 16 * 1024
    const val ARCHIVE_PREFIX = "CSATTime_Backup_"
    const val ARCHIVE_EXT = ".zip"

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
        while (!usedNames.add(candidate.lowercase(java.util.Locale.ROOT))) {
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
     * 중앙 디렉터리 기반 랜덤 액세스 ZIP 핸들.
     * `content://` URI는 앱 캐시로 임시 복사한 뒤 [close] 시 삭제합니다.
     */
    class ArchiveHandle private constructor(
        val zipFile: ZipFile,
        private val tempCopy: File?
    ) : Closeable {
        val entryNames: Set<String> by lazy {
            val set = linkedSetOf<String>()
            val entries = zipFile.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (!e.isDirectory && isSafeEntryName(e.name)) {
                    set.add(e.name.replace('\\', '/').trimStart('/'))
                }
            }
            set
        }

        fun hasEntry(path: String): Boolean {
            val norm = path.replace('\\', '/').trimStart('/')
            return norm in entryNames
        }

        fun readEntryBytes(path: String): ByteArray? {
            val norm = path.replace('\\', '/').trimStart('/')
            val entry = zipFile.getEntry(norm) ?: zipFile.getEntry(path) ?: return null
            return zipFile.getInputStream(entry).use { it.readBytes() }
        }

        fun copyEntryToFileAndHash(path: String, target: File): Pair<String, Long>? {
            val norm = path.replace('\\', '/').trimStart('/')
            val entry = zipFile.getEntry(norm) ?: zipFile.getEntry(path) ?: return null
            target.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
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
            return digest.digest().toHexLower() to total
        }

        fun computeEntryHash(path: String): Pair<String, Long>? {
            val norm = path.replace('\\', '/').trimStart('/')
            val entry = zipFile.getEntry(norm) ?: zipFile.getEntry(path) ?: return null
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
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
            return digest.digest().toHexLower() to total
        }

        override fun close() {
            runCatching { zipFile.close() }
            tempCopy?.let { copy ->
                runCatching { copy.delete() }
            }
        }

        companion object {
            fun open(context: Context, uri: Uri): ArchiveHandle? {
                val directFile = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    File(uri.path!!).takeIf { it.exists() && it.isFile }
                } else {
                    null
                }
                if (directFile != null) {
                    if (!isZipMagic(directFile)) return null
                    return runCatching {
                        ArchiveHandle(ZipFile(directFile), tempCopy = null)
                    }.getOrNull()
                }

                val tempDir = File(context.cacheDir, "backup_read_tmp").apply { mkdirs() }
                val tempFile = File(tempDir, "peek_${System.nanoTime()}.zip")
                return try {
                    val stream = context.contentResolver.openInputStream(uri) ?: run {
                        tempFile.delete()
                        return null
                    }
                    stream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output, BUFFER_SIZE)
                        }
                    }
                    if (!isZipMagic(tempFile)) {
                        tempFile.delete()
                        return null
                    }
                    ArchiveHandle(ZipFile(tempFile), tempCopy = tempFile)
                } catch (_: Exception) {
                    runCatching { tempFile.delete() }
                    null
                }
            }

            fun openFile(file: File): ArchiveHandle? {
                if (!isZipMagic(file)) return null
                return runCatching {
                    ArchiveHandle(ZipFile(file), tempCopy = null)
                }.getOrNull()
            }
        }
    }
}
