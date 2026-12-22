package com.example.ui.screens

import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticProfilePresets
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import com.example.utils.tr
import kotlin.math.roundToInt

@Composable
fun AmbientOnlyScreen(
    ambientEnabled: Boolean,
    onAmbientEnabledToggle: (Boolean) -> Unit,
    ambientIntensity: Float,
    onAmbientIntensityChange: (Float) -> Unit,
    ambientColorPalette: Int,
    onAmbientColorPaletteSelect: (Int) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onExit()
    }

    var showFabMenu by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600
    val fabBottomPadding = if (isWideScreen) 32.dp else configuration.screenHeightDp.dp * 0.10f
    val fabEndPadding = if (isWideScreen) 32.dp else 16.dp

    // Manage intensity text field state
    var intensityText by remember(ambientIntensity) { 
        mutableStateOf(TextFieldValue(((ambientIntensity * 100).roundToInt()).toString())) 
    }

    Scaffold(
        floatingActionButton = {
            Column(
                modifier = Modifier
                    .imePadding()
                    .padding(bottom = fabBottomPadding, end = fabEndPadding),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ViscoelasticAnimatedVisibility(
                    visible = showFabMenu,
                    profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
                    scaleFrom = 0.80f
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Title
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = tr("앰비언트 상세 설정", "Ambient Settings"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        // Ambient Enabled Toggle
                        Surface(
                            onClick = { onAmbientEnabledToggle(!ambientEnabled) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 6.dp,
                            modifier = Modifier.height(56.dp).wrapContentWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LightMode,
                                    contentDescription = tr("앰비언트 활성화", "Toggle ambient"),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (ambientEnabled) tr("앰비언트 끄기", "Turn Off Ambient") else tr("앰비언트 켜기", "Turn On Ambient"),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        // Ambient Intensity
                        if (ambientEnabled) {
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = 6.dp,
                                modifier = Modifier.wrapContentSize().widthIn(min = 200.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.SettingsBrightness,
                                                contentDescription = tr("밝기", "Intensity"),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = tr("강도:", "Intensity:"),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }

                                        // Editable Intensity Percentage
                                        val emptyTextToolbar = object : androidx.compose.ui.platform.TextToolbar {
                                            override fun hide() {}
                                            override fun showMenu(rect: androidx.compose.ui.geometry.Rect, onCopyRequested: (() -> Unit)?, onPasteRequested: (() -> Unit)?, onCutRequested: (() -> Unit)?, onSelectAllRequested: (() -> Unit)?) {}
                                            override val status: androidx.compose.ui.platform.TextToolbarStatus = androidx.compose.ui.platform.TextToolbarStatus.Hidden
                                        }

                                        CompositionLocalProvider(
                                            LocalTextSelectionColors provides TextSelectionColors(
                                                handleColor = Color.Transparent,
                                                backgroundColor = Color.Transparent
                                            ),
                                            androidx.compose.ui.platform.LocalTextToolbar provides emptyTextToolbar
                                        ) {
                                            TextField(
                                                value = intensityText,
                                                onValueChange = { newVal ->
                                                    if (newVal.text.length <= 3 && newVal.text.all { it.isDigit() }) {
                                                        intensityText = newVal
                                                        val value = newVal.text.toIntOrNull() ?: 0
                                                        onAmbientIntensityChange(value / 100f)
                                                    }
                                                },
                                                modifier = Modifier
                                                    .width(80.dp) // Increased width for 100% and better display
                                                    .height(48.dp),
                                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                    textAlign = TextAlign.Center,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                colors = TextFieldDefaults.colors(
                                                    unfocusedContainerColor = Color.Transparent,
                                                    focusedContainerColor = Color.Transparent,
                                                    cursorColor = Color.Transparent,
                                                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                                                    unfocusedIndicatorColor = Color.Transparent
                                                ),
                                                suffix = {
                                                    Text(
                                                        "%",
                                                        style = MaterialTheme.typography.bodyLarge.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    )
                                                },
                                                singleLine = true
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Slider(
                                        value = ambientIntensity,
                                        onValueChange = onAmbientIntensityChange,
                                        valueRange = 0.1f..2.0f,
                                        modifier = Modifier.width(if (isWideScreen) 300.dp else 200.dp) // Responsive width
                                    )
                                }
                            }
 
                            // Ambient Color Palette & Detailed Settings
                            var showColorDetails by remember { mutableStateOf(false) }
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = 6.dp,
                                modifier = Modifier.wrapContentSize().widthIn(min = 200.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.ColorLens,
                                                contentDescription = tr("색상", "Color"),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = tr("색상 테마", "Color Theme"),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        
                                        IconButton(onClick = { showColorDetails = !showColorDetails }) {
                                            Icon(
                                                imageVector = if (showColorDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = tr("상세 설정", "More details"),
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        listOf(
                                            tr("기본", "Default"),
                                            tr("따뜻한", "Warm"),
                                            tr("차가운", "Cool"),
                                            tr("단색", "Mono")
                                        ).forEachIndexed { index, label ->
                                            FilterChip(
                                                selected = ambientColorPalette == index,
                                                onClick = { onAmbientColorPaletteSelect(index) },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                    
                                    ViscoelasticAnimatedVisibility(
                                        visible = showColorDetails,
                                        expandHeight = true
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(top = 16.dp).fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                                            Text(
                                                text = tr("상세 색상 수정 (준비 중)", "Custom Colors (Coming Soon)"),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                            )
                                            // Future implementation of custom color pickers could go here
                                            Text(
                                                text = tr(
                                                    "향후 업데이트에서 사용자 지정 RGB 색상 및 그라데이션 설정을 지원할 예정입니다.",
                                                    "Custom RGB colors and gradient controls will be supported in a future update."
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Exit Button
                        Surface(
                            onClick = {
                                showFabMenu = false
                                onExit()
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            shadowElevation = 6.dp,
                            modifier = Modifier.height(56.dp).wrapContentWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxHeight().padding(horizontal = 20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ExitToApp,
                                    contentDescription = tr("나가기", "Exit"),
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = tr("앰비언트 모드 종료", "Exit Ambient Mode"),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Main Toggle FAB
                FloatingActionButton(
                    onClick = { showFabMenu = !showFabMenu },
                    containerColor = if (showFabMenu) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (showFabMenu) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (showFabMenu) Icons.Default.Close else Icons.Default.ColorLens,
                        contentDescription = if (showFabMenu) tr("닫기", "Close") else tr("설정", "Settings"),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        // Empty content, just letting the background shine through
        Box(
            modifier = modifier.fillMaxSize().padding(innerPadding).clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            ) {
                if (showFabMenu) showFabMenu = false
            }
        )
    }
}
