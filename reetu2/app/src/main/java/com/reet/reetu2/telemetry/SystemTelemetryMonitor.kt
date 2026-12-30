package com.reet.reetu2.telemetry

import android.Manifest
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.HardwarePropertiesManager
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.telephony.TelephonyManager
import androidx.biometric.BiometricManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class NetworkTrafficSample(
    val timestampMs: Long,
    val downloadBps: Long,
    val uploadBps: Long,
)

data class GpuTelemetryInfo(
    val renderer: String? = null,
    val vendor: String? = null,
    val glVersion: String? = null,
)

data class TelemetrySnapshot(
    // Battery
    val batteryPercent: Int? = null,
    val batteryStatus: String = "N/A",
    val isCharging: Boolean = false,
    val pluggedType: String = "Battery",
    val batteryTempC: Float? = null,
    val batteryVoltageMv: Int? = null,
    val timeToFullMs: Long? = null,
    val batteryHealth: String = "N/A",
    val powerSaveMode: Boolean = false,
    // RAM
    val ramTotalBytes: Long = 0L,
    val ramUsedBytes: Long = 0L,
    val ramAvailBytes: Long = 0L,
    val ramFreeBytes: Long? = null,
    val ramCachedBytes: Long? = null,
    val ramUsedPercent: Int = 0,
    val ramLowMemory: Boolean = false,
    // Storage
    val storageTotalBytes: Long = 0L,
    val storageUsedBytes: Long = 0L,
    val storageFreeBytes: Long = 0L,
    val storageUsedPercent: Int = 0,
    val storageAppsBytes: Long? = null,
    val storageMediaBytes: Long? = null,
    val storageOtherBytes: Long? = null,
    // Network speed & graph
    val trafficSupported: Boolean = true,
    val downloadBps: Long? = null,
    val uploadBps: Long? = null,
    val trafficHistory: List<NetworkTrafficSample> = emptyList(),
    // CPU
    val cpuUsagePercent: Int? = null,
    val cpuMetricLabel: String = "CPU",
    val cpuTempC: Float? = null,
    val cpuCoreCount: Int = Runtime.getRuntime().availableProcessors(),
    val perCoreMhz: List<Int> = emptyList(),
    val perCorePercent: List<Int> = emptyList(),
    val cpuHistory: List<Int> = emptyList(),
    // Device & GPU
    val deviceModel: String = TelemetryFormatters.formatDeviceModel(Build.MANUFACTURER, Build.MODEL),
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val gpuRenderer: String? = null,
    val gpuVendor: String? = null,
    val gpuVersion: String? = null,
    val gpuLoadPercent: Int? = null,
    val biometricsStatus: String = "N/A",
    // Connectivity
    val wifiConnected: Boolean = false,
    val wifiSsid: String? = null,
    val wifiLinkSpeedMbps: Int? = null,
    val wifiFrequencyMhz: Int? = null,
    val wifiRssiDbm: Int? = null,
    val mobileDataConnected: Boolean = false,
    val mobileNetworkType: String? = null,
    val mobileOperator: String? = null,
    val bluetoothSupported: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val bluetoothConnectedCount: Int? = null,
    val bluetoothPermGranted: Boolean = false,
    val locationEnabled: Boolean = false,
    val signalDbm: Int? = null,
    val signalBars: Int? = null,
    val signalQuality: String = "N/A",
    val activeTransportBadge: String = "OFFLINE",
    // Time & uptime
    val nowMillis: Long = System.currentTimeMillis(),
    // Placeholder until SystemTelemetryCollector fills the real elapsedRealtime() sample.
    val uptimeMillis: Long = 0L,
)

/**
 * Thread-safe store updated once by the GL renderer (or an offscreen probe)
 * with the real hardware GPU renderer string.
 */
object GpuTelemetryBus {
    @Volatile
    private var info: GpuTelemetryInfo = GpuTelemetryInfo()

