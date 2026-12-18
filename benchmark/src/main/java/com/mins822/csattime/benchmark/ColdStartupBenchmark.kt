package com.mins822.csattime.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 완전 종료 상태에서 런처 아이콘으로 앱을 열 때의 첫 프레임(TTID)을 컴파일 모드별로 비교합니다.
 *
 * - 런처 진입점은 [com.example.MainActivity] 하나이며 시작 탭은 타종(Bell)입니다.
 * - `startupNoCompilation`: 프로파일 없이 JIT/인터프리터로 실행 (최악 기준선)
 * - `startupWithBaselineProfile`: 설치된 Baseline Profile 적용 상태 (실사용에 가까운 값)
 * 두 값의 차이가 작으면 baseline-prof.txt가 시작 경로를 충분히 덮지 못한다는 뜻입니다.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ColdStartupBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun startupNoCompilation() = measureColdStartup(CompilationMode.None())

    @Test
    fun startupWithBaselineProfile() = measureColdStartup(
        CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require)
    )

    private fun measureColdStartup(compilationMode: CompilationMode) {
        benchmarkRule.measureRepeated(
            packageName = "com.mins822.csattime",
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = { pressHome() }
        ) {
            startActivityAndWait()
        }
    }
}
