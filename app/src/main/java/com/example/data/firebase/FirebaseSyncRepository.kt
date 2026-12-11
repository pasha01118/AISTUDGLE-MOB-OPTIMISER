package com.example.data.firebase

import android.content.Context
import android.os.Build
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirebaseSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val validIdRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val validActivityTypeRegex = Regex("^[A-Z0-9_]{1,48}$")

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Signed-in user changed; refusing cross-user operation.")
        }
        require(validIdRegex.matches(uid)) { "Invalid authenticated user identifier." }
        return uid
    }

    private fun sanitizeActivityType(raw: String): String {
        val normalized = raw
            .trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9_]"), "_")
            .take(48)
        return normalized.ifBlank { "CLOUD_SYNC" }
    }

    private fun currentDeviceModel(): String {
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        return model.ifBlank { "Android Device" }.take(100)
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeOptimizationLogs(userId: String): Flow<List<CloudOptimizationLog>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/optimization_logs"
        emitAll(
            db.collection("users").document(uid)
                .collection("optimization_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudOptimizationLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudSnapshots(userId: String): Flow<List<CloudBackupSnapshot>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/cloud_snapshots"
        emitAll(
            db.collection("users").document(uid)
                .collection("cloud_snapshots")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudBackupSnapshot::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertUserProfile(
        userId: String,
        displayName: String,
        darkThemeEnabled: Boolean,
        highContrastEnabled: Boolean,
        autoJunkCleanEnabled: Boolean,
        smartPowerEnabled: Boolean,
        sleepStartHour: Int,
        sleepStartMinute: Int,
        sleepEndHour: Int,
        sleepEndMinute: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        var opType = OperationType.WRITE
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().ifBlank { "Mobile Optimiser User" }.take(100)
            val safeStartHour = sleepStartHour.coerceIn(0, 23).toLong()
            val safeStartMinute = sleepStartMinute.coerceIn(0, 59).toLong()
            val safeEndHour = sleepEndHour.coerceIn(0, 23).toLong()
            val safeEndMinute = sleepEndMinute.coerceIn(0, 59).toLong()

            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val existingSnapshot = docRef.get().await()
            if (existingSnapshot.exists()) {
                opType = OperationType.UPDATE
                val updatePayload = mapOf<String, Any>(
                    "displayName" to safeName,
                    "darkThemeEnabled" to darkThemeEnabled,
                    "highContrastEnabled" to highContrastEnabled,
                    "autoJunkCleanEnabled" to autoJunkCleanEnabled,
                    "smartPowerEnabled" to smartPowerEnabled,
                    "sleepStartHour" to safeStartHour,
                    "sleepStartMinute" to safeStartMinute,
                    "sleepEndHour" to safeEndHour,
                    "sleepEndMinute" to safeEndMinute,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                opType = OperationType.CREATE
                val createPayload = mapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "darkThemeEnabled" to darkThemeEnabled,
                    "highContrastEnabled" to highContrastEnabled,
                    "autoJunkCleanEnabled" to autoJunkCleanEnabled,
                    "smartPowerEnabled" to smartPowerEnabled,
                    "sleepStartHour" to safeStartHour,
                    "sleepStartMinute" to safeStartMinute,
                    "sleepEndHour" to safeEndHour,
                    "sleepEndMinute" to safeEndMinute,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, opType, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncOptimizationLog(
        userId: String,
        activityType: String,
        description: String,
        recordedAtMs: Long,
        summaryNote: String? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/optimization_logs"
        return try {
            val uid = requireUserId(userId)
            val safeType = sanitizeActivityType(activityType)
            require(validActivityTypeRegex.matches(safeType)) { "Invalid activityType format." }
            val safeDesc = description.trim().ifBlank { "System optimization recorded" }.take(500)
            val safeNote = summaryNote?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
            val safeRecordedMs = recordedAtMs.coerceAtLeast(0L)

            val docRef = db.collection("users").document(uid)
                .collection("optimization_logs")
                .document()
            docPath = docRef.path

            val rawPayload = mapOf<String, Any?>(
                "userId" to uid,
                "activityType" to safeType,
                "description" to safeDesc,
                "deviceModel" to currentDeviceModel(),
                "summaryNote" to safeNote,
                "recordedAtMs" to safeRecordedMs,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val filteredPayload = rawPayload.filterValues { it != null } as Map<String, Any>
            docRef.set(filteredPayload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteOptimizationLog(userId: String, logId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/optimization_logs/$logId"
        return try {
            val uid = requireUserId(userId)
            require(validIdRegex.matches(logId)) { "Invalid optimization log ID." }
            val docRef = db.collection("users").document(uid)
                .collection("optimization_logs")
                .document(logId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncBackupSnapshot(
        userId: String,
        note: String,
        recordsCount: Int,
        encryptedDigest: String? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/cloud_snapshots"
        return try {
            val uid = requireUserId(userId)
            val safeNote = note.trim().ifBlank { "Cloud backup snapshot" }.take(200)
            val safeCount = recordsCount.coerceIn(0, 100000).toLong()
            val safeDigest = encryptedDigest?.trim()?.takeIf { it.isNotEmpty() }?.take(1024)

            val docRef = db.collection("users").document(uid)
                .collection("cloud_snapshots")
                .document()
            docPath = docRef.path

            val rawPayload = mapOf<String, Any?>(
                "userId" to uid,
                "note" to safeNote,
                "recordsCount" to safeCount,
                "deviceModel" to currentDeviceModel(),
                "encryptedDigest" to safeDigest,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val filteredPayload = rawPayload.filterValues { it != null } as Map<String, Any>
            docRef.set(filteredPayload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudSnapshot(userId: String, snapshotId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/cloud_snapshots/$snapshotId"
        return try {
            val uid = requireUserId(userId)
            require(validIdRegex.matches(snapshotId)) { "Invalid snapshot ID." }
            val docRef = db.collection("users").document(uid)
                .collection("cloud_snapshots")
                .document(snapshotId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun deterministicDocId(prefix: String, rawKey: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(rawKey.trim().lowercase(java.util.Locale.ROOT).toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        return "${prefix}_$hex"
    }

    fun observeAgentSkills(userId: String): Flow<List<CloudAgentSkill>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/agent_skills"
        emitAll(
            db.collection("users").document(uid)
                .collection("agent_skills")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudAgentSkill::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAgentMemories(userId: String): Flow<List<CloudAgentMemory>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/agent_memories"
        emitAll(
            db.collection("users").document(uid)
                .collection("agent_memories")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudAgentMemory::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncAgentSkill(
        userId: String,
        name: String,
        description: String,
        level: Int,
        status: String,
        source: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agent_skills"
        var opType = OperationType.WRITE
        return try {
            val uid = requireUserId(userId)
            val safeName = name.trim().ifBlank { "Agent Skill" }.take(100)
            val safeDesc = description.trim().ifBlank { "Autonomous optimization capability" }.take(400)
            val safeLevel = level.coerceIn(1, 100).toLong()
            val normalizedStatus = status.trim().uppercase(java.util.Locale.ROOT)
            val safeStatus = if (normalizedStatus in setOf("ENABLED", "TUNING", "SLEEPING")) {
                normalizedStatus
            } else {
                "ENABLED"
            }
            val safeSource = source.trim().ifBlank { "Core" }.take(60)
            val docId = deterministicDocId("skill", safeName)
            require(validIdRegex.matches(docId)) { "Invalid skill document ID." }

            val docRef = db.collection("users").document(uid)
                .collection("agent_skills")
                .document(docId)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                opType = OperationType.UPDATE
                docRef.update(
                    mapOf<String, Any>(
                        "name" to safeName,
                        "description" to safeDesc,
                        "level" to safeLevel,
                        "status" to safeStatus,
                        "source" to safeSource,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                opType = OperationType.CREATE
                docRef.set(
                    mapOf<String, Any>(
                        "userId" to uid,
                        "name" to safeName,
                        "description" to safeDesc,
                        "level" to safeLevel,
                        "status" to safeStatus,
                        "source" to safeSource,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, opType, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAgentSkill(userId: String, skillId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agent_skills/$skillId"
        return try {
            val uid = requireUserId(userId)
            require(validIdRegex.matches(skillId)) { "Invalid skill ID." }
            val docRef = db.collection("users").document(uid)
                .collection("agent_skills")
                .document(skillId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncAgentMemory(
        userId: String,
        category: String,
        content: String,
        importance: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agent_memories"
        var opType = OperationType.WRITE
        return try {
            val uid = requireUserId(userId)
            val normalizedCategory = category.trim().uppercase(java.util.Locale.ROOT)
            val safeCategory = if (normalizedCategory in setOf("BEHAVIOR", "PREFERENCE", "SYSTEM_RULE", "OBSERVATION")) {
                normalizedCategory
            } else {
                "OBSERVATION"
            }
            val safeContent = content.trim().ifBlank { "Agent observation logged" }.take(500)
            val safeImportance = importance.coerceIn(1, 10).toLong()
            val docId = deterministicDocId("mem", "$safeCategory|$safeContent")
            require(validIdRegex.matches(docId)) { "Invalid memory document ID." }

            val docRef = db.collection("users").document(uid)
                .collection("agent_memories")
                .document(docId)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                opType = OperationType.UPDATE
                docRef.update(
                    mapOf<String, Any>(
                        "category" to safeCategory,
                        "content" to safeContent,
                        "importance" to safeImportance,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                opType = OperationType.CREATE
                docRef.set(
                    mapOf<String, Any>(
                        "userId" to uid,
                        "category" to safeCategory,
                        "content" to safeContent,
                        "importance" to safeImportance,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, opType, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAgentMemory(userId: String, memoryId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agent_memories/$memoryId"
        return try {
            val uid = requireUserId(userId)
            require(validIdRegex.matches(memoryId)) { "Invalid memory ID." }
            val docRef = db.collection("users").document(uid)
                .collection("agent_memories")
                .document(memoryId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
