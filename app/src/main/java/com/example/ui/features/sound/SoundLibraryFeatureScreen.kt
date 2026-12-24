package com.example.ui.features.sound

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CustomSound
import com.example.ui.features.common.StandaloneAudioUriResolver
import com.example.ui.features.common.StandaloneFeatureSurface
import com.example.ui.screens.SoundLibraryScreen
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.tr

/**
 * 사운드 보관함 공통 기능 화면.
 *
 * - [com.example.MainActivity] 사운드 보관함 탭과 독립 [com.mins822.csattime.sound.SoundLibraryActivity]가
 *   동일한 [SoundLibraryScreen] Compose 컴포넌트를 공유합니다.
 */
@Composable
fun SoundLibraryFeatureScreen(
    customSounds: List<CustomSound>,
    isTestingSound: Boolean,
    testingSoundUri: String? = null,
    onTestPlaySound: (String, Float) -> Unit,
    onStopTestSound: () -> Unit,
    onImportAudioFile: () -> Unit,
    onDeleteCustomSound: (CustomSound) -> Unit,
    onExportCustomSounds: () -> Unit,
    modifier: Modifier = Modifier
) {
    SoundLibraryScreen(
        customSounds = customSounds,
        isTestingSound = isTestingSound,
        testingSoundUri = testingSoundUri,
        onTestPlaySound = onTestPlaySound,
        onStopTestSound = onStopTestSound,
        onImportAudioFile = onImportAudioFile,
        onDeleteCustomSound = onDeleteCustomSound,
        onExportCustomSounds = onExportCustomSounds,
        modifier = modifier
    )
}

/**
 * 독립 [com.mins822.csattime.sound.SoundLibraryActivity]에서 실행되는 사운드 보관함 화면 래퍼.
 */
@Composable
fun SoundLibraryStandaloneScreen(
    soundViewModel: SoundViewModel,
    soundLibraryViewModel: SoundLibraryViewModel,
    onBack: () -> Unit
) {
    val localCtx = LocalContext.current
    val customSounds by soundLibraryViewModel.customSounds.collectAsStateWithLifecycle()
    val isTestingSound by soundViewModel.isTestingSound.collectAsStateWithLifecycle()
    val testingSoundUri by soundViewModel.testingSoundUri.collectAsStateWithLifecycle()
    val backupProgress by soundViewModel.backupProgress.collectAsStateWithLifecycle()

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            var addedCount = 0
            uris.forEach { uri ->
                runCatching {
                    localCtx.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val fileName = StandaloneAudioUriResolver.resolveFileName(localCtx, uri)
                    ?: localCtx.tr(
                        "사용자 음원 (${System.currentTimeMillis() % 1000})",
                        "Custom Sound (${System.currentTimeMillis() % 1000})"
                    )
                soundViewModel.addCustomSound(fileName, uri.toString())
                addedCount++
            }
            Toast.makeText(
                localCtx,
                localCtx.tr("${addedCount}개의 음원 추가 완료", "Added $addedCount sound(s)"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    StandaloneFeatureSurface(
        soundViewModel = soundViewModel,
        backButtonTestTag = "sound_library_standalone_back_btn",
        onBack = {
            soundViewModel.stopTestSound()
            onBack()
        }
    ) {
        SoundLibraryFeatureScreen(
            customSounds = customSounds,
            isTestingSound = isTestingSound,
            testingSoundUri = testingSoundUri,
            onTestPlaySound = { uri, vol -> soundViewModel.testPlaySound(uri, vol) },
            onStopTestSound = { soundViewModel.stopTestSound() },
            onImportAudioFile = { audioPickerLauncher.launch("audio/*") },
            onDeleteCustomSound = { soundViewModel.deleteCustomSound(it) },
            onExportCustomSounds = {
                soundViewModel.exportUserCustomSounds(localCtx) { success ->
                    Toast.makeText(
                        localCtx,
                        if (success) {
                            localCtx.tr("음원 목록 내보내기 성공!", "Sound library exported!")
                        } else {
                            localCtx.tr("내보내기 실패", "Export failed")
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        backupProgress?.let { progressState ->
            com.example.ui.components.BackupProgressDialog(
                state = progressState,
                onDismiss = { soundViewModel.dismissBackupProgress() }
            )
        }
    }
}
