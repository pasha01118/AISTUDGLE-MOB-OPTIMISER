package com.example.scanner

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

enum class BackgroundImpactLevel {
    HIGH,
    MEDIUM,
    LOW
}

data class ManagedBackgroundApp(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean,
    val hasBootAutoStart: Boolean,
    val hasWakeLock: Boolean,
    val hasForegroundService: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val isSystemStopped: Boolean,
    val isMarkedHibernated: Boolean,
    val isAutoStartRestricted: Boolean,
    val impactLevel: BackgroundImpactLevel,
    val signalSummary: String
)

data class DeviceMemorySnapshot(
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val usedRamMb: Long = 0L,
    val usedPercent: Int = 0,
    val isLowMemory: Boolean = false
)

/**
 * Play-Policy-compliant engine for inspecting launcher-visible apps' real background/auto-start
 * capabilities (`RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FLAG_STOPPED`,
 * and `PowerManager.isIgnoringBatteryOptimizations`) and launching verified Android OS controls
 * to hibernate apps or restrict background/auto-start execution.
 *
 * Does NOT require `QUERY_ALL_PACKAGES` or root privileges, and never fabricates process metrics.
 */
object AppHibernationEngine {

    const val PERM_BOOT_COMPLETED = "android.permission.RECEIVE_BOOT_COMPLETED"
    const val PERM_WAKE_LOCK = "android.permission.WAKE_LOCK"
    const val PERM_FOREGROUND_SERVICE = "android.permission.FOREGROUND_SERVICE"

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")

    private val OEM_AUTO_START_COMPONENTS = listOf(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity"),
        ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
        ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
    )

