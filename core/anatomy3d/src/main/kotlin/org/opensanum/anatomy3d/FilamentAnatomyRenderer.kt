package org.opensanum.anatomy3d

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import org.opensanum.domain.anatomy.AnatomicalLayer
import org.opensanum.domain.anatomy.AnatomicalTaxonomy
import org.opensanum.domain.anatomy.AnatomicalVisualTone
import org.opensanum.domain.anatomy.DefaultAnatomicalTaxonomy
import org.opensanum.domain.anatomy.Laterality
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.health.BiologicalSex

internal class FilamentAnatomyRenderer(
    private val context: Context,
    private val textureView: TextureView,
    val cameraController: OrbitalCameraController,
    private val taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
    private val onBadgesUpdated: (List<ProjectedRegionBadge>) -> Unit,
) {
    companion object {
        @Volatile
        private var filamentInitialized = false

        private fun ensureFilamentInit() {
            if (!filamentInitialized) {
                synchronized(this) {
                    if (!filamentInitialized) {
                        Utils.init()
                        filamentInitialized = true
                    }
                }
            }
        }
    }

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var keyLightEntity: Int = 0
    private var rimLightEntity: Int = 0
    private var indirectLight: IndirectLight? = null
    private var swapChain: SwapChain? = null
    private var uiHelper: UiHelper? = null

    private var materialProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null

    private var shellAsset: FilamentAsset? = null
    private var ghostAsset: FilamentAsset? = null
    private var organsAsset: FilamentAsset? = null
    private var stageAsset: FilamentAsset? = null
    private var loadedSex: BiologicalSex? = null
    private var loadedLod0: Boolean? = null

    private val shellNodeToEntity = mutableMapOf<String, Int>()
    private val organNodeToEntity = mutableMapOf<String, Int>()
    private val shellEntityToName = mutableMapOf<Int, String>()
    private val organEntityToName = mutableMapOf<Int, String>()
    private val meshNameToTarget = buildMeshLookup()

    private var latestState: AnatomicalSceneState? = null
    private var resolvedTier: ResolvedQualityTier = ResolvedQualityTier.HIGH
    private var viewportWidth: Int = 1
    private var viewportHeight: Int = 1
    private var lastFrameNanos: Long = 0L
    private var frameScheduled: Boolean = false
    private var dirty: Boolean = true
    private var destroyed: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val choreographer = Choreographer.getInstance()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (destroyed || latestState?.aiGpuBusy == true) return

            val dt = if (lastFrameNanos == 0L) 0.016f else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f)
            lastFrameNanos = frameTimeNanos

            val animating = cameraController.step(dt)
            if (animating || dirty) {
                dirty = false
                applyCameraPose()
                renderFrame(frameTimeNanos)
                emitProjectedBadges()
            }

            if (animating) {
                scheduleNextFrame()
            } else {
                lastFrameNanos = 0L
            }
        }
    }

    init {
        ensureFilamentInit()
        initEngine()
    }

    private fun initEngine() {
        val eng = Engine.create()
        engine = eng
        val rend = eng.createRenderer()
        rend.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
        renderer = rend
        val scn = eng.createScene()
        scene = scn
        val v = eng.createView()
        v.blendMode = View.BlendMode.TRANSLUCENT
        view = v

        cameraEntity = EntityManager.get().create()
        val cam = eng.createCamera(cameraEntity)
        camera = cam
        v.scene = scn
        v.camera = cam

        // Studio indirect light (3-band spherical harmonics, 27 floats)
        val irradiance = floatArrayOf(
            0.72f, 0.74f, 0.76f,
            0.06f, 0.06f, 0.07f,
            0.14f, 0.14f, 0.13f,
            0.00f, 0.00f, 0.00f,
            0.02f, 0.02f, 0.02f,
            0.00f, 0.00f, 0.00f,
            -0.02f, -0.02f, -0.02f,
            0.00f, 0.00f, 0.00f,
            0.01f, 0.01f, 0.01f,
        )
        indirectLight = IndirectLight.Builder()
            .irradiance(3, irradiance)
            .intensity(20_000f)
            .build(eng)
        scn.indirectLight = indirectLight

        // Key light (soft front-top)
        keyLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.99f, 0.97f)
            .intensity(44_000f)
            .direction(-0.42f, -0.55f, -0.72f)
            .castShadows(false)
            .build(eng, keyLightEntity)
        scn.addEntity(keyLightEntity)

        // Subtle rim light (back-left silhouette separation)
        rimLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.78f, 0.88f, 0.94f)
            .intensity(24_000f)
            .direction(0.58f, -0.15f, 0.80f)
            .castShadows(false)
            .build(eng, rimLightEntity)
        scn.addEntity(rimLightEntity)

        val mp = UbershaderProvider(eng)
        materialProvider = mp
        assetLoader = AssetLoader(eng, mp, EntityManager.get())
        resourceLoader = ResourceLoader(eng)

        loadStudioStage()

        val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        helper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                val e = engine ?: return
                swapChain?.let { e.destroySwapChain(it) }
                swapChain = e.createSwapChain(surface)
                requestRender()
            }

            override fun onDetachedFromSurface() {
                val e = engine ?: return
                swapChain?.let {
                    e.destroySwapChain(it)
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                viewportWidth = width.coerceAtLeast(1)
                viewportHeight = height.coerceAtLeast(1)
                applyViewportAndResolution()
                val aspect = viewportWidth.toDouble() / viewportHeight.toDouble()
                camera?.setProjection(OrbitalCameraController.FOV_DEG.toDouble(), aspect, 0.05, 20.0, Camera.Fov.VERTICAL)
                requestRender()
            }
        }
        helper.isOpaque = false
        textureView.isOpaque = false
        helper.attachTo(textureView)
        uiHelper = helper
    }

    fun updateState(state: AnatomicalSceneState) {
        if (destroyed) return
        val prevTheme = latestState?.isDarkTheme
        val prevTier = latestState?.qualityTier
        latestState = state

        resolvedTier = GpuResourceArbiter.resolveQualityTier(context, state.qualityTier)
        if (prevTier != state.qualityTier) {
            applyQualitySettings()
        }
        if (prevTheme != state.isDarkTheme) {
            updateBackground(state.isDarkTheme)
        }

        val wantLod0 = GpuResourceArbiter.useLod0(resolvedTier)
        if (loadedSex != state.sex || loadedLod0 != wantLod0) {
            loadBodyShell(state.sex, wantLod0)
        }

        // Lazy load internal organs only when needed
        val inOrganMode = state.activeLayer == AnatomicalLayer.INTERNAL_ORGANS ||
            state.selectedTarget?.first?.let { taxonomy.get(it)?.layer == AnatomicalLayer.INTERNAL_ORGANS } == true
        if (inOrganMode && organsAsset == null) {
            loadInternalOrgans(wantLod0)
        }
        scene?.let { scn ->
            if (inOrganMode) {
                shellAsset?.let { scn.removeEntities(it.entities) }
                ghostAsset?.let { scn.addEntities(it.entities) }
                organsAsset?.let { scn.addEntities(it.entities) }
            } else {
                ghostAsset?.let { scn.removeEntities(it.entities) }
                organsAsset?.let { scn.removeEntities(it.entities) }
                shellAsset?.let { scn.addEntities(it.entities) }
            }
        }

        applyDynamicMaterials(state)
        requestRender()
    }

    fun requestRender() {
        if (destroyed || latestState?.aiGpuBusy == true) return
        dirty = true
        scheduleNextFrame()
    }

    fun pickAt(touchX: Float, touchY: Float, onResult: (Pair<AnatomicalNodeId, Laterality>?) -> Unit) {
        val v = view ?: run {
            onResult(null)
            return
        }
        if (viewportWidth <= 1 || viewportHeight <= 1) {
            onResult(null)
            return
        }
        val vx = touchX.toInt().coerceIn(0, viewportWidth - 1)
        val vy = (viewportHeight - touchY).toInt().coerceIn(0, viewportHeight - 1)

        v.pick(vx, vy, mainHandler) { result ->
            val entity = result.renderable
            val inOrganMode = latestState?.let { st ->
                st.activeLayer == AnatomicalLayer.INTERNAL_ORGANS ||
                    st.selectedTarget?.first?.let { taxonomy.get(it)?.layer == AnatomicalLayer.INTERNAL_ORGANS } == true
            } == true
            val name = if (entity != 0) {
                if (inOrganMode) {
                    resolvePickedMeshName(entity, organEntityToName, organsAsset)
                } else {
                    resolvePickedMeshName(entity, shellEntityToName, shellAsset)
                }
            } else {
                null
            }
            val target = name?.let { meshNameToTarget[it] } ?: findNearestProjectedTarget(touchX, touchY)
            onResult(target)
        }
        // On-demand renderer: trigger a frame immediately so Filament executes the pick callback
        requestRender()
    }

    private fun resolvePickedMeshName(
        entity: Int,
        entityMap: Map<Int, String>,
        asset: FilamentAsset?,
    ): String? {
        entityMap[entity]?.let { return it }
        asset?.getName(entity)?.let { return it }
        val tm = engine?.transformManager ?: return null
        var cur = entity
        repeat(4) {
            val inst = tm.getInstance(cur)
            if (inst == 0) return null
            val parent = tm.getParent(inst)
            if (parent == 0) return null
            entityMap[parent]?.let { return it }
            asset?.getName(parent)?.let { return it }
            cur = parent
        }
        return null
    }

    private fun findNearestProjectedTarget(touchX: Float, touchY: Float): Pair<AnatomicalNodeId, Laterality>? {
        val state = latestState
        val inOrganMode = state?.let { st ->
            st.activeLayer == AnatomicalLayer.INTERNAL_ORGANS ||
                st.selectedTarget?.first?.let { taxonomy.get(it)?.layer == AnatomicalLayer.INTERNAL_ORGANS } == true
        } == true
        val activeMeshNames = if (inOrganMode) organNodeToEntity.keys else shellNodeToEntity.keys
        val facing = cameraController.facingOrientation()
        val posteriorOnlyNodes = setOf("thoracic_spine", "lumbar_spine", "sacrum")
        val anteriorOnlyNodes = setOf("eyes", "oral_dental", "breast", "abdominal_wall", "chest_wall")

        val maxRadiusPx = 38f * context.resources.displayMetrics.density
        var best: Pair<AnatomicalNodeId, Laterality>? = null
        var bestDistSq = maxRadiusPx * maxRadiusPx

        for (node in taxonomy.allNodes()) {
            if (inOrganMode && node.layer != AnatomicalLayer.INTERNAL_ORGANS) continue
            if (!inOrganMode && node.layer == AnatomicalLayer.INTERNAL_ORGANS) continue
            if (node.layer == AnatomicalLayer.SYSTEMIC) continue
            if (!inOrganMode) {
                if (facing == FacingOrientation.ANTERIOR && node.id.value in posteriorOnlyNodes) continue
                if (facing == FacingOrientation.POSTERIOR && node.id.value in anteriorOnlyNodes) continue
            }
            val lats = if (taxonomy.isPaired(node.id)) listOf(Laterality.RIGHT, Laterality.LEFT) else listOf(Laterality.NOT_APPLICABLE)
            for (lat in lats) {
                val meshName = taxonomy.meshNodeName(node.id, lat)
                if (meshName !in activeMeshNames) continue
                val wx = when (lat) {
                    Laterality.RIGHT -> -kotlin.math.abs(node.cameraPreset.targetX)
                    Laterality.LEFT -> kotlin.math.abs(node.cameraPreset.targetX)
                    else -> node.cameraPreset.targetX
                }
                val screen = cameraController.projectWorldToScreen(
                    wx,
                    node.cameraPreset.targetY,
                    node.cameraPreset.targetZ,
                    viewportWidth.toFloat(),
                    viewportHeight.toFloat(),
                ) ?: continue
                val dx = touchX - screen.first
                val dy = touchY - screen.second
                val dSq = dx * dx + dy * dy
                if (dSq < bestDistSq) {
                    bestDistSq = dSq
                    best = node.id to lat
                }
            }
        }
        return best
    }

    private fun scheduleNextFrame() {
        if (frameScheduled || destroyed) return
        frameScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun applyCameraPose() {
        val cam = camera ?: return
        val pose = cameraController.current
        val eye = cameraController.eyePosition(pose)
        cam.lookAt(
            eye.x.toDouble(),
            eye.y.toDouble(),
            eye.z.toDouble(),
            pose.targetX.toDouble(),
            pose.targetY.toDouble(),
            pose.targetZ.toDouble(),
            0.0,
            1.0,
            0.0,
        )
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val r = renderer ?: return
        val sc = swapChain ?: return
        val v = view ?: return
        if (r.beginFrame(sc, frameTimeNanos)) {
            r.render(v)
            r.endFrame()
        }
    }

    private fun applyQualitySettings() {
        val v = view ?: return
        v.setMultiSampleAntiAliasingOptions(View.MultiSampleAntiAliasingOptions().apply { enabled = false })
        v.antiAliasing = when (resolvedTier) {
            ResolvedQualityTier.HIGH, ResolvedQualityTier.MEDIUM -> View.AntiAliasing.FXAA
            ResolvedQualityTier.LOW -> View.AntiAliasing.NONE
        }
        applyViewportAndResolution()
    }

    private fun applyViewportAndResolution() {
        val v = view ?: return
        v.viewport = Viewport(0, 0, viewportWidth, viewportHeight)
        val scale = GpuResourceArbiter.resolutionScaleFor(resolvedTier)
        v.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = scale < 0.99f
            minScale = scale
            maxScale = scale
            homogeneousScaling = true
        }
    }

    private fun updateBackground(isDark: Boolean) {
        val eng = engine ?: return
        val scn = scene ?: return
        scn.skybox = null
        val _unused = isDark || eng.isValid
    }

    private fun loadStudioStage() {
        val loader = assetLoader ?: return
        val resLoader = resourceLoader ?: return
        val scn = scene ?: return
        val asset = loadGlbAsset("anatomy/studio_stage.glb", loader, resLoader) ?: return
        stageAsset = asset
        scn.addEntities(asset.entities)
    }

    private fun loadBodyShell(sex: BiologicalSex, lod0: Boolean) {
        val loader = assetLoader ?: return
        val resLoader = resourceLoader ?: return
        val scn = scene ?: return

        shellAsset?.let { old ->
            scn.removeEntities(old.entities)
            loader.destroyAsset(old)
        }
        ghostAsset?.let { old ->
            scn.removeEntities(old.entities)
            loader.destroyAsset(old)
        }
        shellNodeToEntity.clear()
        shellEntityToName.clear()

        val sexKey = when (sex) {
            BiologicalSex.MALE -> "male"
            BiologicalSex.FEMALE -> "female"
            BiologicalSex.UNSPECIFIED -> "neutral"
        }
        val lodTag = if (lod0) "lod0" else "lod1"
        val path = "anatomy/body_shell_${sexKey}_${lodTag}.glb"
        val asset = loadGlbAsset(path, loader, resLoader) ?: return
        shellAsset = asset
        ghostAsset = loadGlbAsset("anatomy/body_ghost_${sexKey}.glb", loader, resLoader)
        loadedSex = sex
        loadedLod0 = lod0

        for (entity in asset.entities) {
            val name = asset.getName(entity) ?: continue
            shellNodeToEntity[name] = entity
            shellEntityToName[entity] = name
        }
    }

    private fun loadInternalOrgans(lod0: Boolean) {
        val loader = assetLoader ?: return
        val resLoader = resourceLoader ?: return
        val lodTag = if (lod0) "lod0" else "lod1"
        val path = "anatomy/organs_internal_${lodTag}.glb"
        val asset = loadGlbAsset(path, loader, resLoader) ?: return
        organsAsset = asset
        organNodeToEntity.clear()
        organEntityToName.clear()
        for (entity in asset.entities) {
            val name = asset.getName(entity) ?: continue
            organNodeToEntity[name] = entity
            organEntityToName[entity] = name
        }
    }

    private fun loadGlbAsset(
        assetPath: String,
        loader: AssetLoader,
        resLoader: ResourceLoader,
    ): FilamentAsset? {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            rewind()
        }
        val asset = loader.createAsset(buffer) ?: return null
        resLoader.loadResources(asset)
        asset.releaseSourceData()
        return asset
    }

    private fun applyDynamicMaterials(state: AnatomicalSceneState) {
        val eng = engine ?: return
        val rm = eng.renderableManager
        val selectedMeshName = state.selectedTarget?.let { taxonomy.meshNodeName(it.first, it.second) }

        fun tintEntityMap(map: Map<String, Int>, isShell: Boolean) {
            for ((meshName, entity) in map) {
                val instance = rm.getInstance(entity)
                if (instance == 0) continue
                val target = meshNameToTarget[meshName]
                val visualState = target?.let { state.visualStates[it] }
                val tone = visualState?.tone ?: AnatomicalVisualTone.NEUTRAL
                val isSelected = selectedMeshName == meshName

                var (r, g, b) = colorForTone(
                    tone = tone,
                    meshName = meshName,
                    isDark = state.isDarkTheme,
                    isOrgan = !isShell,
                )
                if (selectedMeshName != null) {
                    if (isSelected) {
                        r = (r * 1.18f + 0.05f).coerceAtMost(1f)
                        g = (g * 1.18f + 0.05f).coerceAtMost(1f)
                        b = (b * 1.18f + 0.05f).coerceAtMost(1f)
                    } else if (tone == AnatomicalVisualTone.NEUTRAL) {
                        r *= 0.58f
                        g *= 0.58f
                        b *= 0.58f
                    }
                }

                val primCount = rm.getPrimitiveCount(instance)
                for (p in 0 until primCount) {
                    val matInst = rm.getMaterialInstanceAt(instance, p)
                    runCatching {
                        matInst.setParameter("baseColorFactor", r, g, b, 1.0f)
                    }
                }
            }
        }

        tintEntityMap(shellNodeToEntity, isShell = true)
        tintEntityMap(organNodeToEntity, isShell = false)

        ghostAsset?.let { ghost ->
            val (gr, gg, gb, ga) = if (state.isDarkTheme) {
                floatArrayOf(0.42f, 0.48f, 0.54f, 0.14f)
            } else {
                floatArrayOf(0.36f, 0.40f, 0.44f, 0.16f)
            }
            for (entity in ghost.entities) {
                val instance = rm.getInstance(entity)
                if (instance == 0) continue
                val primCount = rm.getPrimitiveCount(instance)
                for (p in 0 until primCount) {
                    val matInst = rm.getMaterialInstanceAt(instance, p)
                    runCatching {
                        matInst.setParameter("baseColorFactor", gr, gg, gb, ga)
                    }
                }
            }
        }

        stageAsset?.let { stage ->
            for (entity in stage.entities) {
                val instance = rm.getInstance(entity)
                if (instance == 0) continue
                val name = stage.getName(entity)
                val (sr, sg, sb, sa) = if (name == "stage_disc") {
                    if (state.isDarkTheme) floatArrayOf(0.04f, 0.05f, 0.06f, 0.55f) else floatArrayOf(0.15f, 0.16f, 0.18f, 0.16f)
                } else {
                    if (state.isDarkTheme) floatArrayOf(0.24f, 0.30f, 0.34f, 1.0f) else floatArrayOf(0.76f, 0.74f, 0.70f, 1.0f)
                }
                val primCount = rm.getPrimitiveCount(instance)
                for (p in 0 until primCount) {
                    val matInst = rm.getMaterialInstanceAt(instance, p)
                    runCatching {
                        matInst.setParameter("baseColorFactor", sr, sg, sb, sa)
                    }
                }
            }
        }
    }

    private fun colorForTone(
        tone: AnatomicalVisualTone,
        meshName: String,
        isDark: Boolean,
        isOrgan: Boolean,
    ): Triple<Float, Float, Float> = when (tone) {
        AnatomicalVisualTone.ACTIVE_INJURY_SEVERE -> Triple(0.88f, 0.24f, 0.26f)   // Red injury/severe
        AnatomicalVisualTone.ACTIVE_DISEASE -> Triple(0.88f, 0.45f, 0.26f)         // Terracotta/coral disease
        AnatomicalVisualTone.ACTIVE_DISCOMFORT -> Triple(0.92f, 0.72f, 0.20f)      // Amber/yellow discomfort
        AnatomicalVisualTone.DOCUMENTED_HEALTHY -> if (isDark) {
            Triple(0.32f, 0.76f, 0.65f) // Botanical clinical sage
        } else {
            Triple(0.11f, 0.48f, 0.40f) // Deep clinical pine
        }
        AnatomicalVisualTone.NEUTRAL -> if (isOrgan) {
            neutralOrganColor(meshName)
        } else {
            neutralShellColor(meshName, isDark)
        }
    }

    private fun neutralShellColor(meshName: String, isDark: Boolean): Triple<Float, Float, Float> {
        val _unused = meshName
        return if (isDark) Triple(0.40f, 0.44f, 0.48f) else Triple(0.74f, 0.73f, 0.70f)
    }

    private fun neutralOrganColor(meshName: String): Triple<Float, Float, Float> = when (meshName) {
        "brain" -> Triple(0.56f, 0.54f, 0.62f)
        "lungs_right", "lungs_left" -> Triple(0.54f, 0.44f, 0.48f)
        "heart" -> Triple(0.60f, 0.33f, 0.36f)
        "liver" -> Triple(0.53f, 0.37f, 0.33f)
        "gallbladder" -> Triple(0.39f, 0.49f, 0.41f)
        "stomach", "pancreas" -> Triple(0.58f, 0.47f, 0.39f)
        "intestines" -> Triple(0.51f, 0.45f, 0.42f)
        "kidney_right", "kidney_left" -> Triple(0.54f, 0.37f, 0.39f)
        else -> Triple(0.47f, 0.49f, 0.56f)
    }

    private fun emitProjectedBadges() {
        val state = latestState ?: return
        if (viewportWidth <= 1 || viewportHeight <= 1) return
        val badges = buildList {
            for ((key, vs) in state.visualStates) {
                if (vs.documentCount == 0 && vs.activeEpisodeCount == 0 && vs.symptomSeverity == null) continue
                val node = taxonomy.get(key.first) ?: continue
                if (node.layer == AnatomicalLayer.SYSTEMIC) continue
                if (state.activeLayer != AnatomicalLayer.INTERNAL_ORGANS && node.layer == AnatomicalLayer.INTERNAL_ORGANS) continue
                val wx = when (key.second) {
                    Laterality.RIGHT -> -kotlin.math.abs(node.cameraPreset.targetX)
                    Laterality.LEFT -> kotlin.math.abs(node.cameraPreset.targetX)
                    else -> node.cameraPreset.targetX
                }
                val screen = cameraController.projectWorldToScreen(
                    wx,
                    node.cameraPreset.targetY,
                    node.cameraPreset.targetZ,
                    viewportWidth.toFloat(),
                    viewportHeight.toFloat(),
                ) ?: continue
                if (screen.first in 24f..(viewportWidth - 24f) && screen.second in 24f..(viewportHeight - 24f)) {
                    add(ProjectedRegionBadge(key.first, key.second, screen.first, screen.second, vs))
                }
            }
        }
        onBadgesUpdated(badges)
    }

    private fun buildMeshLookup(): Map<String, Pair<AnatomicalNodeId, Laterality>> {
        val map = mutableMapOf<String, Pair<AnatomicalNodeId, Laterality>>()
        for (node in taxonomy.allNodes()) {
            if (taxonomy.isPaired(node.id)) {
                map[taxonomy.meshNodeName(node.id, Laterality.RIGHT)] = node.id to Laterality.RIGHT
                map[taxonomy.meshNodeName(node.id, Laterality.LEFT)] = node.id to Laterality.LEFT
            } else {
                map[taxonomy.meshNodeName(node.id, Laterality.NOT_APPLICABLE)] = node.id to Laterality.NOT_APPLICABLE
            }
        }
        return map
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        choreographer.removeFrameCallback(frameCallback)
        uiHelper?.detach()
        uiHelper = null

        val eng = engine ?: return
        val scn = scene
        val loader = assetLoader

        shellAsset?.let { asset ->
            scn?.removeEntities(asset.entities)
            loader?.destroyAsset(asset)
        }
        ghostAsset?.let { asset ->
            scn?.removeEntities(asset.entities)
            loader?.destroyAsset(asset)
        }
        organsAsset?.let { asset ->
            scn?.removeEntities(asset.entities)
            loader?.destroyAsset(asset)
        }
        stageAsset?.let { asset ->
            scn?.removeEntities(asset.entities)
            loader?.destroyAsset(asset)
        }
        shellAsset = null
        ghostAsset = null
        organsAsset = null
        stageAsset = null

        resourceLoader?.destroy()
        assetLoader?.destroy()
        materialProvider?.destroy()

        swapChain?.let { eng.destroySwapChain(it) }
        indirectLight?.let { eng.destroyIndirectLight(it) }
        if (keyLightEntity != 0) {
            scn?.removeEntities(intArrayOf(keyLightEntity))
            eng.destroyEntity(keyLightEntity)
            EntityManager.get().destroy(keyLightEntity)
        }
        if (rimLightEntity != 0) {
            scn?.removeEntities(intArrayOf(rimLightEntity))
            eng.destroyEntity(rimLightEntity)
            EntityManager.get().destroy(rimLightEntity)
        }
        if (cameraEntity != 0) {
            eng.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
        }
        view?.let { eng.destroyView(it) }
        scn?.let { eng.destroyScene(it) }
        renderer?.let { eng.destroyRenderer(it) }
        eng.destroy()

        engine = null
        renderer = null
        scene = null
        view = null
        camera = null
        swapChain = null
    }
}
