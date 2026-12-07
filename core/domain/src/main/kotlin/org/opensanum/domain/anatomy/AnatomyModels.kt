package org.opensanum.domain.anatomy

import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AnatomyLinkId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.EpisodeId
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.BodyRegion
import org.opensanum.domain.health.BodySymptomEntry

enum class Laterality {
    RIGHT,
    LEFT,
    BILATERAL,
    NOT_APPLICABLE,
}

enum class AnatomicalNodeKind {
    REGION,
    SYSTEM,
    BODY_PART,
    ORGAN,
}

enum class AnatomicalLayer {
    SUPERFICIAL,
    INTERNAL_ORGANS,
    SYSTEMIC,
}

data class CameraFocusPreset(
    val yawDeg: Float,
    val pitchDeg: Float,
    val distance: Float,
    val targetX: Float,
    val targetY: Float,
    val targetZ: Float,
)

data class AnatomicalNode(
    val id: AnatomicalNodeId,
    val parentId: AnatomicalNodeId?,
    val kind: AnatomicalNodeKind,
    val layer: AnatomicalLayer,
    val supportedLateralities: Set<Laterality>,
    val labelKey: String,
    val cameraPreset: CameraFocusPreset,
    val meshNodeBase: String,
    val legacyBodyRegions: Set<BodyRegion> = emptySet(),
    val aliases: Set<String> = emptySet(),
)

enum class ClinicalDocumentType {
    ULTRASOUND,
    XRAY,
    MRI,
    CT_SCAN,
    LAB_REPORT,
    MEDICAL_REPORT,
    SPECIALIST_REPORT,
    DISCHARGE_SUMMARY,
    PRESCRIPTION,
    PATHOLOGY,
    VACCINATION,
    CLINICAL_PHOTO,
    OTHER,
}

enum class ClassificationStatus {
    UNCLASSIFIED,
    AI_AUTO,
    NEEDS_REVIEW,
    USER_VERIFIED,
}

enum class ClassificationSource {
    MANUAL,
    AI_MODEL,
    DETERMINISTIC_RULE,
}

enum class ClinicalConditionKind {
    INJURY,
    DISEASE,
    DISCOMFORT,
    PREVENTIVE_CHECKUP,
}

enum class ClinicalEpisodeStatus {
    ACTIVE,
    MONITORING,
    RESOLVED,
    ARCHIVED,
}

enum class ClinicalSeverity {
    MILD,
    MODERATE,
    SEVERE,
}

data class DocumentClinicalMetadata(
    val documentId: DocumentId,
    val clinicalTitle: String? = null,
    val documentType: ClinicalDocumentType = ClinicalDocumentType.OTHER,
    val studyDateMillis: Long? = null,
    val aiSummary: String? = null,
    val aiSummaryUpdatedAt: Long? = null,
    val classificationStatus: ClassificationStatus = ClassificationStatus.UNCLASSIFIED,
    val classificationConfidence: Float? = null,
    val classificationSource: ClassificationSource = ClassificationSource.MANUAL,
    val userLockedFields: Set<String> = emptySet(),
)

data class DocumentAnatomyLink(
    val id: AnatomyLinkId,
    val documentId: DocumentId,
    val nodeId: AnatomicalNodeId,
    val laterality: Laterality,
    val isPrimary: Boolean = false,
    val source: ClassificationSource = ClassificationSource.MANUAL,
    val confidence: Float = 1.0f,
    val userConfirmed: Boolean = true,
    val createdAt: Long,
)

