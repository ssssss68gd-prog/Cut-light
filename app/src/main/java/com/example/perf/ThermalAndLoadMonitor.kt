package com.example.perf

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PerformanceTier {
    NORMAL,
    WARM,
    CRITICAL
}

data class ThermalSignals(
    val thermalStatus: Int? = null,
    val thermalHeadroom: Float? = null,
    val lowMemory: Boolean = false,
    val availMemoryRatio: Float? = null,
    val trimLevel: Int? = null
)

data class ThermalScalingPolicy(
    val tier: PerformanceTier,
    val photoPreviewMaxPx: Int,
    val photoScrubMaxPx: Int,
    val pausePhotoHeavyEffects: Boolean,
    val videoPlayerRebuildDebounceMs: Long,
    val pauseVideoPreviewEnhance: Boolean,
    val pauseVideoPreviewColor: Boolean,
    val maxExportResolution: ExportResolution,
    val maxExportFps: ExportFps,
    val noticeTitle: String?,
    val noticeMessage: String?
)

data class ThermalSnapshot(
    val policy: ThermalScalingPolicy = ThermalPolicy.NORMAL_POLICY,
    val statusDetail: String = "Nominal"
)

object ThermalPolicy {
    // Matches PowerManager.THERMAL_STATUS_* constants so pure JVM unit tests need no Android framework stubs.
    const val THERMAL_STATUS_MODERATE = 2
    const val THERMAL_STATUS_SEVERE = 3
    const val TRIM_MEMORY_RUNNING_LOW = 10
    const val TRIM_MEMORY_RUNNING_CRITICAL = 15

    val NORMAL_POLICY = ThermalScalingPolicy(
        tier = PerformanceTier.NORMAL,
        photoPreviewMaxPx = 1080,
        photoScrubMaxPx = 640,
        pausePhotoHeavyEffects = false,
        videoPlayerRebuildDebounceMs = 140L,
        pauseVideoPreviewEnhance = false,
        pauseVideoPreviewColor = false,
        maxExportResolution = ExportResolution.P2160,
        maxExportFps = ExportFps.FPS_60,
        noticeTitle = null,
        noticeMessage = null
    )

    val WARM_POLICY = ThermalScalingPolicy(
        tier = PerformanceTier.WARM,
        photoPreviewMaxPx = 720,
        photoScrubMaxPx = 480,
        pausePhotoHeavyEffects = false,
        videoPlayerRebuildDebounceMs = 220L,
        pauseVideoPreviewEnhance = true,
        pauseVideoPreviewColor = false,
        maxExportResolution = ExportResolution.P1080,
        maxExportFps = ExportFps.FPS_30,
        noticeTitle = "Thermal Saver Active",
        noticeMessage = "Device is warm — scaled preview to 720p, paused live sharpen/denoise shaders, and capped export at 1080p 30fps. Your edits stay intact."
    )

    val CRITICAL_POLICY = ThermalScalingPolicy(
        tier = PerformanceTier.CRITICAL,
        photoPreviewMaxPx = 480,
        photoScrubMaxPx = 480,
        pausePhotoHeavyEffects = true,
        videoPlayerRebuildDebounceMs = 280L,
        pauseVideoPreviewEnhance = true,
        pauseVideoPreviewColor = true,
        maxExportResolution = ExportResolution.P720,
        maxExportFps = ExportFps.FPS_30,
        noticeTitle = "Cooling & Memory Protection",
        noticeMessage = "High heat or memory load — scaled preview to 480p, paused heavy live effects, and capped export at 720p 30fps to prevent crashes."
    )

    fun evaluate(signals: ThermalSignals): ThermalScalingPolicy {
        val validHeadroom = signals.thermalHeadroom
            ?.takeIf { !it.isNaN() && !it.isInfinite() && it > 0f }

        val isCritical = signals.lowMemory ||
            (signals.thermalStatus != null && signals.thermalStatus >= THERMAL_STATUS_SEVERE) ||
            (validHeadroom != null && validHeadroom >= 1.0f) ||
            (signals.availMemoryRatio != null && signals.availMemoryRatio <= 0.10f) ||
            (signals.trimLevel != null && signals.trimLevel >= TRIM_MEMORY_RUNNING_CRITICAL)

        if (isCritical) return CRITICAL_POLICY

        val isWarm = (signals.thermalStatus != null && signals.thermalStatus >= THERMAL_STATUS_MODERATE) ||
            (validHeadroom != null && validHeadroom >= 0.88f) ||
            (signals.availMemoryRatio != null && signals.availMemoryRatio <= 0.18f) ||
            (signals.trimLevel != null && signals.trimLevel >= TRIM_MEMORY_RUNNING_LOW)

        return if (isWarm) WARM_POLICY else NORMAL_POLICY
    }

    fun clampResolution(
        requested: ExportResolution,
        maxAllowed: ExportResolution
    ): ExportResolution {
        return if (requested.heightPx > maxAllowed.heightPx) maxAllowed else requested
    }

