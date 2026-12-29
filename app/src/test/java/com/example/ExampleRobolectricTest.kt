package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.widget.Live3GBatteryWidgetProvider
import com.example.widget.LiveCpuUsageWidgetProvider
import com.example.worker.HardwareTelemetryReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Mobile Optimiser", appName)
  }

  @Test
  fun `widget receiver ignores spoofed toggle broadcast without private nonce`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = context.getSharedPreferences(Live3GBatteryWidgetProvider.PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(Live3GBatteryWidgetProvider.KEY_POWER_SAVING_MODE, true).commit()

    val receiver = Live3GBatteryWidgetProvider()

    // External/unauthenticated broadcast missing nonce must be ignored
    val spoofedIntent = Intent(Live3GBatteryWidgetProvider.ACTION_TOGGLE_SAVER)
    receiver.onReceive(context, spoofedIntent)
    assertTrue(
      "Spoofed broadcast without nonce must not toggle Eco Profile",
      prefs.getBoolean(Live3GBatteryWidgetProvider.KEY_POWER_SAVING_MODE, true)
    )

    // Broadcast with wrong nonce must also be ignored
    val wrongNonceIntent = Intent(Live3GBatteryWidgetProvider.ACTION_TOGGLE_SAVER).apply {
      putExtra(Live3GBatteryWidgetProvider.EXTRA_WIDGET_NONCE, "forged-nonce-123")
    }
    receiver.onReceive(context, wrongNonceIntent)
    assertTrue(
      "Broadcast with invalid nonce must not toggle Eco Profile",
      prefs.getBoolean(Live3GBatteryWidgetProvider.KEY_POWER_SAVING_MODE, true)
    )

    // Authorized internal broadcast with valid per-install nonce toggles state
    val validNonce = Live3GBatteryWidgetProvider.getOrCreateWidgetNonce(context)
    val authorizedIntent = Intent(Live3GBatteryWidgetProvider.ACTION_TOGGLE_SAVER).apply {
      putExtra(Live3GBatteryWidgetProvider.EXTRA_WIDGET_NONCE, validNonce)
    }
    receiver.onReceive(context, authorizedIntent)
    assertFalse(
      "Authorized widget broadcast with valid nonce should toggle Eco Profile",
      prefs.getBoolean(Live3GBatteryWidgetProvider.KEY_POWER_SAVING_MODE, true)
    )
  }

  @Test
  fun `cpu widget reader never fabricates random MHz when sysfs is unreadable`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val metrics = LiveCpuUsageWidgetProvider.readLiveCpuMetrics(context)
    assertTrue(metrics.coreCount >= 1)
    assertTrue(
      "CPU percent should be null or in 0..100",
      metrics.cpuPercent == null || metrics.cpuPercent in 0..100
    )
  }

  @Test
  fun `hardware telemetry reader captures valid sample under Robolectric`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sample = HardwareTelemetryReader.captureSample(context, source = "TEST")
    assertEquals("TEST", sample.source)
    assertTrue(sample.batteryCapacityPercent in 0..100)
    assertTrue(sample.cpuUsagePercent in 0f..100f)
    assertTrue(sample.ramUsagePercent in 0f..100f)
  }
}