    fun update(renderer: String?, vendor: String?, glVersion: String?) {
        val cleanRenderer = renderer?.trim()?.takeIf { it.isNotEmpty() }
        val cleanVendor = vendor?.trim()?.takeIf { it.isNotEmpty() }
        val cleanVersion = glVersion?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanRenderer != null || cleanVendor != null || cleanVersion != null) {
            info = GpuTelemetryInfo(
                renderer = cleanRenderer ?: info.renderer,
                vendor = cleanVendor ?: info.vendor,
                glVersion = cleanVersion ?: info.glVersion,
            )
        }
    }

    fun snapshot(): GpuTelemetryInfo = info
}

/** Pure Kotlin telemetry parsers and formatters (unit-tested on JVM). */
object TelemetryFormatters {

    data class ProcMemSnapshot(
        val totalBytes: Long,
        val availBytes: Long,
        val freeBytes: Long?,
        val cachedBytes: Long?,
    )

    fun formatDeviceModel(manufacturer: String?, model: String?): String {
        val mfg = manufacturer.orEmpty().trim()
        val mod = model.orEmpty().trim()
        if (mod.isEmpty()) return mfg.ifEmpty { "Android Device" }
        return if (mfg.isNotEmpty() && !mod.startsWith(mfg, ignoreCase = true)) {
            "${mfg.replaceFirstChar { it.uppercase(Locale.ROOT) }} $mod"
        } else {
            mod
        }
    }

