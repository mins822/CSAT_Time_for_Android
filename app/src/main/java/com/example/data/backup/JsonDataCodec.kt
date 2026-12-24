package com.example.data.backup

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonWriter
import java.io.StringWriter
import java.lang.reflect.Type
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 앱 전역 텍스트 외부 입출력용 공용 JSON 코덱 (UTF-8, BOM 없음, 2칸 들여쓰기).
 *
 * 규칙:
 * - 모든 외부 텍스트 데이터는 `csat-time.domain` 봉투(envelope)로 감쌉니다.
 * - 모르는 필드는 무시하고, 없는 필드는 기본값으로 처리합니다.
 * - 다른 곳에서 별도 Gson 인스턴스를 만들지 않고 이 코덱을 공용으로 사용합니다.
 */
object JsonDataCodec {
    private const val INDENT = "  "
    private val UTF8 = StandardCharsets.UTF_8
    private val KST = TimeZone.getTimeZone("Asia/Seoul")

    // Gson 기본 pretty-printing은 2칸 들여쓰기, serializeNulls()로 imageUri: null 등을 명시적으로 기록
    val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .serializeNulls()
        .create()

    fun nowIsoKst(now: Date = Date()): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss+09:00", Locale.US).apply {
            timeZone = KST
        }.format(now)

    fun nowDisplayKst(now: Date = Date()): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = KST
        }.format(now)

    fun nowFileTimestampKst(now: Date = Date()): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            timeZone = KST
        }.format(now)

    fun toPrettyJsonBytes(element: JsonElement): ByteArray =
        toPrettyJsonString(element).toByteArray(UTF8)

    fun toPrettyJsonBytes(value: Any?): ByteArray =
        toPrettyJsonString(value).toByteArray(UTF8)

    fun toPrettyJsonString(element: JsonElement): String {
        val sw = StringWriter()
        JsonWriter(sw).use { writer ->
            writer.setIndent(INDENT)
            writer.isHtmlSafe = false
            writer.serializeNulls = true
            gson.toJson(element, writer)
        }
        return sw.toString()
    }

    fun toPrettyJsonString(value: Any?): String {
        val element = gson.toJsonTree(value)
        return toPrettyJsonString(element)
    }

    fun parseUtf8(bytes: ByteArray): JsonElement {
        val text = decodeTextAutoCharset(bytes)
        return JsonParser.parseString(text)
    }

    fun decodeTextAutoCharset(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, UTF8)
        }
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) {
                return stripBom(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE))
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return stripBom(String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE))
            }
        }
        return stripBom(bytes.toString(UTF8))
    }

    fun decodeAudioList(bytes: ByteArray): BackupAudioListDocument? = runCatching {
        val root = parseUtf8(bytes)
        if (!root.isJsonObject) return@runCatching null
        val obj = root.asJsonObject
        val arr = obj.getAsJsonArray("items") ?: return@runCatching null
        val items = mutableListOf<BackupAudioListEntry>()
        arr.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val item = el.asJsonObject
            val fileName = item.stringOrDefault("fileName", "").trim()
            val zipPath = item.stringOrDefault("zipPath", "").trim()
            if (fileName.isEmpty() && zipPath.isEmpty()) return@forEach
            items.add(
                BackupAudioListEntry(
                    soundId = item.longOrDefault("soundId", 0L),
                    name = item.stringOrDefault("name", ""),
                    fileName = fileName.ifEmpty { zipPath.substringAfterLast('/') },
                    zipPath = zipPath.ifEmpty { "${BackupFormatConstants.FILES_AUDIO_DIR}$fileName" },
                    originalUriPath = item.stringOrDefault("originalUriPath", ""),
                    ownerDomain = item.stringOrDefault("ownerDomain", ""),
                    category = item.stringOrDefault("category", "SOUND"),
                    durationSeconds = item.intOrDefault("durationSeconds", 0),
                    sizeBytes = item.longOrDefault("sizeBytes", 0L),
                    sha256 = item.stringOrDefault("sha256", "")
                )
            )
        }
        BackupAudioListDocument(
            format = obj.stringOrDefault("format", BackupFormatConstants.AUDIO_LIST_FORMAT),
            version = obj.intOrDefault("version", 1),
            exportedAt = obj.stringOrDefault("exportedAt", ""),
            count = items.size,
            items = items
        )
    }.getOrNull()

    fun parseText(text: String): JsonElement =
        JsonParser.parseString(stripBom(text))

    fun stripBom(text: String): String =
        if (text.startsWith("\uFEFF")) text.substring(1) else text

    fun encodeEnvelopeBytes(
        domainId: String,
        schemaVersion: Int,
        exportedAt: String,
        count: Int,
        data: JsonElement
    ): ByteArray {
        val envelope = JsonObject().apply {
            addProperty("format", BackupFormatConstants.DOMAIN_FORMAT)
            addProperty("domain", domainId)
            addProperty("domainSchema", schemaVersion)
            addProperty("exportedAt", exportedAt)
            addProperty("count", count)
            add("data", data)
        }
        return toPrettyJsonBytes(envelope)
    }

    fun <T> encodeEnvelopeListBytes(
        domainId: String,
        schemaVersion: Int,
        exportedAt: String,
        items: List<T>,
        transform: ((JsonObject, T) -> Unit)? = null
    ): ByteArray {
        val arr = JsonArray()
        items.forEach { item ->
            val elem = gson.toJsonTree(item)
            if (transform != null && elem.isJsonObject) {
                transform(elem.asJsonObject, item)
            }
            arr.add(elem)
        }
        return encodeEnvelopeBytes(
            domainId = domainId,
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            count = items.size,
            data = arr
        )
    }

    fun decodeEnvelope(bytes: ByteArray): DomainEnvelope? = runCatching {
        val root = parseUtf8(bytes)
        if (!root.isJsonObject) return@runCatching null
        val obj = root.asJsonObject
        val format = obj.stringOrNull("format") ?: return@runCatching null
        if (format != BackupFormatConstants.DOMAIN_FORMAT) return@runCatching null
        DomainEnvelope(
            format = format,
            domain = obj.stringOrNull("domain").orEmpty(),
            domainSchema = obj.intOrDefault("domainSchema", 1),
            exportedAt = obj.stringOrNull("exportedAt").orEmpty(),
            count = obj.intOrDefault("count", 0),
            data = obj.get("data")
        )
    }.getOrNull()

    fun decodeManifest(bytes: ByteArray): BackupManifest? = runCatching {
        val root = parseUtf8(bytes)
        if (!root.isJsonObject) return@runCatching null
        val obj = root.asJsonObject
        val format = obj.stringOrNull("format") ?: return@runCatching null
        if (format != BackupFormatConstants.BACKUP_FORMAT) return@runCatching null

        val domainsMap = linkedMapOf<String, BackupManifestDomainEntry>()
        obj.getAsJsonObject("domains")?.entrySet()?.forEach { (id, el) ->
            if (!el.isJsonObject) return@forEach
            val d = el.asJsonObject
            domainsMap[id] = BackupManifestDomainEntry(
                schema = d.intOrDefault("schema", 1),
                count = d.intOrDefault("count", 0),
                file = d.stringOrNull("file").orEmpty(),
                sha256 = d.stringOrNull("sha256").orEmpty(),
                sizeBytes = d.longOrDefault("sizeBytes", 0L)
            )
        }

        val filesMap = linkedMapOf<String, BackupManifestFileEntry>()
        obj.getAsJsonObject("files")?.entrySet()?.forEach { (path, el) ->
            if (!el.isJsonObject) return@forEach
            val f = el.asJsonObject
            filesMap[path] = BackupManifestFileEntry(
                ownerDomain = f.stringOrNull("ownerDomain").orEmpty(),
                sha256 = f.stringOrNull("sha256").orEmpty(),
                sizeBytes = f.longOrDefault("sizeBytes", 0L),
                originalName = f.stringOrNull("originalName").orEmpty(),
                soundTitle = f.stringOrNull("soundTitle").orEmpty(),
                durationSeconds = f.intOrDefault("durationSeconds", 0)
            )
        }

        val warningsList = mutableListOf<BackupWarning>()
        obj.getAsJsonArray("warnings")?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val w = el.asJsonObject
            warningsList.add(
                BackupWarning(
                    code = w.stringOrNull("code").orEmpty(),
                    domain = w.stringOrNull("domain").orEmpty(),
                    itemName = w.stringOrNull("itemName").orEmpty(),
                    message = w.stringOrNull("message").orEmpty()
                )
            )
        }

        BackupManifest(
            format = format,
            backupFormatVersion = obj.intOrDefault("backupFormatVersion", 0),
            createdAtKst = obj.stringOrNull("createdAtKst").orEmpty(),
            createdAt = obj.stringOrNull("createdAt").orEmpty(),
            appVersion = obj.stringOrNull("appVersion").orEmpty(),
            roomDbVersion = obj.intOrDefault("roomDbVersion", 0),
            domains = domainsMap,
            files = filesMap,
            warnings = warningsList
        )
    }.getOrNull()

    fun <T> fromJson(element: JsonElement?, type: Type): T? =
        if (element == null || element.isJsonNull) null else gson.fromJson(element, type)

    fun <T> fromJson(json: String, clazz: Class<T>): T? =
        runCatching { gson.fromJson(stripBom(json), clazz) }.getOrNull()
}

