package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ClothLiftShape
import com.example.ui.screens.timer.CsatThemePref
import com.example.ui.utils.NavHapticHelper
import com.example.utils.isKoreanLocale
import com.example.utils.tr
import kotlin.math.roundToInt

@Composable
internal fun DisplayThemeDetailPane(
    cardShape: Shape,
    themeMode: Int,
    onThemeModeSelected: (Int) -> Unit,
    dynamicColorEnabled: Boolean,
    onDynamicColorToggle: (Boolean) -> Unit,
    ambientEnabled: Boolean,
    onAmbientEnabledToggle: (Boolean) -> Unit,
    ambientIntensity: Float,
    onAmbientIntensityChange: (Float) -> Unit,
    ambientColorPalette: Int,
    onAmbientColorPaletteSelect: (Int) -> Unit,
    onEnterAmbientOnlyMode: () -> Unit,
    csatThemePref: CsatThemePref = CsatThemePref.AUTO,
    onSelectCsatTheme: (CsatThemePref) -> Unit = {},
    mainBellBlurAnim: Boolean = true,
    onToggleMainBlur: (Boolean) -> Unit = {},
    prepBellBlurAnim: Boolean = true,
    onTogglePrepBlur: (Boolean) -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 1. 화면 테마 모드 선택 카드 (Tier-1 ClothLift + 내부 선택 타일 Tier-2 ClothLift)
        SettingsClothCard(
            id = "settings_display_theme_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = tr("화면 테마 모드", "Theme Mode"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                val isKo = isKoreanLocale()
                val themeOptions = remember(isKo) {
                    listOf(
                        Triple(0, if (isKo) "시스템 설정 따름" else "System Default", Icons.Default.DesktopWindows),
                        Triple(1, if (isKo) "라이트 모드" else "Light Mode", Icons.Default.LightMode),
                        Triple(2, if (isKo) "다크 모드" else "Dark Mode", Icons.Default.DarkMode)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    themeOptions.forEach { (modeCode, title, icon) ->
                        val isSelected = themeMode == modeCode
                        SettingsClothSubTile(
                            id = "settings_theme_opt_$modeCode",
                            onClick = { onThemeModeSelected(modeCode) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp),
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.58f,
                            isSelected = isSelected
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onThemeModeSelected(modeCode) },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.onSurface,
                                        unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. 동적 색상 알약형 카드
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SettingsClothCard(
                id = "settings_dynamic_color_card",
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                clothShape = ClothLiftShape.Pill,
                lift = 0.98f
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ColorLens,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("동적 색상 (Dynamic Color)", "Dynamic Color"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "기기 배경화면의 컬러 팔레트를 앱 전체 UI에 실시간 적용합니다.",
                                    "Applies your device wallpaper color palette across the app in real time."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Switch(
                        checked = dynamicColorEnabled,
                        onCheckedChange = onDynamicColorToggle,
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }
            }
        }

        // 3. 하위 기능: 앰비언트 배경 섹션 카드 (Tier-1 ClothLift + 내부 Tier-2 ClothLift 알약 타일)
        var showAmbientSubSection by remember { mutableStateOf(true) }
        var showAmbientPaletteAccordion by remember { mutableStateOf(true) }
        SettingsClothCard(
            id = "settings_theme_ambient_subcard",
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .testTag("settings_theme_ambient_subcard"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalSplitStretch = true,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Surface(
                    onClick = { showAmbientSubSection = !showAmbientSubSection },
                    color = Color.Transparent,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .settingsClothPill(
                                        id = "settings_theme_ambient_header_icon",
                                        lift = 0.50f,
                                        shape = ClothLiftShape.Circle
                                    )
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ColorLens,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tr("앰비언트 배경", "Ambient Background"),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.settingsClothPill(
                                            id = "settings_theme_ambient_status_badge",
                                            lift = 0.48f
                                        )
                                    ) {
                                        Text(
                                            text = if (ambientEnabled) tr("켜짐 ${(ambientIntensity * 100).toInt()}%", "On ${(ambientIntensity * 100).toInt()}%") else tr("꺼짐", "Off"),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = tr(
                                        "파스텔 배경 효과, 강도, 색상 팔레트 및 단독 모드를 설정합니다.",
                                        "Configure pastel flow effect, intensity, palette, and standalone mode."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (showAmbientSubSection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showAmbientSubSection) tr("앰비언트 설정 접기", "Collapse ambient settings") else tr("앰비언트 설정 펼치기", "Expand ambient settings"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                com.example.ui.utils.ViscoelasticAnimatedVisibility(
                    visible = showAmbientSubSection,
                    expandHeight = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        // 3-1. 앰비언트 효과 활성화 알약 타일
                        SettingsClothSubTile(
                            id = "settings_ambient_enable_card",
                            modifier = Modifier.fillMaxWidth(),
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.60f,
                            isSelected = ambientEnabled
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("앰비언트 효과 활성화", "Enable Ambient Effect"),
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = tr(
                                            "화면 바탕에 은은하게 흐르는 파스텔 액체 배경을 활성화합니다.",
                                            "Enables a subtle flowing pastel background across screens."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Switch(
                                    checked = ambientEnabled,
                                    onCheckedChange = onAmbientEnabledToggle,
                                    colors = SwitchDefaults.colors(
                                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        uncheckedThumbColor = MaterialTheme.colorScheme.outline
                                    )
                                )
                            }
                        }

                        if (ambientEnabled) {
                            // 3-2. 앰비언트 효과 강도 타일
                            SettingsClothSubTile(
                                id = "settings_ambient_intensity_card",
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(28.dp),
                                clothShape = ClothLiftShape.RoundedRect(28.dp),
                                lift = 0.60f,
                                verticalArrangement = Arrangement.Top
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 14.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = tr("앰비언트 효과 강도", "Ambient Intensity"),
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.settingsClothPill(
                                                id = "settings_ambient_pct_badge",
                                                lift = 0.50f
                                            )
                                        ) {
                                            Text(
                                                text = "${(ambientIntensity * 100).roundToInt()}%",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    SettingsClothSlider(
                                        value = ambientIntensity,
                                        onValueChange = onAmbientIntensityChange,
                                        valueRange = 0.2f..1.5f,
                                        steps = 12
                                    )
                                }
                            }

                            // 3-3. 앰비언트 색상 지정 타일
                            SettingsClothSubTile(
                                id = "settings_ambient_palette_card",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 60.dp),
                                shape = RoundedCornerShape(28.dp),
                                clothShape = ClothLiftShape.RoundedRect(28.dp),
                                lift = 0.60f,
                                verticalSplitStretch = true,
                                verticalArrangement = Arrangement.Top
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                                    Surface(
                                        onClick = { showAmbientPaletteAccordion = !showAmbientPaletteAccordion },
                                        color = Color.Transparent,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("앰비언트 색상 지정", "Ambient Color Palette"),
                                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = tr(
                                                        "기본값은 동적 색상과 연동되며, 선택한 커스텀 파스텔 팔레트가 적용됩니다.",
                                                        "Syncs with Dynamic Color by default, or uses a custom pastel palette."
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = if (showAmbientPaletteAccordion) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = if (showAmbientPaletteAccordion) tr("접기", "Collapse") else tr("펼치기", "Expand"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    com.example.ui.utils.ViscoelasticAnimatedVisibility(
                                        visible = showAmbientPaletteAccordion,
                                        expandHeight = true
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 12.dp, bottom = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(11.dp)
                                        ) {
                                            com.example.ui.components.AmbientPalettes.PALETTES.forEachIndexed { index, palette ->
                                                val isSelected = (ambientColorPalette == index)
                                                SettingsClothSubTile(
                                                    id = "settings_ambient_pal_$index",
                                                    onClick = { onAmbientColorPaletteSelect(index) },
                                                    shape = CircleShape,
                                                    clothShape = ClothLiftShape.Pill,
                                                    lift = 0.54f,
                                                    isSelected = isSelected,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 50.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            RadioButton(
                                                                selected = isSelected,
                                                                onClick = { onAmbientColorPaletteSelect(index) },
                                                                colors = RadioButtonDefaults.colors(
                                                                    selectedColor = MaterialTheme.colorScheme.onSurface,
                                                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            )
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                text = palette.localizedName(),
                                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                                                ),
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                        }

                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            val c1 = if (index == 0) MaterialTheme.colorScheme.primary else palette.primary
                                                            val c2 = if (index == 0) MaterialTheme.colorScheme.secondary else palette.secondary
                                                            val c3 = if (index == 0) MaterialTheme.colorScheme.tertiary else palette.tertiary
                                                            Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(c1))
                                                            Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(c2))
                                                            Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(c3))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3-4. 앰비언트 상세 설정 (단독 모드) 알약 타일
                        SettingsClothSubTile(
                            id = "settings_ambient_standalone_cta",
                            onClick = {
                                if (!ambientEnabled) {
                                    onAmbientEnabledToggle(true)
                                }
                                onEnterAmbientOnlyMode()
                            },
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = 0.60f,
                            isSelected = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SettingsSuggest,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("앰비언트 상세 설정 (단독 모드)", "Ambient Detail Setup (Standalone)"),
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = tr(
                                            "앰비언트 강도 직접 입력 및 상세 옵션을 제어할 수 있는 전용 모드로 진입합니다.",
                                            "Open full-screen preview to fine-tune intensity and color presets."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1.02 타종 화면 테마 카드 (자동 / 라이트 / 다크 / 세피아)
        SettingsClothCard(
            id = "settings_display_bell_theme_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_display_bell_theme_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ColorLens,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("타종 화면 테마", "Bell Screen Theme"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "타종 및 스톱워치 화면에 적용되는 전용 테마를 선택합니다.",
                                "Choose a dedicated theme for the bell and stopwatch screens."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                val bellThemeOptions = listOf(
                    CsatThemePref.AUTO to tr("자동", "Auto"),
                    CsatThemePref.LIGHT to tr("라이트", "Light"),
                    CsatThemePref.DARK to tr("다크", "Dark"),
                    CsatThemePref.SEPIA to tr("세피아", "Sepia")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    bellThemeOptions.forEach { (pref, label) ->
                        val isSel = csatThemePref == pref
                        SettingsClothSubTile(
                            id = "settings_bell_theme_${pref.key}",
                            onClick = { onSelectCsatTheme(pref) },
                            shape = CircleShape,
                            clothShape = ClothLiftShape.Pill,
                            lift = if (isSel) 0.64f else 0.52f,
                            isSelected = isSel,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_bell_theme_${pref.key}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSel) FontWeight.ExtraBold else FontWeight.Medium
                                    ),
                                    color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1.03 시계 및 타종 시각 효과 카드 (본령/준비령 블러 + 시계 바늘 조작 안내)
        SettingsClothCard(
            id = "settings_display_bell_effects_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_display_bell_effects_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            val blurSwitchColors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                checkedThumbColor = MaterialTheme.colorScheme.primary,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                checkedBorderColor = Color.Transparent,
                uncheckedBorderColor = Color.Transparent
            )
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("시계 및 타종 시각 효과", "Clock & Bell Visual Effects"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "타종 임박 시 배경 블러 애니메이션과 시계 바늘 조작 안내를 확인합니다.",
                                "Configure pre-bell blur animations and clock hand controls."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 본령 종료 전 블러 애니메이션
                SettingsClothSubTile(
                    id = "settings_main_blur_tile",
                    onClick = { onToggleMainBlur(!mainBellBlurAnim) },
                    shape = RoundedCornerShape(24.dp),
                    clothShape = ClothLiftShape.RoundedRect(24.dp),
                    lift = 0.56f,
                    isSelected = mainBellBlurAnim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_main_blur_tile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("본령 종료 전 블러 애니메이션", "Pre-End Blur Animation (Main)"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tr(
                                    "종료 10분~1분 전 +10%, 1분~10초 전 +40%, 10초~0초 +90% 연속 강화 후 타종 시 완화",
                                    "Gradually increases glow +10% (10m–1m), +40% (1m–10s), +90% (10s–0s) before bell"
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = mainBellBlurAnim,
                            onCheckedChange = onToggleMainBlur,
                            colors = blurSwitchColors
                        )
                    }
                }

                // 준비령 종료 전 블러 애니메이션
                SettingsClothSubTile(
                    id = "settings_prep_blur_tile",
                    onClick = { onTogglePrepBlur(!prepBellBlurAnim) },
                    shape = RoundedCornerShape(24.dp),
                    clothShape = ClothLiftShape.RoundedRect(24.dp),
                    lift = 0.56f,
                    isSelected = prepBellBlurAnim,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_prep_blur_tile")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("준비령 종료 전 블러 애니메이션", "Pre-Start Blur Animation (Prep)"),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tr(
                                    "본령 시작 1분~10초 전 +10%, 10초~0초 +40% 연속 강화 후 타종 시 완화",
                                    "Gradually increases glow +10% (1m–10s) and +40% (10s–0s) before main bell"
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
                            checked = prepBellBlurAnim,
                            onCheckedChange = onTogglePrepBlur,
                            colors = blurSwitchColors
                        )
                    }
                }

                // 시계 바늘 조작 안내 (정보 표시)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = tr("시계 바늘 조작 안내", "Clock Hand Control Tip"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "타종 실행 중 시침·분침·초침을 길게 눌러 드래그하면 원하는 시각으로 이동할 수 있습니다.",
                                    "Long-press and drag the hour, minute, or second hand while running to seek time."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioSettingsDetailPane(
    cardShape: Shape,
    audioStreamUsageMode: String,
    onAudioStreamUsageModeChange: (String) -> Unit,
    defaultVolume: Float,
    onDefaultVolumeChange: (Float) -> Unit,
    isTestingSound: Boolean,
    onTestPlaySound: (String, Float) -> Unit,
    onStopTestSound: () -> Unit
) {
    val volumePercent = (defaultVolume * 100f).roundToInt()

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // 1. 오디오 출력 스트림 선택 카드
        SettingsClothCard(
            id = "settings_audio_stream_card",
            modifier = Modifier.fillMaxWidth(),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .settingsClothPill(
                                id = "settings_audio_stream_icon",
                                lift = 0.50f,
                                shape = ClothLiftShape.Circle
                            )
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = if (audioStreamUsageMode == "USAGE_ALARM")
                            tr("표준 알람 스트림 호환 모드 (USAGE_ALARM)", "Standard Alarm Stream Mode (USAGE_ALARM)")
                        else
                            tr("미디어 오디오 스트림 특화 모드 (USAGE_MEDIA)", "Media Audio Stream Mode (USAGE_MEDIA)"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (audioStreamUsageMode == "USAGE_ALARM")
                        tr(
                            "• Android 16/17 표준 알람 스트림(USAGE_ALARM)으로 재생하여 방해금지(DND) 우회 및 시스템 알람 볼륨과 동기화합니다.\n" +
                            "• 블루투스/유선 기기 지정 시에도 AudioDeviceResolver가 우선 라우팅을 수행합니다.",
                            "• Plays on Android 16/17 standard alarm stream (USAGE_ALARM) to bypass DND and sync with system alarm volume.\n" +
                            "• AudioDeviceResolver still routes to your selected Bluetooth/wired output."
                        )
                    else
                        tr(
                            "• 소리 출력 시 [알람 음량] 대신 [미디어/음악 음량](USAGE_MEDIA) 스트림으로 즉각 최대 음량 제어 및 재생을 수행합니다.\n" +
                            "• 이어폰, 헤드폰, 블루투스 스피커 연결 시에도 미디어 오디오로 출력이 유연하게 연동됩니다.",
                            "• Plays via the Media/Music stream (USAGE_MEDIA) instead of Alarm volume for smooth volume control.\n" +
                            "• Seamlessly outputs through earbuds, headphones, and Bluetooth speakers."
                        ),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val mediaSelected = audioStreamUsageMode != "USAGE_ALARM"
                    SettingsClothSubTile(
                        id = "settings_audio_chip_media",
                        onClick = { onAudioStreamUsageModeChange("USAGE_MEDIA") },
                        shape = RoundedCornerShape(22.dp),
                        clothShape = ClothLiftShape.RoundedRect(22.dp),
                        lift = if (mediaSelected) 0.66f else 0.54f,
                        isSelected = mediaSelected,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_audio_chip_media")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (mediaSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        )
                                )
                                Text(
                                    text = tr("미디어 스트림 (기본)", "Media Stream (Default)"),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (mediaSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (mediaSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "USAGE_MEDIA",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mediaSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                maxLines = 1
                            )
                        }
                    }

                    val alarmSelected = audioStreamUsageMode == "USAGE_ALARM"
                    SettingsClothSubTile(
                        id = "settings_audio_chip_alarm",
                        onClick = { onAudioStreamUsageModeChange("USAGE_ALARM") },
                        shape = RoundedCornerShape(22.dp),
                        clothShape = ClothLiftShape.RoundedRect(22.dp),
                        lift = if (alarmSelected) 0.66f else 0.54f,
                        isSelected = alarmSelected,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_audio_chip_alarm")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (alarmSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        )
                                )
                                Text(
                                    text = tr("알람 스트림 (호환)", "Alarm Stream (Compat)"),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (alarmSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (alarmSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "USAGE_ALARM",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (alarmSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 2. 기본 알람 미디어 음량 카드 (상단 카드와 일체감 있는 RoundedRect + 전용 캡슐 슬라이더 + 비간섭 미리듣기 바)
        SettingsClothCard(
            id = "settings_audio_volume_card",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_audio_volume_card"),
            shape = cardShape,
            clothShape = ClothLiftShape.RoundedRect(40.dp),
            lift = 0.98f,
            verticalArrangement = Arrangement.Top
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .settingsClothPill(
                                    id = "settings_audio_volume_icon",
                                    lift = 0.50f,
                                    shape = ClothLiftShape.Circle
                                )
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("기본 알람 미디어 음량", "Default Media Volume"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr("새 알람 생성 및 미리듣기 기본 출력 볼륨", "Default volume for new schedules and previews"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.settingsClothPill(
                            id = "settings_audio_volume_pct_badge",
                            lift = 0.54f
                        )
                    ) {
                        Text(
                            text = "${volumePercent}%",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                SettingsClothSlider(
                    value = defaultVolume,
                    onValueChange = onDefaultVolumeChange,
                    valueRange = 0.0f..1.0f,
                    showPercentageScale = true,
                    modifier = Modifier.testTag("settings_audio_volume_slider")
                )

                Spacer(modifier = Modifier.height(16.dp))

                SettingsClothSubTile(
                    id = "settings_audio_preview_btn",
                    onClick = {
                        if (isTestingSound) {
                            onStopTestSound()
                        } else {
                            onTestPlaySound("builtin_chime", defaultVolume)
                        }
                    },
                    shape = CircleShape,
                    clothShape = ClothLiftShape.Pill,
                    lift = if (isTestingSound) 0.66f else 0.58f,
                    isSelected = isTestingSound,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_audio_preview_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isTestingSound) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (isTestingSound) tr("미리듣기 정지", "Stop preview") else tr("소리 미리듣기", "Preview sound"),
                            tint = if (isTestingSound) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isTestingSound) tr("미리듣기 재생 중 · 탭하여 정지", "Playing preview · Tap to stop") else tr("소리 미리듣기 (${volumePercent}%)", "Preview Sound (${volumePercent}%)"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * 통합 진동 및 햅틱 세부정보 패널:
 * 외곽 카드(Tier-1 ClothLift)와 내부 마스터 알약·세부 진동 선택 타일(Tier-2 ClothLift)에
 * 다층 입체 음영을 적용합니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VibrationSettingsDetailPane(
    cardShape: Shape,
    defaultVibrate: Boolean,
    onDefaultVibrateToggle: (Boolean) -> Unit,
    enableHapticOnToggle: Boolean,
    onEnableHapticOnToggleToggle: (Boolean) -> Unit,
    onUnifiedVibrationMasterToggle: (Boolean) -> Unit
) {
    val localView = LocalView.current
    val haptic = LocalHapticFeedback.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isMasterEnabled = defaultVibrate || enableHapticOnToggle
    val statusBadgeText = when {
        defaultVibrate && enableHapticOnToggle -> tr("전체 사용 중", "All On")
        defaultVibrate || enableHapticOnToggle -> tr("선택 항목 사용 중", "Partial")
        else -> tr("꺼짐", "Off")
    }
    val masterTileShape = remember { RoundedCornerShape(28.dp) }
    val iconCircleBg = if (isDark) Color(0xFF28292F) else Color(0xFFFFFFFF)
    val badgeBg = if (isDark) Color(0xFF2B2C32) else Color(0xFFEEEEEE)

    SettingsClothCard(
        id = "settings_unified_vibration_card",
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_unified_vibration_card"),
        shape = cardShape,
        clothShape = ClothLiftShape.RoundedRect(40.dp),
        lift = 0.98f
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // 1. 통합 진동 마스터 제어 카드 (Tier-2 ClothLift, 둥근 사각형으로 다중 줄/배지 깨짐 방지)
            SettingsClothSubTile(
                id = "settings_vibration_master_header",
                shape = masterTileShape,
                clothShape = ClothLiftShape.RoundedRect(28.dp),
                lift = 0.62f,
                isSelected = isMasterEnabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = iconCircleBg,
                        modifier = Modifier
                            .size(44.dp)
                            .settingsClothPill(
                                id = "settings_vibration_master_icon",
                                lift = 0.44f,
                                shape = ClothLiftShape.Circle
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Vibration,
                                contentDescription = null,
                                tint = if (isMasterEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("통합 진동 사용", "Master Vibration"),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = CircleShape,
                                color = badgeBg
                            ) {
                                Text(
                                    text = statusBadgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isMasterEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = tr(
                                "알람 진동과 내비게이션·터치 햅틱을 통합 제어합니다.",
                                "Controls both schedule vibration and touch/navigation haptics."
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Switch(
                        checked = isMasterEnabled,
                        onCheckedChange = { enabled ->
                            onUnifiedVibrationMasterToggle(enabled)
                            if (enabled) {
                                NavHapticHelper.performNavTabSwitchHaptic(
                                    view = localView,
                                    haptic = haptic,
                                    enabled = true,
                                    isGestureStep = false,
                                    targetTab = 5
                                )
                            }
                        },
                        modifier = Modifier.testTag("settings_vibration_master_switch"),
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer,
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            uncheckedThumbColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = tr("세부 진동 항목 선택", "Detailed Vibration Options"),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))

            // 세부 선택 1: 알람 동시 진동 실행
            VibrationSubOptionTile(
                icon = Icons.Default.NotificationsActive,
                title = tr("알람 동시 진동 실행", "Vibrate with Schedules"),
                description = tr(
                    "알람 및 타종 소리 재생 시 진동 패턴을 함께 울립니다. 해제하면 모든 알람 울림의 진동이 차단됩니다.",
                    "Vibrates along with schedule/bell sounds. Disable to mute all schedule vibrations."
                ),
                selected = defaultVibrate,
                testTag = "settings_vibrate_alarm_option",
                onToggle = { next ->
                    onDefaultVibrateToggle(next)
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 세부 선택 2: 내비게이션('타종'·'그룹'·'설정') 및 터치 햅틱 피드백
            VibrationSubOptionTile(
                icon = Icons.Default.TouchApp,
                title = tr("내비게이션 및 터치 햅틱 피드백", "Navigation & Touch Haptics"),
                description = tr(
                    "'타종' · '그룹' · '설정' 3아이콘 내비게이션 탭별 진동 패턴, 슬라이드 탐색 및 알람 스위치 조작 시 미세 진동(Haptic)을 제공합니다.",
                    "Provides subtle haptic feedback when switching tabs, swiping, and toggling switches."
                ),
                selected = enableHapticOnToggle,
                testTag = "settings_vibrate_haptic_option",
                onToggle = { next ->
                    onEnableHapticOnToggleToggle(next)
                    if (next) {
                        NavHapticHelper.performNavTabSwitchHaptic(
                            view = localView,
                            haptic = haptic,
                            enabled = true,
                            isGestureStep = false,
                            targetTab = 5
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun VibrationSubOptionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    selected: Boolean,
    testTag: String,
    onToggle: (Boolean) -> Unit
) {
    val tileShape = remember { RoundedCornerShape(26.dp) }

    SettingsClothSubTile(
        id = "settings_vib_tile_$testTag",
        onClick = { onToggle(!selected) },
        shape = tileShape,
        clothShape = ClothLiftShape.RoundedRect(26.dp),
        lift = 0.58f,
        isSelected = selected,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle(it) },
                modifier = Modifier.minimumInteractiveComponentSize(),
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.onSurface,
                    checkmarkColor = MaterialTheme.colorScheme.surface,
                    uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}
