package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.BatteryManager
import android.os.Build
import android.widget.RemoteViews
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

class Live3GBatteryWidgetProvider : AppWidgetProvider() {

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
        if (intent.action == ACTION_TOGGLE_SAVER) {
            if (!isAuthorizedWidgetIntent(context, intent)) {
                return
            }
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val current = prefs.getBoolean(KEY_POWER_SAVING_MODE, true)
            val next = !current
            prefs.edit().putBoolean(KEY_POWER_SAVING_MODE, next).apply()

            updateAllWidgets(context)

            val toastMsg = if (next) {
                "Battery Widget: Eco Profile ENABLED"
            } else {
                "Battery Widget: Standard Profile ACTIVE"
            }
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val ACTION_TOGGLE_SAVER = "com.example.widget.ACTION_TOGGLE_SAVER"
        const val EXTRA_WIDGET_NONCE = "com.example.widget.EXTRA_WIDGET_NONCE"
        const val PREFS_NAME = "ai_settings"
        const val KEY_POWER_SAVING_MODE = "is_power_saving_mode"
        private const val KEY_WIDGET_NONCE = "widget_action_nonce"

        internal fun getOrCreateWidgetNonce(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_WIDGET_NONCE, null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_WIDGET_NONCE, created).apply()
            return created
        }

        internal fun isAuthorizedWidgetIntent(context: Context, intent: Intent): Boolean {
            val provided = intent.getStringExtra(EXTRA_WIDGET_NONCE) ?: return false
            val expected = getOrCreateWidgetNonce(context)
            return MessageDigest.isEqual(
                provided.toByteArray(Charsets.UTF_8),
                expected.toByteArray(Charsets.UTF_8)
            )
        }

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, Live3GBatteryWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            for (widgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, widgetId)
            }
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_3g_live_battery)

            // Read live device battery metrics without fabricated fallbacks
            val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val hasBatteryPct = level >= 0 && scale > 0
            val batteryPct = if (hasBatteryPct) {
                ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
            } else {
                0
            }

            val rawTempTenths = batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?: Int.MIN_VALUE
            val tempLabel = if (rawTempTenths != Int.MIN_VALUE && rawTempTenths > -200 && rawTempTenths < 1500) {
                String.format(Locale.getDefault(), "%.1f°C", rawTempTenths / 10f)
            } else {
                "Temp N/A"
            }

            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val isSaverEnabled = prefs.getBoolean(KEY_POWER_SAVING_MODE, true)

            // Update battery readout and progress
            views.setTextViewText(
                R.id.widget_3g_battery_percent,
                if (hasBatteryPct) "$batteryPct%" else "--%"
            )
            val stateLabel = if (isCharging) "CHARGING" else "LIVE CELL"
            views.setTextViewText(
                R.id.widget_3g_battery_subtext,
                "$stateLabel • $tempLabel"
            )
            views.setProgressBar(R.id.widget_3g_battery_progress, 100, batteryPct, false)

            // Style quick Enable Saver toggle button
            if (isSaverEnabled) {
                views.setTextViewText(R.id.widget_3g_status_chip, "ECO GUARD ON")
                views.setTextColor(R.id.widget_3g_status_chip, Color.parseColor("#FF00FF88"))
                views.setTextViewText(R.id.widget_3g_saver_toggle_btn, "⚡ SAVER ACTIVE")
                views.setTextColor(R.id.widget_3g_saver_toggle_btn, Color.parseColor("#FF041218"))
                views.setInt(R.id.widget_3g_saver_toggle_btn, "setBackgroundResource", R.drawable.widget_3g_toggle_on)
            } else {
                views.setTextViewText(R.id.widget_3g_status_chip, "STANDARD")
                views.setTextColor(R.id.widget_3g_status_chip, Color.parseColor("#FF00E5FF"))
                views.setTextViewText(R.id.widget_3g_saver_toggle_btn, "ENABLE SAVER")
                views.setTextColor(R.id.widget_3g_saver_toggle_btn, Color.parseColor("#FF00E5FF"))
                views.setInt(R.id.widget_3g_saver_toggle_btn, "setBackgroundResource", R.drawable.widget_3g_toggle_off)
            }

            // Wire quick Enable Saver toggle PendingIntent with per-install private nonce
            val toggleIntent = Intent(context, Live3GBatteryWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_SAVER
                putExtra(EXTRA_WIDGET_NONCE, getOrCreateWidgetNonce(context))
            }
            val togglePendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_3g_saver_toggle_btn, togglePendingIntent)

            // Tapping the widget container opens MainActivity
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val launchPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 1000,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_3g_root, launchPendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val myProvider = ComponentName(context, Live3GBatteryWidgetProvider::class.java)
                if (appWidgetManager.isRequestPinAppWidgetSupported) {
                    appWidgetManager.requestPinAppWidget(myProvider, null, null)
                    return true
                }
            }
            return false
        }
    }
}
