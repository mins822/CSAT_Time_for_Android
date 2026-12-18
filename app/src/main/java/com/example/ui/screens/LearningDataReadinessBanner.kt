package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppContainer
import com.example.data.local.ImportMode
import com.example.data.local.LearningDataReadiness
import com.example.data.local.LegacyProgressImporter
import com.example.ui.components.ClothLiftShape
import com.example.utils.tr
import kotlinx.coroutines.launch
import java.io.File

/**
 * 백그라운드 Room 초기화 및 레거시 JSON 이관 상태(`LearningDataReadiness`)를 표시하는 공용 배너.
 * - Loading: 비차단 진행 표시기
 * - Failed: 오류 사유 + 재시도 버튼 (`AppContainer.retryInitialization()`)
 * - Ready + 미해결 격리 항목 > 0: 재처리 및 내보내기 버튼 제공
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LearningDataReadinessBanner(
    cardShape: Shape = RoundedCornerShape(32.dp),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val container = AppContainer.get(context)
    androidx.compose.runtime.LaunchedEffect(container) {
        container.ensureAsync(AppContainer.Need.LEARNING)
    }
    val readiness by container.learningReadiness.collectAsStateWithLifecycle()
    val liveQuarantineCount by container.subjectRepository.unresolvedQuarantineCount.collectAsState(initial = 0)

    when (val state = readiness) {
        is LearningDataReadiness.Ready -> {
            val quarantineCount = maxOf(state.unresolvedQuarantineCount, liveQuarantineCount)
            if (quarantineCount > 0) {
                SettingsClothCard(
                    id = "learning_quarantine_banner",
                    shape = cardShape,
                    clothShape = ClothLiftShape.RoundedRect(32.dp),
                    lift = 0.94f,
                    modifier = modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("learning_quarantine_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = tr("격리된 이관 항목", "Quarantined migration items"),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr(
                                        "확인 필요한 기존 학습 이관 항목 ${quarantineCount}건",
                                        "$quarantineCount legacy items need review"
                                    ),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "원본 데이터는 안전하게 보관 중이며 재처리하거나 JSON으로 내보낼 수 있습니다.",
                                        "Original payloads are safely preserved and can be reprocessed or exported."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val exportTarget = File(
                                            context.getExternalFilesDir(null) ?: context.filesDir,
                                            LegacyProgressImporter.QUARANTINE_FILE_NAME
                                        )
                                        val exported = LegacyProgressImporter.exportQuarantinesToFile(
                                            dao = container.database.subjectManagementDao(),
                                            targetFile = exportTarget
                                        )
                                        Toast.makeText(
                                            context,
                                            context.tr(
                                                "격리 원본을 저장했습니다: ${exported.name}",
                                                "Exported quarantined items: ${exported.name}"
                                            ),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("quarantine_export_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("내보내기", "Export"))
                            }
                            Button(
                                onClick = {
                                    container.retryInitialization(ImportMode.REPROCESS_QUARANTINED)
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("quarantine_reprocess_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("재처리", "Reprocess"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        is LearningDataReadiness.Loading -> {
            SettingsClothCard(
                id = "learning_readiness_loading_banner",
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(32.dp),
                lift = 0.92f,
                modifier = modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .testTag("learning_readiness_loading_banner")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr(
                            "학습 데이터를 안전하게 준비하고 있습니다...",
                            "Preparing your learning data..."
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        is LearningDataReadiness.Failed -> {
            SettingsClothCard(
                id = "learning_readiness_failed_banner",
                shape = cardShape,
                clothShape = ClothLiftShape.RoundedRect(32.dp),
                lift = 0.95f,
                modifier = modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .testTag("learning_readiness_failed_banner")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = tr("초기화 오류", "Initialization error"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "학습 데이터를 불러오는 중 문제가 발생했습니다",
                                    "Failed to initialize learning data"
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = state.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { container.retryInitialization() },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("learning_readiness_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("다시 시도", "Retry"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
