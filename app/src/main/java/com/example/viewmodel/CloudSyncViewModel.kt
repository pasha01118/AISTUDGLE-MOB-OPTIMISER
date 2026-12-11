package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.CloudAgentMemory
import com.example.data.firebase.CloudAgentSkill
import com.example.data.firebase.CloudBackupSnapshot
import com.example.data.firebase.CloudOptimizationLog
import com.example.data.firebase.CloudUiState
import com.example.data.firebase.FirebaseSyncRepository
import com.example.data.firebase.UserProfile
import com.example.data.model.ActivityLog
import com.example.data.model.AgentMemory
import com.example.data.model.AgentSkill
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CloudSyncViewModel(
    private val repository: FirebaseSyncRepository,
    val currentUserId: String
) : ViewModel() {

    val userProfileState: StateFlow<CloudUiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId)
            .map<UserProfile?, CloudUiState<UserProfile?>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing user profile", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to load cloud profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val cloudLogsState: StateFlow<CloudUiState<List<CloudOptimizationLog>>> =
        repository.observeOptimizationLogs(currentUserId)
            .map<List<CloudOptimizationLog>, CloudUiState<List<CloudOptimizationLog>>> {
                CloudUiState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud optimization logs", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync optimization logs"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val cloudSnapshotsState: StateFlow<CloudUiState<List<CloudBackupSnapshot>>> =
        repository.observeCloudSnapshots(currentUserId)
            .map<List<CloudBackupSnapshot>, CloudUiState<List<CloudBackupSnapshot>>> {
                CloudUiState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud snapshots", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync backup snapshots"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val cloudSkillsState: StateFlow<CloudUiState<List<CloudAgentSkill>>> =
        repository.observeAgentSkills(currentUserId)
            .map<List<CloudAgentSkill>, CloudUiState<List<CloudAgentSkill>>> {
                CloudUiState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud agent skills", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync agent skills"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    val cloudMemoriesState: StateFlow<CloudUiState<List<CloudAgentMemory>>> =
        repository.observeAgentMemories(currentUserId)
            .map<List<CloudAgentMemory>, CloudUiState<List<CloudAgentMemory>>> {
                CloudUiState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud agent memories", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync agent memories"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudUiState.Loading
            )

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncFeedback = MutableStateFlow<String?>(null)
    val syncFeedback: StateFlow<String?> = _syncFeedback.asStateFlow()

    fun clearFeedback() {
        _syncFeedback.value = null
    }

    fun syncPreferences(
        displayName: String,
        darkThemeEnabled: Boolean,
        highContrastEnabled: Boolean,
        autoJunkCleanEnabled: Boolean,
        smartPowerEnabled: Boolean,
        sleepStartHour: Int,
        sleepStartMinute: Int,
        sleepEndHour: Int,
        sleepEndMinute: Int
    ) {
        viewModelScope.launch {
            _isSyncing.value = true
            val result = repository.upsertUserProfile(
                userId = currentUserId,
                displayName = displayName,
                darkThemeEnabled = darkThemeEnabled,
                highContrastEnabled = highContrastEnabled,
                autoJunkCleanEnabled = autoJunkCleanEnabled,
                smartPowerEnabled = smartPowerEnabled,
                sleepStartHour = sleepStartHour,
                sleepStartMinute = sleepStartMinute,
                sleepEndHour = sleepEndHour,
                sleepEndMinute = sleepEndMinute
            )
            _isSyncing.value = false
            _syncFeedback.value = result.fold(
                onSuccess = { "Preferences backed up to Cloud Firestore." },
                onFailure = { err -> err.localizedMessage ?: "Failed to save cloud preferences." }
            )
        }
    }

    fun syncRecentLocalLogs(localLogs: List<ActivityLog>, maxBatch: Int = 5) {
        viewModelScope.launch {
            _isSyncing.value = true
            val toSync = localLogs.take(maxBatch)
            if (toSync.isEmpty()) {
                val res = repository.syncOptimizationLog(
                    userId = currentUserId,
                    activityType = "CLOUD_SYNC",
                    description = "Cloud Firestore sync verified with no pending local logs",
                    recordedAtMs = System.currentTimeMillis(),
                    summaryNote = "Manual sync check"
                )
                _isSyncing.value = false
                _syncFeedback.value = res.fold(
                    onSuccess = { "Cloud sync verified." },
                    onFailure = { err -> err.localizedMessage ?: "Cloud sync failed." }
                )
                return@launch
            }

            var syncedCount = 0
            var lastError: String? = null
            for (log in toSync) {
                val res = repository.syncOptimizationLog(
                    userId = currentUserId,
                    activityType = log.activityType,
                    description = log.description,
                    recordedAtMs = log.timestamp,
                    summaryNote = if (log.isEncrypted) "AES-protected local audit mirror" else null
                )
                res.fold(
                    onSuccess = { syncedCount++ },
                    onFailure = { err -> lastError = err.localizedMessage ?: "Sync error" }
                )
            }
            _isSyncing.value = false
            _syncFeedback.value = if (lastError == null) {
                "Synced $syncedCount optimization log(s) to Firestore."
            } else {
                "Synced $syncedCount of ${toSync.size} log(s): $lastError"
            }
        }
    }

    fun syncCloudSnapshot(note: String, recordsCount: Int, digest: String? = null) {
        viewModelScope.launch {
            _isSyncing.value = true
            val result = repository.syncBackupSnapshot(
                userId = currentUserId,
                note = note,
                recordsCount = recordsCount,
                encryptedDigest = digest
            )
            _isSyncing.value = false
            _syncFeedback.value = result.fold(
                onSuccess = { "Snapshot metadata synced to Firestore." },
                onFailure = { err -> err.localizedMessage ?: "Failed to sync snapshot." }
            )
        }
    }

    fun deleteCloudLog(logId: String) {
        viewModelScope.launch {
            val result = repository.deleteOptimizationLog(currentUserId, logId)
            _syncFeedback.value = result.fold(
                onSuccess = { "Removed cloud audit log." },
                onFailure = { err -> err.localizedMessage ?: "Failed to delete cloud log." }
            )
        }
    }

    fun deleteCloudSnapshot(snapshotId: String) {
        viewModelScope.launch {
            val result = repository.deleteCloudSnapshot(currentUserId, snapshotId)
            _syncFeedback.value = result.fold(
                onSuccess = { "Removed cloud backup snapshot." },
                onFailure = { err -> err.localizedMessage ?: "Failed to delete cloud snapshot." }
            )
        }
    }

    fun syncAgentCoreState(skills: List<AgentSkill>, memories: List<AgentMemory>) {
        viewModelScope.launch {
            _isSyncing.value = true
            var skillsSynced = 0
            var memoriesSynced = 0
            var lastError: String? = null

            for (skill in skills.take(25)) {
                val res = repository.syncAgentSkill(
                    userId = currentUserId,
                    name = skill.name,
                    description = skill.description,
                    level = skill.level,
                    status = skill.status,
                    source = skill.source
                )
                res.fold(
                    onSuccess = { skillsSynced++ },
                    onFailure = { err -> lastError = err.localizedMessage ?: "Skill sync failed" }
                )
            }

            for (memory in memories.take(25)) {
                val res = repository.syncAgentMemory(
                    userId = currentUserId,
                    category = memory.category,
                    content = memory.content,
                    importance = memory.importance
                )
                res.fold(
                    onSuccess = { memoriesSynced++ },
                    onFailure = { err -> lastError = err.localizedMessage ?: "Memory sync failed" }
                )
            }

            _isSyncing.value = false
            _syncFeedback.value = if (lastError == null) {
                "Synced $skillsSynced skill(s) & $memoriesSynced memory trace(s) to Cloud Firestore."
            } else {
                "Synced $skillsSynced skill(s), $memoriesSynced memory trace(s): $lastError"
            }
        }
    }

    fun syncNewAgentMemory(category: String, content: String, importance: Int) {
        viewModelScope.launch {
            repository.syncAgentMemory(
                userId = currentUserId,
                category = category,
                content = content,
                importance = importance
            )
        }
    }

    fun deleteCloudSkill(skillId: String) {
        viewModelScope.launch {
            val result = repository.deleteAgentSkill(currentUserId, skillId)
            _syncFeedback.value = result.fold(
                onSuccess = { "Removed cloud agent skill." },
                onFailure = { err -> err.localizedMessage ?: "Failed to delete cloud skill." }
            )
        }
    }

    fun deleteCloudMemory(memoryId: String) {
        viewModelScope.launch {
            val result = repository.deleteAgentMemory(currentUserId, memoryId)
            _syncFeedback.value = result.fold(
                onSuccess = { "Removed cloud agent memory." },
                onFailure = { err -> err.localizedMessage ?: "Failed to delete cloud memory." }
            )
        }
    }

    private companion object {
        const val TAG = "CloudSyncVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
