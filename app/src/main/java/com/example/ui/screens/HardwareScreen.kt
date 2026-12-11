package com.example.ui.screens

import android.widget.Toast
import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.os.Vibrator
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.Hardware7DayTrendsCard
import com.example.ui.components.HardwareLottieThresholdStrip
import com.example.ui.components.HardwareMetricType
import com.example.ui.components.HardwareThresholdLottieIcon
import com.example.ui.components.PermissionManagerPanel
import com.example.ui.components.RealtimeCpuMemoryTrendChart
import com.example.util.HardwareReportExporter
import com.example.viewmodel.OptimiserViewModel
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlinx.coroutines.delay
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import com.example.worker.HardwareTelemetryReader
import java.io.File
import java.text.DecimalFormat
import java.util.Locale

@Composable
fun HardwareScreen(
    viewModel: OptimiserViewModel,
    modifier: Modifier = Modifier
) {
    val isHighContrast by viewModel.isHighContrast.collectAsState()
    val isDark by viewModel.isDarkTheme.collectAsState()
    
    // Sub-Categories aligned with the screenshots + 7-Day Trends & Permission Manager
    val categories = listOf("Dashboard", "7-Day Trends", "Permissions", "Device", "System", "CPU", "Battery", "Sensors", "Apps", "Tests")
    var selectedCategory by remember { mutableStateOf("Dashboard") }

    val activeBgColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.background
    val activeTextColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
    val activeSubTextColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
    val activeBorderColor = if (isHighContrast) Color.White else Color.Transparent

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(activeBgColor)
    ) {
        // DevInfo Styled Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isHighContrast) Color.Black 
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                )
                .padding(top = 16.dp, bottom = 8.dp, start = 16.dp, end = 16.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "DevInfo Launcher",
                            tint = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "DevInfo",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        ),
                        color = activeTextColor
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = { viewModel.scanSystem() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh System Specs",
                            tint = activeTextColor
                        )
                    }
                }
            }
        }

        // Horizontal Category Tabs
        ScrollableTabRow(
            categories = categories,
            selected = selectedCategory,
            onSelect = { selectedCategory = it },
            isHighContrast = isHighContrast
        )

        Divider(
            thickness = 1.dp,
            color = if (isHighContrast) Color.White else Color.White.copy(alpha = 0.1f)
        )

        // Contents Based on Categories
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            when (selectedCategory) {
                "Dashboard" -> DashboardView(viewModel = viewModel, onNavigateToTests = { selectedCategory = "Tests" }, isHighContrast = isHighContrast)
                "7-Day Trends" -> HardwareTrendsTabView(viewModel = viewModel, isHighContrast = isHighContrast)
                "Permissions" -> PermissionsTabView(viewModel = viewModel, isHighContrast = isHighContrast)
                "Device" -> DeviceView(isHighContrast = isHighContrast)
                "System" -> SystemView(isHighContrast = isHighContrast)
                "CPU" -> CpuView(isHighContrast = isHighContrast)
                "Battery" -> BatteryHealthDashboardScreen(
                    viewModel = viewModel,
                    onBack = null,
                    modifier = Modifier.fillMaxSize()
                )
                "Sensors" -> SensorsView(isHighContrast = isHighContrast)
                "Apps" -> AppsDiagnosticView(isHighContrast = isHighContrast)
                "Tests" -> DiagnosticTestsView(isHighContrast = isHighContrast)
            }
        }
    }
}

@Composable
fun ScrollableTabRow(
    categories: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    isHighContrast: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        categories.forEach { category ->
            val isSelected = selected == category
            val activeTabBg = if (isSelected) {
                if (isHighContrast) Color.White else MaterialTheme.colorScheme.primaryContainer
            } else {
                if (isHighContrast) Color.Black else Color.Transparent
            }
            val activeTabBorder = if (isHighContrast) {
                Color.White
            } else {
                if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f)
            }
            val activeTabText = if (isSelected) {
                if (isHighContrast) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                if (isHighContrast) Color.White else Color.Gray
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(activeTabBg)
                    .border(1.dp, activeTabBorder, RoundedCornerShape(20.dp))
                    .clickable { onSelect(category) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = category,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = activeTabText
                )
            }
        }
    }
}

