package com.mins822.csattime.exam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.example.ui.AllServicesActivityLauncher
import com.example.ui.FeatureActivityHost
import com.example.ui.screens.ExamOperationItemId
import com.example.ui.screens.ExamOperationStandaloneScreen

/**
 * 시험 운영(타종 관리·시험장 모드·타종 음원 관리·시험 진행 시간표) 독립 실행 Activity.
 * - 패키지 규격: `com.mins822.csattime.exam`
 */
class ExamOperationActivity : ComponentActivity() {
    private val activeItemState = mutableStateOf(ExamOperationItemId.BELL_MANAGEMENT)
    private val infoSectionState = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyIntentExtras(intent)

        setContent {
            FeatureActivityHost(activity = this) {
                ExamOperationStandaloneScreen(
                    initialItem = activeItemState.value,
                    initialInfoSectionIndex = infoSectionState.intValue,
                    onBack = { finish() },
                    onOpenSoundLibrary = {
                        AllServicesActivityLauncher.launchSoundLibrary(this)
                    },
                    onJumpToBellTab = {
                        AllServicesActivityLauncher.launchMainBellTab(this)
                        finish()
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
        val rawItem = sourceIntent?.getStringExtra(AllServicesActivityLauncher.EXTRA_EXAM_ITEM)
        activeItemState.value = ExamOperationItemId.entries.firstOrNull { it.name == rawItem }
            ?: ExamOperationItemId.BELL_MANAGEMENT
        infoSectionState.intValue = sourceIntent?.getIntExtra(AllServicesActivityLauncher.EXTRA_OPEN_INFO_SECTION, -1) ?: -1
    }
}
