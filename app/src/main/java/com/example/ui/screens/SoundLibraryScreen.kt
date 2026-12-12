package com.example.ui.screens

import androidx.activity.compose.BackHandler
import com.example.ui.utils.ViscoelasticAnimatedVisibility
import com.example.ui.utils.ViscoelasticProfilePresets
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CustomSound
import com.example.ui.components.AppDesignDimensions
import com.example.ui.components.BasePageHeader
import com.example.ui.components.BasePageLayout
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.StandardContentCard
import com.example.ui.components.TopSafeZoneSpacer
import com.example.ui.components.clothLiftElement
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.example.utils.tr

@Composable
fun SoundLibraryScreen(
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
    var searchQuery by remember { mutableStateOf("") }
    var isExpanded by remember { mutableStateOf(true) }

    BackHandler(enabled = searchQuery.isNotEmpty()) {
        searchQuery = ""
    }
    val filteredSounds by remember(customSounds, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim()
            if (q.isEmpty()) {
                customSounds
            } else {
                customSounds.asSequence()
                    .filter { it.name.contains(q, ignoreCase = true) }
                    .toList()
            }
        }
    }

    var showFabMenu by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600
    val fabBottomPadding = if (isWideScreen) 24.dp else (configuration.screenHeightDp.dp * 0.12f).coerceAtLeast(112.dp)
    val fabEndPadding = if (isWideScreen) 16.dp else 4.dp
    val isDarkClothFab = MaterialTheme.colorScheme.background.red * 0.299f +
        MaterialTheme.colorScheme.background.green * 0.587f +
        MaterialTheme.colorScheme.background.blue * 0.114f < 0.5f
    val fabBg = if (isDarkClothFab) Color(0xE61C1E24) else Color(0xF6FFFFFF)
    val fabActiveBg = if (isDarkClothFab) Color(0xF2272A32) else Color(0xFAF2F2F2)
    val fabBorder = if (isDarkClothFab) Color(0x36FFFFFF) else Color(0x1E000000)
    val speedDialPillBg = if (isDarkClothFab) Color(0xEE181A20) else Color(0xF6FFFFFF)
    val speedDialPillBorder = if (isDarkClothFab) Color(0x2EFFFFFF) else Color(0x1A000000)
    val speedDialTextTint = MaterialTheme.colorScheme.onSurface

    BasePageLayout(
        floatingActionButton = {
            Column(
                modifier = Modifier.padding(bottom = fabBottomPadding, end = fabEndPadding),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ViscoelasticAnimatedVisibility(
                    visible = showFabMenu,
                    profile = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION,
                    scaleFrom = 0.80f
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Button 1: 음원 추가 (.mp3/.wav)
                        Surface(
                            onClick = {
                                showFabMenu = false
                                onImportAudioFile()
                            },
                            shape = RoundedCornerShape(24.dp),
                            color = speedDialPillBg,
                            border = BorderStroke(1.dp, speedDialPillBorder),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .wrapContentWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = tr("음원 추가 (.mp3/.wav)", "Add Audio (.mp3/.wav)"),
                                    tint = speedDialTextTint,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tr("음원 추가 (.mp3/.wav)", "Add Audio (.mp3/.wav)"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = speedDialTextTint
                                )
                            }
                        }

                        // Button 2: 라이브러리 백업
                        Surface(
                            onClick = {
                                showFabMenu = false
                                onExportCustomSounds()
                            },
                            shape = RoundedCornerShape(24.dp),
                            color = speedDialPillBg,
                            border = BorderStroke(1.dp, speedDialPillBorder),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .wrapContentWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = tr("라이브러리 백업", "Backup Library"),
                                    tint = speedDialTextTint,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tr("라이브러리 백업", "Backup Library"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = speedDialTextTint
                                )
                            }
                        }
                    }
                }

                // Main Toggle FAB (사운드 탭과 통일된 ClothLift 원형 버튼)
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .graphicsLayer {
                            clip = false
                            compositingStrategy = CompositingStrategy.Auto
                        }
                        .clothLiftElement(
                            id = "sound_lib_main_fab",
                            shape = ClothLiftShape.Circle,
                            lift = if (showFabMenu) 1.20f else 1.08f,
                            isExpandedDrag = showFabMenu,
                            clipOutInterior = true
                        )
                        .clip(CircleShape)
                        .background(if (showFabMenu) fabActiveBg else fabBg)
                        .clickable { showFabMenu = !showFabMenu },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (showFabMenu) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = if (showFabMenu) tr("닫기", "Close") else tr("추가", "Add"),
                        tint = speedDialTextTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = AppDesignDimensions.BottomNavContentPadding, top = 0.dp)
        ) {
            item {
                TopSafeZoneSpacer()
                BasePageHeader(
                    title = tr("사운드 목록", "Sound Library"),
                    description = tr("내 스마트폰의 .mp3, .wav 파일이나 프리셋 음원을 관리합니다.", "Manage local .mp3, .wav files and preset sounds.")
                )
            }

            item {
                SoundLibraryAccordionCard(
                    cardShape = RoundedCornerShape(40.dp),
                    customSounds = customSounds,
                    filteredSounds = filteredSounds,
                    soundSearchQuery = searchQuery,
                    onSoundSearchQueryChange = { searchQuery = it },
                    isExpanded = isExpanded,
                    onToggleExpanded = { isExpanded = !isExpanded },
                    isTestingSound = isTestingSound,
                    testingSoundUri = testingSoundUri,
                    onTestPlaySound = onTestPlaySound,
                    onStopTestSound = onStopTestSound,
                    onImportAudioFile = onImportAudioFile,
                    onExportCustomSounds = onExportCustomSounds,
                    onDeleteCustomSound = onDeleteCustomSound
                )
            }
        }
    }
}

/**
 * 🎵 사운드 라이브러리 목록 항목 모듈 (Sound Library List Module)
 */
@Composable
fun SoundLibraryListModule(
    sound: CustomSound,
    isTestingSound: Boolean,
    testingSoundUri: String? = null,
    onTestPlaySound: (String, Float) -> Unit,
    onStopTestSound: () -> Unit,
    onDeleteCustomSound: (CustomSound) -> Unit,
    modifier: Modifier = Modifier
) {
    val isThisPlaying = isTestingSound && testingSoundUri == sound.uriPath
    SoundLibraryPillItem(
        sound = sound,
        isPlaying = isThisPlaying,
        onTogglePlay = {
            if (isThisPlaying) {
                onStopTestSound()
            } else {
                onTestPlaySound(sound.uriPath, 0.8f)
            }
        },
        onDelete = { onDeleteCustomSound(sound) },
        modifier = modifier
    )
}
