package org.opensanum.anatomy3d

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings

internal object GpuResourceArbiter {

    fun resolveQualityTier(context: Context, requested: RenderQualityTier): ResolvedQualityTier {
        return when (requested) {
            RenderQualityTier.HIGH -> ResolvedQualityTier.HIGH
            RenderQualityTier.MEDIUM -> ResolvedQualityTier.MEDIUM
            RenderQualityTier.LOW -> ResolvedQualityTier.LOW
            RenderQualityTier.AUTO -> {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val info = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(info)
                val totalGb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
                when {
                    totalGb >= 8.0 -> ResolvedQualityTier.HIGH
                    totalGb >= 5.0 -> ResolvedQualityTier.MEDIUM
                    else -> ResolvedQualityTier.LOW
                }
            }
        }
    }

    fun isSystemReducedMotion(context: Context): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        return scale <= 0.05f
    }

    fun resolutionScaleFor(tier: ResolvedQualityTier): Float = when (tier) {
        ResolvedQualityTier.HIGH -> 0.85f
        ResolvedQualityTier.MEDIUM -> 0.75f
        ResolvedQualityTier.LOW -> 0.65f
    }

    fun useLod0(tier: ResolvedQualityTier): Boolean = tier == ResolvedQualityTier.HIGH
}
