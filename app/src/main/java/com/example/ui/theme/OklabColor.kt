package com.example.ui.theme

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 지각적으로 균일한 OKLab 색 공간 좌표.
 */
data class Oklab(
    val l: Double,
    val a: Double,
    val b: Double
) {
    fun distanceTo(other: Oklab): Double {
        val dl = l - other.l
        val da = a - other.a
        val db = b - other.b
        return sqrt(dl * dl + da * da + db * db)
    }
}

/**
 * OKLCH 색 공간의 극좌표 표현.
 */
data class Oklch(
    val l: Double,
    val c: Double,
    val h: Double
)

private data class LinearRgb(
    val r: Double,
    val g: Double,
    val b: Double
) {
    fun isInGamut(): Boolean =
        r in 0.0..1.0 &&
            g in 0.0..1.0 &&
            b in 0.0..1.0
}

/**
 * OKLab / OKLCH 색 공간 변환, sRGB 색역(Gamut) 보정, 색차(유클리드 거리) 및 WCAG 대비 계산기.
 *
 * - `android.graphics.Color`에 의존하지 않아 순수 JVM 단위 테스트에서도 동일하게 동작합니다.
 * - sRGB 범위를 벗어나는 OKLCH 색상은 L과 H를 유지하고 C만 이진 탐색으로 줄여 색상 정체성을 보존합니다.
 */
object OklabColor {

    private fun srgbToLinear(value: Double): Double =
        if (value <= 0.04045) {
            value / 12.92
        } else {
            ((value + 0.055) / 1.055).pow(2.4)
        }

    private fun linearToSrgb(value: Double): Double {
        val v = value.coerceIn(0.0, 1.0)
        return if (v <= 0.0031308) {
            12.92 * v
        } else {
            1.055 * v.pow(1.0 / 2.4) - 0.055
        }
    }

    /**
     * `#RRGGBB` 또는 `#AARRGGBB` 문자열을 RGB 정수(0..255) 삼중쌍으로 파싱합니다.
     */
    fun parseRgbOrNull(hex: String): Triple<Int, Int, Int>? {
        val clean = hex.trim().removePrefix("#")
        val rgbHex = when (clean.length) {
            6 -> clean
            8 -> clean.substring(2) // alpha 제거
            else -> return null
        }
        val value = rgbHex.toLongOrNull(16) ?: return null
        val r = ((value shr 16) and 0xFF).toInt()
        val g = ((value shr 8) and 0xFF).toInt()
        val b = (value and 0xFF).toInt()
        return Triple(r, g, b)
    }

    fun fromHex(hex: String): Oklab {
        val (rInt, gInt, bInt) = parseRgbOrNull(hex) ?: Triple(110, 159, 214)
        val r = srgbToLinear(rInt / 255.0)
        val g = srgbToLinear(gInt / 255.0)
        val b = srgbToLinear(bInt / 255.0)

        val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
        val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
        val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b

        val lRoot = cbrt(l)
        val mRoot = cbrt(m)
        val sRoot = cbrt(s)

        return Oklab(
            l = 0.2104542553 * lRoot + 0.7936177850 * mRoot - 0.0040720468 * sRoot,
            a = 1.9779984951 * lRoot - 2.4285922050 * mRoot + 0.4505937099 * sRoot,
            b = 0.0259040371 * lRoot + 0.7827717662 * mRoot - 0.8086757660 * sRoot
        )
    }

    fun toOklch(lab: Oklab): Oklch {
        val c = sqrt(lab.a * lab.a + lab.b * lab.b)
        val rawHue = Math.toDegrees(kotlin.math.atan2(lab.b, lab.a))
        val h = if (rawHue < 0.0) rawHue + 360.0 else rawHue
        return Oklch(l = lab.l, c = c, h = h)
    }

    private fun toLinearRgb(
        lightness: Double,
        chroma: Double,
        hue: Double
    ): LinearRgb {
        val radians = hue * PI / 180.0
        val a = chroma * cos(radians)
        val b = chroma * sin(radians)

        val lRoot = lightness + 0.3963377774 * a + 0.2158037573 * b
        val mRoot = lightness - 0.1055613458 * a - 0.0638541728 * b
        val sRoot = lightness - 0.0894841775 * a - 1.2914855480 * b

        val l = lRoot * lRoot * lRoot
        val m = mRoot * mRoot * mRoot
        val s = sRoot * sRoot * sRoot

        return LinearRgb(
            r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        )
    }

    /**
     * OKLCH 좌표에서 sRGB 색역으로 보정된 `#RRGGBB` 문자열을 생성합니다.
     * L과 H를 고정하고, 범위를 벗어날 경우에만 C를 이진 탐색(24회)으로 감소시킵니다.
     */
    fun toHex(
        lightness: Double,
        chroma: Double,
        hue: Double
    ): String {
        val safeL = lightness.coerceIn(0.0, 1.0)
        val safeC = chroma.coerceAtLeast(0.0)
        val normH = ((hue % 360.0) + 360.0) % 360.0

        val rgb = if (safeC == 0.0 || toLinearRgb(safeL, safeC, normH).isInGamut()) {
            toLinearRgb(safeL, safeC, normH)
        } else {
            var low = 0.0
            var high = safeC
            repeat(24) {
                val mid = (low + high) * 0.5
                if (toLinearRgb(safeL, mid, normH).isInGamut()) {
                    low = mid
                } else {
                    high = mid
                }
            }
            toLinearRgb(safeL, low, normH)
        }

        val r = (linearToSrgb(rgb.r) * 255.0).roundToInt().coerceIn(0, 255)
        val g = (linearToSrgb(rgb.g) * 255.0).roundToInt().coerceIn(0, 255)
        val b = (linearToSrgb(rgb.b) * 255.0).roundToInt().coerceIn(0, 255)
        return String.format(java.util.Locale.US, "#%02X%02X%02X", r, g, b)
    }

    /**
     * 두 `#RRGGBB` 색상 사이의 OKLab 유클리드 거리.
     */
    fun distance(first: String, second: String): Double =
        fromHex(first).distanceTo(fromHex(second))

    /**
     * 동일 색상 정체성을 유지하면서 라이트/다크 테마에 맞게 명도(L)를 보정합니다.
     */
    fun adaptForTheme(hex: String, darkTheme: Boolean): String {
        val lch = toOklch(fromHex(hex))
        val targetL = if (darkTheme) {
            lch.l.coerceIn(0.62, 0.90)
        } else {
            lch.l.coerceIn(0.38, 0.84)
        }
        return if (abs(targetL - lch.l) < 0.01) {
            hex
        } else {
            toHex(targetL, lch.c, lch.h)
        }
    }

    /**
     * WCAG 2.1 상대 휘도(Relative Luminance).
     */
    fun relativeLuminance(hex: String): Double {
        val (rInt, gInt, bInt) = parseRgbOrNull(hex) ?: return 0.5
        val r = srgbToLinear(rInt / 255.0)
        val g = srgbToLinear(gInt / 255.0)
        val b = srgbToLinear(bInt / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * 두 `#RRGGBB` 색상의 WCAG 2.1 명암비(1.0 ~ 21.0).
     */
    fun contrastRatio(firstHex: String, secondHex: String): Double {
        val l1 = relativeLuminance(firstHex)
        val l2 = relativeLuminance(secondHex)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
