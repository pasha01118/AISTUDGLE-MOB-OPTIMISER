package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.R
import com.example.scanner.JunkAgeFilter
import com.example.scanner.JunkCategory
import com.example.scanner.JunkCategorySummary
import com.example.scanner.JunkFileItem
import com.example.scanner.JunkFileScannerEngine
import com.example.scanner.StorageSpaceSnapshot
import com.example.viewmodel.OptimiserViewModel

@Composable
fun JunkScannerScreen(
    viewModel: OptimiserViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val progress by viewModel.junkScanProgress.collectAsState()
    val report by viewModel.junkScanReport.collectAsState()
    val cleanupResult by viewModel.junkCleanupResult.collectAsState()
    val isCleaning by viewModel.isJunkScannerCleaning.collectAsState()
    val selectedTreeUri by viewModel.selectedJunkTreeUri.collectAsState()
    val selectedAgeFilter by viewModel.selectedJunkAgeFilter.collectAsState()
    val isHighContrast by viewModel.isHighContrast.collectAsState()

    var showConfirmDialog by remember { mutableStateOf(false) }
    val expandedCategories = remember {
        mutableStateMapOf(
            JunkCategory.APP_CACHE to true,
            JunkCategory.TEMP_FILES to true,
            JunkCategory.STALE_LOGS to false,
            JunkCategory.THUMBNAIL_CACHE to false
        )
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.runJunkFileScan(externalTreeUri = treeUri, ageFilter = selectedAgeFilter)
        }
    }

    LaunchedEffect(Unit) {
        if (report == null && !progress.isScanning) {
            viewModel.runJunkFileScan(externalTreeUri = null, ageFilter = selectedAgeFilter)
        }
    }

    val summaries by remember(report) {
        derivedStateOf { report?.categorySummaries().orEmpty() }
    }
    val allSelected by remember(report) {
        derivedStateOf {
            val items = report?.items.orEmpty()
            items.isNotEmpty() && items.all { it.isSelected }
        }
    }

    val surfaceBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.background
    val cardBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainerLow
    val cardBorder = if (isHighContrast) Color.White else MaterialTheme.colorScheme.outlineVariant
    val primaryAccent = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceBg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("junk_scanner_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.junk_scanner_back),
                        tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = stringResource(R.string.junk_scanner_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.junk_scanner_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        viewModel.runJunkFileScan(
                            externalTreeUri = selectedTreeUri,
                            ageFilter = selectedAgeFilter
                        )
                    },
                    enabled = !progress.isScanning && !isCleaning,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("junk_scanner_rescan_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.junk_scanner_rescan),
                        tint = primaryAccent
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Hero Card with Segmented Ring & Real Storage Snapshot
                item {
                    JunkScannerHeroCard(
                        isScanning = progress.isScanning,
                        progressFraction = progress.progressFraction,
                        currentPath = progress.currentPathLabel,
                        scannedDirs = if (progress.isScanning) progress.scannedDirectories else (report?.scannedDirectories ?: 0),
                        scannedFiles = if (progress.isScanning) progress.scannedFiles else (report?.scannedFiles ?: 0),
                        totalJunkBytes = if (progress.isScanning) progress.detectedJunkBytes else (report?.totalJunkBytes ?: 0L),
                        totalJunkFiles = if (progress.isScanning) progress.detectedJunkFiles else (report?.items?.size ?: 0),
                        scopeLabel = report?.scannedScopeLabel ?: "App Cache & Temp Sandbox",
                        summaries = summaries,
                        storageSnapshot = report?.storageSnapshot ?: StorageSpaceSnapshot(),
                        isHighContrast = isHighContrast,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        accentColor = primaryAccent,
                        onScanAppStorage = {
                            viewModel.runJunkFileScan(externalTreeUri = null, ageFilter = selectedAgeFilter)
                        },
                        onPickFolder = { folderPickerLauncher.launch(null) }
                    )
                }

                // Post-Cleanup Verification Banner
                item {
                    AnimatedVisibility(
                        visible = cleanupResult != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        cleanupResult?.let { res ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, primaryAccent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                    .testTag("junk_scanner_cleanup_banner"),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Cleanup verified",
                                        tint = primaryAccent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Junk Cleanup Verified",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = "${res.deletedFilesCount} residual files cleaned • ${JunkFileScannerEngine.formatBytesReadable(res.reclaimedBytes)} reclaimed" +
                                                if (res.prunedEmptyDirsCount > 0) " • ${res.prunedEmptyDirsCount} empty cache dirs pruned" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Age Filter Strip + Select All
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "MINIMUM FILE AGE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (report != null && report!!.items.isNotEmpty() && !progress.isScanning) {
                                TextButton(
                                    onClick = { viewModel.selectAllJunkItems(!allSelected) },
                                    modifier = Modifier.testTag("junk_scanner_select_all_btn")
                                ) {
                                    Text(
                                        text = if (allSelected) "Deselect All" else "Select All",
                                        fontWeight = FontWeight.Bold,
                                        color = primaryAccent
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            JunkAgeFilter.entries.forEach { age ->
                                FilterChip(
                                    selected = selectedAgeFilter == age,
                                    onClick = { viewModel.setJunkAgeFilter(age) },
                                    enabled = !progress.isScanning && !isCleaning,
                                    label = { Text(age.label, fontSize = 12.sp) },
                                    modifier = Modifier.testTag("junk_age_filter_${age.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                // Categorized Accordion Cards
                if (!progress.isScanning && report != null && report!!.items.isNotEmpty()) {
                    val nonEmptySummaries = summaries.filter { it.fileCount > 0 }
                    items(nonEmptySummaries, key = { it.category.name }) { summary ->
                        val catItems = remember(report, summary.category) {
                            report?.items?.filter { it.category == summary.category }.orEmpty()
                        }
                        val isExpanded = expandedCategories[summary.category] == true
                        JunkCategoryAccordionCard(
                            summary = summary,
                            items = catItems,
                            isExpanded = isExpanded,
                            isHighContrast = isHighContrast,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            onToggleExpand = {
                                expandedCategories[summary.category] = !isExpanded
                            },
                            onToggleCategorySelection = { selectAllInCat ->
                                viewModel.setJunkCategorySelection(summary.category, selectAllInCat)
                            },
                            onToggleItem = { itemId ->
                                viewModel.toggleJunkItemSelection(itemId)
                            }
                        )
                    }
                } else if (!progress.isScanning && report != null && report!!.items.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                                .testTag("junk_scanner_empty_state"),
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "No junk files detected",
                                    tint = primaryAccent,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.junk_scanner_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.junk_scanner_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Android System Storage Handoff & Zero-Permission Privacy Note
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, cardBorder, RoundedCornerShape(14.dp)),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainer
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Android storage privacy guard",
                                    tint = primaryAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ANDROID SANDBOX & OTHER APPS' CACHE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = stringResource(R.string.junk_scanner_sandbox_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    val launched = runCatching {
                                        context.startActivity(JunkFileScannerEngine.createSystemStorageSettingsIntent())
                                        true
                                    }.getOrElse {
                                        runCatching {
                                            context.startActivity(JunkFileScannerEngine.createFallbackStorageSettingsIntent())
                                            true
                                        }.getOrDefault(false)
                                    }
                                    if (!launched) {
                                        Toast.makeText(
                                            context,
                                            "Unable to open Android Storage Settings on this device.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("junk_scanner_system_storage_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Storage,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.junk_scanner_system_storage_cta),
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Sticky Bottom Cleanup Bar
            val activeReport = report
            if (activeReport != null && activeReport.items.isNotEmpty()) {
                Surface(
                    tonalElevation = 6.dp,
                    color = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${activeReport.selectedCount} of ${activeReport.items.size} files selected",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${JunkFileScannerEngine.formatBytesReadable(activeReport.selectedJunkBytes)} ready to reclaim",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = { showConfirmDialog = true },
                            enabled = activeReport.selectedCount > 0 && !progress.isScanning && !isCleaning,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("junk_scanner_clean_selected_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isCleaning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Cleaning…", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = stringResource(R.string.junk_scanner_clean_cta),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.junk_scanner_clean_cta), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    val activeReport = report
    if (showConfirmDialog && activeReport != null) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            modifier = Modifier.testTag("junk_scanner_confirm_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.junk_scanner_confirm_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Permanently delete ${activeReport.selectedCount} selected residual cache and temporary files (${JunkFileScannerEngine.formatBytesReadable(activeReport.selectedJunkBytes)})?\n\nDatabases, app settings, exports, and downloaded AI models are always protected."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        viewModel.cleanSelectedJunkItems { result ->
                            Toast.makeText(
                                context,
                                "Cleaned ${result.deletedFilesCount} files (${JunkFileScannerEngine.formatBytesReadable(result.reclaimedBytes)} freed).",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.testTag("junk_scanner_confirm_delete_btn")
                ) {
                    Text(stringResource(R.string.junk_scanner_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmDialog = false },
                    modifier = Modifier.testTag("junk_scanner_cancel_delete_btn")
                ) {
                    Text(stringResource(R.string.junk_scanner_cancel_action))
                }
            }
        )
    }
}

@Composable
private fun categoryAccentColor(category: JunkCategory, isHighContrast: Boolean): Color {
    if (isHighContrast) {
        return when (category) {
            JunkCategory.APP_CACHE -> Color.Yellow
            JunkCategory.TEMP_FILES -> Color.Cyan
            JunkCategory.STALE_LOGS -> Color.White
            JunkCategory.THUMBNAIL_CACHE -> Color.Green
        }
    }
    return when (category) {
        JunkCategory.APP_CACHE -> MaterialTheme.colorScheme.primary
        JunkCategory.TEMP_FILES -> MaterialTheme.colorScheme.tertiary
        JunkCategory.STALE_LOGS -> MaterialTheme.colorScheme.error
        JunkCategory.THUMBNAIL_CACHE -> MaterialTheme.colorScheme.secondary
    }
}

private fun categoryIcon(category: JunkCategory): ImageVector {
    return when (category) {
        JunkCategory.APP_CACHE -> Icons.Default.Cached
        JunkCategory.TEMP_FILES -> Icons.Default.Description
        JunkCategory.STALE_LOGS -> Icons.Default.BugReport
        JunkCategory.THUMBNAIL_CACHE -> Icons.Default.Image
    }
}

@Composable
private fun JunkScannerHeroCard(
    isScanning: Boolean,
    progressFraction: Float,
    currentPath: String,
    scannedDirs: Int,
    scannedFiles: Int,
    totalJunkBytes: Long,
    totalJunkFiles: Int,
    scopeLabel: String,
    summaries: List<JunkCategorySummary>,
    storageSnapshot: StorageSpaceSnapshot,
    isHighContrast: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    onScanAppStorage: () -> Unit,
    onPickFolder: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "junk_scan_sweep")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )

    val segmentPairs = summaries.map { summary ->
        summary to categoryAccentColor(summary.category, isHighContrast)
    }
    val trackColor = if (isHighContrast) Color.DarkGray else MaterialTheme.colorScheme.surfaceVariant

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, if (isScanning) accentColor else cardBorder, RoundedCornerShape(18.dp))
            .testTag("junk_scanner_hero_card"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (isHighContrast) 0.08f else 0.12f),
                            Color.Transparent
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Segmented Category Ring Gauge
                Box(
                    modifier = Modifier.size(92.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 10.dp.toPx()
                        val pad = strokePx / 2f + 2f
                        val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                        val topLeft = Offset(pad, pad)

                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        if (isScanning) {
                            drawArc(
                                color = accentColor,
                                startAngle = sweepAngle,
                                sweepAngle = 95f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        } else if (totalJunkBytes > 0L) {
                            var startDeg = -90f
                            val nonZero = segmentPairs.filter { it.first.totalBytes > 0L }
                            val gap = if (nonZero.size > 1) 6f else 0f
                            nonZero.forEach { (summary, segColor) ->
                                val rawSweep = (summary.totalBytes.toFloat() / totalJunkBytes.toFloat()) * 360f
                                val drawSweep = (rawSweep - gap).coerceAtLeast(4f)
                                drawArc(
                                    color = segColor,
                                    startAngle = startDeg,
                                    sweepAngle = drawSweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                                startDeg += rawSweep
                            }
                        } else {
                            drawArc(
                                color = accentColor.copy(alpha = 0.55f),
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx * 0.65f)
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = JunkFileScannerEngine.formatBytesReadable(totalJunkBytes),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "$totalJunkFiles files",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = if (isScanning) "SCANNING JUNK FILES…" else scopeLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$scannedDirs dirs • $scannedFiles files inspected",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isScanning && currentPath.isNotBlank()) {
                        Text(
                            text = currentPath,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (storageSnapshot.totalBytes > 0L) {
                        Text(
                            text = "Device free: ${JunkFileScannerEngine.formatBytesReadable(storageSnapshot.availableBytes)} / ${JunkFileScannerEngine.formatBytesReadable(storageSnapshot.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isScanning) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = accentColor
                )
            } else {
                // 2x2 Category Breakdown Legend Pills
                HorizontalDivider(color = cardBorder)
                val rows = summaries.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { summary ->
                                val color = categoryAccentColor(summary.category, isHighContrast)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(color.copy(alpha = if (isHighContrast) 0.14f else 0.10f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = summary.category.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${JunkFileScannerEngine.formatBytesReadable(summary.totalBytes)} (${summary.fileCount})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = color,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Dual Scan Scope Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onScanAppStorage,
                    enabled = !isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("junk_scanner_scan_app_btn"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CleaningServices,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.junk_scanner_scan_app_cta),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onPickFolder,
                    enabled = !isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("junk_scanner_pick_folder_btn"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.junk_scanner_scan_folder_cta),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun JunkCategoryAccordionCard(
    summary: JunkCategorySummary,
    items: List<JunkFileItem>,
    isExpanded: Boolean,
    isHighContrast: Boolean,
    cardBg: Color,
    cardBorder: Color,
    onToggleExpand: () -> Unit,
    onToggleCategorySelection: (Boolean) -> Unit,
    onToggleItem: (String) -> Unit
) {
    val accent = categoryAccentColor(summary.category, isHighContrast)
    val allChecked = summary.fileCount > 0 && summary.selectedCount == summary.fileCount

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (summary.selectedCount > 0) accent.copy(alpha = 0.55f) else cardBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("junk_category_card_${summary.category.name.lowercase()}"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Category Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(summary.category),
                        contentDescription = summary.category.displayTitle,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.category.displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${summary.selectedCount}/${summary.fileCount} selected • ${JunkFileScannerEngine.formatBytesReadable(summary.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = accent
                    )
                }

                Checkbox(
                    checked = allChecked,
                    onCheckedChange = { checked -> onToggleCategorySelection(checked) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("junk_category_checkbox_${summary.category.name.lowercase()}")
                )

                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse ${summary.category.displayTitle}" else "Expand ${summary.category.displayTitle}",
                    tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = cardBorder)
                    Text(
                        text = summary.category.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                    items.forEachIndexed { idx, fileItem ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = cardBorder.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                        JunkFileItemRow(
                            item = fileItem,
                            accent = accent,
                            isHighContrast = isHighContrast,
                            onToggle = { onToggleItem(fileItem.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JunkFileItemRow(
    item: JunkFileItem,
    accent: Color,
    isHighContrast: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("junk_file_item_${item.category.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.displayPath,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = JunkFileScannerEngine.formatBytesReadable(item.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = JunkFileScannerEngine.formatFileAgeLabel(item.lastModifiedMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Checkbox(
            checked = item.isSelected,
            onCheckedChange = { onToggle() },
            modifier = Modifier.minimumInteractiveComponentSize()
        )
    }
}
