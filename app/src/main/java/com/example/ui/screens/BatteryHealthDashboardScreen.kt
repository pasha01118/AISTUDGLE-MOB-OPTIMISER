package com.example.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WorkHistory
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkManager
import com.example.R
import com.example.viewmodel.OptimiserViewModel
import com.example.worker.HardwareMonitorService
import com.example.worker.HardwareTelemetryReader
import com.example.worker.HardwareTelemetrySample
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Dedicated Battery Health Dashboard powered by Android's [android.os.BatteryManager] API
 * and the WorkManager-backed [HardwareMonitorService] (periodic CPU, RAM, and battery
 * temperature telemetry).
 */
@Composable
fun BatteryHealthDashboardScreen(
    viewModel: OptimiserViewModel,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isHighContrast by viewModel.isHighContrast.collectAsState()
    val isPowerSavingMode by viewModel.isPowerSavingMode.collectAsState()
    val isThermalsCooled by viewModel.isThermalsCooled.collectAsState()
    val batteryInfo by viewModel.batteryInfo.collectAsState()

    val sample by viewModel.hardwareTelemetrySample.collectAsStateWithLifecycle()
    val history by viewModel.hardwareTelemetryHistory.collectAsStateWithLifecycle()
    val isMonitorEnabled by viewModel.isHardwareMonitorEnabled.collectAsStateWithLifecycle()
    val lastWorkerRunMs by viewModel.lastHardwareMonitorWorkerRunMs.collectAsStateWithLifecycle()

    // Observe real WorkManager job states for HardwareMonitorService
    val workManager = remember(context) { WorkManager.getInstance(context.applicationContext) }
    val periodicWorkInfos by remember(workManager) {
        workManager.getWorkInfosForUniqueWorkFlow(HardwareMonitorService.UNIQUE_PERIODIC_WORK)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val immediateWorkInfos by remember(workManager) {
        workManager.getWorkInfosForUniqueWorkFlow(HardwareMonitorService.UNIQUE_IMMEDIATE_WORK)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val workerStateLabel = remember(periodicWorkInfos, immediateWorkInfos, isMonitorEnabled) {
        val imm = immediateWorkInfos.firstOrNull()?.state
        val per = periodicWorkInfos.firstOrNull()?.state
        when {
            imm?.name == "RUNNING" || per?.name == "RUNNING" -> "RUNNING"
            per?.name == "ENQUEUED" -> "SCHEDULED (15m)"
            imm?.name == "SUCCEEDED" && isMonitorEnabled -> "ACTIVE (15m)"
            !isMonitorEnabled -> "PAUSED"
            else -> per?.name ?: "READY"
        }
    }

    // Listen to real-time ACTION_BATTERY_CHANGED broadcasts while dashboard is active
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent != null) {
                    viewModel.refreshHardwareMonitorSample(batteryIntentOverride = intent)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = context.registerReceiver(receiver, filter)
        if (stickyIntent != null) {
            viewModel.refreshHardwareMonitorSample(batteryIntentOverride = stickyIntent)
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    // Smooth 5-second live hardware telemetry ticker while screen is open
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refreshHardwareMonitorSample()
            delay(5_000L)
        }
    }

    val bgColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.background
    val surfaceColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val textColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
    val subTextColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)

    val emerald = if (isHighContrast) Color.Yellow else Color(0xFF00E676)
    val cyan = if (isHighContrast) Color.White else Color(0xFF00E5FF)
    val amber = if (isHighContrast) Color.Yellow else Color(0xFFFFB300)
    val coral = if (isHighContrast) Color.Red else Color(0xFFFF5252)

    val capacityColor = when {
        sample.isCharging -> emerald
        sample.batteryCapacityPercent <= 20 -> coral
        sample.batteryCapacityPercent <= 40 -> amber
        else -> cyan
    }

    val tempColor = when {
        sample.batteryTempCelsius >= 42f -> coral
        sample.batteryTempCelsius >= 38f -> amber
        else -> emerald
    }

    val tempBadge = when {
        sample.batteryTempCelsius >= 42f -> "HOT"
        sample.batteryTempCelsius >= 38f -> "WARM"
        sample.batteryTempCelsius <= 25f -> "COOL"
        else -> "OPTIMAL"
    }

    val remainingTimeText = remember(sample.estimatedRemainingTimeMs, sample.remainingTimeIsUntilFull) {
        HardwareTelemetryReader.formatDurationReadable(
            sample.estimatedRemainingTimeMs,
            sample.remainingTimeIsUntilFull
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .testTag("battery_health_dashboard_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (onBack != null) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("battery_dashboard_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.battery_dashboard_back),
                                    tint = textColor
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.battery_dashboard_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.battery_dashboard_subtitle),
                                fontSize = 11.sp,
                                color = subTextColor
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            viewModel.triggerHardwareMonitorNow()
                            Toast.makeText(
                                context,
                                "HardwareMonitorService WorkManager sample triggered",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("battery_dashboard_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.battery_dashboard_refresh),
                            tint = capacityColor
                        )
                    }
                }
            }

            // 2. Hero Battery Capacity, Charging Status & Estimated Remaining Time Gauge Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, capacityColor.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .testTag("battery_hero_gauge_card"),
                    colors = CardDefaults.cardColors(containerColor = surfaceColor),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        capacityColor.copy(alpha = if (isHighContrast) 0f else 0.12f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Status Pill Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(capacityColor.copy(alpha = 0.18f))
                                    .border(1.dp, capacityColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("battery_charging_status_badge")
                            ) {
                                Icon(
                                    imageVector = if (sample.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                                    contentDescription = sample.chargingStatusLabel,
                                    tint = capacityColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "${sample.chargingStatusLabel.uppercase()} • ${sample.chargeSourceLabel.uppercase()}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = capacityColor
                                )
                            }

                            Text(
                                text = "API LIVE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = emerald
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Animated Radial Arc Gauge
                        val animatedProgress by animateFloatAsState(
                            targetValue = (sample.batteryCapacityPercent / 100f).coerceIn(0f, 1f),
                            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                            label = "battery_arc_progress"
                        )

                        Box(
                            modifier = Modifier
                                .size(210.dp)
                                .testTag("battery_capacity_gauge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokeWidth = size.minDimension * 0.085f
                                val inset = strokeWidth / 2f + 6f
                                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                                val topLeft = Offset(inset, inset)

                                // Background Track (240° sweep)
                                drawArc(
                                    color = outlineColor,
                                    startAngle = 150f,
                                    sweepAngle = 240f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )

                                // Luminous Active Capacity Sweep
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        colors = listOf(capacityColor.copy(alpha = 0.65f), capacityColor, emerald)
                                    ),
                                    startAngle = 150f,
                                    sweepAngle = 240f * animatedProgress,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                )
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${sample.batteryCapacityPercent}%",
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = textColor,
                                    modifier = Modifier.testTag("battery_capacity_percent_text")
                                )
                                Text(
                                    text = stringResource(R.string.battery_current_capacity_label),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                    color = subTextColor
                                )
                            }
                        }

                        // Estimated Remaining Time Banner
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
                                .border(1.dp, outlineColor, RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("battery_estimated_time_card"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = stringResource(R.string.battery_estimated_time_label),
                                    tint = capacityColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = if (sample.remainingTimeIsUntilFull) {
                                            stringResource(R.string.battery_time_to_full_label)
                                        } else {
                                            stringResource(R.string.battery_time_remaining_label)
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = subTextColor
                                    )
                                    Text(
                                        text = remainingTimeText,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        modifier = Modifier.testTag("battery_estimated_time_value")
                                    )
                                }
                            }

                            val powerWatts = if (sample.batteryVoltageMv > 0 && sample.batteryCurrentNowMa != 0) {
                                (sample.batteryVoltageMv / 1000f) * (abs(sample.batteryCurrentNowMa) / 1000f)
                            } else 0f
                            if (powerWatts > 0.05f) {
                                Text(
                                    text = String.format(Locale.US, "%.1f W", powerWatts),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = capacityColor
                                )
                            }
                        }
                    }
                }
            }

            // 3. Real-Time BatteryManager Diagnostics Grid (2 columns x 3 rows)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.battery_diagnostics_section_title),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        color = subTextColor
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BatteryMetricTile(
                            title = "HEALTH",
                            value = sample.batteryHealthLabel,
                            subtitle = "${batteryInfo.healthCapacityPercent}% retention",
                            icon = Icons.Default.HealthAndSafety,
                            accentColor = emerald,
                            surfaceColor = surfaceColor,
                            textColor = textColor,
                            subTextColor = subTextColor,
                            outlineColor = outlineColor,
                            modifier = Modifier.weight(1f).testTag("battery_metric_health")
                        )
                        val tempF = sample.batteryTempCelsius * 9f / 5f + 32f
                        BatteryMetricTile(
                            title = "TEMPERATURE",
                            value = String.format(Locale.US, "%.1f°C", sample.batteryTempCelsius),
                            subtitle = "$tempBadge • ${String.format(Locale.US, "%.0f°F", tempF)}",
                            icon = Icons.Default.DeviceThermostat,
                            accentColor = tempColor,
                            surfaceColor = surfaceColor,
                            textColor = textColor,
                            subTextColor = subTextColor,
                            outlineColor = outlineColor,
                            modifier = Modifier.weight(1f).testTag("battery_metric_temp")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val voltageV = if (sample.batteryVoltageMv > 0) {
                            String.format(Locale.US, "%.2f V", sample.batteryVoltageMv / 1000f)
                        } else "N/A"
                        BatteryMetricTile(
                            title = "VOLTAGE",
                            value = voltageV,
                            subtitle = if (sample.batteryVoltageMv > 0) "${sample.batteryVoltageMv} mV" else "Sensor idle",
                            icon = Icons.Default.Bolt,
                            accentColor = cyan,
                            surfaceColor = surfaceColor,
                            textColor = textColor,
                            subTextColor = subTextColor,
                            outlineColor = outlineColor,
                            modifier = Modifier.weight(1f).testTag("battery_metric_voltage")
                        )

                        val currentStr = when {
                            sample.batteryCurrentNowMa == 0 -> "Idle / N/A"
                            sample.isCharging -> "+${abs(sample.batteryCurrentNowMa)} mA"
                            else -> "-${abs(sample.batteryCurrentNowMa)} mA"
                        }
                        BatteryMetricTile(
                            title = "CURRENT FLOW",
                            value = currentStr,
                            subtitle = if (sample.batteryCurrentAvgMa != 0) "Avg ${abs(sample.batteryCurrentAvgMa)} mA" else sample.chargeSourceLabel,
                            icon = Icons.Default.Power,
                            accentColor = if (sample.isCharging) emerald else amber,
                            surfaceColor = surfaceColor,
                            textColor = textColor,
                            subTextColor = subTextColor,
                            outlineColor = outlineColor,
                            modifier = Modifier.weight(1f).testTag("battery_metric_current")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BatteryMetricTile(
                            title = "CHARGE COUNTER",
                            value = if (sample.batteryChargeCounterMah > 0) "${sample.batteryChargeCounterMah} mAh" else "Hardware N/A",
                            subtitle = "BatteryManager µAh",
                            icon = Icons.Default.BatteryFull,
                            accentColor = cyan,
                            surfaceColor = surfaceColor,
                            textColor = textColor,
                            subTextColor = subTextColor,
                            outlineColor = outlineColor,
                            modifier = Modifier.weight(1f).testTag("battery_metric_charge_counter")
                        )

                        val cyclesDisplay = if (sample.batteryCycleCount > 0) {
                            "${sample.batteryCycleCount} cycles"
                        } else {
                            "~${batteryInfo.cycleCount} est."
                        }
                        BatteryMetricTile(
                            title = "CHEMISTRY",
                            value = sample.batteryTechnology,
                            subtitle = cyclesDisplay,
                            icon = Icons.Default.Memory,
                            accentColor = emerald,
                            surfaceColor = surfaceColor,
                            textColor = textColor,
                            subTextColor = subTextColor,
                            outlineColor = outlineColor,
                            modifier = Modifier.weight(1f).testTag("battery_metric_chemistry")
                        )
                    }
                }
            }

            // 4. WorkManager HardwareMonitorService Real-Time Telemetry Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, cyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .testTag("hardware_monitor_service_card"),
                    colors = CardDefaults.cardColors(containerColor = surfaceColor),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cyan.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WorkHistory,
                                        contentDescription = stringResource(R.string.hardware_monitor_title),
                                        tint = cyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(R.string.hardware_monitor_title),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = textColor
                                    )
                                    Text(
                                        text = "WorkManager • $workerStateLabel",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isMonitorEnabled) emerald else subTextColor
                                    )
                                }
                            }

                            Switch(
                                checked = isMonitorEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.setHardwareMonitorPeriodicEnabled(enabled)
                                },
                                modifier = Modifier.testTag("hardware_monitor_periodic_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = emerald
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // 3 Real-Time HardwareMonitorService Metrics: CPU, RAM, Battery Temp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryPill(
                                label = "CPU LOAD",
                                value = "${sample.cpuUsagePercent.toInt()}%",
                                subtext = "${Runtime.getRuntime().availableProcessors()} cores",
                                accent = cyan,
                                textColor = textColor,
                                subTextColor = subTextColor,
                                outlineColor = outlineColor,
                                isHighContrast = isHighContrast,
                                modifier = Modifier.weight(1f).testTag("hw_monitor_cpu_pill")
                            )
                            val ramDetail = if (sample.ramTotalMb > 0L) {
                                String.format(
                                    Locale.US,
                                    "%.1f/%.1f GB",
                                    sample.ramUsedMb / 1024f,
                                    sample.ramTotalMb / 1024f
                                )
                            } else "Active RAM"
                            TelemetryPill(
                                label = "RAM USAGE",
                                value = "${sample.ramUsagePercent.toInt()}%",
                                subtext = ramDetail,
                                accent = amber,
                                textColor = textColor,
                                subTextColor = subTextColor,
                                outlineColor = outlineColor,
                                isHighContrast = isHighContrast,
                                modifier = Modifier.weight(1f).testTag("hw_monitor_ram_pill")
                            )
                            TelemetryPill(
                                label = "BAT TEMP",
                                value = String.format(Locale.US, "%.1f°C", sample.batteryTempCelsius),
                                subtext = tempBadge,
                                accent = tempColor,
                                textColor = textColor,
                                subTextColor = subTextColor,
                                outlineColor = outlineColor,
                                isHighContrast = isHighContrast,
                                modifier = Modifier.weight(1f).testTag("hw_monitor_temp_pill")
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Multi-Series Live Sparkline Chart (CPU %, RAM %, Battery Temp)
                        HardwareTelemetrySparkline(
                            samples = history,
                            cpuColor = cyan,
                            ramColor = amber,
                            tempColor = tempColor,
                            outlineColor = outlineColor,
                            subTextColor = subTextColor,
                            isHighContrast = isHighContrast
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val lastRunFormatted = remember(lastWorkerRunMs, sample.timestampMs) {
                            val fmt = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
                            val lastLive = fmt.format(Date(sample.timestampMs))
                            if (lastWorkerRunMs > 0L) {
                                "Last WorkManager run: ${fmt.format(Date(lastWorkerRunMs))} • Live: $lastLive"
                            } else {
                                "Live telemetry synced: $lastLive (15m periodic active)"
                            }
                        }
                        Text(
                            text = lastRunFormatted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = subTextColor
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = {
                                viewModel.triggerHardwareMonitorNow()
                                Toast.makeText(
                                    context,
                                    "Enqueued HardwareMonitorWorker telemetry capture",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("hw_monitor_run_now_btn"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isHighContrast) Color.White else cyan,
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.hardware_monitor_sample_now),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // 5. Actionable Battery Protection Controls
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, outlineColor, RoundedCornerShape(16.dp))
                        .testTag("battery_care_actions_card"),
                    colors = CardDefaults.cardColors(containerColor = surfaceColor),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.battery_care_controls_title),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            color = subTextColor
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BatterySaver,
                                    contentDescription = stringResource(R.string.battery_saver_toggle_label),
                                    tint = emerald,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = stringResource(R.string.battery_saver_toggle_label),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor
                                    )
                                    Text(
                                        text = stringResource(R.string.battery_saver_toggle_desc),
                                        fontSize = 10.sp,
                                        color = subTextColor
                                    )
                                }
                            }
                            Switch(
                                checked = isPowerSavingMode,
                                onCheckedChange = { enabled ->
                                    viewModel.setPowerSavingMode(enabled, reason = "Battery Health Dashboard")
                                },
                                modifier = Modifier.testTag("battery_dashboard_saver_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = emerald
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = outlineColor)
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.setThermalsCooled(!isThermalsCooled)
                                    Toast.makeText(
                                        context,
                                        if (!isThermalsCooled) "Thermal cooling profile engaged" else "Thermal cooling profile relaxed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("battery_dashboard_cool_btn"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, cyan.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.AcUnit, contentDescription = null, tint = cyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isThermalsCooled) "Cooling Active" else "Cool Battery",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    viewModel.scanAppsForBatteryDrain()
                                    viewModel.hibernateAllDrainingApps()
                                    Toast.makeText(
                                        context,
                                        "Scanned & hibernated high-drain background apps",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("battery_dashboard_hibernate_btn"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, emerald.copy(alpha = 0.6f))
                            ) {
                                Icon(Icons.Default.BatterySaver, contentDescription = null, tint = emerald, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Hibernate Drainers",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun BatteryMetricTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    surfaceColor: Color,
    textColor: Color,
    subTextColor: Color,
    outlineColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.border(1.dp, outlineColor, RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = surfaceColor),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = title,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = subTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TelemetryPill(
    label: String,
    value: String,
    subtext: String,
    accent: Color,
    textColor: Color,
    subTextColor: Color,
    outlineColor: Color,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
            .border(1.dp, outlineColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = subTextColor,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            fontSize = 17.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            color = accent,
            maxLines = 1
        )
        Text(
            text = subtext,
            fontSize = 9.sp,
            color = textColor.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HardwareTelemetrySparkline(
    samples: List<HardwareTelemetrySample>,
    cpuColor: Color,
    ramColor: Color,
    tempColor: Color,
    outlineColor: Color,
    subTextColor: Color,
    isHighContrast: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
            .border(1.dp, outlineColor, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TELEMETRY TIMELINE (${samples.size} SAMPLES)",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = subTextColor
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LegendDot("CPU", cpuColor)
                LegendDot("RAM", ramColor)
                LegendDot("TEMP", tempColor)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .testTag("hardware_monitor_sparkline_canvas")
        ) {
            val w = size.width
            val h = size.height

            // Subtle horizontal guide lines
            for (step in 0..2) {
                val y = h * (step / 2f)
                drawLine(
                    color = outlineColor.copy(alpha = 0.45f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f
                )
            }

            if (samples.isEmpty()) return@Canvas

            val points = if (samples.size == 1) listOf(samples.first(), samples.first()) else samples
            val xStep = if (points.size > 1) w / (points.size - 1).toFloat() else w

            fun drawSeries(color: Color, extractor: (HardwareTelemetrySample) -> Float) {
                val path = Path()
                points.forEachIndexed { idx, s ->
                    val x = idx * xStep
                    val norm = extractor(s).coerceIn(0f, 1f)
                    val y = h - (norm * (h - 10f)) - 5f
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                )
            }

            drawSeries(cpuColor) { it.cpuUsagePercent / 100f }
            drawSeries(ramColor) { it.ramUsagePercent / 100f }
            // Map 15°C..55°C onto 0..1 vertical scale
            drawSeries(tempColor) { (it.batteryTempCelsius - 15f) / 40f }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = label,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
    }
}
