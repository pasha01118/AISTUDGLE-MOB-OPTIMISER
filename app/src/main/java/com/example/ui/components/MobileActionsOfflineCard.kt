package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.LocalModelPreset
import com.example.ai.MobileActionsLocalEngine
import com.example.ai.OfflineModelInstallState
import com.example.viewmodel.OptimiserViewModel

/**
 * Offline LiteRT-LM Agentic Micro-Ecosystem control card for Jamun Agent.
 *
 * Supports two official Google AI Edge (`litert-community`) presets:
 * 1. `MobileActions-270M` (Fine-tuned FunctionGemma 270M, 289.0 MB) — with inline 2-step HF token unlock.
 * 2. `Qwen3-0.6B (No Token)` (Apache-2.0 ungated `.litertlm`) — instant 1-tap download with zero login.
 *
 * Also supports zero-permission Storage Access Framework `.litertlm` import, Default Jamun Agent toggle,
 * Automatic Offline Fallback for Cloud LLMs, and Gemma/Apache/Play Policy compliance notice.
 */
@Composable
fun MobileActionsOfflineCard(
    viewModel: OptimiserViewModel,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val engineState by viewModel.mobileActionsState.collectAsState()
    val useAsDefault by viewModel.useOfflineMobileActionsAsDefault.collectAsState()
    val useAsFallback by viewModel.useOfflineMobileActionsAsFallback.collectAsState()
    val acceptedTerms by viewModel.hasAcceptedGemmaCompliance.collectAsState()
    val savedHfToken by viewModel.huggingfaceToken.collectAsState()

    val selectedPreset = engineState.selectedPreset
    var showComplianceDialog by remember { mutableStateOf(false) }
    var pendingDownloadAfterConsent by remember { mutableStateOf(false) }
    var showInlineUnlock by remember { mutableStateOf(false) }
    var tokenDraft by remember {
        mutableStateOf(
            if (savedHfToken == "hf_placeholder_token_value") "" else savedHfToken
        )
    }
    var showTokenPlain by remember { mutableStateOf(false) }

    // Auto-expand inline unlock whenever Hugging Face returns HTTP 401/403
    LaunchedEffect(engineState.requiresTokenAction) {
        if (engineState.requiresTokenAction) {
            showInlineUnlock = true
        }
    }

    LaunchedEffect(savedHfToken) {
        if (tokenDraft.isBlank() && savedHfToken.isNotBlank() && savedHfToken != "hf_placeholder_token_value") {
            tokenDraft = savedHfToken
        }
    }

    val safImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importMobileActionsModel(uri)
            Toast.makeText(context, "Importing .litertlm model into app sandbox...", Toast.LENGTH_SHORT).show()
        }
    }

    val isDownloading = engineState.installState == OfflineModelInstallState.DOWNLOADING
    val isInstalled = engineState.installState == OfflineModelInstallState.DOWNLOADED ||
        engineState.installState == OfflineModelInstallState.LOADING ||
        engineState.installState == OfflineModelInstallState.READY

    val textColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onSurface
    val subTextColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = if (isHighContrast) Color.Yellow else Color(0xFF00E5FF)
    val readyGreen = if (isHighContrast) Color.Yellow else Color(0xFF00E676)
    val cardBg = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    val borderColor = when {
        isHighContrast -> Color.White
        engineState.installState == OfflineModelInstallState.READY -> readyGreen.copy(alpha = 0.7f)
        else -> accentColor.copy(alpha = 0.4f)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .testTag("mobile_actions_offline_card"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentColor.copy(alpha = 0.16f))
                            .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = stringResource(R.string.mobile_actions_title),
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = selectedPreset.displayName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        (if (selectedPreset.requiresHfToken) accentColor else readyGreen).copy(alpha = 0.18f)
                                    )
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (selectedPreset.requiresHfToken) "EXPERIMENTAL" else "NO TOKEN",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (selectedPreset.requiresHfToken) accentColor else readyGreen
                                )
                            }
                        }
                        Text(
                            text = "${selectedPreset.subtitle} • ${selectedPreset.sizeLabel}",
                            fontSize = 10.sp,
                            color = subTextColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2-Pill Model Preset Switcher (MobileActions-270M vs Ungated Zero-Token Qwen3-0.6B)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LocalModelPreset.entries.forEach { preset ->
                    val isSelected = selectedPreset == preset
                    val pillAccent = if (preset.requiresHfToken) accentColor else readyGreen
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) pillAccent.copy(alpha = 0.18f)
                                else if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
                            )
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) pillAccent else borderColor.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = !isDownloading) {
                                viewModel.selectOfflineModelPreset(preset)
                                if (!preset.requiresHfToken) {
                                    showInlineUnlock = false
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("offline_preset_${preset.id}"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column {
                            Text(
                                text = preset.shortLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSelected) textColor else subTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = preset.badgeLabel,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (isSelected) pillAccent else subTextColor.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Status Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                    .border(
                        1.dp,
                        if (isHighContrast) Color.White else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(10.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RUNTIME: ${engineState.activeBackend.uppercase()}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = if (engineState.installState == OfflineModelInstallState.READY) readyGreen else accentColor
                        )
                        Text(
                            text = engineState.installState.name,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = when (engineState.installState) {
                                OfflineModelInstallState.READY -> readyGreen
                                OfflineModelInstallState.ERROR -> MaterialTheme.colorScheme.error
                                else -> subTextColor
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = engineState.statusMessage,
                        fontSize = 11.sp,
                        color = textColor,
                        lineHeight = 15.sp
                    )
                    if (isDownloading) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { engineState.downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = accentColor
                        )
                    } else if (engineState.installState == OfflineModelInstallState.LOADING) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = accentColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Primary Model Provisioning Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isDownloading) {
                    OutlinedButton(
                        onClick = { viewModel.cancelMobileActionsDownload() },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("mobile_actions_cancel_download_btn"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.StopCircle, contentDescription = "Cancel Download", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cancel", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!isInstalled) {
                    Button(
                        onClick = {
                            if (!selectedPreset.requiresHfToken) {
                                viewModel.downloadMobileActionsModel()
                            } else if (acceptedTerms) {
                                viewModel.downloadMobileActionsModel()
                            } else {
                                pendingDownloadAfterConsent = true
                                showComplianceDialog = true
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("mobile_actions_download_btn"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isHighContrast) Color.White else if (selectedPreset.requiresHfToken) accentColor else readyGreen,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = "Download Local Model", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (selectedPreset.requiresHfToken) "Download 289 MB" else "1-Tap Download",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                } else {
                    if (engineState.installState != OfflineModelInstallState.READY &&
                        engineState.installState != OfflineModelInstallState.LOADING
                    ) {
                        Button(
                            onClick = { viewModel.loadMobileActionsModel(preferGpu = false) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mobile_actions_load_btn"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isHighContrast) Color.White else readyGreen,
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Load Model", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Load Local", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.deleteMobileActionsModel() },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("mobile_actions_delete_btn"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Delete Local Model",
                            tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "Remove",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Zero-permission Storage Access Framework .litertlm importer
                OutlinedButton(
                    onClick = { safImportLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mobile_actions_import_btn"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = "Import .litertlm File", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Import .litertlm", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            // Expandable Inline 2-Step Gemma Unlock Panel (shown automatically on 401/403 or via toggle)
            if (selectedPreset.requiresHfToken && !isInstalled) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { showInlineUnlock = !showInlineUnlock },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mobile_actions_toggle_unlock_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = "Configure Hugging Face Token",
                            tint = accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (showInlineUnlock) "Hide HF Token Setup" else "Unlock Gemma (Free HF Token)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }

                AnimatedVisibility(visible = showInlineUnlock) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.mobile_actions_unlock_header),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = accentColor
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(engineState.activeRepoUrl))
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mobile_actions_accept_hf_terms_btn"),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.mobile_actions_unlock_step1),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(MobileActionsLocalEngine.HF_CREATE_READ_TOKEN_URL))
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mobile_actions_get_hf_token_btn"),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.mobile_actions_unlock_step2),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedTextField(
                            value = tokenDraft,
                            onValueChange = { tokenDraft = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("mobile_actions_hf_token_input"),
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.mobile_actions_hf_token_placeholder),
                                    fontSize = 11.sp
                                )
                            },
                            visualTransformation = if (showTokenPlain) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showTokenPlain = !showTokenPlain },
                                    modifier = Modifier.testTag("mobile_actions_toggle_token_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (showTokenPlain) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showTokenPlain) "Hide token" else "Show token"
                                    )
                                }
                            }
                        )

                        Button(
                            onClick = {
                                if (tokenDraft.trim().isEmpty()) {
                                    Toast.makeText(
                                        context,
                                        "Paste your free hf_... Read token first, or switch to Qwen3-0.6B below.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    viewModel.saveHfTokenAndDownloadMobileActions(tokenDraft)
                                }
                            },
                            enabled = !isDownloading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("mobile_actions_save_token_download_btn"),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isHighContrast) Color.White else accentColor,
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.mobile_actions_save_and_download),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        TextButton(
                            onClick = {
                                showInlineUnlock = false
                                viewModel.selectOfflineModelPreset(
                                    preset = LocalModelPreset.QWEN3_0_6B_UNGATED,
                                    autoDownload = true
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("mobile_actions_switch_ungated_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.mobile_actions_switch_ungated),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = readyGreen
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = borderColor.copy(alpha = 0.35f))
            Spacer(modifier = Modifier.height(10.dp))

            // Toggle 1: Default Agentic AI Model for Jamun Agent
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.mobile_actions_default_toggle_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                    Text(
                        text = stringResource(R.string.mobile_actions_default_toggle_desc),
                        fontSize = 10.sp,
                        color = subTextColor,
                        lineHeight = 14.sp
                    )
                }
                Switch(
                    checked = useAsDefault,
                    onCheckedChange = { enabled ->
                        if (enabled && !isInstalled) {
                            Toast.makeText(
                                context,
                                "Download or import ${selectedPreset.displayName} first to activate as default.",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            viewModel.setUseOfflineMobileActionsAsDefault(enabled)
                        }
                    },
                    modifier = Modifier.testTag("mobile_actions_default_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = accentColor
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Toggle 2: Automatic Offline Fallback for Cloud Large Language Models
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = stringResource(R.string.mobile_actions_fallback_toggle_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    )
                    Text(
                        text = stringResource(R.string.mobile_actions_fallback_toggle_desc),
                        fontSize = 10.sp,
                        color = subTextColor,
                        lineHeight = 14.sp
                    )
                }
                Switch(
                    checked = useAsFallback,
                    onCheckedChange = { viewModel.setUseOfflineMobileActionsAsFallback(it) },
                    modifier = Modifier.testTag("mobile_actions_fallback_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = readyGreen
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // License, Google Play Policy & Legal Compliance Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        pendingDownloadAfterConsent = false
                        showComplianceDialog = true
                    },
                    modifier = Modifier.testTag("mobile_actions_compliance_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.GppGood,
                        contentDescription = "Policy & License Compliance",
                        tint = readyGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "License & Play Compliance",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = readyGreen
                    )
                }

                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(engineState.activeRepoUrl))
                        )
                    },
                    modifier = Modifier.testTag("mobile_actions_model_card_btn")
                ) {
                    Text("Model Card", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = accentColor)
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open Model Card",
                        tint = accentColor,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }

    if (showComplianceDialog) {
        AlertDialog(
            onDismissRequest = {
                showComplianceDialog = false
                pendingDownloadAfterConsent = false
            },
            title = {
                Text(
                    text = stringResource(R.string.mobile_actions_compliance_title),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.mobile_actions_compliance_body),
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(MobileActionsLocalEngine.GEMMA_TERMS_URL))
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Review Official Gemma Terms of Use", fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.acceptGemmaCompliance()
                        val shouldStartDownload = pendingDownloadAfterConsent
                        showComplianceDialog = false
                        pendingDownloadAfterConsent = false
                        if (shouldStartDownload) {
                            viewModel.downloadMobileActionsModel()
                        }
                    },
                    modifier = Modifier.testTag("mobile_actions_accept_terms_btn")
                ) {
                    Text(if (pendingDownloadAfterConsent) "Accept & Download (${selectedPreset.sizeLabel})" else "Acknowledge")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showComplianceDialog = false
                        pendingDownloadAfterConsent = false
                    }
                ) {
                    Text("Close")
                }
            }
        )
    }
}
