package com.example.data.system

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import com.example.model.FileFormatUtils
import java.io.File
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RamInfo(
    val totalBytes: Long,
    val availBytes: Long,
    val usedBytes: Long,
    val usagePercentage: Float,
    val thresholdBytes: Long,
    val isLowMemory: Boolean,
    val freeBytes: Long? = null,
    val cachedBytes: Long? = null,
    val buffersBytes: Long? = null,
    val swapTotalBytes: Long? = null,
    val swapFreeBytes: Long? = null
)

data class AppMemoryInfo(
    val appTotalPssBytes: Long,
    val jvmHeapUsedBytes: Long,
    val jvmHeapTotalBytes: Long,
    val jvmHeapMaxBytes: Long,
    val nativeHeapAllocatedBytes: Long,
    val nativeHeapSizeBytes: Long,
    val nativeHeapFreeBytes: Long,
    val pid: Int
)

data class CpuInfo(
    val coreCount: Int,
    val processorName: String,
    val overallCpuUsagePercent: Float?,
    val slydeCpuUsagePercent: Float,
    val currentFrequencyKHz: Long?,
    val minFrequencyKHz: Long?,
    val maxFrequencyKHz: Long?,
    val isSystemCpuRestricted: Boolean
)

data class StaticDeviceInfo(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val boardHardware: String,
    val totalStorageBytes: Long,
    val availableStorageBytes: Long
)

data class DeviceMonitorSnapshot(
    val timestamp: Long,
    val formattedTime: String,
    val ram: RamInfo,
    val appMemory: AppMemoryInfo,
    val cpu: CpuInfo,
    val device: StaticDeviceInfo,
    val statusMessage: String
)

data class MemorySample(
    val timestamp: Long,
    val usedRamBytes: Long,
    val availRamBytes: Long,
    val appRamBytes: Long
)

data class CpuSample(
    val timestamp: Long,
    val systemCpuPercent: Float?,
    val appCpuPercent: Float
)

enum class GraphTimeWindow(val label: String, val maxSamples: Int) {
    LIVE("Live", 30),
    ONE_MINUTE("1 min", 45),
    FIVE_MINUTES("5 min", 180),
    FIFTEEN_MINUTES("15 min", 540)
}

/**
 * Lightweight, zero-root, privacy-respecting system performance sampler for SLYDE.
 * Uses official Android ActivityManager, Debug, Runtime, and safe /proc parsing.
 */
class DeviceMonitorEngine {

    private var lastProcessCpuTime: Long = 0L
    private var lastRealtime: Long = 0L
    private var lastProcStatTotal: Long = 0L
    private var lastProcStatIdle: Long = 0L

    private val timeFormat = SimpleDateFormat("h:mm:ss a", Locale.getDefault())

