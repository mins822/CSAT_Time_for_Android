package com.example.update

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.example.ui.components.computeEdgeMaskBounds
import com.example.ui.components.computeFadingLayerRect
import com.example.ui.theme.FadeEdgeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FadingEdgeModifierTest {

    @Test
    fun verticalScrollLayerRect_expandsHorizontallyForClothLiftBleed() {
        val rect = computeFadingLayerRect(
            horizontal = false,
            width = 400f,
            height = 900f,
            crossBleedPx = 168f
        )
        assertEquals(Rect(left = -168f, top = 0f, right = 568f, bottom = 900f), rect)
    }

    @Test
    fun horizontalScrollLayerRect_expandsVerticallyForClothLiftBleed() {
        val rect = computeFadingLayerRect(
            horizontal = true,
            width = 1000f,
            height = 600f,
            crossBleedPx = 120f
        )
        assertEquals(Rect(left = 0f, top = -120f, right = 1000f, bottom = 720f), rect)
    }

    @Test
    fun edgeMaskBounds_coverCrossAxisBleedOnBothAxes() {
        val (vTopLeft, vSize) = computeEdgeMaskBounds(
            horizontal = false,
            from = 0f,
            to = 64f,
            width = 400f,
            height = 900f,
            crossBleedPx = 168f
        )
        assertEquals(Offset(-168f, 0f), vTopLeft)
        assertEquals(Size(736f, 64f), vSize)

        val (hTopLeft, hSize) = computeEdgeMaskBounds(
            horizontal = true,
            from = 840f,
            to = 1000f,
            width = 1000f,
            height = 600f,
            crossBleedPx = 120f
        )
        assertEquals(Offset(840f, -120f), hTopLeft)
        assertEquals(Size(160f, 840f), hSize)
    }

    @Test
    fun crossAxisBleedToken_exceedsMaxSupportedScrollableElevation() {
        assertTrue(FadeEdgeTokens.CrossAxisBleedDp.value >= 80f)
    }
}
