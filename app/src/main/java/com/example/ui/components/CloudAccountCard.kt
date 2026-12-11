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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.firebase.CloudUiState
import com.example.data.firebase.signOutFromFirebase
import com.example.viewmodel.CloudSyncViewModel
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CloudAccountCard(
    cloudSyncViewModel: CloudSyncViewModel,
    isDark: Boolean,
    isHighContrast: Boolean,
    isAutoJunkCleanEnabled: Boolean,
    isSmartPowerScheduleEnabled: Boolean,
    sleepStartHour: Int,
    sleepStartMinute: Int,
    sleepEndHour: Int,
    sleepEndMinute: Int,
    onSyncLogsRequested: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profileState by cloudSyncViewModel.userProfileState.collectAsStateWithLifecycle()
    val isSyncing by cloudSyncViewModel.isSyncing.collectAsStateWithLifecycle()
    val syncFeedback by cloudSyncViewModel.syncFeedback.collectAsStateWithLifecycle()

    LaunchedEffect(syncFeedback) {
        syncFeedback?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            cloudSyncViewModel.clearFeedback()
        }
    }

    val currentUser = Firebase.auth.currentUser
    val displayName = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Mobile Optimiser User"
    val email = currentUser?.email ?: "Signed in with Google"

    val activeTextColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.onBackground
    val activeSubTextColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant
    val activeBorderColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val cardBgColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val dateFormat = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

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
                        contentDescription = stringResource(R.string.cloud_account_header),
                        tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.cloud_account_header),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = activeTextColor
                    )
                }

                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = displayName,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = activeTextColor
            )
            Text(
                text = email,
                fontSize = 12.sp,
                color = activeSubTextColor
            )

            Spacer(modifier = Modifier.height(8.dp))

            when (val state = profileState) {
                is CloudUiState.Loading -> {
                    Text(
                        text = "Connecting to Cloud Firestore…",
                        fontSize = 11.sp,
                        color = activeSubTextColor
                    )
                }
                is CloudUiState.Error -> {
                    Text(
                        text = "Sync error: ${state.message}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                is CloudUiState.Success -> {
                    val syncedAt = state.data?.let { profile ->
                        val ts = profile.updatedAt ?: profile.createdAt ?: Timestamp.now()
                        "Last cloud backup: ${dateFormat.format(ts.toDate())}"
                    } ?: "Not yet backed up to Cloud Firestore"
                    Text(
                        text = syncedAt,
                        fontSize = 11.sp,
                        color = activeSubTextColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        cloudSyncViewModel.syncPreferences(
                            displayName = displayName,
                            darkThemeEnabled = isDark,
                            highContrastEnabled = isHighContrast,
                            autoJunkCleanEnabled = isAutoJunkCleanEnabled,
                            smartPowerEnabled = isSmartPowerScheduleEnabled,
                            sleepStartHour = sleepStartHour,
                            sleepStartMinute = sleepStartMinute,
                            sleepEndHour = sleepEndHour,
                            sleepEndMinute = sleepEndMinute
                        )
                        onSyncLogsRequested()
                    },
                    enabled = !isSyncing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cloud_sync_now_button"),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary,
                        contentColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = stringResource(R.string.cloud_sync_now),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.cloud_sync_now),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = {
                        signOutFromFirebase(
                            credentialManager = credentialManager,
                            scope = scope
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("firebase_sign_out_button"),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isHighContrast) Color.White else MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = stringResource(R.string.cloud_sign_out),
                        tint = if (isHighContrast) Color.White else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.cloud_sign_out),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isHighContrast) Color.White else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
