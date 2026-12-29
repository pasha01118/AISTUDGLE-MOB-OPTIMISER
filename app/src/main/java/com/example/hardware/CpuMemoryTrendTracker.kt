package com.example.hardware

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Single timestamped CPU & memory telemetry observation for real-time trend visualization.
 */
data class CpuMemoryTrendPoint(
    val timestampMs: Long,
    val cpuPercent: Float,
    val memoryPercent: Float,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val batteryTempCelsius: Float = 0f
)

enum class TrendTimeWindow(
    val label: String,
    val durationMs: Long
) {
    THIRTY_SECONDS("30s", 30_000L),
    ONE_MINUTE("1m", 60_000L),
    FIVE_MINUTES("5m", 300_000L)
}

enum class TrendChartStyle(val label: String) {
    AREA("Area"),
    LINE("Line"),
    BARS("Bars")
}

data class TrendSummaryStats(
    val currentCpu: Float = 0f,
    val avgCpu: Float = 0f,
    val peakCpu: Float = 0f,
    val currentMem: Float = 0f,
    val avgMem: Float = 0f,
    val peakMem: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L
)

/**
 * Pure, testable math and ring-buffer utilities backing the real-time CPU & Memory
 * trend visualization (time-window slicing, rolling stats, crosshair bisection, axis labels).
 */
object CpuMemoryTrendCalculator {

    const val MAX_RING_BUFFER_POINTS = 240

    fun appendPoint(
        history: List<CpuMemoryTrendPoint>,
        point: CpuMemoryTrendPoint,
        maxCapacity: Int = MAX_RING_BUFFER_POINTS
    ): List<CpuMemoryTrendPoint> {
        val sanitized = point.copy(
            cpuPercent = point.cpuPercent.coerceIn(0f, 100f),
            memoryPercent = point.memoryPercent.coerceIn(0f, 100f),
            ramUsedMb = point.ramUsedMb.coerceAtLeast(0L),
            ramTotalMb = point.ramTotalMb.coerceAtLeast(0L)
        )
        val combined = history + sanitized
        return if (combined.size > maxCapacity) {
            combined.takeLast(maxCapacity)
        } else {
            combined
        }
    }

    fun filterByWindow(
        history: List<CpuMemoryTrendPoint>,
        window: TrendTimeWindow,
        nowMs: Long = history.lastOrNull()?.timestampMs ?: System.currentTimeMillis()
    ): List<CpuMemoryTrendPoint> {
        if (history.isEmpty()) return emptyList()
        val cutoff = nowMs - window.durationMs
        val filtered = history.filter { it.timestampMs >= cutoff }
        return if (filtered.isNotEmpty()) filtered else listOf(history.last())
    }

    fun computeStats(points: List<CpuMemoryTrendPoint>): TrendSummaryStats {
        if (points.isEmpty()) return TrendSummaryStats()
        val latest = points.last()
        val avgCpu = points.map { it.cpuPercent.toDouble() }.average().toFloat()
        val peakCpu = points.maxOf { it.cpuPercent }
        val avgMem = points.map { it.memoryPercent.toDouble() }.average().toFloat()
        val peakMem = points.maxOf { it.memoryPercent }
        return TrendSummaryStats(
            currentCpu = latest.cpuPercent,
            avgCpu = avgCpu,
            peakCpu = peakCpu,
            currentMem = latest.memoryPercent,
            avgMem = avgMem,
            peakMem = peakMem,
            ramUsedMb = latest.ramUsedMb,
            ramTotalMb = latest.ramTotalMb
        )
    }

    /**
     * Maps a horizontal touch/drag coordinate on the chart plot area to the nearest sample index.
     */
    fun nearestPointIndex(
        touchX: Float,
        plotWidth: Float,
        pointCount: Int
    ): Int {
        if (pointCount <= 1 || plotWidth <= 0f) return 0
        val normalized = (touchX / plotWidth).coerceIn(0f, 1f)
        return (normalized * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
    }

    fun formatRelativeAxisLabel(timestampMs: Long, latestTimestampMs: Long): String {
        val deltaSec = ((latestTimestampMs - timestampMs) / 1000L).coerceAtLeast(0L)
        return when {
            deltaSec <= 1L -> "Now"
            deltaSec < 60L -> "-${deltaSec}s"
            else -> {
                val mins = deltaSec / 60L
                val remSec = deltaSec % 60L
                if (remSec == 0L) "-${mins}m" else String.format(Locale.US, "-%dm%02ds", mins, remSec)
            }
        }
    }
}
