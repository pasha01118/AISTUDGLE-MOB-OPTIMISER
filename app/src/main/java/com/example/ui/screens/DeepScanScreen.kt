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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.scanner.DeepScanEngine
import com.example.scanner.DeepScanItem
import com.example.scanner.DeepScanItemType
import com.example.scanner.DeepScanScope
import com.example.viewmodel.OptimiserViewModel

private enum class DeepScanFilter { ALL, CACHE_ONLY, EMPTY_FOLDERS_ONLY }

@Composable
fun DeepScanScreen(
    viewModel: OptimiserViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val progress by viewModel.deepScanProgress.collectAsState()
    val report by viewModel.deepScanReport.collectAsState()
    val cleanupResult by viewModel.deepScanCleanupResult.collectAsState()
    val isCleaning by viewModel.isDeepCleaning.collectAsState()
    val selectedTreeUri by viewModel.selectedDeepScanTreeUri.collectAsState()
    val isHighContrast by viewModel.isHighContrast.collectAsState()

    var activeFilter by remember { mutableStateOf(DeepScanFilter.ALL) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.runDeepScan(externalTreeUri = treeUri)
        }
    }

    // Automatically trigger an initial app-storage scan the first time the screen opens
    LaunchedEffect(Unit) {
        if (report == null && !progress.isScanning) {
            viewModel.runDeepScan(externalTreeUri = null)
        }
    }

    val filteredItems by remember(report, activeFilter) {
        derivedStateOf {
            val items = report?.items.orEmpty()
            when (activeFilter) {
                DeepScanFilter.ALL -> items
                DeepScanFilter.CACHE_ONLY -> items.filter { it.type == DeepScanItemType.RESIDUAL_CACHE }
                DeepScanFilter.EMPTY_FOLDERS_ONLY -> items.filter { it.type == DeepScanItemType.EMPTY_FOLDER }
            }
        }
    }

    val selectedCount by remember(report) {
        derivedStateOf { report?.items?.count { it.isSelected } ?: 0 }
    }
    val selectedCacheCount by remember(report) {
        derivedStateOf {
            report?.items?.count { it.isSelected && it.type == DeepScanItemType.RESIDUAL_CACHE } ?: 0
        }
    }
    val selectedFolderCount by remember(report) {
        derivedStateOf {
            report?.items?.count { it.isSelected && it.type == DeepScanItemType.EMPTY_FOLDER } ?: 0
        }
    }
    val selectedBytes by remember(report) {
        derivedStateOf {
            report?.items?.filter { it.isSelected }?.sumOf { it.sizeBytes } ?: 0L
        }
    }

    val surfaceBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.background
    val cardBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainerLow
    val cardBorder = if (isHighContrast) Color.White else MaterialTheme.colorScheme.outlineVariant
    val accentColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.primary
    val secondaryAccent = if (isHighContrast) Color.Cyan else MaterialTheme.colorScheme.tertiary

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceBg)
            .widthIn(max = 720.dp)
            .alignIfPossible()
    ) {
        // Top Header Bar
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
                    .testTag("deep_scan_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.deep_scan_back),
                    tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = stringResource(R.string.deep_scan_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.deep_scan_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { viewModel.runDeepScan(externalTreeUri = selectedTreeUri) },
                enabled = !progress.isScanning && !isCleaning,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("deep_scan_rescan_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.deep_scan_rescan),
                    tint = accentColor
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
            // Hero Radar & Summary Card
            item {
                DeepScanHeroCard(
                    isScanning = progress.isScanning,
                    scannedDirs = if (progress.isScanning) progress.scannedDirectories else (report?.scannedDirectories ?: 0),
                    scannedFiles = if (progress.isScanning) progress.scannedFiles else (report?.scannedFiles ?: 0),
                    currentPath = progress.currentPathLabel,
                    progressFraction = progress.progressFraction,
                    scopeLabel = report?.scannedScopeLabel ?: "App Cache & Sandbox",
                    residualCacheCount = report?.residualCacheCount ?: 0,
                    residualCacheBytes = report?.residualCacheBytes ?: 0L,
                    emptyFolderCount = report?.emptyFolderCount ?: 0,
                    isHighContrast = isHighContrast,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    accentColor = accentColor,
                    secondaryAccent = secondaryAccent,
                    onScanAppStorage = { viewModel.runDeepScan(externalTreeUri = null) },
                    onPickExternalFolder = { folderPickerLauncher.launch(null) }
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
                                .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .testTag("deep_scan_cleanup_result_banner"),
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
                                    tint = accentColor,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Verified Cleanup Complete",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "${res.deletedFilesCount} residual files & ${res.deletedFoldersCount} empty folders removed • ${DeepScanEngine.formatBytesReadable(res.reclaimedBytes)} reclaimed" +
                                            if (res.skippedCount > 0) " (${res.skippedCount} skipped safely)" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Privacy & Play Policy Scope Note
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "Zero-permission privacy guard",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.deep_scan_saf_privacy_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Category Filter Chips & Select All toggle
            if (!progress.isScanning && report != null && report!!.items.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = activeFilter == DeepScanFilter.ALL,
                                onClick = { activeFilter = DeepScanFilter.ALL },
                                label = { Text("All (${report!!.items.size})", fontSize = 12.sp) },
                                modifier = Modifier.testTag("deep_scan_filter_all")
                            )
                            FilterChip(
                                selected = activeFilter == DeepScanFilter.CACHE_ONLY,
                                onClick = { activeFilter = DeepScanFilter.CACHE_ONLY },
                                label = { Text("Cache (${report!!.residualCacheCount})", fontSize = 12.sp) },
                                modifier = Modifier.testTag("deep_scan_filter_cache")
                            )
                            FilterChip(
                                selected = activeFilter == DeepScanFilter.EMPTY_FOLDERS_ONLY,
                                onClick = { activeFilter = DeepScanFilter.EMPTY_FOLDERS_ONLY },
                                label = { Text("Empty (${report!!.emptyFolderCount})", fontSize = 12.sp) },
                                modifier = Modifier.testTag("deep_scan_filter_empty")
                            )
                        }

                        val filterType = when (activeFilter) {
                            DeepScanFilter.ALL -> null
                            DeepScanFilter.CACHE_ONLY -> DeepScanItemType.RESIDUAL_CACHE
                            DeepScanFilter.EMPTY_FOLDERS_ONLY -> DeepScanItemType.EMPTY_FOLDER
                        }
                        val allInFilterSelected = filteredItems.isNotEmpty() && filteredItems.all { it.isSelected }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DETECTED ARTIFACTS (${filteredItems.size})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    viewModel.setDeepScanCategorySelection(filterType, !allInFilterSelected)
                                },
                                modifier = Modifier.testTag("deep_scan_toggle_select_all")
                            ) {
                                Text(
                                    text = if (allInFilterSelected) "Deselect All" else "Select All",
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                            }
                        }
                    }
                }

                items(filteredItems, key = { it.id }) { item ->
                    DeepScanItemRow(
                        item = item,
                        isHighContrast = isHighContrast,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        accentColor = accentColor,
                        secondaryAccent = secondaryAccent,
                        onToggle = { viewModel.toggleDeepScanItemSelection(item.id) }
                    )
                }
            } else if (!progress.isScanning && report != null && report!!.items.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                            .testTag("deep_scan_empty_state"),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "No residual files found",
                                tint = accentColor,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.deep_scan_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.deep_scan_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Bottom Verified Action Bar
        if (report != null && report!!.items.isNotEmpty()) {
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
                            text = "$selectedCount items selected",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${DeepScanEngine.formatBytesReadable(selectedBytes)} cache • $selectedFolderCount empty folders",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = { showConfirmDialog = true },
                        enabled = selectedCount > 0 && !progress.isScanning && !isCleaning,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("deep_scan_clean_selected_btn"),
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
                                contentDescription = stringResource(R.string.deep_scan_clean_selected),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.deep_scan_clean_selected), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            modifier = Modifier.testTag("deep_scan_confirm_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.deep_scan_confirm_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Permanently remove $selectedCacheCount residual cache files (${DeepScanEngine.formatBytesReadable(selectedBytes)}) and $selectedFolderCount verified empty folders?\n\nDatabases, preferences, and downloaded AI models are always protected."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        viewModel.cleanSelectedDeepScanItems { result ->
                            Toast.makeText(
                                context,
                                "Removed ${result.deletedFilesCount} files & ${result.deletedFoldersCount} empty folders (${DeepScanEngine.formatBytesReadable(result.reclaimedBytes)} freed).",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.testTag("deep_scan_confirm_delete_btn")
                ) {
                    Text(stringResource(R.string.deep_scan_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmDialog = false },
                    modifier = Modifier.testTag("deep_scan_cancel_delete_btn")
                ) {
                    Text(stringResource(R.string.deep_scan_cancel_action))
                }
            }
        )
    }
}

