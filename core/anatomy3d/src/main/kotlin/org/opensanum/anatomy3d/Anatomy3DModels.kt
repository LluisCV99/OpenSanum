package org.opensanum.anatomy3d

import org.opensanum.domain.anatomy.AnatomicalLayer
import org.opensanum.domain.anatomy.RegionVisualState
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.health.BiologicalSex

enum class RenderQualityTier {
    AUTO,
    HIGH,
    MEDIUM,
    LOW,
}

enum class ResolvedQualityTier {
    HIGH,
    MEDIUM,
    LOW,
}

data class ProjectedRegionBadge(
    val nodeId: AnatomicalNodeId,
    val laterality: Laterality,
    val screenX: Float,
    val screenY: Float,
    val visualState: RegionVisualState,
)

data class AnatomicalSceneState(
    val sex: BiologicalSex,
    val activeLayer: AnatomicalLayer,
    val selectedTarget: Pair<AnatomicalNodeId, Laterality>?,
    val visualStates: Map<Pair<AnatomicalNodeId, Laterality>, RegionVisualState>,
    val isDarkTheme: Boolean,
    val qualityTier: RenderQualityTier,
    val reducedMotion: Boolean,
    val aiGpuBusy: Boolean,
)
