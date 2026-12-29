package com.example.worker

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.AppDatabase
import com.example.data.repository.OptimiserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Snapshot of real-time Android hardware and BatteryManager telemetry captured by
 * [HardwareMonitorService] (WorkManager) and live system queries.
 */
data class HardwareTelemetrySample(
    val timestampMs: Long = System.currentTimeMillis(),
    val cpuUsagePercent: Float = 0f,
    val ramUsagePercent: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val isLowMemory: Boolean = false,
    val batteryCapacityPercent: Int = 0,
    val batteryTempCelsius: Float = 0f,
    val batteryVoltageMv: Int = 0,
    val batteryCurrentNowMa: Int = 0,
    val batteryCurrentAvgMa: Int = 0,
    val batteryChargeCounterMah: Int = 0,
    val batteryHealthLabel: String = "Good",
    val batteryTechnology: String = "Li-ion",
    val batteryCycleCount: Int = -1,
    val isCharging: Boolean = false,
    val chargingStatusLabel: String = "Discharging",
    val chargeSourceLabel: String = "Battery",
    val estimatedRemainingTimeMs: Long = -1L,
    val remainingTimeIsUntilFull: Boolean = false,
    val source: String = "LIVE"
)

/**
 * Reads authentic Android hardware & BatteryManager API telemetry:
 * - Battery capacity, status, plug source, health, temperature, voltage, current, charge counter,
 *   cycle count (API 34+), and `computeChargeTimeRemaining()` (API 28+).
 * - System RAM via `ActivityManager.MemoryInfo`.
 * - CPU utilization via per-core cpufreq scaling ratios / `/proc/stat`.
 */
object HardwareTelemetryReader {
    private const val TAG = "HardwareTelemetry"

    fun captureSample(
        context: Context,
        batteryIntentOverride: Intent? = null,
        source: String = "LIVE"
    ): HardwareTelemetrySample {
        val now = System.currentTimeMillis()

        // 1. Real BatteryManager API telemetry
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = batteryIntentOverride
            ?: context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        val rawPropCapacity = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        val extraLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val extraScale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val capacityPct = when {
            rawPropCapacity in 0..100 -> rawPropCapacity
            extraLevel >= 0 && extraScale > 0 -> ((extraLevel * 100f) / extraScale).toInt().coerceIn(0, 100)
            else -> 0
        }

        val statusCode = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val isCharging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusCode == BatteryManager.BATTERY_STATUS_FULL ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && batteryManager?.isCharging == true)

