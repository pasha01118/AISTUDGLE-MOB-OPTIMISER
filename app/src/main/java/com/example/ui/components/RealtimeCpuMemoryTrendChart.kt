package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hardware.CpuMemoryTrendCalculator
import com.example.hardware.CpuMemoryTrendPoint
import com.example.hardware.TrendChartStyle
import com.example.hardware.TrendTimeWindow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Native Jetpack Compose real-time visualization for CPU and Memory usage trends over time
 * (Recharts / D3-style monotone cubic area curves, dashed gridlines, 80% warning threshold,
 * time-window slicing, series toggles, and interactive touch/drag scrubbing crosshair tooltips).
 */
@Composable
fun RealtimeCpuMemoryTrendChart(
    allPoints: List<CpuMemoryTrendPoint>,
    selectedWindow: TrendTimeWindow,
    isPaused: Boolean,
    isHighContrast: Boolean,
    onSelectWindow: (TrendTimeWindow) -> Unit,
    onTogglePause: () -> Unit,
    onCaptureNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var chartStyle by remember { mutableStateOf(TrendChartStyle.AREA) }
    var showCpu by remember { mutableStateOf(true) }
    var showMemory by remember { mutableStateOf(true) }
    var scrubbedIndex by remember { mutableStateOf<Int?>(null) }

    val visiblePoints by remember(allPoints, selectedWindow) {
        derivedStateOf {
            CpuMemoryTrendCalculator.filterByWindow(allPoints, selectedWindow)
        }
    }

    val stats by remember(visiblePoints) {
        derivedStateOf { CpuMemoryTrendCalculator.computeStats(visiblePoints) }
    }

    val activePoint = remember(visiblePoints, scrubbedIndex) {
        val idx = scrubbedIndex
        if (idx != null && visiblePoints.isNotEmpty()) {
            visiblePoints[idx.coerceIn(0, visiblePoints.lastIndex)]
        } else {
            null
        }
    }

    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val cardBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainerLow
    val cardBorder = if (isHighContrast) Color.White else MaterialTheme.colorScheme.outlineVariant
    val plotBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainerLowest
    val gridColor = if (isHighContrast) Color.White.copy(alpha = 0.3f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val cpuColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.primary
    val memColor = if (isHighContrast) Color.Cyan else MaterialTheme.colorScheme.tertiary
    val warnColor = MaterialTheme.colorScheme.error
    val labelMuted = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant

    val pulseTransition = rememberInfiniteTransition(label = "live_dot_pulse")
    val liveAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_alpha"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            .testTag("realtime_cpu_memory_trend_chart"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row with LIVE indicator and Pause/Capture controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(cpuColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = stringResource(R.string.realtime_trends_title),
                        tint = cpuColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.realtime_trends_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isPaused) MaterialTheme.colorScheme.surfaceVariant
                                    else cpuColor.copy(alpha = 0.16f)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .alpha(if (isPaused) 0.5f else liveAlpha)
                                    .background(if (isPaused) labelMuted else cpuColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isPaused) "PAUSED" else "LIVE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = if (isPaused) labelMuted else cpuColor
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.realtime_trends_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = labelMuted
                    )
                }

                IconButton(
                    onClick = onCaptureNow,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("realtime_chart_capture_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.realtime_trends_capture),
                        tint = labelMuted
                    )
                }

                IconButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("realtime_chart_pause_btn")
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = stringResource(
                            if (isPaused) R.string.realtime_trends_resume else R.string.realtime_trends_pause
                        ),
                        tint = cpuColor
                    )
                }
            }

            // Interactive Series Legend & Live KPI Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SeriesKpiBadge(
                    label = "CPU",
                    currentText = "${stats.currentCpu.toInt()}%",
                    detailText = "Avg ${stats.avgCpu.toInt()}% • Peak ${stats.peakCpu.toInt()}%",
                    color = cpuColor,
                    enabled = showCpu,
                    isHighContrast = isHighContrast,
                    onClick = { showCpu = !showCpu || !showMemory },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("realtime_chart_toggle_cpu")
                )
                val ramSubtitle = if (stats.ramTotalMb > 0L) {
                    "${stats.ramUsedMb}/${stats.ramTotalMb} MB • Peak ${stats.peakMem.toInt()}%"
                } else {
                    "Avg ${stats.avgMem.toInt()}% • Peak ${stats.peakMem.toInt()}%"
                }
                SeriesKpiBadge(
                    label = "MEMORY",
                    currentText = "${stats.currentMem.toInt()}%",
                    detailText = ramSubtitle,
                    color = memColor,
                    enabled = showMemory,
                    isHighContrast = isHighContrast,
                    onClick = { showMemory = !showMemory || !showCpu },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("realtime_chart_toggle_mem")
                )
            }

            // Recharts/D3-style Scrubbed Crosshair Tooltip Card
            AnimatedVisibility(
                visible = activePoint != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                activePoint?.let { pt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, cpuColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("realtime_chart_tooltip"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "INSPECTED @ ${timeFormatter.format(Date(pt.timestampMs))}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = labelMuted
                            )
                            Text(
                                text = buildString {
                                    append("CPU ${String.format(Locale.US, "%.1f", pt.cpuPercent)}%")
                                    append("  •  RAM ${String.format(Locale.US, "%.1f", pt.memoryPercent)}%")
                                    if (pt.ramTotalMb > 0L) {
                                        append(" (${pt.ramUsedMb} MB)")
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = { scrubbedIndex = null },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close tooltip",
                                tint = labelMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Main Interactive Plot Canvas (responsive DrawScope sizing)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(plotBg)
                    .border(1.dp, cardBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .padding(start = 8.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                ) {
                    // Y-Axis percentage ticks
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(34.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        listOf("100%", "75%", "50%", "25%", "0%").forEach { tick ->
                            Text(
                                text = tick,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                color = labelMuted
                            )
                        }
                    }

                    // Plot Canvas with Tap & Horizontal Drag Scrubbing
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 40.dp, top = 4.dp, bottom = 4.dp)
                            .pointerInput(visiblePoints.size) {
                                detectTapGestures { offset ->
                                    if (visiblePoints.isNotEmpty()) {
                                        scrubbedIndex = CpuMemoryTrendCalculator.nearestPointIndex(
                                            touchX = offset.x,
                                            plotWidth = size.width.toFloat(),
                                            pointCount = visiblePoints.size
                                        )
                                    }
                                }
                            }
                            .pointerInput(visiblePoints.size) {
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        if (visiblePoints.isNotEmpty()) {
                                            scrubbedIndex = CpuMemoryTrendCalculator.nearestPointIndex(
                                                touchX = change.position.x,
                                                plotWidth = size.width.toFloat(),
                                                pointCount = visiblePoints.size
                                            )
                                        }
                                    }
                                )
                            }
                            .testTag("realtime_chart_canvas")
                    ) {
                        val plotW = size.width
                        val plotH = size.height
                        if (plotW <= 1f || plotH <= 1f) return@Canvas

                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)

                        // Horizontal dashed gridlines at 0, 25, 50, 75, 100%
                        for (i in 0..4) {
                            val y = (plotH / 4f) * i
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(plotW, y),
                                strokeWidth = 1f,
                                pathEffect = if (i == 4) null else dashEffect
                            )
                        }

                        // Subtle 80% high-utilization reference threshold
                        val warnY = plotH * 0.20f
                        drawLine(
                            color = warnColor.copy(alpha = 0.45f),
                            start = Offset(0f, warnY),
                            end = Offset(plotW, warnY),
                            strokeWidth = 1.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
                        )

                        if (visiblePoints.isEmpty()) return@Canvas

                        val count = visiblePoints.size
                        val stepX = if (count > 1) plotW / (count - 1).toFloat() else 0f

                        if (chartStyle == TrendChartStyle.BARS) {
                            val slotW = plotW / count.coerceAtLeast(1).toFloat()
                            val barW = (slotW * 0.34f).coerceIn(3f, 18f)
                            visiblePoints.forEachIndexed { idx, pt ->
                                val centerX = if (count == 1) plotW / 2f else (idx + 0.5f) * slotW
                                if (showCpu) {
                                    val h = (pt.cpuPercent / 100f).coerceIn(0f, 1f) * plotH
                                    drawRoundRect(
                                        color = cpuColor.copy(alpha = 0.85f),
                                        topLeft = Offset(centerX - barW - 1f, plotH - h),
                                        size = Size(barW, h),
                                        cornerRadius = CornerRadius(4f, 4f)
                                    )
                                }
                                if (showMemory) {
                                    val h = (pt.memoryPercent / 100f).coerceIn(0f, 1f) * plotH
                                    drawRoundRect(
                                        color = memColor.copy(alpha = 0.85f),
                                        topLeft = Offset(centerX + 1f, plotH - h),
                                        size = Size(barW, h),
                                        cornerRadius = CornerRadius(4f, 4f)
                                    )
                                }
                            }
                        } else {
                            val drawAreaFill = chartStyle == TrendChartStyle.AREA
                            if (showMemory) {
                                drawSmoothSeries(
                                    values = visiblePoints.map { it.memoryPercent },
                                    lineColor = memColor,
                                    drawAreaFill = drawAreaFill,
                                    drawNodes = chartStyle == TrendChartStyle.LINE || count <= 3,
                                    plotW = plotW,
                                    plotH = plotH
                                )
                            }
                            if (showCpu) {
                                drawSmoothSeries(
                                    values = visiblePoints.map { it.cpuPercent },
                                    lineColor = cpuColor,
                                    drawAreaFill = drawAreaFill,
                                    drawNodes = chartStyle == TrendChartStyle.LINE || count <= 3,
                                    plotW = plotW,
                                    plotH = plotH
                                )
                            }
                        }

                        // Draw active scrubbed crosshair & highlighted nodes
                        val sIdx = scrubbedIndex?.coerceIn(0, count - 1)
                        if (sIdx != null) {
                            val pt = visiblePoints[sIdx]
                            val x = if (count == 1) plotW / 2f else sIdx * stepX
                            drawLine(
                                color = labelMuted.copy(alpha = 0.85f),
                                start = Offset(x, 0f),
                                end = Offset(x, plotH),
                                strokeWidth = 2f,
                                pathEffect = dashEffect
                            )
                            if (showCpu) {
                                val yCpu = plotH - ((pt.cpuPercent / 100f).coerceIn(0f, 1f) * plotH)
                                drawCircle(color = cpuColor.copy(alpha = 0.25f), radius = 12f, center = Offset(x, yCpu))
                                drawCircle(color = cpuColor, radius = 5.5f, center = Offset(x, yCpu))
                            }
                            if (showMemory) {
                                val yMem = plotH - ((pt.memoryPercent / 100f).coerceIn(0f, 1f) * plotH)
                                drawCircle(color = memColor.copy(alpha = 0.25f), radius = 12f, center = Offset(x, yMem))
                                drawCircle(color = memColor, radius = 5.5f, center = Offset(x, yMem))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Dynamic X-Axis relative time ticks
                val latestTs = visiblePoints.lastOrNull()?.timestampMs ?: System.currentTimeMillis()
                val xLabels = remember(visiblePoints, latestTs) {
                    when {
                        visiblePoints.size >= 4 -> {
                            val last = visiblePoints.lastIndex
                            listOf(0, last / 3, (last * 2) / 3, last).map { idx ->
                                CpuMemoryTrendCalculator.formatRelativeAxisLabel(
                                    visiblePoints[idx].timestampMs,
                                    latestTs
                                )
                            }
                        }
                        visiblePoints.isNotEmpty() -> listOf(
                            "-${selectedWindow.label}",
                            "Live (${visiblePoints.size} pts)",
                            "Now"
                        )
                        else -> listOf("-${selectedWindow.label}", "Waiting for sample…", "Now")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 40.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    xLabels.forEach { label ->
                        Text(
                            text = label,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = labelMuted
                        )
                    }
                }
            }

            HorizontalDivider(color = cardBorder.copy(alpha = 0.6f))

            // Time-Window & Chart Style Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrendTimeWindow.entries.forEach { window ->
                        FilterChip(
                            selected = selectedWindow == window,
                            onClick = {
                                scrubbedIndex = null
                                onSelectWindow(window)
                            },
                            label = { Text(window.label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            modifier = Modifier.testTag("realtime_chart_window_${window.label}")
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TrendChartStyle.entries.forEach { style ->
                        val selected = chartStyle == style
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) cpuColor.copy(alpha = 0.18f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) cpuColor else cardBorder,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { chartStyle = style }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("realtime_chart_style_${style.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = style.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) cpuColor else labelMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawSmoothSeries(
    values: List<Float>,
    lineColor: Color,
    drawAreaFill: Boolean,
    drawNodes: Boolean,
    plotW: Float,
    plotH: Float
) {
    if (values.isEmpty()) return
    if (values.size == 1) {
        val y = plotH - ((values[0] / 100f).coerceIn(0f, 1f) * plotH)
        drawCircle(color = lineColor, radius = 6f, center = Offset(plotW / 2f, y))
        return
    }

    val stepX = plotW / (values.size - 1).toFloat()
    val coords = values.mapIndexed { idx, v ->
        val x = idx * stepX
        val y = plotH - ((v / 100f).coerceIn(0f, 1f) * plotH)
        Offset(x, y)
    }

    val linePath = Path().apply {
        moveTo(coords[0].x, coords[0].y)
        for (i in 0 until coords.lastIndex) {
            val p0 = coords[i]
            val p1 = coords[i + 1]
            val ctrlX = (p0.x + p1.x) / 2f
            cubicTo(ctrlX, p0.y, ctrlX, p1.y, p1.x, p1.y)
        }
    }

    if (drawAreaFill) {
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, plotH)
            lineTo(coords.first().x, plotH)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                startY = 0f,
                endY = plotH
            )
        )
    }

    drawPath(
        path = linePath,
        color = lineColor,
        style = Stroke(
            width = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )

    if (drawNodes) {
        coords.forEach { pt ->
            drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = pt)
        }
    } else {
        // Highlight the latest live trailing sample
        val tail = coords.last()
        drawCircle(color = lineColor.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = tail)
        drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = tail)
    }
}

@Composable
private fun SeriesKpiBadge(
    label: String,
    currentText: String,
    detailText: String,
    color: Color,
    enabled: Boolean,
    isHighContrast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveAlpha = if (enabled) 1f else 0.4f
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = if (enabled) 0.11f else 0.04f))
            .border(
                width = 1.dp,
                color = if (enabled) color.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .alpha(effectiveAlpha)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = currentText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = color
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = detailText,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
