package com.mins822.csattime.yearplanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.ui.FeatureActivityHost
import com.example.ui.ShaderKind
import com.example.ui.screens.YearPlannerStandaloneScreen

/**
 * 연간 플래너 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.yearplanner`
 */
class YearPlannerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FeatureActivityHost(
                activity = this,
                requires = emptySet(),
                shaders = setOf(ShaderKind.AMBIENT, ShaderKind.CLOTH_LIFT)
            ) {
                YearPlannerStandaloneScreen(
                    onBack = { finish() },
                    onOpenDayPlanner = { date ->
                        com.example.ui.AllServicesActivityLauncher.launchDayPlanner(this, date.epochDay)
                    }
                )
            }
        }
    }
}
