package com.example.ui.theme

/**
 * OKLCH 동적 생성 기반 색상 후보 토큰.
 *
 * - 유채색: Hue(0°~355°, 5° 간격, 72단계) × Chroma(0.07, 0.13, 0.19, 0.25, 4단계) × Lightness(4단계) = 1,152개
 * - 무채색: Neutral 1~5 = 5개
 * - 총 1,157개 후보를 최초 1회 생성하고 라이트/다크 HEX 및 OKLab 좌표를 캐싱합니다.
 */
data class TaskColorCandidate(
    val id: String,
    val hue: Double?,
    val chroma: Double,
    val toneIndex: Int,
    val lightHex: String,
    val darkHex: String,
    val lightLab: Oklab,
    val darkLab: Oklab
) {
    val isNeutral: Boolean get() = hue == null

    fun hex(darkTheme: Boolean): String = if (darkTheme) darkHex else lightHex

    fun lab(darkTheme: Boolean): Oklab = if (darkTheme) darkLab else lightLab
}

object TaskColorPool {

    const val TOKEN_PREFIX = "oklch-v1-"

    private val chromas = listOf(0.07, 0.13, 0.19, 0.25)
    private val chromaticLightTones = listOf(0.52, 0.62, 0.72, 0.82)
    private val chromaticDarkTones = listOf(0.62, 0.72, 0.82, 0.90)
    private val neutralLightTones = listOf(0.42, 0.54, 0.66, 0.78, 0.88)
    private val neutralDarkTones = listOf(0.55, 0.65, 0.75, 0.85, 0.92)

    private val cachedCandidates: List<TaskColorCandidate> by lazy { generateInternal() }
    private val candidateMap: Map<String, TaskColorCandidate> by lazy {
        cachedCandidates.associateBy { it.id }
    }

    /**
     * 캐싱된 1,157개 색상 후보 풀을 반환합니다.
     */
    fun all(): List<TaskColorCandidate> = cachedCandidates

    /**
     * 매 호출마다 동일한 결정적 1,157개 후보 목록을 반환합니다(내부 캐시 재사용).
     */
    fun generate(): List<TaskColorCandidate> = cachedCandidates

    fun findById(tokenId: String?): TaskColorCandidate? {
        if (tokenId.isNullOrBlank()) return null
        return candidateMap[tokenId]
    }

    /**
     * 저장된 `colorTokenId`가 있으면 현재 테마(라이트/다크)에 맞는 HEX를 반환하고,
     * 없거나 구버전 토큰이면 저장된 `fallbackHex`를 그대로 반환합니다.
     */
    fun resolveTokenHex(
        tokenId: String?,
        fallbackHex: String,
        darkTheme: Boolean
    ): String {
        val candidate = findById(tokenId)
        if (candidate != null) return candidate.hex(darkTheme)
        return fallbackHex
    }

    private fun generateInternal(): List<TaskColorCandidate> {
        val result = ArrayList<TaskColorCandidate>(72 * 4 * 4 + 5)

        for (hue in 0 until 360 step 5) {
            val h = hue.toDouble()
            chromas.forEachIndexed { chromaIndex, chroma ->
                repeat(4) { toneIndex ->
                    val lightHex = OklabColor.toHex(
                        lightness = chromaticLightTones[toneIndex],
                        chroma = chroma,
                        hue = h
                    )
                    val darkHex = OklabColor.toHex(
                        lightness = chromaticDarkTones[toneIndex],
                        chroma = chroma,
                        hue = h
                    )
                    result.add(
                        TaskColorCandidate(
                            id = "${TOKEN_PREFIX}h${hue}-c${chromaIndex}-t${toneIndex}",
                            hue = h,
                            chroma = chroma,
                            toneIndex = toneIndex,
                            lightHex = lightHex,
                            darkHex = darkHex,
                            lightLab = OklabColor.fromHex(lightHex),
                            darkLab = OklabColor.fromHex(darkHex)
                        )
                    )
                }
            }
        }

        repeat(5) { toneIndex ->
            val lightHex = OklabColor.toHex(
                lightness = neutralLightTones[toneIndex],
                chroma = 0.0,
                hue = 0.0
            )
            val darkHex = OklabColor.toHex(
                lightness = neutralDarkTones[toneIndex],
                chroma = 0.0,
                hue = 0.0
            )
            result.add(
                TaskColorCandidate(
                    id = "${TOKEN_PREFIX}neutral-t$toneIndex",
                    hue = null,
                    chroma = 0.0,
                    toneIndex = toneIndex,
                    lightHex = lightHex,
                    darkHex = darkHex,
                    lightLab = OklabColor.fromHex(lightHex),
                    darkLab = OklabColor.fromHex(darkHex)
                )
            )
        }

        return result
    }
}