data class ClinicalEpisode(
    val id: EpisodeId,
    val title: String,
    val pathologyLabel: String = "",
    val conditionKind: ClinicalConditionKind = ClinicalConditionKind.DISCOMFORT,
    val severity: ClinicalSeverity = ClinicalSeverity.MODERATE,
    val status: ClinicalEpisodeStatus = ClinicalEpisodeStatus.ACTIVE,
    val primaryNodeId: AnatomicalNodeId,
    val laterality: Laterality = Laterality.NOT_APPLICABLE,
    val onsetDateMillis: Long? = null,
    val resolvedDateMillis: Long? = null,
    val userNotes: String = "",
    val aiSummary: String? = null,
    val aiSummaryUpdatedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

data class DocumentEpisodeLink(
    val documentId: DocumentId,
    val episodeId: EpisodeId,
    val source: ClassificationSource = ClassificationSource.MANUAL,
    val confidence: Float = 1.0f,
    val userConfirmed: Boolean = true,
    val createdAt: Long,
)

data class RegionAiSummary(
    val nodeId: AnatomicalNodeId,
    val laterality: Laterality,
    val summaryMarkdown: String,
    val sourceFingerprint: String,
    val generatedAt: Long,
)

enum class AnatomicalVisualTone {
    ACTIVE_INJURY_SEVERE,
    ACTIVE_DISEASE,
    ACTIVE_DISCOMFORT,
    DOCUMENTED_HEALTHY,
    NEUTRAL,
}

data class RegionVisualState(
    val nodeId: AnatomicalNodeId,
    val laterality: Laterality,
    val tone: AnatomicalVisualTone,
    val documentCount: Int,
    val activeEpisodeCount: Int,
    val resolvedEpisodeCount: Int,
    val needsReviewCount: Int,
    val symptomSeverity: Int?,
)

/**
 * Pure domain resolver that determines the dynamic visual tone of an anatomical region
 * based on active/resolved clinical episodes, body symptoms, and linked documents.
 */
object AnatomicalVisualStateResolver {

    fun resolve(
        nodeId: AnatomicalNodeId,
        laterality: Laterality,
        links: List<DocumentAnatomyLink>,
        documentsById: Map<DocumentId, HealthDocument>,
        episodes: List<ClinicalEpisode>,
        symptoms: List<BodySymptomEntry>,
        taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
    ): RegionVisualState {
        val normalizedLat = taxonomy.normalizeLaterality(nodeId, laterality)
        val matchingLinks = links.filter {
            it.nodeId == nodeId && matchesLaterality(it.laterality, normalizedLat)
        }
        val docIds = matchingLinks.map { it.documentId }.toSet()
        val needsReviewCount = docIds.count { id ->
            documentsById[id]?.classificationStatus == ClassificationStatus.NEEDS_REVIEW
        }

        val matchingEpisodes = episodes.filter {
            it.primaryNodeId == nodeId && matchesLaterality(it.laterality, normalizedLat)
        }
        val activeEpisodes = matchingEpisodes.filter {
            it.status == ClinicalEpisodeStatus.ACTIVE || it.status == ClinicalEpisodeStatus.MONITORING
        }
        val resolvedEpisodeCount = matchingEpisodes.count {
            it.status == ClinicalEpisodeStatus.RESOLVED || it.status == ClinicalEpisodeStatus.ARCHIVED
        }

        val mappedLegacyRegions = taxonomy.get(nodeId)?.legacyBodyRegions.orEmpty()
        val matchingSymptoms = symptoms.filter { symptom ->
            if (symptom.region !in mappedLegacyRegions) return@filter false
            val (_, symLat) = taxonomy.fromLegacyBodyRegion(symptom.region)
            matchesLaterality(symLat, normalizedLat)
        }
        val maxSymptomSeverity = matchingSymptoms.maxOfOrNull { it.severity }

        val tone = when {
            activeEpisodes.any {
                it.status == ClinicalEpisodeStatus.ACTIVE &&
                    (it.conditionKind == ClinicalConditionKind.INJURY || it.severity == ClinicalSeverity.SEVERE)
            } || (maxSymptomSeverity != null && maxSymptomSeverity >= 7) ->
                AnatomicalVisualTone.ACTIVE_INJURY_SEVERE

            activeEpisodes.any {
                it.status == ClinicalEpisodeStatus.ACTIVE && it.conditionKind == ClinicalConditionKind.DISEASE
            } ->
                AnatomicalVisualTone.ACTIVE_DISEASE

            activeEpisodes.any {
                it.status == ClinicalEpisodeStatus.ACTIVE && it.conditionKind == ClinicalConditionKind.DISCOMFORT
            } || activeEpisodes.any { it.status == ClinicalEpisodeStatus.MONITORING } ||
                (maxSymptomSeverity != null && maxSymptomSeverity in 1..6) ->
                AnatomicalVisualTone.ACTIVE_DISCOMFORT

            docIds.isNotEmpty() || resolvedEpisodeCount > 0 ->
                AnatomicalVisualTone.DOCUMENTED_HEALTHY

            else ->
                AnatomicalVisualTone.NEUTRAL
        }

        return RegionVisualState(
            nodeId = nodeId,
            laterality = normalizedLat,
            tone = tone,
            documentCount = docIds.size,
            activeEpisodeCount = activeEpisodes.size,
            resolvedEpisodeCount = resolvedEpisodeCount,
            needsReviewCount = needsReviewCount,
            symptomSeverity = maxSymptomSeverity,
        )
    }

    fun resolveAll(
        links: List<DocumentAnatomyLink>,
        documents: List<HealthDocument>,
        episodes: List<ClinicalEpisode>,
        symptoms: List<BodySymptomEntry>,
        taxonomy: AnatomicalTaxonomy = DefaultAnatomicalTaxonomy,
    ): Map<Pair<AnatomicalNodeId, Laterality>, RegionVisualState> {
        val docsById = documents.associateBy { it.id }
        val result = linkedMapOf<Pair<AnatomicalNodeId, Laterality>, RegionVisualState>()
        for (node in taxonomy.allNodes()) {
            val lats = if (Laterality.RIGHT in node.supportedLateralities && Laterality.LEFT in node.supportedLateralities) {
                listOf(Laterality.RIGHT, Laterality.LEFT)
            } else {
                listOf(taxonomy.normalizeLaterality(node.id, Laterality.NOT_APPLICABLE))
            }
            for (lat in lats) {
                result[node.id to lat] = resolve(
                    nodeId = node.id,
                    laterality = lat,
                    links = links,
                    documentsById = docsById,
                    episodes = episodes,
                    symptoms = symptoms,
                    taxonomy = taxonomy,
                )
            }
        }
        return result
    }

    private fun matchesLaterality(entryLat: Laterality, targetLat: Laterality): Boolean {
        if (targetLat == Laterality.NOT_APPLICABLE || entryLat == Laterality.NOT_APPLICABLE) return true
        if (targetLat == Laterality.BILATERAL || entryLat == Laterality.BILATERAL) return true
        return entryLat == targetLat
    }
}

interface AnatomyRepository {
    suspend fun getDocumentMetadata(documentId: DocumentId): DocumentClinicalMetadata?
    suspend fun listAllDocumentMetadata(): List<DocumentClinicalMetadata>
    suspend fun upsertDocumentMetadata(metadata: DocumentClinicalMetadata)
    suspend fun listAnatomyLinks(documentId: DocumentId? = null): List<DocumentAnatomyLink>
    suspend fun listAnatomyLinksForNode(nodeId: AnatomicalNodeId, laterality: Laterality? = null): List<DocumentAnatomyLink>
    suspend fun replaceAnatomyLinks(documentId: DocumentId, links: List<DocumentAnatomyLink>)
    suspend fun upsertAnatomyLink(link: DocumentAnatomyLink)
    suspend fun deleteAnatomyLink(id: AnatomyLinkId)
    suspend fun getRegionAiSummary(nodeId: AnatomicalNodeId, laterality: Laterality): RegionAiSummary?
    suspend fun upsertRegionAiSummary(summary: RegionAiSummary)
    suspend fun deleteRegionAiSummary(nodeId: AnatomicalNodeId, laterality: Laterality)
}

interface EpisodeRepository {
    suspend fun listEpisodes(
        nodeId: AnatomicalNodeId? = null,
        laterality: Laterality? = null,
        includeArchived: Boolean = false,
    ): List<ClinicalEpisode>
    suspend fun getEpisode(id: EpisodeId): ClinicalEpisode?
    suspend fun upsertEpisode(episode: ClinicalEpisode)
    suspend fun deleteEpisode(id: EpisodeId)
    suspend fun listEpisodeLinks(
        documentId: DocumentId? = null,
        episodeId: EpisodeId? = null,
    ): List<DocumentEpisodeLink>
    suspend fun upsertEpisodeLink(link: DocumentEpisodeLink)
    suspend fun deleteEpisodeLink(documentId: DocumentId, episodeId: EpisodeId)
}
