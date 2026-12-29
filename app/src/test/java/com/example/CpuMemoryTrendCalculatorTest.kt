package com.example

import com.example.hardware.CpuMemoryTrendCalculator
import com.example.hardware.CpuMemoryTrendPoint
import com.example.hardware.TrendTimeWindow
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure JVM unit tests for [CpuMemoryTrendCalculator] verifying ring-buffer capping,
 * time-window slicing, rolling summary stats, crosshair bisection, and axis formatting.
 */
class CpuMemoryTrendCalculatorTest {

    @Test
    fun `appendPoint clamps percentages and enforces ring buffer capacity`() {
        var history = emptyList<CpuMemoryTrendPoint>()
        for (i in 1..10) {
            history = CpuMemoryTrendCalculator.appendPoint(
                history = history,
                point = CpuMemoryTrendPoint(
                    timestampMs = i * 1000L,
                    cpuPercent = if (i == 10) 145f else -5f,
                    memoryPercent = if (i == 10) 112f else 50f,
                    ramUsedMb = 2048L,
                    ramTotalMb = 4096L
                ),
                maxCapacity = 5
            )
        }

        assertEquals(5, history.size)
        assertEquals(6_000L, history.first().timestampMs)
        assertEquals(0f, history.first().cpuPercent, 0.01f)
        assertEquals(100f, history.last().cpuPercent, 0.01f)
        assertEquals(100f, history.last().memoryPercent, 0.01f)
    }

    @Test
    fun `filterByWindow slices points strictly within requested duration`() {
        val now = 200_000L
        val history = listOf(
            CpuMemoryTrendPoint(now - 180_000L, 15f, 40f, 1600, 4000),
            CpuMemoryTrendPoint(now - 50_000L, 30f, 50f, 2000, 4000),
            CpuMemoryTrendPoint(now - 20_000L, 45f, 60f, 2400, 4000),
            CpuMemoryTrendPoint(now, 60f, 65f, 2600, 4000)
        )

        val window30s = CpuMemoryTrendCalculator.filterByWindow(history, TrendTimeWindow.THIRTY_SECONDS, now)
        val window1m = CpuMemoryTrendCalculator.filterByWindow(history, TrendTimeWindow.ONE_MINUTE, now)
        val window5m = CpuMemoryTrendCalculator.filterByWindow(history, TrendTimeWindow.FIVE_MINUTES, now)

        assertEquals(2, window30s.size)
        assertEquals(3, window1m.size)
        assertEquals(4, window5m.size)
    }

    @Test
    fun `computeStats calculates accurate current, average, and peak CPU and Memory metrics`() {
        val points = listOf(
            CpuMemoryTrendPoint(1_000L, 20f, 50f, 2000, 4000),
            CpuMemoryTrendPoint(2_000L, 80f, 70f, 2800, 4000),
            CpuMemoryTrendPoint(3_000L, 50f, 60f, 2400, 4000)
        )

        val stats = CpuMemoryTrendCalculator.computeStats(points)
        assertEquals(50f, stats.currentCpu, 0.01f)
        assertEquals(50f, stats.avgCpu, 0.01f)
        assertEquals(80f, stats.peakCpu, 0.01f)
        assertEquals(60f, stats.currentMem, 0.01f)
        assertEquals(60f, stats.avgMem, 0.01f)
        assertEquals(70f, stats.peakMem, 0.01f)
        assertEquals(2400L, stats.ramUsedMb)
        assertEquals(4000L, stats.ramTotalMb)
    }

    @Test
    fun `nearestPointIndex maps touch coordinates accurately to nearest sample`() {
        assertEquals(0, CpuMemoryTrendCalculator.nearestPointIndex(-10f, 400f, 5))
        assertEquals(0, CpuMemoryTrendCalculator.nearestPointIndex(0f, 400f, 5))
        assertEquals(2, CpuMemoryTrendCalculator.nearestPointIndex(200f, 400f, 5))
        assertEquals(4, CpuMemoryTrendCalculator.nearestPointIndex(400f, 400f, 5))
        assertEquals(4, CpuMemoryTrendCalculator.nearestPointIndex(450f, 400f, 5))
    }

    @Test
    fun `formatRelativeAxisLabel formats seconds, minutes, and Now cleanly`() {
        val now = 300_000L
        assertEquals("Now", CpuMemoryTrendCalculator.formatRelativeAxisLabel(now, now))
        assertEquals("-25s", CpuMemoryTrendCalculator.formatRelativeAxisLabel(now - 25_000L, now))
        assertEquals("-2m", CpuMemoryTrendCalculator.formatRelativeAxisLabel(now - 120_000L, now))
        assertEquals("-1m30s", CpuMemoryTrendCalculator.formatRelativeAxisLabel(now - 90_000L, now))
    }
}
