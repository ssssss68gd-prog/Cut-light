package com.example

import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import com.example.perf.PerformanceTier
import com.example.perf.ThermalPolicy
import com.example.perf.ThermalSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CutLiteThermalAndAuthTest {

    @Test
    fun `thermal policy stays normal under healthy signals and ignores NaN or zero headroom`() {
        val nominal = ThermalPolicy.evaluate(
            ThermalSignals(
                thermalStatus = 0,
                thermalHeadroom = 0.45f,
                lowMemory = false,
                availMemoryRatio = 0.55f,
                trimLevel = null
            )
        )
        assertEquals(PerformanceTier.NORMAL, nominal.tier)
        assertEquals(1080, nominal.photoPreviewMaxPx)
        assertFalse(nominal.pauseVideoPreviewEnhance)
        assertFalse(nominal.pausePhotoHeavyEffects)
        assertNull(nominal.noticeTitle)

        val nanHeadroom = ThermalPolicy.evaluate(
            ThermalSignals(thermalStatus = 1, thermalHeadroom = Float.NaN, availMemoryRatio = 0.40f)
        )
        assertEquals(PerformanceTier.NORMAL, nanHeadroom.tier)

        val zeroHeadroom = ThermalPolicy.evaluate(
            ThermalSignals(thermalStatus = 0, thermalHeadroom = 0f, availMemoryRatio = 0.40f)
        )
        assertEquals(PerformanceTier.NORMAL, zeroHeadroom.tier)
    }

    @Test
    fun `thermal policy scales down to warm on moderate thermal or memory pressure`() {
        val moderateThermal = ThermalPolicy.evaluate(
            ThermalSignals(thermalStatus = ThermalPolicy.THERMAL_STATUS_MODERATE)
        )
        assertEquals(PerformanceTier.WARM, moderateThermal.tier)
        assertEquals(720, moderateThermal.photoPreviewMaxPx)
        assertTrue(moderateThermal.pauseVideoPreviewEnhance)
        assertFalse(moderateThermal.pauseVideoPreviewColor)
        assertEquals(ExportResolution.P1080, moderateThermal.maxExportResolution)
        assertEquals(ExportFps.FPS_30, moderateThermal.maxExportFps)
        assertNotNull(moderateThermal.noticeTitle)

        val warmHeadroom = ThermalPolicy.evaluate(
            ThermalSignals(thermalHeadroom = 0.90f, availMemoryRatio = 0.50f)
        )
        assertEquals(PerformanceTier.WARM, warmHeadroom.tier)

        val lowAvailMem = ThermalPolicy.evaluate(
            ThermalSignals(availMemoryRatio = 0.16f)
        )
        assertEquals(PerformanceTier.WARM, lowAvailMem.tier)
    }

    @Test
    fun `thermal policy enters critical tier on severe heat or lowMemory`() {
        val severe = ThermalPolicy.evaluate(
            ThermalSignals(thermalStatus = ThermalPolicy.THERMAL_STATUS_SEVERE)
        )
        assertEquals(PerformanceTier.CRITICAL, severe.tier)
        assertEquals(480, severe.photoPreviewMaxPx)
        assertTrue(severe.pausePhotoHeavyEffects)
        assertTrue(severe.pauseVideoPreviewEnhance)
        assertTrue(severe.pauseVideoPreviewColor)
        assertEquals(ExportResolution.P720, severe.maxExportResolution)
        assertEquals(ExportFps.FPS_30, severe.maxExportFps)
        assertNotNull(severe.noticeMessage)

        val lowMem = ThermalPolicy.evaluate(ThermalSignals(lowMemory = true))
        assertEquals(PerformanceTier.CRITICAL, lowMem.tier)

        val criticalTrim = ThermalPolicy.evaluate(
            ThermalSignals(trimLevel = ThermalPolicy.TRIM_MEMORY_RUNNING_CRITICAL)
        )
        assertEquals(PerformanceTier.CRITICAL, criticalTrim.tier)
    }

    @Test
    fun `export resolution and fps clamp strictly respect thermal ceilings`() {
        assertEquals(
            ExportResolution.P720,
            ThermalPolicy.clampResolution(ExportResolution.P2160, ExportResolution.P720)
        )
        assertEquals(
            ExportResolution.P480,
            ThermalPolicy.clampResolution(ExportResolution.P480, ExportResolution.P720)
        )
        assertEquals(
            ExportFps.FPS_30,
            ThermalPolicy.clampFps(ExportFps.FPS_60, ExportFps.FPS_30)
        )
        assertEquals(
            ExportFps.FPS_24,
            ThermalPolicy.clampFps(ExportFps.FPS_24, ExportFps.FPS_30)
        )
    }
}
