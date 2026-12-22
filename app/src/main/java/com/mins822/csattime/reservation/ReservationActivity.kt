package com.mins822.csattime.reservation

import android.content.Intent
import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.features.reservation.ReservationStandaloneScreen
import com.example.ui.features.reservation.ReservationViewModel
import com.example.ui.viewmodel.SoundViewModel

/**
 * 예약(사운드 알람 스케줄) 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.reservation`
 */
class ReservationActivity : ComponentActivity() {
    private val reservationViewModel: ReservationViewModel by viewModels()
    private val soundViewModel: SoundViewModel by viewModels()

    private val initialGroupFilterState = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            FeatureActivityHost(activity = this) {
                ReservationStandaloneScreen(
                    soundViewModel = soundViewModel,
                    reservationViewModel = reservationViewModel,
                    initialGroupFilterId = initialGroupFilterState.value,
                    onBack = { finish() },
                    onOpenGroupManagement = {
                        AllServicesActivityLauncher.launchGroupManagement(this)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(sourceIntent: Intent?) {
        if (sourceIntent == null) return
        if (sourceIntent.hasExtra(AllServicesActivityLauncher.EXTRA_GROUP_ID)) {
            val groupId = sourceIntent.getLongExtra(AllServicesActivityLauncher.EXTRA_GROUP_ID, -1L)
            initialGroupFilterState.value = groupId.takeIf { it >= 0L }
        }
    }
}