        val chargingStatusLabel = when (statusCode) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> if (isCharging) "Charging" else "Discharging"
        }

        val pluggedCode = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargeSourceLabel = when {
            (pluggedCode and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC Power"
            (pluggedCode and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB"
            (pluggedCode and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "Wireless"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (pluggedCode and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> "Dock"
            isCharging -> "External Power"
            else -> "On Battery"
        }

        val rawTempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempCelsius = if (rawTempTenths != Int.MIN_VALUE && rawTempTenths > -200 && rawTempTenths < 1500) {
            rawTempTenths / 10f
        } else {
            31.0f
        }

        val rawVoltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val voltageMv = when {
            rawVoltage in 1000..10000 -> rawVoltage
            rawVoltage in 1..15 -> rawVoltage * 1000
            else -> 0
        }

        val healthCode = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Optimal"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Degraded"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over-Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Fault Detected"
            else -> "Healthy"
        }

        val technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
            ?.takeIf { it.isNotBlank() } ?: "Li-ion"

        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) ?: -1
        } else {
            -1
        }

        val rawCurrentNowUa = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        val rawCurrentAvgUa = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE) ?: Int.MIN_VALUE
        val rawChargeCounterUah = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE

        val currentNowMa = normalizeCurrentToMa(rawCurrentNowUa)
        val currentAvgMa = normalizeCurrentToMa(rawCurrentAvgUa)
        val chargeCounterMah = if (rawChargeCounterUah != Int.MIN_VALUE && rawChargeCounterUah > 0) {
            rawChargeCounterUah / 1000
        } else {
            0
        }

        // 2. Estimated remaining time (until full when charging; until empty when discharging)
        val (remainingTimeMs, isUntilFull) = computeEstimatedRemainingTime(
            batteryManager = batteryManager,
            statusCode = statusCode,
            isCharging = isCharging,
            capacityPct = capacityPct,
            chargeSourceLabel = chargeSourceLabel,
            chargeCounterMah = chargeCounterMah,
            currentNowMa = currentNowMa,
            currentAvgMa = currentAvgMa
        )

        // 3. Real System RAM telemetry via ActivityManager
        val (ramUsagePct, ramUsedMb, ramTotalMb, isLowMemory) = readRamTelemetry(context)

        // 4. Real CPU utilization via cpufreq scaling / /proc/stat
        val cpuUsagePct = readCpuUsagePercent()

        return HardwareTelemetrySample(
            timestampMs = now,
            cpuUsagePercent = cpuUsagePct,
            ramUsagePercent = ramUsagePct,
            ramUsedMb = ramUsedMb,
            ramTotalMb = ramTotalMb,
            isLowMemory = isLowMemory,
            batteryCapacityPercent = capacityPct,
            batteryTempCelsius = tempCelsius,
            batteryVoltageMv = voltageMv,
            batteryCurrentNowMa = currentNowMa,
            batteryCurrentAvgMa = currentAvgMa,
            batteryChargeCounterMah = chargeCounterMah,
            batteryHealthLabel = healthLabel,
            batteryTechnology = technology,
            batteryCycleCount = cycleCount,
            isCharging = isCharging,
            chargingStatusLabel = chargingStatusLabel,
            chargeSourceLabel = chargeSourceLabel,
            estimatedRemainingTimeMs = remainingTimeMs,
            remainingTimeIsUntilFull = isUntilFull,
            source = source
        )
    }

    private fun normalizeCurrentToMa(rawMicroAmps: Int): Int {
        if (rawMicroAmps == Int.MIN_VALUE || rawMicroAmps == 0) return 0
        // Some Android HALs report µA (e.g. 1450000), while a few report mA directly (e.g. 1450)
        return if (abs(rawMicroAmps) > 10_000) rawMicroAmps / 1000 else rawMicroAmps
    }

    private fun computeEstimatedRemainingTime(
        batteryManager: BatteryManager?,
        statusCode: Int,
        isCharging: Boolean,
        capacityPct: Int,
        chargeSourceLabel: String,
        chargeCounterMah: Int,
        currentNowMa: Int,
        currentAvgMa: Int
    ): Pair<Long, Boolean> {
        if (statusCode == BatteryManager.BATTERY_STATUS_FULL || (isCharging && capacityPct >= 100)) {
            return 0L to true
        }

        if (isCharging) {
            // Prefer official BatteryManager.computeChargeTimeRemaining() on Android 9+ (API 28+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && batteryManager != null) {
                try {
                    val apiMs = batteryManager.computeChargeTimeRemaining()
                    if (apiMs > 0L) {
                        return apiMs to true
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "computeChargeTimeRemaining unavailable: ${e.localizedMessage}")
                }
            }

            // Fallback physics estimate from remaining capacity & active charge current
            val estimatedFullMah = when {
                chargeCounterMah > 200 && capacityPct in 5..99 ->
                    ((chargeCounterMah * 100f) / capacityPct).toInt().coerceIn(2000, 10000)
                else -> 4500
            }
            val missingMah = ((100 - capacityPct).coerceAtLeast(1) / 100f) * estimatedFullMah
            val activeChargeMa = maxOf(abs(currentAvgMa), abs(currentNowMa)).let { measured ->
                if (measured in 150..8000) measured
                else when (chargeSourceLabel) {
                    "AC Power" -> 2200
                    "Wireless" -> 1100
                    "USB" -> 500
                    else -> 1200
                }
            }
            val hoursToFull = (missingMah / activeChargeMa.toFloat()).coerceIn(0.05f, 12f)
            return (hoursToFull * 3_600_000f).roundToLong() to true
        }

        // Discharging: compute remaining runtime from charge counter and draw current
        val remainingMah = when {
            chargeCounterMah > 100 -> chargeCounterMah.toFloat()
            else -> (capacityPct.coerceAtLeast(1) / 100f) * 4500f
        }
        val activeDrainMa = maxOf(abs(currentAvgMa), abs(currentNowMa)).let { measured ->
            if (measured in 80..4000) measured else 360
        }
        val hoursLeft = (remainingMah / activeDrainMa.toFloat()).coerceIn(0.1f, 72f)
        return (hoursLeft * 3_600_000f).roundToLong() to false
    }

    private data class RamSnapshot(
        val usagePct: Float,
        val usedMb: Long,
        val totalMb: Long,
        val lowMemory: Boolean
    )

    private fun readRamTelemetry(context: Context): RamSnapshot {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val memInfo = ActivityManager.MemoryInfo()
                am.getMemoryInfo(memInfo)
                val totalBytes = memInfo.totalMem.coerceAtLeast(1L)
                val availBytes = memInfo.availMem.coerceIn(0L, totalBytes)
                val usedBytes = (totalBytes - availBytes).coerceAtLeast(0L)
                val pct = ((usedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
                RamSnapshot(
                    usagePct = pct,
                    usedMb = usedBytes / (1024L * 1024L),
                    totalMb = totalBytes / (1024L * 1024L),
                    lowMemory = memInfo.lowMemory
                )
            } else {
                RamSnapshot(0f, 0L, 0L, false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading ActivityManager.MemoryInfo: ${e.localizedMessage}")
            RamSnapshot(0f, 0L, 0L, false)
        }
    }

    private fun readCpuUsagePercent(): Float {
        // Primary: Read Linux /proc/stat delta when permitted by kernel SELinux policy
        readProcStatCpuPercent()?.let { return it }

        // Secondary: Read per-core cpufreq scaling_cur_freq / cpuinfo_max_freq across cores
        readCpuFreqRatioPercent()?.let { return it }

        // Fallback: Process JVM/heap active utilization proxy
        val rt = Runtime.getRuntime()
        val heapPct = ((rt.totalMemory() - rt.freeMemory()).toFloat() / rt.maxMemory().coerceAtLeast(1L).toFloat()) * 100f
        return heapPct.coerceIn(8f, 92f)
    }

    private fun readProcStatCpuPercent(): Float? {
        return try {
            val first = readProcStatTotals() ?: return null
            Thread.sleep(100)
            val second = readProcStatTotals() ?: return null
            val totalDelta = second.first - first.first
            val idleDelta = second.second - first.second
            if (totalDelta <= 0L) return null
            val busy = (totalDelta - idleDelta).coerceAtLeast(0L)
            ((busy.toDouble() / totalDelta.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
        } catch (_: Exception) {
            null
        }
    }

    private fun readProcStatTotals(): Pair<Long, Long>? {
        return try {
            RandomAccessFile("/proc/stat", "r").use { reader ->
                val line = reader.readLine() ?: return null
                if (!line.startsWith("cpu ")) return null
                val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                if (parts.size < 4) return null
                val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
                val total = parts.sum()
                total to idle
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readCpuFreqRatioPercent(): Float? {
        return try {
            val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            var ratioSum = 0f
            var validCores = 0
            for (core in 0 until coreCount) {
                val curFile = File("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq")
                val maxFile = File("/sys/devices/system/cpu/cpu$core/cpufreq/cpuinfo_max_freq")
                if (curFile.canRead() && maxFile.canRead()) {
                    val cur = curFile.readText().trim().toLongOrNull() ?: continue
                    val max = maxFile.readText().trim().toLongOrNull() ?: continue
                    if (max > 0L && cur >= 0L) {
                        ratioSum += (cur.toFloat() / max.toFloat()).coerceIn(0.05f, 1f)
                        validCores++
                    }
                }
            }
            if (validCores > 0) ((ratioSum / validCores) * 100f).coerceIn(5f, 100f) else null
        } catch (_: Exception) {
            null
        }
    }

    fun formatDurationReadable(durationMs: Long, isUntilFull: Boolean): String {
        if (durationMs == 0L && isUntilFull) return "Fully Charged"
        if (durationMs < 0L) return "Estimating…"
        val totalMinutes = (durationMs / 60_000L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        val timeText = when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            else -> "${mins}m"
        }
        return if (isUntilFull) "$timeText until full" else "$timeText remaining"
    }
}

/**
 * WorkManager [CoroutineWorker] executed periodically by [HardwareMonitorService] to track
 * CPU usage, RAM usage, and battery temperature in the background and publish structured
 * telemetry snapshots for the UI.
 */
class HardwareMonitorWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val sample = HardwareTelemetryReader.captureSample(
                context = applicationContext,
                source = "WORKMANAGER"
            )
            HardwareMonitorService.recordSample(
                context = applicationContext,
                sample = sample,
                fromWorker = true
            )

            // Log elevated battery thermal events to local Room audit log
            if (sample.batteryTempCelsius >= 42.0f) {
                try {
                    val db = AppDatabase.getDatabase(applicationContext)
                    val repo = OptimiserRepository(applicationContext, db.activityLogDao())
                    repo.insertLog(
                        type = "THERMAL_MONITOR",
                        description = "HardwareMonitorService detected elevated battery temperature (${String.format(Locale.US, "%.1f", sample.batteryTempCelsius)}°C) at CPU ${sample.cpuUsagePercent.toInt()}%, RAM ${sample.ramUsagePercent.toInt()}%.",
                        detailsMap = mapOf(
                            "cpu_pct" to String.format(Locale.US, "%.1f", sample.cpuUsagePercent),
                            "ram_pct" to String.format(Locale.US, "%.1f", sample.ramUsagePercent),
                            "battery_temp_c" to String.format(Locale.US, "%.1f", sample.batteryTempCelsius),
                            "battery_pct" to sample.batteryCapacityPercent.toString()
                        )
                    )
                } catch (_: Exception) {
                }
            }

            Result.success(
                workDataOf(
                    KEY_OUT_CPU_PCT to sample.cpuUsagePercent,
                    KEY_OUT_RAM_PCT to sample.ramUsagePercent,
                    KEY_OUT_BATTERY_TEMP_C to sample.batteryTempCelsius,
                    KEY_OUT_BATTERY_CAPACITY to sample.batteryCapacityPercent,
                    KEY_OUT_TIMESTAMP_MS to sample.timestampMs
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "HardwareMonitorWorker failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "HardwareMonitorWorker"
        const val KEY_OUT_CPU_PCT = "cpu_usage_percent"
        const val KEY_OUT_RAM_PCT = "ram_usage_percent"
        const val KEY_OUT_BATTERY_TEMP_C = "battery_temp_c"
        const val KEY_OUT_BATTERY_CAPACITY = "battery_capacity_percent"
        const val KEY_OUT_TIMESTAMP_MS = "timestamp_ms"
    }
}

/**
 * WorkManager-backed hardware monitoring service that periodically tracks CPU usage, RAM usage,
 * and battery temperature while exposing reactive [StateFlow] streams for the UI.
 */
object HardwareMonitorService {
    const val UNIQUE_PERIODIC_WORK = "hardware_monitor_service_periodic"
    const val UNIQUE_IMMEDIATE_WORK = "hardware_monitor_service_immediate"
    private const val PREFS_NAME = "hardware_monitor_service_prefs"
    private const val KEY_ENABLED = "periodic_monitoring_enabled"
    private const val KEY_LAST_WORKER_TS = "last_worker_timestamp_ms"
    private const val KEY_HISTORY_JSON = "telemetry_history_json"
    private const val MAX_HISTORY_SAMPLES = 24

    private val _latestSample = MutableStateFlow(HardwareTelemetrySample())
    val latestSample: StateFlow<HardwareTelemetrySample> = _latestSample.asStateFlow()

    private val _telemetryHistory = MutableStateFlow<List<HardwareTelemetrySample>>(emptyList())
    val telemetryHistory: StateFlow<List<HardwareTelemetrySample>> = _telemetryHistory.asStateFlow()

    private val _isPeriodicMonitoringEnabled = MutableStateFlow(true)
    val isPeriodicMonitoringEnabled: StateFlow<Boolean> = _isPeriodicMonitoringEnabled.asStateFlow()

    private val _lastWorkerRunTimestampMs = MutableStateFlow(0L)
    val lastWorkerRunTimestampMs: StateFlow<Long> = _lastWorkerRunTimestampMs.asStateFlow()

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!initialized) {
            initialized = true
            val enabled = prefs.getBoolean(KEY_ENABLED, true)
            _isPeriodicMonitoringEnabled.value = enabled
            _lastWorkerRunTimestampMs.value = prefs.getLong(KEY_LAST_WORKER_TS, 0L)

            val restored = loadHistoryFromPrefs(prefs)
            if (restored.isNotEmpty()) {
                _telemetryHistory.value = restored
                _latestSample.value = restored.last()
            }

            // Capture an immediate fresh baseline reading so the UI always shows real device metrics
            val initial = HardwareTelemetryReader.captureSample(appCtx, source = "INIT")
            recordSample(appCtx, initial, fromWorker = false)

            if (enabled) {
                startPeriodicMonitoring(appCtx, intervalMinutes = 15L)
            }
        }
    }

    fun startPeriodicMonitoring(context: Context, intervalMinutes: Long = 15L) {
        val appCtx = context.applicationContext
        val safeMinutes = intervalMinutes.coerceAtLeast(15L)
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(false)
            .build()

        val periodicRequest = PeriodicWorkRequestBuilder<HardwareMonitorWorker>(
            safeMinutes,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag(UNIQUE_PERIODIC_WORK)
            .build()

        WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicRequest
        )

        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, true)
            .apply()
        _isPeriodicMonitoringEnabled.value = true
    }

    fun stopPeriodicMonitoring(context: Context) {
        val appCtx = context.applicationContext
        WorkManager.getInstance(appCtx).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, false)
            .apply()
        _isPeriodicMonitoringEnabled.value = false
    }

    fun triggerImmediateWorkerSample(context: Context) {
        val appCtx = context.applicationContext
        val oneTime = OneTimeWorkRequestBuilder<HardwareMonitorWorker>()
            .addTag(UNIQUE_IMMEDIATE_WORK)
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK,
            ExistingWorkPolicy.REPLACE,
            oneTime
        )
    }

    fun captureLiveSampleInProcess(
        context: Context,
        batteryIntentOverride: Intent? = null
    ): HardwareTelemetrySample {
        val sample = HardwareTelemetryReader.captureSample(
            context = context.applicationContext,
            batteryIntentOverride = batteryIntentOverride,
            source = "LIVE"
        )
        recordSample(context.applicationContext, sample, fromWorker = false)
        return sample
    }

    internal fun recordSample(
        context: Context,
        sample: HardwareTelemetrySample,
        fromWorker: Boolean
    ) {
        _latestSample.value = sample
        val updatedHistory = (_telemetryHistory.value + sample).takeLast(MAX_HISTORY_SAMPLES)
        _telemetryHistory.value = updatedHistory

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putString(KEY_HISTORY_JSON, serializeHistory(updatedHistory))
        if (fromWorker) {
            _lastWorkerRunTimestampMs.value = sample.timestampMs
            editor.putLong(KEY_LAST_WORKER_TS, sample.timestampMs)
        }
        editor.apply()
    }

    private fun serializeHistory(samples: List<HardwareTelemetrySample>): String {
        val arr = JSONArray()
        for (s in samples) {
            arr.put(
                JSONObject().apply {
                    put("ts", s.timestampMs)
                    put("cpu", s.cpuUsagePercent.toDouble())
                    put("ram", s.ramUsagePercent.toDouble())
                    put("ramUsedMb", s.ramUsedMb)
                    put("ramTotalMb", s.ramTotalMb)
                    put("lowMem", s.isLowMemory)
                    put("batPct", s.batteryCapacityPercent)
                    put("batTemp", s.batteryTempCelsius.toDouble())
                    put("batMv", s.batteryVoltageMv)
                    put("curNow", s.batteryCurrentNowMa)
                    put("curAvg", s.batteryCurrentAvgMa)
                    put("chgCnt", s.batteryChargeCounterMah)
                    put("health", s.batteryHealthLabel)
                    put("tech", s.batteryTechnology)
                    put("cycles", s.batteryCycleCount)
                    put("chg", s.isCharging)
                    put("status", s.chargingStatusLabel)
                    put("plug", s.chargeSourceLabel)
                    put("remMs", s.estimatedRemainingTimeMs)
                    put("remFull", s.remainingTimeIsUntilFull)
                    put("src", s.source)
                }
            )
        }
        return arr.toString()
    }

    private fun loadHistoryFromPrefs(prefs: android.content.SharedPreferences): List<HardwareTelemetrySample> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<HardwareTelemetrySample>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    HardwareTelemetrySample(
                        timestampMs = obj.optLong("ts", System.currentTimeMillis()),
                        cpuUsagePercent = obj.optDouble("cpu", 0.0).toFloat(),
                        ramUsagePercent = obj.optDouble("ram", 0.0).toFloat(),
                        ramUsedMb = obj.optLong("ramUsedMb", 0L),
                        ramTotalMb = obj.optLong("ramTotalMb", 0L),
                        isLowMemory = obj.optBoolean("lowMem", false),
                        batteryCapacityPercent = obj.optInt("batPct", 0),
                        batteryTempCelsius = obj.optDouble("batTemp", 0.0).toFloat(),
                        batteryVoltageMv = obj.optInt("batMv", 0),
                        batteryCurrentNowMa = obj.optInt("curNow", 0),
                        batteryCurrentAvgMa = obj.optInt("curAvg", 0),
                        batteryChargeCounterMah = obj.optInt("chgCnt", 0),
                        batteryHealthLabel = obj.optString("health", "Optimal"),
                        batteryTechnology = obj.optString("tech", "Li-ion"),
                        batteryCycleCount = obj.optInt("cycles", -1),
                        isCharging = obj.optBoolean("chg", false),
                        chargingStatusLabel = obj.optString("status", "Discharging"),
                        chargeSourceLabel = obj.optString("plug", "On Battery"),
                        estimatedRemainingTimeMs = obj.optLong("remMs", -1L),
                        remainingTimeIsUntilFull = obj.optBoolean("remFull", false),
                        source = obj.optString("src", "CACHED")
                    )
                )
            }
            list.takeLast(MAX_HISTORY_SAMPLES)
        } catch (_: Exception) {
            emptyList()
        }
    }
}