// ==================== 1. DASHBOARD VIEW ====================
@Composable
fun DashboardView(
    viewModel: OptimiserViewModel,
    onNavigateToTests: () -> Unit,
    isHighContrast: Boolean
) {
    val scrollState = rememberScrollState()
    
    val context = LocalContext.current
    val batteryInfo by viewModel.batteryInfo.collectAsState()
    val storageInfo by viewModel.storageInfo.collectAsState()
    val hardware7DayTrends by viewModel.hardware7DayTrends.collectAsState()
    val isExportingCsv by viewModel.isExportingCsv.collectAsState()
    val isExportingPdf by viewModel.isExportingPdf.collectAsState()
    val lastReportExport by viewModel.lastReportExport.collectAsState()

    val coreCount = remember { Runtime.getRuntime().availableProcessors().coerceIn(1, 16) }
    var coreFreqs by remember { mutableStateOf(List(coreCount) { 0 }) }
    var ramPct by remember { mutableStateOf(0f) }
    var ramUsedMb by remember { mutableStateOf(0L) }
    var ramTotalMb by remember { mutableStateOf(0L) }
    val storagePct = if (storageInfo.totalMB > 0) {
        ((storageInfo.usedMB.toFloat() / storageInfo.totalMB.toFloat()) * 100f).coerceIn(0f, 100f)
    } else {
        0f
    }

    var cpuHistory by remember { mutableStateOf(List(10) { 0f }) }
    var ramHistory by remember { mutableStateOf(List(10) { 0f }) }

    // Poll real device telemetry via HardwareTelemetryReader and readable cpufreq sysfs nodes
    LaunchedEffect(Unit) {
        while (true) {
            val sample = HardwareTelemetryReader.captureSample(context, source = "HARDWARE_TAB")
            val realFreqs = List(coreCount) { coreIdx ->
                try {
                    val f = File("/sys/devices/system/cpu/cpu$coreIdx/cpufreq/scaling_cur_freq")
                    if (f.canRead()) {
                        ((f.readText().trim().toLongOrNull() ?: 0L) / 1000L).toInt()
                    } else 0
                } catch (_: Exception) {
                    0
                }
            }
            coreFreqs = realFreqs
            ramPct = sample.ramUsagePercent.coerceIn(0f, 100f)
            ramUsedMb = sample.ramUsedMb
            ramTotalMb = sample.ramTotalMb

            val avgReadableMhz = realFreqs.filter { it > 0 }.let { if (it.isNotEmpty()) it.average().toInt() else 0 }
            cpuHistory = (cpuHistory + sample.cpuUsagePercent).takeLast(10)
            ramHistory = (ramHistory + ramPct).takeLast(10)
            viewModel.updateLiveCpuTelemetry(sample.cpuUsagePercent, avgReadableMhz)
            delay(2000)
        }
    }

    val cardBg = if (isHighContrast) Color.Black else Color(0xFF0F0F14)
    val cardBorder = if (isHighContrast) Color.White else Color.White.copy(alpha = 0.1f)
    val textPrimary = Color.White
    val textAccent = if (isHighContrast) Color.Yellow else Color(0xFF00E676)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Brand Launcher Device Header Card (Matches Page 1 NOTHING A015 ANDROID 16)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Smartphone,
                        contentDescription = "Nothing Device",
                        tint = textAccent,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text("NOTHING", fontSize = 14.sp, fontWeight = FontWeight.Black, color = textPrimary)
                        Text("A015", fontSize = 11.sp, color = Color.Gray)
                    }
                }
            }

            Card(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Android,
                        contentDescription = "Android Version",
                        tint = textAccent,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text("ANDROID 16", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                        Text("Baklava", fontSize = 11.sp, color = Color.Gray)
                    }
                }
            }
        }

        // Lottie-Based Hardware Monitoring Threshold Indicators (CPU, RAM, Temp)
        val liveCpuPercent = cpuHistory.lastOrNull() ?: 42f
        HardwareLottieThresholdStrip(
            cpuPercent = liveCpuPercent,
            ramPercent = ramPct,
            temperatureCelsius = batteryInfo.temperatureCelsius,
            isHighContrast = isHighContrast
        )

        // Gauges & Storage Display
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, if (isHighContrast) Color.White else Color(0xFF00E676).copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // RAM Gauge Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .background(
                                        if (isHighContrast) Color.Black else Color(0xFF00E676).copy(alpha = 0.1f), 
                                        CircleShape
                                    )
                                    .border(2.dp, textAccent, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${ramPct.toInt()}%",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    color = textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    HardwareThresholdLottieIcon(
                                        metricType = HardwareMetricType.RAM,
                                        isThresholdExceeded = ramPct >= 75f,
                                        isHighContrast = isHighContrast,
                                        size = 26.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("RAM Gauge", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                }
                                val ramFreeMb = (ramTotalMb - ramUsedMb).coerceAtLeast(0L)
                                val totalGbText = if (ramTotalMb > 0L) {
                                    String.format(Locale.US, "%.2f GB Total System", ramTotalMb / 1024f)
                                } else {
                                    "Reading System RAM..."
                                }
                                Text(totalGbText, fontSize = 10.sp, color = Color.LightGray)
                                Text("$ramUsedMb MB Used | $ramFreeMb MB Free", fontSize = 10.sp, color = textAccent)
                            }
                        }
                    }

                    val ramFreeEndMb = (ramTotalMb - ramUsedMb).coerceAtLeast(0L)
                    Column(horizontalAlignment = Alignment.End) {
                        Text("$ramUsedMb MB used", fontSize = 10.sp, color = Color.White)
                        Text("$ramFreeEndMb MB free", fontSize = 10.sp, color = textAccent)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Divider(color = Color.White.copy(alpha = 0.1f))
                Spacer(modifier = Modifier.height(12.dp))

                // CPU Mediatek Dimensity Widget with Lottie Alert Icon
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HardwareThresholdLottieIcon(
                        metricType = HardwareMetricType.CPU,
                        isThresholdExceeded = liveCpuPercent >= 75f,
                        isHighContrast = isHighContrast,
                        size = 28.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Mediatek Dimensity 7300 (${liveCpuPercent.toInt()}% Load)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Cores Speeds Grid (Speeds fluctuating live!)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val chunkedCores = coreFreqs.chunked(4)
                    chunkedCores.forEachIndexed { rowIndex, cores ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            cores.forEachIndexed { colIndex, speed ->
                                val coreIdx = rowIndex * 4 + colIndex + 1
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 4.dp)
                                        .background(Color(0xFF16161F), RoundedCornerShape(6.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(6.dp))
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("Core $coreIdx", fontSize = 8.sp, color = Color.Gray)
                                        Text("$speed Mhz", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = textAccent)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Divider(color = Color.White.copy(alpha = 0.1f))
                Spacer(modifier = Modifier.height(12.dp))

                // Internal Storage Progress (Used: 100.9 GB, Total: 108.0 GB, 93%)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.SdCard,
                            contentDescription = "Internal Storage",
                            tint = textAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Internal Storage", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                    }
                    Text("93%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = textAccent)
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { 0.93f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = textAccent,
                    trackColor = Color(0xFF16161F)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Used: 100.9 GB, Total: 108.0 GB",
                    fontSize = 10.sp,
                    color = Color.LightGray
                )
            }
        }

        // Real-time Interactive CPU & Memory Trends Visualization
        val realtimeCpuMemTrends by viewModel.realtimeCpuMemTrends.collectAsState()
        val isRealtimeChartPaused by viewModel.isRealtimeChartPaused.collectAsState()
        val selectedTrendWindow by viewModel.selectedTrendWindow.collectAsState()
        RealtimeCpuMemoryTrendChart(
            allPoints = realtimeCpuMemTrends,
            selectedWindow = selectedTrendWindow,
            isPaused = isRealtimeChartPaused,
            isHighContrast = isHighContrast,
            onSelectWindow = { viewModel.selectTrendWindow(it) },
            onTogglePause = { viewModel.toggleRealtimeChartPaused() },
            onCaptureNow = { viewModel.captureRealtimeTrendSampleNow() }
        )

        // 7-Day Hardware Performance Trends & Bottleneck Analytics
        val dashboardContext = LocalContext.current
        Hardware7DayTrendsCard(
            trends = hardware7DayTrends,
            isHighContrast = isHighContrast,
            isExportingCsv = isExportingCsv,
            isExportingPdf = isExportingPdf,
            onExportCsv = {
                viewModel.exportHardwareReportCsv(dashboardContext) { res ->
                    if (res != null) {
                        Toast.makeText(dashboardContext, "CSV report saved: ${res.publicDisplayPath}", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(dashboardContext, "CSV export failed.", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onExportPdf = {
                viewModel.exportHardwareReportPdf(dashboardContext) { res ->
                    if (res != null) {
                        Toast.makeText(dashboardContext, "PDF report saved: ${res.publicDisplayPath}", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(dashboardContext, "PDF export failed.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        // DOWNLOADABLE DIAGNOSTIC DATA EXPORTER (CSV, PDF & JSON)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (isHighContrast) Color.White else Color(0xFF00E676).copy(alpha = 0.3f),
                    RoundedCornerShape(12.dp)
                )
                .testTag("hardware_export_card"),
            colors = CardDefaults.cardColors(
                containerColor = if (isHighContrast) Color.Black else Color(0xFF0F1C14)
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            val context = LocalContext.current
            var isExporting by remember { mutableStateOf(false) }
            var exportFilePath by remember { mutableStateOf<String?>(null) }
            var showExportConfirmation by remember { mutableStateOf(false) }
            var exportDialogJsonText by remember { mutableStateOf("") }
            
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = "Export icon",
                        tint = if (isHighContrast) Color.White else Color(0xFF00E676),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "HARDWARE REPORTS & DATA PORTABILITY",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isHighContrast) Color.White else Color(0xFF00E676),
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Export hardware performance logs, 7-day bottleneck trends, and battery health diagnostics as CSV, PDF, or JSON reports for record-keeping.",
                    fontSize = 11.sp,
                    color = if (isHighContrast) Color.White else Color.LightGray
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.exportHardwareReportCsv(context) { res ->
                                if (res != null) {
                                    Toast.makeText(context, "CSV saved to ${res.publicDisplayPath}", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "CSV export failed.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isExportingCsv && !isExportingPdf,
                        border = BorderStroke(1.dp, if (isHighContrast) Color.White else Color(0xFF00E676)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("hardware_export_csv_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isExportingCsv) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color(0xFF00E676), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.TableChart, contentDescription = "Export CSV", tint = if (isHighContrast) Color.White else Color(0xFF00E676), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("EXPORT CSV", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = if (isHighContrast) Color.White else Color(0xFF00E676))
                        }
                    }

                    Button(
                        onClick = {
                            viewModel.exportHardwareReportPdf(context) { res ->
                                if (res != null) {
                                    Toast.makeText(context, "PDF saved to ${res.publicDisplayPath}", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, "PDF export failed.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isExportingCsv && !isExportingPdf,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isHighContrast) Color.White else Color(0xFFE53935),
                            contentColor = if (isHighContrast) Color.Black else Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("hardware_export_pdf_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isExportingPdf) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("EXPORT PDF", fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                
                Button(
                    onClick = {
                        isExporting = true
                        viewModel.exportDiagnosticData(context) { file, jsonStr ->
                            isExporting = false
                            if (file != null) {
                                exportFilePath = file.absolutePath
                                exportDialogJsonText = jsonStr
                                showExportConfirmation = true
                                Toast.makeText(context, "Exported successfully to Downloads!", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "Export failed. Please try again.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isHighContrast) Color.White else Color(0xFF00E676),
                        contentColor = if (isHighContrast) Color.Black else Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("hardware_export_download_json_button"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.Black)
                    } else {
                        Icon(imageVector = Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GENERATE & DOWNLOAD JSON REPORT", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // CSV / PDF Report Export Confirmation & Share Card
                lastReportExport?.let { report ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF00E676).copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .testTag("hardware_report_confirmation_card"),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF131F17)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "✓ ${report.format} Hardware Report Ready (${(report.byteSize / 1024).coerceAtLeast(1)} KB)",
                                color = Color(0xFF00E676),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Saved: ${report.publicDisplayPath}",
                                color = Color.White,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                if (report.format == "CSV") {
                                    TextButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            val clip = android.content.ClipData.newPlainText("HARDWARE_CSV_REPORT", report.textPreview)
                                            clipboard.setPrimaryClip(clip)
                                            Toast.makeText(context, "CSV report copied to clipboard!", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Text("COPY CSV", color = Color(0xFF00E676), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        val mime = if (report.format == "PDF") "application/pdf" else "text/csv"
                                        val shared = HardwareReportExporter.shareExportedFile(context, report.file, mime)
                                        if (!shared) {
                                            Toast.makeText(context, "Report saved at ${report.publicDisplayPath}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.testTag("share_hardware_report_button")
                                ) {
                                    Text("SHARE / OPEN", color = Color(0xFF40C4FF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { viewModel.dismissReportExportBanner() }) {
                                    Text("CLOSE", color = Color.LightGray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                
                if (showExportConfirmation && exportFilePath != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.Green.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF131F17)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("✓ Diagnostic File Saved!", color = Color.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Path: $exportFilePath \n\nThis file is structured for offline analytics & notebook imports.", color = Color.White, fontSize = 10.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        val clip = android.content.ClipData.newPlainText("DIAGNOSTICS_JSON", exportDialogJsonText)
                                        clipboard.setPrimaryClip(clip)
                                        Toast.makeText(context, "Full JSON copied to clipboard!", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text("COPY JSON DUMP", color = Color.Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { showExportConfirmation = false }) {
                                    Text("CLOSE", color = Color.LightGray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Indicators (Sensors / All apps counts)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Sensors,
                        contentDescription = "Sensor indicator",
                        tint = textAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("25", fontSize = 16.sp, fontWeight = FontWeight.Black, color = textPrimary)
                        Text("Sensors Available", fontSize = 9.sp, color = Color.Gray)
                    }
                }
            }

            Card(
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = "Apps Count",
                        tint = textAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("494", fontSize = 16.sp, fontWeight = FontWeight.Black, color = textPrimary)
                        Text("Total Installed Apps", fontSize = 9.sp, color = Color.Gray)
                    }
                }
            }
        }

        // Quick footer action navigation matching Bottom Shortcuts (Widgets, Monitor, Tests)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { }
                ) {
                    Icon(Icons.Default.Layers, contentDescription = "Widgets", tint = textAccent, modifier = Modifier.size(20.dp))
                    Text("Widgets", fontSize = 10.sp, color = textPrimary)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { }
                ) {
                    Icon(Icons.Default.MonitorHeart, contentDescription = "Monitor", tint = textAccent, modifier = Modifier.size(20.dp))
                    Text("Monitor", fontSize = 10.sp, color = textPrimary)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onNavigateToTests() }
                ) {
                    Icon(Icons.Default.PlaylistAddCheck, contentDescription = "Tests", tint = textAccent, modifier = Modifier.size(20.dp))
                    Text("Tests", fontSize = 10.sp, color = textPrimary)
                }
            }
        }
    }
}

// ==================== 2. DEVICE INFO VIEW ====================
@Composable
fun DeviceView(isHighContrast: Boolean) {
    val items = listOf(
        "Device Name" to "A015",
        "Model" to "A015",
        "Manufacturer" to "Nothing",
        "Device" to "Tetris",
        "Board" to "Tetris",
        "Hardware" to "mt6878",
        "Brand" to "Nothing",
        "Google Advertising ID" to "61495a53-ab42-430d-a1f3-c37b76a7d40",
        "Android Device ID" to "414d7f319a8c5f1d",
        "Hardware Serial" to "unknown",
        "Build Fingerprint" to "Nothing/TetrisIND/Tetris:16/BP2A.250605.031.A3/2604151709:user/release-keys",
        "Device Type" to "GSM",
        "Network Operator" to "airtel",
        "Network Type" to "LTE",
        "USB Debugging" to "On"
    )
    KeyValueDetailsList(title = "DEVICE HARDWARE DETAILS", items = items, isHighContrast = isHighContrast)
}

// ==================== 3. SYSTEM VIEW ====================
@Composable
fun SystemView(isHighContrast: Boolean) {
    val items = listOf(
        "Version Name" to "Android 16 Baklava",
        "API Level" to "36",
        "Build Number" to "B4.1-260415-1709",
        "Build Time" to "15 Apr 2026 14:39:29 GMT+05:30",
        "Build ID" to "BP2A.250605.031.A3",
        "Security Patch Level" to "2026-04-01",
        "Release Date" to "June 10, 2025",
        "Root Access" to "No",
        "System Uptime" to "17:08:33",
        "Seamless Updates" to "Supported",
        "Dynamic Partitions" to "Supported",
        "Project Treble" to "Supported (VNDK 34.0)",
        "Java Runtime" to "Android Runtime 0.9",
        "Java VM" to "ART 2.1.0",
        "Kernel Architecture" to "aarch64",
        "Widevine DRM Vendor" to "com.google.android.widevine",
        "DRM Version" to "18.0.0@341310000",
        "DRM Security Level" to "L1",
        "DRM Algorithms" to "AES/CBC/NoPadding, HmacSHA256"
    )
    KeyValueDetailsList(title = "OPERATING SYSTEM", items = items, isHighContrast = isHighContrast)
}

// ==================== 4. CPU VIEW ====================
@Composable
fun CpuView(isHighContrast: Boolean) {
    val items = listOf(
        "Processor SOC" to "Mediatek Dimensity 7300",
        "Cores Count" to "8",
        "CPU Struct" to "4 x Cortex-A78 @ 2.5 GHz\n4 x Cortex-A55 @ 2.0 GHz",
        "Fabrication Node" to "4 nm (TSMC N4)",
        "Supported ABIs" to "arm64-v8a",
        "GPU Renderer" to "Mali-G615 MC2",
        "GPU Vendor" to "ARM",
        "OpenGL ES version" to "3.2 v1.r44p1",
        "Vulkan Version" to "1.3",
        "Dynamic Frequency Range" to "400 Mhz - 2500 Mhz"
    )
    KeyValueDetailsList(title = "CENTRAL PROCESSING UNIT", items = items, isHighContrast = isHighContrast)
}

// ==================== 5. BATTERY VIEW ====================
@Composable
fun BatteryRechartsCard(isHighContrast: Boolean) {
    val htmlContent = remember(isHighContrast) {
        val bgHex = if (isHighContrast) "#000000" else "#0F0F14"
        val textHex = "#FFFFFF"
        val accentHex = if (isHighContrast) "#FFFF00" else "#00E676"
        val lineHex = if (isHighContrast) "#FFFFFF" else "#FF5252"
        val gridHex = if (isHighContrast) "rgba(255,255,255,0.2)" else "rgba(255,255,255,0.06)"
        
        """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
            <style>
                body {
                    margin: 0;
                    padding: 8px;
                    background-color: $bgHex;
                    color: $textHex;
                    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
                    overflow: hidden;
                }
                .container {
                    display: flex;
                    flex-direction: column;
                    align-items: center;
                    width: 100%;
                }
                .title {
                    font-size: 11px;
                    font-weight: 800;
                    letter-spacing: 1px;
                    color: $accentHex;
                    align-self: flex-start;
                    margin-bottom: 8px;
                    text-transform: uppercase;
                }
                .chart-container {
                    position: relative;
                    width: 100%;
                    height: 140px;
                }
                svg {
                    width: 100%;
                    height: 100%;
                }
                .tooltip {
                    position: absolute;
                    background: rgba(0,0,0,0.85);
                    border: 1px solid $accentHex;
                    border-radius: 4px;
                    padding: 4px 8px;
                    font-size: 10px;
                    display: none;
                    pointer-events: none;
                }
            </style>
        </head>
        <body>
            <div class="container">
                <div class="title">RECHARTS Battery 24h Discharge</div>
                <div class="chart-container">
                    <svg viewBox="0 0 500 130">
                        <line x1="40" y1="10" x2="480" y2="10" stroke="$gridHex" stroke-width="1"></line>
                        <line x1="40" y1="40" x2="480" y2="40" stroke="$gridHex" stroke-width="1"></line>
                        <line x1="40" y1="70" x2="480" y2="70" stroke="$gridHex" stroke-width="1"></line>
                        <line x1="40" y1="100" x2="480" y2="100" stroke="$gridHex" stroke-width="1"></line>
                        
                        <line x1="40" y1="10" x2="40" y2="100" stroke="$gridHex" stroke-width="1.5"></line>
                        <line x1="40" y1="100" x2="480" y2="100" stroke="$gridHex" stroke-width="1.5"></line>
                        
                        <text x="10" y="14" fill="#888" font-size="8">100%</text>
                        <text x="10" y="44" fill="#888" font-size="8">70%</text>
                        <text x="10" y="74" fill="#888" font-size="8">40%</text>
                        <text x="10" y="104" fill="#888" font-size="8">10%</text>

                        <text x="40" y="115" fill="#888" font-size="8" text-anchor="middle">24h</text>
                        <text x="150" y="115" fill="#888" font-size="8" text-anchor="middle">18h</text>
                        <text x="260" y="115" fill="#888" font-size="8" text-anchor="middle">12h</text>
                        <text x="370" y="115" fill="#888" font-size="8" text-anchor="middle">6h</text>
                        <text x="480" y="115" fill="#888" font-size="8" text-anchor="middle">Now</text>
                        
                        <defs>
                            <linearGradient id="areaGrad" x1="0" y1="0" x2="0" y2="1">
                                <stop offset="0%" stop-color="$lineHex" stop-opacity="0.3"/>
                                <stop offset="100%" stop-color="$lineHex" stop-opacity="0"/>
                            </linearGradient>
                        </defs>
                        
                        <path d="M 40,10 L 150,28 L 260,49 L 370,69 L 480,83 L 480,100 L 40,100 Z" fill="url(#areaGrad)"></path>
                        
                        <path d="M 40,10 Q 95,19 150,28 T 260,49 T 370,69 T 480,83" 
                              fill="none" stroke="$lineHex" stroke-width="3.5" stroke-linecap="round"></path>
                        
                        <circle cx="40" cy="10" r="4.5" fill="$lineHex" stroke="$bgHex" stroke-width="1.5" onclick="showTip(this, '24h ago', '100%')"></circle>
                        <circle cx="150" cy="28" r="4.5" fill="$lineHex" stroke="$bgHex" stroke-width="1.5" onclick="showTip(this, '18h ago', '85%')"></circle>
                        <circle cx="260" cy="49" r="4.5" fill="$lineHex" stroke="$bgHex" stroke-width="1.5" onclick="showTip(this, '12h ago', '72%')"></circle>
                        <circle cx="370" cy="69" r="4.5" fill="$lineHex" stroke="$bgHex" stroke-width="1.5" onclick="showTip(this, '6h ago', '48%')"></circle>
                        <circle cx="480" cy="83" r="4.5" fill="$lineHex" stroke="$bgHex" stroke-width="1.5" onclick="showTip(this, 'Now', '37%')"></circle>
                    </svg>
                    <div id="tip" class="tooltip"></div>
                </div>
            </div>
            
            <script>
                function showTip(elem, hourLabel, valText) {
                    var tip = document.getElementById('tip');
                    var svg = elem.ownerSVGElement;
                    var rect = svg.getBoundingClientRect();
                    var cx = parseFloat(elem.getAttribute('cx'));
                    var cy = parseFloat(elem.getAttribute('cy'));
                    
                    var ratioX = rect.width / 500;
                    var ratioY = rect.height / 130;
                    
                    tip.style.left = (cx * ratioX) + 'px';
                    tip.style.top = (cy * ratioY - 32) + 'px';
                    tip.innerHTML = "<strong>" + hourLabel + "</strong><br/>Battery: " + valText;
                    tip.style.display = 'block';
                    
                    setTimeout(function() {
                        tip.style.display = 'none';
                    }, 2200);
                }
            </script>
        </body>
        </html>
        """.trimIndent()
    }
    
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(185.dp)
            .border(1.dp, if (isHighContrast) Color.White else Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
            .testTag("battery_recharts_chart_card"),
        colors = CardDefaults.cardColors(containerColor = if (isHighContrast) Color.Black else Color(0xFF0F0F14)),
        shape = RoundedCornerShape(12.dp)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }
                    webViewClient = WebViewClient()
                    setBackgroundColor(if (isHighContrast) android.graphics.Color.BLACK else android.graphics.Color.parseColor("#0F0F14"))
                }
            },
            update = { webView ->
                webView.loadDataWithBaseURL("https://recharts.org", htmlContent, "text/html", "UTF-8", null)
            }
        )
    }
}

@Composable
fun BatteryView(viewModel: OptimiserViewModel, isHighContrast: Boolean) {
    val batteryInfo by viewModel.batteryInfo.collectAsState()
    
    val items = listOf(
        "Current Charge Level" to "${batteryInfo.percentage}% (${if (batteryInfo.isCharging) "Charging" else "Discharging"})",
        "Raw Power Output" to "-2.81 Watts",
        "Voltage" to "3.80 Volts",
        "Battery Temperature" to String.format(Locale.US, "%.1f°C (%.1f°F)", batteryInfo.temperatureCelsius, batteryInfo.temperatureCelsius * 1.8f + 32),
        "Health Assessment" to batteryInfo.health,
        "Power Source" to if (batteryInfo.isCharging) "AC Adapter" else "Battery",
        "Technology" to "Li-ion",
        "Total Design Capacity" to "5000.0 mAh"
    )
    
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                contentAlignment = Alignment.Center
            ) {
                // Circle battery gauge matching of real percentage!
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .background(
                            if (isHighContrast) Color.Black else Color(0xFFFFB300).copy(alpha = 0.1f), 
                            CircleShape
                        )
                        .border(3.dp, if (isHighContrast) Color.White else Color(0xFFFFB300), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${batteryInfo.percentage}%",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White
                        )
                        Text(
                            text = if (batteryInfo.isCharging) "CHARGING" else "DISCHARGING",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isHighContrast) Color.Yellow else Color(0xFFFFB300)
                        )
                    }
                }
            }
        }
        
        item {
            BatteryRechartsCard(isHighContrast = isHighContrast)
        }
        
        items(items) { (key, value) ->
            KeyValueRow(key = key, value = value)
        }
    }
}

// ==================== 6. SENSORS VIEW (Real Android SensorManager Telemetry) ====================
@Composable
fun SensorsView(isHighContrast: Boolean) {
    val context = LocalContext.current
    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }

    val accSensor = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val magSensor = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    val gyroSensor = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) }
    val lightSensor = remember(sensorManager) { sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT) }

    var accValues by remember { mutableStateOf<Triple<Float, Float, Float>?>(null) }
    var magValues by remember { mutableStateOf<Triple<Float, Float, Float>?>(null) }
    var gyroValues by remember { mutableStateOf<Triple<Float, Float, Float>?>(null) }
    var lightVal by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(sensorManager) {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event == null) return
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> if (event.values.size >= 3) {
                        accValues = Triple(event.values[0], event.values[1], event.values[2])
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> if (event.values.size >= 3) {
                        magValues = Triple(event.values[0], event.values[1], event.values[2])
                    }
                    Sensor.TYPE_GYROSCOPE -> if (event.values.size >= 3) {
                        gyroValues = Triple(event.values[0], event.values[1], event.values[2])
                    }
                    Sensor.TYPE_LIGHT -> if (event.values.isNotEmpty()) {
                        lightVal = event.values[0]
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        accSensor?.let { sensorManager?.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        magSensor?.let { sensorManager?.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        gyroSensor?.let { sensorManager?.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        lightSensor?.let { sensorManager?.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }

        onDispose {
            sensorManager?.unregisterListener(listener)
        }
    }

    val textAccent = if (isHighContrast) Color.Yellow else Color(0xFF00E676)
    val cardBg = if (isHighContrast) Color.Black else Color(0xFF0F0F14)
    val cardBorder = if (isHighContrast) Color.White else Color.White.copy(alpha = 0.12f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "REAL-TIME ANDROID SENSOR TELEMETRY",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        item {
            val accOutput = when {
                accSensor == null -> "Hardware sensor unavailable on this device"
                accValues == null -> "Awaiting live SensorManager event…"
                else -> "X: ${String.format(Locale.US, "%.3f", accValues!!.first)}   Y: ${String.format(Locale.US, "%.3f", accValues!!.second)}   Z: ${String.format(Locale.US, "%.3f", accValues!!.third)}"
            }
            SensorLiveCard(
                name = "ACCELEROMETER",
                sensorId = accSensor?.name ?: "Not present",
                vendor = accSensor?.vendor ?: "N/A",
                power = accSensor?.let { String.format(Locale.US, "%.2f mA", it.power) } ?: "N/A",
                valueLabel = "Vector m/s²:",
                output = accOutput,
                isHighContrast = isHighContrast,
                accentColor = textAccent,
                itemBg = cardBg,
                itemBorder = cardBorder
            )
        }

        item {
            val magOutput = when {
                magSensor == null -> "Hardware sensor unavailable on this device"
                magValues == null -> "Awaiting live SensorManager event…"
                else -> "X: ${String.format(Locale.US, "%.1f", magValues!!.first)}   Y: ${String.format(Locale.US, "%.1f", magValues!!.second)}   Z: ${String.format(Locale.US, "%.1f", magValues!!.third)}"
            }
            SensorLiveCard(
                name = "MAGNETIC FIELD",
                sensorId = magSensor?.name ?: "Not present",
                vendor = magSensor?.vendor ?: "N/A",
                power = magSensor?.let { String.format(Locale.US, "%.2f mA", it.power) } ?: "N/A",
                valueLabel = "Fields (μT):",
                output = magOutput,
                isHighContrast = isHighContrast,
                accentColor = textAccent,
                itemBg = cardBg,
                itemBorder = cardBorder
            )
        }

        item {
            val gyroOutput = when {
                gyroSensor == null -> "Hardware sensor unavailable on this device"
                gyroValues == null -> "Awaiting live SensorManager event…"
                else -> "X: ${String.format(Locale.US, "%.3f", gyroValues!!.first)}   Y: ${String.format(Locale.US, "%.3f", gyroValues!!.second)}   Z: ${String.format(Locale.US, "%.3f", gyroValues!!.third)}"
            }
            SensorLiveCard(
                name = "GYROSCOPE",
                sensorId = gyroSensor?.name ?: "Not present",
                vendor = gyroSensor?.vendor ?: "N/A",
                power = gyroSensor?.let { String.format(Locale.US, "%.2f mA", it.power) } ?: "N/A",
                valueLabel = "Rotational Speed (rad/s):",
                output = gyroOutput,
                isHighContrast = isHighContrast,
                accentColor = textAccent,
                itemBg = cardBg,
                itemBorder = cardBorder
            )
        }

        item {
            val lightOutput = when {
                lightSensor == null -> "Hardware sensor unavailable on this device"
                lightVal == null -> "Awaiting live SensorManager event…"
                else -> "${String.format(Locale.US, "%.1f", lightVal!!)} lx"
            }
            SensorLiveCard(
                name = "AMBIENT LIGHT SENSOR",
                sensorId = lightSensor?.name ?: "Not present",
                vendor = lightSensor?.vendor ?: "N/A",
                power = lightSensor?.let { String.format(Locale.US, "%.2f mA", it.power) } ?: "N/A",
                valueLabel = "Lux Intensity:",
                output = lightOutput,
                isHighContrast = isHighContrast,
                accentColor = textAccent,
                itemBg = cardBg,
                itemBorder = cardBorder
            )
        }
    }
}

@Composable
fun SensorLiveCard(
    name: String,
    sensorId: String,
    vendor: String,
    power: String,
    valueLabel: String,
    output: String,
    isHighContrast: Boolean,
    accentColor: Color,
    itemBg: Color,
    itemBorder: Color
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, itemBorder, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = itemBg),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = accentColor
                )
                Text(
                    text = "ID: $sensorId",
                    fontSize = 8.sp,
                    color = Color.LightGray,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Vendor: $vendor", fontSize = 9.sp, color = Color.Gray)
                Text("|", fontSize = 9.sp, color = Color.Gray)
                Text("Power Draw: $power", fontSize = 9.sp, color = Color.Gray)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF16161F), RoundedCornerShape(6.dp))
                    .padding(8.dp)
            ) {
                Column {
                    Text(valueLabel, fontSize = 8.sp, color = Color.Gray)
                    Text(
                        text = output,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ==================== 7. APPS DIAGNOSTIC VIEW ====================
data class HardwareAppSpec(
    val name: String,
    val packageName: String,
    val targetApi: Int,
    val is64Bit: Boolean,
    val securityLevel: String
)

@Composable
fun AppsDiagnosticView(isHighContrast: Boolean) {
    val context = LocalContext.current
    val installedApps = remember(context) {
        try {
            val pm = context.packageManager
            val launcherIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            }
            val resolved = pm.queryIntentActivities(launcherIntent, 0)
            resolved
                .mapNotNull { info ->
                    val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: appInfo.packageName
                    val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    HardwareAppSpec(
                        name = label,
                        packageName = appInfo.packageName,
                        targetApi = appInfo.targetSdkVersion,
                        is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
                        securityLevel = if (isSystem) "System App" else "User App (Sandboxed)"
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.name.lowercase(Locale.US) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    var appsScanResult by remember { mutableStateOf<String?>(null) }

    val accentColor = if (isHighContrast) Color.Yellow else Color(0xFF00E676)
    val cardBg = if (isHighContrast) Color.Black else Color(0xFF0F0F14)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth().border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Installed Launcher Packages (${installedApps.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Reads actual launcher-visible apps via Android PackageManager (respects Android 11+ package visibility).", fontSize = 9.sp, color = Color.Gray)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val outdatedCount = installedApps.count { it.targetApi < 33 }
                            appsScanResult = "Inspected ${installedApps.size} visible launcher packages via PackageManager. " +
                                "$outdatedCount target API < 33. Note: deep malware or runtime memory inspection requires OS-level privileges unavailable to standard apps."
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("apps_sec_scan_btn"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                            contentColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("INSPECT VISIBLE PACKAGES", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        appsScanResult?.let { result ->
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0F321B), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF00E676), RoundedCornerShape(8.dp))
                        .padding(12.dp)
                ) {
                    Text(result, color = Color.White, fontSize = 11.sp)
                }
            }
        }

        if (installedApps.isEmpty()) {
            item {
                Text(
                    text = "No launcher-visible packages returned by PackageManager.",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
            }
        } else {
            items(installedApps) { app ->
                Card(
                    modifier = Modifier.fillMaxWidth().border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(8.dp)),
                    colors = CardDefaults.cardColors(containerColor = cardBg)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text(app.packageName, fontSize = 9.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Target SDK: ${app.targetApi}", fontSize = 8.sp, color = accentColor)
                                Text("|", fontSize = 8.sp, color = Color.DarkGray)
                                Text(app.securityLevel, fontSize = 8.sp, color = Color.LightGray)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF16161F), RoundedCornerShape(4.dp))
                                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "API ${app.targetApi}",
                                fontSize = 8.sp,
                                color = accentColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== 8. DIAGNOSTIC HARDWARE TESTS (Interactive) ====================
@Composable
fun DiagnosticTestsView(isHighContrast: Boolean) {
    val context = LocalContext.current
    val vibrator = remember { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }

    // State Variables for Interactive Diagnostics
    var flashlightState by remember { mutableStateOf(false) }
    var scaleAnimation = remember { Animatable(1f) }
    
    var isVibratingSimulated by remember { mutableStateOf(false) }
    var screenColorOverlay by remember { mutableStateOf<Color?>(null) }
    
    var proximityDistance by remember { mutableStateOf(10.0f) } // Proximity distance swipe
    
    var diagnosticBeepActive by remember { mutableStateOf(false) }
    
    var volumeUpClicked by remember { mutableStateOf(false) }
    var volumeDownClicked by remember { mutableStateOf(false) }

    val accentColor = if (isHighContrast) Color.Yellow else Color(0xFF00E676)
    val cardBg = if (isHighContrast) Color.Black else Color(0xFF0F0F14)
    val cardBorder = if (isHighContrast) Color.White else Color.White.copy(alpha = 0.1f)

    if (screenColorOverlay != null) {
        // Fullscreen color diagnostic view overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(screenColorOverlay!!)
                .clickable {
                    // Cycles screen colors: Red -> Green -> Blue -> White -> Dismiss
                    screenColorOverlay = when (screenColorOverlay) {
                        Color.Red -> Color.Green
                        Color.Green -> Color.Blue
                        Color.Blue -> Color.White
                        else -> null
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .padding(16.dp)
            ) {
                Text(
                    "Display Pixel Test Mode", 
                    color = Color.White, 
                    fontWeight = FontWeight.Bold, 
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Tap to cycle colors (R -> G -> B -> W).", 
                    color = Color.LightGray, 
                    fontSize = 11.sp
                )
                Text(
                    "Press anywhere to cycle / dismiss", 
                    color = accentColor, 
                    fontSize = 11.sp, 
                    fontWeight = FontWeight.Bold
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "CLICK CHANNELS TO OPERATE DIAGNOSTICS UNIT",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        // Test 1: Flashlight Toggle Test (Interactive blinking!)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Simulated Flashlight", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = if (flashlightState) "FLASHLIGHT STATE: PULSING ON" else "Evaluate rear LED circuit",
                            fontSize = 10.sp,
                            color = if (flashlightState) accentColor else Color.Gray,
                            fontWeight = if (flashlightState) FontWeight.Bold else FontWeight.Normal
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                if (flashlightState) accentColor.copy(alpha = 0.3f) else Color(0xFF16161F), 
                                CircleShape
                            )
                            .border(1.dp, if (flashlightState) accentColor else Color.DarkGray, CircleShape)
                            .clickable { flashlightState = !flashlightState },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = "Flashlight Toggle",
                            tint = if (flashlightState) accentColor else Color.Gray,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Test 2: Simulated Vibration Pulse Test
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Vibrator Actuator Haptics", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = if (isVibratingSimulated) "📳 VIBRATING..." else "Test motor raw tactile indices",
                            fontSize = 10.sp,
                            color = if (isVibratingSimulated) accentColor else Color.Gray,
                            fontWeight = if (isVibratingSimulated) FontWeight.Bold else FontWeight.Normal
                        )
                    }

                    Button(
                        onClick = {
                            isVibratingSimulated = true
                            try {
                                vibrator?.vibrate(200L)
                            } catch (e: Exception) { /* safe fallback */ }
                        },
                        modifier = Modifier.height(36.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isVibratingSimulated) accentColor else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (isVibratingSimulated) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        LaunchedEffect(isVibratingSimulated) {
                            if (isVibratingSimulated) {
                                delay(800)
                                isVibratingSimulated = false
                            }
                        }
                        Text("PULSE MOTOR", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Test 3: Large Screen Pixel Dead Color Test Overlay
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Display Color dead pixel evaluation", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("Launches color canvas grids to examine displays", fontSize = 10.sp, color = Color.Gray)
                    }

                    IconButton(
                        onClick = { screenColorOverlay = Color.Red },
                        modifier = Modifier
                            .background(Color(0xFF16161F), CircleShape)
                            .border(1.dp, Color.DarkGray, CircleShape)
                            .size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = "Color grid launch",
                            tint = accentColor
                        )
                    }
                }
            }
        }

        // Test 4: Ear Proximity Interactive Slide Bar Test (Simulates proximity sensor!)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Proximity Hand-Wave distance", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = if (proximityDistance < 3f) "⚠️ NEAR (0.0 cm)" else "FAR (10.0 cm)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (proximityDistance < 3f) Color.Red else accentColor
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Drag sensor obstacle to mock device ear distance proximity change:", fontSize = 9.sp, color = Color.Gray)
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Slider(
                        value = proximityDistance,
                        onValueChange = { 
                            proximityDistance = it
                            if (it < 3f) {
                                try { vibrator?.vibrate(50L) } catch (e: Exception) {}
                            }
                        },
                        valueRange = 0.0f..10.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = if (proximityDistance < 3f) Color.Red else accentColor,
                            activeTrackColor = if (proximityDistance < 3f) Color.Red else accentColor,
                            inactiveTrackColor = Color.DarkGray
                        )
                    )
                }
            }
        }

        // Test 5: Loudspeaker Frequency Speaker Diagnostic Sound test
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Loudspeaker Sweep Diagnostic", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = if (diagnosticBeepActive) "🔊 EMITTING 440HZ REFERENCE SINE WAVE..." else "Audible tone amplifier diagnostic beep",
                            fontSize = 10.sp,
                            color = if (diagnosticBeepActive) accentColor else Color.Gray,
                            fontWeight = if (diagnosticBeepActive) FontWeight.Bold else FontWeight.Normal
                        )
                    }

                    Button(
                        onClick = {
                            diagnosticBeepActive = true
                        },
                        modifier = Modifier.height(36.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (diagnosticBeepActive) accentColor else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (diagnosticBeepActive) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        LaunchedEffect(diagnosticBeepActive) {
                            if (diagnosticBeepActive) {
                                delay(1200)
                                diagnosticBeepActive = false
                            }
                        }
                        Text("SOUND BEEP", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Test 6: Volume Buttons Physical Registries simulation
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp)),
                colors = CardDefaults.cardColors(containerColor = cardBg)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Volume Hardware Buttons Test", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Audit click responses of volume circuits. Click simulated switches:", fontSize = 9.sp, color = Color.Gray)
                    Spacer(modifier = Modifier.height(10.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { volumeUpClicked = true },
                            modifier = Modifier.weight(1f).height(38.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (volumeUpClicked) Color(0xFF0F321B) else Color(0xFF16161F)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (volumeUpClicked) Color(0xFF00E676) else Color.DarkGray)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("VOLUME UP: ", fontSize = 9.sp, color = Color.White)
                                Text(
                                    text = if (volumeUpClicked) "PASS ✅" else "TEST UNIT",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (volumeUpClicked) Color(0xFF00E676) else Color.Gray
                                )
                            }
                        }

                        Button(
                            onClick = { volumeDownClicked = true },
                            modifier = Modifier.weight(1f).height(38.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (volumeDownClicked) Color(0xFF0F321B) else Color(0xFF16161F)
                            ),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (volumeDownClicked) Color(0xFF00E676) else Color.DarkGray)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("VOLUME DOWN: ", fontSize = 9.sp, color = Color.White)
                                Text(
                                    text = if (volumeDownClicked) "PASS ✅" else "TEST UNIT",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (volumeDownClicked) Color(0xFF00E676) else Color.Gray
                                )
                            }
                        }
                    }
                    if (volumeUpClicked || volumeDownClicked) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(
                            onClick = {
                                volumeUpClicked = false
                                volumeDownClicked = false
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text("Reset Button Diagnostics", color = accentColor, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
    }
}

// Helper components for Key-Value tables
@Composable
fun KeyValueDetailsList(
    title: String,
    items: List<Pair<String, String>>,
    isHighContrast: Boolean
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace,
            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        items.forEach { (key, value) ->
            KeyValueRow(key = key, value = value)
        }
    }
}

@Composable
fun KeyValueRow(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                Color.White.copy(alpha = 0.03f),
                RoundedCornerShape(6.dp)
            )
            .background(Color(0xFF0A0A0F), RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = key,
            fontSize = 11.sp,
            color = Color.Gray,
            modifier = Modifier.weight(0.9f)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.1f)
        )
    }
}

@Composable
fun CircularProgressThermalIndicator(
    temperature: Float,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    val maxTemp = 60f
    val progress = (temperature / maxTemp).coerceIn(0f, 1f)
    val thermalColor = when {
        isHighContrast -> Color.White
        temperature < 32f -> Color(0xFF00E676) // cool-green
        temperature < 42f -> Color(0xFFFFB300) // orange
        else -> Color(0xFFFF5252) // hot-red
    }
    
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(70.dp)
                .testTag("thermal_circular_indicator")
        ) {
            // Background track
            CircularProgressIndicator(
                progress = { 1.0f },
                strokeWidth = 5.dp,
                color = if (isHighContrast) Color.DarkGray else Color.White.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxSize()
            )
            // Progress colored arc
            CircularProgressIndicator(
                progress = { progress },
                strokeWidth = 5.dp,
                color = thermalColor,
                modifier = Modifier.fillMaxSize()
            )
            
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = String.format(Locale.US, "%.1f°", temperature),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    text = when {
                        temperature < 32f -> "COOL"
                        temperature < 42f -> "WARM"
                        else -> "HOT"
                    },
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    color = thermalColor
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "THERMALS",
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Black,
            color = Color.Gray,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
fun RealtimeHardwareChartCard(
    cpuHistory: List<Float>,
    ramHistory: List<Float>,
    temperatureCelsius: Float,
    isHighContrast: Boolean
) {
    val cardBg = if (isHighContrast) Color.Black else Color(0xFF0F0F14)
    val cardBorder = if (isHighContrast) Color.White else Color.White.copy(alpha = 0.1f)
    val gridColor = if (isHighContrast) Color.White.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.08f)
    
    val cpuColor = if (isHighContrast) Color.White else Color(0xFF00E676)
    val ramColor = if (isHighContrast) Color.Yellow else Color(0xFF8A2BE2)

    val textPrimary = Color.White
    val textSecondary = Color.Gray

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
            .testTag("hardware_live_chart_card"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = "Real-time statistics",
                        tint = cpuColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "REAL-TIME HARDWARE MONITOR",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = textPrimary,
                        letterSpacing = 1.sp
                    )
                }
                
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(8.dp).background(cpuColor, CircleShape))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("CPU", fontSize = 9.sp, color = textPrimary, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(8.dp).background(ramColor, CircleShape))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("RAM", fontSize = 9.sp, color = textPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(2.0f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                    ) {
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 12.dp, start = 30.dp, end = 10.dp)
                        ) {
                            val width = size.width
                            val height = size.height

                            val gridLines = 4
                            for (i in 0..gridLines) {
                                val y = (height / gridLines) * i
                                drawLine(
                                    color = gridColor,
                                    start = androidx.compose.ui.geometry.Offset(0f, y),
                                    end = androidx.compose.ui.geometry.Offset(width, y),
                                    strokeWidth = 1f
                                )
                            }

                            val vertLines = 6
                            for (i in 0..vertLines) {
                                val x = (width / vertLines) * i
                                drawLine(
                                    color = gridColor,
                                    start = androidx.compose.ui.geometry.Offset(x, 0f),
                                    end = androidx.compose.ui.geometry.Offset(x, height),
                                    strokeWidth = 1f
                                )
                            }

                            fun drawHistoryPath(history: List<Float>, lineColor: Color, fillColor: Color) {
                                if (history.size < 2) return
                                val path = Path()
                                val fillPath = Path()
                                
                                val stepX = width / (history.size - 1)
                                
                                history.forEachIndexed { index, pct ->
                                    val valueScaled = (pct / 100f).coerceIn(0f, 1f)
                                    val y = height - (valueScaled * height)
                                    val x = index * stepX

                                    if (index == 0) {
                                        path.moveTo(x, y)
                                        fillPath.moveTo(x, height)
                                        fillPath.lineTo(x, y)
                                    } else {
                                        path.lineTo(x, y)
                                        fillPath.lineTo(x, y)
                                    }

                                    if (index == history.lastIndex) {
                                        fillPath.lineTo(x, height)
                                        fillPath.close()
                                    }
                                }

                                val brush = Brush.verticalGradient(
                                    colors = listOf(fillColor, Color.Transparent),
                                    startY = 0f,
                                    endY = height
                                )

                                clipRect {
                                    drawPath(
                                        path = fillPath,
                                        brush = brush,
                                        alpha = 0.12f
                                    )
                                    drawPath(
                                        path = path,
                                        color = lineColor,
                                        style = Stroke(width = 3.dp.toPx())
                                    )
                                }
                            }

                            drawHistoryPath(cpuHistory, cpuColor, cpuColor)
                            drawHistoryPath(ramHistory, ramColor, ramColor)
                        }

                        Column(
                            modifier = Modifier.fillMaxHeight().width(26.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.End
                        ) {
                            listOf("100%", "75%", "50%", "25%", "0%").forEach { label ->
                                Text(
                                    text = label,
                                    fontSize = 8.sp,
                                    color = textSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 30.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("-15s", "-12s", "-9s", "-6s", "-3s", "Now").forEach { label ->
                            Text(text = label, fontSize = 8.sp, color = textSecondary)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1.0f)
                        .padding(start = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HardwareThresholdLottieIcon(
                        metricType = HardwareMetricType.TEMP,
                        isThresholdExceeded = temperatureCelsius >= 38.0f,
                        isHighContrast = isHighContrast,
                        size = 34.dp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    CircularProgressThermalIndicator(
                        temperature = temperatureCelsius,
                        isHighContrast = isHighContrast
                    )
                }
            }
        }
    }
}