    fun formatBytesGb(bytes: Long?): String {
        if (bytes == null || bytes < 0L) return "N/A"
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 100.0) {
            String.format(Locale.US, "%.0f GB", gb)
        } else if (gb >= 10.0) {
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            String.format(Locale.US, "%.2f GB", gb)
        }
    }

    fun formatBytesCompact(bytes: Long?): String {
        if (bytes == null || bytes < 0L) return "N/A"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> formatBytesGb(bytes)
            bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long?, supported: Boolean = true): String {
        if (!supported || bytesPerSec == null || bytesPerSec < 0L) return "Unsupported"
        val bitsPerSec = bytesPerSec * 8.0
        val mbps = bitsPerSec / 1_000_000.0
        val kbps = bitsPerSec / 1_000.0
        return when {
            mbps >= 100.0 -> String.format(Locale.US, "%.0f Mbps", mbps)
            mbps >= 1.0 -> String.format(Locale.US, "%.1f Mbps", mbps)
            kbps >= 1.0 -> String.format(Locale.US, "%.0f Kbps", kbps)
            else -> "0.0 Mbps"
        }
    }

    fun formatUptime(uptimeMs: Long): String {
        val totalSec = (uptimeMs / 1000L).coerceAtLeast(0L)
        val days = totalSec / 86_400L
        val hours = (totalSec % 86_400L) / 3_600L
        val mins = (totalSec % 3_600L) / 60L
        val secs = totalSec % 60L
        return if (days > 0L) {
            String.format(Locale.US, "%dd %02dh %02dm %02ds", days, hours, mins, secs)
        } else {
            String.format(Locale.US, "%02dh %02dm %02ds", hours, mins, secs)
        }
    }

    fun formatChargeEta(etaMs: Long?): String? {
        if (etaMs == null || etaMs <= 0L) return null
        val totalMinutes = ((etaMs + 30_000L) / 60_000L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return if (hours > 0L) "~${hours}h ${mins}m" else "~${mins} min"
    }

    fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return ""
        val diffMs = (nowMs - timestampMs).coerceAtLeast(0L)
        val min = diffMs / 60_000L
        val hr = diffMs / 3_600_000L
        val day = diffMs / 86_400_000L
        return when {
            diffMs < 45_000L -> "just now"
            min < 60L -> "${min}m ago"
            hr < 24L -> "${hr}h ago"
            day < 7L -> "${day}d ago"
            else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(timestampMs))
        }
    }

    fun signalQualityLabel(dbm: Int?): String {
        if (dbm == null || dbm >= 0 || dbm < -140) return "N/A"
        return when {
            dbm >= -60 -> "Excellent"
            dbm >= -72 -> "Good"
            dbm >= -85 -> "Fair"
            else -> "Weak"
        }
    }

    fun signalBarsFromDbm(dbm: Int?): Int? {
        if (dbm == null || dbm >= 0 || dbm < -140) return null
        return when {
            dbm >= -58 -> 5
            dbm >= -68 -> 4
            dbm >= -78 -> 3
            dbm >= -88 -> 2
            dbm >= -105 -> 1
            else -> 0
        }
    }

    fun parseProcMemInfo(content: String): ProcMemSnapshot? {
        if (content.isBlank()) return null
        val valuesKb = mutableMapOf<String, Long>()
        content.lineSequence().forEach { line ->
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim()
                val rest = line.substring(colon + 1).trim()
                val num = rest.split(Regex("""\s+""")).firstOrNull()?.toLongOrNull()
                if (num != null && num >= 0L) valuesKb[key] = num
            }
        }
        val totalKb = valuesKb["MemTotal"] ?: return null
        val freeKb = valuesKb["MemFree"]
        val cachedKb = valuesKb["Cached"]
        val availKb = valuesKb["MemAvailable"] ?: freeKb ?: return null
        return ProcMemSnapshot(
            totalBytes = totalKb * 1024L,
            availBytes = availKb * 1024L,
            freeBytes = freeKb?.times(1024L),
            cachedBytes = cachedKb?.times(1024L),
        )
    }

    fun parseProcStatCpu(prevLine: String?, curLine: String?): Int? {
        fun parseFields(line: String?): LongArray? {
            if (line.isNullOrBlank()) return null
            val parts = line.trim().split(Regex("""\s+"""))
            if (parts.size < 5 || !parts[0].startsWith("cpu")) return null
            val nums = parts.drop(1).mapNotNull { it.toLongOrNull() }
            if (nums.size < 4) return null
            return nums.toLongArray()
        }
        val a = parseFields(prevLine) ?: return null
        val b = parseFields(curLine) ?: return null
        val totalA = a.sum()
        val totalB = b.sum()
        val idleA = a[3] + (a.getOrNull(4) ?: 0L)
        val idleB = b[3] + (b.getOrNull(4) ?: 0L)
        val totalDelta = totalB - totalA
        val idleDelta = idleB - idleA
        if (totalDelta <= 0L) return null
        val busy = (totalDelta - idleDelta).coerceAtLeast(0L)
        return ((busy * 100.0) / totalDelta).roundToInt().coerceIn(0, 100)
    }

    fun computeClockLoad(cores: List<Pair<Long, Long>>): Pair<Int?, List<Int>> {
        if (cores.isEmpty()) return null to emptyList()
        val perCore = cores.mapNotNull { (cur, max) ->
            if (cur <= 0L || max <= 0L) null
            else ((cur.toDouble() / max.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        }
        if (perCore.isEmpty()) return null to emptyList()
        val avg = perCore.average().roundToInt().coerceIn(0, 100)
        return avg to perCore
    }
}

/**
 * Lifecycle-aware real-time Android telemetry collector.
 * Only polls while the composable host is STARTED/RESUMED so background battery drain is zero.
 */
@Composable
fun rememberSystemTelemetry(
    enabled: Boolean = true,
    ecoMode: Boolean = false,
): State<TelemetrySnapshot> {
    val context = LocalContextCompatWrapper.current()
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(TelemetrySnapshot()) }

    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var batteryTick by remember { mutableStateOf(0) }

    DisposableEffect(lifecycleOwner, context, enabled) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                batteryTick += 1
            }
        }
        if (enabled) {
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_BATTERY_CHANGED)
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                }
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            }
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val collector = remember(context.applicationContext) {
        SystemTelemetryCollector(context.applicationContext)
    }

    LaunchedEffect(enabled, isResumed, ecoMode, batteryTick) {
        if (!enabled || !isResumed) return@LaunchedEffect
        // Immediate sample on resume / battery broadcast
        state.value = withContext(Dispatchers.IO) { collector.sample(forceSlowRefresh = batteryTick > 0) }
        val intervalMs = if (ecoMode || state.value.powerSaveMode) 3_500L else 1_250L
        while (isActive && isResumed && enabled) {
            delay(intervalMs)
            state.value = withContext(Dispatchers.IO) { collector.sample(forceSlowRefresh = false) }
        }
    }

    return state
}

