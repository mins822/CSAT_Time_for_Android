package com.example.ui.screens.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

private data class SpriteClipDef(
    val category: Char,
    val startSec: Float,
    val lengthSec: Float
)

internal class BufferClipDef(
    val buffer: FloatArray,
    val startSec: Float,
    val lengthSec: Float
)

/**
 * 수능 시험장 3D 입체음향(Binaural ITD/ILD + 거리 감쇠 + 후방 차폐 Lowpass + 교실 잔향) 합성 오디오 엔진.
 * assets/exam_hall/ 내 기본 스프라이트(paper_sprite.mp3, pencil_sprite.mp3)와
 * 신규 6종 m4a 음원(paper.m4a, pencil_writing.m4a, pencil_underline.m4a, eraser.m4a, eraser_1.m4a, eraser_2.m4a)을
 * 메모리에 PCM FloatArray로 디코딩한 뒤, 44.1kHz 스테레오 실시간 믹서에서 최대 28석 각 좌석의 위치별 입체음향과
 * 실내 공조 소음을 합성합니다. 지우개 소리(erase / crumb)는 업로드된 3종의 eraser m4a 파일로 완전히 대체됩니다.
 */
class CsatExamHallAudioEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onSeatTriggered: (seatIndex: Int, category: String, label: String) -> Unit
) {
    companion object {
        private const val TAG = "CsatExamHallAudio"
        private const val SAMPLE_RATE = 44100
        private const val BLOCK_FRAMES = 512 // ~11.6ms 지터 없는 저지연 블록
        private const val MAX_ACTIVE_VOICES = 48
        private const val MAX_ITD_SAMPLES = 24 // 양이 시간차 최대 ~0.54ms (인체 두상 폭 기준)

        private val PAPER_CLIPS = listOf(
            SpriteClipDef('F', 0f, 1.42f),
            SpriteClipDef('T', 1.52f, 0.71f),
            SpriteClipDef('T', 2.33f, 0.67f),
            SpriteClipDef('T', 3.10f, 0.53f),
            SpriteClipDef('T', 3.73f, 0.46f),
            SpriteClipDef('T', 4.29f, 1.06f),
            SpriteClipDef('T', 5.45f, 0.66f),
            SpriteClipDef('T', 6.21f, 0.65f),
            SpriteClipDef('N', 6.96f, 0.97f),
            SpriteClipDef('N', 8.03f, 0.61f),
            SpriteClipDef('N', 8.74f, 0.95f),
            SpriteClipDef('N', 9.79f, 0.62f),
            SpriteClipDef('N', 10.51f, 1.11f),
            SpriteClipDef('N', 11.72f, 0.99f),
            SpriteClipDef('N', 12.81f, 1.30f),
            SpriteClipDef('F', 14.21f, 3.02f)
        )

        private val PENCIL_CLIPS = listOf(
            SpriteClipDef('w', 0f, 0.38f),
            SpriteClipDef('w', 0.48f, 0.16f),
            SpriteClipDef('w', 0.74f, 0.16f),
            SpriteClipDef('w', 1.00f, 0.36f),
            SpriteClipDef('w', 1.46f, 0.42f),
            SpriteClipDef('w', 1.98f, 0.44f),
            SpriteClipDef('w', 2.52f, 0.16f),
            SpriteClipDef('w', 2.78f, 0.32f),
            SpriteClipDef('w', 3.20f, 0.34f),
            SpriteClipDef('w', 3.64f, 0.42f),
            SpriteClipDef('w', 4.16f, 0.44f),
            SpriteClipDef('w', 4.70f, 0.24f),
            SpriteClipDef('w', 5.04f, 0.16f),
            SpriteClipDef('w', 5.30f, 0.16f),
            SpriteClipDef('w', 5.56f, 0.22f),
            SpriteClipDef('w', 5.88f, 0.22f),
            SpriteClipDef('w', 6.20f, 0.32f),
            SpriteClipDef('w', 6.62f, 0.28f),
            SpriteClipDef('w', 7.00f, 0.50f),
            SpriteClipDef('w', 7.60f, 0.16f),
            SpriteClipDef('w', 7.86f, 0.18f),
            SpriteClipDef('w', 8.14f, 0.16f),
            SpriteClipDef('u', 8.40f, 0.61f),
            SpriteClipDef('u', 9.11f, 0.66f),
            SpriteClipDef('u', 9.87f, 0.53f),
            SpriteClipDef('u', 10.50f, 0.57f),
            SpriteClipDef('u', 11.17f, 0.43f),
            SpriteClipDef('u', 11.70f, 0.57f),
            SpriteClipDef('u', 12.37f, 0.43f),
            SpriteClipDef('u', 12.90f, 0.44f),
            SpriteClipDef('u', 13.44f, 0.46f),
            SpriteClipDef('u', 14.00f, 0.48f),
            SpriteClipDef('u', 14.58f, 0.51f),
            SpriteClipDef('u', 15.19f, 0.51f),
            SpriteClipDef('k', 15.80f, 0.16f),
            SpriteClipDef('k', 16.06f, 0.25f),
            SpriteClipDef('k', 16.41f, 0.25f),
            SpriteClipDef('k', 16.76f, 0.13f),
            SpriteClipDef('k', 16.99f, 0.24f),
            SpriteClipDef('k', 17.33f, 0.23f),
            SpriteClipDef('k', 17.66f, 0.23f),
            SpriteClipDef('k', 17.99f, 0.24f),
            SpriteClipDef('k', 18.33f, 0.26f),
            SpriteClipDef('k', 18.69f, 0.23f),
            SpriteClipDef('k', 19.02f, 0.22f),
            SpriteClipDef('k', 19.34f, 0.19f),
            SpriteClipDef('k', 19.63f, 0.038f)
        )
    }

    private val initMutex = Mutex()

    @Volatile
    private var isInitialized = false

    @Volatile
    private var isReleased = false

    @Volatile
    private var paperPcm: FloatArray? = null
    @Volatile
    private var pencilPcm: FloatArray? = null
    @Volatile
    private var noisePcm: FloatArray? = null

    // 업로드된 6종 m4a 음원에서 추출된 클립 풀
    @Volatile
    private var customPaperClips: List<BufferClipDef> = emptyList()
    @Volatile
    private var customWritingClips: List<BufferClipDef> = emptyList()
    @Volatile
    private var customUnderlineClips: List<BufferClipDef> = emptyList()
    @Volatile
    private var customEraserStrokeClips: List<BufferClipDef> = emptyList()
    @Volatile
    private var customEraserSweepClips: List<BufferClipDef> = emptyList()

    @Volatile
    private var masterGain: Float = computeMasterGain(70)

    @Volatile
    private var mySeatCol: Int = 1

    @Volatile
    private var mySeatRow: Int = 3

    @Volatile
    private var ambientTargetOn: Boolean = false

    private val pendingVoices = ConcurrentLinkedQueue<ScheduledVoice>()
    private val uiFeedbackJobs = ConcurrentLinkedQueue<Job>()

    @Volatile
    private var currentGeneration: Long = 1L

    private var mixerThread: Thread? = null
    private val mixerWakeLock = Object()

    @Volatile
    private var seatParamsVersion: Int = 1

    private fun computeMasterGain(volumePct: Int): Float {
        val v = (volumePct.coerceIn(0, 100) / 100f)
        return v * v * 2.0f
    }

    fun setVolume(volumePct: Int) {
        masterGain = computeMasterGain(volumePct)
    }

    fun setMySeat(col: Int, row: Int) {
        val c = col.coerceIn(0, 3)
        val r = row.coerceIn(0, 6)
        if (c != mySeatCol || r != mySeatRow) {
            mySeatCol = c
            mySeatRow = r
            seatParamsVersion++
        }
    }

    fun setAmbientPlaying(playing: Boolean) {
        if (ambientTargetOn != playing) {
            ambientTargetOn = playing
            if (playing) {
                scope.launch(Dispatchers.IO) {
                    if (ensureInitialized()) {
                        wakeMixer()
                    }
                }
            } else {
                wakeMixer()
            }
        }
    }

    fun cancelScheduledDiscrete() {
        currentGeneration++
        pendingVoices.clear()
        while (true) {
            val job = uiFeedbackJobs.poll() ?: break
            job.cancel()
        }
        wakeMixer()
    }

    private fun normalizeBufferInPlace(pcm: FloatArray, targetPeak: Float = 0.65f): FloatArray {
        if (pcm.isEmpty()) return pcm
        var peak = 0f
        for (v in pcm) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak > 1e-5f) {
            val scale = (targetPeak / peak).coerceIn(0.5f, 65f)
            for (i in pcm.indices) {
                pcm[i] = (pcm[i] * scale).coerceIn(-0.98f, 0.98f)
            }
        }
        return pcm
    }

    /**
     * 정규화된 PCM 배열에서 에너지가 활성화된 유효 소리 구간들을 자동 감지하여
     * 각 클립만 독립된 소형 FloatArray로 잘라내어 반환합니다(원본 장시간 버퍼 메모리 점유 방지).
     */
    internal fun extractActiveClips(
        pcm: FloatArray,
        minClipSec: Float,
        maxClipSec: Float,
        fallbackStepSec: Float,
        maxClips: Int = 18
    ): List<BufferClipDef> {
        if (pcm.size < SAMPLE_RATE / 10) return emptyList()
        val safeMinClip = minClipSec.coerceAtLeast(0.05f)
        val safeMaxClip = max(safeMinClip, maxClipSec)
        val safeFallbackStep = fallbackStepSec.coerceAtLeast(safeMinClip)
        val winFrames = (SAMPLE_RATE * 0.05f).toInt().coerceAtLeast(256)
        val numWins = pcm.size / winFrames
        if (numWins <= 0) return emptyList()

        val energies = FloatArray(numWins)
        for (w in 0 until numWins) {
            val base = w * winFrames
            var sumSq = 0.0
            for (i in 0 until winFrames) {
                val s = pcm[base + i]
                sumSq += s * s
            }
            energies[w] = sqrt(sumSq / winFrames).toFloat()
        }

        val sorted = energies.copyOf().apply { sort() }
        val noiseFloor = sorted[(numWins * 0.25f).toInt().coerceIn(0, numWins - 1)]
        val maxE = sorted[numWins - 1]
        val thresh = max(noiseFloor * 1.75f, maxE * 0.14f)

        val rawRanges = mutableListOf<Pair<Float, Float>>()
        var inSeg = false
        var startWin = 0
        for (w in 0 until numWins) {
            if (energies[w] >= thresh && !inSeg) {
                inSeg = true
                startWin = w
            } else if (energies[w] < thresh && inSeg) {
                inSeg = false
                val sSec = (startWin * winFrames).toFloat() / SAMPLE_RATE
                val dSec = ((w - startWin) * winFrames).toFloat() / SAMPLE_RATE
                if (dSec >= 0.10f) {
                    rawRanges.add(sSec to dSec)
                }
            }
        }
        if (inSeg) {
            val sSec = (startWin * winFrames).toFloat() / SAMPLE_RATE
            val dSec = ((numWins - startWin) * winFrames).toFloat() / SAMPLE_RATE
            if (dSec >= 0.10f) {
                rawRanges.add(sSec to dSec)
            }
        }

        val merged = mutableListOf<Pair<Float, Float>>()
        for ((s, d) in rawRanges) {
            if (merged.isNotEmpty()) {
                val (prevS, prevD) = merged.last()
                if (s - (prevS + prevD) < 0.16f) {
                    merged[merged.lastIndex] = prevS to ((s + d) - prevS)
                    continue
                }
            }
            merged.add(s to d)
        }

        fun sliceClip(startSec: Float, durSec: Float): BufferClipDef? {
            if (pcm.size < 2) return null
            val startIdx = (startSec * SAMPLE_RATE).toInt().coerceIn(0, pcm.size - 2)
            val endIdx = ((startSec + durSec) * SAMPLE_RATE).toInt().coerceIn(startIdx + 2, pcm.size)
            if (endIdx - startIdx < 2) return null
            val sliced = pcm.copyOfRange(startIdx, endIdx)
            return BufferClipDef(
                buffer = sliced,
                startSec = 0f,
                lengthSec = sliced.size.toFloat() / SAMPLE_RATE
            )
        }

        val totalSec = pcm.size.toFloat() / SAMPLE_RATE
        val result = mutableListOf<BufferClipDef>()
        for ((s, d) in merged) {
            if (result.size >= maxClips) break
            val paddedStart = (s - 0.02f).coerceAtLeast(0f)
            val remainingSec = (totalSec - paddedStart).coerceAtLeast(0f)
            val upperBound = min(safeMaxClip, remainingSec)
            if (upperBound < safeMinClip * 0.8f) continue
            val lowerBound = min(safeMinClip, upperBound)
            val paddedDur = (d + 0.05f).coerceIn(lowerBound, upperBound)
            if (paddedDur >= safeMinClip * 0.8f) {
                sliceClip(paddedStart, paddedDur)?.let { result.add(it) }
            }
        }

        if (result.isEmpty() && totalSec >= safeMinClip) {
            var cur = 0f
            while (cur + safeMinClip <= totalSec && result.size < maxClips) {
                val len = min(safeFallbackStep, totalSec - cur).coerceAtMost(safeMaxClip)
                sliceClip(cur, len)?.let { result.add(it) }
                cur += safeFallbackStep
            }
        }
        return result
    }

    private fun loadCustomClips(
        assetPath: String,
        targetPeak: Float,
        minClipSec: Float,
        maxClipSec: Float,
        fallbackStepSec: Float,
        maxDurationSec: Float = 24f
    ): List<BufferClipDef> {
        return try {
            val decoded = decodeAssetToMonoFloat(assetPath, SAMPLE_RATE, maxDurationSec)
            if (decoded.size < SAMPLE_RATE / 10) return emptyList()
            normalizeBufferInPlace(decoded, targetPeak)
            extractActiveClips(
                pcm = decoded,
                minClipSec = minClipSec,
                maxClipSec = maxClipSec,
                fallbackStepSec = fallbackStepSec
            )
        } catch (oom: OutOfMemoryError) {
            Log.w(TAG, "OOM while decoding optional exam hall clip $assetPath: ${oom.message}")
            emptyList()
        } catch (e: Throwable) {
            Log.w(TAG, "Skipping optional exam hall clip $assetPath: ${e.message}")
            emptyList()
        }
    }

    suspend fun ensureInitialized(): Boolean {
        if (isReleased) return false
        if (isInitialized) return true
        return withContext(Dispatchers.IO) {
            initMutex.withLock {
                if (isReleased) return@withLock false
                if (isInitialized) return@withLock true

                val ok = try {
                    val paper = decodeAssetToMonoFloat("exam_hall/paper_sprite.mp3", SAMPLE_RATE, maxDurationSec = 25f)
                    val pencil = decodeAssetToMonoFloat("exam_hall/pencil_sprite.mp3", SAMPLE_RATE, maxDurationSec = 25f)

                    if (paper.size < 2 || pencil.size < 2) {
                        false
                    } else {
                        // 6종 m4a 음원은 파일별로 순차 디코딩 후 유효 클립만 슬라이싱하여 메모리 피크를 최소화
                        customPaperClips = loadCustomClips(
                            assetPath = "exam_hall/paper.m4a",
                            targetPeak = 0.65f,
                            minClipSec = 0.45f,
                            maxClipSec = 1.45f,
                            fallbackStepSec = 0.90f
                        )
                        customWritingClips = loadCustomClips(
                            assetPath = "exam_hall/pencil_writing.m4a",
                            targetPeak = 0.62f,
                            minClipSec = 0.16f,
                            maxClipSec = 0.85f,
                            fallbackStepSec = 0.38f
                        )
                        customUnderlineClips = loadCustomClips(
                            assetPath = "exam_hall/pencil_underline.m4a",
                            targetPeak = 0.62f,
                            minClipSec = 0.24f,
                            maxClipSec = 0.78f,
                            fallbackStepSec = 0.50f
                        )

                        // 지우개 소리는 업로드된 3개 파일(eraser, eraser_1, eraser_2) 클립을 결합
                        val eraserStrokes = mutableListOf<BufferClipDef>()
                        eraserStrokes.addAll(
                            loadCustomClips(
                                assetPath = "exam_hall/eraser.m4a",
                                targetPeak = 0.65f,
                                minClipSec = 0.35f,
                                maxClipSec = 1.65f,
                                fallbackStepSec = 0.95f
                            )
                        )
                        eraserStrokes.addAll(
                            loadCustomClips(
                                assetPath = "exam_hall/eraser_1.m4a",
                                targetPeak = 0.65f,
                                minClipSec = 0.28f,
                                maxClipSec = 1.35f,
                                fallbackStepSec = 0.75f
                            )
                        )
                        val eraser2Clips = loadCustomClips(
                            assetPath = "exam_hall/eraser_2.m4a",
                            targetPeak = 0.65f,
                            minClipSec = 0.25f,
                            maxClipSec = 1.15f,
                            fallbackStepSec = 0.65f
                        )
                        eraserStrokes.addAll(eraser2Clips)
                        customEraserStrokeClips = eraserStrokes

                        val sweepClips = mutableListOf<BufferClipDef>()
                        sweepClips.addAll(eraser2Clips)
                        sweepClips.addAll(eraserStrokes.filter { it.lengthSec <= 0.85f })
                        customEraserSweepClips = if (sweepClips.isNotEmpty()) sweepClips else eraserStrokes

                        val rng = Random(202701)
                        val noise = FloatArray(SAMPLE_RATE * 3) { rng.nextFloat() * 2f - 1f }

                        paperPcm = paper
                        pencilPcm = pencil
                        noisePcm = noise
                        true
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Failed to decode exam hall audio assets: ${e.message}")
                    false
                }

                if (!ok) return@withLock false

                isInitialized = true
                startMixerThreadIfNeeded()
                true
            }
        }
    }

    fun unlockAudioAsync() {
        if (isReleased || isInitialized) return
        scope.launch(Dispatchers.IO) { ensureInitialized() }
    }

    /**
     * "소리 테스트" 버튼: 시험지 넘김(paper.m4a) -> 여러 장 훑기 -> 샤프 필기(pencil_writing.m4a) -> 밑줄 긋기(pencil_underline.m4a) -> 답안 마킹 -> 샤프 노크 -> 지우개(eraser/eraser_1/eraser_2.m4a) 순서 시연
     */
    fun playSoundTest() {
        scope.launch(Dispatchers.IO) {
            if (!ensureInitialized()) return@launch
            val myIdx = mySeatRow * 4 + mySeatCol
            val sampleSeat = if (myIdx == 3) 2 else 3
            val seq = listOf(
                Triple("turn", 0.05, 1),
                Triple("flip", 1.15, 3),
                Triple("scratch", 2.35, 1),
                Triple("line", 3.15, 1),
                Triple("mark", 3.95, 1),
                Triple("click", 4.55, 1),
                Triple("erase", 5.10, 1),
                Triple("crumb", 6.50, 1)
            )
            for ((kind, delaySec, count) in seq) {
                playEvent(
                    CsatExamHallEvent(
                        timeSec = delaySec,
                        seatIndex = sampleSeat,
                        kind = kind,
                        count = count,
                        velocity = 1f
                    ),
                    delaySecFromNow = delaySec
                )
            }
        }
    }

    fun playEvent(event: CsatExamHallEvent, delaySecFromNow: Double) {
        if (isReleased) return
        if (!isInitialized) {
            scope.launch(Dispatchers.IO) {
                if (ensureInitialized()) {
                    scheduleEventVoices(event, max(0.0, delaySecFromNow))
                }
            }
            return
        }
        scheduleEventVoices(event, max(0.0, delaySecFromNow))
    }

    private fun scheduleEventVoices(event: CsatExamHallEvent, delaySec: Double) {
        val paper = paperPcm ?: return
        val pencil = pencilPcm ?: return
        val noise = noisePcm ?: return
        val seatIdx = event.seatIndex.coerceIn(0, 27)
        val gen = currentGeneration
        val nowUptimeMs = SystemClock.uptimeMillis()

        // 좌석 시각 피드백 예약 (포그라운드 UI 활성 상태에서만 코루틴 예약하여 백그라운드 CPU/메모리 절약)
        if (com.example.alarm.AppStateManager.isUiRenderingActive()) {
            val (cat, label) = CsatExamHallSimulation.eventCategoryAndLabel(event.kind)
            val delayMs = (delaySec * 1000.0).toLong().coerceAtLeast(0L)
            val fbJob = scope.launch(Dispatchers.Main) {
                if (delayMs > 0L) delay(delayMs)
                if (gen == currentGeneration && !isReleased && com.example.alarm.AppStateManager.isUiRenderingActive()) {
                    onSeatTriggered(seatIdx, cat, label)
                }
            }
            uiFeedbackJobs.add(fbJob)
            fbJob.invokeOnCompletion { uiFeedbackJobs.remove(fbJob) }
        }

        val rng = Random.Default
        fun rnd(a: Double, b: Double): Double = a + rng.nextDouble() * (b - a)

        when (event.kind) {
            "scratch", "line", "click", "erase", "crumb" -> {
                val pg = CsatExamHallSimulation.OPTIMAL_PENCIL_GAIN
                val erG = CsatExamHallSimulation.OPTIMAL_ERASER_GAIN

                fun pickPencil(c: Char): BufferClipDef {
                    val matches = PENCIL_CLIPS.filter { it.category == c }
                    val chosen = matches[rng.nextInt(matches.size)]
                    return BufferClipDef(pencil, chosen.startSec, chosen.lengthSec)
                }

                var tOff = delaySec
                fun spawnStroke(clip: BufferClipDef, gain: Float, hpFreq: Float = 350f): Double {
                    val rate = rnd(0.92, 1.10).toFloat()
                    enqueueVoice(
                        ScheduledVoice(
                            generation = gen,
                            triggerUptimeMs = nowUptimeMs + (tOff * 1000.0).toLong(),
                            buffer = clip.buffer,
                            startFrame = (clip.startSec * SAMPLE_RATE).toInt(),
                            frameCount = (clip.lengthSec * SAMPLE_RATE).toInt(),
                            playbackRate = rate,
                            gain = gain,
                            seatIndex = seatIdx,
                            filterType = FilterType.HIGHPASS,
                            filterFreq = hpFreq,
                            filterQ = 0.707f
                        )
                    )
                    return (clip.lengthSec / rate).toDouble()
                }

                when (event.kind) {
                    "scratch" -> {
                        val ns = 1 + rng.nextInt(3)
                        repeat(ns) {
                            val useCustom = customWritingClips.isNotEmpty() && rng.nextDouble() < 0.65
                            val clip = if (useCustom) {
                                customWritingClips[rng.nextInt(customWritingClips.size)]
                            } else {
                                pickPencil('w')
                            }
                            tOff += spawnStroke(clip, 0.55f * event.velocity * pg) + rnd(0.02, 0.12)
                        }
                    }
                    "erase" -> {
                        // 기존 지우개 소리는 업로드된 eraser / eraser_1 / eraser_2 m4a 클립으로 완전히 대체
                        val pool = customEraserStrokeClips
                        if (pool.isNotEmpty()) {
                            repeat(event.count.coerceAtLeast(1)) {
                                val clip = pool[rng.nextInt(pool.size)]
                                tOff += spawnStroke(clip, 0.72f * event.velocity * erG, 110f) + rnd(0.05, 0.22)
                            }
                        }
                    }
                    "crumb" -> {
                        // 지우개 마무리/가루 정리 역시 업로드된 지우개 m4a 클립으로 대체
                        val pool = customEraserSweepClips.ifEmpty { customEraserStrokeClips }
                        if (pool.isNotEmpty()) {
                            val cnt = 1 + if (rng.nextDouble() < 0.35) 1 else 0
                            repeat(cnt) {
                                val clip = pool[rng.nextInt(pool.size)]
                                tOff += spawnStroke(clip, 0.62f * event.velocity * erG, 120f) + rnd(0.08, 0.32)
                            }
                        }
                    }
                    "click" -> {
                        spawnStroke(pickPencil('k'), 0.5f * event.velocity * pg)
                    }
                    else -> { // "line" (밑줄 긋기 -> pencil_underline.m4a 우선 활용)
                        repeat(event.count.coerceAtLeast(1)) {
                            val useCustom = customUnderlineClips.isNotEmpty() && rng.nextDouble() < 0.72
                            val clip = if (useCustom) {
                                customUnderlineClips[rng.nextInt(customUnderlineClips.size)]
                            } else {
                                pickPencil('u')
                            }
                            tOff += spawnStroke(clip, 0.55f * event.velocity * pg) + rnd(0.22, 0.85)
                        }
                    }
                }
            }

            "turn", "flip" -> {
                val baseGain = ((0.9 + 0.3 * rng.nextDouble()) * event.velocity).toFloat()
                val dist = hypot(
                    ((seatIdx % 4) - mySeatCol).toDouble(),
                    ((seatIdx / 4) - mySeatRow).toDouble()
                )

                fun spawnPaper(clip: BufferClipDef, tOff: Double, gain: Float, rateBase: Double): Double {
                    val rr = (rateBase * exp(0.09 * (rng.nextDouble() * 2.0 - 1.0))).toFloat()
                    enqueueVoice(
                        ScheduledVoice(
                            generation = gen,
                            triggerUptimeMs = nowUptimeMs + (tOff * 1000.0).toLong(),
                            buffer = clip.buffer,
                            startFrame = (clip.startSec * SAMPLE_RATE).toInt(),
                            frameCount = (clip.lengthSec * SAMPLE_RATE).toInt(),
                            playbackRate = rr,
                            gain = gain,
                            seatIndex = seatIdx,
                            filterType = FilterType.HIGHPASS,
                            filterFreq = 80f,
                            filterQ = 0.707f
                        )
                    )
                    return clip.lengthSec / rateBase
                }

                if (event.kind == "turn") {
                    val useCustomPaper = customPaperClips.isNotEmpty() && rng.nextDouble() < 0.55
                    val chosen = if (useCustomPaper) {
                        customPaperClips[rng.nextInt(customPaperClips.size)]
                    } else {
                        val cat = if (dist <= 1.5 && rng.nextDouble() < 0.30) 'N' else 'T'
                        val pool = PAPER_CLIPS.filter { it.category == cat }
                        val sp = pool[rng.nextInt(pool.size)]
                        BufferClipDef(paper, sp.startSec, sp.lengthSec)
                    }
                    spawnPaper(chosen, delaySec, baseGain, 1.0)
                } else {
                    var tOff = delaySec
                    val totalSpan = 0.17 * event.count.coerceAtLeast(1) + 0.20
                    val fPool = PAPER_CLIPS.filter { it.category == 'F' }
                    val tPool = PAPER_CLIPS.filter { it.category == 'T' }
                    while (tOff - delaySec < totalSpan) {
                        val useCustomPaper = customPaperClips.isNotEmpty() && rng.nextDouble() < 0.45
                        val chosen = if (useCustomPaper) {
                            customPaperClips[rng.nextInt(customPaperClips.size)]
                        } else {
                            val useLong = rng.nextDouble() < 0.15 && (totalSpan - (tOff - delaySec)) > 1.0
                            val pool = if (useLong) fPool else tPool
                            val sp = pool[rng.nextInt(pool.size)]
                            BufferClipDef(paper, sp.startSec, sp.lengthSec)
                        }
                        val dur = spawnPaper(chosen, tOff, baseGain * 0.8f, rnd(1.0, 1.2))
                        tOff += max(0.20, dur * 0.80)
                    }
                }
            }

            "mark" -> {
                val ns = 4 + rng.nextInt(4)
                var tOff = delaySec
                val noiseOffsetSec = rng.nextDouble() * 1.5
                repeat(ns) {
                    val dur = rnd(0.05, 0.10)
                    val peakGain = (0.11 * event.velocity * (0.6 + rng.nextDouble() * 0.6)).toFloat()
                    enqueueVoice(
                        ScheduledVoice(
                            generation = gen,
                            triggerUptimeMs = nowUptimeMs + (tOff * 1000.0).toLong(),
                            buffer = noise,
                            startFrame = (noiseOffsetSec * SAMPLE_RATE).toInt(),
                            frameCount = ((dur + 0.02) * SAMPLE_RATE).toInt(),
                            playbackRate = 1f,
                            gain = peakGain,
                            seatIndex = seatIdx,
                            filterType = FilterType.BANDPASS,
                            filterFreq = rnd(1300.0, 2300.0).toFloat(),
                            filterQ = 0.8f,
                            attackSec = 0.02f,
                            expDecayDurSec = dur.toFloat()
                        )
                    )
                    tOff += dur + rnd(0.01, 0.05)
                }
            }

            "sniff" -> {
                val dur = rnd(0.15, 0.30)
                val noiseOffsetSec = rng.nextDouble() * 1.5
                enqueueVoice(
                    ScheduledVoice(
                        generation = gen,
                        triggerUptimeMs = nowUptimeMs + (delaySec * 1000.0).toLong(),
                        buffer = noise,
                        startFrame = (noiseOffsetSec * SAMPLE_RATE).toInt(),
                        frameCount = (dur * SAMPLE_RATE).toInt(),
                        playbackRate = 1f,
                        gain = 0.08f,
                        seatIndex = seatIdx,
                        filterType = FilterType.BANDPASS,
                        filterFreq = rnd(1400.0, 2600.0).toFloat(),
                        filterQ = 1.5f,
                        attackSec = 0.04f,
                        expDecayDurSec = dur.toFloat()
                    )
                )
            }
        }

        wakeMixer()
    }

    private fun enqueueVoice(voice: ScheduledVoice) {
        pendingVoices.add(voice)
    }

    private fun wakeMixer() {
        synchronized(mixerWakeLock) {
            mixerWakeLock.notifyAll()
        }
    }

    fun release() {
        isReleased = true
        ambientTargetOn = false
        cancelScheduledDiscrete()
        wakeMixer()
        mixerThread?.interrupt()
        mixerThread = null
    }

    private fun startMixerThreadIfNeeded() {
        synchronized(mixerWakeLock) {
            if (mixerThread != null || isReleased) return
            val thread = Thread({ runMixerLoop() }, "CsatExamHallAudioMixer").apply {
                isDaemon = true
                priority = Thread.MAX_PRIORITY - 1
            }
            mixerThread = thread
            thread.start()
        }
    }

    private fun runMixerLoop() {
        val rawMinBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val minBufBytes = (if (rawMinBuf > 0) rawMinBuf else 0).coerceAtLeast(BLOCK_FRAMES * 4 * 3)

        val audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(minBufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { audioTrack.release() }
            return
        }

        val seatChains = Array(28) { SeatSpatialChain() }
        var appliedSeatVersion = -1

        val activeVoices = ArrayList<ActiveVoice>(MAX_ACTIVE_VOICES)
        val futureVoices = ArrayList<ScheduledVoice>(64)

        val mixDryL = FloatArray(BLOCK_FRAMES)
        val mixDryR = FloatArray(BLOCK_FRAMES)
        val wetSendMono = FloatArray(BLOCK_FRAMES)
        val seatScratch = Array(28) { FloatArray(BLOCK_FRAMES) }
        val seatActiveInBlock = BooleanArray(28)
        val outShortStereo = ShortArray(BLOCK_FRAMES * 2)

        val ambientFilter = BiquadState().apply { configure(FilterType.LOWPASS, 650f, 0.707f) }
        var ambientCursor = 0
        var ambientEnv = 0f

        val classroomReverb = StereoClassroomReverb(SAMPLE_RATE)
        var silenceTailBlocks = 0
        var isTrackPlaying = false

        try {
            while (!isReleased && !Thread.currentThread().isInterrupted) {
                // 완전히 무음이고 대기 중인 이벤트도 없으면 CPU 0% 슬립
                if (!ambientTargetOn && ambientEnv <= 0.0001f &&
                    activeVoices.isEmpty() && futureVoices.isEmpty() && pendingVoices.isEmpty() &&
                    silenceTailBlocks <= 0
                ) {
                    if (isTrackPlaying) {
                        runCatching { audioTrack.pause(); audioTrack.flush() }
                        isTrackPlaying = false
                    }
                    synchronized(mixerWakeLock) {
                        if (!isReleased && !ambientTargetOn && pendingVoices.isEmpty()) {
                            runCatching { mixerWakeLock.wait() }
                        }
                    }
                    continue
                }

                // 좌석 입체음향 체인 갱신
                val targetVer = seatParamsVersion
                if (appliedSeatVersion != targetVer) {
                    appliedSeatVersion = targetVer
                    val mc = mySeatCol
                    val mr = mySeatRow
                    val s0 = CsatExamHallSimulation.OPTIMAL_DIST_ATTEN
                    for (s in 0 until 28) {
                        seatChains[s].configure(s, mc, mr, s0)
                    }
                }

                // 신규 예약 보이스 수거 및 세대(generation) 검증
                val genNow = currentGeneration
                if (futureVoices.isNotEmpty()) {
                    futureVoices.removeAll { it.generation != genNow }
                }
                if (activeVoices.isNotEmpty()) {
                    activeVoices.removeAll { it.generation != genNow }
                }
                while (true) {
                    val incoming = pendingVoices.poll() ?: break
                    if (incoming.generation == genNow) {
                        futureVoices.add(incoming)
                    }
                }

                // 현재 블록 시작 시각에 도달한 보이스 활성화
                val nowMs = SystemClock.uptimeMillis()
                val blockMs = (BLOCK_FRAMES * 1000L) / SAMPLE_RATE
                if (futureVoices.isNotEmpty()) {
                    val iter = futureVoices.iterator()
                    while (iter.hasNext()) {
                        val sv = iter.next()
                        val waitMs = sv.triggerUptimeMs - nowMs
                        if (waitMs <= blockMs) {
                            iter.remove()
                            if (activeVoices.size >= MAX_ACTIVE_VOICES) {
                                activeVoices.removeAt(0)
                            }
                            val startOffsetInBlock = ((waitMs.coerceAtLeast(0L) * SAMPLE_RATE) / 1000L)
                                .toInt()
                                .coerceIn(0, BLOCK_FRAMES - 1)
                            sv.toActiveVoice(startOffsetInBlock)?.let { activeVoices.add(it) }
                        }
                    }
                }

                mixDryL.fill(0f)
                mixDryR.fill(0f)
                wetSendMono.fill(0f)
                seatActiveInBlock.fill(false)

                // 활성 보이스들을 해당 좌석 버퍼에 합성
                if (activeVoices.isNotEmpty()) {
                    val vIter = activeVoices.iterator()
                    while (vIter.hasNext()) {
                        val v = vIter.next()
                        val sIdx = v.seatIndex
                        if (!seatActiveInBlock[sIdx]) {
                            seatScratch[sIdx].fill(0f)
                            seatActiveInBlock[sIdx] = true
                        }
                        val finished = v.renderInto(seatScratch[sIdx], BLOCK_FRAMES)
                        if (finished) {
                            vIter.remove()
                        }
                        silenceTailBlocks = ((SAMPLE_RATE * 1.3) / BLOCK_FRAMES).toInt()
                    }
                } else if (silenceTailBlocks > 0) {
                    silenceTailBlocks--
                }

                // 좌석별 저역통과 필터, 거리 감쇠, 양이 시간차(ITD) 및 레벨차(ILD), 잔향 Send 적용
                for (s in 0 until 28) {
                    if (seatActiveInBlock[s]) {
                        seatChains[s].processBlock(
                            monoIn = seatScratch[s],
                            outDryL = mixDryL,
                            outDryR = mixDryR,
                            outWetMono = wetSendMono,
                            frames = BLOCK_FRAMES
                        )
                    } else {
                        seatChains[s].drainDelayTail(
                            outDryL = mixDryL,
                            outDryR = mixDryR,
                            frames = BLOCK_FRAMES
                        )
                    }
                }

                // 교실 스테레오 잔향 합성 (wetGain = 0.35)
                classroomReverb.processAndAdd(
                    monoWetIn = wetSendMono,
                    outL = mixDryL,
                    outR = mixDryR,
                    wetGain = 0.35f,
                    frames = BLOCK_FRAMES
                )

                // 실내 공기 · 에어컨 소음 합성 (650Hz Lowpass, gain 0.025, 부드러운 페이드)
                val noiseBuf = noisePcm
                val targetAmb = if (ambientTargetOn) 1f else 0f
                if (noiseBuf != null && (ambientEnv > 0.0001f || targetAmb > 0f)) {
                    val step = 1f / (SAMPLE_RATE * 0.045f)
                    val nLen = noiseBuf.size
                    for (i in 0 until BLOCK_FRAMES) {
                        ambientEnv = if (ambientEnv < targetAmb) {
                            min(targetAmb, ambientEnv + step)
                        } else {
                            max(targetAmb, ambientEnv - step)
                        }
                        val raw = noiseBuf[ambientCursor]
                        ambientCursor++
                        if (ambientCursor >= nLen) ambientCursor = 0
                        val filtered = ambientFilter.process(raw) * 0.025f * ambientEnv
                        mixDryL[i] += filtered
                        mixDryR[i] += filtered
                    }
                }

                // 마스터 볼륨 및 다이내믹 소프트 컴프레서/리미터 적용 후 PCM16 변환
                val mg = masterGain
                for (i in 0 until BLOCK_FRAMES) {
                    val l = softCompress(mixDryL[i] * mg)
                    val r = softCompress(mixDryR[i] * mg)
                    outShortStereo[i * 2] = (l * 32760f).roundToInt().coerceIn(-32768, 32767).toShort()
                    outShortStereo[i * 2 + 1] = (r * 32760f).roundToInt().coerceIn(-32768, 32767).toShort()
                }

                if (!isTrackPlaying) {
                    runCatching { audioTrack.play() }
                    isTrackPlaying = true
                }
                val written = audioTrack.write(outShortStereo, 0, outShortStereo.size)
                if (written < 0) {
                    Thread.sleep(15L)
                }
            }
        } catch (_: InterruptedException) {
            // 정상 종료
        } catch (e: Exception) {
            Log.w(TAG, "Mixer loop error: ${e.message}")
        } finally {
            runCatching { audioTrack.stop() }
            runCatching { audioTrack.release() }
        }
    }

    private fun softCompress(x: Float): Float {
        val absX = abs(x)
        return if (absX <= 0.65f) {
            x
        } else {
            tanh(x.toDouble()).toFloat()
        }
    }

    private fun decodeAssetToMonoFloat(
        assetPath: String,
        targetRate: Int,
        maxDurationSec: Float = 25f
    ): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val fdOpened = runCatching {
                context.assets.openFd(assetPath).use { afd ->
                    extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
            }.isSuccess
            if (!fdOpened) {
                val bytes = context.assets.open(assetPath).use { it.readBytes() }
                extractor.setDataSource(object : MediaDataSource() {
                    override fun getSize(): Long = bytes.size.toLong()
                    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                        if (position >= bytes.size) return -1
                        val available = (bytes.size - position).toInt().coerceAtMost(size)
                        System.arraycopy(bytes, position.toInt(), buffer, offset, available)
                        return available
                    }
                    override fun close() = Unit
                })
            }

            var audioTrackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    format = f
                    break
                }
            }
            if (audioTrackIdx < 0 || format == null) {
                return FloatArray(0)
            }

            extractor.selectTrack(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            var srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            } else {
                targetRate
            }
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else {
                1
            }
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            val hardMaxSamples = (maxDurationSec.coerceIn(1f, 35f) * 48_000f).toInt()
            var maxSrcSamples = (maxDurationSec.coerceIn(1f, 35f) * srcRate).toInt()
                .coerceIn(targetRate, hardMaxSamples)
            var monoSamples = FloatArray(min(targetRate * 8, maxSrcSamples))
            var monoCount = 0
            var stalledOutputTries = 0

            fun appendMonoSample(v: Float): Boolean {
                if (monoCount >= maxSrcSamples) return false
                if (monoCount >= monoSamples.size) {
                    val nextCap = min(maxSrcSamples, monoSamples.size * 2)
                    if (nextCap <= monoSamples.size) return false
                    monoSamples = monoSamples.copyOf(nextCap)
                }
                monoSamples[monoCount++] = v
                return true
            }

            var totalLoops = 0
            while (!sawOutputEos && monoCount < maxSrcSamples && totalLoops < 20_000) {
                totalLoops++
                if (!sawInputEos) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                            }
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx >= 0 -> {
                        stalledOutputTries = 0
                        if (info.size > 0) {
                            val outBuf = decoder.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val ordered = outBuf.slice().order(ByteOrder.nativeOrder())
                                val ch = channels.coerceAtLeast(1)
                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    val floatBuf = ordered.asFloatBuffer()
                                    val frames = floatBuf.remaining() / ch
                                    for (f in 0 until frames) {
                                        var sum = 0f
                                        for (c in 0 until ch) {
                                            sum += floatBuf.get(f * ch + c).coerceIn(-1f, 1f)
                                        }
                                        if (!appendMonoSample(sum / ch)) break
                                    }
                                } else {
                                    val shortBuf = ordered.asShortBuffer()
                                    val frames = shortBuf.remaining() / ch
                                    for (f in 0 until frames) {
                                        var sum = 0f
                                        for (c in 0 until ch) {
                                            sum += shortBuf.get(f * ch + c) / 32768f
                                        }
                                        if (!appendMonoSample(sum / ch)) break
                                    }
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        stalledOutputTries = 0
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                            maxSrcSamples = (maxDurationSec.coerceIn(1f, 35f) * srcRate).toInt()
                                .coerceIn(targetRate, hardMaxSamples)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (sawInputEos) {
                            stalledOutputTries++
                            if (stalledOutputTries >= 120) {
                                break
                            }
                        }
                    }
                }
            }

            if (monoCount < 2) return FloatArray(0)
            val trimmed = if (monoCount == monoSamples.size) monoSamples else monoSamples.copyOf(monoCount)
            if (srcRate == targetRate) {
                return trimmed
            }

            // 원본 샘플레이트가 다를 경우 선형 리샘플링
            val outLen = ((trimmed.size.toLong() * targetRate) / srcRate).toInt()
                .coerceIn(2, (maxDurationSec.coerceIn(1f, 35f) * targetRate).toInt())
            val resampled = FloatArray(outLen)
            val ratio = srcRate.toDouble() / targetRate.toDouble()
            for (i in 0 until outLen) {
                val pos = i * ratio
                val idx = floor(pos).toInt().coerceIn(0, trimmed.size - 1)
                val frac = (pos - idx).toFloat()
                val s0 = trimmed[idx]
                val s1 = trimmed[(idx + 1).coerceAtMost(trimmed.size - 1)]
                resampled[i] = s0 + (s1 - s0) * frac
            }
            return resampled
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private enum class FilterType {
        LOWPASS,
        HIGHPASS,
        BANDPASS
    }

    private class BiquadState {
        private var b0 = 1f
        private var b1 = 0f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var z1 = 0f
        private var z2 = 0f

        fun configure(type: FilterType, freqHz: Float, qVal: Float) {
            val safeFreq = freqHz.coerceIn(20f, SAMPLE_RATE * 0.46f)
            val safeQ = qVal.coerceAtLeast(0.15f)
            val w0 = (2.0 * PI * safeFreq / SAMPLE_RATE)
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * safeQ)

            val rb0: Double
            val rb1: Double
            val rb2: Double
            val ra0 = 1.0 + alpha
            val ra1 = -2.0 * cosW0
            val ra2 = 1.0 - alpha

            when (type) {
                FilterType.LOWPASS -> {
                    rb0 = (1.0 - cosW0) * 0.5
                    rb1 = 1.0 - cosW0
                    rb2 = (1.0 - cosW0) * 0.5
                }
                FilterType.HIGHPASS -> {
                    rb0 = (1.0 + cosW0) * 0.5
                    rb1 = -(1.0 + cosW0)
                    rb2 = (1.0 + cosW0) * 0.5
                }
                FilterType.BANDPASS -> {
                    rb0 = alpha
                    rb1 = 0.0
                    rb2 = -alpha
                }
            }

            b0 = (rb0 / ra0).toFloat()
            b1 = (rb1 / ra0).toFloat()
            b2 = (rb2 / ra0).toFloat()
            a1 = (ra1 / ra0).toFloat()
            a2 = (ra2 / ra0).toFloat()
        }

        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private data class ScheduledVoice(
        val generation: Long,
        val triggerUptimeMs: Long,
        val buffer: FloatArray,
        val startFrame: Int,
        val frameCount: Int,
        val playbackRate: Float,
        val gain: Float,
        val seatIndex: Int,
        val filterType: FilterType,
        val filterFreq: Float,
        val filterQ: Float,
        val attackSec: Float = 0.003f,
        val expDecayDurSec: Float = 0f
    ) {
        fun toActiveVoice(startOffsetInBlock: Int): ActiveVoice? {
            if (buffer.size < 2) return null
            val maxStart = (buffer.size - 2).coerceAtLeast(0)
            val sFrame = startFrame.coerceIn(0, maxStart)
            val eFrame = (sFrame + frameCount.coerceAtLeast(1)).coerceIn(sFrame + 1, buffer.size)
            val biquad = BiquadState().apply { configure(filterType, filterFreq, filterQ) }
            return ActiveVoice(
                generation = generation,
                buffer = buffer,
                endFrame = eFrame,
                cursor = sFrame.toDouble(),
                rate = playbackRate.coerceIn(0.25f, 3.0f).toDouble(),
                peakGain = gain,
                seatIndex = seatIndex,
                filter = biquad,
                delayFramesInFirstBlock = startOffsetInBlock,
                attackFrames = max(1, (attackSec * SAMPLE_RATE).toInt()),
                expDecayFrames = if (expDecayDurSec > 0f) max(1, (expDecayDurSec * SAMPLE_RATE).toInt()) else 0
            )
        }
    }

    private class ActiveVoice(
        val generation: Long,
        private val buffer: FloatArray,
        private val endFrame: Int,
        private var cursor: Double,
        private val rate: Double,
        private val peakGain: Float,
        val seatIndex: Int,
        private val filter: BiquadState,
        private var delayFramesInFirstBlock: Int,
        private val attackFrames: Int,
        private val expDecayFrames: Int
    ) {
        private var renderedOutFrames = 0
        private val expLambda: Float = if (expDecayFrames > attackFrames) {
            (-ln(0.008) / (expDecayFrames - attackFrames).toDouble()).toFloat()
        } else 0f

        fun renderInto(dstMono: FloatArray, blockFrames: Int): Boolean {
            val startIdx = delayFramesInFirstBlock.coerceIn(0, blockFrames)
            delayFramesInFirstBlock = 0
            val fadeOutFrames = 96 // ~2.1ms 클릭 방지 페이드아웃

            for (i in startIdx until blockFrames) {
                val i0 = floor(cursor).toInt()
                if (i0 >= endFrame - 1) {
                    return true
                }
                val frac = (cursor - i0).toFloat()
                val s0 = buffer[i0]
                val s1 = buffer[min(i0 + 1, endFrame - 1)]
                val raw = s0 + (s1 - s0) * frac

                val env = if (expDecayFrames > 0) {
                    if (renderedOutFrames < attackFrames) {
                        renderedOutFrames.toFloat() / attackFrames.toFloat()
                    } else {
                        val dt = (renderedOutFrames - attackFrames).toFloat()
                        exp(-expLambda * dt)
                    }
                } else {
                    val att = if (renderedOutFrames < attackFrames) {
                        renderedOutFrames.toFloat() / attackFrames.toFloat()
                    } else 1f
                    val remInFrames = ((endFrame - cursor) / rate).toInt()
                    val rel = if (remInFrames < fadeOutFrames) {
                        (remInFrames.toFloat() / fadeOutFrames.toFloat()).coerceIn(0f, 1f)
                    } else 1f
                    att * rel
                }

                val filtered = filter.process(raw) * peakGain * env
                dstMono[i] += filtered

                cursor += rate
                renderedOutFrames++
                if (expDecayFrames > 0 && renderedOutFrames > expDecayFrames + 64) {
                    return true
                }
            }
            return cursor >= endFrame - 1
        }
    }

    /**
     * 개별 좌석의 3D 공간 체인:
     * - 거리 및 후방 차폐 Lowpass 필터
     * - 역거듭제곱 거리 감쇠 + 잔향 Send
     * - Binaural ITD(양이 도달 시간차) 링버퍼 + 두상 회절 ILD 패닝
     */
    private class SeatSpatialChain {
        private val lowpass = BiquadState()
        private var dryGainL = 0.5f
        private var dryGainR = 0.5f
        private var wetSendGain = 0.3f
        private var delayL = 0
        private var delayR = 0

        private val ringSize = 64
        private val ringMask = ringSize - 1
        private val ringBuf = FloatArray(ringSize)
        private var writePos = 0
        private var tailCounter = 0

        // 반대쪽 귀 두상 그림자(Head-Shadow) 1차 저역통과 상태
        private var contraShadowCoeff = 0f
        private var contraShadowIsLeft = false
        private var shadowState = 0f

        fun configure(seatIdx: Int, myCol: Int, myRow: Int, distAtten: Double) {
            val dc = (seatIdx % 4) - myCol
            val dr = (seatIdx / 4) - myRow
            val d = hypot(dc.toDouble(), dr.toDouble())

            val dryBase = (1.5 / (1.0 + (0.9 + 2.2 * distAtten) * d.pow(1.5 + 0.2 * distAtten))) *
                (if (dr > 0) 0.9 else 1.0)
            wetSendGain = (0.8 / (1.0 + 0.5 * d)).toFloat()

            val lpCutoff = max(2500.0, 16000.0 - (2500.0 + 2500.0 * distAtten) * d) *
                (if (dr > 0) 0.7 else 1.0)
            lowpass.configure(FilterType.LOWPASS, lpCutoff.toFloat(), 0.707f)

            val px = dc.toDouble()
            val pz = if (dc == 0 && dr == 0) -0.3 else dr.toDouble()
            val sinAz = (px / sqrt(px * px + pz * pz + 0.16)).coerceIn(-1.0, 1.0)

            val panAngle = ((sinAz * 0.88 + 1.0) * 0.25 * PI)
            dryGainL = (dryBase * cos(panAngle)).toFloat()
            dryGainR = (dryBase * sin(panAngle)).toFloat()

            val itdSamples = (abs(sinAz) * MAX_ITD_SAMPLES).roundToInt().coerceIn(0, MAX_ITD_SAMPLES)
            if (sinAz >= 0.0) {
                // 음원이 우측에 위치 -> 좌측 귀에 도달 지연 + 두상 고역 감쇠
                delayR = 0
                delayL = itdSamples
                contraShadowIsLeft = true
            } else {
                // 음원이 좌측에 위치 -> 우측 귀에 도달 지연 + 두상 고역 감쇠
                delayL = 0
                delayR = itdSamples
                contraShadowIsLeft = false
            }
            contraShadowCoeff = (abs(sinAz) * 0.42).toFloat()
        }

        fun processBlock(
            monoIn: FloatArray,
            outDryL: FloatArray,
            outDryR: FloatArray,
            outWetMono: FloatArray,
            frames: Int
        ) {
            for (i in 0 until frames) {
                val lp = lowpass.process(monoIn[i])
                outWetMono[i] += lp * wetSendGain

                ringBuf[writePos] = lp
                val sL = ringBuf[(writePos - delayL) and ringMask]
                val sR = ringBuf[(writePos - delayR) and ringMask]
                writePos = (writePos + 1) and ringMask

                if (contraShadowCoeff > 0.01f) {
                    if (contraShadowIsLeft) {
                        shadowState += (1f - contraShadowCoeff) * (sL - shadowState)
                        outDryL[i] += shadowState * dryGainL
                        outDryR[i] += sR * dryGainR
                    } else {
                        shadowState += (1f - contraShadowCoeff) * (sR - shadowState)
                        outDryL[i] += sL * dryGainL
                        outDryR[i] += shadowState * dryGainR
                    }
                } else {
                    outDryL[i] += sL * dryGainL
                    outDryR[i] += sR * dryGainR
                }
            }
            tailCounter = max(delayL, delayR)
        }

        fun drainDelayTail(outDryL: FloatArray, outDryR: FloatArray, frames: Int) {
            if (tailCounter <= 0) return
            val n = min(frames, tailCounter)
            for (i in 0 until n) {
                ringBuf[writePos] = 0f
                val sL = ringBuf[(writePos - delayL) and ringMask]
                val sR = ringBuf[(writePos - delayR) and ringMask]
                writePos = (writePos + 1) and ringMask
                outDryL[i] += sL * dryGainL
                outDryR[i] += sR * dryGainR
            }
            tailCounter -= n
        }
    }

    /**
     * 교실 공간의 자연스러운 스테레오 잔향기 (4 병렬 감쇠 콤 필터 + 2 직렬 올패스 디퓨저)
     */
    private class StereoClassroomReverb(sampleRate: Int) {
        private class DampedComb(length: Int, private val feedback: Float, private val damp: Float) {
            private val buf = FloatArray(length.coerceAtLeast(16))
            private var idx = 0
            private var filterStore = 0f

            fun process(input: Float): Float {
                val out = buf[idx]
                filterStore = out * (1f - damp) + filterStore * damp
                buf[idx] = input + filterStore * feedback
                idx++
                if (idx >= buf.size) idx = 0
                return out
            }
        }

        private class Allpass(length: Int, private val feedback: Float = 0.5f) {
            private val buf = FloatArray(length.coerceAtLeast(8))
            private var idx = 0

            fun process(input: Float): Float {
                val bufOut = buf[idx]
                val out = -input + bufOut
                buf[idx] = input + bufOut * feedback
                idx++
                if (idx >= buf.size) idx = 0
                return out
            }
        }

        private val scale = sampleRate / 44100.0
        private val combsL = arrayOf(
            DampedComb((1116 * scale).toInt(), 0.77f, 0.34f),
            DampedComb((1188 * scale).toInt(), 0.75f, 0.36f),
            DampedComb((1277 * scale).toInt(), 0.73f, 0.38f),
            DampedComb((1356 * scale).toInt(), 0.71f, 0.40f)
        )
        private val combsR = arrayOf(
            DampedComb(((1116 + 23) * scale).toInt(), 0.77f, 0.34f),
            DampedComb(((1188 + 23) * scale).toInt(), 0.75f, 0.36f),
            DampedComb(((1277 + 23) * scale).toInt(), 0.73f, 0.38f),
            DampedComb(((1356 + 23) * scale).toInt(), 0.71f, 0.40f)
        )
        private val allpassL1 = Allpass((556 * scale).toInt())
        private val allpassL2 = Allpass((441 * scale).toInt())
        private val allpassR1 = Allpass(((556 + 23) * scale).toInt())
        private val allpassR2 = Allpass(((441 + 23) * scale).toInt())

        fun processAndAdd(
            monoWetIn: FloatArray,
            outL: FloatArray,
            outR: FloatArray,
            wetGain: Float,
            frames: Int
        ) {
            val inScale = 0.085f * wetGain
            for (i in 0 until frames) {
                val x = monoWetIn[i] * inScale
                var accL = 0f
                var accR = 0f
                for (c in 0 until 4) {
                    accL += combsL[c].process(x)
                    accR += combsR[c].process(x)
                }
                val yL = allpassL2.process(allpassL1.process(accL))
                val yR = allpassR2.process(allpassR1.process(accR))
                outL[i] += yL
                outR[i] += yR
            }
        }
    }
}
