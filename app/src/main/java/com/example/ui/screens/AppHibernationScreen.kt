package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.scanner.AppHibernationEngine
import com.example.scanner.BackgroundImpactLevel
import com.example.scanner.DeviceMemorySnapshot
import com.example.scanner.ManagedBackgroundApp
import com.example.viewmodel.OptimiserViewModel

private enum class HibernationFilter {
    ALL,
    AUTO_START,
    HIGH_IMPACT,
    RESTRICTED,
    OS_STOPPED
}

@Composable
fun AppHibernationScreen(
    viewModel: OptimiserViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val apps by viewModel.managedBackgroundApps.collectAsState()
    val isScanning by viewModel.isScanningBackgroundApps.collectAsState()
    val memSnapshot by viewModel.liveMemorySnapshot.collectAsState()
    val bannerMessage by viewModel.hibernationBannerMessage.collectAsState()
    val isHighContrast by viewModel.isHighContrast.collectAsState()

    var activeFilter by remember { mutableStateOf(HibernationFilter.ALL) }

    LaunchedEffect(Unit) {
        viewModel.scanBackgroundAppsAndAutoStart(logResult = true)
    }

    // Auto-refresh OS stopped status & real ActivityManager RAM whenever returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.scanBackgroundAppsAndAutoStart(logResult = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val filteredApps by remember(apps, activeFilter) {
        derivedStateOf {
            when (activeFilter) {
                HibernationFilter.ALL -> apps
                HibernationFilter.AUTO_START -> apps.filter { it.hasBootAutoStart }
                HibernationFilter.HIGH_IMPACT -> apps.filter { it.impactLevel == BackgroundImpactLevel.HIGH }
                HibernationFilter.RESTRICTED -> apps.filter { it.isMarkedHibernated || it.isAutoStartRestricted }
                HibernationFilter.OS_STOPPED -> apps.filter { it.isSystemStopped }
            }
        }
    }

    val bootAutoStartCount by remember(apps) { derivedStateOf { apps.count { it.hasBootAutoStart } } }
    val highImpactCount by remember(apps) { derivedStateOf { apps.count { it.impactLevel == BackgroundImpactLevel.HIGH } } }
    val restrictedCount by remember(apps) { derivedStateOf { apps.count { it.isMarkedHibernated || it.isAutoStartRestricted } } }
    val stoppedCount by remember(apps) { derivedStateOf { apps.count { it.isSystemStopped } } }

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
    ) {
        // Header bar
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
                    .testTag("hibernation_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.hibernation_back),
                    tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = stringResource(R.string.hibernation_screen_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.hibernation_screen_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = { viewModel.scanBackgroundAppsAndAutoStart(logResult = true) },
                enabled = !isScanning,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("hibernation_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.hibernation_refresh),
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
            // Hero Memory & Auto-Start Summary Card
            item {
                HibernationHeroCard(
                    memSnapshot = memSnapshot,
                    isScanning = isScanning,
                    totalApps = apps.size,
                    bootAutoStartCount = bootAutoStartCount,
                    osStoppedCount = stoppedCount,
                    restrictedCount = restrictedCount,
                    isHighContrast = isHighContrast,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    accentColor = accentColor,
                    secondaryAccent = secondaryAccent,
                    onRestrictAllBoot = {
                        val count = viewModel.restrictAllBootAutoStartApps()
                        val msg = if (count > 0) {
                            "Flagged $count boot auto-start apps. Apply Restricted Battery in OS Settings."
                        } else {
                            "All detected boot auto-start apps are already flagged for restriction."
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    onOpenOsControls = {
                        viewModel.recordPreSystemSettingsMemoryBaseline()
                        val msg = AppHibernationEngine.launchAutoStartOrBatterySettings(context)
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                )
            }

            // Status Feedback Banner
            item {
                AnimatedVisibility(
                    visible = !bannerMessage.isNullOrBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    bannerMessage?.let { msg ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .testTag("hibernation_status_banner"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Status update",
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Android Sandbox Transparency Banner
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
                        contentDescription = "Android sandbox transparency",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.hibernation_sandbox_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Filter Chips Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == HibernationFilter.ALL,
                        onClick = { activeFilter = HibernationFilter.ALL },
                        label = { Text("All (${apps.size})", fontSize = 12.sp) },
                        modifier = Modifier.testTag("hibernation_filter_all")
                    )
                    FilterChip(
                        selected = activeFilter == HibernationFilter.AUTO_START,
                        onClick = { activeFilter = HibernationFilter.AUTO_START },
                        label = { Text("Auto-Start ($bootAutoStartCount)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("hibernation_filter_autostart")
                    )
                    FilterChip(
                        selected = activeFilter == HibernationFilter.HIGH_IMPACT,
                        onClick = { activeFilter = HibernationFilter.HIGH_IMPACT },
                        label = { Text("High Impact ($highImpactCount)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("hibernation_filter_high_impact")
                    )
                    FilterChip(
                        selected = activeFilter == HibernationFilter.RESTRICTED,
                        onClick = { activeFilter = HibernationFilter.RESTRICTED },
                        label = { Text("Restricted ($restrictedCount)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("hibernation_filter_restricted")
                    )
                    FilterChip(
                        selected = activeFilter == HibernationFilter.OS_STOPPED,
                        onClick = { activeFilter = HibernationFilter.OS_STOPPED },
                        label = { Text("OS Stopped ($stoppedCount)", fontSize = 12.sp) },
                        modifier = Modifier.testTag("hibernation_filter_stopped")
                    )
                }
            }

            if (filteredApps.isEmpty() && !isScanning) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                            .testTag("hibernation_empty_state"),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "No matching apps",
                                tint = accentColor,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.hibernation_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.hibernation_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { app ->
                    ManagedAppHibernationCard(
                        app = app,
                        isHighContrast = isHighContrast,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        accentColor = accentColor,
                        secondaryAccent = secondaryAccent,
                        onToggleHibernate = { viewModel.toggleAppHibernationPolicy(app.packageName) },
                        onToggleAutoStart = { viewModel.toggleAutoStartRestriction(app.packageName) },
                        onOpenAppSettings = {
                            viewModel.recordPreSystemSettingsMemoryBaseline()
                            val launched = AppHibernationEngine.launchAppHibernationSettings(context, app.packageName)
                            if (!launched) {
                                Toast.makeText(context, "Unable to open system settings for ${app.appName}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HibernationHeroCard(
    memSnapshot: DeviceMemorySnapshot,
    isScanning: Boolean,
    totalApps: Int,
    bootAutoStartCount: Int,
    osStoppedCount: Int,
    restrictedCount: Int,
    isHighContrast: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    secondaryAccent: Color,
    onRestrictAllBoot: () -> Unit,
    onOpenOsControls: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, cardBorder, RoundedCornerShape(18.dp)),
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
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = "Live RAM status",
                        tint = accentColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isScanning) "INSPECTING APPS & RAM…" else "LIVE SYSTEM MEMORY (${memSnapshot.usedPercent}%)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${memSnapshot.availableRamMb} MB free of ${memSnapshot.totalRamMb} MB • $totalApps apps scanned",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { (memSnapshot.usedPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (memSnapshot.usedPercent >= 80) MaterialTheme.colorScheme.error else accentColor
            )

            HorizontalDivider(color = cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChipBox(
                    label = "AUTO-START",
                    value = "$bootAutoStartCount",
                    color = MaterialTheme.colorScheme.error,
                    isHighContrast = isHighContrast,
                    modifier = Modifier.weight(1f)
                )
                StatChipBox(
                    label = "RESTRICTED",
                    value = "$restrictedCount",
                    color = accentColor,
                    isHighContrast = isHighContrast,
                    modifier = Modifier.weight(1f)
                )
                StatChipBox(
                    label = "OS STOPPED",
                    value = "$osStoppedCount",
                    color = secondaryAccent,
                    isHighContrast = isHighContrast,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRestrictAllBoot,
                    enabled = !isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hibernation_restrict_autostart_btn"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.hibernation_restrict_all_boot),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenOsControls,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hibernation_os_battery_settings_btn"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.hibernation_open_os_controls),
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
private fun StatChipBox(
    label: String,
    value: String,
    color: Color,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = if (isHighContrast) 0.16f else 0.10f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = if (isHighContrast) Color.Yellow else color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun ManagedAppHibernationCard(
    app: ManagedBackgroundApp,
    isHighContrast: Boolean,
    cardBg: Color,
    cardBorder: Color,
    accentColor: Color,
    secondaryAccent: Color,
    onToggleHibernate: () -> Unit,
    onToggleAutoStart: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val impactColor = when {
        app.isSystemStopped -> secondaryAccent
        app.impactLevel == BackgroundImpactLevel.HIGH -> MaterialTheme.colorScheme.error
        app.impactLevel == BackgroundImpactLevel.MEDIUM -> accentColor
        else -> MaterialTheme.colorScheme.outline
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (app.isMarkedHibernated || app.isAutoStartRestricted) accentColor.copy(alpha = 0.55f) else cardBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .testTag("hibernation_app_card_${app.packageName}"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(impactColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            app.isSystemStopped -> Icons.Default.Bedtime
                            app.hasBootAutoStart -> Icons.Default.PowerSettingsNew
                            else -> Icons.Default.Bolt
                        },
                        contentDescription = app.impactLevel.name,
                        tint = impactColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = app.appName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (app.isSystemStopped) "OS STOPPED" else app.impactLevel.name,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = impactColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(impactColor.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.signalSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = impactColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Auto-Start Restriction Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isHighContrast) Color.DarkGray.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Restrict Auto-Start",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (app.hasBootAutoStart) "Declares RECEIVE_BOOT_COMPLETED" else "No boot receiver declared",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isHighContrast) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = app.isAutoStartRestricted,
                    onCheckedChange = { onToggleAutoStart() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hibernation_autostart_switch_${app.packageName}")
                )
            }

            // Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleHibernate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (app.isMarkedHibernated) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (app.isMarkedHibernated) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hibernation_toggle_btn_${app.packageName}"),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bedtime,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (app.isMarkedHibernated) "Hibernation Queued" else "Hibernate App",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenAppSettings,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("hibernation_os_settings_btn_${app.packageName}"),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.hibernation_apply_in_settings),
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
