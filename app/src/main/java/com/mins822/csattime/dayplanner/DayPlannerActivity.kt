package com.mins822.csattime.dayplanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.data.model.planner.PlannerDate
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.ShaderKind
import com.example.ui.screens.DayPlannerStandaloneScreen

/**
 * 일일 플래너 독립 실행 Activity (폰: 전체 화면).
 * - 패키지 규격: `com.mins822.csattime.dayplanner`
 * - Intent 계약: [AllServicesActivityLauncher.EXTRA_EPOCH_DAY] (Long, 생략 시 오늘)
 */
class DayPlannerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initialEpochDay = intent
            ?.takeIf { it.hasExtra(AllServicesActivityLauncher.EXTRA_EPOCH_DAY) }
            ?.getLongExtra(AllServicesActivityLauncher.EXTRA_EPOCH_DAY, 0L)
            ?: PlannerDate.today().epochDay
        setContent {
            FeatureActivityHost(
                activity = this,
                requires = emptySet(),
                shaders = setOf(ShaderKind.AMBIENT, ShaderKind.CLOTH_LIFT)
            ) {
                DayPlannerStandaloneScreen(
                    initialEpochDay = initialEpochDay,
                    onBack = { finish() }
                )
            }
        }
    }
}