    fun clampFps(
        requested: ExportFps,
        maxAllowed: ExportFps
    ): ExportFps {
        return if (requested.fps > maxAllowed.fps) maxAllowed else requested
    }
}

class ThermalAndLoadMonitor private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var pollingJob: Job? = null

    private var lastThermalStatus: Int? = null
    private var lastHeadroom: Float? = null
    private var lastHeadroomReadElapsedMs: Long = 0L
    private var lastTrimLevel: Int? = null

    private val _snapshot = MutableStateFlow(ThermalSnapshot())
    val snapshot: StateFlow<ThermalSnapshot> = _snapshot.asStateFlow()

    private val thermalStatusListener: Any? = run {
        val pm = powerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
            PowerManager.OnThermalStatusChangedListener { status ->
                lastThermalStatus = status
                recomputeLocked(readHeadroom = false)
            }.also { listener ->
                runCatching { pm.addThermalStatusListener(listener) }
                lastThermalStatus = runCatching { pm.currentThermalStatus }.getOrNull()
            }
        } else {
            null
        }
    }

    private val componentCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            lastTrimLevel = when {
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> level
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> level
                level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> null
                else -> lastTrimLevel
            }
            recomputeLocked(readHeadroom = false)
        }

        override fun onConfigurationChanged(newConfig: Configuration) = Unit

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() {
            lastTrimLevel = ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            recomputeLocked(readHeadroom = false)
        }
    }

    init {
        appContext.registerComponentCallbacks(componentCallbacks)
        recomputeLocked(readHeadroom = true)
    }

    fun setForegroundActive(active: Boolean) {
        if (active) {
            if (pollingJob?.isActive == true) return
            recomputeLocked(readHeadroom = true)
            pollingJob = scope.launch {
                while (isActive) {
                    delay(POLL_INTERVAL_MS)
                    recomputeLocked(readHeadroom = true)
                }
            }
        } else {
            pollingJob?.cancel()
            pollingJob = null
        }
    }

    fun refreshNow() {
        recomputeLocked(readHeadroom = true)
    }

    private fun recomputeLocked(readHeadroom: Boolean) {
        val pm = powerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null && lastThermalStatus == null) {
            lastThermalStatus = runCatching { pm.currentThermalStatus }.getOrNull()
        }

        if (readHeadroom && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pm != null) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastHeadroomReadElapsedMs >= HEADROOM_MIN_INTERVAL_MS || lastHeadroomReadElapsedMs == 0L) {
                lastHeadroomReadElapsedMs = now
                val sampled = runCatching { pm.getThermalHeadroom(30) }.getOrNull()
                if (sampled != null && !sampled.isNaN() && !sampled.isInfinite() && sampled > 0f) {
                    lastHeadroom = sampled
                }
            }
        }

        val memInfo = ActivityManager.MemoryInfo()
        val hasMem = runCatching {
            activityManager?.getMemoryInfo(memInfo)
            true
        }.getOrDefault(false)

        val availRatio = if (hasMem && memInfo.totalMem > 0L) {
            memInfo.availMem.toFloat() / memInfo.totalMem.toFloat()
        } else {
            null
        }
        val isLowMem = hasMem && memInfo.lowMemory

        // Recover gracefully from an older trim signal once free memory recovers cleanly.
        if (!isLowMem && availRatio != null && availRatio > 0.25f) {
            lastTrimLevel = null
        }

        val signals = ThermalSignals(
            thermalStatus = lastThermalStatus,
            thermalHeadroom = lastHeadroom,
            lowMemory = isLowMem,
            availMemoryRatio = availRatio,
            trimLevel = lastTrimLevel
        )
        val policy = ThermalPolicy.evaluate(signals)
        val detail = when (policy.tier) {
            PerformanceTier.NORMAL -> "Nominal"
            PerformanceTier.WARM -> "Warm / Moderate load"
            PerformanceTier.CRITICAL -> "High heat / Low memory"
        }
        _snapshot.value = ThermalSnapshot(policy = policy, statusDetail = detail)
    }

    fun release() {
        pollingJob?.cancel()
        pollingJob = null
        runCatching { appContext.unregisterComponentCallbacks(componentCallbacks) }
        val pm = powerManager
        val listener = thermalStatusListener
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null && listener != null) {
            runCatching {
                pm.removeThermalStatusListener(
                    listener as PowerManager.OnThermalStatusChangedListener
                )
            }
        }
    }

    companion object {
        private const val HEADROOM_MIN_INTERVAL_MS = 10_500L
        private const val POLL_INTERVAL_MS = 12_000L

        @Volatile
        private var INSTANCE: ThermalAndLoadMonitor? = null

        fun getInstance(context: Context): ThermalAndLoadMonitor {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ThermalAndLoadMonitor(context).also { INSTANCE = it }
            }
        }
    }
}
