package com.example.ui.screens.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import com.example.data.model.CustomSound
import com.example.utils.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

data class CsatPreviewState(
    val code: String? = null,
    val progress: Float = 0f,
    val isPlaying: Boolean = false
)

/**
 * CSAT 타종/미리듣기/영어 듣기평가 전용 오디오 컨트롤러.
 * 추후 음원 파일(assets/csat_bells/, res/raw/bell_XXX, 또는 앱 사운드 보관함)을 업로드하면
 * 자동으로 코드(001~037)에 엄격히 매칭되어 재생되며, 음원이 아직 없는 경우에도 내장 차임으로 자연스럽게 동작합니다.
 */
class CsatAudioController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        /**
         * 파일명/사운드명이 3자리 타종 코드(예: "008", "010")에 정확히 매칭되는지 판별합니다.
         * "010" 검색 시 "002 0810 ..."의 시각 숫자나 "0010..."과 절대 오매칭되지 않도록
         * 문자열 선두의 코드 토큰 경계([_ \-.] 또는 문자열 끝)와 공식 파일명 일치를 기준으로 검사합니다.
         */
        private fun normalizeNfc(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFC)

        internal fun matchesBellCodeFileName(
            rawName: String,
            code: String,
            expectedBaseName: String? = null
        ): Boolean {
            val trimmed = normalizeNfc(rawName.substringAfterLast('/').substringAfterLast('\\').trim())
            if (trimmed.isEmpty() || code.isEmpty()) return false

            val codeBoundaryRegex = Regex("^\\[?${Regex.escape(code)}\\]?(?:[_\\s\\-.]|$)")
            if (codeBoundaryRegex.containsMatchIn(trimmed)) {
                return true
            }

            if (!expectedBaseName.isNullOrBlank()) {
                val candNoExt = trimmed.substringBeforeLast('.', trimmed)
                    .replace('_', ' ')
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val expNorm = normalizeNfc(expectedBaseName)
                    .replace('_', ' ')
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (candNoExt.equals(expNorm, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }

        /**
         * assets/ 내부 음원(예: "csat_bells/001 0805 1교시 입실준비.m4a")을 MediaPlayer에 안전하게 연결합니다.
         * 비압축 FD 직접 연결을 우선 시도하고, 기기/압축 환경에 따라 openFd 예외 발생 시 캐시 파일로 폴백합니다.
         */
        fun openAssetPathIntoPlayer(context: Context, player: MediaPlayer, assetPath: String): Boolean {
            val startMs = android.os.SystemClock.elapsedRealtime()
            val cleanPath = assetPath.removePrefix("asset:///").removePrefix("file:///android_asset/").trimStart('/')
            if (cleanPath.isEmpty()) return false

            val openedDirect = runCatching {
                context.assets.openFd(cleanPath).use { afd ->
                    player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    com.example.alarm.ActivityLogTracker.logFileIo(
                        context,
                        "FILE_IO_ASSET_OPEN",
                        "에셋 직접 FD 열기: $cleanPath (${com.example.alarm.ActivityLogTracker.formatBytes(afd.length)}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                    )
                }
                true
            }.getOrDefault(false)
            if (openedDirect) return true

            return runCatching {
                val cacheDir = File(context.cacheDir, "csat_bells_cache").apply { mkdirs() }
                val safeName = normalizeNfc(cleanPath.substringAfterLast('/'))
                val cachedFile = File(cacheDir, safeName)
                val cacheHit = cachedFile.exists() && cachedFile.length() > 0L
                if (!cacheHit) {
                    context.assets.open(cleanPath).use { input ->
                        FileOutputStream(cachedFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                player.setDataSource(cachedFile.absolutePath)
                com.example.alarm.ActivityLogTracker.logFileIo(
                    context,
                    "FILE_IO_ASSET_CACHE_OPEN",
                    "에셋 캐시 열기(hit=$cacheHit): $safeName (${com.example.alarm.ActivityLogTracker.formatBytes(cachedFile.length())}, ${android.os.SystemClock.elapsedRealtime() - startMs}ms)"
                )
                true
            }.getOrDefault(false)
        }
    }

    private var bellPlayer: MediaPlayer? = null
    private var previewPlayer: MediaPlayer? = null
    private var englishPlayer: MediaPlayer? = null

    private var bellChimeJob: Job? = null
    private var previewJob: Job? = null

    @Volatile
    private var bellVolume: Float = 1.0f

    @Volatile
    private var englishVolume: Float = 1.0f

    @Volatile
    private var customSoundsCache: List<CustomSound> = emptyList()

    private var englishAudioUri: Uri? = null
    private var isBellPaused: Boolean = false
    private var isEnglishPaused: Boolean = false

    private val _previewState = MutableStateFlow(CsatPreviewState())
    val previewState: StateFlow<CsatPreviewState> = _previewState.asStateFlow()

    private val _lastBellSourceInfo = MutableStateFlow<String?>(null)
    val lastBellSourceInfo: StateFlow<String?> = _lastBellSourceInfo.asStateFlow()

    private val _lastPlayedBellCode = MutableStateFlow<String?>(null)
    val lastPlayedBellCode: StateFlow<String?> = _lastPlayedBellCode.asStateFlow()

    fun updateCustomSounds(sounds: List<CustomSound>) {
        customSoundsCache = sounds
    }

    fun setBellVolume(volume: Float) {
        bellVolume = volume.coerceIn(0f, 1f)
        runCatching { bellPlayer?.setVolume(bellVolume, bellVolume) }
        runCatching { previewPlayer?.setVolume(bellVolume, bellVolume) }
    }

    fun setEnglishVolume(volume: Float) {
        englishVolume = volume.coerceIn(0f, 1f)
        runCatching { englishPlayer?.setVolume(englishVolume, englishVolume) }
    }

    fun setEnglishAudioUri(uri: Uri?) {
        stopEnglish()
        englishAudioUri = uri
    }

    fun hasEnglishAudio(): Boolean = englishAudioUri != null

    /**
     * 음원 탐색 우선순위:
     * 1) assets/csat_bells/ 또는 assets/bells/ 내 <code>로 시작하는 파일
     * 2) res/raw/bell_<code> 리소스
     * 3) 앱 내 사운드 보관함(CustomSound)에서 <code> 또는 공식 파일명이 일치하는 항목
     * 4) 미업로드 시 내장 하모닉 차임 폴백 (추후 음원 업로드 시 즉시 실제 파일로 자동 대체)
     */
    fun hasRealBellAsset(code: String): Boolean {
        if (findAssetPathForBell(code) != null) return true
        if (findRawResIdForBell(code) != 0) return true
        if (findLibrarySoundForBell(code) != null) return true
        return false
    }

    private val cachedAssetBellFiles: Map<String, List<String>> by lazy {
        val dirs = listOf("csat_bells", "bells")
        dirs.associateWith { dir ->
            runCatching { context.assets.list(dir)?.toList().orEmpty() }.getOrDefault(emptyList())
        }
    }

    private fun findAssetPathForBell(code: String): String? {
        val bell = CsatEmbeddedData.BELL_BY_CODE[code]
        val expectedFileNfc = bell?.file?.let(::normalizeNfc)
        val expectedBase = bell?.file?.substringBeforeLast('.')
        for ((dir, entries) in cachedAssetBellFiles) {
            if (entries.isEmpty()) continue
            val exactHit = if (expectedFileNfc != null) {
                entries.firstOrNull { normalizeNfc(it) == expectedFileNfc }
            } else null
            val hit = exactHit ?: entries.firstOrNull { name ->
                matchesBellCodeFileName(name, code, expectedBase)
            }
            if (hit != null) return "$dir/$hit"
        }
        return null
    }

    private fun findRawResIdForBell(code: String): Int {
        return context.resources.getIdentifier("bell_$code", "raw", context.packageName)
    }

    internal fun findLibrarySoundForBell(code: String): CustomSound? {
        val bell = CsatEmbeddedData.BELL_BY_CODE[code]
        val expectedBase = bell?.file?.substringBeforeLast('.')
        return customSoundsCache.firstOrNull { sound ->
            matchesBellCodeFileName(sound.name, code, expectedBase)
        }
    }

    private fun createAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private fun prepareBellMediaPlayer(code: String, volume: Float, onComplete: () -> Unit): MediaPlayer? {
        val assetPath = findAssetPathForBell(code)
        val rawId = if (assetPath == null) findRawResIdForBell(code) else 0
        val libSound = if (assetPath == null && rawId == 0) findLibrarySoundForBell(code) else null

        if (assetPath == null && rawId == 0 && libSound == null) return null

        return runCatching {
            MediaPlayer().apply {
                setAudioAttributes(createAudioAttributes())
                when {
                    assetPath != null -> {
                        if (!openAssetPathIntoPlayer(context, this, assetPath)) {
                            throw IllegalStateException("Cannot open bell asset: $assetPath")
                        }
                        _lastBellSourceInfo.value = context.tr("내장 음원 ($assetPath)", "Built-in audio ($assetPath)")
                    }
                    rawId != 0 -> {
                        context.resources.openRawResourceFd(rawId).use { afd ->
                            setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                        }
                        _lastBellSourceInfo.value = context.tr("리소스 음원 (bell_$code)", "Resource audio (bell_$code)")
                    }
                    libSound != null -> {
                        setDataSource(context, Uri.parse(libSound.uriPath))
                        _lastBellSourceInfo.value = context.tr("보관함 음원 (${libSound.name})", "Library audio (${libSound.name})")
                    }
                }
                setVolume(volume, volume)
                setOnCompletionListener {
                    runCatching { release() }
                    onComplete()
                }
                setOnErrorListener { _, _, _ ->
                    runCatching { release() }
                    onComplete()
                    true
                }
                prepare()
            }
        }.onFailure {
            Log.w("CsatAudioController", "Failed to prepare bell $code: ${it.message}")
        }.getOrNull()
    }

    fun playBell(code: String) {
        stopBell()
        stopPreview()
        isBellPaused = false
        _lastPlayedBellCode.value = code
        val player = prepareBellMediaPlayer(code, bellVolume) {
            bellPlayer = null
        }
        if (player != null) {
            bellPlayer = player
            runCatching { player.start() }
        } else {
            _lastBellSourceInfo.value = context.tr(
                "기본 차임 (음원 미업로드 · 코드 $code)",
                "Default chime (no audio · code $code)"
            )
            bellChimeJob = scope.launch(Dispatchers.Default) {
                playSynthesizedCsatChime(code, bellVolume)
            }
        }
    }

    fun playEnglishListening(): Boolean {
        val uri = englishAudioUri ?: return false
        stopEnglish()
        isEnglishPaused = false
        val player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(createAudioAttributes())
                setDataSource(context, uri)
                setVolume(englishVolume, englishVolume)
                setOnCompletionListener {
                    runCatching { release() }
                    englishPlayer = null
                }
                setOnErrorListener { _, _, _ ->
                    runCatching { release() }
                    englishPlayer = null
                    true
                }
                prepare()
                start()
            }
        }.onFailure {
            Log.w("CsatAudioController", "Failed to play English listening audio: ${it.message}")
        }.getOrNull()
        englishPlayer = player
        return player != null
    }

    fun togglePreview(code: String) {
        if (_previewState.value.isPlaying && _previewState.value.code == code) {
            stopPreview()
            return
        }
        stopPreview()
        val player = prepareBellMediaPlayer(code, bellVolume) {
            previewPlayer = null
            _previewState.value = CsatPreviewState()
        }
        if (player != null) {
            previewPlayer = player
            runCatching { player.start() }
            _previewState.value = CsatPreviewState(code = code, progress = 0f, isPlaying = true)
            previewJob = scope.launch(Dispatchers.Main) {
                while (isActive && previewPlayer != null) {
                    val p = previewPlayer ?: break
                    val dur = runCatching { p.duration }.getOrDefault(0)
                    val pos = runCatching { p.currentPosition }.getOrDefault(0)
                    val isPlayingNow = runCatching { p.isPlaying }.getOrDefault(false)
                    if (!isPlayingNow) break
                    val frac = if (dur > 0) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
                    _previewState.value = CsatPreviewState(code = code, progress = frac, isPlaying = true)
                    delay(80L)
                }
            }
        } else {
            // Synthesized preview with smooth progress fill
            _previewState.value = CsatPreviewState(code = code, progress = 0f, isPlaying = true)
            previewJob = scope.launch(Dispatchers.Default) {
                val chimeJob = launch { playSynthesizedCsatChime(code, bellVolume) }
                val totalMs = 2600L
                val started = System.currentTimeMillis()
                while (isActive) {
                    val elapsed = System.currentTimeMillis() - started
                    val frac = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                    _previewState.value = CsatPreviewState(code = code, progress = frac, isPlaying = true)
                    if (elapsed >= totalMs) break
                    delay(50L)
                }
                chimeJob.join()
                _previewState.value = CsatPreviewState()
            }
        }
    }

    fun pauseAllRunningAudio() {
        bellChimeJob?.cancel()
        bellChimeJob = null
        bellPlayer?.let { p ->
            runCatching {
                if (p.isPlaying) {
                    p.pause()
                    isBellPaused = true
                }
            }
        }
        englishPlayer?.let { p ->
            runCatching {
                if (p.isPlaying) {
                    p.pause()
                    isEnglishPaused = true
                }
            }
        }
    }

    fun resumeAllRunningAudio() {
        if (isBellPaused) {
            bellPlayer?.let { p -> runCatching { p.start() } }
            isBellPaused = false
        }
        if (isEnglishPaused) {
            englishPlayer?.let { p -> runCatching { p.start() } }
            isEnglishPaused = false
        }
    }

    fun stopBell() {
        bellChimeJob?.cancel()
        bellChimeJob = null
        isBellPaused = false
        bellPlayer?.let { p ->
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        bellPlayer = null
    }

    fun stopEnglish() {
        isEnglishPaused = false
        englishPlayer?.let { p ->
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        englishPlayer = null
    }

    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        previewPlayer?.let { p ->
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        previewPlayer = null
        _previewState.value = CsatPreviewState()
    }

    fun stopAll() {
        stopBell()
        stopEnglish()
        stopPreview()
    }

    fun release() {
        stopAll()
    }

    /**
     * 음원이 아직 업로드되지 않았을 때 각 타종의 실제 단계(본령 / 종료령 / 입실·예비·준비·종료전 안내)에 맞는
     * 4음 하모닉 차임을 생성합니다.
     */
    internal fun resolveChimeNotesForBell(code: String): DoubleArray =
        CsatSequenceEngine.resolveChimeNotesForBell(code)

    private fun playSynthesizedCsatChime(code: String, volume: Float) {
        if (volume <= 0.005f) return
        val sampleRate = 22050
        val notes = resolveChimeNotesForBell(code)
        val noteDurSec = 0.58
        val tailSec = 0.28
        val totalSamples = ((notes.size * noteDurSec + tailSec) * sampleRate).toInt()
        val pcm = ShortArray(totalSamples)

        for (nIdx in notes.indices) {
            val freq = notes[nIdx]
            val startSample = (nIdx * noteDurSec * sampleRate).toInt()
            val durSamples = ((noteDurSec + tailSec) * sampleRate).toInt()
            for (i in 0 until durSamples) {
                val idx = startSample + i
                if (idx >= totalSamples) break
                val t = i.toDouble() / sampleRate
                val attack = (t / 0.015).coerceAtMost(1.0)
                val decay = exp(-3.4 * t)
                val wave = 0.65 * sin(2.0 * PI * freq * t) +
                    0.25 * sin(2.0 * PI * freq * 2.0 * t) +
                    0.10 * sin(2.0 * PI * freq * 3.0 * t)
                val sampleVal = (wave * attack * decay * 14000.0 * volume).toInt()
                val mixed = (pcm[idx].toInt() + sampleVal).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[idx] = mixed.toShort()
            }
        }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(createAudioAttributes())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, pcm.size * 2))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return

        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            val durMs = (totalSamples * 1000L) / sampleRate
            Thread.sleep(durMs + 60L)
        } catch (_: InterruptedException) {
            // Cancelled cleanly
        } catch (e: Exception) {
            Log.w("CsatAudioController", "Synthesized chime error: ${e.message}")
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
