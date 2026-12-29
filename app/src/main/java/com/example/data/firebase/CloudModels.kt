package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Mobile Optimiser User",
    val darkThemeEnabled: Boolean = true,
    val highContrastEnabled: Boolean = false,
    val autoJunkCleanEnabled: Boolean = false,
    val smartPowerEnabled: Boolean = false,
    val sleepStartHour: Long = 23L,
    val sleepStartMinute: Long = 0L,
    val sleepEndHour: Long = 7L,
    val sleepEndMinute: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudOptimizationLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val activityType: String = "CLOUD_SYNC",
    val description: String = "",
    val deviceModel: String = "",
    val summaryNote: String? = null,
    val recordedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBackupSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val note: String = "",
    val recordsCount: Long = 0L,
    val deviceModel: String = "",
    val encryptedDigest: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudAgentSkill(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val level: Long = 1L,
    val status: String = "ENABLED",
    val source: String = "Core",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudAgentMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "OBSERVATION",
    val content: String = "",
    val importance: Long = 5L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
