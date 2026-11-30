package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ClothLift HTML Light / Dark Background & Ink Tokens
val ClothLightBackground = Color(0xFFFFFFFF)
val ClothDarkBackground = Color(0xFF0B0B0C)
val ClothLightInk = Color(0xFF1A1A1A)
val ClothLightSub = Color(0xFF666666)
val ClothLightButton = Color(0xFFEEEEEE)
val ClothDarkInk = Color(0xFFEBE8E2)
val ClothDarkSub = Color(0xFF8F8B82)
val ClothDarkButton = Color(0xFF1D1D1F)

val ProfessionalBackground = ClothLightBackground
val ProfessionalSidebarBackground = Color(0xFFF2F2F2)
val ProfessionalCardBackground = Color(0xFFF6F6F6)
val ProfessionalCardBorder = Color(0x1A787878)
val ProfessionalSidebarSelected = Color(0xFFE6E6E6)

val ProfessionalPurplePrimary = Color(0xFF222222)
val ProfessionalPurpleLight = Color(0xFFE0E0E0)
val ProfessionalPurpleContainer = Color(0xFFE6E6E6)
val ProfessionalPurpleOnContainer = Color(0xFF161616)
val ProfessionalSecondary = Color(0xFF5A5A5A)

val TextPrimary = Color(0xFF181818)
val TextSecondary = Color(0xFF4F4F4F)
val TextDimmed = Color(0xFF7A7A7A)

val SwitchTrackOn = Color(0xFFD8D8D8)
val SwitchTrackOff = Color(0xFFE8E8E8)
val SwitchThumbOn = Color(0xFF222222)
val SwitchThumbOff = Color(0xFF8E8E8E)

// Backward compatibility aliases
val SamsungDarkBackground = ProfessionalBackground
val SamsungSidebarBackground = ProfessionalSidebarBackground
val SamsungCardBackground = ProfessionalCardBackground
val SamsungCardBorder = ProfessionalCardBorder
val SamsungSidebarSelected = ProfessionalSidebarSelected
val SamsungPurplePrimary = ProfessionalPurplePrimary
val SamsungPurpleLight = ProfessionalPurplePrimary
val SamsungCyanSecondary = ProfessionalSecondary

/**
 * 그룹에 저장된 기존 유채색(파란색, 보라색, 주황색 등) 또는 무채색 HEX 값을
 * 현재 라이트/다크 컬러 모드에 어울리는 무채색(검은색·회색·흰색) 톤으로 변환합니다.
 */
fun resolveAchromaticGroupColor(
    colorHex: String?,
    isDark: Boolean,
    defaultColor: Color
): Color {
    if (colorHex.isNullOrBlank() || colorHex == "DYNAMIC") return defaultColor
    return try {
        val parsed = Color(android.graphics.Color.parseColor(colorHex))
        val r = parsed.red
        val g = parsed.green
        val b = parsed.blue
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val chroma = maxC - minC
        val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
        if (chroma > 0.08f) {
            // 유채색(파란색, 보라색 등)은 현재 컬러 모드에 어울리는 무채색 그레이스케일로 투영
            val targetGray = if (isDark) {
                (0.62f + lum * 0.28f).coerceIn(0.60f, 0.90f)
            } else {
                (0.16f + lum * 0.30f).coerceIn(0.16f, 0.48f)
            }
            Color(targetGray, targetGray, targetGray, 1f)
        } else {
            // 이미 무채색인 경우 모드 대비를 보장
            val adjusted = if (isDark) {
                lum.coerceIn(0.55f, 0.92f)
            } else {
                lum.coerceIn(0.12f, 0.56f)
            }
            Color(adjusted, adjusted, adjusted, 1f)
        }
    } catch (_: Exception) {
        defaultColor
    }
}
