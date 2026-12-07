package org.opensanum.app.feature.documents

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.opensanum.app.OpenSanumContainer
import org.opensanum.app.R
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.components.OpenSanumHairlineDivider
import org.opensanum.designsystem.components.SegmentedPillTabBar
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.anatomy.AnatomicalNode
import org.opensanum.domain.anatomy.AnatomicalNodeKind
import org.opensanum.domain.anatomy.AnatomicalVisualTone
import org.opensanum.domain.anatomy.ClinicalEpisode
import org.opensanum.domain.anatomy.ClinicalEpisodeStatus
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.anatomy.RegionVisualState
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.ThemeMode
import org.opensanum.domain.documents.HealthDocument

/**
 * Accessible, zero-3D alternative view providing instant hierarchical anatomical navigation,
 * clinical episode tracking, and chronological file browsing.
 */
@Composable
internal fun FastAtlasIndexView(
    container: OpenSanumContainer,
    documents: List<HealthDocument>,
    visualStates: Map<Pair<AnatomicalNodeId, Laterality>, RegionVisualState>,
    episodes: List<ClinicalEpisode>,
    onSelectRegion: (AnatomicalNodeId, Laterality) -> Unit,
    onOpenDocument: (HealthDocument) -> Unit,
    onEditClassification: (HealthDocument) -> Unit,
    onStateChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val isDark = when (container.preferences.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    var subTab by remember { mutableIntStateOf(0) }
    var expandedRoots by remember { mutableStateOf<Set<AnatomicalNodeId>>(emptySet()) }
    val roots = remember { DefaultAnatomicalTaxonomy.rootNodes() }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SegmentedPillTabBar(
            labels = listOf(
                stringResource(R.string.atlas_index_by_anatomy),
                stringResource(R.string.atlas_index_by_episodes),
                stringResource(R.string.atlas_index_all_files),
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
        )

        when (subTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(roots, key = { it.id.value }) { root ->
                        val targets = remember(root.id) { collectSelectableTargets(root) }
                        val hasChildren = targets.size > 1 || (targets.size == 1 && targets.first().first.id != root.id)
                        val isExpanded = root.id in expandedRoots

                        val zoneStats = targets.mapNotNull { (n, l) -> visualStates[n.id to l] }
                        val rootStat = visualStates[root.id to DefaultAnatomicalTaxonomy.normalizeLaterality(root.id, Laterality.NOT_APPLICABLE)]
                        val allStats = if (rootStat != null) zoneStats + rootStat else zoneStats
                        val zoneDocs = allStats.sumOf { it.documentCount }
                        val zoneActiveEps = allStats.sumOf { it.activeEpisodeCount }
                        val zoneTone = allStats.maxByOrNull { tonePriority(it.tone) }?.tone ?: AnatomicalVisualTone.NEUTRAL
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (isExpanded) 180f else 0f,
                            label = "zone_chevron",
                        )

                        OpenSanumGroupedCard {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (!hasChildren) {
                                                val lat = DefaultAnatomicalTaxonomy.normalizeLaterality(root.id, Laterality.NOT_APPLICABLE)
                                                onSelectRegion(root.id, lat)
                                            } else {
                                                expandedRoots = if (isExpanded) expandedRoots - root.id else expandedRoots + root.id
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(visualToneColor(zoneTone, isDark)),
                                    )
                                    Text(
                                        text = stringResource(anatomyLabelRes(root.labelKey)),
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (zoneDocs > 0 || zoneActiveEps > 0) {
                                        Text(
                                            text = if (zoneActiveEps > 0) "$zoneDocs · ${zoneActiveEps}!" else "$zoneDocs",
                                            style = MaterialTheme.typography.labelMedium.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (hasChildren) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                if (hasChildren) rotationZ = chevronRotation
                                            },
                                    )
                                }

                                if (hasChildren) {
                                    AnimatedVisibility(
                                        visible = isExpanded,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut(),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            OpenSanumHairlineDivider(insetStart = 14.dp)
                                            targets.forEachIndexed { idx, (node, lat) ->
                                                val vs = visualStates[node.id to lat]
                                                val tone = vs?.tone ?: AnatomicalVisualTone.NEUTRAL
                                                val docCount = vs?.documentCount ?: 0
                                                val activeEps = vs?.activeEpisodeCount ?: 0
                                                val label = stringResource(anatomyLabelRes(node.labelKey)) +
                                                    if (lat != Laterality.NOT_APPLICABLE) " · ${stringResource(lateralityLabelRes(lat))}" else ""

                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { onSelectRegion(node.id, lat) }
                                                        .padding(start = 24.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(visualToneColor(tone, isDark)),
                                                    )
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (docCount > 0 || activeEps > 0) {
                                                        Text(
                                                            text = if (activeEps > 0) "$docCount · ${activeEps}!" else "$docCount",
                                                            style = MaterialTheme.typography.labelMedium.mono(),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    Icon(
                                                        imageVector = Icons.Rounded.ChevronRight,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                if (idx < targets.lastIndex) {
                                                    OpenSanumHairlineDivider(insetStart = 42.dp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (episodes.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.atlas_no_docs_region),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(episodes, key = { it.id.value }) { ep ->
                            val node = DefaultAnatomicalTaxonomy.get(ep.primaryNodeId)
                            val isResolved = ep.status == ClinicalEpisodeStatus.RESOLVED || ep.status == ClinicalEpisodeStatus.ARCHIVED
                            OpenSanumGroupedCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectRegion(ep.primaryNodeId, ep.laterality) }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(ep.title, style = MaterialTheme.typography.titleSmall)
                                        val regionText = node?.let { stringResource(anatomyLabelRes(it.labelKey)) }.orEmpty()
                                        val statusText = stringResource(episodeStatusLabelRes(ep.status))
                                        Text(
                                            text = "$regionText · $statusText",
                                            style = MaterialTheme.typography.labelSmall.mono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                val now = System.currentTimeMillis()
                                                val next = if (isResolved) {
                                                    ep.copy(status = ClinicalEpisodeStatus.ACTIVE, resolvedDateMillis = null, updatedAt = now)
                                                } else {
                                                    ep.copy(status = ClinicalEpisodeStatus.RESOLVED, resolvedDateMillis = now, updatedAt = now)
                                                }
                                                container.anatomyRepo.upsertEpisode(next)
                                                onStateChanged()
                                            }
                                        },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(
                                                if (isResolved) R.string.episode_reopen else R.string.episode_mark_resolved,
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(documents, key = { it.id.value }) { doc ->
                        RegionDocumentCard(
                            container = container,
                            document = doc,
                            onOpen = { onOpenDocument(doc) },
                            onEditClassification = { onEditClassification(doc) },
                        )
                    }
                }
            }
        }
    }
}

private fun collectSelectableTargets(root: AnatomicalNode): List<Pair<AnatomicalNode, Laterality>> {
    val result = mutableListOf<Pair<AnatomicalNode, Laterality>>()
    fun addNode(node: AnatomicalNode) {
        if (DefaultAnatomicalTaxonomy.isPaired(node.id)) {
            result += node to Laterality.RIGHT
            result += node to Laterality.LEFT
        } else {
            result += node to DefaultAnatomicalTaxonomy.normalizeLaterality(node.id, Laterality.NOT_APPLICABLE)
        }
    }
    val children = DefaultAnatomicalTaxonomy.childrenOf(root.id)
    if (children.isEmpty()) {
        addNode(root)
        return result
    }
    for (child in children) {
        val grandChildren = DefaultAnatomicalTaxonomy.childrenOf(child.id)
        if (child.kind == AnatomicalNodeKind.SYSTEM && grandChildren.isNotEmpty()) {
            for (gc in grandChildren) addNode(gc)
        } else {
            addNode(child)
        }
    }
    return result
}

private fun tonePriority(tone: AnatomicalVisualTone): Int = when (tone) {
    AnatomicalVisualTone.ACTIVE_INJURY_SEVERE -> 4
    AnatomicalVisualTone.ACTIVE_DISEASE -> 3
    AnatomicalVisualTone.ACTIVE_DISCOMFORT -> 2
    AnatomicalVisualTone.DOCUMENTED_HEALTHY -> 1
    AnatomicalVisualTone.NEUTRAL -> 0
}