// --- JsonObject null-safe helpers (prevents Kotlin default-value erasure & unknown field issues) ---

fun JsonObject.stringOrNull(name: String): String? {
    val el = get(name) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asString }.getOrNull()
}

fun JsonObject.stringOrDefault(name: String, default: String): String =
    stringOrNull(name) ?: default

fun JsonObject.intOrNull(name: String): Int? {
    val el = get(name) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asInt }.getOrNull()
}

fun JsonObject.intOrDefault(name: String, default: Int): Int =
    intOrNull(name) ?: default

fun JsonObject.longOrNull(name: String): Long? {
    val el = get(name) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asLong }.getOrNull()
}

fun JsonObject.longOrDefault(name: String, default: Long): Long =
    longOrNull(name) ?: default

fun JsonObject.doubleOrNull(name: String): Double? {
    val el = get(name) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asDouble }.getOrNull()
}

fun JsonObject.floatOrNull(name: String): Float? {
    val el = get(name) ?: return null
    if (el.isJsonNull) return null
    return runCatching { el.asFloat }.getOrNull()
}

fun JsonObject.booleanOrNull(name: String): Boolean? {
    val el = get(name) ?: return null
    if (el.isJsonNull) return null
    return runCatching {
        val p = el.asJsonPrimitive
        when {
            p.isBoolean -> p.asBoolean
            p.isString -> p.asString.toBooleanStrictOrNull()
            else -> null
        }
    }.getOrNull()
}

fun JsonObject.booleanOrDefault(name: String, default: Boolean): Boolean =
    booleanOrNull(name) ?: default

fun JsonObject.arrayOrNull(name: String): JsonArray? {
    val el = get(name) ?: return null
    return if (el.isJsonArray) el.asJsonArray else null
}
