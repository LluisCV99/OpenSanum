package org.opensanum.domain.anatomy

import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.health.BodyRegion

class AnatomicalTaxonomy(nodes: List<AnatomicalNode>) {
    private val nodesById: Map<AnatomicalNodeId, AnatomicalNode> = nodes.associateBy { it.id }
    private val orderedNodes: List<AnatomicalNode> = nodes.toList()
    private val childrenByParent: Map<AnatomicalNodeId?, List<AnatomicalNode>> = nodes.groupBy { it.parentId }

    fun allNodes(): List<AnatomicalNode> = orderedNodes

    fun get(id: AnatomicalNodeId): AnatomicalNode? = nodesById[id]

    fun contains(id: AnatomicalNodeId): Boolean = id in nodesById

    fun childrenOf(parentId: AnatomicalNodeId?): List<AnatomicalNode> = childrenByParent[parentId].orEmpty()

    fun rootNodes(): List<AnatomicalNode> = childrenOf(null)

    fun nodesByLayer(layer: AnatomicalLayer): List<AnatomicalNode> = orderedNodes.filter { it.layer == layer }

    fun ancestorsOf(id: AnatomicalNodeId): List<AnatomicalNode> {
        val result = mutableListOf<AnatomicalNode>()
        val visited = mutableSetOf<AnatomicalNodeId>()
        var current = nodesById[id]?.parentId
        while (current != null && visited.add(current)) {
            val node = nodesById[current] ?: break
            result += node
            current = node.parentId
        }
        return result
    }

    fun descendantsOf(id: AnatomicalNodeId, includeSelf: Boolean = true): Set<AnatomicalNodeId> {
        if (id !in nodesById) return emptySet()
        val result = linkedSetOf<AnatomicalNodeId>()
        if (includeSelf) result += id
        val queue = ArrayDeque<AnatomicalNodeId>()
        queue.addLast(id)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (child in childrenOf(current)) {
                if (result.add(child.id)) {
                    queue.addLast(child.id)
                }
            }
        }
        return result
    }

    fun supportsLaterality(nodeId: AnatomicalNodeId, laterality: Laterality): Boolean {
        val node = nodesById[nodeId] ?: return false
        return laterality in node.supportedLateralities
    }

    fun normalizeLaterality(nodeId: AnatomicalNodeId, laterality: Laterality): Laterality {
        val node = nodesById[nodeId] ?: return Laterality.NOT_APPLICABLE
        if (laterality in node.supportedLateralities) return laterality
        if (Laterality.NOT_APPLICABLE in node.supportedLateralities) return Laterality.NOT_APPLICABLE
        return node.supportedLateralities.first()
    }

    fun isPaired(nodeId: AnatomicalNodeId): Boolean {
        val lats = nodesById[nodeId]?.supportedLateralities ?: return false
        return Laterality.RIGHT in lats && Laterality.LEFT in lats
    }

    fun meshNodeName(nodeId: AnatomicalNodeId, laterality: Laterality): String {
        val base = nodesById[nodeId]?.meshNodeBase ?: nodeId.value
        return when (normalizeLaterality(nodeId, laterality)) {
            Laterality.RIGHT -> "${base}_right"
            Laterality.LEFT -> "${base}_left"
            Laterality.BILATERAL, Laterality.NOT_APPLICABLE -> base
        }
    }

    fun fromLegacyBodyRegion(region: BodyRegion): Pair<AnatomicalNodeId, Laterality> = when (region) {
        BodyRegion.HEAD -> AnatomicalNodeId("head_neck") to Laterality.NOT_APPLICABLE
        BodyRegion.NECK -> AnatomicalNodeId("cervical_spine") to Laterality.NOT_APPLICABLE
        BodyRegion.CHEST -> AnatomicalNodeId("chest_wall") to Laterality.NOT_APPLICABLE
        BodyRegion.RIGHT_SHOULDER -> AnatomicalNodeId("shoulder") to Laterality.RIGHT
        BodyRegion.LEFT_SHOULDER -> AnatomicalNodeId("shoulder") to Laterality.LEFT
        BodyRegion.RIGHT_ARM -> AnatomicalNodeId("upper_arm") to Laterality.RIGHT
        BodyRegion.LEFT_ARM -> AnatomicalNodeId("upper_arm") to Laterality.LEFT
        BodyRegion.ABDOMEN -> AnatomicalNodeId("abdominal_wall") to Laterality.NOT_APPLICABLE
        BodyRegion.LOWER_BACK -> AnatomicalNodeId("lumbar_spine") to Laterality.NOT_APPLICABLE
        BodyRegion.PELVIS -> AnatomicalNodeId("pelvis") to Laterality.NOT_APPLICABLE
        BodyRegion.RIGHT_KNEE -> AnatomicalNodeId("knee") to Laterality.RIGHT
        BodyRegion.LEFT_KNEE -> AnatomicalNodeId("knee") to Laterality.LEFT
        BodyRegion.RIGHT_FOOT -> AnatomicalNodeId("lower_leg_ankle_foot") to Laterality.RIGHT
        BodyRegion.LEFT_FOOT -> AnatomicalNodeId("lower_leg_ankle_foot") to Laterality.LEFT
    }

    fun toLegacyBodyRegion(nodeId: AnatomicalNodeId, laterality: Laterality): BodyRegion? {
        val node = nodesById[nodeId] ?: return null
        if (node.legacyBodyRegions.isEmpty()) return null
        if (node.legacyBodyRegions.size == 1) return node.legacyBodyRegions.first()
        val norm = normalizeLaterality(nodeId, laterality)
        return when (norm) {
            Laterality.RIGHT -> node.legacyBodyRegions.firstOrNull { it.name.startsWith("RIGHT_") }
            Laterality.LEFT -> node.legacyBodyRegions.firstOrNull { it.name.startsWith("LEFT_") }
            else -> null
        }
    }

    fun validateIntegrity(): List<String> {
        val errors = mutableListOf<String>()
        val seenIds = mutableSetOf<AnatomicalNodeId>()
        for (node in orderedNodes) {
            if (!seenIds.add(node.id)) {
                errors += "Duplicate AnatomicalNodeId: ${node.id.value}"
            }
            if (node.parentId != null && node.parentId !in nodesById) {
                errors += "Node ${node.id.value} references missing parent ${node.parentId.value}"
            }
            if (node.supportedLateralities.isEmpty()) {
                errors += "Node ${node.id.value} has empty supportedLateralities"
            }
            val visiting = mutableSetOf<AnatomicalNodeId>()
            var cursor: AnatomicalNodeId? = node.id
            while (cursor != null) {
                if (!visiting.add(cursor)) {
                    errors += "Cycle detected involving node ${node.id.value}"
                    break
                }
                cursor = nodesById[cursor]?.parentId
            }
        }
        return errors
    }
}

