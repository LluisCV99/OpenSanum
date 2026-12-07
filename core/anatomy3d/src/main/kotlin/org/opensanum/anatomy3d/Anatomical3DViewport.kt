package org.opensanum.anatomy3d

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt
import org.opensanum.designsystem.theme.OpenSanumTheme
import org.opensanum.designsystem.theme.mono
import org.opensanum.domain.anatomy.AnatomicalTaxonomy
import org.opensanum.domain.anatomy.AnatomicalVisualTone
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId

@Composable
fun Anatomical3DViewport(
    state: AnatomicalSceneState,
    anteriorLabel: String,
    posteriorLabel: String,
    rightShortLabel: String,
    leftShortLabel: String,
    resetCameraDescription: String,
    flipOrientationDescription: String,
    onSelectRegion: (AnatomicalNodeId, Laterality) -> Unit,
    onResetSelection: () -> Unit,
    modifier: Modifier = Modifier,
    taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    val effectiveReducedMotion = remember(state.reducedMotion) {
        state.reducedMotion || GpuResourceArbiter.isSystemReducedMotion(context)
    }

    val cameraController = remember { OrbitalCameraController() }
    var rendererRef by remember { mutableStateOf<FilamentAnatomyRenderer?>(null) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var pausedSnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var badges by remember { mutableStateOf<List<ProjectedRegionBadge>>(emptyList()) }
    var facing by remember { mutableStateOf(FacingOrientation.ANTERIOR) }

    // Capture a lightweight snapshot when AI GPU is busy so the 3D engine yields VRAM cleanly
    LaunchedEffect(state.aiGpuBusy) {
        if (state.aiGpuBusy) {
            pausedSnapshot = runCatching { textureViewRef?.bitmap }.getOrNull()
        } else {
            pausedSnapshot = null
            rendererRef?.requestRender()
        }
    }

    // Focus camera smoothly whenever selectedTarget changes
    LaunchedEffect(state.selectedTarget, effectiveReducedMotion) {
        val target = state.selectedTarget
        if (target != null) {
            val node = taxonomy.get(target.first)
            if (node != null) {
                cameraController.focusOn(node, target.second, reducedMotion = effectiveReducedMotion)
            }
        } else {
            cameraController.resetToOverview(reducedMotion = effectiveReducedMotion)
        }
        facing = cameraController.facingOrientation()
        rendererRef?.requestRender()
    }

    LaunchedEffect(state) {
        rendererRef?.updateState(state)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> rendererRef?.requestRender()
                Lifecycle.Event.ON_PAUSE -> {
                    pausedSnapshot = runCatching { textureViewRef?.bitmap }.getOrNull()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            rendererRef?.destroy()
            rendererRef = null
        }
    }

    val backdropColors = if (state.isDarkTheme) {
        listOf(Color(0xFF1A2226), Color(0xFF0E1215), Color(0xFF07090A))
    } else {
        listOf(Color(0xFFFFFFFF), Color(0xFFF2EFE9), Color(0xFFE6E2D8))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.radialGradient(colors = backdropColors))
            .semantics { contentDescription = "Interactive 3D anatomical atlas" },
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    textureViewRef = tv
                    val r = FilamentAnatomyRenderer(
                        context = ctx,
                        textureView = tv,
                        cameraController = cameraController,
                        taxonomy = taxonomy,
                        onBadgesUpdated = { nextBadges ->
                            badges = nextBadges
                            facing = cameraController.facingOrientation()
                        },
                    )
                    rendererRef = r
                    r.updateState(state)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        cameraController.orbit(
                            deltaYawDeg = -pan.x * 0.28f,
                            deltaPitchDeg = pan.y * 0.22f,
                        )
                        if (zoom != 1f) {
                            cameraController.zoom(zoom)
                        }
                        facing = cameraController.facingOrientation()
                        rendererRef?.requestRender()
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            rendererRef?.pickAt(offset.x, offset.y) { picked ->
                                if (picked != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectRegion(picked.first, picked.second)
                                }
                            }
                        },
                    )
                },
        )

        // Snapshot overlay when paused for MedGemma GPU inference
        val snap = pausedSnapshot
        if (state.aiGpuBusy && snap != null) {
            Image(
                bitmap = snap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Projected 3D -> 2D Compose badges for documented / active regions
        val halfPillPx = with(density) { 14.dp.toPx() }
        for (badge in badges) {
            val tint = badgeColorForTone(badge.visualState.tone, state.isDarkTheme)
            val countText = badge.visualState.documentCount.takeIf { it > 0 }?.toString()
                ?: if (badge.visualState.activeEpisodeCount > 0 || badge.visualState.symptomSeverity != null) "!" else ""
            if (countText.isEmpty()) continue

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, tint),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (badge.screenX - halfPillPx).roundToInt(),
                            (badge.screenY - halfPillPx).roundToInt(),
                        )
                    }
                    .clip(CircleShape)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectRegion(badge.nodeId, badge.laterality)
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(tint),
                    )
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelSmall.mono().copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Top anatomical orientation compass (keeps D/E unmistakable in Anterior & Posterior)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp),
        ) {
            val leftScreenLabel = if (facing == FacingOrientation.ANTERIOR) rightShortLabel else leftShortLabel
            val rightScreenLabel = if (facing == FacingOrientation.ANTERIOR) leftShortLabel else rightShortLabel
            val faceName = if (facing == FacingOrientation.ANTERIOR) anteriorLabel else posteriorLabel
            Text(
                text = "$leftScreenLabel  ·  $faceName  ·  $rightScreenLabel",
                style = MaterialTheme.typography.labelSmall.mono(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        // Top-end camera controls (flip Anterior/Posterior + Reset camera, clear of bottom FAB)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                border = BorderStroke(0.75.dp, OpenSanumTheme.colors.subtleBorder),
            ) {
                Column {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            cameraController.toggleAnteriorPosterior(reducedMotion = effectiveReducedMotion)
                            facing = cameraController.facingOrientation()
                            rendererRef?.requestRender()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FlipCameraAndroid,
                            contentDescription = flipOrientationDescription,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onResetSelection()
                            cameraController.resetToOverview(reducedMotion = effectiveReducedMotion)
                            facing = cameraController.facingOrientation()
                            rendererRef?.requestRender()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = resetCameraDescription,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun badgeColorForTone(tone: AnatomicalVisualTone, isDark: Boolean): Color = when (tone) {
    AnatomicalVisualTone.ACTIVE_INJURY_SEVERE -> Color(0xFFDC4545)
    AnatomicalVisualTone.ACTIVE_DISEASE -> Color(0xFFD9784C)
    AnatomicalVisualTone.ACTIVE_DISCOMFORT -> Color(0xFFE3B53D)
    AnatomicalVisualTone.DOCUMENTED_HEALTHY -> if (isDark) Color(0xFF68C7B0) else Color(0xFF0F5C4E)
    AnatomicalVisualTone.NEUTRAL -> if (isDark) Color(0xFF8D9491) else Color(0xFF5E6663)
}
