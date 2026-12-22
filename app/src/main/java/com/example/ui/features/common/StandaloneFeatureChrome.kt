package com.example.ui.features.common

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.AmbientBackground
import com.example.ui.components.ClothLiftShape
import com.example.ui.components.ClothLiftSurface
import com.example.ui.components.ClothScrollActivityTracker
import com.example.ui.components.LocalClothScrollTracker
import com.example.ui.components.clothLiftElement
import com.example.ui.utils.CutoutSafeBox
import com.example.ui.viewmodel.SoundViewModel
import com.example.utils.tr

/**
 * 독립 실행되는 비-타이머 기능 Activity(예약·그룹 관리·사운드 보관함)에서
 * [com.example.ui.MainLayout]과 시각적으로 동일한 ClothLift/Ambient 환경 및
 * 상단 좌측 뒤로가기 버튼을 제공하는 공통 래퍼.
 */
@Composable
fun StandaloneFeatureSurface(
    soundViewModel: SoundViewModel,
    backButtonTestTag: String,
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    content: @Composable () -> Unit
) {
    val ambientEnabled by soundViewModel.ambientEnabled.collectAsStateWithLifecycle()
    val ambientIntensity by soundViewModel.ambientIntensity.collectAsStateWithLifecycle()
    val ambientColorPalette by soundViewModel.ambientColorPalette.collectAsStateWithLifecycle()
    val themeMode by soundViewModel.themeMode.collectAsStateWithLifecycle()
    val isDarkTheme = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 600
    val clothScrollTracker = remember { ClothScrollActivityTracker() }

    CompositionLocalProvider(LocalClothScrollTracker provides clothScrollTracker) {
        ClothLiftSurface(
            ambientEnabled = ambientEnabled,
            isDarkTheme = isDarkTheme,
            isScrollingProvider = { clothScrollTracker.isAnyScrolling() },
            modifier = Modifier.fillMaxSize()
        ) {
            AmbientBackground(
                enabled = ambientEnabled,
                intensity = ambientIntensity,
                colorPaletteIndex = ambientColorPalette,
                modifier = Modifier.fillMaxSize()
            ) {
                CutoutSafeBox {
                    content()

                    if (showBackButton) {
                        StandaloneFloatingBackButton(
                            isDark = isDarkTheme,
                            isWideScreen = isWideScreen,
                            testTag = backButtonTestTag,
                            onClick = onBack,
                            modifier = Modifier.align(Alignment.TopStart)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandaloneFloatingBackButton(
    isDark: Boolean,
    isWideScreen: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sizeDp = if (isWideScreen) 44.dp else 40.dp
    val hitSize = maxOf(48.dp, sizeDp)
    val hitPadInset = (hitSize - sizeDp) * 0.5f
    val topControlPadDp = 26.dp
    val startOffsetDp = if (isWideScreen) 20.dp else 14.dp
    val surfaceBg = if (isDark) Color(0xD8111216) else Color(0xF2FFFFFF)
    val iconTint = if (isDark) Color(0xFFF2F0EC) else Color(0xFF1A1A1A)
    val interactionSource = remember { MutableInteractionSource() }
    val exitBackDesc = tr("이전 화면으로 나가기", "Back to previous screen")

    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(
                top = (topControlPadDp - hitPadInset).coerceAtLeast(0.dp),
                start = (startOffsetDp - hitPadInset).coerceAtLeast(0.dp)
            )
            .size(hitSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = exitBackDesc,
                onClick = onClick
            )
            .semantics {
                contentDescription = exitBackDesc
                role = Role.Button
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .graphicsLayer {
                    clip = false
                    compositingStrategy = CompositingStrategy.Auto
                }
                .clothLiftElement(
                    id = "standalone_exit_back_btn_$testTag",
                    shape = ClothLiftShape.Circle,
                    lift = 0.58f,
                    darkThemeOverride = isDark,
                    clipOutInterior = true
                )
                .clip(CircleShape)
                .background(surfaceBg)
                .indication(interactionSource, LocalIndication.current),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(if (sizeDp >= 44.dp) 22.dp else 20.dp)
            )
        }
    }
}

object StandaloneAudioUriResolver {
    fun resolveFileName(context: Context, uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1) {
                            result = cursor.getString(nameIndex)
                        }
                    }
                }
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        if (result != null && !result!!.contains(".")) {
            val mimeType = context.contentResolver.getType(uri)
            if (mimeType != null) {
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
                if (ext != null) {
                    result = "$result.$ext"
                }
            }
        }
        return result
    }
}
