package com.mins822.csattime.group

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.example.ui.FeatureActivityHost
import com.example.ui.features.group.GroupManagementStandaloneScreen
import com.example.ui.features.group.GroupManagementViewModel
import com.example.ui.viewmodel.SoundViewModel

/**
 * 타종/예약 그룹 관리 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.group`
 */
class GroupManagementActivity : ComponentActivity() {
    private val groupManagementViewModel: GroupManagementViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            FeatureActivityHost(activity = this) {
                GroupManagementStandaloneScreen(
                    soundViewModel = soundViewModel,
                    groupManagementViewModel = groupManagementViewModel,
                    onBack = { finish() }
                )
            }
        }
    }
}
