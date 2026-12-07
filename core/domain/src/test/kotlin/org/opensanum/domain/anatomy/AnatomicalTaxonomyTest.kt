package org.opensanum.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.domain.common.AnatomicalNodeId
import org.opensanum.domain.common.AnatomyLinkId
import org.opensanum.domain.common.DocumentId
import org.opensanum.domain.common.EpisodeId
import org.opensanum.domain.documents.DocumentOcrStatus
import org.opensanum.domain.documents.HealthDocument
import org.opensanum.domain.health.BodyRegion
import org.opensanum.domain.health.BodySymptomEntry

class AnatomicalTaxonomyTest {

    @Test
    fun `default taxonomy has valid graph integrity and covers all legacy BodyRegions`() {
        val errors = DefaultAnatomicalTaxonomy.validateIntegrity()
        assertTrue("Taxonomy integrity errors: $errors", errors.isEmpty())

        for (region in BodyRegion.entries) {
            val (nodeId, laterality) = DefaultAnatomicalTaxonomy.fromLegacyBodyRegion(region)
            assertTrue("Missing node for $region", DefaultAnatomicalTaxonomy.contains(nodeId))
            assertTrue(
                "Unsupported laterality $laterality for ${nodeId.value}",
                DefaultAnatomicalTaxonomy.supportsLaterality(nodeId, laterality),
            )
            val roundTrip = DefaultAnatomicalTaxonomy.toLegacyBodyRegion(nodeId, laterality)
            assertEquals(region, roundTrip)
        }
    }

    @Test
    fun `descendantsOf includes self and nested organs`() {
        val abdomenDescendants = DefaultAnatomicalTaxonomy.descendantsOf(AnatomicalNodeId("abdomen"))
        assertTrue(AnatomicalNodeId("abdomen") in abdomenDescendants)
        assertTrue(AnatomicalNodeId("digestive_system") in abdomenDescendants)
        assertTrue(AnatomicalNodeId("liver") in abdomenDescendants)
        assertTrue(AnatomicalNodeId("kidney") in abdomenDescendants)
    }

    @Test
    fun `visual state dynamically updates when ailment is added and cleared when healed`() {
        val shoulder = AnatomicalNodeId("shoulder")
        val docId = DocumentId("doc-1")
        val doc = HealthDocument(
            id = docId,
            displayName = "eco_espatlla.pdf",
            mime = "application/pdf",
            sizeBytes = 1024L,
            sha256 = "abc",
            pageCount = 1,
            ocrStatus = DocumentOcrStatus.INDEXED,
            createdAt = 1000L,
        )
        val link = DocumentAnatomyLink(
            id = AnatomyLinkId.random(),
            documentId = docId,
            nodeId = shoulder,
            laterality = Laterality.RIGHT,
            createdAt = 1000L,
        )

        // 1. Active injury -> ACTIVE_INJURY_SEVERE (red)
        val injuryEpisode = ClinicalEpisode(
            id = EpisodeId.random(),
            title = "Rotator cuff tear",
            conditionKind = ClinicalConditionKind.INJURY,
            severity = ClinicalSeverity.SEVERE,
            status = ClinicalEpisodeStatus.ACTIVE,
            primaryNodeId = shoulder,
            laterality = Laterality.RIGHT,
            createdAt = 1000L,
            updatedAt = 1000L,
        )
        val activeState = AnatomicalVisualStateResolver.resolve(
            nodeId = shoulder,
            laterality = Laterality.RIGHT,
            links = listOf(link),
            documentsById = mapOf(docId to doc),
            episodes = listOf(injuryEpisode),
            symptoms = emptyList(),
        )
        assertEquals(AnatomicalVisualTone.ACTIVE_INJURY_SEVERE, activeState.tone)
        assertEquals(1, activeState.activeEpisodeCount)

        // Left shoulder remains NEUTRAL
        val leftState = AnatomicalVisualStateResolver.resolve(
            nodeId = shoulder,
            laterality = Laterality.LEFT,
            links = listOf(link),
            documentsById = mapOf(docId to doc),
            episodes = listOf(injuryEpisode),
            symptoms = emptyList(),
        )
        assertEquals(AnatomicalVisualTone.NEUTRAL, leftState.tone)

        // 2. Mild discomfort -> ACTIVE_DISCOMFORT (yellow)
        val discomfortState = AnatomicalVisualStateResolver.resolve(
            nodeId = shoulder,
            laterality = Laterality.RIGHT,
            links = listOf(link),
            documentsById = mapOf(docId to doc),
            episodes = listOf(
                injuryEpisode.copy(
                    conditionKind = ClinicalConditionKind.DISCOMFORT,
                    severity = ClinicalSeverity.MILD,
                ),
            ),
            symptoms = emptyList(),
        )
        assertEquals(AnatomicalVisualTone.ACTIVE_DISCOMFORT, discomfortState.tone)

        // 3. Episode healed/resolved -> red/yellow removed, transitions to DOCUMENTED_HEALTHY (sage)
        val healedState = AnatomicalVisualStateResolver.resolve(
            nodeId = shoulder,
            laterality = Laterality.RIGHT,
            links = listOf(link),
            documentsById = mapOf(docId to doc),
            episodes = listOf(injuryEpisode.copy(status = ClinicalEpisodeStatus.RESOLVED, resolvedDateMillis = 2000L)),
            symptoms = emptyList(),
        )
        assertEquals(AnatomicalVisualTone.DOCUMENTED_HEALTHY, healedState.tone)
        assertEquals(0, healedState.activeEpisodeCount)
        assertEquals(1, healedState.resolvedEpisodeCount)

        // 4. Symptom severity >= 7 overrides to ACTIVE_INJURY_SEVERE
        val symptomState = AnatomicalVisualStateResolver.resolve(
            nodeId = shoulder,
            laterality = Laterality.RIGHT,
            links = emptyList(),
            documentsById = emptyMap(),
            episodes = emptyList(),
            symptoms = listOf(BodySymptomEntry(BodyRegion.RIGHT_SHOULDER, severity = 8, note = "Acute pain", updatedAt = 3000L)),
        )
        assertEquals(AnatomicalVisualTone.ACTIVE_INJURY_SEVERE, symptomState.tone)
    }
}