/** Thin helper to read LocalContext cleanly inside Telemetry file. */
private object LocalContextCompatWrapper {
    @Composable
    fun current(): Context = androidx.compose.ui.platform.LocalContext.current
}

internal class SystemTelemetryCollector(private val context: Context) {

    private var prevRxBytes: Long = -1L
    private var prevTxBytes: Long = -1L
    private var prevNetTimeMs: Long = 0L
    private var prevProcStatLine: String? = null
    private var lastSlowCheckMs: Long = 0L
    private var gpuProbed: Boolean = false

    private val trafficHistory = ArrayDeque<NetworkTrafficSample>(42)
    private val cpuHistory = ArrayDeque<Int>(32)

    private var cachedStorageTotal: Long = 0L
    private var cachedStorageUsed: Long = 0L
    private var cachedStorageFree: Long = 0L
    private var cachedStoragePercent: Int = 0
    private var cachedAppsBytes: Long? = null
    private var cachedMediaBytes: Long? = null
    private var cachedOtherBytes: Long? = null
    private var cachedBiometrics: String = "N/A"

    fun sample(forceSlowRefresh: Boolean): TelemetrySnapshot {
        val nowMs = System.currentTimeMillis()
        val elapsedMs = SystemClock.elapsedRealtime()

        if (!gpuProbed) {
            gpuProbed = true
            if (GpuTelemetryBus.snapshot().renderer == null) {
                probeGpuOffscreenOnce()
            }
        }

        if (forceSlowRefresh || nowMs - lastSlowCheckMs >= 15_000L || cachedStorageTotal == 0L) {
            lastSlowCheckMs = nowMs
            refreshStorage()
            cachedBiometrics = readBiometricsStatus()
        }

        val battery = readBattery()
        val ram = readRam()
        val net = readNetworkSpeed(elapsedMs, nowMs)
        val cpu = readCpu()
        val gpu = GpuTelemetryBus.snapshot()
        val gpuLoad = readGpuLoadBestEffort()
        val conn = readConnectivity()

        return TelemetrySnapshot(
            batteryPercent = battery.percent,
            batteryStatus = battery.status,
            isCharging = battery.isCharging,
            pluggedType = battery.plugged,
            batteryTempC = battery.tempC,
            batteryVoltageMv = battery.voltageMv,
            timeToFullMs = battery.timeToFullMs,
            batteryHealth = battery.health,
            powerSaveMode = battery.powerSaveMode,
            ramTotalBytes = ram.totalBytes,
            ramUsedBytes = ram.usedBytes,
            ramAvailBytes = ram.availBytes,
            ramFreeBytes = ram.freeBytes,
            ramCachedBytes = ram.cachedBytes,
            ramUsedPercent = ram.usedPercent,
            ramLowMemory = ram.lowMemory,
            storageTotalBytes = cachedStorageTotal,
            storageUsedBytes = cachedStorageUsed,
            storageFreeBytes = cachedStorageFree,
            storageUsedPercent = cachedStoragePercent,
            storageAppsBytes = cachedAppsBytes,
            storageMediaBytes = cachedMediaBytes,
            storageOtherBytes = cachedOtherBytes,
            trafficSupported = net.supported,
            downloadBps = net.downloadBps,
            uploadBps = net.uploadBps,
            trafficHistory = trafficHistory.toList(),
            cpuUsagePercent = cpu.usagePercent,
            cpuMetricLabel = cpu.label,
            cpuTempC = cpu.tempC,
            cpuCoreCount = cpu.coreCount,
            perCoreMhz = cpu.perCoreMhz,
            perCorePercent = cpu.perCorePercent,
            cpuHistory = cpuHistory.toList(),
            gpuRenderer = gpu.renderer,
            gpuVendor = gpu.vendor,
            gpuVersion = gpu.glVersion,
            gpuLoadPercent = gpuLoad,
            biometricsStatus = cachedBiometrics,
            wifiConnected = conn.wifiConnected,
            wifiSsid = conn.wifiSsid,
            wifiLinkSpeedMbps = conn.wifiLinkSpeedMbps,
            wifiFrequencyMhz = conn.wifiFrequencyMhz,
            wifiRssiDbm = conn.wifiRssiDbm,
            mobileDataConnected = conn.mobileConnected,
            mobileNetworkType = conn.mobileType,
            mobileOperator = conn.operator,
            bluetoothSupported = conn.btSupported,
            bluetoothEnabled = conn.btEnabled,
            bluetoothConnectedCount = conn.btConnectedCount,
            bluetoothPermGranted = conn.btPermGranted,
            locationEnabled = conn.locationEnabled,
            signalDbm = conn.signalDbm,
            signalBars = TelemetryFormatters.signalBarsFromDbm(conn.signalDbm),
            signalQuality = TelemetryFormatters.signalQualityLabel(conn.signalDbm),
            activeTransportBadge = conn.badge,
            nowMillis = nowMs,
            uptimeMillis = elapsedMs,
        )
    }

