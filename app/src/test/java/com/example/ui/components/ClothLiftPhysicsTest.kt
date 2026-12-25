package com.example.ui.components

import com.example.ui.theme.ClothMotion
import com.example.ui.utils.ViscoelasticProfilePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ClothLiftPhysicsTest {

    @Test
    fun clothP_matchesHtmlDefaultEquations() {
        val cl = ClothPhysicsConstants.DEFAULT
        val p = ClothLiftPhysicsMath.clothP(cl)

        val expectedC = 0.89f * 9.8f / 1.0f
        val expectedLb = sqrt(5e-4f / 1.0f)
        val expectedLg = sqrt(2f * 0.03f / expectedC)

        assertEquals(expectedC, p.c, 1e-5f)
        assertEquals(expectedLb, p.lb, 1e-5f)
        assertEquals(expectedLg, p.lgTarget, 1e-5f)
        assertEquals(expectedLg, p.lgMax, 1e-5f)
    }

    @Test
    fun effdAndDeffp_areC2AndAnalyticDerivativeMatches() {
        val dl = 0.05f
        assertEquals(0f, ClothLiftPhysicsMath.effd(-0.01f, dl), 1e-6f)
        assertEquals(0f, ClothLiftPhysicsMath.effd(0f, dl), 1e-6f)
        assertEquals(dl, ClothLiftPhysicsMath.effd(dl, dl), 1e-6f)
        assertEquals(0.12f, ClothLiftPhysicsMath.effd(0.12f, dl), 1e-6f)

        assertEquals(0f, ClothLiftPhysicsMath.deffp(0f, dl), 1e-6f)
        assertEquals(1f, ClothLiftPhysicsMath.deffp(dl, dl), 1e-6f)
        assertEquals(1f, ClothLiftPhysicsMath.deffp(0.12f, dl), 1e-6f)

        val eps = 1e-4f
        for (k in 1..9) {
            val d = dl * (k / 10f)
            val numDeriv = (ClothLiftPhysicsMath.effd(d + eps, dl) - ClothLiftPhysicsMath.effd(d - eps, dl)) / (2f * eps)
            val anaDeriv = ClothLiftPhysicsMath.deffp(d, dl)
            assertEquals("Derivative mismatch at d=$d", numDeriv, anaDeriv, 1e-3f)
        }
    }

    @Test
    fun smootherAndSmx_matchHtmlFormulas() {
        assertEquals(0f, ClothLiftPhysicsMath.smoother(0f), 1e-6f)
        assertEquals(0.5f, ClothLiftPhysicsMath.smoother(0.5f), 1e-6f)
        assertEquals(1f, ClothLiftPhysicsMath.smoother(1f), 1e-6f)

        val sm = ClothLiftPhysicsMath.smx(0.10f, -1f, 0f, 0.10f, 1f, 0f)
        assertTrue(sm.h > 0.10f)
        assertEquals(0f, sm.gx, 1e-5f)
        assertEquals(0f, sm.gy, 1e-5f)
    }

    @Test
    fun allElevenShapes_generateValidClosedPolygonsAndSignedDistances() {
        for (kind in ClothShapeKind.entries) {
            val poly = ClothLiftMeasurement.shapePolygon(kind)
            assertTrue("Shape $kind must have >= 4 vertices", poly.size >= 4)
            val centerDist = ClothLiftMeasurement.ringDistP(0f, 0f, poly)
            assertTrue("Origin must be inside $kind (d=${centerDist.dist})", centerDist.dist < 0f)
            val farDist = ClothLiftMeasurement.ringDistP(5f, 0f, poly)
            assertTrue("Far point must be outside $kind (d=${farDist.dist})", farDist.dist > 3f)
        }
    }

    @Test
    fun clothH_createsPositiveCatenarySagBridgeBetweenAdjacentPlates() {
        val cl = ClothPhysicsConstants.DEFAULT
        val p = ClothLiftPhysicsMath.clothP(cl)
        // Two square/rect plates separated by a small gap (< 2 * lg)
        val bodies = listOf(
            ClothPlateBody(id = 1, kind = ClothShapeKind.RECT, cx = -1.05f, cy = 0f, scale = 1f, liftH = 1f),
            ClothPlateBody(id = 2, kind = ClothShapeKind.RECT, cx = 1.05f, cy = 0f, scale = 1f, liftH = 1f),
        )
        val outlines = bodies.map { ClothLiftMeasurement.outlineOf(it, 0.10f) }
        val hAll = ClothLiftMeasurement.clothH(0f, 0f, bodies, booleanArrayOf(true, true), p, cl, outlines)
        val hIso = ClothLiftMeasurement.clothH(0f, 0f, bodies, booleanArrayOf(true, false), p, cl, outlines)

        assertTrue("Sag bridge height ($hAll) must exceed isolated single-plate height ($hIso)", hAll > hIso + 0.01f)
    }

    @Test
    fun measureBody_agreesWithTheoreticalRidgeWidth() {
        val cl = ClothPhysicsConstants.DEFAULT
        val p = ClothLiftPhysicsMath.clothP(cl)
        val bodies = listOf(
            ClothPlateBody(id = 1, kind = ClothShapeKind.CIRCLE, cx = 0f, cy = 0f, scale = 1f, liftH = 1f)
        )
        val outlines = bodies.map { ClothLiftMeasurement.outlineOf(it, 0.10f) }
        val m = ClothLiftMeasurement.measureBody(0, bodies, p, cl, outlines)

        assertTrue(m.outer.hasSamples)
        assertTrue("Measured outer width ${m.wp} should closely match theoretical ${m.wt}", abs(m.wp - m.wt) < 0.012f)
    }

    @Test
    fun viscoelasticPresetsAndClothMotion_preserveRestoredSnappySpeeds() {
        assertEquals(680f, ClothMotion.CARD_RISE_MS, 1e-4f)
        assertEquals(500f, ClothMotion.CARD_DROP_MS, 1e-4f)

        val snappy = ViscoelasticProfilePresets.SNAPPY_UI_TRANSITION
        assertEquals(24.5, snappy.cmdW, 1e-6)
        assertEquals(0.92, snappy.cmdZ, 1e-6)

        val nav = ViscoelasticProfilePresets.NAV_INDICATOR_SLIDE
        assertEquals(19.5, nav.cmdW, 1e-6)
        assertEquals(1.04, nav.cmdZ, 1e-6)
        assertEquals(0.85, nav.speedMultiplier, 1e-6)

        val sidebar = ViscoelasticProfilePresets.SIDEBAR_MORPH
        assertEquals(15.5, sidebar.cmdW, 1e-6)
        assertEquals(0.55, sidebar.speedMultiplier, 1e-6)
    }
}