    fun captureMemorySnapshot(context: Context): DeviceMemorySnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return DeviceMemorySnapshot()
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val availMb = (memInfo.availMem / (1024L * 1024L)).coerceIn(0L, totalMb)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        val pct = ((usedMb.toFloat() / totalMb.toFloat()) * 100f).toInt().coerceIn(0, 100)
        return DeviceMemorySnapshot(
            totalRamMb = totalMb,
            availableRamMb = availMb,
            usedRamMb = usedMb,
            usedPercent = pct,
            isLowMemory = memInfo.lowMemory
        )
    }

    /**
     * Inspects real launcher-visible apps using the `<queries>` MAIN/LAUNCHER manifest filter.
     * Inspects declared permissions (`RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`),
     * `ApplicationInfo.FLAG_STOPPED`, and Doze exemption status.
     */
    @Suppress("DEPRECATION")
    fun inspectInstalledApps(
        context: Context,
        hibernatedPackages: Set<String>,
        autoStartRestrictedPackages: Set<String>
    ): List<ManagedBackgroundApp> {
        return try {
            val pm = context.packageManager
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolved = pm.queryIntentActivities(launcherIntent, 0)
            val seenPackages = mutableSetOf<String>()
            val results = mutableListOf<ManagedBackgroundApp>()

            for (resolveInfo in resolved) {
                val pkg = resolveInfo.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || !seenPackages.add(pkg)) continue

                val appLabel = resolveInfo.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                val pkgInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(
                            pkg,
                            PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                        )
                    } else {
                        pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
                    }
                }.getOrNull()

                val appInfo = pkgInfo?.applicationInfo ?: resolveInfo.activityInfo?.applicationInfo
                val flags = appInfo?.flags ?: 0
                val isSystemApp = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isStopped = (flags and ApplicationInfo.FLAG_STOPPED) != 0

                val requestedPerms = pkgInfo?.requestedPermissions?.toSet().orEmpty()
                val hasBoot = PERM_BOOT_COMPLETED in requestedPerms
                val hasWakeLock = PERM_WAKE_LOCK in requestedPerms
                val hasFgService = PERM_FOREGROUND_SERVICE in requestedPerms
                val ignoringBatteryOpt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching { powerManager?.isIgnoringBatteryOptimizations(pkg) == true }.getOrDefault(false)
                } else {
                    false
                }

                val impact = evaluateBackgroundImpact(
                    hasBootAutoStart = hasBoot,
                    hasWakeLock = hasWakeLock,
                    hasForegroundService = hasFgService,
                    isIgnoringBatteryOptimizations = ignoringBatteryOpt,
                    isSystemStopped = isStopped
                )

                val summary = buildSignalSummary(
                    hasBootAutoStart = hasBoot,
                    hasWakeLock = hasWakeLock,
                    hasForegroundService = hasFgService,
                    isIgnoringBatteryOptimizations = ignoringBatteryOpt,
                    isSystemStopped = isStopped
                )

                results.add(
                    ManagedBackgroundApp(
                        packageName = pkg,
                        appName = appLabel,
                        isSystemApp = isSystemApp,
                        hasBootAutoStart = hasBoot,
                        hasWakeLock = hasWakeLock,
                        hasForegroundService = hasFgService,
                        isIgnoringBatteryOptimizations = ignoringBatteryOpt,
                        isSystemStopped = isStopped,
                        isMarkedHibernated = pkg in hibernatedPackages || isStopped,
                        isAutoStartRestricted = pkg in autoStartRestrictedPackages,
                        impactLevel = impact,
                        signalSummary = summary
                    )
                )
            }

            sortManagedApps(results)
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun evaluateBackgroundImpact(
        hasBootAutoStart: Boolean,
        hasWakeLock: Boolean,
        hasForegroundService: Boolean,
        isIgnoringBatteryOptimizations: Boolean,
        isSystemStopped: Boolean
    ): BackgroundImpactLevel {
        var score = 0
        if (hasBootAutoStart) score += 2
        if (hasWakeLock) score += 1
        if (hasForegroundService) score += 2
        if (isIgnoringBatteryOptimizations) score += 2
        if (isSystemStopped) score = (score - 2).coerceAtLeast(0)

        return when {
            score >= 4 -> BackgroundImpactLevel.HIGH
            score >= 2 -> BackgroundImpactLevel.MEDIUM
            else -> BackgroundImpactLevel.LOW
        }
    }

    internal fun buildSignalSummary(
        hasBootAutoStart: Boolean,
        hasWakeLock: Boolean,
        hasForegroundService: Boolean,
        isIgnoringBatteryOptimizations: Boolean,
        isSystemStopped: Boolean
    ): String {
        val signals = mutableListOf<String>()
        if (isSystemStopped) signals.add("OS Stopped")
        if (hasBootAutoStart) signals.add("Boot Auto-Start")
        if (hasForegroundService) signals.add("Background Service")
        if (hasWakeLock) signals.add("Wake Lock")
        if (isIgnoringBatteryOptimizations) signals.add("Unrestricted Battery")
        return if (signals.isEmpty()) {
            "Minimal background footprint"
        } else {
            signals.joinToString(" • ")
        }
    }

    internal fun sortManagedApps(apps: List<ManagedBackgroundApp>): List<ManagedBackgroundApp> {
        return apps.sortedWith(
            compareBy<ManagedBackgroundApp> { it.isSystemStopped }
                .thenBy { it.impactLevel.ordinal }
                .thenByDescending { it.hasBootAutoStart }
                .thenBy { it.appName.lowercase(Locale.ROOT) }
        )
    }

    internal fun isValidPackageName(packageName: String): Boolean {
        return packageName.length in 3..255 && PACKAGE_NAME_REGEX.matches(packageName)
    }

    /**
     * Opens Android's native App Info page for [packageName] where the user can enforce
     * OS-level Force Stop and Restricted Battery / Background Usage controls.
     */
    fun launchAppHibernationSettings(context: Context, packageName: String): Boolean {
        if (!isValidPackageName(packageName)) return false
        return runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Launches the device's OEM Auto-Start manager if present, falling back cleanly
     * to Android's Battery Optimization settings or Application settings.
     */
    fun launchAutoStartOrBatterySettings(context: Context): String {
        val pm = context.packageManager
        for (component in OEM_AUTO_START_COMPONENTS) {
            val oemIntent = Intent().apply {
                this.component = component
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolved = runCatching { pm.resolveActivity(oemIntent, 0) }.getOrNull()
            if (resolved != null) {
                val started = runCatching {
                    context.startActivity(oemIntent)
                    true
                }.getOrDefault(false)
                if (started) return "Opened device Auto-Start Manager."
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val batteryOptIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(batteryOptIntent)
                true
            }.getOrDefault(false)
            if (started) return "Opened Android Battery Optimization settings."
        }

        runCatching {
            val fallback = Intent(Settings.ACTION_APPLICATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
        return "Opened Android Application settings."
    }
}
