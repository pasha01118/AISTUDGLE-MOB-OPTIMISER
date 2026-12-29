package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.worker.HardwareTelemetryReader
import java.io.File

/**
 * Secondary Home Screen Widget displaying real-time CPU usage percentage,
 * active core count / readable frequency, and load status with one-tap refresh.
 * Never fabricates random fallback numbers when kernel nodes are restricted.
 */
class LiveCpuUsageWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_CPU) {
            if (!Live3GBatteryWidgetProvider.isAuthorizedWidgetIntent(context, intent)) {
                return
            }
            updateAllWidgets(context)
            Toast.makeText(context, "CPU Monitor Widget refreshed!", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_REFRESH_CPU = "com.example.widget.ACTION_REFRESH_CPU"
        private const val PREFS_NAME = "ai_settings"
        const val KEY_LAST_CPU_PERCENT = "widget_last_cpu_percent"
        const val KEY_LAST_CPU_MHZ = "widget_last_cpu_mhz"

        fun updateAllWidgets(context: Context, cpuPercentOverride: Int? = null, cpuMhzOverride: Int? = null) {
            if (cpuPercentOverride != null || cpuMhzOverride != null) {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().apply {
                    cpuPercentOverride?.let { putInt(KEY_LAST_CPU_PERCENT, it.coerceIn(0, 100)) }
                    cpuMhzOverride?.let { putInt(KEY_LAST_CPU_MHZ, it.coerceAtLeast(0)) }
                }.apply()
            }
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, LiveCpuUsageWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            for (widgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, widgetId)
            }
        }

        internal data class LiveCpuMetrics(
            val cpuPercent: Int?,
            val currentMhz: Int?,
            val coreCount: Int
        )

        internal fun readLiveCpuMetrics(context: Context): LiveCpuMetrics {
            val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            var currentMhz: Int? = null
            var maxMhz: Int? = null

            try {
                val curFile = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")
                val maxFile = File("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")
                if (curFile.canRead()) {
                    val khz = curFile.readText().trim().toLongOrNull()
                    if (khz != null && khz > 0L) {
                        currentMhz = (khz / 1000L).toInt()
                    }
                }
                if (maxFile.canRead()) {
                    val khzMax = maxFile.readText().trim().toLongOrNull()
                    if (khzMax != null && khzMax > 0L) {
                        maxMhz = (khzMax / 1000L).toInt()
                    }
                }
            } catch (_: Exception) {
                // SELinux or kernel policy may restrict /sys frequency nodes on Android 8+
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (currentMhz == null) {
                val storedMhz = prefs.getInt(KEY_LAST_CPU_MHZ, 0)
                if (storedMhz > 0) currentMhz = storedMhz
            }

            val computedPct: Int? = when {
                currentMhz != null && maxMhz != null && maxMhz > 0 -> {
                    ((currentMhz.toFloat() / maxMhz.toFloat()) * 100f).toInt().coerceIn(0, 100)
                }
                else -> {
                    val storedPct = prefs.getInt(KEY_LAST_CPU_PERCENT, -1)
                    if (storedPct in 0..100) {
                        storedPct
                    } else {
                        val liveSample = HardwareTelemetryReader.captureSample(context, source = "WIDGET")
                        liveSample.cpuUsagePercent.toInt().takeIf { it in 0..100 }
                    }
                }
            }

            return LiveCpuMetrics(
                cpuPercent = computedPct,
                currentMhz = currentMhz,
                coreCount = coreCount
            )
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_realtime_cpu)
            val metrics = readLiveCpuMetrics(context)
            val cpuPercent = metrics.cpuPercent
            val freqLabel = metrics.currentMhz?.let { "$it MHz" } ?: "FREQ N/A"

            views.setTextViewText(
                R.id.widget_cpu_usage_percent,
                cpuPercent?.let { "$it%" } ?: "N/A"
            )
            views.setTextViewText(
                R.id.widget_cpu_cores_info,
                "${metrics.coreCount} CORES • $freqLabel"
            )
            views.setProgressBar(R.id.widget_cpu_progress, 100, cpuPercent ?: 0, false)

            when {
                cpuPercent == null -> {
                    views.setTextViewText(R.id.widget_cpu_load_badge, "RESTRICTED")
                    views.setTextColor(R.id.widget_cpu_load_badge, Color.parseColor("#FF90A4AE"))
                }
                cpuPercent >= 75 -> {
                    views.setTextViewText(R.id.widget_cpu_load_badge, "HIGH LOAD")
                    views.setTextColor(R.id.widget_cpu_load_badge, Color.parseColor("#FFFF5252"))
                }
                cpuPercent >= 50 -> {
                    views.setTextViewText(R.id.widget_cpu_load_badge, "MODERATE")
                    views.setTextColor(R.id.widget_cpu_load_badge, Color.parseColor("#FFFFAB40"))
                }
                else -> {
                    views.setTextViewText(R.id.widget_cpu_load_badge, "OPTIMAL")
                    views.setTextColor(R.id.widget_cpu_load_badge, Color.parseColor("#FF00E676"))
                }
            }

            // Instant refresh PendingIntent authenticated with per-install private nonce
            val refreshIntent = Intent(context, LiveCpuUsageWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_CPU
                putExtra(
                    Live3GBatteryWidgetProvider.EXTRA_WIDGET_NONCE,
                    Live3GBatteryWidgetProvider.getOrCreateWidgetNonce(context)
                )
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId + 2000,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_cpu_refresh_btn, refreshPendingIntent)

            // Launch main app when tapping root container
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 3000,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_cpu_root, launchPendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val myProvider = ComponentName(context, LiveCpuUsageWidgetProvider::class.java)
                if (appWidgetManager.isRequestPinAppWidgetSupported) {
                    appWidgetManager.requestPinAppWidget(myProvider, null, null)
                    return true
                }
            }
            return false
        }
    }
}