    private data class BatteryReading(
        val percent: Int?,
        val status: String,
        val isCharging: Boolean,
        val plugged: String,
        val tempC: Float?,
        val voltageMv: Int?,
        val timeToFullMs: Long?,
        val health: String,
        val powerSaveMode: Boolean,
    )

    private fun readBattery(): BatteryReading {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val propPct = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }.getOrDefault(-1)
        val pct = when {
            level >= 0 && scale > 0 -> ((level * 100) / scale).coerceIn(0, 100)
            propPct in 0..100 -> propPct
            else -> null
        }

        val statusInt = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pluggedInt = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = statusInt == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusInt == BatteryManager.BATTERY_STATUS_FULL ||
            pluggedInt > 0

        val pluggedLabel = when (pluggedInt) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Power"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            else -> "Battery"
        }

        val statusLabel = when (statusInt) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "N/A"
        }

        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = if (tempTenths > 0) tempTenths / 10f else null
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)?.takeIf { it > 0 }
        val healthInt = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
        val healthLabel = when (healthInt) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "N/A"
        }
        val etaMs = if (isCharging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { bm?.computeChargeTimeRemaining()?.takeIf { it > 0L } }.getOrNull()
        } else {
            null
        }
        return BatteryReading(
            percent = pct,
            status = statusLabel,
            isCharging = isCharging,
            plugged = pluggedLabel,
            tempC = tempC,
            voltageMv = voltageMv,
            timeToFullMs = etaMs,
            health = healthLabel,
            powerSaveMode = powerSave,
        )
    }

    private data class RamReading(
        val totalBytes: Long,
        val usedBytes: Long,
        val availBytes: Long,
        val freeBytes: Long?,
        val cachedBytes: Long?,
        val usedPercent: Int,
        val lowMemory: Boolean,
    )

    private fun readRam(): RamReading {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }

        val procMem = runCatching {
            val file = File("/proc/meminfo")
            if (file.canRead()) TelemetryFormatters.parseProcMemInfo(file.readText()) else null
        }.getOrNull()

        val total = memInfo.totalMem.takeIf { it > 0L } ?: procMem?.totalBytes ?: 0L
        val avail = memInfo.availMem.takeIf { it > 0L } ?: procMem?.availBytes ?: 0L
        val used = (total - avail).coerceAtLeast(0L)
        val pct = if (total > 0L) ((used * 100.0) / total).roundToInt().coerceIn(0, 100) else 0
        return RamReading(
            totalBytes = total,
            usedBytes = used,
            availBytes = avail,
            freeBytes = procMem?.freeBytes,
            cachedBytes = procMem?.cachedBytes,
            usedPercent = pct,
            lowMemory = memInfo.lowMemory,
        )
    }

    private fun refreshStorage() {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            val used = (total - avail).coerceAtLeast(0L)
            cachedStorageTotal = total
            cachedStorageFree = avail
            cachedStorageUsed = used
            cachedStoragePercent = if (total > 0L) ((used * 100.0) / total).roundToInt().coerceIn(0, 100) else 0
        }

        val hasUsageStats = runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            ) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)

        if (hasUsageStats) {
            runCatching {
                val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                    ?: return@runCatching
                val ext = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
                val media = ext.audioBytes + ext.videoBytes + ext.imageBytes
                val apps = ext.appBytes
                val other = (cachedStorageUsed - media - apps).coerceAtLeast(0L)
                cachedMediaBytes = media
                cachedAppsBytes = apps
                cachedOtherBytes = other
            }
        } else {
            cachedMediaBytes = null
            cachedAppsBytes = null
            cachedOtherBytes = null
        }
    }

    private data class NetReading(
        val supported: Boolean,
        val downloadBps: Long?,
        val uploadBps: Long?,
    )

    private fun readNetworkSpeed(elapsedMs: Long, nowMs: Long): NetReading {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            return NetReading(supported = false, downloadBps = null, uploadBps = null)
        }
        val dtMs = elapsedMs - prevNetTimeMs
        val dlBps: Long
        val ulBps: Long
        if (prevRxBytes >= 0L && prevTxBytes >= 0L && dtMs > 100L) {
            val dRx = (rx - prevRxBytes).coerceAtLeast(0L)
            val dTx = (tx - prevTxBytes).coerceAtLeast(0L)
            dlBps = (dRx * 1000L) / dtMs
            ulBps = (dTx * 1000L) / dtMs
        } else {
            dlBps = 0L
            ulBps = 0L
        }
        prevRxBytes = rx
        prevTxBytes = tx
        prevNetTimeMs = elapsedMs

        if (trafficHistory.size >= 40) trafficHistory.removeFirst()
        trafficHistory.addLast(
            NetworkTrafficSample(
                timestampMs = nowMs,
                downloadBps = dlBps,
                uploadBps = ulBps,
            ),
        )
        return NetReading(supported = true, downloadBps = dlBps, uploadBps = ulBps)
    }

    private data class CpuReading(
        val usagePercent: Int?,
        val label: String,
        val tempC: Float?,
        val coreCount: Int,
        val perCoreMhz: List<Int>,
        val perCorePercent: List<Int>,
    )

    private fun readCpu(): CpuReading {
        val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        // 1. Try /proc/stat first (works on permissive kernels)
        val curStatLine = runCatching {
            val f = File("/proc/stat")
            if (f.canRead()) f.bufferedReader().use { it.readLine() } else null
        }.getOrNull()
        val procCpuPct = TelemetryFormatters.parseProcStatCpu(prevProcStatLine, curStatLine)
        if (curStatLine != null) prevProcStatLine = curStatLine

        // 2. Read real CPU core scaling frequencies (/sys/devices/system/cpu/cpu*/cpufreq/)
        val freqPairs = mutableListOf<Pair<Long, Long>>()
        val perCoreMhz = mutableListOf<Int>()
        for (i in 0 until coreCount) {
            val cur = readLongFile("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq") ?: 0L
            val max = readLongFile("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq") ?: 0L
            if (cur > 0L) perCoreMhz.add((cur / 1000L).toInt())
            if (cur > 0L && max > 0L) freqPairs.add(cur to max)
        }
        val (clockLoadAvg, perCorePct) = TelemetryFormatters.computeClockLoad(freqPairs)

        val finalPct = procCpuPct ?: clockLoadAvg
        val label = when {
            procCpuPct != null -> "CPU Usage"
            clockLoadAvg != null -> "Clock Load"
            else -> "N/A"
        }
        if (finalPct != null) {
            if (cpuHistory.size >= 30) cpuHistory.removeFirst()
            cpuHistory.addLast(finalPct)
        }

        val cpuTemp = readCpuTemperature()
        return CpuReading(
            usagePercent = finalPct,
            label = label,
            tempC = cpuTemp,
            coreCount = coreCount,
            perCoreMhz = perCoreMhz,
            perCorePercent = perCorePct,
        )
    }

    private fun readLongFile(path: String): Long? = runCatching {
        val f = File(path)
        if (!f.canRead()) return@runCatching null
        f.readText().trim().toLongOrNull()
    }.getOrNull()

    private fun readCpuTemperature(): Float? {
        // 1. HardwarePropertiesManager (may require system/DO privileges, catch SecurityException safely)
        runCatching {
            val hpm = context.getSystemService(Context.HARDWARE_PROPERTIES_SERVICE) as? HardwarePropertiesManager
            val temps = hpm?.getDeviceTemperatures(
                HardwarePropertiesManager.DEVICE_TEMPERATURE_CPU,
                HardwarePropertiesManager.TEMPERATURE_CURRENT,
            )
            val valid = temps?.firstOrNull { it.isFinite() && it > 0f && it < 130f }
            if (valid != null) return valid
        }

        // 2. Thermal sysfs zones (when readable on device)
        runCatching {
            val thermalDir = File("/sys/class/thermal")
            if (thermalDir.canRead()) {
                val zones = thermalDir.listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty()
                for (zone in zones) {
                    val type = File(zone, "type").takeIf { it.canRead() }?.readText()?.trim().orEmpty()
                    if (type.contains("cpu", ignoreCase = true) ||
                        type.contains("soc", ignoreCase = true) ||
                        type.contains("ap", ignoreCase = true) ||
                        type.contains("tsens", ignoreCase = true)
                    ) {
                        val raw = File(zone, "temp").takeIf { it.canRead() }?.readText()?.trim()?.toFloatOrNull()
                        if (raw != null && raw > 0f) {
                            val c = if (raw > 200f) raw / 1000f else raw
                            if (c in 5f..130f) return c
                        }
                    }
                }
            }
        }
        return null
    }

    private fun readGpuLoadBestEffort(): Int? {
        // Qualcomm Adreno kgsl gpubusy if exposed
        runCatching {
            val f = File("/sys/class/kgsl/kgsl-3d0/gpubusy")
            if (f.canRead()) {
                val parts = f.readText().trim().split(Regex("""\s+"""))
                val busy = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                val total = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                if (total > 0L) {
                    return ((busy * 100.0) / total).roundToInt().coerceIn(0, 100)
                }
            }
        }
        return null
    }

    private fun readBiometricsStatus(): String = runCatching {
        val bm = BiometricManager.from(context)
        val auth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        when (bm.canAuthenticate(auth)) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Ready"
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Not Enrolled"
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "Unsupported"
            else -> "Unavailable"
        }
    }.getOrDefault("N/A")

    private data class ConnectivityReading(
        val wifiConnected: Boolean,
        val wifiSsid: String?,
        val wifiLinkSpeedMbps: Int?,
        val wifiFrequencyMhz: Int?,
        val wifiRssiDbm: Int?,
        val mobileConnected: Boolean,
        val mobileType: String?,
        val operator: String?,
        val btSupported: Boolean,
        val btEnabled: Boolean,
        val btConnectedCount: Int?,
        val btPermGranted: Boolean,
        val locationEnabled: Boolean,
        val signalDbm: Int?,
        val badge: String,
    )

    @Suppress("DEPRECATION")
    private fun readConnectivity(): ConnectivityReading {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobileConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true

        var wifiSsid: String? = null
        var wifiSpeed: Int? = null
        var wifiFreq: Int? = null
        var wifiRssi: Int? = null

        val wifiInfoFromCap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            caps?.transportInfo as? WifiInfo
        } else {
            null
        }
        val wm = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiInfo = wifiInfoFromCap ?: if (wifiConnected) runCatching { wm?.connectionInfo }.getOrNull() else null
        if (wifiConnected && wifiInfo != null) {
            wifiSpeed = wifiInfo.linkSpeed.takeIf { it > 0 }
            wifiFreq = wifiInfo.frequency.takeIf { it > 0 }
            wifiRssi = wifiInfo.rssi.takeIf { it in -127..-1 }
            val rawSsid = wifiInfo.ssid?.trim()?.removeSurrounding("\"")
            if (!rawSsid.isNullOrBlank() && rawSsid != "<unknown ssid>" && rawSsid != "0x") {
                wifiSsid = rawSsid
            }
        }

        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val operator = runCatching { tm?.networkOperatorName?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
        val hasPhonePerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED
        val mobileType = if (hasPhonePerm) {
            runCatching {
                when (tm?.dataNetworkType) {
                    TelephonyManager.NETWORK_TYPE_NR -> "5G"
                    TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                    TelephonyManager.NETWORK_TYPE_HSPAP,
                    TelephonyManager.NETWORK_TYPE_HSPA,
                    TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                    TelephonyManager.NETWORK_TYPE_EDGE,
                    TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                    else -> if (mobileConnected) "Cellular" else null
                }
            }.getOrNull()
        } else {
            if (mobileConnected) "Active" else null
        }

        val cellDbm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                tm?.signalStrength?.cellSignalStrengths?.firstOrNull()?.dbm?.takeIf { it in -140..-1 }
            }.getOrNull()
        } else {
            null
        }

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter = btManager?.adapter
        val btSupported = btAdapter != null
        val btEnabled = runCatching { btAdapter?.isEnabled == true }.getOrDefault(false)
        val btPermGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
        val btConnectedCount = if (btEnabled && btPermGranted && btAdapter != null) {
            runCatching {
                val a2dp = btManager.getConnectedDevices(BluetoothProfile.A2DP).size
                val headset = btManager.getConnectedDevices(BluetoothProfile.HEADSET).size
                maxOf(a2dp, headset)
            }.getOrNull()
        } else {
            null
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val locationEnabled = runCatching { lm?.isLocationEnabled == true }.getOrDefault(false)

        val signalDbm = if (wifiConnected) (wifiRssi ?: cellDbm) else cellDbm
        val badge = when {
            wifiConnected -> "WIFI"
            mobileConnected -> mobileType ?: "CELL"
            else -> "OFFLINE"
        }

        return ConnectivityReading(
            wifiConnected = wifiConnected,
            wifiSsid = wifiSsid,
            wifiLinkSpeedMbps = wifiSpeed,
            wifiFrequencyMhz = wifiFreq,
            wifiRssiDbm = wifiRssi,
            mobileConnected = mobileConnected,
            mobileType = mobileType,
            operator = operator,
            btSupported = btSupported,
            btEnabled = btEnabled,
            btConnectedCount = btConnectedCount,
            btPermGranted = btPermGranted,
            locationEnabled = locationEnabled,
            signalDbm = signalDbm,
            badge = badge,
        )
    }

    /** Lightweight 1x1 EGL pbuffer probe so GPU device name is populated even before the GL view initializes. */
    private fun probeGpuOffscreenOnce() {
        runCatching {
            val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(display, ver, 0, ver, 1)) return
            val cfgAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val cfgs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(display, cfgAttribs, 0, cfgs, 0, 1, num, 0) || num[0] == 0) {
                EGL14.eglTerminate(display)
                return
            }
            val ctx = EGL14.eglCreateContext(
                display,
                cfgs[0],
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                0,
            )
            val surf: EGLSurface = EGL14.eglCreatePbufferSurface(
                display,
                cfgs[0],
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
                0,
            )
            if (ctx != EGL14.EGL_NO_CONTEXT && surf != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(display, surf, surf, ctx)
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER)
                val vendor = GLES20.glGetString(GLES20.GL_VENDOR)
                val version = GLES20.glGetString(GLES20.GL_VERSION)
                GpuTelemetryBus.update(renderer, vendor, version)
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
            if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surf)
            if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, ctx)
            EGL14.eglTerminate(display)
        }
    }
}