private fun Modifier.alignIfPossible(): Modifier = this

@Composable
private fun DeepScanHeroCard(
    isScanning: Boolean,
    scannedDirs: Int,
    scannedFiles: Int,
    currentPath: String,
    progressFraction: Float,
    scopeLabel: String,
    residualCacheCount: Int,
    residualCacheBytes: Long,
    emptyFolderCount: Int,
    isHighContrast: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    secondaryAccent: Color,
    onScanAppStorage: () -> Unit,
    onPickExternalFolder: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "deep_scan_radar")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_pulse"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, if (isScanning) accentColor else cardBorder, RoundedCornerShape(18.dp)),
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
                Box(
                    modifier = Modifier.size(68.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxR = size.minDimension / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(
                            color = accentColor.copy(alpha = 0.16f),
                            radius = maxR,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                        drawCircle(
                            color = accentColor.copy(alpha = 0.28f),
                            radius = maxR * 0.65f,
                            center = center,
                            style = Stroke(width = 2f)
                        )
                        if (isScanning) {
                            drawCircle(
                                color = accentColor.copy(alpha = (1f - pulseRadius).coerceIn(0f, 0.7f)),
                                radius = maxR * pulseRadius,
                                center = center,
                                style = Stroke(width = 4f)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.Radar,
                        contentDescription = "Deep scan radar",
                        tint = accentColor,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isScanning) "SCANNING STORAGE…" else scopeLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$scannedDirs folders • $scannedFiles files inspected",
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
                HorizontalDivider(color = cardBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricPill(
                        label = "RESIDUAL CACHE",
                        value = DeepScanEngine.formatBytesReadable(residualCacheBytes),
                        sub = "$residualCacheCount files",
                        color = accentColor,
                        isHighContrast = isHighContrast,
                        modifier = Modifier.weight(1f)
                    )
                    MetricPill(
                        label = "EMPTY FOLDERS",
                        value = "$emptyFolderCount",
                        sub = "verified empty",
                        color = secondaryAccent,
                        isHighContrast = isHighContrast,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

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
                        .testTag("deep_scan_start_app_btn"),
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
                        text = stringResource(R.string.deep_scan_app_storage_cta),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onPickExternalFolder,
                    enabled = !isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("deep_scan_pick_folder_btn"),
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
                        text = stringResource(R.string.deep_scan_pick_folder_cta),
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
private fun MetricPill(
    label: String,
    value: String,
    sub: String,
    color: Color,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = if (isHighContrast) 0.14f else 0.10f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = color
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall,
            color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DeepScanItemRow(
    item: DeepScanItem,
    isHighContrast: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    secondaryAccent: Color,
    onToggle: () -> Unit
) {
    val isCache = item.type == DeepScanItemType.RESIDUAL_CACHE
    val badgeColor = if (isCache) accentColor else secondaryAccent

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (item.isSelected) badgeColor.copy(alpha = 0.55f) else cardBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onToggle)
            .testTag("deep_scan_item_${item.type.name.lowercase()}"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCache) Icons.Default.CleaningServices else Icons.Default.FolderOff,
                    contentDescription = if (isCache) "Residual cache file" else "Empty folder",
                    tint = badgeColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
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
                        text = if (isCache) DeepScanEngine.formatBytesReadable(item.sizeBytes) else "Empty Folder",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeColor
                    )
                    Text(
                        text = if (item.scope == DeepScanScope.APP_STORAGE) "APP SANDBOX" else "USER FOLDER",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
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
}
