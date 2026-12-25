package com.example.ui.screens.timer

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CsatExamHallAudioEngineTest {

    @Test
    fun `extractActiveClips handles tail segment shorter than minClipSec without throwing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val engine = CsatExamHallAudioEngine(context, scope) { _, _, _ -> }
            val sampleRate = 44100
            // 2.0초 오디오의 끝부분 0.20초에만 강한 에너지 구간 배치 (minClipSec = 0.45f보다 짧음)
            val pcm = FloatArray(sampleRate * 2)
            val tailStart = (sampleRate * 1.80f).toInt()
            for (i in tailStart until pcm.size) {
                pcm[i] = 0.7f
            }

            val clips = engine.extractActiveClips(
                pcm = pcm,
                minClipSec = 0.45f,
                maxClipSec = 1.45f,
                fallbackStepSec = 0.90f
            )
            // 빈 범위 coerceIn 예외 없이 안전하게 폴백 또는 빈 결과로 완료되어야 함
            assertTrue(clips.isNotEmpty())
            for (clip in clips) {
                assertNotSame(pcm, clip.buffer)
                assertEquals(0f, clip.startSec, 1e-4f)
                assertTrue(clip.buffer.size <= pcm.size)
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `extractActiveClips slices compact buffers instead of retaining full source buffer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val engine = CsatExamHallAudioEngine(context, scope) { _, _, _ -> }
            val sampleRate = 44100
            // 10초 버퍼 중 1.0~1.5초, 5.0~5.6초 두 구간만 활성화
            val pcm = FloatArray(sampleRate * 10)
            for (i in (sampleRate * 1.0f).toInt() until (sampleRate * 1.5f).toInt()) {
                pcm[i] = 0.6f
            }
            for (i in (sampleRate * 5.0f).toInt() until (sampleRate * 5.6f).toInt()) {
                pcm[i] = 0.6f
            }

            val clips = engine.extractActiveClips(
                pcm = pcm,
                minClipSec = 0.25f,
                maxClipSec = 1.20f,
                fallbackStepSec = 0.65f
            )
            assertEquals(2, clips.size)
            for (clip in clips) {
                assertNotSame(pcm, clip.buffer)
                assertEquals(0f, clip.startSec, 1e-4f)
                assertTrue(clip.buffer.size < sampleRate * 2)
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `first time enabling exam hall mode from default off state succeeds safely across view models`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("csat_timer_v2_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        val mainVm = CsatTimerViewModel(app)
        val detailVm = CsatTimerViewModel(app)
        try {
            assertFalse(mainVm.uiState.value.examHallSettings.enabled)
            assertFalse(detailVm.uiState.value.examHallSettings.enabled)

            // OFF 상태에서 최초 ON 전환 (메인 스레드에서 블로킹/예외 없이 즉시 반환되어야 함)
            detailVm.setExamHallEnabled(true)
            shadowOf(Looper.getMainLooper()).idle()

            assertTrue(detailVm.uiState.value.examHallSettings.enabled)
            assertTrue(mainVm.uiState.value.examHallSettings.enabled)
        } finally {
            detailVm.examHallAudioEngine.release()
            mainVm.examHallAudioEngine.release()
        }
    }
}
