package com.example.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.planner.PlannerDate
import java.util.Calendar
import kotlinx.coroutines.delay

/**
 * 연간 플래너에서 표시 연도와 오늘 날짜 기준으로 첫 위치에 올 월 카드 인덱스(0..11)를 계산합니다.
 * - 현재 연도: 현재 월 카드 인덱스(`today.month - 1`)
 * - 과거·미래 연도: 1월 인덱스(`0`)
 */
internal fun yearPlannerTargetIndex(selectedYear: Int, today: PlannerDate): Int {
    return if (selectedYear == today.year) {
        (today.month - 1).coerceIn(0, 11)
    } else {
        0
    }
}

/**
 * 주간 루틴에서 오늘 요일이 첫 위치에 오도록 가로 목록 인덱스(0..6)를 계산합니다.
 * - ISO 요일 번호: 월=1 .. 일=7 -> 인덱스: 월=0 .. 일=6
 */
internal fun weeklyRoutineTargetIndex(today: PlannerDate): Int {
    return (today.dayOfWeekIso - 1).coerceIn(0, 6)
}

/**
 * 연간·주간 플래너가 공유하는 시스템 현지 기준 현재 날짜 상태.
 * - 최초 진입 시 `PlannerDate.today()`로 초기화합니다.
 * - `ON_RESUME`, 시스템 날짜·시각·시간대 변경 브로드캐스트, 현지 자정 경과 타이머 시 갱신합니다.
 * - 한국 시간 등으로 고정하지 않고 기기의 기본 시간대를 따릅니다.
 */
@Composable
internal fun rememberCurrentPlannerDate(): State<PlannerDate> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentDate = remember { mutableStateOf(PlannerDate.today()) }

    val refreshDate = remember(currentDate) {
        {
            val latest = PlannerDate.today()
            if (currentDate.value != latest) {
                currentDate.value = latest
            }
        }
    }

    DisposableEffect(lifecycleOwner, refreshDate) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshDate()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(context, refreshDate) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                refreshDate()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(refreshDate) {
        while (true) {
            val now = Calendar.getInstance()
            val nextMidnight = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val delayMs = (nextMidnight.timeInMillis - now.timeInMillis + 1_000L)
                .coerceAtLeast(1_000L)
            delay(delayMs)
            refreshDate()
        }
    }

    return currentDate
}
