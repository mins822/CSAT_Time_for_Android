package com.mins822.csattime.benchmark

import android.content.Intent
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * 실제 기기 / Gradle Managed Device에서 사운드 탭 핵심 사용자 여정(CUJ)을 실행해
 * ART Baseline Profile(baseline-prof.txt)을 자동 생성하는 생성기.
 *
 * 포함 CUJ:
 * 1. 콜드 스타트 및 사운드 탭 초기 데이터 준비 + 최초 프레임(TTFD)
 * 2. 최초 세로 스크롤 및 2차 연속 세로 스크롤 (Paging 3 + ClothLift 공유 레이어 풀 경로)
 * 3. 상단 그룹 카드 가로 스크롤 및 그룹 필터 전환
 *
 * 실행 예:
 * - `./gradlew :benchmark:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.mins822.csattime.benchmark.BaselineProfileGenerator`
 * - 또는 `androidx.baselineprofile` 연동 시 `:app:generateBaselineProfile`
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    companion object {
        private const val TARGET_PACKAGE = "com.mins822.csattime"
        private const val LIST_RES_ID = "sound_schedules_list"
        private const val GROUP_ROW_RES_ID = "sound_groups_row"
        private const val EXTRA_BENCHMARK_SEED_COUNT = "com.mins822.csattime.BENCHMARK_SEED_COUNT"
        private const val UI_WAIT_TIMEOUT_MS = 10_000L
    }

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generateSoundTabStartupAndScrollBaselineProfile() {
        baselineProfileRule.collect(
            packageName = TARGET_PACKAGE,
            includeInStartupProfile = true,
            maxIterations = 5,
            stableIterations = 2
        ) {
            pressHome()
            startActivityAndWait(
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setPackage(TARGET_PACKAGE)
                    putExtra(EXTRA_BENCHMARK_SEED_COUNT, 100)
                }
            )

            val list = device.wait(Until.findObject(By.res(LIST_RES_ID)), UI_WAIT_TIMEOUT_MS)
            if (list != null) {
                list.setGestureMargin(device.displayWidth / 6)

                // 1. 최초 세로 스크롤 + 유휴 드레인 구간 통과
                list.fling(Direction.DOWN)
                device.waitForIdle()
                list.fling(Direction.DOWN)
                device.waitForIdle()

                // 2. 역방향 복귀(2차 스크롤 캐시 재사용 경로)
                list.fling(Direction.UP)
                device.waitForIdle()
                list.fling(Direction.UP)
                device.waitForIdle()
            }

            // 3. 상단 그룹 카드 가로 스크롤 및 필터 전환 경로
            val groupRow = device.wait(Until.findObject(By.res(GROUP_ROW_RES_ID)), 4_000L)
            if (groupRow != null) {
                groupRow.setGestureMargin(device.displayWidth / 10)
                groupRow.fling(Direction.RIGHT)
                device.waitForIdle()
                groupRow.fling(Direction.LEFT)
                device.waitForIdle()

                val firstGroupCard = device.wait(
                    Until.findObject(By.res(Pattern.compile("group_card_\\d+"))),
                    2_000L
                )
                if (firstGroupCard != null) {
                    firstGroupCard.click()
                    device.waitForIdle()
                }
            }
        }
    }
}