private val PAIRED_LATS = setOf(Laterality.RIGHT, Laterality.LEFT, Laterality.BILATERAL)
private val SINGLE_LAT = setOf(Laterality.NOT_APPLICABLE)

private fun node(
    id: String,
    parentId: String?,
    kind: AnatomicalNodeKind,
    layer: AnatomicalLayer,
    lateralities: Set<Laterality>,
    labelKey: String,
    preset: CameraFocusPreset,
    meshNodeBase: String = id,
    legacyBodyRegions: Set<BodyRegion> = emptySet(),
    aliases: Set<String> = emptySet(),
) = AnatomicalNode(
    id = AnatomicalNodeId(id),
    parentId = parentId?.let { AnatomicalNodeId(it) },
    kind = kind,
    layer = layer,
    supportedLateralities = lateralities,
    labelKey = labelKey,
    cameraPreset = preset,
    meshNodeBase = meshNodeBase,
    legacyBodyRegions = legacyBodyRegions,
    aliases = aliases,
)

val DefaultAnatomicalTaxonomy: AnatomicalTaxonomy = AnatomicalTaxonomy(
    listOf(
        // ── Head & Neck ──
        node(
            id = "head_neck",
            parentId = null,
            kind = AnatomicalNodeKind.REGION,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_head_neck",
            preset = CameraFocusPreset(0f, 5f, 0.72f, 0f, 1.62f, 0f),
            legacyBodyRegions = setOf(BodyRegion.HEAD),
            aliases = setOf("head", "cap", "cabeza", "tete", "kopf", "testa", "cabeca", "cranium", "crani", "craneo", "skull"),
        ),
        node(
            id = "brain",
            parentId = "head_neck",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_brain",
            preset = CameraFocusPreset(0f, 10f, 0.48f, 0f, 1.68f, 0f),
            aliases = setOf("brain", "cervell", "cerebro", "cerveau", "gehirn", "cervello", "neuro", "neurolog", "encephal"),
        ),
        node(
            id = "eyes",
            parentId = "head_neck",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_eyes",
            preset = CameraFocusPreset(0f, 4f, 0.44f, 0f, 1.66f, 0.08f),
            aliases = setOf("eye", "eyes", "ull", "ulls", "ojo", "ojos", "oeil", "yeux", "auge", "augen", "occhio", "occhi", "olho", "olhos", "oftalm", "ophthalm", "retina", "vision"),
        ),
        node(
            id = "ears",
            parentId = "head_neck",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_ears",
            preset = CameraFocusPreset(65f, 4f, 0.46f, 0f, 1.64f, 0f),
            aliases = setOf("ear", "ears", "orella", "orelles", "oido", "oreja", "oreille", "ohr", "orecchio", "ouvido", "otorrino", "ent", "audiometr", "tympan"),
        ),
        node(
            id = "oral_dental",
            parentId = "head_neck",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_oral_dental",
            preset = CameraFocusPreset(0f, -2f, 0.45f, 0f, 1.59f, 0.08f),
            aliases = setOf("dental", "tooth", "teeth", "dent", "dents", "diente", "muela", "boca", "mouth", "odont", "maxil", "orthopantom", "ortopantom"),
        ),
        node(
            id = "thyroid",
            parentId = "head_neck",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_thyroid",
            preset = CameraFocusPreset(0f, 0f, 0.46f, 0f, 1.48f, 0.03f),
            aliases = setOf("thyroid", "tiroides", "tiroide", "thyroide", "schilddruse", "tiroidea", "tsh", "parathyroid"),
        ),
        node(
            id = "cervical_spine",
            parentId = "head_neck",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_cervical_spine",
            preset = CameraFocusPreset(170f, 8f, 0.54f, 0f, 1.49f, -0.02f),
            legacyBodyRegions = setOf(BodyRegion.NECK),
            aliases = setOf("neck", "coll", "cuello", "cou", "hals", "collo", "pescoco", "cervical", "cervicalgia", "c1", "c2", "c3", "c4", "c5", "c6", "c7"),
        ),

        // ── Upper Limb ──
        node(
            id = "upper_limb",
            parentId = null,
            kind = AnatomicalNodeKind.REGION,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_upper_limb",
            preset = CameraFocusPreset(18f, 6f, 0.95f, 0.22f, 1.15f, 0.06f),
            aliases = setOf("upper limb", "extremitat superior", "extremidad superior", "membre superieur", "obere extremitat"),
        ),
        node(
            id = "shoulder",
            parentId = "upper_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_shoulder",
            preset = CameraFocusPreset(24f, 8f, 0.56f, 0.185f, 1.38f, -0.015f),
            legacyBodyRegions = setOf(BodyRegion.RIGHT_SHOULDER, BodyRegion.LEFT_SHOULDER),
            aliases = setOf("shoulder", "espatlla", "hombro", "epaule", "schulter", "spalla", "ombro", "rotator cuff", "manegot", "manguito", "supraespinos", "supraespinoso", "supraspinatus", "acromio", "clavic", "gleno"),
        ),
        node(
            id = "upper_arm",
            parentId = "upper_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_upper_arm",
            preset = CameraFocusPreset(28f, 4f, 0.58f, 0.23f, 1.20f, 0f),
            legacyBodyRegions = setOf(BodyRegion.RIGHT_ARM, BodyRegion.LEFT_ARM),
            aliases = setOf("arm", "upper arm", "brac", "brazo", "bras", "oberarm", "braccio", "braco", "humerus", "humer", "biceps", "triceps", "deltoid"),
        ),
        node(
            id = "elbow",
            parentId = "upper_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_elbow",
            preset = CameraFocusPreset(30f, 4f, 0.48f, 0.28f, 1.02f, 0.12f),
            aliases = setOf("elbow", "colze", "codo", "coude", "ellbogen", "gomito", "cotovelo", "epicondil", "olecran"),
        ),
        node(
            id = "forearm_wrist_hand",
            parentId = "upper_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_forearm_wrist_hand",
            preset = CameraFocusPreset(22f, 8f, 0.52f, 0.29f, 0.91f, 0.23f),
            aliases = setOf("forearm", "wrist", "hand", "avantbrac", "canell", "ma", "antebrazo", "muneca", "mano", "poignet", "main", "handgelenk", "polso", "mano", "punho", "mao", "carpal", "carpo", "metacarp", "phalang", "finger", "dit", "dedo"),
        ),

        // ── Thorax ──
        node(
            id = "thorax",
            parentId = null,
            kind = AnatomicalNodeKind.REGION,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_thorax",
            preset = CameraFocusPreset(0f, 6f, 0.78f, 0f, 1.30f, 0f),
            aliases = setOf("thorax", "torax", "chest", "pit", "pecho", "poitrine", "brust", "torace", "toracica"),
        ),
        node(
            id = "chest_wall",
            parentId = "thorax",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_chest_wall",
            preset = CameraFocusPreset(0f, 6f, 0.70f, 0f, 1.32f, 0.04f),
            legacyBodyRegions = setOf(BodyRegion.CHEST),
            aliases = setOf("rib", "ribs", "costella", "costilla", "sternum", "esternon", "pectoral", "thoracic wall"),
        ),
        node(
            id = "breast",
            parentId = "thorax",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_breast",
            preset = CameraFocusPreset(10f, 4f, 0.56f, 0.08f, 1.30f, 0.06f),
            aliases = setOf("breast", "mama", "mamografia", "mammogram", "seno", "sein", "mammary"),
        ),
        node(
            id = "thoracic_spine",
            parentId = "thorax",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_thoracic_spine",
            preset = CameraFocusPreset(175f, 8f, 0.65f, 0f, 1.30f, -0.04f),
            aliases = setOf("dorsal", "thoracic spine", "columna dorsal", "raquis dorsal", "brustwirbelsaule"),
        ),
        node(
            id = "heart",
            parentId = "thorax",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_heart",
            preset = CameraFocusPreset(-10f, 6f, 0.50f, 0.02f, 1.31f, 0.03f),
            aliases = setOf("heart", "cor", "corazon", "coeur", "herz", "cuore", "coracao", "cardio", "cardiac", "ecg", "ekg", "electrocardiogram", "ecocardio", "echocardio", "holter"),
        ),
        node(
            id = "lungs",
            parentId = "thorax",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_lungs",
            preset = CameraFocusPreset(0f, 8f, 0.60f, 0f, 1.32f, 0.01f),
            aliases = setOf("lung", "lungs", "pulmo", "pulmons", "pulmon", "pulmones", "poumon", "lunge", "polmone", "pulmao", "pulmonar", "neumo", "pneumo", "spirometr", "espirometr", "bronch"),
        ),

        // ── Abdomen & Digestive / Urinary Systems ──
        node(
            id = "abdomen",
            parentId = null,
            kind = AnatomicalNodeKind.REGION,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_abdomen",
            preset = CameraFocusPreset(0f, 6f, 0.72f, 0f, 1.07f, 0f),
            aliases = setOf("abdomen", "abdominal", "panxa", "barriga", "vientre", "ventre", "bauch", "addome", "abdome"),
        ),
        node(
            id = "abdominal_wall",
            parentId = "abdomen",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_abdominal_wall",
            preset = CameraFocusPreset(0f, 4f, 0.66f, 0f, 1.06f, 0.05f),
            legacyBodyRegions = setOf(BodyRegion.ABDOMEN),
            aliases = setOf("abdominal wall", "paret abdominal", "pared abdominal", "hernia", "inguinal", "umbilical"),
        ),
        node(
            id = "lumbar_spine",
            parentId = "abdomen",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_lumbar_spine",
            preset = CameraFocusPreset(175f, 8f, 0.62f, 0f, 1.06f, -0.04f),
            legacyBodyRegions = setOf(BodyRegion.LOWER_BACK),
            aliases = setOf("lumbar", "lower back", "lumbago", "lumbalgia", "esquena", "espalda", "l1", "l2", "l3", "l4", "l5", "s1", "sciatica", "ciatica"),
        ),
        node(
            id = "digestive_system",
            parentId = "abdomen",
            kind = AnatomicalNodeKind.SYSTEM,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_digestive_system",
            preset = CameraFocusPreset(0f, 8f, 0.62f, 0f, 1.08f, 0.01f),
            aliases = setOf("digestive", "digestiu", "digestivo", "digestif", "verdauung", "digerente", "gastro", "gastroenter"),
        ),
        node(
            id = "liver",
            parentId = "digestive_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_liver",
            preset = CameraFocusPreset(-20f, 8f, 0.46f, -0.06f, 1.13f, 0.02f),
            aliases = setOf("liver", "fetge", "higado", "foie", "leber", "fegato", "figado", "hepat", "steatosis", "esteatosis", "transaminas"),
        ),
        node(
            id = "gallbladder",
            parentId = "digestive_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_gallbladder",
            preset = CameraFocusPreset(-22f, 6f, 0.42f, -0.06f, 1.09f, 0.03f),
            aliases = setOf("gallbladder", "vesicula", "vesicula biliar", "vesicule", "gallenblase", "colecist", "biliar", "biliary"),
        ),
        node(
            id = "stomach",
            parentId = "digestive_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_stomach",
            preset = CameraFocusPreset(16f, 6f, 0.46f, 0.05f, 1.12f, 0.03f),
            aliases = setOf("stomach", "estomac", "estomago", "magen", "stomaco", "gastric", "gastrit", "gastroscop", "endoscop"),
        ),
        node(
            id = "pancreas",
            parentId = "digestive_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_pancreas",
            preset = CameraFocusPreset(5f, 8f, 0.44f, 0.01f, 1.08f, 0.01f),
            aliases = setOf("pancreas", "pancreatic", "pancreat"),
        ),
        node(
            id = "intestines",
            parentId = "digestive_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_intestines",
            preset = CameraFocusPreset(0f, 4f, 0.54f, 0f, 0.99f, 0.02f),
            aliases = setOf("intestine", "intestines", "intesti", "intestino", "bowel", "colon", "colonoscop", "rectum", "appendi", "apendic", "duoden", "ileum"),
        ),
        node(
            id = "urinary_system",
            parentId = "abdomen",
            kind = AnatomicalNodeKind.SYSTEM,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_urinary_system",
            preset = CameraFocusPreset(160f, 10f, 0.62f, 0f, 1.05f, -0.01f),
            aliases = setOf("urinary", "urinari", "urinario", "urolog", "renal", "nefro", "nephro"),
        ),
        node(
            id = "kidney",
            parentId = "urinary_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_kidney",
            preset = CameraFocusPreset(155f, 8f, 0.48f, 0.06f, 1.10f, -0.02f),
            aliases = setOf("kidney", "kidneys", "ronyo", "ronyons", "rinon", "rinones", "rein", "niere", "rene", "rim", "renal", "nephr", "ureter", "litiasi", "lithiasis"),
        ),
        node(
            id = "bladder",
            parentId = "urinary_system",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_bladder",
            preset = CameraFocusPreset(0f, 10f, 0.48f, 0f, 0.89f, 0.04f),
            aliases = setOf("bladder", "bufeta", "vejiga", "vessie", "harnblase", "vescica", "bexiga", "cistit", "cystit", "prostat"),
        ),

        // ── Pelvis & Hip ──
        node(
            id = "pelvis",
            parentId = null,
            kind = AnatomicalNodeKind.REGION,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_pelvis",
            preset = CameraFocusPreset(0f, 6f, 0.70f, 0f, 0.90f, 0f),
            legacyBodyRegions = setOf(BodyRegion.PELVIS),
            aliases = setOf("pelvis", "pelvic", "pelviana", "becken", "bassin", "bacino"),
        ),
        node(
            id = "hip",
            parentId = "pelvis",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_hip",
            preset = CameraFocusPreset(32f, 6f, 0.54f, 0.13f, 0.89f, 0f),
            aliases = setOf("hip", "maluc", "cadera", "hanche", "hufte", "anca", "quadril", "coxofemoral", "acetabul", "trocanter", "trochanter"),
        ),
        node(
            id = "pelvic_organs",
            parentId = "pelvis",
            kind = AnatomicalNodeKind.ORGAN,
            layer = AnatomicalLayer.INTERNAL_ORGANS,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_pelvic_organs",
            preset = CameraFocusPreset(0f, 10f, 0.52f, 0f, 0.88f, 0.02f),
            aliases = setOf("gynecol", "ginecol", "uterus", "uter", "utero", "ovary", "ovari", "ovario", "prostate", "prostata"),
        ),
        node(
            id = "sacrum",
            parentId = "pelvis",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_sacrum",
            preset = CameraFocusPreset(175f, 8f, 0.54f, 0f, 0.91f, -0.04f),
            aliases = setOf("sacrum", "sacre", "sacro", "sacroiliac", "coccyx", "coccix"),
        ),

        // ── Lower Limb ──
        node(
            id = "lower_limb",
            parentId = null,
            kind = AnatomicalNodeKind.REGION,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_lower_limb",
            preset = CameraFocusPreset(14f, 6f, 1.05f, 0.11f, 0.48f, 0f),
            aliases = setOf("lower limb", "extremitat inferior", "extremidad inferior", "membre inferieur", "untere extremitat", "leg", "cama", "pierna", "jambe", "bein", "gamba", "perna"),
        ),
        node(
            id = "thigh",
            parentId = "lower_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_thigh",
            preset = CameraFocusPreset(18f, 5f, 0.62f, 0.11f, 0.68f, 0f),
            aliases = setOf("thigh", "cuixa", "muslo", "cuisse", "oberschenkel", "coscia", "coxa", "femur", "quadriceps", "hamstring", "isquio"),
        ),
        node(
            id = "knee",
            parentId = "lower_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_knee",
            preset = CameraFocusPreset(18f, 5f, 0.50f, 0.10f, 0.48f, 0.01f),
            legacyBodyRegions = setOf(BodyRegion.RIGHT_KNEE, BodyRegion.LEFT_KNEE),
            aliases = setOf("knee", "genoll", "rodilla", "genou", "knie", "ginocchio", "joelho", "menisc", "meniscus", "acl", "lca", "patella", "rotula", "cruciate", "creuat", "cruzado"),
        ),
        node(
            id = "lower_leg_ankle_foot",
            parentId = "lower_limb",
            kind = AnatomicalNodeKind.BODY_PART,
            layer = AnatomicalLayer.SUPERFICIAL,
            lateralities = PAIRED_LATS,
            labelKey = "anatomy_lower_leg_ankle_foot",
            preset = CameraFocusPreset(20f, 12f, 0.58f, 0.10f, 0.16f, 0.03f),
            legacyBodyRegions = setOf(BodyRegion.RIGHT_FOOT, BodyRegion.LEFT_FOOT),
            aliases = setOf("ankle", "foot", "calf", "turmell", "peu", "tobillo", "pie", "cheville", "pied", "knochel", "fuss", "caviglia", "piede", "tornozelo", "pe", "achilles", "aquiles", "tibia", "fibula", "perone", "calcane", "plantar", "metatars"),
        ),

        // ── Systemic / General ──
        node(
            id = "systemic",
            parentId = null,
            kind = AnatomicalNodeKind.SYSTEM,
            layer = AnatomicalLayer.SYSTEMIC,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_systemic",
            preset = CameraFocusPreset(0f, 8f, 2.35f, 0f, 0.92f, 0f),
            aliases = setOf("systemic", "general", "checkup", "revision", "revisio", "analitica", "blood test", "hemograma", "hematolog", "biochemistry", "bioquimica", "lipid", "cholesterol", "colesterol", "glucose", "glucosa", "hba1c", "immun", "vaccin", "vacuna"),
        ),
        node(
            id = "blood_general",
            parentId = "systemic",
            kind = AnatomicalNodeKind.SYSTEM,
            layer = AnatomicalLayer.SYSTEMIC,
            lateralities = SINGLE_LAT,
            labelKey = "anatomy_blood_general",
            preset = CameraFocusPreset(0f, 8f, 2.35f, 0f, 0.92f, 0f),
            aliases = setOf("blood", "sang", "sangre", "hematology", "cbc", "complete blood count", "serolog", "vitamin", "ferritin", "iron", "ferro", "hierro"),
        ),
    ),
)
