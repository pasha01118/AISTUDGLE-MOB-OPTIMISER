package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.firebase.CloudOptimizationLog
import com.example.data.firebase.CloudUiState
import com.example.data.model.ActivityLog
import com.example.viewmodel.CloudSyncViewModel
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CloudLogsSyncCard(
    cloudSyncViewModel: CloudSyncViewModel,
    localLogs: List<ActivityLog>,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cloudLogsState by cloudSyncViewModel.cloudLogsState.collectAsStateWithLifecycle()
    val cloudSnapshotsState by cloudSyncViewModel.cloudSnapshotsState.collectAsStateWithLifecycle()
    val isSyncing by cloudSyncViewModel.isSyncing.collectAsStateWithLifecycle()
    val syncFeedback by cloudSyncViewModel.syncFeedback.collectAsStateWithLifecycle()

    LaunchedEffect(syncFeedback) {
        syncFeedback?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            cloudSyncViewModel.clearFeedback()
        }
    }

    val activeTextColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
    val activeSubTextColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
    val activeBorderColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
    val cardBgColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    val snapshotCount = (cloudSnapshotsState as? CloudUiState.Success)?.data?.size ?: 0

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, activeBorderColor, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = cardBgColor),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CloudDone,
                        contentDescription = stringResource(R.string.cloud_logs_header),
                        tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.cloud_logs_header),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = activeTextColor
                    )
                }
                Text(
                    text = "$snapshotCount snapshots",
                    fontSize = 10.sp,
                    color = activeSubTextColor
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { cloudSyncViewModel.syncRecentLocalLogs(localLogs) },
                    enabled = !isSyncing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sync_local_logs_cloud_button"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                        contentColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = stringResource(R.string.cloud_sync_local_logs),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.cloud_sync_local_logs),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        cloudSyncViewModel.syncCloudSnapshot(
                            note = "Cloud snapshot (${localLogs.size} local logs)",
                            recordsCount = localLogs.size
                        )
                    },
                    enabled = !isSyncing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sync_cloud_snapshot_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(
                        text = stringResource(R.string.cloud_sync_snapshot),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            )

            when (val state = cloudLogsState) {
                is CloudUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Loading synced cloud records…",
                            fontSize = 12.sp,
                            color = activeSubTextColor
                        )
                    }
                }
                is CloudUiState.Error -> {
                    Text(
                        text = "Cloud sync unavailable: ${state.message}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                is CloudUiState.Success -> {
                    val syncedLogs = state.data.sortedByDescending {
                        it.createdAt ?: Timestamp(0, 0)
                    }
                    if (syncedLogs.isEmpty()) {
                        Text(
                            text = "No cloud logs yet. Tap SYNC LOCAL LOGS above to back up your optimization history to Cloud Firestore.",
                            fontSize = 12.sp,
                            color = activeSubTextColor
                        )
                    } else {
                        syncedLogs.take(5).forEach { log ->
                            CloudLogRow(
                                log = log,
                                dateFormat = dateFormat,
                                textColor = activeTextColor,
                                subTextColor = activeSubTextColor,
                                onDelete = { cloudSyncViewModel.deleteCloudLog(log.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudLogRow(
    log: CloudOptimizationLog,
    dateFormat: SimpleDateFormat,
    textColor: Color,
    subTextColor: Color,
    onDelete: () -> Unit
) {
    val displayTimestamp = log.updatedAt ?: log.createdAt ?: Timestamp.now()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${log.activityType} • ${dateFormat.format(displayTimestamp.toDate())}",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = log.description,
                fontSize = 12.sp,
                color = textColor
            )
            Text(
                text = log.deviceModel,
                fontSize = 10.sp,
                color = subTextColor
            )
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_cloud_log_${log.id}")
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Delete cloud log",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}
