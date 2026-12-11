package com.example

import com.example.scanner.AppHibernationEngine
import com.example.scanner.BackgroundImpactLevel
import com.example.scanner.ManagedBackgroundApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [AppHibernationEngine] verifying real manifest signal scoring,
 * auto-start prioritization, signal summaries, and package name validation.
 */
class AppHibernationEngineTest {

    @Test
    fun `impact evaluation classifies high, medium, low, and os-stopped apps accurately`() {
        val high = AppHibernationEngine.evaluateBackgroundImpact(
            hasBootAutoStart = true,
            hasWakeLock = true,
            hasForegroundService = true,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = false
        )
        assertEquals(BackgroundImpactLevel.HIGH, high)

        val medium = AppHibernationEngine.evaluateBackgroundImpact(
            hasBootAutoStart = true,
            hasWakeLock = false,
            hasForegroundService = false,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = false
        )
        assertEquals(BackgroundImpactLevel.MEDIUM, medium)

        val stoppedBootApp = AppHibernationEngine.evaluateBackgroundImpact(
            hasBootAutoStart = true,
            hasWakeLock = false,
            hasForegroundService = false,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = true
        )
        assertEquals(BackgroundImpactLevel.LOW, stoppedBootApp)

        val minimal = AppHibernationEngine.evaluateBackgroundImpact(
            hasBootAutoStart = false,
            hasWakeLock = false,
            hasForegroundService = false,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = false
        )
        assertEquals(BackgroundImpactLevel.LOW, minimal)
    }

    @Test
    fun `signal summary reports real manifest capabilities and minimal footprint honestly`() {
        val fullSummary = AppHibernationEngine.buildSignalSummary(
            hasBootAutoStart = true,
            hasWakeLock = true,
            hasForegroundService = true,
            isIgnoringBatteryOptimizations = true,
            isSystemStopped = false
        )
        assertTrue(fullSummary.contains("Boot Auto-Start"))
        assertTrue(fullSummary.contains("Background Service"))
        assertTrue(fullSummary.contains("Wake Lock"))
        assertTrue(fullSummary.contains("Unrestricted Battery"))

        val minimalSummary = AppHibernationEngine.buildSignalSummary(
            hasBootAutoStart = false,
            hasWakeLock = false,
            hasForegroundService = false,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = false
        )
        assertEquals("Minimal background footprint", minimalSummary)
    }

    @Test
    fun `sortManagedApps prioritizes active high-impact auto-start apps above OS-stopped apps`() {
        val stoppedApp = ManagedBackgroundApp(
            packageName = "com.stopped.app",
            appName = "Alpha Stopped",
            isSystemApp = false,
            hasBootAutoStart = true,
            hasWakeLock = true,
            hasForegroundService = true,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = true,
            isMarkedHibernated = true,
            isAutoStartRestricted = true,
            impactLevel = BackgroundImpactLevel.MEDIUM,
            signalSummary = "OS Stopped"
        )
        val lowActiveApp = ManagedBackgroundApp(
            packageName = "com.low.app",
            appName = "Beta Notes",
            isSystemApp = false,
            hasBootAutoStart = false,
            hasWakeLock = false,
            hasForegroundService = false,
            isIgnoringBatteryOptimizations = false,
            isSystemStopped = false,
            isMarkedHibernated = false,
            isAutoStartRestricted = false,
            impactLevel = BackgroundImpactLevel.LOW,
            signalSummary = "Minimal background footprint"
        )
        val highBootApp = ManagedBackgroundApp(
            packageName = "com.heavy.boot",
            appName = "Zeta Messenger",
            isSystemApp = false,
            hasBootAutoStart = true,
            hasWakeLock = true,
            hasForegroundService = true,
            isIgnoringBatteryOptimizations = true,
            isSystemStopped = false,
            isMarkedHibernated = false,
            isAutoStartRestricted = false,
            impactLevel = BackgroundImpactLevel.HIGH,
            signalSummary = "Boot Auto-Start • Background Service"
        )

        val sorted = AppHibernationEngine.sortManagedApps(listOf(stoppedApp, lowActiveApp, highBootApp))
        assertEquals("com.heavy.boot", sorted[0].packageName)
        assertEquals("com.low.app", sorted[1].packageName)
        assertEquals("com.stopped.app", sorted[2].packageName)
    }

    @Test
    fun `package name validator accepts real Android package IDs and rejects malformed URIs`() {
        assertTrue(AppHibernationEngine.isValidPackageName("com.example.myapp"))
        assertTrue(AppHibernationEngine.isValidPackageName("org.mozilla.firefox_beta"))

        assertFalse(AppHibernationEngine.isValidPackageName(""))
        assertFalse(AppHibernationEngine.isValidPackageName("singleword"))
        assertFalse(AppHibernationEngine.isValidPackageName("com.bad/../../etc"))
        assertFalse(AppHibernationEngine.isValidPackageName("com.bad?query=1"))
    }
}
