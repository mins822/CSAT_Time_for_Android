package com.mins822.csattime.sound

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.ui.FeatureActivityHost
import com.example.ui.features.sound.SoundLibraryStandaloneScreen
import com.example.ui.features.sound.SoundLibraryViewModel
import com.example.ui.viewmodel.SoundViewModel

/**
 * 사운드 보관함(커스텀 음원 관리) 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.sound`
 */
class SoundLibraryActivity : ComponentActivity() {
    private val soundLibraryViewModel: SoundLibraryViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            FeatureActivityHost(activity = this) {
                SoundLibraryStandaloneScreen(
                    soundViewModel = soundViewModel,
                    soundLibraryViewModel = soundLibraryViewModel,
                    onBack = { finish() }
                )
            }
        }
    }
}