    fun sample(context: Context): DeviceMonitorSnapshot {
        val now = System.currentTimeMillis()
        val formattedTime = timeFormat.format(Date(now))

        // 1. Physical RAM via ActivityManager.MemoryInfo
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val totalRam = memInfo.totalMem.coerceAtLeast(1L)
        val availRam = memInfo.availMem.coerceAtLeast(0L)
        val usedRam = (totalRam - availRam).coerceAtLeast(0L)
        val usagePercentage = ((usedRam.toDouble() / totalRam.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)

        // Parse optional /proc/meminfo metrics
        val procMem = readProcMeminfo()

        val ramInfo = RamInfo(
            totalBytes = totalRam,
            availBytes = availRam,
            usedBytes = usedRam,
            usagePercentage = usagePercentage,
            thresholdBytes = memInfo.threshold,
            isLowMemory = memInfo.lowMemory,
            freeBytes = procMem["MemFree"],
            cachedBytes = procMem["Cached"],
            buffersBytes = procMem["Buffers"],
            swapTotalBytes = procMem["SwapTotal"],
            swapFreeBytes = procMem["SwapFree"]
        )

        // 2. SLYDE App Process Memory
        val runtime = Runtime.getRuntime()
        val jvmHeapTotal = runtime.totalMemory()
        val jvmHeapFree = runtime.freeMemory()
        val jvmHeapUsed = (jvmHeapTotal - jvmHeapFree).coerceAtLeast(0L)
        val jvmHeapMax = runtime.maxMemory()

        val nativeAllocated = Debug.getNativeHeapAllocatedSize()
        val nativeSize = Debug.getNativeHeapSize()
        val nativeFree = Debug.getNativeHeapFreeSize()

        val myPid = Process.myPid()
        val pssBytes = runCatching {
            val pids = intArrayOf(myPid)
            val pssArray = am?.getProcessMemoryInfo(pids)
            pssArray?.firstOrNull()?.totalPss?.times(1024L)
        }.getOrNull() ?: (jvmHeapUsed + nativeAllocated)

        val appMemoryInfo = AppMemoryInfo(
            appTotalPssBytes = pssBytes,
            jvmHeapUsedBytes = jvmHeapUsed,
            jvmHeapTotalBytes = jvmHeapTotal,
            jvmHeapMaxBytes = jvmHeapMax,
            nativeHeapAllocatedBytes = nativeAllocated,
            nativeHeapSizeBytes = nativeSize,
            nativeHeapFreeBytes = nativeFree,
            pid = myPid
        )

        // 3. CPU Metrics
        val coreCount = runtime.availableProcessors().coerceAtLeast(1)
        val processorName = resolveProcessorName()

        // SLYDE CPU calculation
        val currentProcessCpuTime = Process.getElapsedCpuTime()
        val currentRealtime = SystemClock.elapsedRealtime()
        val slydeCpu = if (lastRealtime > 0L && currentRealtime > lastRealtime) {
            val deltaCpu = (currentProcessCpuTime - lastProcessCpuTime).coerceAtLeast(0L)
            val deltaTime = currentRealtime - lastRealtime
            val fraction = deltaCpu.toFloat() / (deltaTime * coreCount).toFloat()
            (fraction * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }
        lastProcessCpuTime = currentProcessCpuTime
        lastRealtime = currentRealtime

        // Global CPU calculation via /proc/stat
        val (overallCpu, isRestricted) = readOverallCpuUsage()

        // CPU Frequencies
        val (curFreq, minFreq, maxFreq) = readCpuFrequencies()

        val cpuInfo = CpuInfo(
            coreCount = coreCount,
            processorName = processorName,
            overallCpuUsagePercent = overallCpu,
            slydeCpuUsagePercent = slydeCpu,
            currentFrequencyKHz = curFreq,
            minFrequencyKHz = minFreq,
            maxFrequencyKHz = maxFreq,
            isSystemCpuRestricted = isRestricted
        )

        // 4. Device Static Information
        val dataDir = Environment.getDataDirectory()
        val statFs = runCatching { StatFs(dataDir.path) }.getOrNull()
        val totalStorage = statFs?.let { it.blockCountLong * it.blockSizeLong } ?: 0L
        val availStorage = statFs?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L

        val deviceInfo = StaticDeviceInfo(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }.ifBlank { "Android Device" },
            model = Build.MODEL.ifBlank { "Generic Model" },
            androidVersion = Build.VERSION.RELEASE.ifBlank { "14" },
            sdkInt = Build.VERSION.SDK_INT,
            boardHardware = Build.HARDWARE.ifBlank { Build.BOARD },
            totalStorageBytes = totalStorage,
            availableStorageBytes = availStorage
        )

        // 5. Status Message Generation
        val statusMessage = when {
            ramInfo.isLowMemory -> "Your device is running low on available memory."
            ramInfo.usagePercentage >= 88f -> "RAM usage is getting high."
            jvmHeapUsed > jvmHeapMax * 0.82f -> "SLYDE is using more memory than usual."
            else -> "Memory usage is normal."
        }

        return DeviceMonitorSnapshot(
            timestamp = now,
            formattedTime = formattedTime,
            ram = ramInfo,
            appMemory = appMemoryInfo,
            cpu = cpuInfo,
            device = deviceInfo,
            statusMessage = statusMessage
        )
    }

    private fun readOverallCpuUsage(): Pair<Float?, Boolean> {
        return try {
            val statFile = File("/proc/stat")
            if (!statFile.exists() || !statFile.canRead()) {
                return Pair(null, true)
            }
            val line = RandomAccessFile(statFile, "r").use { it.readLine() } ?: return Pair(null, true)
            val parts = line.trim().split("\\s+".toRegex())
            if (parts.size < 5 || parts[0] != "cpu") return Pair(null, true)

            val user = parts[1].toLongOrNull() ?: 0L
            val nice = parts[2].toLongOrNull() ?: 0L
            val system = parts[3].toLongOrNull() ?: 0L
            val idle = parts[4].toLongOrNull() ?: 0L
            val iowait = if (parts.size > 5) parts[5].toLongOrNull() ?: 0L else 0L
            val irq = if (parts.size > 6) parts[6].toLongOrNull() ?: 0L else 0L
            val softirq = if (parts.size > 7) parts[7].toLongOrNull() ?: 0L else 0L
            val steal = if (parts.size > 8) parts[8].toLongOrNull() ?: 0L else 0L

            val total = user + nice + system + idle + iowait + irq + softirq + steal
            val idleTime = idle + iowait

            if (lastProcStatTotal > 0L && total > lastProcStatTotal) {
                val deltaTotal = total - lastProcStatTotal
                val deltaIdle = idleTime - lastProcStatIdle
                val usage = ((deltaTotal - deltaIdle).toFloat() / deltaTotal.toFloat() * 100f).coerceIn(0f, 100f)
                lastProcStatTotal = total
                lastProcStatIdle = idleTime
                Pair(usage, false)
            } else {
                lastProcStatTotal = total
                lastProcStatIdle = idleTime
                Pair(0f, false)
            }
        } catch (_: Throwable) {
            Pair(null, true)
        }
    }

    private fun readCpuFrequencies(): Triple<Long?, Long?, Long?> {
        val curFreq = readLongFromFile("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")
            ?: readLongFromFile("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_cur_freq")
            ?: readMhzFromCpuinfo()

        val minFreq = readLongFromFile("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_min_freq")
        val maxFreq = readLongFromFile("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")

        return Triple(curFreq, minFreq, maxFreq)
    }

    private fun readLongFromFile(path: String): Long? {
        return runCatching {
            val f = File(path)
            if (f.exists() && f.canRead()) {
                f.readText().trim().toLongOrNull()
            } else null
        }.getOrNull()
    }

    private fun readMhzFromCpuinfo(): Long? {
        return runCatching {
            val f = File("/proc/cpuinfo")
            if (f.exists() && f.canRead()) {
                f.useLines { lines ->
                    for (line in lines) {
                        if (line.startsWith("cpu MHz", ignoreCase = true)) {
                            val parts = line.split(":")
                            if (parts.size > 1) {
                                val mhz = parts[1].trim().toDoubleOrNull()
                                if (mhz != null) return@useLines (mhz * 1000.0).toLong()
                            }
                        }
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun resolveProcessorName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val socMan = Build.SOC_MANUFACTURER
            val socMod = Build.SOC_MODEL
            if (socMan.isNotBlank() && socMan != Build.UNKNOWN && socMod.isNotBlank() && socMod != Build.UNKNOWN) {
                return "$socMan $socMod"
            } else if (socMod.isNotBlank() && socMod != Build.UNKNOWN) {
                return socMod
            }
        }
        val fromCpuInfo = runCatching {
            val f = File("/proc/cpuinfo")
            if (f.exists() && f.canRead()) {
                var model: String? = null
                f.useLines { lines ->
                    for (line in lines) {
                        if (line.startsWith("Hardware", ignoreCase = true) || line.startsWith("model name", ignoreCase = true)) {
                            val parts = line.split(":")
                            if (parts.size > 1 && parts[1].isNotBlank()) {
                                model = parts[1].trim()
                                return@useLines
                            }
                        }
                    }
                }
                model
            } else null
        }.getOrNull()

        if (!fromCpuInfo.isNullOrBlank() && fromCpuInfo != "unknown") {
            return fromCpuInfo
        }

        val hw = Build.HARDWARE
        if (hw.isNotBlank() && hw != Build.UNKNOWN) {
            return hw
        }

        return "Standard ARM/x86 Processor"
    }

    private fun readProcMeminfo(): Map<String, Long> {
        return runCatching {
            val f = File("/proc/meminfo")
            if (!f.exists() || !f.canRead()) return emptyMap()
            val map = mutableMapOf<String, Long>()
            f.useLines { lines ->
                for (line in lines) {
                    val parts = line.split(":")
                    if (parts.size == 2) {
                        val key = parts[0].trim()
                        val valueStr = parts[1].trim().split("\\s+".toRegex()).firstOrNull()
                        val kb = valueStr?.toLongOrNull()
                        if (kb != null) {
                            map[key] = kb * 1024L
                        }
                    }
                }
            }
            map
        }.getOrDefault(emptyMap())
    }
}
