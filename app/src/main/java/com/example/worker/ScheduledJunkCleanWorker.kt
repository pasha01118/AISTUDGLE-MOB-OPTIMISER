package com.example.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.AppDatabase
import com.example.data.repository.OptimiserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object JunkCleanupPrefs {
    const val PREFS_NAME = "ai_settings"
    const val KEY_SCHEDULED_ENABLED = "scheduled_junk_clean_enabled"
    const val KEY_SCHEDULED_HOUR = "scheduled_junk_clean_hour"
    const val KEY_SCHEDULED_MINUTE = "scheduled_junk_clean_minute"

    const val KEY_TICK_SYS_CACHE = "junk_tick_sys_cache"
    const val KEY_TICK_OBSOLETE_LOGS = "junk_tick_obsolete_logs"
    const val KEY_TICK_APK_REMNANTS = "junk_tick_apk_remnants"
    const val KEY_TICK_TEMP_THUMBNAILS = "junk_tick_temp_thumbnails"

    const val KEY_LAST_RUN_TIMESTAMP = "scheduled_clean_last_run_ts"
    const val KEY_LAST_RUN_SUMMARY = "scheduled_clean_last_run_summary"
    const val KEY_LAST_RUN_MB = "scheduled_clean_last_run_mb"
}

class ScheduledJunkCleanWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val prefs = applicationContext.getSharedPreferences(
                JunkCleanupPrefs.PREFS_NAME,
                Context.MODE_PRIVATE
            )

            val tickSysCache = prefs.getBoolean(JunkCleanupPrefs.KEY_TICK_SYS_CACHE, true)
            val tickObsoleteLogs = prefs.getBoolean(JunkCleanupPrefs.KEY_TICK_OBSOLETE_LOGS, true)
            val tickApkRemnants = prefs.getBoolean(JunkCleanupPrefs.KEY_TICK_APK_REMNANTS, false)
            val tickTempThumbnails = prefs.getBoolean(JunkCleanupPrefs.KEY_TICK_TEMP_THUMBNAILS, true)

            val allowedCategories = mutableSetOf<com.example.scanner.JunkCategory>()
            val selectedLabels = mutableListOf<String>()
            if (tickSysCache) {
                allowedCategories.add(com.example.scanner.JunkCategory.APP_CACHE)
                selectedLabels.add("Application Cache")
            }
            if (tickObsoleteLogs) {
                allowedCategories.add(com.example.scanner.JunkCategory.STALE_LOGS)
                selectedLabels.add("Logs & Crash Dumps")
            }
            if (tickApkRemnants) {
                allowedCategories.add(com.example.scanner.JunkCategory.TEMP_FILES)
                selectedLabels.add("Temporary & Partial Files")
            }
            if (tickTempThumbnails) {
                allowedCategories.add(com.example.scanner.JunkCategory.THUMBNAIL_CACHE)
                selectedLabels.add("Thumbnails & Previews")
            }

            val timestamp = System.currentTimeMillis()
            val timeLabel = SimpleDateFormat("MMM dd, hh:mm a", Locale.getDefault()).format(Date(timestamp))

            val db = AppDatabase.getDatabase(applicationContext)
            val repository = OptimiserRepository(applicationContext, db.activityLogDao())

            var reclaimedBytes = 0L
            var deletedFiles = 0

            if (allowedCategories.isNotEmpty()) {
                val roots = com.example.scanner.JunkFileScannerEngine.getAppOwnedScanRoots(applicationContext)
                val report = com.example.scanner.JunkFileScannerEngine.scanDirectories(
                    roots = roots,
                    scopeLabel = "Scheduled Safe Auto-Clean"
                )
                val targets = report.items.filter { it.category in allowedCategories }
                if (targets.isNotEmpty()) {
                    val cleanResult = com.example.scanner.JunkFileScannerEngine.cleanSelectedFiles(
                        selectedItems = targets,
                        allowedRoots = roots.map { it.first }
                    )
                    reclaimedBytes = cleanResult.reclaimedBytes
                    deletedFiles = cleanResult.deletedFilesCount
                }
            }

            val reclaimedMbInt = (reclaimedBytes / (1024L * 1024L)).toInt()
            val readableReclaimed = com.example.scanner.JunkFileScannerEngine.formatBytesReadable(reclaimedBytes)

            val summary = if (selectedLabels.isEmpty()) {
                "Skipped at $timeLabel — no safe junk categories were ticked."
            } else {
                "Verified auto-clean removed $deletedFiles files ($readableReclaimed) across ${selectedLabels.joinToString(", ")} at $timeLabel"
            }

            prefs.edit()
                .putLong(JunkCleanupPrefs.KEY_LAST_RUN_TIMESTAMP, timestamp)
                .putString(JunkCleanupPrefs.KEY_LAST_RUN_SUMMARY, summary)
                .putInt(JunkCleanupPrefs.KEY_LAST_RUN_MB, reclaimedMbInt)
                .apply()

            repository.insertLog(
                type = "SCHEDULED_JUNK_CLEAN",
                description = summary,
                detailsMap = mapOf(
                    "categories" to selectedLabels.joinToString(", "),
                    "deleted_files" to deletedFiles.toString(),
                    "reclaimed_bytes" to reclaimedBytes.toString(),
                    "safe_mode" to "true",
                    "run_time" to timeLabel
                )
            )

            Result.success(
                workDataOf(
                    "reclaimed_mb" to reclaimedMbInt,
                    "reclaimed_bytes" to reclaimedBytes,
                    "deleted_files" to deletedFiles,
                    "categories_count" to selectedLabels.size,
                    "summary" to summary
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
            Result.retry()
        }
    }
}

object JunkCleanupScheduler {
    const val UNIQUE_WORK_NAME = "scheduled_safe_junk_cleanup_work"
    private const val WORK_TAG = "safe_junk_cleanup"

    fun scheduleDailyCleanup(context: Context, hour: Int, minute: Int) {
        val initialDelayMs = computeInitialDelayMillis(hour, minute)
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val periodicRequest = PeriodicWorkRequestBuilder<ScheduledJunkCleanWorker>(
            24, TimeUnit.HOURS
        )
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .addTag(WORK_TAG)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
    }

    fun cancelDailyCleanup(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    fun runNowOnce(context: Context) {
        val request = OneTimeWorkRequestBuilder<ScheduledJunkCleanWorker>()
            .addTag("${WORK_TAG}_immediate")
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    fun computeInitialDelayMillis(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return (target.timeInMillis - now.timeInMillis).coerceAtLeast(1000L)
    }

    fun formatTime12Hour(hour: Int, minute: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
        }
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.time)
    }

    fun getNextRunDescription(hour: Int, minute: Int): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayPrefix = if (target.timeInMillis <= now.timeInMillis) "Tomorrow" else "Today"
        return "$dayPrefix at ${formatTime12Hour(hour, minute)}"
    }
}
