package com.mins822.csattime.weeklyroutine

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.data.local.AppContainer
import com.example.ui.FeatureActivityHost
import com.example.ui.ShaderKind
import com.example.ui.screens.WeeklyRoutineStandaloneScreen

/**
 * 주간 루틴 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.weeklyroutine`
 */
class WeeklyRoutineActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        super.onCreate(savedInstanceState)
        setContent {
            FeatureActivityHost(
                activity = this,
                requires = setOf(AppContainer.Need.LEARNING),
                shaders = setOf(ShaderKind.AMBIENT, ShaderKind.CLOTH_LIFT)
            ) {
                WeeklyRoutineStandaloneScreen(
                    onBack = { finish() }
                )
            }
        }
    }
}
