package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppContainer
import com.example.data.repository.LaunchableAppInfo
import com.example.data.repository.StudyAppRepository
import com.example.ui.components.ClothLiftShape
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlinx.coroutines.launch

@Composable
internal fun rememberAppIconBitmap(
    repository: StudyAppRepository,
    packageName: String
): ImageBitmap? {
    return remember(packageName) {
        val drawable = repository.getAppIcon(packageName) ?: return@remember null
        drawableToImageBitmap(drawable)
    }
}

private fun drawableToImageBitmap(drawable: Drawable, sizePx: Int = 128): ImageBitmap? {
    return runCatching {
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: sizePx
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: sizePx
        val bitmap = Bitmap.createBitmap(
            w.coerceIn(64, 192),
            h.coerceIn(64, 192),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}

@Composable
internal fun StudyAppIconAvatar(
    repository: StudyAppRepository,
    packageName: String,
    contentDescription: String?,
    size: Dp = 44.dp
) {
    val iconBitmap = rememberAppIconBitmap(repository = repository, packageName = packageName)
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(size)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Apps,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size * 0.55f)
                )
            }
        }
    }
}

@Composable
internal fun StudyAppsSettingsDetailPane(
    cardShape: Shape
) {
    val context = LocalContext.current
    val isKo = isKoreanLocale()
    val scope = rememberCoroutineScope()
    val container = remember(context) { AppContainer.get(context) }
    val repository = container.studyAppRepository
    val registeredApps by repository.registeredApps.collectAsStateWithLifecycle()

    var showPickerDialog by remember { mutableStateOf(false) }
    var launchErrorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        repository.reloadRegisteredApps()
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsClothCard(
            id = "settings_study_apps_overview_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_study_apps_overview_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Apps,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("학습 앱 연결 관리", "Connected Study Apps"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "학습 기록 준비 화면에서 바로 열 외부 인강·학습 앱을 등록합니다.",
                                    "Register lecture or study apps to launch directly from Study Record."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = { showPickerDialog = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("study_apps_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("앱 추가", "Add App"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (registeredApps.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Apps,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = tr("등록된 학습 앱이 없습니다.", "No study apps registered."),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tr(
                                    "상단의 '앱 추가' 버튼을 눌러 기기에 설치된 앱을 선택하세요.",
                                    "Tap 'Add App' above to select from installed apps."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        registeredApps.forEach { app ->
                            val isInstalled = remember(app.packageName) {
                                repository.isPackageLaunchable(app.packageName)
                            }
                            val displayName = remember(app.packageName, app.labelSnapshot) {
                                repository.resolveAppLabel(app.packageName, app.labelSnapshot)
                            }
                            SettingsClothSubTile(
                                id = "study_app_row_${app.packageName}",
                                onClick = {
                                    if (!isInstalled) {
                                        launchErrorMessage = if (isKo) {
                                            "\"$displayName\" 앱이 기기에서 삭제되었거나 실행할 수 없습니다."
                                        } else {
                                            "\"$displayName\" is not installed or cannot be launched."
                                        }
                                    } else {
                                        repository.launchApp(app.packageName).onFailure {
                                            launchErrorMessage = if (isKo) {
                                                "\"$displayName\" 앱을 실행하지 못했습니다."
                                            } else {
                                                "Unable to launch \"$displayName\"."
                                            }
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(24.dp),
                                clothShape = ClothLiftShape.RoundedRect(24.dp),
                                lift = 0.56f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("registered_study_app_${app.packageName}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // 아이콘 위, 앱 이름 아래 세로 카드형 표시 (패키지명 미표시)
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(84.dp)
                                    ) {
                                        StudyAppIconAvatar(
                                            repository = repository,
                                            packageName = app.packageName,
                                            contentDescription = displayName,
                                            size = 44.dp
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isInstalled) {
                                                tr("실행 가능", "Ready to launch")
                                            } else {
                                                tr("기기에서 찾을 수 없음", "Not found on device")
                                            },
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (isInstalled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            }
                                        )
                                        if (!isInstalled) {
                                            Text(
                                                text = tr("앱을 재설치하거나 연결을 해제하세요.", "Reinstall the app or unlink it."),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            if (!isInstalled) {
                                                launchErrorMessage = if (isKo) {
                                                    "\"$displayName\" 앱이 기기에서 삭제되었거나 실행할 수 없습니다."
                                                } else {
                                                    "\"$displayName\" is not installed or cannot be launched."
                                                }
                                            } else {
                                                repository.launchApp(app.packageName).onFailure {
                                                    launchErrorMessage = if (isKo) {
                                                        "\"$displayName\" 앱을 실행하지 못했습니다."
                                                    } else {
                                                        "Unable to launch \"$displayName\"."
                                                    }
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isInstalled) Icons.Default.OpenInNew else Icons.Default.Warning,
                                            contentDescription = tr("실행 테스트", "Test launch"),
                                            tint = if (isInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                repository.unregisterApp(app.packageName)
                                                Toast.makeText(
                                                    context,
                                                    context.tr("연결 해제됨: $displayName", "Unlinked: $displayName"),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = tr("연결 해제", "Unlink app"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPickerDialog) {
        InstalledStudyAppPickerDialog(
            repository = repository,
            registeredPackages = registeredApps.mapTo(hashSetOf()) { it.packageName },
            onToggleApp = { appInfo, isCurrentlyRegistered ->
                scope.launch {
                    if (isCurrentlyRegistered) {
                        repository.unregisterApp(appInfo.packageName)
                    } else {
                        repository.registerApp(appInfo.packageName, appInfo.label)
                    }
                }
            },
            onDismiss = { showPickerDialog = false }
        )
    }

    if (launchErrorMessage != null) {
        AlertDialog(
            onDismissRequest = { launchErrorMessage = null },
            title = { Text(tr("앱 실행 불가", "Cannot Launch App")) },
            text = { Text(launchErrorMessage ?: "") },
            confirmButton = {
                TextButton(
                    onClick = { launchErrorMessage = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(tr("확인", "OK"))
                }
            }
        )
    }
}

@Composable
private fun InstalledStudyAppPickerDialog(
    repository: StudyAppRepository,
    registeredPackages: Set<String>,
    onToggleApp: (LaunchableAppInfo, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var installedApps by remember { mutableStateOf<List<LaunchableAppInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        isLoading = true
        installedApps = repository.queryLaunchableApps()
        isLoading = false
    }

    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter { it.label.lowercase().contains(q) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("설치된 앱에서 추가", "Add from Installed Apps"),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(tr("앱 이름 검색", "Search app name")) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = tr("검색어 지우기", "Clear search")
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    filteredApps.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("표시할 실행 가능 앱이 없습니다.", "No launchable apps found."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                val isRegistered = app.packageName in registeredPackages
                                Surface(
                                    color = if (isRegistered) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                    border = if (isRegistered) {
                                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    } else {
                                        null
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 92.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .semantics(mergeDescendants = true) {}
                                        .clickable { onToggleApp(app, isRegistered) }
                                        .testTag("installed_app_item_${app.packageName}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isRegistered) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = tr("등록됨", "Registered"),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .align(Alignment.TopEnd)
                                            )
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            StudyAppIconAvatar(
                                                repository = repository,
                                                packageName = app.packageName,
                                                contentDescription = null,
                                                size = 42.dp
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = app.label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (isRegistered) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(tr("완료", "Done"))
            }
        }
    )
}
